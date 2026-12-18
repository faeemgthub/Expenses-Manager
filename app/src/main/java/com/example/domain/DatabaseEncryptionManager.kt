package com.example.domain

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SealedDatabaseStatus(
    val enabled: Boolean,
    val sealedFileExists: Boolean,
    val lastSealedAtMs: Long,
    val byteSize: Long,
    val sha256Hex: String
)

/**
 * Provides hardware-backed Android Keystore AES-256-GCM at-rest sealing for the ledger snapshot
 * alongside rollback-safe toggle verification so enabling/disabling never risks live Room data.
 */
object DatabaseEncryptionManager {

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "expense_ledger_seal_aes256_v1"
    private const val SEAL_DIR = "secure_db_seal"
    private const val SEAL_FILE_NAME = "expense_ledger_sealed.bin"
    private const val MAGIC_HEADER = "EXPENSE_DB_SEAL_V1"
    private const val IV_LEN = 12
    private const val GCM_TAG_BITS = 128

    @Volatile
    internal var testKeyProvider: (() -> SecretKey)? = null

    private fun getOrCreateKey(): SecretKey {
        testKeyProvider?.let { return it() }
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        kg.init(spec)
        return kg.generateKey()
    }

    fun sealFile(context: Context): File {
        val dir = File(context.filesDir, SEAL_DIR).apply { mkdirs() }
        return File(dir, SEAL_FILE_NAME)
    }

    /**
     * Seals [plainLedgerJson] using Android Keystore AES-256-GCM and immediately verifies
     * decrypt + SHA-256 equality before replacing any existing sealed artifact (rollback-safe).
     */
    fun sealLedgerSnapshot(context: Context, plainLedgerJson: String): SealedDatabaseStatus {
        val dir = File(context.filesDir, SEAL_DIR).apply { mkdirs() }
        val target = File(dir, SEAL_FILE_NAME)
        val temp = File(dir, "$SEAL_FILE_NAME.tmp")
        val backupExisting = File(dir, "$SEAL_FILE_NAME.bak")

        val plainBytes = plainLedgerJson.toByteArray(Charsets.UTF_8)
        val digestHex = sha256Hex(plainBytes)

        val envelope = JSONObject().apply {
            put("version", 1)
            put("sealedAtMs", System.currentTimeMillis())
            put("sha256", digestHex)
            put("payload", plainLedgerJson)
        }.toString().toByteArray(Charsets.UTF_8)

        val key = getOrCreateKey()
        val iv = ByteArray(IV_LEN).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ct = cipher.doFinal(envelope)

        val headerBytes = "$MAGIC_HEADER\n".toByteArray(Charsets.UTF_8)
        val sealedBytes = ByteArray(headerBytes.size + 1 + IV_LEN + ct.size)
        System.arraycopy(headerBytes, 0, sealedBytes, 0, headerBytes.size)
        sealedBytes[headerBytes.size] = IV_LEN.toByte()
        System.arraycopy(iv, 0, sealedBytes, headerBytes.size + 1, IV_LEN)
        System.arraycopy(ct, 0, sealedBytes, headerBytes.size + 1 + IV_LEN, ct.size)

        if (target.exists()) {
            target.copyTo(backupExisting, overwrite = true)
        }
        return try {
            temp.writeBytes(sealedBytes)
            val verifiedPlain = unsealBytes(temp.readBytes(), key)
            require(verifiedPlain == plainLedgerJson) {
                "Sealed ledger verification mismatch; rolling back."
            }
            if (target.exists()) target.delete()
            check(temp.renameTo(target) || run { temp.copyTo(target, overwrite = true); temp.delete(); true }) {
                "Failed to finalize sealed ledger file."
            }
            backupExisting.delete()
            SealedDatabaseStatus(
                enabled = true,
                sealedFileExists = target.exists(),
                lastSealedAtMs = target.lastModified(),
                byteSize = target.length(),
                sha256Hex = digestHex
            )
        } catch (t: Throwable) {
            temp.delete()
            if (backupExisting.exists() && !target.exists()) {
                backupExisting.copyTo(target, overwrite = true)
            }
            backupExisting.delete()
            throw t
        }
    }

    fun readAndVerifySealedLedger(context: Context): String? {
        val target = sealFile(context)
        if (!target.exists() || target.length() == 0L) return null
        val key = getOrCreateKey()
        return unsealBytes(target.readBytes(), key)
    }

    fun removeSealedLedger(context: Context): Boolean {
        val target = sealFile(context)
        if (!target.exists()) return true
        runCatching {
            val zeros = ByteArray(target.length().toInt().coerceIn(0, 256 * 1024))
            target.writeBytes(zeros)
        }
        return target.delete()
    }

    fun inspectStatus(context: Context, enabled: Boolean): SealedDatabaseStatus {
        val target = sealFile(context)
        return SealedDatabaseStatus(
            enabled = enabled,
            sealedFileExists = target.exists() && target.length() > 0L,
            lastSealedAtMs = if (target.exists()) target.lastModified() else 0L,
            byteSize = if (target.exists()) target.length() else 0L,
            sha256Hex = ""
        )
    }

    private fun unsealBytes(raw: ByteArray, key: SecretKey): String {
        val headerBytes = "$MAGIC_HEADER\n".toByteArray(Charsets.UTF_8)
        require(raw.size > headerBytes.size + 1 + IV_LEN) { "Invalid sealed ledger header." }
        for (i in headerBytes.indices) {
            require(raw[i] == headerBytes[i]) { "Unrecognized sealed ledger format." }
        }
        val ivLen = raw[headerBytes.size].toInt() and 0xFF
        require(ivLen == IV_LEN && raw.size > headerBytes.size + 1 + ivLen) { "Corrupted sealed ledger IV." }
        val ivStart = headerBytes.size + 1
        val iv = raw.copyOfRange(ivStart, ivStart + ivLen)
        val ct = raw.copyOfRange(ivStart + ivLen, raw.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val envelopeJson = String(cipher.doFinal(ct), Charsets.UTF_8)
        val obj = JSONObject(envelopeJson)
        val expectedSha = obj.optString("sha256", "")
        val payload = obj.optString("payload", "")
        val actualSha = sha256Hex(payload.toByteArray(Charsets.UTF_8))
        require(expectedSha.isNotEmpty() && MessageDigest.isEqual(expectedSha.toByteArray(), actualSha.toByteArray())) {
            "Sealed ledger SHA-256 mismatch."
        }
        return payload
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
