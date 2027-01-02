package com.alka.vpn.engine

import android.content.Context
import com.alka.vpn.data.LogStore
import com.alka.vpn.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.torproject.arti.ArtiProxy
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

class TorEngine(context: Context) : VpnEngine {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<EngineState>(EngineState.Disconnected)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private val _method = MutableStateFlow<String?>(null)
    val method: StateFlow<String?> = _method.asStateFlow()

    @Volatile private var arti: ArtiProxy? = null
    @Volatile private var tunRunning = false
    @Volatile private var generation = 0
    @Volatile private var latestAttemptGen = 0
    @Volatile private var ptProcesses: List<Process> = emptyList()
    private val artiOwnership = SessionOwnership()
    @Volatile private var tunToken = 0

    override fun isConfigured(): Boolean = true

    override suspend fun connect(settings: AppSettings) {
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        var waitedMs = 0
        while (_state.value is EngineState.Disconnecting && waitedMs < 5_000) {
            delay(100)
            waitedMs += 100
        }
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        val gen = ++generation
        latestAttemptGen = gen
        AlkaVpnService.engineTeardown = { scope.launch { disconnect() } }
        val cdnDomains = if (settings.cdnManual) {
            CdnLists.parseDomains(settings.cdnDomains).values
        } else {
            emptyList()
        }
        val attempts = TorBridges.plan(settings.torConnectMode, settings.torManualBridges)
            .map {
                it.copy(
                    bridgeLines = CdnLists.applyFronts(it.bridgeLines, cdnDomains),
                    methodLabel = if (cdnDomains.isNotEmpty() && it.needsSnowflake) {
                        "Snowflake با CDN"
                    } else it.methodLabel
                )
            }
        if (attempts.isEmpty()) {
            val error = TorBridges.parseManual(settings.torManualBridges).errorFa
                ?: "پلی وارد نکردی."
            _state.value = EngineState.Error(error)
            scope.launch {
                delay(2_600)
                if (_state.value is EngineState.Error) _state.value = EngineState.Disconnected
            }
            return
        }
        _state.value = EngineState.Connecting
        AlkaVpnService.start(appContext)
        LogStore.log(
            "tor",
            "Connect requested, mode=${settings.torConnectMode}, " +
                "attempts=${attempts.joinToString { it.methodLabel }}"
        )
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — در حال اتصال",
            "Tor — ${settings.torConnectMode.labelFa}", connected = false
        )
        try {
            withContext(Dispatchers.IO) {
                var lastFailure: Exception? = null
                for (attempt in attempts) {
                    if (gen != generation) throw ConnectCancelled()
                    _method.value = attempt.methodLabel
                    LogStore.log("tor", "Attempt: ${attempt.methodLabel}")
                    AlkaVpnService.updateNotification(
                        appContext, "ALKANG — در حال اتصال",
                        "Tor · ${attempt.methodLabel}", connected = false
                    )
                    val deadline = System.currentTimeMillis() + attempt.timeoutMs
                    try {
                        stopArtiAndTransports(gen)
                        startAttempt(attempt, deadline, gen)
                        waitForSocksPort(deadline, gen)
                        val exit = waitForTorBootstrap(deadline, gen)
                        checkAttempt(gen, deadline)
                        startTun(settings)
                        if (gen != generation) throw ConnectCancelled()
                        val since = System.currentTimeMillis()
                        _state.value = EngineState.Connected(
                            server = ServerInfo(
                                country = "Tor exit",
                                name = "Tor · ${attempt.methodLabel}",
                                latencyMs = exit.latencyMs,
                                ip = exit.ip
                            ),
                            sinceEpochMs = since
                        )
                        LogStore.log(
                            "tor",
                            "Connected via Tor (${attempt.methodLabel}), exit ${exit.ip}"
                        )
                        notifyConnected(null, exit.ip, attempt.methodLabel)
                        enrichExitLocation(exit, since, gen, attempt.methodLabel)
                        return@withContext
                    } catch (e: ConnectCancelled) {
                        throw e
                    } catch (e: Exception) {
                        lastFailure = e
                        LogStore.log(
                            "tor",
                            "Attempt ${attempt.methodLabel} failed: ${e.message}"
                        )
                        stopArtiAndTransports(gen)
                    }
                }
                throw lastFailure ?: ConnectTimeout()
            }
        } catch (e: ConnectCancelled) {
            if (gen != latestAttemptGen) {
                LogStore.log("tor", "Stale connect attempt ignored")
                return
            }
            LogStore.log("tor", "Connect cancelled by user")
            withContext(Dispatchers.IO) { teardown(gen) }
            AlkaVpnService.stop(appContext)
            _method.value = null
            if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
        } catch (e: Exception) {
            if (gen != latestAttemptGen) {
                LogStore.log("tor", "Stale connect failure ignored")
                return
            }
            LogStore.log("tor", "Connect failed: ${e.message}")
            withContext(Dispatchers.IO) { teardown(gen) }
            AlkaVpnService.stop(appContext)
            _method.value = null
            if (gen != generation) {
                if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
            } else {
                val error = EngineState.Error(
                    "Tor وصل نشد. اینترنتت رو چک کن یا پل رو بذار روی «خودکار»."
                )
                _state.value = error
                scope.launch {
                    delay(2_600)
                    if (_state.value === error) _state.value = EngineState.Disconnected
                }
            }
        }
    }

    override suspend fun disconnect() {
        val gen = ++generation
        val wasConnecting = _state.value is EngineState.Connecting
        _state.value = EngineState.Disconnecting
        LogStore.log("tor", if (wasConnecting) "Connect cancel requested" else "Disconnect requested")
        withContext(Dispatchers.IO) { teardown() }
        if (gen == generation) {
            AlkaVpnService.stop(appContext)
            _method.value = null
            _state.value = EngineState.Disconnected
        }
        LogStore.log("tor", "Disconnected")
    }

    val socksPort: Int get() = SOCKS_PORT

    fun isCoreRunning(): Boolean = arti != null

    suspend fun healthCheck(): Boolean {
        if (!isCoreRunning()) return false
        return withContext(Dispatchers.IO) {
            runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", SOCKS_PORT), 2_000) }
                true
            }.getOrDefault(false)
        }
    }

    private fun enrichExitLocation(
        exit: ExitInfo,
        since: Long,
        gen: Int,
        methodLabel: String
    ) {
        scope.launch {
            val loc = ExitLocation.fetch(SOCKS_PORT) ?: return@launch
            if (gen != generation) return@launch
            val current = _state.value as? EngineState.Connected ?: return@launch
            if (current.sinceEpochMs != since) return@launch
            _state.value = current.copy(
                server = ServerInfo(
                    country = loc.country ?: "Tor exit",
                    name = "Tor · $methodLabel",
                    latencyMs = exit.latencyMs,
                    city = loc.city,
                    countryCode = loc.countryCode,
                    ip = loc.ip,
                    isp = loc.isp
                )
            )
            LogStore.log("tor", "Exit ${loc.ip} ${loc.country ?: ""} ${loc.city ?: ""}".trim())
            notifyConnected(loc, loc.ip, methodLabel)
        }
    }

    private fun notifyConnected(exit: ExitLocation?, ip: String, methodLabel: String) {
        val parts = mutableListOf("Tor · $methodLabel")
        if (exit != null) {
            val place = listOfNotNull(exit.country, exit.city).joinToString("، ")
            if (place.isNotBlank()) parts += "${exit.flagEmoji} $place".trim()
        }
        parts += "آی‌پی: $ip"
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — متصل شد",
            parts.joinToString("\n"), connected = true
        )
    }

    private fun startTransport(name: String, binaryName: String, deadline: Long, gen: Int): Int {
        val binary = File(appContext.applicationInfo.nativeLibraryDir, binaryName)
        if (!binary.exists()) throw IllegalStateException("$name transport binary missing")
        val stateDir = File(appContext.cacheDir, "pt/$name").apply { mkdirs() }
        val builder = ProcessBuilder(binary.absolutePath)
        builder.environment()["TOR_PT_MANAGED_TRANSPORT_VER"] = "1"
        builder.environment()["TOR_PT_STATE_LOCATION"] = stateDir.absolutePath
        builder.environment()["TOR_PT_CLIENT_TRANSPORTS"] = name
        builder.environment()["TOR_PT_EXIT_ON_STDIN_CLOSE"] = "1"
        val process = try {
            builder.start()
        } catch (e: Exception) {
            throw IllegalStateException("$name transport failed to start: ${e.message}")
        }
        ptProcesses = ptProcesses + process
        artiOwnership.claim(gen)
        scope.launch(Dispatchers.IO) {
            runCatching {
                process.errorStream.bufferedReader().forEachLine { line ->
                    if (line.isNotBlank()) LogStore.log("tor", "$name: ${line.take(200)}")
                }
            }
        }
        val lines = java.util.concurrent.LinkedBlockingQueue<String>()
        scope.launch(Dispatchers.IO) {
            runCatching {
                process.inputStream.bufferedReader().forEachLine { lines.put(it) }
            }
            lines.put("")
        }
        val limit = minOf(deadline, System.currentTimeMillis() + 20_000)
        while (System.currentTimeMillis() < limit) {
            if (gen != generation) throw ConnectCancelled()
            if (!process.isAlive) {
                throw IllegalStateException("$name transport exited (${process.exitValue()})")
            }
            val line = lines.poll(300, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
            if (line.isBlank()) break
            LogStore.log("tor", "$name: ${line.take(200)}")
            if (line.startsWith("ENV-ERROR") || line.startsWith("CMETHOD-ERROR")) {
                throw IllegalStateException("$name transport error: ${line.take(160)}")
            }
            val parsed = TorBridges.parseCmethod(line)
            if (parsed != null && parsed.first == name) return parsed.second
            if (line.trim() == "CMETHODS DONE") break
        }
        throw IllegalStateException("$name transport did not report a SOCKS port")
    }

    private fun startAttempt(attempt: TorAttempt, deadline: Long, gen: Int) {
        var obfs4Port: Int? = null
        var snowflakePort: Int? = null
        if (attempt.needsSnowflake) {
            snowflakePort = startTransport("snowflake", "libsnowflake.so", deadline, gen)
        }
        if (attempt.needsObfs4) {
            obfs4Port = startTransport("obfs4", "liblyrebird.so", deadline, gen)
        }
        if (attempt.needsSnowflake || attempt.needsObfs4) {
            LogStore.log(
                "tor",
                "Transports up: snowflakePort=$snowflakePort obfs4Port=$obfs4Port"
            )
        }
        LogStore.log("tor", "Starting Arti (${attempt.methodLabel})…")
        val stateDir = File(appContext.filesDir, "arti/state").apply { mkdirs() }
        val cacheDir = File(appContext.cacheDir, "arti/cache").apply { mkdirs() }
        val builder = ArtiProxy.Builder(appContext)
            .setSocksPort(SOCKS_PORT)
            .setDnsPort(DNS_PORT)
            .setStateDir(stateDir)
            .setCacheDir(cacheDir)
            .setWrapWebView(false)
            .setLogListener { line ->
                val clean = line.trim()
                if (clean.contains("bootstrap", ignoreCase = true) ||
                    clean.contains("Bootstrapped") ||
                    clean.contains("WARN") || clean.contains("ERROR")
                ) {
                    LogStore.log("tor", clean.take(160))
                }
            }
        if (attempt.bridgeLines.isNotEmpty()) builder.setBridgeLines(attempt.bridgeLines)
        obfs4Port?.let { builder.setObfs4Port(it) }
        snowflakePort?.let { builder.setSnowflakePort(it) }
        val proxy = builder.build()
        arti = proxy
        artiOwnership.claim(gen)
        proxy.start()
        LogStore.log("tor", "Arti started, SOCKS on 127.0.0.1:${proxy.socksPort}")
    }

    private fun stopArtiAndTransports(gen: Int? = null) {
        if (gen != null && arti != null && !artiOwnership.owns(gen)) return
        if (gen != null && ptProcesses.isNotEmpty() && !artiOwnership.owns(gen)) return
        artiOwnership.clear()
        runCatching { arti?.stop() }
        arti = null
        val processes = ptProcesses
        ptProcesses = emptyList()
        processes.forEach { NativeProcess.stop(it) }
        val limit = System.currentTimeMillis() + 3_000
        while (System.currentTimeMillis() < limit) {
            val open = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", SOCKS_PORT), 300) }
                true
            }.getOrDefault(false)
            if (!open) break
            Thread.sleep(200)
        }
    }

    private suspend fun waitForSocksPort(deadline: Long, gen: Int) {
        while (System.currentTimeMillis() < deadline) {
            if (gen != generation) throw ConnectCancelled()
            val open = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", SOCKS_PORT), 1000) }
                true
            }.getOrDefault(false)
            if (open) return
            delay(500)
        }
        throw ConnectTimeout()
    }

    private data class ExitInfo(val ip: String, val latencyMs: Long)

    private suspend fun waitForTorBootstrap(deadline: Long, gen: Int): ExitInfo {
        var lastError: String? = null
        while (System.currentTimeMillis() < deadline) {
            if (gen != generation) throw ConnectCancelled()
            try {
                return checkTorExit(deadline)
            } catch (e: ConnectCancelled) {
                throw e
            } catch (e: Exception) {
                lastError = e.message
                LogStore.log("tor", "Exit check not ready: ${e.message}")
                delay(3000)
            }
        }
        LogStore.log("tor", "Bootstrap timed out (last check: $lastError)")
        throw ConnectTimeout()
    }

    private fun checkTorExit(deadline: Long): ExitInfo {
        val started = System.currentTimeMillis()
        val remaining = (deadline - started).coerceIn(1_000, 15_000).toInt()
        val response = SocksHttp.get(
            SOCKS_PORT, "https://check.torproject.org/api/ip", remaining
        )
        if (response.status !in 200..299) {
            throw IllegalStateException("exit check HTTP ${response.status}")
        }
        val json = JSONObject(response.body)
        if (!json.optBoolean("IsTor", false)) {
            throw IllegalStateException("exit check says traffic is not on Tor yet")
        }
        val ip = json.optString("IP").ifBlank { "unknown" }
        return ExitInfo(ip, System.currentTimeMillis() - started)
    }

    private suspend fun startTun(settings: AppSettings) {
        tunToken = SocksTun.start(appContext, settings, SOCKS_PORT)
        tunRunning = true
    }

    private fun teardown(gen: Int? = null) {
        if (gen == null || artiOwnership.owns(gen)) {
            SocksTun.stop(appContext, tunToken.takeIf { it != 0 })
            tunToken = 0
            tunRunning = false
        }
        stopArtiAndTransports(gen)
    }

    override fun requestCancel() {
        generation++
        teardown()
        _method.value = null
        if (_state.value !is EngineState.Connected) {
            _state.value = EngineState.Disconnected
        }
    }

    private fun checkAttempt(gen: Int, deadline: Long) {
        if (gen != generation) throw ConnectCancelled()
        if (System.currentTimeMillis() >= deadline) throw ConnectTimeout()
    }

    private class ConnectCancelled : Exception("cancelled")
    private class ConnectTimeout : Exception("connect timed out")

    companion object {
        const val SOCKS_PORT = 9050
        const val DNS_PORT = 9053
    }
}
