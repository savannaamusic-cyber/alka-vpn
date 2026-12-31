package com.alka.vpn.ui

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alka.vpn.R
import com.alka.vpn.settings.EngineType

@Composable
fun AppSettingsScreen(
    vm: MainViewModel,
    onOpenDns: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
    ) {
        Text("تنظیمات", style = MaterialTheme.typography.headlineMedium, color = AlkaColors.TextPrimary)
        Spacer(Modifier.height(16.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("موتور VPN", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                EngineOptionRow(
                    "V2Ray / Xray (کانفیگ شخصی)",
                    "هسته قوی Xray با کانفیگ و اشتراک خودت؛ سریع‌ترین گزینه.",
                    settings.engine == EngineType.XRAY
                ) { vm.settingsRepo.update { it.copy(engine = EngineType.XRAY) } }
                EngineOptionRow(
                    "Tor (رایگان)",
                    "تونل واقعی از شبکه Tor؛ بدون حساب کاربری، سرعت کمتر.",
                    settings.engine == EngineType.TOR
                ) { vm.settingsRepo.update { it.copy(engine = EngineType.TOR) } }
                EngineOptionRow(
                    "Psiphon (نیازمند کانفیگ رسمی)",
                    "نیازمند PropagationChannelId/SponsorId از Psiphon Inc.",
                    settings.engine == EngineType.PSIPHON
                ) { vm.settingsRepo.update { it.copy(engine = EngineType.PSIPHON) } }
            }
        }
        Spacer(Modifier.height(16.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                SettingSwitchRow(
                    "اتصال مجدد خودکار",
                    "نگهبان اتصال: اگر تونل بیفته یا شبکه عوض بشه، خودکار دوباره وصل می‌شه",
                    settings.autoReconnect
                ) { v -> vm.settingsRepo.update { it.copy(autoReconnect = v) } }
                SettingSwitchRow("بازخورد لمسی", "لرزش هنگام اتصال و قطع", settings.haptics) { v ->
                    vm.settingsRepo.update { it.copy(haptics = v) }
                }
                SettingSwitchRow("انیمیشن تمساح سه‌بعدی", "حرکت و جلوه‌های تمساح", settings.animations) { v ->
                    vm.settingsRepo.update { it.copy(animations = v) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        NavCard(Icons.Filled.Dns, "مدیریت DNS", "DNS داخل تونل، DoH و DoT") { onOpenDns() }
        Spacer(Modifier.height(12.dp))
        NavCard(Icons.Filled.Tune, "تنظیمات پیشرفته شبکه", "MTU، تقسیم ترافیک، عیب‌یابی، گزارش‌ها") { onOpenAdvanced() }
        Spacer(Modifier.height(12.dp))
        NavCard(
            Icons.Filled.Lock,
            "Kill Switch (همیشه روشن)",
            "در تنظیمات اندروید «VPN همیشه روشن» و «مسدودکردن بدون VPN» رو برای ALKANG فعال کن تا هیچ ترافیکی بیرون تونل نره"
        ) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        Spacer(Modifier.height(12.dp))
        NavCard(Icons.Filled.Info, "درباره ALKANG", "نسخه ۲.۰، موتورها و مجوزها") { onOpenAbout() }
    }
}

@Composable
private fun NavCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(icon, null, tint = AlkaColors.Primary)
                Spacer(Modifier.size(12.dp))
                Column {
                    Text(title, fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
                    Text(subtitle, color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = AlkaColors.Muted)
        }
    }
}

@Composable
private fun EngineOptionRow(title: String, subtitle: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onSelect() }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected, onClick = onSelect,
            colors = RadioButtonDefaults.colors(
                selectedColor = AlkaColors.Primary, unselectedColor = AlkaColors.Muted
            )
        )
        Spacer(Modifier.size(8.dp))
        Column {
            Text(title, fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
            Text(subtitle, color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun AboutScreen(vm: MainViewModel, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth()) { ScreenHeader("درباره", onBack) }
        Spacer(Modifier.height(16.dp))
        Image(
            painter = painterResource(R.drawable.alkang_logo),
            contentDescription = "ALKANG",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(170.dp).clip(CircleShape)
        )
        Spacer(Modifier.height(14.dp))
        Text("ALKANG", style = MaterialTheme.typography.headlineMedium, color = AlkaColors.TextPrimary, fontWeight = FontWeight.Black)
        Text("نسخه ۲.۰ — سبک، قوی، بدون قطعی 🐊", color = AlkaColors.Muted)
        Spacer(Modifier.height(20.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text(
                    "موتورها",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "• V2Ray/Xray: هسته واقعی Xray با کانفیگ شخصی (vless/vmess/trojan/ss + اشتراک)، " +
                        "تست پینگ و سرعت واقعی، نگهبان اتصال مجدد خودکار.\n" +
                        "• Tor رایگان: Arti + tun2socks، بدون حساب کاربری.\n" +
                        "• Psiphon: در انتظار کانفیگ رسمی Psiphon Inc.\n" +
                        "ALKANG هیچ‌وقت بدون تونل واقعی «متصل» نشون نمی‌ده و سرور ساختگی نداره.",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                Text("حریم خصوصی و امنیت", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "کانفیگ‌ها و تنظیمات فقط روی گوشی خودت ذخیره می‌شن. DNS از داخل تونل رد می‌شه. " +
                        "برای Kill Switch کامل، در تنظیمات اندروید VPN همیشه روشن رو فعال کن.",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                Text("مجوزها", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Three.js: MIT · Xray-core: MPL 2.0 · Arti (Tor): MIT/Apache 2.0 · " +
                        "hev-socks5-tunnel: MIT · Jetpack Compose: Apache 2.0 · Vazirmatn: OFL",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
