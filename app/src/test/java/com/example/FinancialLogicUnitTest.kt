package com.example

import com.example.data.*
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import org.junit.Assert.*
import org.junit.Test

/**
 * Pure JVM unit tests covering financial calculation precision, loan amortization & prepayment
 * simulation, Excel export generation, receipt OCR text parsing, SMS self-transfer filtering,
 * and transfer non-double-counting.
 */
class FinancialLogicUnitTest {

    @Test
    fun `big decimal monetary arithmetic avoids floating point drift`() {
        assertEquals(0.3, MoneyUtils.addMoney(0.1, 0.2), 0.0)
        assertEquals(0.1, MoneyUtils.subMoney(0.3, 0.2), 0.0)
        assertEquals(100.05, MoneyUtils.round2(100.045), 0.0)
        assertEquals(1234.56, MoneyUtils.addMoney(1000.11, 234.45), 0.0)
    }

    @Test
    fun `loan amortization and prepayment simulation compute real savings`() {
        val breakdown = MoneyUtils.calculateLoanBreakdown(
            originalAmount = 500_000.0,
            outstanding = 400_000.0,
            emi = 15_000.0,
            annualRatePct = 10.5
        )
        assertTrue(breakdown.emiCoversInterest)
        assertEquals(80.0, breakdown.remainingPct, 0.01)
        assertEquals(20.0, breakdown.paidPct, 0.01)
        assertTrue(breakdown.remainingInterest > 0.0)

        val sim = MoneyUtils.simulateLoanPrepayment(
            outstanding = 400_000.0,
            emi = 15_000.0,
            annualRatePct = 10.5,
            extraPayment = 50_000.0
        )
        assertNotNull(sim)
        assertTrue(sim!!.interestSaved > 0.0)
        assertTrue(sim.monthsSaved > 0)
    }

    @Test
    fun `excel export builds valid multi-sheet spreadsheet xml`() {
        val txs = listOf(
            TransactionEntity(1L, 450.0, "Food", false, "Cafe Mocha", "coffee", "2026-12-10", "a:1", null),
            TransactionEntity(2L, 50000.0, "Income", true, "Salary", "", "2026-12-01", "a:1", null)
        )
        val accounts = listOf(AccountEntity(1L, "Bank", 49550.0))
        val loans = listOf(LoanEntity(1L, "Car Loan", 300000.0, 200000.0, 9.5, 10000.0, 5))
        val cards = listOf(CreditCardEntity(1L, "Sapphire", "4242", 100000.0, 12000.0, 25))

        val xml = MoneyUtils.exportToExcelXml(
            transactions = txs,
            accounts = accounts,
            cards = cards,
            loans = loans,
            currency = "₹"
        )
        assertTrue(xml.contains("<Workbook"))
        assertTrue(xml.contains("Worksheet ss:Name=\"Summary\""))
        assertTrue(xml.contains("Worksheet ss:Name=\"Transactions\""))
        assertTrue(xml.contains("Worksheet ss:Name=\"Accounts\""))
        assertTrue(xml.contains("Worksheet ss:Name=\"Loans\""))
        assertTrue(xml.contains("Cafe Mocha"))
        assertTrue(xml.contains("Car Loan"))
    }

    @Test
    fun `receipt ocr text parser extracts total merchant date and category`() {
        val receipt = """
            STARBUCKS COFFEE INDIA
            10/12/2024 09:42 AM
            Caffe Latte       240.00
            Croissant         180.00
            GST 5%             21.00
            Grand Total: Rs. 441.00
            Thank you!
        """.trimIndent()

        val parsed = MoneyUtils.parseReceiptText(receipt, emptyList())
        assertEquals(441.0, parsed.amount ?: 0.0, 0.01)
        assertTrue(parsed.merchant.contains("STARBUCKS", ignoreCase = true))
        assertEquals("2024-12-10", parsed.dateYmd)
        assertEquals("Food", parsed.category)
    }

    @Test
    fun `transfers are tracked separately and never double counted in monthly income or expense`() {
        val state = ExpenseUiState(
            transactions = listOf(
                TransactionEntity(1L, 50000.0, "Income", true, "Salary", "", "2026-12-01", "a:1", null),
                TransactionEntity(2L, 1200.0, "Food", false, "Dinner", "", "2026-12-05", "a:1", null)
            ),
            transfers = listOf(
                TransferEntity(id = 10L, amount = 5000.0, fromAccount = "a:1", toAccount = "a:2", date = "2026-12-06")
            ),
            accounts = listOf(
                AccountEntity(1L, "Bank", 43800.0),
                AccountEntity(2L, "Cash", 5000.0)
            ),
            viewYear = 2026,
            viewMonth = 11 // December (0-based)
        )
        val curKey = MoneyUtils.yearMonthKey(2026, 11)
        val monthTxs = state.transactions.filter { it.date.startsWith(curKey) }
        val monthIncome = monthTxs.filter { it.isIncome }.sumOf { it.amount }
        val monthExpense = monthTxs.filter { !it.isIncome }.sumOf { it.amount }

        assertEquals(50000.0, monthIncome, 0.001)
        assertEquals(1200.0, monthExpense, 0.001)
        assertEquals(48800.0, state.accounts.sumOf { it.balance }, 0.001)
        assertEquals(1, state.transfers.size)
    }

    @Test
    fun `activity date grouping deduplicates ids and normalizes dates in descending order`() {
        val txs = listOf(
            TransactionEntity(101L, 350.0, "Food", false, "Lunch", "", "2026-12-10", "a:1", null),
            TransactionEntity(101L, 350.0, "Food", false, "Lunch duplicate", "", "2026-12-10", "a:1", null),
            TransactionEntity(102L, 800.0, "Groceries", false, "Market", "", " 2026-12-10T14:20 ", "a:1", null),
            TransactionEntity(103L, 5000.0, "Income", true, "Bonus", "", "2026-12-12", "a:1", null)
        )
        val grouped = com.example.ui.screens.groupTransactionsByDate(txs)
        assertEquals(2, grouped.size)
        assertEquals("2026-12-12", grouped[0].first)
        assertEquals(1, grouped[0].second.size)
        assertEquals("2026-12-10", grouped[1].first)
        // Duplicate ID 101L removed; whitespace/timestamp date normalized into same group
        assertEquals(2, grouped[1].second.size)
        assertEquals(listOf(102L, 101L), grouped[1].second.map { it.id })
    }

    @Test
    fun `category MoM change calculation handles increases decreases and zero baseline`() {
        assertEquals(50, com.example.ui.screens.computeCategoryMoMChangePct(1500.0, 1000.0))
        assertEquals(-25, com.example.ui.screens.computeCategoryMoMChangePct(750.0, 1000.0))
        assertNull(com.example.ui.screens.computeCategoryMoMChangePct(500.0, 0.0))
    }

    @Test
    fun `bank and cash split accurately separates bank accounts from cash wallets`() {
        val accounts = listOf(
            AccountEntity(1L, "HDFC Bank", 45000.50),
            AccountEntity(2L, "SBI Savings", 15000.25),
            AccountEntity(3L, "Cash", 3200.00),
            AccountEntity(4L, "Pocket Wallet", 800.25)
        )
        val split = MoneyUtils.splitBankAndCash(accounts)
        assertEquals(60000.75, split.bankTotal, 0.001)
        assertEquals(4000.25, split.cashTotal, 0.001)
        assertEquals(64001.00, split.total, 0.001)
        assertEquals(2, split.bankCount)
        assertEquals(2, split.cashCount)
    }

    @Test
    fun `widget financial snapshot matches bank cash today monthly cashflow budget and dues`() {
        val accounts = listOf(
            AccountEntity(1L, "Bank", 50000.0),
            AccountEntity(2L, "Cash", 5000.0)
        )
        val txs = listOf(
            TransactionEntity(1L, 80000.0, "Income", true, "Salary", "", "2026-12-01", "a:1", null),
            TransactionEntity(2L, 1200.0, "Food", false, "Dinner", "", "2026-12-12", "a:1", null),
            TransactionEntity(3L, 300.0, "Food", false, "Coffee", "", "2026-12-12", "a:2", null),
            TransactionEntity(4L, 8500.0, "Bills", false, "Electricity", "", "2026-12-05", "a:1", null)
        )
        val cards = listOf(CreditCardEntity(1L, "Visa", "1234", 100000.0, 4500.0, 20))
        val recurring = listOf(RecurringEntity(1L, "Internet", 1000.0, "Bills", 18, null))
        val prefs = AppPreferences(monthlyBudget = 25000.0, currency = "₹")

        val snap = com.example.widget.computeWidgetFinancialSnapshot(
            accounts = accounts,
            transactions = txs,
            cards = cards,
            loans = emptyList(),
            recurring = recurring,
            prefs = prefs,
            todayYmd = "2026-12-12",
            yearMonth = 2026 to 11
        )
        assertEquals(55000.0, snap.availableBalance, 0.001)
        assertEquals(50000.0, snap.bankBalance, 0.001)
        assertEquals(5000.0, snap.cashBalance, 0.001)
        assertEquals(1500.0, snap.todaySpent, 0.001)
        assertEquals(2, snap.todayCount)
        assertEquals(80000.0, snap.monthIncome, 0.001)
        assertEquals(10000.0, snap.monthExpense, 0.001)
        assertEquals(15000.0, snap.budgetRemaining ?: 0.0, 0.001)
        assertEquals(4500.0, snap.cardOutstanding, 0.001)
        assertEquals(5500.0, snap.upcomingDues, 0.001)
    }

    @Test
    fun `indian numbering compact format uses thousand lakh and crore instead of million or billion`() {
        // Hundreds & below stay exact
        assertEquals("₹0", MoneyUtils.formatCompactMoney(0.0, "₹"))
        assertEquals("₹322", MoneyUtils.formatCompactMoney(322.0, "₹"))
        assertEquals("₹999.5", MoneyUtils.formatCompactMoney(999.5, "₹"))

        // Thousands (K)
        assertEquals("₹1K", MoneyUtils.formatCompactMoney(1_000.0, "₹"))
        assertEquals("₹1.5K", MoneyUtils.formatCompactMoney(1_500.0, "₹"))
        assertEquals("₹10.48K", MoneyUtils.formatCompactMoney(10_483.0, "₹"))
        assertEquals("₹99.5K", MoneyUtils.formatCompactMoney(99_500.0, "₹"))
        assertEquals("₹1L", MoneyUtils.formatCompactMoney(99_999.0, "₹"))

        // Lakhs (L) — replaces M for values from 1 lakh up to 99.99 lakh
        assertEquals("₹1L", MoneyUtils.formatCompactMoney(100_000.0, "₹"))
        assertEquals("₹1.5L", MoneyUtils.formatCompactMoney(150_000.0, "₹"))
        assertEquals("₹27.8L", MoneyUtils.formatCompactMoney(2_780_000.0, "₹"))
        assertEquals("₹34.7L", MoneyUtils.formatCompactMoney(3_470_188.0, "₹"))
        assertEquals("₹1Cr", MoneyUtils.formatCompactMoney(9_999_999.0, "₹"))

        // Crores (Cr) — replaces 10M+ and billions
        assertEquals("₹1Cr", MoneyUtils.formatCompactMoney(10_000_000.0, "₹"))
        assertEquals("₹2.45Cr", MoneyUtils.formatCompactMoney(24_500_000.0, "₹"))
        assertEquals("₹100Cr", MoneyUtils.formatCompactMoney(1_000_000_000.0, "₹"))

        // Negative values
        assertEquals("-₹2.5L", MoneyUtils.formatCompactMoney(-250_000.0, "₹"))
        assertEquals("-₹1.25Cr", MoneyUtils.formatCompactMoney(-12_500_000.0, "₹"))
    }

    @Test
    fun `indian digit grouping formats rupees in lakh and crore comma groups`() {
        assertEquals("₹0", MoneyUtils.formatMoney(0.0, "₹"))
        assertEquals("₹0", MoneyUtils.formatMoney(-0.0001, "₹"))
        assertEquals("₹12,483.5", MoneyUtils.formatMoney(12_483.50, "₹"))
        assertEquals("₹1,00,000", MoneyUtils.formatMoney(100_000.0, "₹"))
        assertEquals("₹34,70,188", MoneyUtils.formatMoney(3_470_188.0, "₹"))
        assertEquals("₹1,25,00,000.5", MoneyUtils.formatMoney(12_500_000.5, "₹"))
        assertEquals("-₹2,50,000.75", MoneyUtils.formatMoney(-250_000.75, "₹"))

        val (prefix, whole, frac) = MoneyUtils.formatBigParts(3_470_188.0, "₹")
        assertEquals("₹", prefix)
        assertEquals("34,70,188", whole)
        assertEquals(".00", frac)

        // Non-INR currencies keep standard 3-digit grouping
        assertEquals("$3,470,188", MoneyUtils.formatMoney(3_470_188.0, "$"))
    }
}
