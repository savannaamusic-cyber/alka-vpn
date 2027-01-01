package com.alka.vpn

import com.alka.vpn.dns.DnsValidation
import com.alka.vpn.engine.ExitLocation
import com.alka.vpn.engine.ReconnectPolicy
import com.alka.vpn.engine.TcpPing
import com.alka.vpn.settings.AppSettings
import com.alka.vpn.settings.DnsMode
import com.alka.vpn.settings.EffectiveEngine
import com.alka.vpn.settings.EngineMode
import com.alka.vpn.settings.EngineResolver
import com.alka.vpn.xray.LinkParser
import com.alka.vpn.xray.PingResults
import com.alka.vpn.xray.Profile
import com.alka.vpn.xray.ProfileTools
import com.alka.vpn.xray.Protocol
import com.alka.vpn.xray.XrayConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlkaUnitTest {

    @Test
    fun dnsValidation_acceptsValidIps() {
        assertTrue(DnsValidation.isValidIp("1.1.1.1"))
        assertTrue(DnsValidation.isValidIp("8.8.8.8"))
        assertTrue(DnsValidation.isValidIp("2606:4700:4700::1111"))
    }

    @Test
    fun dnsValidation_rejectsInvalidIps() {
        assertFalse(DnsValidation.isValidIp("999.1.1.1"))
        assertFalse(DnsValidation.isValidIp("not-an-ip"))
        assertFalse(DnsValidation.isValidIp(""))
    }

    @Test
    fun dohAndHostnameValidation() {
        assertTrue(DnsValidation.isValidDohUrl("https://cloudflare-dns.com/dns-query"))
        assertFalse(DnsValidation.isValidDohUrl("http://cloudflare-dns.com/dns-query"))
        assertFalse(DnsValidation.isValidDohUrl("cloudflare-dns.com"))
        assertTrue(DnsValidation.isValidHostname("one.one.one.one"))
        assertFalse(DnsValidation.isValidHostname("localhost"))
        assertTrue(DnsValidation.isValidMtu(1400))
        assertFalse(DnsValidation.isValidMtu(900))
        assertFalse(DnsValidation.isValidMtu(9000))
    }

    @Test
    fun settingsDefaults_areSane() {
        val settings = AppSettings()
        assertEquals(DnsMode.AUTO, settings.dnsMode)
        assertEquals(listOf("1.1.1.1", "1.0.0.1"), settings.tunnelDnsServers())
        assertTrue(settings.mtu in 1280..1500)
        assertTrue(settings.splitPackages.isEmpty())
    }

    @Test
    fun settingsDefaultEngine_isAuto() {
        assertEquals(EngineMode.AUTO, AppSettings().engineMode)
        assertTrue(AppSettings().darkTheme)
    }

    @Test
    fun engineResolver_noConfig_autoSwitchesToTor() {
        // No V2Ray config -> Tor automatically, in AUTO and XRAY modes.
        assertEquals(EffectiveEngine.TOR, EngineResolver.resolve(EngineMode.AUTO, false))
        assertEquals(EffectiveEngine.TOR, EngineResolver.resolve(EngineMode.XRAY, false))
        assertTrue(EngineResolver.isAutoTor(EngineMode.AUTO, false))
        assertTrue(EngineResolver.isAutoTor(EngineMode.XRAY, false))
    }

    @Test
    fun engineResolver_withConfig_usesXray() {
        assertEquals(EffectiveEngine.XRAY, EngineResolver.resolve(EngineMode.AUTO, true))
        assertEquals(EffectiveEngine.XRAY, EngineResolver.resolve(EngineMode.XRAY, true))
        assertFalse(EngineResolver.isAutoTor(EngineMode.AUTO, true))
    }

    @Test
    fun engineResolver_manualTor_staysTor() {
        assertEquals(EffectiveEngine.TOR, EngineResolver.resolve(EngineMode.TOR, true))
        assertEquals(EffectiveEngine.TOR, EngineResolver.resolve(EngineMode.TOR, false))
        assertFalse(EngineResolver.isAutoTor(EngineMode.TOR, false))
    }

    @Test
    fun parser_vlessReality() {
        val p = LinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443" +
                "?security=reality&encryption=none&pbk=PUBLICKEY&sid=ab12&fp=chrome" +
                "&sni=www.microsoft.com&type=tcp&flow=xtls-rprx-vision#Germany%201"
        )!!
        assertEquals(Protocol.VLESS, p.protocol)
        assertEquals("Germany 1", p.name)
        assertEquals("de.example.com", p.address)
        assertEquals(443, p.port)
        assertEquals("reality", p.security)
        assertEquals("PUBLICKEY", p.publicKey)
        assertEquals("ab12", p.shortId)
        assertEquals("xtls-rprx-vision", p.flow)
    }

    @Test
    fun parser_vmessWsTls() {
        val p = LinkParser.parse("vmess://eyJ2IjogIjIiLCAicHMiOiAiVk1lc3MgU2VydmVyIiwgImFkZCI6ICJ2bS5leGFtcGxlLmNvbSIsICJwb3J0IjogIjQ0MyIsICJpZCI6ICIxMTExMTExMS0yMjIyLTMzMzMtNDQ0NC01NTU1NTU1NTU1NTUiLCAiYWlkIjogIjAiLCAic2N5IjogImF1dG8iLCAibmV0IjogIndzIiwgInR5cGUiOiAibm9uZSIsICJob3N0IjogImNkbi5leGFtcGxlLmNvbSIsICJwYXRoIjogIi93cyIsICJ0bHMiOiAidGxzIiwgInNuaSI6ICJzbmkuZXhhbXBsZS5jb20iLCAiZnAiOiAiY2hyb21lIn0=")!!
        assertEquals(Protocol.VMESS, p.protocol)
        assertEquals("VMess Server", p.name)
        assertEquals("vm.example.com", p.address)
        assertEquals("ws", p.network)
        assertEquals("tls", p.security)
        assertEquals("cdn.example.com", p.host)
        assertEquals("/ws", p.path)
    }

    @Test
    fun parser_trojan() {
        val p = LinkParser.parse(
            "trojan://my-pass@tr.example.com:8443?sni=tr.example.com&type=grpc&serviceName=gun#Trojan%20X"
        )!!
        assertEquals(Protocol.TROJAN, p.protocol)
        assertEquals("my-pass", p.credential)
        assertEquals(8443, p.port)
        assertEquals("tls", p.security)
        assertEquals("grpc", p.network)
        assertEquals("gun", p.path)
    }

    @Test
    fun parser_shadowsocksSip002() {
        val p = LinkParser.parse("ss://YWVzLTI1Ni1nY206bXktcGFzc3dvcmQ@ss.example.com:8388#SS%20One")!!
        assertEquals(Protocol.SHADOWSOCKS, p.protocol)
        assertEquals("aes-256-gcm", p.method)
        assertEquals("my-password", p.credential)
        assertEquals(8388, p.port)
    }

    @Test
    fun parser_subscriptionBase64() {
        val list = LinkParser.parseSubscriptionBody("dmxlc3M6Ly8xMTExMTExMS0yMjIyLTMzMzMtNDQ0NC01NTU1NTU1NTU1NTVAYS5leGFtcGxlLmNvbTo0NDM/c2VjdXJpdHk9dGxzJnR5cGU9d3MmaG9zdD1oLmV4YW1wbGUuY29tJnBhdGg9JTJGd3MjU3ViJTIwT25lCnRyb2phbjovL3NlY3JldEBiLmV4YW1wbGUuY29tOjg0NDM/c25pPWIuZXhhbXBsZS5jb20jU3ViJTIwVHdvCg==", "sub1")
        assertEquals(2, list.size)
        assertEquals("Sub One", list[0].name)
        assertEquals(Protocol.TROJAN, list[1].protocol)
        assertEquals("sub1", list[0].subscriptionId)
    }

    @Test
    fun parser_rejectsGarbage() {
        assertEquals(null, LinkParser.parse("https://example.com"))
        assertEquals(null, LinkParser.parse("vless://no-at-sign"))
        assertTrue(LinkParser.parseMany("hello\nworld").isEmpty())
    }

    @Test
    fun xrayConfig_containsSocksAndOutbound() {
        val p = LinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443?security=tls&sni=de.example.com#DE"
        )!!
        val config = XrayConfig.build(p, listOf("1.1.1.1"))
        assertTrue(config.contains("\"protocol\":\"socks\""))
        assertTrue(config.contains("\"protocol\":\"vless\""))
        assertTrue(config.contains("de.example.com"))
        assertTrue(config.contains("10808"))
    }

    @Test
    fun xrayConfig_privateCidrsNoGeoFiles() {
        // Regression: geoip:private crashed the core ("failed to open
        // geoip.dat") because no geo files are bundled.
        val p = LinkParser.parse(
            "ss://YWVzLTI1Ni1nY206bXktcGFzc3dvcmQ@ss.example.com:8388#SS"
        )!!
        val config = XrayConfig.build(p, listOf("1.1.1.1"))
        assertFalse(config.contains("geoip"))
        assertFalse(config.contains("geosite"))
        assertTrue(config.contains("192.168.0.0/16"))
        assertTrue(config.contains("10.0.0.0/8"))
        assertTrue(config.contains("172.16.0.0/12"))
        assertTrue(config.contains("::1/128"))
        assertTrue(config.contains("fe80::/10"))
        // DNS (port 53, tcp+udp via proxy) must precede the private bypass.
        assertTrue(config.indexOf("\"port\":\"53\"") in 0 until config.indexOf("192.168.0.0/16"))
        assertTrue(config.contains("tcp,udp"))
    }

    @Test
    fun xrayConfig_hasTunInboundAndCatchAllProxy() {
        val p = LinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443?security=tls&sni=de.example.com#DE"
        )!!
        val config = XrayConfig.build(p, listOf("1.1.1.1"), mtu = 1400, withTun = true)
        assertTrue(config.contains("\"protocol\":\"tun\""))
        assertTrue(config.contains("\"protocol\":\"http\""))
        assertTrue(config.contains("\"MTU\":1400"))
        // Explicit catch-all to proxy after the private bypass.
        assertTrue(config.lastIndexOf("\"outboundTag\":\"proxy\"") > config.indexOf("192.168.0.0/16"))
    }

    @Test
    fun xrayConfigForPing_isStripped() {
        // v2rayNG speedtest style: no inbounds/routing/dns, so ping never
        // collides with the running core or depends on TUN state.
        val p = LinkParser.parse(
            "trojan://secret@tr.example.com:443?sni=tr.example.com#TR"
        )!!
        val config = XrayConfig.buildForPing(p)
        assertFalse(config.contains("inbounds"))
        assertFalse(config.contains("routing"))
        assertFalse(config.contains("\"dns\""))
        assertFalse(config.contains("geoip"))
        assertTrue(config.contains("\"protocol\":\"trojan\""))
    }

    @Test
    fun xrayConfig_flatOutboundSettings_allProtocols() {
        // Xray-core >= v26.12.22 removed settings.vnext / settings.servers;
        // the core refuses to start with them (seen on device with a
        // Shadowsocks server). All four protocols must be flat.
        val links = listOf(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443" +
                "?security=reality&pbk=KEY&sid=ab&sni=www.microsoft.com&flow=xtls-rprx-vision#VL",
            "vmess://11111111-2222-3333-4444-555555555555@vm.example.com:443" +
                "?type=ws&security=tls&host=cdn.example.com&path=%2Fws#VM",
            "trojan://secret@tr.example.com:8443?sni=tr.example.com#TR",
            "ss://YWVzLTI1Ni1nY206bXktcGFzc3dvcmQ@ss.example.com:8388#SS"
        )
        for (link in links) {
            val p = LinkParser.parse(link)!!
            for (config in listOf(
                XrayConfig.build(p, listOf("1.1.1.1")),
                XrayConfig.buildForPing(p)
            )) {
                assertFalse(config, config.contains("\"vnext\""))
                assertFalse(config, config.contains("\"mux\""))
                // Flat: address/port/level directly inside outbound settings,
                // no nested servers/users arrays. (dns.servers is unrelated.)
                val outbound = org.json.JSONObject(config)
                    .getJSONArray("outbounds").getJSONObject(0)
                val settings = outbound.getJSONObject("settings")
                assertFalse(settings.has("servers"))
                assertFalse(settings.has("users"))
                assertEquals(p.address, settings.getString("address"))
                assertEquals(p.port, settings.getInt("port"))
                assertEquals(8, settings.getInt("level"))
            }
        }
        // Protocol-specific flat fields.
        val vless = XrayConfig.build(LinkParser.parse(links[0])!!, listOf("1.1.1.1"))
        assertTrue(vless.contains("\"id\":\"11111111-2222-3333-4444-555555555555\""))
        assertTrue(vless.contains("\"encryption\":\"none\""))
        assertTrue(vless.contains("\"flow\":\"xtls-rprx-vision\""))
        val vmess = XrayConfig.build(LinkParser.parse(links[1])!!, listOf("1.1.1.1"))
        assertTrue(vmess.contains("\"security\":\"auto\""))
        assertFalse(vmess.contains("alterId"))
        val trojan = XrayConfig.build(LinkParser.parse(links[2])!!, listOf("1.1.1.1"))
        assertTrue(trojan.contains("\"password\":\"secret\""))
        val ss = XrayConfig.build(LinkParser.parse(links[3])!!, listOf("1.1.1.1"))
        assertTrue(ss.contains("\"method\":\"aes-256-gcm\""))
        assertTrue(ss.contains("\"password\":\"my-password\""))
    }

    @Test
    fun parser_vmessUriStyle() {
        val p = LinkParser.parse(
            "vmess://11111111-2222-3333-4444-555555555555@vm.example.com:443" +
                "?type=ws&security=tls&host=cdn.example.com&path=%2Fws&sni=sni.example.com#VM%20URI"
        )!!
        assertEquals(Protocol.VMESS, p.protocol)
        assertEquals("ws", p.network)
        assertEquals("tls", p.security)
        assertEquals("/ws", p.path)
    }

    @Test
    fun parser_plainSubscriptionAndShareLinkRoundTrip() {
        val body = "vless://11111111-2222-3333-4444-555555555555@a.example.com:443?security=reality&pbk=KEY&sid=ab&spx=%2Fspider&sni=www.microsoft.com&type=tcp&flow=xtls-rprx-vision#A\n" +
            "ss://YWVzLTI1Ni1nY206bXktcGFzc3dvcmQ@ss.example.com:8388#B"
        val list = LinkParser.parseSubscriptionBody(body, "sub9")
        assertEquals(2, list.size)
        assertEquals("/spider", list[0].spiderX)
        val reparsed = LinkParser.parse(list[0].toShareLink())!!
        assertEquals("a.example.com", reparsed.address)
        assertEquals("reality", reparsed.security)
        assertEquals("KEY", reparsed.publicKey)
        assertEquals("xtls-rprx-vision", reparsed.flow)
        val ss = LinkParser.parse(list[1].toShareLink())!!
        assertEquals("aes-256-gcm", ss.method)
        assertEquals("my-password", ss.credential)
    }

    @Test
    fun exitLocation_parseIpApi() {
        val loc = ExitLocation.parseIpApi(
            """{"status":"success","country":"Germany","countryCode":"DE",""" +
                """"city":"Frankfurt","isp":"Example ISP","query":"203.0.113.7"}"""
        )!!
        assertEquals("203.0.113.7", loc.ip)
        assertEquals("Germany", loc.country)
        assertEquals("DE", loc.countryCode)
        assertEquals("Frankfurt", loc.city)
        assertEquals("Example ISP", loc.isp)
        assertEquals("\uD83C\uDDE9\uD83C\uDDEA", loc.flagEmoji)
        assertEquals(null, ExitLocation.parseIpApi("""{"status":"fail","query":""}"""))
    }

    @Test
    fun exitLocation_parseFallbacksAndFlag() {
        val loc = ExitLocation.parseIpapiCo(
            """{"ip":"198.51.100.3","country_name":"Netherlands","country_code":"NL","city":"Amsterdam","org":"Example BV"}"""
        )!!
        assertEquals("Netherlands", loc.country)
        assertEquals("Amsterdam", loc.city)
        assertEquals("198.51.100.3", ExitLocation.parseIpify("""{"ip":"198.51.100.3"}""")!!.ip)
        assertEquals("", ExitLocation.flagEmoji(null))
        assertEquals("", ExitLocation.flagEmoji("XYZ"))
    }

    // --- 3.2 v2rayNG tools ----------------------------------------------------

    private fun profile(
        id: String, name: String, address: String = "de.example.com",
        port: Int = 443, sub: String = "", credential: String = "uuid-1"
    ) = Profile(
        id = id, name = name, protocol = Protocol.VLESS, address = address,
        port = port, credential = credential, security = "reality",
        subscriptionId = sub
    )

    @Test
    fun tools_removeDuplicates_keepsFirstAndSelected() {
        val list = listOf(
            profile("a", "One"), profile("b", "One copy"),
            profile("c", "Other", address = "nl.example.com"),
            profile("d", "One again")
        )
        // No selection: keep first, remove the other two copies.
        assertEquals(
            setOf("b", "d"),
            ProfileTools.duplicateIds(list, ProfileTools.ALL_GROUPS, null).toSet()
        )
        // Selected duplicate is kept instead of the first.
        assertEquals(
            setOf("a", "b"),
            ProfileTools.duplicateIds(list, ProfileTools.ALL_GROUPS, "d").toSet()
        )
        // Different credential = not a duplicate.
        val diff = listOf(profile("a", "One"), profile("b", "Two", credential = "uuid-2"))
        assertTrue(ProfileTools.duplicateIds(diff, ProfileTools.ALL_GROUPS, null).isEmpty())
    }

    @Test
    fun tools_groups_filterAndCounts() {
        val list = listOf(
            profile("a", "Manual"),
            profile("b", "Sub1", sub = "s1"),
            profile("c", "Sub2", sub = "s1"),
            profile("d", "Sub3", sub = "s2")
        )
        assertEquals(4, ProfileTools.filterGroup(list, ProfileTools.ALL_GROUPS).size)
        assertEquals(listOf("a"), ProfileTools.filterGroup(list, ProfileTools.MANUAL_GROUP).map { it.id })
        assertEquals(listOf("b", "c"), ProfileTools.filterGroup(list, "s1").map { it.id })
        val counts = ProfileTools.groupCounts(list)
        assertEquals(1, counts[ProfileTools.MANUAL_GROUP])
        assertEquals(2, counts["s1"])
        assertEquals(1, counts["s2"])
        // Duplicates only inside the chosen group.
        val dupes = listOf(profile("a", "M"), profile("b", "S", sub = "s1"))
        assertTrue(ProfileTools.duplicateIds(dupes, "s1", null).isEmpty())
        assertEquals(1, ProfileTools.duplicateIds(dupes, ProfileTools.ALL_GROUPS, null).size)
    }

    @Test
    fun tools_sortByPing_failedAndUntestedLast() {
        val list = listOf(
            profile("a", "A"), profile("b", "B"),
            profile("c", "C"), profile("d", "D")
        )
        val results = mapOf("a" to 300L, "b" to -1L, "c" to 50L) // d untested
        assertEquals(
            listOf("c", "a", "b", "d"),
            ProfileTools.sortByPing(list, results).map { it.id }
        )
    }

    @Test
    fun tools_maskedAddressAndProtocolLabel() {
        assertEquals("***.example.com : 443", ProfileTools.maskedAddress(profile("a", "A")))
        assertEquals(
            "***.8.216.16 : 2089",
            ProfileTools.maskedAddress(profile("a", "A", address = "5.8.216.16", port = 2089))
        )
        assertEquals("VLESS / reality", ProfileTools.protocolLabel(profile("a", "A")))
        val ss = Profile(
            name = "SS", protocol = Protocol.SHADOWSOCKS, address = "ss.example.com",
            port = 8388, credential = "pw", method = "aes-256-gcm"
        )
        assertEquals("SHADOWSOCKS", ProfileTools.protocolLabel(ss))
    }

    @Test
    fun tcpPing_invalidTargetFailsFast() {
        assertEquals(-1L, TcpPing.measureBlocking("", 443))
        assertEquals(-1L, TcpPing.measureBlocking("de.example.com", 0))
        assertEquals(-1L, TcpPing.measureBlocking("de.example.com", 70000))
    }

    @Test
    fun tcpPing_localServerMeasuresRealMs() {
        val server = java.net.ServerSocket(0)
        try {
            val ms = TcpPing.measureBlocking("127.0.0.1", server.localPort, 3_000)
            assertTrue("expected >=1ms, got $ms", ms >= 1)
        } finally {
            server.close()
        }
        // Closed port fails.
        assertEquals(-1L, TcpPing.measureBlocking("127.0.0.1", server.localPort, 1_000))
    }

    @Test
    fun settingsDefault_keepVpnAfterClose() {
        assertTrue(AppSettings().keepVpnAfterClose)
    }

    // --- 3.2.1 persisted ping results ----------------------------------------

    @Test
    fun pingResults_encodeDecodeRoundTrip() {
        val a = profile("a", "One")
        var results = PingResults.withReal(emptyMap(), a, 123L, 1_000L)
        results = PingResults.withTcp(results, a, 45L, 2_000L)
        val restored = PingResults.decode(PingResults.encode(results))
        assertEquals(results, restored)
        assertEquals(123L, restored["a"]?.realMs)
        assertEquals(1_000L, restored["a"]?.realAt)
        assertEquals(45L, restored["a"]?.tcpMs)
        assertEquals(2_000L, restored["a"]?.tcpAt)
        // Failed results (-1) persist too; garbage decodes to empty.
        val failed = PingResults.withReal(emptyMap(), a, -1L, 3_000L)
        assertEquals(-1L, PingResults.decode(PingResults.encode(failed))["a"]?.realMs)
        assertTrue(PingResults.decode("not json").isEmpty())
        assertTrue(PingResults.decode(null).isEmpty())
    }

    @Test
    fun pingResults_pruneDropsDeletedAndEditedKeepsRenamed() {
        val a = profile("a", "One")
        val b = profile("b", "Two", address = "nl.example.com")
        var results = PingResults.withReal(emptyMap(), a, 100L, 1L)
        results = PingResults.withReal(results, b, 200L, 1L)
        // Deleted profile: ping goes with it.
        assertEquals(setOf("a"), PingResults.prune(results, listOf(a)).keys)
        // Rename only: ping stays valid.
        assertEquals(
            setOf("a", "b"),
            PingResults.prune(results, listOf(a.copy(name = "Renamed"), b)).keys
        )
        // Edited connection field: stale ping is dropped.
        assertEquals(
            setOf("b"),
            PingResults.prune(results, listOf(a.copy(port = 8443), b)).keys
        )
    }

    @Test
    fun pingResults_subscriptionRefreshCarriesIdenticalOnly() {
        val oldA = profile("old-a", "One", sub = "sub1")
        val oldB = profile("old-b", "Two", address = "nl.example.com", sub = "sub1")
        var results = PingResults.withReal(emptyMap(), oldA, 100L, 1L)
        results = PingResults.withTcp(results, oldB, 50L, 1L)
        // Refresh: A identical under a fresh id, B changed port, C is new.
        val newA = profile("new-a", "One (updated name)", sub = "sub1")
        val newB = profile("new-b", "Two", address = "nl.example.com", port = 8443, sub = "sub1")
        val newC = profile("new-c", "Three", address = "tr.example.com", sub = "sub1")
        val carried = PingResults.carryOver(
            results, listOf(oldA, oldB), listOf(newA, newB, newC)
        )
        assertEquals(setOf("new-a"), carried.keys)
        assertEquals(100L, carried["new-a"]?.realMs)
    }

    @Test
    fun reconnectPolicy_manualDisconnectAlwaysWins() {
        // After a manual disconnect the watchdog must never reconnect.
        assertFalse(ReconnectPolicy.shouldReconnect(
            wantConnected = false, autoReconnect = true, attempt = 0, maxAttempts = 3))
        assertFalse(ReconnectPolicy.shouldReconnect(
            wantConnected = false, autoReconnect = true, attempt = 2, maxAttempts = 3))
        // Normal bounded auto-reconnect still works while user wants it.
        assertTrue(ReconnectPolicy.shouldReconnect(
            wantConnected = true, autoReconnect = true, attempt = 0, maxAttempts = 3))
        assertTrue(ReconnectPolicy.shouldReconnect(
            wantConnected = true, autoReconnect = true, attempt = 2, maxAttempts = 3))
        // Attempt cap and the auto-reconnect setting are respected.
        assertFalse(ReconnectPolicy.shouldReconnect(
            wantConnected = true, autoReconnect = true, attempt = 3, maxAttempts = 3))
        assertFalse(ReconnectPolicy.shouldReconnect(
            wantConnected = true, autoReconnect = false, attempt = 0, maxAttempts = 3))
    }
}
