package com.croco.vpn.ui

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
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.croco.vpn.data.LogStore
import com.croco.vpn.dns.DnsValidation
import com.croco.vpn.monitor.NetworkMonitor
import com.croco.vpn.settings.SplitMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = CrocoColors.TextPrimary)
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = CrocoColors.TextPrimary)
    }
}

@Composable
fun SettingSwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, color = CrocoColors.TextPrimary)
            Text(subtitle, color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF04240F),
                checkedTrackColor = CrocoColors.Primary,
                uncheckedTrackColor = CrocoColors.SurfaceElevated
            )
        )
    }
}

@Composable
private fun NavRow(title: String, subtitle: String, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().padding(bottom = 10.dp).clickable { onClick() }) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, color = CrocoColors.TextPrimary)
                Text(subtitle, color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.Filled.ChevronRight, null, tint = CrocoColors.Muted)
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
    val vpnPermissionGranted = remember { VpnService.prepare(context) == null }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
    ) {
        ScreenHeader("Advanced", onBack)
        Spacer(Modifier.height(12.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("NETWORK", color = CrocoColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text("Transport: ${NetworkMonitor.transportName(context)}", color = CrocoColors.TextPrimary)
                Text("IPv4: ${ip.ipv4 ?: "not assigned"}", color = CrocoColors.TextPrimary)
                Text("IPv6: ${ip.ipv6 ?: "not assigned"}", color = CrocoColors.TextPrimary)
                Text("Interface: ${ip.interfaceName ?: "—"}", color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium)
            }
        }

        SectionTitle("Tunnel")
        val mtuValue = mtuText.toIntOrNull()
        val mtuValid = mtuValue != null && DnsValidation.isValidMtu(mtuValue)
        CrocoTextField(
            value = mtuText,
            onValueChange = { v ->
                mtuText = v.filter { it.isDigit() }.take(4)
                mtuText.toIntOrNull()?.let { parsed ->
                    if (DnsValidation.isValidMtu(parsed)) vm.settingsRepo.update { it.copy(mtu = parsed) }
                }
            },
            label = "MTU (1280–1500)",
            isError = !mtuValid,
            supportingText = if (!mtuValid) "MTU must be between 1280 and 1500" else "Applied to the TUN interface"
        )
        Spacer(Modifier.height(10.dp))
        val timeoutValue = timeoutText.toIntOrNull()
        val timeoutValid = timeoutValue != null && timeoutValue in 5..180
        CrocoTextField(
            value = timeoutText,
            onValueChange = { v ->
                timeoutText = v.filter { it.isDigit() }.take(3)
                timeoutText.toIntOrNull()?.let { parsed ->
                    if (parsed in 5..180) vm.settingsRepo.update { it.copy(connectTimeoutSec = parsed) }
                }
            },
            label = "Connection timeout (seconds)",
            isError = !timeoutValid,
            supportingText = if (!timeoutValid) "Between 5 and 180 seconds" else null
        )
        SettingSwitchRow(
            "Auto-reconnect", "Reconnect automatically after network drops",
            settings.autoReconnect
        ) { v -> vm.settingsRepo.update { it.copy(autoReconnect = v) } }

        SectionTitle("Proxy (engine-dependent)")
        CrocoTextField(
            value = settings.proxyHost,
            onValueChange = { v -> vm.settingsRepo.update { it.copy(proxyHost = v.trim()) } },
            label = "Proxy host",
            supportingText = "Stored only — applied only if the tunnel engine supports it"
        )
        Spacer(Modifier.height(10.dp))
        CrocoTextField(
            value = settings.proxyPort,
            onValueChange = { v -> vm.settingsRepo.update { it.copy(proxyPort = v.filter { it.isDigit() }.take(5)) } },
            label = "Proxy port"
        )

        SectionTitle("Tools")
        NavRow("Split tunneling", "Choose which apps use the tunnel", onOpenSplit)
        NavRow("Network diagnostics", "Connectivity, public IP, DNS timing", onOpenDiagnostics)
        NavRow("Connection logs", "In-app event log (no sensitive data)", onOpenLogs)

        SectionTitle("VPN permission")
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text(
                    if (vpnPermissionGranted) "VPN permission granted" else "VPN permission not granted yet",
                    fontWeight = FontWeight.Bold, color = CrocoColors.TextPrimary
                )
                Text(
                    "Android asks once before any app can create a VPN interface.",
                    color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
                if (!vpnPermissionGranted) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onRequestVpnPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = CrocoColors.Primary, contentColor = Color(0xFF04240F)),
                        shape = RoundedCornerShape(50)
                    ) { Text("Grant VPN permission", fontWeight = FontWeight.Bold) }
                }
            }
        }

        SectionTitle("TLS diagnostics")
        Text(
            "Performs a real TLS handshake with full certificate validation. " +
                "CROCO never bypasses validation or impersonates domains.",
            color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(10.dp))
        CrocoTextField(
            value = tlsHost,
            onValueChange = { tlsHost = it.trim() },
            label = "Hostname",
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
            colors = ButtonDefaults.buttonColors(containerColor = CrocoColors.Primary, contentColor = Color(0xFF04240F)),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            if (tlsRunning) {
                CircularProgressIndicator(color = Color(0xFF04240F), strokeWidth = 3.dp, modifier = Modifier.padding(end = 10.dp))
                Text("Handshaking…", fontWeight = FontWeight.Bold)
            } else Text("Run TLS handshake test", fontWeight = FontWeight.Bold)
        }
        tlsResult?.let {
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Text(it, color = CrocoColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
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
        ScreenHeader("Split Tunneling", onBack)
        Spacer(Modifier.height(8.dp))
        Text(
            "Applied to the TUN interface when the tunnel is established.",
            color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(SplitMode.OFF to "Off", SplitMode.INCLUDE to "Only selected", SplitMode.EXCLUDE to "Exclude selected")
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
        CrocoTextField(value = query, onValueChange = { query = it }, label = "Search apps")
        Spacer(Modifier.height(12.dp))
        if (loading) {
            Row(Modifier.fillMaxWidth(), Arrangement.Center) {
                CircularProgressIndicator(color = CrocoColors.Primary)
            }
        } else {
            val filtered = apps.filter {
                query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true)
            }
            Text(
                "${settings.splitPackages.size} selected · ${filtered.size} apps",
                color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.packageName }) { app ->
                    val checked = app.packageName in settings.splitPackages
                    GlassCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                if (app.icon != null) {
                                    Image(app.icon.asImageBitmap(), null, Modifier.size(40.dp))
                                    Spacer(Modifier.size(12.dp))
                                }
                                Column {
                                    Text(app.label, fontWeight = FontWeight.Bold, color = CrocoColors.TextPrimary)
                                    Text(app.packageName, color = CrocoColors.Muted, style = MaterialTheme.typography.bodyMedium)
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
                                    checkedThumbColor = Color(0xFF04240F),
                                    checkedTrackColor = CrocoColors.Primary,
                                    uncheckedTrackColor = CrocoColors.SurfaceElevated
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
        ScreenHeader("Diagnostics", onBack)
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = {
                if (running) return@Button
                running = true
                scope.launch {
                    val out = mutableListOf<Pair<String, String>>()
                    out += "Connectivity" to if (NetworkMonitor.isOnline(context)) "Online" else "Offline"
                    out += "Transport" to NetworkMonitor.transportName(context)
                    val ip = NetworkMonitor.ipStatus()
                    out += "IPv4" to (ip.ipv4 ?: "not assigned")
                    out += "IPv6" to (ip.ipv6 ?: "not assigned")
                    out += "Interface" to (ip.interfaceName ?: "—")
                    results = out.toList()
                    out += "Public IP" to NetworkMonitor.publicIp()
                    results = out.toList()
                    val dns = NetworkMonitor.resolveHost("example.com")
                    out += "DNS example.com" to if (dns.ok) "${dns.detail} · ${dns.latencyMs} ms" else dns.detail
                    results = out.toList()
                    LogStore.log("diagnostics", "Diagnostics run completed")
                    running = false
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = CrocoColors.Primary, contentColor = Color(0xFF04240F)),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Filled.NetworkCheck, null, modifier = Modifier.padding(end = 8.dp))
            Text(if (running) "Running…" else "Run all checks", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
        if (results.isEmpty() && !running) {
            Text("No results yet. Run the checks to see real network data.", color = CrocoColors.Muted)
        }
        results.forEach { (name, value) ->
            GlassCard(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                Column {
                    Text(name.uppercase(), color = CrocoColors.Muted, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(value, fontWeight = FontWeight.Bold, color = CrocoColors.TextPrimary)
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
        ScreenHeader("Connection Logs", onBack)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, LogStore.asText())
                    }
                    context.startActivity(Intent.createChooser(send, "Share logs"))
                },
                colors = ButtonDefaults.buttonColors(containerColor = CrocoColors.Primary, contentColor = Color(0xFF04240F)),
                shape = RoundedCornerShape(50)
            ) {
                Icon(Icons.AutoMirrored.Filled.List, null, modifier = Modifier.padding(end = 6.dp))
                Text("Share", fontWeight = FontWeight.Bold)
            }
            androidx.compose.material3.OutlinedButton(
                onClick = { LogStore.clear() },
                shape = RoundedCornerShape(50)
            ) { Text("Clear", color = CrocoColors.Primary) }
        }
        Spacer(Modifier.height(12.dp))
        if (logs.isEmpty()) {
            Text("No log entries yet.", color = CrocoColors.Muted)
        } else {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(logs.reversed()) { line ->
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(line, color = CrocoColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
