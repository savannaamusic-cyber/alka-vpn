package com.alka.vpn.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alka.vpn.data.LogStore
import com.alka.vpn.engine.AlkaVpnService
import com.alka.vpn.engine.EngineState
import com.alka.vpn.engine.ReconnectPolicy
import com.alka.vpn.engine.SpeedTest
import com.alka.vpn.engine.TcpPing
import com.alka.vpn.engine.CdnLists
import com.alka.vpn.engine.DpiEngine
import com.alka.vpn.engine.TorEngine
import com.alka.vpn.engine.WarpAccount
import com.alka.vpn.engine.WarpEngine
import com.alka.vpn.engine.WarpStore
import com.alka.vpn.engine.VpnEngine
import com.alka.vpn.engine.XrayEngine
import com.alka.vpn.monitor.NetworkMonitor
import com.alka.vpn.settings.AppSettings
import com.alka.vpn.settings.EffectiveEngine
import com.alka.vpn.settings.EngineMode
import com.alka.vpn.engine.TorConnectMode
import com.alka.vpn.settings.WarpMode
import com.alka.vpn.settings.EngineResolver
import com.alka.vpn.settings.SettingsRepository
import com.alka.vpn.xray.LinkParser
import com.alka.vpn.xray.PingResults
import com.alka.vpn.xray.Profile
import com.alka.vpn.xray.ProfileStore
import com.alka.vpn.xray.ProfileTools
import com.alka.vpn.xray.Subscription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val settingsRepo = SettingsRepository(app)
    val settings: StateFlow<AppSettings> = settingsRepo.settings

    private val sharedEngines = obtainSharedEngines(app)
    val profileStore = sharedEngines.profileStore
    val profiles: StateFlow<List<Profile>> = profileStore.profiles
    val subscriptions: StateFlow<List<Subscription>> = profileStore.subscriptions
    val selectedProfileId: StateFlow<String?> = profileStore.selectedId
    val configSortMode: StateFlow<String> = profileStore.sortMode
    val configGroup: StateFlow<String> = profileStore.group

    fun setConfigSortMode(mode: String) = profileStore.setSortMode(mode)
    fun setConfigGroup(group: String) = profileStore.setGroup(group)

    private val torEngine = sharedEngines.torEngine
    private val xrayEngine = sharedEngines.xrayEngine
    private val warpStore = sharedEngines.warpStore
    private val warpEngine = sharedEngines.warpEngine
    private val dpiEngine = sharedEngines.dpiEngine

    val warpAccount: StateFlow<WarpAccount?> = warpStore.account
    private val _warpBusy = MutableStateFlow(false)
    val warpBusy: StateFlow<Boolean> = _warpBusy.asStateFlow()

    private val _effectiveEngine = MutableStateFlow(EffectiveEngine.TOR)
    val effectiveEngine: StateFlow<EffectiveEngine> = _effectiveEngine.asStateFlow()

    private val _autoTor = MutableStateFlow(true)
    val autoTor: StateFlow<Boolean> = _autoTor.asStateFlow()

    val engine: VpnEngine
        get() = when (_effectiveEngine.value) {
            EffectiveEngine.XRAY -> xrayEngine
            EffectiveEngine.WARP -> warpEngine
            EffectiveEngine.DPI -> dpiEngine
            EffectiveEngine.TOR -> torEngine
        }

    private val _engineState = MutableStateFlow<EngineState>(EngineState.Disconnected)
    val engineState: StateFlow<EngineState> = _engineState.asStateFlow()

    private val _torMethod = MutableStateFlow<String?>(null)
    val torMethod: StateFlow<String?> = _torMethod.asStateFlow()

    private val _combinedStep = MutableStateFlow<String?>(null)
    val combinedStep: StateFlow<String?> = _combinedStep.asStateFlow()
    private var combinedJob: Job? = null
    val logs: StateFlow<List<String>> = LogStore.entries

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _durationSec = MutableStateFlow(0L)
    val durationSec: StateFlow<Long> = _durationSec.asStateFlow()

    private val _downSpeed = MutableStateFlow<Long?>(null)
    val downSpeed: StateFlow<Long?> = _downSpeed.asStateFlow()
    private val _upSpeed = MutableStateFlow<Long?>(null)
    val upSpeed: StateFlow<Long?> = _upSpeed.asStateFlow()

    private val _pingResults = MutableStateFlow<Map<String, Long>>(
        profileStore.pingResults.value.mapNotNull { (id, e) ->
            e.realMs?.let { id to it }
        }.toMap()
    )
    val pingResults: StateFlow<Map<String, Long>> = _pingResults.asStateFlow()
    private val _pinging = MutableStateFlow<Set<String>>(emptySet())
    val pinging: StateFlow<Set<String>> = _pinging.asStateFlow()

    private val _tcpPingResults = MutableStateFlow<Map<String, Long>>(
        profileStore.pingResults.value.mapNotNull { (id, e) ->
            e.tcpMs?.let { id to it }
        }.toMap()
    )
    val tcpPingResults: StateFlow<Map<String, Long>> = _tcpPingResults.asStateFlow()
    private val _tcpPinging = MutableStateFlow<Set<String>>(emptySet())
    val tcpPinging: StateFlow<Set<String>> = _tcpPinging.asStateFlow()
    private val pingSemaphore = Semaphore(16)
    private val tcpPingSemaphore = Semaphore(24)

    private var statsJob: Job? = null

    private val _cdnTestRunning = MutableStateFlow(false)
    val cdnTestRunning: StateFlow<Boolean> = _cdnTestRunning.asStateFlow()
    private val _cdnTestProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    val cdnTestProgress: StateFlow<Pair<Int, Int>?> = _cdnTestProgress.asStateFlow()
    private val _cdnHealthy = MutableStateFlow<List<Pair<String, Long>>>(emptyList())
    val cdnHealthy: StateFlow<List<Pair<String, Long>>> = _cdnHealthy.asStateFlow()
    private val _cdnTestMessage = MutableStateFlow<String?>(null)
    val cdnTestMessage: StateFlow<String?> = _cdnTestMessage.asStateFlow()
    private var cdnTestJob: Job? = null

    fun testCdnIps() {
        if (_cdnTestRunning.value) return
        val current = settings.value
        val ips = if (current.cdnManual) {
            CdnLists.parseIps(current.cdnIps).values
        } else {
            CdnLists.builtinWarpIps
        }
        if (ips.isEmpty()) {
            _cdnTestMessage.value = "اول آی‌پی وارد کن."
            return
        }
        _cdnTestRunning.value = true
        _cdnTestMessage.value = null
        _cdnHealthy.value = emptyList()
        _cdnTestProgress.value = 0 to ips.size
        cdnTestJob = viewModelScope.launch(Dispatchers.IO) {
            val semaphore = Semaphore(32)
            val healthy = java.util.Collections.synchronizedList(
                mutableListOf<Pair<String, Long>>()
            )
            val done = java.util.concurrent.atomic.AtomicInteger(0)
            val jobs = ips.map { ip ->
                launch {
                    semaphore.withPermit {
                        val started = System.currentTimeMillis()
                        val ok = runCatching {
                            Socket().use { socket ->
                                socket.connect(InetSocketAddress(ip, 443), 2_500)
                            }
                            true
                        }.getOrDefault(false)
                        if (ok) healthy += ip to (System.currentTimeMillis() - started)
                        _cdnTestProgress.value = done.incrementAndGet() to ips.size
                    }
                }
            }
            jobs.forEach { it.join() }
            val sorted = healthy.sortedBy { it.second }
            _cdnHealthy.value = sorted
            if (sorted.isNotEmpty()) {
                settingsRepo.update {
                    it.copy(
                        cdnManual = true,
                        cdnIps = sorted.joinToString("\n") { pair -> pair.first }
                    )
                }
                _cdnTestMessage.value =
                    "${sorted.size} آی‌پی سالم موند؛ وارپ و Snowflake از همین‌ها استفاده می‌کنن."
            } else {
                _cdnTestMessage.value = "هیچ‌کدوم جواب نداد؛ لیستت سر جاش موند."
            }
            _cdnTestRunning.value = false
        }
    }

    fun stopCdnTest() {
        cdnTestJob?.cancel()
        _cdnTestRunning.value = false
        _cdnTestMessage.value = "تست متوقف شد."
    }

    private val _speedMbps = MutableStateFlow<Double?>(null)
    val speedMbps: StateFlow<Double?> = _speedMbps.asStateFlow()
    private val _speedTesting = MutableStateFlow(false)
    val speedTesting: StateFlow<Boolean> = _speedTesting.asStateFlow()

    @Volatile private var wantConnected = false
    @Volatile private var sessionGen = 0
    private var connectJob: Job? = null
    private var disconnectJob: Job? = null
    private val sessionMutex = Mutex()
    private var watchdogJob: Job? = null
    private var reconnectJob: Job? = null

    init {
        LogStore.log("app", "ALKANG 5.2.0 started")
        viewModelScope.launch {
            profileStore.pingResults.collect { entries ->
                _pingResults.value = entries.mapNotNull { (id, e) ->
                    e.realMs?.let { id to it }
                }.toMap()
                _tcpPingResults.value = entries.mapNotNull { (id, e) ->
                    e.tcpMs?.let { id to it }
                }.toMap()
            }
        }

        AlkaVpnService.onDisconnectRequest = {
            manualDisconnect()
            true
        }

        viewModelScope.launch {
            combine(settings, selectedProfileId, profiles) { s, _, _ -> s }
                .collect { refreshEffectiveEngine() }
        }
        viewModelScope.launch {
            torEngine.state.collect {
                if (_effectiveEngine.value == EffectiveEngine.TOR) _engineState.value = it
            }
        }
        viewModelScope.launch {
            torEngine.method.collect { _torMethod.value = it }
        }
        viewModelScope.launch {
            xrayEngine.state.collect {
                if (_effectiveEngine.value == EffectiveEngine.XRAY) _engineState.value = it
            }
        }
        viewModelScope.launch {
            warpEngine.state.collect {
                if (_effectiveEngine.value == EffectiveEngine.WARP) _engineState.value = it
            }
        }
        viewModelScope.launch {
            dpiEngine.state.collect {
                if (_effectiveEngine.value == EffectiveEngine.DPI) _engineState.value = it
            }
        }
        viewModelScope.launch {
            var previousState: EngineState? = null
            engineState.collect { state ->
                if (state is EngineState.Connected &&
                    previousState == EngineState.Connecting &&
                    settings.value.connectSoundEnabled
                ) {
                    ConnectSoundPlayer.play(app, settings.value.connectSound)
                }
                if (state == EngineState.Disconnected &&
                    previousState is EngineState.Connected &&
                    settings.value.connectSoundEnabled
                ) {
                    ConnectSoundPlayer.playDisconnect()
                }
                previousState = state
                when (state) {
                    is EngineState.Error -> {
                        if (combinedJob?.isActive != true) {
                            _errorMessage.value = state.reason
                        }
                        stopStats(); stopWatchdog()
                    }
                    is EngineState.Connected -> { startStats(state.sinceEpochMs); startWatchdog() }
                    EngineState.Disconnected -> { stopStats(); stopWatchdog() }
                    else -> Unit
                }
            }
        }
        refreshEffectiveEngine()
        restoreLiveState()
        registerNetworkCallback(app)

        if (settings.value.autoUpdateSubs && subscriptions.value.isNotEmpty()) {
            viewModelScope.launch {
                LogStore.log(
                    "xray",
                    "Auto-updating ${subscriptions.value.size} subscription(s) on open"
                )
                subscriptions.value.forEach { sub ->
                    runCatching { updateSubscriptionInternal(sub, silent = true) }
                        .onFailure {
                            LogStore.log(
                                "xray",
                                "Auto-update of ${sub.name} failed: ${it.message}"
                            )
                        }
                }
            }
        }
    }

    override fun onCleared() {
        AlkaVpnService.onDisconnectRequest = null
        super.onCleared()
    }

    private fun restoreLiveState() {
        val live = listOf(
            EffectiveEngine.XRAY to xrayEngine,
            EffectiveEngine.WARP to warpEngine,
            EffectiveEngine.TOR to torEngine,
            EffectiveEngine.DPI to dpiEngine
        ).firstOrNull { (_, candidate) ->
            candidate.state.value is EngineState.Connected ||
                candidate.state.value == EngineState.Connecting
        }
        if (live != null && AlkaVpnService.isLive) {
            _effectiveEngine.value = live.first
            _engineState.value = live.second.state.value
            wantConnected = true
            LogStore.log("app", "Live VPN state restored: ${live.first}")
        } else if (_engineState.value is EngineState.Connected) {
            _engineState.value = EngineState.Disconnected
        }
    }

    private fun refreshEffectiveEngine() {
        if (wantConnected && AlkaVpnService.isLive &&
            (_engineState.value is EngineState.Connected ||
                _engineState.value == EngineState.Connecting)
        ) return
        val hasProfile = profileStore.selected() != null
        val mode = settings.value.engineMode
        val effective = EngineResolver.resolve(mode, hasProfile)
        val wasAutoTor = _autoTor.value
        _autoTor.value = EngineResolver.isAutoTor(mode, hasProfile)
        if (effective != _effectiveEngine.value) {
            _effectiveEngine.value = effective
            _engineState.value = engine.state.value
            LogStore.log(
                "app",
                "Engine -> $effective" + if (_autoTor.value) " (auto: no V2Ray config)" else ""
            )
        } else if (wasAutoTor != _autoTor.value) {
            LogStore.log("app", "Auto-Tor = ${_autoTor.value}")
        }
    }

    fun isOtherVpnActive(): Boolean {
        if (_engineState.value is EngineState.Connected ||
            _engineState.value is EngineState.Connecting
        ) return false
        return runCatching {
            val cm = getApplication<Application>()
                .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.allNetworks.any { network ->
                cm.getNetworkCapabilities(network)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        }.getOrDefault(false)
    }

    fun setEngineMode(mode: EngineMode) {
        settingsRepo.update { it.copy(engineMode = mode, combinedMode = false) }
        refreshEffectiveEngine()
    }

    fun setWarpMode(mode: WarpMode) {
        settingsRepo.update {
            it.copy(engineMode = EngineMode.WARP, warpMode = mode, combinedMode = false)
        }
        refreshEffectiveEngine()
    }

    fun setDarkTheme(dark: Boolean) {
        settingsRepo.update { it.copy(darkTheme = dark) }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settingsRepo.update(transform)
    }

    private fun registerNetworkCallback(app: Application) {
        runCatching {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {

                    if (wantConnected && settings.value.autoReconnect &&
                        engineState.value is EngineState.Connected
                    ) {
                        viewModelScope.launch {
                            delay(1_000)
                            if (!wantConnected ||
                                engineState.value !is EngineState.Connected
                            ) return@launch
                            val ok = when (_effectiveEngine.value) {
                                EffectiveEngine.XRAY -> xrayEngine.healthCheck()
                                EffectiveEngine.TOR -> torEngine.healthCheck()
                                EffectiveEngine.WARP -> warpEngine.healthCheck()
                                EffectiveEngine.DPI -> dpiEngine.healthCheck()
                            }
                            if (ok) {
                                LogStore.log("watchdog", "Network changed, tunnel healthy")
                            } else {
                                LogStore.log("watchdog", "Network changed, tunnel dead")
                                scheduleReconnect(0)
                            }
                        }
                    }
                }
            })
        }
    }

    private fun startWatchdog() {
        watchdogJob?.cancel()
        if (!settings.value.autoReconnect) return
        watchdogJob = viewModelScope.launch {
            var failures = 0
            while (true) {
                delay(12_000)
                if (!wantConnected || engineState.value !is EngineState.Connected) break
                val ok = when (_effectiveEngine.value) {
                    EffectiveEngine.XRAY -> xrayEngine.healthCheck()
                    EffectiveEngine.TOR -> torEngine.healthCheck()
                    EffectiveEngine.WARP -> warpEngine.healthCheck()
                    EffectiveEngine.DPI -> dpiEngine.healthCheck()
                }
                if (ok) {
                    failures = 0
                } else {
                    failures++
                    LogStore.log("watchdog", "Health check failed ($failures)")
                    if (failures >= 2) {
                        scheduleReconnect(0)
                        break
                    }
                }
            }
        }
    }

    private fun stopWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
    }

    private fun scheduleReconnect(delayMs: Long) {
        if (reconnectJob?.isActive == true) return
        reconnectJob = viewModelScope.launch {
            if (delayMs > 0) delay(delayMs)
            var backoff = 1_000L
            var attempt = 0
            while (ReconnectPolicy.shouldReconnect(
                    wantConnected, settings.value.autoReconnect,
                    attempt, MAX_RECONNECT_ATTEMPTS
                )
            ) {
                attempt++
                LogStore.log("watchdog", "Reconnect attempt $attempt/$MAX_RECONNECT_ATTEMPTS")
                sessionMutex.withLock {
                    if (!wantConnected) return@withLock
                    runCatching { engine.disconnect() }
                    delay(500)
                    if (!wantConnected) return@withLock
                    refreshEffectiveEngine()
                    runCatching { engine.connect(settings.value) }
                }
                if (engineState.value is EngineState.Connected) break
                if (!wantConnected) break
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(6_000)
            }
            if (wantConnected && engineState.value !is EngineState.Connected) {
                wantConnected = false
                LogStore.log("watchdog", "Reconnect gave up after $attempt attempt(s)")
                _notice.value = "چند بار تلاش کرد نشد؛ دیگه ولش کرد. خودت دوباره بزن."
            }
        }
    }

    fun runSpeedTest() {
        if (_speedTesting.value || engineState.value !is EngineState.Connected) return
        _speedTesting.value = true
        viewModelScope.launch {
            val port = when (_effectiveEngine.value) {
                EffectiveEngine.XRAY, EffectiveEngine.WARP -> settings.value.socksPort
                EffectiveEngine.TOR -> TorEngine.SOCKS_PORT
                EffectiveEngine.DPI -> DpiEngine.SOCKS_PORT
            }
            val result = runCatching { SpeedTest.downloadMbps(port) }.getOrNull()
            _speedMbps.value = result
            _speedTesting.value = false
            LogStore.log("speed", "Speed test: ${result?.let { "%.1f Mbps".format(it) } ?: "failed"}")
            if (result == null) _notice.value = "تست سرعت نشد؛ اتصال رو چک کن."
        }
    }

    private fun manualDisconnect() {
        val session = ++sessionGen
        wantConnected = false
        val pendingConnect = connectJob
        connectJob = null
        combinedJob = null
        _combinedStep.value = null
        reconnectJob?.cancel()
        reconnectJob = null
        stopWatchdog()
        stopStats()
        _engineState.value = EngineState.Disconnecting
        val previousDisconnect = disconnectJob
        disconnectJob = viewModelScope.launch {
            previousDisconnect?.join()
            withContext(Dispatchers.IO) {
                runCatching { xrayEngine.requestCancel() }
                runCatching { torEngine.requestCancel() }
                runCatching { warpEngine.requestCancel() }
                runCatching { dpiEngine.requestCancel() }
            }
            pendingConnect?.cancel()
            val serialized = withTimeoutOrNull(10_000) {
                sessionMutex.withLock {
                    withTimeoutOrNull(3_000) { pendingConnect?.join() }
                    disconnectAllEngines()
                    AlkaVpnService.stop(getApplication())
                }
            }
            if (serialized == null) {
                LogStore.log("app", "Disconnect forced after timeout")
                disconnectAllEngines()
                AlkaVpnService.stop(getApplication())
            }
            if (session == sessionGen) {
                _combinedStep.value = null
                _engineState.value = EngineState.Disconnected
            }
        }
    }

    private suspend fun disconnectAllEngines() {
        withTimeoutOrNull(8_000) { runCatching { xrayEngine.disconnect() } }
        withTimeoutOrNull(8_000) { runCatching { torEngine.disconnect() } }
        withTimeoutOrNull(8_000) { runCatching { warpEngine.disconnect() } }
        withTimeoutOrNull(8_000) { runCatching { dpiEngine.disconnect() } }
    }

    fun onConnectTap() {
        when (engineState.value) {
            is EngineState.Connected -> manualDisconnect()

            EngineState.Connecting -> {
                LogStore.log("app", "User cancelled connect attempt")
                manualDisconnect()
            }
            EngineState.Disconnecting -> startConnect()
            else -> startConnect()
        }
    }

    private fun startConnect() {
        val session = ++sessionGen
        wantConnected = true
        _speedMbps.value = null
        _errorMessage.value = null
        _engineState.value = EngineState.Connecting
        refreshEffectiveEngine()
        val pendingDisconnect = disconnectJob
        if (settings.value.combinedMode) {
            combinedJob = viewModelScope.launch {
                pendingDisconnect?.join()
                sessionMutex.withLock {
                    if (session != sessionGen || !wantConnected) return@withLock
                    connectCombined(session)
                }
            }
            connectJob = combinedJob
        } else {
            connectJob = viewModelScope.launch {
                pendingDisconnect?.join()
                sessionMutex.withLock {
                    if (session != sessionGen || !wantConnected) return@withLock
                    refreshEffectiveEngine()
                    engine.connect(settings.value)
                }
            }
        }
    }

    private data class CombinedStep(
        val label: String,
        val effective: EffectiveEngine,
        val settings: AppSettings
    )

    private suspend fun connectCombined(session: Int) {
        val base = settings.value
        val selected = profileStore.selected()
        val selectedPing = selected?.let { _pingResults.value[it.id] }
        val configEarly = selected != null && selectedPing != null && selectedPing in 0..1500
        val steps = buildList {
            if (configEarly) {
                add(CombinedStep("کانفیگ", EffectiveEngine.XRAY, base))
            }
            add(
                CombinedStep(
                    "وارپ خودکار", EffectiveEngine.WARP,
                    base.copy(warpMode = WarpMode.AUTO)
                )
            )
            if (selected != null && !configEarly) {
                add(CombinedStep("کانفیگ", EffectiveEngine.XRAY, base))
            }
            add(
                CombinedStep(
                    "Tor با CDN", EffectiveEngine.TOR,
                    base.copy(torConnectMode = TorConnectMode.AUTO_CDN)
                )
            )
            add(
                CombinedStep(
                    "وارپ MASQUE", EffectiveEngine.WARP,
                    base.copy(warpMode = WarpMode.MASQUE)
                )
            )
            if (selected != null) {
                add(CombinedStep("کانفیگ دوباره", EffectiveEngine.XRAY, base))
            }
            add(
                CombinedStep(
                    "Tor Snowflake", EffectiveEngine.TOR,
                    base.copy(torConnectMode = TorConnectMode.SNOWFLAKE)
                )
            )
        }
        for ((index, step) in steps.withIndex()) {
            if (!wantConnected || session != sessionGen) return
            _combinedStep.value = step.label
            _effectiveEngine.value = step.effective
            _engineState.value = EngineState.Connecting
            LogStore.log("app", "Combined attempt ${index + 1}/${steps.size}: ${step.label}")
            runCatching { engine.connect(step.settings) }
            if (!wantConnected || session != sessionGen) return
            if (engine.state.value is EngineState.Connected) {
                _engineState.value = engine.state.value
                LogStore.log("app", "Combined connected via ${step.label}")
                return
            }
            runCatching { engine.disconnect() }
            _errorMessage.value = null
            if (index < steps.lastIndex) delay(250)
        }
        _combinedStep.value = null
        if (wantConnected && session == sessionGen) {
            wantConnected = false
            _engineState.value = EngineState.Disconnected
            _errorMessage.value =
                "همه روش‌ها رو امتحان کرد، هیچ‌کدوم وصل نشد. اینترنت رو چک کن."
        }
    }

    fun restartService() {
        when (engineState.value) {
            is EngineState.Connected, EngineState.Connecting -> {
                val session = ++sessionGen
                wantConnected = true
                reconnectJob?.cancel()
                LogStore.log("app", "Restart service requested")
                val pendingDisconnect = disconnectJob
                connectJob = viewModelScope.launch {
                    pendingDisconnect?.join()
                    withContext(Dispatchers.IO) {
                        runCatching { engine.requestCancel() }
                    }
                    sessionMutex.withLock {
                        if (session != sessionGen || !wantConnected) return@withLock
                        runCatching { engine.disconnect() }
                        delay(600)
                        refreshEffectiveEngine()
                        if (wantConnected && session == sessionGen) {
                            runCatching { engine.connect(settings.value) }
                        }
                    }
                }
            }
            else -> _notice.value = "اول وصل شو."
        }
    }

    fun dismissError() { _errorMessage.value = null }
    fun dismissNotice() { _notice.value = null }
    fun showNotice(message: String) { _notice.value = message }

    fun importLinks(text: String) {
        val parsed = LinkParser.parseMany(text)
        if (parsed.isEmpty()) {
            _notice.value = "لینک کانفیگ پیدا نشد."
            return
        }
        val added = addImportedProfiles(parsed)
        _notice.value = "$added کانفیگ اضافه شد ✅"
    }

    private fun addImportedProfiles(parsed: List<Profile>): Int {
        val added = profileStore.addAll(parsed)
        LogStore.log("xray", "Imported $added profile(s)")

        if (added > 0 && settings.value.engineMode == EngineMode.TOR) {
            settingsRepo.update { it.copy(engineMode = EngineMode.AUTO) }
        }
        refreshEffectiveEngine()
        return added
    }

    fun importScannedText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) {
            _notice.value = "این QR خالیه."
            return
        }
        if (LinkParser.parseMany(trimmed).isNotEmpty()) {
            importLinks(trimmed)
            return
        }
        val url = trimmed.lines().map { it.trim() }
            .firstOrNull { it.startsWith("http://", true) || it.startsWith("https://", true) }
        if (url != null) {
            val existing = subscriptions.value.firstOrNull { it.url == url }
            if (existing != null) {
                _notice.value = "این اشتراک رو داشتی؛ داره تازه‌اش می‌کنه…"
                updateSubscription(existing)
            } else {
                _notice.value = "اشتراک اضافه شد؛ داره کانفیگ‌ها رو می‌گیره…"
                addSubscription("اشتراک QR", url)
            }
            return
        }
        _notice.value = "تو این QR کانفیگی نیست."
    }

    fun importFileText(text: String) {
        val parsed = LinkParser.parseSubscriptionBody(text, "")
        if (parsed.isEmpty()) {
            _notice.value = "تو این فایل کانفیگی نیست."
            return
        }
        val added = addImportedProfiles(parsed)
        _notice.value = "$added کانفیگ از فایل اضافه شد ✅"
    }

    fun importFromUrl(url: String) {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", true) &&
            !trimmed.startsWith("https://", true)
        ) {
            _notice.value = "لینک درست نیست؛ باید با http شروع بشه."
            return
        }
        _notice.value = "داره دانلود می‌کنه…"
        viewModelScope.launch {
            try {
                val body = withContext(Dispatchers.IO) { fetchUrl(trimmed) }
                val parsed = LinkParser.parseSubscriptionBody(body, "")
                if (parsed.isEmpty()) {
                    _notice.value = "از این لینک کانفیگی درنیومد."
                } else {
                    val added = addImportedProfiles(parsed)
                    _notice.value = "$added کانفیگ از لینک اضافه شد ✅"
                }
            } catch (e: Exception) {
                LogStore.log("xray", "Import from URL failed: ${e.message}")
                _notice.value = "دانلود نشد: ${e.message ?: "خطای شبکه"}"
            }
        }
    }

    fun sortProfilesByName(list: List<Profile>): List<Profile> =
        list.sortedBy { it.name.lowercase() }

    fun selectProfile(id: String) {
        profileStore.select(id)
        if (settings.value.engineMode == EngineMode.TOR) {
            settingsRepo.update { it.copy(engineMode = EngineMode.AUTO) }
        }
        refreshEffectiveEngine()
    }

    fun updateProfile(profile: Profile) {
        profileStore.update(profile)
        _notice.value = "کانفیگ «${profile.name}» ذخیره شد ✅"
        refreshEffectiveEngine()
    }

    fun deleteProfile(id: String) {
        profileStore.delete(id)
        refreshEffectiveEngine()
    }

    fun deleteAllProfiles() {
        profileStore.deleteAll()
        refreshEffectiveEngine()
        _notice.value = "همه کانفیگ‌ها پاک شدن."
    }

    fun pingProfile(profile: Profile) {
        if (profile.id in _pinging.value) return
        _pinging.value = _pinging.value + profile.id
        val previous = _pingResults.value[profile.id]
        val timeoutSec = when {
            previous == null -> 5L
            previous >= 0 -> 3L
            else -> 3L
        }
        viewModelScope.launch {
            val result = pingSemaphore.withPermit {
                runCatching {
                    xrayEngine.measureProfileDelay(profile, timeoutSec)
                }.getOrDefault(-1L)
            }
            profileStore.recordRealPing(profile, result)
            _pinging.value = _pinging.value - profile.id
            LogStore.log("xray", "Ping ${profile.name}: ${if (result >= 0) "${result}ms" else "failed"}")
        }
    }

    fun pingAll() = pingGroup(ProfileTools.ALL_GROUPS)

    fun pingGroup(group: String) {
        val ordered = ProfileTools.pingOrder(
            ProfileTools.filterGroup(profiles.value, group),
            _pingResults.value,
            selectedProfileId.value
        )
        ordered.forEach { pingProfile(it) }
    }

    fun bestInGroup(group: String): Profile? = ProfileTools.bestByPing(
        ProfileTools.filterGroup(profiles.value, group),
        _pingResults.value
    )

    fun selectBestInGroup(group: String) {
        val best = bestInGroup(group)
        if (best == null) {
            _notice.value = "هنوز پینگ خوبی نداریم؛ اول «تست پینگ همه» رو بزن."
            return
        }
        selectProfile(best.id)
        _notice.value = "بهترین انتخاب شد: ${best.name} (${_pingResults.value[best.id]}ms) ✅"
    }

    fun tcpPingProfile(profile: Profile) {
        if (profile.id in _tcpPinging.value) return
        _tcpPinging.value = _tcpPinging.value + profile.id
        viewModelScope.launch {
            val result = tcpPingSemaphore.withPermit {
                TcpPing.measure(profile.address, profile.port)
            }
            profileStore.recordTcpPing(profile, result)
            _tcpPinging.value = _tcpPinging.value - profile.id
            LogStore.log(
                "xray",
                "TCPing ${profile.name}: ${if (result >= 0) "${result}ms" else "failed"}"
            )
        }
    }

    fun tcpPingGroup(group: String) =
        ProfileTools.filterGroup(profiles.value, group).forEach { tcpPingProfile(it) }

    fun deleteGroup(group: String) {
        val ids = ProfileTools.filterGroup(profiles.value, group).map { it.id }.toSet()
        profileStore.deleteMany(ids)
        refreshEffectiveEngine()
        _notice.value = "${ids.size} کانفیگ پاک شد."
    }

    fun removeDuplicates(group: String) {
        val ids = ProfileTools.duplicateIds(
            profiles.value, group, selectedProfileId.value
        ).toSet()
        if (ids.isEmpty()) {
            _notice.value = "تکراری نداری ✅"
            return
        }
        profileStore.deleteMany(ids)
        refreshEffectiveEngine()
        _notice.value = "${ids.size} تکراری پاک شد ✅"
    }

    fun invalidInGroup(group: String): List<Profile> =
        PingResults.invalidProfiles(
            ProfileTools.filterGroup(profiles.value, group),
            profileStore.pingResults.value
        )

    fun deleteProfiles(ids: Set<String>) {
        profileStore.deleteMany(ids)
        refreshEffectiveEngine()
        _notice.value = "${ids.size} کانفیگ پاک شد ✅"
    }

    fun exportGroupLinks(group: String): String =
        ProfileTools.filterGroup(profiles.value, group)
            .joinToString("\n") { it.toShareLink() }

    fun addSubscription(name: String, url: String) {
        val sub = Subscription(name = name.ifBlank { "اشتراک" }, url = url.trim())
        profileStore.addSubscription(sub)
        updateSubscription(sub)
    }

    fun updateSubscription(sub: Subscription) {
        viewModelScope.launch {
            runCatching { updateSubscriptionInternal(sub, silent = false) }
        }
    }

    private suspend fun updateSubscriptionInternal(sub: Subscription, silent: Boolean) {
        try {
            val body = withContext(Dispatchers.IO) { fetchUrl(sub.url) }
            val parsed = LinkParser.parseSubscriptionBody(body, sub.id)
            if (parsed.isEmpty()) {
                LogStore.log("xray", "Subscription ${sub.name}: no valid configs")
                if (!silent) _notice.value = "«${sub.name}» کانفیگی نداد."
            } else {
                profileStore.replaceSubscriptionProfiles(sub.id, parsed)
                LogStore.log("xray", "Subscription ${sub.name}: ${parsed.size} profile(s)")
                if (!silent) {
                    _notice.value = "«${sub.name}» تازه شد: ${parsed.size} کانفیگ ✅"
                }
                if (settings.value.engineMode == EngineMode.TOR) {
                    settingsRepo.update { it.copy(engineMode = EngineMode.AUTO) }
                }
                refreshEffectiveEngine()
            }
        } catch (e: Exception) {
            LogStore.log("xray", "Subscription update failed: ${e.message}")
            if (!silent) {
                _notice.value = "تازه نشد: ${e.message ?: "خطای شبکه"}"
            }
        }
    }

    fun updateAllSubscriptions() = subscriptions.value.forEach { updateSubscription(it) }

    fun deleteSubscription(id: String) {
        profileStore.deleteSubscription(id)
        refreshEffectiveEngine()
    }

    fun buildBackupJson(): String = BackupCodec.encode(
        links = profiles.value.map { it.toShareLink() },
        subscriptions = subscriptions.value,
        settings = settings.value
    )

    fun restoreBackup(json: String) {
        val backup = BackupCodec.parse(json)
        if (backup == null) {
            _notice.value = "این فایل بکاپ ALKANG نیست."
            return
        }
        if (backup.links.isEmpty() && backup.subscriptions.isEmpty() &&
            backup.settings == null
        ) {
            _notice.value = "تو بکاپ چیزی نیست."
            return
        }
        val parsed = LinkParser.parseMany(backup.links.joinToString("\n"))
        val addedProfiles = if (parsed.isEmpty()) 0 else addImportedProfiles(parsed)
        var addedSubs = 0
        backup.subscriptions.forEach { sub ->
            if (sub.url.isNotBlank() &&
                subscriptions.value.none { it.url == sub.url }
            ) {
                profileStore.addSubscription(
                    Subscription(name = sub.name.ifBlank { "اشتراک" }, url = sub.url)
                )
                addedSubs++
            }
        }
        val settingsApplied = backup.settings?.let {
            applyBackupSettings(it)
            true
        } ?: false
        LogStore.log(
            "xray",
            "Backup restored: $addedProfiles profile(s), $addedSubs subscription(s), " +
                "settings=$settingsApplied"
        )
        _notice.value = "برگشت ✅ $addedProfiles کانفیگ و $addedSubs اشتراک اضافه شد."
        refreshEffectiveEngine()
    }

    private fun applyBackupSettings(json: JSONObject) {
        updateSettings { s ->
            s.copy(
                engineMode = runCatching {
                    EngineMode.valueOf(json.optString("engineMode", s.engineMode.name))
                }.getOrDefault(s.engineMode),
                darkTheme = json.optBoolean("darkTheme", s.darkTheme),
                mtu = json.optInt("mtu", s.mtu).takeIf { it in 1280..1500 } ?: s.mtu,
                autoReconnect = json.optBoolean("autoReconnect", s.autoReconnect),
                keepVpnAfterClose = json.optBoolean("keepVpnAfterClose", s.keepVpnAfterClose),
                connectTimeoutSec = json.optInt("connectTimeoutSec", s.connectTimeoutSec)
                    .takeIf { it in 5..180 } ?: s.connectTimeoutSec,
                muxEnabled = json.optBoolean("muxEnabled", s.muxEnabled),
                sniffingEnabled = json.optBoolean("sniffingEnabled", s.sniffingEnabled),
                socksPort = json.optInt("socksPort", s.socksPort)
                    .takeIf { it in 1024..65535 } ?: s.socksPort,
                httpPort = json.optInt("httpPort", s.httpPort)
                    .takeIf { it in 1024..65535 } ?: s.httpPort,
                bypassLan = json.optBoolean("bypassLan", s.bypassLan),
                ipv6Enabled = json.optBoolean("ipv6Enabled", s.ipv6Enabled),
                allowInsecureOverride = json.optBoolean(
                    "allowInsecureOverride", s.allowInsecureOverride
                ),
                autoUpdateSubs = json.optBoolean("autoUpdateSubs", s.autoUpdateSubs),
                routingDirectDomains = json.optString(
                    "routingDirectDomains", s.routingDirectDomains
                ),
                routingProxyDomains = json.optString(
                    "routingProxyDomains", s.routingProxyDomains
                ),
                routingBlockDomains = json.optString(
                    "routingBlockDomains", s.routingBlockDomains
                )
            )
        }
    }

    private fun fetchUrl(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("User-Agent", "ALKANG/3.2")
        try {
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${conn.responseCode}")
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun xrayCoreVersion(): String = xrayEngine.coreVersion()

    fun createWarpAccount() {
        if (_warpBusy.value) return
        _warpBusy.value = true
        viewModelScope.launch {
            val result = warpEngine.createNewAccount()
            _warpBusy.value = false
            _notice.value = if (result.isSuccess) {
                "حساب وارپ ساخته شد ✅"
            } else {
                "حساب وارپ ساخته نشد؛ اینترنت رو چک کن."
            }
        }
    }

    fun deleteWarpAccount() {
        if (_warpBusy.value) return
        _warpBusy.value = true
        viewModelScope.launch {
            warpEngine.deleteAccount()
            _warpBusy.value = false
            _notice.value = "حساب وارپ پاک شد."
        }
    }

    private fun startStats(sinceEpochMs: Long) {
        statsJob?.cancel()
        statsJob = viewModelScope.launch {
            var lastRx = NetworkMonitor.totalRxBytes()
            var lastTx = NetworkMonitor.totalTxBytes()
            var lastTime = System.currentTimeMillis()
            while (true) {
                delay(1000)
                _durationSec.value = (System.currentTimeMillis() - sinceEpochMs) / 1000
                val now = System.currentTimeMillis()
                val rx = NetworkMonitor.totalRxBytes()
                val tx = NetworkMonitor.totalTxBytes()
                val elapsed = (now - lastTime).coerceAtLeast(1)
                if (rx >= 0 && lastRx >= 0) _downSpeed.value = (rx - lastRx) * 1000 / elapsed
                if (tx >= 0 && lastTx >= 0) _upSpeed.value = (tx - lastTx) * 1000 / elapsed
                lastRx = rx; lastTx = tx; lastTime = now
            }
        }
    }

    class SharedEngines(app: Application) {
        val profileStore = ProfileStore(app)
        val torEngine = TorEngine(app)
        val xrayEngine = XrayEngine(app, profileStore)
        val warpStore = WarpStore(app)
        val warpEngine = WarpEngine(app, warpStore)
        val dpiEngine = DpiEngine(app)
    }

    companion object {
        const val MAX_RECONNECT_ATTEMPTS = 5

        @Volatile
        private var shared: SharedEngines? = null

        fun obtainSharedEngines(app: Application): SharedEngines =
            shared ?: synchronized(this) {
                shared ?: SharedEngines(app).also { shared = it }
            }
    }

    private fun stopStats() {
        statsJob?.cancel()
        _durationSec.value = 0
        _downSpeed.value = null
        _upSpeed.value = null
    }
}

data class ParsedBackup(
    val links: List<String>,
    val subscriptions: List<Subscription>,
    val settings: JSONObject?
)

object BackupCodec {
    const val BACKUP_VERSION = 1

    fun encode(
        links: List<String>,
        subscriptions: List<Subscription>,
        settings: AppSettings,
        exportedAtEpochMs: Long = System.currentTimeMillis()
    ): String {
        val root = JSONObject()
        root.put("app", "ALKANG")
        root.put("version", BACKUP_VERSION)
        root.put("exportedAt", exportedAtEpochMs)
        root.put("configs", JSONArray(links))
        root.put(
            "subscriptions",
            JSONArray().apply {
                subscriptions.forEach { sub ->
                    put(JSONObject().put("name", sub.name).put("url", sub.url))
                }
            }
        )
        root.put(
            "settings",
            JSONObject().apply {
                put("engineMode", settings.engineMode.name)
                put("darkTheme", settings.darkTheme)
                put("mtu", settings.mtu)
                put("autoReconnect", settings.autoReconnect)
                put("keepVpnAfterClose", settings.keepVpnAfterClose)
                put("connectTimeoutSec", settings.connectTimeoutSec)
                put("muxEnabled", settings.muxEnabled)
                put("sniffingEnabled", settings.sniffingEnabled)
                put("socksPort", settings.socksPort)
                put("httpPort", settings.httpPort)
                put("bypassLan", settings.bypassLan)
                put("ipv6Enabled", settings.ipv6Enabled)
                put("allowInsecureOverride", settings.allowInsecureOverride)
                put("autoUpdateSubs", settings.autoUpdateSubs)
                put("routingDirectDomains", settings.routingDirectDomains)
                put("routingProxyDomains", settings.routingProxyDomains)
                put("routingBlockDomains", settings.routingBlockDomains)
            }
        )
        return root.toString(2)
    }

    fun parse(json: String): ParsedBackup? {
        val root = runCatching { JSONObject(json.trim()) }.getOrNull() ?: return null
        val configs = root.optJSONArray("configs")
        val subs = root.optJSONArray("subscriptions")
        val settings = root.optJSONObject("settings")
        if (configs == null && subs == null && settings == null) return null
        val links = mutableListOf<String>()
        if (configs != null) {
            for (i in 0 until configs.length()) {
                configs.optString(i).trim().takeIf { it.isNotEmpty() }
                    ?.let { links += it }
            }
        }
        val subscriptions = mutableListOf<Subscription>()
        if (subs != null) {
            for (i in 0 until subs.length()) {
                val item = subs.optJSONObject(i) ?: continue
                val url = item.optString("url").trim()
                if (url.isEmpty()) continue
                subscriptions += Subscription(
                    name = item.optString("name", "اشتراک").ifBlank { "اشتراک" },
                    url = url
                )
            }
        }
        return ParsedBackup(links, subscriptions, settings)
    }

}
