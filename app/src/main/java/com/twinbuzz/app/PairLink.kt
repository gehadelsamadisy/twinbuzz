package com.twinbuzz.app

import java.net.URLDecoder
import java.net.URLEncoder

/** What the QR code holds: "twinbuzz:pair?c=K7QMX2PD9WFA&n=Pixel%207". */
object PairLink {
    private const val PREFIX = "twinbuzz:pair?"

    fun build(code: String, name: String): String =
        PREFIX + "c=" + code.replace("-", "") + "&n=" + URLEncoder.encode(name, "UTF-8")

    /** Returns (code, twin name) or null if this isn't a Twinbuzz QR. */
    fun parse(text: String): Pair<String, String>? {
        val t = text.trim()
        if (!t.startsWith(PREFIX)) return null
        val params = t.removePrefix(PREFIX).split("&").mapNotNull {
            val i = it.indexOf('=')
            if (i <= 0) null else it.substring(0, i) to URLDecoder.decode(it.substring(i + 1), "UTF-8")
        }.toMap()
        val code = Pairing.normalize(params["c"] ?: return null) ?: return null
        val name = params["n"]?.takeIf { it.isNotBlank() } ?: "Twin"
        return code to name
    }
}
