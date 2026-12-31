package com.croco.vpn.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** In-app, in-memory log. Entries must never contain sensitive data. */
object LogStore {
    private val _entries = MutableStateFlow<List<String>>(emptyList())
    val entries: StateFlow<List<String>> = _entries.asStateFlow()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun log(tag: String, message: String) {
        val line = "${fmt.format(Date())} [$tag] $message"
        _entries.value = (_entries.value + line).takeLast(500)
    }

    fun clear() { _entries.value = emptyList() }
    fun asText(): String = _entries.value.joinToString("\n")
}
