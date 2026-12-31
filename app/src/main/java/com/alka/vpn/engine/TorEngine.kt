package com.alka.vpn.engine

import android.content.Context
import com.alka.vpn.data.LogStore
import com.alka.vpn.settings.AppSettings
import hev.htproxy.TProxyService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.torproject.arti.ArtiProxy
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL

/**
 * Real free tunnel via the Tor network.
 *
 * Stack: Arti (official Tor client in Rust, org.torproject:arti-mobile)
 * exposes a local SOCKS5 proxy; hev-socks5-tunnel (tun2socks) forwards the
 * Android TUN interface into that SOCKS proxy. DNS is handled by hev's
 * mapdns so name resolution happens through Tor (no DNS leak, and no UDP
 * needed — Tor SOCKS is TCP-only).
 *
 * [EngineState.Connected] is emitted ONLY after: Arti bootstrapped, the TUN
 * interface is established, tun2socks is running, and a real request through
 * the SOCKS proxy to check.torproject.org confirms IsTor=true.
 */
class TorEngine(context: Context) : VpnEngine {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<EngineState>(EngineState.Disconnected)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    @Volatile private var arti: ArtiProxy? = null
    @Volatile private var tunRunning = false

    override fun isConfigured(): Boolean = true // Tor is a free, open network.

    override suspend fun connect(settings: AppSettings) {
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        _state.value = EngineState.Connecting
        LogStore.log("tor", "Connect requested (Tor engine)")
        val timeoutSec = maxOf(settings.connectTimeoutSec, 90)
        try {
            withContext(Dispatchers.IO) {
                startArti()
                waitForSocksPort(timeoutSec)
                val exit = waitForTorBootstrap(timeoutSec)
                startTun(settings)
                _state.value = EngineState.Connected(
                    server = ServerInfo(
                        country = "Tor exit",
                        name = exit.ip,
                        latencyMs = exit.latencyMs
                    ),
                    sinceEpochMs = System.currentTimeMillis()
                )
                LogStore.log("tor", "Connected via Tor, exit ${exit.ip}")
            }
        } catch (e: Exception) {
            LogStore.log("tor", "Connect failed: ${e.message}")
            teardown()
            _state.value = EngineState.Error(
                "Tor connection failed: ${e.message ?: "unknown error"}. " +
                    "Check your internet connection and try again — first bootstrap can take a minute."
            )
            scope.launch {
                delay(400)
                if (_state.value is EngineState.Error) _state.value = EngineState.Disconnected
            }
        }
    }

    override suspend fun disconnect() {
        if (_state.value is EngineState.Disconnected) return
        _state.value = EngineState.Disconnecting
        LogStore.log("tor", "Disconnect requested")
        withContext(Dispatchers.IO) { teardown() }
        _state.value = EngineState.Disconnected
        LogStore.log("tor", "Disconnected")
    }

    // --- Arti ---------------------------------------------------------------

    private fun startArti() {
        if (arti != null) return
        LogStore.log("tor", "Starting Arti (Tor client)…")
        val proxy = ArtiProxy.Builder(appContext)
            .setSocksPort(SOCKS_PORT)
            .setDnsPort(DNS_PORT)
            .setWrapWebView(false)
            .setLogListener { line ->
                val clean = line.trim()
                if (clean.contains("bootstrap", ignoreCase = true) ||
                    clean.contains("Bootstrapped")
                ) {
                    LogStore.log("tor", clean.take(160))
                }
            }
            .build()
        proxy.start()
        arti = proxy
        LogStore.log("tor", "Arti started, SOCKS on 127.0.0.1:${proxy.socksPort}")
    }

    private suspend fun waitForSocksPort(timeoutSec: Int) {
        val deadline = System.currentTimeMillis() + timeoutSec * 1000L
        while (System.currentTimeMillis() < deadline) {
            val open = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", SOCKS_PORT), 1000) }
                true
            }.getOrDefault(false)
            if (open) return
            delay(500)
        }
        throw IllegalStateException("Tor SOCKS port did not open within ${timeoutSec}s")
    }

    private data class ExitInfo(val ip: String, val latencyMs: Long)

    /** Bootstrap is proven by a real request through Tor, not by log guessing. */
    private suspend fun waitForTorBootstrap(timeoutSec: Int): ExitInfo {
        val deadline = System.currentTimeMillis() + timeoutSec * 1000L
        var lastError: String? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                return checkTorExit()
            } catch (e: Exception) {
                lastError = e.message
                delay(3000)
            }
        }
        throw IllegalStateException(
            "Tor did not bootstrap within ${timeoutSec}s" +
                (lastError?.let { " (last check: $it)" } ?: "")
        )
    }

    private fun checkTorExit(): ExitInfo {
        val started = System.currentTimeMillis()
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", SOCKS_PORT))
        val conn = URL("https://check.torproject.org/api/ip")
            .openConnection(proxy) as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("User-Agent", "ALKA-VPN")
        try {
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            if (!json.optBoolean("IsTor", false)) {
                throw IllegalStateException("exit check says traffic is not on Tor yet")
            }
            val ip = json.optString("IP").ifBlank { "unknown" }
            return ExitInfo(ip, System.currentTimeMillis() - started)
        } finally {
            conn.disconnect()
        }
    }

    // --- TUN + tun2socks ------------------------------------------------------

    private suspend fun startTun(settings: AppSettings) {
        AlkaVpnService.start(appContext)
        var service = AlkaVpnService.instance
        val deadline = System.currentTimeMillis() + 10_000
        while (service == null && System.currentTimeMillis() < deadline) {
            delay(200)
            service = AlkaVpnService.instance
        }
        val svc = service ?: throw IllegalStateException("VPN service did not start")
        // mapdns address as the TUN DNS server: resolution goes through Tor.
        val pfd = svc.establishInterface(
            settings = settings,
            dnsServers = listOf(MAPDNS_ADDRESS),
            ipv4Address = TUN_IPV4,
            ipv6Address = TUN_IPV6
        ) ?: throw IllegalStateException("Could not establish TUN interface (VPN permission?)")
        val fd = pfd.detachFd()
        svc.markTunDetached()

        val configFile = File(appContext.filesDir, "hev-socks5-tunnel.yml")
        configFile.writeText(hevConfig(settings.mtu))
        val started = TProxyService.TProxyStartService(configFile.absolutePath, fd)
        if (!started) throw IllegalStateException("tun2socks failed to start")
        val runDeadline = System.currentTimeMillis() + 5_000
        while (!TProxyService.TProxyIsRunning() && System.currentTimeMillis() < runDeadline) {
            delay(200)
        }
        if (!TProxyService.TProxyIsRunning()) {
            throw IllegalStateException("tun2socks is not running")
        }
        tunRunning = true
        LogStore.log("tor", "TUN + tun2socks running (MTU ${settings.mtu}, mapdns $MAPDNS_ADDRESS)")
    }

    private fun hevConfig(mtu: Int): String = """
        tunnel:
          name: tun0
          mtu: $mtu
          ipv4: $TUN_IPV4
          ipv6: '$TUN_IPV6'
          icmp: 'off'
        socks5:
          port: $SOCKS_PORT
          address: 127.0.0.1
          udp: 'udp'
          domain-address-type: unspec
        mapdns:
          address: $MAPDNS_ADDRESS
          port: 53
          network: 100.64.0.0
          netmask: 255.192.0.0
          cache-size: 10000
        misc:
          log-level: warn
          connect-timeout: 10000
    """.trimIndent() + "\n"

    private fun teardown() {
        if (tunRunning) {
            runCatching { TProxyService.TProxyStopService() }
            tunRunning = false
        }
        runCatching { AlkaVpnService.stop(appContext) }
        runCatching { arti?.stop() }
        arti = null
    }

    companion object {
        const val SOCKS_PORT = 9050
        const val DNS_PORT = 9053
        const val TUN_IPV4 = "198.18.0.1"
        const val TUN_IPV6 = "fc00::1"
        const val MAPDNS_ADDRESS = "198.18.0.2"
    }
}
