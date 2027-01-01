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
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL

enum class DpiPreset(val labelFa: String, val descFa: String) {
    AUTO(
        "خودکار (پیشنهادی)",
        "فقط وقتی نشانه فیلتر دیده بشه روش دورزدن رو فعال می‌کنه؛ برای بیشتر شبکه‌ها"
    ),
    SPLIT(
        "تقسیم بسته (Split)",
        "درخواست اول رو تکه‌تکه می‌فرسته تا فیلتر نتونه اسم سایت رو بخونه"
    ),
    DISORDER(
        "بی‌نظم (Disorder)",
        "تکه‌های درخواست رو برعکس می‌فرسته؛ قوی‌تر از Split، گاهی کندتر"
    ),
    FAKE(
        "بسته جعلی (Fake)",
        "قبل از درخواست واقعی یه بسته جعلی می‌فرسته تا فیلتر گول بخوره"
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

    override fun isConfigured(): Boolean = true

    override suspend fun connect(settings: AppSettings) {
        if (_state.value is EngineState.Connecting || _state.value is EngineState.Connected) return
        val gen = ++generation
        AlkaVpnService.engineTeardown = { scope.launch { disconnect() } }
        val deadline = System.currentTimeMillis() + CONNECT_TIMEOUT_MS
        _state.value = EngineState.Connecting
        LogStore.log("dpi", "Connect requested, preset ${settings.dpiPreset}")
        AlkaVpnService.updateNotification(
            appContext, "ALKANG — در حال اتصال",
            "DPI · ${settings.dpiPreset.labelFa}", connected = false
        )
        try {
            withContext(Dispatchers.IO) {
                startProxy(settings.dpiPreset, deadline, gen)
                val latency = verifyTraffic(deadline, gen)
                checkAttempt(gen, deadline)
                SocksTun.start(appContext, settings, SOCKS_PORT)
                checkAttempt(gen, deadline)
                val since = System.currentTimeMillis()
                _state.value = EngineState.Connected(
                    server = ServerInfo(
                        country = "DPI",
                        name = "DPI · ${settings.dpiPreset.labelFa}",
                        latencyMs = latency
                    ),
                    sinceEpochMs = since
                )
                LogStore.log("dpi", "Connected, test traffic ${latency}ms")
                AlkaVpnService.updateNotification(
                    appContext, "ALKANG — متصل شد ✅",
                    "DPI · ${settings.dpiPreset.labelFa}\nآی‌پی عوض نمی‌شه؛ فقط فیلتر DPI دور زده می‌شه",
                    connected = true
                )
            }
        } catch (e: ConnectCancelled) {
            LogStore.log("dpi", "Connect cancelled by user")
            withContext(Dispatchers.IO) { teardown() }
            if (_state.value !is EngineState.Connected) _state.value = EngineState.Disconnected
        } catch (e: Exception) {
            LogStore.log("dpi", "Connect failed: ${e.message}")
            withContext(Dispatchers.IO) { teardown() }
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
                "مجوز VPN داده نشد؛ بدون اون تونل ساخته نمی‌شه."
            raw.contains("هسته DPI") ->
                "هسته DPI روی این گوشی اجرا نشد."
            else ->
                "اتصال DPI ناموفق بود. روش دیگه‌ای رو از تنظیمات امتحان کن؛ " +
                    "اگه شبکه‌ت با آی‌پی بسته شده، DPI جواب نمی‌ده و باید Tor یا WARP یا V2Ray بزنی."
        }
    }

    override suspend fun disconnect() {
        generation++
        val wasConnecting = _state.value is EngineState.Connecting
        _state.value = EngineState.Disconnecting
        LogStore.log("dpi", if (wasConnecting) "Connect cancel requested" else "Disconnect requested")
        withContext(Dispatchers.IO) { teardown() }
        _state.value = EngineState.Disconnected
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
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", SOCKS_PORT))
        var lastError: Exception? = null
        for (url in TEST_URLS) {
            checkAttempt(gen, deadline)
            val startedAt = System.currentTimeMillis()
            try {
                val conn = URL(url).openConnection(proxy) as HttpURLConnection
                conn.connectTimeout = 8_000
                conn.readTimeout = 8_000
                conn.setRequestProperty("User-Agent", "ALKANG")
                try {
                    val code = conn.responseCode
                    if (code in 200..399) {
                        return System.currentTimeMillis() - startedAt
                    }
                    lastError = IllegalStateException("HTTP $code")
                } finally {
                    conn.disconnect()
                }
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
        _state.value = EngineState.Error(reason)
        scope.launch {
            delay(2_600)
            if (_state.value is EngineState.Error) _state.value = EngineState.Disconnected
        }
    }

    private fun stopProcess() {
        val running = process
        process = null
        if (running != null) {
            runCatching { running.destroy() }
            scope.launch(Dispatchers.IO) {
                runCatching {
                    if (!running.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                        running.destroyForcibly()
                    }
                }
            }
        }
    }

    private fun teardown() {
        SocksTun.stop(appContext)
        stopProcess()
    }

    private fun checkAttempt(gen: Int, deadline: Long) {
        if (gen != generation) throw ConnectCancelled()
        if (System.currentTimeMillis() >= deadline) throw ConnectTimeout()
    }

    private class ConnectCancelled : Exception("cancelled")
    private class ConnectTimeout : Exception("connect timed out")

    companion object {
        const val SOCKS_PORT = 10810
        const val CONNECT_TIMEOUT_MS = 30_000L
        val TEST_URLS = listOf(
            "https://www.gstatic.com/generate_204",
            "https://www.google.com/generate_204"
        )
    }
}
