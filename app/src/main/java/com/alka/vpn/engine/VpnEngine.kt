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

    val flagEmoji: String get() = ExitLocation.flagEmoji(countryCode)
}

sealed interface EngineState {
    data object Disconnected : EngineState
    data object Connecting : EngineState
    data class Connected(val server: ServerInfo?, val sinceEpochMs: Long) : EngineState
    data object Disconnecting : EngineState
    data class Error(val reason: String) : EngineState
}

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

    fun isConfigured(): Boolean
    suspend fun connect(settings: AppSettings)
    suspend fun disconnect()
    fun requestCancel()
}
