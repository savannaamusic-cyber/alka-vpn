package com.alka.vpn.engine

import android.content.Context
import android.os.ParcelFileDescriptor
import com.alka.vpn.data.LogStore
import com.alka.vpn.settings.AppSettings
import com.alka.vpn.settings.WarpMode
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
    @Volatile private var masqueProcess: Process? = null
    @Volatile private var masqueActive = false
    @Volatile private var connectToken = 0
    @Volatile private var latestAttemptGen = 0
    private val coreOwnership = SessionOwnership()
    private val masqueOwnership = SessionOwnership()
    @Volatile private var tunToken = 0

    override fun isConfigured(): Boolean = true

    override suspend fun connect(settings: AppSettings) {
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        var waitedMs = 0
        while (_state.value is EngineState.Disconnecting && waitedMs < 5_000) {
            delay(100)
            waitedMs += 100
        }
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        val token = ++connectToken
        when (settings.warpMode) {
            WarpMode.MASQUE -> connectMasque(settings, settings.warpCdnEnabled, true)
            WarpMode.WIREGUARD ->
                connectWireGuard(settings, settings.warpCdnEnabled, "وارپ WireGuard", true)
            WarpMode.CLOUDFLARE ->
                connectWireGuard(settings, false, "وارپ کلودفلر", true)
            WarpMode.AUTO -> connectAuto(settings, token)
        }
    }

    private suspend fun connectAuto(settings: AppSettings, token: Int) {
        val attempts: List<suspend () -> Boolean> = listOf(
            { connectMasque(settings, settings.warpCdnEnabled, false) },
            {
                connectWireGuard(
                    settings, settings.warpCdnEnabled, "وارپ WireGuard", false
                )
            },
            { connectWireGuard(settings, false, "وارپ کلودفلر", false) },
            { connectMasque(settings, false, false) },
            {
                connectWireGuard(
                    settings, settings.warpCdnEnabled, "وارپ WireGuard", false
                )
            },
            { connectMasque(settings, settings.warpCdnEnabled, false) },
            { connectWireGuard(settings, false, "وارپ کلودفلر", false) }
        )
        val labels = listOf(
            "MASQUE", "WireGuard", "Cloudflare direct", "MASQUE direct",
            "WireGuard retry", "MASQUE retry", "Cloudflare retry"
        )
        for ((index, attempt) in attempts.withIndex()) {
            if (token != connectToken) return
            LogStore.log("warp", "Auto attempt ${index + 1}/${attempts.size}: ${labels[index]}")
            if (attempt()) {
                LogStore.log("warp", "Auto connected via ${labels[index]}")
                return
            }
            if (token != connectToken) return
            if (index < attempts.lastIndex) {
                val backoff = 1_000L * (index + 1)
                LogStore.log("warp", "Auto retry in ${backoff}ms")
                delay(backoff)
            }
        }
        if (token == connectToken) {
            fail("وارپ وصل نشد. همه راه‌ها رو امتحان کرد؛ Tor یا کانفیگ رو بزن.")
        }
    }

    private suspend fun connectWireGuard(
        settings: AppSettings,
        useCdn: Boolean,
        label: String,
        reportFailure: Boolean
    ): Boolean {
        val gen = ++generation
        latestAttemptGen = gen
        activeSocksPort = settings.socksPort
        AlkaVpnService.engineTeardown = { scope.launch { disconnect() } }
        val deadline = System.currentTimeMillis() + CONNECT_TIMEOUT_MS
        _state.value = EngineState.Connecting
        AlkaVpnService.start(appContext)
        LogStore.log("warp", "Connect requested ($label, cdn=$useCdn)")
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — در حال اتصال",
            label, connected = false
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
                val cdnIps = if (useCdn) {
                    CdnLists.warpCdnIps(settings.cdnManual, settings.cdnIps)
                } else {
                    emptyList()
                }
                val endpoints = CdnLists.warpEndpoints(cdnIps, account.endpoints())
                for ((endpointIndex, endpoint) in endpoints.withIndex()) {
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
                    teardown(gen)
                    if (System.currentTimeMillis() >= deadline) break
                    if (endpointIndex < endpoints.lastIndex) delay(700)
                }
                val verified = trace ?: throw (lastError
                    ?: IllegalStateException("وارپ وصل نشد"))
                if (gen != generation) throw ConnectCancelled()
                val since = System.currentTimeMillis()
                val exitIp = verified["ip"]
                _state.value = EngineState.Connected(
                    server = ServerInfo(
                        country = "Cloudflare WARP",
                        name = label,
                        countryCode = verified["loc"],
                        ip = exitIp
                    ),
                    sinceEpochMs = since
                )
                LogStore.log("warp", "Connected, exit ${exitIp ?: ""} ${verified["loc"] ?: ""}".trim())
                notifyConnected(null, exitIp)
                enrichExitLocation(since, gen, settings.socksPort)
            }
            return true
        } catch (e: ConnectCancelled) {
            if (gen != latestAttemptGen) {
                LogStore.log("warp", "Stale connect attempt ignored")
                return false
            }
            LogStore.log("warp", "Connect cancelled by user")
            withContext(Dispatchers.IO) { teardown(gen) }
            AlkaVpnService.stop(appContext)
            if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
            return false
        } catch (e: Exception) {
            if (gen != latestAttemptGen) {
                LogStore.log("warp", "Stale connect failure ignored")
                return false
            }
            LogStore.log("warp", "Connect failed ($label): ${e.message}")
            withContext(Dispatchers.IO) { teardown(gen) }
            AlkaVpnService.stop(appContext)
            if (gen != generation || !reportFailure) {
                if (_state.value !is EngineState.Connected) {
                    _state.value = EngineState.Disconnected
                }
            } else {
                fail(shortError(e))
            }
            return false
        }
    }


    private suspend fun connectMasque(
        settings: AppSettings,
        useCdn: Boolean,
        reportFailure: Boolean
    ): Boolean {
        val gen = ++generation
        latestAttemptGen = gen
        masqueActive = true
        activeSocksPort = MASQUE_SOCKS_PORT
        AlkaVpnService.engineTeardown = { scope.launch { disconnect() } }
        val deadline = System.currentTimeMillis() + MASQUE_TIMEOUT_MS
        _state.value = EngineState.Connecting
        AlkaVpnService.start(appContext)
        LogStore.log("warp", "Connect requested (MASQUE, cdn=$useCdn)")
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — در حال اتصال",
            "وارپ MASQUE", connected = false
        )
        try {
            withContext(Dispatchers.IO) {
                val config = ensureMasqueConfig(deadline, gen)
                val manualIps = if (useCdn) {
                    CdnLists.warpCdnIps(settings.cdnManual, settings.cdnIps).take(12)
                } else {
                    emptyList()
                }
                val manualDomains = if (useCdn && settings.cdnManual) {
                    CdnLists.parseDomains(settings.cdnDomains).values
                } else {
                    emptyList()
                }
                val attempts = mutableListOf<Pair<String?, Boolean>>()
                for (ip in manualIps.take(3)) attempts += ip to false
                attempts += null to false
                for (ip in manualIps.drop(3)) attempts += ip to false
                attempts += null to true
                for (ip in manualIps.take(3)) attempts += ip to true
                var trace: Map<String, String>? = null
                var lastError: Exception? = null
                for ((attemptIndex, attempt) in attempts.withIndex()) {
                    val (ip, http2) = attempt
                    checkAttempt(gen, deadline)
                    try {
                        startMasqueProcess(config, ip, http2, manualDomains.firstOrNull(), settings, gen)
                        trace = verifyWarp(
                            MASQUE_SOCKS_PORT,
                            minOf(deadline, System.currentTimeMillis() + 14_000),
                            gen
                        )
                        if (trace != null) break
                        lastError = IllegalStateException("MASQUE verification failed")
                    } catch (e: ConnectCancelled) {
                        throw e
                    } catch (e: Exception) {
                        lastError = e
                        LogStore.log(
                            "warp",
                            "MASQUE attempt ip=${ip ?: "default"} http2=$http2 failed: ${e.message}"
                        )
                    }
                    stopMasqueProcess(gen)
                    SocksTun.stop(appContext, tunToken.takeIf { it != 0 })
                    tunToken = 0
                    if (System.currentTimeMillis() >= deadline) break
                    if (attemptIndex < attempts.lastIndex) delay(700)
                }
                val verified = trace ?: throw (lastError
                    ?: IllegalStateException("وارپ MASQUE وصل نشد"))
                checkAttempt(gen, deadline)
                tunToken = SocksTun.start(appContext, settings, MASQUE_SOCKS_PORT)
                if (gen != generation) throw ConnectCancelled()
                val since = System.currentTimeMillis()
                val exitIp = verified["ip"]
                _state.value = EngineState.Connected(
                    server = ServerInfo(
                        country = "Cloudflare WARP",
                        name = "وارپ MASQUE",
                        countryCode = verified["loc"],
                        ip = exitIp
                    ),
                    sinceEpochMs = since
                )
                LogStore.log("warp", "Connected via MASQUE, exit ${exitIp ?: ""}".trim())
                notifyConnected(null, exitIp)
                enrichExitLocation(since, gen, MASQUE_SOCKS_PORT)
            }
            return true
        } catch (e: ConnectCancelled) {
            if (gen != latestAttemptGen) {
                LogStore.log("warp", "Stale MASQUE attempt ignored")
                return false
            }
            LogStore.log("warp", "MASQUE connect cancelled by user")
            withContext(Dispatchers.IO) { teardownMasque(gen) }
            AlkaVpnService.stop(appContext)
            if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
            return false
        } catch (e: Exception) {
            if (gen != latestAttemptGen) {
                LogStore.log("warp", "Stale MASQUE failure ignored")
                return false
            }
            LogStore.log("warp", "MASQUE connect failed: ${e.message}")
            withContext(Dispatchers.IO) { teardownMasque(gen) }
            AlkaVpnService.stop(appContext)
            if (gen != generation || !reportFailure) {
                if (_state.value !is EngineState.Connected) {
                    _state.value = EngineState.Disconnected
                }
            } else {
                fail(shortError(e))
            }
            return false
        }
    }

    private fun masqueBinary(): File {
        val binary = File(appContext.applicationInfo.nativeLibraryDir, "libusque.so")
        if (!binary.exists()) throw IllegalStateException("هسته MASQUE پیدا نشد")
        return binary
    }

    private fun ensureMasqueConfig(deadline: Long, gen: Int): File {
        val config = File(appContext.filesDir, "usque.json")
        if (config.exists() && config.length() > 0) return config
        LogStore.log("warp", "Registering MASQUE account")
        val process = ProcessBuilder(
            masqueBinary().absolutePath, "-c", config.absolutePath,
            "register", "--accept-tos", "-n", "ALKANG"
        ).redirectErrorStream(true).start()
        val output = StringBuilder()
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader().forEachLine { line ->
                    synchronized(output) { output.append(line).append('\n') }
                }
            }
        }
        reader.isDaemon = true
        reader.start()
        val limit = minOf(deadline, System.currentTimeMillis() + 30_000)
        try {
            while (process.isAlive && System.currentTimeMillis() < limit) {
                checkAttempt(gen, deadline)
                Thread.sleep(300)
            }
        } catch (e: Exception) {
            NativeProcess.stop(process)
            throw e
        }
        if (process.isAlive) {
            process.destroyForcibly()
            throw IllegalStateException("ساخت حساب وارپ طول کشید")
        }
        reader.join(1_000)
        if (!config.exists() || config.length() == 0L) {
            val tail = synchronized(output) { output.toString() }.takeLast(200)
            throw IllegalStateException("ساخت حساب وارپ نشد: $tail")
        }
        runCatching { config.setReadable(false, false) }
        runCatching { config.setReadable(true, true) }
        LogStore.log("warp", "MASQUE account registered")
        return config
    }

    private fun startMasqueProcess(
        config: File,
        endpointIp: String?,
        http2: Boolean,
        sni: String?,
        settings: AppSettings,
        gen: Int
    ) {
        stopMasqueProcess()
        val runConfig = if (endpointIp == null) {
            config
        } else {
            val copy = File(appContext.cacheDir, "usque-run.json")
            val json = org.json.JSONObject(config.readText())
            if (endpointIp.contains(':')) {
                json.put("endpoint_v6", endpointIp)
                json.put("endpoint_h2_v6", endpointIp)
            } else {
                json.put("endpoint_v4", endpointIp)
                json.put("endpoint_h2_v4", endpointIp)
            }
            copy.writeText(json.toString())
            copy
        }
        val command = mutableListOf(
            masqueBinary().absolutePath, "-c", runConfig.absolutePath,
            "socks", "-b", "127.0.0.1", "-p", MASQUE_SOCKS_PORT.toString(),
            "--always-reconnect"
        )
        settings.tunnelDnsServers().forEach { command += listOf("-d", it) }
        if (http2) command += "--http2"
        if (endpointIp != null && endpointIp.contains(':')) command += "-6"
        if (!sni.isNullOrBlank()) command += listOf("-s", sni)
        val process = try {
            ProcessBuilder(command).redirectErrorStream(true).start()
        } catch (e: Exception) {
            throw IllegalStateException("هسته MASQUE اجرا نشد: ${e.message}")
        }
        masqueProcess = process
        masqueOwnership.claim(gen)
        scope.launch(Dispatchers.IO) {
            runCatching {
                process.inputStream.bufferedReader().forEachLine { line ->
                    if (line.isNotBlank()) LogStore.log("warp", "masque: ${line.take(200)}")
                }
            }
        }
        val limit = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < limit) {
            if (!process.isAlive) {
                throw IllegalStateException("هسته MASQUE بسته شد (کد ${process.exitValue()})")
            }
            val open = runCatching {
                Socket().use {
                    it.connect(InetSocketAddress("127.0.0.1", MASQUE_SOCKS_PORT), 1000)
                }
                true
            }.getOrDefault(false)
            if (open) return
            Thread.sleep(300)
        }
        throw IllegalStateException("پورت SOCKS هسته MASQUE باز نشد")
    }

    private fun stopMasqueProcess(gen: Int? = null) {
        if (gen != null && masqueProcess != null && !masqueOwnership.owns(gen)) return
        masqueOwnership.clear()
        val process = masqueProcess
        masqueProcess = null
        NativeProcess.stop(process)
    }

    private fun teardownMasque(gen: Int? = null) {
        if (gen == null || masqueOwnership.owns(gen)) {
            SocksTun.stop(appContext, tunToken.takeIf { it != 0 })
            tunToken = 0
            masqueActive = false
        }
        stopMasqueProcess(gen)
    }

    private fun shortError(e: Exception): String {
        val raw = e.message.orEmpty()
        return when {
            e is ConnectTimeout || raw.contains("timed out", true) ->
                "وارپ وصل نشد. اینترنت رو چک کن و دوباره بزن."
            raw.contains("ساخت حساب وارپ") ->
                "حساب وارپ ساخته نشد. اینترنت رو چک کن و دوباره بزن."
            raw.contains("مجوز VPN") || raw.contains("TUN") ->
                "مجوز VPN رو ندادی؛ بدونش وصل نمی‌شه."
            else ->
                "وارپ وصل نشد. شاید کلادفلر ثبت رو بسته باشه؛ Tor یا کانفیگ رو امتحان کن."
        }
    }

    override suspend fun disconnect() {
        connectToken++
        val gen = ++generation
        val wasConnecting = _state.value is EngineState.Connecting
        _state.value = EngineState.Disconnecting
        LogStore.log("warp", if (wasConnecting) "Connect cancel requested" else "Disconnect requested")
        withContext(Dispatchers.IO) { teardown(); teardownMasque() }
        if (gen == generation) {
            AlkaVpnService.stop(appContext)
            _state.value = EngineState.Disconnected
        }
        LogStore.log("warp", "Disconnected")
    }

    fun isCoreRunning(): Boolean =
        runCatching { controller?.isRunning == true }.getOrDefault(false) ||
            masqueProcess?.isAlive == true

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
            runCatching { File(appContext.filesDir, "usque.json").delete() }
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
            runCatching { File(appContext.filesDir, "usque.json").delete() }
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
        coreOwnership.claim(gen)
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
        return runCatching {
            val response = SocksHttp.get(
                socksPort, "https://www.cloudflare.com/cdn-cgi/trace", 8_000
            )
            if (response.status !in 200..299) return@runCatching null
            if (WarpApi.isWarpTrace(response.body)) {
                WarpApi.parseTrace(response.body)
            } else {
                null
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
            parts += "آی‌پی: ${exit.ip}"
        } else if (!exitIp.isNullOrBlank()) {
            parts += "آی‌پی: $exitIp"
        }
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — متصل شد",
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
        val error = EngineState.Error(reason)
        _state.value = error
        scope.launch {
            delay(2_600)
            if (_state.value === error) _state.value = EngineState.Disconnected
        }
    }

    private fun teardown(gen: Int? = null) {
        if (gen != null && controller != null && !coreOwnership.owns(gen)) return
        coreOwnership.clear()
        runCatching { controller?.stopLoop() }
        controller = null
        val fd = tunFd
        tunFd = -1
        if (fd >= 0) {
            runCatching { ParcelFileDescriptor.adoptFd(fd).close() }
                .onFailure { LogStore.log("warp", "TUN fd close failed: ${it.message}") }
        }
    }

    override fun requestCancel() {
        connectToken++
        generation++
        teardown()
        teardownMasque()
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

    companion object {
        const val CONNECT_TIMEOUT_MS = 75_000L
        const val VERIFY_MS = 20_000L
        const val MASQUE_SOCKS_PORT = 10811
        const val MASQUE_TIMEOUT_MS = 105_000L
    }
}
