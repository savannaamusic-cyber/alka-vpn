package com.alka.vpn.xray

object ProfileTools {
    const val ALL_GROUPS = "*"
    const val MANUAL_GROUP = ""

    fun dedupeKey(p: Profile): String = listOf(
        p.protocol.name, p.address.lowercase(), p.port.toString(), p.credential,
        p.network, p.security, p.sni.lowercase(), p.host.lowercase(), p.path,
        p.flow, p.fingerprint, p.publicKey, p.shortId, p.encryption.lowercase(),
        p.method.lowercase(), p.headerType, p.alpn, p.allowInsecure.toString(),
        p.spiderX, p.xhttpMode, p.seed, p.username
    ).joinToString("|")

    fun duplicateIds(
        profiles: List<Profile>,
        group: String,
        selectedId: String?
    ): List<String> {
        val inGroup = filterGroup(profiles, group)
        val byKey = inGroup.groupBy { dedupeKey(it) }
        val remove = mutableListOf<String>()
        for ((_, dupes) in byKey) {
            if (dupes.size < 2) continue
            val keep = dupes.firstOrNull { it.id == selectedId } ?: dupes.first()
            dupes.filter { it.id != keep.id }.forEach { remove += it.id }
        }
        return remove
    }

    fun filterGroup(profiles: List<Profile>, group: String): List<Profile> =
        if (group == ALL_GROUPS) profiles
        else profiles.filter { it.subscriptionId == group }

    fun groupCounts(profiles: List<Profile>): Map<String, Int> {
        val counts = linkedMapOf<String, Int>()
        counts[MANUAL_GROUP] = profiles.count { it.subscriptionId == MANUAL_GROUP }
        profiles.map { it.subscriptionId }.distinct()
            .filter { it != MANUAL_GROUP }
            .forEach { id -> counts[id] = profiles.count { it.subscriptionId == id } }
        return counts
    }

    fun sortByPing(profiles: List<Profile>, results: Map<String, Long>): List<Profile> =
        profiles.sortedWith(
            compareBy<Profile> {
                val ms = results[it.id]
                if (ms == null || ms < 0) Long.MAX_VALUE else ms
            }
        )

    fun bestByPing(profiles: List<Profile>, results: Map<String, Long>): Profile? =
        profiles
            .filter { (results[it.id] ?: -1L) >= 0 }
            .minByOrNull { results[it.id] ?: Long.MAX_VALUE }

    fun pingOrder(
        profiles: List<Profile>,
        results: Map<String, Long>,
        selectedId: String?
    ): List<Profile> = profiles.sortedWith(
        compareBy<Profile> { if (it.id == selectedId) 0 else 1 }
            .thenBy {
                val ms = results[it.id]
                when {
                    ms != null && ms >= 0 -> 0
                    ms == null -> 1
                    else -> 2
                }
            }
            .thenBy {
                val ms = results[it.id]
                if (ms == null || ms < 0) Long.MAX_VALUE else ms
            }
    )

    fun maskedAddress(p: Profile): String {
        val host = p.address
        val masked = when {
            host.contains(':') -> "***"
            host.all { it.isDigit() || it == '.' } ->
                "***." + host.split('.').drop(1).joinToString(".").ifBlank { "***" }
            host.contains('.') -> "***." + host.substringAfter('.')
            else -> "***"
        }
        return "$masked : ${p.port}"
    }

    fun protocolLabel(p: Profile): String {
        val parts = mutableListOf(p.protocol.name)
        if (p.network != "tcp") parts += p.network
        if (p.security != "none") parts += p.security
        return parts.joinToString(" / ")
    }
}
