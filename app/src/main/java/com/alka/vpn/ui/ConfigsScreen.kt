package com.alka.vpn.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alka.vpn.engine.EngineState
import com.alka.vpn.xray.Profile
import com.alka.vpn.xray.ProfileTools
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ProtocolOrange = Color(0xFFF57C00)

/**
 * V2Ray configs, v2rayNG-style (3.2): «فایل کانفیگ» top bar with search / +
 * / tools menu, subscription group chips, server rows (name+flag, masked
 * address, orange protocol, real + TCP ping), selected-row actions and a
 * bottom status bar with play/stop. Every menu tool is real.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConfigsScreen(vm: MainViewModel, onConnectTap: () -> Unit) {
    val context = LocalContext.current
    val profiles by vm.profiles.collectAsState()
    val subscriptions by vm.subscriptions.collectAsState()
    val selectedId by vm.selectedProfileId.collectAsState()
    val pingResults by vm.pingResults.collectAsState()
    val pinging by vm.pinging.collectAsState()
    val tcpResults by vm.tcpPingResults.collectAsState()
    val tcpPinging by vm.tcpPinging.collectAsState()
    val state by vm.engineState.collectAsState()
    val autoTor by vm.autoTor.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var group by remember { mutableStateOf(ProfileTools.ALL_GROUPS) }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var sortByPing by remember { mutableStateOf(false) }
    var addMenuOpen by remember { mutableStateOf(false) }
    var toolsOpen by remember { mutableStateOf(false) }
    var showManualImport by remember { mutableStateOf(false) }
    var showSubscriptionDialog by remember { mutableStateOf(false) }
    var showSubscriptionSettings by remember { mutableStateOf(false) }
    var confirmDeleteGroup by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Profile?>(null) }
    var editTarget by remember { mutableStateOf<Profile?>(null) }
    var invalidCandidates by remember { mutableStateOf<List<Profile>?>(null) }
    var highlightId by remember { mutableStateOf<String?>(null) }

    // If the current group disappeared, fall back to all.
    LaunchedEffect(subscriptions) {
        if (group != ProfileTools.ALL_GROUPS &&
            group != ProfileTools.MANUAL_GROUP &&
            subscriptions.none { it.id == group }
        ) group = ProfileTools.ALL_GROUPS
    }
    LaunchedEffect(highlightId) {
        if (highlightId != null) {
            delay(2_500)
            highlightId = null
        }
    }

    val groupProfiles = remember(profiles, group) {
        ProfileTools.filterGroup(profiles, group)
    }
    val visible = remember(groupProfiles, query, sortByPing, pingResults) {
        var list = groupProfiles
        if (query.isNotBlank()) {
            list = list.filter {
                it.name.contains(query, ignoreCase = true) ||
                    it.address.contains(query, ignoreCase = true) ||
                    it.protocol.name.contains(query, ignoreCase = true)
            }
        }
        if (sortByPing) list = ProfileTools.sortByPing(list, pingResults)
        list
    }
    val groupName = when (group) {
        ProfileTools.ALL_GROUPS -> "همه"
        ProfileTools.MANUAL_GROUP -> "دستی"
        else -> subscriptions.firstOrNull { it.id == group }?.name ?: "گروه"
    }
    val selectedProfile = profiles.firstOrNull { it.id == selectedId }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
            as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    Column(Modifier.fillMaxSize()) {
        // --- Top bar (v2rayNG): title, search, +, tools -------------------
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "فایل کانفیگ",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) query = "" }) {
                Icon(
                    Icons.Filled.Search, contentDescription = "جستجو",
                    tint = if (searchOpen) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { addMenuOpen = true }) {
                    Icon(Icons.Filled.Add, contentDescription = "افزودن کانفیگ")
                }
                DropdownMenu(expanded = addMenuOpen, onDismissRequest = { addMenuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("واردکردن از کلیپ‌بورد") },
                        leadingIcon = { Icon(Icons.Filled.ContentPaste, contentDescription = null) },
                        onClick = {
                            addMenuOpen = false
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                as? ClipboardManager
                            val text = clipboard?.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            if (text.isBlank()) vm.showNotice("کلیپ‌بورد خالیه؛ اول لینک کانفیگ رو کپی کن.")
                            else vm.importLinks(text)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("واردکردن دستی لینک") },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        onClick = { addMenuOpen = false; showManualImport = true }
                    )
                    DropdownMenuItem(
                        text = { Text("افزودن اشتراک (Subscription)") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        onClick = { addMenuOpen = false; showSubscriptionDialog = true }
                    )
                }
            }
            Box {
                IconButton(onClick = { toolsOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "ابزارها")
                }
                DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("راه‌اندازی مجدد خدمات") },
                        leadingIcon = { Icon(Icons.Filled.RestartAlt, contentDescription = null) },
                        onClick = { toolsOpen = false; vm.restartService() }
                    )
                    DropdownMenuItem(
                        text = { Text("حذف تمام کانفیگ‌های گروه فعلی") },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = { toolsOpen = false; confirmDeleteGroup = true }
                    )
                    DropdownMenuItem(
                        text = { Text("حذف کانفیگ‌های تکراری گروه فعلی") },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = { toolsOpen = false; vm.removeDuplicates(group) }
                    )
                    DropdownMenuItem(
                        text = { Text("حذف کانفیگ‌های نامعتبر گروه فعلی (ابتدا آزمایش کنید)") },
                        leadingIcon = { Icon(Icons.Filled.NetworkPing, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = {
                            toolsOpen = false
                            vm.testGroupForInvalid(group) { failed ->
                                if (failed.isEmpty()) {
                                    vm.showNotice("همه کانفیگ‌های گروه معتبرن ✅")
                                } else invalidCandidates = failed
                            }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("صادر کردن کانفیگ‌ها به کلیپ‌بورد") },
                        leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = {
                            toolsOpen = false
                            copyToClipboard("ALKANG configs", vm.exportGroupLinks(group))
                            vm.showNotice("${groupProfiles.size} کانفیگ گروه «$groupName» کپی شد ✅")
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("یافتن پیکربندی انتخاب‌شده") },
                        leadingIcon = { Icon(Icons.Filled.MyLocation, contentDescription = null) },
                        enabled = selectedProfile != null,
                        onClick = {
                            toolsOpen = false
                            val target = selectedProfile ?: return@DropdownMenuItem
                            group = target.subscriptionId
                            query = ""
                            searchOpen = false
                            sortByPing = false
                            highlightId = target.id
                            scope.launch {
                                delay(80)
                                val list = ProfileTools.filterGroup(profiles, target.subscriptionId)
                                val index = list.indexOfFirst { it.id == target.id }
                                if (index >= 0) listState.animateScrollToItem(index)
                            }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("مرتب‌سازی بر اساس نتایج آزمایش") },
                        leadingIcon = { Icon(Icons.Filled.Sort, contentDescription = null) },
                        onClick = { toolsOpen = false; sortByPing = !sortByPing }
                    )
                    DropdownMenuItem(
                        text = { Text("آزمایش تأخیر TCP (TCPing)") },
                        leadingIcon = { Icon(Icons.Filled.Timer, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = { toolsOpen = false; vm.tcpPingGroup(group) }
                    )
                    DropdownMenuItem(
                        text = { Text("آزمایش تأخیر واقعی") },
                        leadingIcon = { Icon(Icons.Filled.NetworkPing, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = { toolsOpen = false; vm.pingGroup(group) }
                    )
                    DropdownMenuItem(
                        text = { Text("به‌روزرسانی گروه فعلی اشتراک") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        enabled = subscriptions.any { it.id == group },
                        onClick = {
                            toolsOpen = false
                            subscriptions.firstOrNull { it.id == group }
                                ?.let { vm.updateSubscription(it) }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("به‌روزرسانی همه اشتراک‌ها") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        enabled = subscriptions.isNotEmpty(),
                        onClick = { toolsOpen = false; vm.updateAllSubscriptions() }
                    )
                    DropdownMenuItem(
                        text = { Text("تنظیمات اشتراک") },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        onClick = { toolsOpen = false; showSubscriptionSettings = true }
                    )
                }
            }
        }

        // --- Group chips ---------------------------------------------------
        val counts = remember(profiles) { ProfileTools.groupCounts(profiles) }
        LazyRow(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                FilterChip(
                    selected = group == ProfileTools.ALL_GROUPS,
                    onClick = { group = ProfileTools.ALL_GROUPS },
                    label = { Text("همه (${profiles.size})") }
                )
            }
            item {
                FilterChip(
                    selected = group == ProfileTools.MANUAL_GROUP,
                    onClick = { group = ProfileTools.MANUAL_GROUP },
                    label = { Text("دستی (${counts[ProfileTools.MANUAL_GROUP] ?: 0})") }
                )
            }
            items(subscriptions, key = { it.id }) { sub ->
                FilterChip(
                    selected = group == sub.id,
                    onClick = { group = sub.id },
                    label = { Text("${sub.name} (${counts[sub.id] ?: 0})") }
                )
            }
        }

        if (searchOpen) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                singleLine = true,
                placeholder = { Text("جستجوی سرور…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )
        }

        Spacer(Modifier.height(6.dp))

        // --- Server list ----------------------------------------------------
        LazyColumn(Modifier.weight(1f), state = listState) {
            if (visible.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("🌐", style = MaterialTheme.typography.headlineLarge)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (profiles.isEmpty()) "هنوز کانفیگ V2Ray نداری"
                            else "کانفیگی در این گروه/جستجو نیست",
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (profiles.isEmpty())
                                "تا وقتی کانفیگ اضافه نکنی، ALKANG خودکار با Tor رایگان وصل می‌شه. " +
                                    "با دکمه + لینک vless/vmess/trojan/ss یا اشتراک اضافه کن."
                            else "گروه یا عبارت جستجو رو عوض کن.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (profiles.isEmpty() && autoTor) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "موتور فعلی: Tor (خودکار — کانفیگی نیست)",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            items(visible, key = { it.id }) { profile ->
                ServerRow(
                    profile = profile,
                    selected = profile.id == selectedId,
                    highlighted = profile.id == highlightId,
                    pingMs = pingResults[profile.id],
                    pinging = profile.id in pinging,
                    tcpMs = tcpResults[profile.id],
                    tcpPinging = profile.id in tcpPinging,
                    onSelect = { vm.selectProfile(profile.id) },
                    onPing = { vm.pingProfile(profile) },
                    onTcpPing = { vm.tcpPingProfile(profile) },
                    onEdit = { editTarget = profile },
                    onCopy = {
                        copyToClipboard("ALKANG config", profile.toShareLink())
                        vm.showNotice("لینک کانفیگ «${profile.name}» کپی شد ✅")
                    },
                    onShare = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, profile.toShareLink())
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری کانفیگ"))
                        }
                    },
                    onDelete = { deleteTarget = profile },
                    modifier = Modifier.animateItem()
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }

        // --- Bottom status bar (v2rayNG): play/stop + status ----------------
        val connected = state is EngineState.Connected
        val connecting = state is EngineState.Connecting
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        connected -> "متصل است"
                        connecting -> "در حال اتصال… (برای لغو بزن)"
                        state is EngineState.Disconnecting -> "در حال قطع…"
                        state is EngineState.Error -> "اتصال ناموفق بود"
                        else -> "متصل نیست"
                    },
                    fontWeight = FontWeight.Bold,
                    color = when {
                        connected -> AlkaColors.Connected
                        connecting -> AlkaColors.Warning
                        state is EngineState.Error -> AlkaColors.Error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    when {
                        selectedProfile != null ->
                            "${selectedProfile.flagEmoji} ${selectedProfile.name}".trim()
                        autoTor -> "Tor (خودکار — کانفیگی نیست)"
                        else -> "Tor (رایگان)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            connected -> AlkaColors.Connected
                            connecting -> AlkaColors.Warning
                            else -> MaterialTheme.colorScheme.surface
                        }
                    )
                    .clickable { onConnectTap() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (connected || connecting) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = if (connected) "قطع اتصال" else "اتصال",
                    tint = if (connected || connecting) Color.White
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }

    // --- Dialogs ---------------------------------------------------------------

    if (showManualImport) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManualImport = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("واردکردن دستی کانفیگ", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "یک یا چند لینک vless:// vmess:// trojan:// ss:// رو بچسبون (هر خط یک کانفیگ).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            modifier = Modifier.fillMaxWidth().height(140.dp),
                            placeholder = { Text("vless://…") },
                            shape = RoundedCornerShape(16.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { vm.importLinks(text); showManualImport = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("افزودن", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showManualImport = false }) { Text("لغو") }
            }
        )
    }

    if (showSubscriptionDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSubscriptionDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("افزودن اشتراک", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text("نام اشتراک") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = url, onValueChange = { url = it },
                            label = { Text("Subscription URL") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (url.isNotBlank()) vm.addSubscription(name, url)
                        showSubscriptionDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("افزودن و دریافت", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showSubscriptionDialog = false }) { Text("لغو") }
            }
        )
    }

    if (showSubscriptionSettings) {
        AlertDialog(
            onDismissRequest = { showSubscriptionSettings = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("تنظیمات اشتراک", fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (subscriptions.isEmpty()) {
                        Text(
                            "اشتراکی نداری. با دکمه + اشتراک اضافه کن.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    subscriptions.forEach { sub ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(sub.name, fontWeight = FontWeight.Bold)
                                Text(
                                    "${profiles.count { it.subscriptionId == sub.id }} کانفیگ · ${sub.url}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { vm.updateSubscription(sub) }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "به‌روزرسانی")
                            }
                            IconButton(onClick = { vm.deleteSubscription(sub.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "حذف اشتراک")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showSubscriptionSettings = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("بستن", fontWeight = FontWeight.Bold) }
            }
        )
    }

    deleteTarget?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("حذف کانفیگ", fontWeight = FontWeight.Bold) },
            text = { Text("کانفیگ «${profile.name}» حذف شود؟") },
            confirmButton = {
                Button(
                    onClick = { vm.deleteProfile(profile.id); deleteTarget = null },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AlkaColors.Error, contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("حذف", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("لغو") }
            }
        )
    }

    if (confirmDeleteGroup) {
        AlertDialog(
            onDismissRequest = { confirmDeleteGroup = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("حذف کانفیگ‌های گروه فعلی", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "همه ${groupProfiles.size} کانفیگ گروه «$groupName» حذف می‌شن. ادامه می‌دی؟"
                )
            },
            confirmButton = {
                Button(
                    onClick = { vm.deleteGroup(group); confirmDeleteGroup = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AlkaColors.Error, contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("حذف همه", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteGroup = false }) { Text("لغو") }
            }
        )
    }

    invalidCandidates?.let { failed ->
        AlertDialog(
            onDismissRequest = { invalidCandidates = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("کانفیگ‌های نامعتبر", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "آزمایش تأخیر واقعی انجام شد: ${failed.size} کانفیگ پاسخ ندادن " +
                        "و نامعتبرن. حذف بشن؟"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteProfiles(failed.map { it.id }.toSet())
                        invalidCandidates = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AlkaColors.Error, contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("حذف ${failed.size} کانفیگ", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { invalidCandidates = null }) { Text("لغو") }
            }
        )
    }

    editTarget?.let { profile ->
        EditProfileDialog(
            profile = profile,
            onDismiss = { editTarget = null },
            onSave = { vm.updateProfile(it); editTarget = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServerRow(
    profile: Profile,
    selected: Boolean,
    highlighted: Boolean,
    pingMs: Long?,
    pinging: Boolean,
    tcpMs: Long?,
    tcpPinging: Boolean,
    onSelect: () -> Unit,
    onPing: () -> Unit,
    onTcpPing: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                when {
                    highlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                    selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    else -> Color.Transparent
                }
            )
            .combinedClickable(onClick = onSelect, onLongClick = onDelete)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${profile.name} ${profile.flagEmoji}".trim(),
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        ProfileTools.maskedAddress(profile),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    ProfileTools.protocolLabel(profile),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = ProtocolOrange,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (selected) {
                    Row {
                        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.Delete, contentDescription = "حذف")
                        }
                        IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.Edit, contentDescription = "ویرایش")
                        }
                        IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.Share, contentDescription = "اشتراک‌گذاری")
                        }
                    }
                }
            }
            // Real delay + TCPing, colored; only measured values shown.
            Column(horizontalAlignment = Alignment.End) {
                when {
                    pinging -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp), strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    pingMs != null -> Text(
                        if (pingMs >= 0) "${pingMs}ms" else "ناموفق",
                        fontWeight = FontWeight.ExtraBold,
                        color = pingColor(pingMs),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    else -> Text(
                        "—",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                when {
                    tcpPinging -> Text(
                        "TCP…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    tcpMs != null -> Text(
                        if (tcpMs >= 0) "TCP ${tcpMs}ms" else "TCP ناموفق",
                        style = MaterialTheme.typography.bodySmall,
                        color = pingColor(tcpMs)
                    )
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "گزینه‌های سرور")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("آزمایش تأخیر واقعی") },
                        leadingIcon = { Icon(Icons.Filled.NetworkPing, contentDescription = null) },
                        onClick = { menuOpen = false; onPing() }
                    )
                    DropdownMenuItem(
                        text = { Text("آزمایش تأخیر TCP (TCPing)") },
                        leadingIcon = { Icon(Icons.Filled.Timer, contentDescription = null) },
                        onClick = { menuOpen = false; onTcpPing() }
                    )
                    DropdownMenuItem(
                        text = { Text("مشاهده / ویرایش") },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        onClick = { menuOpen = false; onEdit() }
                    )
                    DropdownMenuItem(
                        text = { Text("کپی لینک کانفیگ") },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                        onClick = { menuOpen = false; onCopy() }
                    )
                    DropdownMenuItem(
                        text = { Text("اشتراک‌گذاری لینک") },
                        leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                        onClick = { menuOpen = false; onShare() }
                    )
                    DropdownMenuItem(
                        text = { Text("حذف") },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun EditProfileDialog(
    profile: Profile,
    onDismiss: () -> Unit,
    onSave: (Profile) -> Unit
) {
    var name by remember { mutableStateOf(profile.name) }
    var address by remember { mutableStateOf(profile.address) }
    var port by remember { mutableStateOf(profile.port.toString()) }
    var credential by remember { mutableStateOf(profile.credential) }
    var network by remember { mutableStateOf(profile.network) }
    var security by remember { mutableStateOf(profile.security) }
    var sni by remember { mutableStateOf(profile.sni) }
    var host by remember { mutableStateOf(profile.host) }
    var path by remember { mutableStateOf(profile.path) }
    var flow by remember { mutableStateOf(profile.flow) }

    @Composable
    fun Field(label: String, value: String, onChange: (String) -> Unit, ltr: Boolean = true) {
        if (ltr) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = value, onValueChange = onChange, label = { Text(label) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
            }
        } else {
            OutlinedTextField(
                value = value, onValueChange = onChange, label = { Text(label) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text("جزئیات کانفیگ", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "پروتکل: ${profile.protocol.name.lowercase()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Field("نام", name, { name = it }, ltr = false)
                Field("آدرس سرور", address, { address = it.trim() })
                Field("پورت", port, { port = it.filter { c -> c.isDigit() }.take(5) })
                Field(
                    if (profile.protocol.name == "TROJAN" || profile.protocol.name == "SHADOWSOCKS")
                        "رمز عبور" else "UUID",
                    credential, { credential = it.trim() }
                )
                Field("شبکه (tcp/ws/grpc/xhttp…)", network, { network = it.trim().lowercase() })
                Field("امنیت (none/tls/reality)", security, { security = it.trim().lowercase() })
                Field("SNI", sni, { sni = it.trim() })
                Field("Host / Authority", host, { host = it.trim() })
                Field("Path / ServiceName", path, { path = it.trim() })
                Field("Flow", flow, { flow = it.trim() })
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        profile.copy(
                            name = name.ifBlank { profile.name },
                            address = address.ifBlank { profile.address },
                            port = port.toIntOrNull() ?: profile.port,
                            credential = credential,
                            network = network.ifBlank { "tcp" },
                            security = security.ifBlank { "none" },
                            sni = sni, host = host, path = path, flow = flow
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(50)
            ) { Text("ذخیره", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("لغو") }
        }
    )
}
