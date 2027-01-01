package com.alka.vpn.xray

import org.json.JSONObject
import java.security.MessageDigest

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

object PingResults {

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
