package com.alka.vpn.engine

import android.content.Context
import com.alka.vpn.data.LogStore
import com.alka.vpn.settings.AppSettings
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
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — در حال اتصال",
            "Tor (رایگان) — اتصال اول ممکنه یک دقیقه طول بکشه", connected = false
        )
        val timeoutSec = maxOf(settings.connectTimeoutSec, 90)
        try {
            withContext(Dispatchers.IO) {
                startArti()
                waitForSocksPort(timeoutSec)
                val exit = waitForTorBootstrap(timeoutSec)
                startTun(settings)
                val since = System.currentTimeMillis()
                _state.value = EngineState.Connected(
                    server = ServerInfo(
                        country = "Tor exit",
                        name = "Tor",
                        latencyMs = exit.latencyMs,
                        ip = exit.ip
                    ),
                    sinceEpochMs = since
                )
                LogStore.log("tor", "Connected via Tor, exit ${exit.ip}")
                notifyConnected(null, exit.ip)
                enrichExitLocation(exit, since)
            }
        } catch (e: Exception) {
            LogStore.log("tor", "Connect failed: ${e.message}")
            teardown()
            AlkaVpnService.stop(appContext)
            _state.value = EngineState.Error(
                "اتصال Tor ناموفق بود: ${e.message ?: "خطای نامشخص"}. " +
                    "اینترنتت رو چک کن و دوباره تلاش کن؛ اتصال اول ممکنه یک دقیقه طول بکشه."
            )
            scope.launch {
                delay(2_600)
                if (_state.value is EngineState.Error) _state.value = EngineState.Disconnected
            }
        }
    }

    override suspend fun disconnect() {
        if (_state.value is EngineState.Disconnected) return
        _state.value = EngineState.Disconnecting
        LogStore.log("tor", "Disconnect requested")
        withContext(Dispatchers.IO) { teardown() }
        AlkaVpnService.stop(appContext)
        _state.value = EngineState.Disconnected
        LogStore.log("tor", "Disconnected")
    }

    /** Local SOCKS port of Arti (for ExitLocation/SpeedTest). */
    val socksPort: Int get() = SOCKS_PORT

    fun isCoreRunning(): Boolean = arti != null

    /** Cheap health check: Arti up + SOCKS port accepting connections. */
    suspend fun healthCheck(): Boolean {
        if (!isCoreRunning()) return false
        return withContext(Dispatchers.IO) {
            runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", SOCKS_PORT), 2_000) }
                true
            }.getOrDefault(false)
        }
    }

    /**
     * Best-effort exit location through Tor; updates the Connected state in
     * place (only if this same connection is still up).
     */
    private fun enrichExitLocation(exit: ExitInfo, since: Long) {
        scope.launch {
            val loc = ExitLocation.fetch(SOCKS_PORT) ?: return@launch
            val current = _state.value as? EngineState.Connected ?: return@launch
            if (current.sinceEpochMs != since) return@launch
            _state.value = current.copy(
                server = ServerInfo(
                    country = loc.country ?: "Tor exit",
                    name = "Tor",
                    latencyMs = exit.latencyMs,
                    city = loc.city,
                    countryCode = loc.countryCode,
                    ip = loc.ip,
                    isp = loc.isp
                )
            )
            LogStore.log("tor", "Exit ${loc.ip} ${loc.country ?: ""} ${loc.city ?: ""}".trim())
            notifyConnected(loc, loc.ip)
        }
    }

    private fun notifyConnected(exit: ExitLocation?, ip: String) {
        val parts = mutableListOf("Tor (رایگان)")
        if (exit != null) {
            val place = listOfNotNull(exit.country, exit.city).joinToString("، ")
            if (place.isNotBlank()) parts += "${exit.flagEmoji} $place".trim()
        }
        parts += "IP خروجی: $ip"
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — متصل شد ✅",
            parts.joinToString("\n"), connected = true
        )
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
        conn.setRequestProperty("User-Agent", "ALKANG")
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

    // --- TUN + tun2socks (shared with Xray engine) ---------------------------

    private suspend fun startTun(settings: AppSettings) {
        SocksTun.start(appContext, settings, SOCKS_PORT)
        tunRunning = true
    }

    private fun teardown() {
        if (tunRunning) {
            SocksTun.stop(appContext)
            tunRunning = false
        }
        runCatching { arti?.stop() }
        arti = null
    }

    companion object {
        const val SOCKS_PORT = 9050
        const val DNS_PORT = 9053
    }
}
