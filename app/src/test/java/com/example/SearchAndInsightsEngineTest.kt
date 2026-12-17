package com.example

import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import com.example.domain.AskDataIntent
import com.example.domain.MoneyUtils
import com.example.domain.SavedSearchPreset
import com.example.domain.SearchAndInsightsEngine
import com.example.domain.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SearchAndInsightsEngineTest {

    private val accounts = listOf(
        AccountEntity(id = 1L, name = "HDFC Bank", balance = 50_000.0),
        AccountEntity(id = 2L, name = "Cash Wallet", balance = 3_500.0)
    )
    private val cards = listOf(
        CreditCardEntity(id = 10L, name = "SBI Card", last4 = "4321", creditLimit = 100_000.0, outstanding = 4_000.0, dueDay = 15)
    )
    private val loans = listOf(
        LoanEntity(id = 100L, name = "Home Loan", originalAmount = 2_000_000.0, outstanding = 1_500_000.0, emi = 25_000.0, interestRate = 8.5, dueDay = 5)
    )

    @Test
    fun enhancedGlobalSearchAndSavedPresetsMatchNotesAmountsAccountsAndNeedsReview() {
        val txs = listOf(
            TransactionEntity(id = 1L, amount = 1499.0, note = "Zomato Dinner", category = "Food", date = "2026-04-10", paymentMode = "a:1", tags = ""),
            TransactionEntity(id = 2L, amount = 649.0, note = "Netflix", category = "Fun", date = "2026-04-12", paymentMode = "c:10", tags = "recurring"),
            TransactionEntity(id = 3L, amount = 8500.0, note = "Imported Row", category = "Other", date = "2026-04-14", paymentMode = "a:1", tags = "needs-review"),
            TransactionEntity(id = 4L, amount = 320.0, note = "Bus ticket", category = "Transport", date = "2026-04-15", paymentMode = "a:2", tags = "")
        )

        // Amount search (plain & comma-formatted)
        assertTrue(SearchAndInsightsEngine.matchesEnhancedSearch(txs[0], "1,499", accounts, cards))
        assertTrue(SearchAndInsightsEngine.matchesEnhancedSearch(txs[0], "1499", accounts, cards))
        // Account / Card name search
        assertTrue(SearchAndInsightsEngine.matchesEnhancedSearch(txs[1], "SBI", accounts, cards))
        assertTrue(SearchAndInsightsEngine.matchesEnhancedSearch(txs[3], "Cash Wallet", accounts, cards))
        // Tag prefix search
        assertTrue(SearchAndInsightsEngine.matchesEnhancedSearch(txs[2], "#needs", accounts, cards))

        // Built-in presets
        val needsReviewPreset = SearchAndInsightsEngine.BUILT_IN_PRESETS.first { it.onlyNeedsReview }
        assertTrue(SearchAndInsightsEngine.matchesPreset(txs[2], needsReviewPreset, accounts, cards))
        assertFalse(SearchAndInsightsEngine.matchesPreset(txs[0], needsReviewPreset, accounts, cards))

        val largeSpendsPreset = SearchAndInsightsEngine.BUILT_IN_PRESETS.first { it.minAmount != null }
        assertTrue(SearchAndInsightsEngine.matchesPreset(txs[2], largeSpendsPreset, accounts, cards))
        assertFalse(SearchAndInsightsEngine.matchesPreset(txs[0], largeSpendsPreset, accounts, cards))

        val subPreset = SearchAndInsightsEngine.BUILT_IN_PRESETS.first { it.onlySubscriptions }
        assertTrue(SearchAndInsightsEngine.matchesPreset(txs[1], subPreset, accounts, cards))
        assertFalse(SearchAndInsightsEngine.matchesPreset(txs[0], subPreset, accounts, cards))

        // Custom preset JSON round-trip
        val custom = SavedSearchPreset(
            id = "p1",
            name = "HDFC Food > 1K",
            category = "Food",
            accountKey = "a:1",
            minAmount = 1000.0
        )
        val decoded = SearchAndInsightsEngine.decodeSavedPresetsJson(
            SearchAndInsightsEngine.encodeSavedPresetsJson(listOf(custom))
        )
        assertEquals(1, decoded.size)
        assertEquals("HDFC Food > 1K", decoded.first().name)
        assertTrue(SearchAndInsightsEngine.matchesPreset(txs[0], decoded.first(), accounts, cards))
    }

    @Test
    fun askYourDataAnswersCategorySpendEmiInterestSavingsAndFallbackDeterministically() {
        val txs = listOf(
            // Current month (May 2026)
            TransactionEntity(id = 10L, amount = 120_000.0, isIncome = true, note = "Salary", category = "Income", date = "2026-05-01", paymentMode = "a:1"),
            TransactionEntity(id = 11L, amount = 4_500.0, note = "Dining Out", category = "Food", date = "2026-05-04", paymentMode = "a:1"),
            TransactionEntity(
                id = 12L,
                amount = 25_000.0,
                note = "Home Loan EMI",
                category = "Bills",
                date = "2026-05-05",
                paymentMode = "a:1",
                tags = "emi,loan:100,interest_src:statement",
                txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
                principalPart = 14_500.0,
                interestPart = 10_500.0
            ),
            // Last month (April 2026)
            TransactionEntity(id = 20L, amount = 100_000.0, isIncome = true, note = "Salary", category = "Income", date = "2026-04-01", paymentMode = "a:1"),
            TransactionEntity(id = 21L, amount = 2_400.0, note = "Grocery Mart", category = "Food", date = "2026-04-06", paymentMode = "a:1"),
            TransactionEntity(id = 22L, amount = 1_100.0, note = "Cafe Coffee", category = "Food", date = "2026-04-18", paymentMode = "a:1"),
            TransactionEntity(
                id = 23L,
                amount = 25_000.0,
                note = "Home Loan EMI",
                category = "Bills",
                date = "2026-04-05",
                paymentMode = "a:1",
                tags = "emi,loan:100,interest_src:statement",
                txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
                principalPart = 14_200.0,
                interestPart = 10_800.0
            )
        )

        val foodLastMonth = SearchAndInsightsEngine.answerQuery(
            rawQuery = "how much on food last month",
            transactions = txs,
            transfers = emptyList(),
            accounts = accounts,
            loans = loans,
            categories = MoneyUtils.DEFAULT_CATEGORIES,
            recurring = emptyList(),
            cards = cards,
            insurances = emptyList(),
            currency = "₹",
            hideBalances = false,
            referenceYear = 2026,
            referenceMonth = 4 // May (0-based)
        )
        assertTrue(foodLastMonth.understood)
        assertEquals(AskDataIntent.CATEGORY_OR_MERCHANT_SPEND, foodLastMonth.intent)
        assertEquals(3_500.0, foodLastMonth.primaryAmount!!, 0.01)
        assertEquals(setOf(21L, 22L), foodLastMonth.matchingTxIds.toSet())

        val emiInterestYear = SearchAndInsightsEngine.answerQuery(
            rawQuery = "total emi interest this year",
            transactions = txs,
            transfers = emptyList(),
            accounts = accounts,
            loans = loans,
            categories = MoneyUtils.DEFAULT_CATEGORIES,
            recurring = emptyList(),
            cards = cards,
            insurances = emptyList(),
            currency = "₹",
            hideBalances = false,
            referenceYear = 2026,
            referenceMonth = 4
        )
        assertTrue(emiInterestYear.understood)
        assertEquals(AskDataIntent.EMI_INTEREST, emiInterestYear.intent)
        assertEquals(21_300.0, emiInterestYear.primaryAmount!!, 0.01)
        assertEquals(setOf(12L, 23L), emiInterestYear.matchingTxIds.toSet())

        val biggestThisMonth = SearchAndInsightsEngine.answerQuery(
            rawQuery = "biggest expense this month",
            transactions = txs,
            transfers = emptyList(),
            accounts = accounts,
            loans = loans,
            categories = MoneyUtils.DEFAULT_CATEGORIES,
            recurring = emptyList(),
            cards = cards,
            insurances = emptyList(),
            currency = "₹",
            hideBalances = false,
            referenceYear = 2026,
            referenceMonth = 4
        )
        assertTrue(biggestThisMonth.understood)
        assertEquals(AskDataIntent.BIGGEST_EXPENSE, biggestThisMonth.intent)
        assertEquals(25_000.0, biggestThisMonth.primaryAmount!!, 0.01)

        val unsupported = SearchAndInsightsEngine.answerQuery(
            rawQuery = "what is the weather tomorrow",
            transactions = txs,
            transfers = emptyList(),
            accounts = accounts,
            loans = loans,
            categories = MoneyUtils.DEFAULT_CATEGORIES,
            recurring = emptyList(),
            cards = cards,
            insurances = emptyList(),
            currency = "₹",
            hideBalances = false,
            referenceYear = 2026,
            referenceMonth = 4
        )
        assertFalse(unsupported.understood)
        assertEquals(AskDataIntent.UNSUPPORTED, unsupported.intent)
        assertTrue(unsupported.suggestions.isNotEmpty())
    }

    @Test
    fun detectsRecurringSubscriptionsAndFlagsPriceIncreases() {
        val txs = listOf(
            TransactionEntity(id = 1L, amount = 499.0, note = "Netflix", category = "Fun", date = "2026-01-10", paymentMode = "c:10"),
            TransactionEntity(id = 2L, amount = 499.0, note = "Netflix", category = "Fun", date = "2026-02-10", paymentMode = "c:10"),
            TransactionEntity(id = 3L, amount = 649.0, note = "Netflix", category = "Fun", date = "2026-03-10", paymentMode = "c:10"),
            TransactionEntity(id = 4L, amount = 199.0, note = "iCloud+", category = "Bills", date = "2026-02-05", paymentMode = "a:1"),
            TransactionEntity(id = 5L, amount = 199.0, note = "iCloud+", category = "Bills", date = "2026-03-05", paymentMode = "a:1"),
            // One-off coffee should not be detected as subscription
            TransactionEntity(id = 6L, amount = 250.0, note = "Blue Tokai", category = "Food", date = "2026-03-02", paymentMode = "a:1")
        )
        val tracked = listOf(RecurringEntity(id = 1L, name = "iCloud+", amount = 199.0, category = "Bills", dayOfMonth = 5))

        val detected = SearchAndInsightsEngine.detectRecurringMerchantsWithPriceChanges(txs, tracked)
        assertEquals(2, detected.size)

        val netflix = detected.first { it.displayName == "Netflix" }
        assertTrue(netflix.hasPriceIncrease)
        assertEquals(499.0, netflix.previousAmount, 0.01)
        assertEquals(649.0, netflix.latestAmount, 0.01)
        assertEquals(150.0, netflix.priceDelta, 0.01)
        assertFalse(netflix.isTrackedInRecurring)

        val icloud = detected.first { it.displayName == "iCloud+" }
        assertFalse(icloud.hasPriceIncrease)
        assertTrue(icloud.isTrackedInRecurring)
    }

    @Test
    fun yearInReviewExcludesInternalTransfersAndSeparatesInvestmentsAndEmiPrincipal() {
        val txs = listOf(
            TransactionEntity(id = 1L, amount = 100_000.0, isIncome = true, note = "Salary", category = "Income", date = "2026-01-01", paymentMode = "a:1"),
            TransactionEntity(id = 2L, amount = 12_000.0, note = "Supermarket", category = "Food", date = "2026-01-12", paymentMode = "a:1"),
            TransactionEntity(
                id = 3L,
                amount = 20_000.0,
                note = "Nifty 50 Index SIP",
                category = MoneyUtils.CATEGORY_SAVINGS_INVESTMENTS,
                date = "2026-02-05",
                paymentMode = "a:1",
                txKind = TransactionKind.INVESTMENT_CONTRIBUTION.name
            ),
            TransactionEntity(
                id = 4L,
                amount = 25_000.0,
                note = "Home Loan EMI",
                category = "Bills",
                date = "2026-02-06",
                paymentMode = "a:1",
                tags = "emi,loan:100,interest_src:statement",
                txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
                principalPart = 15_000.0,
                interestPart = 10_000.0
            ),
            TransactionEntity(id = 5L, amount = 6_000.0, note = "Flight", category = "Transport", date = "2026-03-14", paymentMode = "a:1")
        )
        val transfers = listOf(
            TransferEntity(id = 99L, fromAccount = "a:1", toAccount = "a:2", amount = 5_000.0, date = "2026-02-20")
        )

        val review = SearchAndInsightsEngine.computeYearInReview(
            year = 2026,
            transactions = txs,
            transfers = transfers,
            accounts = accounts,
            loans = loans,
            categories = MoneyUtils.DEFAULT_CATEGORIES
        )

        assertTrue(review.hasData)
        assertEquals(5, review.txCount)
        assertEquals(100_000.0, review.totalIncome, 0.01)
        assertEquals(18_000.0, review.totalConsumption, 0.01)
        assertEquals(15_000.0, review.loanPrincipalPaid, 0.01)
        assertEquals(10_000.0, review.loanInterestPaid, 0.01)
        assertEquals(20_000.0, review.investmentContributions, 0.01)
        // Real expenses = 18k consumption + 10k loan interest = 28k (excludes 20k investment, 15k loan principal, 5k transfer)
        assertEquals(28_000.0, review.totalRealExpenses, 0.01)
        assertEquals(72_000.0, review.netSavings, 0.01)
        assertEquals("Food", review.topCategories.first().category)
        assertNotNull(review.highestSpendMonth)
        assertEquals("Jan", review.highestSpendMonth!!.monthLabel)
    }
}
