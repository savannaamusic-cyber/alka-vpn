package com.alka.vpn.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.SortByAlpha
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alka.vpn.engine.EngineState
import com.alka.vpn.settings.EffectiveEngine
import com.alka.vpn.xray.Profile
import com.alka.vpn.xray.ProfileTools
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ProtocolOrange = Color(0xFFF57C00)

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
    val effective by vm.effectiveEngine.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var group by remember { mutableStateOf(ProfileTools.ALL_GROUPS) }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var sortByPing by remember { mutableStateOf(false) }
    var sortByName by remember { mutableStateOf(false) }
    var addMenuOpen by remember { mutableStateOf(false) }
    var toolsOpen by remember { mutableStateOf(false) }
    var showManualImport by remember { mutableStateOf(false) }
    var showImportUrlDialog by remember { mutableStateOf(false) }
    var qrTarget by remember { mutableStateOf<Profile?>(null) }
    var showSubscriptionDialog by remember { mutableStateOf(false) }
    var showSubscriptionSettings by remember { mutableStateOf(false) }
    var confirmDeleteGroup by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Profile?>(null) }
    var editTarget by remember { mutableStateOf<Profile?>(null) }
    var invalidCandidates by remember { mutableStateOf<List<Profile>?>(null) }
    var highlightId by remember { mutableStateOf<String?>(null) }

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
    val visible = remember(groupProfiles, query, sortByPing, sortByName, pingResults) {
        var list = groupProfiles
        if (query.isNotBlank()) {
            list = list.filter {
                it.name.contains(query, ignoreCase = true) ||
                    it.address.contains(query, ignoreCase = true) ||
                    it.protocol.name.contains(query, ignoreCase = true)
            }
        }
        if (sortByPing) list = ProfileTools.sortByPing(list, pingResults)
        else if (sortByName) list = vm.sortProfilesByName(list)
        list
    }
    val groupName = when (group) {
        ProfileTools.ALL_GROUPS -> "همه"
        ProfileTools.MANUAL_GROUP -> "دستی"
        else -> subscriptions.firstOrNull { it.id == group }?.name ?: "گروه"
    }
    val selectedProfile = profiles.firstOrNull { it.id == selectedId }
    val bestProfile = remember(groupProfiles, pingResults) {
        ProfileTools.bestByPing(groupProfiles, pingResults)
    }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
            as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    suspend fun readUriText(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull()
    }

    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->

        result?.contents?.let { vm.importScannedText(it) }
    }
    val qrImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    runCatching { decodeQrFromImage(context, uri) }.getOrNull()
                }
                if (decoded.isNullOrBlank()) {
                    vm.showNotice(
                        "QR تو این عکس نیست؛ یه عکس واضح‌تر بده."
                    )
                } else {
                    vm.importScannedText(decoded)
                }
            }
        }
    }
    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = readUriText(uri)
                if (text.isNullOrBlank()) {
                    vm.showNotice("این فایل خونده نشد؛ فایل کانفیگ رو انتخاب کن.")
                } else {
                    vm.importFileText(text)
                }
            }
        }
    }
    val backupCreateLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(vm.buildBackupJson().toByteArray(Charsets.UTF_8))
                        } != null
                    }.getOrDefault(false)
                }
                vm.showNotice(
                    if (ok) {
                        "بکاپ ذخیره شد ✅ (${profiles.size} کانفیگ، " +
                            "${subscriptions.size} اشتراک و تنظیمات اصلی)"
                    } else {
                        "بکاپ ذخیره نشد؛ یه جای دیگه رو امتحان کن."
                    }
                )
            }
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = readUriText(uri)
                if (text.isNullOrBlank()) {
                    vm.showNotice("این فایل بکاپ نیست یا خالیه.")
                } else {
                    vm.restoreBackup(text)
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "کانفیگ‌ها",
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
                        text = { Text("از کلیپ‌بورد") },
                        leadingIcon = { Icon(Icons.Filled.ContentPaste, contentDescription = null) },
                        onClick = {
                            addMenuOpen = false
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                as? ClipboardManager
                            val text = clipboard?.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            if (text.isBlank()) vm.showNotice("کلیپ‌بورد خالیه؛ اول لینک رو کپی کن.")
                            else vm.importLinks(text)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("لینک رو خودم می‌نویسم") },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        onClick = { addMenuOpen = false; showManualImport = true }
                    )
                    DropdownMenuItem(
                        text = { Text("اشتراک اضافه کن") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        onClick = { addMenuOpen = false; showSubscriptionDialog = true }
                    )
                    DropdownMenuItem(
                        text = { Text("QR با دوربین") },
                        leadingIcon = {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                        },
                        onClick = {
                            addMenuOpen = false
                            scanLauncher.launch(
                                ScanOptions().apply {
                                    setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                    setPrompt("QR رو بگیر جلوی دوربین")
                                    setBeepEnabled(false)
                                    setOrientationLocked(true)
                                    setBarcodeImageEnabled(false)
                                }
                            )
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("QR از عکس") },
                        leadingIcon = {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                        },
                        onClick = {
                            addMenuOpen = false
                            qrImageLauncher.launch("image/*")
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("از فایل") },
                        leadingIcon = {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null)
                        },
                        onClick = {
                            addMenuOpen = false
                            importFileLauncher.launch(arrayOf("text/*"))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("از لینک") },
                        leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                        onClick = { addMenuOpen = false; showImportUrlDialog = true }
                    )
                }
            }
            Box {
                IconButton(onClick = { toolsOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "ابزارها")
                }
                DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("از اول راه بنداز") },
                        leadingIcon = { Icon(Icons.Filled.RestartAlt, contentDescription = null) },
                        onClick = { toolsOpen = false; vm.restartService() }
                    )
                    DropdownMenuItem(
                        text = { Text("همه کانفیگ‌های این گروه رو پاک کن") },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = { toolsOpen = false; confirmDeleteGroup = true }
                    )
                    DropdownMenuItem(
                        text = { Text("تکراری‌ها رو پاک کن") },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = { toolsOpen = false; vm.removeDuplicates(group) }
                    )
                    DropdownMenuItem(
                        text = { Text("خراب‌ها رو پاک کن (از روی تست قبلی)") },
                        leadingIcon = { Icon(Icons.Filled.NetworkPing, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = {
                            toolsOpen = false
                            val failed = vm.invalidInGroup(group)
                            if (failed.isEmpty()) {
                                vm.showNotice(
                                    "هنوز معلوم نیست کدوما خرابن؛ اول «تست پینگ همه» رو بزن."
                                )
                            } else invalidCandidates = failed
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("همه رو کپی کن") },
                        leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = {
                            toolsOpen = false
                            copyToClipboard("ALKANG configs", vm.exportGroupLinks(group))
                            vm.showNotice("${groupProfiles.size} کانفیگ گروه «$groupName» کپی شد ✅")
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("بکاپ بگیر") },
                        leadingIcon = { Icon(Icons.Filled.Backup, contentDescription = null) },
                        onClick = {
                            toolsOpen = false
                            backupCreateLauncher.launch("alkang-backup.json")
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("از بکاپ برگردون") },
                        leadingIcon = { Icon(Icons.Filled.Restore, contentDescription = null) },
                        onClick = {
                            toolsOpen = false
                            restoreLauncher.launch(arrayOf("application/json", "text/*"))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("کانفیگ انتخابی رو نشون بده") },
                        leadingIcon = { Icon(Icons.Filled.MyLocation, contentDescription = null) },
                        enabled = selectedProfile != null,
                        onClick = {
                            toolsOpen = false
                            val target = selectedProfile ?: return@DropdownMenuItem
                            group = target.subscriptionId
                            query = ""
                            searchOpen = false
                            sortByPing = false
                            sortByName = false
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
                        text = { Text("چیدن بر اساس پینگ") },
                        leadingIcon = { Icon(Icons.Filled.Sort, contentDescription = null) },
                        onClick = {
                            toolsOpen = false
                            sortByPing = !sortByPing
                            if (sortByPing) sortByName = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("چیدن بر اساس اسم") },
                        leadingIcon = {
                            Icon(Icons.Filled.SortByAlpha, contentDescription = null)
                        },
                        onClick = {
                            toolsOpen = false
                            sortByName = !sortByName
                            if (sortByName) sortByPing = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("تست TCP") },
                        leadingIcon = { Icon(Icons.Filled.Timer, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = { toolsOpen = false; vm.tcpPingGroup(group) }
                    )
                    DropdownMenuItem(
                        text = { Text("تست پینگ همه") },
                        leadingIcon = { Icon(Icons.Filled.NetworkPing, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = {
                            toolsOpen = false
                            sortByPing = true
                            sortByName = false
                            vm.pingGroup(group)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("بهترین رو انتخاب کن") },
                        leadingIcon = { Icon(Icons.Filled.Sort, contentDescription = null) },
                        enabled = groupProfiles.isNotEmpty(),
                        onClick = { toolsOpen = false; vm.selectBestInGroup(group) }
                    )
                    DropdownMenuItem(
                        text = { Text("این اشتراک رو تازه کن") },
                        leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                        enabled = subscriptions.any { it.id == group },
                        onClick = {
                            toolsOpen = false
                            subscriptions.firstOrNull { it.id == group }
                                ?.let { vm.updateSubscription(it) }
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("همه اشتراک‌ها رو تازه کن") },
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
                placeholder = { Text("بگرد…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )
        }

        if (groupProfiles.isNotEmpty()) {
            val best = bestProfile
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        sortByPing = true
                        sortByName = false
                        vm.pingGroup(group)
                    },
                    enabled = pinging.isEmpty()
                ) {
                    Icon(Icons.Filled.NetworkPing, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (pinging.isEmpty()) "تست پینگ همه" else "داره تست می‌کنه…")
                }
                if (best != null) {
                    Button(onClick = { vm.selectProfile(best.id) }) {
                        Text("بهترین: ${best.name} · ${pingResults[best.id]}ms")
                    }
                }
            }
            if (pinging.isNotEmpty()) {
                Text(
                    "تست‌شده: ${groupProfiles.count { pingResults[it.id] != null }} از ${groupProfiles.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        Spacer(Modifier.height(6.dp))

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
                            if (profiles.isEmpty()) "کانفیگ نداری"
                            else "اینجا چیزی نیست",
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (profiles.isEmpty())
                                "اشکالی نداره؛ بدون کانفیگ هم با Tor و وارپ وصل می‌شی. " +
                                    "اگه کانفیگ داری با + اضافه‌اش کن."
                            else "یه گروه دیگه رو ببین.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (profiles.isEmpty() && autoTor) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "الان با Tor وصل می‌شه",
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
                    isBest = profile.id == bestProfile?.id,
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
                    onShareQr = { qrTarget = profile },
                    onDelete = { deleteTarget = profile },
                    modifier = Modifier.animateItem()
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }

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
                        connected -> "وصله"
                        connecting -> "داره وصل می‌شه… (بزن تا لغو شه)"
                        state is EngineState.Disconnecting -> "داره قطع می‌شه…"
                        state is EngineState.Error -> "وصل نشد"
                        else -> "وصل نیست"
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
                        effective == EffectiveEngine.WARP -> "وارپ"
                        effective == EffectiveEngine.DPI -> "DPI"
                        selectedProfile != null ->
                            "${selectedProfile.flagEmoji} ${selectedProfile.name}".trim()
                        autoTor -> "Tor (کانفیگ نداری)"
                        else -> "Tor"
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

    if (showManualImport) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManualImport = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("کانفیگ اضافه کن", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "لینک کانفیگ رو بچسبون؛ هر خط یکی.",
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

    if (showImportUrlDialog) {
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportUrlDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("از لینک بیار", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "لینک رو بده، خودش دانلود می‌کنه و کانفیگ‌ها رو اضافه می‌کنه.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = url,
                            onValueChange = { url = it.trim() },
                            label = { Text("https://…") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.importFromUrl(url)
                        showImportUrlDialog = false
                    },
                    enabled = url.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("بیار", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showImportUrlDialog = false }) { Text("لغو") }
            }
        )
    }

    qrTarget?.let { profile ->
        val link = remember(profile.id) { profile.toShareLink() }
        val qrBitmap = remember(profile.id) { makeQrBitmap(link) }
        AlertDialog(
            onDismissRequest = { qrTarget = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("اشتراک‌گذاری QR", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "${profile.name} ${profile.flagEmoji}".trim(),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(12.dp))
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "کد QR کانفیگ ${profile.name}",
                            modifier = Modifier
                                .size(260.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(12.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "هرکی اینو اسکن کنه همین کانفیگ رو می‌گیره.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "لینکش خیلی بلنده، QR نمی‌شه؛ خود لینک رو بفرست.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            link,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, link)
                        }
                        runCatching {
                            context.startActivity(
                                Intent.createChooser(intent, "اشتراک‌گذاری کانفیگ")
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("لینک رو بفرست", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { qrTarget = null }) { Text("بستن") }
            }
        )
    }

    if (showSubscriptionDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSubscriptionDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("اشتراک اضافه کن", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it },
                        label = { Text("اسمش") }, singleLine = true,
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
                ) { Text("اضافه کن", fontWeight = FontWeight.Bold) }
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
                            "اشتراک نداری.",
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
            title = { Text("پاکش کنم؟", fontWeight = FontWeight.Bold) },
            text = { Text("«${profile.name}» پاک بشه؟") },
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
            title = { Text("همه رو پاک کنم؟", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "هر ${groupProfiles.size} کانفیگ «$groupName» پاک می‌شن. مطمئنی؟"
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
            title = { Text("کانفیگ‌های خراب", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "تست قبلی گفت ${failed.size} کانفیگ جواب نمی‌دن. پاکشون کنم؟"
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
    isBest: Boolean = false,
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
    onShareQr: () -> Unit,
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${profile.name} ${profile.flagEmoji}".trim(),
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isBest) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "بهترین",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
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

            Column(horizontalAlignment = Alignment.End) {
                when {
                    pinging -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp), strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    pingMs != null -> Text(
                        if (pingMs >= 0) "${pingMs}ms" else "جواب نداد",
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
                        if (tcpMs >= 0) "TCP ${tcpMs}ms" else "TCP جواب نداد",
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
                        text = { Text("تست پینگ") },
                        leadingIcon = { Icon(Icons.Filled.NetworkPing, contentDescription = null) },
                        onClick = { menuOpen = false; onPing() }
                    )
                    DropdownMenuItem(
                        text = { Text("تست TCP") },
                        leadingIcon = { Icon(Icons.Filled.Timer, contentDescription = null) },
                        onClick = { menuOpen = false; onTcpPing() }
                    )
                    DropdownMenuItem(
                        text = { Text("ویرایش") },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        onClick = { menuOpen = false; onEdit() }
                    )
                    DropdownMenuItem(
                        text = { Text("لینکش رو کپی کن") },
                        leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                        onClick = { menuOpen = false; onCopy() }
                    )
                    DropdownMenuItem(
                        text = { Text("لینکش رو بفرست") },
                        leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                        onClick = { menuOpen = false; onShare() }
                    )
                    DropdownMenuItem(
                        text = { Text("اشتراک‌گذاری QR") },
                        leadingIcon = { Icon(Icons.Filled.QrCode, contentDescription = null) },
                        onClick = { menuOpen = false; onShareQr() }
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
        title = { Text("کانفیگ", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "پروتکل: ${profile.protocol.name.lowercase()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Field("اسم", name, { name = it }, ltr = false)
                Field("آدرس", address, { address = it.trim() })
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

private fun makeQrBitmap(text: String, sizePx: Int = 720): Bitmap? = runCatching {
    val hints = mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.MARGIN to 1
    )
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    for (x in 0 until sizePx) {
        for (y in 0 until sizePx) {
            bitmap.setPixel(
                x, y,
                if (matrix.get(x, y)) android.graphics.Color.BLACK
                else android.graphics.Color.WHITE
            )
        }
    }
    bitmap
}.getOrNull()

private fun decodeQrFromImage(context: Context, uri: Uri): String? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    } ?: return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= 1024 &&
        bounds.outHeight / (sample * 2) >= 1024
    ) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return null
    try {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return null
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        val hints = mapOf<DecodeHintType, Any>(
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            DecodeHintType.CHARACTER_SET to "UTF-8"
        )
        val reader = MultiFormatReader()
        for (candidate in listOf(source, source.invert())) {
            val result = runCatching {
                reader.decode(BinaryBitmap(HybridBinarizer(candidate)), hints)
            }.getOrNull()
            if (result != null) return result.text
            reader.reset()
        }
        return null
    } finally {
        bitmap.recycle()
    }
}
