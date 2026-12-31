package com.alka.vpn.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.alka.vpn.data.LogStore
import com.alka.vpn.engine.EngineState
import com.alka.vpn.engine.PsiphonEngine
import com.alka.vpn.engine.TorEngine
import com.alka.vpn.engine.VpnEngine
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.alka.vpn.engine.SpeedTest
import com.alka.vpn.engine.XrayEngine
import com.alka.vpn.xray.XrayConfig
import java.net.InetSocketAddress
import java.net.Socket
import com.alka.vpn.monitor.NetworkMonitor
import com.alka.vpn.settings.AppSettings
import com.alka.vpn.settings.EngineType
import com.alka.vpn.settings.SettingsRepository
import com.alka.vpn.xray.LinkParser
import com.alka.vpn.xray.Profile
import com.alka.vpn.xray.ProfileStore
import com.alka.vpn.xray.Subscription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val settingsRepo = SettingsRepository(app)
    val settings: StateFlow<AppSettings> = settingsRepo.settings

    val profileStore = ProfileStore(app)
    val profiles: StateFlow<List<Profile>> = profileStore.profiles
    val subscriptions: StateFlow<List<Subscription>> = profileStore.subscriptions
    val selectedProfileId: StateFlow<String?> = profileStore.selectedId

    private val torEngine: VpnEngine = TorEngine(app)
    private val xrayEngine = XrayEngine(app, profileStore)
    private val psiphonEngine: VpnEngine = PsiphonEngine(app)

    val engine: VpnEngine
        get() = when (settings.value.engine) {
            EngineType.TOR -> torEngine
            EngineType.XRAY -> xrayEngine
            EngineType.PSIPHON -> psiphonEngine
        }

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

    /** Real measured delay per profile id (ms); -1 = failed. */
    private val _pingResults = MutableStateFlow<Map<String, Long>>(emptyMap())
    val pingResults: StateFlow<Map<String, Long>> = _pingResults.asStateFlow()
    private val _pinging = MutableStateFlow<Set<String>>(emptySet())
    val pinging: StateFlow<Set<String>> = _pinging.asStateFlow()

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
        LogStore.log("app", "ALKANG started")
        viewModelScope.launch {
            torEngine.state.collect { if (settings.value.engine == EngineType.TOR) _engineState.value = it }
        }
        viewModelScope.launch {
            xrayEngine.state.collect { if (settings.value.engine == EngineType.XRAY) _engineState.value = it }
        }
        viewModelScope.launch {
            psiphonEngine.state.collect { if (settings.value.engine == EngineType.PSIPHON) _engineState.value = it }
        }
        viewModelScope.launch {
            settings.collect { _engineState.value = engine.state.value }
        }
        viewModelScope.launch {
            engineState.collect { state ->
                when (state) {
                    is EngineState.Error -> _errorMessage.value = state.reason
                    is EngineState.Connected -> { startStats(state.sinceEpochMs); startWatchdog() }
                    EngineState.Disconnected -> { stopStats(); stopWatchdog() }
                    else -> Unit
                }
            }
        }
        registerNetworkCallback(app)
    }

    private fun registerNetworkCallback(app: Application) {
        runCatching {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (wantConnected && settings.value.autoReconnect &&
                        engineState.value is EngineState.Connected
                    ) {
                        LogStore.log("watchdog", "Network changed, scheduling reconnect")
                        scheduleReconnect(2_000)
                    }
                }
            })
        }
    }

    /** No-disconnect watchdog: health-check the local SOCKS port, auto-reconnect. */
    private fun startWatchdog() {
        watchdogJob?.cancel()
        if (!settings.value.autoReconnect) return
        watchdogJob = viewModelScope.launch {
            var failures = 0
            while (true) {
                delay(25_000)
                if (!wantConnected || engineState.value !is EngineState.Connected) break
                val port = when (settings.value.engine) {
                    EngineType.XRAY -> XrayConfig.SOCKS_PORT
                    EngineType.TOR -> 9050
                    EngineType.PSIPHON -> -1
                }
                if (port <= 0) break
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 3_000) }
                        true
                    }.getOrDefault(false)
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
            var backoff = 2_000L
            while (wantConnected && settings.value.autoReconnect) {
                LogStore.log("watchdog", "Reconnecting…")
                runCatching { engine.disconnect() }
                delay(500)
                runCatching { engine.connect(settings.value) }
                if (engineState.value is EngineState.Connected) break
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(30_000)
            }
        }
    }

    fun runSpeedTest() {
        if (_speedTesting.value || engineState.value !is EngineState.Connected) return
        _speedTesting.value = true
        viewModelScope.launch {
            val port = when (settings.value.engine) {
                EngineType.XRAY -> XrayConfig.SOCKS_PORT
                EngineType.TOR -> 9050
                EngineType.PSIPHON -> -1
            }
            val result = if (port > 0) {
                runCatching { SpeedTest.downloadMbps(port) }.getOrNull()
            } else null
            _speedMbps.value = result
            _speedTesting.value = false
            LogStore.log("speed", "Speed test: ${result?.let { "%.1f Mbps".format(it) } ?: "failed"}")
            if (result == null) _notice.value = "تست سرعت ناموفق بود؛ اتصال رو چک کن."
        }
    }

    fun onConnectTap() {
        when (engineState.value) {
            is EngineState.Connected -> {
                wantConnected = false
                reconnectJob?.cancel()
                viewModelScope.launch { engine.disconnect() }
            }
            EngineState.Connecting, EngineState.Disconnecting -> Unit
            else -> {
                wantConnected = true
                _speedMbps.value = null
                viewModelScope.launch { engine.connect(settings.value) }
            }
        }
    }

    fun dismissError() { _errorMessage.value = null }
    fun dismissNotice() { _notice.value = null }

    // --- Xray profiles --------------------------------------------------------

    fun importLinks(text: String) {
        val parsed = LinkParser.parseMany(text)
        if (parsed.isEmpty()) {
            _notice.value = "لینک معتبری پیدا نشد. لینک باید با vless:// یا vmess:// یا trojan:// یا ss:// شروع بشه."
            return
        }
        val added = profileStore.addAll(parsed)
        LogStore.log("xray", "Imported $added profile(s)")
        _notice.value = "$added کانفیگ اضافه شد ✅"
        if (settings.value.engine != EngineType.XRAY) {
            settingsRepo.update { it.copy(engine = EngineType.XRAY) }
        }
    }

    fun selectProfile(id: String) {
        profileStore.select(id)
        if (settings.value.engine != EngineType.XRAY) {
            settingsRepo.update { it.copy(engine = EngineType.XRAY) }
        }
    }

    fun deleteProfile(id: String) = profileStore.delete(id)

    fun pingProfile(profile: Profile) {
        if (profile.id in _pinging.value) return
        _pinging.value = _pinging.value + profile.id
        viewModelScope.launch {
            val result = runCatching {
                xrayEngine.measureProfileDelay(profile, settings.value)
            }.getOrDefault(-1L)
            _pingResults.value = _pingResults.value + (profile.id to result)
            _pinging.value = _pinging.value - profile.id
            LogStore.log("xray", "Ping ${profile.name}: ${if (result >= 0) "${result}ms" else "failed"}")
        }
    }

    fun pingAll() = profiles.value.forEach { pingProfile(it) }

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
                }
            } catch (e: Exception) {
                LogStore.log("xray", "Subscription update failed: ${e.message}")
                _notice.value = "به‌روزرسانی اشتراک ناموفق بود: ${e.message ?: "خطای شبکه"}"
            }
        }
    }

    fun deleteSubscription(id: String) = profileStore.deleteSubscription(id)

    private fun fetchUrl(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("User-Agent", "ALKANG/2.0")
        try {
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${conn.responseCode}")
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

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

    private fun stopStats() {
        statsJob?.cancel()
        _durationSec.value = 0
        _downSpeed.value = null
        _upSpeed.value = null
    }
}
