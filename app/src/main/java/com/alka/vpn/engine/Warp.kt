package com.alka.vpn.engine

import android.content.Context
import com.alka.vpn.data.getSecureString
import com.alka.vpn.data.putSecureString
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object X25519 {
    private val P: BigInteger = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val A24: BigInteger = BigInteger.valueOf(121665)

    fun generatePrivateKey(random: SecureRandom = SecureRandom()): ByteArray {
        val key = ByteArray(32)
        random.nextBytes(key)
        key[0] = (key[0].toInt() and 248).toByte()
        key[31] = ((key[31].toInt() and 127) or 64).toByte()
        return key
    }

    fun publicKey(privateKey: ByteArray): ByteArray {
        val base = ByteArray(32)
        base[0] = 9
        return scalarMult(privateKey, base)
    }

    fun scalarMult(scalar: ByteArray, uBytes: ByteArray): ByteArray {
        require(scalar.size == 32 && uBytes.size == 32)
        val k = scalar.copyOf()
        k[0] = (k[0].toInt() and 248).toByte()
        k[31] = ((k[31].toInt() and 127) or 64).toByte()
        val x1 = decode(uBytes)
        var x2 = BigInteger.ONE
        var z2 = BigInteger.ZERO
        var x3 = x1
        var z3 = BigInteger.ONE
        var swap = 0
        for (t in 254 downTo 0) {
            val bit = (k[t / 8].toInt() ushr (t % 8)) and 1
            swap = swap xor bit
            if (swap == 1) {
                val tx = x2; x2 = x3; x3 = tx
                val tz = z2; z2 = z3; z3 = tz
            }
            swap = bit
            val a = mod(x2 + z2)
            val aa = mod(a * a)
            val b = mod(x2 - z2)
            val bb = mod(b * b)
            val e = mod(aa - bb)
            val c = mod(x3 + z3)
            val d = mod(x3 - z3)
            val da = mod(d * a)
            val cb = mod(c * b)
            x3 = mod(mod(da + cb).pow(2))
            z3 = mod(x1 * mod(mod(da - cb).pow(2)))
            x2 = mod(aa * bb)
            z2 = mod(e * mod(aa + A24 * e))
        }
        if (swap == 1) {
            val tx = x2; x2 = x3; x3 = tx
            val tz = z2; z2 = z3; z3 = tz
        }
        val result = mod(x2 * z2.modPow(P.subtract(BigInteger.valueOf(2)), P))
        return encode(result)
    }

    private fun mod(v: BigInteger): BigInteger = v.mod(P)

    private fun decode(bytes: ByteArray): BigInteger {
        val copy = bytes.copyOf()
        copy[31] = (copy[31].toInt() and 127).toByte()
        return BigInteger(1, copy.reversedArray())
    }

    private fun encode(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        val out = ByteArray(32)
        for (i in raw.indices) {
            val pos = raw.size - 1 - i
            if (i < 32) out[i] = raw[pos]
        }
        return out
    }
}

data class WarpAccount(
    val privateKey: String,
    val deviceId: String,
    val token: String,
    val peerPublicKey: String,
    val endpointHost: String,
    val endpointPorts: List<Int>,
    val addressV4: String,
    val addressV6: String,
    val clientId: String
) {
    fun endpoints(): List<String> {
        val ports = endpointPorts.ifEmpty { listOf(2408) }
        val host = if (endpointHost.contains(':') && !endpointHost.startsWith("["))
            "[$endpointHost]" else endpointHost
        return ports.map { "$host:$it" }
    }

    fun reserved(): List<Int> = runCatching {
        java.util.Base64.getDecoder().decode(clientId).map { it.toInt() and 0xFF }
    }.getOrDefault(emptyList())
}

object WarpApi {
    const val API_BASE = "https://api.cloudflareclient.com"
    const val API_VERSION = "v0a5641"
    private const val USER_AGENT = "1.1.1.1/6.38.9-5641 (Android 16.0.0)"
    private const val CLIENT_VERSION = "a-6.38.9-5641"

    fun register(): WarpAccount {
        val privateKey = X25519.generatePrivateKey()
        val publicKey = X25519.publicKey(privateKey)
        val body = JSONObject().apply {
            put("fcm_token", "")
            put("install_id", "")
            put("key", java.util.Base64.getEncoder().encodeToString(publicKey))
            put("locale", "en_US")
            put("model", Build.MODEL ?: "Android")
            put("tos", timestamp())
            put("serial_number", "")
            put("os_version", "16.0.0")
            put("key_type", "curve25519")
            put("tunnel_type", "wireguard")
        }
        val response = request("POST", "/$API_VERSION/reg", body.toString(), null)
        return parseRegisterResponse(
            response,
            java.util.Base64.getEncoder().encodeToString(privateKey)
        )
    }

    fun deleteAccount(account: WarpAccount) {
        runCatching {
            request(
                "DELETE",
                "/$API_VERSION/reg/${account.deviceId}/account/reg/${account.deviceId}",
                null,
                account.token
            )
        }
    }

    fun parseRegisterResponse(json: String, privateKey: String): WarpAccount {
        val root = JSONObject(json)
        val config = root.optJSONObject("config")
            ?: throw IllegalStateException("پاسخ کلادفلر کانفیگ WARP نداشت")
        val addresses = config.optJSONObject("interface")
            ?.optJSONObject("addresses")
            ?: throw IllegalStateException("پاسخ کلادفلر آدرس WARP نداشت")
        val peers = config.optJSONArray("peers")
        val peer = if (peers != null && peers.length() > 0) peers.optJSONObject(0) else null
            ?: throw IllegalStateException("پاسخ کلادفلر سرور WARP نداشت")
        val endpoint = peer.optJSONObject("endpoint")
            ?: throw IllegalStateException("پاسخ کلادفلر نقطه اتصال WARP نداشت")
        val host = endpoint.optString("host").ifBlank {
            endpoint.optString("v4").ifBlank { endpoint.optString("v6") }
        }
        if (host.isBlank()) throw IllegalStateException("پاسخ کلادفلر نقطه اتصال WARP نداشت")
        val portsJson = endpoint.optJSONArray("ports")
        val ports = mutableListOf<Int>()
        if (portsJson != null) {
            for (i in 0 until portsJson.length()) {
                val port = portsJson.optInt(i, 0)
                if (port in 1..65535) ports += port
            }
        }
        val cleanHost = host.substringBeforeLast(':').let {
            if (it.isNotBlank() && host.count { c -> c == ':' } == 1) it else host
        }
        return WarpAccount(
            privateKey = privateKey,
            deviceId = root.optString("id"),
            token = root.optString("token"),
            peerPublicKey = peer.optString("public_key"),
            endpointHost = cleanHost,
            endpointPorts = ports.ifEmpty { listOf(2408, 500, 1701, 4500) },
            addressV4 = addresses.optString("v4"),
            addressV6 = addresses.optString("v6"),
            clientId = config.optString("client_id")
        )
    }

    fun parseTrace(text: String): Map<String, String> =
        text.lineSequence()
            .mapNotNull {
                val idx = it.indexOf('=')
                if (idx <= 0) null else it.substring(0, idx).trim() to it.substring(idx + 1).trim()
            }
            .toMap()

    fun isWarpTrace(text: String): Boolean {
        val warp = parseTrace(text)["warp"]?.lowercase()
        return warp == "on" || warp == "plus"
    }

    private fun timestamp(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    private fun request(
        method: String,
        path: String,
        body: String?,
        token: String?
    ): String {
        val conn = URL(API_BASE + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("CF-Client-Version", CLIENT_VERSION)
        if (!token.isNullOrBlank()) {
            conn.setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("ساخت حساب وارپ نشد (HTTP $code)")
            }
            return text
        } finally {
            conn.disconnect()
        }
    }
}

class WarpStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("alka_warp", Context.MODE_PRIVATE)

    private val _account = MutableStateFlow(load())
    val account: StateFlow<WarpAccount?> = _account.asStateFlow()

    fun load(): WarpAccount? {
        val privateKey = prefs.getSecureString("privateKey", null) ?: return null
        val peer = prefs.getSecureString("peerPublicKey", null) ?: return null
        val host = prefs.getSecureString("endpointHost", null) ?: return null
        return WarpAccount(
            privateKey = privateKey,
            deviceId = prefs.getSecureString("deviceId", "") ?: "",
            token = prefs.getSecureString("token", "") ?: "",
            peerPublicKey = peer,
            endpointHost = host,
            endpointPorts = (prefs.getSecureString("endpointPorts", "2408") ?: "2408")
                .split(',').mapNotNull { it.trim().toIntOrNull() },
            addressV4 = prefs.getSecureString("addressV4", "") ?: "",
            addressV6 = prefs.getSecureString("addressV6", "") ?: "",
            clientId = prefs.getSecureString("clientId", "") ?: ""
        )
    }

    fun save(account: WarpAccount) {
        prefs.edit()
            .putSecureString("privateKey", account.privateKey)
            .putSecureString("deviceId", account.deviceId)
            .putSecureString("token", account.token)
            .putSecureString("peerPublicKey", account.peerPublicKey)
            .putSecureString("endpointHost", account.endpointHost)
            .putSecureString("endpointPorts", account.endpointPorts.joinToString(","))
            .putSecureString("addressV4", account.addressV4)
            .putSecureString("addressV6", account.addressV6)
            .putSecureString("clientId", account.clientId)
            .apply()
        _account.value = account
    }

    fun clear() {
        prefs.edit().clear().apply()
        _account.value = null
    }
}

object WarpConfig {
    fun build(
        account: WarpAccount,
        endpoint: String,
        dnsServers: List<String>,
        mtu: Int,
        socksPort: Int,
        httpPort: Int,
        bypassLan: Boolean
    ): String {
        val addresses = JSONArray()
        if (account.addressV4.isNotBlank()) addresses.put("${account.addressV4}/32")
        if (account.addressV6.isNotBlank()) addresses.put("${account.addressV6}/128")
        val reserved = JSONArray()
        account.reserved().forEach { reserved.put(it) }
        val settings = JSONObject().apply {
            put("secretKey", account.privateKey)
            put("address", addresses)
            put("peers", JSONArray().put(JSONObject().apply {
                put("publicKey", account.peerPublicKey)
                put("endpoint", endpoint)
                put("keepAlive", 25)
                put("allowedIPs", JSONArray().put("0.0.0.0/0").put("::/0"))
            }))
            put("mtu", 1280)
            put("noKernelTun", true)
            if (reserved.length() > 0) put("reserved", reserved)
        }
        val sniffing = JSONObject().apply {
            put("enabled", true)
            put("destOverride", JSONArray().put("http").put("tls").put("quic"))
            put("routeOnly", false)
        }
        val inbounds = JSONArray()
            .put(JSONObject().apply {
                put("tag", "socks")
                put("port", socksPort)
                put("listen", "127.0.0.1")
                put("protocol", "socks")
                put("settings", JSONObject().apply {
                    put("auth", "noauth"); put("udp", true); put("userLevel", 8)
                })
                put("sniffing", sniffing)
            })
            .put(JSONObject().apply {
                put("tag", "http")
                put("port", httpPort)
                put("listen", "127.0.0.1")
                put("protocol", "http")
                put("settings", JSONObject().put("userLevel", 8))
                put("sniffing", sniffing)
            })
            .put(JSONObject().apply {
                put("tag", "tun")
                put("protocol", "tun")
                put("settings", JSONObject().apply {
                    put("name", "xray0")
                    put("MTU", mtu)
                    put("userLevel", 8)
                })
                put("sniffing", sniffing)
            })
        val rules = JSONArray()
            .put(JSONObject().apply {
                put("type", "field")
                put("port", "53")
                put("network", "tcp,udp")
                put("outboundTag", "proxy")
            })
        if (bypassLan) {
            rules.put(JSONObject().apply {
                put("type", "field")
                put("ip", JSONArray().apply {
                    listOf(
                        "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16",
                        "127.0.0.0/8", "169.254.0.0/16", "::1/128",
                        "fc00::/7", "fe80::/10"
                    ).forEach { put(it) }
                })
                put("outboundTag", "direct")
            })
        }
        rules.put(JSONObject().apply {
            put("type", "field")
            put("network", "tcp,udp")
            put("outboundTag", "proxy")
        })
        val config = JSONObject().apply {
            put("log", JSONObject().put("loglevel", "warning"))
            put("inbounds", inbounds)
            put("outbounds", JSONArray()
                .put(JSONObject().apply {
                    put("tag", "proxy")
                    put("protocol", "wireguard")
                    put("settings", settings)
                })
                .put(JSONObject().apply {
                    put("tag", "direct")
                    put("protocol", "freedom")
                    put("settings", JSONObject().put("domainStrategy", "UseIP"))
                })
                .put(JSONObject().apply {
                    put("tag", "block")
                    put("protocol", "blackhole")
                    put("settings", JSONObject())
                })
            )
            put("stats", JSONObject())
            put("policy", JSONObject().apply {
                put("levels", JSONObject().put("8", JSONObject().apply {
                    put("handshake", 4)
                    put("connIdle", 300)
                    put("uplinkOnly", 1)
                    put("downlinkOnly", 1)
                }))
                put("system", JSONObject().apply {
                    put("statsInboundUplink", true)
                    put("statsInboundDownlink", true)
                    put("statsOutboundUplink", true)
                    put("statsOutboundDownlink", true)
                })
            })
            put("dns", JSONObject().apply {
                put("hosts", JSONObject())
                put("servers", JSONArray().apply {
                    dnsServers.ifEmpty { listOf("1.1.1.1") }.forEach { server ->
                        put(JSONObject().apply {
                            put("address", server)
                            put("port", 53)
                        })
                    }
                })
                put("queryStrategy", "UseIP")
                put("disableCache", false)
                put("tag", "dns")
            })
            put("routing", JSONObject().apply {
                put("domainStrategy", "AsIs")
                put("rules", rules)
            })
        }
        return config.toString()
    }
}
