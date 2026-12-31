package com.alka.vpn.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alka.vpn.data.LogStore
import com.alka.vpn.dns.DnsProviders
import com.alka.vpn.dns.DnsValidation
import com.alka.vpn.dns.testDoh
import com.alka.vpn.engine.EngineState
import com.alka.vpn.settings.DnsMode
import com.alka.vpn.settings.EngineType
import kotlinx.coroutines.launch

@Composable
fun AlkaTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    supportingText: String? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        supportingText = supportingText?.let { { Text(it) } },
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AlkaColors.Primary,
            unfocusedBorderColor = AlkaColors.Border,
            focusedLabelColor = AlkaColors.Primary,
            focusedTextColor = AlkaColors.TextPrimary,
            unfocusedTextColor = AlkaColors.TextPrimary,
            cursorColor = AlkaColors.Primary
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) AlkaColors.Primary else AlkaColors.SurfaceElevated)
            .border(1.dp, AlkaColors.Border, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Text(
            label,
            color = if (selected) Color(0xFF04240F) else AlkaColors.TextPrimary,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
fun DnsScreen(vm: MainViewModel) {
    val settings by vm.settings.collectAsState()
    val scope = rememberCoroutineScope()
    var testRunning by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text("DNS Manager", style = MaterialTheme.typography.headlineMedium, color = AlkaColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(
            "These settings are applied inside the VPN tunnel when connected. " +
                "They do not change your device-wide DNS while disconnected.",
            color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(16.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("ACTIVE CONFIGURATION", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Text(settings.dnsSummary(), fontWeight = FontWeight.ExtraBold, color = AlkaColors.Primary)
                Text(
                    "Tunnel DNS: ${settings.tunnelDnsServers().joinToString(", ")}",
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        SectionTitle("Mode")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ModeChip("Auto", settings.dnsMode == DnsMode.AUTO) { vm.settingsRepo.update { it.copy(dnsMode = DnsMode.AUTO) } }
            ModeChip("Custom", settings.dnsMode == DnsMode.CUSTOM) { vm.settingsRepo.update { it.copy(dnsMode = DnsMode.CUSTOM) } }
            ModeChip("DoH", settings.dnsMode == DnsMode.DOH) { vm.settingsRepo.update { it.copy(dnsMode = DnsMode.DOH) } }
            ModeChip("DoT", settings.dnsMode == DnsMode.DOT) { vm.settingsRepo.update { it.copy(dnsMode = DnsMode.DOT) } }
        }

        SectionTitle("Provider")
        DnsProviders.all.forEach { provider ->
            val selected = settings.dnsProvider == provider.name
            GlassCard(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clickable {
                        vm.settingsRepo.update {
                            it.copy(
                                dnsProvider = provider.name,
                                customDnsPrimary = provider.primary,
                                customDnsSecondary = provider.secondary,
                                dohUrl = provider.dohUrl,
                                dotHost = provider.dotHost
                            )
                        }
                    }
            ) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Column {
                        Text(provider.name, fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
                        Text("${provider.primary} · ${provider.secondary}", color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (selected) Text("ACTIVE", color = AlkaColors.Primary, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        when (settings.dnsMode) {
            DnsMode.CUSTOM -> {
                SectionTitle("Custom servers")
                val primaryValid = DnsValidation.isValidIp(settings.customDnsPrimary)
                val secondaryValid = settings.customDnsSecondary.isBlank() || DnsValidation.isValidIp(settings.customDnsSecondary)
                AlkaTextField(
                    value = settings.customDnsPrimary,
                    onValueChange = { v -> vm.settingsRepo.update { it.copy(customDnsPrimary = v.trim()) } },
                    label = "Primary DNS",
                    isError = !primaryValid,
                    supportingText = if (!primaryValid) "Enter a valid IPv4 or IPv6 address" else null
                )
                Spacer(Modifier.height(10.dp))
                AlkaTextField(
                    value = settings.customDnsSecondary,
                    onValueChange = { v -> vm.settingsRepo.update { it.copy(customDnsSecondary = v.trim()) } },
                    label = "Secondary DNS",
                    isError = !secondaryValid,
                    supportingText = if (!secondaryValid) "Enter a valid IPv4 or IPv6 address" else null
                )
            }
            DnsMode.DOH -> {
                SectionTitle("DNS-over-HTTPS")
                val valid = DnsValidation.isValidDohUrl(settings.dohUrl)
                AlkaTextField(
                    value = settings.dohUrl,
                    onValueChange = { v -> vm.settingsRepo.update { it.copy(dohUrl = v.trim()) } },
                    label = "DoH endpoint URL",
                    isError = !valid,
                    supportingText = if (!valid) "Must be a valid https:// URL" else "Encrypted DNS over HTTPS (JSON API)"
                )
            }
            DnsMode.DOT -> {
                SectionTitle("DNS-over-TLS")
                val valid = DnsValidation.isValidHostname(settings.dotHost)
                AlkaTextField(
                    value = settings.dotHost,
                    onValueChange = { v -> vm.settingsRepo.update { it.copy(dotHost = v.trim()) } },
                    label = "DoT hostname",
                    isError = !valid,
                    supportingText = if (!valid) "Enter a valid hostname" else "Encrypted DNS over TLS (port 853)"
                )
            }
            DnsMode.AUTO -> Unit
        }

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {
                if (testRunning) return@Button
                testRunning = true
                testResult = null
                scope.launch {
                    val url = if (DnsValidation.isValidDohUrl(settings.dohUrl)) settings.dohUrl
                    else "https://cloudflare-dns.com/dns-query"
                    val result = testDoh(url)
                    testResult = if (result.ok) "✓ ${result.detail} · ${result.latencyMs} ms"
                    else "✗ ${result.detail} · ${result.latencyMs} ms"
                    LogStore.log("dns", "DoH test ${if (result.ok) "ok" else "failed"} (${result.latencyMs} ms)")
                    testRunning = false
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = AlkaColors.Primary, contentColor = Color(0xFF04240F)),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            if (testRunning) {
                CircularProgressIndicator(color = Color(0xFF04240F), strokeWidth = 3.dp, modifier = Modifier.padding(end = 10.dp))
                Text("Testing…", fontWeight = FontWeight.Bold)
            } else {
                Text("Test DNS (real DoH query)", fontWeight = FontWeight.Bold)
            }
        }
        testResult?.let {
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Text(it, color = AlkaColors.TextPrimary, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = { vm.settingsRepo.resetDns() },
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) { Text("Restore default DNS", color = AlkaColors.Primary) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun ServersScreen(vm: MainViewModel) {
    val settings by vm.settings.collectAsState()
    val state by vm.engineState.collectAsState()
    val server = (state as? EngineState.Connected)?.server
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        Text("Servers", style = MaterialTheme.typography.headlineMedium, color = AlkaColors.TextPrimary)
        Spacer(Modifier.height(16.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                Text("CURRENT SELECTION", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (settings.engine == EngineType.TOR) "Tor network (automatic)" else "Automatic",
                    fontWeight = FontWeight.ExtraBold, color = AlkaColors.Primary
                )
                Text(
                    if (settings.engine == EngineType.TOR) {
                        "Tor picks the circuit and exit relay for you. There is no server list to choose from."
                    } else {
                        "The engine picks the best available egress."
                    },
                    color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column {
                if (server != null) {
                    Text("CONNECTED EXIT", color = AlkaColors.Muted, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${server.country} · ${server.name}",
                        fontWeight = FontWeight.ExtraBold, color = AlkaColors.Primary
                    )
                    Text(
                        "Verified live via check.torproject.org" +
                            (server.latencyMs?.let { " · check took ${it} ms" } ?: "") + ".",
                        color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Text("No servers to list yet", fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (settings.engine == EngineType.TOR) {
                            "Connect with the Tor engine and the real exit IP will appear here, " +
                                "verified through check.torproject.org. ALKA never fabricates " +
                                "locations, latency or availability."
                        } else if (vm.engine.isConfigured()) {
                            "Server locations are provided by the Psiphon engine at connection time. " +
                                "Connect to see the actual egress country here — ALKA never fabricates locations or latency."
                        } else {
                            "Servers come from the Psiphon engine once it is configured with credentials " +
                                "issued by Psiphon Inc. Until then there is nothing real to list, and ALKA " +
                                "never fabricates locations, latency or availability."
                        },
                        color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}
