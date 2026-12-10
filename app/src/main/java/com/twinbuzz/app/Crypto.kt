package com.twinbuzz.app

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** AES-256-GCM. Output = base64(12-byte IV + ciphertext + tag). */
object Crypto {
    private val random = SecureRandom()

    fun encrypt(key: ByteArray, plain: String): String {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(iv + ct)
    }

    /** Returns null for wrong key, tampered or non-Twinbuzz data. */
    fun decrypt(key: ByteArray, encoded: String): String? = try {
        val all = Base64.getDecoder().decode(encoded.trim())
        if (all.size < 12 + 16) null else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, all, 0, 12))
            String(cipher.doFinal(all, 12, all.size - 12), Charsets.UTF_8)
        }
    } catch (e: Exception) {
        null
    }
}
