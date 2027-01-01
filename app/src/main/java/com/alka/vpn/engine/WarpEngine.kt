package com.alka.vpn.engine

import android.content.Context
import android.os.ParcelFileDescriptor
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
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL

class WarpEngine(context: Context, val store: WarpStore) : VpnEngine {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<EngineState>(EngineState.Disconnected)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    @Volatile private var controller: CoreController? = null
    @Volatile private var envInitialized = false
    @Volatile private var tunFd: Int = -1
    @Volatile private var generation = 0
    @Volatile private var activeSocksPort: Int = 10808

    override fun isConfigured(): Boolean = true

    override suspend fun connect(settings: AppSettings) {
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        val gen = ++generation
        activeSocksPort = settings.socksPort
        AlkaVpnService.engineTeardown = { scope.launch { disconnect() } }
        val deadline = System.currentTimeMillis() + CONNECT_TIMEOUT_MS
        _state.value = EngineState.Connecting
        LogStore.log("warp", "Connect requested")
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — در حال اتصال",
            "Cloudflare WARP", connected = false
        )
        try {
            withContext(Dispatchers.IO) {
                val account = store.load() ?: run {
                    LogStore.log("warp", "Registering new WARP account")
                    val created = WarpApi.register()
                    store.save(created)
                    created
                }
                checkAttempt(gen, deadline)
                var lastError: Exception? = null
                var trace: Map<String, String>? = null
                for (endpoint in account.endpoints()) {
                    checkAttempt(gen, deadline)
                    try {
                        startCore(account, endpoint, settings, deadline, gen)
                        trace = verifyWarp(settings.socksPort, deadline, gen)
                        if (trace != null) break
                        lastError = IllegalStateException("WARP verification failed")
                    } catch (e: ConnectCancelled) {
                        throw e
                    } catch (e: Exception) {
                        lastError = e
                        LogStore.log("warp", "Endpoint $endpoint failed: ${e.message}")
                    }
                    teardown()
                    if (System.currentTimeMillis() >= deadline) break
                }
                val verified = trace ?: throw (lastError
                    ?: IllegalStateException("اتصال WARP تأیید نشد"))
                if (gen != generation) throw ConnectCancelled()
                val since = System.currentTimeMillis()
                val exitIp = verified["ip"]
                _state.value = EngineState.Connected(
                    server = ServerInfo(
                        country = "Cloudflare WARP",
                        name = "Cloudflare WARP",
                        countryCode = verified["loc"],
                        ip = exitIp
                    ),
                    sinceEpochMs = since
                )
                LogStore.log("warp", "Connected, exit ${exitIp ?: ""} ${verified["loc"] ?: ""}".trim())
                notifyConnected(null, exitIp)
                enrichExitLocation(since, gen, settings.socksPort)
            }
        } catch (e: ConnectCancelled) {
            LogStore.log("warp", "Connect cancelled by user")
            withContext(Dispatchers.IO) { teardown() }
            AlkaVpnService.stop(appContext)
            if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
        } catch (e: Exception) {
            LogStore.log("warp", "Connect failed: ${e.message}")
            withContext(Dispatchers.IO) { teardown() }
            AlkaVpnService.stop(appContext)
            if (gen != generation) {
                if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
            } else {
                fail(shortError(e))
            }
        }
    }

    private fun shortError(e: Exception): String {
        val raw = e.message.orEmpty()
        return when {
            e is ConnectTimeout || raw.contains("timed out", true) ->
                "WARP در مهلت مقرر وصل نشد. اینترنت رو چک کن و دوباره تلاش کن؛ " +
                    "ممکنه نقطه اتصال کلادفلر فیلتر شده باشه."
            raw.contains("ثبت WARP") ->
                "ساخت حساب WARP ناموفق بود. اینترنت رو چک کن و دوباره تلاش کن."
            raw.contains("مجوز VPN") || raw.contains("TUN") ->
                "مجوز VPN داده نشد؛ بدون اون تونل ساخته نمی‌شه."
            else ->
                "اتصال WARP ناموفق بود. ممکنه کلادفلر روش ثبت غیررسمی رو بسته باشه " +
                    "یا نقطه اتصال فیلتر شده باشه؛ Tor یا کانفیگ V2Ray رو امتحان کن."
        }
    }

    override suspend fun disconnect() {
        generation++
        val wasConnecting = _state.value is EngineState.Connecting
        _state.value = EngineState.Disconnecting
        LogStore.log("warp", if (wasConnecting) "Connect cancel requested" else "Disconnect requested")
        withContext(Dispatchers.IO) { teardown() }
        AlkaVpnService.stop(appContext)
        _state.value = EngineState.Disconnected
        LogStore.log("warp", "Disconnected")
    }

    fun isCoreRunning(): Boolean = runCatching { controller?.isRunning == true }.getOrDefault(false)

    suspend fun healthCheck(): Boolean {
        if (!isCoreRunning()) return false
        return withContext(Dispatchers.IO) {
            runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", activeSocksPort), 2_000) }
                true
            }.getOrDefault(false) && fetchTrace(activeSocksPort) != null
        }
    }

    suspend fun createNewAccount(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val old = store.load()
            val created = WarpApi.register()
            store.save(created)
            if (old != null) WarpApi.deleteAccount(old)
            LogStore.log("warp", "New WARP account created")
        }
    }

    suspend fun deleteAccount(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            store.load()?.let { WarpApi.deleteAccount(it) }
            store.clear()
            LogStore.log("warp", "WARP account deleted")
        }
    }

    private fun ensureEnv() {
        if (envInitialized) return
        val dir = File(appContext.filesDir, "xray").apply { mkdirs() }
        Libv2ray.initCoreEnv(dir.absolutePath, "")
        envInitialized = true
    }

    private suspend fun startCore(
        account: WarpAccount,
        endpoint: String,
        settings: AppSettings,
        deadline: Long,
        gen: Int
    ) {
        ensureEnv()
        teardown()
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
                if (!message.isNullOrBlank()) LogStore.log("warp", message.take(200))
                return 0
            }
            override fun shutdown(): Long = 0
            override fun startup(): Long = 0
        }
        val core = Libv2ray.newCoreController(handler)
        controller = core
        val config = WarpConfig.build(
            account = account,
            endpoint = endpoint,
            dnsServers = settings.tunnelDnsServers(),
            mtu = settings.mtu,
            socksPort = settings.socksPort,
            httpPort = settings.httpPort,
            bypassLan = settings.bypassLan
        )
        try {
            core.startLoop(config, fd)
        } catch (e: Exception) {
            throw IllegalStateException("هسته شروع نشد: ${e.message ?: e.javaClass.simpleName}")
        }
        val coreDeadline = minOf(deadline, System.currentTimeMillis() + 5_000)
        while (!core.isRunning && System.currentTimeMillis() < coreDeadline) delay(200)
        if (!core.isRunning) throw IllegalStateException("هسته شروع نشد")
        checkAttempt(gen, deadline)
        waitForSocksPort(minOf(deadline, System.currentTimeMillis() + 5_000), settings.socksPort)
    }

    private suspend fun verifyWarp(
        socksPort: Int,
        deadline: Long,
        gen: Int
    ): Map<String, String>? {
        val attemptDeadline = minOf(deadline, System.currentTimeMillis() + VERIFY_MS)
        while (System.currentTimeMillis() < attemptDeadline) {
            checkAttempt(gen, deadline)
            val trace = fetchTrace(socksPort)
            if (trace != null) return trace
            delay(1_500)
        }
        return null
    }

    private fun fetchTrace(socksPort: Int): Map<String, String>? {
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort))
        return runCatching {
            val conn = URL("https://www.cloudflare.com/cdn-cgi/trace")
                .openConnection(proxy) as HttpURLConnection
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            conn.setRequestProperty("User-Agent", "ALKANG")
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                if (WarpApi.isWarpTrace(text)) WarpApi.parseTrace(text) else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private suspend fun waitForSocksPort(deadline: Long, socksPort: Int) {
        while (System.currentTimeMillis() < deadline) {
            val open = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", socksPort), 1000) }
                true
            }.getOrDefault(false)
            if (open) return
            delay(300)
        }
        throw IllegalStateException("پورت SOCKS هسته باز نشد")
    }

    private fun notifyConnected(exit: ExitLocation?, exitIp: String?) {
        val parts = mutableListOf("Cloudflare WARP")
        if (exit != null) {
            val place = listOfNotNull(exit.country, exit.city).joinToString("، ")
            if (place.isNotBlank()) parts += "${exit.flagEmoji} $place".trim()
            parts += "IP خروجی: ${exit.ip}"
        } else if (!exitIp.isNullOrBlank()) {
            parts += "IP خروجی: $exitIp"
        }
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — متصل شد ✅",
            parts.joinToString("\n"), connected = true
        )
    }

    private fun enrichExitLocation(since: Long, gen: Int, socksPort: Int) {
        scope.launch {
            val loc = ExitLocation.fetch(socksPort) ?: return@launch
            if (gen != generation) return@launch
            val current = _state.value as? EngineState.Connected ?: return@launch
            if (current.sinceEpochMs != since) return@launch
            _state.value = current.copy(
                server = ServerInfo(
                    country = loc.country ?: "Cloudflare WARP",
                    name = "Cloudflare WARP",
                    city = loc.city,
                    countryCode = loc.countryCode,
                    ip = loc.ip,
                    isp = loc.isp
                )
            )
            notifyConnected(loc, loc.ip)
        }
    }

    private fun fail(reason: String) {
        _state.value = EngineState.Error(reason)
        scope.launch {
            delay(2_600)
            if (_state.value is EngineState.Error) _state.value = EngineState.Disconnected
        }
    }

    private fun teardown() {
        runCatching { controller?.stopLoop() }
        controller = null
        val fd = tunFd
        tunFd = -1
        if (fd >= 0) {
            runCatching { ParcelFileDescriptor.adoptFd(fd).close() }
                .onFailure { LogStore.log("warp", "TUN fd close failed: ${it.message}") }
        }
    }

    private fun checkAttempt(gen: Int, deadline: Long) {
        if (gen != generation) throw ConnectCancelled()
        if (System.currentTimeMillis() >= deadline) throw ConnectTimeout()
    }

    private class ConnectCancelled : Exception("cancelled")
    private class ConnectTimeout : Exception("connect timed out")

    companion object {
        const val CONNECT_TIMEOUT_MS = 60_000L
        const val VERIFY_MS = 15_000L
    }
}
