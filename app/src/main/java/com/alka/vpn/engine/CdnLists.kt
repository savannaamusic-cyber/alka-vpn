package com.alka.vpn.engine

data class CdnParseResult(
    val values: List<String>,
    val errorFa: String?
)

object CdnLists {

    val builtinWarpIps = listOf(
        "162.159.192.1",
        "162.159.193.1",
        "188.114.96.1",
        "188.114.97.1",
        "188.114.98.1",
        "188.114.99.1"
    )

    fun warpCdnIps(manual: Boolean, manualText: String): List<String> {
        val manualIps = if (manual) parseIps(manualText).values else emptyList()
        return (manualIps + builtinWarpIps).distinct()
    }

    fun parseIps(text: String): CdnParseResult {
        val entries = splitEntries(text)
        val out = mutableListOf<String>()
        for ((index, entry) in entries.withIndex()) {
            val expanded = expandIpEntry(entry)
                ?: return CdnParseResult(
                    emptyList(),
                    "خط ${index + 1}: این آی‌پی درست نیست: $entry"
                )
            for (ip in expanded) if (ip !in out) out += ip
            if (out.size > 1024) {
                return CdnParseResult(emptyList(), "بیشتر از ۱۰۲۴ آی‌پی نمی‌شه.")
            }
        }
        return CdnParseResult(out, null)
    }

    fun parseDomains(text: String): CdnParseResult {
        val entries = splitEntries(text)
        val out = mutableListOf<String>()
        for ((index, entry) in entries.withIndex()) {
            val domain = entry.lowercase().removeSuffix(".")
            if (!isValidDomain(domain)) {
                return CdnParseResult(
                    emptyList(),
                    "خط ${index + 1}: این دامنه درست نیست: $entry"
                )
            }
            if (domain !in out) out += domain
            if (out.size > 256) {
                return CdnParseResult(emptyList(), "بیشتر از ۲۵۶ دامنه نمی‌شه.")
            }
        }
        return CdnParseResult(out, null)
    }

    fun applyFronts(bridgeLines: List<String>, domains: List<String>): List<String> {
        if (domains.isEmpty()) return bridgeLines
        return bridgeLines.map { line ->
            if (TorBridges.transportOf(line) != "snowflake") {
                line
            } else {
                val parts = line.split(Regex("\\s+")).toMutableList()
                val idx = parts.indexOfFirst { it.startsWith("fronts=") }
                val existing = if (idx >= 0) {
                    parts[idx].removePrefix("fronts=").split(",").filter { it.isNotBlank() }
                } else emptyList()
                val merged = (domains + existing).distinct().joinToString(",")
                if (idx >= 0) parts[idx] = "fronts=$merged" else parts += "fronts=$merged"
                parts.joinToString(" ")
            }
        }
    }

    fun warpEndpoints(manualIps: List<String>, accountEndpoints: List<String>): List<String> {
        if (manualIps.isEmpty()) return accountEndpoints
        val ports = accountEndpoints.mapNotNull {
            it.substringAfterLast(':').toIntOrNull()
        }.ifEmpty { listOf(2408) }
        val manual = manualIps.flatMap { ip ->
            val host = if (ip.contains(':') && !ip.startsWith("[")) "[$ip]" else ip
            ports.map { "$host:$it" }
        }
        return (manual + accountEndpoints).distinct()
    }

    private fun splitEntries(text: String): List<String> =
        text.split(Regex("[\\s,;]+")).map { it.trim() }.filter { it.isNotEmpty() }

    private fun expandIpEntry(entry: String): List<String>? {
        val slash = entry.indexOf('/')
        if (slash < 0) {
            return if (isValidIp(entry)) listOf(entry) else null
        }
        val base = entry.substring(0, slash)
        val prefix = entry.substring(slash + 1).toIntOrNull() ?: return null
        val baseLong = ipv4ToLong(base) ?: return null
        if (prefix !in 0..32) return null
        val hostBits = 32 - prefix
        val count = if (hostBits >= 5) 16 else (1 shl hostBits)
        val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl hostBits) and 0xFFFFFFFFL
        val network = baseLong and mask
        return (0 until count).map { longToIpv4(network + it) }
    }

    private fun isValidIp(value: String): Boolean {
        if (ipv4ToLong(value) != null) return true
        if (!value.contains(':')) return false
        return runCatching {
            val addr = java.net.InetAddress.getByName(value)
            addr is java.net.Inet6Address && value.all {
                it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.'
            }
        }.getOrDefault(false)
    }

    private fun ipv4ToLong(value: String): Long? {
        val parts = value.split('.')
        if (parts.size != 4) return null
        var result = 0L
        for (part in parts) {
            if (part.isEmpty() || part.length > 3 || !part.all { it.isDigit() }) return null
            val n = part.toInt()
            if (n !in 0..255) return null
            result = (result shl 8) or n.toLong()
        }
        return result
    }

    private fun longToIpv4(value: Long): String =
        listOf(24, 16, 8, 0).joinToString(".") { ((value shr it) and 0xFF).toString() }

    private fun isValidDomain(value: String): Boolean {
        if (value.length !in 4..253 || !value.contains('.')) return false
        if (value.startsWith("-") || value.endsWith("-")) return false
        val labels = value.split('.')
        if (labels.any { it.isEmpty() || it.length > 63 }) return false
        if (!labels.all { label ->
                label.all { it.isLetterOrDigit() || it == '-' } &&
                    !label.startsWith("-") && !label.endsWith("-")
            }
        ) return false
        return labels.last().length >= 2 && labels.last().all { it.isLetter() }
    }
}
