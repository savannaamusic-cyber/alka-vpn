package com.croco.vpn.engine

import android.content.Context
import com.croco.vpn.data.LogStore
import com.croco.vpn.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Psiphon integration adapter.
 *
 * Reality check (documented, not faked): there is no public Maven Psiphon SDK.
 * Official integration uses Psiphon Tunnel Core (gomobile AAR, built from
 * github.com/Psiphon-Labs/psiphon-tunnel-core) plus a client config containing
 * PropagationChannelId and SponsorId issued by Psiphon Inc. to partners.
 *
 * This adapter therefore:
 *  - reads assets/psiphon_config.json (git-ignored; see psiphon_config.example.json)
 *  - if credentials are absent, connect() reports a clear Error and returns to
 *    Disconnected — it NEVER pretends a tunnel exists
 *  - provides the exact integration point where the tunnel-core AAR plugs in
 *
 * To enable real tunneling:
 *  1. Obtain PropagationChannelId/SponsorId from Psiphon Inc.
 *  2. Build/add the tunnel-core AAR (see README) as app/libs/psiphon-tunnel-core.aar
 *     and add: implementation(files("libs/psiphon-tunnel-core.aar"))
 *  3. In [startTunnelCore], construct the gomobile Tunnel, feed it the config
 *     JSON (with DNS/MTU/split-tunnel settings mapped), start CrocoVpnService,
 *     pass the TUN fd to the core, and map its notices to EngineState —
 *     emitting Connected only on the core's "tunnel established" notice.
 */
class PsiphonEngine(
    private val configProvider: () -> String?
) : VpnEngine {

    constructor(context: Context) : this(configProviderFrom(context))

    companion object {
        private fun configProviderFrom(context: Context): () -> String? {
            val appContext = context.applicationContext
            return {
                runCatching {
                    appContext.assets.open("psiphon_config.json")
                        .bufferedReader().use { it.readText() }
                }.getOrNull()
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<EngineState>(EngineState.Disconnected)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private fun credentials(): Pair<String, String>? {
        val raw = configProvider() ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val channel = json.optString("PropagationChannelId").trim()
            val sponsor = json.optString("SponsorId").trim()
            if (channel.isEmpty() || sponsor.isEmpty()) null else channel to sponsor
        }.getOrNull()
    }

    override fun isConfigured(): Boolean = credentials() != null

    override suspend fun connect(settings: AppSettings) {
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        _state.value = EngineState.Connecting
        LogStore.log("engine", "Connect requested")
        val creds = credentials()
        if (creds == null) {
            // Brief connecting beat so the UI animation is honest but readable.
            delay(900)
            val reason = "Psiphon configuration required. Add assets/psiphon_config.json " +
                "with PropagationChannelId and SponsorId issued by Psiphon Inc., and include " +
                "the Psiphon Tunnel Core AAR. See README → Psiphon integration."
            LogStore.log("engine", "Connect failed: Psiphon config missing")
            _state.value = EngineState.Error(reason)
            scope.launch {
                delay(400)
                if (_state.value is EngineState.Error) _state.value = EngineState.Disconnected
            }
            return
        }
        startTunnelCore(settings, creds.first, creds.second)
    }

    /**
     * INTEGRATION POINT: with the tunnel-core AAR present, start the core here,
     * establish the TUN interface via CrocoVpnService, hand the fd to the core,
     * and translate core notices into EngineState. Until the AAR is added this
     * reports an honest error instead of faking a connection.
     */
    private suspend fun startTunnelCore(settings: AppSettings, channelId: String, sponsorId: String) {
        delay(600)
        LogStore.log("engine", "Psiphon credentials present, tunnel-core AAR not bundled")
        _state.value = EngineState.Error(
            "Psiphon credentials found, but the Tunnel Core library is not bundled in this build. " +
                "Add psiphon-tunnel-core.aar as documented in README to enable tunneling."
        )
        scope.launch {
            delay(400)
            if (_state.value is EngineState.Error) _state.value = EngineState.Disconnected
        }
    }

    override suspend fun disconnect() {
        if (_state.value is EngineState.Disconnected) return
        _state.value = EngineState.Disconnecting
        LogStore.log("engine", "Disconnect requested")
        delay(500)
        _state.value = EngineState.Disconnected
        LogStore.log("engine", "Disconnected")
    }
}
