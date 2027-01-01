package com.alka.vpn.engine

import android.content.Context
import com.alka.vpn.data.LogStore
import com.alka.vpn.settings.AppSettings
import com.tim.basevpn.connection.VpnServiceConnection
import com.tim.basevpn.state.ConnectionState
import com.tim.openvpn.configuration.OpenVPNConfig
import com.tim.openvpn.service.OpenVPNService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class OpenVpnEngine(
    context: Context,
    private val store: OvpnProfileStore
) : VpnEngine {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _state = MutableStateFlow<EngineState>(EngineState.Disconnected)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    @Volatile private var generation = 0
    @Volatile private var pendingProfile: OvpnProfile? = null
    @Volatile private var pendingUsername: String = ""
    @Volatile private var pendingPassword: String = ""
    private var locationJob: Job? = null

    private val connection = VpnServiceConnection(
        appContext,
        OpenVPNService::class.java,
        { connectionState -> onConnectionState(connectionState) },
        scope
    )

    override fun isConfigured(): Boolean = store.selected() != null

    fun setPendingCredentials(username: String, password: String) {
        pendingUsername = username
        pendingPassword = password
    }

    override suspend fun connect(settings: AppSettings) {
        val profile = store.selected()
        if (profile == null) {
            _state.value = EngineState.Error(
                "کانفیگ OpenVPN نداری. از تنظیمات ← OpenVPN یه فایل .ovpn اضافه کن."
            )
            return
        }
        val gen = ++generation
        pendingProfile = profile
        _state.value = EngineState.Connecting
        val username = pendingUsername.ifBlank { profile.username }
        val password = pendingPassword.ifBlank { profile.password }
        val finalConfig = OvpnConfig.withCredentials(profile.config, username, password)
        LogStore.log("openvpn", "Connecting ${profile.name} (${profile.remoteHost ?: "?"})")
        runCatching {
            connection.start(
                OpenVPNConfig(name = profile.name, configuration = finalConfig),
                emptySet(),
                "com.tim.notification.DefaultVpnServiceNotification"
            )
        }.onFailure {
            LogStore.log("openvpn", "Start failed: ${it.message}")
            if (gen == generation) {
                _state.value = EngineState.Error("OpenVPN شروع نشد. گزارش‌ها رو ببین.")
            }
            return
        }
        val timeoutMs = (settings.connectTimeoutSec.coerceIn(15, 120) * 1000L)
            .coerceAtLeast(45_000L)
        val result = withTimeoutOrNull(timeoutMs) {
            while (gen == generation &&
                _state.value is EngineState.Connecting
            ) {
                delay(300)
            }
            _state.value
        }
        if (gen != generation) return
        if (result == null || result is EngineState.Connecting) {
            LogStore.log("openvpn", "Connect timed out")
            runCatching { connection.stop() }
            _state.value = EngineState.Error(
                "OpenVPN وصل نشد؛ سرور جواب نداد یا رمز اشتباهه."
            )
        }
    }

    private fun onConnectionState(connectionState: ConnectionState) {
        LogStore.log("openvpn", "State: $connectionState")
        when (connectionState) {
            ConnectionState.CONNECTED -> {
                if (_state.value !is EngineState.Connected) {
                    val since = System.currentTimeMillis()
                    val profile = pendingProfile ?: store.selected()
                    _state.value = EngineState.Connected(
                        ServerInfo(
                            country = "",
                            name = profile?.name ?: "OpenVPN"
                        ),
                        since
                    )
                    enrichLocation(since, generation, profile?.name ?: "OpenVPN")
                }
            }
            ConnectionState.CONNECTING, ConnectionState.READYFORCONNECT -> {
                if (_state.value !is EngineState.Connected) {
                    _state.value = EngineState.Connecting
                }
            }
            ConnectionState.DISCONNECTING -> {
                if (_state.value is EngineState.Connected) {
                    _state.value = EngineState.Disconnecting
                }
            }
            ConnectionState.DISCONNECTED, ConnectionState.IDLE -> {
                locationJob?.cancel()
                if (_state.value is EngineState.Connecting) {
                    _state.value = EngineState.Error(
                        "OpenVPN وصل نشد؛ کانفیگ یا رمز رو چک کن."
                    )
                } else if (_state.value !is EngineState.Error) {
                    _state.value = EngineState.Disconnected
                }
            }
            ConnectionState.PERMISSION_NOT_GRANTED -> {
                _state.value = EngineState.Error("مجوز VPN رو ندادی؛ بدونش وصل نمی‌شه.")
            }
        }
    }

    private fun enrichLocation(since: Long, gen: Int, name: String) {
        locationJob?.cancel()
        locationJob = scope.launch {
            delay(800)
            val loc = ExitLocation.fetchDirect() ?: return@launch
            if (gen != generation) return@launch
            val current = _state.value as? EngineState.Connected ?: return@launch
            if (current.sinceEpochMs != since) return@launch
            _state.value = EngineState.Connected(
                ServerInfo(
                    country = loc.country ?: "",
                    name = name,
                    city = loc.city,
                    countryCode = loc.countryCode,
                    ip = loc.ip,
                    isp = loc.isp
                ),
                since
            )
            LogStore.log("openvpn", "Exit: ${loc.countryCode ?: "?"} ${loc.ip}")
        }
    }

    suspend fun healthCheck(): Boolean {
        if (_state.value !is EngineState.Connected) return false
        return ExitLocation.fetchDirect() != null
    }

    override suspend fun disconnect() {
        generation++
        locationJob?.cancel()
        pendingUsername = ""
        pendingPassword = ""
        if (_state.value is EngineState.Connected ||
            _state.value is EngineState.Connecting
        ) {
            _state.value = EngineState.Disconnecting
        }
        runCatching { connection.stop() }
            .onFailure { LogStore.log("openvpn", "Stop failed: ${it.message}") }
        runCatching { OpenVPNService.stopService(appContext) }
        delay(400)
        _state.value = EngineState.Disconnected
        LogStore.log("openvpn", "Disconnected")
    }
}
