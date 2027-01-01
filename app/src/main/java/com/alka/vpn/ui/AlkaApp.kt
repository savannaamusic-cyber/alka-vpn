package com.alka.vpn.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding as layoutPadding
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.alka.vpn.data.LogStore
import com.alka.vpn.engine.EngineState

enum class Destination { HOME, CONFIGS, SETTINGS, MORE, DNS, ADVANCED, SPLIT, DIAGNOSTICS, LOGS, ABOUT, OPENVPN }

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
    ) {
        if (VpnService.prepare(context) == null) {
            LogStore.log("app", "VPN permission granted")
            vm.onConnectTap()
        } else {
            LogStore.log("app", "VPN permission denied")
            vm.showNotice("مجوز VPN رو ندادی؛ بدونش وصل نمی‌شه.")
        }
    }

    var notificationAsked by remember { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        LogStore.log("app", "Notification permission granted=$granted")
    }

    fun maybeAskNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 || notificationAsked) return
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationAsked = true
            runCatching { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    var otherVpnDialog by remember { mutableStateOf(false) }

    fun proceedConnect() {
        maybeAskNotificationPermission()
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) vpnPermissionLauncher.launch(prepareIntent)
        else vm.onConnectTap()
    }

    fun requestConnect() {
        buzz()
        if (vm.engineState.value is EngineState.Connected ||
            vm.engineState.value is EngineState.Connecting
        ) {

            vm.onConnectTap()
            return
        }
        if (vm.isOtherVpnActive()) {
            otherVpnDialog = true
            return
        }
        proceedConnect()
    }

    fun requestPermissionOnly() {
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) vpnPermissionLauncher.launch(prepareIntent)
    }

    val selectedTab = when (destination) {
        Destination.HOME -> Destination.HOME
        Destination.CONFIGS -> Destination.CONFIGS
        Destination.SETTINGS -> Destination.SETTINGS
        else -> Destination.MORE
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.systemBars,
        bottomBar = {
            Box(
                Modifier
                    .layoutPadding(horizontal = 16.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    val itemColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primary,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    NavigationBarItem(
                        selected = selectedTab == Destination.HOME,
                        onClick = { buzz(); destination = Destination.HOME },
                        icon = { Icon(Icons.Filled.Home, contentDescription = "خانه") },
                        label = { Text("خانه") },
                        colors = itemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == Destination.CONFIGS,
                        onClick = { buzz(); destination = Destination.CONFIGS },
                        icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "کانفیگ‌ها") },
                        label = { Text("کانفیگ‌ها") },
                        colors = itemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == Destination.SETTINGS,
                        onClick = { buzz(); destination = Destination.SETTINGS },
                        icon = { Icon(Icons.Filled.Settings, contentDescription = "تنظیمات") },
                        label = { Text("تنظیمات") },
                        colors = itemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == Destination.MORE,
                        onClick = { buzz(); destination = Destination.MORE },
                        icon = { Icon(Icons.Filled.MoreHoriz, contentDescription = "بیشتر") },
                        label = { Text("بیشتر") },
                        colors = itemColors
                    )
                }
            }
        }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {

            when (destination) {
                Destination.HOME -> HomeScreen(
                    vm = vm,
                    onConnectTap = { requestConnect() },
                    onOpenConfigs = { destination = Destination.CONFIGS }
                )
                Destination.CONFIGS -> ConfigsScreen(vm, onConnectTap = { requestConnect() })
                Destination.SETTINGS -> AppSettingsScreen(
                    vm = vm,
                    onOpenDns = { destination = Destination.DNS },
                    onOpenAdvanced = { destination = Destination.ADVANCED },
                    onOpenAbout = { destination = Destination.ABOUT },
                    onOpenOpenVpn = { destination = Destination.OPENVPN }
                )
                Destination.OPENVPN -> OpenVpnScreen(vm) {
                    destination = Destination.SETTINGS
                }
                Destination.MORE -> MoreScreen(
                    vm = vm,
                    onOpenSplit = { destination = Destination.SPLIT },
                    onOpenPrivacy = { destination = Destination.ADVANCED },
                    onOpenDns = { destination = Destination.DNS },
                    onOpenDiagnostics = { destination = Destination.DIAGNOSTICS },
                    onOpenLogs = { destination = Destination.LOGS },
                    onOpenAbout = { destination = Destination.ABOUT }
                )
                Destination.DNS -> DnsScreen(vm) { destination = Destination.MORE }
                Destination.ADVANCED -> AdvancedScreen(
                    vm = vm,
                    onBack = { destination = Destination.SETTINGS },
                    onOpenSplit = { destination = Destination.SPLIT },
                    onOpenDiagnostics = { destination = Destination.DIAGNOSTICS },
                    onOpenLogs = { destination = Destination.LOGS },
                    onRequestVpnPermission = { requestPermissionOnly() }
                )
                Destination.SPLIT -> SplitTunnelingScreen(vm) { destination = Destination.MORE }
                Destination.DIAGNOSTICS -> DiagnosticsScreen(vm) { destination = Destination.ADVANCED }
                Destination.LOGS -> LogsScreen(vm) { destination = Destination.ADVANCED }
                Destination.ABOUT -> AboutScreen(vm) { destination = Destination.MORE }
            }
        }
    }

    val pendingOvpnAuth by vm.pendingOvpnAuth.collectAsState()
    pendingOvpnAuth?.let { profile ->
        OvpnAuthDialog(
            profile = profile,
            onDismiss = { vm.dismissOvpnAuth() },
            onConnect = { username, password, save ->
                vm.connectOpenVpnWithCredentials(username, password, save)
            }
        )
    }

    if (otherVpnDialog) {
        AlertDialog(
            onDismissRequest = { otherVpnDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("یه VPN دیگه وصله", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "ALKANG خودش اون رو قطع نمی‌کنه. اگه ادامه بدی، اندروید جاش ALKANG رو وصل می‌کنه.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = { otherVpnDialog = false; proceedConnect() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("ادامه بده", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                Button(
                    onClick = { otherVpnDialog = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("لغو", fontWeight = FontWeight.Bold) }
            }
        )
    }

    error?.let { message ->
        AlertDialog(
            onDismissRequest = { vm.dismissError() },
            shape = RoundedCornerShape(24.dp),
            title = { Text("وصل نشد", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = { vm.dismissError() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("فهمیدم", fontWeight = FontWeight.Bold) }
            }
        )
    }

    notice?.let { message ->
        AlertDialog(
            onDismissRequest = { vm.dismissNotice() },
            shape = RoundedCornerShape(24.dp),
            title = { Text("ALKANG", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = { vm.dismissNotice() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("باشه", fontWeight = FontWeight.Bold) }
            }
        )
    }
}
