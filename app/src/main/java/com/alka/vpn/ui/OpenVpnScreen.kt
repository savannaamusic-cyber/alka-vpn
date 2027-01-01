package com.alka.vpn.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.alka.vpn.engine.OvpnProfile

@Composable
fun OpenVpnScreen(vm: MainViewModel, onBack: () -> Unit) {
    val profiles by vm.ovpnProfiles.collectAsState()
    val selectedId by vm.selectedOvpnId.collectAsState()
    val context = LocalContext.current
    var renameTarget by remember { mutableStateOf<OvpnProfile?>(null) }
    var deleteTarget by remember { mutableStateOf<OvpnProfile?>(null) }

    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
        }.getOrNull()
        val text = runCatching {
            context.contentResolver.openInputStream(uri)
                ?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        if (text.isNullOrBlank()) {
            vm.showNotice("فایل خونده نشد.")
        } else {
            vm.importOpenVpn(name, text)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp)
    ) {
        ScreenHeader("OpenVPN", onBack)
        Spacer(Modifier.height(12.dp))
        Text(
            "فایل کانفیگ .ovpn رو اضافه کن. توی تلگرام هم روی فایل بزنی، " +
                "ALKANG توی لیست برنامه‌ها میاد.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = {
                fileLauncher.launch(
                    arrayOf(
                        "application/x-openvpn-profile",
                        "application/openvpn-profile",
                        "application/octet-stream",
                        "text/plain",
                        "*/*"
                    )
                )
            },
            shape = RoundedCornerShape(50)
        ) {
            Text("فایل .ovpn اضافه کن", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(18.dp))
        if (profiles.isEmpty()) {
            Text(
                "هنوز کانفیگی نداری.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        profiles.forEach { profile ->
            GlassCard(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = profile.id == selectedId,
                        onClick = { vm.selectOpenVpn(profile.id) },
                        colors = RadioButtonDefaults.colors(
                            selectedColor = MaterialTheme.colorScheme.primary
                        )
                    )
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { vm.selectOpenVpn(profile.id) }
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            profile.name,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            (profile.remoteHost ?: "OpenVPN") +
                                if (profile.needsAuth) " · رمز می‌خواد" else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row {
                    TextButton(onClick = { renameTarget = profile }) {
                        Text("تغییر نام")
                    }
                    TextButton(onClick = { deleteTarget = profile }) {
                        Text("پاک کن", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    renameTarget?.let { profile ->
        var draft by remember(profile.id) { mutableStateOf(profile.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("تغییر نام", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("اسم کانفیگ") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.renameOpenVpn(profile.id, draft.trim())
                        renameTarget = null
                    },
                    shape = RoundedCornerShape(50)
                ) { Text("ذخیره", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("لغو") }
            }
        )
    }

    deleteTarget?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("پاکش کنم؟", fontWeight = FontWeight.Bold) },
            text = { Text("«${profile.name}» پاک می‌شه.") },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteOpenVpn(profile.id)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(50)
                ) { Text("پاک کن", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("لغو") }
            }
        )
    }
}

@Composable
fun OvpnAuthDialog(
    profile: OvpnProfile,
    onDismiss: () -> Unit,
    onConnect: (String, String, Boolean) -> Unit
) {
    var username by remember(profile.id) { mutableStateOf(profile.username) }
    var password by remember(profile.id) { mutableStateOf("") }
    var save by remember(profile.id) { mutableStateOf(profile.saveCredentials) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text("رمز OpenVPN", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "«${profile.name}» نام کاربری و رمز می‌خواد.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("نام کاربری") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("رمز") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = save, onCheckedChange = { save = it })
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "روی همین گوشی ذخیره کن",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConnect(username.trim(), password, save) },
                enabled = username.isNotBlank() && password.isNotEmpty(),
                shape = RoundedCornerShape(50)
            ) { Text("وصل شو", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("لغو") }
        }
    )
}
