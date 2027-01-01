package com.alka.vpn.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.alka.vpn.settings.EffectiveEngine
import com.alka.vpn.engine.DpiPreset
import com.alka.vpn.engine.TorBridges
import com.alka.vpn.engine.TorConnectMode
import com.alka.vpn.settings.EngineMode
import com.alka.vpn.settings.WarpMode
import com.alka.vpn.engine.CdnLists

@Composable
fun AppSettingsScreen(
    vm: MainViewModel,
    onOpenDns: () -> Unit,
    onOpenAdvanced: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val settings by vm.settings.collectAsState()
    val effective by vm.effectiveEngine.collectAsState()
    val autoTor by vm.autoTor.collectAsState()
    val warpAccount by vm.warpAccount.collectAsState()
    val warpBusy by vm.warpBusy.collectAsState()
    val context = LocalContext.current

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text(
            "تنظیمات",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground
        )

        SectionTitle("ظاهر")
        GlassCard(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth(),
                Arrangement.SpaceBetween,
                Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (settings.darkTheme) "حالت تاریک 🌙" else "حالت روشن ☀️",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "با دکمه خورشید/ماه تم کل برنامه عوض می‌شه و ذخیره می‌مونه.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(12.dp))
                ThemeSwitch(
                    darkTheme = settings.darkTheme,
                    onToggle = { vm.setDarkTheme(it) },
                    height = 44.dp
                )
            }
        }

        SectionTitle("روش اتصال")
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text(
                    "روش فعلی: " + when {
                        settings.combinedMode -> "ترکیبی (خودکار)"
                        effective == EffectiveEngine.XRAY -> "V2Ray / Xray"
                        effective == EffectiveEngine.WARP -> "Cloudflare WARP (رایگان)"
                        effective == EffectiveEngine.DPI -> "DPI (دورزدن فیلتر)"
                        autoTor -> "Tor (خودکار — کانفیگی نیست)"
                        else -> "Tor (رایگان)"
                    },
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                EngineOptionRow(
                    "ترکیبی (خودکار)",
                    "به ترتیب DPI، بعد WARP MASQUE، بعد WARP WireGuard و بعد Tor CDN/پل رو امتحان می‌کنه تا یکی واقعاً وصل بشه",
                    settings.combinedMode
                ) { vm.settingsRepo.update { it.copy(combinedMode = true) } }
                EngineOptionRow(
                    "خودکار (پیشنهادی)",
                    "اگه کانفیگ V2Ray انتخاب شده باشه V2Ray، وگرنه خودکار Tor رایگان",
                    !settings.combinedMode && settings.engineMode == EngineMode.AUTO
                ) { vm.setEngineMode(EngineMode.AUTO) }
                EngineOptionRow(
                    "V2Ray / Xray",
                    "کانفیگ‌های شخصی تو از بخش «کانفیگ‌ها»؛ اگه کانفیگی نباشه خودکار Tor",
                    !settings.combinedMode && settings.engineMode == EngineMode.XRAY
                ) { vm.setEngineMode(EngineMode.XRAY) }
                EngineOptionRow(
                    "Tor (رایگان)",
                    "همیشه از شبکه Tor؛ بدون حساب و اشتراک، ولی کندتر",
                    !settings.combinedMode && settings.engineMode == EngineMode.TOR
                ) { vm.setEngineMode(EngineMode.TOR) }
                EngineOptionRow(
                    "Cloudflare WARP (رایگان)",
                    "سریع و بدون اشتراک؛ آی‌پی عوض می‌شه و خروجی از شبکه کلادفلره",
                    !settings.combinedMode && settings.engineMode == EngineMode.WARP
                ) { vm.setEngineMode(EngineMode.WARP) }
                EngineOptionRow(
                    "DPI (دورزدن فیلتر)",
                    "بدون سرور و خیلی سریع؛ آی‌پی عوض نمی‌شه، فقط فیلتر DPI دور زده می‌شه",
                    !settings.combinedMode && settings.engineMode == EngineMode.DPI
                ) { vm.setEngineMode(EngineMode.DPI) }
            }
        }

        SectionTitle("Tor — CDN و پل")
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text(
                    "CDN و پل کجا کمک می‌کنه؟ وقتی اتصال مستقیم Tor فیلتر یا بسته‌ست. " +
                        "ترافیک از مسیر دیگه‌ای (Snowflake یا پل obfs4) به Tor می‌رسه و " +
                        "شانس وصل‌شدن بالا می‌ره؛ سرعت رو بیشتر نمی‌کنه و ممکنه کندتر هم باشه.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                TorConnectMode.entries.forEach { mode ->
                    EngineOptionRow(
                        mode.labelFa,
                        mode.descFa,
                        settings.torConnectMode == mode
                    ) { vm.settingsRepo.update { it.copy(torConnectMode = mode) } }
                }
                if (settings.torConnectMode == TorConnectMode.MANUAL) {
                    var draft by remember(settings.torManualBridges) {
                        mutableStateOf(settings.torManualBridges)
                    }
                    var message by remember { mutableStateOf<String?>(null) }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        label = { Text("خط‌های پل (هر پل یک خط)") },
                        placeholder = { Text("obfs4 1.2.3.4:443 ... cert=... iat-mode=0") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        val result = TorBridges.parseManual(draft)
                        if (result.errorFa != null) {
                            message = result.errorFa
                        } else {
                            vm.settingsRepo.update { it.copy(torManualBridges = draft) }
                            message = "${result.lines.size} پل ذخیره شد ✅"
                        }
                    }) {
                        Text("ذخیره پل‌ها", fontWeight = FontWeight.Bold)
                    }
                    message?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        "پل رو می‌تونی از bridges.torproject.org یا ربات تلگرام GetBridgesBot بگیری. " +
                            "پل WebTunnel و meek توی ALKANG پشتیبانی نمی‌شه.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "پل‌های داخلی Snowflake و obfs4 از Tor Project گرفته شده‌ن.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SectionTitle("Cloudflare WARP")
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text(
                    "ترافیک تا کلادفلر رمزنگاری می‌شه و آی‌پی عوض می‌شه، ولی کلادفلر " +
                        "مقصد اتصال‌ها رو می‌بینه و کشور خروجی قابل انتخاب نیست " +
                        "(نزدیک‌ترین سرور). حساب رایگان WARP روی خود گوشی ساخته می‌شه و " +
                        "کلیدش فقط داخل برنامه می‌مونه. روش ثبت غیررسمیه و ممکنه " +
                        "کلادفلر روزی ببندتش.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                WarpMode.entries.forEach { mode ->
                    EngineOptionRow(
                        "WARP ${mode.labelFa}",
                        if (mode == WarpMode.MASQUE) {
                            "روش جدید کلادفلر روی QUIC/HTTP3؛ شبیه ترافیک وب دیده می‌شه"
                        } else {
                            "روش کلاسیک WARP روی WireGuard"
                        },
                        settings.warpMode == mode
                    ) { vm.settingsRepo.update { it.copy(warpMode = mode) } }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (warpAccount != null) "حساب WARP ساخته شده ✅"
                    else "هنوز حسابی ساخته نشده؛ اولین اتصال خودش می‌سازه.",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                Row {
                    Button(onClick = { vm.createWarpAccount() }, enabled = !warpBusy) {
                        Text(
                            if (warpBusy) "در حال انجام…" else "ساخت حساب جدید",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (warpAccount != null) {
                        Spacer(Modifier.width(10.dp))
                        Button(onClick = { vm.deleteWarpAccount() }, enabled = !warpBusy) {
                            Text("حذف حساب", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }


        SectionTitle("CDN — خودکار / دستی")
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text(
                    "خودکار یعنی لیست داخلی برنامه. دستی یعنی آی‌پی و دامنه خودت رو وارد کنی: " +
                        "آی‌پی‌ها به‌عنوان نقطه اتصال جایگزین WARP (MASQUE و WireGuard) به ترتیب " +
                        "امتحان می‌شن و دامنه‌ها به‌عنوان front دامنه Snowflake استفاده می‌شن. " +
                        "روی obfs4 و کانفیگ‌های V2Ray اعمال نمی‌شه، چون اونجا معنای فنی نداره.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                EngineOptionRow(
                    "خودکار (پیش‌فرض)",
                    "لیست داخلی؛ بدون نیاز به واردکردن چیزی",
                    !settings.cdnManual
                ) { vm.settingsRepo.update { it.copy(cdnManual = false) } }
                EngineOptionRow(
                    "دستی",
                    "لیست آی‌پی لبه CDN و دامنه/SNI خودت",
                    settings.cdnManual
                ) { vm.settingsRepo.update { it.copy(cdnManual = true) } }
                if (settings.cdnManual) {
                    var ipDraft by remember(settings.cdnIps) {
                        mutableStateOf(settings.cdnIps)
                    }
                    var domainDraft by remember(settings.cdnDomains) {
                        mutableStateOf(settings.cdnDomains)
                    }
                    var cdnMessage by remember { mutableStateOf<String?>(null) }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = ipDraft,
                        onValueChange = { ipDraft = it },
                        label = { Text("آی‌پی‌های لبه CDN (هر خط یکی، CIDR هم می‌شه)") },
                        placeholder = { Text("162.159.192.1\n188.114.96.0/24") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = domainDraft,
                        onValueChange = { domainDraft = it },
                        label = { Text("دامنه‌های front / SNI (هر خط یکی)") },
                        placeholder = { Text("cdn.example.com") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2
                    )
                    Spacer(Modifier.height(8.dp))
                    Row {
                        Button(onClick = {
                            val ips = CdnLists.parseIps(ipDraft)
                            val domains = CdnLists.parseDomains(domainDraft)
                            cdnMessage = when {
                                ips.errorFa != null -> ips.errorFa
                                domains.errorFa != null -> domains.errorFa
                                else -> {
                                    vm.settingsRepo.update {
                                        it.copy(cdnIps = ipDraft, cdnDomains = domainDraft)
                                    }
                                    "${ips.values.size} آی‌پی و ${domains.values.size} دامنه ذخیره شد ✅"
                                }
                            }
                        }) {
                            Text("ذخیره لیست CDN", fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Button(onClick = {
                            ipDraft = ""
                            domainDraft = ""
                            vm.settingsRepo.update {
                                it.copy(cdnManual = false, cdnIps = "", cdnDomains = "")
                            }
                            cdnMessage = "پاک شد و برگشت به حالت خودکار."
                        }) {
                            Text("پاک‌کردن", fontWeight = FontWeight.Bold)
                        }
                    }
                    cdnMessage?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        SectionTitle("DPI — دورزدن فیلتر")
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text(
                    "DPI سرور نداره: روی خود گوشی بسته‌ها رو طوری می‌فرسته که فیلترینگ " +
                        "اسم سایت رو نفهمه. برای همین خیلی سریعه، ولی آی‌پی عوض نمی‌شه و " +
                        "رمزنگاری هم نداره. اگه سایتی با آی‌پی بسته شده باشه، DPI جواب " +
                        "نمی‌ده؛ اون‌وقت Tor یا WARP یا V2Ray بزن.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                DpiPreset.entries.forEach { preset ->
                    EngineOptionRow(
                        preset.labelFa,
                        preset.descFa,
                        settings.dpiPreset == preset
                    ) { vm.settingsRepo.update { it.copy(dpiPreset = preset) } }
                }
            }
        }

        SectionTitle("اتصال")
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                SettingSwitchRow(
                    "اتصال مجدد خودکار",
                    "اگه تونل بیفته یا شبکه عوض بشه، خودش دوباره وصل می‌شه",
                    settings.autoReconnect
                ) { v -> vm.settingsRepo.update { it.copy(autoReconnect = v) } }
                SettingSwitchRow(
                    "ادامه اتصال بعد از بستن برنامه",
                    "بستن یا سوایپ ALKANG از برنامه‌های اخیر، VPN رو قطع نمی‌کنه؛ " +
                        "فقط با دکمه قطع یا نوتیفیکیشن قطع می‌شه",
                    settings.keepVpnAfterClose
                ) { v -> vm.settingsRepo.update { it.copy(keepVpnAfterClose = v) } }
                SettingSwitchRow(
                    "لرزش (هپتیک)",
                    "لرزش کوتاه هنگام زدن دکمه‌ها",
                    settings.haptics
                ) { v -> vm.settingsRepo.update { it.copy(haptics = v) } }
                SettingSwitchRow(
                    "انیمیشن‌ها",
                    "تمساح سه‌بعدی در بخش درباره",
                    settings.animations
                ) { v -> vm.settingsRepo.update { it.copy(animations = v) } }
            }
        }

        SectionTitle("بیشتر")
        NavCard(Icons.Filled.Dns, "مدیریت DNS", settings.dnsSummary(), onOpenDns)
        NavCard(
            Icons.Filled.Settings, "تنظیمات پیشرفته",
            "Mux، مسیریابی، پورت‌ها، MTU، تقسیم ترافیک و عیب‌یابی", onOpenAdvanced
        )
        NavCard(
            Icons.Filled.Lock, "Kill Switch اندروید",
            "«Always-on VPN» و «Block connections without VPN» رو برای ALKANG فعال کن"
        ) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_VPN_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }
        NavCard(
            Icons.Filled.Lock, "راهنمای MIUI / شیائومی",
            "برای قطع‌نشدن VPN: تنظیمات گوشی ← برنامه‌ها ← ALKANG ← " +
                "«شروع خودکار» روشن و باتری روی «بدون محدودیت»"
        ) {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        NavCard(Icons.Filled.Info, "درباره ALKANG", "نسخه 3.8.0 · موتورها و مجوزها", onOpenAbout)

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun NavCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    GlassCard(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clickable { onClick() }
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onSelect() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected, onClick = onSelect,
            colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
        )
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun AboutScreen(vm: MainViewModel, onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth()) { ScreenHeader("درباره", onBack) }
        Spacer(Modifier.height(16.dp))
        Image(
            painter = painterResource(R.drawable.alkang_logo),
            contentDescription = "لوگوی ALKANG",
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(150.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "ALKANG",
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            "نسخه 3.8.0",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        val settings by vm.settings.collectAsState()
        val state by vm.engineState.collectAsState()
        Croc3dView(
            state = state,
            animationsEnabled = settings.animations,
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
        )
        Spacer(Modifier.height(8.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Text(
                "موتورها (همه واقعی؛ «متصل» فقط بعد از تأیید تونل):\n" +
                    "• V2Ray / Xray: کانفیگ‌های شخصی vless/vmess/trojan/ss و اشتراک، " +
                    "با پینگ واقعی و TUN مستقیم مثل v2rayNG.\n" +
                    "• Tor: رایگان و بدون حساب؛ وقتی کانفیگ V2Ray نیست، خودکار انتخاب می‌شه.\n" +
                    "• Cloudflare WARP: رایگان و سریع؛ حساب روی گوشی ساخته می‌شه.\n" +
                    "• DPI: دورزدن فیلتر روی خود گوشی، بدون تغییر آی‌پی.\n\n" +
                    "هسته Xray: ${vm.xrayCoreVersion().ifBlank { "—" }}\n\n" +
                    "مجوزها: Three.js (MIT) · Xray-core (MPL 2.0) · Arti (MIT/Apache) · lyrebird + Snowflake (BSD) · " +
                    "hev-socks5-tunnel (MIT) · ByeDPI (MIT) · usque (MIT) · Vazirmatn (OFL) · Jetpack Compose (Apache 2.0)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}
