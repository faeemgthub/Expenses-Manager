package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AccountEntity
import com.example.data.CategoryEntity
import com.example.data.ExpenseDatabase
import com.example.data.ExpenseRepository
import com.example.data.PreferencesRepository
import com.example.domain.BudgetPlannerEngine
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.MemberGroupBalance
import com.example.domain.SplitGroupEngine
import com.example.domain.SplitGroupType
import com.example.domain.SplitLineItem
import com.example.domain.SplitMode
import com.example.domain.SplitSettlementPdfGenerator
import java.nio.charset.StandardCharsets
import java.util.Calendar
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TripsAndHouseholdSplitsTest {

    @Test
    fun equalPercentExactAndItemizedSplitsConserveEveryPenny() {
        // Equal split of 100.00 across 3 members -> 33.34 + 33.33 + 33.33 = 100.00
        val eq = SplitGroupEngine.computeEqualSplit(100.0, listOf("Me", "Asha", "Vikram"))
        assertEquals(3, eq.size)
        assertEquals(33.34, eq[0].shareAmount, 0.001)
        assertEquals(33.33, eq[1].shareAmount, 0.001)
        assertEquals(33.33, eq[2].shareAmount, 0.001)
        assertEquals(100.0, eq.sumOf { it.shareAmount }, 0.001)

        // Percentage split 50 / 30 / 20 of 1,000.00
        val pctOk = SplitGroupEngine.computePercentSplit(
            1_000.0,
            mapOf("Me" to 50.0, "Asha" to 30.0, "Vikram" to 20.0)
        )
        assertTrue(pctOk.isSuccess)
        val pctShares = pctOk.getOrThrow()
        assertEquals(500.0, pctShares[0].shareAmount, 0.001)
        assertEquals(300.0, pctShares[1].shareAmount, 0.001)
        assertEquals(200.0, pctShares[2].shareAmount, 0.001)

        // Percentage sum != 100 rejected
        val pctBad = SplitGroupEngine.computePercentSplit(500.0, mapOf("Me" to 60.0, "Asha" to 30.0))
        assertTrue(pctBad.isFailure)

        // Exact split validation
        val exactOk = SplitGroupEngine.computeExactSplit(
            750.0,
            mapOf("Me" to 250.0, "Asha" to 500.0)
        )
        assertTrue(exactOk.isSuccess)
        assertEquals(750.0, exactOk.getOrThrow().sumOf { it.shareAmount }, 0.001)
        assertTrue(
            SplitGroupEngine.computeExactSplit(750.0, mapOf("Me" to 200.0, "Asha" to 500.0)).isFailure
        )

        // Per-item split: Dinner 900 shared by all 3 (300 each) + Dessert 400 shared by Me & Asha (200 each)
        val itemized = SplitGroupEngine.computeItemizedSplit(
            listOf(
                SplitLineItem("Main Course", 900.0, listOf("Me", "Asha", "Vikram")),
                SplitLineItem("Dessert", 400.0, listOf("Me", "Asha"))
            )
        ).getOrThrow()
        val byName = itemized.associateBy { it.memberName }
        assertEquals(500.0, byName.getValue("Me").shareAmount, 0.001)
        assertEquals(500.0, byName.getValue("Asha").shareAmount, 0.001)
        assertEquals(300.0, byName.getValue("Vikram").shareAmount, 0.001)
        assertEquals(1_300.0, itemized.sumOf { it.shareAmount }, 0.001)
    }

    @Test
    fun minimumSettlementSimplifiesFourPersonTripToMinimalTransfers() {
        val balances = listOf(
            MemberGroupBalance("Me", totalPaid = 5_000.0, fairShare = 2_000.0, settlementsPaid = 0.0, settlementsReceived = 0.0, netBalance = 3_000.0),
            MemberGroupBalance("Asha", totalPaid = 3_000.0, fairShare = 2_000.0, settlementsPaid = 0.0, settlementsReceived = 0.0, netBalance = 1_000.0),
            MemberGroupBalance("Vikram", totalPaid = 0.0, fairShare = 2_000.0, settlementsPaid = 0.0, settlementsReceived = 0.0, netBalance = -2_000.0),
            MemberGroupBalance("Neha", totalPaid = 0.0, fairShare = 2_000.0, settlementsPaid = 0.0, settlementsReceived = 0.0, netBalance = -2_000.0)
        )
        val transfers = SplitGroupEngine.computeMinimumSettlementTransfers(balances)
        // With 4 members (2 creditors, 2 debtors), maximum needed is 3 transfers and sum must equal 4,000
        assertTrue("Expected <= 3 minimal transfers, got ${transfers.size}", transfers.size <= 3)
        assertEquals(4_000.0, transfers.sumOf { it.amount }, 0.001)

        // Exact 1-for-1 match shortcut: +1500 & -1500 should settle in a single direct transfer alongside another pair
        val paired = listOf(
            MemberGroupBalance("Me", 1_500.0, 0.0, 0.0, 0.0, 1_500.0),
            MemberGroupBalance("Asha", 0.0, 1_500.0, 0.0, 0.0, -1_500.0),
            MemberGroupBalance("Vikram", 800.0, 0.0, 0.0, 0.0, 800.0),
            MemberGroupBalance("Neha", 0.0, 800.0, 0.0, 0.0, -800.0)
        )
        val pairedTransfers = SplitGroupEngine.computeMinimumSettlementTransfers(paired)
        assertEquals(2, pairedTransfers.size)
        assertTrue(pairedTransfers.any { it.fromMember == "Asha" && it.toMember == "Me" && it.amount == 1_500.0 })
        assertTrue(pairedTransfers.any { it.fromMember == "Neha" && it.toMember == "Vikram" && it.amount == 800.0 })
    }

    @Test
    fun splitExpenseSeparatesMyShareFromFriendsReimbursementInAnalyticsBudgetsSettleUpAndDeleteReversal() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val db = Room.inMemoryDatabaseBuilder(context, ExpenseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val prefs = PreferencesRepository(context)
            val repo = ExpenseRepository(db.expenseDao(), prefs, db)

            repo.saveAccount(AccountEntity(1L, "HDFC Savings", 10_000.0))
            repo.saveCategory(null, CategoryEntity("Food", "🍔", "#F97316", budgetLimit = 5_000.0))

            val groupId = repo.saveSplitGroup(
                name = "Goa Trip",
                groupType = SplitGroupType.TRIP.code,
                members = listOf("Me", "Asha", "Vikram"),
                selfMemberName = "Me"
            )
            val group = db.expenseDao().getSplitGroupById(groupId)!!

            // 1. User pays ₹3,000 dinner equal split (₹1,000 each) from HDFC Savings
            val shares = SplitGroupEngine.computeEqualSplit(3_000.0, listOf("Me", "Asha", "Vikram"))
            val expId = repo.addSplitExpense(
                group = group,
                title = "Beach Shack Dinner",
                totalAmount = 3_000.0,
                category = "Food",
                dateYmd = "2026-04-12",
                paidByMember = "Me",
                splitMode = SplitMode.EQUAL,
                shares = shares,
                accountKey = "a:1"
            )

            // Account balance drops by full ₹3,000
            assertEquals(7_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)

            // Only ₹1,000 counts as my Food consumption & budget spending; friends' ₹2,000 is excluded
            val txs = db.expenseDao().getAllTransactions()
            val summary = FinancialAnalyticsEngine.summarizePeriod(
                transactions = txs,
                transfers = emptyList(),
                accounts = db.expenseDao().getAllAccounts(),
                startYmd = "2026-04-01",
                endYmd = "2026-04-30"
            )
            assertEquals(1_000.0, summary.consumptionExpenses, 0.01)
            assertEquals(1_000.0, summary.totalRealExpenses, 0.01)
            assertEquals(2_000.0, summary.reimbursementsTotal, 0.01)

            val budgets = BudgetPlannerEngine.evaluateCategoryBudgets(
                categories = db.expenseDao().getAllCategories(),
                transactions = txs,
                year = 2026,
                monthZeroBased = Calendar.APRIL,
                todayYmd = "2026-04-15"
            )
            val foodBudget = budgets.single { it.category.name == "Food" }
            assertEquals(1_000.0, foodBudget.spent, 0.01)

            // Group summary before settlement: Me is owed +2,000
            val groupSummaryBefore = SplitGroupEngine.summarizeGroup(
                group = group,
                expenses = db.expenseDao().getSplitExpensesForGroup(groupId),
                shares = db.expenseDao().getAllSplitShares()
            )
            assertEquals(3_000.0, groupSummaryBefore.totalGroupSpend, 0.01)
            assertEquals(1_000.0, groupSummaryBefore.myTotalConsumptionShare, 0.01)
            assertEquals(2_000.0, groupSummaryBefore.friendsShareTotal, 0.01)
            assertEquals(2_000.0, groupSummaryBefore.myNetBalance, 0.01)
            assertEquals(2, groupSummaryBefore.suggestedTransfers.size)

            // 2. Asha settles ₹1,000 to Me -> bank goes up to ₹8,000, income remains ₹0, Me net balance drops to +₹1,000
            repo.recordSplitSettlement(
                group = group,
                fromMember = "Asha",
                toMember = "Me",
                amount = 1_000.0,
                dateYmd = "2026-04-14",
                accountKey = "a:1"
            )
            assertEquals(8_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)
            val summaryAfterSettle = FinancialAnalyticsEngine.summarizePeriod(
                transactions = db.expenseDao().getAllTransactions(),
                transfers = emptyList(),
                accounts = db.expenseDao().getAllAccounts(),
                startYmd = "2026-04-01",
                endYmd = "2026-04-30"
            )
            assertEquals(0.0, summaryAfterSettle.totalIncome, 0.01)
            assertEquals(1_000.0, summaryAfterSettle.consumptionExpenses, 0.01)

            val groupSummaryAfter = SplitGroupEngine.summarizeGroup(
                group = group,
                expenses = db.expenseDao().getSplitExpensesForGroup(groupId),
                shares = db.expenseDao().getAllSplitShares()
            )
            assertEquals(1_000.0, groupSummaryAfter.myNetBalance, 0.01)
            assertEquals(1, groupSummaryAfter.suggestedTransfers.size)
            assertEquals("Vikram", groupSummaryAfter.suggestedTransfers.single().fromMember)

            // 3. Delete the original split expense -> both linked transactions reverse (-1) cleanly
            val expRow = db.expenseDao().getSplitExpensesForGroup(groupId).first { it.id == expId }
            repo.deleteSplitExpense(expRow)
            // Only Asha's 1,000 settlement remains on the 10,000 starting account -> 11,000
            assertEquals(11_000.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)

            // 4. Settlement PDF model builds exact balance rows, minimum transfer line, and entry rows
            val pdfModel = SplitSettlementPdfGenerator.buildSettlementModel(
                summary = groupSummaryAfter,
                expenses = db.expenseDao().getSplitExpensesForGroup(groupId),
                shares = db.expenseDao().getAllSplitShares(),
                currency = "₹"
            )
            assertTrue(pdfModel.titleLine.contains("Goa Trip"))
            assertEquals(3, pdfModel.balanceRows.size)
            assertEquals(1, pdfModel.transferLines.size)
            assertTrue(pdfModel.transferLines.single().contains("Vikram"))
            assertTrue(pdfModel.transferLines.single().contains("Me"))
            assertEquals(1, pdfModel.entryRows.size)
            assertTrue(pdfModel.entryRows.single().detailLine.contains("Asha"))
        } finally {
            db.close()
        }
    }
}
