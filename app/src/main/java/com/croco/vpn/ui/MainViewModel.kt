package com.croco.vpn.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.croco.vpn.data.LogStore
import com.croco.vpn.engine.EngineState
import com.croco.vpn.engine.PsiphonEngine
import com.croco.vpn.engine.VpnEngine
import com.croco.vpn.monitor.NetworkMonitor
import com.croco.vpn.settings.AppSettings
import com.croco.vpn.settings.SettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val settingsRepo = SettingsRepository(app)
    val settings: StateFlow<AppSettings> = settingsRepo.settings

    val engine: VpnEngine = PsiphonEngine(app)
    val engineState: StateFlow<EngineState> = engine.state
    val logs: StateFlow<List<String>> = LogStore.entries

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _durationSec = MutableStateFlow(0L)
    val durationSec: StateFlow<Long> = _durationSec.asStateFlow()

    private val _downSpeed = MutableStateFlow<Long?>(null)
    val downSpeed: StateFlow<Long?> = _downSpeed.asStateFlow()
    private val _upSpeed = MutableStateFlow<Long?>(null)
    val upSpeed: StateFlow<Long?> = _upSpeed.asStateFlow()

    private var statsJob: Job? = null

    init {
        LogStore.log("app", "CROCO VPN started")
        viewModelScope.launch {
            engineState.collect { state ->
                when (state) {
                    is EngineState.Error -> _errorMessage.value = state.reason
                    is EngineState.Connected -> startStats(state.sinceEpochMs)
                    EngineState.Disconnected -> stopStats()
                    else -> Unit
                }
            }
        }
    }

    fun onConnectTap() {
        when (engineState.value) {
            is EngineState.Connected -> viewModelScope.launch { engine.disconnect() }
            EngineState.Connecting, EngineState.Disconnecting -> Unit // prevent double-tap races
            else -> viewModelScope.launch { engine.connect(settings.value) }
        }
    }

    fun dismissError() { _errorMessage.value = null }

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
