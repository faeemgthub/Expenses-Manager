package com.example.domain

import com.example.data.TransactionEntity
import kotlin.math.max
import kotlin.math.min

/**
 * Result of computing a loan EMI principal/interest breakdown, supporting either
 * a user-entered lender-statement interest figure or the reducing-balance formula estimate.
 */
data class LoanEmiComputation(
    val emiAmount: Double,
    val interestPart: Double,
    val principalPart: Double,
    val balanceBefore: Double,
    val balanceAfterEmi: Double,
    val isInterestFromStatement: Boolean
)

/**
 * Pure, deterministic balance-ledger arithmetic shared by [com.example.data.ExpenseRepository]
 * and pure-JVM unit tests.
 *
 * Design invariant (exact reversibility):
 * - Account balances, credit card outstandings, and loan outstandings are NEVER clamped with
 *   `max(0.0, ...)` during transaction apply/reverse operations. A negative card or loan
 *   outstanding accurately records an overpayment / credit balance, ensuring that any sequence
 *   of create -> edit -> delete -> restore returns every account, card, and loan to its exact
 *   pre-existing balance with zero drift.
 */
object BalanceLedgerCalculator {

    fun hasNoBalanceTag(tags: String): Boolean =
        tags.split(Regex("""\s*,\s*""")).any { it.trim().equals("no-bal", ignoreCase = true) }

    fun hasLoanNoBalanceTag(tags: String): Boolean =
        tags.split(Regex("""\s*,\s*""")).any { it.trim().equals("loan_no_bal", ignoreCase = true) }

    fun hasCardNoBalanceTag(tags: String): Boolean =
        tags.split(Regex("""\s*,\s*""")).any { it.trim().equals("card_no_bal", ignoreCase = true) }

    fun adjustAccountBalance(currentBalance: Double, delta: Double): Double =
        MoneyUtils.addMoney(currentBalance, delta)

    /**
     * Adjusts a credit card's outstanding balance for a transaction delta:
     * - Spending on card: `delta < 0` -> `outstanding` increases (`subMoney(out, -amt) = out + amt`).
     * - Refund/credit on card: `delta > 0` -> `outstanding` decreases (may become negative to record credit balance).
     */
    fun adjustCardOutstanding(currentOutstanding: Double, delta: Double): Double =
        MoneyUtils.subMoney(currentOutstanding, delta)

    /**
     * Applies or reverses a credit-card bill payment (`sign = +1` applies, `sign = -1` reverses).
     * Never clamps at 0.0 so overpayments and subsequent deletions/edits are exactly reversible.
     */
    fun applyCardBillPayment(currentOutstanding: Double, paymentAmount: Double, sign: Int): Double =
        if (sign > 0) {
            MoneyUtils.subMoney(currentOutstanding, paymentAmount)
        } else {
            MoneyUtils.addMoney(currentOutstanding, paymentAmount)
        }

    /**
     * Applies or reverses a loan principal payment (`sign = +1` applies, `sign = -1` reverses).
     * Never clamps at 0.0 so overpayments and subsequent deletions/edits are exactly reversible.
     */
    fun applyLoanPrincipalEffect(currentOutstanding: Double, principalEffect: Double, sign: Int): Double =
        if (sign > 0) {
            MoneyUtils.subMoney(currentOutstanding, principalEffect)
        } else {
            MoneyUtils.addMoney(currentOutstanding, principalEffect)
        }

    /**
     * Computes the EMI principal/interest split for a loan payment.
     *
     * If [manualInterestOverride] is provided (from the user's lender statement), that exact
     * interest figure is used instead of the formula estimate (`principal = emi - interest`).
     * Otherwise, reducing-balance monthly interest is estimated from `max(0.0, balanceBefore)`.
     * [balanceAfterEmi] is never clamped at 0.0 so delete/edit/restore remain exactly reversible.
     */
    fun computeLoanEmiSplit(
        balanceBefore: Double,
        annualRate: Double,
        emiAmount: Double,
        manualInterestOverride: Double? = null
    ): LoanEmiComputation {
        val safeEmi = MoneyUtils.round2(emiAmount)
        require(safeEmi > 0.0 && !safeEmi.isNaN() && !safeEmi.isInfinite()) {
            "EMI amount must be positive"
        }
        val safeBalBefore = MoneyUtils.round2(balanceBefore)
        val isFromStatement = manualInterestOverride != null &&
            !manualInterestOverride.isNaN() &&
            !manualInterestOverride.isInfinite()

        val actualInterest = if (manualInterestOverride != null && !manualInterestOverride.isNaN() && !manualInterestOverride.isInfinite()) {
            val entered = MoneyUtils.round2(manualInterestOverride)
            require(entered >= 0.0 && entered <= safeEmi) {
                "Interest portion must be between 0 and the EMI amount"
            }
            entered
        } else {
            val accrued = MoneyUtils.round2(max(0.0, safeBalBefore) * max(0.0, annualRate) / 1200.0)
            min(safeEmi, accrued)
        }
        val emiPrincipal = MoneyUtils.subMoney(safeEmi, actualInterest)
        val balanceAfterEmi = MoneyUtils.subMoney(safeBalBefore, emiPrincipal)

        return LoanEmiComputation(
            emiAmount = safeEmi,
            interestPart = actualInterest,
            principalPart = emiPrincipal,
            balanceBefore = safeBalBefore,
            balanceAfterEmi = balanceAfterEmi,
            isInterestFromStatement = isFromStatement
        )
    }

    /**
     * Determines the principal amount to apply/reverse on a linked loan for a transaction.
     * When explicit split columns (`principalPart`, `interestPart`, or `chargesPart`) are stored,
     * `principalPart` is used verbatim (including `0.0` for an interest-only partial EMI).
     */
    fun resolveLoanPrincipalEffect(tx: TransactionEntity): Double =
        if (tx.principalPart > 0.0 || tx.interestPart > 0.0 || tx.chargesPart > 0.0) {
            tx.principalPart
        } else {
            tx.amount
        }

    /**
     * In-memory mirror of `ExpenseRepository.applyTxBalanceEffect` for deterministic verification
     * of create -> edit -> delete -> restore balance reversibility.
     */
    fun applyTransactionEffect(
        tx: TransactionEntity,
        sign: Int,
        accounts: MutableMap<Long, Double>,
        cards: MutableMap<Long, Double>,
        loans: MutableMap<Long, Double>
    ) {
        if (hasNoBalanceTag(tx.tags)) return
        if (tx.paymentMode.isNotBlank()) {
            val delta = sign * (if (tx.isIncome) tx.amount else -tx.amount)
            when {
                tx.paymentMode.startsWith("a:") -> {
                    val id = tx.paymentMode.removePrefix("a:").toLongOrNull()
                    if (id != null && accounts.containsKey(id)) {
                        accounts[id] = adjustAccountBalance(accounts.getValue(id), delta)
                    }
                }
                tx.paymentMode.startsWith("c:") -> {
                    val id = tx.paymentMode.removePrefix("c:").toLongOrNull()
                    if (id != null && cards.containsKey(id)) {
                        cards[id] = adjustCardOutstanding(cards.getValue(id), delta)
                    }
                }
            }
        }
        if (MoneyUtils.isCardBillPayment(tx) && !hasCardNoBalanceTag(tx.tags)) {
            val cardId = MoneyUtils.extractCardIdFromTags(tx.tags)
            if (cardId != null && cards.containsKey(cardId)) {
                cards[cardId] = applyCardBillPayment(cards.getValue(cardId), tx.amount, sign)
            }
        }
        val loanId = FinancialAnalyticsEngine.extractLoanIdFromTags(tx.tags)
        if (loanId != null && !tx.isIncome && !hasLoanNoBalanceTag(tx.tags) && loans.containsKey(loanId)) {
            val principalEffect = resolveLoanPrincipalEffect(tx)
            loans[loanId] = applyLoanPrincipalEffect(loans.getValue(loanId), principalEffect, sign)
        }
    }
}
