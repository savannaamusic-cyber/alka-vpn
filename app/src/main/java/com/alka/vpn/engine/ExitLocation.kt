package com.alka.vpn.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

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

        fun flagEmoji(countryCode: String?): String {
            val code = countryCode?.trim()?.uppercase().orEmpty()
            if (code.length != 2 || code.any { it !in 'A'..'Z' }) return ""
            return code.map { 0x1F1E6 + (it - 'A') }
                .joinToString("") { String(Character.toChars(it)) }
        }

        suspend fun fetch(socksPort: Int): ExitLocation? = withContext(Dispatchers.IO) {
            runCatching {
                parseIpApi(get(socksPort, "http://ip-api.com/json/?fields=status,country,countryCode,city,isp,query"))
            }.getOrNull()
                ?: runCatching { parseIpapiCo(get(socksPort, "https://ipapi.co/json/")) }.getOrNull()
                ?: runCatching {
                    parseIpify(get(socksPort, "https://api.ipify.org?format=json"))
                }.getOrNull()
        }

        suspend fun fetchDirect(): ExitLocation? = withContext(Dispatchers.IO) {
            runCatching {
                parseIpApi(getDirect("http://ip-api.com/json/?fields=status,country,countryCode,city,isp,query"))
            }.getOrNull()
                ?: runCatching { parseIpapiCo(getDirect("https://ipapi.co/json/")) }.getOrNull()
                ?: runCatching {
                    parseIpify(getDirect("https://api.ipify.org?format=json"))
                }.getOrNull()
        }

        private fun getDirect(url: String): String {
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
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

        private fun get(socksPort: Int, url: String): String {
            val response = SocksHttp.get(socksPort, url, TIMEOUT_MS)
            if (response.status !in 200..299) {
                throw IllegalStateException("HTTP ${response.status} from $url")
            }
            return response.body
        }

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

        fun parseIpify(json: String): ExitLocation? {
            val ip = JSONObject(json).optString("ip").ifBlank { return null }
            return ExitLocation(ip = ip)
        }
    }
}
