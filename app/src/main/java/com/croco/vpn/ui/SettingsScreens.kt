package com.croco.vpn.ui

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
import com.croco.vpn.R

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
        Text("Settings", style = MaterialTheme.typography.headlineMedium, color = CrocoColors.TextPrimary)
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
                    Icon(Icons.Filled.Tune, null, tint = CrocoColors.Primary)
                    Spacer(Modifier.size(12.dp))
                    Column {
                        Text("Advanced network settings", fontWeight = FontWeight.Bold, color = CrocoColors.TextPrimary)
                        Text("MTU, split tunneling, diagnostics, TLS, logs", color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Icon(Icons.Filled.ChevronRight, null, tint = CrocoColors.Muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth().clickable { onOpenAbout() }) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Info, null, tint = CrocoColors.Primary)
                    Spacer(Modifier.size(12.dp))
                    Column {
                        Text("About CROCO VPN", fontWeight = FontWeight.Bold, color = CrocoColors.TextPrimary)
                        Text("Version, engine status, licenses", color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Icon(Icons.Filled.ChevronRight, null, tint = CrocoColors.Muted)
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
            painter = painterResource(R.drawable.croco_connected),
            contentDescription = "CROCO mascot",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(180.dp).clip(CircleShape)
        )
        Spacer(Modifier.height(16.dp))
        Text("CROCO VPN", style = MaterialTheme.typography.headlineMedium, color = CrocoColors.TextPrimary)
        Text("Version 1.0", color = CrocoColors.Muted)
        Spacer(Modifier.height(20.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("PSIPHON ENGINE", color = CrocoColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (vm.engine.isConfigured()) "Credentials configured"
                    else "Not configured — awaiting Psiphon credentials",
                    fontWeight = FontWeight.Bold, color = CrocoColors.Primary
                )
                Text(
                    "CROCO integrates Psiphon Tunnel Core officially. Tunneling activates " +
                        "once PropagationChannelId/SponsorId issued by Psiphon Inc. and the " +
                        "tunnel-core library are added (see README). The app never fakes a connection.",
                    color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("PRIVACY", color = CrocoColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Settings stay on-device. Logs contain no sensitive data and are never uploaded. " +
                        "Diagnostics (public IP, DNS, TLS) run only when you tap them.",
                    color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("LICENSES", color = CrocoColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Mascot artwork: original, created for CROCO VPN.\n" +
                        "Jetpack Compose / AndroidX: Apache License 2.0.\n" +
                        "Psiphon Tunnel Core: GPLv3 (when bundled).",
                    color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
