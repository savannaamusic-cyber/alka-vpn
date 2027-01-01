package com.alka.vpn.engine

import android.content.Context
import com.alka.vpn.data.LogStore
import com.alka.vpn.settings.AppSettings
import com.alka.vpn.xray.Profile
import com.alka.vpn.xray.ProfileStore
import com.alka.vpn.xray.XrayConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Real Xray-core engine (v2rayNG-style) via AndroidLibXrayLite (libv2ray.aar).
 *
 * Verified API (v26.12.31 sources jar): Libv2ray.initCoreEnv(path, key),
 * Libv2ray.newCoreController(handler), controller.startLoop(config, tunFd),
 * stopLoop(), getIsRunning(), measureDelay(url, timeoutSec) (throws on
 * failure), Libv2ray.measureOutboundDelay(config, url, timeoutSec),
 * checkVersionX(). CoreCallbackHandler has only onEmitStatus/startup/shutdown
 * — there is no socket-protect callback, so our own app is excluded from the
 * TUN and the core's sockets reach the server directly (no loop).
 *
 * Stack (same as v2rayNG): the TUN fd is handed straight to the core, whose
 * "tun" inbound terminates it; a local SOCKS inbound (127.0.0.1:10808) stays
 * up for exit-location / speed-test / health checks. Connected is emitted
 * ONLY after the core is running AND a real request through the tunnel
 * (measureDelay) succeeds.
 */
class XrayEngine(context: Context, private val profileStore: ProfileStore) : VpnEngine {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<EngineState>(EngineState.Disconnected)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    @Volatile private var controller: CoreController? = null
    @Volatile private var envInitialized = false
    @Volatile private var tunFd: Int = -1

    override fun isConfigured(): Boolean = profileStore.selected() != null

    override suspend fun connect(settings: AppSettings) {
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        val profile = profileStore.selected()
        if (profile == null) {
            // The ViewModel normally auto-switches to Tor in this case; this
            // is only a safety net and never fakes a connection.
            fail("کانفیگ V2Ray انتخاب نشده است.")
            return
        }
        _state.value = EngineState.Connecting
        LogStore.log("xray", "Connect requested: ${profile.name} (${profile.summary()})")
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — در حال اتصال",
            "V2Ray · ${profile.name}", connected = false
        )
        try {
            withContext(Dispatchers.IO) {
                val delayMs = startCoreWithTun(profile, settings)
                val since = System.currentTimeMillis()
                _state.value = EngineState.Connected(
                    server = ServerInfo(
                        country = profile.name,
                        name = profile.name,
                        latencyMs = delayMs
                    ),
                    sinceEpochMs = since
                )
                LogStore.log("xray", "Connected via ${profile.name}, delay ${delayMs}ms")
                notifyConnected(profile.name, null, null)
                enrichExitLocation(profile.name, delayMs, since)
            }
        } catch (e: Exception) {
            LogStore.log("xray", "Connect failed: ${e.message}")
            withContext(Dispatchers.IO) { teardown() }
            AlkaVpnService.stop(appContext)
            fail(
                "اتصال V2Ray ناموفق بود: ${e.message ?: "خطای نامشخص"}. " +
                    "کانفیگ سرور و اینترنتت رو چک کن؛ ممکنه سرور خاموش یا فیلتر شده باشه، " +
                    "یا پینگش رو از بخش «کانفیگ‌ها» بگیر."
            )
        }
    }

    override suspend fun disconnect() {
        if (_state.value is EngineState.Disconnected) return
        _state.value = EngineState.Disconnecting
        LogStore.log("xray", "Disconnect requested")
        withContext(Dispatchers.IO) { teardown() }
        AlkaVpnService.stop(appContext)
        _state.value = EngineState.Disconnected
        LogStore.log("xray", "Disconnected")
    }

    /** Real per-server ping with a stripped config (v2rayNG speedtest style). */
    suspend fun measureProfileDelay(profile: Profile): Long = withContext(Dispatchers.IO) {
        ensureEnv()
        val config = XrayConfig.buildForPing(profile)
        var lastError: Exception? = null
        for (url in DELAY_TEST_URLS) {
            try {
                val ms = Libv2ray.measureOutboundDelay(config, url, PING_TIMEOUT_SEC)
                if (ms >= 0) return@withContext ms
            } catch (e: Exception) {
                lastError = e
            }
        }
        LogStore.log("xray", "Ping ${profile.name} failed: ${lastError?.message ?: "no response"}")
        -1L
    }

    fun coreVersion(): String = runCatching { Libv2ray.checkVersionX() }.getOrDefault("")

    val socksPort: Int get() = XrayConfig.SOCKS_PORT

    fun isCoreRunning(): Boolean = runCatching { controller?.isRunning == true }.getOrDefault(false)

    /** Real health check: core running + SOCKS accepting + delay probe. */
    suspend fun healthCheck(): Boolean {
        if (!isCoreRunning()) return false
        return withContext(Dispatchers.IO) {
            val socksOk = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", XrayConfig.SOCKS_PORT), 2_000) }
                true
            }.getOrDefault(false)
            if (!socksOk) return@withContext false
            runCatching { controller?.measureDelay(DELAY_TEST_URLS[0], 6) ?: -1L }
                .getOrDefault(-1L) >= 0
        }
    }

    private fun ensureEnv() {
        if (envInitialized) return
        val dir = File(appContext.filesDir, "xray").apply { mkdirs() }
        Libv2ray.initCoreEnv(dir.absolutePath, "")
        envInitialized = true
        LogStore.log("xray", "Core env ready, ${coreVersion()}")
    }

    /**
     * Establish TUN, hand its fd to the core (tun inbound), then verify with
     * a real request through the tunnel. Returns the measured delay.
     */
    private suspend fun startCoreWithTun(profile: Profile, settings: AppSettings): Long {
        ensureEnv()
        stopCore()

        // 1) VPN service + TUN interface.
        AlkaVpnService.start(appContext)
        var service = AlkaVpnService.instance
        val svcDeadline = System.currentTimeMillis() + 10_000
        while (service == null && System.currentTimeMillis() < svcDeadline) {
            delay(200)
            service = AlkaVpnService.instance
        }
        val svc = service ?: throw IllegalStateException("سرویس VPN شروع نشد")
        val pfd = svc.establishInterface(settings)
            ?: throw IllegalStateException("ساخت رابط TUN ناموفق بود (مجوز VPN داده نشده؟)")
        val fd = pfd.detachFd()
        svc.markTunDetached()
        tunFd = fd

        // 2) Core with tun inbound, exactly like v2rayNG startLoop(config, fd).
        val handler = object : CoreCallbackHandler {
            override fun onEmitStatus(code: Long, message: String?): Long {
                if (!message.isNullOrBlank()) LogStore.log("xray", message.take(200))
                return 0
            }
            override fun shutdown(): Long = 0
            override fun startup(): Long = 0
        }
        val core = Libv2ray.newCoreController(handler)
        controller = core
        val config = XrayConfig.build(
            profile, settings.tunnelDnsServers(), mtu = settings.mtu, withTun = true
        )
        try {
            core.startLoop(config, fd)
        } catch (e: Exception) {
            throw IllegalStateException("هسته Xray شروع نشد: ${e.message ?: e.javaClass.simpleName}")
        }
        val deadline = System.currentTimeMillis() + 10_000
        while (!core.isRunning && System.currentTimeMillis() < deadline) delay(200)
        if (!core.isRunning) throw IllegalStateException("هسته Xray شروع نشد")
        waitForSocksPort()

        // 3) Real verification through the tunnel (measureDelay throws on
        // failure in this libv2ray version — it does not return -1).
        val timeoutSec = settings.connectTimeoutSec.coerceIn(8, 30).toLong()
        var lastError: Exception? = null
        for (url in DELAY_TEST_URLS) {
            try {
                val ms = core.measureDelay(url, timeoutSec)
                if (ms >= 0) return ms
            } catch (e: Exception) {
                lastError = e
                LogStore.log("xray", "Delay test via $url failed: ${e.message}")
            }
        }
        throw IllegalStateException(
            "سرور پاسخ نداد (تست اتصال ناموفق" +
                (lastError?.message?.let { ": ${it.take(120)}" } ?: "") + ")"
        )
    }

    private suspend fun waitForSocksPort() {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            val open = runCatching {
                Socket().use {
                    it.connect(InetSocketAddress("127.0.0.1", XrayConfig.SOCKS_PORT), 1000)
                }
                true
            }.getOrDefault(false)
            if (open) return
            delay(300)
        }
        throw IllegalStateException("پورت SOCKS هسته Xray باز نشد")
    }

    private fun notifyConnected(serverName: String, exit: ExitLocation?, delayMs: Long?) {
        val parts = mutableListOf("V2Ray · $serverName")
        if (exit != null) {
            val place = listOfNotNull(exit.country, exit.city).joinToString("، ")
            if (place.isNotBlank()) parts += "${exit.flagEmoji} $place".trim()
            parts += "IP خروجی: ${exit.ip}"
        }
        if (delayMs != null) parts += "پینگ: ${delayMs}ms"
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — متصل شد ✅",
            parts.joinToString("\n"), connected = true
        )
    }

    /** Best-effort exit location through the tunnel; updates state + notification. */
    private fun enrichExitLocation(profileName: String, delayMs: Long, since: Long) {
        scope.launch {
            val loc = ExitLocation.fetch(XrayConfig.SOCKS_PORT) ?: return@launch
            val current = _state.value as? EngineState.Connected ?: return@launch
            if (current.sinceEpochMs != since) return@launch
            _state.value = current.copy(
                server = ServerInfo(
                    country = loc.country ?: profileName,
                    name = profileName,
                    latencyMs = delayMs,
                    city = loc.city,
                    countryCode = loc.countryCode,
                    ip = loc.ip,
                    isp = loc.isp
                )
            )
            LogStore.log("xray", "Exit ${loc.ip} ${loc.country ?: ""} ${loc.city ?: ""}".trim())
            notifyConnected(profileName, loc, delayMs)
        }
    }

    private fun fail(reason: String) {
        _state.value = EngineState.Error(reason)
        // Keep the error visible long enough for the red failure animation,
        // then return to Disconnected on its own.
        scope.launch {
            delay(2_600)
            if (_state.value is EngineState.Error) _state.value = EngineState.Disconnected
        }
    }

    private fun stopCore() {
        runCatching { controller?.stopLoop() }
        controller = null
        // The detached TUN fd is owned by the core; stopLoop releases it.
        tunFd = -1
    }

    private fun teardown() {
        stopCore()
    }

    companion object {
        val DELAY_TEST_URLS = listOf(
            "https://www.gstatic.com/generate_204",
            "https://www.google.com/generate_204"
        )
        const val PING_TIMEOUT_SEC = 8L
    }
}
