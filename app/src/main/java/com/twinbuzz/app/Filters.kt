package com.twinbuzz.app

object Filters {
    /** System noise that is off by default; the user can turn these on in "Choose apps". */
    val DEFAULT_MUTED = setOf("android", "com.android.systemui")

    fun shouldForward(
        pkg: String,
        ownPkg: String,
        ongoing: Boolean,
        groupSummary: Boolean,
        foregroundService: Boolean,
        title: String,
        text: String,
        muted: Set<String>,
    ): Boolean {
        if (pkg == ownPkg) return false          // never echo our own notifications (prevents loops)
        if (ongoing || foregroundService) return false  // music, downloads, calls in progress, "running" notices
        if (groupSummary) return false           // the "3 new messages" summary; the messages come separately
        if (title.isBlank() && text.isBlank()) return false
        if (pkg in muted) return false
        return true
    }
}

/** Drops re-posts of a notification whose content did not change (progress updates, silent refreshes). */
class Dedupe(private val maxEntries: Int = 300) {
    private val last = object : LinkedHashMap<String, Int>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?) = size > maxEntries
    }

    @Synchronized
    fun shouldSend(key: String, content: String): Boolean {
        val hash = content.hashCode()
        if (last[key] == hash) return false
        last[key] = hash
        return true
    }
}
