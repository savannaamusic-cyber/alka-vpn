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

    /** Bumped on connect/disconnect; stale attempts abort silently. */
    @Volatile private var generation = 0

    override fun isConfigured(): Boolean = true // Tor is a free, open network.

    override suspend fun connect(settings: AppSettings) {
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        val gen = ++generation
        // Let the service stop this engine from the notification even
        // after the app/ViewModel is gone (VPN kept after close).
        AlkaVpnService.engineTeardown = { scope.launch { disconnect() } }
        // Hard deadline: a Tor attempt never runs longer than 90s total.
        val deadline = System.currentTimeMillis() + CONNECT_TIMEOUT_MS
        _state.value = EngineState.Connecting
        LogStore.log("tor", "Connect requested (Tor engine), timeout 90s")
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — در حال اتصال",
            "Tor (رایگان) — اتصال اول ممکنه یک دقیقه طول بکشه", connected = false
        )
        try {
            withContext(Dispatchers.IO) {
                startArti()
                waitForSocksPort(deadline, gen)
                val exit = waitForTorBootstrap(deadline, gen)
                checkAttempt(gen, deadline)
                startTun(settings)
                if (gen != generation) throw ConnectCancelled()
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
                enrichExitLocation(exit, since, gen)
            }
        } catch (e: ConnectCancelled) {
            LogStore.log("tor", "Connect cancelled by user")
            teardown()
            AlkaVpnService.stop(appContext)
            if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
        } catch (e: Exception) {
            LogStore.log("tor", "Connect failed: ${e.message}")
            teardown()
            AlkaVpnService.stop(appContext)
            if (gen != generation) {
                if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
            } else {
                _state.value = EngineState.Error(
                    if (e is ConnectTimeout)
                        "Tor در ۹۰ ثانیه وصل نشد. اینترنتت رو چک کن و دوباره تلاش کن."
                    else
                        "اتصال Tor ناموفق بود. اینترنتت رو چک کن و دوباره تلاش کن؛ اتصال اول ممکنه یک دقیقه طول بکشه."
                )
                scope.launch {
                    delay(2_600)
                    if (_state.value is EngineState.Error) _state.value = EngineState.Disconnected
                }
            }
        }
    }

    /** Disconnect — also cancels an in-progress connect attempt. */
    override suspend fun disconnect() {
        // No early return: always tear down Arti/tun2socks/TUN even if the
        // UI state already says Disconnected (desync must not strand a VPN).
        generation++
        val wasConnecting = _state.value is EngineState.Connecting
        _state.value = EngineState.Disconnecting
        LogStore.log("tor", if (wasConnecting) "Connect cancel requested" else "Disconnect requested")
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
    private fun enrichExitLocation(exit: ExitInfo, since: Long, gen: Int) {
        scope.launch {
            val loc = ExitLocation.fetch(SOCKS_PORT) ?: return@launch
            if (gen != generation) return@launch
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

    private suspend fun waitForSocksPort(deadline: Long, gen: Int) {
        while (System.currentTimeMillis() < deadline) {
            if (gen != generation) throw ConnectCancelled()
            val open = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", SOCKS_PORT), 1000) }
                true
            }.getOrDefault(false)
            if (open) return
            delay(500)
        }
        throw ConnectTimeout()
    }

    private data class ExitInfo(val ip: String, val latencyMs: Long)

    /** Bootstrap is proven by a real request through Tor, not by log guessing. */
    private suspend fun waitForTorBootstrap(deadline: Long, gen: Int): ExitInfo {
        var lastError: String? = null
        while (System.currentTimeMillis() < deadline) {
            if (gen != generation) throw ConnectCancelled()
            try {
                return checkTorExit()
            } catch (e: ConnectCancelled) {
                throw e
            } catch (e: Exception) {
                lastError = e.message
                delay(3000)
            }
        }
        LogStore.log("tor", "Bootstrap timed out (last check: $lastError)")
        throw ConnectTimeout()
    }

    private fun checkTorExit(): ExitInfo {
        val started = System.currentTimeMillis()
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", SOCKS_PORT))
        val conn = URL("https://check.torproject.org/api/ip")
            .openConnection(proxy) as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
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
        // Always stop tun2socks + TUN, even if startTun failed halfway.
        SocksTun.stop(appContext)
        tunRunning = false
        runCatching { arti?.stop() }
        arti = null
    }

    private fun checkAttempt(gen: Int, deadline: Long) {
        if (gen != generation) throw ConnectCancelled()
        if (System.currentTimeMillis() >= deadline) throw ConnectTimeout()
    }

    private class ConnectCancelled : Exception("cancelled")
    private class ConnectTimeout : Exception("connect timed out")

    companion object {
        const val CONNECT_TIMEOUT_MS = 90_000L
        const val SOCKS_PORT = 9050
        const val DNS_PORT = 9053
    }
}
