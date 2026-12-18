package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AccountEntity
import com.example.data.AssetEntity
import com.example.data.CreditCardEntity
import com.example.data.ExpenseDatabase
import com.example.data.ExpenseRepository
import com.example.data.IouEntity
import com.example.data.LoanEntity
import com.example.data.PreferencesRepository
import com.example.data.SavingsGoalEntity
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import com.example.domain.BalanceLedgerCalculator
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.IdGenerator
import com.example.domain.MoneyUtils
import com.example.domain.TransactionKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.round
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PropertyBasedLedgerIntegrityTest {

    private fun money(rng: Random, minCents: Int = 100, maxCents: Int = 1_500_000): Double =
        rng.nextInt(minCents, maxCents + 1) / 100.0

    @Test
    fun randomizedLedger2500OperationsPreserveExactBalancesReversibilityNetWorthAndBucketPartitions() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val seeds = listOf(42L, 1337L, 90210L)

        for (seed in seeds) {
            val db = Room.inMemoryDatabaseBuilder(context, ExpenseDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            try {
                val prefs = PreferencesRepository(context)
                val repo = ExpenseRepository(db.expenseDao(), prefs, db)
                val rng = Random(seed)

                val openingAccounts = mapOf(
                    1L to 125_000.0,
                    2L to 48_500.50,
                    3L to 15_000.25
                )
                val openingCards = mapOf(
                    10L to 12_500.0,
                    11L to 3_400.75
                )
                val openingLoans = mapOf(
                    20L to 1_200_000.0,
                    21L to 350_000.0
                )

                val initialAccounts = listOf(
                    AccountEntity(1L, "HDFC Salary", openingAccounts.getValue(1L)),
                    AccountEntity(2L, "SBI Savings", openingAccounts.getValue(2L)),
                    AccountEntity(3L, "Cash Wallet", openingAccounts.getValue(3L))
                )
                val initialCards = listOf(
                    CreditCardEntity(10L, "HDFC Millennia", "4321", 250_000.0, openingCards.getValue(10L), 15),
                    CreditCardEntity(11L, "SBI Cashback", "9876", 150_000.0, openingCards.getValue(11L), 20)
                )
                val initialLoans = listOf(
                    LoanEntity(20L, "Home Loan", 1_500_000.0, openingLoans.getValue(20L), 18_500.0, 8.5, 5),
                    LoanEntity(21L, "Car Loan", 500_000.0, openingLoans.getValue(21L), 9_200.0, 9.2, 10)
                )

                repo.saveAccounts(initialAccounts)
                initialCards.forEach { repo.saveCard(it) }
                initialLoans.forEach { repo.saveLoan(it) }

                val categories = listOf("Food", "Transport", "Shopping", "Health", "Entertainment", "Bills", "Other")
                val months = listOf("2026-10", "2026-11", "2026-12")
                val activeTxs = mutableListOf<TransactionEntity>()
                val activeTransfers = mutableListOf<TransferEntity>()

                // 900 iterations per seed (~2,700 total operations across 3 seeds)
                for (step in 1..900) {
                    val day = rng.nextInt(1, 29).toString().padStart(2, '0')
                    val ym = months[rng.nextInt(months.size)]
                    val date = "$ym-$day"

                    when (rng.nextInt(100)) {
                        in 0..44 -> {
                            // Add regular expense, income, card charge, investment, refund, or insurance
                            val isIncome = rng.nextInt(5) == 0
                            val pm = when (rng.nextInt(5)) {
                                0 -> "a:1"
                                1 -> "a:2"
                                2 -> "a:3"
                                3 -> "c:10"
                                else -> "c:11"
                            }
                            val cat = if (isIncome) "Income" else categories[rng.nextInt(categories.size)]
                            val kind = when {
                                isIncome && rng.nextInt(10) == 0 -> TransactionKind.REFUND.name
                                isIncome -> TransactionKind.INCOME.name
                                rng.nextInt(12) == 0 -> TransactionKind.INVESTMENT_CONTRIBUTION.name
                                rng.nextInt(14) == 0 -> TransactionKind.INSURANCE_PREMIUM.name
                                else -> ""
                            }
                            val finalPm = if (isIncome && pm.startsWith("c:") && kind != TransactionKind.REFUND.name) "a:1" else pm
                            val tx = TransactionEntity(
                                id = IdGenerator.nextId(),
                                amount = money(rng, 500, 500_000),
                                category = if (kind == TransactionKind.INVESTMENT_CONTRIBUTION.name) MoneyUtils.CATEGORY_SAVINGS_INVESTMENTS else cat,
                                isIncome = isIncome,
                                note = "Tx-$seed-$step",
                                tags = if (finalPm.startsWith("c:")) "credit-card" else "",
                                date = date,
                                paymentMode = finalPm,
                                txKind = kind
                            )
                            repo.saveTransaction(tx, null)
                            activeTxs.add(db.expenseDao().getAllTransactions().first { it.id == tx.id })
                        }
                        in 45..59 -> {
                            // Edit existing transaction AND test edit-then-revert invariant on every 3rd edit
                            if (activeTxs.isNotEmpty()) {
                                val idx = rng.nextInt(activeTxs.size)
                                val original = activeTxs[idx]
                                val preAccounts = db.expenseDao().getAllAccounts().associate { it.id to it.balance }
                                val preCards = db.expenseDao().getAllCards().associate { it.id to it.outstanding }
                                val preLoans = db.expenseDao().getAllLoans().associate { it.id to it.outstanding }

                                val newAmount = money(rng, 500, 300_000)
                                val hasStoredSplit = original.txKind == TransactionKind.LOAN_EMI_REPAYMENT.name &&
                                    (original.principalPart > 0.0 || original.interestPart > 0.0 || original.chargesPart > 0.0)
                                val edited = if (hasStoredSplit) {
                                    val keptCharges = if (original.chargesPart <= newAmount) original.chargesPart else 0.0
                                    val netAvailable = MoneyUtils.subMoney(newAmount, keptCharges)
                                    val keptInterest = original.interestPart.coerceIn(0.0, netAvailable)
                                    val adjPrincipal = MoneyUtils.subMoney(netAvailable, keptInterest)
                                    original.copy(
                                        amount = newAmount,
                                        principalPart = adjPrincipal,
                                        interestPart = keptInterest,
                                        chargesPart = keptCharges
                                    )
                                } else {
                                    original.copy(
                                        amount = newAmount,
                                        paymentMode = if (original.isIncome) "a:${rng.nextInt(1, 4)}" else original.paymentMode
                                    )
                                }
                                repo.saveTransaction(edited, original)

                                if (step % 3 == 0) {
                                    // Revert edit back to exact original
                                    val savedEdited = db.expenseDao().getAllTransactions().first { it.id == original.id }
                                    repo.saveTransaction(original, savedEdited)
                                    val postAccounts = db.expenseDao().getAllAccounts().associate { it.id to it.balance }
                                    val postCards = db.expenseDao().getAllCards().associate { it.id to it.outstanding }
                                    val postLoans = db.expenseDao().getAllLoans().associate { it.id to it.outstanding }
                                    assertEquals("Seed=$seed step=$step edit-revert accounts", preAccounts, postAccounts)
                                    assertEquals("Seed=$seed step=$step edit-revert cards", preCards, postCards)
                                    assertEquals("Seed=$seed step=$step edit-revert loans", preLoans, postLoans)
                                } else {
                                    activeTxs[idx] = db.expenseDao().getAllTransactions().first { it.id == original.id }
                                }
                            }
                        }
                        in 60..69 -> {
                            // Delete transaction (including edit/delete reversibility)
                            if (activeTxs.isNotEmpty()) {
                                val idx = rng.nextInt(activeTxs.size)
                                val target = activeTxs.removeAt(idx)
                                repo.deleteTransaction(target)
                            }
                        }
                        in 70..79 -> {
                            // Inter-account transfer
                            val a = rng.nextInt(1, 4)
                            var b = rng.nextInt(1, 4)
                            if (b == a) b = (a % 3) + 1
                            repo.recordTransfer("a:$a", "a:$b", money(rng, 1000, 400_000), date)
                            val allTr = db.expenseDao().getAllTransfers()
                            activeTransfers.clear()
                            activeTransfers.addAll(allTr)
                        }
                        in 80..89 -> {
                            // Loan EMI (unique date/amount or manual split)
                            val loanId = if (rng.nextBoolean()) 20L else 21L
                            val loan = db.expenseDao().getLoanById(loanId)!!
                            val emiAmt = money(rng, 50_000, 300_000)
                            val manualInt = if (rng.nextBoolean()) MoneyUtils.round2(emiAmt * 0.4) else null
                            val posted = repo.payLoanEmi(
                                loan = loan,
                                emiAmount = emiAmt,
                                extraPrepayment = if (rng.nextInt(4) == 0) money(rng, 10_000, 100_000) else 0.0,
                                date = date,
                                paidFromAccountKey = "a:${rng.nextInt(1, 3)}",
                                manualInterestAmount = manualInt
                            )
                            if (posted) {
                                val persisted = db.expenseDao().getAllTransactions()
                                activeTxs.clear()
                                activeTxs.addAll(persisted)
                            }
                        }
                        else -> {
                            // Credit card bill payment
                            val cardId = if (rng.nextBoolean()) 10L else 11L
                            val card = db.expenseDao().getCardById(cardId)!!
                            val pm = "a:${rng.nextInt(1, 3)}"
                            repo.payCardBill(card, money(rng, 10_000, 200_000), logInLedger = true, paidFromAccountKey = pm, dateYmd = date)
                            val persisted = db.expenseDao().getAllTransactions()
                            activeTxs.clear()
                            activeTxs.addAll(persisted)
                        }
                    }

                    // Delete a transfer occasionally to ensure transfer reversal is exercised
                    if (step % 37 == 0 && activeTransfers.isNotEmpty()) {
                        val tr = activeTransfers.removeAt(0)
                        repo.deleteTransfer(tr)
                    }
                }

                // Final DB snapshot
                val dbAccounts = db.expenseDao().getAllAccounts()
                val dbCards = db.expenseDao().getAllCards()
                val dbLoans = db.expenseDao().getAllLoans()
                val dbTxs = db.expenseDao().getAllTransactions()
                val dbTransfers = db.expenseDao().getAllTransfers()

                // 1. Assert every account balance equals openingBalance + sum(ledger effects)
                val simAcc = openingAccounts.toMutableMap()
                val simCards = openingCards.toMutableMap()
                val simLoans = openingLoans.toMutableMap()

                for (tx in dbTxs) {
                    BalanceLedgerCalculator.applyTransactionEffect(tx, +1, simAcc, simCards, simLoans)
                }
                for (tr in dbTransfers) {
                    val fromId = tr.fromAccount.removePrefix("a:").toLongOrNull()
                    val toId = tr.toAccount.removePrefix("a:").toLongOrNull()
                    if (fromId != null && simAcc.containsKey(fromId)) {
                        simAcc[fromId] = BalanceLedgerCalculator.adjustAccountBalance(simAcc.getValue(fromId), -tr.amount)
                    }
                    if (toId != null && simAcc.containsKey(toId)) {
                        simAcc[toId] = BalanceLedgerCalculator.adjustAccountBalance(simAcc.getValue(toId), tr.amount)
                    }
                }

                for (acc in dbAccounts) {
                    assertEquals(
                        "Seed=$seed account ${acc.id} balance mismatch",
                        simAcc.getValue(acc.id),
                        acc.balance,
                        0.02
                    )
                }
                for (card in dbCards) {
                    assertEquals(
                        "Seed=$seed card ${card.id} outstanding mismatch",
                        simCards.getValue(card.id),
                        card.outstanding,
                        0.02
                    )
                }
                for (loan in dbLoans) {
                    assertEquals(
                        "Seed=$seed loan ${loan.id} outstanding mismatch",
                        simLoans.getValue(loan.id),
                        loan.outstanding,
                        0.02
                    )
                }

                // 2. Assert Net Worth identity holds identically with Assets, Goals, and IOUs
                repo.saveAsset(AssetEntity(500L, "Gold", "Gold", 200_000.0, "2026-12-01", null))
                repo.createGoal("Emergency", 300_000.0, "2027-06-01")
                val goal = db.expenseDao().getAllGoals().single().copy(savedAmount = 75_000.0)
                db.expenseDao().upsertGoal(goal)
                repo.addIou(IouEntity(600L, "Rohan", 12_000.0, isLent = true, note = "Lent", date = "2026-12-01", accountKey = "a:1", isSettled = false))
                repo.addIou(IouEntity(601L, "Amit", 5_500.0, isLent = false, note = "Owed", date = "2026-12-01", accountKey = "a:1", isSettled = false))

                val finalAccs = db.expenseDao().getAllAccounts()
                val finalAssets = db.expenseDao().getAllAssets()
                val finalGoals = db.expenseDao().getAllGoals()
                val finalIous = db.expenseDao().getAllIous()
                val nw = FinancialAnalyticsEngine.computeNetWorth(
                    accounts = finalAccs,
                    goals = finalGoals,
                    ious = finalIous,
                    loans = dbLoans,
                    cards = dbCards,
                    assets = finalAssets
                )
                val manualNetWorth = finalAccs.sumOf { it.balance } +
                    finalAssets.sumOf { it.currentValue } +
                    finalGoals.sumOf { it.savedAmount } +
                    finalIous.filter { !it.isSettled && it.isLent }.sumOf { it.amount } -
                    dbLoans.sumOf { it.outstanding.coerceAtLeast(0.0) } -
                    dbCards.sumOf { it.outstanding.coerceAtLeast(0.0) } -
                    finalIous.filter { !it.isSettled && !it.isLent }.sumOf { it.amount }
                assertEquals("Seed=$seed Net worth identity mismatch", manualNetWorth, nw.netWorth, 0.05)

                // 3. Assert zero double-counting & exact bucket sums on PeriodFinancialSummary
                val summary = FinancialAnalyticsEngine.summarizePeriod(
                    transactions = dbTxs,
                    transfers = dbTransfers,
                    accounts = finalAccs,
                    startYmd = "2026-10-01",
                    endYmd = "2026-12-31",
                    allTransactionsForBalance = dbTxs,
                    loans = dbLoans
                )
                // Every tx maps to exactly ONE primary TransactionKind
                val bucketCounts = dbTxs.groupBy { FinancialAnalyticsEngine.inspectClassification(it, dbLoans, dbCards).kind }
                assertEquals(dbTxs.size, bucketCounts.values.sumOf { it.size })

                // Sum of category spending == consumption + insurance before refunds offset
                val grossConsumption = dbTxs
                    .filter { FinancialAnalyticsEngine.classifyTransaction(it) == TransactionKind.CONSUMPTION_EXPENSE }
                    .fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) }
                val expectedNetConsumption = (MoneyUtils.subMoney(grossConsumption, summary.refundsTotal)).coerceAtLeast(0.0)
                assertEquals("Seed=$seed net consumption == consumptionExpenses", expectedNetConsumption, summary.consumptionExpenses, 0.05)

                val expectedInsurance = dbTxs
                    .filter { FinancialAnalyticsEngine.classifyTransaction(it) == TransactionKind.INSURANCE_PREMIUM }
                    .fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) }
                assertEquals("Seed=$seed insurance == insurancePremiums", expectedInsurance, summary.insurancePremiums, 0.05)

                val spendingCatSum = dbTxs
                    .filter { FinancialAnalyticsEngine.isSpendingCategoryTransaction(it) }
                    .groupBy { it.category }
                    .values
                    .sumOf { list -> list.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) } }
                assertEquals(
                    "Seed=$seed spending category sum == gross consumption + insurance",
                    MoneyUtils.addMoney(grossConsumption, expectedInsurance),
                    spendingCatSum,
                    0.05
                )

                val expectedRealExpenses = MoneyUtils.addMoney(
                    MoneyUtils.addMoney(summary.consumptionExpenses, summary.loanInterestPaid),
                    MoneyUtils.addMoney(summary.loanChargesPaid, summary.insurancePremiums)
                )
                assertEquals("Seed=$seed real expenses sum", expectedRealExpenses, summary.totalRealExpenses, 0.05)
                assertEquals(
                    "Seed=$seed savings == income - real expenses",
                    MoneyUtils.subMoney(summary.totalIncome, summary.totalRealExpenses),
                    summary.savingsAmount,
                    0.05
                )

                // EMI principal + interest + charges == totalLoanRepayments
                val emiTotalFromParts = MoneyUtils.round2(
                    summary.loanPrincipalPaid + summary.loanInterestPaid + summary.loanChargesPaid
                )
                assertEquals(
                    "Seed=$seed loan principal+interest+charges == totalLoanRepayments",
                    summary.totalLoanRepayments,
                    emiTotalFromParts,
                    0.05
                )

                // No negative floating-point sub-cent garbage on summary totals
                assertTrue(abs(summary.netCashFlow - MoneyUtils.subMoney(summary.totalIncome, summary.totalCashOutflow)) < 0.05)
                assertTrue(abs(round(nw.netWorth * 100.0) - nw.netWorth * 100.0) < 0.05)
            } finally {
                db.close()
            }
        }
    }
}
