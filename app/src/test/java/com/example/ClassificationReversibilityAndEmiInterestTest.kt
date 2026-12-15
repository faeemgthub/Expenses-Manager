package com.example

import com.example.data.AccountEntity
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import com.example.domain.BalanceLedgerCalculator
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Unit tests verifying:
 * - FIX 1: Whole-word regex transaction classification (no substring false positives),
 *          insurance checked before loan EMI, strict loan-EMI tag/link gating,
 *          and Auto-classified detection without rewriting stored records.
 * - FIX 2: Exact reversibility of account, credit-card, and loan balances across
 *          create, edit, delete, and restore (including overpayments past 0.0).
 * - FIX 3: Manual lender-statement EMI interest entry overriding the formula estimate.
 */
class ClassificationReversibilityAndEmiInterestTest {

    // =========================================================================
    // FIX 1: WHOLE-WORD REGEX CLASSIFICATION & AUTO-CLASSIFIED DETECTION
    // =========================================================================

    @Test
    fun wholeWordClassificationEliminatesSubstringFalsePositives() {
        val netflix = TransactionEntity(1L, 649.0, "Entertainment", false, "Netflix", "", "2026-12-01", "c:1")
        val giftCard = TransactionEntity(2L, 2000.0, "Shopping", false, "Gift card", "", "2026-12-02", "a:1")
        val sbiCardBillUntagged = TransactionEntity(3L, 12500.0, "Bills", false, "SBI card bill", "", "2026-12-03", "a:1")
        val chemist = TransactionEntity(4L, 480.0, "Health", false, "Chemist", "", "2026-12-04", "a:1")
        val emirates = TransactionEntity(5L, 42000.0, "Travel", false, "Emirates", "", "2026-12-05", "c:1")
        val axisMaxLifePremium = TransactionEntity(6L, 18500.0, "Bills", false, "Axis Max Life Premium", "", "2026-12-06", "a:1")
        val publicBus = TransactionEntity(7L, 45.0, "Transport", false, "Public bus", "", "2026-12-07", "a:2")

        // Additional substring edge cases mentioned in audit
        val police = TransactionEntity(8L, 500.0, "Other", false, "Police challan", "", "2026-12-08", "a:1")
        val gemini = TransactionEntity(9L, 1950.0, "Bills", false, "Gemini Advanced", "", "2026-12-09", "c:1")
        val board = TransactionEntity(10L, 1200.0, "Shopping", false, "Carrom board game", "", "2026-12-10", "a:1")

        assertEquals("Netflix must not match 'etf'", TransactionKind.CONSUMPTION_EXPENSE, FinancialAnalyticsEngine.classifyTransaction(netflix))
        assertEquals("Gift card must not match 'rd '", TransactionKind.CONSUMPTION_EXPENSE, FinancialAnalyticsEngine.classifyTransaction(giftCard))
        assertEquals("SBI card bill must not match 'rd ' as investment", TransactionKind.CONSUMPTION_EXPENSE, FinancialAnalyticsEngine.classifyTransaction(sbiCardBillUntagged))
        assertEquals("Chemist must not match 'emi'", TransactionKind.CONSUMPTION_EXPENSE, FinancialAnalyticsEngine.classifyTransaction(chemist))
        assertEquals("Emirates must not match 'emi'", TransactionKind.CONSUMPTION_EXPENSE, FinancialAnalyticsEngine.classifyTransaction(emirates))
        assertEquals("Axis Max Life Premium must classify as Insurance, not Loan EMI", TransactionKind.INSURANCE_PREMIUM, FinancialAnalyticsEngine.classifyTransaction(axisMaxLifePremium))
        assertEquals("Public bus must not match 'lic'", TransactionKind.CONSUMPTION_EXPENSE, FinancialAnalyticsEngine.classifyTransaction(publicBus))

        assertEquals("Police must not match 'lic'", TransactionKind.CONSUMPTION_EXPENSE, FinancialAnalyticsEngine.classifyTransaction(police))
        assertEquals("Gemini must not match 'emi'", TransactionKind.CONSUMPTION_EXPENSE, FinancialAnalyticsEngine.classifyTransaction(gemini))
        assertEquals("Board must not match 'rd '", TransactionKind.CONSUMPTION_EXPENSE, FinancialAnalyticsEngine.classifyTransaction(board))

        // True whole-word investment & insurance keywords still classify accurately
        val ppf = TransactionEntity(11L, 500.0, "Bills", false, "PPF contribution", "", "2026-12-11", "a:1")
        val rd = TransactionEntity(12L, 5000.0, "Bills", false, "RD monthly deposit", "", "2026-12-11", "a:1")
        val goldEtf = TransactionEntity(13L, 3000.0, "Other", false, "Nippon Gold ETF", "", "2026-12-11", "a:1")
        val lic = TransactionEntity(14L, 15000.0, "Bills", false, "LIC Jeevan Anand", "", "2026-12-11", "a:1")
        assertEquals(TransactionKind.INVESTMENT_CONTRIBUTION, FinancialAnalyticsEngine.classifyTransaction(ppf))
        assertEquals(TransactionKind.INVESTMENT_CONTRIBUTION, FinancialAnalyticsEngine.classifyTransaction(rd))
        assertEquals(TransactionKind.INVESTMENT_CONTRIBUTION, FinancialAnalyticsEngine.classifyTransaction(goldEtf))
        assertEquals(TransactionKind.INSURANCE_PREMIUM, FinancialAnalyticsEngine.classifyTransaction(lic))

        // looksLikeMisclassifiedInvestment also uses whole-word matching
        assertFalse(FinancialAnalyticsEngine.looksLikeMisclassifiedInvestment(netflix))
        assertFalse(FinancialAnalyticsEngine.looksLikeMisclassifiedInvestment(giftCard))
        assertFalse(FinancialAnalyticsEngine.looksLikeMisclassifiedInvestment(sbiCardBillUntagged))
        assertTrue(FinancialAnalyticsEngine.looksLikeMisclassifiedInvestment(ppf))
        assertTrue(FinancialAnalyticsEngine.looksLikeMisclassifiedInvestment(rd))
    }

    @Test
    fun loanEmiRequiresLinkedLoanIdOrExplicitEmiOrLoanTag() {
        val untaggedNote = TransactionEntity(1L, 25000.0, "Bills", false, "Home Loan EMI", "", "2026-12-10", "a:1")
        val linkedLoanId = TransactionEntity(2L, 25000.0, "Bills", false, "Monthly installment", "loan:42", "2026-12-10", "a:1")
        val explicitEmiTag = TransactionEntity(3L, 25000.0, "Bills", false, "HDFC auto debit", "emi", "2026-12-10", "a:1")
        val explicitLoanTag = TransactionEntity(4L, 25000.0, "Bills", false, "Car installment", "loan", "2026-12-10", "a:1")
        val explicitTxKind = TransactionEntity(5L, 25000.0, "Bills", false, "Car installment", "", "2026-12-10", "a:1", txKind = TransactionKind.LOAN_EMI_REPAYMENT.name)

        assertEquals(
            "Untagged note mentioning 'Home Loan EMI' must NOT auto-classify as Loan EMI",
            TransactionKind.CONSUMPTION_EXPENSE,
            FinancialAnalyticsEngine.classifyTransaction(untaggedNote)
        )
        assertEquals(TransactionKind.LOAN_EMI_REPAYMENT, FinancialAnalyticsEngine.classifyTransaction(linkedLoanId))
        assertEquals(TransactionKind.LOAN_EMI_REPAYMENT, FinancialAnalyticsEngine.classifyTransaction(explicitEmiTag))
        assertEquals(TransactionKind.LOAN_EMI_REPAYMENT, FinancialAnalyticsEngine.classifyTransaction(explicitLoanTag))
        assertEquals(TransactionKind.LOAN_EMI_REPAYMENT, FinancialAnalyticsEngine.classifyTransaction(explicitTxKind))
    }

    @Test
    fun autoClassifiedFlagIdentifiesInferredEntriesAndClearsAfterOneTapCorrection() {
        val inferredInsurance = TransactionEntity(1L, 18500.0, "Bills", false, "Axis Max Life Premium", "", "2026-12-06", "a:1")
        val inferredPpf = TransactionEntity(2L, 500.0, "Bills", false, "PPF", "", "2026-12-06", "a:1")
        val normalNetflix = TransactionEntity(3L, 649.0, "Entertainment", false, "Netflix", "", "2026-12-06", "c:1")

        assertTrue(FinancialAnalyticsEngine.isAutoClassifiedSpecial(inferredInsurance))
        assertTrue(FinancialAnalyticsEngine.isAutoClassifiedSpecial(inferredPpf))
        assertFalse(FinancialAnalyticsEngine.isAutoClassifiedSpecial(normalNetflix))

        // After one-tap correction sets explicit txKind, badge clears and new classification is honored
        val correctedToExpense = inferredInsurance.copy(txKind = TransactionKind.CONSUMPTION_EXPENSE.name)
        assertFalse(FinancialAnalyticsEngine.isAutoClassifiedSpecial(correctedToExpense))
        assertEquals(TransactionKind.CONSUMPTION_EXPENSE, FinancialAnalyticsEngine.classifyTransaction(correctedToExpense))
    }

    // =========================================================================
    // FIX 2: EXACT REVERSIBILITY WITHOUT max(0.0, ...) CLAMPS
    // =========================================================================

    @Test
    fun creditCardOverpaymentAndRefundAreExactlyReversibleAcrossCreateEditDeleteRestore() {
        val accounts = mutableMapOf(1L to 50_000.0)
        val cards = mutableMapOf(10L to 500.0)
        val loans = mutableMapOf<Long, Double>()

        // 1. Refund/credit on card exceeding current outstanding (500 - 800 = -300 credit balance)
        val refundTx = TransactionEntity(
            id = 101L, amount = 800.0, category = "Refund", isIncome = true,
            note = "Amazon return", tags = "refund", date = "2026-12-05", paymentMode = "c:10"
        )
        BalanceLedgerCalculator.applyTransactionEffect(refundTx, +1, accounts, cards, loans)
        assertEquals(-300.0, cards.getValue(10L), 0.001)

        // Deleting refund restores exact original 500.0 (would have been corrupted to 800.0 with max(0.0, ...)!)
        BalanceLedgerCalculator.applyTransactionEffect(refundTx, -1, accounts, cards, loans)
        assertEquals(500.0, cards.getValue(10L), 0.001)

        // Restore refund -> back to -300.0
        BalanceLedgerCalculator.applyTransactionEffect(refundTx, +1, accounts, cards, loans)
        assertEquals(-300.0, cards.getValue(10L), 0.001)

        // Edit refund from 800 to 1200: reverse old (-1) then apply new (+1) -> 500 - 1200 = -700.0
        val editedRefund = refundTx.copy(amount = 1200.0)
        BalanceLedgerCalculator.applyTransactionEffect(refundTx, -1, accounts, cards, loans)
        BalanceLedgerCalculator.applyTransactionEffect(editedRefund, +1, accounts, cards, loans)
        assertEquals(-700.0, cards.getValue(10L), 0.001)

        // Delete edited refund -> exact 500.0 again
        BalanceLedgerCalculator.applyTransactionEffect(editedRefund, -1, accounts, cards, loans)
        assertEquals(500.0, cards.getValue(10L), 0.001)

        // 2. Credit card bill overpayment from bank account (card 500, pay 1500 -> card -1000, bank 48500)
        val cardBillTx = TransactionEntity(
            id = 102L, amount = 1500.0, category = "Bills", isIncome = false,
            note = "Card bill – SBI", tags = "card-payment,card:10", date = "2026-12-08",
            paymentMode = "a:1", txKind = TransactionKind.CREDIT_CARD_PAYMENT.name
        )
        BalanceLedgerCalculator.applyTransactionEffect(cardBillTx, +1, accounts, cards, loans)
        assertEquals(48_500.0, accounts.getValue(1L), 0.001)
        assertEquals(-1000.0, cards.getValue(10L), 0.001)

        // Delete card bill payment -> exact original bank (50,000) and card (500)
        BalanceLedgerCalculator.applyTransactionEffect(cardBillTx, -1, accounts, cards, loans)
        assertEquals(50_000.0, accounts.getValue(1L), 0.001)
        assertEquals(500.0, cards.getValue(10L), 0.001)

        // Restore card bill payment -> exact (-1000 card, 48500 bank)
        BalanceLedgerCalculator.applyTransactionEffect(cardBillTx, +1, accounts, cards, loans)
        assertEquals(48_500.0, accounts.getValue(1L), 0.001)
        assertEquals(-1000.0, cards.getValue(10L), 0.001)
    }

    @Test
    fun loanOverpaymentAndPartialInterestOnlyEmiAreExactlyReversible() {
        val accounts = mutableMapOf(1L to 100_000.0)
        val cards = mutableMapOf<Long, Double>()
        val loans = mutableMapOf(7L to 5_000.0)

        // EMI whose principal (8,000) exceeds remaining loan balance (5,000) -> balance becomes -3,000 (overpayment)
        val emiTx = TransactionEntity(
            id = 201L, amount = 10_000.0, category = "Bills", isIncome = false,
            note = "EMI – Personal Loan", tags = "emi,loan:7,interest_src:statement",
            date = "2026-12-10", paymentMode = "a:1",
            txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
            principalPart = 8_000.0, interestPart = 2_000.0
        )

        // Apply
        BalanceLedgerCalculator.applyTransactionEffect(emiTx, +1, accounts, cards, loans)
        assertEquals(90_000.0, accounts.getValue(1L), 0.001)
        assertEquals(-3_000.0, loans.getValue(7L), 0.001)

        // Edit: change interest from 2,000 to 3,500 (so principal becomes 6,500)
        val editedEmi = emiTx.copy(principalPart = 6_500.0, interestPart = 3_500.0)
        BalanceLedgerCalculator.applyTransactionEffect(emiTx, -1, accounts, cards, loans)
        BalanceLedgerCalculator.applyTransactionEffect(editedEmi, +1, accounts, cards, loans)
        assertEquals(90_000.0, accounts.getValue(1L), 0.001)
        assertEquals(-1_500.0, loans.getValue(7L), 0.001)

        // Delete edited EMI -> exact original bank (100,000) and loan (5,000)
        BalanceLedgerCalculator.applyTransactionEffect(editedEmi, -1, accounts, cards, loans)
        assertEquals(100_000.0, accounts.getValue(1L), 0.001)
        assertEquals(5_000.0, loans.getValue(7L), 0.001)

        // Restore edited EMI -> back to -1,500
        BalanceLedgerCalculator.applyTransactionEffect(editedEmi, +1, accounts, cards, loans)
        assertEquals(-1_500.0, loans.getValue(7L), 0.001)

        // Delete again to reset to 5,000, then verify partial interest-only EMI (principalPart = 0.0)
        BalanceLedgerCalculator.applyTransactionEffect(editedEmi, -1, accounts, cards, loans)
        val interestOnlyEmi = TransactionEntity(
            id = 202L, amount = 4_000.0, category = "Bills", isIncome = false,
            note = "Partial EMI", tags = "emi,loan:7", date = "2026-12-12", paymentMode = "a:1",
            txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
            principalPart = 0.0, interestPart = 4_000.0
        )
        BalanceLedgerCalculator.applyTransactionEffect(interestOnlyEmi, +1, accounts, cards, loans)
        assertEquals(96_000.0, accounts.getValue(1L), 0.001)
        assertEquals(5_000.0, loans.getValue(7L), 0.001)
        BalanceLedgerCalculator.applyTransactionEffect(interestOnlyEmi, -1, accounts, cards, loans)
        assertEquals(100_000.0, accounts.getValue(1L), 0.001)
        assertEquals(5_000.0, loans.getValue(7L), 0.001)
    }

    // =========================================================================
    // FIX 3: MANUAL LENDER-STATEMENT EMI INTEREST OVERRIDING FORMULA ESTIMATE
    // =========================================================================

    @Test
    fun manualLenderStatementInterestOverridesFormulaEstimateAndFeedsReports() {
        val balanceBefore = 3_454_300.0
        val annualRate = 8.4
        val emiAmount = 29_285.0

        // 1. Default formula estimate (when lender statement interest is omitted)
        val formulaSplit = BalanceLedgerCalculator.computeLoanEmiSplit(
            balanceBefore = balanceBefore,
            annualRate = annualRate,
            emiAmount = emiAmount,
            manualInterestOverride = null
        )
        assertFalse(formulaSplit.isInterestFromStatement)
        assertEquals(24_180.10, formulaSplit.interestPart, 0.01)
        assertEquals(5_104.90, formulaSplit.principalPart, 0.01)
        assertEquals(3_449_195.10, formulaSplit.balanceAfterEmi, 0.01)

        // 2. Manual interest entered from lender statement (e.g. daily-reducing actual interest = 23,712.40)
        val statementSplit = BalanceLedgerCalculator.computeLoanEmiSplit(
            balanceBefore = balanceBefore,
            annualRate = annualRate,
            emiAmount = emiAmount,
            manualInterestOverride = 23_712.40
        )
        assertTrue(statementSplit.isInterestFromStatement)
        assertEquals(23_712.40, statementSplit.interestPart, 0.001)
        assertEquals(5_572.60, statementSplit.principalPart, 0.001)
        assertEquals(3_448_727.40, statementSplit.balanceAfterEmi, 0.001)

        // 3. Zero-interest statement entry (0% no-cost EMI) works cleanly
        val zeroIntSplit = BalanceLedgerCalculator.computeLoanEmiSplit(
            balanceBefore = 12_000.0,
            annualRate = 12.0,
            emiAmount = 2_000.0,
            manualInterestOverride = 0.0
        )
        assertTrue(zeroIntSplit.isInterestFromStatement)
        assertEquals(0.0, zeroIntSplit.interestPart, 0.001)
        assertEquals(2_000.0, zeroIntSplit.principalPart, 0.001)
        assertEquals(10_000.0, zeroIntSplit.balanceAfterEmi, 0.001)

        // 4. Out-of-range statement interest rejected
        try {
            BalanceLedgerCalculator.computeLoanEmiSplit(balanceBefore, annualRate, emiAmount, manualInterestOverride = -50.0)
            fail("Negative statement interest must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
        try {
            BalanceLedgerCalculator.computeLoanEmiSplit(balanceBefore, annualRate, emiAmount, manualInterestOverride = 30_000.0)
            fail("Statement interest exceeding EMI must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected
        }

        // 5. Recorded EMI transaction with statement split is used verbatim in FinancialAnalyticsEngine reports
        val loan = LoanEntity(5L, "Home Loan", 4_000_000.0, statementSplit.balanceAfterEmi, emiAmount, annualRate, 10)
        val emiTx = TransactionEntity(
            id = 301L,
            amount = emiAmount,
            category = "Bills",
            isIncome = false,
            note = "EMI – Home Loan",
            tags = "emi,loan:5,bal_before:$balanceBefore,bal_after:${statementSplit.balanceAfterEmi},rate:$annualRate,interest_src:statement",
            date = "2026-12-10",
            paymentMode = "a:1",
            txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
            principalPart = statementSplit.principalPart,
            interestPart = statementSplit.interestPart
        )
        val detailed = FinancialAnalyticsEngine.splitLoanEmiPaymentDetailed(emiTx, listOf(loan))
        assertFalse("Statement split must be marked actual, not estimated", detailed.isEstimated)
        assertEquals(23_712.40, detailed.interest, 0.001)
        assertEquals(5_572.60, detailed.principal, 0.001)

        val summary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = listOf(
                TransactionEntity(300L, 100_000.0, "Income", true, "Salary", "", "2026-12-01", "a:1"),
                emiTx
            ),
            transfers = emptyList(),
            accounts = listOf(AccountEntity(1L, "Bank", 70_715.0)),
            startYmd = "2026-12-01",
            endYmd = "2026-12-31",
            loans = listOf(loan)
        )
        assertEquals(23_712.40, summary.loanInterestPaid, 0.001)
        assertEquals(5_572.60, summary.loanPrincipalPaid, 0.001)
        assertEquals(23_712.40, summary.totalRealExpenses, 0.001)
        assertFalse(summary.hasEstimatedLoanSplits)
    }
}
