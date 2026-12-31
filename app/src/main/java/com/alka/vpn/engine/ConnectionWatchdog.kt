package com.alka.vpn.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.alka.vpn.data.LogStore
import com.alka.vpn.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Auto-reconnect watchdog. UI/ViewModel wires it; this class owns no engine.
 *
 * While started: every [CHECK_INTERVAL_MS] it runs [healthCheck] (only when
 * [isConnected] and settings.autoReconnect). After 2 consecutive failures it
 * calls [reconnect] once, waiting a growing backoff (2s, 5s, 10s, 30s cap)
 * before each successive reconnect attempt. A passing health check resets
 * both counters. If the user disconnected in the meantime ([isConnected]
 * false at reconnect time), the reconnect is skipped — never fight the user.
 */
class ConnectionWatchdog(
    private val scope: CoroutineScope,
    private val isConnected: () -> Boolean,
    private val healthCheck: suspend () -> Boolean,
    private val reconnect: suspend () -> Unit,
    private val settingsProvider: () -> AppSettings
) {
    private var job: Job? = null

    val isRunning: Boolean get() = job?.isActive == true

    fun start() {
        if (isRunning) return
        job = scope.launch {
            var consecutiveFailures = 0
            var reconnectAttempts = 0
            while (isActive) {
                delay(CHECK_INTERVAL_MS)
                if (!settingsProvider().autoReconnect || !isConnected()) {
                    consecutiveFailures = 0
                    continue
                }
                val healthy = runCatching { healthCheck() }.getOrDefault(false)
                if (healthy) {
                    consecutiveFailures = 0
                    reconnectAttempts = 0
                    continue
                }
                consecutiveFailures++
                LogStore.log("watchdog", "Health check failed ($consecutiveFailures/$FAILURES_BEFORE_RECONNECT)")
                if (consecutiveFailures < FAILURES_BEFORE_RECONNECT) continue
                consecutiveFailures = 0
                val backoffMs = BACKOFF_MS[minOf(reconnectAttempts, BACKOFF_MS.lastIndex)]
                reconnectAttempts++
                LogStore.log("watchdog", "Reconnecting in ${backoffMs / 1000}s (attempt $reconnectAttempts)")
                delay(backoffMs)
                if (!isActive || !settingsProvider().autoReconnect || !isConnected()) continue
                runCatching { reconnect() }
                    .onFailure { LogStore.log("watchdog", "Reconnect failed: ${it.message}") }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    companion object {
        const val CHECK_INTERVAL_MS = 20_000L
        const val FAILURES_BEFORE_RECONNECT = 2
        val BACKOFF_MS = listOf(2_000L, 5_000L, 10_000L, 30_000L)

        /**
         * Registers a default-network callback; [onNetworkChanged] fires on
         * available/lost/capabilities changes so the UI can trigger an early
         * health check or reconnect. Returns an unregister lambda.
         */
        fun registerNetworkCallback(
            context: Context,
            onNetworkChanged: () -> Unit
        ): () -> Unit {
            val manager = context.applicationContext
                .getSystemService(ConnectivityManager::class.java)
                ?: return {}
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = onNetworkChanged()
                override fun onLost(network: Network) = onNetworkChanged()
                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities
                ) = onNetworkChanged()
            }
            manager.registerDefaultNetworkCallback(callback)
            return { runCatching { manager.unregisterNetworkCallback(callback) } }
        }

        /** Alias matching the short name used in wiring code. */
        fun register(context: Context, onNetworkChanged: () -> Unit): () -> Unit =
            registerNetworkCallback(context, onNetworkChanged)
    }
}
