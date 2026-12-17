package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AccountEntity
import com.example.data.CategoryEntity
import com.example.data.CategoryRuleEntity
import com.example.data.ExpenseDatabase
import com.example.data.ExpenseRepository
import com.example.data.PreferencesRepository
import com.example.data.TransactionEntity
import com.example.domain.ColumnMappingConfig
import com.example.domain.PdfExtractionStatus
import com.example.domain.StatementImportEngine
import com.example.domain.StatementSourceType
import com.example.domain.TransactionKind
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.Deflater
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StatementImportWizardTest {

    @Test
    fun csvColumnMapperDetectsDuplicatesTransfersRulesAndNeedsReviewTags() {
        val csv = """
            Txn Date;Particulars;Withdrawal;Deposit
            10/04/2026;Swiggy Instamart;450.00;
            10/04/2026;Swiggy Instamart;450.00;
            11/04/2026;Self Transfer to Savings;5000.00;
            12/04/2026;Corner Mystery Shop;920.00;
            13/04/2026;Acme Payroll Credit;;75000.00
        """.trimIndent()

        val delim = StatementImportEngine.detectDelimiter(csv)
        assertEquals(";", delim)
        val rawRows = StatementImportEngine.splitDelimitedRows(csv, delim)
        val detected = StatementImportEngine.autoDetectColumnMapping(rawRows, delim)
        assertEquals(0, detected.dateColIndex)
        assertEquals(1, detected.descColIndex)
        assertEquals(2, detected.debitColIndex)
        assertEquals(3, detected.creditColIndex)

        val existing = listOf(
            TransactionEntity(
                id = 1L,
                amount = 450.0,
                category = "Food",
                isIncome = false,
                note = "Swiggy Instamart",
                tags = "",
                date = "2026-04-10",
                paymentMode = "a:1"
            )
        )
        val rules = listOf(CategoryRuleEntity(keyword = "swiggy", categoryName = "Food"))
        val validCats = setOf("Food", "Bills", "Shopping", "Other", "Income")

        val candidates = StatementImportEngine.parseCsvWithMapping(
            rawText = csv,
            mapping = detected,
            rules = rules,
            existingTransactions = existing,
            validCategories = validCats
        )
        assertEquals(5, candidates.size)

        // Row 0 & Row 1 both match existing Swiggy 450.00 -> flagged duplicate & unchecked
        assertTrue(candidates[0].isDuplicate)
        assertFalse(candidates[0].selected)
        assertEquals("Food", candidates[0].category)

        assertTrue(candidates[1].isDuplicate)
        assertFalse(candidates[1].selected)

        // Row 2 -> Self Transfer detected & classified as INTERNAL_TRANSFER
        assertTrue(candidates[2].isInternalTransfer)
        assertEquals(TransactionKind.INTERNAL_TRANSFER, candidates[2].suggestedKind)
        assertTrue(candidates[2].selected)

        // Row 3 -> Unknown merchant falls back to "Other" & flagged uncertain -> gets "needs-review"
        assertTrue(candidates[3].isUncertain)
        assertEquals("Other", candidates[3].category)

        // Row 4 -> Credit income
        assertTrue(candidates[4].isIncome)
        assertEquals(75_000.0, candidates[4].amount, 0.001)
    }

    @Test
    fun onDevicePdfExtractorParsesCompressedStreamsAndDetectsScannedImageOnlyPdfs() {
        val statementText = buildString {
            append("BT /F1 10 Tf ")
            append("40 760 Td (12/04/2026 Uber Airport Trip 650.00 Dr) Tj ")
            append("0 -18 Td (13/04/2026 Salary ACME Corp 80000.00 Cr) Tj ")
            append("ET")
        }
        val compressedPdf = buildPdf(streamBody = statementText.toByteArray(StandardCharsets.ISO_8859_1), compress = true)
        val res = StatementImportEngine.extractPdfTextOnDevice(compressedPdf)
        assertEquals(PdfExtractionStatus.OK, res.status)

        val candidates = StatementImportEngine.parseExtractedPdfText(
            rawText = res.text,
            rules = emptyList(),
            existingTransactions = emptyList(),
            validCategories = setOf("Food", "Transport", "Other", "Income")
        )
        assertEquals(2, candidates.size)
        assertEquals("2026-04-12", candidates[0].dateYmd)
        assertEquals(650.0, candidates[0].amount, 0.001)
        assertFalse(candidates[0].isIncome)
        assertEquals("2026-04-13", candidates[1].dateYmd)
        assertEquals(80_000.0, candidates[1].amount, 0.001)
        assertTrue(candidates[1].isIncome)

        // Image-only scanned PDF with /Subtype /Image and no text operators
        val scannedPdf = buildScannedImageOnlyPdf()
        val scannedRes = StatementImportEngine.extractPdfTextOnDevice(scannedPdf)
        assertEquals(PdfExtractionStatus.SCANNED_IMAGE_ONLY, scannedRes.status)
        assertTrue(scannedRes.message.contains("Receipt OCR"))
    }

    @Test
    fun repositoryCommitImportBatchAndUndoBatchReversesAllRowsAndBalancesAtomically() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val db = Room.inMemoryDatabaseBuilder(context, ExpenseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = PreferencesRepository(context)
            val repo = ExpenseRepository(db.expenseDao(), prefs, db)

            repo.saveAccount(AccountEntity(1L, "HDFC Bank", 20_000.0))
            repo.saveCategory(null, CategoryEntity("Food", "🍔", "#F97316"))
            repo.saveCategory(null, CategoryEntity("Other", "📦", "#64748B"))
            db.expenseDao().upsertRule(CategoryRuleEntity("zomato", "Food"))

            val customCsv = """
                Description,Amount,TxnDate,DrCr
                Zomato Order,500.00,2026-04-10,DR
                Mystery Merchant,300.00,2026-04-11,DR
                Cashback Credit,100.00,2026-04-12,CR
            """.trimIndent()
            val mapping = ColumnMappingConfig(
                dateColIndex = 2,
                descColIndex = 0,
                amountColIndex = 1,
                typeColIndex = 3,
                hasHeaderRow = true,
                delimiter = ","
            )
            val profileId = repo.saveImportProfile(mapping.toProfileEntity(name = "Custom HDFC", accountKey = "a:1"))
            assertEquals("Custom HDFC", db.expenseDao().getAllImportProfiles().single().name)

            val candidates = StatementImportEngine.parseCsvWithMapping(
                rawText = customCsv,
                mapping = mapping,
                rules = db.expenseDao().getAllRules(),
                existingTransactions = emptyList(),
                validCategories = setOf("Food", "Other", "Income")
            )
            assertEquals(3, candidates.size)

            val batch = repo.commitImportBatch(
                candidates = candidates,
                accountKey = "a:1",
                profileName = "Custom HDFC",
                sourceType = StatementSourceType.CSV.code,
                fileName = "hdfc_apr.csv",
                applyToAccountBalance = true
            )!!
            assertEquals(3, batch.rowCount)
            // Balance: 20,000 - 500 - 300 + 100 = 19,300
            assertEquals(19_300.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)

            val importedTxs = db.expenseDao().getTransactionsByImportBatch(batch.id)
            assertEquals(3, importedTxs.size)
            val uncertainTx = importedTxs.first { it.note.contains("Mystery Merchant") }
            assertTrue(uncertainTx.tags.contains("needs-review"))

            // Undo whole import batch -> removes all 3 rows and restores exact 20,000 balance
            val removed = repo.undoImportBatch(batch.id)
            assertEquals(3, removed)
            assertEquals(20_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)
            assertTrue(db.expenseDao().getAllTransactions().isEmpty())
            assertTrue(db.expenseDao().getAllImportBatches().isEmpty())

            repo.deleteImportProfile(profileId)
            assertTrue(db.expenseDao().getAllImportProfiles().isEmpty())
        } finally {
            db.close()
        }
    }

    private fun buildPdf(streamBody: ByteArray, compress: Boolean): ByteArray {
        val payload = if (compress) {
            val def = Deflater()
            def.setInput(streamBody)
            def.finish()
            val bos = ByteArrayOutputStream()
            val buf = ByteArray(1024)
            while (!def.finished()) {
                val n = def.deflate(buf)
                if (n > 0) bos.write(buf, 0, n)
            }
            def.end()
            bos.toByteArray()
        } else streamBody

        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(StandardCharsets.ISO_8859_1))
        w("%PDF-1.4\n")
        w("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        w("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
        w("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >>\nendobj\n")
        val filter = if (compress) "/Filter /FlateDecode " else ""
        w("4 0 obj\n<< $filter/Length ${payload.size} >>\nstream\n")
        out.write(payload)
        w("\nendstream\nendobj\n%%EOF\n")
        return out.toByteArray()
    }

    private fun buildScannedImageOnlyPdf(): ByteArray {
        val out = ByteArrayOutputStream()
        fun w(s: String) = out.write(s.toByteArray(StandardCharsets.ISO_8859_1))
        w("%PDF-1.4\n")
        w("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        w("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
        w("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] >>\nendobj\n")
        w("4 0 obj\n<< /Type /XObject /Subtype /Image /Width 100 /Height 100 /Length 4 >>\nstream\nABCD\nendstream\nendobj\n%%EOF\n")
        return out.toByteArray()
    }
}
