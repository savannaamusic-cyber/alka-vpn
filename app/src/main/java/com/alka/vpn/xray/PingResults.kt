package com.alka.vpn.xray

import org.json.JSONObject
import java.security.MessageDigest

/**
 * Persisted ping results for one profile: real delay + TCPing (ms, -1 =
 * failed, null = never tested), when each was measured, and the config
 * fingerprint they belong to. A result is only valid while the profile's
 * connection-relevant fields still match [fingerprint].
 */
data class PingEntry(
    val fingerprint: String,
    val realMs: Long? = null,
    val realAt: Long = 0L,
    val tcpMs: Long? = null,
    val tcpAt: Long = 0L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("fp", fingerprint)
        realMs?.let { put("real", it); put("realAt", realAt) }
        tcpMs?.let { put("tcp", it); put("tcpAt", tcpAt) }
    }

    companion object {
        fun fromJson(json: JSONObject): PingEntry? = runCatching {
            val fp = json.optString("fp")
            if (fp.isBlank()) return null
            PingEntry(
                fingerprint = fp,
                realMs = if (json.has("real")) json.optLong("real") else null,
                realAt = json.optLong("realAt", 0L),
                tcpMs = if (json.has("tcp")) json.optLong("tcp") else null,
                tcpAt = json.optLong("tcpAt", 0L)
            )
        }.getOrNull()
    }
}

/**
 * Pure encode/decode + invalidation rules for persisted ping results,
 * keyed by stable profile id. Unit-testable without Android.
 */
object PingResults {

    /** Hash of everything that affects the connection (name/group ignored). */
    fun fingerprint(p: Profile): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(ProfileTools.dedupeKey(p).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun encode(results: Map<String, PingEntry>): String {
        val root = JSONObject()
        results.forEach { (id, entry) -> root.put(id, entry.toJson()) }
        return root.toString()
    }

    fun decode(raw: String?): Map<String, PingEntry> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val out = mutableMapOf<String, PingEntry>()
            root.keys().forEach { id ->
                root.optJSONObject(id)?.let { json ->
                    PingEntry.fromJson(json)?.let { out[id] = it }
                }
            }
            out
        }.getOrDefault(emptyMap())
    }

    /**
     * Keep only results whose profile still exists and whose config is
     * unchanged since the test (edited/replaced configs lose stale pings).
     */
    fun prune(
        results: Map<String, PingEntry>,
        profiles: List<Profile>
    ): Map<String, PingEntry> {
        val byId = profiles.associateBy { it.id }
        return results.filter { (id, entry) ->
            val profile = byId[id] ?: return@filter false
            entry.fingerprint == fingerprint(profile)
        }
    }

    /**
     * Subscription refresh replaces profiles with fresh ids. Carry a ping
     * over to the new profile only when the config itself is identical
     * (same fingerprint, consumed once per old entry); changed or removed
     * configs drop their old results.
     */
    fun carryOver(
        results: Map<String, PingEntry>,
        oldProfiles: List<Profile>,
        newProfiles: List<Profile>
    ): Map<String, PingEntry> {
        val pool = oldProfiles.mapNotNull { old ->
            results[old.id]?.takeIf { it.fingerprint == fingerprint(old) }
        }.toMutableList()
        val carried = mutableMapOf<String, PingEntry>()
        newProfiles.forEach { fresh ->
            val fp = fingerprint(fresh)
            val idx = pool.indexOfFirst { it.fingerprint == fp }
            if (idx >= 0) carried[fresh.id] = pool.removeAt(idx)
        }
        return carried
    }

    /**
     * Profiles whose last stored real-delay test failed (realMs < 0).
     * Untested profiles (no entry / no real result) and stale entries
     * (config edited since the test) are never included.
     */
    fun invalidProfiles(
        profiles: List<Profile>,
        results: Map<String, PingEntry>
    ): List<Profile> = profiles.filter { profile ->
        val entry = results[profile.id] ?: return@filter false
        entry.fingerprint == fingerprint(profile) &&
            entry.realMs != null && entry.realMs < 0
    }

    fun withReal(
        results: Map<String, PingEntry>,
        profile: Profile,
        ms: Long,
        at: Long
    ): Map<String, PingEntry> {
        val fp = fingerprint(profile)
        val prev = results[profile.id]?.takeIf { it.fingerprint == fp }
        return results + (profile.id to PingEntry(
            fingerprint = fp, realMs = ms, realAt = at,
            tcpMs = prev?.tcpMs, tcpAt = prev?.tcpAt ?: 0L
        ))
    }

    fun withTcp(
        results: Map<String, PingEntry>,
        profile: Profile,
        ms: Long,
        at: Long
    ): Map<String, PingEntry> {
        val fp = fingerprint(profile)
        val prev = results[profile.id]?.takeIf { it.fingerprint == fp }
        return results + (profile.id to PingEntry(
            fingerprint = fp, realMs = prev?.realMs, realAt = prev?.realAt ?: 0L,
            tcpMs = ms, tcpAt = at
        ))
    }
}
