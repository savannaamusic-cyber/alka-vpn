package com.alka.vpn.ui

import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alka.vpn.xray.Profile

/**
 * بخش کانفیگ‌های V2Ray (مثل v2rayNG): واردکردن لینک، اشتراک، تست پینگ واقعی.
 * هیچ سرور آماده‌ای داخل اپ نیست؛ کانفیگ رو کاربر اضافه می‌کنه.
 */
@Composable
fun ConfigsScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val profiles by vm.profiles.collectAsState()
    val subscriptions by vm.subscriptions.collectAsState()
    val selectedId by vm.selectedProfileId.collectAsState()
    val pingResults by vm.pingResults.collectAsState()
    val pinging by vm.pinging.collectAsState()

    var showAddLink by remember { mutableStateOf(false) }
    var showAddSub by remember { mutableStateOf(false) }
    var linkText by remember { mutableStateOf("") }
    var subName by remember { mutableStateOf("") }
    var subUrl by remember { mutableStateOf("") }

    fun pasteFromClipboard() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (text.isBlank()) {
            linkText = ""
            showAddLink = true
        } else {
            vm.importLinks(text)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                "کانفیگ‌های V2Ray",
                style = MaterialTheme.typography.headlineMedium,
                color = AlkaColors.TextPrimary
            )
            Text(
                "لینک سرور خودت رو اضافه کن (vless / vmess / trojan / ss) یا اشتراک بگیر. " +
                    "سرور انتخاب‌شده با موتور V2Ray وصل می‌شه.",
                color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { pasteFromClipboard() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AlkaColors.Primary, contentColor = Color(0xFF04240F)
                    ),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.ContentPaste, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("واردکردن از کلیپ‌بورد", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { showAddLink = true },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Add, null, Modifier.size(18.dp), tint = AlkaColors.Primary)
                    Spacer(Modifier.size(6.dp))
                    Text("افزودن دستی", color = AlkaColors.Primary, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { showAddSub = true },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("افزودن اشتراک (Subscription)", color = AlkaColors.Primary, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = { vm.pingAll() },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Speed, null, Modifier.size(18.dp), tint = AlkaColors.Primary)
                    Spacer(Modifier.size(6.dp))
                    Text("تست پینگ همه", color = AlkaColors.Primary, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        if (subscriptions.isNotEmpty()) {
            item { SectionTitle("اشتراک‌ها") }
            items(subscriptions, key = { "sub-" + it.id }) { sub ->
                GlassCard(Modifier.fillMaxWidth().animateItem()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(sub.name, fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
                            Text(
                                sub.url, color = AlkaColors.Muted,
                                style = MaterialTheme.typography.bodyMedium, maxLines = 1
                            )
                        }
                        IconButton(onClick = { vm.updateSubscription(sub) }) {
                            Icon(Icons.Filled.Refresh, "به‌روزرسانی", tint = AlkaColors.Primary)
                        }
                        IconButton(onClick = { vm.deleteSubscription(sub.id) }) {
                            Icon(Icons.Filled.Delete, "حذف اشتراک", tint = AlkaColors.Error)
                        }
                    }
                }
            }
        }

        item { SectionTitle("سرورها (${profiles.size})") }

        if (profiles.isEmpty()) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Column {
                        Text(
                            "هنوز کانفیگی نداری 🐊",
                            fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "ALKA سرور آماده و ساختگی نداره. لینک کانفیگی که از فروشنده یا " +
                                "سرور خودت گرفتی رو از کلیپ‌بورد وارد کن، یا لینک اشتراک رو اضافه کن " +
                                "تا سرورها خودکار بیان. برای اتصال رایگان بدون کانفیگ، موتور Tor رو انتخاب کن.",
                            color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        items(profiles, key = { it.id }) { profile ->
            ProfileRow(
                profile = profile,
                selected = profile.id == selectedId ||
                    (selectedId == null && profile == profiles.firstOrNull()),
                pingMs = pingResults[profile.id],
                pinging = profile.id in pinging,
                onSelect = { vm.selectProfile(profile.id) },
                onPing = { vm.pingProfile(profile) },
                onDelete = { vm.deleteProfile(profile.id) },
                modifier = Modifier.animateItem()
            )
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showAddLink) {
        AlertDialog(
            onDismissRequest = { showAddLink = false },
            containerColor = AlkaColors.Surface,
            shape = RoundedCornerShape(28.dp),
            title = { Text("افزودن کانفیگ", color = AlkaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "لینک رو اینجا بچسبون؛ چند لینک رو هم می‌تونی هرکدوم توی یک خط بذاری.",
                        color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(10.dp))
                    AlkaTextField(
                        value = linkText,
                        onValueChange = { linkText = it },
                        label = "vless://… یا vmess://…"
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.importLinks(linkText)
                        linkText = ""
                        showAddLink = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AlkaColors.Primary, contentColor = Color(0xFF04240F)
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("افزودن", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                OutlinedButton(onClick = { showAddLink = false }, shape = RoundedCornerShape(50)) {
                    Text("لغو", color = AlkaColors.Muted)
                }
            }
        )
    }

    if (showAddSub) {
        AlertDialog(
            onDismissRequest = { showAddSub = false },
            containerColor = AlkaColors.Surface,
            shape = RoundedCornerShape(28.dp),
            title = { Text("افزودن اشتراک", color = AlkaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    AlkaTextField(
                        value = subName, onValueChange = { subName = it },
                        label = "نام اشتراک (اختیاری)"
                    )
                    Spacer(Modifier.height(10.dp))
                    AlkaTextField(
                        value = subUrl, onValueChange = { subUrl = it },
                        label = "https://… لینک اشتراک"
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (subUrl.isNotBlank()) vm.addSubscription(subName, subUrl)
                        subName = ""; subUrl = ""
                        showAddSub = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AlkaColors.Primary, contentColor = Color(0xFF04240F)
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("افزودن و دریافت", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                OutlinedButton(onClick = { showAddSub = false }, shape = RoundedCornerShape(50)) {
                    Text("لغو", color = AlkaColors.Muted)
                }
            }
        )
    }
}

@Composable
private fun ProfileRow(
    profile: Profile,
    selected: Boolean,
    pingMs: Long?,
    pinging: Boolean,
    onSelect: () -> Unit,
    onPing: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(modifier.fillMaxWidth().clickable { onSelect() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(
                selected = selected,
                onClick = onSelect,
                colors = RadioButtonDefaults.colors(
                    selectedColor = AlkaColors.Primary,
                    unselectedColor = AlkaColors.Muted
                )
            )
            Column(Modifier.weight(1f)) {
                Text(
                    profile.name, fontWeight = FontWeight.Bold,
                    color = AlkaColors.TextPrimary, maxLines = 1
                )
                Text(
                    profile.summary(), color = AlkaColors.Muted,
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1
                )
                when {
                    pinging -> Text(
                        "در حال تست پینگ…", color = AlkaColors.Muted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    pingMs != null && pingMs >= 0 -> Text(
                        "پینگ واقعی: $pingMs میلی‌ثانیه",
                        color = AlkaColors.Primary, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    pingMs != null -> Text(
                        "پینگ ناموفق — سرور پاسخ نداد",
                        color = AlkaColors.Error, style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            if (pinging) {
                CircularProgressIndicator(
                    color = AlkaColors.Primary, modifier = Modifier.size(22.dp), strokeWidth = 2.dp
                )
            } else {
                IconButton(onClick = onPing) {
                    Icon(Icons.Filled.Speed, "تست پینگ", tint = AlkaColors.Primary)
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, "حذف کانفیگ", tint = AlkaColors.Error)
            }
        }
    }
}
