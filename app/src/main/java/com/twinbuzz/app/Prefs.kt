package com.twinbuzz.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import org.json.JSONObject
import java.util.UUID

/** Another device in the group. kind = "phone" or "pc". */
data class Device(val id: String, val name: String, val kind: String, val seen: Long)

object Prefs {
    const val DEFAULT_SERVER = "https://ntfy.sh"
    const val KIND = "phone"
    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        if (!::sp.isInitialized) sp = ctx.applicationContext.getSharedPreferences("twinbuzz", Context.MODE_PRIVATE)
    }

    var code: String?
        get() = sp.getString("code", null)
        set(v) = sp.edit().putString("code", v).apply()

    // ---- devices in the group (everyone except this phone) ----

    fun devices(): List<Device> {
        val raw = sp.getString("devices", null) ?: return emptyList()
        return try {
            val o = JSONObject(raw)
            o.keys().asSequence().map { id ->
                val d = o.getJSONObject(id)
                Device(id, d.optString("n", "Device"), d.optString("k", "phone"), d.optLong("s", 0))
            }.sortedWith(compareBy({ it.kind != "phone" }, { it.name.lowercase() })).toList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveDevices(list: Collection<Device>) {
        val o = JSONObject()
        list.forEach { o.put(it.id, JSONObject().put("n", it.name).put("k", it.kind).put("s", it.seen)) }
        sp.edit().putString("devices", o.toString()).apply()
    }

    /** Adds or refreshes a device. Returns true if it was new. Writes at most once a minute per device. */
    @Synchronized
    fun upsertDevice(id: String, name: String, kind: String): Boolean {
        if (id == deviceId) return false
        val now = System.currentTimeMillis()
        val all = devices().associateBy { it.id }.toMutableMap()
        val old = all[id]
        val k = kind.ifEmpty { old?.kind ?: "phone" }
        if (old != null && old.name == name && old.kind == k && now - old.seen < 60_000) return false
        all[id] = Device(id, name, k, now)
        saveDevices(all.values)
        if (old == null) sp.edit().remove("twin_name").apply() // placeholder no longer needed
        return old == null
    }

    @Synchronized
    fun removeDevice(id: String) {
        saveDevices(devices().filter { it.id != id })
        skipDevices = skipDevices - id
    }

    /** Devices this phone does not send its notifications to (switched off on the Devices screen). */
    var skipDevices: Set<String>
        get() = sp.getStringSet("skip_devices", null)?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("skip_devices", HashSet(v)).apply()

    fun sendsTo(id: String) = id !in skipDevices
    fun setSendsTo(id: String, on: Boolean) {
        skipDevices = if (on) skipDevices - id else skipDevices + id
    }

    /**
     * Display name of the other side: "Galaxy A52", "Galaxy A52 + 2", or the name from the QR while
     * waiting for its hello. Null = nobody confirmed yet.
     */
    val twinName: String?
        get() {
            val d = devices()
            if (d.isEmpty()) return sp.getString("twin_name", null)
            return if (d.size == 1) d[0].name else d[0].name + " + " + (d.size - 1)
        }

    val hasDevices: Boolean get() = devices().isNotEmpty()

    // ---- misc state ----

    /** Unix seconds when the current pairing started; first connection fetches messages from then on. */
    var pairedAt: Long
        get() = sp.getLong("paired_at", 0L)
        set(v) = sp.edit().putLong("paired_at", v).apply()

    var lastBuzzAt: Long
        get() = sp.getLong("last_buzz_at", 0L)
        set(v) = sp.edit().putLong("last_buzz_at", v).apply()

    var enabled: Boolean
        get() = sp.getBoolean("enabled", true)
        set(v) = sp.edit().putBoolean("enabled", v).apply()

    val deviceId: String
        @Synchronized get() {
            sp.getString("device_id", null)?.let { return it }
            val id = UUID.randomUUID().toString()
            sp.edit().putString("device_id", id).apply()
            return id
        }

    var deviceName: String
        get() = sp.getString("device_name", null) ?: Build.MODEL
        set(v) = sp.edit().putString("device_name", v).apply()

    var serverUrl: String
        get() = sp.getString("server_url", null) ?: DEFAULT_SERVER
        set(v) = sp.edit().putString("server_url", v).apply()

    /** Last ntfy message id received, so a reconnect fetches what was missed. */
    var lastMsgId: String?
        get() = sp.getString("last_msg_id", null)
        set(v) = sp.edit().putString("last_msg_id", v).apply()

    var mutedApps: Set<String>
        get() = sp.getStringSet("muted", null)?.toSet() ?: Filters.DEFAULT_MUTED
        set(v) = sp.edit().putStringSet("muted", HashSet(v)).apply()

    val seenApps: Set<String>
        get() = sp.getStringSet("seen", null)?.toSet() ?: emptySet()

    fun addSeenApp(pkg: String) {
        val s = seenApps
        if (pkg !in s) sp.edit().putStringSet("seen", HashSet(s + pkg)).apply()
    }

    /** Apps whose icon the group already has (reset on every new pairing). */
    fun iconSent(pkg: String) = pkg in (sp.getStringSet("icons_sent", null) ?: emptySet())
    fun markIconSent(pkg: String) {
        val s = sp.getStringSet("icons_sent", null)?.toSet() ?: emptySet()
        sp.edit().putStringSet("icons_sent", HashSet(s + pkg)).apply()
    }

    /** Start a fresh group with [newCode]. [twin] is a placeholder name (from a QR) until its hello arrives. */
    fun pair(newCode: String, twin: String?) {
        sp.edit()
            .putString("code", newCode)
            .putString("twin_name", twin)
            .putLong("paired_at", System.currentTimeMillis() / 1000 - 5)
            .remove("devices")
            .remove("last_msg_id")
            .remove("skip_devices")
            .remove("icons_sent")
            .apply()
    }

    /** Same group, new code (after removing a device). Keeps the device list. */
    fun rekey(newCode: String) {
        sp.edit()
            .putString("code", newCode)
            .putLong("paired_at", System.currentTimeMillis() / 1000 - 5)
            .remove("last_msg_id")
            .remove("icons_sent")
            .apply()
    }

    fun unpair() {
        sp.edit().remove("code").remove("twin_name").remove("devices").remove("skip_devices").remove("last_msg_id")
            .remove("icons_sent").remove("paired_at").remove("last_buzz_at").apply()
    }
}
