package com.alka.vpn.engine

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class OvpnProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val config: String,
    val username: String = "",
    val password: String = "",
    val saveCredentials: Boolean = false
) {
    val needsAuth: Boolean get() = OvpnConfig.needsAuth(config)
    val remoteHost: String? get() = OvpnConfig.remoteHost(config)
}

object OvpnConfig {
    fun looksValid(text: String): Boolean {
        val lines = text.lineSequence().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith(";") }
            .toList()
        if (lines.isEmpty()) return false
        val hasRemote = lines.any { it.startsWith("remote ") || it == "remote" }
        val hasClient = lines.any {
            it == "client" || it.startsWith("dev ") || it.startsWith("proto ")
        }
        return hasRemote && hasClient
    }

    fun needsAuth(text: String): Boolean {
        if (text.contains("<auth-user-pass>")) return false
        return text.lineSequence().any {
            val line = it.trim()
            line == "auth-user-pass" || line.startsWith("auth-user-pass ")
        }
    }

    fun remoteHost(text: String): String? =
        text.lineSequence().map { it.trim() }
            .firstOrNull { it.startsWith("remote ") }
            ?.split(Regex("\\s+"))?.getOrNull(1)

    fun withCredentials(text: String, username: String, password: String): String {
        val kept = text.lineSequence().filter {
            val line = it.trim()
            line != "auth-user-pass" && !line.startsWith("auth-user-pass ")
        }.joinToString("\n")
        if (username.isBlank() && password.isBlank()) return kept
        return kept.trimEnd() +
            "\n<auth-user-pass>\n$username\n$password\n</auth-user-pass>\n"
    }

    fun displayName(fileName: String?, text: String): String {
        val fromFile = fileName?.substringAfterLast('/')
            ?.removeSuffix(".ovpn")?.removeSuffix(".OVPN")?.trim()
        if (!fromFile.isNullOrBlank()) return fromFile
        return remoteHost(text) ?: "OpenVPN"
    }
}

class OvpnProfileStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("alka_openvpn", Context.MODE_PRIVATE)

    private val _profiles = MutableStateFlow(load())
    val profiles: StateFlow<List<OvpnProfile>> = _profiles.asStateFlow()

    private val _selectedId = MutableStateFlow(prefs.getString("selectedId", null))
    val selectedId: StateFlow<String?> = _selectedId.asStateFlow()

    private fun load(): List<OvpnProfile> {
        val raw = prefs.getString("profiles", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                OvpnProfile(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    name = o.optString("name", "OpenVPN"),
                    config = o.optString("config", ""),
                    username = o.optString("username", ""),
                    password = o.optString("password", ""),
                    saveCredentials = o.optBoolean("saveCredentials", false)
                )
            }.filter { it.config.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    private fun persist() {
        val arr = JSONArray()
        _profiles.value.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("config", p.config)
                    .put("username", if (p.saveCredentials) p.username else "")
                    .put("password", if (p.saveCredentials) p.password else "")
                    .put("saveCredentials", p.saveCredentials)
            )
        }
        prefs.edit()
            .putString("profiles", arr.toString())
            .putString("selectedId", _selectedId.value)
            .apply()
    }

    fun selected(): OvpnProfile? =
        _profiles.value.firstOrNull { it.id == _selectedId.value }
            ?: _profiles.value.firstOrNull()

    fun add(profile: OvpnProfile): OvpnProfile {
        val existing = _profiles.value.firstOrNull { it.config == profile.config }
        if (existing != null) {
            select(existing.id)
            return existing
        }
        _profiles.value = _profiles.value + profile
        _selectedId.value = profile.id
        persist()
        return profile
    }

    fun select(id: String) {
        _selectedId.value = id
        persist()
    }

    fun rename(id: String, name: String) {
        _profiles.value = _profiles.value.map {
            if (it.id == id) it.copy(name = name.ifBlank { it.name }) else it
        }
        persist()
    }

    fun saveCredentials(id: String, username: String, password: String, save: Boolean) {
        _profiles.value = _profiles.value.map {
            if (it.id == id) it.copy(
                username = username, password = password, saveCredentials = save
            ) else it
        }
        persist()
    }

    fun delete(id: String) {
        _profiles.value = _profiles.value.filter { it.id != id }
        if (_selectedId.value == id) {
            _selectedId.value = _profiles.value.firstOrNull()?.id
        }
        persist()
    }
}
