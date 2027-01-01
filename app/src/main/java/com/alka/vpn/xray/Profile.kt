package com.alka.vpn.xray

import org.json.JSONObject
import java.net.URLDecoder
import java.util.Base64
import java.util.UUID

enum class Protocol { VLESS, VMESS, TROJAN, SHADOWSOCKS, SOCKS, HTTP }

/** One user-supplied Xray server profile (v2rayNG-style share link). */
data class Profile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val protocol: Protocol,
    val address: String,
    val port: Int,
    val credential: String, // uuid (vless/vmess) or password (trojan/ss/socks/http)
    val network: String = "tcp", // tcp, ws, grpc, httpupgrade, xhttp, kcp, quic
    val security: String = "none", // none, tls, reality
    val sni: String = "",
    val host: String = "",
    val path: String = "",
    val flow: String = "",
    val fingerprint: String = "",
    val publicKey: String = "",
    val shortId: String = "",
    val alterId: Int = 0,
    val encryption: String = "none", // vless encryption / vmess security (auto, aes-128-gcm...)
    val method: String = "", // shadowsocks cipher
    val headerType: String = "none",
    val alpn: String = "",
    val allowInsecure: Boolean = false,
    val spiderX: String = "",
    val xhttpMode: String = "",
    val seed: String = "",
    val subscriptionId: String = "",
    /** Username for SOCKS/HTTP proxy profiles; "" for every other protocol. */
    val username: String = ""
) {
    fun summary(): String = "${protocol.name.lowercase()} · $address:$port · $network" +
        if (security != "none") " · $security" else ""

    /** Flag emoji already present in the profile name (subscriptions), else globe. */
    val flagEmoji: String
        get() {
            // Regional-indicator pair = flag emoji (surrogate pairs in UTF-16).
            var i = 0
            while (i < name.length - 3) {
                val cp1 = Character.codePointAt(name, i)
                if (cp1 in 0x1F1E6..0x1F1FF) {
                    val j = i + Character.charCount(cp1)
                    if (j < name.length) {
                        val cp2 = Character.codePointAt(name, j)
                        if (cp2 in 0x1F1E6..0x1F1FF) {
                            return String(Character.toChars(cp1)) +
                                String(Character.toChars(cp2))
                        }
                    }
                }
                i += Character.charCount(cp1)
            }
            return "🌐"
        }

    /** Rebuild a share link (for copy / view-details). */
    fun toShareLink(): String {
        fun enc(v: String) = java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        val hostPart = if (address.contains(':')) "[$address]" else address
        return when (protocol) {
            Protocol.VLESS, Protocol.TROJAN -> {
                val scheme = protocol.name.lowercase()
                val params = mutableListOf<String>()
                params += "type=$network"
                params += "security=$security"
                if (encryption.isNotBlank() && protocol == Protocol.VLESS) params += "encryption=$encryption"
                if (sni.isNotBlank()) params += "sni=${enc(sni)}"
                if (host.isNotBlank()) params += "host=${enc(host)}"
                if (path.isNotBlank()) {
                    if (network == "grpc") params += "serviceName=${enc(path)}"
                    else params += "path=${enc(path)}"
                }
                if (flow.isNotBlank()) params += "flow=$flow"
                if (fingerprint.isNotBlank()) params += "fp=$fingerprint"
                if (publicKey.isNotBlank()) params += "pbk=$publicKey"
                if (shortId.isNotBlank()) params += "sid=$shortId"
                if (spiderX.isNotBlank()) params += "spx=${enc(spiderX)}"
                if (xhttpMode.isNotBlank()) params += "mode=$xhttpMode"
                if (seed.isNotBlank()) params += "seed=${enc(seed)}"
                if (headerType.isNotBlank() && headerType != "none") params += "headerType=$headerType"
                if (alpn.isNotBlank()) params += "alpn=${enc(alpn)}"
                if (allowInsecure) params += "allowInsecure=1"
                "$scheme://${enc(credential)}@$hostPart:$port?${params.joinToString("&")}#${enc(name)}"
            }
            Protocol.VMESS -> {
                val json = JSONObject().apply {
                    put("v", "2"); put("ps", name); put("add", address); put("port", port.toString())
                    put("id", credential); put("aid", alterId.toString())
                    put("scy", encryption.ifBlank { "auto" }); put("net", network)
                    put("type", headerType); put("host", host); put("path", path)
                    put("tls", if (security == "none") "" else security)
                    put("sni", sni); put("alpn", alpn); put("fp", fingerprint)
                }
                "vmess://" + Base64.getEncoder().encodeToString(json.toString().toByteArray(Charsets.UTF_8))
            }
            Protocol.SHADOWSOCKS -> {
                val userInfo = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("${method.ifBlank { "aes-256-gcm" }}:$credential".toByteArray(Charsets.UTF_8))
                "ss://$userInfo@$hostPart:$port#${enc(name)}"
            }
            Protocol.SOCKS, Protocol.HTTP -> {
                val scheme = protocol.name.lowercase()
                // Plain user:pass userinfo (parser also accepts base64).
                // "user:" (empty pass) keeps a username-only profile from
                // looking like a base64 blob on re-parse.
                val userInfo = when {
                    username.isNotBlank() -> "${enc(username)}:${enc(credential)}@"
                    credential.isNotBlank() -> ":${enc(credential)}@"
                    else -> ""
                }
                val params = mutableListOf<String>()
                if (security == "tls") {
                    params += "security=tls"
                    if (sni.isNotBlank()) params += "sni=${enc(sni)}"
                    if (allowInsecure) params += "allowInsecure=1"
                }
                val query = if (params.isEmpty()) "" else "?" + params.joinToString("&")
                "$scheme://$userInfo$hostPart:$port$query#${enc(name)}"
            }
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("protocol", protocol.name)
        put("address", address); put("port", port); put("credential", credential)
        put("network", network); put("security", security); put("sni", sni)
        put("host", host); put("path", path); put("flow", flow)
        put("fingerprint", fingerprint); put("publicKey", publicKey)
        put("shortId", shortId); put("alterId", alterId)
        put("encryption", encryption); put("method", method)
        put("headerType", headerType); put("alpn", alpn)
        put("allowInsecure", allowInsecure); put("spiderX", spiderX)
        put("xhttpMode", xhttpMode); put("seed", seed)
        put("subscriptionId", subscriptionId)
        put("username", username)
    }

    companion object {
        fun fromJson(json: JSONObject): Profile? = runCatching {
            Profile(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = json.optString("name", "سرور"),
                protocol = Protocol.valueOf(json.optString("protocol", "VLESS")),
                address = json.optString("address"),
                port = json.optInt("port", 443),
                credential = json.optString("credential"),
                network = json.optString("network", "tcp"),
                security = json.optString("security", "none"),
                sni = json.optString("sni"), host = json.optString("host"),
                path = json.optString("path"), flow = json.optString("flow"),
                fingerprint = json.optString("fingerprint"),
                publicKey = json.optString("publicKey"),
                shortId = json.optString("shortId"),
                alterId = json.optInt("alterId", 0),
                encryption = json.optString("encryption", "none"),
                method = json.optString("method"),
                headerType = json.optString("headerType", "none"),
                alpn = json.optString("alpn"),
                allowInsecure = json.optBoolean("allowInsecure", false),
                spiderX = json.optString("spiderX"),
                xhttpMode = json.optString("xhttpMode"),
                seed = json.optString("seed"),
                subscriptionId = json.optString("subscriptionId"),
                // Absent in profiles saved before SOCKS/HTTP existed.
                username = json.optString("username")
            )
        }.getOrNull()
    }
}

/**
 * Parser for v2rayNG-style share links: vless://, vmess://, trojan://,
 * ss://, socks:// and http://.
 * Pure JVM (java.util.Base64) so it is unit-testable without Android.
 */
object LinkParser {

    fun parseMany(text: String, subscriptionId: String = ""): List<Profile> =
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            .mapNotNull { parse(it, subscriptionId) }

    fun parse(link: String, subscriptionId: String = ""): Profile? {
        val trimmed = link.trim()
        return runCatching {
            when {
                trimmed.startsWith("vless://", true) ->
                    parseUriStyle(trimmed, Protocol.VLESS, subscriptionId)
                trimmed.startsWith("trojan://", true) ->
                    parseUriStyle(trimmed, Protocol.TROJAN, subscriptionId)
                trimmed.startsWith("vmess://", true) ->
                    parseVmess(trimmed, subscriptionId)
                trimmed.startsWith("ss://", true) ->
                    parseShadowsocks(trimmed, subscriptionId)
                trimmed.startsWith("socks://", true) ->
                    parseProxyStyle(trimmed, Protocol.SOCKS, subscriptionId)
                trimmed.startsWith("http://", true) ->
                    parseProxyStyle(trimmed, Protocol.HTTP, subscriptionId)
                else -> null
            }
        }.getOrNull()
    }

    /** Decode a subscription body: base64 (maybe url-safe, maybe plain lines). */
    fun parseSubscriptionBody(body: String, subscriptionId: String): List<Profile> {
        val direct = parseMany(body, subscriptionId)
        if (direct.isNotEmpty()) return direct
        val cleaned = body.trim().replace("\n", "").replace("\r", "")
        val decoded = decodeBase64(cleaned) ?: return emptyList()
        return parseMany(decoded, subscriptionId)
    }

    // --- vless / trojan -------------------------------------------------------

    private fun parseUriStyle(link: String, protocol: Protocol, subId: String): Profile? {
        val (main, fragment) = splitFragment(link)
        val afterScheme = main.substringAfter("://")
        val atIndex = afterScheme.lastIndexOf('@')
        if (atIndex <= 0) return null
        val credential = urlDecode(afterScheme.substring(0, atIndex))
        val hostPortQuery = afterScheme.substring(atIndex + 1)
        val (hostPort, query) = splitQuery(hostPortQuery)
        val (address, port) = parseHostPort(hostPort) ?: return null
        val params = parseQuery(query)
        val network = normalizeNetwork(params["type"] ?: "tcp")
        val security = (params["security"] ?: if (protocol == Protocol.TROJAN) "tls" else "none")
            .lowercase()
        return Profile(
            name = fragment.ifBlank { "$address:$port" },
            protocol = protocol,
            address = address, port = port, credential = credential,
            network = network, security = security,
            sni = params["sni"] ?: params["peer"] ?: "",
            host = (params["host"] ?: params["authority"] ?: "").substringBefore(","),
            path = params["path"] ?: params["serviceName"] ?: "",
            flow = params["flow"] ?: "",
            fingerprint = params["fp"] ?: "",
            publicKey = params["pbk"] ?: "",
            shortId = params["sid"] ?: "",
            encryption = params["encryption"] ?: "none",
            headerType = params["headerType"] ?: "none",
            alpn = params["alpn"] ?: "",
            allowInsecure = params["allowInsecure"] == "1" || params["allowInsecure"] == "true" ||
                params["insecure"] == "1" || params["insecure"] == "true",
            spiderX = params["spx"] ?: "",
            xhttpMode = params["mode"] ?: "",
            seed = params["seed"] ?: "",
            subscriptionId = subId
        )
    }

    // --- vmess ----------------------------------------------------------------

    private fun parseVmess(link: String, subId: String): Profile? {
        // URI style: vmess://uuid@host:port?type=ws&security=tls#name
        if (link.substringAfter("://").contains("@")) {
            return parseUriStyle(link, Protocol.VMESS, subId)?.copy(
                encryption = "auto"
            )
        }
        val payload = link.substringAfter("://").substringBefore("#").trim()
        val jsonText = decodeBase64(payload) ?: return null
        val json = JSONObject(jsonText)
        val address = json.optString("add").ifBlank { return null }
        val port = json.optString("port").toIntOrNull() ?: json.optInt("port", 0)
        if (port <= 0) return null
        val tls = json.optString("tls").lowercase()
        return Profile(
            name = json.optString("ps").ifBlank { "$address:$port" },
            protocol = Protocol.VMESS,
            address = address, port = port,
            credential = json.optString("id"),
            network = normalizeNetwork(json.optString("net", "tcp")),
            security = if (tls == "tls" || tls == "reality") tls else "none",
            sni = json.optString("sni"),
            host = json.optString("host"),
            path = json.optString("path"),
            fingerprint = json.optString("fp"),
            publicKey = json.optString("pbk"),
            shortId = json.optString("sid"),
            alterId = json.optString("aid").toIntOrNull() ?: json.optInt("aid", 0),
            encryption = json.optString("scy", "auto").ifBlank { "auto" },
            headerType = json.optString("type", "none").ifBlank { "none" },
            alpn = json.optString("alpn"),
            subscriptionId = subId
        )
    }

    // --- shadowsocks ----------------------------------------------------------

    private fun parseShadowsocks(link: String, subId: String): Profile? {
        val (main, fragment) = splitFragment(link)
        val body = main.substringAfter("://")
        // SIP002: ss://base64(method:password)@host:port/?plugin=...
        // Legacy: ss://base64(method:password@host:port)
        val (method, password, hostPort) = if (body.contains("@")) {
            val atIndex = body.lastIndexOf('@')
            val userInfo = body.substring(0, atIndex)
            val decoded = decodeBase64(userInfo) ?: urlDecode(userInfo)
            val colon = decoded.indexOf(':')
            if (colon <= 0) return null
            Triple(
                decoded.substring(0, colon), decoded.substring(colon + 1),
                body.substring(atIndex + 1).substringBefore("?").substringBefore("/")
            )
        } else {
            val decoded = decodeBase64(body.substringBefore("?")) ?: return null
            val atIndex = decoded.lastIndexOf('@')
            if (atIndex <= 0) return null
            val userInfo = decoded.substring(0, atIndex)
            val colon = userInfo.indexOf(':')
            if (colon <= 0) return null
            Triple(
                userInfo.substring(0, colon), userInfo.substring(colon + 1),
                decoded.substring(atIndex + 1)
            )
        }
        val (address, port) = parseHostPort(hostPort) ?: return null
        return Profile(
            name = fragment.ifBlank { "$address:$port" },
            protocol = Protocol.SHADOWSOCKS,
            address = address, port = port, credential = password,
            method = method, subscriptionId = subId
        )
    }

    // --- socks / http proxy ---------------------------------------------------

    /**
     * socks://[user:pass@]host:port#name and http:// likewise. The userinfo
     * may also be base64(user:pass) (v2rayNG style). Optional query:
     * ?security=tls&sni=...&allowInsecure=1 for a TLS-wrapped proxy.
     * credential holds the password, [Profile.username] the username.
     */
    private fun parseProxyStyle(link: String, protocol: Protocol, subId: String): Profile? {
        val (main, fragment) = splitFragment(link)
        val afterScheme = main.substringAfter("://")
        val atIndex = afterScheme.lastIndexOf('@')
        val (username, password, hostPortQuery) = if (atIndex >= 0) {
            val (user, pass) = decodeProxyUserInfo(afterScheme.substring(0, atIndex))
            Triple(user, pass, afterScheme.substring(atIndex + 1))
        } else {
            Triple("", "", afterScheme)
        }
        val (hostPort, query) = splitQuery(hostPortQuery)
        val (address, port) = parseHostPort(hostPort) ?: return null
        if (address.isBlank() || port !in 1..65535) return null
        val params = parseQuery(query)
        val security = (params["security"] ?: "none").lowercase()
        return Profile(
            name = fragment.ifBlank { "$address:$port" },
            protocol = protocol,
            address = address, port = port, credential = password,
            username = username,
            network = "tcp",
            security = if (security == "tls") "tls" else "none",
            sni = params["sni"] ?: params["peer"] ?: "",
            allowInsecure = params["allowInsecure"] == "1" ||
                params["allowInsecure"] == "true" ||
                params["insecure"] == "1" || params["insecure"] == "true",
            subscriptionId = subId
        )
    }

    /**
     * Plain "user:pass" (url-decoded, password may contain ':'), a bare
     * username, or base64("user:pass") / base64url. A colon-less blob is
     * only treated as base64 when it round-trips canonically and decodes to
     * printable "user:pass" text, so plain usernames stay usernames.
     */
    private fun decodeProxyUserInfo(raw: String): Pair<String, String> {
        val colon = raw.indexOf(':')
        if (colon >= 0) {
            return urlDecode(raw.substring(0, colon)) to urlDecode(raw.substring(colon + 1))
        }
        val decoded = decodeBase64(raw)
        if (decoded != null && decoded.contains(':') &&
            decoded.all { it.code in 32..126 } && isCanonicalBase64(raw)
        ) {
            val sep = decoded.indexOf(':')
            return decoded.substring(0, sep) to decoded.substring(sep + 1)
        }
        return urlDecode(raw) to ""
    }

    private fun isCanonicalBase64(raw: String): Boolean {
        val cleaned = raw.trim()
        if (cleaned.length < 4 || cleaned.length % 4 == 1) return false
        if (!cleaned.all { it.isLetterOrDigit() || it in "+/_-=" }) return false
        val decoded = runCatching {
            val normalized = cleaned.replace('-', '+').replace('_', '/')
            Base64.getDecoder().decode(normalized + "=".repeat((4 - normalized.length % 4) % 4))
        }.getOrNull() ?: return false
        val reEncoded = Base64.getEncoder().encodeToString(decoded).trimEnd('=')
        val urlEncoded = Base64.getUrlEncoder().withoutPadding().encodeToString(decoded)
        val given = cleaned.trimEnd('=')
        return given == reEncoded || given == urlEncoded
    }

    // --- helpers --------------------------------------------------------------

    private fun normalizeNetwork(raw: String): String = when (raw.lowercase()) {
        "tcp", "raw" -> "tcp"
        "ws", "websocket" -> "ws"
        "grpc" -> "grpc"
        "httpupgrade" -> "httpupgrade"
        "xhttp", "splithttp" -> "xhttp"
        "kcp", "mkcp" -> "kcp"
        "quic" -> "quic"
        "h2", "http" -> "http"
        else -> raw.lowercase()
    }

    private fun splitFragment(link: String): Pair<String, String> {
        val idx = link.indexOf('#')
        return if (idx < 0) link to ""
        else link.substring(0, idx) to urlDecode(link.substring(idx + 1))
    }

    private fun splitQuery(s: String): Pair<String, String> {
        val idx = s.indexOf('?')
        return if (idx < 0) s.substringBefore("/") to ""
        else s.substring(0, idx).substringBefore("/") to s.substring(idx + 1)
    }

    private fun parseHostPort(hostPort: String): Pair<String, Int>? {
        val hp = hostPort.trim().removeSuffix("/")
        if (hp.startsWith("[")) { // IPv6 literal
            val close = hp.indexOf(']')
            if (close < 0) return null
            val address = hp.substring(1, close)
            val port = hp.substring(close + 1).removePrefix(":").toIntOrNull() ?: return null
            return address to port
        }
        val colon = hp.lastIndexOf(':')
        if (colon <= 0) return null
        val port = hp.substring(colon + 1).toIntOrNull() ?: return null
        return hp.substring(0, colon) to port
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split('&').mapNotNull { pair ->
            val eq = pair.indexOf('=')
            if (eq < 0) null
            else urlDecode(pair.substring(0, eq)) to urlDecode(pair.substring(eq + 1))
        }.toMap()
    }

    private fun urlDecode(s: String): String =
        runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    fun decodeBase64(raw: String): String? {
        val cleaned = raw.trim().replace("-", "+").replace("_", "/")
        val padded = cleaned + "=".repeat((4 - cleaned.length % 4) % 4)
        return runCatching { String(Base64.getDecoder().decode(padded), Charsets.UTF_8) }
            .getOrNull()
    }
}
