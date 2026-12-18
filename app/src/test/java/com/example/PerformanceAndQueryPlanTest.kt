package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AccountEntity
import com.example.data.AssetEntity
import com.example.data.CategoryEntity
import com.example.data.CreditCardEntity
import com.example.data.ExpenseDatabase
import com.example.data.LoanEntity
import com.example.data.SplitExpenseEntity
import com.example.data.SplitGroupEntity
import com.example.data.SplitShareEntity
import com.example.data.TransactionEntity
import com.example.domain.DataHealthEngine
import com.example.domain.FinancialAnalyticsEngine
import java.util.Locale
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PerformanceAndQueryPlanTest {

    private lateinit var context: Context
    private lateinit var db: ExpenseDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ExpenseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun explainQueryPlan(sql: String, args: Array<Any> = emptyArray()): List<String> {
        val details = mutableListOf<String>()
        db.openHelper.readableDatabase.query("EXPLAIN QUERY PLAN $sql", args).use { cursor ->
            val detailCol = cursor.getColumnIndex("detail").takeIf { it >= 0 } ?: (cursor.columnCount - 1)
            while (cursor.moveToNext()) {
                details += cursor.getString(detailCol)
            }
        }
        return details
    }

    @Test
    fun twentyThousandTransactionsUseCompositeIndicesAndCompleteAnalyticsWithinBudget() = runTest {
        val dao = db.expenseDao()

        val categories = listOf(
            CategoryEntity("Food", "🍔", "#E99A70", 12000.0, 0),
            CategoryEntity("Transport", "🚕", "#60A5FA", 5000.0, 1),
            CategoryEntity("Bills", "⚡", "#FBBF24", 8000.0, 2),
            CategoryEntity("Groceries", "🛒", "#34D399", 10000.0, 3),
            CategoryEntity("Health", "💊", "#F87171", 4000.0, 4),
            CategoryEntity("Salary", "💼", "#22C55E", 0.0, 5)
        )
        dao.upsertCategories(categories)
        dao.upsertAccounts(
            listOf(
                AccountEntity(1L, "HDFC Bank", 125_000.0, accountType = "Bank"),
                AccountEntity(2L, "Cash Wallet", 4_500.0, accountType = "Cash")
            )
        )
        dao.upsertLoans(
            listOf(
                LoanEntity(1L, "Home Loan", 3_000_000.0, 2_200_000.0, 25_000.0, 8.5, 5)
            )
        )
        dao.upsertCards(
            listOf(
                CreditCardEntity(1L, "HDFC Regalia", "1234", 200_000.0, 14_000.0, 18)
            )
        )
        dao.upsertAssets(
            listOf(
                AssetEntity(1L, "Emergency FD", "Fixed Deposit", 450_000.0, "2026-12-01")
            )
        )

        val totalRows = 20_000
        val catNames = listOf("Food", "Transport", "Bills", "Groceries", "Health")
        val payModes = listOf("a:1", "a:2", "c:1")
        val syntheticTxs = ArrayList<TransactionEntity>(totalRows)
        for (i in 1..totalRows) {
            val year = 2022 + (i % 5) // 2022..2026
            val month = 1 + ((i / 30) % 12)
            val day = 1 + (i % 28)
            val dateYmd = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
            val isIncome = ((i / 5) % 25 == 0)
            val cat = if (isIncome) "Salary" else catNames[(i / 5) % catNames.size]
            val mode = payModes[(i / 3) % payModes.size]
            syntheticTxs += TransactionEntity(
                id = i.toLong(),
                amount = if (isIncome) 45_000.0 else 120.0 + (i % 900),
                category = cat,
                isIncome = isIncome,
                note = if (isIncome) "Monthly Salary #$i" else "Merchant #$i",
                tags = if (i % 50 == 0) "loan:1" else "",
                date = dateYmd,
                paymentMode = mode,
                txKind = if (i % 50 == 0) "LOAN_EMI_REPAYMENT" else "",
                principalPart = if (i % 50 == 0) 200.0 else 0.0,
                interestPart = if (i % 50 == 0) 100.0 else 0.0,
                createdAt = 1_700_000_000_000L + i,
                updatedAt = 1_700_000_000_000L + i
            )
        }

        val insertMs = measureTimeMillis {
            syntheticTxs.chunked(2_000).forEach { chunk ->
                dao.upsertTransactions(chunk)
            }
        }
        assertEquals(totalRows, dao.getTransactionCount())
        assertTrue("20k insert took unexpectedly long: ${insertMs}ms", insertMs < 15_000L)

        // Seed 200 split expenses + 400 split shares to verify split index plan
        dao.upsertSplitGroup(SplitGroupEntity(1L, "Flat 402", "HOUSEHOLD", "Me", "Me,Riya"))
        val splitExpenses = (1..200).map { idx ->
            SplitExpenseEntity(
                id = idx.toLong(),
                groupId = 1L,
                title = "Expense $idx",
                totalAmount = 1000.0,
                category = "Food",
                dateYmd = "2026-12-01",
                paidByMember = "Me",
                splitMode = "EQUAL",
                myShareAmount = 500.0,
                accountKey = "a:1"
            )
        }
        dao.upsertSplitExpenses(splitExpenses)
        val splitShares = (1..200).flatMap { idx ->
            listOf(
                SplitShareEntity(idx * 2L - 1L, idx.toLong(), 1L, "Me", 500.0, 50.0),
                SplitShareEntity(idx * 2L, idx.toLong(), 1L, "Riya", 500.0, 50.0)
            )
        }
        dao.upsertSplitShares(splitShares)

        // Verify EXPLAIN QUERY PLAN uses Room indices rather than full table scans
        val orderedPlan = explainQueryPlan(
            "SELECT * FROM transactions ORDER BY date DESC, id DESC LIMIT 100 OFFSET 0"
        )
        assertTrue("Expected index usage in orderedPlan: $orderedPlan", orderedPlan.any { it.contains("INDEX", ignoreCase = true) })

        val dateIncomePlan = explainQueryPlan(
            "SELECT * FROM transactions WHERE date BETWEEN ? AND ? AND isIncome = ? ORDER BY date DESC, id DESC",
            arrayOf("2026-12-01", "2026-12-31", 0)
        )
        assertTrue(
            "Expected index_transactions_date_isIncome in plan: $dateIncomePlan",
            dateIncomePlan.any { it.contains("index_transactions_date", ignoreCase = true) }
        )

        val categoryDatePlan = explainQueryPlan(
            "SELECT * FROM transactions WHERE category = ? AND date BETWEEN ? AND ? ORDER BY date DESC, id DESC",
            arrayOf("Food", "2026-01-01", "2026-12-31")
        )
        assertTrue(
            "Expected index_transactions_category_date in plan: $categoryDatePlan",
            categoryDatePlan.any { it.contains("index_transactions_category", ignoreCase = true) }
        )

        val paymentDatePlan = explainQueryPlan(
            "SELECT * FROM transactions WHERE paymentMode = ? AND date BETWEEN ? AND ? ORDER BY date DESC, id DESC",
            arrayOf("a:1", "2026-01-01", "2026-12-31")
        )
        assertTrue(
            "Expected index_transactions_paymentMode_date in plan: $paymentDatePlan",
            paymentDatePlan.any { it.contains("index_transactions_paymentMode", ignoreCase = true) }
        )

        val splitGroupPlan = explainQueryPlan(
            "SELECT * FROM split_expenses WHERE groupId = ? ORDER BY dateYmd DESC, id DESC",
            arrayOf(1L)
        )
        assertTrue(
            "Expected index_split_expenses_groupId in plan: $splitGroupPlan",
            splitGroupPlan.any { it.contains("index_split_expenses_groupId", ignoreCase = true) }
        )

        // Benchmark hot DAO queries & domain analytics across 20,000 rows
        var pagedCount = 0
        var rangeCount = 0
        var categoryCount = 0
        var accountCount = 0
        val queryMs = measureTimeMillis {
            pagedCount = dao.getTransactionsPaged(limit = 50, offset = 0).size
            rangeCount = dao.getTransactionsInDateRange("2026-01-01", "2026-12-31", isIncome = false).size
            categoryCount = dao.getTransactionsByCategoryInDateRange("Food", "2026-01-01", "2026-12-31").size
            accountCount = dao.getTransactionsByAccountInDateRange("a:1", "2026-01-01", "2026-12-31").size
        }
        assertEquals(50, pagedCount)
        assertTrue("Expected matching 2026 non-income rows, got $rangeCount", rangeCount > 0)
        assertTrue("Expected matching Food rows in 2026, got $categoryCount", categoryCount > 0)
        assertTrue("Expected matching a:1 rows in 2026, got $accountCount", accountCount > 0)
        assertTrue("Indexed queries across 20k rows exceeded budget: ${queryMs}ms", queryMs < 2_500L)

        val allTx = dao.getAllTransactions()
        val accounts = dao.getAllAccounts()
        val loans = dao.getAllLoans()
        val cards = dao.getAllCards()
        val assets = dao.getAllAssets()

        val analyticsMs = measureTimeMillis {
            val summary = FinancialAnalyticsEngine.summarizePeriod(
                transactions = allTx,
                transfers = emptyList(),
                accounts = accounts,
                startYmd = "2026-01-01",
                endYmd = "2026-12-31",
                allTransactionsForBalance = allTx,
                loans = loans
            )
            assertTrue(summary.totalIncome > 0.0)
            assertTrue(summary.consumptionExpenses > 0.0)

            val netWorth = FinancialAnalyticsEngine.computeNetWorth(
                accounts = accounts,
                goals = emptyList(),
                ious = emptyList(),
                loans = loans,
                cards = cards,
                assets = assets
            )
            assertTrue(netWorth.totalAssets > 0.0)

            val health = DataHealthEngine.auditLedgerHealth(
                transactions = allTx,
                accounts = accounts,
                loans = loans,
                cards = cards
            )
            assertTrue(health.invariantsPassed >= 0)
        }
        assertTrue("Analytics + DataHealth on 20k rows exceeded budget: ${analyticsMs}ms", analyticsMs < 5_000L)
    }
}
