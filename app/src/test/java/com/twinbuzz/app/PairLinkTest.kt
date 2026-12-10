package com.twinbuzz.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairLinkTest {
    @Test fun roundTrip() {
        val link = PairLink.build("K7QM-X2PD-9WFA", "Galaxy A52 (Sara's)")
        assertEquals("K7QM-X2PD-9WFA" to "Galaxy A52 (Sara's)", PairLink.parse(link))
    }

    @Test fun missingNameFallsBack() {
        assertEquals("K7QM-X2PD-9WFA" to "Twin", PairLink.parse("twinbuzz:pair?c=K7QMX2PD9WFA"))
    }

    @Test fun rejectsForeignCodes() {
        assertNull(PairLink.parse("https://example.com"))
        assertNull(PairLink.parse("twinbuzz:pair?c=SHORT&n=x"))
        assertNull(PairLink.parse("twinbuzz:pair?n=x"))
    }
}
