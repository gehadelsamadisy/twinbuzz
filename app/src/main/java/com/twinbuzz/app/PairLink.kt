package com.twinbuzz.app

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * What a pairing QR holds: "twinbuzz:pair?c=K7QMX2PD9WFA&n=Pixel%207&k=phone&i=<device id>&g=1".
 * g=1: the code belongs to an existing group (scan to join it).
 * g=0: a device on its own (if the scanner already has a group, it brings this device in).
 */
data class Link(val code: String, val name: String, val kind: String, val id: String, val group: Boolean)

object PairLink {
    private const val PREFIX = "twinbuzz:pair?"

    fun build(code: String, name: String, kind: String = "", id: String = "", group: Boolean = false): String {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        val sb = StringBuilder(PREFIX).append("c=").append(code.replace("-", "")).append("&n=").append(enc(name))
        if (kind.isNotEmpty()) sb.append("&k=").append(enc(kind))
        if (id.isNotEmpty()) sb.append("&i=").append(enc(id))
        if (group) sb.append("&g=1")
        return sb.toString()
    }

    /** Null if this isn't a Twinbuzz QR. */
    fun parse(text: String): Link? {
        val t = text.trim()
        if (!t.startsWith(PREFIX)) return null
        val params = t.removePrefix(PREFIX).split("&").mapNotNull {
            val i = it.indexOf('=')
            if (i <= 0) null else it.substring(0, i) to URLDecoder.decode(it.substring(i + 1), "UTF-8")
        }.toMap()
        val code = Pairing.normalize(params["c"] ?: return null) ?: return null
        val name = params["n"]?.takeIf { it.isNotBlank() } ?: "Twin"
        return Link(code, name, params["k"].orEmpty(), params["i"].orEmpty(), params["g"] == "1")
    }
}
