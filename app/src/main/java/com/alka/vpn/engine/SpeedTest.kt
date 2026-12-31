package com.alka.vpn.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

/**
 * Honest download speed test THROUGH the tunnel's local SOCKS proxy:
 * downloads a fixed payload from Cloudflare and divides bytes by elapsed
 * wall time (connection setup included). Returns Mbps, or null on failure.
 */
object SpeedTest {

    const val DEFAULT_BYTES = 5_000_000

    suspend fun downloadMbps(socksPort: Int, bytes: Int = DEFAULT_BYTES): Double? =
        withContext(Dispatchers.IO) {
            runCatching {
                val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort))
                val conn = URL("https://speed.cloudflare.com/__down?bytes=$bytes")
                    .openConnection(proxy) as HttpURLConnection
                conn.connectTimeout = 10_000
                conn.readTimeout = 30_000
                conn.setRequestProperty("User-Agent", "ALKANG")
                try {
                    val startedNs = System.nanoTime()
                    if (conn.responseCode !in 200..299) return@runCatching null
                    var total = 0L
                    val buffer = ByteArray(64 * 1024)
                    conn.inputStream.use { input ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                        }
                    }
                    val seconds = (System.nanoTime() - startedNs) / 1_000_000_000.0
                    if (total <= 0L || seconds <= 0.0) null
                    else total * 8.0 / seconds / 1_000_000.0
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
}
