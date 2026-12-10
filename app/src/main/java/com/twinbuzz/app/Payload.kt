package com.twinbuzz.app

import org.json.JSONArray
import org.json.JSONObject

/** One button of the original notification (Reply, Mark as read, Archive…). */
data class Act(val title: String, val input: Boolean, val label: String)

/**
 * What travels (encrypted) between the phones.
 * type: n = notification, t = test, i = app icon, h = hello (joined), ha = hello answer,
 *       a = run an action on the original, r = result of that action,
 *       j = join my group (code), rk = new group code (key = removed device), rm = you were removed, lv = leaving
 * to:   device id this message is for; empty = everyone in the group
 * skip: devices the sender has switched off; they ignore its notifications (n, t)
 */
data class Payload(
    val type: String,
    val from: String,
    val deviceName: String,
    val pkg: String = "",
    val appLabel: String = "",
    val title: String = "",
    val text: String = "",
    val key: String = "",
    val time: Long = System.currentTimeMillis(),
    val actions: List<Act> = emptyList(),
    val idx: Int = -1,
    val reply: String = "",
    val ok: Boolean = true,
    val icon: String = "",
    val to: String = "",
    val kind: String = "",
    val code: String = "",
    val skip: List<String> = emptyList(),
) {
    /** False when the sender switched [deviceId] off for notifications. */
    fun isFor(deviceId: String): Boolean =
        (to.isEmpty() || to == deviceId) && !((type == "n" || type == "t") && deviceId in skip)

    /** ntfy turns messages over 4096 bytes into attachments, so keep the encrypted body well under that. */
    fun toJson(maxBytes: Int = 2800): String {
        val t = title.take(300)
        var body = text.take(4000)
        while (true) {
            val o = JSONObject()
                .put("v", 2).put("type", type).put("from", from).put("dev", deviceName)
                .put("time", time)
            if (pkg.isNotEmpty()) o.put("pkg", pkg)
            if (appLabel.isNotEmpty()) o.put("app", appLabel)
            if (t.isNotEmpty()) o.put("title", t)
            if (body.isNotEmpty()) o.put("text", body)
            if (key.isNotEmpty()) o.put("key", key)
            if (actions.isNotEmpty()) {
                val arr = JSONArray()
                actions.forEach { arr.put(JSONObject().put("t", it.title).put("in", it.input).put("l", it.label)) }
                o.put("acts", arr)
            }
            if (idx >= 0) o.put("idx", idx)
            if (reply.isNotEmpty()) o.put("reply", reply.take(1000))
            if (!ok) o.put("ok", false)
            if (icon.isNotEmpty()) o.put("icon", icon)
            if (to.isNotEmpty()) o.put("to", to)
            if (kind.isNotEmpty()) o.put("kind", kind)
            if (code.isNotEmpty()) o.put("code", code)
            if (skip.isNotEmpty()) o.put("skip", JSONArray(skip))
            val json = o.toString()
            if (json.toByteArray(Charsets.UTF_8).size <= maxBytes || body.isEmpty()) return json
            body = body.take((body.length * 0.8).toInt()).trimEnd() + "…"
            if (body.length <= 1) body = ""
        }
    }

    companion object {
        fun fromJson(s: String): Payload? = try {
            val o = JSONObject(s)
            val acts = o.optJSONArray("acts")?.let { arr ->
                (0 until arr.length()).map { i ->
                    val a = arr.getJSONObject(i)
                    Act(a.optString("t"), a.optBoolean("in"), a.optString("l"))
                }
            } ?: emptyList()
            Payload(
                type = o.optString("type", "n"),
                from = o.getString("from"),
                deviceName = o.optString("dev", "Twin"),
                pkg = o.optString("pkg"),
                appLabel = o.optString("app"),
                title = o.optString("title"),
                text = o.optString("text"),
                key = o.optString("key"),
                time = o.optLong("time", System.currentTimeMillis()),
                actions = acts,
                idx = o.optInt("idx", -1),
                reply = o.optString("reply"),
                ok = o.optBoolean("ok", true),
                icon = o.optString("icon"),
                to = o.optString("to"),
                kind = o.optString("kind"),
                code = o.optString("code"),
                skip = o.optJSONArray("skip")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } } ?: emptyList(),
            )
        } catch (e: Exception) {
            null
        }
    }
}
