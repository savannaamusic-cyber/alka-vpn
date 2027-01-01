package com.alka.vpn.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * TCPing (v2rayNG «آزمایش تأخیر TCP»): a real TCP connect to the server's
 * address:port, timed. Returns elapsed ms, or -1 when the connect fails or
 * times out. This only proves the port answers — real delay through the
 * core is measured separately.
 */
object TcpPing {
    const val TIMEOUT_MS = 5_000

    suspend fun measure(address: String, port: Int, timeoutMs: Int = TIMEOUT_MS): Long =
        withContext(Dispatchers.IO) { measureBlocking(address, port, timeoutMs) }

    fun measureBlocking(address: String, port: Int, timeoutMs: Int = TIMEOUT_MS): Long {
        if (address.isBlank() || port !in 1..65535) return -1L
        val start = System.nanoTime()
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(address, port), timeoutMs)
            }
            ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
        } catch (_: Exception) {
            -1L
        }
    }
}
