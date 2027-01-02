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
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

enum class DpiPreset(val labelFa: String, val descFa: String) {
    AUTO(
        "خودکار (پیشنهادی)",
        "برای بیشتر شبکه‌ها همین خوبه"
    ),
    SPLIT(
        "Split",
        "درخواست رو تکه‌تکه می‌فرسته"
    ),
    DISORDER(
        "Disorder",
        "تکه‌ها رو برعکس می‌فرسته؛ قوی‌تره، گاهی کندتر"
    ),
    FAKE(
        "Fake",
        "اول یه بسته جعلی می‌فرسته"
    );

    fun args(port: Int): List<String> {
        val base = listOf("-i", "127.0.0.1", "-p", port.toString())
        return base + when (this) {
            AUTO -> listOf("--disorder", "1", "--auto=torst", "--tlsrec", "1+s")
            SPLIT -> listOf("--split", "1", "--tlsrec", "1+s")
            DISORDER -> listOf("--disorder", "1", "--tlsrec", "1+s")
            FAKE -> listOf("--fake", "-1", "--ttl", "8")
        }
    }
}

class DpiEngine(context: Context) : VpnEngine {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<EngineState>(EngineState.Disconnected)
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    @Volatile private var process: Process? = null
    @Volatile private var generation = 0
    @Volatile private var latestAttemptGen = 0
    private val processOwnership = SessionOwnership()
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
        val deadline = System.currentTimeMillis() + CONNECT_TIMEOUT_MS
        _state.value = EngineState.Connecting
        AlkaVpnService.start(appContext)
        LogStore.log("dpi", "Connect requested, preset ${settings.dpiPreset}")
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — در حال اتصال",
            "DPI · ${settings.dpiPreset.labelFa}", connected = false
        )
        try {
            withContext(Dispatchers.IO) {
                val presets = (listOf(settings.dpiPreset) + DpiPreset.entries)
                    .distinct()
                var lastError: Exception? = null
                var connectedPreset: DpiPreset? = null
                var latency = 0L
                for (preset in presets) {
                    checkAttempt(gen, deadline)
                    try {
                        LogStore.log("dpi", "Trying preset ${preset.name}")
                        AlkaVpnService.updateNotification(
                            appContext, "ALKANG — در حال اتصال",
                            "DPI · ${preset.labelFa}", connected = false
                        )
                        startProxy(preset, deadline, gen)
                        latency = verifyTraffic(deadline, gen)
                        connectedPreset = preset
                        break
                    } catch (e: ConnectCancelled) {
                        throw e
                    } catch (e: Exception) {
                        lastError = e
                        LogStore.log("dpi", "Preset ${preset.name} failed: ${e.message}")
                        stopProcess(gen)
                        if (System.currentTimeMillis() >= deadline) break
                        delay(600)
                    }
                }
                val preset = connectedPreset ?: throw (lastError
                    ?: IllegalStateException("DPI جواب نداد"))
                checkAttempt(gen, deadline)
                tunToken = SocksTun.start(appContext, settings, SOCKS_PORT)
                checkAttempt(gen, deadline)
                val since = System.currentTimeMillis()
                _state.value = EngineState.Connected(
                    server = ServerInfo(
                        country = "DPI",
                        name = "DPI · ${preset.labelFa}",
                        latencyMs = latency
                    ),
                    sinceEpochMs = since
                )
                LogStore.log("dpi", "Connected via ${preset.name}, test traffic ${latency}ms")
                AlkaVpnService.updateNotification(
                    appContext, "ALKANG — متصل شد",
                    "DPI · ${preset.labelFa}\nآی‌پی عوض نشده",
                    connected = true
                )
            }
        } catch (e: ConnectCancelled) {
            if (gen != latestAttemptGen) {
                LogStore.log("dpi", "Stale connect attempt ignored")
                return
            }
            LogStore.log("dpi", "Connect cancelled by user")
            withContext(Dispatchers.IO) { teardown(gen) }
            AlkaVpnService.stop(appContext)
            if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
        } catch (e: Exception) {
            if (gen != latestAttemptGen) {
                LogStore.log("dpi", "Stale connect failure ignored")
                return
            }
            LogStore.log("dpi", "Connect failed: ${e.message}")
            withContext(Dispatchers.IO) { teardown(gen) }
            AlkaVpnService.stop(appContext)
            if (gen != generation) {
                if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
            } else {
                fail(shortError(e))
            }
        }
    }

    private fun shortError(e: Exception): String {
        val raw = e.message.orEmpty()
        return when {
            raw.contains("مجوز VPN") || raw.contains("TUN") ->
                "مجوز VPN رو ندادی؛ بدونش وصل نمی‌شه."
            raw.contains("هسته DPI") ->
                "DPI روی این گوشی راه نیفتاد."
            else ->
                "DPI جواب نداد. یه روش دیگه از تنظیمات امتحان کن، مثل وارپ."
        }
    }

    override suspend fun disconnect() {
        val gen = ++generation
        val wasConnecting = _state.value is EngineState.Connecting
        _state.value = EngineState.Disconnecting
        LogStore.log("dpi", if (wasConnecting) "Connect cancel requested" else "Disconnect requested")
        withContext(Dispatchers.IO) { teardown() }
        if (gen == generation) _state.value = EngineState.Disconnected
        LogStore.log("dpi", "Disconnected")
    }

    fun isProxyRunning(): Boolean = process?.isAlive == true

    suspend fun healthCheck(): Boolean {
        if (!isProxyRunning()) return false
        return withContext(Dispatchers.IO) {
            runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", SOCKS_PORT), 2_000) }
                true
            }.getOrDefault(false)
        }
    }

    private suspend fun startProxy(preset: DpiPreset, deadline: Long, gen: Int) {
        stopProcess()
        val binary = File(appContext.applicationInfo.nativeLibraryDir, "libciadpi.so")
        if (!binary.exists()) {
            throw IllegalStateException("هسته DPI پیدا نشد")
        }
        val command = listOf(binary.absolutePath) + preset.args(SOCKS_PORT)
        val started = try {
            ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()
        } catch (e: Exception) {
            throw IllegalStateException("هسته DPI اجرا نشد: ${e.message}")
        }
        process = started
        processOwnership.claim(gen)
        scope.launch(Dispatchers.IO) {
            runCatching {
                started.inputStream.bufferedReader().forEachLine { line ->
                    if (line.isNotBlank()) LogStore.log("dpi", line.take(200))
                }
            }
        }
        while (System.currentTimeMillis() < deadline) {
            checkAttempt(gen, deadline)
            if (!started.isAlive) {
                throw IllegalStateException("هسته DPI بسته شد (کد ${started.exitValue()})")
            }
            val open = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", SOCKS_PORT), 1000) }
                true
            }.getOrDefault(false)
            if (open) return
            delay(300)
        }
        throw ConnectTimeout()
    }

    private suspend fun verifyTraffic(deadline: Long, gen: Int): Long {
        var lastError: Exception? = null
        for (url in TEST_URLS + TEST_URLS) {
            checkAttempt(gen, deadline)
            val startedAt = System.currentTimeMillis()
            try {
                val code = SocksHttp.get(SOCKS_PORT, url, 6_000).status
                if (code in 200..399) {
                    return System.currentTimeMillis() - startedAt
                }
                lastError = IllegalStateException("HTTP $code")
            } catch (e: Exception) {
                lastError = e
                LogStore.log("dpi", "Test traffic via $url failed: ${e.message}")
            }
        }
        throw IllegalStateException(
            "ترافیک آزمایشی از پروکسی DPI رد نشد" +
                (lastError?.message?.let { ": ${it.take(100)}" } ?: "")
        )
    }

    private fun fail(reason: String) {
        val error = EngineState.Error(reason)
        _state.value = error
        scope.launch {
            delay(2_600)
            if (_state.value === error) _state.value = EngineState.Disconnected
        }
    }

    private fun stopProcess(gen: Int? = null) {
        if (gen != null && !processOwnership.owns(gen)) return
        processOwnership.clear()
        val running = process
        process = null
        NativeProcess.stop(running)
    }

    private fun teardown(gen: Int? = null) {
        if (gen == null || processOwnership.owns(gen) || tunToken != 0) {
            SocksTun.stop(appContext, tunToken.takeIf { it != 0 })
            if (gen == null || processOwnership.owns(gen)) tunToken = 0
        }
        stopProcess(gen)
    }

    override fun requestCancel() {
        generation++
        teardown()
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
        const val SOCKS_PORT = 10810
        const val CONNECT_TIMEOUT_MS = 75_000L
        val TEST_URLS = listOf(
            "https://www.gstatic.com/generate_204",
            "https://www.google.com/generate_204"
        )
    }
}
