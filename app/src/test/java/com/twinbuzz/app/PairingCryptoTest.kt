package com.twinbuzz.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCryptoTest {
    @Test fun newCodeHasExpectedShape() {
        val code = Pairing.newCode()
        assertTrue(code, Regex("^[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$").matches(code))
        assertTrue(code.replace("-", "").all { it in Pairing.ALPHABET })
    }

    @Test fun normalizeAcceptsSloppyInput() {
        assertEquals("K7QM-X2PD-9WFA", Pairing.normalize(" k7qm x2pd-9wfa "))
        assertNull(Pairing.normalize("K7QM-X2PD"))
        assertNull(Pairing.normalize(""))
    }

    @Test fun topicIsStableAndUrlSafe() {
        val t = Pairing.topic("K7QM-X2PD-9WFA")
        assertEquals(t, Pairing.topic("K7QM-X2PD-9WFA"))
        assertNotEquals(t, Pairing.topic("K7QM-X2PD-9WFB"))
        assertEquals(32, t.length)
        assertTrue(Regex("^[a-z0-9]+$").matches(t))
        assertTrue("topic must not contain the code", !t.contains("K7QM", ignoreCase = true))
    }

    @Test fun keyIs32BytesAndDeterministic() {
        val k1 = Pairing.key("AAAA-BBBB-CCCC")
        assertEquals(32, k1.size)
        assertTrue(k1.contentEquals(Pairing.key("AAAA-BBBB-CCCC")))
        assertTrue(!k1.contentEquals(Pairing.key("AAAA-BBBB-CCCD")))
    }

    /** Same values are asserted by the Windows tests (windows/Twinbuzz.Tests), so both sides speak the same channel. */
    @Test fun sharedVectorMatchesWindows() {
        assertEquals("tb9043147b11638488b224e88f993060", Pairing.topic("K7QM-X2PD-9WFA"))
        assertEquals(
            "16459c3c931bbfbbaa03c1a0b095a5a1bfd3615b6ddcc50066ea308e121e9580",
            Pairing.key("K7QM-X2PD-9WFA").joinToString("") { "%02x".format(it) }
        )
    }

    @Test fun encryptDecryptRoundTrip() {
        val key = Pairing.key("K7QM-X2PD-9WFA")
        val msg = "WhatsApp · Ahmed: مرحبا 👋"
        val enc = Crypto.encrypt(key, msg)
        assertTrue(!enc.contains("Ahmed"))
        assertEquals(msg, Crypto.decrypt(key, enc))
        assertNotEquals("same plaintext must encrypt differently", enc, Crypto.encrypt(key, msg))
    }

    @Test fun decryptRejectsWrongKeyAndGarbage() {
        val enc = Crypto.encrypt(Pairing.key("K7QM-X2PD-9WFA"), "secret")
        assertNull(Crypto.decrypt(Pairing.key("K7QM-X2PD-9WFB"), enc))
        assertNull(Crypto.decrypt(Pairing.key("K7QM-X2PD-9WFA"), "not base64 !!"))
        assertNull(Crypto.decrypt(Pairing.key("K7QM-X2PD-9WFA"), "aGVsbG8="))
        val tampered = enc.substring(0, enc.length - 4) + (if (enc.endsWith("AAAA")) "BBBB" else "AAAA")
        assertNull(Crypto.decrypt(Pairing.key("K7QM-X2PD-9WFA"), tampered))
    }
}
