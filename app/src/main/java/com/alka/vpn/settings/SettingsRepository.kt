package com.alka.vpn.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DnsMode { AUTO, CUSTOM, DOH, DOT }
enum class SplitMode { OFF, INCLUDE, EXCLUDE }

/** Tunnel engine. TOR free/open; XRAY user configs; PSIPHON needs Psiphon Inc. credentials. */
enum class EngineType { TOR, XRAY, PSIPHON }

data class AppSettings(
    val engine: EngineType = EngineType.TOR,
    val dnsMode: DnsMode = DnsMode.AUTO,
    val dnsProvider: String = "Cloudflare",
    val customDnsPrimary: String = "1.1.1.1",
    val customDnsSecondary: String = "1.0.0.1",
    val dohUrl: String = "https://cloudflare-dns.com/dns-query",
    val dotHost: String = "one.one.one.one",
    val mtu: Int = 1400,
    val autoReconnect: Boolean = true,
    val connectTimeoutSec: Int = 30,
    val splitMode: SplitMode = SplitMode.OFF,
    val splitPackages: Set<String> = emptySet(),
    val proxyHost: String = "",
    val proxyPort: String = "",
    val haptics: Boolean = true,
    val animations: Boolean = true
) {
    /** DNS servers that would be applied inside the tunnel once connected. */
    fun tunnelDnsServers(): List<String> = when (dnsMode) {
        DnsMode.AUTO -> listOf("1.1.1.1", "1.0.0.1")
        DnsMode.CUSTOM -> listOf(customDnsPrimary, customDnsSecondary).filter { it.isNotBlank() }
        DnsMode.DOH, DnsMode.DOT -> listOf("1.1.1.1", "1.0.0.1") // resolver endpoint handled by engine
    }

    fun dnsSummary(): String = when (dnsMode) {
        DnsMode.AUTO -> "خودکار ($dnsProvider)"
        DnsMode.CUSTOM -> "دستی $customDnsPrimary"
        DnsMode.DOH -> "DoH ${dohUrl.removePrefix("https://").substringBefore("/")}"
        DnsMode.DOT -> "DoT $dotHost"
    }
}

/** SharedPreferences-backed settings with a StateFlow. No secrets are stored. */
class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("alka_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings = AppSettings(
        engine = runCatching { EngineType.valueOf(prefs.getString("engine", "TOR")!!) }.getOrDefault(EngineType.TOR),
        dnsMode = runCatching { DnsMode.valueOf(prefs.getString("dnsMode", "AUTO")!!) }.getOrDefault(DnsMode.AUTO),
        dnsProvider = prefs.getString("dnsProvider", "Cloudflare") ?: "Cloudflare",
        customDnsPrimary = prefs.getString("dnsPrimary", "1.1.1.1") ?: "1.1.1.1",
        customDnsSecondary = prefs.getString("dnsSecondary", "1.0.0.1") ?: "1.0.0.1",
        dohUrl = prefs.getString("dohUrl", "https://cloudflare-dns.com/dns-query") ?: "https://cloudflare-dns.com/dns-query",
        dotHost = prefs.getString("dotHost", "one.one.one.one") ?: "one.one.one.one",
        mtu = prefs.getInt("mtu", 1400),
        autoReconnect = prefs.getBoolean("autoReconnect", true),
        connectTimeoutSec = prefs.getInt("timeout", 30),
        splitMode = runCatching { SplitMode.valueOf(prefs.getString("splitMode", "OFF")!!) }.getOrDefault(SplitMode.OFF),
        splitPackages = prefs.getStringSet("splitPackages", emptySet())?.toSet() ?: emptySet(),
        proxyHost = prefs.getString("proxyHost", "") ?: "",
        proxyPort = prefs.getString("proxyPort", "") ?: "",
        haptics = prefs.getBoolean("haptics", true),
        animations = prefs.getBoolean("animations", true)
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString("engine", next.engine.name)
            .putString("dnsMode", next.dnsMode.name)
            .putString("dnsProvider", next.dnsProvider)
            .putString("dnsPrimary", next.customDnsPrimary)
            .putString("dnsSecondary", next.customDnsSecondary)
            .putString("dohUrl", next.dohUrl)
            .putString("dotHost", next.dotHost)
            .putInt("mtu", next.mtu)
            .putBoolean("autoReconnect", next.autoReconnect)
            .putInt("timeout", next.connectTimeoutSec)
            .putString("splitMode", next.splitMode.name)
            .putStringSet("splitPackages", next.splitPackages)
            .putString("proxyHost", next.proxyHost)
            .putString("proxyPort", next.proxyPort)
            .putBoolean("haptics", next.haptics)
            .putBoolean("animations", next.animations)
            .apply()
    }

    fun resetDns() = update {
        it.copy(
            dnsMode = DnsMode.AUTO, dnsProvider = "Cloudflare",
            customDnsPrimary = "1.1.1.1", customDnsSecondary = "1.0.0.1",
            dohUrl = "https://cloudflare-dns.com/dns-query", dotHost = "one.one.one.one"
        )
    }
}
