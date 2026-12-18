package com.example

import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.HealthTrafficLight
import com.example.domain.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class FinancialHealthAndHelpTest {

    @Test
    fun allFiveFinancialHealthMeasuresReflectHealthyStateAsGreen() {
        val accounts = listOf(AccountEntity(id = 1L, name = "HDFC", balance = 400_000.0))
        val loans = listOf(LoanEntity(id = 10L, name = "Home", originalAmount = 1_000_000.0, outstanding = 800_000.0, interestRate = 8.5, emi = 15_000.0, dueDay = 5))
        val cards = listOf(CreditCardEntity(id = 20L, name = "Millennia", creditLimit = 200_000.0, outstanding = 20_000.0, dueDay = 15))
        val insurances = listOf(InsuranceEntity(id = 30L, name = "Term", type = "Term Life", premiumAmount = 1000.0, frequency = "Yearly", nextDueDate = "2026-10-01"))
        val recurring = listOf(RecurringEntity(id = 40L, name = "Broadband", amount = 999.0, category = "Bills", dayOfMonth = 3))

        val txs = listOf(
            TransactionEntity(1L, 100_000.0, "Income", true, "Salary", "", "2026-04-01", "a:1", txKind = TransactionKind.INCOME.name),
            TransactionEntity(2L, 30_000.0, "Food", false, "Living expenses", "", "2026-04-02", "a:1", txKind = TransactionKind.CONSUMPTION_EXPENSE.name),
            TransactionEntity(
                3L, 15_000.0, "Loan", false, "Home EMI", "emi,loan:10,interest_src:statement",
                "2026-04-05", "a:1", txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
                principalPart = 9_500.0, interestPart = 5_500.0
            ),
            TransactionEntity(4L, 999.0, "Bills", false, "Broadband", "recurring", "2026-04-03", "a:1")
        )

        val summary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = txs,
            transfers = emptyList(),
            accounts = accounts,
            startYmd = "2026-04-01",
            endYmd = "2026-04-30",
            allTransactionsForBalance = txs,
            loans = loans
        )
        val dq = FinancialAnalyticsEngine.scanDataQuality(txs, accounts, loans)
        val health = FinancialAnalyticsEngine.computeFinancialHealthDashboard(
            summary = summary,
            accounts = accounts,
            loans = loans,
            cards = cards,
            insurances = insurances,
            transactions = txs,
            dataQuality = dq,
            recurring = recurring,
            year = 2026,
            monthZeroBased = Calendar.APRIL,
            todayYmd = "2026-04-10"
        )

        assertEquals(5, health.measures.size)
        val byKey = health.measures.associateBy { it.key }
        assertEquals(HealthTrafficLight.GREEN, byKey.getValue("savings_rate").light)
        assertEquals(HealthTrafficLight.GREEN, byKey.getValue("dti").light)
        assertEquals(HealthTrafficLight.GREEN, byKey.getValue("emergency_fund").light)
        assertEquals(HealthTrafficLight.GREEN, byKey.getValue("card_utilisation").light)
        assertEquals(HealthTrafficLight.GREEN, byKey.getValue("on_time_payments").light)
        assertTrue(health.measures.all { it.whatThisMeans.isNotBlank() && it.whatToDo.isNotBlank() })
    }

    @Test
    fun missingEmiInterestTurnsSavingsMeasureAmberAndOverdueDropsOnTimePayments() {
        val accounts = listOf(AccountEntity(id = 1L, name = "Bank", balance = 10_000.0))
        val loans = listOf(LoanEntity(id = 10L, name = "Personal", originalAmount = 500_000.0, outstanding = 400_000.0, interestRate = 12.0, emi = 45_000.0, dueDay = 5))
        val cards = listOf(CreditCardEntity(id = 20L, name = "SBI Card", creditLimit = 100_000.0, outstanding = 75_000.0, dueDay = 8))
        val txs = listOf(
            TransactionEntity(1L, 80_000.0, "Income", true, "Salary", "", "2026-04-01", "a:1", txKind = TransactionKind.INCOME.name),
            TransactionEntity(2L, 20_000.0, "Bills", false, "Rent", "", "2026-04-02", "a:1"),
            // Unsplit EMI (no interestPart, no bal_before) -> missingInterestEmiCount == 1
            TransactionEntity(3L, 45_000.0, "Loan", false, "Personal EMI", "emi,loan:10", "2026-04-05", "a:1", txKind = TransactionKind.LOAN_EMI_REPAYMENT.name)
        )
        val summary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = txs,
            transfers = emptyList(),
            accounts = accounts,
            startYmd = "2026-04-01",
            endYmd = "2026-04-30",
            allTransactionsForBalance = txs,
            loans = loans
        )
        val dq = FinancialAnalyticsEngine.scanDataQuality(txs, accounts, loans)
        val health = FinancialAnalyticsEngine.computeFinancialHealthDashboard(
            summary = summary,
            accounts = accounts,
            loans = loans,
            cards = cards,
            insurances = emptyList(),
            transactions = txs,
            dataQuality = dq,
            year = 2026,
            monthZeroBased = Calendar.APRIL,
            todayYmd = "2026-04-12"
        )
        val byKey = health.measures.associateBy { it.key }
        val savings = byKey.getValue("savings_rate")
        assertEquals(HealthTrafficLight.AMBER, savings.light)
        assertTrue(savings.valueLabel.startsWith("up to "))
        assertEquals(HealthTrafficLight.RED, byKey.getValue("dti").light) // 45k/80k = 56% > 40%
        assertEquals(HealthTrafficLight.RED, byKey.getValue("emergency_fund").light) // 10k vs 65k/mo
        assertEquals(HealthTrafficLight.RED, byKey.getValue("card_utilisation").light) // 75% > 60%
        assertEquals(HealthTrafficLight.RED, byKey.getValue("on_time_payments").light) // card due on 8th unpaid
    }

    @Test
    fun howNumbersAreCalculatedReturnsAllFiveLiveWorkedExamples() {
        val accounts = listOf(AccountEntity(id = 1L, name = "Bank", balance = 120_000.0))
        val loans = listOf(LoanEntity(id = 10L, name = "Car", originalAmount = 400_000.0, outstanding = 200_000.0, interestRate = 9.0, emi = 10_000.0, dueDay = 5))
        val cards = listOf(CreditCardEntity(id = 20L, name = "Card", creditLimit = 100_000.0, outstanding = 5_000.0, dueDay = 15))
        val txs = listOf(
            TransactionEntity(1L, 90_000.0, "Income", true, "Salary", "", "2026-04-01", "a:1", txKind = TransactionKind.INCOME.name),
            TransactionEntity(2L, 25_000.0, "Food", false, "Groceries", "", "2026-04-03", "a:1"),
            TransactionEntity(
                3L, 10_000.0, "Loan", false, "Car EMI", "emi,loan:10",
                "2026-04-05", "a:1", txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
                principalPart = 8_000.0, interestPart = 2_000.0
            ),
            TransactionEntity(4L, 15_000.0, "Investments", false, "Nifty SIP", "", "2026-04-06", "a:1", txKind = TransactionKind.INVESTMENT_CONTRIBUTION.name)
        )
        val summary = FinancialAnalyticsEngine.summarizePeriod(txs, emptyList(), accounts, "2026-04-01", "2026-04-30", txs, loans)
        val nw = FinancialAnalyticsEngine.computeNetWorth(accounts, emptyList(), emptyList(), loans, cards, emptyList())
        val guides = FinancialAnalyticsEngine.computeHowNumbersAreCalculatedExamples(summary, nw, "₹", hideBalances = false)

        assertEquals(listOf("spent", "debt_repaid", "saved", "cash_out", "net_worth"), guides.map { it.key })
        // Spent = 25,000 + 2,000 = 27,000
        assertTrue(guides[0].liveResult.contains("27,000"))
        // Debt repaid = 8,000 principal
        assertTrue(guides[1].liveResult.contains("8,000"))
        // Saved = 90,000 - 27,000 = 63,000
        assertTrue(guides[2].liveResult.contains("63,000"))
        // Cash out = 25,000 + 10,000 + 15,000 = 50,000
        assertTrue(guides[3].liveResult.contains("50,000"))
        // Net worth = 120,000 - 205,000 = -85,000
        assertTrue(guides[4].liveWorkedExample.contains("2,05,000") || guides[4].liveWorkedExample.contains("205,000"))
    }
}
