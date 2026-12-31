package com.croco.vpn.engine

import com.croco.vpn.settings.AppSettings
import kotlinx.coroutines.flow.StateFlow

data class ServerInfo(
    val country: String,
    val name: String,
    val latencyMs: Long? = null
)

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

interface VpnEngine {
    val state: StateFlow<EngineState>
    /** True when the engine has everything it needs to attempt a tunnel. */
    fun isConfigured(): Boolean
    suspend fun connect(settings: AppSettings)
    suspend fun disconnect()
}
