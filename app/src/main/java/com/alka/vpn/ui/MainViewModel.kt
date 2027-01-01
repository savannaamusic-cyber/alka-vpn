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
import org.json.JSONArray
import org.json.JSONObject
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
        // «به‌روزرسانی خودکار اشتراک‌ها»: once per app open, in the
        // background; failures only land in the log, never a popup.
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

    /** Generic settings update for the advanced-settings UI. */
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settingsRepo.update(transform)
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
                EffectiveEngine.XRAY -> settings.value.socksPort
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
        val added = addImportedProfiles(parsed)
        _notice.value = "$added کانفیگ اضافه شد ✅"
    }

    /** Add parsed profiles and make sure V2Ray is usable right away. */
    private fun addImportedProfiles(parsed: List<Profile>): Int {
        val added = profileStore.addAll(parsed)
        LogStore.log("xray", "Imported $added profile(s)")
        // Importing a config switches to V2Ray.
        if (added > 0 && settings.value.engineMode == EngineMode.TOR) {
            settingsRepo.update { it.copy(engineMode = EngineMode.AUTO) }
        }
        refreshEffectiveEngine()
        return added
    }

    /**
     * QR scan / QR-image result, processed like a clipboard import:
     * config link(s) are imported directly; a bare http(s) URL is a
     * subscription and is added (or refreshed when already present).
     */
    fun importScannedText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank()) {
            _notice.value = "کد QR خالی بود؛ کانفیگی پیدا نشد."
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
                _notice.value = "این اشتراک از قبل هست؛ در حال به‌روزرسانی…"
                updateSubscription(existing)
            } else {
                _notice.value = "اشتراک از کد QR اضافه شد؛ در حال دریافت کانفیگ‌ها…"
                addSubscription("اشتراک QR", url)
            }
            return
        }
        _notice.value = "داخل کد QR لینک کانفیگ یا اشتراک معتبری نبود. " +
            "لینک باید با vless:// یا vmess:// یا trojan:// یا ss:// یا http شروع بشه."
    }

    /**
     * Import every config link inside a text file's content. Plain link
     * lines and base64 subscription bodies are both accepted.
     */
    fun importFileText(text: String) {
        val parsed = LinkParser.parseSubscriptionBody(text, "")
        if (parsed.isEmpty()) {
            _notice.value = "داخل فایل لینک کانفیگ معتبری پیدا نشد."
            return
        }
        val added = addImportedProfiles(parsed)
        _notice.value = "$added کانفیگ از فایل اضافه شد ✅"
    }

    /**
     * «ایمپورت از لینک»: download [url] (15s timeout, IO) and import
     * every config link inside it (plain or base64 body).
     */
    fun importFromUrl(url: String) {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", true) &&
            !trimmed.startsWith("https://", true)
        ) {
            _notice.value = "لینک معتبر نیست؛ باید با http:// یا https:// شروع بشه."
            return
        }
        _notice.value = "در حال دانلود کانفیگ‌ها از لینک…"
        viewModelScope.launch {
            try {
                val body = withContext(Dispatchers.IO) { fetchUrl(trimmed) }
                val parsed = LinkParser.parseSubscriptionBody(body, "")
                if (parsed.isEmpty()) {
                    _notice.value = "از این لینک کانفیگ معتبری درنیومد؛ " +
                        "مطمئن شو لینک مستقیم کانفیگ/اشتراکه."
                } else {
                    val added = addImportedProfiles(parsed)
                    _notice.value = "$added کانفیگ از لینک اضافه شد ✅"
                }
            } catch (e: Exception) {
                LogStore.log("xray", "Import from URL failed: ${e.message}")
                _notice.value = "دانلود از لینک ناموفق بود: ${e.message ?: "خطای شبکه"}"
            }
        }
    }

    /** «مرتب‌سازی بر اساس نام»: alphabetical, case-insensitive, stable. */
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
            runCatching { updateSubscriptionInternal(sub, silent = false) }
        }
    }

    /**
     * One subscription refresh. With [silent] (auto-update on app open)
     * failures are only logged, never shown as a popup.
     */
    private suspend fun updateSubscriptionInternal(sub: Subscription, silent: Boolean) {
        try {
            val body = withContext(Dispatchers.IO) { fetchUrl(sub.url) }
            val parsed = LinkParser.parseSubscriptionBody(body, sub.id)
            if (parsed.isEmpty()) {
                LogStore.log("xray", "Subscription ${sub.name}: no valid configs")
                if (!silent) _notice.value = "اشتراک «${sub.name}» کانفیگ معتبری نداشت."
            } else {
                profileStore.replaceSubscriptionProfiles(sub.id, parsed)
                LogStore.log("xray", "Subscription ${sub.name}: ${parsed.size} profile(s)")
                if (!silent) {
                    _notice.value = "اشتراک «${sub.name}» به‌روز شد: ${parsed.size} کانفیگ ✅"
                }
                if (settings.value.engineMode == EngineMode.TOR) {
                    settingsRepo.update { it.copy(engineMode = EngineMode.AUTO) }
                }
                refreshEffectiveEngine()
            }
        } catch (e: Exception) {
            LogStore.log("xray", "Subscription update failed: ${e.message}")
            if (!silent) {
                _notice.value = "به‌روزرسانی اشتراک ناموفق بود: ${e.message ?: "خطای شبکه"}"
            }
        }
    }

    fun updateAllSubscriptions() = subscriptions.value.forEach { updateSubscription(it) }

    fun deleteSubscription(id: String) {
        profileStore.deleteSubscription(id)
        refreshEffectiveEngine()
    }

    // --- Backup / restore -------------------------------------------------------

    /** JSON backup: every profile's share link + subscription URLs + main settings. */
    fun buildBackupJson(): String = BackupCodec.encode(
        links = profiles.value.map { it.toShareLink() },
        subscriptions = subscriptions.value,
        settings = settings.value
    )

    /**
     * Restore a backup by ADDING to what exists (nothing is deleted):
     * config links become manual profiles, missing subscriptions are
     * re-added (refresh them from the tools menu), main settings are
     * applied. Reports exactly what was added.
     */
    fun restoreBackup(json: String) {
        val backup = BackupCodec.parse(json)
        if (backup == null) {
            _notice.value = "فایل بکاپ معتبر نیست؛ فایل JSON بکاپ ALKANG رو انتخاب کن."
            return
        }
        if (backup.links.isEmpty() && backup.subscriptions.isEmpty() &&
            backup.settings == null
        ) {
            _notice.value = "داخل بکاپ چیزی برای بازیابی نبود."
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
        _notice.value = "بازیابی انجام شد ✅ $addedProfiles کانفیگ و $addedSubs اشتراک " +
            "اضافه شد" +
            (if (settingsApplied) " و تنظیمات اصلی اعمال شد." else ".") +
            (if (addedSubs > 0)
                " برای دریافت کانفیگ اشتراک‌ها، «به‌روزرسانی همه اشتراک‌ها» رو بزن."
            else "")
        refreshEffectiveEngine()
    }

    /** Apply the main settings stored in a backup; invalid values are ignored. */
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

/** Parsed ALKANG backup file (see [BackupCodec]). */
data class ParsedBackup(
    val links: List<String>,
    val subscriptions: List<Subscription>,
    val settings: JSONObject?
)

/**
 * Pure backup (de)serialization, unit-testable without Android:
 * `{app, version, exportedAt, configs:[share links],
 *   subscriptions:[{name,url}], settings:{...}}`.
 */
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

    /** Null when [json] is not a recognizable ALKANG backup. */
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
