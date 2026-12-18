package com.example.domain

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class PinVerificationResult(
    val matched: Boolean,
    val needsMigration: Boolean = false
)

object SecurityUtils {

    private const val PIN_V2_PREFIX = "PBKDF2_V2."
    private const val PIN_PBKDF2_ITERATIONS = 150_000
    private const val PIN_SALT_BYTES = 16
    private const val PIN_HASH_BITS = 256
    private const val BACKUP_PBKDF2_ITERATIONS = 150_000

    /**
     * Hashes an app PIN using PBKDF2-HMAC-SHA256 with a cryptographically random 128-bit per-PIN salt
     * and 150,000 iterations.
     * Format: `PBKDF2_V2.<base64_salt>.<iterations>.<base64_derived_key>`
     */
    fun hashPin(pin: String): String {
        val salt = ByteArray(PIN_SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val derived = derivePbkdf2(pin, salt, PIN_PBKDF2_ITERATIONS, PIN_HASH_BITS)
        return try {
            "$PIN_V2_PREFIX${encodeB64(salt)}.$PIN_PBKDF2_ITERATIONS.${encodeB64(derived)}"
        } finally {
            derived.fill(0)
        }
    }

    /**
     * Legacy unsalted SHA-256 hash kept strictly for one-time backward-compatible verification
     * of existing users' PINs so they are transparently migrated to PBKDF2-HMAC-SHA256 upon login.
     */
    internal fun legacySha256PinHash(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(("xpm$pin").toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Constant-time PIN verification supporting both modern PBKDF2-HMAC-SHA256 hashes (`PBKDF2_V2.`)
     * and legacy 64-char hex SHA-256 hashes (signaling `needsMigration = true` on a legacy match).
     */
    fun verifyPin(pin: String, storedHash: String?): PinVerificationResult {
        if (storedHash.isNullOrBlank() || pin.isEmpty()) {
            return PinVerificationResult(matched = false, needsMigration = false)
        }
        val trimmed = storedHash.trim()
        if (trimmed.startsWith(PIN_V2_PREFIX)) {
            val parts = trimmed.removePrefix(PIN_V2_PREFIX).split(".")
            if (parts.size != 3) return PinVerificationResult(matched = false, needsMigration = false)
            return try {
                val salt = decodeB64(parts[0])
                val iterations = parts[1].toIntOrNull() ?: return PinVerificationResult(false, false)
                if (iterations < 10_000 || salt.size < 8) return PinVerificationResult(false, false)
                val expected = decodeB64(parts[2])
                val actual = derivePbkdf2(pin, salt, iterations, expected.size * 8)
                try {
                    val matched = MessageDigest.isEqual(expected, actual)
                    PinVerificationResult(
                        matched = matched,
                        needsMigration = matched && iterations < PIN_PBKDF2_ITERATIONS
                    )
                } finally {
                    actual.fill(0)
                }
            } catch (_: Exception) {
                PinVerificationResult(matched = false, needsMigration = false)
            }
        }

        // Legacy 64-character hex SHA-256 format — constant-time byte comparison
        val legacyExpected = trimmed.toByteArray(Charsets.UTF_8)
        val legacyActual = legacySha256PinHash(pin).toByteArray(Charsets.UTF_8)
        val matched = MessageDigest.isEqual(legacyExpected, legacyActual)
        return PinVerificationResult(matched = matched, needsMigration = matched)
    }

    /**
     * Computes progressive temporary lockout duration in milliseconds after failed PIN attempts.
     * Never permanently locks out the user (capped at 5 minutes, and recovery reset is always available).
     */
    fun computePinLockoutDurationMs(failedAttempts: Int): Long = when {
        failedAttempts < 5 -> 0L
        failedAttempts < 8 -> 30_000L       // 30 seconds after 5–7 failures
        failedAttempts < 11 -> 120_000L     // 2 minutes after 8–10 failures
        else -> 300_000L                    // 5 minutes after 11+ failures
    }

    private fun derivePbkdf2(secret: String, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(secret.toCharArray(), salt, iterations, keyBits)
        return try {
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val keyBytes = derivePbkdf2(passphrase, salt, BACKUP_PBKDF2_ITERATIONS, 256)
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
        return "XPM1.${encodeB64(salt)}.${encodeB64(iv)}.${encodeB64(ciphertext)}"
    }

    fun decryptBackup(encryptedText: String, passphrase: String): String {
        val parts = encryptedText.trim().split(".")
        require(parts.size == 4 && parts[0] == "XPM1") { "Invalid backup format" }
        val salt = decodeB64(parts[1])
        val iv = decodeB64(parts[2])
        val ct = decodeB64(parts[3])
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(ct)
        return String(plain, Charsets.UTF_8)
    }

    internal fun encodeB64(bytes: ByteArray): String = try {
        Base64.encodeToString(bytes, Base64.NO_WRAP)
    } catch (_: Throwable) {
        pureKotlinBase64Encode(bytes)
    }

    internal fun decodeB64(text: String): ByteArray = try {
        Base64.decode(text, Base64.DEFAULT)
    } catch (_: Throwable) {
        pureKotlinBase64Decode(text)
    }

    private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    private fun pureKotlinBase64Encode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val sb = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(B64_ALPHABET[(triple ushr 18) and 0x3F])
            sb.append(B64_ALPHABET[(triple ushr 12) and 0x3F])
            sb.append(if (hasB1) B64_ALPHABET[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (hasB2) B64_ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    private fun pureKotlinBase64Decode(input: String): ByteArray {
        val clean = buildString(input.length) {
            for (ch in input) {
                if (!ch.isWhitespace()) append(ch)
            }
        }
        if (clean.isEmpty()) return ByteArray(0)
        require(clean.length % 4 == 0) { "Invalid Base64 length" }
        val padding = when {
            clean.endsWith("==") -> 2
            clean.endsWith("=") -> 1
            else -> 0
        }
        val outLen = (clean.length / 4) * 3 - padding
        val out = ByteArray(outLen)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = b64Val(clean[i])
            val c1 = b64Val(clean[i + 1])
            val c2 = if (clean[i + 2] == '=') 0 else b64Val(clean[i + 2])
            val c3 = if (clean[i + 3] == '=') 0 else b64Val(clean[i + 3])
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            if (outIdx < outLen) out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (outIdx < outLen) out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            if (outIdx < outLen) out[outIdx++] = (triple and 0xFF).toByte()
            i += 4
        }
        return out
    }

    private fun b64Val(ch: Char): Int = when (ch) {
        in 'A'..'Z' -> ch - 'A'
        in 'a'..'z' -> ch - 'a' + 26
        in '0'..'9' -> ch - '0' + 52
        '+', '-' -> 62
        '/', '_' -> 63
        else -> throw IllegalArgumentException("Invalid Base64 character: '$ch'")
    }

    fun computeBackupPayloadSha256(root: org.json.JSONObject): String {
        val canonical = canonicalizeJsonObject(root, excludeKey = "sha256Checksum")
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Returns:
     * - `true` when `sha256Checksum` is present and matches canonical payload SHA-256.
     * - `false` when `sha256Checksum` is present and does NOT match (tampered or corrupt).
     * - `null` for legacy v1 archives that do not carry a checksum field.
     */
    fun verifyBackupPayloadChecksum(root: org.json.JSONObject): Boolean? {
        if (!root.has("sha256Checksum") || root.isNull("sha256Checksum")) return null
        val stored = root.optString("sha256Checksum", "").trim().lowercase()
        if (stored.isEmpty()) return false
        val expected = computeBackupPayloadSha256(root)
        return MessageDigest.isEqual(stored.toByteArray(Charsets.UTF_8), expected.toByteArray(Charsets.UTF_8))
    }

    private fun canonicalizeJsonValue(value: Any?): String = when (value) {
        null, org.json.JSONObject.NULL -> "null"
        is org.json.JSONObject -> canonicalizeJsonObject(value)
        is org.json.JSONArray -> buildString {
            append('[')
            for (i in 0 until value.length()) {
                if (i > 0) append(',')
                append(canonicalizeJsonValue(value.opt(i)))
            }
            append(']')
        }
        is String -> org.json.JSONObject.quote(value)
        is Number -> {
            val d = value.toDouble()
            if (d % 1.0 == 0.0 && d in Long.MIN_VALUE.toDouble()..Long.MAX_VALUE.toDouble()) {
                value.toLong().toString()
            } else {
                d.toString()
            }
        }
        is Boolean -> value.toString()
        else -> org.json.JSONObject.quote(value.toString())
    }

    private fun canonicalizeJsonObject(obj: org.json.JSONObject, excludeKey: String? = null): String {
        val sortedKeys = buildList {
            val it = obj.keys()
            while (it.hasNext()) {
                val k = it.next()
                if (k != excludeKey) add(k)
            }
        }.sorted()
        return buildString {
            append('{')
            sortedKeys.forEachIndexed { idx, key ->
                if (idx > 0) append(',')
                append(org.json.JSONObject.quote(key))
                append(':')
                append(canonicalizeJsonValue(obj.opt(key)))
            }
            append('}')
        }
    }
}

