package com.alka.vpn.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alka.vpn.R
import com.alka.vpn.settings.EngineType

@Composable
fun AppSettingsScreen(
    vm: MainViewModel,
    onOpenAdvanced: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val settings by vm.settings.collectAsState()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, color = AlkaColors.TextPrimary)
        Spacer(Modifier.height(16.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("VPN ENGINE", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                EngineOptionRow(
                    title = "Tor (free)",
                    subtitle = "Real tunnel via the Tor network. No account needed; speeds are slower.",
                    selected = settings.engine == EngineType.TOR
                ) { vm.settingsRepo.update { it.copy(engine = EngineType.TOR) } }
                EngineOptionRow(
                    title = "Psiphon (requires config)",
                    subtitle = "Needs PropagationChannelId/SponsorId issued by Psiphon Inc.",
                    selected = settings.engine == EngineType.PSIPHON
                ) { vm.settingsRepo.update { it.copy(engine = EngineType.PSIPHON) } }
            }
        }
        Spacer(Modifier.height(16.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                SettingSwitchRow("Haptics", "Vibration feedback on connect actions", settings.haptics) { v ->
                    vm.settingsRepo.update { it.copy(haptics = v) }
                }
                SettingSwitchRow("Animations", "Mascot, particles and motion effects", settings.animations) { v ->
                    vm.settingsRepo.update { it.copy(animations = v) }
                }
                SettingSwitchRow("Auto-reconnect", "Reconnect after network drops", settings.autoReconnect) { v ->
                    vm.settingsRepo.update { it.copy(autoReconnect = v) }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        GlassCard(Modifier.fillMaxWidth().clickable { onOpenAdvanced() }) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Tune, null, tint = AlkaColors.Primary)
                    Spacer(Modifier.size(12.dp))
                    Column {
                        Text("Advanced network settings", fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
                        Text("MTU, split tunneling, diagnostics, TLS, logs", color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Icon(Icons.Filled.ChevronRight, null, tint = AlkaColors.Muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth().clickable { onOpenAbout() }) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Info, null, tint = AlkaColors.Primary)
                    Spacer(Modifier.size(12.dp))
                    Column {
                        Text("About ALKA VPN", fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
                        Text("Version, engine status, licenses", color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Icon(Icons.Filled.ChevronRight, null, tint = AlkaColors.Muted)
            }
        }
    }
}

@Composable
fun AboutScreen(vm: MainViewModel, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth()) { ScreenHeader("About", onBack) }
        Spacer(Modifier.height(16.dp))
        Image(
            painter = painterResource(R.drawable.alka_connected),
            contentDescription = "ALKA mascot",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(180.dp).clip(CircleShape)
        )
        Spacer(Modifier.height(16.dp))
        Text("ALKA VPN", style = MaterialTheme.typography.headlineMedium, color = AlkaColors.TextPrimary)
        Text("Version 1.1", color = AlkaColors.Muted)
        Spacer(Modifier.height(20.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("TOR ENGINE (DEFAULT, FREE)", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Arti + tun2socks — real Tor tunnel",
                    fontWeight = FontWeight.Bold, color = AlkaColors.Primary
                )
                Text(
                    "ALKA connects through the free, open Tor network using Arti (the official " +
                        "Tor client) and hev-socks5-tunnel. No account or credentials needed. " +
                        "Tor is slower than a commercial VPN and some sites block Tor exits. " +
                        "CONNECTED is shown only after check.torproject.org confirms the exit.",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                Text("PSIPHON ENGINE (ALTERNATIVE)", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Not configured — awaiting Psiphon credentials",
                    fontWeight = FontWeight.Bold, color = AlkaColors.Primary
                )
                Text(
                    "Psiphon tunneling activates once PropagationChannelId/SponsorId issued by " +
                        "Psiphon Inc. and the tunnel-core library are added (see README). " +
                        "The app never fakes a connection.",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("PRIVACY", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Settings stay on-device. Logs contain no sensitive data and are never uploaded. " +
                        "Diagnostics (public IP, DNS, TLS) run only when you tap them.",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("LICENSES", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Mascot artwork: original, created for ALKA VPN.\n" +
                        "Jetpack Compose / AndroidX: Apache License 2.0.\n" +
                        "Arti (Tor client): MIT / Apache License 2.0.\n" +
                        "hev-socks5-tunnel: MIT.\n" +
                        "Psiphon Tunnel Core: GPLv3 (when bundled).",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}


@Composable
private fun EngineOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onSelect: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable { onSelect() }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onSelect,
            colors = RadioButtonDefaults.colors(
                selectedColor = AlkaColors.Primary,
                unselectedColor = AlkaColors.Muted
            )
        )
        Spacer(Modifier.size(8.dp))
        Column {
            Text(title, fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
            Text(subtitle, color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
