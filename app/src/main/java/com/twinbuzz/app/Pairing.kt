package com.twinbuzz.app

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * A pair code like "K7QM-X2PD-9WFA" is the only shared secret between the phones.
 * From it we derive the ntfy topic (so the code itself never leaves the phone)
 * and the AES key used to encrypt every message.
 */
object Pairing {
    /** No 0/O/1/I so codes are easy to read and type. 32 symbols = 5 bits each, 60 bits total. */
    const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val LENGTH = 12
    private val SALT = "twinbuzz-key-v1".toByteArray()
    private const val ITERATIONS = 100_000

    fun newCode(random: SecureRandom = SecureRandom()): String {
        val raw = buildString { repeat(LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }
        return format(raw)
    }

    /** Accepts any casing, spaces or dashes; returns the canonical code or null if invalid. */
    fun normalize(input: String): String? {
        val raw = input.uppercase().filter { it in ALPHABET }
        return if (raw.length == LENGTH) format(raw) else null
    }

    private fun format(raw: String) = raw.chunked(4).joinToString("-")

    /** ntfy topic: letters/digits only, 32 chars. */
    fun topic(code: String): String = "tb" + sha256Hex("twinbuzz-topic:$code").take(30)

    @Volatile private var cachedKey: Pair<String, ByteArray>? = null

    /** 32-byte AES key. Slow on purpose (PBKDF2), so it is cached per code. */
    fun key(code: String): ByteArray {
        cachedKey?.let { if (it.first == code) return it.second }
        val spec = PBEKeySpec(code.toCharArray(), SALT, ITERATIONS, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        cachedKey = code to key
        return key
    }

    private fun sha256Hex(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
            .joinToString("") { "%02x".format(it) }
}
