package com.alka.vpn.ui

import android.content.Intent
import android.net.VpnService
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alka.vpn.data.LogStore
import com.alka.vpn.dns.DnsValidation
import com.alka.vpn.monitor.NetworkMonitor
import com.alka.vpn.settings.SplitMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت", tint = MaterialTheme.colorScheme.onSurface)
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun SettingSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        )
    }
}

/** Multiline LTR domain list editor (one domain per line). */
@Composable
private fun RoutingDomainsField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    Column {
        Text(
            label,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth().height(104.dp),
                placeholder = { Text("example.com\nexample.org") },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    cursorColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    }
}

@Composable
private fun NavRow(title: String, subtitle: String, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().padding(bottom = 10.dp).clickable { onClick() }) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun AdvancedScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenSplit: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenLogs: () -> Unit,
    onRequestVpnPermission: () -> Unit
) {
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    val ip = remember { NetworkMonitor.ipStatus() }
    val scope = rememberCoroutineScope()
    var tlsHost by remember { mutableStateOf("example.com") }
    var tlsResult by remember { mutableStateOf<String?>(null) }
    var tlsRunning by remember { mutableStateOf(false) }
    var mtuText by remember(settings.mtu) { mutableStateOf(settings.mtu.toString()) }
    var timeoutText by remember(settings.connectTimeoutSec) { mutableStateOf(settings.connectTimeoutSec.toString()) }
    var socksPortText by remember { mutableStateOf(settings.socksPort.toString()) }
    var httpPortText by remember { mutableStateOf(settings.httpPort.toString()) }
    var directDomainsText by remember { mutableStateOf(settings.routingDirectDomains) }
    var proxyDomainsText by remember { mutableStateOf(settings.routingProxyDomains) }
    var blockDomainsText by remember { mutableStateOf(settings.routingBlockDomains) }
    val vpnPermissionGranted = remember { VpnService.prepare(context) == null }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
    ) {
        ScreenHeader("تنظیمات پیشرفته", onBack)
        Spacer(Modifier.height(12.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("شبکه", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text("نوع اتصال: ${NetworkMonitor.transportName(context)}", color = MaterialTheme.colorScheme.onSurface)
                Text("IPv4: ${ip.ipv4 ?: "تخصیص نیافته"}", color = MaterialTheme.colorScheme.onSurface)
                Text("IPv6: ${ip.ipv6 ?: "تخصیص نیافته"}", color = MaterialTheme.colorScheme.onSurface)
                Text("رابط شبکه: ${ip.interfaceName ?: "—"}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }

        SectionTitle("تونل")
        val mtuValue = mtuText.toIntOrNull()
        val mtuValid = mtuValue != null && DnsValidation.isValidMtu(mtuValue)
        AlkaTextField(
            value = mtuText,
            onValueChange = { v ->
                mtuText = v.filter { it.isDigit() }.take(4)
                mtuText.toIntOrNull()?.let { parsed ->
                    if (DnsValidation.isValidMtu(parsed)) vm.settingsRepo.update { it.copy(mtu = parsed) }
                }
            },
            label = "MTU (۱۲۸۰ تا ۱۵۰۰)",
            isError = !mtuValid,
            supportingText = if (!mtuValid) "مقدار MTU باید بین ۱۲۸۰ تا ۱۵۰۰ باشد" else "روی رابط TUN اعمال می‌شود"
        )
        Spacer(Modifier.height(10.dp))
        val timeoutValue = timeoutText.toIntOrNull()
        val timeoutValid = timeoutValue != null && timeoutValue in 5..180
        AlkaTextField(
            value = timeoutText,
            onValueChange = { v ->
                timeoutText = v.filter { it.isDigit() }.take(3)
                timeoutText.toIntOrNull()?.let { parsed ->
                    if (parsed in 5..180) vm.settingsRepo.update { it.copy(connectTimeoutSec = parsed) }
                }
            },
            label = "مهلت اتصال (ثانیه)",
            isError = !timeoutValid,
            supportingText = if (!timeoutValid) "بین ۵ تا ۱۸۰ ثانیه" else null
        )
        SettingSwitchRow(
            "اتصال مجدد خودکار", "اتصال دوباره به‌صورت خودکار پس از قطع‌شدن شبکه",
            settings.autoReconnect
        ) { v -> vm.settingsRepo.update { it.copy(autoReconnect = v) } }

        SectionTitle("هسته Xray و مسیریابی")
        Text(
            "این تنظیمات از اتصال بعدی روی کانفیگ V2Ray اعمال می‌شن.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        SettingSwitchRow(
            "Mux (چندگانه‌سازی اتصال)",
            "چند اتصال رو روی یک کانال Xray رد می‌کنه؛ روی بعضی سرورها پایداری " +
                "بهتر می‌شه و روی بعضی‌ها بدتر. اگه مطمئن نیستی خاموش بذارش.",
            settings.muxEnabled
        ) { v -> vm.updateSettings { it.copy(muxEnabled = v) } }
        SettingSwitchRow(
            "Sniffing (تشخیص دامنه مقصد)",
            "دامنه واقعی مقصد رو از ترافیک تشخیص می‌ده تا قانون‌های مسیریابی " +
                "دامنه‌ای دقیق کار کنن؛ خاموش‌کردنش ممکنه اون قانون‌ها رو بی‌اثر کنه.",
            settings.sniffingEnabled
        ) { v -> vm.updateSettings { it.copy(sniffingEnabled = v) } }
        SettingSwitchRow(
            "دور زدن شبکه محلی (Bypass LAN)",
            "ترافیک شبکه محلی (مثل 192.168.x.x) مستقیم و بیرون تونل می‌ره تا به " +
                "روتر، پرینتر و دستگاه‌های خونه دسترسی داشته باشی.",
            settings.bypassLan
        ) { v -> vm.updateSettings { it.copy(bypassLan = v) } }
        SettingSwitchRow(
            "IPv6 داخل تونل",
            "IPv6 رو هم از تونل رد می‌کنه؛ اگه شبکه یا سرور پشتیبانی نکنه، " +
                "ممکنه بعضی سایت‌ها باز نشن.",
            settings.ipv6Enabled
        ) { v -> vm.updateSettings { it.copy(ipv6Enabled = v) } }
        SettingSwitchRow(
            "نادیده‌گرفتن خطای گواهی TLS (Allow Insecure)",
            "برای همه کانفیگ‌ها خطای گواهی رو نادیده می‌گیره؛ ناامنه و فقط برای " +
                "سرور خودت با گواهی self-signed مناسبه.",
            settings.allowInsecureOverride
        ) { v -> vm.updateSettings { it.copy(allowInsecureOverride = v) } }
        SettingSwitchRow(
            "به‌روزرسانی خودکار اشتراک‌ها",
            "هر بار برنامه باز می‌شه، اشتراک‌ها یک‌بار در پس‌زمینه تازه می‌شن.",
            settings.autoUpdateSubs
        ) { v -> vm.updateSettings { it.copy(autoUpdateSubs = v) } }

        SectionTitle("پورت‌های پروکسی محلی")
        Text(
            "برنامه‌های دیگه می‌تونن به پروکسی محلی روی 127.0.0.1 با این پورت‌ها " +
                "وصل بشن. تغییر پورت از اتصال بعدی اعمال می‌شه.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(10.dp))
        val socksPortValue = socksPortText.toIntOrNull()
        val socksPortValid = socksPortValue != null && socksPortValue in 1024..65535 &&
            socksPortValue != settings.httpPort
        AlkaTextField(
            value = socksPortText,
            onValueChange = { v ->
                socksPortText = v.filter { it.isDigit() }.take(5)
                socksPortText.toIntOrNull()?.let { parsed ->
                    if (parsed in 1024..65535 && parsed != settings.httpPort) {
                        vm.updateSettings { it.copy(socksPort = parsed) }
                    }
                }
            },
            label = "پورت SOCKS (۱۰۲۴ تا ۶۵۵۳۵)",
            isError = !socksPortValid,
            supportingText = when {
                socksPortValue == null || socksPortValue !in 1024..65535 ->
                    "پورت باید عددی بین ۱۰۲۴ تا ۶۵۵۳۵ باشد"
                socksPortValue == settings.httpPort ->
                    "پورت SOCKS و HTTP نمی‌تونن یکی باشن"
                else -> "پیش‌فرض: 10808"
            }
        )
        Spacer(Modifier.height(10.dp))
        val httpPortValue = httpPortText.toIntOrNull()
        val httpPortValid = httpPortValue != null && httpPortValue in 1024..65535 &&
            httpPortValue != settings.socksPort
        AlkaTextField(
            value = httpPortText,
            onValueChange = { v ->
                httpPortText = v.filter { it.isDigit() }.take(5)
                httpPortText.toIntOrNull()?.let { parsed ->
                    if (parsed in 1024..65535 && parsed != settings.socksPort) {
                        vm.updateSettings { it.copy(httpPort = parsed) }
                    }
                }
            },
            label = "پورت HTTP (۱۰۲۴ تا ۶۵۵۳۵)",
            isError = !httpPortValid,
            supportingText = when {
                httpPortValue == null || httpPortValue !in 1024..65535 ->
                    "پورت باید عددی بین ۱۰۲۴ تا ۶۵۵۳۵ باشد"
                httpPortValue == settings.socksPort ->
                    "پورت HTTP و SOCKS نمی‌تونن یکی باشن"
                else -> "پیش‌فرض: 10809"
            }
        )

        SectionTitle("قانون‌های مسیریابی سفارشی")
        Text(
            "هر خط یک دامنه (مثل example.com)؛ زیردامنه‌هاش هم شامل می‌شن. " +
                "از اتصال بعدی اعمال می‌شن.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(10.dp))
        RoutingDomainsField(
            label = "دامنه‌های مستقیم (بدون تونل)",
            value = directDomainsText,
            onValueChange = { directDomainsText = it }
        )
        Spacer(Modifier.height(10.dp))
        RoutingDomainsField(
            label = "دامنه‌های پروکسی (حتماً از تونل)",
            value = proxyDomainsText,
            onValueChange = { proxyDomainsText = it }
        )
        Spacer(Modifier.height(10.dp))
        RoutingDomainsField(
            label = "دامنه‌های مسدود (قطع کامل)",
            value = blockDomainsText,
            onValueChange = { blockDomainsText = it }
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                fun normalize(text: String): String? {
                    val lines = text.lines().map { it.trim().lowercase() }
                        .filter { it.isNotEmpty() }
                    if (lines.any { line -> line.any { it.isWhitespace() } }) return null
                    return lines.distinct().joinToString("\n")
                }
                val direct = normalize(directDomainsText)
                val proxy = normalize(proxyDomainsText)
                val block = normalize(blockDomainsText)
                if (direct == null || proxy == null || block == null) {
                    vm.showNotice("هر خط فقط یک دامنه بدون فاصله باشه؛ مثل example.com")
                } else {
                    directDomainsText = direct
                    proxyDomainsText = proxy
                    blockDomainsText = block
                    vm.updateSettings {
                        it.copy(
                            routingDirectDomains = direct,
                            routingProxyDomains = proxy,
                            routingBlockDomains = block
                        )
                    }
                    vm.showNotice("قانون‌های مسیریابی ذخیره شد ✅ از اتصال بعدی اعمال می‌شن.")
                }
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) { Text("ذخیره قانون‌های مسیریابی", fontWeight = FontWeight.Bold) }

        SectionTitle("ابزارها")
        NavRow("تقسیم ترافیک", "انتخاب برنامه‌هایی که از تونل استفاده می‌کنند", onOpenSplit)
        NavRow("عیب‌یابی شبکه", "اتصال، IP عمومی و زمان پاسخ DNS", onOpenDiagnostics)
        NavRow("گزارش‌های اتصال", "گزارش رویدادهای داخل برنامه (بدون دادهٔ حساس)", onOpenLogs)

        SectionTitle("مجوز VPN")
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text(
                    if (vpnPermissionGranted) "مجوز VPN داده شده است" else "مجوز VPN هنوز داده نشده است",
                    fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "اندروید پیش از ساخت رابط VPN توسط هر برنامه، یک‌بار از شما اجازه می‌گیرد.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
                )
                if (!vpnPermissionGranted) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onRequestVpnPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                        shape = RoundedCornerShape(50)
                    ) { Text("دادن مجوز VPN", fontWeight = FontWeight.Bold) }
                }
            }
        }

        SectionTitle("عیب‌یابی TLS")
        Text(
            "یک دست‌دهی واقعی TLS با اعتبارسنجی کامل گواهی انجام می‌دهد. " +
                "آلکا هرگز اعتبارسنجی را دور نمی‌زند و خود را جای دامنه‌ای جا نمی‌زند.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(10.dp))
        AlkaTextField(
            value = tlsHost,
            onValueChange = { tlsHost = it.trim() },
            label = "نام میزبان",
            isError = tlsHost.isNotEmpty() && !DnsValidation.isValidHostname(tlsHost)
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                if (tlsRunning || !DnsValidation.isValidHostname(tlsHost)) return@Button
                tlsRunning = true; tlsResult = null
                scope.launch {
                    val result = NetworkMonitor.tlsHandshake(tlsHost)
                    tlsResult = result.detail
                    LogStore.log("tls", "Handshake to $tlsHost ${if (result.ok) "ok" else "failed"}")
                    tlsRunning = false
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            if (tlsRunning) {
                CircularProgressIndicator(color = Color(0xFF04240F), strokeWidth = 3.dp, modifier = Modifier.padding(end = 10.dp))
                Text("در حال دست‌دهی…", fontWeight = FontWeight.Bold)
            } else Text("اجرای آزمایش دست‌دهی TLS", fontWeight = FontWeight.Bold)
        }
        tlsResult?.let {
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Text(it, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

data class InstalledApp(val label: String, val packageName: String, val icon: android.graphics.Bitmap?)

@Composable
fun SplitTunnelingScreen(vm: MainViewModel, onBack: () -> Unit) {
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, 0)
                .map { info ->
                    val pkg = info.activityInfo.packageName
                    val label = info.loadLabel(pm).toString()
                    val bitmap = runCatching {
                        val drawable = info.loadIcon(pm)
                        val bmp = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
                        val canvas = android.graphics.Canvas(bmp)
                        drawable.setBounds(0, 0, canvas.width, canvas.height)
                        drawable.draw(canvas)
                        bmp
                    }.getOrNull()
                    InstalledApp(label, pkg, bitmap)
                }
                .distinctBy { it.packageName }
                .filter { it.packageName != context.packageName }
                .sortedBy { it.label.lowercase() }
        }
        loading = false
    }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        ScreenHeader("تقسیم ترافیک", onBack)
        Spacer(Modifier.height(8.dp))
        Text(
            "هنگام برقراری تونل، روی رابط TUN اعمال می‌شود.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(SplitMode.OFF to "خاموش", SplitMode.INCLUDE to "فقط انتخاب‌شده‌ها", SplitMode.EXCLUDE to "به‌جز انتخاب‌شده‌ها")
                .forEach { (mode, label) ->
                    val selected = settings.splitMode == mode
                    androidx.compose.material3.FilterChip(
                        selected = selected,
                        onClick = { vm.settingsRepo.update { it.copy(splitMode = mode) } },
                        label = { Text(label) }
                    )
                }
        }
        Spacer(Modifier.height(12.dp))
        AlkaTextField(value = query, onValueChange = { query = it }, label = "جست‌وجوی برنامه‌ها")
        Spacer(Modifier.height(12.dp))
        if (loading) {
            Row(Modifier.fillMaxWidth(), Arrangement.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else {
            val filtered = apps.filter {
                query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true)
            }
            Text(
                "${settings.splitPackages.size} برنامه انتخاب شده · ${filtered.size} برنامه",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val checked = app.packageName in settings.splitPackages
                    GlassCard(Modifier.fillMaxWidth().animateItem()) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                if (app.icon != null) {
                                    Image(app.icon.asImageBitmap(), null, Modifier.size(40.dp))
                                    Spacer(Modifier.size(12.dp))
                                }
                                Column {
                                    Text(app.label, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                    Text(app.packageName, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            Switch(
                                checked = checked,
                                onCheckedChange = { on ->
                                    vm.settingsRepo.update {
                                        it.copy(
                                            splitPackages = if (on) it.splitPackages + app.packageName
                                            else it.splitPackages - app.packageName
                                        )
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DiagnosticsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
    ) {
        ScreenHeader("عیب‌یابی شبکه", onBack)
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                if (running) return@Button
                running = true
                scope.launch {
                    val out = mutableListOf<Pair<String, String>>()
                    out += "اتصال به اینترنت" to if (NetworkMonitor.isOnline(context)) "برقرار" else "قطع"
                    out += "نوع اتصال" to NetworkMonitor.transportName(context)
                    val ip = NetworkMonitor.ipStatus()
                    out += "IPv4" to (ip.ipv4 ?: "تخصیص نیافته")
                    out += "IPv6" to (ip.ipv6 ?: "تخصیص نیافته")
                    out += "رابط شبکه" to (ip.interfaceName ?: "—")
                    results = out.toList()
                    out += "IP عمومی" to NetworkMonitor.publicIp()
                    results = out.toList()
                    val dns = NetworkMonitor.resolveHost("example.com")
                    out += "DNS ‏(example.com)" to if (dns.ok) "${dns.detail} · ${dns.latencyMs} میلی‌ثانیه" else dns.detail
                    results = out.toList()
                    LogStore.log("diagnostics", "Diagnostics run completed")
                    running = false
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Filled.NetworkCheck, null, modifier = Modifier.padding(end = 8.dp))
            Text(if (running) "در حال اجرا…" else "اجرای همهٔ بررسی‌ها", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
        if (results.isEmpty() && !running) {
            Text("هنوز نتیجه‌ای نیست. بررسی‌ها را اجرا کنید تا دادهٔ واقعی شبکه را ببینید.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        results.forEach { (name, value) ->
            GlassCard(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Column {
                    Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium) // no uppercase: Persian
                    Spacer(Modifier.height(4.dp))
                    Text(value, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
fun LogsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val logs by vm.logs.collectAsState()
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        ScreenHeader("گزارش‌ها", onBack)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, LogStore.asText())
                    }
                    context.startActivity(Intent.createChooser(send, "اشتراک‌گذاری گزارش‌ها"))
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                shape = RoundedCornerShape(50)
            ) {
                Icon(Icons.AutoMirrored.Filled.List, null, modifier = Modifier.padding(end = 6.dp))
                Text("اشتراک‌گذاری", fontWeight = FontWeight.Bold)
            }
            androidx.compose.material3.OutlinedButton(
                onClick = { LogStore.clear() },
                shape = RoundedCornerShape(50)
            ) { Text("پاک‌کردن", color = MaterialTheme.colorScheme.primary) }
        }
        Spacer(Modifier.height(12.dp))
        if (logs.isEmpty()) {
            Text("هنوز گزارشی ثبت نشده است.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(logs.reversed()) { line ->
                    GlassCard(Modifier.fillMaxWidth().animateItem()) {
                        Text(line, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
