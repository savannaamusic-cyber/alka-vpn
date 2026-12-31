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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
        Text("تنظیمات", style = MaterialTheme.typography.headlineMedium, color = AlkaColors.TextPrimary)
        Spacer(Modifier.height(16.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("موتور VPN", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                EngineOptionRow(
                    title = "Tor (رایگان)",
                    subtitle = "تونل واقعی از طریق شبکهٔ Tor؛ بدون نیاز به حساب کاربری، با سرعت کمتر.",
                    selected = settings.engine == EngineType.TOR
                ) { vm.settingsRepo.update { it.copy(engine = EngineType.TOR) } }
                EngineOptionRow(
                    title = "V2Ray/Xray (کانفیگ شخصی)",
                    subtitle = "اتصال با کانفیگ شخصی شما (لینک اشتراک یا کانفیگ VLESS/VMess/Trojan).",
                    selected = settings.engine == EngineType.XRAY
                ) { vm.settingsRepo.update { it.copy(engine = EngineType.XRAY) } }
                EngineOptionRow(
                    title = "Psiphon (نیازمند کانفیگ رسمی)",
                    subtitle = "نیازمند PropagationChannelId/SponsorId صادرشده از سوی Psiphon Inc.",
                    selected = settings.engine == EngineType.PSIPHON
                ) { vm.settingsRepo.update { it.copy(engine = EngineType.PSIPHON) } }
            }
        }
        Spacer(Modifier.height(16.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                SettingSwitchRow("بازخورد لمسی", "لرزش هنگام اتصال و قطع اتصال", settings.haptics) { v ->
                    vm.settingsRepo.update { it.copy(haptics = v) }
                }
                SettingSwitchRow("انیمیشن‌ها", "شخصیت آلکا، ذرات و جلوه‌های حرکتی", settings.animations) { v ->
                    vm.settingsRepo.update { it.copy(animations = v) }
                }
                SettingSwitchRow("اتصال مجدد خودکار", "اتصال دوباره پس از قطع‌شدن شبکه", settings.autoReconnect) { v ->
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
                        Text("تنظیمات پیشرفتهٔ شبکه", fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
                        Text("MTU، تقسیم ترافیک، عیب‌یابی، TLS و گزارش‌ها", color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = AlkaColors.Muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth().clickable { onOpenAbout() }) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Info, null, tint = AlkaColors.Primary)
                    Spacer(Modifier.size(12.dp))
                    Column {
                        Text("دربارهٔ ALKA VPN", fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
                        Text("نسخه، وضعیت موتورها و مجوزها", color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = AlkaColors.Muted)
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
        Row(Modifier.fillMaxWidth()) { ScreenHeader("درباره", onBack) }
        Spacer(Modifier.height(16.dp))
        Image(
            painter = painterResource(R.drawable.alka_connected),
            contentDescription = "شخصیت آلکا",
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(180.dp).clip(CircleShape)
        )
        Spacer(Modifier.height(16.dp))
        Text("ALKA VPN", style = MaterialTheme.typography.headlineMedium, color = AlkaColors.TextPrimary)
        Text("نسخهٔ ۱.۲", color = AlkaColors.Muted)
        Spacer(Modifier.height(20.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("موتور Tor (پیش‌فرض، رایگان)", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Arti + tun2socks — تونل واقعی Tor",
                    fontWeight = FontWeight.Bold, color = AlkaColors.Primary
                )
                Text(
                    "آلکا با استفاده از Arti (کلاینت رسمی Tor) و hev-socks5-tunnel از طریق شبکهٔ " +
                        "رایگان و باز Tor متصل می‌شود؛ بدون نیاز به حساب کاربری یا اطلاعات ورود. " +
                        "سرعت Tor از VPNهای تجاری کمتر است و برخی سایت‌ها خروجی‌های Tor را مسدود می‌کنند. " +
                        "وضعیت «متصل» فقط پس از تأیید خروجی توسط check.torproject.org نمایش داده می‌شود.",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                Text("موتور V2Ray/Xray (کانفیگ شخصی)", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "اتصال با کانفیگ شخصی شما",
                    fontWeight = FontWeight.Bold, color = AlkaColors.Primary
                )
                Text(
                    "با انتخاب این موتور، آلکا با کانفیگ شخصی شما (لینک اشتراک یا کانفیگ " +
                        "VLESS/VMess/Trojan) و هستهٔ Xray متصل می‌شود. کانفیگ فقط روی دستگاه " +
                        "شما ذخیره می‌شود و وضعیت «متصل» فقط پس از برقراری واقعی تونل نمایش داده می‌شود.",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                Text("موتور Psiphon (جایگزین)", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "پیکربندی نشده — در انتظار اطلاعات رسمی Psiphon",
                    fontWeight = FontWeight.Bold, color = AlkaColors.Primary
                )
                Text(
                    "تونل Psiphon زمانی فعال می‌شود که PropagationChannelId/SponsorId صادرشده از سوی " +
                        "Psiphon Inc. و کتابخانهٔ tunnel-core افزوده شوند (به README مراجعه کنید). " +
                        "برنامه هرگز اتصال جعلی نمایش نمی‌دهد.",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("حریم خصوصی", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "تنظیمات فقط روی دستگاه شما می‌ماند. گزارش‌ها دادهٔ حساسی ندارند و هرگز بارگذاری نمی‌شوند. " +
                        "عیب‌یابی‌ها (IP عمومی، DNS و TLS) فقط با ضربهٔ شما اجرا می‌شوند.",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("مجوزها", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "تصویر شخصیت آلکا: اثر اصلی، ساخته‌شده برای ALKA VPN.\n" +
                        "Jetpack Compose / AndroidX: مجوز Apache 2.0.\n" +
                        "Arti (کلاینت Tor): مجوز MIT / Apache 2.0.\n" +
                        "hev-socks5-tunnel: مجوز MIT.\n" +
                        "Xray-core: مجوز MPL 2.0.\n" +
                        "Psiphon Tunnel Core: مجوز GPLv3 (در صورت همراه‌شدن).",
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
