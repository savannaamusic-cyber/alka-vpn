package com.alka.vpn.settings

import android.content.Context
import com.alka.vpn.data.getSecureString
import com.alka.vpn.data.putSecureString
import com.alka.vpn.engine.DpiPreset
import com.alka.vpn.engine.TorConnectMode
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DnsMode { AUTO, CUSTOM, DOH, DOT }
enum class SplitMode { OFF, INCLUDE, EXCLUDE }

enum class EngineMode { AUTO, TOR, XRAY, WARP, DPI }

enum class EffectiveEngine { TOR, XRAY, WARP, DPI }

enum class ConnectSound(val labelFa: String) {
    FOX("صدا ۱"),
    WOLF("صدا ۲"),
    CHIME("صدا ۳"),
    BELL("صدا ۴"),
    POP("صدا ۵"),
    BIRD("صدا ۶"),
    SUCCESS("صدا ۷"),
    WHISTLE("صدا ۸"),
    DRUM("صدا ۹")
}

enum class WarpMode(val labelFa: String) {
    AUTO("خودکار"),
    MASQUE("MASQUE"),
    WIREGUARD("WireGuard"),
    CLOUDFLARE("کلودفلر")
}

object EngineResolver {
    fun resolve(mode: EngineMode, hasSelectedProfile: Boolean): EffectiveEngine = when (mode) {
        EngineMode.TOR -> EffectiveEngine.TOR
        EngineMode.WARP -> EffectiveEngine.WARP
        EngineMode.DPI -> EffectiveEngine.DPI
        EngineMode.AUTO, EngineMode.XRAY ->
            if (hasSelectedProfile) EffectiveEngine.XRAY else EffectiveEngine.TOR
    }

    fun isAutoTor(mode: EngineMode, hasSelectedProfile: Boolean): Boolean =
        (mode == EngineMode.AUTO || mode == EngineMode.XRAY) && !hasSelectedProfile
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

    val keepVpnAfterClose: Boolean = true,
    val connectTimeoutSec: Int = 30,
    val splitMode: SplitMode = SplitMode.OFF,
    val splitPackages: Set<String> = emptySet(),
    val haptics: Boolean = true,
    val animations: Boolean = true,

    val muxEnabled: Boolean = false,

    val sniffingEnabled: Boolean = true,

    val socksPort: Int = 10808,

    val httpPort: Int = 10809,

    val bypassLan: Boolean = true,

    val ipv6Enabled: Boolean = false,

    val allowInsecureOverride: Boolean = false,

    val autoUpdateSubs: Boolean = false,

    val routingDirectDomains: String = "",
    val routingProxyDomains: String = "",
    val routingBlockDomains: String = "",
    val torConnectMode: TorConnectMode = TorConnectMode.AUTO_CDN,
    val torManualBridges: String = "",
    val dpiPreset: DpiPreset = DpiPreset.AUTO,
    val warpMode: WarpMode = WarpMode.AUTO,
    val warpCdnEnabled: Boolean = true,
    val combinedMode: Boolean = false,
    val cdnManual: Boolean = false,
    val cdnIps: String = "",
    val cdnDomains: String = "",
    val connectSoundEnabled: Boolean = true,
    val connectSound: ConnectSound = ConnectSound.SUCCESS
) {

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

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("alka_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {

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
            routingDirectDomains = prefs.getSecureString("routingDirectDomains", "") ?: "",
            routingProxyDomains = prefs.getSecureString("routingProxyDomains", "") ?: "",
            routingBlockDomains = prefs.getSecureString("routingBlockDomains", "") ?: "",
            torConnectMode = runCatching {
                TorConnectMode.valueOf(prefs.getString("torConnectMode", "AUTO_CDN")!!)
            }.getOrDefault(TorConnectMode.AUTO_CDN),
            torManualBridges = prefs.getSecureString("torManualBridges", "") ?: "",
            dpiPreset = runCatching {
                DpiPreset.valueOf(prefs.getString("dpiPreset", "AUTO")!!)
            }.getOrDefault(DpiPreset.AUTO),
            warpMode = runCatching {
                WarpMode.valueOf(prefs.getString("warpMode", "AUTO")!!)
            }.getOrDefault(WarpMode.AUTO),
            warpCdnEnabled = prefs.getBoolean("warpCdnEnabled", true),
            combinedMode = prefs.getBoolean("combinedMode", false),
            cdnManual = prefs.getBoolean("cdnManual", false),
            cdnIps = prefs.getSecureString("cdnIps", "") ?: "",
            cdnDomains = prefs.getSecureString("cdnDomains", "") ?: "",
            connectSoundEnabled = prefs.getBoolean("connectSoundEnabled", true),
            connectSound = if (!prefs.getBoolean("soundDefaultV52", false)) {
                prefs.edit().putBoolean("soundDefaultV52", true)
                    .putString("connectSound", ConnectSound.SUCCESS.name).apply()
                ConnectSound.SUCCESS
            } else {
                runCatching {
                    ConnectSound.valueOf(prefs.getString("connectSound", "SUCCESS")!!)
                }.getOrDefault(ConnectSound.SUCCESS)
            }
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
            .putSecureString("routingDirectDomains", next.routingDirectDomains)
            .putSecureString("routingProxyDomains", next.routingProxyDomains)
            .putSecureString("routingBlockDomains", next.routingBlockDomains)
            .putString("torConnectMode", next.torConnectMode.name)
            .putSecureString("torManualBridges", next.torManualBridges)
            .putString("dpiPreset", next.dpiPreset.name)
            .putString("warpMode", next.warpMode.name)
            .putBoolean("warpCdnEnabled", next.warpCdnEnabled)
            .putBoolean("combinedMode", next.combinedMode)
            .putBoolean("cdnManual", next.cdnManual)
            .putSecureString("cdnIps", next.cdnIps)
            .putSecureString("cdnDomains", next.cdnDomains)
            .putBoolean("connectSoundEnabled", next.connectSoundEnabled)
            .putString("connectSound", next.connectSound.name)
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
