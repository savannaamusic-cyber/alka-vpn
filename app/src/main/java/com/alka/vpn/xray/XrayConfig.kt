package com.alka.vpn.xray

import org.json.JSONArray
import org.json.JSONObject

/** Builds a real Xray-core JSON config for a profile (v2rayNG-style). */
object XrayConfig {

    const val SOCKS_PORT = 10808
    const val DNS_PORT = 10853

    /** Explicit private/reserved ranges bypassed direct (replaces geoip:private). */
    val PRIVATE_CIDRS = listOf(
        "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "127.0.0.0/8",
        "169.254.0.0/16", "::1/128", "fc00::/7", "fe80::/10"
    )

    fun build(profile: Profile, dnsServers: List<String>): String {
        val config = JSONObject()
        config.put("log", JSONObject().put("loglevel", "warning"))
        config.put("inbounds", JSONArray()
            .put(JSONObject().apply {
                put("tag", "socks")
                put("port", SOCKS_PORT)
                put("listen", "127.0.0.1")
                put("protocol", "socks")
                put("settings", JSONObject().apply {
                    put("auth", "noauth"); put("udp", true)
                })
                put("sniffing", JSONObject().apply {
                    put("enabled", true)
                    put("destOverride", JSONArray().put("http").put("tls").put("quic"))
                    put("routeOnly", true)
                })
            })
        )
        config.put("outbounds", JSONArray()
            .put(outbound(profile))
            .put(JSONObject().apply {
                put("tag", "direct"); put("protocol", "freedom")
                put("settings", JSONObject().put("domainStrategy", "UseIP"))
            })
            .put(JSONObject().apply {
                put("tag", "block"); put("protocol", "blackhole")
                put("settings", JSONObject())
            })
        )
        // Traffic counters (queryStats via libv2ray); harmless without an API inbound.
        config.put("stats", JSONObject())
        config.put("policy", JSONObject().apply {
            put("system", JSONObject().apply {
                put("statsInboundUplink", true)
                put("statsInboundDownlink", true)
                put("statsOutboundUplink", true)
                put("statsOutboundDownlink", true)
            })
        })
        config.put("dns", JSONObject().apply {
            put("servers", JSONArray().apply {
                dnsServers.ifEmpty { listOf("1.1.1.1") }.forEach { put(it) }
            })
            put("queryStrategy", "UseIP")
            put("tag", "dns")
        })
        config.put("routing", JSONObject().apply {
            // No geoip.dat/geosite.dat are bundled, so routing must never
            // reference geoip:/geosite: (core fails with "failed to open
            // geoip.dat"). Private ranges are listed as explicit CIDRs and
            // AsIs avoids any geo lookup for domain rules.
            put("domainStrategy", "AsIs")
            put("rules", JSONArray()
                // DNS first: resolvers are public, and port-53 traffic must
                // go through the proxy even if a LAN resolver is configured.
                .put(JSONObject().apply {
                    put("type", "field")
                    put("port", "53")
                    put("network", "tcp,udp")
                    put("outboundTag", "proxy")
                })
                .put(JSONObject().apply {
                    put("type", "field")
                    put("ip", JSONArray().apply { PRIVATE_CIDRS.forEach { put(it) } })
                    put("outboundTag", "direct")
                })
            )
        })
        return config.toString()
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
                    }
                )))
            }
        }
        out.put("streamSettings", streamSettings(profile))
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
                put("spiderX", "/")
            })
        }
        when (profile.network) {
            "ws" -> stream.put("wsSettings", JSONObject().apply {
                put("path", profile.path.ifBlank { "/" })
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
                put("mode", "auto")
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
