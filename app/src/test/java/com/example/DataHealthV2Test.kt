package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.ExpenseDatabase
import com.example.data.ExpenseRepository
import com.example.data.LoanEntity
import com.example.data.PreferencesRepository
import com.example.data.TransactionEntity
import com.example.domain.DataHealthEngine
import com.example.domain.DataHealthFindingKind
import com.example.domain.TransactionKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataHealthV2Test {

    @Test
    fun autoHealthTriggerFiresAfterMigrationAndWeeklyIntervalOnly() {
        val now = 1_700_000_000_000L
        assertEquals("Initial audit", DataHealthEngine.shouldRunAutoHealthCheck(0L, 0, 13, now))
        assertEquals(
            "Post-migration (v12 -> v13)",
            DataHealthEngine.shouldRunAutoHealthCheck(now - 60_000L, 12, 13, now)
        )
        assertNull(DataHealthEngine.shouldRunAutoHealthCheck(now - 3 * 86_400_000L, 13, 13, now))
        assertEquals(
            "Weekly scheduled check",
            DataHealthEngine.shouldRunAutoHealthCheck(now - 7 * 86_400_000L, 13, 13, now)
        )
    }

    @Test
    fun auditDetectsIssuesProducesPlainEnglishPreviewsAppliesFixAndSupportsExactUndo() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ExpenseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = PreferencesRepository(context)
            val repo = ExpenseRepository(db.expenseDao(), prefs, db)

            repo.saveAccount(AccountEntity(1L, "HDFC Bank", 100_000.0, lastReconciledAt = System.currentTimeMillis()))
            repo.saveLoan(LoanEntity(10L, "Home Loan", 2_000_000.0, 1_500_000.0, 20_000.0, 8.4, 5))

            // 1. Misclassified investment logged as Food spending
            val sipTx = TransactionEntity(
                id = 101L,
                amount = 5_000.0,
                category = "Food",
                isIncome = false,
                note = "Nifty 50 SIP",
                tags = "",
                date = "2026-12-01",
                paymentMode = "a:1"
            )
            repo.saveTransaction(sipTx, null)

            // 2. Orphaned loan link referencing missing loan #999
            val orphanTx = TransactionEntity(
                id = 102L,
                amount = 3_000.0,
                category = "Bills",
                isIncome = false,
                note = "Old loan payment",
                tags = "emi,loan:999",
                date = "2026-12-02",
                paymentMode = "a:1",
                txKind = TransactionKind.LOAN_EMI_REPAYMENT.name
            )
            repo.saveTransaction(orphanTx, null)

            // 3. Unsplit EMI linked to Loan #10
            val unsplitEmi = TransactionEntity(
                id = 103L,
                amount = 20_000.0,
                category = "Bills",
                isIncome = false,
                note = "Home Loan EMI",
                tags = "emi,loan:10,loan_no_bal",
                date = "2026-12-05",
                paymentMode = "a:1",
                txKind = TransactionKind.LOAN_EMI_REPAYMENT.name
            )
            repo.saveTransaction(unsplitEmi, null)

            val preBalance = db.expenseDao().getAccountById(1L)!!.balance
            val preLoanOut = db.expenseDao().getLoanById(10L)!!.outstanding

            // Run post-restore audit trigger and verify persistence of timestamp
            val report = repo.runDataHealthAudit("Post-restore check")
            assertTrue(report.findings.any { it.kind == DataHealthFindingKind.MISCLASSIFIED_INVESTMENT })
            assertTrue(report.findings.any { it.kind == DataHealthFindingKind.ORPHANED_TAG })
            assertTrue(report.findings.any { it.kind == DataHealthFindingKind.UNSPLIT_EMI })
            assertTrue(report.findings.all { it.fixPreview.isNotBlank() && it.plainEnglishDetail.isNotBlank() })

            val savedPrefs = prefs.getSnapshot()
            assertEquals("Post-restore check", savedPrefs.lastDataHealthTrigger)
            assertEquals(ExpenseDatabase.SCHEMA_VERSION, savedPrefs.lastDataHealthDbVersion)

            // Apply reversible fixes and verify undo restores exact state
            val sipFinding = report.findings.first { it.kind == DataHealthFindingKind.MISCLASSIFIED_INVESTMENT }
            val undoSip = repo.applyDataHealthFix(sipFinding)
            assertNotNull(undoSip)
            assertEquals(
                TransactionKind.INVESTMENT_CONTRIBUTION.name,
                db.expenseDao().getAllTransactions().first { it.id == 101L }.txKind
            )
            assertEquals(preBalance, db.expenseDao().getAccountById(1L)!!.balance, 0.001)

            // Apply EMI split fix and then UNDO both fixes
            val emiFinding = report.findings.first { it.kind == DataHealthFindingKind.UNSPLIT_EMI }
            val undoEmi = repo.applyDataHealthFix(emiFinding)
            assertNotNull(undoEmi)
            val fixedEmi = db.expenseDao().getAllTransactions().first { it.id == 103L }
            assertTrue(fixedEmi.interestPart > 0.0)
            assertTrue(fixedEmi.tags.contains("interest_src:estimated"))

            assertTrue(repo.undoDataHealthFix(undoEmi!!))
            val undoneEmi = db.expenseDao().getAllTransactions().first { it.id == 103L }
            assertEquals(0.0, undoneEmi.interestPart, 0.001)
            assertEquals(0.0, undoneEmi.principalPart, 0.001)
            assertEquals(preLoanOut, db.expenseDao().getLoanById(10L)!!.outstanding, 0.001)

            assertTrue(repo.undoDataHealthFix(undoSip!!))
            assertEquals("", db.expenseDao().getAllTransactions().first { it.id == 101L }.txKind)
            assertEquals("Food", db.expenseDao().getAllTransactions().first { it.id == 101L }.category)

            // Apply Orphaned tag cleanup & undo
            val orphanFinding = report.findings.first { it.kind == DataHealthFindingKind.ORPHANED_TAG }
            val undoOrphan = repo.applyDataHealthFix(orphanFinding)
            assertNotNull(undoOrphan)
            assertTrue(!db.expenseDao().getAllTransactions().first { it.id == 102L }.tags.contains("loan:999"))
            assertTrue(repo.undoDataHealthFix(undoOrphan!!))
            assertTrue(db.expenseDao().getAllTransactions().first { it.id == 102L }.tags.contains("loan:999"))
        } finally {
            db.close()
        }
    }
}
