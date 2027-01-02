package com.alka.vpn

import com.alka.vpn.dns.DnsValidation
import com.alka.vpn.engine.DpiPreset
import com.alka.vpn.engine.ExitLocation
import com.alka.vpn.engine.WarpAccount
import com.alka.vpn.engine.WarpApi
import com.alka.vpn.engine.WarpConfig
import com.alka.vpn.engine.X25519
import com.alka.vpn.engine.ReconnectPolicy
import com.alka.vpn.engine.SessionOwnership
import com.alka.vpn.engine.SessionPolicy
import com.alka.vpn.engine.TcpPing
import com.alka.vpn.engine.TorBridges
import com.alka.vpn.engine.CdnLists
import com.alka.vpn.engine.TorConnectMode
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
import com.alka.vpn.xray.XrayOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.json.JSONObject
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

        assertTrue(config.lastIndexOf("\"outboundTag\":\"proxy\"") > config.indexOf("192.168.0.0/16"))
    }

    @Test
    fun xrayConfigForPing_isStripped() {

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

        assertEquals(
            setOf("b", "d"),
            ProfileTools.duplicateIds(list, ProfileTools.ALL_GROUPS, null).toSet()
        )

        assertEquals(
            setOf("a", "b"),
            ProfileTools.duplicateIds(list, ProfileTools.ALL_GROUPS, "d").toSet()
        )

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
        val results = mapOf("a" to 300L, "b" to -1L, "c" to 50L)
        assertEquals(
            listOf("c", "a", "b", "d"),
            ProfileTools.sortByPing(list, results).map { it.id }
        )
    }

    @Test
    fun tools_bestByPingAndPingOrder() {
        val list = listOf(
            profile("a", "A"), profile("b", "B"),
            profile("c", "C"), profile("d", "D")
        )
        val results = mapOf("a" to 300L, "b" to -1L, "c" to 50L)
        assertEquals("c", ProfileTools.bestByPing(list, results)?.id)
        assertEquals(null, ProfileTools.bestByPing(list, mapOf("b" to -1L)))
        assertEquals(
            listOf("b", "c", "a", "d"),
            ProfileTools.pingOrder(list, results, "b").map { it.id }
        )
        assertEquals(
            listOf("c", "a", "d", "b"),
            ProfileTools.pingOrder(list, results, null).map { it.id }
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

        assertEquals(-1L, TcpPing.measureBlocking("127.0.0.1", server.localPort, 1_000))
    }

    @Test
    fun settingsDefault_keepVpnAfterClose() {
        assertTrue(AppSettings().keepVpnAfterClose)
    }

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

        val failed = PingResults.withReal(emptyMap(), a, -1L, 3_000L)
        assertEquals(-1L, PingResults.decode(PingResults.encode(failed))["a"]?.realMs)
        assertTrue(PingResults.decode("not json").isEmpty())
        assertTrue(PingResults.decode(null).isEmpty())
    }

    @Test
    fun pingResults_invalidProfilesUsesStoredFailuresOnly() {
        val failed = profile("f", "Failed")
        val ok = profile("ok", "Ok", address = "nl.example.com")
        val untested = profile("u", "Untested", address = "tr.example.com")
        val tcpOnly = profile("t", "TcpOnly", address = "us.example.com")
        var results = PingResults.withReal(emptyMap(), failed, -1L, 1L)
        results = PingResults.withReal(results, ok, 120L, 1L)
        results = PingResults.withTcp(results, tcpOnly, -1L, 1L)
        val all = listOf(failed, ok, untested, tcpOnly)

        assertEquals(listOf("f"), PingResults.invalidProfiles(all, results).map { it.id })

        assertTrue(
            PingResults.invalidProfiles(listOf(failed.copy(port = 8443)), results).isEmpty()
        )
        assertTrue(PingResults.invalidProfiles(all, emptyMap()).isEmpty())
    }

    @Test
    fun pingResults_pruneDropsDeletedAndEditedKeepsRenamed() {
        val a = profile("a", "One")
        val b = profile("b", "Two", address = "nl.example.com")
        var results = PingResults.withReal(emptyMap(), a, 100L, 1L)
        results = PingResults.withReal(results, b, 200L, 1L)

        assertEquals(setOf("a"), PingResults.prune(results, listOf(a)).keys)

        assertEquals(
            setOf("a", "b"),
            PingResults.prune(results, listOf(a.copy(name = "Renamed"), b)).keys
        )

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

        assertFalse(ReconnectPolicy.shouldReconnect(
            wantConnected = false, autoReconnect = true, attempt = 0, maxAttempts = 3))
        assertFalse(ReconnectPolicy.shouldReconnect(
            wantConnected = false, autoReconnect = true, attempt = 2, maxAttempts = 3))

        assertTrue(ReconnectPolicy.shouldReconnect(
            wantConnected = true, autoReconnect = true, attempt = 0, maxAttempts = 3))
        assertTrue(ReconnectPolicy.shouldReconnect(
            wantConnected = true, autoReconnect = true, attempt = 2, maxAttempts = 3))

        assertFalse(ReconnectPolicy.shouldReconnect(
            wantConnected = true, autoReconnect = true, attempt = 3, maxAttempts = 3))
        assertFalse(ReconnectPolicy.shouldReconnect(
            wantConnected = true, autoReconnect = false, attempt = 0, maxAttempts = 3))
    }

    @Test
    fun settingsDefaults_newCoreOptions() {
        val s = AppSettings()
        assertFalse(s.muxEnabled)
        assertTrue(s.sniffingEnabled)
        assertEquals(10808, s.socksPort)
        assertEquals(10809, s.httpPort)
        assertTrue(s.bypassLan)
        assertFalse(s.ipv6Enabled)
        assertFalse(s.allowInsecureOverride)
        assertFalse(s.autoUpdateSubs)
        assertEquals("", s.routingDirectDomains)
        assertEquals("", s.routingProxyDomains)
        assertEquals("", s.routingBlockDomains)

        val o = XrayOptions()
        assertEquals(s.muxEnabled, o.muxEnabled)
        assertEquals(s.sniffingEnabled, o.sniffingEnabled)
        assertEquals(s.socksPort, o.socksPort)
        assertEquals(s.httpPort, o.httpPort)
        assertEquals(s.bypassLan, o.bypassLan)
        assertEquals(s.ipv6Enabled, o.ipv6Enabled)
        assertEquals(s.allowInsecureOverride, o.allowInsecureOverride)
        assertTrue(o.directDomains.isEmpty())
        assertTrue(o.proxyDomains.isEmpty())
        assertTrue(o.blockDomains.isEmpty())
    }

    @Test
    fun parser_socksNoAuthAndUserPass() {
        val plain = LinkParser.parse("socks://proxy.example.com:1080#My%20Socks")!!
        assertEquals(Protocol.SOCKS, plain.protocol)
        assertEquals("My Socks", plain.name)
        assertEquals("proxy.example.com", plain.address)
        assertEquals(1080, plain.port)
        assertEquals("", plain.username)
        assertEquals("", plain.credential)
        assertEquals("none", plain.security)

        val auth = LinkParser.parse("socks://alice:s3cret@proxy.example.com:1080#S")!!
        assertEquals("alice", auth.username)
        assertEquals("s3cret", auth.credential)

        val colonPass = LinkParser.parse("socks://alice:p:a:ss@proxy.example.com:1080#S")!!
        assertEquals("alice", colonPass.username)
        assertEquals("p:a:ss", colonPass.credential)
        val userOnly = LinkParser.parse("socks://alice@proxy.example.com:1080#S")!!
        assertEquals("alice", userOnly.username)
        assertEquals("", userOnly.credential)
    }

    @Test
    fun parser_socksHttpBase64UserInfo() {

        val socks = LinkParser.parse("socks://YWxpY2U6czNjcmV0@proxy.example.com:1080#S")!!
        assertEquals("alice", socks.username)
        assertEquals("s3cret", socks.credential)

        val http = LinkParser.parse("http://Ym9iOmh1bnRlcjI@proxy.example.com:8080#H")!!
        assertEquals(Protocol.HTTP, http.protocol)
        assertEquals("bob", http.username)
        assertEquals("hunter2", http.credential)
    }

    @Test
    fun parser_httpPlainTlsAndShareLinkRoundTrip() {
        val plain = LinkParser.parse("http://carol:pw@proxy.example.com:8080#Web%20Proxy")!!
        assertEquals(Protocol.HTTP, plain.protocol)
        assertEquals("Web Proxy", plain.name)
        assertEquals("carol", plain.username)
        assertEquals("pw", plain.credential)
        assertEquals(8080, plain.port)

        val tls = LinkParser.parse(
            "http://carol:pw@proxy.example.com:8443?security=tls&sni=proxy.example.com#HT"
        )!!
        assertEquals("tls", tls.security)
        assertEquals("proxy.example.com", tls.sni)

        for (original in listOf(plain, tls)) {
            val reparsed = LinkParser.parse(original.toShareLink())!!
            assertEquals(original.protocol, reparsed.protocol)
            assertEquals(original.address, reparsed.address)
            assertEquals(original.port, reparsed.port)
            assertEquals(original.username, reparsed.username)
            assertEquals(original.credential, reparsed.credential)
            assertEquals(original.security, reparsed.security)
            assertEquals(original.name, reparsed.name)
        }

        val noAuth = LinkParser.parse("socks://proxy.example.com:1080#S")!!
        assertEquals("", LinkParser.parse(noAuth.toShareLink())!!.username)
        val userOnly = LinkParser.parse("socks://alice@proxy.example.com:1080#S")!!
        val userOnlyRt = LinkParser.parse(userOnly.toShareLink())!!
        assertEquals("alice", userOnlyRt.username)
        assertEquals("", userOnlyRt.credential)
    }

    @Test
    fun parser_socksHttpRejectsInvalid() {
        assertEquals(null, LinkParser.parse("socks://proxy.example.com:0#S"))
        assertEquals(null, LinkParser.parse("socks://proxy.example.com:70000#S"))
        assertEquals(null, LinkParser.parse("http://proxy.example.com#H"))
        assertEquals(null, LinkParser.parse("https://proxy.example.com:443#H"))
    }

    @Test
    fun profileJson_usernameRoundTripAndLegacyCompat() {
        val p = LinkParser.parse("socks://alice:s3cret@proxy.example.com:1080#S")!!
        val restored = Profile.fromJson(p.toJson())!!
        assertEquals(Protocol.SOCKS, restored.protocol)
        assertEquals("alice", restored.username)
        assertEquals("s3cret", restored.credential)

        val legacy = p.toJson().apply { remove("username") }
        assertEquals("", Profile.fromJson(legacy)!!.username)
    }

    private fun proxyOutbound(config: String) =
        org.json.JSONObject(config).getJSONArray("outbounds").getJSONObject(0)

    private fun routingRules(config: String) =
        org.json.JSONObject(config).getJSONObject("routing").getJSONArray("rules")

    @Test
    fun xrayConfig_socksHttpFlatOutbound() {
        val socks = LinkParser.parse("socks://alice:s3cret@proxy.example.com:1080#S")!!
        for (config in listOf(
            XrayConfig.build(socks, listOf("1.1.1.1")),
            XrayConfig.buildForPing(socks)
        )) {
            val outbound = proxyOutbound(config)
            assertEquals("socks", outbound.getString("protocol"))
            val settings = outbound.getJSONObject("settings")
            assertEquals("proxy.example.com", settings.getString("address"))
            assertEquals(1080, settings.getInt("port"))
            assertEquals(8, settings.getInt("level"))
            assertEquals("alice", settings.getString("user"))
            assertEquals("s3cret", settings.getString("pass"))
            assertFalse(settings.has("servers"))
            val stream = outbound.getJSONObject("streamSettings")
            assertEquals("tcp", stream.getString("network"))
            assertEquals("none", stream.getString("security"))
            assertFalse(stream.has("tlsSettings"))
        }

        val noAuth = LinkParser.parse("http://proxy.example.com:8080#H")!!
        val httpOut = proxyOutbound(XrayConfig.build(noAuth, listOf("1.1.1.1")))
        assertEquals("http", httpOut.getString("protocol"))
        assertFalse(httpOut.getJSONObject("settings").has("user"))
        assertFalse(httpOut.getJSONObject("settings").has("pass"))

        val tls = LinkParser.parse(
            "http://carol:pw@proxy.example.com:8443?security=tls&sni=proxy.example.com#HT"
        )!!
        val tlsStream = proxyOutbound(XrayConfig.build(tls, listOf("1.1.1.1")))
            .getJSONObject("streamSettings")
        assertEquals("tcp", tlsStream.getString("network"))
        assertEquals("tls", tlsStream.getString("security"))
        assertEquals(
            "proxy.example.com",
            tlsStream.getJSONObject("tlsSettings").getString("serverName")
        )
    }

    @Test
    fun xrayConfig_customPortsAndSniffing() {
        val p = LinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443?security=tls#DE"
        )!!
        val custom = XrayConfig.build(
            p, listOf("1.1.1.1"),
            options = XrayOptions(socksPort = 20808, httpPort = 20809)
        )
        val inbounds = org.json.JSONObject(custom).getJSONArray("inbounds")
        assertEquals(20808, inbounds.getJSONObject(0).getInt("port"))
        assertEquals("socks", inbounds.getJSONObject(0).getString("protocol"))
        assertEquals(20809, inbounds.getJSONObject(1).getInt("port"))
        assertEquals("http", inbounds.getJSONObject(1).getString("protocol"))

        for (i in 0 until inbounds.length()) {
            assertTrue(inbounds.getJSONObject(i).getJSONObject("sniffing")
                .getBoolean("enabled"))
        }
        val noSniff = XrayConfig.build(
            p, listOf("1.1.1.1"), options = XrayOptions(sniffingEnabled = false)
        )
        val noSniffInbounds = org.json.JSONObject(noSniff).getJSONArray("inbounds")
        assertEquals(3, noSniffInbounds.length())
        for (i in 0 until noSniffInbounds.length()) {
            assertFalse(noSniffInbounds.getJSONObject(i).getJSONObject("sniffing")
                .getBoolean("enabled"))
        }
    }

    @Test
    fun xrayConfig_muxOnlyWhenEnabledAndNoFlow() {
        val vless = LinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443?security=tls#DE"
        )!!

        assertFalse(XrayConfig.build(vless, listOf("1.1.1.1")).contains("multiplex"))
        val muxed = proxyOutbound(XrayConfig.build(
            vless, listOf("1.1.1.1"), options = XrayOptions(muxEnabled = true)
        )).getJSONObject("settings").getJSONObject("multiplex")
        assertTrue(muxed.getBoolean("enabled"))
        assertEquals(8, muxed.getInt("concurrency"))

        val vmess = LinkParser.parse(
            "vmess://11111111-2222-3333-4444-555555555555@vm.example.com:443?security=tls#VM"
        )!!
        assertTrue(XrayConfig.build(
            vmess, listOf("1.1.1.1"), options = XrayOptions(muxEnabled = true)
        ).contains("\"multiplex\""))
        val vision = LinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443" +
                "?security=reality&pbk=KEY&sid=ab&flow=xtls-rprx-vision#VL"
        )!!
        assertFalse(XrayConfig.build(
            vision, listOf("1.1.1.1"), options = XrayOptions(muxEnabled = true)
        ).contains("multiplex"))

        for (link in listOf(
            "trojan://secret@tr.example.com:8443#TR",
            "ss://YWVzLTI1Ni1nY206bXktcGFzc3dvcmQ@ss.example.com:8388#SS",
            "socks://alice:s3cret@proxy.example.com:1080#S",
            "http://proxy.example.com:8080#H"
        )) {
            assertFalse(link, XrayConfig.build(
                LinkParser.parse(link)!!, listOf("1.1.1.1"),
                options = XrayOptions(muxEnabled = true)
            ).contains("multiplex"))
        }
    }

    @Test
    fun xrayConfig_bypassLanOffRemovesPrivateCidrs() {
        val p = LinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443?security=tls#DE"
        )!!
        val on = XrayConfig.build(p, listOf("1.1.1.1"))
        assertTrue(on.contains("192.168.0.0/16"))
        val off = XrayConfig.build(
            p, listOf("1.1.1.1"), options = XrayOptions(bypassLan = false)
        )
        for (cidr in XrayConfig.PRIVATE_CIDRS) assertFalse(cidr, off.contains(cidr))

        val rules = routingRules(off)
        assertEquals(2, rules.length())
        assertEquals("53", rules.getJSONObject(0).getString("port"))
        assertEquals("proxy", rules.getJSONObject(1).getString("outboundTag"))
    }

    @Test
    fun xrayConfig_customDomainRulesOrderAndNormalization() {
        val p = LinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443?security=tls#DE"
        )!!
        val config = XrayConfig.build(
            p, listOf("1.1.1.1"),
            options = XrayOptions(
                blockDomains = listOf("ads.example.com", "keyword:tracker", "geosite:ads"),
                directDomains = listOf(
                    "https://Bank.Example.com/login?x=1", "*.local.example.org",
                    "full:exact.example.net"
                ),
                proxyDomains = listOf("domain:video.example.com", "regexp:^.*\\.cdn\\.example$")
            )
        )
        val rules = routingRules(config)

        assertEquals(6, rules.length())
        assertEquals("53", rules.getJSONObject(0).getString("port"))
        assertEquals("proxy", rules.getJSONObject(0).getString("outboundTag"))

        assertEquals("block", rules.getJSONObject(1).getString("outboundTag"))
        val block = rules.getJSONObject(1).getJSONArray("domain")
        assertEquals(2, block.length())
        assertEquals("domain:ads.example.com", block.getString(0))
        assertEquals("keyword:tracker", block.getString(1))

        assertEquals("direct", rules.getJSONObject(2).getString("outboundTag"))
        val direct = rules.getJSONObject(2).getJSONArray("domain")
        assertEquals("domain:bank.example.com", direct.getString(0))
        assertEquals("domain:local.example.org", direct.getString(1))
        assertEquals("full:exact.example.net", direct.getString(2))

        assertEquals("proxy", rules.getJSONObject(3).getString("outboundTag"))
        val proxy = rules.getJSONObject(3).getJSONArray("domain")
        assertEquals("domain:video.example.com", proxy.getString(0))
        assertEquals("regexp:^.*\\.cdn\\.example$", proxy.getString(1))

        assertTrue(rules.getJSONObject(4).has("ip"))
        assertEquals("direct", rules.getJSONObject(4).getString("outboundTag"))
        assertEquals("tcp,udp", rules.getJSONObject(5).getString("network"))
        assertEquals("proxy", rules.getJSONObject(5).getString("outboundTag"))
        assertFalse(config.contains("geoip"))
        assertFalse(config.contains("geosite"))
    }

    @Test
    fun xrayConfig_ipv6QueryStrategyAndAllowInsecureOverride() {
        val p = LinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443" +
                "?security=tls&sni=de.example.com#DE"
        )!!
        fun queryStrategy(config: String) = org.json.JSONObject(config)
            .getJSONObject("dns").getString("queryStrategy")
        fun allowInsecure(config: String) = proxyOutbound(config)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
            .getBoolean("allowInsecure")

        val def = XrayConfig.build(p, listOf("1.1.1.1"))
        assertEquals("UseIPv4", queryStrategy(def))
        assertFalse(allowInsecure(def))
        val overridden = XrayConfig.build(
            p, listOf("1.1.1.1"),
            options = XrayOptions(ipv6Enabled = true, allowInsecureOverride = true)
        )
        assertEquals("UseIP", queryStrategy(overridden))
        assertTrue(allowInsecure(overridden))

        val insecureProfile = LinkParser.parse(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443" +
                "?security=tls&allowInsecure=1#DE"
        )!!
        assertTrue(allowInsecure(XrayConfig.build(insecureProfile, listOf("1.1.1.1"))))
    }

    @Test
    fun xrayConfig_neverGeoFilesInAnyMode() {
        val links = listOf(
            "vless://11111111-2222-3333-4444-555555555555@de.example.com:443?security=tls#DE",
            "socks://alice:s3cret@proxy.example.com:1080#S",
            "http://proxy.example.com:8080#H"
        )
        val optionSets = listOf(
            XrayOptions(),
            XrayOptions(
                muxEnabled = true, sniffingEnabled = false, bypassLan = false,
                ipv6Enabled = true, allowInsecureOverride = true,
                directDomains = listOf("geoip:private", "example.com"),
                proxyDomains = listOf("geosite:cn"),
                blockDomains = listOf("ads.example.com")
            )
        )
        for (link in links) for (options in optionSets) {
            val p = LinkParser.parse(link)!!
            for (config in listOf(
                XrayConfig.build(p, listOf("1.1.1.1"), options = options),
                XrayConfig.buildForPing(p, options)
            )) {
                assertFalse(config, config.contains("geoip"))
                assertFalse(config, config.contains("geosite"))
            }
        }
    }

    @Test
    fun torPlan_autoCdnTriesDirectThenSnowflakeThenObfs4() {
        val plan = TorBridges.plan(TorConnectMode.AUTO_CDN, "")
        assertEquals(
            listOf("Snowflake", "obfs4", "مستقیم", "obfs4", "Snowflake", "مستقیم"),
            plan.map { it.methodLabel }
        )
        assertTrue(plan[0].needsSnowflake)
        assertTrue(plan[1].needsObfs4)
        assertTrue(plan[2].bridgeLines.isEmpty())
    }

    @Test
    fun torPlan_singleModes() {
        assertEquals(
            listOf("مستقیم", "Snowflake", "obfs4", "Snowflake", "obfs4", "مستقیم"),
            TorBridges.plan(TorConnectMode.DIRECT, "").map { it.methodLabel }
        )
        val snow = TorBridges.plan(TorConnectMode.SNOWFLAKE, "").first()
        assertTrue(snow.bridgeLines.all { it.startsWith("snowflake ") })
        val obfs = TorBridges.plan(TorConnectMode.OBFS4, "").first()
        assertTrue(obfs.bridgeLines.all { it.startsWith("obfs4 ") && it.contains("cert=") })
    }

    @Test
    fun torManual_parseValidAndRejectsUnsupported() {
        val ok = TorBridges.parseManual(
            "Bridge obfs4 1.2.3.4:443 " + "A".repeat(40) + " cert=xyz iat-mode=0\n" +
                "5.6.7.8:9001 " + "B".repeat(40)
        )
        assertEquals(null, ok.errorFa)
        assertEquals(2, ok.lines.size)
        assertTrue(ok.lines[0].startsWith("obfs4 "))
        val plan = TorBridges.plan(
            TorConnectMode.MANUAL,
            "obfs4 1.2.3.4:443 " + "A".repeat(40) + " cert=xyz iat-mode=0"
        )
        assertTrue(plan.first().needsObfs4)
        assertTrue(TorBridges.parseManual("").errorFa != null)
        assertTrue(
            TorBridges.parseManual(
                "webtunnel 1.2.3.4:443 " + "C".repeat(40) + " url=https://example.com ver=0.0.1"
            ).errorFa != null
        )
        assertTrue(TorBridges.parseManual("obfs4 1.2.3.4:443 short cert=xyz").errorFa != null)
        assertTrue(
            TorBridges.parseManual("obfs4 1.2.3.4:443 " + "D".repeat(40)).errorFa != null
        )
        assertTrue(TorBridges.plan(TorConnectMode.MANUAL, "").isEmpty())
    }

@Test
    fun torCmethod_parseManagedTransportLine() {
        assertEquals(
            "obfs4" to 43210,
            TorBridges.parseCmethod("CMETHOD obfs4 socks5 127.0.0.1:43210")
        )
        assertEquals(
            "snowflake" to 1080,
            TorBridges.parseCmethod("CMETHOD snowflake socks5 127.0.0.1:1080")
        )
        assertEquals(null, TorBridges.parseCmethod("CMETHODS DONE"))
        assertEquals(null, TorBridges.parseCmethod("CMETHOD obfs4 socks5 127.0.0.1:0"))
        assertEquals(null, TorBridges.parseCmethod("VERSION 1"))
    }

@Test
    fun cdnLists_parseIpsCidrAndDomains() {
        val ips = CdnLists.parseIps("162.159.192.1\n188.114.96.0/30, 1.1.1.1")
        assertEquals(null, ips.errorFa)
        assertEquals(
            listOf("162.159.192.1", "188.114.96.0", "188.114.96.1",
                "188.114.96.2", "188.114.96.3", "1.1.1.1"),
            ips.values
        )
        assertTrue(CdnLists.parseIps("999.1.1.1").errorFa != null)
        assertTrue(CdnLists.parseIps("10.0.0.0/33").errorFa != null)
        val domains = CdnLists.parseDomains("CDN.Example.com\nfront.test.org")
        assertEquals(null, domains.errorFa)
        assertEquals(listOf("cdn.example.com", "front.test.org"), domains.values)
        assertTrue(CdnLists.parseDomains("not a domain").errorFa != null)
        assertTrue(CdnLists.parseDomains("-bad.example.com").errorFa != null)
    }

    @Test
    fun cdnLists_applyFrontsAndWarpEndpoints() {
        val lines = CdnLists.applyFronts(
            TorBridges.builtinSnowflake + TorBridges.builtinObfs4.take(1),
            listOf("cdn.example.com", "front.test.org")
        )
        assertTrue(lines[0].contains("fronts=cdn.example.com,front.test.org"))
        assertTrue(!lines.last().contains("fronts="))
        val endpoints = CdnLists.warpEndpoints(
            listOf("162.159.192.1"),
            listOf("engage.cloudflareclient.com:2408", "engage.cloudflareclient.com:500")
        )
        assertEquals("162.159.192.1:2408", endpoints[0])
        assertEquals("162.159.192.1:500", endpoints[1])
        assertEquals(4, endpoints.size)
        val autoIps = CdnLists.warpCdnIps(false, "")
        assertEquals(CdnLists.builtinWarpIps, autoIps)
        val manualFirst = CdnLists.warpCdnIps(true, "203.0.113.7\n162.159.192.1")
        assertEquals("203.0.113.7", manualFirst[0])
        assertEquals(1, manualFirst.count { it == "162.159.192.1" })
    }

    @Test
    fun torSnowflakeParams_extractedFromBuiltin() {
        assertTrue(
            TorBridges.snowflakeParam(TorBridges.builtinSnowflake, "url")
                .startsWith("https://")
        )
        assertTrue(
            TorBridges.snowflakeParam(TorBridges.builtinSnowflake, "fronts").isNotBlank()
        )
        assertTrue(
            TorBridges.snowflakeParam(TorBridges.builtinSnowflake, "ice")
                .contains("stun:")
        )
    }

    @Test
    fun x25519_rfc7748Vector() {
        fun hex(value: String): ByteArray =
            value.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val privateKey = hex(
            "77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a"
        )
        val expected = hex(
            "8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a"
        )
        assertTrue(X25519.publicKey(privateKey).contentEquals(expected))
        val generated = X25519.generatePrivateKey()
        assertEquals(32, generated.size)
        assertEquals(32, X25519.publicKey(generated).size)
    }

    @Test
    fun warp_parseRegisterResponse() {
        val json = """
            {
              "id": "device-1",
              "token": "token-1",
              "config": {
                "client_id": "AAEC",
                "interface": {"addresses": {"v4": "172.16.0.2", "v6": "fd01::2"}},
                "peers": [{
                  "public_key": "peer-key",
                  "endpoint": {
                    "host": "engage.cloudflareclient.com",
                    "v4": "162.159.192.1",
                    "v6": "2606:4700:d0::1",
                    "ports": [2408, 500]
                  }
                }]
              }
            }
        """.trimIndent()
        val account = WarpApi.parseRegisterResponse(json, "private-key")
        assertEquals("device-1", account.deviceId)
        assertEquals("peer-key", account.peerPublicKey)
        assertEquals("172.16.0.2", account.addressV4)
        assertEquals(
            listOf("engage.cloudflareclient.com:2408", "engage.cloudflareclient.com:500"),
            account.endpoints()
        )
        assertEquals(listOf(0, 1, 2), account.reserved())
    }

    @Test
    fun warpConfig_wireguardOutbound() {
        val account = WarpAccount(
            privateKey = "private-key",
            deviceId = "device-1",
            token = "token-1",
            peerPublicKey = "peer-key",
            endpointHost = "engage.cloudflareclient.com",
            endpointPorts = listOf(2408),
            addressV4 = "172.16.0.2",
            addressV6 = "fd01::2",
            clientId = "AAEC"
        )
        val config = JSONObject(
            WarpConfig.build(
                account, "engage.cloudflareclient.com:2408",
                listOf("1.1.1.1"), 1400, 10808, 10809, true
            )
        )
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("wireguard", outbound.getString("protocol"))
        val settings = outbound.getJSONObject("settings")
        assertEquals("private-key", settings.getString("secretKey"))
        assertEquals("172.16.0.2/32", settings.getJSONArray("address").getString(0))
        assertEquals(1280, settings.getInt("mtu"))
        assertTrue(settings.getBoolean("noKernelTun"))
        val peer = settings.getJSONArray("peers").getJSONObject(0)
        assertEquals("peer-key", peer.getString("publicKey"))
        assertEquals("engage.cloudflareclient.com:2408", peer.getString("endpoint"))
        assertEquals(3, settings.getJSONArray("reserved").length())
        assertFalse(config.toString().contains("geoip:"))
    }

    @Test
    fun warpTrace_parseAndDetect() {
        val trace = "ip=1.2.3.4\nloc=DE\nwarp=on\n"
        assertTrue(WarpApi.isWarpTrace(trace))
        assertEquals("DE", WarpApi.parseTrace(trace)["loc"])
        assertFalse(WarpApi.isWarpTrace("ip=1.2.3.4\nwarp=off\n"))
    }

    @Test
    fun dpiPreset_args() {
        assertEquals(
            listOf("-i", "127.0.0.1", "-p", "10810", "--disorder", "1", "--auto=torst", "--tlsrec", "1+s"),
            DpiPreset.AUTO.args(10810)
        )
        assertTrue(DpiPreset.SPLIT.args(10810).contains("--split"))
        assertTrue(DpiPreset.DISORDER.args(10810).contains("--disorder"))
        assertTrue(DpiPreset.FAKE.args(10810).contains("--fake"))
        DpiPreset.entries.forEach { preset ->
            assertEquals("127.0.0.1", preset.args(10810)[1])
        }
    }

    @Test
    fun engineResolver_warpAndDpi() {
        assertEquals(
            EffectiveEngine.WARP,
            EngineResolver.resolve(EngineMode.WARP, hasSelectedProfile = true)
        )
        assertEquals(
            EffectiveEngine.DPI,
            EngineResolver.resolve(EngineMode.DPI, hasSelectedProfile = false)
        )
    }

    @Test
    fun sessionOwnership_staleAttemptCannotTeardownNewSession() {
        val ownership = SessionOwnership()
        ownership.claim(1)
        assertTrue(ownership.owns(1))
        assertTrue(SessionPolicy.staleAttemptMayTeardown(ownership.owner, 1))
        ownership.claim(2)
        assertFalse(ownership.owns(1))
        assertFalse(SessionPolicy.staleAttemptMayTeardown(ownership.owner, 1))
        assertFalse(ownership.release(1))
        assertTrue(ownership.owns(2))
        assertTrue(ownership.release(2))
        assertEquals(0, ownership.owner)
        assertFalse(ownership.owns(0))
    }

    @Test
    fun sessionPolicy_nextStartsOnlyAfterDisconnectAndCleanup() {
        assertTrue(SessionPolicy.nextSessionMayStart(true, true, false))
        assertTrue(SessionPolicy.nextSessionMayStart(true, false, true))
        assertFalse(SessionPolicy.nextSessionMayStart(true, false, false))
        assertFalse(SessionPolicy.nextSessionMayStart(false, true, true))
        assertFalse(SessionPolicy.nextSessionMayStart(false, false, false))
    }

    @Test
    fun sessionOwnership_cancelThenReconnectSequence() {
        val ownership = SessionOwnership()
        ownership.claim(10)
        ownership.clear()
        ownership.claim(11)
        assertFalse(SessionPolicy.staleAttemptMayTeardown(ownership.owner, 10))
        assertTrue(SessionPolicy.staleAttemptMayTeardown(ownership.owner, 11))
    }
}
