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
 * Verified API (v26.12.31 sources): Libv2ray.initCoreEnv(path, key),
 * Libv2ray.newCoreController(handler), controller.startLoop(config, tunFd),
 * stopLoop(), getIsRunning(), measureDelay(url, timeoutSec),
 * Libv2ray.measureOutboundDelay(config, url, timeoutSec), checkVersionX().
 *
 * Stack: Xray exposes local SOCKS5 (127.0.0.1:10808); hev tun2socks forwards
 * the TUN into it (same as Tor engine). Our own app is excluded from the TUN
 * so core sockets never loop. Connected only after core running + real delay
 * measurement through the tunnel succeeds.
 */
class XrayEngine(context: Context, private val profileStore: ProfileStore) : VpnEngine {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<EngineState>(EngineState.Disconnected)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    @Volatile private var controller: CoreController? = null
    @Volatile private var tunRunning = false
    @Volatile private var envInitialized = false

    override fun isConfigured(): Boolean = profileStore.selected() != null

    override suspend fun connect(settings: AppSettings) {
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        val profile = profileStore.selected()
        if (profile == null) {
            _state.value = EngineState.Error(
                "هنوز کانفیگی اضافه نکردی. از بخش «کانفیگ‌ها» یک لینک vless/vmess/trojan/ss " +
                    "یا لینک اشتراک (Subscription) اضافه کن و یک سرور رو انتخاب کن."
            )
            scope.launch {
                delay(400)
                if (_state.value is EngineState.Error) _state.value = EngineState.Disconnected
            }
            return
        }
        _state.value = EngineState.Connecting
        LogStore.log("xray", "Connect requested: ${profile.name} (${profile.summary()})")
        try {
            withContext(Dispatchers.IO) {
                val delayMs = startCore(profile, settings)
                SocksTun.start(appContext, settings, XrayConfig.SOCKS_PORT)
                tunRunning = true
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
                enrichExitLocation(profile.name, delayMs, since)
            }
        } catch (e: Exception) {
            LogStore.log("xray", "Connect failed: ${e.message}")
            teardown()
            _state.value = EngineState.Error(
                "اتصال V2Ray ناموفق بود: ${e.message ?: "خطای نامشخص"}. " +
                    "کانفیگ سرور و اینترنتت رو چک کن؛ ممکنه سرور خاموش یا فیلتر شده باشه."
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
        LogStore.log("xray", "Disconnect requested")
        withContext(Dispatchers.IO) { teardown() }
        _state.value = EngineState.Disconnected
        LogStore.log("xray", "Disconnected")
    }

    /** Real per-server ping: measures outbound delay with a throwaway core config. */
    suspend fun measureProfileDelay(profile: Profile, settings: AppSettings): Long =
        withContext(Dispatchers.IO) {
            ensureEnv()
            val config = XrayConfig.build(profile, settings.tunnelDnsServers())
            Libv2ray.measureOutboundDelay(config, DELAY_TEST_URL, 10)
        }

    fun coreVersion(): String = runCatching { Libv2ray.checkVersionX() }.getOrDefault("")

    /** Local SOCKS port of the running core (for ExitLocation/SpeedTest). */
    val socksPort: Int get() = XrayConfig.SOCKS_PORT

    fun isCoreRunning(): Boolean = runCatching { controller?.isRunning == true }.getOrDefault(false)

    /** Real health check: core running + a quick request through the tunnel. */
    suspend fun healthCheck(): Boolean {
        if (!isCoreRunning()) return false
        return withContext(Dispatchers.IO) {
            runCatching { controller?.measureDelay(DELAY_TEST_URL, 5) ?: -1L }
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

    private suspend fun startCore(profile: Profile, settings: AppSettings): Long {
        ensureEnv()
        stopCore()
        val handler = object : CoreCallbackHandler {
            override fun onEmitStatus(code: Long, message: String?): Long {
                if (!message.isNullOrBlank()) LogStore.log("xray", message.take(160))
                return 0
            }
            override fun shutdown(): Long = 0
            override fun startup(): Long = 0
        }
        val core = Libv2ray.newCoreController(handler)
        controller = core
        val config = XrayConfig.build(profile, settings.tunnelDnsServers())
        // tunFd = 0: core runs in proxy mode; TUN is handled by hev tun2socks.
        core.startLoop(config, 0)
        val deadline = System.currentTimeMillis() + 10_000
        while (!core.isRunning && System.currentTimeMillis() < deadline) delay(200)
        if (!core.isRunning) throw IllegalStateException("هسته Xray شروع نشد")
        waitForSocksPort()
        // Real verification: request through the tunnel must succeed.
        val timeoutSec = settings.connectTimeoutSec.coerceIn(10, 60).toLong()
        val delayMs = core.measureDelay(DELAY_TEST_URL, timeoutSec)
        if (delayMs < 0) throw IllegalStateException("سرور پاسخ نداد (تست اتصال ناموفق)")
        return delayMs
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

    /**
     * Best-effort exit location through the tunnel; updates the Connected
     * state in place (only if this same connection is still up) so a slow
     * lookup never delays or breaks an already-verified connection.
     */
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
        }
    }

    private fun stopCore() {
        runCatching { controller?.stopLoop() }
        controller = null
    }

    private fun teardown() {
        if (tunRunning) {
            SocksTun.stop(appContext)
            tunRunning = false
        }
        stopCore()
    }

    companion object {
        const val DELAY_TEST_URL = "https://www.gstatic.com/generate_204"
    }
}
