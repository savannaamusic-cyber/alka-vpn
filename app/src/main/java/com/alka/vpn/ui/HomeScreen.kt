package com.alka.vpn.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
        is EngineState.Connected -> "متصل شد"
        EngineState.Connecting -> combinedStep?.let { "در حال اتصال · $it…" } ?: when (effective) {
            EffectiveEngine.TOR ->
                "داره با Tor وصل می‌شه" + (torMethod?.let { " · $it" } ?: "") + "…"
            EffectiveEngine.WARP -> "داره با وارپ ${settings.warpMode.labelFa} وصل می‌شه…"
            EffectiveEngine.DPI -> "داره با DPI وصل می‌شه…"
            EffectiveEngine.XRAY -> "در حال اتصال…"
        }
        EngineState.Disconnecting -> "داره قطع می‌شه…"
        is EngineState.Error -> "وصل نشد"
        EngineState.Disconnected -> "وصل نیستی"
    }
    val methodLabel = when {
        settings.combinedMode && combinedStep != null -> combinedStep!!
        settings.combinedMode -> "ترکیبی"
        settings.engineMode == EngineMode.AUTO && effective == EffectiveEngine.XRAY &&
            selectedProfile != null ->
            "خودکار · ${selectedProfile.flagEmoji} ${selectedProfile.name}".trim()
        settings.engineMode == EngineMode.AUTO && autoTor -> "خودکار · Tor"
        effective == EffectiveEngine.XRAY && selectedProfile != null ->
            "${selectedProfile.flagEmoji} ${selectedProfile.name}".trim()
        effective == EffectiveEngine.WARP -> "وارپ ${settings.warpMode.labelFa}"
        effective == EffectiveEngine.DPI -> "DPI · ${settings.dpiPreset.labelFa}"
        autoTor -> "Tor (کانفیگ نداری)" + (torMethod?.let { " · $it" } ?: "")
        else -> "Tor" + (torMethod?.let { " · $it" } ?: "")
    }
    val server = connected?.server
    val locationText = when {
        server?.countryCode != null -> {
            val place = listOfNotNull(server.country, server.city)
                .filter { it.isNotBlank() }.joinToString("، ")
            "${server.flagEmoji} $place".trim() + (server.ip?.let { " · IP: $it" } ?: "")
        }
        effective == EffectiveEngine.DPI && connected != null ->
            "آی‌پی خودت — DPI عوضش نمی‌کنه"
        connected != null -> "داره پیدا می‌کنه…"
        else -> "بعد از وصل‌شدن معلوم می‌شه"
    }

    Box(Modifier.fillMaxSize()) {
        SpiderWebEffect(
            modifier = Modifier.fillMaxSize(),
            color = if (settings.darkTheme) {
                Color.White.copy(alpha = 0.22f)
            } else {
                Color(0xFF0C1F14).copy(alpha = 0.12f)
            }
        )
        ConnectGlow(
            state = state,
            modifier = Modifier.fillMaxSize()
        )
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.alkang_logo),
                contentDescription = "لوگوی ALKANG",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "ALKANG",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            ThemeSwitch(
                darkTheme = settings.darkTheme,
                onToggle = { vm.setDarkTheme(it) },
                height = 30.dp
            )
        }
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 84.dp)
                .height(40.dp),
            contentAlignment = Alignment.Center
        ) {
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
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            Modifier.align(Alignment.Center),
            contentAlignment = Alignment.Center
        ) {
            PowerConnectButton(
                state = state,
                hapticsEnabled = settings.haptics,
                onClick = onConnectTap
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(150.dp)
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "روش: $methodLabel",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
            Text(
                "لوکیشن: $locationText",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            if (connected != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "${formatDuration(duration)} · ↓ ${formatSpeed(down)} · ↑ ${formatSpeed(up)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                TextButton(onClick = { vm.runSpeedTest() }, enabled = !speedTesting) {
                    if (speedTesting) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("داره سرعت رو می‌سنجه…", fontWeight = FontWeight.Bold)
                    } else {
                        Text(
                            "تست سرعت" + (speedMbps?.let { " · %.1f Mbps".format(it) } ?: ""),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
