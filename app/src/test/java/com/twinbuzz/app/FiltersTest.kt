package com.twinbuzz.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FiltersTest {
    private fun fwd(
        pkg: String = "com.whatsapp",
        ongoing: Boolean = false,
        summary: Boolean = false,
        fgs: Boolean = false,
        title: String = "Ahmed",
        text: String = "hi",
        muted: Set<String> = Filters.DEFAULT_MUTED,
    ) = Filters.shouldForward(pkg, "com.twinbuzz.app", ongoing, summary, fgs, title, text, muted)

    @Test fun normalMessageIsForwarded() = assertTrue(fwd())
    @Test fun ownNotificationsAreNeverForwarded() = assertFalse(fwd(pkg = "com.twinbuzz.app"))
    @Test fun ongoingIsSkipped() = assertFalse(fwd(ongoing = true))
    @Test fun foregroundServiceIsSkipped() = assertFalse(fwd(fgs = true))
    @Test fun groupSummaryIsSkipped() = assertFalse(fwd(summary = true))
    @Test fun emptyIsSkipped() = assertFalse(fwd(title = " ", text = ""))
    @Test fun titleOnlyIsForwarded() = assertTrue(fwd(text = ""))
    @Test fun mutedAppIsSkipped() = assertFalse(fwd(muted = setOf("com.whatsapp")))
    @Test fun systemUiMutedByDefault() = assertFalse(fwd(pkg = "com.android.systemui"))

    @Test fun dedupeDropsUnchangedRepost() {
        val d = Dedupe()
        assertTrue(d.shouldSend("k1", "hello"))
        assertFalse(d.shouldSend("k1", "hello"))
        assertTrue(d.shouldSend("k1", "hello again"))
        assertTrue(d.shouldSend("k2", "hello"))
    }

    @Test fun dedupeForgetsOldestBeyondLimit() {
        val d = Dedupe(maxEntries = 2)
        d.shouldSend("a", "x"); d.shouldSend("b", "x"); d.shouldSend("c", "x")
        assertTrue("a was evicted, so it may send again", d.shouldSend("a", "x"))
    }
}
