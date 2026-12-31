package com.alka.vpn.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alka.vpn.engine.EngineState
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
    val profiles by vm.profiles.collectAsState()
    val selectedId by vm.selectedProfileId.collectAsState()
    val connected = state is EngineState.Connected
    val selectedProfile = profiles.firstOrNull { it.id == selectedId } ?: profiles.firstOrNull()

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
            // لوگوی بیرونی: ALKA VPN
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        "ALKA VPN", fontWeight = FontWeight.Black, fontSize = 26.sp,
                        letterSpacing = 3.sp, color = AlkaColors.TextPrimary
                    )
                    Box(
                        Modifier
                            .size(width = 64.dp, height = 4.dp)
                            .background(AlkaColors.emeraldGradient, RoundedCornerShape(50))
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(state)
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "تنظیمات", tint = AlkaColors.Muted)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // چیپ موتور انتخاب‌شده
            Surface(
                shape = RoundedCornerShape(50),
                color = AlkaColors.SurfaceElevated,
                contentColor = AlkaColors.Primary
            ) {
                Text(
                    text = when (settings.engine) {
                        EngineType.TOR -> "موتور: Tor (رایگان)"
                        EngineType.XRAY -> "موتور: V2Ray / Xray"
                        EngineType.PSIPHON -> "موتور: Psiphon"
                    },
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Spacer(Modifier.height(6.dp))

            // لیوان آب + تمساحِ در حال قدم‌زدن داخلش 🐊
            WaterGlassButton(
                state = state,
                animationsEnabled = settings.animations,
                onClick = onConnectTap
            )

            Text(
                text = when (state) {
                    is EngineState.Connected -> "متصل شدی، در امانی 🐊💚"
                    EngineState.Connecting -> "لیوان داره پر می‌شه…"
                    EngineState.Disconnecting -> "آب داره خالی می‌شه…"
                    is EngineState.Error -> "اتصال ناموفق بود"
                    EngineState.Disconnected -> "آماده‌ای؟ روی لیوان بزن"
                },
                style = MaterialTheme.typography.headlineMedium,
                color = AlkaColors.TextPrimary
            )
            Text(
                text = if (connected) {
                    val h = duration / 3600; val m = (duration % 3600) / 60; val s = duration % 60
                    String.format("مدت اتصال: %02d:%02d:%02d", h, m, s)
                } else when (settings.engine) {
                    EngineType.TOR -> "Tor رایگانه و حساب کاربری نمی‌خواد"
                    EngineType.XRAY -> selectedProfile?.let { "سرور انتخاب‌شده: ${it.name}" }
                        ?: "از بخش «کانفیگ‌ها» یک سرور اضافه کن"
                    EngineType.PSIPHON -> if (vm.engine.isConfigured()) {
                        "سایفون پیکربندی شده"
                    } else {
                        "سایفون هنوز پیکربندی نشده"
                    }
                },
                color = AlkaColors.Muted,
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(Modifier.height(20.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassCard(Modifier.weight(1f)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.ArrowDownward, null, tint = AlkaColors.Primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("دانلود", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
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
                            Text("آپلود", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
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
                            if (connected) "داخل تونل فعاله" else "داخل تونل اعمال می‌شه",
                            color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                GlassCard(Modifier.weight(1f)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Public, null, tint = AlkaColors.Primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("سرور", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(Modifier.height(6.dp))
                        val server = (state as? EngineState.Connected)?.server
                        Text(
                            server?.let { "${it.country} · ${it.name}" }
                                ?: selectedProfile?.name
                                ?: "خودکار",
                            fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary, maxLines = 1
                        )
                        Text(
                            when {
                                server?.latencyMs != null -> "پینگ: ${server.latencyMs} میلی‌ثانیه"
                                server != null -> "اتصال برقراره"
                                settings.engine == EngineType.TOR -> "خروجی Tor بعد از اتصال نشون داده می‌شه"
                                settings.engine == EngineType.XRAY ->
                                    if (selectedProfile != null) "آماده اتصال" else "کانفیگی انتخاب نشده"
                                else -> "سروری نیست؛ موتور پیکربندی نشده"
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
