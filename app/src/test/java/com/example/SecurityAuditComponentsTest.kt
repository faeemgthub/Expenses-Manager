package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AccountEntity
import com.example.data.BackupRestoreMode
import com.example.data.ExpenseDatabase
import com.example.data.ExpenseRepository
import com.example.data.PreferencesRepository
import com.example.data.TransactionEntity
import com.example.domain.DatabaseEncryptionManager
import com.example.domain.ExportEncryptionManager
import com.example.domain.SecurityUtils
import com.example.vault.pdf.PdfPasswordEncryptor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityAuditComponentsTest {

    private lateinit var context: Context
    private lateinit var db: ExpenseDatabase
    private lateinit var prefsRepo: PreferencesRepository
    private lateinit var repo: ExpenseRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ExpenseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefsRepo = PreferencesRepository(context)
        repo = ExpenseRepository(db.expenseDao(), prefsRepo, db)
    }

    @After
    fun teardown() {
        DatabaseEncryptionManager.testKeyProvider = null
        DatabaseEncryptionManager.removeSealedLedger(context)
        db.close()
    }

    private fun resolveAppDir(): File {
        val candidates = listOf(File("."), File("app"), File(".."))
        return candidates.firstOrNull { File(it, "src/main/AndroidManifest.xml").exists() }
            ?: error("Unable to locate app module root from ${File(".").absolutePath}")
    }

    @Test
    fun manifestAudit_prohibitsSmsPermissionsAndRestrictsExportedComponents() {
        val appDir = resolveAppDir()
        val manifest = File(appDir, "src/main/AndroidManifest.xml")
        assertTrue(manifest.exists())

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifest)
        val permissions = (0 until doc.getElementsByTagName("uses-permission").length)
            .map { idx ->
                doc.getElementsByTagName("uses-permission").item(idx).attributes
                    .getNamedItem("android:name")?.nodeValue.orEmpty()
            }

        assertFalse("READ_SMS must never be requested", "android.permission.READ_SMS" in permissions)
        assertFalse("RECEIVE_SMS must never be requested", "android.permission.RECEIVE_SMS" in permissions)
        assertFalse("BIND_NOTIFICATION_LISTENER_SERVICE must never be requested", permissions.any { it.contains("NOTIFICATION_LISTENER") })
        assertFalse("Legacy external storage permissions prohibited", "android.permission.READ_EXTERNAL_STORAGE" in permissions)

        val internalReceivers = setOf(
            ".domain.BootReceiver",
            ".domain.RecurringReminderReceiver",
            ".domain.RecurringActionReceiver",
            ".domain.UpdateInstallReceiver",
            ".widget.WidgetActionReceiver"
        )
        val allowedExported = setOf(
            ".MainActivity",
            ".widget.TodaySpendWidgetProvider",
            ".widget.UpcomingDuesWidgetProvider",
            ".domain.QuickAddTileService"
        )

        listOf("activity", "receiver", "service", "provider").forEach { tag ->
            val nodes = doc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val attrs = nodes.item(i).attributes
                val name = attrs.getNamedItem("android:name")?.nodeValue.orEmpty()
                val exported = attrs.getNamedItem("android:exported")?.nodeValue
                if (name in internalReceivers) {
                    assertEquals("Receiver $name must be exported=\"false\"", "false", exported)
                }
                if (name == "androidx.core.content.FileProvider") {
                    assertEquals("false", exported)
                    assertEquals("true", attrs.getNamedItem("android:grantUriPermissions")?.nodeValue)
                }
                if (exported == "true") {
                    assertTrue("Unexpected exported component $name", name in allowedExported)
                }
            }
        }
    }

    @Test
    fun filePathsAudit_restrictsProviderToSpecificCacheSubdirs() {
        val appDir = resolveAppDir()
        val xmlFile = File(appDir, "src/main/res/xml/file_paths.xml")
        assertTrue(xmlFile.exists())

        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile)
        val root = doc.documentElement
        assertEquals(0, doc.getElementsByTagName("root-path").length)
        assertEquals(0, doc.getElementsByTagName("external-path").length)
        assertEquals(0, doc.getElementsByTagName("files-path").length)

        val cacheNodes = root.getElementsByTagName("cache-path")
        assertTrue(cacheNodes.length >= 3)
        val paths = (0 until cacheNodes.length).map { idx ->
            cacheNodes.item(idx).attributes.getNamedItem("path")?.nodeValue.orEmpty()
        }.toSet()
        assertEquals(setOf("exports/", "updates/", "vault_temp/"), paths)
    }

    @Test
    fun pendingIntentCalls_enforceFlagImmutableAcrossCodebase() {
        val appDir = resolveAppDir()
        val kotlinFiles = File(appDir, "src/main/java").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue(kotlinFiles.isNotEmpty())
        val callPattern = Regex("""PendingIntent\.get(?:Activity|Broadcast|Service)\(""")
        kotlinFiles.forEach { file ->
            val src = file.readText()
            var match = callPattern.find(src)
            while (match != null) {
                val windowStart = (match.range.first - 400).coerceAtLeast(0)
                val windowEnd = (match.range.last + 360).coerceAtMost(src.length)
                val snippet = src.substring(windowStart, windowEnd)
                val isPackageInstallerExplicitCallback = file.name == "AppUpdateManager.kt" &&
                    snippet.contains("UpdateInstallReceiver::class.java") &&
                    snippet.contains("FLAG_MUTABLE") &&
                    snippet.contains("session.commit(")
                assertTrue(
                    "PendingIntent in ${file.name} must set FLAG_IMMUTABLE (or explicit PackageInstaller callback): $snippet",
                    snippet.contains("FLAG_IMMUTABLE") || isPackageInstallerExplicitCallback
                )
                match = callPattern.find(src, match.range.last + 1)
            }
        }
    }

    @Test
    fun exportEncryptionManager_aes256CsvRoundTripAndPdfEncryption() {
        val csv = "Date,Category,Amount,Note\n2026-04-01,Food,250.00,Lunch\n"
        val pass = "StrongExport#2026"
        val encrypted = ExportEncryptionManager.encryptTextExport(csv, pass)
        assertTrue(ExportEncryptionManager.isEncryptedTextExport(encrypted))
        assertFalse(encrypted.contains("Lunch"))

        val decrypted = ExportEncryptionManager.decryptTextExport(encrypted, pass)
        assertEquals(csv, decrypted)

        assertThrows(GeneralSecurityException::class.java) {
            ExportEncryptionManager.decryptTextExport(encrypted, "WrongPass#999")
        }
        val tampered = encrypted.dropLast(4) + "AAAA"
        assertThrows(GeneralSecurityException::class.java) {
            ExportEncryptionManager.decryptTextExport(tampered, pass)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ExportEncryptionManager.encryptTextExport(csv, "short")
        }

        // Minimal valid classic-xref PDF byte document for ISO 32000-2 V=5 R=6 AES-256 test
        val minimalPdf = buildMinimalClassicPdfBytes()
        val encryptedPdf = ExportEncryptionManager.encryptPdfExport(minimalPdf, pass)
        val unwrappedFek = PdfPasswordEncryptor.verifyPasswordAndUnwrapFek(encryptedPdf, pass)
        assertNotNull(unwrappedFek)
        unwrappedFek?.fill(0)
        assertNull(PdfPasswordEncryptor.verifyPasswordAndUnwrapFek(encryptedPdf, "WrongPdfPass"))
    }

    @Test
    fun versionedBackupV2_verifiesSha256ChecksumSupportsLegacyV1AndMergeNewerRestore() = runBlocking {
        repo.initializeAndRunRecurring()
        repo.saveTransaction(
            TransactionEntity(
                id = 1001L,
                amount = 500.0,
                category = "Food",
                isIncome = false,
                note = "Original dinner",
                date = "2026-04-01",
                paymentMode = "a:1",
                createdAt = 1000L,
                updatedAt = 1000L
            ),
            existing = null
        )

        val passphrase = "BackupPass#2026"
        val bundle = repo.createEncryptedBackup(passphrase)
        val preview = repo.verifyEncryptedBackup(bundle, passphrase)
        assertEquals(2, preview.backupFormatVersion)
        assertEquals(true, preview.checksumValid)
        assertEquals(1, preview.transactionsCount)

        // Tamper JSON payload inside encrypted envelope with a fresh encryption of corrupted checksum JSON
        val plain = SecurityUtils.decryptBackup(bundle, passphrase)
        val tamperedJson = plain.replace("Original dinner", "Tampered dinner")
        val tamperedBundle = SecurityUtils.encryptBackup(tamperedJson, passphrase)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.verifyEncryptedBackup(tamperedBundle, passphrase) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.restoreEncryptedBackup(tamperedBundle, passphrase, BackupRestoreMode.REPLACE_ALL) }
        }

        // Legacy v1 JSON without sha256Checksum must still verify & restore cleanly
        val v1Root = JSONObject(plain).apply {
            remove("backupFormatVersion")
            remove("sha256Checksum")
        }
        val legacyBundle = SecurityUtils.encryptBackup(v1Root.toString(), passphrase)
        val legacyPreview = repo.verifyEncryptedBackup(legacyBundle, passphrase)
        assertEquals(1, legacyPreview.backupFormatVersion)
        assertNull(legacyPreview.checksumValid)

        // Now test MERGE_NEWER mode:
        // Add a local newer transaction (id=2001) on device B that is NOT in the backup,
        // and prepare a backup archive with an updated id=1001 (updatedAt = 5000L, amount = 300.0) + new id=3001
        val newerUpdateTs = System.currentTimeMillis() + 60_000L
        val archiveRoot = JSONObject(plain)
        val archiveItems = archiveRoot.getJSONArray("items")
        archiveItems.getJSONObject(0).put("amt", 300.0).put("updTs", newerUpdateTs).put("note", "Updated dinner")
        archiveItems.put(JSONObject().apply {
            put("id", 3001L)
            put("amt", 200.0)
            put("cat", "Travel")
            put("note", "Cab from backup")
            put("tags", "")
            put("date", "2026-04-02")
            put("pm", "a:1")
            put("catTs", 2000L)
            put("updTs", 2000L)
        })
        archiveRoot.put("sha256Checksum", SecurityUtils.computeBackupPayloadSha256(archiveRoot))
        val mergeBundle = SecurityUtils.encryptBackup(archiveRoot.toString(), passphrase)

        // Add local-only expense 2001 (amount 100.0) -> local account a:1 balance becomes -600.0
        repo.saveTransaction(
            TransactionEntity(
                id = 2001L,
                amount = 100.0,
                category = "Shopping",
                isIncome = false,
                note = "Local coffee",
                date = "2026-04-03",
                paymentMode = "a:1",
                createdAt = 3000L,
                updatedAt = 3000L
            ),
            existing = null
        )

        repo.restoreEncryptedBackup(mergeBundle, passphrase, BackupRestoreMode.MERGE_NEWER)

        val mergedTxs = repo.transactions.first().associateBy { it.id }
        assertEquals(3, mergedTxs.size)
        assertEquals("Updated dinner", mergedTxs[1001L]?.note)
        assertEquals(300.0, mergedTxs[1001L]?.amount ?: 0.0, 0.001)
        assertEquals("Local coffee", mergedTxs[2001L]?.note)
        assertEquals("Cab from backup", mergedTxs[3001L]?.note)

        // Account a:1 balance must equal -(300 + 100 + 200) = -600.0
        val acc1 = repo.accounts.first().first { it.id == 1L }
        assertEquals(-600.0, acc1.balance, 0.01)
    }

    @Test
    fun dbEncryptionToggle_sealsAndUnsealsWithRollbackSafety() = runBlocking {
        val kg = KeyGenerator.getInstance("AES").apply { init(256) }
        val testKey = kg.generateKey()
        DatabaseEncryptionManager.testKeyProvider = { testKey }

        repo.initializeAndRunRecurring()
        repo.saveAccount(AccountEntity(1L, "Primary Bank", 12500.0))

        val enabledStatus = repo.setDbEncryptionEnabledWithRollback(context, true)
        assertTrue(enabledStatus.enabled)
        assertTrue(enabledStatus.sealedFileExists)
        assertTrue(prefsRepo.getSnapshot().dbEncryptionEnabled)

        val verifiedJson = DatabaseEncryptionManager.readAndVerifySealedLedger(context)
        assertNotNull(verifiedJson)
        assertTrue(verifiedJson!!.contains("Primary Bank"))

        // Tamper sealed ciphertext -> fails loudly on verification
        val sealFile = DatabaseEncryptionManager.sealFile(context)
        val raw = sealFile.readBytes()
        raw[raw.size - 5] = (raw[raw.size - 5].toInt() xor 0xFF).toByte()
        sealFile.writeBytes(raw)
        assertThrows(GeneralSecurityException::class.java) {
            DatabaseEncryptionManager.readAndVerifySealedLedger(context)
        }

        // Disable cleanly with zero data loss
        val disabledStatus = repo.setDbEncryptionEnabledWithRollback(context, false)
        assertFalse(disabledStatus.enabled)
        assertFalse(sealFile.exists())
        assertFalse(prefsRepo.getSnapshot().dbEncryptionEnabled)
        assertEquals(12500.0, repo.accounts.first().first { it.id == 1L }.balance, 0.01)
    }

    private fun buildMinimalClassicPdfBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeAscii(s: String) = out.write(s.toByteArray(StandardCharsets.ISO_8859_1))

        writeAscii("%PDF-1.4\n")
        val off1 = out.size()
        writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        val off2 = out.size()
        writeAscii("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
        val off3 = out.size()
        writeAscii("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Contents 4 0 R >>\nendobj\n")
        val off4 = out.size()
        val streamData = "BT /F1 12 Tf (Confidential 1000) Tj ET"
        writeAscii("4 0 obj\n<< /Length ${streamData.length} >>\nstream\n$streamData\nendstream\nendobj\n")

        val xrefStart = out.size()
        writeAscii("xref\n0 5\n0000000000 65535 f \n")
        listOf(off1, off2, off3, off4).forEach { off ->
            writeAscii(String.format("%010d 00000 n \n", off))
        }
        writeAscii("trailer\n<< /Size 5 /Root 1 0 R >>\nstartxref\n$xrefStart\n%%EOF\n")
        return out.toByteArray()
    }
}
