package com.croco.vpn.dns

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder

data class DnsProvider(val name: String, val primary: String, val secondary: String, val dohUrl: String, val dotHost: String)

object DnsProviders {
    val all = listOf(
        DnsProvider("Cloudflare", "1.1.1.1", "1.0.0.1", "https://cloudflare-dns.com/dns-query", "one.one.one.one"),
        DnsProvider("Google", "8.8.8.8", "8.8.4.4", "https://dns.google/resolve", "dns.google"),
        DnsProvider("Quad9", "9.9.9.9", "149.112.112.112", "https://dns.quad9.net/dns-query", "dns.quad9.net"),
        DnsProvider("AdGuard", "94.140.14.14", "94.140.15.15", "https://dns.adguard-dns.com/resolve", "dns.adguard-dns.com")
    )
}

object DnsValidation {
    private val ipv4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

    fun isValidIp(value: String): Boolean {
        val v = value.trim()
        ipv4.matchEntire(v)?.let { m ->
            return m.groupValues.drop(1).all { it.toIntOrNull()?.let { n -> n in 0..255 } == true }
        }
        // IPv6: contains ':' and parses
        if (v.contains(':')) {
            return runCatching { InetAddress.getByName(v) }.isSuccess
        }
        return false
    }

    fun isValidDohUrl(value: String): Boolean {
        val v = value.trim()
        return v.startsWith("https://") && runCatching { URL(v).host.isNotBlank() }.getOrDefault(false)
    }

    fun isValidHostname(value: String): Boolean {
        val v = value.trim()
        return v.isNotEmpty() && v.contains('.') &&
            v.all { it.isLetterOrDigit() || it == '-' || it == '.' } &&
            !v.startsWith('.') && !v.endsWith('.')
    }

    fun isValidMtu(value: Int): Boolean = value in 1280..1500
}

data class DohResult(val ok: Boolean, val latencyMs: Long, val detail: String)

/** Real DNS-over-HTTPS query (JSON API) used by the "Test DNS" action. */
suspend fun testDoh(dohUrl: String, name: String = "example.com"): DohResult = withContext(Dispatchers.IO) {
    val started = System.currentTimeMillis()
    runCatching {
        val encoded = URLEncoder.encode(name, "UTF-8")
        val separator = if (dohUrl.contains('?')) "&" else "?"
        val url = URL("$dohUrl${separator}name=$encoded&type=A")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/dns-json")
            connectTimeout = 8000
            readTimeout = 8000
        }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        conn.disconnect()
        val latency = System.currentTimeMillis() - started
        if (code !in 200..299) {
            DohResult(false, latency, "HTTP $code from DoH endpoint")
        } else {
            val json = JSONObject(body)
            val answers = json.optJSONArray("Answer")
            val first = answers?.optJSONObject(0)?.optString("data") ?: "no A record"
            DohResult(true, latency, "$name → $first (${answers?.length() ?: 0} answer(s))")
        }
    }.getOrElse { e ->
        DohResult(false, System.currentTimeMillis() - started, "DoH query failed: ${e.message ?: e.javaClass.simpleName}")
    }
}
