package com.alka.vpn.xray

import org.json.JSONArray
import org.json.JSONObject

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
        withTun: Boolean = true
    ): String {
        val config = baseConfig(profile)
        val inbounds = JSONArray().put(socksInbound()).put(httpInbound())
        if (withTun) inbounds.put(tunInbound(mtu))
        config.put("inbounds", inbounds)
        config.put("stats", JSONObject())
        config.put("policy", policy())
        config.put("dns", dns(dnsServers))
        config.put("routing", routing())
        return config.toString()
    }

    /**
     * Minimal config for measureOutboundDelay, mirroring v2rayNG's
     * postProcessForSpeedtest: inbounds, routing, dns, stats and policy are
     * stripped so a ping never collides with the running core's ports and
     * never depends on TUN/DNS state.
     */
    fun buildForPing(profile: Profile): String {
        val config = JSONObject()
        config.put("log", JSONObject().put("loglevel", "warning"))
        config.put("outbounds", JSONArray()
            .put(outbound(profile))
            .put(directOutbound())
            .put(blockOutbound())
        )
        return config.toString()
    }

    private fun baseConfig(profile: Profile): JSONObject {
        val config = JSONObject()
        config.put("log", JSONObject().put("loglevel", "warning"))
        config.put("outbounds", JSONArray()
            .put(outbound(profile))
            .put(directOutbound())
            .put(blockOutbound())
        )
        return config
    }

    private fun sniffing(): JSONObject = JSONObject().apply {
        put("enabled", true)
        put("destOverride", JSONArray().put("http").put("tls").put("quic"))
        put("routeOnly", false)
    }

    private fun socksInbound(): JSONObject = JSONObject().apply {
        put("tag", "socks")
        put("port", SOCKS_PORT)
        put("listen", "127.0.0.1")
        put("protocol", "socks")
        put("settings", JSONObject().apply {
            put("auth", "noauth"); put("udp", true); put("userLevel", 8)
        })
        put("sniffing", sniffing())
    }

    private fun httpInbound(): JSONObject = JSONObject().apply {
        put("tag", "http")
        put("port", HTTP_PORT)
        put("listen", "127.0.0.1")
        put("protocol", "http")
        put("settings", JSONObject().put("userLevel", 8))
        put("sniffing", sniffing())
    }

    private fun tunInbound(mtu: Int): JSONObject = JSONObject().apply {
        put("tag", "tun")
        put("protocol", "tun")
        put("settings", JSONObject().apply {
            put("name", "xray0")
            put("MTU", mtu)
            put("userLevel", 8)
        })
        put("sniffing", sniffing())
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

    private fun dns(dnsServers: List<String>): JSONObject = JSONObject().apply {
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
    }

    private fun routing(): JSONObject = JSONObject().apply {
        put("domainStrategy", "AsIs")
        put("rules", JSONArray()
            // DNS first: port-53 traffic must go through the proxy even if a
            // LAN resolver is configured (no DNS leak).
            .put(JSONObject().apply {
                put("type", "field")
                put("port", "53")
                put("network", "tcp,udp")
                put("outboundTag", "proxy")
            })
            // Private/reserved ranges go direct (explicit CIDRs, no geo files).
            .put(JSONObject().apply {
                put("type", "field")
                put("ip", JSONArray().apply { PRIVATE_CIDRS.forEach { put(it) } })
                put("outboundTag", "direct")
            })
            // Explicit catch-all so nothing silently falls to "direct".
            .put(JSONObject().apply {
                put("type", "field")
                put("network", "tcp,udp")
                put("outboundTag", "proxy")
            })
        )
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

    private fun outbound(profile: Profile): JSONObject {
        val out = JSONObject()
        out.put("tag", "proxy")
        when (profile.protocol) {
            Protocol.VLESS -> {
                out.put("protocol", "vless")
                out.put("settings", JSONObject().put("vnext", JSONArray().put(
                    JSONObject().apply {
                        put("address", profile.address)
                        put("port", profile.port)
                        put("users", JSONArray().put(JSONObject().apply {
                            put("id", profile.credential)
                            put("encryption", profile.encryption.ifBlank { "none" })
                            if (profile.flow.isNotBlank()) put("flow", profile.flow)
                            put("level", 8)
                        }))
                    }
                )))
            }
            Protocol.VMESS -> {
                out.put("protocol", "vmess")
                out.put("settings", JSONObject().put("vnext", JSONArray().put(
                    JSONObject().apply {
                        put("address", profile.address)
                        put("port", profile.port)
                        put("users", JSONArray().put(JSONObject().apply {
                            put("id", profile.credential)
                            put("alterId", profile.alterId)
                            put("security", profile.encryption.ifBlank { "auto" })
                            put("level", 8)
                        }))
                    }
                )))
            }
            Protocol.TROJAN -> {
                out.put("protocol", "trojan")
                out.put("settings", JSONObject().put("servers", JSONArray().put(
                    JSONObject().apply {
                        put("address", profile.address)
                        put("port", profile.port)
                        put("password", profile.credential)
                        if (profile.flow.isNotBlank()) put("flow", profile.flow)
                        put("level", 8)
                    }
                )))
            }
            Protocol.SHADOWSOCKS -> {
                out.put("protocol", "shadowsocks")
                out.put("settings", JSONObject().put("servers", JSONArray().put(
                    JSONObject().apply {
                        put("address", profile.address)
                        put("port", profile.port)
                        put("method", profile.method.ifBlank { "aes-256-gcm" })
                        put("password", profile.credential)
                        put("level", 8)
                    }
                )))
            }
        }
        out.put("streamSettings", streamSettings(profile))
        // Mux off: breaks REALITY/Vision flows and some ws servers; v2rayNG
        // also defaults it off for these profiles.
        out.put("mux", JSONObject().put("enabled", false))
        return out
    }

    private fun streamSettings(profile: Profile): JSONObject {
        val stream = JSONObject()
        stream.put("network", profile.network)
        stream.put("security", profile.security)
        when (profile.security) {
            "tls" -> stream.put("tlsSettings", JSONObject().apply {
                put("allowInsecure", profile.allowInsecure)
                val serverName = profile.sni.ifBlank { profile.host }
                if (serverName.isNotBlank()) put("serverName", serverName)
                if (profile.fingerprint.isNotBlank()) put("fingerprint", profile.fingerprint)
                if (profile.alpn.isNotBlank()) {
                    put("alpn", JSONArray().apply {
                        profile.alpn.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                            .forEach { put(it) }
                    })
                }
            })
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
}
