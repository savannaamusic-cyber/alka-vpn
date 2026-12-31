package com.alka.vpn

import com.alka.vpn.dns.DnsValidation
import com.alka.vpn.engine.EngineState
import com.alka.vpn.engine.PsiphonEngine
import com.alka.vpn.settings.AppSettings
import com.alka.vpn.settings.DnsMode
import com.alka.vpn.settings.EngineType
import kotlinx.coroutines.runBlocking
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
    fun settingsDefaultEngine_isTor() {
        // Tor is the free, open default engine; Psiphon needs credentials.
        assertEquals(EngineType.TOR, AppSettings().engine)
    }

    @Test
    fun engine_withoutConfig_neverReportsConnected() = runBlocking {
        val engine = PsiphonEngine(configProvider = { null })
        assertFalse(engine.isConfigured())
        engine.connect(AppSettings())
        assertTrue(engine.state.value is EngineState.Error)
    }

    @Test
    fun engine_withEmptyCredentials_isNotConfigured() {
        val engine = PsiphonEngine(
            configProvider = { """{"PropagationChannelId":"","SponsorId":""}""" }
        )
        assertFalse(engine.isConfigured())
    }

    @Test
    fun engine_withCredentials_isConfigured() {
        val engine = PsiphonEngine(
            configProvider = { """{"PropagationChannelId":"ABC123","SponsorId":"XYZ789"}""" }
        )
        assertTrue(engine.isConfigured())
    }
}
