package com.alka.vpn.xray

/**
 * Pure profile-list tools (v2rayNG menu): duplicate removal, ping sort,
 * group filtering, masked address and protocol label. Unit-testable.
 *
 * Groups: a profile's group is its subscriptionId; "" is the manual group.
 * [ALL_GROUPS] means every profile.
 */
object ProfileTools {
    const val ALL_GROUPS = "*"
    const val MANUAL_GROUP = ""

    /** Identity of a config for duplicate detection (name/id/group ignored). */
    fun dedupeKey(p: Profile): String = listOf(
        p.protocol.name, p.address.lowercase(), p.port.toString(), p.credential,
        p.network, p.security, p.sni.lowercase(), p.host.lowercase(), p.path,
        p.flow, p.fingerprint, p.publicKey, p.shortId, p.encryption.lowercase(),
        p.method.lowercase(), p.headerType, p.alpn, p.allowInsecure.toString(),
        p.spiderX, p.xhttpMode, p.seed, p.username
    ).joinToString("|")

    /**
     * Profiles to remove as duplicates inside [group]: for each identical
     * config keep the first one — or the selected one when it is among the
     * duplicates, so the current selection never disappears.
     */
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

    /** Group id -> profile count, manual group first, then subscriptions. */
    fun groupCounts(profiles: List<Profile>): Map<String, Int> {
        val counts = linkedMapOf<String, Int>()
        counts[MANUAL_GROUP] = profiles.count { it.subscriptionId == MANUAL_GROUP }
        profiles.map { it.subscriptionId }.distinct()
            .filter { it != MANUAL_GROUP }
            .forEach { id -> counts[id] = profiles.count { it.subscriptionId == id } }
        return counts
    }

    /** Ascending real delay; failed (-1) and untested go last, stable. */
    fun sortByPing(profiles: List<Profile>, results: Map<String, Long>): List<Profile> =
        profiles.sortedWith(
            compareBy<Profile> {
                val ms = results[it.id]
                if (ms == null || ms < 0) Long.MAX_VALUE else ms
            }
        )

    /** v2rayNG-style masked address: first label hidden, port visible. */
    fun maskedAddress(p: Profile): String {
        val host = p.address
        val masked = when {
            host.contains(':') -> "***" // IPv6 literal
            host.all { it.isDigit() || it == '.' } -> // IPv4: hide first octet
                "***." + host.split('.').drop(1).joinToString(".").ifBlank { "***" }
            host.contains('.') -> "***." + host.substringAfter('.')
            else -> "***"
        }
        return "$masked : ${p.port}"
    }

    /** Orange protocol label like v2rayNG: SHADOWSOCKS, VLESS / reality… */
    fun protocolLabel(p: Profile): String {
        val parts = mutableListOf(p.protocol.name)
        if (p.network != "tcp") parts += p.network
        if (p.security != "none") parts += p.security
        return parts.joinToString(" / ")
    }
}
