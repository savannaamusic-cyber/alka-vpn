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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alka.vpn.R
import com.alka.vpn.engine.EngineState
import com.alka.vpn.settings.EffectiveEngine

/**
 * ALKANG home: logo + theme switch header, 3D crocodile, real status/exit
 * info, and the big hamster-wheel connect button.
 */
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
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header: spider logo + ALKANG + status + theme switch.
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.alkang_logo),
                contentDescription = "لوگوی ALKANG",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(46.dp)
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
                        .width(44.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(AlkaColors.emeraldGradient)
                )
            }
            StatusPill(state)
            Spacer(Modifier.width(10.dp))
            ThemeSwitch(
                darkTheme = settings.darkTheme,
                onToggle = { vm.setDarkTheme(it) },
                height = 34.dp
            )
        }

        // 3D crocodile (Three.js, offline).
        Croc3dView(
            state = state,
            animationsEnabled = settings.animations,
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
        )

        // Engine card: what will actually run (auto-Tor made explicit).
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Row(
                    Modifier.fillMaxWidth(),
                    Arrangement.SpaceBetween,
                    Alignment.CenterVertically
                ) {
                    Text(
                        "موتور اتصال",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        when {
                            effective == EffectiveEngine.XRAY -> "V2Ray / Xray"
                            autoTor -> "Tor (خودکار — کانفیگی نیست)"
                            else -> "Tor (رایگان)"
                        },
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        effective == EffectiveEngine.XRAY && selectedProfile != null ->
                            "${selectedProfile.flagEmoji} ${selectedProfile.name} · ${selectedProfile.summary()}"
                        autoTor ->
                            "هنوز کانفیگ V2Ray نداری؛ خودکار با Tor رایگان وصل می‌شی. " +
                                "از بخش «کانفیگ‌ها» می‌تونی کانفیگ اضافه کنی."
                        else -> "اتصال رایگان از شبکه Tor؛ ممکنه کندتر از V2Ray باشه."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (effective == EffectiveEngine.TOR) {
                    TextButton(onClick = onOpenConfigs) {
                        Text("رفتن به کانفیگ‌های V2Ray", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Real exit / session info (only from the verified tunnel).
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                if (connected?.server != null) {
                    val server = connected.server
                    val place = listOfNotNull(server.country, server.city)
                        .filter { it.isNotBlank() }.joinToString("، ")
                    Text(
                        "${server.flagEmoji} ${server.name}".trim(),
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (place.isNotBlank() && place != server.name) {
                        Text(
                            place,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    server.ip?.let {
                        Text(
                            "IP خروجی: $it",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    server.isp?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    server.latencyMs?.let {
                        Text(
                            "پینگ اتصال: ${it}ms",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        when (state) {
                            EngineState.Connecting -> "در حال ساخت تونل واقعی…"
                            EngineState.Disconnecting -> "در حال قطع تونل…"
                            is EngineState.Error -> "اتصال ناموفق بود."
                            else -> "وصل نیستی."
                        },
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "ALKANG فقط وقتی «متصل» نشون می‌ده که تونل واقعاً برقرار و بررسی شده باشه.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    StatItem(Icons.Filled.Timer, "مدت", if (connected != null) formatDuration(duration) else "—")
                    StatItem(Icons.Filled.ArrowDownward, "دانلود", formatSpeed(down))
                    StatItem(Icons.Filled.ArrowUpward, "آپلود", formatSpeed(up))
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    Arrangement.SpaceBetween,
                    Alignment.CenterVertically
                ) {
                    Text(
                        speedMbps?.let { "سرعت واقعی: %.1f Mbps".format(it) }
                            ?: "تست سرعت واقعی از داخل تونل",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { vm.runSpeedTest() },
                        enabled = connected != null && !speedTesting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(50)
                    ) {
                        if (speedTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("در حال تست…", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("تست سرعت", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // Big hamster-wheel connect button.
        HamsterConnectButton(
            state = state,
            animationsEnabled = settings.animations,
            hapticsEnabled = settings.haptics,
            onClick = onConnectTap,
            size = 240.dp
        )

        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun StatItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            icon, contentDescription = label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            value,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
