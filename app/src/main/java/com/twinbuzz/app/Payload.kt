package com.twinbuzz.app

import org.json.JSONObject

/** What travels (encrypted) between the phones. */
data class Payload(
    val type: String,        // "n" = notification, "t" = test
    val from: String,        // sender deviceId; receivers ignore their own
    val deviceName: String,
    val pkg: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val key: String,
    val time: Long,
) {
    /** ntfy turns messages over 4096 bytes into attachments, so keep the encrypted body well under that. */
    fun toJson(maxBytes: Int = 2800): String {
        val t = title.take(300)
        var body = text.take(4000)
        while (true) {
            val json = JSONObject()
                .put("v", 1).put("type", type).put("from", from).put("dev", deviceName)
                .put("pkg", pkg).put("app", appLabel).put("title", t).put("text", body)
                .put("key", key).put("time", time)
                .toString()
            if (json.toByteArray(Charsets.UTF_8).size <= maxBytes || body.isEmpty()) return json
            body = body.take((body.length * 0.8).toInt()).trimEnd() + "…"
            if (body.length <= 1) body = ""
        }
    }

    companion object {
        fun fromJson(s: String): Payload? = try {
            val o = JSONObject(s)
            Payload(
                type = o.optString("type", "n"),
                from = o.getString("from"),
                deviceName = o.optString("dev", "other phone"),
                pkg = o.optString("pkg"),
                appLabel = o.optString("app"),
                title = o.optString("title"),
                text = o.optString("text"),
                key = o.optString("key"),
                time = o.optLong("time", System.currentTimeMillis()),
            )
        } catch (e: Exception) {
            null
        }
    }
}
