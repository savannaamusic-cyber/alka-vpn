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
import com.alka.vpn.engine.TorEngine
import com.alka.vpn.engine.VpnEngine
import com.alka.vpn.engine.XrayEngine
import com.alka.vpn.monitor.NetworkMonitor
import com.alka.vpn.settings.AppSettings
import com.alka.vpn.settings.EffectiveEngine
import com.alka.vpn.settings.EngineMode
import com.alka.vpn.settings.EngineResolver
import com.alka.vpn.settings.SettingsRepository
import com.alka.vpn.xray.LinkParser
import com.alka.vpn.xray.Profile
import com.alka.vpn.xray.ProfileStore
import com.alka.vpn.xray.ProfileTools
import com.alka.vpn.xray.Subscription
import com.alka.vpn.xray.XrayConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * ALKANG 3.2 view model.
 *
 * Engine logic: V2Ray when a config is selected; when there is no V2Ray
 * config (none imported or none selected) it auto-switches to Tor (free).
 * Manual Tor / V2Ray choice lives in Settings (EngineMode).
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {
    val settingsRepo = SettingsRepository(app)
    val settings: StateFlow<AppSettings> = settingsRepo.settings

    val profileStore = ProfileStore(app)
    val profiles: StateFlow<List<Profile>> = profileStore.profiles
    val subscriptions: StateFlow<List<Subscription>> = profileStore.subscriptions
    val selectedProfileId: StateFlow<String?> = profileStore.selectedId

    private val torEngine = TorEngine(app)
    private val xrayEngine = XrayEngine(app, profileStore)

    /** Engine that will actually run right now (auto-Tor aware). */
    private val _effectiveEngine = MutableStateFlow(EffectiveEngine.TOR)
    val effectiveEngine: StateFlow<EffectiveEngine> = _effectiveEngine.asStateFlow()

    /** True when Tor is chosen automatically because no config exists. */
    private val _autoTor = MutableStateFlow(true)
    val autoTor: StateFlow<Boolean> = _autoTor.asStateFlow()

    val engine: VpnEngine
        get() = if (_effectiveEngine.value == EffectiveEngine.XRAY) xrayEngine else torEngine

    private val _engineState = MutableStateFlow<EngineState>(EngineState.Disconnected)
    val engineState: StateFlow<EngineState> = _engineState.asStateFlow()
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

    /**
     * Real measured delay per profile id (ms); -1 = failed. Persisted in
     * [ProfileStore], so results survive restarts, page/group switches
     * and sorting; this flow just mirrors the stored entries.
     */
    private val _pingResults = MutableStateFlow<Map<String, Long>>(
        profileStore.pingResults.value.mapNotNull { (id, e) ->
            e.realMs?.let { id to it }
        }.toMap()
    )
    val pingResults: StateFlow<Map<String, Long>> = _pingResults.asStateFlow()
    private val _pinging = MutableStateFlow<Set<String>>(emptySet())
    val pinging: StateFlow<Set<String>> = _pinging.asStateFlow()

    /** TCPing results per profile id (ms); -1 = port did not answer. Persisted like [pingResults]. */
    private val _tcpPingResults = MutableStateFlow<Map<String, Long>>(
        profileStore.pingResults.value.mapNotNull { (id, e) ->
            e.tcpMs?.let { id to it }
        }.toMap()
    )
    val tcpPingResults: StateFlow<Map<String, Long>> = _tcpPingResults.asStateFlow()
    private val _tcpPinging = MutableStateFlow<Set<String>>(emptySet())
    val tcpPinging: StateFlow<Set<String>> = _tcpPinging.asStateFlow()
    private val pingSemaphore = Semaphore(4)

    private var statsJob: Job? = null

    private val _speedMbps = MutableStateFlow<Double?>(null)
    val speedMbps: StateFlow<Double?> = _speedMbps.asStateFlow()
    private val _speedTesting = MutableStateFlow(false)
    val speedTesting: StateFlow<Boolean> = _speedTesting.asStateFlow()

    /** User intent: true after pressing connect, false after manual disconnect. */
    @Volatile private var wantConnected = false
    private var watchdogJob: Job? = null
    private var reconnectJob: Job? = null

    init {
        LogStore.log("app", "ALKANG 3.2.2 started")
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
        // Notification «قطع اتصال» action + system revoke land here.
        // Always handle it (return true): manual disconnect wins even if
        // UI state desynced from a still-live tunnel.
        AlkaVpnService.onDisconnectRequest = {
            manualDisconnect()
            true
        }
        // Effective engine follows settings + selected profile.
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
            xrayEngine.state.collect {
                if (_effectiveEngine.value == EffectiveEngine.XRAY) _engineState.value = it
            }
        }
        viewModelScope.launch {
            engineState.collect { state ->
                when (state) {
                    is EngineState.Error -> {
                        _errorMessage.value = state.reason
                        stopStats(); stopWatchdog()
                    }
                    is EngineState.Connected -> { startStats(state.sinceEpochMs); startWatchdog() }
                    EngineState.Disconnected -> { stopStats(); stopWatchdog() }
                    else -> Unit
                }
            }
        }
        refreshEffectiveEngine()
        registerNetworkCallback(app)
    }

    override fun onCleared() {
        AlkaVpnService.onDisconnectRequest = null
        super.onCleared()
    }

    private fun refreshEffectiveEngine() {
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

    /**
     * True when some VPN transport is up while ALKANG itself is not
     * connected/connecting — i.e. another app's VPN. We never kill it
     * silently; the UI asks the user first.
     */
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
        settingsRepo.update { it.copy(engineMode = mode) }
        refreshEffectiveEngine()
    }

    fun setDarkTheme(dark: Boolean) {
        settingsRepo.update { it.copy(darkTheme = dark) }
    }

    private fun registerNetworkCallback(app: Application) {
        runCatching {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    // Never tear down a healthy tunnel just because the
                    // network changed: check real health first, reconnect
                    // only when the tunnel is actually dead.
                    if (wantConnected && settings.value.autoReconnect &&
                        engineState.value is EngineState.Connected
                    ) {
                        viewModelScope.launch {
                            delay(3_000)
                            if (!wantConnected ||
                                engineState.value !is EngineState.Connected
                            ) return@launch
                            val ok = when (_effectiveEngine.value) {
                                EffectiveEngine.XRAY -> xrayEngine.healthCheck()
                                EffectiveEngine.TOR -> torEngine.healthCheck()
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

    /** No-disconnect watchdog: real engine health check, auto-reconnect. */
    private fun startWatchdog() {
        watchdogJob?.cancel()
        if (!settings.value.autoReconnect) return
        watchdogJob = viewModelScope.launch {
            var failures = 0
            while (true) {
                delay(25_000)
                if (!wantConnected || engineState.value !is EngineState.Connected) break
                val ok = when (_effectiveEngine.value) {
                    EffectiveEngine.XRAY -> xrayEngine.healthCheck()
                    EffectiveEngine.TOR -> torEngine.healthCheck()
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

    /**
     * Bounded auto-reconnect: at most [MAX_RECONNECT_ATTEMPTS] tries with
     * backoff, then it stops and tells the user instead of retrying forever.
     */
    private fun scheduleReconnect(delayMs: Long) {
        if (reconnectJob?.isActive == true) return
        reconnectJob = viewModelScope.launch {
            if (delayMs > 0) delay(delayMs)
            var backoff = 2_000L
            var attempt = 0
            while (ReconnectPolicy.shouldReconnect(
                    wantConnected, settings.value.autoReconnect,
                    attempt, MAX_RECONNECT_ATTEMPTS
                )
            ) {
                attempt++
                LogStore.log("watchdog", "Reconnect attempt $attempt/$MAX_RECONNECT_ATTEMPTS")
                runCatching { engine.disconnect() }
                delay(500)
                if (!wantConnected) break
                refreshEffectiveEngine()
                runCatching { engine.connect(settings.value) }
                if (engineState.value is EngineState.Connected) break
                if (!wantConnected) break
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(10_000)
            }
            if (wantConnected && engineState.value !is EngineState.Connected) {
                wantConnected = false
                LogStore.log("watchdog", "Reconnect gave up after $attempt attempt(s)")
                _notice.value = "اتصال چند بار تلاش شد ولی برقرار نشد؛ متوقف شد. " +
                    "اینترنت یا سرور رو چک کن و دستی وصل شو."
            }
        }
    }

    fun runSpeedTest() {
        if (_speedTesting.value || engineState.value !is EngineState.Connected) return
        _speedTesting.value = true
        viewModelScope.launch {
            val port = when (_effectiveEngine.value) {
                EffectiveEngine.XRAY -> XrayConfig.SOCKS_PORT
                EffectiveEngine.TOR -> TorEngine.SOCKS_PORT
            }
            val result = runCatching { SpeedTest.downloadMbps(port) }.getOrNull()
            _speedMbps.value = result
            _speedTesting.value = false
            LogStore.log("speed", "Speed test: ${result?.let { "%.1f Mbps".format(it) } ?: "failed"}")
            if (result == null) _notice.value = "تست سرعت ناموفق بود؛ اتصال رو چک کن."
        }
    }

    /**
     * Explicit manual disconnect (home button, notification action,
     * configs status bar): kills watchdog + reconnect first so nothing
     * brings the tunnel back, then disconnects BOTH engines so a desynced
     * effective-engine can never strand a live tunnel on the phone.
     */
    private fun manualDisconnect() {
        wantConnected = false
        reconnectJob?.cancel()
        reconnectJob = null
        stopWatchdog()
        viewModelScope.launch {
            runCatching { xrayEngine.disconnect() }
            runCatching { torEngine.disconnect() }
            _engineState.value = EngineState.Disconnected
        }
    }

    fun onConnectTap() {
        when (engineState.value) {
            is EngineState.Connected -> manualDisconnect()
            // Tapping while connecting cancels the attempt for real.
            EngineState.Connecting -> {
                LogStore.log("app", "User cancelled connect attempt")
                manualDisconnect()
            }
            EngineState.Disconnecting -> manualDisconnect()
            else -> {
                wantConnected = true
                _speedMbps.value = null
                _errorMessage.value = null
                refreshEffectiveEngine()
                viewModelScope.launch { engine.connect(settings.value) }
            }
        }
    }

    /** v2rayNG «راه‌اندازی مجدد خدمات»: restart tunnel with same config. */
    fun restartService() {
        when (engineState.value) {
            is EngineState.Connected, EngineState.Connecting -> {
                wantConnected = true
                reconnectJob?.cancel()
                LogStore.log("app", "Restart service requested")
                viewModelScope.launch {
                    runCatching { engine.disconnect() }
                    delay(600)
                    refreshEffectiveEngine()
                    if (wantConnected) runCatching { engine.connect(settings.value) }
                }
            }
            else -> _notice.value = "سرویس در حال اجرا نیست؛ اول وصل شو."
        }
    }

    fun dismissError() { _errorMessage.value = null }
    fun dismissNotice() { _notice.value = null }
    fun showNotice(message: String) { _notice.value = message }

    // --- Xray profiles (v2rayNG-style) -----------------------------------------

    fun importLinks(text: String) {
        val parsed = LinkParser.parseMany(text)
        if (parsed.isEmpty()) {
            _notice.value = "لینک معتبری پیدا نشد. لینک باید با vless:// یا vmess:// یا trojan:// یا ss:// شروع بشه."
            return
        }
        val added = profileStore.addAll(parsed)
        LogStore.log("xray", "Imported $added profile(s)")
        _notice.value = "$added کانفیگ اضافه شد ✅"
        // Importing a config switches to V2Ray.
        if (settings.value.engineMode == EngineMode.TOR) {
            settingsRepo.update { it.copy(engineMode = EngineMode.AUTO) }
        }
        refreshEffectiveEngine()
    }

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
        _notice.value = "همه کانفیگ‌ها حذف شدن؛ موتور خودکار روی Tor رفت."
    }

    fun pingProfile(profile: Profile) {
        if (profile.id in _pinging.value) return
        _pinging.value = _pinging.value + profile.id
        viewModelScope.launch {
            val result = pingSemaphore.withPermit {
                runCatching { xrayEngine.measureProfileDelay(profile) }.getOrDefault(-1L)
            }
            profileStore.recordRealPing(profile, result)
            _pinging.value = _pinging.value - profile.id
            LogStore.log("xray", "Ping ${profile.name}: ${if (result >= 0) "${result}ms" else "failed"}")
        }
    }

    fun pingAll() = profiles.value.forEach { pingProfile(it) }

    fun pingGroup(group: String) =
        ProfileTools.filterGroup(profiles.value, group).forEach { pingProfile(it) }

    // --- v2rayNG group tools ---------------------------------------------------

    fun tcpPingProfile(profile: Profile) {
        if (profile.id in _tcpPinging.value) return
        _tcpPinging.value = _tcpPinging.value + profile.id
        viewModelScope.launch {
            val result = pingSemaphore.withPermit {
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

    /** Delete every config in [group] (UI confirms first). */
    fun deleteGroup(group: String) {
        val ids = ProfileTools.filterGroup(profiles.value, group).map { it.id }.toSet()
        profileStore.deleteMany(ids)
        refreshEffectiveEngine()
        _notice.value = "${ids.size} کانفیگ حذف شد."
    }

    /** Remove duplicate configs inside [group]; reports how many went. */
    fun removeDuplicates(group: String) {
        val ids = ProfileTools.duplicateIds(
            profiles.value, group, selectedProfileId.value
        ).toSet()
        if (ids.isEmpty()) {
            _notice.value = "کانفیگ تکراری پیدا نشد ✅"
            return
        }
        profileStore.deleteMany(ids)
        refreshEffectiveEngine()
        _notice.value = "${ids.size} کانفیگ تکراری حذف شد ✅"
    }

    /**
     * «حذف کانفیگ‌های نامعتبر (ابتدا آزمایش)»: real-delay test every config
     * in [group] first, then hand the failed ones to [onResult] so the UI
     * can confirm before deleting.
     */
    fun testGroupForInvalid(group: String, onResult: (List<Profile>) -> Unit) {
        val targets = ProfileTools.filterGroup(profiles.value, group)
        if (targets.isEmpty()) {
            _notice.value = "کانفیگی در این گروه نیست."
            return
        }
        _notice.value = "در حال آزمایش ${targets.size} کانفیگ…"
        viewModelScope.launch {
            val failed = coroutineScope {
                targets.map { profile ->
                    async {
                        _pinging.value = _pinging.value + profile.id
                        val result = pingSemaphore.withPermit {
                            runCatching { xrayEngine.measureProfileDelay(profile) }
                                .getOrDefault(-1L)
                        }
                        profileStore.recordRealPing(profile, result)
                        _pinging.value = _pinging.value - profile.id
                        if (result < 0) profile else null
                    }
                }.awaitAll().filterNotNull()
            }
            LogStore.log("xray", "Invalid test: ${failed.size}/${targets.size} failed")
            onResult(failed)
        }
    }

    fun deleteProfiles(ids: Set<String>) {
        profileStore.deleteMany(ids)
        refreshEffectiveEngine()
        _notice.value = "${ids.size} کانفیگ حذف شد ✅"
    }

    /** All share links of [group], one per line (export to clipboard). */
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
            try {
                val body = withContext(Dispatchers.IO) { fetchUrl(sub.url) }
                val parsed = LinkParser.parseSubscriptionBody(body, sub.id)
                if (parsed.isEmpty()) {
                    _notice.value = "اشتراک «${sub.name}» کانفیگ معتبری نداشت."
                } else {
                    profileStore.replaceSubscriptionProfiles(sub.id, parsed)
                    LogStore.log("xray", "Subscription ${sub.name}: ${parsed.size} profile(s)")
                    _notice.value = "اشتراک «${sub.name}» به‌روز شد: ${parsed.size} کانفیگ ✅"
                    if (settings.value.engineMode == EngineMode.TOR) {
                        settingsRepo.update { it.copy(engineMode = EngineMode.AUTO) }
                    }
                    refreshEffectiveEngine()
                }
            } catch (e: Exception) {
                LogStore.log("xray", "Subscription update failed: ${e.message}")
                _notice.value = "به‌روزرسانی اشتراک ناموفق بود: ${e.message ?: "خطای شبکه"}"
            }
        }
    }

    fun updateAllSubscriptions() = subscriptions.value.forEach { updateSubscription(it) }

    fun deleteSubscription(id: String) {
        profileStore.deleteSubscription(id)
        refreshEffectiveEngine()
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

    // --- stats ----------------------------------------------------------------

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

    companion object {
        const val MAX_RECONNECT_ATTEMPTS = 3
    }

    private fun stopStats() {
        statsJob?.cancel()
        _durationSec.value = 0
        _downSpeed.value = null
        _upSpeed.value = null
    }
}
