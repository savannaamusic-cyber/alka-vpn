package com.alka.vpn.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alka.vpn.R
import com.alka.vpn.engine.EngineState
import com.alka.vpn.mascot.AlkaMascot
import com.alka.vpn.monitor.NetworkMonitor
import com.alka.vpn.settings.EngineType

@Composable
fun HomeScreen(
    vm: MainViewModel,
    onConnectTap: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val state by vm.engineState.collectAsState()
    val settings by vm.settings.collectAsState()
    val duration by vm.durationSec.collectAsState()
    val down by vm.downSpeed.collectAsState()
    val up by vm.upSpeed.collectAsState()
    val connected = state is EngineState.Connected

    val topGlow by animateColorAsState(
        targetValue = when {
            connected -> AlkaColors.Secondary.copy(alpha = 0.35f)
            state == EngineState.Connecting -> AlkaColors.Primary.copy(alpha = 0.22f)
            else -> AlkaColors.Secondary.copy(alpha = 0.10f)
        },
        animationSpec = tween(900), label = "homeGlow"
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(topGlow, AlkaColors.Background, Color(0xFF050807)))
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.alka_connected),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(42.dp).clip(CircleShape)
                    )
                    Spacer(Modifier.size(10.dp))
                    Column {
                        Text(
                            "ALKA", fontWeight = FontWeight.Black, fontSize = 20.sp,
                            letterSpacing = 3.sp, color = AlkaColors.TextPrimary
                        )
                        Text(
                            "VPN", fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            letterSpacing = 6.sp, color = AlkaColors.Primary
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(state)
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = AlkaColors.Muted)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            AlkaMascot(state = state, animationsEnabled = settings.animations)
            Spacer(Modifier.height(4.dp))

            Text(
                text = when (state) {
                    is EngineState.Connected -> "You're protected"
                    EngineState.Connecting -> "Waking the croc…"
                    EngineState.Disconnecting -> "Going back to sleep…"
                    is EngineState.Error -> "Connection failed"
                    EngineState.Disconnected -> "Ready when you are"
                },
                style = MaterialTheme.typography.headlineMedium,
                color = AlkaColors.TextPrimary
            )
            Text(
                text = if (connected) {
                    val h = duration / 3600; val m = (duration % 3600) / 60; val s = duration % 60
                    String.format("Connected for %02d:%02d:%02d", h, m, s)
                } else if (settings.engine == EngineType.TOR) {
                    "Tor engine — free, no account needed"
                } else if (vm.engine.isConfigured()) {
                    "Psiphon engine configured"
                } else {
                    "Psiphon engine not configured yet"
                },
                color = AlkaColors.Muted,
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(Modifier.height(20.dp))
            ConnectButton(state = state, animationsEnabled = settings.animations, onTap = onConnectTap)
            Spacer(Modifier.height(24.dp))

            // Speed cards (real TrafficStats deltas, only while connected)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassCard(Modifier.weight(1f)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.ArrowDownward, null, tint = AlkaColors.Primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("DOWNLOAD", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (connected && down != null) NetworkMonitor.formatSpeed(down!!) else "—",
                            fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = AlkaColors.TextPrimary
                        )
                    }
                }
                GlassCard(Modifier.weight(1f)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.ArrowUpward, null, tint = AlkaColors.Secondary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("UPLOAD", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (connected && up != null) NetworkMonitor.formatSpeed(up!!) else "—",
                            fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = AlkaColors.TextPrimary
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassCard(Modifier.weight(1f)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Dns, null, tint = AlkaColors.Primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("DNS", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(settings.dnsSummary(), fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
                        Text(
                            if (connected) "Applied in tunnel" else "Applies in tunnel",
                            color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                GlassCard(Modifier.weight(1f)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Public, null, tint = AlkaColors.Primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("SERVER", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(Modifier.height(6.dp))
                        val server = (state as? EngineState.Connected)?.server
                        Text(
                            server?.let { "${it.country} · ${it.name}" } ?: "Automatic",
                            fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary
                        )
                        Text(
                            if (server != null) {
                                if (settings.engine == EngineType.TOR) "via Tor network" else "via Psiphon"
                            } else if (settings.engine == EngineType.TOR) {
                                "Tor exit shown after connect"
                            } else {
                                "No server — engine not configured"
                            },
                            color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
