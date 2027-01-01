package com.alka.vpn.xray

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Subscription(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("url", url)
    }
    companion object {
        fun fromJson(json: JSONObject): Subscription? = runCatching {
            Subscription(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = json.optString("name", "اشتراک"),
                url = json.optString("url")
            )
        }.getOrNull()
    }
}

/** Persisted Xray profiles + subscriptions (user-supplied only, no bundled servers). */
class ProfileStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("alka_profiles", Context.MODE_PRIVATE)

    private val _profiles = MutableStateFlow(loadProfiles())
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()

    private val _subscriptions = MutableStateFlow(loadSubscriptions())
    val subscriptions: StateFlow<List<Subscription>> = _subscriptions.asStateFlow()

    private val _selectedId = MutableStateFlow(prefs.getString("selectedId", null))
    val selectedId: StateFlow<String?> = _selectedId.asStateFlow()

    /**
     * Persisted real-delay + TCPing results per profile id. Loaded from
     * prefs and pruned against current profiles, so pings survive app
     * restarts but never outlive an edited/deleted config.
     */
    private val _pingResults = MutableStateFlow(
        PingResults.prune(
            PingResults.decode(prefs.getString("pingResults", null)),
            _profiles.value
        )
    )
    val pingResults: StateFlow<Map<String, PingEntry>> = _pingResults.asStateFlow()

    fun recordRealPing(profile: Profile, ms: Long, at: Long = System.currentTimeMillis()) {
        savePingResults(PingResults.withReal(_pingResults.value, profile, ms, at))
    }

    fun recordTcpPing(profile: Profile, ms: Long, at: Long = System.currentTimeMillis()) {
        savePingResults(PingResults.withTcp(_pingResults.value, profile, ms, at))
    }

    private fun savePingResults(results: Map<String, PingEntry>) {
        _pingResults.value = results
        prefs.edit().putString("pingResults", PingResults.encode(results)).apply()
    }

    /** Drop pings for profiles that no longer exist or whose config changed. */
    private fun prunePingResults() {
        val pruned = PingResults.prune(_pingResults.value, _profiles.value)
        if (pruned != _pingResults.value) savePingResults(pruned)
    }

    /** Strictly the user-selected profile; null means "no config" (-> Tor auto). */
    fun selected(): Profile? = _profiles.value.firstOrNull { it.id == _selectedId.value }

    fun select(id: String) {
        _selectedId.value = id
        prefs.edit().putString("selectedId", id).apply()
    }

    fun addAll(newProfiles: List<Profile>): Int {
        if (newProfiles.isEmpty()) return 0
        val merged = _profiles.value + newProfiles
        saveProfiles(merged)
        if (_selectedId.value == null) select(newProfiles.first().id)
        return newProfiles.size
    }

    fun replaceSubscriptionProfiles(subscriptionId: String, newProfiles: List<Profile>) {
        val oldSubProfiles = _profiles.value.filter { it.subscriptionId == subscriptionId }
        val kept = _profiles.value.filter { it.subscriptionId != subscriptionId }
        saveProfiles(kept + newProfiles)
        // Identical configs keep their ping under the fresh id; changed or
        // removed configs lose the stale result.
        val carried = PingResults.carryOver(_pingResults.value, oldSubProfiles, newProfiles)
        savePingResults(
            PingResults.prune(_pingResults.value - oldSubProfiles.map { it.id }.toSet(), kept) +
                carried
        )
        if (selected() == null && newProfiles.isNotEmpty()) select(newProfiles.first().id)
        else if (selected() == null) {
            _selectedId.value = null
            prefs.edit().putString("selectedId", null).apply()
        }
    }

    fun update(profile: Profile) {
        saveProfiles(_profiles.value.map { if (it.id == profile.id) profile else it })
        // Editing connection fields invalidates the old ping; a rename keeps it.
        prunePingResults()
    }

    fun deleteAll() {
        saveProfiles(emptyList())
        savePingResults(emptyMap())
        _selectedId.value = null
        prefs.edit().putString("selectedId", null).apply()
    }

    fun delete(id: String) = deleteMany(setOf(id))

    /** Bulk delete (group tools); selection moves to the first remaining. */
    fun deleteMany(ids: Set<String>) {
        if (ids.isEmpty()) return
        saveProfiles(_profiles.value.filter { it.id !in ids })
        savePingResults(_pingResults.value - ids)
        if (_selectedId.value in ids || selected() == null) {
            val next = _profiles.value.firstOrNull()
            _selectedId.value = next?.id
            prefs.edit().putString("selectedId", next?.id).apply()
        }
    }

    fun addSubscription(subscription: Subscription) {
        val next = _subscriptions.value + subscription
        _subscriptions.value = next
        saveSubscriptions(next)
    }

    fun deleteSubscription(id: String) {
        val next = _subscriptions.value.filter { it.id != id }
        _subscriptions.value = next
        saveSubscriptions(next)
        saveProfiles(_profiles.value.filter { it.subscriptionId != id })
        prunePingResults()
        if (selected() == null) {
            val next = _profiles.value.firstOrNull()
            _selectedId.value = next?.id
            prefs.edit().putString("selectedId", next?.id).apply()
        }
    }

    private fun loadProfiles(): List<Profile> = runCatching {
        val array = JSONArray(prefs.getString("profiles", "[]"))
        (0 until array.length()).mapNotNull { Profile.fromJson(array.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun loadSubscriptions(): List<Subscription> = runCatching {
        val array = JSONArray(prefs.getString("subscriptions", "[]"))
        (0 until array.length()).mapNotNull { Subscription.fromJson(array.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun saveProfiles(list: List<Profile>) {
        _profiles.value = list
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        prefs.edit().putString("profiles", array.toString()).apply()
    }

    private fun saveSubscriptions(list: List<Subscription>) {
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        prefs.edit().putString("subscriptions", array.toString()).apply()
    }
}
