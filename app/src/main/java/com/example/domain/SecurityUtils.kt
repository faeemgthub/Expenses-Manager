package com.example.domain

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object SecurityUtils {

    fun hashPin(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(("xpm$pin").toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, 150_000, 256)
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    /** Produces XPM1.<base64_salt>.<base64_iv>.<base64_ciphertext> compatible with the web Expense Manager. */
    fun encryptBackup(plainJson: String, passphrase: String): String {
        val random = SecureRandom()
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        val b64Salt = Base64.encodeToString(salt, Base64.NO_WRAP)
        val b64Iv = Base64.encodeToString(iv, Base64.NO_WRAP)
        val b64Ct = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "XPM1.$b64Salt.$b64Iv.$b64Ct"
    }

    fun decryptBackup(encryptedText: String, passphrase: String): String {
        val parts = encryptedText.trim().split(".")
        require(parts.size == 4 && parts[0] == "XPM1") { "Invalid backup format" }
        val salt = Base64.decode(parts[1], Base64.DEFAULT)
        val iv = Base64.decode(parts[2], Base64.DEFAULT)
        val ct = Base64.decode(parts[3], Base64.DEFAULT)
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(ct)
        return String(plain, Charsets.UTF_8)
    }
}
