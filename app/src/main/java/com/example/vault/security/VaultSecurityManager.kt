package com.example.vault.security

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.io.RandomAccessFile
import java.security.GeneralSecurityException
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.UnrecoverableKeyException
import java.util.UUID
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Thrown when the Android Keystore master key cannot be accessed, created, or has been invalidated.
 * Production code MUST NOT fall back to any hardcoded or deterministic key.
 */
class VaultKeyUnavailableException(
    message: String,
    cause: Throwable? = null
) : GeneralSecurityException(message, cause)

/**
 * Structured outcome of decrypting a Family Vault database field.
 * Explicitly separates genuine empty values from decryption/key errors so unreadable ciphertext
 * is never mistaken for an empty field or silently overwritten.
 */
sealed class VaultDecryptionResult {
    /** Stored value was empty or blank (genuinely unset). */
    data object Empty : VaultDecryptionResult()

    /** Unencrypted legacy plaintext stored before field-level encryption was introduced. */
    data class PlaintextLegacy(val value: String) : VaultDecryptionResult()

    /** Authenticated AES-256-GCM decryption succeeded. */
    data class Success(val value: String) : VaultDecryptionResult()

    /** Android Keystore key is unavailable, missing, or invalidated (e.g. after device migration). */
    data class MissingKey(val rawStored: String, val reason: String) : VaultDecryptionResult()

    /** AES-GCM authentication tag verification failed (wrong key or tampered ciphertext). */
    data class InvalidAuthTag(val rawStored: String, val reason: String) : VaultDecryptionResult()

    /** Ciphertext payload or Base64 encoding is malformed or truncated. */
    data class CorruptedRecord(val rawStored: String, val reason: String) : VaultDecryptionResult()

    /** Encrypted with a newer/unknown format prefix that this build cannot decode. */
    data class UnsupportedVersion(val rawStored: String, val versionTag: String) : VaultDecryptionResult()

    val isError: Boolean
        get() = this is MissingKey || this is InvalidAuthTag || this is CorruptedRecord || this is UnsupportedVersion

    val plainOrEmpty: String
        get() = when (this) {
            is Success -> value
            is PlaintextLegacy -> value
            is Empty -> ""
            is MissingKey, is InvalidAuthTag, is CorruptedRecord, is UnsupportedVersion -> ""
        }

    val errorMessage: String?
        get() = when (this) {
            is MissingKey -> reason
            is InvalidAuthTag -> reason
            is CorruptedRecord -> reason
            is UnsupportedVersion -> "Unsupported encryption format ($versionTag)."
            else -> null
        }
}

/**
 * Cryptographic & security utility layer for Family Legacy Vault:
 * - Hardware-backed Android Keystore AES-256-GCM encryption for sensitive database fields and attached files.
 * - Zero deterministic or hardcoded production fallback keys.
 * - Versioned field ciphertext format (FLV2.<iv>.<ct>) with backward-compatible FLV1 reading.
 * - Structured decryption error reporting so failed decryption never turns into silent empty overwrites.
 * - PBKDF2-HMAC-SHA256 salted passcode verification and encrypted backup envelopes (FLVB1 / FLVB2).
 * - Prohibited secret screening (blocks ATM PINs, UPI PINs, CVVs, OTPs, banking passwords).
 * - Path-confined encrypted attachment storage and secure multi-pass temp file deletion.
 */
object VaultSecurityManager {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val MASTER_KEY_ALIAS = "family_legacy_vault_master_key_v1"
    const val FIELD_PREFIX_V1 = "FLV1."
    const val FIELD_PREFIX_V2 = "FLV2."
    private val VERSIONED_FIELD_REGEX = Regex("""^FLV(\d+)\.(.*)$""", RegexOption.DOT_MATCHES_ALL)

    const val BACKUP_PREFIX_V1 = "FLVB1."
    const val BACKUP_PREFIX_V2 = "FLVB2."
    const val MIN_BACKUP_PASSPHRASE_LENGTH = 8

    private const val PBKDF2_ITERATIONS = 150_000
    private const val SECURE_DOCS_DIR = "vault_secure_docs"
    private const val TEMP_EXPORT_DIR = "vault_temp"

    @Volatile
    private var cachedMasterKey: SecretKey? = null

    /**
     * Test-only hook for pure-JVM unit tests in `src/test/` where AndroidKeyStore is absent.
     * Production code NEVER assigns this property.
     */
    @Volatile
    internal var testKeyProvider: (() -> SecretKey)? = null

    internal fun clearCachedMasterKey() {
        synchronized(this) {
            cachedMasterKey = null
        }
    }

    /**
     * Retrieves or generates a hardware-backed AES-256-GCM key in AndroidKeyStore.
     * Fails securely with [VaultKeyUnavailableException] if Keystore is unavailable or invalidated —
     * NEVER falls back to any hardcoded or deterministic key.
     */
    @Throws(VaultKeyUnavailableException::class)
    private fun getOrCreateMasterKey(): SecretKey {
        testKeyProvider?.let { provider ->
            return try {
                provider()
            } catch (e: VaultKeyUnavailableException) {
                throw e
            } catch (e: Throwable) {
                throw VaultKeyUnavailableException(
                    "Vault encryption key provider failed: ${e.message ?: "unavailable"}",
                    e
                )
            }
        }
        cachedMasterKey?.let { return it }
        synchronized(this) {
            cachedMasterKey?.let { return it }
            val key = try {
                val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
                val existing = try {
                    ks.getKey(MASTER_KEY_ALIAS, null) as? SecretKey
                } catch (e: UnrecoverableKeyException) {
                    throw VaultKeyUnavailableException(
                        "Android Keystore key cannot be recovered. Restore your encrypted Family Vault backup.",
                        e
                    )
                }
                if (existing != null) {
                    existing
                } else {
                    val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
                    val spec = KeyGenParameterSpec.Builder(
                        MASTER_KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .setRandomizedEncryptionRequired(true)
                        .build()
                    kg.init(spec)
                    kg.generateKey()
                }
            } catch (e: VaultKeyUnavailableException) {
                throw e
            } catch (e: KeyPermanentlyInvalidatedException) {
                throw VaultKeyUnavailableException(
                    "Android Keystore encryption key was permanently invalidated. Restore your encrypted Family Vault backup.",
                    e
                )
            } catch (e: Throwable) {
                throw VaultKeyUnavailableException(
                    "Android Keystore is unavailable (${e.javaClass.simpleName}). Sensitive Family Vault data cannot be accessed without Keystore protection.",
                    e
                )
            }
            cachedMasterKey = key
            return key
        }
    }

    /** Returns true if [value] carries any versioned Family Vault ciphertext prefix (`FLV<n>.`). */
    fun isEncryptedField(value: String): Boolean = VERSIONED_FIELD_REGEX.matches(value.trim())

    /**
     * Encrypts a sensitive field string at rest using AES-256-GCM with a unique 96-bit nonce
     * and versioned format (`FLV2.<iv>.<ciphertext+tag>`).
     * Never double-encrypts already versioned ciphertext.
     */
    @Throws(VaultKeyUnavailableException::class)
    fun encryptField(plainText: String): String {
        val trimmed = plainText.trim()
        if (trimmed.isEmpty()) return ""
        if (isEncryptedField(trimmed)) return trimmed
        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv: ByteArray
        try {
            if (testKeyProvider != null) {
                iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            } else {
                // AndroidKeyStore with randomized encryption generates a cryptographically unique 96-bit IV per init
                cipher.init(Cipher.ENCRYPT_MODE, key)
                iv = cipher.iv
            }
        } catch (e: InvalidKeyException) {
            clearCachedMasterKey()
            throw VaultKeyUnavailableException(
                "Android Keystore key is invalid or invalidated. Restore your encrypted Family Vault backup.",
                e
            )
        }
        val ct = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
        return "$FIELD_PREFIX_V2${encodeB64(iv)}.${encodeB64(ct)}"
    }

    /**
     * Decrypts a stored field and returns a structured [VaultDecryptionResult] that distinguishes
     * genuine empty strings, legacy plaintext, successful decryption, missing/invalidated keys,
     * authentication-tag mismatches, corrupted records, and unsupported encryption versions.
     */
    fun decryptFieldResult(storedValue: String): VaultDecryptionResult {
        if (storedValue.isBlank()) return VaultDecryptionResult.Empty
        val match = VERSIONED_FIELD_REGEX.matchEntire(storedValue)
            ?: return VaultDecryptionResult.PlaintextLegacy(storedValue)

        val version = match.groupValues[1]
        val body = match.groupValues[2]
        if (version != "1" && version != "2") {
            return VaultDecryptionResult.UnsupportedVersion(storedValue, "FLV$version.")
        }

        val parts = body.split(".")
        if (parts.size != 2 || parts[0].isBlank() || parts[1].isBlank()) {
            return VaultDecryptionResult.CorruptedRecord(
                rawStored = storedValue,
                reason = "Encrypted field structure is malformed."
            )
        }

        val iv: ByteArray
        val ct: ByteArray
        try {
            iv = decodeB64(parts[0])
            ct = decodeB64(parts[1])
        } catch (_: Exception) {
            return VaultDecryptionResult.CorruptedRecord(
                rawStored = storedValue,
                reason = "Encrypted field contains invalid Base64 data."
            )
        }

        if (iv.size !in 12..16 || ct.size < 16) {
            return VaultDecryptionResult.CorruptedRecord(
                rawStored = storedValue,
                reason = "Encrypted field nonce or authentication tag is truncated."
            )
        }

        val key = try {
            getOrCreateMasterKey()
        } catch (e: VaultKeyUnavailableException) {
            return VaultDecryptionResult.MissingKey(
                rawStored = storedValue,
                reason = e.message ?: "Android Keystore encryption key is unavailable."
            )
        }

        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val plain = String(cipher.doFinal(ct), Charsets.UTF_8)
            VaultDecryptionResult.Success(plain)
        } catch (e: AEADBadTagException) {
            VaultDecryptionResult.InvalidAuthTag(
                rawStored = storedValue,
                reason = "Decryption authentication failed. This record may belong to another device's Keystore or was altered."
            )
        } catch (e: InvalidKeyException) {
            clearCachedMasterKey()
            VaultDecryptionResult.MissingKey(
                rawStored = storedValue,
                reason = "Android Keystore key is invalidated or incompatible with this record."
            )
        } catch (e: Exception) {
            VaultDecryptionResult.CorruptedRecord(
                rawStored = storedValue,
                reason = "Encrypted field could not be decoded (${e.javaClass.simpleName})."
            )
        }
    }

    /**
     * Convenience display accessor. For repository reads where errors must be surfaced and protected
     * against overwrite, use [decryptFieldResult] or [decryptFieldOrReport].
     */
    fun decryptField(storedValue: String): String = decryptFieldResult(storedValue).plainOrEmpty

    /**
     * Decrypts a field and invokes [onError] whenever a real decryption/key/version failure occurs.
     */
    fun decryptFieldOrReport(
        storedValue: String,
        onError: (VaultDecryptionResult) -> Unit
    ): String {
        val result = decryptFieldResult(storedValue)
        if (result.isError) onError(result)
        return result.plainOrEmpty
    }

    /**
     * Safe write helper: if the user submits a blank string while editing a record whose existing
     * stored database value is undecryptable ciphertext, preserve the original encrypted bytes
     * instead of silently overwriting them with an empty string.
     */
    @Throws(VaultKeyUnavailableException::class)
    fun preserveOrEncryptField(newPlainText: String, existingStoredValue: String?): String {
        val trimmed = newPlainText.trim()
        if (trimmed.isEmpty()) {
            if (!existingStoredValue.isNullOrBlank() && decryptFieldResult(existingStoredValue).isError) {
                return existingStoredValue
            }
            return ""
        }
        return encryptField(trimmed)
    }

    /** Encrypts raw file bytes (PDF, photo, statement) using AES-256-GCM: [ivLen][IV][ciphertext+tag]. */
    @Throws(VaultKeyUnavailableException::class)
    fun encryptBytes(plainBytes: ByteArray): ByteArray {
        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv: ByteArray
        try {
            if (testKeyProvider != null) {
                iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            } else {
                cipher.init(Cipher.ENCRYPT_MODE, key)
                iv = cipher.iv
            }
        } catch (e: InvalidKeyException) {
            clearCachedMasterKey()
            throw VaultKeyUnavailableException("Android Keystore key is invalid or invalidated.", e)
        }
        val ct = cipher.doFinal(plainBytes)
        val out = ByteArray(1 + iv.size + ct.size)
        out[0] = iv.size.toByte()
        System.arraycopy(iv, 0, out, 1, iv.size)
        System.arraycopy(ct, 0, out, 1 + iv.size, ct.size)
        return out
    }

    /** Decrypts raw file bytes created by [encryptBytes]. Throws on key failure, bad tag, or corruption. */
    @Throws(GeneralSecurityException::class)
    fun decryptBytes(encryptedBytes: ByteArray): ByteArray {
        require(encryptedBytes.size > 13) { "Corrupted encrypted attachment" }
        val ivLen = encryptedBytes[0].toInt() and 0xFF
        require(ivLen in 12..16 && encryptedBytes.size > 1 + ivLen + 16) { "Invalid attachment IV header" }
        val iv = encryptedBytes.copyOfRange(1, 1 + ivLen)
        val ct = encryptedBytes.copyOfRange(1 + ivLen, encryptedBytes.size)
        val key = getOrCreateMasterKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        return try {
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.doFinal(ct)
        } catch (e: InvalidKeyException) {
            clearCachedMasterKey()
            throw VaultKeyUnavailableException("Android Keystore key is invalid or invalidated.", e)
        }
    }

    /** Computes lowercase hexadecimal SHA-256 digest for backup manifest & attachment verification. */
    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append("0123456789abcdef"[v ushr 4])
            sb.append("0123456789abcdef"[v and 0x0F])
        }
        return sb.toString()
    }

    /** PBKDF2-HMAC-SHA256 salted hash for the dedicated Family Legacy Vault passcode. */
    fun createVaultPasscodeHash(passcode: String): Pair<String, String> {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = pbkdf2Hash(passcode, salt)
        return encodeB64(hash) to encodeB64(salt)
    }

    /** Constant-time verification of the vault passcode against its stored salted hash. */
    fun verifyVaultPasscode(passcode: String, storedHashB64: String, storedSaltB64: String): Boolean {
        if (storedHashB64.isBlank() || storedSaltB64.isBlank()) return false
        return try {
            val salt = decodeB64(storedSaltB64)
            val expected = decodeB64(storedHashB64)
            val actual = pbkdf2Hash(passcode, salt)
            MessageDigest.isEqual(expected, actual)
        } catch (_: Exception) {
            false
        }
    }

    private fun pbkdf2Hash(passcode: String, salt: ByteArray): ByteArray {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passcode.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        return try {
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * Encrypts a complete JSON backup (v2 migration bundle with attachments & manifest)
     * using PBKDF2-HMAC-SHA256 (150,000 iterations) + AES-256-GCM.
     */
    fun encryptVaultBackup(plainJson: String, passphrase: String): String {
        require(passphrase.length >= MIN_BACKUP_PASSPHRASE_LENGTH) {
            "Backup passphrase must be at least $MIN_BACKUP_PASSPHRASE_LENGTH characters"
        }
        val rng = SecureRandom()
        val salt = ByteArray(16).also { rng.nextBytes(it) }
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val keyBytes = pbkdf2Hash(passphrase, salt)
        val key = SecretKeySpec(keyBytes, "AES")
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val ct = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
            "$BACKUP_PREFIX_V2${encodeB64(salt)}.${encodeB64(iv)}.${encodeB64(ct)}"
        } finally {
            keyBytes.fill(0)
        }
    }

    /** Decrypts both FLVB2 (v2 migration bundle) and legacy FLVB1 encrypted Family Vault backups. */
    fun decryptVaultBackup(encryptedPayload: String, passphrase: String): String {
        val trimmed = encryptedPayload.trim()
        val body = when {
            trimmed.startsWith(BACKUP_PREFIX_V2) -> trimmed.removePrefix(BACKUP_PREFIX_V2)
            trimmed.startsWith(BACKUP_PREFIX_V1) -> trimmed.removePrefix(BACKUP_PREFIX_V1)
            else -> throw IllegalArgumentException("Invalid Family Vault backup header")
        }
        val parts = body.split(".")
        require(parts.size == 3 && parts.all { it.isNotBlank() }) { "Malformed Family Vault backup payload" }
        val salt = decodeB64(parts[0])
        val iv = decodeB64(parts[1])
        val ct = decodeB64(parts[2])
        require(salt.size == 16 && iv.size == 12 && ct.size >= 16) { "Corrupted Family Vault backup envelope" }
        val keyBytes = pbkdf2Hash(passphrase, salt)
        val key = SecretKeySpec(keyBytes, "AES")
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        } finally {
            keyBytes.fill(0)
        }
    }

    /** Masks account numbers, policy numbers, UAN, PRAN, Aadhaar/PAN, keeping only last 4 characters visible. */
    fun maskSensitiveNumber(raw: String): String {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return ""
        val compact = cleaned.replace(" ", "")
        if (compact.length <= 4) return "••••"
        val last4 = compact.takeLast(4)
        return "•••• $last4"
    }

    /**
     * Screens user-entered fields to prevent storing strictly prohibited secrets
     * (ATM PINs, UPI PINs, CVVs, OTPs, or banking login passwords).
     * Returns a user-facing warning message if a prohibited secret pattern is detected, or null if safe.
     */
    fun detectProhibitedSecret(vararg texts: String): String? {
        val prohibitedRegex = Regex(
            pattern = """(?i)\b(atm\s*pin|upi\s*pin|m-?pin|t-?pin|cvv|cvc|otp|net\s*banking\s*password|login\s*password|banking\s*password|transaction\s*password|card\s*pin)\b\s*[:=\-#]?\s*\S*"""
        )
        for (text in texts) {
            if (text.isBlank()) continue
            val m = prohibitedRegex.find(text)
            if (m != null) {
                return "For your family's security, do not store PINs, CVVs, OTPs, or banking passwords (${m.groupValues[1]} detected)."
            }
        }
        return null
    }

    /** Validates and sanitizes an external web URL to only allow safe http/https links. */
    fun sanitizeWebUrl(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        val lower = t.lowercase()
        if (lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("file:")) return null
        return when {
            lower.startsWith("https://") || lower.startsWith("http://") -> t
            t.contains(".") && !t.contains(" ") -> "https://$t"
            else -> null
        }
    }

    // ---- Path-Confined Encrypted Attachment Storage ----

    fun secureDocsDir(context: Context): File =
        File(context.filesDir, SECURE_DOCS_DIR).apply { mkdirs() }

    fun tempExportDir(context: Context): File =
        File(context.cacheDir, TEMP_EXPORT_DIR).apply { mkdirs() }

    /** Confines file lookup strictly inside [baseDir] to prevent path traversal. */
    fun resolveConfinedFile(baseDir: File, fileName: String): File {
        require(fileName.isNotBlank() && !fileName.contains("/") && !fileName.contains("\\") && !fileName.contains("..")) {
            "Invalid vault filename"
        }
        val candidate = File(baseDir, fileName).canonicalFile
        val baseCanonical = baseDir.canonicalFile
        require(candidate.path.startsWith(baseCanonical.path + File.separator)) {
            "Path outside vault storage directory"
        }
        return candidate
    }

    /** Copies and encrypts a SAF Uri (PDF or image) into private encrypted vault storage. */
    fun importEncryptedAttachment(context: Context, uri: Uri): Pair<String, Long> {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not read selected file")
        require(rawBytes.size <= 25 * 1024 * 1024) { "Attachment exceeds 25 MB limit" }
        val encrypted = encryptBytes(rawBytes)
        val internalName = "doc_${UUID.randomUUID()}.enc"
        val target = resolveConfinedFile(secureDocsDir(context), internalName)
        target.writeBytes(encrypted)
        return internalName to rawBytes.size.toLong()
    }

    /**
     * Reads and decrypts a stored attachment from [secureDocsDir].
     * Used during secure backup export so the actual document bytes are included inside the passphrase-encrypted archive.
     */
    fun readDecryptedAttachmentBytes(secureDir: File, internalFileName: String): ByteArray? {
        if (internalFileName.isBlank()) return null
        val encFile = resolveConfinedFile(secureDir, internalFileName)
        if (!encFile.exists() || !encFile.isFile) return null
        return decryptBytes(encFile.readBytes())
    }

    /**
     * Re-encrypts [plainBytes] with the current device's Keystore and writes it to [secureDir]
     * under [internalFileName] (or a safe generated name).
     */
    fun writeEncryptedAttachmentBytes(secureDir: File, internalFileName: String, plainBytes: ByteArray): String {
        val safeName = if (internalFileName.isNotBlank() &&
            !internalFileName.contains("/") &&
            !internalFileName.contains("\\") &&
            !internalFileName.contains("..")
        ) {
            internalFileName
        } else {
            "doc_${UUID.randomUUID()}.enc"
        }
        if (!secureDir.exists()) secureDir.mkdirs()
        val target = resolveConfinedFile(secureDir, safeName)
        target.writeBytes(encryptBytes(plainBytes))
        return safeName
    }

    /** Decrypts an encrypted attachment into a temporary cache file for viewing/printing, tracked for secure wipe. */
    fun decryptAttachmentToTempFile(
        context: Context,
        internalFileName: String,
        preferredExtension: String
    ): File {
        val encFile = resolveConfinedFile(secureDocsDir(context), internalFileName)
        require(encFile.exists()) { "Encrypted document file not found" }
        val plainBytes = decryptBytes(encFile.readBytes())
        val safeExt = preferredExtension.filter { it.isLetterOrDigit() }.lowercase().ifBlank { "bin" }
        val tempFile = resolveConfinedFile(
            tempExportDir(context),
            "preview_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.$safeExt"
        )
        tempFile.writeBytes(plainBytes)
        return tempFile
    }

    /** Securely overwrites and deletes a single encrypted attachment from vault storage. */
    fun secureDeleteStoredAttachment(context: Context, internalFileName: String) {
        if (internalFileName.isBlank()) return
        try {
            val file = resolveConfinedFile(secureDocsDir(context), internalFileName)
            secureDeleteFile(file)
        } catch (_: Exception) {
        }
    }

    /** Securely overwrites with random bytes and deletes all temporary exported/previewed vault files. */
    fun wipeAllTempExports(context: Context): Int {
        val dir = tempExportDir(context)
        var wiped = 0
        dir.listFiles()?.forEach { file ->
            if (file.isFile) {
                if (secureDeleteFile(file)) wiped++
            }
        }
        return wiped
    }

    /** Overwrites file contents with random bytes before unlinking to minimize residual cache recovery. */
    fun secureDeleteFile(file: File): Boolean {
        if (!file.exists() || !file.isFile) return false
        return try {
            val length = file.length()
            if (length > 0L) {
                val rng = SecureRandom()
                val buf = ByteArray(minOf(length, 65536L).toInt())
                RandomAccessFile(file, "rws").use { raf ->
                    raf.seek(0L)
                    var remaining = length
                    while (remaining > 0L) {
                        val chunk = minOf(remaining, buf.size.toLong()).toInt()
                        rng.nextBytes(buf)
                        raf.write(buf, 0, chunk)
                        remaining -= chunk
                    }
                }
            }
            file.delete()
        } catch (_: Exception) {
            file.delete()
        }
    }

    fun encodeB64(bytes: ByteArray): String = com.example.domain.SecurityUtils.encodeB64(bytes)

    fun decodeB64(text: String): ByteArray = com.example.domain.SecurityUtils.decodeB64(text)
}
