package com.alka.vpn.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DnsMode { AUTO, CUSTOM, DOH, DOT }
enum class SplitMode { OFF, INCLUDE, EXCLUDE }

/**
 * Which tunnel the user asked for.
 * AUTO: V2Ray when a config is selected, otherwise Tor (free) automatically.
 * TOR: always Tor. XRAY: V2Ray, but still falls back to Tor when no config
 * exists/is selected, so the connect button always has a real engine.
 */
enum class EngineMode { AUTO, TOR, XRAY }

/** The engine that will actually run. */
enum class EffectiveEngine { TOR, XRAY }

object EngineResolver {
    fun resolve(mode: EngineMode, hasSelectedProfile: Boolean): EffectiveEngine = when (mode) {
        EngineMode.TOR -> EffectiveEngine.TOR
        EngineMode.AUTO, EngineMode.XRAY ->
            if (hasSelectedProfile) EffectiveEngine.XRAY else EffectiveEngine.TOR
    }

    /** True when Tor is running only because no V2Ray config is available. */
    fun isAutoTor(mode: EngineMode, hasSelectedProfile: Boolean): Boolean =
        mode != EngineMode.TOR && !hasSelectedProfile
}

data class AppSettings(
    val engineMode: EngineMode = EngineMode.AUTO,
    val darkTheme: Boolean = true,
    val dnsMode: DnsMode = DnsMode.AUTO,
    val dnsProvider: String = "Cloudflare",
    val customDnsPrimary: String = "1.1.1.1",
    val customDnsSecondary: String = "1.0.0.1",
    val dohUrl: String = "https://cloudflare-dns.com/dns-query",
    val dotHost: String = "one.one.one.one",
    val mtu: Int = 1400,
    val autoReconnect: Boolean = true,
    /** Keep the tunnel up when the app is closed/swiped from recents. */
    val keepVpnAfterClose: Boolean = true,
    val connectTimeoutSec: Int = 30,
    val splitMode: SplitMode = SplitMode.OFF,
    val splitPackages: Set<String> = emptySet(),
    val haptics: Boolean = true,
    val animations: Boolean = true,
    /** Xray multiplex (vless/vmess without flow); off by default (Vision/REALITY). */
    val muxEnabled: Boolean = false,
    /** Inbound sniffing (http/tls/quic dest override) for domain routing. */
    val sniffingEnabled: Boolean = true,
    /** Local SOCKS inbound port of the Xray core. */
    val socksPort: Int = 10808,
    /** Local HTTP inbound port of the Xray core. */
    val httpPort: Int = 10809,
    /** Private/LAN CIDRs go direct instead of through the proxy. */
    val bypassLan: Boolean = true,
    /** DNS queryStrategy UseIP (true) vs UseIPv4 (false). */
    val ipv6Enabled: Boolean = false,
    /** Force tlsSettings.allowInsecure=true for every TLS outbound. */
    val allowInsecureOverride: Boolean = false,
    /** Periodically refresh subscriptions (UI/scheduler side). */
    val autoUpdateSubs: Boolean = false,
    /** Custom routing domains, one per line or comma-separated. */
    val routingDirectDomains: String = "",
    val routingProxyDomains: String = "",
    val routingBlockDomains: String = ""
) {
    /** DNS servers applied inside the tunnel once connected. */
    fun tunnelDnsServers(): List<String> = when (dnsMode) {
        DnsMode.AUTO -> when (dnsProvider) {
            "Google" -> listOf("8.8.8.8", "8.8.4.4")
            "Quad9" -> listOf("9.9.9.9", "149.112.112.112")
            "AdGuard" -> listOf("94.140.14.14", "94.140.15.15")
            else -> listOf("1.1.1.1", "1.0.0.1")
        }
        DnsMode.CUSTOM -> listOf(customDnsPrimary, customDnsSecondary).filter { it.isNotBlank() }
        DnsMode.DOH, DnsMode.DOT -> listOf("1.1.1.1", "1.0.0.1")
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

    private fun load(): AppSettings {
        // Migrate the old "engine" key (TOR/XRAY/anything else) to EngineMode.
        val mode = runCatching {
            EngineMode.valueOf(prefs.getString("engineMode", null) ?: "")
        }.getOrElse {
            when (prefs.getString("engine", null)) {
                "TOR" -> EngineMode.TOR
                "XRAY" -> EngineMode.XRAY
                else -> EngineMode.AUTO
            }
        }
        return AppSettings(
            engineMode = mode,
            darkTheme = prefs.getBoolean("darkTheme", true),
            dnsMode = runCatching { DnsMode.valueOf(prefs.getString("dnsMode", "AUTO")!!) }
                .getOrDefault(DnsMode.AUTO),
            dnsProvider = prefs.getString("dnsProvider", "Cloudflare") ?: "Cloudflare",
            customDnsPrimary = prefs.getString("dnsPrimary", "1.1.1.1") ?: "1.1.1.1",
            customDnsSecondary = prefs.getString("dnsSecondary", "1.0.0.1") ?: "1.0.0.1",
            dohUrl = prefs.getString("dohUrl", "https://cloudflare-dns.com/dns-query")
                ?: "https://cloudflare-dns.com/dns-query",
            dotHost = prefs.getString("dotHost", "one.one.one.one") ?: "one.one.one.one",
            mtu = prefs.getInt("mtu", 1400),
            autoReconnect = prefs.getBoolean("autoReconnect", true),
            keepVpnAfterClose = prefs.getBoolean("keepVpnAfterClose", true),
            connectTimeoutSec = prefs.getInt("timeout", 30),
            splitMode = runCatching { SplitMode.valueOf(prefs.getString("splitMode", "OFF")!!) }
                .getOrDefault(SplitMode.OFF),
            splitPackages = prefs.getStringSet("splitPackages", emptySet())?.toSet() ?: emptySet(),
            haptics = prefs.getBoolean("haptics", true),
            animations = prefs.getBoolean("animations", true),
            muxEnabled = prefs.getBoolean("muxEnabled", false),
            sniffingEnabled = prefs.getBoolean("sniffingEnabled", true),
            socksPort = prefs.getInt("socksPort", 10808),
            httpPort = prefs.getInt("httpPort", 10809),
            bypassLan = prefs.getBoolean("bypassLan", true),
            ipv6Enabled = prefs.getBoolean("ipv6Enabled", false),
            allowInsecureOverride = prefs.getBoolean("allowInsecureOverride", false),
            autoUpdateSubs = prefs.getBoolean("autoUpdateSubs", false),
            routingDirectDomains = prefs.getString("routingDirectDomains", "") ?: "",
            routingProxyDomains = prefs.getString("routingProxyDomains", "") ?: "",
            routingBlockDomains = prefs.getString("routingBlockDomains", "") ?: ""
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString("engineMode", next.engineMode.name)
            .remove("engine")
            .putBoolean("darkTheme", next.darkTheme)
            .putString("dnsMode", next.dnsMode.name)
            .putString("dnsProvider", next.dnsProvider)
            .putString("dnsPrimary", next.customDnsPrimary)
            .putString("dnsSecondary", next.customDnsSecondary)
            .putString("dohUrl", next.dohUrl)
            .putString("dotHost", next.dotHost)
            .putInt("mtu", next.mtu)
            .putBoolean("autoReconnect", next.autoReconnect)
            .putBoolean("keepVpnAfterClose", next.keepVpnAfterClose)
            .putInt("timeout", next.connectTimeoutSec)
            .putString("splitMode", next.splitMode.name)
            .putStringSet("splitPackages", next.splitPackages)
            .putBoolean("haptics", next.haptics)
            .putBoolean("animations", next.animations)
            .putBoolean("muxEnabled", next.muxEnabled)
            .putBoolean("sniffingEnabled", next.sniffingEnabled)
            .putInt("socksPort", next.socksPort)
            .putInt("httpPort", next.httpPort)
            .putBoolean("bypassLan", next.bypassLan)
            .putBoolean("ipv6Enabled", next.ipv6Enabled)
            .putBoolean("allowInsecureOverride", next.allowInsecureOverride)
            .putBoolean("autoUpdateSubs", next.autoUpdateSubs)
            .putString("routingDirectDomains", next.routingDirectDomains)
            .putString("routingProxyDomains", next.routingProxyDomains)
            .putString("routingBlockDomains", next.routingBlockDomains)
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
