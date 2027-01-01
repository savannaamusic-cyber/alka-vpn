package com.alka.vpn.engine

import android.content.Context
import android.os.ParcelFileDescriptor
import com.alka.vpn.data.LogStore
import com.alka.vpn.settings.AppSettings
import com.alka.vpn.xray.Profile
import com.alka.vpn.xray.ProfileStore
import com.alka.vpn.xray.XrayConfig
import com.alka.vpn.xray.XrayOptions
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
 * "tun" inbound terminates it; a local SOCKS inbound (127.0.0.1, port from
 * settings, default 10808) stays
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

    /**
     * Options of the current/last connect attempt (from AppSettings). The
     * health check, exit-location lookup and ping have no settings of their
     * own, so they reuse these — in particular the real SOCKS inbound port
     * instead of assuming the 10808 default.
     */
    @Volatile private var activeOptions: XrayOptions = XrayOptions()

    /**
     * Bumped on every connect/disconnect. A connect attempt whose
     * generation is stale was cancelled by the user: it must tear down and
     * stay silent (no Connected, no Error) even if a blocking native call
     * (measureDelay) only returns after the cancel.
     */
    @Volatile private var generation = 0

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
        activeOptions = optionsFrom(settings)
        val gen = ++generation
        // Let the service stop this engine from the notification even
        // after the app/ViewModel is gone (VPN kept after close).
        AlkaVpnService.engineTeardown = { scope.launch { disconnect() } }
        // Hard deadline: a V2Ray attempt never runs longer than ~25s.
        val timeoutSec = settings.connectTimeoutSec.coerceIn(10, 25)
        val deadline = System.currentTimeMillis() + timeoutSec * 1000L
        _state.value = EngineState.Connecting
        LogStore.log("xray", "Connect requested: ${profile.name} (${profile.summary()}), timeout ${timeoutSec}s")
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — در حال اتصال",
            "V2Ray · ${profile.name}", connected = false
        )
        try {
            withContext(Dispatchers.IO) {
                val delayMs = startCoreWithTun(profile, settings, deadline, gen)
                if (gen != generation) throw ConnectCancelled()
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
                enrichExitLocation(profile.name, delayMs, since, gen, settings.socksPort)
            }
        } catch (e: ConnectCancelled) {
            LogStore.log("xray", "Connect cancelled by user")
            withContext(Dispatchers.IO) { teardown() }
            AlkaVpnService.stop(appContext)
            if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
        } catch (e: Exception) {
            // Raw core text goes to Logs only; the dialog stays short Persian.
            LogStore.log("xray", "Connect failed: ${e.message}")
            withContext(Dispatchers.IO) { teardown() }
            AlkaVpnService.stop(appContext)
            if (gen != generation) {
                if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
            } else {
                fail(shortError(e, timeoutSec))
            }
        }
    }

    /** Short, understandable Persian error; details live in Logs. */
    private fun shortError(e: Exception, timeoutSec: Int): String {
        val raw = e.message.orEmpty()
        return when {
            e is ConnectTimeout || raw.contains("timed out", true) ->
                "سرور در ${timeoutSec} ثانیه پاسخ نداد. سرور دیگری رو امتحان کن یا پینگش رو بگیر."
            raw.contains("config error", true) || raw.contains("failed to parse", true) ->
                "کانفیگ این سرور با هسته سازگار نیست. کانفیگ رو دوباره وارد کن یا سرور دیگری انتخاب کن."
            raw.contains("مجوز VPN") || raw.contains("TUN") ->
                "مجوز VPN داده نشد؛ بدون اون تونل ساخته نمی‌شه."
            raw.contains("پاسخ نداد") ->
                "سرور پاسخ نداد؛ ممکنه خاموش یا فیلتر شده باشه. پینگش رو از «کانفیگ‌ها» بگیر."
            else ->
                "اتصال V2Ray ناموفق بود. اینترنت و کانفیگ سرور رو چک کن و دوباره تلاش کن."
        }
    }

    /**
     * Disconnect — also cancels an in-progress connect attempt: the
     * generation bump makes the running attempt abort and stay silent,
     * and the core/service are torn down immediately.
     */
    override suspend fun disconnect() {
        // No early return: even if the UI state already says Disconnected,
        // a live core/TUN must still be torn down (state can desync after
        // errors or when the app was closed while connected).
        generation++
        val wasConnecting = _state.value is EngineState.Connecting
        _state.value = EngineState.Disconnecting
        LogStore.log("xray", if (wasConnecting) "Connect cancel requested" else "Disconnect requested")
        withContext(Dispatchers.IO) { teardown() }
        AlkaVpnService.stop(appContext)
        _state.value = EngineState.Disconnected
        LogStore.log("xray", "Disconnected")
    }

    /** Real per-server ping with a stripped config (v2rayNG speedtest style). */
    suspend fun measureProfileDelay(profile: Profile): Long = withContext(Dispatchers.IO) {
        ensureEnv()
        val config = XrayConfig.buildForPing(profile, activeOptions)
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

    val socksPort: Int get() = activeOptions.socksPort

    fun isCoreRunning(): Boolean = runCatching { controller?.isRunning == true }.getOrDefault(false)

    /** Real health check: core running + SOCKS accepting + delay probe. */
    suspend fun healthCheck(): Boolean {
        if (!isCoreRunning()) return false
        return withContext(Dispatchers.IO) {
            val socksOk = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", activeOptions.socksPort), 2_000) }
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
    private suspend fun startCoreWithTun(profile: Profile, settings: AppSettings, deadline: Long, gen: Int): Long {
        ensureEnv()
        stopCore()
        checkAttempt(gen, deadline)

        // 1) VPN service + TUN interface.
        AlkaVpnService.start(appContext)
        var service = AlkaVpnService.instance
        val svcDeadline = minOf(deadline, System.currentTimeMillis() + 5_000)
        while (service == null && System.currentTimeMillis() < svcDeadline) {
            delay(200)
            service = AlkaVpnService.instance
        }
        checkAttempt(gen, deadline)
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
            profile, settings.tunnelDnsServers(), mtu = settings.mtu,
            withTun = true, options = activeOptions
        )
        try {
            core.startLoop(config, fd)
        } catch (e: Exception) {
            throw IllegalStateException("هسته Xray شروع نشد: ${e.message ?: e.javaClass.simpleName}")
        }
        val coreDeadline = minOf(deadline, System.currentTimeMillis() + 5_000)
        while (!core.isRunning && System.currentTimeMillis() < coreDeadline) delay(200)
        if (!core.isRunning) throw IllegalStateException("هسته Xray شروع نشد")
        checkAttempt(gen, deadline)
        waitForSocksPort(
            minOf(deadline, System.currentTimeMillis() + 5_000),
            settings.socksPort
        )

        // 3) Real verification through the tunnel (measureDelay throws on
        // failure in this libv2ray version — it does not return -1).
        var lastError: Exception? = null
        for (url in DELAY_TEST_URLS) {
            checkAttempt(gen, deadline)
            val remainingSec = ((deadline - System.currentTimeMillis()) / 1000)
                .coerceIn(1, 12)
            try {
                val ms = core.measureDelay(url, remainingSec)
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

    private suspend fun waitForSocksPort(deadline: Long, socksPort: Int) {
        while (System.currentTimeMillis() < deadline) {
            val open = runCatching {
                Socket().use {
                    it.connect(InetSocketAddress("127.0.0.1", socksPort), 1000)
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
    private fun enrichExitLocation(
        profileName: String, delayMs: Long, since: Long, gen: Int,
        socksPort: Int
    ) {
        scope.launch {
            val loc = ExitLocation.fetch(socksPort) ?: return@launch
            // Never resurrect the notification/service after a disconnect
            // that happened while the lookup was in flight.
            if (gen != generation) return@launch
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
        // Close the detached TUN fd ourselves. stopLoop does NOT reliably
        // release it, and an open TUN fd keeps the VPN interface (and the
        // status-bar VPN icon) alive after disconnect — traffic then
        // blackholes into a dead tunnel. Closing after stopLoop is the
        // v2rayNG order.
        val fd = tunFd
        tunFd = -1
        if (fd >= 0) {
            runCatching { ParcelFileDescriptor.adoptFd(fd).close() }
                .onFailure { LogStore.log("xray", "TUN fd close failed: ${it.message}") }
        }
    }

    private fun teardown() {
        stopCore()
    }

    private fun checkAttempt(gen: Int, deadline: Long) {
        if (gen != generation) throw ConnectCancelled()
        if (System.currentTimeMillis() >= deadline) throw ConnectTimeout()
    }

    private class ConnectCancelled : Exception("cancelled")
    private class ConnectTimeout : Exception("connect timed out")

    /** AppSettings -> core options; domain lists split on line/comma. */
    private fun optionsFrom(settings: AppSettings): XrayOptions {
        fun domains(raw: String): List<String> =
            raw.split('\n', ',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        return XrayOptions(
            muxEnabled = settings.muxEnabled,
            sniffingEnabled = settings.sniffingEnabled,
            socksPort = settings.socksPort,
            httpPort = settings.httpPort,
            bypassLan = settings.bypassLan,
            ipv6Enabled = settings.ipv6Enabled,
            allowInsecureOverride = settings.allowInsecureOverride,
            directDomains = domains(settings.routingDirectDomains),
            proxyDomains = domains(settings.routingProxyDomains),
            blockDomains = domains(settings.routingBlockDomains)
        )
    }

    companion object {
        val DELAY_TEST_URLS = listOf(
            "https://www.gstatic.com/generate_204",
            "https://www.google.com/generate_204"
        )
        const val PING_TIMEOUT_SEC = 8L
    }
}
