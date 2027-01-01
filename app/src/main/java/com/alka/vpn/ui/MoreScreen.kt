package com.alka.vpn.ui

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alka.vpn.engine.EngineState
import com.alka.vpn.settings.EffectiveEngine

@Composable
fun MoreScreen(
    vm: MainViewModel,
    onOpenSplit: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenDns: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val state by vm.engineState.collectAsState()
    val effective by vm.effectiveEngine.collectAsState()
    val speedMbps by vm.speedMbps.collectAsState()
    val speedTesting by vm.speedTesting.collectAsState()
    val connected = state as? EngineState.Connected
    val server = connected?.server
    val locationText = when {
        server?.countryCode != null -> {
            val place = listOfNotNull(server.country, server.city)
                .filter { it.isNotBlank() }.joinToString("، ")
            "${server.flagEmoji} $place".trim() + (server.ip?.let { " · IP: $it" } ?: "")
        }
        effective == EffectiveEngine.DPI && connected != null ->
            "آی‌پی خودت — DPI عوضش نمی‌کنه"
        connected != null -> "داره پیدا می‌کنه…"
        else -> "اول وصل شو، بعد معلوم می‌شه"
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Text(
            "بیشتر",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onBackground
        )

        SectionTitle("ابزارها")
        MoreCard(
            Icons.Filled.Speed,
            "تست سرعت",
            when {
                speedTesting -> "داره می‌سنجه…"
                connected == null -> "اول وصل شو"
                speedMbps != null -> "%.1f Mbps · دوباره بزن".format(speedMbps)
                else -> "سرعت دانلود رو می‌سنجه"
            },
            onClick = { vm.runSpeedTest() },
            busy = speedTesting
        )
        MoreCard(
            Icons.Filled.Public,
            "لوکیشن",
            locationText,
            onClick = {},
            showArrow = false
        )
        MoreCard(
            Icons.Filled.BugReport,
            "عیب‌یابی",
            "ببین شبکه‌ات چشه",
            onOpenDiagnostics
        )
        MoreCard(
            Icons.Filled.ReceiptLong,
            "گزارش‌ها",
            "لاگ برنامه",
            onOpenLogs
        )

        SectionTitle("ترافیک")
        MoreCard(
            Icons.Filled.Splitscreen,
            "کدوم برنامه‌ها از VPN رد بشن",
            "خودت انتخاب کن",
            onOpenSplit
        )
        MoreCard(
            Icons.Filled.Dns,
            "DNS",
            "DNS رو عوض کن",
            onOpenDns
        )

        SectionTitle("برنامه")
        MoreCard(
            Icons.Filled.Lock,
            "پیشرفته",
            "تونل، مجوز و Kill Switch",
            onOpenPrivacy
        )
        MoreCard(
            Icons.Filled.Info,
            "درباره",
            "نسخه و این چیزا",
            onOpenAbout
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun MoreCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    busy: Boolean = false,
    showArrow: Boolean = true
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable { onClick() }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Icon(
            icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else if (showArrow) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "باز کردن",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
