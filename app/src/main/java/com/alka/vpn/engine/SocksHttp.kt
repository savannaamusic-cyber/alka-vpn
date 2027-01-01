package com.alka.vpn.engine

import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import javax.net.ssl.SSLSocketFactory

object SocksHttp {

    data class Response(val status: Int, val body: String)

    fun get(socksPort: Int, url: String, timeoutMs: Int): Response {
        val uri = URI(url)
        val host = uri.host ?: throw IllegalArgumentException("bad url: $url")
        val https = uri.scheme.equals("https", ignoreCase = true)
        val port = if (uri.port > 0) uri.port else if (https) 443 else 80
        val path = buildString {
            append(uri.rawPath.ifBlank { "/" })
            uri.rawQuery?.let { append('?').append(it) }
        }
        val timeout = timeoutMs.coerceIn(1_000, 30_000)
        Socket().use { raw ->
            raw.connect(InetSocketAddress("127.0.0.1", socksPort), timeout)
            raw.soTimeout = timeout
            val out = raw.getOutputStream()
            val input = raw.getInputStream()
            out.write(byteArrayOf(0x05, 0x01, 0x00))
            out.flush()
            val greeting = readFully(input, 2)
            if (greeting[0].toInt() != 0x05 || greeting[1].toInt() != 0x00) {
                throw IllegalStateException("SOCKS greeting rejected")
            }
            val hostBytes = host.toByteArray(Charsets.US_ASCII)
            val request = ByteArrayOutputStream()
            request.write(byteArrayOf(0x05, 0x01, 0x00, 0x03, hostBytes.size.toByte()))
            request.write(hostBytes)
            request.write((port ushr 8) and 0xFF)
            request.write(port and 0xFF)
            out.write(request.toByteArray())
            out.flush()
            val head = readFully(input, 4)
            if (head[1].toInt() != 0x00) {
                throw IllegalStateException("SOCKS connect failed (${head[1].toInt()})")
            }
            when (head[3].toInt()) {
                0x01 -> readFully(input, 4)
                0x03 -> readFully(input, readFully(input, 1)[0].toInt() and 0xFF)
                0x04 -> readFully(input, 16)
                else -> throw IllegalStateException("SOCKS bad address type")
            }
            readFully(input, 2)
            val socket = if (https) {
                val tls = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                    .createSocket(raw, host, port, true)
                tls.soTimeout = timeout
                tls
            } else {
                raw
            }
            socket.use { s ->
                val req = "GET $path HTTP/1.1\r\nHost: $host\r\n" +
                    "User-Agent: ALKANG\r\nAccept: */*\r\nConnection: close\r\n\r\n"
                s.getOutputStream().write(req.toByteArray(Charsets.US_ASCII))
                s.getOutputStream().flush()
                val bytes = s.getInputStream().readBytes()
                val text = bytes.toString(Charsets.UTF_8)
                val split = text.indexOf("\r\n\r\n")
                if (split < 0) throw IllegalStateException("bad HTTP response")
                val headers = text.substring(0, split)
                val status = headers.lineSequence().firstOrNull()
                    ?.split(' ')?.getOrNull(1)?.toIntOrNull()
                    ?: throw IllegalStateException("bad HTTP status")
                var body = text.substring(split + 4)
                if (headers.contains("transfer-encoding: chunked", ignoreCase = true)) {
                    body = decodeChunked(body)
                }
                return Response(status, body)
            }
        }
    }

    private fun readFully(input: java.io.InputStream, count: Int): ByteArray {
        val buffer = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = input.read(buffer, read, count - read)
            if (n < 0) throw IllegalStateException("SOCKS stream closed")
            read += n
        }
        return buffer
    }

    private fun decodeChunked(body: String): String {
        val out = StringBuilder()
        var index = 0
        while (index < body.length) {
            val lineEnd = body.indexOf("\r\n", index)
            if (lineEnd < 0) break
            val size = body.substring(index, lineEnd).trim()
                .substringBefore(';').toIntOrNull(16) ?: break
            if (size == 0) break
            val start = lineEnd + 2
            out.append(body.substring(start, minOf(start + size, body.length)))
            index = start + size + 2
        }
        return out.toString()
    }
}
