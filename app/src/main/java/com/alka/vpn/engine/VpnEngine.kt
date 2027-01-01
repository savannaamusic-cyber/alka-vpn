package com.alka.vpn.engine

import com.alka.vpn.settings.AppSettings
import kotlinx.coroutines.flow.StateFlow

data class ServerInfo(
    val country: String,
    val name: String,
    val latencyMs: Long? = null,
    val city: String? = null,
    val countryCode: String? = null,
    val ip: String? = null,
    val isp: String? = null
) {
    /** Flag emoji for [countryCode], or empty when unknown. */
    val flagEmoji: String get() = ExitLocation.flagEmoji(countryCode)
}

/**
 * Real engine states. [Connected] may ONLY be emitted after the underlying
 * tunnel engine confirms an established tunnel — never optimistically.
 */
sealed interface EngineState {
    data object Disconnected : EngineState
    data object Connecting : EngineState
    data class Connected(val server: ServerInfo?, val sinceEpochMs: Long) : EngineState
    data object Disconnecting : EngineState
    data class Error(val reason: String) : EngineState
}

/**
 * Auto-reconnect gate. A manual disconnect (wantConnected=false) always
 * wins: the watchdog must never bring the tunnel back after the user
 * pressed disconnect, whatever the health checks say.
 */
object ReconnectPolicy {
    fun shouldReconnect(
        wantConnected: Boolean,
        autoReconnect: Boolean,
        attempt: Int,
        maxAttempts: Int
    ): Boolean = wantConnected && autoReconnect && attempt < maxAttempts
}

interface VpnEngine {
    val state: StateFlow<EngineState>
    /** True when the engine has everything it needs to attempt a tunnel. */
    fun isConfigured(): Boolean
    suspend fun connect(settings: AppSettings)
    suspend fun disconnect()
}
