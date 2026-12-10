package com.twinbuzz.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import java.util.UUID

object Prefs {
    const val DEFAULT_SERVER = "https://ntfy.sh"
    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        if (!::sp.isInitialized) sp = ctx.applicationContext.getSharedPreferences("twinbuzz", Context.MODE_PRIVATE)
    }

    var code: String?
        get() = sp.getString("code", null)
        set(v) = sp.edit().putString("code", v).apply()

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
}
