package com.alka.vpn.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alka.vpn.R
import com.alka.vpn.engine.EngineState
import com.alka.vpn.settings.EngineType
import com.alka.vpn.xray.Profile

/**
 * ALKANG main screen (v2rayNG-style): top bar + menu, 3D crocodile,
 * server list as main content, big connect button pinned at bottom.
 */
@Composable
fun MainScreen(
    vm: MainViewModel,
    onConnectTap: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsState()
    val state by vm.engineState.collectAsState()
    val profiles by vm.profiles.collectAsState()
    val subscriptions by vm.subscriptions.collectAsState()
    val selectedId by vm.selectedProfileId.collectAsState()
    val pingResults by vm.pingResults.collectAsState()
    val pinging by vm.pinging.collectAsState()
    val durationSec by vm.durationSec.collectAsState()
    val downSpeed by vm.downSpeed.collectAsState()
    val upSpeed by vm.upSpeed.collectAsState()
    val speedMbps by vm.speedMbps.collectAsState()
    val speedTesting by vm.speedTesting.collectAsState()

    var menuOpen by remember { mutableStateOf(false) }
    var showAddLink by remember { mutableStateOf(false) }
    var showAddSub by remember { mutableStateOf(false) }
    var linkText by remember { mutableStateOf("") }
    var subName by remember { mutableStateOf("") }
    var subUrl by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Profile?>(null) }

    fun pasteFromClipboard() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (text.isBlank()) showAddLink = true else vm.importLinks(text)
    }

    Column(Modifier.fillMaxSize()) {
        // ---- Top bar -----------------------------------------------------
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.alkang_logo),
                contentDescription = "ALKANG",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(44.dp).clip(CircleShape)
                    .border(1.dp, AlkaColors.Border, CircleShape)
            )
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "ALKANG",
                    style = MaterialTheme.typography.titleLarge,
                    color = AlkaColors.TextPrimary,
                    fontWeight = FontWeight.Black
                )
                Text(
                    when (settings.engine) {
                        EngineType.XRAY -> "موتور V2Ray / Xray"
                        EngineType.TOR -> "موتور Tor رایگان"
                        EngineType.PSIPHON -> "موتور Psiphon"
                    },
                    color = AlkaColors.Muted,
                    style = MaterialTheme.typography.labelMedium
                )
            }
            StatusPill(state)
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, "منو", tint = AlkaColors.TextPrimary)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("واردکردن از کلیپ‌بورد") },
                        leadingIcon = { Icon(Icons.Filled.ContentPaste, null) },
                        onClick = { menuOpen = false; pasteFromClipboard() }
                    )
                    DropdownMenuItem(
                        text = { Text("افزودن کانفیگ دستی") },
                        leadingIcon = { Icon(Icons.Filled.Add, null) },
                        onClick = { menuOpen = false; showAddLink = true }
                    )
                    DropdownMenuItem(
                        text = { Text("افزودن اشتراک") },
                        leadingIcon = { Icon(Icons.Filled.Subscriptions, null) },
                        onClick = { menuOpen = false; showAddSub = true }
                    )
                    DropdownMenuItem(
                        text = { Text("تست پینگ همه") },
                        leadingIcon = { Icon(Icons.Filled.Speed, null) },
                        onClick = { menuOpen = false; vm.pingAll() }
                    )
                    DropdownMenuItem(
                        text = { Text("تنظیمات") },
                        leadingIcon = { Icon(Icons.Filled.Settings, null) },
                        onClick = { menuOpen = false; onOpenSettings() }
                    )
                    DropdownMenuItem(
                        text = { Text("درباره ALKANG") },
                        onClick = { menuOpen = false; onOpenAbout() }
                    )
                }
            }
        }

        // ---- 3D crocodile -------------------------------------------------
        Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
            Croc3dView(
                state = state,
                animationsEnabled = settings.animations,
                modifier = Modifier.fillMaxSize()
            )
        }

        // ---- Status / location / speed ------------------------------------
        val connected = state as? EngineState.Connected
        GlassCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            connected != null -> "🟢 متصل — ${connected.server?.flagEmoji ?: ""} ${connected.server?.country ?: ""}"
                            state == EngineState.Connecting -> "🟡 در حال اتصال…"
                            state == EngineState.Disconnecting -> "🟡 در حال قطع…"
                            else -> "⚪ قطع"
                        },
                        fontWeight = FontWeight.Bold,
                        color = AlkaColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    if (connected != null) {
                        Text(
                            formatDuration(durationSec),
                            color = AlkaColors.Primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (connected != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        buildString {
                            append("خروجی: ")
                            connected.server?.city?.let { append("$it، ") }
                            append(connected.server?.country ?: connected.server?.name ?: "—")
                            connected.server?.ip?.let { append(" · $it") }
                            connected.server?.isp?.let { append(" · $it") }
                            connected.server?.latencyMs?.let { append(" · پینگ $it ms") }
                        },
                        color = AlkaColors.Muted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "⬇ ${formatSpeed(downSpeed)}   ⬆ ${formatSpeed(upSpeed)}" +
                            (speedMbps?.let { "   ·   تست سرعت: %.1f Mbps".format(it) } ?: ""),
                        color = AlkaColors.Muted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { vm.runSpeedTest() },
                        enabled = !speedTesting,
                        shape = RoundedCornerShape(50)
                    ) {
                        if (speedTesting) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = AlkaColors.Primary)
                            Spacer(Modifier.size(8.dp))
                            Text("در حال تست سرعت…", color = AlkaColors.Primary)
                        } else {
                            Icon(Icons.Filled.Speed, null, Modifier.size(18.dp), tint = AlkaColors.Primary)
                            Spacer(Modifier.size(6.dp))
                            Text("تست سرعت واقعی", color = AlkaColors.Primary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // ---- Server list ---------------------------------------------------
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "سرورها (${profiles.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = AlkaColors.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { vm.pingAll() }) {
                        Icon(Icons.Filled.Speed, "تست پینگ همه", tint = AlkaColors.Primary)
                    }
                    IconButton(onClick = { pasteFromClipboard() }) {
                        Icon(Icons.Filled.ContentPaste, "واردکردن از کلیپ‌بورد", tint = AlkaColors.Primary)
                    }
                    IconButton(onClick = { showAddSub = true }) {
                        Icon(Icons.Filled.Add, "افزودن اشتراک", tint = AlkaColors.Primary)
                    }
                }
            }

            if (subscriptions.isNotEmpty()) {
                items(subscriptions, key = { "sub-" + it.id }) { sub ->
                    GlassCard(Modifier.fillMaxWidth().animateItem()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(sub.name, fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
                                Text(
                                    sub.url, color = AlkaColors.Muted, maxLines = 1,
                                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr)
                                )
                            }
                            IconButton(onClick = { vm.updateSubscription(sub) }) {
                                Icon(Icons.Filled.Refresh, "به‌روزرسانی اشتراک", tint = AlkaColors.Primary)
                            }
                            IconButton(onClick = { vm.deleteSubscription(sub.id) }) {
                                Icon(Icons.Filled.Delete, "حذف اشتراک", tint = AlkaColors.Error)
                            }
                        }
                    }
                }
            }

            if (profiles.isEmpty()) {
                item {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column {
                            Text("هنوز سروری نداری 🐊", fontWeight = FontWeight.Bold, color = AlkaColors.TextPrimary)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "از منوی بالا لینک اشتراک یا کانفیگ (vless / vmess / trojan / ss) رو وارد کن " +
                                    "تا سرورها اینجا بیان. برای اتصال رایگان بدون کانفیگ، از تنظیمات موتور Tor رو انتخاب کن.",
                                color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { pasteFromClipboard() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AlkaColors.Primary, contentColor = Color(0xFF04240F)
                                    ),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) { Text("واردکردن از کلیپ‌بورد", fontWeight = FontWeight.Bold) }
                                OutlinedButton(
                                    onClick = { showAddSub = true },
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) { Text("افزودن اشتراک", color = AlkaColors.Primary, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }
            }

            items(profiles, key = { it.id }) { profile ->
                ServerRow(
                    profile = profile,
                    selected = profile.id == selectedId ||
                        (selectedId == null && profile == profiles.firstOrNull()),
                    pingMs = pingResults[profile.id],
                    pinging = profile.id in pinging,
                    onSelect = { vm.selectProfile(profile.id) },
                    onPing = { vm.pingProfile(profile) },
                    onDelete = { deleteTarget = profile },
                    modifier = Modifier.animateItem()
                )
            }
            item { Spacer(Modifier.height(8.dp)) }
        }

        // ---- Big connect button ---------------------------------------------
        Box(
            Modifier.fillMaxWidth().padding(vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            BigConnectButton(state = state, animationsEnabled = settings.animations, onTap = onConnectTap)
        }
    }

    // ---- Dialogs -------------------------------------------------------------
    if (showAddLink) {
        AlertDialog(
            onDismissRequest = { showAddLink = false },
            containerColor = AlkaColors.Surface,
            shape = RoundedCornerShape(24.dp),
            title = { Text("افزودن کانفیگ", color = AlkaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "لینک رو بچسبون؛ چند لینک رو هرکدوم توی یک خط بذار.",
                        color = AlkaColors.Muted, style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(10.dp))
                    AlkaTextField(value = linkText, onValueChange = { linkText = it }, label = "vless://… یا ss://…")
                }
            },
            confirmButton = {
                Button(
                    onClick = { vm.importLinks(linkText); linkText = ""; showAddLink = false },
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
            shape = RoundedCornerShape(24.dp),
            title = { Text("افزودن اشتراک", color = AlkaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    AlkaTextField(value = subName, onValueChange = { subName = it }, label = "نام اشتراک (اختیاری)")
                    Spacer(Modifier.height(10.dp))
                    AlkaTextField(value = subUrl, onValueChange = { subUrl = it }, label = "https://… لینک اشتراک")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (subUrl.isNotBlank()) vm.addSubscription(subName, subUrl)
                        subName = ""; subUrl = ""; showAddSub = false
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

    deleteTarget?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = AlkaColors.Surface,
            shape = RoundedCornerShape(24.dp),
            title = { Text("حذف سرور؟", color = AlkaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text(profile.name, color = AlkaColors.Muted) },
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
                OutlinedButton(onClick = { deleteTarget = null }, shape = RoundedCornerShape(50)) {
                    Text("لغو", color = AlkaColors.Muted)
                }
            }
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
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (selected) AlkaColors.SurfaceElevated else AlkaColors.Surface.copy(alpha = 0.78f)
            )
            .border(
                if (selected) 1.5.dp else 1.dp,
                if (selected) AlkaColors.Primary else AlkaColors.Border,
                RoundedCornerShape(20.dp)
            )
            .combinedClickable(onClick = onSelect, onLongClick = onDelete)
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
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
                    profile.summary(), color = AlkaColors.Muted, maxLines = 1,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr)
                )
                when {
                    pinging -> Text(
                        "در حال تست پینگ…", color = AlkaColors.Muted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    pingMs != null && pingMs >= 0 -> Text(
                        "$pingMs ms", color = pingColor(pingMs), fontWeight = FontWeight.Bold,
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
                Icon(Icons.Filled.Delete, "حذف سرور", tint = AlkaColors.Error)
            }
        }
    }
}

/**
 * Big attractive connect button: rotating neon ring, pulsing glow,
 * expanding waves when connected. Reflects real engine state only.
 */
@Composable
fun BigConnectButton(
    state: EngineState,
    animationsEnabled: Boolean,
    onTap: () -> Unit
) {
    val connected = state is EngineState.Connected
    val connecting = state == EngineState.Connecting || state == EngineState.Disconnecting
    val ringColor = when {
        connected -> AlkaColors.Primary
        connecting -> Color(0xFFFFC107)
        else -> AlkaColors.Muted
    }
    val infinite = rememberInfiniteTransition(label = "bigConnect")
    val rotation by infinite.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(
            tween(if (connecting) 1200 else 7000, easing = LinearEasing),
            RepeatMode.Restart
        ),
        label = "rotation"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.92f, targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "pulse"
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = when {
        pressed -> 0.94f
        animationsEnabled && (connected || connecting) -> pulse
        else -> 1f
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(150.dp).graphicsLayer { scaleX = scale; scaleY = scale },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 7.dp.toPx()
                val inset = stroke / 2 + 6.dp.toPx()
                // glow
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(ringColor.copy(alpha = if (connected) 0.35f else 0.14f), Color.Transparent)
                    ),
                    radius = size.minDimension / 2
                )
                // track
                drawArc(
                    color = ringColor.copy(alpha = 0.22f),
                    startAngle = 0f, sweepAngle = 360f, useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                // rotating sweep arc
                val sweep = if (connected) 360f else 110f
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(Color.Transparent, ringColor, ringColor)
                    ),
                    startAngle = if (animationsEnabled) rotation else -90f,
                    sweepAngle = sweep, useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
            Box(
                Modifier
                    .size(112.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            if (connected) listOf(Color(0xFF0B3D24), Color(0xFF06281A))
                            else listOf(AlkaColors.SurfaceElevated, AlkaColors.Surface)
                        )
                    )
                    .border(1.dp, ringColor.copy(alpha = 0.6f), CircleShape)
                    .clickable(interactionSource = interaction, indication = null) { onTap() },
                contentAlignment = Alignment.Center
            ) {
                if (connecting) {
                    CircularProgressIndicator(color = ringColor, modifier = Modifier.size(44.dp), strokeWidth = 4.dp)
                } else {
                    Icon(
                        if (connected) Icons.Filled.Check else Icons.Filled.PowerSettingsNew,
                        contentDescription = if (connected) "متصل" else "وصل شو",
                        tint = ringColor,
                        modifier = Modifier.size(52.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                connected -> "متصل شد — برای قطع ضربه بزن"
                state == EngineState.Connecting -> "در حال اتصال…"
                state == EngineState.Disconnecting -> "در حال قطع…"
                else -> "وصل شو"
            },
            color = ringColor,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
    }
}
