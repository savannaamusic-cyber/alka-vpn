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

class XrayEngine(context: Context, private val profileStore: ProfileStore) : VpnEngine {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<EngineState>(EngineState.Disconnected)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    @Volatile private var controller: CoreController? = null
    @Volatile private var envInitialized = false
    @Volatile private var tunFd: Int = -1

    @Volatile private var activeOptions: XrayOptions = XrayOptions()

    @Volatile private var generation = 0
    @Volatile private var latestAttemptGen = 0
    private val coreOwnership = SessionOwnership()

    override fun isConfigured(): Boolean = profileStore.selected() != null

    override suspend fun connect(settings: AppSettings) {
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        var waitedMs = 0
        while (_state.value is EngineState.Disconnecting && waitedMs < 5_000) {
            delay(100)
            waitedMs += 100
        }
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        val profile = profileStore.selected()
        if (profile == null) {

            fail("کانفیگی انتخاب نکردی.")
            return
        }
        activeOptions = optionsFrom(settings)
        val gen = ++generation
        latestAttemptGen = gen

        AlkaVpnService.engineTeardown = { scope.launch { disconnect() } }

        val timeoutSec = settings.connectTimeoutSec.coerceIn(10, 25)
        val deadline = System.currentTimeMillis() + timeoutSec * 1000L
        _state.value = EngineState.Connecting
        AlkaVpnService.start(appContext)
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
            if (gen != latestAttemptGen) {
                LogStore.log("xray", "Stale connect attempt ignored")
                return
            }
            LogStore.log("xray", "Connect cancelled by user")
            withContext(Dispatchers.IO) { teardown(gen) }
            AlkaVpnService.stop(appContext)
            if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
        } catch (e: Exception) {
            if (gen != latestAttemptGen) {
                LogStore.log("xray", "Stale connect failure ignored")
                return
            }
            LogStore.log("xray", "Connect failed: ${e.message}")
            withContext(Dispatchers.IO) { teardown(gen) }
            AlkaVpnService.stop(appContext)
            if (gen != generation) {
                if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
            } else {
                fail(shortError(e, timeoutSec))
            }
        }
    }

    private fun shortError(e: Exception, timeoutSec: Int): String {
        val raw = e.message.orEmpty()
        return when {
            e is ConnectTimeout || raw.contains("timed out", true) ->
                "سرور جواب نداد. یه سرور دیگه رو امتحان کن."
            raw.contains("config error", true) || raw.contains("failed to parse", true) ->
                "این کانفیگ خرابه؛ دوباره واردش کن یا یه سرور دیگه بزن."
            raw.contains("مجوز VPN") || raw.contains("TUN") ->
                "مجوز VPN رو ندادی؛ بدونش وصل نمی‌شه."
            raw.contains("پاسخ نداد") ->
                "سرور جواب نداد؛ شاید خاموشه یا فیلتر شده."
            else ->
                "وصل نشد. اینترنت و کانفیگ رو چک کن و دوباره بزن."
        }
    }

    override suspend fun disconnect() {
        val gen = ++generation
        val wasConnecting = _state.value is EngineState.Connecting
        _state.value = EngineState.Disconnecting
        LogStore.log("xray", if (wasConnecting) "Connect cancel requested" else "Disconnect requested")
        withContext(Dispatchers.IO) { teardown() }
        if (gen == generation) {
            AlkaVpnService.stop(appContext)
            _state.value = EngineState.Disconnected
        }
        LogStore.log("xray", "Disconnected")
    }

    suspend fun measureProfileDelay(
        profile: Profile,
        timeoutSec: Long = PING_TIMEOUT_SEC
    ): Long = withContext(Dispatchers.IO) {
        ensureEnv()
        val config = XrayConfig.buildForPing(profile, activeOptions)
        var lastError: Exception? = null
        var best = -1L
        val deadlineMs = System.currentTimeMillis() + timeoutSec * 1000
        for (url in DELAY_TEST_URLS) {
            val remainingSec = ((deadlineMs - System.currentTimeMillis()) / 1000)
            if (remainingSec < 1) break
            try {
                val ms = Libv2ray.measureOutboundDelay(config, url, remainingSec)
                if (ms >= 0 && (best < 0 || ms < best)) best = ms
                if (best in 0..800) return@withContext best
            } catch (e: Exception) {
                lastError = e
            }
        }
        if (best >= 0) return@withContext best
        LogStore.log("xray", "Ping ${profile.name} failed: ${lastError?.message ?: "no response"}")
        -1L
    }

    fun coreVersion(): String = runCatching { Libv2ray.checkVersionX() }.getOrDefault("")

    val socksPort: Int get() = activeOptions.socksPort

    fun isCoreRunning(): Boolean = runCatching { controller?.isRunning == true }.getOrDefault(false)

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

    private suspend fun startCoreWithTun(profile: Profile, settings: AppSettings, deadline: Long, gen: Int): Long {
        ensureEnv()
        stopCore()
        checkAttempt(gen, deadline)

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
        coreOwnership.claim(gen)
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

        var lastError: Exception? = null
        var round = 0
        while (System.currentTimeMillis() < deadline) {
            round++
            for (url in DELAY_TEST_URLS) {
                checkAttempt(gen, deadline)
                val remainingSec = ((deadline - System.currentTimeMillis()) / 1000)
                    .coerceIn(1, 8)
                try {
                    val ms = core.measureDelay(url, remainingSec)
                    if (ms >= 0) return ms
                } catch (e: Exception) {
                    lastError = e
                    LogStore.log("xray", "Delay test round $round via $url failed: ${e.message}")
                }
                if (System.currentTimeMillis() >= deadline) break
            }
            if (System.currentTimeMillis() < deadline) delay(300)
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
            parts += "آی‌پی: ${exit.ip}"
        }
        if (delayMs != null) parts += "پینگ: ${delayMs}ms"
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — متصل شد",
            parts.joinToString("\n"), connected = true
        )
    }

    private fun enrichExitLocation(
        profileName: String, delayMs: Long, since: Long, gen: Int,
        socksPort: Int
    ) {
        scope.launch {
            val loc = ExitLocation.fetch(socksPort) ?: return@launch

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
        val error = EngineState.Error(reason)
        _state.value = error
        scope.launch {
            delay(2_600)
            if (_state.value === error) _state.value = EngineState.Disconnected
        }
    }

    private fun stopCore(gen: Int? = null) {
        if (gen != null && !coreOwnership.owns(gen)) return
        coreOwnership.clear()
        runCatching { controller?.stopLoop() }
        controller = null
        val fd = tunFd
        tunFd = -1
        if (fd >= 0) {
            runCatching { ParcelFileDescriptor.adoptFd(fd).close() }
                .onFailure { LogStore.log("xray", "TUN fd close failed: ${it.message}") }
        }
    }

    private fun teardown(gen: Int? = null) {
        stopCore(gen)
    }

    override fun requestCancel() {
        generation++
        teardown()
        if (_state.value !is EngineState.Connected) {
            _state.value = EngineState.Disconnected
        }
    }

    private fun checkAttempt(gen: Int, deadline: Long) {
        if (gen != generation) throw ConnectCancelled()
        if (System.currentTimeMillis() >= deadline) throw ConnectTimeout()
    }

    private class ConnectCancelled : Exception("cancelled")
    private class ConnectTimeout : Exception("connect timed out")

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
            "https://cp.cloudflare.com/generate_204",
            "https://www.google.com/generate_204"
        )
        const val PING_TIMEOUT_SEC = 6L
    }
}
