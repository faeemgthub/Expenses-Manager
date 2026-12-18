package com.example.domain

import com.example.vault.pdf.PdfPasswordEncryptor
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated export encryption helper:
 * - CSV / Excel exports: PBKDF2-HMAC-SHA256 (150,000 iterations) + AES-256-GCM (`EXPENSE_ENC_EXP_V1.`).
 * - PDF statements: delegates to ISO 32000-2 V=5 R=6 (AES-256) [PdfPasswordEncryptor].
 */
object ExportEncryptionManager {

    const val PREFIX_V1 = "EXPENSE_ENC_EXP_V1"
    const val MIN_PASSWORD_LENGTH = 8
    private const val PBKDF2_ITERATIONS = 150_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    private val secureRandom = SecureRandom()

    fun isEncryptedTextExport(payload: String): Boolean =
        payload.trimStart().startsWith("$PREFIX_V1.")

    fun encryptTextExport(plainText: String, password: String): String {
        val cleanPwd = password.trim()
        require(cleanPwd.length >= MIN_PASSWORD_LENGTH) {
            "Export passphrase must be at least $MIN_PASSWORD_LENGTH characters."
        }
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val keyBytes = derivePbkdf2(cleanPwd, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            val ciphertext = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            "$PREFIX_V1.${SecurityUtils.encodeB64(salt)}.${SecurityUtils.encodeB64(iv)}.${SecurityUtils.encodeB64(ciphertext)}"
        } finally {
            keyBytes.fill(0)
        }
    }

    fun decryptTextExport(encryptedPayload: String, password: String): String {
        val parts = encryptedPayload.trim().split(".")
        require(parts.size == 4 && parts[0] == PREFIX_V1) { "Unsupported encrypted export format." }
        val cleanPwd = password.trim()
        require(cleanPwd.isNotEmpty()) { "Passphrase is required to decrypt export." }
        val salt = SecurityUtils.decodeB64(parts[1])
        val iv = SecurityUtils.decodeB64(parts[2])
        val ciphertext = SecurityUtils.decodeB64(parts[3])
        require(salt.size >= 8 && iv.size == IV_BYTES && ciphertext.isNotEmpty()) {
            "Corrupted encrypted export envelope."
        }
        val keyBytes = derivePbkdf2(cleanPwd, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(ciphertext)
            String(plainBytes, Charsets.UTF_8)
        } finally {
            keyBytes.fill(0)
        }
    }

    fun encryptPdfExport(plainPdfBytes: ByteArray, password: String): ByteArray {
        return PdfPasswordEncryptor.encryptPdf(plainPdfBytes, password)
    }

    private fun derivePbkdf2(password: String, salt: ByteArray): ByteArray {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        return try {
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
