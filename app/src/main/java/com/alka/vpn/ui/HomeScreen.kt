package com.alka.vpn.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alka.vpn.R
import com.alka.vpn.engine.EngineState
import com.alka.vpn.settings.EffectiveEngine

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
    val profiles by vm.profiles.collectAsState()
    val selectedId by vm.selectedProfileId.collectAsState()
    val duration by vm.durationSec.collectAsState()
    val down by vm.downSpeed.collectAsState()
    val up by vm.upSpeed.collectAsState()
    val speedMbps by vm.speedMbps.collectAsState()
    val speedTesting by vm.speedTesting.collectAsState()

    val selectedProfile = profiles.firstOrNull { it.id == selectedId }
    val connected = state as? EngineState.Connected

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
            Column(Modifier.weight(1f)) {
                Text(
                    "ALKANG",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Box(
                    Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(AlkaColors.emeraldGradient)
                )
            }
            ThemeSwitch(
                darkTheme = settings.darkTheme,
                onToggle = { vm.setDarkTheme(it) },
                height = 30.dp
            )
        }

        Spacer(Modifier.weight(1f))

        RockerConnectButton(
            state = state,
            hapticsEnabled = settings.haptics,
            onClick = onConnectTap
        )

        Spacer(Modifier.height(20.dp))

        Text(
            when (state) {
                is EngineState.Connected -> "متصل شد ✅"
                EngineState.Connecting -> when (effective) {
                    EffectiveEngine.TOR ->
                        "در حال اتصال به Tor" + (torMethod?.let { " · روش: $it" } ?: "") + "…"
                    EffectiveEngine.WARP -> "در حال اتصال به WARP…"
                    EffectiveEngine.DPI -> "در حال اتصال DPI…"
                    EffectiveEngine.XRAY -> "در حال اتصال…"
                }
                EngineState.Disconnecting -> "در حال قطع…"
                is EngineState.Error -> "اتصال ناموفق بود"
                EngineState.Disconnected -> "وصل نیستی"
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = when (state) {
                is EngineState.Connected -> AlkaColors.Connected
                is EngineState.Error -> AlkaColors.Error
                EngineState.Connecting, EngineState.Disconnecting -> AlkaColors.Warning
                EngineState.Disconnected -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(6.dp))

        Text(
            "کانفیگ: " + when {
                effective == EffectiveEngine.XRAY && selectedProfile != null ->
                    "${selectedProfile.flagEmoji} ${selectedProfile.name}".trim()
                effective == EffectiveEngine.WARP -> "Cloudflare WARP (رایگان)"
                effective == EffectiveEngine.DPI ->
                    "DPI · ${settings.dpiPreset.labelFa}"
                autoTor -> "Tor (خودکار — کانفیگی نیست)" +
                    (torMethod?.let { " · $it" } ?: "")
                else -> "Tor (رایگان)" + (torMethod?.let { " · $it" } ?: "")
            },
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        val server = connected?.server
        Text(
            "لوکیشن خروجی: " + when {
                server?.countryCode != null -> {
                    val place = listOfNotNull(server.country, server.city)
                        .filter { it.isNotBlank() }
                        .joinToString("، ")
                    "${server.flagEmoji} $place".trim() +
                        (server.ip?.let { " · IP: $it" } ?: "")
                }
                effective == EffectiveEngine.DPI && connected != null ->
                    "آی‌پی خودت (DPI آی‌پی رو عوض نمی‌کنه)"
                connected != null -> "در حال تشخیص…"
                else -> "بعد از اتصال مشخص می‌شود"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )

        if (connected != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                "${formatDuration(duration)} · ↓ ${formatSpeed(down)} · ↑ ${formatSpeed(up)}" +
                    (speedMbps?.let { " · %.1f Mbps".format(it) } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            TextButton(onClick = { vm.runSpeedTest() }, enabled = !speedTesting) {
                if (speedTesting) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("در حال تست سرعت…", fontWeight = FontWeight.Bold)
                } else {
                    Text("تست سرعت", fontWeight = FontWeight.Bold)
                }
            }
        } else if (effective == EffectiveEngine.TOR && state is EngineState.Disconnected) {
            TextButton(onClick = onOpenConfigs) {
                Text("افزودن کانفیگ V2Ray", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.weight(1f))
    }
}
