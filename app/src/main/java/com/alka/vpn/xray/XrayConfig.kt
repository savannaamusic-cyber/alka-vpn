package com.alka.vpn.xray

import org.json.JSONArray
import org.json.JSONObject

/**
 * User-tunable core options (Settings -> XrayEngine -> here). Defaults match
 * AppSettings defaults, so build() without options keeps the old behaviour
 * except DNS queryStrategy, which is UseIPv4 unless [ipv6Enabled].
 */
data class XrayOptions(
    val muxEnabled: Boolean = false,
    val sniffingEnabled: Boolean = true,
    val socksPort: Int = 10808,
    val httpPort: Int = 10809,
    val bypassLan: Boolean = true,
    val ipv6Enabled: Boolean = false,
    val allowInsecureOverride: Boolean = false,
    val directDomains: List<String> = emptyList(),
    val proxyDomains: List<String> = emptyList(),
    val blockDomains: List<String> = emptyList()
)

/**
 * Builds a real Xray-core JSON config for a profile, following the v2rayNG
 * template (v2ray_config_with_tun.json): socks inbound (+ tun inbound when
 * the TUN fd is handed to the core), userLevel 8 policy, freedom direct with
 * happy-eyeballs sockopt, AsIs routing.
 *
 * No geoip.dat/geosite.dat are bundled, so routing must NEVER reference
 * geoip:/geosite: (that crashed the core in v1.2: "failed to open
 * geoip.dat"). Private ranges are explicit CIDRs.
 */
object XrayConfig {

    const val SOCKS_PORT = 10808
    const val HTTP_PORT = 10809

    /** Explicit private/reserved ranges bypassed direct (replaces geoip:private). */
    val PRIVATE_CIDRS = listOf(
        "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8",
        "169.254.0.0/16", "::1/128", "fc00::/7", "fe80::/10"
    )

    /**
     * Full runtime config. When [withTun] is true a "tun" inbound is added
     * and the caller must pass the TUN fd to CoreController.startLoop —
     * exactly how v2rayNG runs the core. The socks inbound stays available
     * for exit-location / speed-test / health checks.
     */
    fun build(
        profile: Profile,
        dnsServers: List<String>,
        mtu: Int = 1400,
        withTun: Boolean = true,
        options: XrayOptions = XrayOptions()
    ): String {
        val config = baseConfig(profile, options)
        val inbounds = JSONArray()
            .put(socksInbound(options)).put(httpInbound(options))
        if (withTun) inbounds.put(tunInbound(mtu, options))
        config.put("inbounds", inbounds)
        config.put("stats", JSONObject())
        config.put("policy", policy())
        config.put("dns", dns(dnsServers, options))
        config.put("routing", routing(options))
        return config.toString()
    }

    /**
     * Minimal config for measureOutboundDelay, mirroring v2rayNG's
     * postProcessForSpeedtest: inbounds, routing, dns, stats and policy are
     * stripped so a ping never collides with the running core's ports and
     * never depends on TUN/DNS state.
     */
    fun buildForPing(
        profile: Profile,
        options: XrayOptions = XrayOptions()
    ): String {
        val config = JSONObject()
        config.put("log", JSONObject().put("loglevel", "warning"))
        config.put("outbounds", JSONArray()
            .put(outbound(profile, options))
            .put(directOutbound())
            .put(blockOutbound())
        )
        return config.toString()
    }

    private fun baseConfig(profile: Profile, options: XrayOptions): JSONObject {
        val config = JSONObject()
        config.put("log", JSONObject().put("loglevel", "warning"))
        config.put("outbounds", JSONArray()
            .put(outbound(profile, options))
            .put(directOutbound())
            .put(blockOutbound())
        )
        return config
    }

    private fun sniffing(options: XrayOptions): JSONObject = JSONObject().apply {
        put("enabled", options.sniffingEnabled)
        if (options.sniffingEnabled) {
            put("destOverride", JSONArray().put("http").put("tls").put("quic"))
            put("routeOnly", false)
        }
    }

    private fun socksInbound(options: XrayOptions): JSONObject = JSONObject().apply {
        put("tag", "socks")
        put("port", options.socksPort)
        put("listen", "127.0.0.1")
        put("protocol", "socks")
        put("settings", JSONObject().apply {
            put("auth", "noauth"); put("udp", true); put("userLevel", 8)
        })
        put("sniffing", sniffing(options))
    }

    private fun httpInbound(options: XrayOptions): JSONObject = JSONObject().apply {
        put("tag", "http")
        put("port", options.httpPort)
        put("listen", "127.0.0.1")
        put("protocol", "http")
        put("settings", JSONObject().put("userLevel", 8))
        put("sniffing", sniffing(options))
    }

    private fun tunInbound(mtu: Int, options: XrayOptions): JSONObject =
        JSONObject().apply {
            put("tag", "tun")
            put("protocol", "tun")
            put("settings", JSONObject().apply {
                put("name", "xray0")
                put("MTU", mtu)
                put("userLevel", 8)
            })
            put("sniffing", sniffing(options))
        }

    private fun policy(): JSONObject = JSONObject().apply {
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
    }

    private fun dns(
        dnsServers: List<String>,
        options: XrayOptions
    ): JSONObject = JSONObject().apply {
        put("hosts", JSONObject())
        put("servers", JSONArray().apply {
            dnsServers.ifEmpty { listOf("1.1.1.1") }.forEach { server ->
                put(JSONObject().apply {
                    put("address", server)
                    put("port", 53)
                })
            }
        })
        put("queryStrategy", if (options.ipv6Enabled) "UseIP" else "UseIPv4")
        put("disableCache", false)
        put("tag", "dns")
    }

    /**
     * Rule order: DNS (port 53) -> custom domain rules (block, direct,
     * proxy) -> private CIDRs direct (only when bypassLan) -> catch-all
     * proxy. Custom rules sit right after DNS so an explicit user rule wins
     * over the LAN bypass, and DNS can never leak through a direct rule.
     * No geoip:/geosite: ever (no data files bundled); user entries that
     * reference them are dropped in [normalizeDomainRule].
     */
    private fun routing(options: XrayOptions): JSONObject = JSONObject().apply {
        put("domainStrategy", "AsIs")
        val rules = JSONArray()
        // DNS first: port-53 traffic must go through the proxy even if a
        // LAN resolver is configured (no DNS leak).
        rules.put(JSONObject().apply {
            put("type", "field")
            put("port", "53")
            put("network", "tcp,udp")
            put("outboundTag", "proxy")
        })
        // Custom domain rules, block first so a blocked domain can never be
        // resurrected by a broader direct/proxy entry below it.
        fun domainRule(domains: List<String>, tag: String) {
            val normalized = domains.mapNotNull { normalizeDomainRule(it) }.distinct()
            if (normalized.isEmpty()) return
            rules.put(JSONObject().apply {
                put("type", "field")
                put("domain", JSONArray().apply { normalized.forEach { put(it) } })
                put("outboundTag", tag)
            })
        }
        domainRule(options.blockDomains, "block")
        domainRule(options.directDomains, "direct")
        domainRule(options.proxyDomains, "proxy")
        // Private/reserved ranges go direct (explicit CIDRs, no geo files),
        // unless the user turned the LAN bypass off.
        if (options.bypassLan) {
            rules.put(JSONObject().apply {
                put("type", "field")
                put("ip", JSONArray().apply { PRIVATE_CIDRS.forEach { put(it) } })
                put("outboundTag", "direct")
            })
        }
        // Explicit catch-all so nothing silently falls to "direct".
        rules.put(JSONObject().apply {
            put("type", "field")
            put("network", "tcp,udp")
            put("outboundTag", "proxy")
        })
        put("rules", rules)
    }

    /**
     * One user routing entry -> an Xray domain matcher, or null to drop it.
     * "example.com", "https://example.com/path" and "*.example.com" become
     * "domain:example.com"; an explicit domain:/full:/keyword:/regexp:
     * prefix is kept as-is (regexp/keyword bodies are never mangled).
     * geoip:/geosite: entries are dropped: no data files are bundled.
     */
    private fun normalizeDomainRule(raw: String): String? {
        val entry = raw.trim()
        if (entry.isEmpty()) return null
        val lower = entry.lowercase()
        if (lower.startsWith("geoip:") || lower.startsWith("geosite:")) return null
        for (prefix in listOf("domain:", "full:", "keyword:", "regexp:")) {
            if (lower.startsWith(prefix)) {
                val body = entry.substring(prefix.length).trim()
                if (body.isEmpty()) return null
                // Host-like bodies still get scheme/path stripped; keyword
                // and regexp bodies are literal matchers, keep them intact.
                return if (prefix == "domain:" || prefix == "full:") {
                    val host = normalizeHost(body) ?: return null
                    prefix + host
                } else {
                    prefix + body
                }
            }
        }
        val host = normalizeHost(entry) ?: return null
        return "domain:$host"
    }

    /** "https://WWW.Example.com:8443/a?b" -> "www.example.com". */
    private fun normalizeHost(raw: String): String? {
        var host = raw.trim()
        if (host.contains("://")) host = host.substringAfter("://")
        host = host.substringBefore('/').substringBefore('?').substringBefore('#')
        if (host.startsWith("*.")) host = host.substring(2)
        // Strip a :port suffix (but leave a bare IPv6 literal alone).
        if (!host.startsWith("[") && host.count { it == ':' } == 1) {
            host = host.substringBefore(':')
        }
        host = host.trim().trimEnd('.').lowercase()
        return host.ifBlank { null }
    }

    private fun directOutbound(): JSONObject = JSONObject().apply {
        put("tag", "direct")
        put("protocol", "freedom")
        put("settings", JSONObject().put("domainStrategy", "UseIP"))
        put("streamSettings", JSONObject().put("sockopt", JSONObject().apply {
            put("domainStrategy", "UseIP")
            put("happyEyeballs", JSONObject().apply {
                put("tryDelayMs", 250)
                put("interleave", 2)
            })
        }))
    }

    private fun blockOutbound(): JSONObject = JSONObject().apply {
        put("tag", "block")
        put("protocol", "blackhole")
        put("settings", JSONObject())
    }

    /**
     * Flat outbound settings. Xray-core >= v26.12.22 (our libv2ray is
     * v26.12.31) REMOVED the nested forms: "settings.vnext" (VLESS/VMess)
     * and "settings.servers" (Trojan/Shadowsocks) now fail config parsing
     * with PrintRemovedFeatureError. Verified against XTLS/Xray-core
     * infra/conf/{vless,vmess,trojan,shadowsocks}.go:
     *  - VLessOutboundConfig: address, port, level, email, id, flow, seed,
     *    encryption, multiplex
     *  - VMessOutboundConfig: address, port, level, email, id, security,
     *    experiments, multiplex (no alterId anymore)
     *  - TrojanClientConfig: address, port, level, email, password (no flow)
     *  - ShadowsocksClientConfig: address, port, level, email, method, password
     * The old outbound-level "mux" is also gone (settings.multiplex now);
     * it is emitted only when the user enabled mux AND the profile has no
     * flow (Vision/REALITY must never be multiplexed).
     *
     * SOCKS/HTTP outbounds are flat too (v2rayNG CoreOutboundBuilder):
     * {address, port, level:8} plus user/pass when a username is set.
     */
    private fun outbound(profile: Profile, options: XrayOptions): JSONObject {
        val out = JSONObject()
        out.put("tag", "proxy")
        val settings = JSONObject().apply {
            put("address", profile.address)
            put("port", profile.port)
            put("level", 8)
        }
        when (profile.protocol) {
            Protocol.VLESS -> {
                out.put("protocol", "vless")
                settings.put("id", profile.credential)
                settings.put("encryption", profile.encryption.ifBlank { "none" })
                if (profile.flow.isNotBlank()) settings.put("flow", profile.flow)
            }
            Protocol.VMESS -> {
                out.put("protocol", "vmess")
                settings.put("id", profile.credential)
                settings.put("security", profile.encryption.ifBlank { "auto" })
            }
            Protocol.TROJAN -> {
                out.put("protocol", "trojan")
                settings.put("password", profile.credential)
            }
            Protocol.SHADOWSOCKS -> {
                out.put("protocol", "shadowsocks")
                settings.put("method", profile.method.ifBlank { "aes-256-gcm" })
                settings.put("password", profile.credential)
            }
            Protocol.SOCKS, Protocol.HTTP -> {
                out.put(
                    "protocol",
                    if (profile.protocol == Protocol.SOCKS) "socks" else "http"
                )
                if (profile.username.isNotBlank()) {
                    settings.put("user", profile.username)
                    settings.put("pass", profile.credential)
                }
            }
        }
        if (options.muxEnabled && profile.flow.isBlank() &&
            (profile.protocol == Protocol.VLESS || profile.protocol == Protocol.VMESS)
        ) {
            settings.put("multiplex", JSONObject().apply {
                put("enabled", true)
                put("concurrency", 8)
            })
        }
        out.put("settings", settings)
        out.put("streamSettings", streamSettings(profile, options))
        return out
    }

    private fun streamSettings(
        profile: Profile,
        options: XrayOptions
    ): JSONObject {
        val stream = JSONObject()
        // SOCKS/HTTP proxies: plain tcp, no transport settings; TLS only
        // when the profile explicitly says so.
        if (profile.protocol == Protocol.SOCKS ||
            profile.protocol == Protocol.HTTP
        ) {
            stream.put("network", "tcp")
            if (profile.security == "tls") {
                stream.put("security", "tls")
                stream.put("tlsSettings", tlsSettings(profile, options))
            } else {
                stream.put("security", "none")
            }
            return stream
        }
        stream.put("network", profile.network)
        stream.put("security", profile.security)
        when (profile.security) {
            "tls" -> stream.put("tlsSettings", tlsSettings(profile, options))
            "reality" -> stream.put("realitySettings", JSONObject().apply {
                put("show", false)
                val serverName = profile.sni.ifBlank { profile.host }
                if (serverName.isNotBlank()) put("serverName", serverName)
                put("fingerprint", profile.fingerprint.ifBlank { "chrome" })
                put("publicKey", profile.publicKey)
                put("shortId", profile.shortId)
                put("spiderX", profile.spiderX.ifBlank { "/" })
            })
        }
        when (profile.network) {
            "ws" -> stream.put("wsSettings", JSONObject().apply {
                // Early-data hint may ride in the path as ?ed=2048.
                val rawPath = profile.path.ifBlank { "/" }
                val pathOnly = rawPath.substringBefore("?ed=")
                put("path", pathOnly.ifBlank { "/" })
                val ed = rawPath.substringAfter("?ed=", "").toIntOrNull()
                if (ed != null && ed > 0) put("maxEarlyData", ed)
                if (profile.host.isNotBlank()) {
                    put("headers", JSONObject().put("Host", profile.host))
                }
            })
            "grpc" -> stream.put("grpcSettings", JSONObject().apply {
                put("serviceName", profile.path)
                if (profile.host.isNotBlank()) put("authority", profile.host)
                put("multiMode", false)
            })
            "httpupgrade" -> stream.put("httpupgradeSettings", JSONObject().apply {
                put("path", profile.path.ifBlank { "/" })
                if (profile.host.isNotBlank()) put("host", profile.host)
            })
            "xhttp" -> stream.put("xhttpSettings", JSONObject().apply {
                put("path", profile.path.ifBlank { "/" })
                if (profile.host.isNotBlank()) put("host", profile.host)
                put("mode", profile.xhttpMode.ifBlank { "auto" })
            })
            "http" -> stream.put("httpSettings", JSONObject().apply {
                put("path", profile.path.ifBlank { "/" })
                if (profile.host.isNotBlank()) {
                    put("host", JSONArray().put(profile.host))
                }
            })
            "kcp" -> stream.put("kcpSettings", JSONObject().apply {
                put("mtu", 1350); put("tti", 50)
                put("uplinkCapacity", 12); put("downlinkCapacity", 100)
                put("congestion", false); put("readBufferSize", 2); put("writeBufferSize", 2)
                put("header", JSONObject().put("type", profile.headerType.ifBlank { "none" }))
                if (profile.seed.isNotBlank()) put("seed", profile.seed)
            })
            "quic" -> stream.put("quicSettings", JSONObject().apply {
                put("security", "none")
                put("key", "")
                put("header", JSONObject().put("type", profile.headerType.ifBlank { "none" }))
            })
            "tcp" -> {
                if (profile.headerType == "http") {
                    stream.put("tcpSettings", JSONObject().put("header", JSONObject().apply {
                        put("type", "http")
                        put("request", JSONObject().apply {
                            put("version", "1.1"); put("method", "GET")
                            put("path", JSONArray().put(profile.path.ifBlank { "/" }))
                            if (profile.host.isNotBlank()) {
                                put("headers", JSONObject().put(
                                    "Host", JSONArray().put(profile.host)
                                ))
                            }
                        })
                    }))
                }
            }
        }
        return stream
    }

    private fun tlsSettings(
        profile: Profile,
        options: XrayOptions
    ): JSONObject = JSONObject().apply {
        // The settings override forces allowInsecure on for every TLS
        // outbound; it never turns a profile's own flag off.
        put(
            "allowInsecure",
            profile.allowInsecure || options.allowInsecureOverride
        )
        val serverName = profile.sni.ifBlank { profile.host }
        if (serverName.isNotBlank()) put("serverName", serverName)
        if (profile.fingerprint.isNotBlank()) put("fingerprint", profile.fingerprint)
        if (profile.alpn.isNotBlank()) {
            put("alpn", JSONArray().apply {
                profile.alpn.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    .forEach { put(it) }
            })
        }
    }
}
