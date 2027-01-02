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
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alka.vpn.R
import com.alka.vpn.settings.EffectiveEngine
import com.alka.vpn.engine.DpiPreset
import com.alka.vpn.engine.TorBridges
import com.alka.vpn.engine.TorConnectMode
import com.alka.vpn.settings.EngineMode
import com.alka.vpn.settings.ConnectSound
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
    var open by remember { mutableStateOf<String?>(null) }
    fun toggle(name: String) { open = if (open == name) null else name }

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
        Spacer(Modifier.height(14.dp))

        CategoryCard(
            "اتصال", "الان: " + when {
                settings.combinedMode -> "ترکیبی"
                effective == EffectiveEngine.XRAY -> "کانفیگ"
                effective == EffectiveEngine.WARP -> "وارپ ${settings.warpMode.labelFa}"
                effective == EffectiveEngine.DPI -> "DPI"
                autoTor -> "Tor (کانفیگ نداری)"
                else -> "Tor"
            }, Icons.Filled.Link,
            open == "اتصال", { toggle("اتصال") }
        ) {
            Column {
                Text(
                    "روش فعلی: " + when {
                        settings.combinedMode -> "ترکیبی"
                        effective == EffectiveEngine.XRAY -> "کانفیگ"
                        effective == EffectiveEngine.WARP -> "وارپ ${settings.warpMode.labelFa}"
                        effective == EffectiveEngine.DPI -> "DPI"
                        autoTor -> "Tor (کانفیگ نداری)"
                        else -> "Tor"
                    },
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(8.dp))
                EngineOptionRow(
                    "ترکیبی",
                    "خودش یکی‌یکی امتحان می‌کنه: وارپ خودکار، Tor، کانفیگ",
                    settings.combinedMode
                ) { vm.settingsRepo.update { it.copy(combinedMode = true) } }
                EngineOptionRow(
                    "خودکار",
                    "کانفیگ داشته باشی با اون وصل می‌شه، نداشته باشی با Tor",
                    !settings.combinedMode && settings.engineMode == EngineMode.AUTO
                ) { vm.setEngineMode(EngineMode.AUTO) }
                EngineOptionRow(
                    "کانفیگ",
                    "کانفیگ‌های خودت از بخش «کانفیگ‌ها»",
                    !settings.combinedMode && settings.engineMode == EngineMode.XRAY
                ) { vm.setEngineMode(EngineMode.XRAY) }
                EngineOptionRow(
                    "Tor",
                    "رایگانه ولی کندتره",
                    !settings.combinedMode && settings.engineMode == EngineMode.TOR
                ) { vm.setEngineMode(EngineMode.TOR) }
                EngineOptionRow(
                    "وارپ خودکار",
                    "خودش بهترین راه وارپ رو پیدا می‌کنه",
                    !settings.combinedMode && settings.engineMode == EngineMode.WARP &&
                        settings.warpMode == WarpMode.AUTO
                ) { vm.setWarpMode(WarpMode.AUTO) }
                EngineOptionRow(
                    "وارپ MASQUE",
                    "وارپ با روش جدید کلادفلر؛ آی‌پی عوض می‌شه",
                    !settings.combinedMode && settings.engineMode == EngineMode.WARP &&
                        settings.warpMode == WarpMode.MASQUE
                ) { vm.setWarpMode(WarpMode.MASQUE) }
                EngineOptionRow(
                    "وارپ WireGuard",
                    "وارپ با روش قدیمی و معروفش؛ آی‌پی عوض می‌شه",
                    !settings.combinedMode && settings.engineMode == EngineMode.WARP &&
                        settings.warpMode == WarpMode.WIREGUARD
                ) { vm.setWarpMode(WarpMode.WIREGUARD) }
                EngineOptionRow(
                    "وارپ کلودفلر",
                    "مستقیم با خود کلادفلر، بدون CDN",
                    !settings.combinedMode && settings.engineMode == EngineMode.WARP &&
                        settings.warpMode == WarpMode.CLOUDFLARE
                ) { vm.setWarpMode(WarpMode.CLOUDFLARE) }
                EngineOptionRow(
                    "DPI",
                    "سریع‌ترینه؛ آی‌پی عوض نمی‌شه، فقط فیلتر رو دور می‌زنه",
                    !settings.combinedMode && settings.engineMode == EngineMode.DPI
                ) { vm.setEngineMode(EngineMode.DPI) }
            }

        
                SettingSwitchRow(
                    "وصل‌شدن دوباره",
                    "اگه قطع شد خودش دوباره وصل می‌شه",
                    settings.autoReconnect
                ) { v -> vm.settingsRepo.update { it.copy(autoReconnect = v) } }
        }

        CategoryCard(
            "وارپ", "الان: وارپ ${settings.warpMode.labelFa}" +
                if (settings.warpCdnEnabled) " · CDN روشن" else " · CDN خاموش",
            Icons.Filled.Cloud,
            open == "وارپ", { toggle("وارپ") }
        ) {
            Column {
                Text(
                    "آی‌پی عوض می‌شه، ولی کلادفلر می‌بینه کجا وصل می‌شی و کشور رو " +
                        "نمی‌تونی انتخاب کنی. حسابش روی گوشی خودت ساخته می‌شه. " +
                        "ثبتش غیررسمیه؛ ممکنه یه روز بسته بشه.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                EngineOptionRow(
                    "وارپ خودکار",
                    "خودش بهترین راه رو پیدا می‌کنه",
                    settings.warpMode == WarpMode.AUTO
                ) { vm.setWarpMode(WarpMode.AUTO) }
                EngineOptionRow(
                    "وارپ MASQUE",
                    "روش جدید کلادفلر",
                    settings.warpMode == WarpMode.MASQUE
                ) { vm.setWarpMode(WarpMode.MASQUE) }
                EngineOptionRow(
                    "وارپ WireGuard",
                    "روش قدیمی و معروفش",
                    settings.warpMode == WarpMode.WIREGUARD
                ) { vm.setWarpMode(WarpMode.WIREGUARD) }
                EngineOptionRow(
                    "وارپ کلودفلر",
                    "مستقیم با خود کلادفلر، بدون CDN",
                    settings.warpMode == WarpMode.CLOUDFLARE
                ) { vm.setWarpMode(WarpMode.CLOUDFLARE) }
                SettingSwitchRow(
                    "CDN با وارپ",
                    "آی‌پی‌های CDN رو هم به‌عنوان راه جایگزین امتحان می‌کنه",
                    settings.warpCdnEnabled
                ) { v -> vm.settingsRepo.update { it.copy(warpCdnEnabled = v) } }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (warpAccount != null) "حساب وارپ داری ✅"
                    else "حساب نداری؛ اولین بار که وصل بشی خودش می‌سازه.",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                Row {
                    Button(onClick = { vm.createWarpAccount() }, enabled = !warpBusy) {
                        Text(
                            if (warpBusy) "صبر کن…" else "حساب جدید بساز",
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (warpAccount != null) {
                        Spacer(Modifier.width(10.dp))
                        Button(onClick = { vm.deleteWarpAccount() }, enabled = !warpBusy) {
                            Text("حساب رو پاک کن", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }


        
        }

        CategoryCard(
            "Tor و پل", settings.torConnectMode.labelFa, Icons.Filled.Public,
            open == "Tor و پل", { toggle("Tor و پل") }
        ) {
            Column {
                Text(
                    "اگه Tor مستقیم وصل نشد، پل کمک می‌کنه. سرعت رو بیشتر نمی‌کنه.",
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
                        "پل رو از bridges.torproject.org بگیر. WebTunnel و meek کار نمی‌کنن.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "پل‌های آماده از خود Tor اومدن.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

        
        }

        CategoryCard(
            "CDN", if (settings.cdnManual) "دستی" else "خودکار", Icons.Filled.Language,
            open == "CDN", { toggle("CDN") }
        ) {
            Column {
                Text(
                    "خودکار یعنی لیست خود برنامه. دستی یعنی آی‌پی و دامنه خودت رو بذاری؛ " +
                        "برای وارپ و Snowflake استفاده می‌شن، نه obfs4 و کانفیگ.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                EngineOptionRow(
                    "خودکار",
                    "لیست خود برنامه؛ کاری لازم نیست بکنی",
                    !settings.cdnManual
                ) { vm.settingsRepo.update { it.copy(cdnManual = false) } }
                EngineOptionRow(
                    "دستی",
                    "آی‌پی و دامنه خودت رو وارد کن",
                    settings.cdnManual
                ) { vm.settingsRepo.update { it.copy(cdnManual = true) } }
                val cdnTestRunning by vm.cdnTestRunning.collectAsState()
                val cdnTestProgress by vm.cdnTestProgress.collectAsState()
                val cdnHealthy by vm.cdnHealthy.collectAsState()
                val cdnTestMessage by vm.cdnTestMessage.collectAsState()
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { if (cdnTestRunning) vm.stopCdnTest() else vm.testCdnIps() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (cdnTestRunning) "توقف تست" else "تست آی‌پی‌های CDN",
                        fontWeight = FontWeight.Bold
                    )
                }
                cdnTestProgress?.let { (done, total) ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (cdnTestRunning) {
                            "داره تست می‌کنه: $done از $total"
                        } else {
                            "تست تموم شد: $done از $total"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (cdnHealthy.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        cdnHealthy.take(10).joinToString("\n") { (ip, ms) -> "$ip · $ms ms" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                cdnTestMessage?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (settings.cdnManual) {
                    var showCdnSheet by remember { mutableStateOf(false) }
                    var cdnMessage by remember { mutableStateOf<String?>(null) }
                    val ipCount = remember(settings.cdnIps) {
                        CdnLists.parseIps(settings.cdnIps).values.size
                    }
                    val domainCount = remember(settings.cdnDomains) {
                        CdnLists.parseDomains(settings.cdnDomains).values.size
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "$ipCount آی‌پی و $domainCount دامنه ذخیره شده",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { showCdnSheet = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("ویرایش آی‌پی و دامنه", fontWeight = FontWeight.Bold)
                    }
                    cdnMessage?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (showCdnSheet) {
                        CdnEditSheet(
                            initialIps = settings.cdnIps,
                            initialDomains = settings.cdnDomains,
                            onDismiss = { showCdnSheet = false },
                            onSave = { ips, domains ->
                                vm.settingsRepo.update {
                                    it.copy(cdnIps = ips, cdnDomains = domains)
                                }
                                cdnMessage = "ذخیره شد"
                                showCdnSheet = false
                            },
                            onClear = {
                                vm.settingsRepo.update {
                                    it.copy(cdnManual = false, cdnIps = "", cdnDomains = "")
                                }
                                cdnMessage = "پاک شد؛ برگشت به خودکار."
                                showCdnSheet = false
                            }
                        )
                    }
                }
            }

        
        }

        CategoryCard(
            "DPI", settings.dpiPreset.labelFa, Icons.Filled.Speed,
            open == "DPI", { toggle("DPI") }
        ) {
            Column {
                Text(
                    "DPI سرور نداره، روی گوشی خودت فیلتر رو گول می‌زنه. سریعه، ولی " +
                        "آی‌پی عوض نمی‌شه و رمزنگاری نداره. اگه جواب نداد وارپ یا Tor بزن.",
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

        CategoryCard(
            "کانفیگ‌ها", "پورت، مسیر و این چیزا", Icons.AutoMirrored.Filled.List,
            open == "کانفیگ‌ها", { toggle("کانفیگ‌ها") }
        ) {
            ConfigOptionsSection(vm)
        }

        CategoryCard(
            "برنامه", if (settings.darkTheme) "حالت تاریک" else "حالت روشن", Icons.Filled.Settings,
            open == "برنامه", { toggle("برنامه") }
        ) {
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
                        "تم برنامه رو عوض می‌کنه.",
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

        
            Column {
                SettingSwitchRow(
                    "بعد از بستن برنامه هم وصل بمونه",
                    "فقط با دکمه قطع یا نوتیف قطع می‌شه",
                    settings.keepVpnAfterClose
                ) { v -> vm.settingsRepo.update { it.copy(keepVpnAfterClose = v) } }
                SettingSwitchRow(
                    "لرزش",
                    "وقتی دکمه می‌زنی یه لرزش کوچیک می‌ده",
                    settings.haptics
                ) { v -> vm.settingsRepo.update { it.copy(haptics = v) } }
                SettingSwitchRow(
                    "انیمیشن‌ها",
                    "حرکت‌های کوچیک برنامه",
                    settings.animations
                ) { v -> vm.settingsRepo.update { it.copy(animations = v) } }
                SettingSwitchRow(
                    "صدای وصل‌شدن",
                    "وقتی وصل شد یه صدا می‌ده",
                    settings.connectSoundEnabled
                ) { v -> vm.settingsRepo.update { it.copy(connectSoundEnabled = v) } }
                if (settings.connectSoundEnabled) {
                    ConnectSound.entries.forEach { sound ->
                        EngineOptionRow(
                            sound.labelFa,
                            "بزن روش تا صداش رو بشنوی",
                            settings.connectSound == sound
                        ) {
                            vm.settingsRepo.update { it.copy(connectSound = sound) }
                            ConnectSoundPlayer.play(context, sound)
                        }
                    }
                }
            }

        
            NavCard(
                Icons.Filled.Notifications, "نوتیف اتصال",
                "تو تنظیمات گوشی روشن و خاموشش کن"
            ) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        NavCard(Icons.Filled.Dns, "DNS", settings.dnsSummary(), onOpenDns)
        NavCard(
            Icons.Filled.Settings, "پیشرفته",
            "پورت، مسیر، تقسیم ترافیک و این چیزا", onOpenAdvanced
        )
        NavCard(
            Icons.Filled.Lock, "Kill Switch",
            "تو تنظیمات اندروید برای ALKANG روشنش کن"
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
            Icons.Filled.Lock, "شیائومی داری؟",
            "شروع خودکار ALKANG رو روشن کن و باتریش رو بذار «بدون محدودیت»"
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
        NavCard(Icons.Filled.Info, "درباره", "نسخه 5.2.0", onOpenAbout)

        
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun CategoryCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    GlassCard(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onToggle() }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "ببند" else "باز کن",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(if (expanded) 180f else 0f)
                )
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(top = 10.dp)) { content() }
            }
        }
    }
}

@Composable
private fun NavCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 4.dp)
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
            "نسخه 5.2.0",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        val context = LocalContext.current
        GlassCard(
            Modifier
                .fillMaxWidth()
                .clickable {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/PVALKA"))
                        )
                    }
                }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "تلگرام:",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(6.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        "PVALKA",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Text(
                "بزن روش تا باز بشه",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Text(
                "چند راه برای وصل‌شدن داری:\n" +
                    "• کانفیگ: سرورهای خودت\n" +
                    "• Tor: رایگان، کندتر\n" +
                    "• وارپ: رایگان و سریع، MASQUE یا WireGuard\n" +
                    "• DPI: سریع‌ترین، ولی آی‌پی عوض نمی‌شه\n" +
                    "«متصل» رو فقط وقتی می‌گه که واقعاً وصل شده باشه.\n\n" +
                    "ساخته‌شده با: Xray-core (MPL 2.0) · Arti (MIT/Apache) · lyrebird + Snowflake (BSD) · " +
                    "hev-socks5-tunnel (MIT) · ByeDPI (MIT) · usque (MIT) · Vazirmatn (OFL) · Jetpack Compose (Apache 2.0)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CdnEditSheet(
    initialIps: String,
    initialDomains: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onClear: () -> Unit
) {
    var ipDraft by remember { mutableStateOf(initialIps) }
    var domainDraft by remember { mutableStateOf(initialDomains) }
    var message by remember { mutableStateOf<String?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            Text(
                "آی‌پی و دامنه CDN",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = ipDraft,
                    onValueChange = { ipDraft = it },
                    label = { Text("آی‌پی‌ها (هر خط یکی)") },
                    placeholder = { Text("162.159.192.1\n188.114.96.0/24") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = domainDraft,
                    onValueChange = { domainDraft = it },
                    label = { Text("دامنه‌ها (هر خط یکی)") },
                    placeholder = { Text("cdn.example.com") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                )
                message?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            Row(Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val ips = CdnLists.parseIps(ipDraft)
                        val domains = CdnLists.parseDomains(domainDraft)
                        message = when {
                            ips.errorFa != null -> ips.errorFa
                            domains.errorFa != null -> domains.errorFa
                            else -> {
                                onSave(ipDraft, domainDraft)
                                null
                            }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("ذخیره", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(10.dp))
                Button(onClick = onClear, modifier = Modifier.weight(1f)) {
                    Text("پاک‌کردن", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
