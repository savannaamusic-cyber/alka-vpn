package com.alka.vpn.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.runtime.CompositionLocalProvider
import com.alka.vpn.xray.Profile

/**
 * V2Ray configs section, v2rayNG-style: server list with flag/name/protocol/
 * address/colored real ping, radio select, "+" import menu (clipboard,
 * manual, subscription), ping one/all, search, sort by ping, edit/view,
 * copy link, delete with confirmation, subscription management.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConfigsScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val profiles by vm.profiles.collectAsState()
    val subscriptions by vm.subscriptions.collectAsState()
    val selectedId by vm.selectedProfileId.collectAsState()
    val pingResults by vm.pingResults.collectAsState()
    val pinging by vm.pinging.collectAsState()
    val autoTor by vm.autoTor.collectAsState()

    var query by remember { mutableStateOf("") }
    var sortByPing by remember { mutableStateOf(false) }
    var addMenuOpen by remember { mutableStateOf(false) }
    var showManualImport by remember { mutableStateOf(false) }
    var showSubscriptionDialog by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<Profile?>(null) }
    var editTarget by remember { mutableStateOf<Profile?>(null) }

    val visible = remember(profiles, query, sortByPing, pingResults) {
        var list = profiles
        if (query.isNotBlank()) {
            list = list.filter {
                it.name.contains(query, ignoreCase = true) ||
                    it.address.contains(query, ignoreCase = true) ||
                    it.protocol.name.contains(query, ignoreCase = true)
            }
        }
        if (sortByPing) {
            list = list.sortedWith(
                compareBy<Profile> { pingResults[it.id]?.let { ms -> if (ms < 0) Long.MAX_VALUE else ms } ?: Long.MAX_VALUE }
            )
        }
        list
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        // Top bar: title + ping-all + sort + add menu (v2rayNG style).
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "کانفیگ‌های V2Ray",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    if (profiles.isEmpty()) "کانفیگی نیست — موتور خودکار روی Tor است"
                    else "${profiles.size} سرور · برای انتخاب بزن، برای حذف نگه دار",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { vm.pingAll() }, enabled = profiles.isNotEmpty()) {
                Icon(Icons.Filled.NetworkPing, contentDescription = "پینگ همه")
            }
            IconButton(onClick = { sortByPing = !sortByPing }) {
                Icon(
                    Icons.Filled.Sort,
                    contentDescription = "مرتب‌سازی بر اساس پینگ",
                    tint = if (sortByPing) MaterialTheme.colorScheme.primary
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
                    if (profiles.isNotEmpty()) {
                        DropdownMenuItem(
                            text = { Text("حذف همه کانفیگ‌ها") },
                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                            onClick = { addMenuOpen = false; confirmDeleteAll = true }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Search.
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("جستجوی سرور…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
            )
        )

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Subscriptions.
            if (subscriptions.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        Arrangement.SpaceBetween,
                        Alignment.CenterVertically
                    ) {
                        SectionTitle("اشتراک‌ها")
                        TextButton(onClick = { vm.updateAllSubscriptions() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("به‌روزرسانی همه", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                items(subscriptions, key = { "sub-" + it.id }) { sub ->
                    val count = profiles.count { it.subscriptionId == sub.id }
                    GlassCard(Modifier.fillMaxWidth().animateItem()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(sub.name, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    "$count کانفیگ · ${sub.url}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { vm.updateSubscription(sub) }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "به‌روزرسانی اشتراک")
                            }
                            IconButton(onClick = { vm.deleteSubscription(sub.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "حذف اشتراک")
                            }
                        }
                    }
                }
                item { SectionTitle("سرورها") }
            }

            if (visible.isEmpty()) {
                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("🌐", style = MaterialTheme.typography.headlineLarge)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                if (profiles.isEmpty()) "هنوز کانفیگ V2Ray نداری"
                                else "سروری با این جستجو پیدا نشد",
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                if (profiles.isEmpty())
                                    "تا وقتی کانفیگ اضافه نکنی، ALKANG خودکار با Tor رایگان وصل می‌شه. " +
                                        "با دکمه + لینک vless/vmess/trojan/ss یا اشتراک اضافه کن."
                                else "عبارت جستجو رو عوض کن.",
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
            }

            items(visible, key = { it.id }) { profile ->
                ServerRow(
                    profile = profile,
                    selected = profile.id == selectedId,
                    pingMs = pingResults[profile.id],
                    pinging = profile.id in pinging,
                    onSelect = { vm.selectProfile(profile.id) },
                    onPing = { vm.pingProfile(profile) },
                    onEdit = { editTarget = profile },
                    onCopy = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as? ClipboardManager
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText("ALKANG config", profile.toShareLink())
                        )
                        vm.showNotice("لینک کانفیگ «${profile.name}» کپی شد ✅")
                    },
                    onDelete = { deleteTarget = profile },
                    modifier = Modifier.animateItem()
                )
            }
            item { Spacer(Modifier.height(8.dp)) }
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

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            shape = RoundedCornerShape(24.dp),
            title = { Text("حذف همه کانفیگ‌ها", fontWeight = FontWeight.Bold) },
            text = {
                Text("همه ${profiles.size} کانفیگ حذف می‌شن و موتور خودکار روی Tor می‌ره. ادامه می‌دی؟")
            },
            confirmButton = {
                Button(
                    onClick = { vm.deleteAllProfiles(); confirmDeleteAll = false },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AlkaColors.Error, contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("حذف همه", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) { Text("لغو") }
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
    pingMs: Long?,
    pinging: Boolean,
    onSelect: () -> Unit,
    onPing: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    val borderColor = if (selected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.surface
            )
            .border(if (selected) 2.dp else 1.dp, borderColor, RoundedCornerShape(18.dp))
            .combinedClickable(onClick = onSelect, onLongClick = onDelete)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(
                selected = selected,
                onClick = onSelect,
                colors = RadioButtonDefaults.colors(
                    selectedColor = MaterialTheme.colorScheme.primary
                )
            )
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Text(profile.flagEmoji, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    profile.name,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        profile.summary(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            // Real ping, colored.
            when {
                pinging -> CircularProgressIndicator(
                    modifier = Modifier.size(20.dp), strokeWidth = 2.dp,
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
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "گزینه‌های سرور")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("تست پینگ واقعی") },
                        leadingIcon = { Icon(Icons.Filled.NetworkPing, contentDescription = null) },
                        onClick = { menuOpen = false; onPing() }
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
