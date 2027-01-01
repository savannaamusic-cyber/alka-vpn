package com.alka.vpn.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alka.vpn.R
import com.alka.vpn.engine.EngineState
import com.alka.vpn.settings.EffectiveEngine
import com.alka.vpn.settings.EngineMode

@Composable
fun HomeScreen(
    vm: MainViewModel,
    onConnectTap: () -> Unit,
    onOpenConfigs: () -> Unit
) {
    val settings by vm.settings.collectAsState()
    val state by vm.engineState.collectAsState()
    val effective by vm.effectiveEngine.collectAsState()
    val autoTor by vm.autoTor.collectAsState()
    val torMethod by vm.torMethod.collectAsState()
    val combinedStep by vm.combinedStep.collectAsState()
    val profiles by vm.profiles.collectAsState()
    val selectedId by vm.selectedProfileId.collectAsState()
    val duration by vm.durationSec.collectAsState()
    val down by vm.downSpeed.collectAsState()
    val up by vm.upSpeed.collectAsState()
    val speedMbps by vm.speedMbps.collectAsState()
    val speedTesting by vm.speedTesting.collectAsState()

    val selectedProfile = profiles.firstOrNull { it.id == selectedId }
    val connected = state as? EngineState.Connected
    val statusColor = when (state) {
        is EngineState.Connected -> AlkaColors.Connected
        is EngineState.Error -> AlkaColors.Error
        EngineState.Connecting, EngineState.Disconnecting -> Color(0xFFFF8A00)
        EngineState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusText = when (state) {
        is EngineState.Connected -> "متصل شد ✅"
        EngineState.Connecting -> combinedStep?.let { "در حال اتصال · $it…" } ?: when (effective) {
            EffectiveEngine.TOR ->
                "در حال اتصال به Tor" + (torMethod?.let { " · روش: $it" } ?: "") + "…"
            EffectiveEngine.WARP -> "در حال اتصال به WARP ${settings.warpMode.labelFa}…"
            EffectiveEngine.DPI -> "در حال اتصال DPI…"
            EffectiveEngine.XRAY -> "در حال اتصال…"
        }
        EngineState.Disconnecting -> "در حال قطع…"
        is EngineState.Error -> "اتصال ناموفق بود"
        EngineState.Disconnected -> "وصل نیستی"
    }
    val engineLabel = when {
        settings.combinedMode && combinedStep != null -> combinedStep!!
        effective == EffectiveEngine.XRAY && selectedProfile != null ->
            "${selectedProfile.flagEmoji} ${selectedProfile.name}".trim()
        effective == EffectiveEngine.WARP -> "Cloudflare WARP · ${settings.warpMode.labelFa}"
        effective == EffectiveEngine.DPI -> "DPI · ${settings.dpiPreset.labelFa}"
        autoTor -> "Tor (خودکار — کانفیگی نیست)" + (torMethod?.let { " · $it" } ?: "")
        else -> "Tor (رایگان)" + (torMethod?.let { " · $it" } ?: "")
    }
    val server = connected?.server
    val locationText = when {
        server?.countryCode != null -> {
            val place = listOfNotNull(server.country, server.city)
                .filter { it.isNotBlank() }.joinToString("، ")
            "${server.flagEmoji} $place".trim() + (server.ip?.let { " · IP: $it" } ?: "")
        }
        effective == EffectiveEngine.DPI && connected != null ->
            "آی‌پی خودت (DPI آی‌پی رو عوض نمی‌کنه)"
        connected != null -> "در حال تشخیص…"
        else -> "بعد از اتصال مشخص می‌شود"
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.alkang_logo),
                contentDescription = "لوگوی ALKANG",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "ALKANG",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    "VPN سریع و رایگان",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ThemeSwitch(
                darkTheme = settings.darkTheme,
                onToggle = { vm.setDarkTheme(it) },
                height = 30.dp
            )
        }

        Spacer(Modifier.height(18.dp))

        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(statusColor.copy(alpha = 0.14f))
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Text(
                statusText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = statusColor,
                textAlign = TextAlign.Center
            )
        }

        Spacer(Modifier.height(10.dp))

        Text(
            if (connected != null) formatDuration(duration) else "00:00",
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onBackground
        )

        PowerConnectButton(
            state = state,
            hapticsEnabled = settings.haptics,
            onClick = onConnectTap
        )

        Spacer(Modifier.height(14.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TrafficCard(
                title = "دانلود",
                value = if (connected != null) formatSpeed(down) else "—",
                icon = { Icon(Icons.Filled.ArrowDownward, contentDescription = "دانلود", tint = AlkaColors.Connected) },
                modifier = Modifier.weight(1f)
            )
            TrafficCard(
                title = "آپلود",
                value = if (connected != null) formatSpeed(up) else "—",
                icon = { Icon(Icons.Filled.ArrowUpward, contentDescription = "آپلود", tint = Color(0xFFFF8A00)) },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(14.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EnginePill("ترکیبی", settings.combinedMode) {
                vm.updateSettings { it.copy(combinedMode = !it.combinedMode) }
            }
            EnginePill("خودکار", !settings.combinedMode && settings.engineMode == EngineMode.AUTO) {
                vm.setEngineMode(EngineMode.AUTO)
            }
            EnginePill("V2Ray", !settings.combinedMode && settings.engineMode == EngineMode.XRAY) {
                vm.setEngineMode(EngineMode.XRAY)
            }
            EnginePill("Tor", !settings.combinedMode && settings.engineMode == EngineMode.TOR) {
                vm.setEngineMode(EngineMode.TOR)
            }
            EnginePill("WARP", !settings.combinedMode && settings.engineMode == EngineMode.WARP) {
                vm.setEngineMode(EngineMode.WARP)
            }
            EnginePill("DPI", !settings.combinedMode && settings.engineMode == EngineMode.DPI) {
                vm.setEngineMode(EngineMode.DPI)
            }
        }

        Spacer(Modifier.height(12.dp))

        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface)
                .clickable { onOpenConfigs() }
                .padding(16.dp)
        ) {
            Text(
                "موتور / کانفیگ انتخابی",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                engineLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "لوکیشن خروجی: $locationText",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (connected != null) {
            TextButton(onClick = { vm.runSpeedTest() }, enabled = !speedTesting) {
                if (speedTesting) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("در حال تست سرعت…", fontWeight = FontWeight.Bold)
                } else {
                    Text(
                        "تست سرعت" + (speedMbps?.let { " · %.1f Mbps".format(it) } ?: ""),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else if (effective == EffectiveEngine.TOR && state is EngineState.Disconnected) {
            TextButton(onClick = onOpenConfigs) {
                Text("افزودن کانفیگ V2Ray", fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun TrafficCard(
    title: String,
    value: String,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        icon()
        Spacer(Modifier.height(6.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EnginePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) AlkaColors.emeraldGradient
                else androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceVariant,
                        MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            )
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color(0xFF04240F) else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
