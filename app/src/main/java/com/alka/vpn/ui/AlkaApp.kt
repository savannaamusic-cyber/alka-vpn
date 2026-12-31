package com.alka.vpn.ui

import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alka.vpn.data.LogStore
import com.alka.vpn.engine.EngineState

enum class Destination { HOME, CONFIGS, SERVERS, DNS, SETTINGS, ADVANCED, SPLIT, DIAGNOSTICS, LOGS, ABOUT }

@Composable
fun AlkaApp(vm: MainViewModel) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlkaAppContent(vm)
    }
}

@Composable
private fun AlkaAppContent(vm: MainViewModel) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val settings by vm.settings.collectAsState()
    val error by vm.errorMessage.collectAsState()
    val notice by vm.notice.collectAsState()
    var destination by remember { mutableStateOf(Destination.HOME) }

    fun buzz() {
        if (settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (VpnService.prepare(context) == null) {
            LogStore.log("app", "VPN permission granted")
            vm.onConnectTap()
        } else {
            LogStore.log("app", "VPN permission denied")
        }
    }

    fun requestConnect() {
        buzz()
        val state = vm.engineState.value
        if (state is EngineState.Connected) {
            vm.onConnectTap()
            return
        }
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            vm.onConnectTap()
        }
    }

    fun requestPermissionOnly() {
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) vpnPermissionLauncher.launch(prepareIntent)
    }

    val bottomDestinations = listOf(
        Destination.HOME to ("خانه" to Icons.Filled.Home),
        Destination.CONFIGS to ("کانفیگ‌ها" to Icons.Filled.Public),
        Destination.DNS to ("DNS" to Icons.Filled.Dns),
        Destination.SETTINGS to ("تنظیمات" to Icons.Filled.Settings)
    )
    val selectedTab = when (destination) {
        Destination.ADVANCED, Destination.SPLIT, Destination.DIAGNOSTICS,
        Destination.LOGS, Destination.ABOUT, Destination.SERVERS -> Destination.SETTINGS
        else -> destination
    }

    Scaffold(
        containerColor = AlkaColors.Background,
        bottomBar = {
            NavigationBar(containerColor = AlkaColors.Surface) {
                bottomDestinations.forEach { (dest, labelIcon) ->
                    val (label, icon) = labelIcon
                    NavigationBarItem(
                        selected = selectedTab == dest,
                        onClick = { buzz(); destination = dest },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF04240F),
                            selectedTextColor = AlkaColors.Primary,
                            indicatorColor = AlkaColors.Primary,
                            unselectedIconColor = AlkaColors.Muted,
                            unselectedTextColor = AlkaColors.Muted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .background(AlkaColors.darkGradient)
                .padding(padding)
        ) {
            AnimatedContent(
                targetState = destination,
                transitionSpec = {
                    (fadeIn(tween(280)) + slideInHorizontally(tween(280)) { it / 8 })
                        .togetherWith(fadeOut(tween(220)) + slideOutHorizontally(tween(220)) { -it / 8 })
                },
                label = "destination"
            ) { dest ->
                when (dest) {
                    Destination.HOME -> HomeScreen(
                        vm = vm,
                        onConnectTap = { requestConnect() },
                        onOpenSettings = { destination = Destination.SETTINGS }
                    )
                    Destination.CONFIGS -> ConfigsScreen(vm)
                    Destination.SERVERS -> ServersScreen(vm)
                    Destination.DNS -> DnsScreen(vm)
                    Destination.SETTINGS -> AppSettingsScreen(
                        vm = vm,
                        onOpenAdvanced = { destination = Destination.ADVANCED },
                        onOpenAbout = { destination = Destination.ABOUT }
                    )
                    Destination.ADVANCED -> AdvancedScreen(
                        vm = vm,
                        onBack = { destination = Destination.SETTINGS },
                        onOpenSplit = { destination = Destination.SPLIT },
                        onOpenDiagnostics = { destination = Destination.DIAGNOSTICS },
                        onOpenLogs = { destination = Destination.LOGS },
                        onRequestVpnPermission = { requestPermissionOnly() }
                    )
                    Destination.SPLIT -> SplitTunnelingScreen(vm) { destination = Destination.ADVANCED }
                    Destination.DIAGNOSTICS -> DiagnosticsScreen(vm) { destination = Destination.ADVANCED }
                    Destination.LOGS -> LogsScreen(vm) { destination = Destination.ADVANCED }
                    Destination.ABOUT -> AboutScreen(vm) { destination = Destination.SETTINGS }
                }
            }
        }
    }

    error?.let { message ->
        AlertDialog(
            onDismissRequest = { vm.dismissError() },
            containerColor = AlkaColors.Surface,
            shape = RoundedCornerShape(28.dp),
            title = {
                Text("اتصال ممکن نشد", color = AlkaColors.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Column {
                    Text(message, color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "ALKA هیچ‌وقت بدون تونل واقعی «متصل» نشون نمی‌ده. " +
                            "بقیه بخش‌ها — ابزار DNS، عیب‌یابی و تقسیم ترافیک — همین حالا کار می‌کنن.",
                        color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { vm.dismissError() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AlkaColors.Primary, contentColor = Color(0xFF04240F)
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("فهمیدم", fontWeight = FontWeight.Bold) }
            }
        )
    }

    notice?.let { message ->
        AlertDialog(
            onDismissRequest = { vm.dismissNotice() },
            containerColor = AlkaColors.Surface,
            shape = RoundedCornerShape(28.dp),
            title = {
                Text("ALKA VPN", color = AlkaColors.TextPrimary, fontWeight = FontWeight.Bold)
            },
            text = {
                Text(message, color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium)
            },
            confirmButton = {
                Button(
                    onClick = { vm.dismissNotice() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AlkaColors.Primary, contentColor = Color(0xFF04240F)
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("باشه", fontWeight = FontWeight.Bold) }
            }
        )
    }
}
