package com.alka.vpn.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

/**
 * Real exit-node location, fetched THROUGH the tunnel's local SOCKS proxy so
 * the answer describes the exit IP, not the device's own connection.
 * All lookups are best-effort: [fetch] returns null instead of throwing.
 */
data class ExitLocation(
    val ip: String,
    val country: String? = null,
    val countryCode: String? = null,
    val city: String? = null,
    val isp: String? = null
) {
    val flagEmoji: String get() = flagEmoji(countryCode)

    companion object {
        private const val TIMEOUT_MS = 8_000

        /** "DE" -> 🇩🇪 ; empty for null/invalid codes. */
        fun flagEmoji(countryCode: String?): String {
            val code = countryCode?.trim()?.uppercase().orEmpty()
            if (code.length != 2 || code.any { it !in 'A'..'Z' }) return ""
            return code.map { 0x1F1E6 + (it - 'A') }
                .joinToString("") { String(Character.toChars(it)) }
        }

        /**
         * Tries ip-api.com, then ipapi.co, then api.ipify.org (IP only),
         * all via SOCKS5 on 127.0.0.1:[socksPort]. 8s timeout per attempt.
         */
        suspend fun fetch(socksPort: Int): ExitLocation? = withContext(Dispatchers.IO) {
            val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort))
            runCatching {
                parseIpApi(get(proxy, "http://ip-api.com/json/?fields=status,country,countryCode,city,isp,query"))
            }.getOrNull()
                ?: runCatching { parseIpapiCo(get(proxy, "https://ipapi.co/json/")) }.getOrNull()
                ?: runCatching {
                    parseIpify(get(proxy, "https://api.ipify.org?format=json"))
                }.getOrNull()
        }

        private fun get(proxy: Proxy, url: String): String {
            val conn = URL(url).openConnection(proxy) as HttpURLConnection
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.setRequestProperty("User-Agent", "ALKANG")
            try {
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("HTTP ${conn.responseCode} from $url")
                }
                return conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }

        /** ip-api.com shape; null unless status == "success" with an IP. */
        fun parseIpApi(json: String): ExitLocation? {
            val o = JSONObject(json)
            if (o.optString("status") != "success") return null
            val ip = o.optString("query").ifBlank { return null }
            return ExitLocation(
                ip = ip,
                country = o.optString("country").ifBlank { null },
                countryCode = o.optString("countryCode").ifBlank { null },
                city = o.optString("city").ifBlank { null },
                isp = o.optString("isp").ifBlank { null }
            )
        }

        /** ipapi.co shape; null on error payloads / missing IP. */
        fun parseIpapiCo(json: String): ExitLocation? {
            val o = JSONObject(json)
            if (o.optBoolean("error", false)) return null
            val ip = o.optString("ip").ifBlank { return null }
            return ExitLocation(
                ip = ip,
                country = o.optString("country_name").ifBlank { null },
                countryCode = o.optString("country_code").ifBlank { null },
                city = o.optString("city").ifBlank { null },
                isp = o.optString("org").ifBlank { null }
            )
        }

        /** api.ipify.org shape: IP only, no location. */
        fun parseIpify(json: String): ExitLocation? {
            val ip = JSONObject(json).optString("ip").ifBlank { return null }
            return ExitLocation(ip = ip)
        }
    }
}
