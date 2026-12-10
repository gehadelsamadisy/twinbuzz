package com.twinbuzz.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairLinkTest {
    @Test fun roundTrip() {
        val link = PairLink.build("K7QM-X2PD-9WFA", "Galaxy A52 (Sara's)", "phone", "id-1", group = true)
        assertEquals(Link("K7QM-X2PD-9WFA", "Galaxy A52 (Sara's)", "phone", "id-1", true), PairLink.parse(link))
    }

    @Test fun minimalAndOlderCodesStillWork() {
        assertEquals(Link("K7QM-X2PD-9WFA", "Twin", "", "", false), PairLink.parse("twinbuzz:pair?c=K7QMX2PD9WFA"))
        assertEquals("Pixel 7", PairLink.parse("twinbuzz:pair?c=K7QMX2PD9WFA&n=Pixel%207")?.name)
    }

    @Test fun pcKind() {
        val l = PairLink.parse(PairLink.build("AAAA-BBBB-CCCC", "OFFICE-PC", "pc", "pc-id"))!!
        assertEquals("pc", l.kind)
        assertEquals(false, l.group)
    }

    @Test fun rejectsForeignCodes() {
        assertNull(PairLink.parse("https://example.com"))
        assertNull(PairLink.parse("twinbuzz:pair?c=SHORT&n=x"))
        assertNull(PairLink.parse("twinbuzz:pair?n=x"))
    }
}
