package com.example.data

import androidx.room.withTransaction
import com.example.domain.BalanceLedgerCalculator
import com.example.domain.DataHealthAuditReport
import com.example.domain.DataHealthEngine
import com.example.domain.DataHealthFinding
import com.example.domain.DataHealthFindingKind
import com.example.domain.DataHealthUndoRecord
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.IdGenerator
import com.example.domain.MoneyUtils
import com.example.domain.SecurityUtils
import com.example.domain.TransactionKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

enum class BackupRestoreMode {
    REPLACE_ALL,
    MERGE_NEWER
}

data class BackupPreviewSummary(
    val backupFormatVersion: Int = 1,
    val schemaVersion: Int,
    val exportedAtMillis: Long,
    val checksumValid: Boolean? = null,
    val transactionsCount: Int,
    val accountsCount: Int,
    val loansCount: Int,
    val cardsCount: Int,
    val insurancesCount: Int,
    val assetsCount: Int = 0,
    val goalsCount: Int = 0,
    val transfersCount: Int = 0
)

class ExpenseRepository(
    private val dao: ExpenseDao,
    private val prefs: PreferencesRepository,
    private val db: ExpenseDatabase? = null
) {
    private suspend fun <T> runAtomic(block: suspend () -> T): T =
        if (db != null) db.withTransaction { block() } else block()
    val transactions: Flow<List<TransactionEntity>> = dao.observeTransactions()
    val categories: Flow<List<CategoryEntity>> = dao.observeCategories()
    val accounts: Flow<List<AccountEntity>> = dao.observeAccounts()
    val loans: Flow<List<LoanEntity>> = dao.observeLoans()
    val cards: Flow<List<CreditCardEntity>> = dao.observeCards()
    val transfers: Flow<List<TransferEntity>> = dao.observeTransfers()
    val ious: Flow<List<IouEntity>> = dao.observeIous()
    val goals: Flow<List<SavingsGoalEntity>> = dao.observeGoals()
    val recurring: Flow<List<RecurringEntity>> = dao.observeRecurring()
    val rules: Flow<List<CategoryRuleEntity>> = dao.observeRules()
    val insurances: Flow<List<InsuranceEntity>> = dao.observeInsurances()
    val reconciliations: Flow<List<AccountReconciliationEntity>> = dao.observeReconciliations()
    val netWorthSnapshots: Flow<List<NetWorthSnapshotEntity>> = dao.observeNetWorthSnapshots()
    val assets: Flow<List<AssetEntity>> = dao.observeAssets()
    val loanRateChanges: Flow<List<LoanRateChangeEntity>> = dao.observeLoanRateChanges()
    val splitGroups: Flow<List<SplitGroupEntity>> = dao.observeSplitGroups()
    val splitExpenses: Flow<List<SplitExpenseEntity>> = dao.observeSplitExpenses()
    val splitShares: Flow<List<SplitShareEntity>> = dao.observeSplitShares()
    val importProfiles: Flow<List<ImportProfileEntity>> = dao.observeImportProfiles()
    val importBatches: Flow<List<ImportBatchEntity>> = dao.observeImportBatches()
    val preferences: Flow<AppPreferences> = prefs.preferencesFlow

    suspend fun initializeAndRunRecurring() = withContext(Dispatchers.IO) {
        val existingCats = dao.getAllCategories()
        if (existingCats.isEmpty()) {
            dao.upsertCategories(MoneyUtils.DEFAULT_CATEGORIES)
        } else if (existingCats.none { it.name.equals(MoneyUtils.CATEGORY_SAVINGS_INVESTMENTS, ignoreCase = true) }) {
            val nextOrder = (existingCats.maxOfOrNull { it.sortOrder } ?: existingCats.size) + 1
            dao.upsertCategory(
                CategoryEntity(MoneyUtils.CATEGORY_SAVINGS_INVESTMENTS, "📈", "#0EA5E9", 0.0, nextOrder)
            )
        }
        val accounts = dao.getAllAccounts()
        if (accounts.isEmpty()) {
            dao.upsertAccounts(
                listOf(
                    AccountEntity(1L, "UPI / Bank", 0.0),
                    AccountEntity(2L, "Cash", 0.0)
                )
            )
        }
        // Record monthly Net Worth snapshot automatically if current month lacks one and data exists
        val today = MoneyUtils.todayYmd()
        val ymPrefix = today.take(7)
        val hasCurrentMonthSnap = dao.getAllNetWorthSnapshots().any { it.date.trim().startsWith(ymPrefix) }
        if (!hasCurrentMonthSnap) {
            val hasData = accounts.isNotEmpty() ||
                dao.getAllAssets().isNotEmpty() ||
                dao.getAllLoans().isNotEmpty() ||
                dao.getAllCards().isNotEmpty()
            if (hasData) {
                recordNetWorthSnapshot(dateYmd = today)
            }
        }
    }

    suspend fun adjustAccountOrCard(paymentKey: String, delta: Double) {
        if (paymentKey.startsWith("a:")) {
            val id = paymentKey.removePrefix("a:").toLongOrNull() ?: return
            val acc = dao.getAccountById(id) ?: return
            dao.upsertAccount(acc.copy(balance = BalanceLedgerCalculator.adjustAccountBalance(acc.balance, delta)))
        } else if (paymentKey.startsWith("c:")) {
            val id = paymentKey.removePrefix("c:").toLongOrNull() ?: return
            val card = dao.getCardById(id) ?: return
            dao.upsertCard(card.copy(outstanding = BalanceLedgerCalculator.adjustCardOutstanding(card.outstanding, delta)))
        }
    }

    private fun hasNoBalanceTag(tags: String): Boolean =
        BalanceLedgerCalculator.hasNoBalanceTag(tags)

    private fun withNoBalanceTag(tags: String): String {
        if (hasNoBalanceTag(tags)) return tags
        val trimmed = tags.trim().trimEnd(',')
        return if (trimmed.isEmpty()) "no-bal" else "$trimmed,no-bal"
    }

    private suspend fun applyTxBalanceEffect(tx: TransactionEntity, sign: Int) {
        if (hasNoBalanceTag(tx.tags)) return
        if (tx.paymentMode.isNotBlank()) {
            val delta = sign * (if (tx.isIncome) tx.amount else -tx.amount)
            adjustAccountOrCard(tx.paymentMode, delta)
        }
        // Keep linked credit card outstanding in sync when editing, deleting, or restoring a card bill payment
        if (MoneyUtils.isCardBillPayment(tx) && !BalanceLedgerCalculator.hasCardNoBalanceTag(tx.tags)) {
            val cardId = MoneyUtils.extractCardIdFromTags(tx.tags)
            if (cardId != null) {
                val card = dao.getCardById(cardId)
                if (card != null) {
                    val newOut = BalanceLedgerCalculator.applyCardBillPayment(card.outstanding, tx.amount, sign)
                    dao.upsertCard(card.copy(outstanding = newOut))
                }
            }
        }
        // Keep linked loan principal in sync when deleting, editing, or restoring a loan EMI / prepayment transaction
        val loanId = FinancialAnalyticsEngine.extractLoanIdFromTags(tx.tags)
        if (loanId != null && !tx.isIncome && !BalanceLedgerCalculator.hasLoanNoBalanceTag(tx.tags)) {
            val loan = dao.getLoanById(loanId)
            if (loan != null) {
                val principalEffect = BalanceLedgerCalculator.resolveLoanPrincipalEffect(tx)
                val newOut = BalanceLedgerCalculator.applyLoanPrincipalEffect(loan.outstanding, principalEffect, sign)
                dao.upsertLoan(loan.copy(outstanding = newOut))
            }
        }
    }

    suspend fun saveTransaction(
        tx: TransactionEntity,
        existing: TransactionEntity?,
        adjustBalance: Boolean = true
    ) = withContext(Dispatchers.IO) {
        require(tx.amount > 0.0 && !tx.amount.isNaN() && !tx.amount.isInfinite()) {
            "Transaction amount must be positive"
        }
        val now = System.currentTimeMillis()
        val stamped = tx.copy(
            id = if (tx.id > 0L) tx.id else IdGenerator.nextId(),
            createdAt = if (existing != null && existing.createdAt > 0L) existing.createdAt else if (tx.createdAt > 0L) tx.createdAt else now,
            updatedAt = now
        )
        val finalTx = if (adjustBalance) stamped else stamped.copy(tags = withNoBalanceTag(stamped.tags))
        runAtomic {
            if (existing != null) {
                applyTxBalanceEffect(existing, -1)
            }
            dao.upsertTransaction(finalTx)
            applyTxBalanceEffect(finalTx, 1)
            if (!finalTx.isIncome && finalTx.note.length in 3..30) {
                dao.upsertRule(CategoryRuleEntity(finalTx.note.lowercase(), finalTx.category))
            }
        }
        if (!finalTx.isIncome) {
            prefs.setLastSelection(finalTx.category, finalTx.paymentMode)
        }
    }

    /** Reclassifies a transaction's accounting kind (and optionally category) WITHOUT modifying any account balance. */
    suspend fun reclassifyTransaction(
        tx: TransactionEntity,
        newKind: TransactionKind,
        newCategory: String? = null
    ) = withContext(Dispatchers.IO) {
        val resolvedCategory = when {
            !newCategory.isNullOrBlank() -> newCategory
            newKind == TransactionKind.INVESTMENT_CONTRIBUTION -> MoneyUtils.CATEGORY_SAVINGS_INVESTMENTS
            else -> tx.category
        }
        dao.upsertTransaction(
            tx.copy(
                txKind = newKind.name,
                category = resolvedCategory,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /**
     * Atomically saves a user-entered ("statement") or loan-derived ("estimated") EMI split
     * into `principalPart` / `interestPart` and updates `interest_src:*` tags.
     * Reverses and reapplies [applyTxBalanceEffect] inside a database transaction so all account
     * and linked-loan balances remain strictly reversible with zero drift.
     */
    suspend fun updateTransactionEmiSplit(
        tx: TransactionEntity,
        interestPart: Double,
        principalPart: Double,
        isEstimated: Boolean,
        matchedLoan: LoanEntity? = null,
        balBefore: Double? = null,
        balAfter: Double? = null,
        rate: Double? = null
    ) = withContext(Dispatchers.IO) {
        val safeInterest = MoneyUtils.round2(interestPart.coerceAtLeast(0.0))
        val safePrincipal = MoneyUtils.round2(principalPart.coerceAtLeast(0.0))
        runAtomic {
            val freshTx = dao.getAllTransactions().firstOrNull { it.id == tx.id } ?: tx
            applyTxBalanceEffect(freshTx, -1)

            val hadExistingLoanLink = FinancialAnalyticsEngine.extractLoanIdFromTags(freshTx.tags) != null
            val strippedTags = freshTx.tags.split(",")
                .map { it.trim() }
                .filter { tok ->
                    tok.isNotEmpty() &&
                        !tok.startsWith("interest_src:", ignoreCase = true) &&
                        !tok.startsWith("bal_before:", ignoreCase = true) &&
                        !tok.startsWith("bal_after:", ignoreCase = true) &&
                        !tok.startsWith("rate:", ignoreCase = true)
                }
                .toMutableList()
            if (strippedTags.none { it.equals("emi", ignoreCase = true) }) {
                strippedTags.add("emi")
            }
            if (!hadExistingLoanLink && matchedLoan != null) {
                strippedTags.add("loan:${matchedLoan.id}")
                // Newly matched historical entry: preserve existing loan.outstanding unless explicitly linked with balance adjustment
                if (strippedTags.none { it.equals("loan_no_bal", ignoreCase = true) }) {
                    strippedTags.add("loan_no_bal")
                }
            }
            if (balBefore != null && balBefore > 0.0) {
                strippedTags.add("bal_before:${MoneyUtils.round2(balBefore)}")
            }
            if (balAfter != null) {
                strippedTags.add("bal_after:${MoneyUtils.round2(balAfter)}")
            }
            if (rate != null && rate > 0.0) {
                strippedTags.add("rate:$rate")
            }
            strippedTags.add(if (isEstimated) "interest_src:estimated" else "interest_src:statement")

            val updated = freshTx.copy(
                txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
                tags = strippedTags.distinct().joinToString(","),
                principalPart = safePrincipal,
                interestPart = safeInterest,
                updatedAt = System.currentTimeMillis()
            )
            dao.upsertTransaction(updated)
            applyTxBalanceEffect(updated, 1)
        }
    }

    /**
     * Reverses a stored or estimated EMI interest split back to an unsplit EMI entry while
     * maintaining exact account and linked-loan balance reversibility.
     */
    suspend fun clearTransactionEmiSplit(tx: TransactionEntity) = withContext(Dispatchers.IO) {
        runAtomic {
            val freshTx = dao.getAllTransactions().firstOrNull { it.id == tx.id } ?: tx
            applyTxBalanceEffect(freshTx, -1)
            val cleanedTags = freshTx.tags.split(",")
                .map { it.trim() }
                .filter { tok ->
                    tok.isNotEmpty() &&
                        !tok.startsWith("interest_src:", ignoreCase = true) &&
                        !tok.startsWith("bal_before:", ignoreCase = true) &&
                        !tok.startsWith("bal_after:", ignoreCase = true) &&
                        !tok.startsWith("rate:", ignoreCase = true)
                }
            val reverted = freshTx.copy(
                tags = cleanedTags.joinToString(","),
                principalPart = 0.0,
                interestPart = 0.0,
                updatedAt = System.currentTimeMillis()
            )
            dao.upsertTransaction(reverted)
            applyTxBalanceEffect(reverted, 1)
        }
    }

    /**
     * Links an existing transaction to a matching loan (`loan:<id>` + `emi` tags + `LOAN_EMI_REPAYMENT` kind).
     * When [adjustLoanBalance] is true, computes the principal/interest split (unless already present)
     * and reduces `loan.outstanding` by the principal portion; when false, marks `loan_no_bal` so
     * future edits/deletes preserve the loan balance identically.
     */
    suspend fun linkTransactionToLoan(
        tx: TransactionEntity,
        loan: LoanEntity,
        adjustLoanBalance: Boolean = false
    ) = withContext(Dispatchers.IO) {
        runAtomic {
            val freshTx = dao.getAllTransactions().firstOrNull { it.id == tx.id } ?: tx
            // Reverse prior loan/card link effect if any
            if (!BalanceLedgerCalculator.hasNoBalanceTag(freshTx.tags) && !BalanceLedgerCalculator.hasLoanNoBalanceTag(freshTx.tags)) {
                val prevLoanId = FinancialAnalyticsEngine.extractLoanIdFromTags(freshTx.tags)
                if (prevLoanId != null) {
                    val prevLoan = dao.getLoanById(prevLoanId)
                    if (prevLoan != null) {
                        val prevPrincipal = BalanceLedgerCalculator.resolveLoanPrincipalEffect(freshTx)
                        dao.upsertLoan(
                            prevLoan.copy(
                                outstanding = BalanceLedgerCalculator.applyLoanPrincipalEffect(prevLoan.outstanding, prevPrincipal, -1)
                            )
                        )
                    }
                }
            }

            val freshLoan = dao.getLoanById(loan.id) ?: loan
            val isPrepayment = Regex("\\bprepayment\\b", RegexOption.IGNORE_CASE).containsMatchIn("${freshTx.note} ${freshTx.tags}")
            val hasExplicitSplit = freshTx.principalPart > 0.0 || freshTx.interestPart > 0.0
            val netAmt = kotlin.math.max(0.01, MoneyUtils.subMoney(freshTx.amount, freshTx.chargesPart))
            val computedSplit = when {
                hasExplicitSplit -> null
                isPrepayment -> BalanceLedgerCalculator.computeLoanEmiSplit(
                    balanceBefore = freshLoan.outstanding,
                    annualRate = freshLoan.interestRate,
                    emiAmount = netAmt,
                    manualInterestOverride = 0.0
                )
                else -> BalanceLedgerCalculator.computeLoanEmiSplit(
                    balanceBefore = freshLoan.outstanding,
                    annualRate = freshLoan.interestRate,
                    emiAmount = netAmt,
                    manualInterestOverride = null
                )
            }
            val finalPrincipal = if (hasExplicitSplit) freshTx.principalPart else computedSplit!!.principalPart
            val finalInterest = if (hasExplicitSplit) freshTx.interestPart else computedSplit!!.interestPart

            val cleanedTags = freshTx.tags.split(",")
                .map { it.trim() }
                .filter { tok ->
                    tok.isNotEmpty() &&
                        !tok.equals("emi", ignoreCase = true) &&
                        !tok.equals("loan_no_bal", ignoreCase = true) &&
                        !tok.startsWith("loan:", ignoreCase = true) &&
                        !tok.startsWith("bal_before:", ignoreCase = true) &&
                        !tok.startsWith("bal_after:", ignoreCase = true) &&
                        !tok.startsWith("rate:", ignoreCase = true) &&
                        !tok.startsWith("interest_src:", ignoreCase = true)
                }
                .toMutableList()
            cleanedTags.add("emi")
            cleanedTags.add("loan:${freshLoan.id}")

            if (adjustLoanBalance && !BalanceLedgerCalculator.hasNoBalanceTag(freshTx.tags)) {
                val balBefore = MoneyUtils.round2(freshLoan.outstanding)
                val newOut = BalanceLedgerCalculator.applyLoanPrincipalEffect(balBefore, finalPrincipal, +1)
                dao.upsertLoan(freshLoan.copy(outstanding = newOut))
                cleanedTags.add("bal_before:$balBefore")
                cleanedTags.add("bal_after:$newOut")
                cleanedTags.add("rate:${freshLoan.interestRate}")
                cleanedTags.add(if (isPrepayment) "interest_src:statement" else "interest_src:formula")
            } else {
                cleanedTags.add("loan_no_bal")
            }

            dao.upsertTransaction(
                freshTx.copy(
                    txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
                    tags = cleanedTags.distinct().joinToString(","),
                    principalPart = finalPrincipal,
                    interestPart = finalInterest,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    /**
     * Links an existing transaction to a matching credit card (`card-payment` + `card:<id>` + `CREDIT_CARD_PAYMENT`).
     * When [adjustCardBalance] is true, reduces `card.outstanding` by the transaction amount; when false,
     * marks `card_no_bal` so future edits/deletes keep the card balance intact.
     */
    suspend fun linkTransactionToCard(
        tx: TransactionEntity,
        card: CreditCardEntity,
        adjustCardBalance: Boolean = false
    ) = withContext(Dispatchers.IO) {
        runAtomic {
            val freshTx = dao.getAllTransactions().firstOrNull { it.id == tx.id } ?: tx
            if (MoneyUtils.isCardBillPayment(freshTx) &&
                !BalanceLedgerCalculator.hasNoBalanceTag(freshTx.tags) &&
                !BalanceLedgerCalculator.hasCardNoBalanceTag(freshTx.tags)
            ) {
                val prevCardId = MoneyUtils.extractCardIdFromTags(freshTx.tags)
                if (prevCardId != null) {
                    val prevCard = dao.getCardById(prevCardId)
                    if (prevCard != null) {
                        dao.upsertCard(
                            prevCard.copy(
                                outstanding = BalanceLedgerCalculator.applyCardBillPayment(prevCard.outstanding, freshTx.amount, -1)
                            )
                        )
                    }
                }
            }

            val freshCard = dao.getCardById(card.id) ?: card
            val cleanedTags = freshTx.tags.split(",")
                .map { it.trim() }
                .filter { tok ->
                    tok.isNotEmpty() &&
                        !tok.equals("card-payment", ignoreCase = true) &&
                        !tok.equals("card_no_bal", ignoreCase = true) &&
                        !tok.startsWith("card:", ignoreCase = true)
                }
                .toMutableList()
            cleanedTags.add("card-payment")
            cleanedTags.add("card:${freshCard.id}")

            if (adjustCardBalance && !BalanceLedgerCalculator.hasNoBalanceTag(freshTx.tags)) {
                val newOut = BalanceLedgerCalculator.applyCardBillPayment(freshCard.outstanding, freshTx.amount, +1)
                dao.upsertCard(freshCard.copy(outstanding = newOut))
            } else {
                cleanedTags.add("card_no_bal")
            }

            dao.upsertTransaction(
                freshTx.copy(
                    txKind = TransactionKind.CREDIT_CARD_PAYMENT.name,
                    tags = cleanedTags.distinct().joinToString(","),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun deleteTransaction(tx: TransactionEntity) = withContext(Dispatchers.IO) {
        runAtomic {
            applyTxBalanceEffect(tx, -1)
            dao.deleteTransaction(tx.id)
        }
    }

    suspend fun deleteTransactionsBatch(txs: List<TransactionEntity>) = withContext(Dispatchers.IO) {
        if (txs.isEmpty()) return@withContext
        runAtomic {
            txs.forEach { tx ->
                applyTxBalanceEffect(tx, -1)
                dao.deleteTransaction(tx.id)
            }
        }
    }

    suspend fun restoreTransactionsBatch(txs: List<TransactionEntity>) = withContext(Dispatchers.IO) {
        if (txs.isEmpty()) return@withContext
        runAtomic {
            txs.forEach { tx ->
                dao.upsertTransaction(tx)
                applyTxBalanceEffect(tx, 1)
            }
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        prefs.setBiometricEnabled(enabled)
    }

    suspend fun setFlagSecureEnabled(enabled: Boolean) {
        prefs.setFlagSecureEnabled(enabled)
    }

    suspend fun addImportedTransactions(list: List<TransactionEntity>): Int = withContext(Dispatchers.IO) {
        var added = 0
        runAtomic {
            val existing = dao.getAllTransactions()
            val cats = dao.getAllCategories().map { it.name }.toSet()
            val toInsert = mutableListOf<TransactionEntity>()
            for (raw in list) {
                val validCat = if (raw.isIncome) "Income" else if (raw.category in cats) raw.category else "Other"
                val dup = existing.any { y ->
                    (raw.ref != null && y.ref == raw.ref) ||
                        (y.date == raw.date && y.amount == raw.amount && y.note == raw.note && y.isIncome == raw.isIncome)
                } || toInsert.any { y ->
                    (raw.ref != null && y.ref == raw.ref) ||
                        (y.date == raw.date && y.amount == raw.amount && y.note == raw.note && y.isIncome == raw.isIncome)
                }
                if (!dup) {
                    val assignedId = if (raw.id > 0L && existing.none { it.id == raw.id } && toInsert.none { it.id == raw.id }) {
                        IdGenerator.ensureAtLeast(raw.id)
                        raw.id
                    } else {
                        IdGenerator.nextId()
                    }
                    toInsert.add(raw.copy(id = assignedId, category = validCat))
                    added++
                }
            }
            if (toInsert.isNotEmpty()) {
                dao.upsertTransactions(toInsert)
            }
        }
        added
    }

    suspend fun saveImportProfile(profile: ImportProfileEntity): Long = withContext(Dispatchers.IO) {
        val targetId = if (profile.id > 0L) profile.id else IdGenerator.nextId()
        dao.upsertImportProfile(
            profile.copy(
                id = targetId,
                name = profile.name.trim().ifBlank { "Bank Profile" },
                updatedAt = System.currentTimeMillis()
            )
        )
        targetId
    }

    suspend fun deleteImportProfile(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteImportProfile(id)
    }

    /**
     * Atomically commits a confirmed Statement Import batch:
     * - Stamps [batchId] on every imported transaction for exact one-tap batch reversal
     * - Optionally updates the target account/card balance when [applyToAccountBalance] is enabled
     * - Records an [ImportBatchEntity] audit summary
     */
    suspend fun commitImportBatch(
        candidates: List<com.example.domain.StatementRowCandidate>,
        accountKey: String,
        profileName: String,
        sourceType: String,
        fileName: String,
        applyToAccountBalance: Boolean
    ): ImportBatchEntity? = withContext(Dispatchers.IO) {
        val selected = candidates.filter { it.selected && it.amount > 0.005 }
        if (selected.isEmpty()) return@withContext null

        val batchId = IdGenerator.nextId()
        val now = System.currentTimeMillis()
        val txs = com.example.domain.StatementImportEngine.buildTransactionsForImport(
            candidates = selected,
            accountKey = accountKey,
            batchId = batchId
        )
        val batchTotal = MoneyUtils.round2(txs.sumOf { it.amount })
        val batch = ImportBatchEntity(
            id = batchId,
            profileName = profileName.trim().ifBlank { "Default" },
            sourceType = sourceType,
            fileName = fileName.trim().ifBlank { "Statement" },
            accountKey = accountKey,
            rowCount = txs.size,
            totalAmount = batchTotal,
            appliedToAccountBalance = applyToAccountBalance && accountKey.isNotBlank(),
            importedAt = now
        )

        runAtomic {
            val cats = dao.getAllCategories().map { it.name }.toSet()
            val cleanTxs = txs.map { tx ->
                val validCat = if (tx.isIncome) "Income" else if (tx.category in cats) tx.category else "Other"
                tx.copy(category = validCat)
            }
            dao.upsertTransactions(cleanTxs)
            if (batch.appliedToAccountBalance) {
                cleanTxs.forEach { tx -> applyTxBalanceEffect(tx, 1) }
            }
            dao.upsertImportBatch(batch)
        }
        batch
    }

    /**
     * Reverses an entire committed statement import batch atomically:
     * removes all transactions belonging to [batchId], reverses any account/card balance impact,
     * and deletes the batch metadata record.
     */
    suspend fun undoImportBatch(batchId: Long): Int = withContext(Dispatchers.IO) {
        var removedCount = 0
        runAtomic {
            val batch = dao.getImportBatchById(batchId)
            val txs = dao.getTransactionsByImportBatch(batchId)
            removedCount = txs.size
            if (batch?.appliedToAccountBalance == true) {
                txs.forEach { tx -> applyTxBalanceEffect(tx, -1) }
            }
            dao.deleteTransactionsByImportBatch(batchId)
            dao.deleteImportBatch(batchId)
        }
        removedCount
    }

    suspend fun recordSplit(
        note: String,
        date: String,
        paymentMode: String,
        parts: List<Pair<String, Double>>
    ) = withContext(Dispatchers.IO) {
        val validParts = parts.filter { it.second > 0.0 && !it.second.isNaN() }
        if (validParts.isEmpty()) return@withContext
        runAtomic {
            validParts.forEach { (cat, amt) ->
                val tx = TransactionEntity(
                    id = IdGenerator.nextId(),
                    amount = MoneyUtils.round2(amt),
                    category = cat,
                    isIncome = false,
                    note = note,
                    tags = "split",
                    date = date,
                    paymentMode = paymentMode
                )
                dao.upsertTransaction(tx)
                applyTxBalanceEffect(tx, 1)
            }
        }
        validParts.firstOrNull()?.let { prefs.setLastCategory(it.first) }
    }

    suspend fun recordTransfer(fromKey: String, toKey: String, amount: Double, date: String) = withContext(Dispatchers.IO) {
        val rounded = MoneyUtils.round2(amount)
        require(rounded > 0.0) { "Transfer amount must be positive" }
        require(fromKey.isNotBlank() && toKey.isNotBlank() && fromKey != toKey) {
            "Transfer source and destination accounts must differ"
        }
        runAtomic {
            dao.upsertTransfer(
                TransferEntity(
                    id = IdGenerator.nextId(),
                    amount = rounded,
                    fromAccount = fromKey,
                    toAccount = toKey,
                    date = date
                )
            )
            adjustAccountOrCard(fromKey, -rounded)
            adjustAccountOrCard(toKey, rounded)
        }
    }

    suspend fun editTransfer(
        existing: TransferEntity,
        fromKey: String,
        toKey: String,
        amount: Double,
        date: String
    ) = withContext(Dispatchers.IO) {
        val rounded = MoneyUtils.round2(amount)
        require(rounded > 0.0) { "Transfer amount must be positive" }
        require(fromKey.isNotBlank() && toKey.isNotBlank() && fromKey != toKey) {
            "Transfer source and destination accounts must differ"
        }
        runAtomic {
            // Reverse original transfer
            adjustAccountOrCard(existing.fromAccount, existing.amount)
            adjustAccountOrCard(existing.toAccount, -existing.amount)
            // Apply edited transfer
            dao.upsertTransfer(
                existing.copy(
                    amount = rounded,
                    fromAccount = fromKey,
                    toAccount = toKey,
                    date = date.ifBlank { existing.date }
                )
            )
            adjustAccountOrCard(fromKey, -rounded)
            adjustAccountOrCard(toKey, rounded)
        }
    }

    suspend fun deleteTransfer(tr: TransferEntity) = withContext(Dispatchers.IO) {
        runAtomic {
            adjustAccountOrCard(tr.fromAccount, tr.amount)
            adjustAccountOrCard(tr.toAccount, -tr.amount)
            dao.deleteTransfer(tr.id)
        }
    }

    suspend fun saveAccount(account: AccountEntity) = withContext(Dispatchers.IO) {
        dao.upsertAccount(account)
    }

    suspend fun saveAccounts(accounts: List<AccountEntity>) = withContext(Dispatchers.IO) {
        if (accounts.isNotEmpty()) {
            dao.upsertAccounts(accounts)
        }
    }

    /** Reconciles accounts against real balances and persists an immutable audit log entry per account. */
    suspend fun reconcileAccountsBatch(
        entries: List<Triple<AccountEntity, Double, String>>
    ) = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        runAtomic {
            entries.forEach { (account, actualBal, note) ->
                val expected = MoneyUtils.round2(account.balance)
                val actual = MoneyUtils.round2(actualBal)
                val diff = MoneyUtils.subMoney(actual, expected)
                dao.upsertAccount(account.copy(balance = actual, lastReconciledAt = now))
                dao.upsertReconciliation(
                    AccountReconciliationEntity(
                        id = IdGenerator.nextId(),
                        accountId = account.id,
                        accountName = account.name,
                        expectedBalance = expected,
                        actualBalance = actual,
                        difference = diff,
                        note = note.trim(),
                        createdAt = now
                    )
                )
            }
        }
    }

    suspend fun recordNetWorthSnapshot(
        dateYmd: String = MoneyUtils.todayYmd(),
        vaultBanks: List<com.example.vault.data.VaultBankAccount> = emptyList(),
        vaultInvestments: List<com.example.vault.data.VaultInvestment> = emptyList(),
        vaultAssets: List<com.example.vault.data.VaultAsset> = emptyList(),
        vaultLiabilities: List<com.example.vault.data.VaultLiability> = emptyList()
    ) = withContext(Dispatchers.IO) {
        val accounts = dao.getAllAccounts()
        val assets = dao.getAllAssets()
        val goals = dao.getAllGoals()
        val ious = dao.getAllIous()
        val loans = dao.getAllLoans()
        val cards = dao.getAllCards()
        val breakdown = FinancialAnalyticsEngine.computeNetWorth(
            accounts = accounts,
            goals = goals,
            ious = ious,
            loans = loans,
            cards = cards,
            vaultBanks = vaultBanks,
            vaultInvestments = vaultInvestments,
            vaultAssets = vaultAssets,
            vaultLiabilities = vaultLiabilities,
            assets = assets
        )
        val ymPrefix = dateYmd.trim().take(7)
        val existingMonthSnap = dao.getAllNetWorthSnapshots()
            .firstOrNull { it.date.trim().startsWith(ymPrefix) }
        val now = System.currentTimeMillis()
        val totalInvestAndAssets = MoneyUtils.addMoney(
            breakdown.recordedAssets,
            MoneyUtils.addMoney(breakdown.goalsAssets, breakdown.vaultUnlinkedAssets)
        )
        dao.upsertNetWorthSnapshot(
            NetWorthSnapshotEntity(
                id = existingMonthSnap?.id ?: IdGenerator.nextId(),
                date = dateYmd,
                liquidAssets = breakdown.liquidAssets,
                investments = totalInvestAndAssets,
                totalLiabilities = breakdown.totalLiabilities,
                netWorth = breakdown.netWorth,
                createdAt = existingMonthSnap?.createdAt ?: now
            )
        )
    }

    suspend fun saveAsset(asset: AssetEntity) = withContext(Dispatchers.IO) {
        val cleaned = asset.copy(
            id = if (asset.id > 0L) asset.id else IdGenerator.nextId(),
            name = asset.name.trim(),
            category = asset.category.ifBlank { "Other" },
            currentValue = MoneyUtils.round2(max(0.0, asset.currentValue)),
            lastUpdatedDate = asset.lastUpdatedDate.ifBlank { MoneyUtils.todayYmd() },
            updatedAt = System.currentTimeMillis()
        )
        dao.upsertAsset(cleaned)
    }

    suspend fun deleteAsset(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteAsset(id)
    }

    suspend fun saveLoan(loan: LoanEntity) = withContext(Dispatchers.IO) {
        dao.upsertLoan(loan)
    }

    suspend fun deleteLoan(id: Long) = withContext(Dispatchers.IO) {
        runAtomic {
            dao.deleteRateChangesForLoan(id)
            dao.deleteLoan(id)
        }
    }

    suspend fun saveLoanRateChange(change: LoanRateChangeEntity) = withContext(Dispatchers.IO) {
        val cleaned = change.copy(
            id = if (change.id > 0L) change.id else IdGenerator.nextId(),
            effectiveDateYmd = change.effectiveDateYmd.trim().take(10).ifBlank { MoneyUtils.todayYmd() },
            newAnnualRatePct = MoneyUtils.round2(max(0.0, change.newAnnualRatePct)),
            note = change.note.trim()
        )
        dao.upsertLoanRateChange(cleaned)
    }

    suspend fun deleteLoanRateChange(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteLoanRateChange(id)
    }

    suspend fun saveInsurance(insurance: InsuranceEntity) = withContext(Dispatchers.IO) {
        dao.upsertInsurance(insurance)
    }

    suspend fun deleteInsurance(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteInsurance(id)
    }

    suspend fun payInsurancePremium(
        insurance: InsuranceEntity,
        amount: Double,
        dateYmd: String,
        paymentMode: String
    ) = withContext(Dispatchers.IO) {
        val safeAmt = MoneyUtils.round2(amount)
        require(safeAmt > 0.0) { "Premium amount must be positive" }
        val nextDue = com.example.domain.InsuranceUtils.advanceDueDate(
            currentYmd = insurance.nextDueDate,
            frequency = insurance.frequency,
            fallbackTodayYmd = dateYmd
        )
        val updated = insurance.copy(
            totalPaid = MoneyUtils.addMoney(insurance.totalPaid, safeAmt),
            nextDueDate = nextDue
        )
        val typeTag = insurance.type.lowercase(java.util.Locale.US).replace(" ", "-")
        val now = System.currentTimeMillis()
        val tx = TransactionEntity(
            id = IdGenerator.nextId(),
            amount = safeAmt,
            category = "Bills",
            isIncome = false,
            note = "Insurance – ${insurance.name}",
            tags = "insurance,$typeTag,ins:${insurance.id}",
            date = dateYmd,
            paymentMode = paymentMode,
            txKind = TransactionKind.INSURANCE_PREMIUM.name,
            createdAt = now,
            updatedAt = now
        )
        runAtomic {
            dao.upsertInsurance(updated)
            dao.upsertTransaction(tx)
            applyTxBalanceEffect(tx, 1)
        }
    }

    suspend fun payLoanEmi(
        loan: LoanEntity,
        emiAmount: Double,
        extraPrepayment: Double,
        date: String,
        paidFromAccountKey: String = "",
        otherCharges: Double = 0.0,
        insurancePremium: Double = 0.0,
        manualInterestAmount: Double? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val safeEmi = MoneyUtils.round2(emiAmount)
        val safeExtra = MoneyUtils.round2(max(0.0, extraPrepayment))
        val safeCharges = MoneyUtils.round2(max(0.0, otherCharges))
        val safeIns = MoneyUtils.round2(max(0.0, insurancePremium))
        require(safeEmi > 0.0) { "EMI amount must be positive" }
        val txDate = date.ifBlank { MoneyUtils.todayYmd() }
        val emiTotal = MoneyUtils.addMoney(safeEmi, safeCharges)

        var posted = false
        runAtomic {
            val freshLoan = dao.getLoanById(loan.id) ?: dao.getAllLoans().firstOrNull { it.id == loan.id } ?: loan
            val existingTxs = dao.getAllTransactions()
            // Strict guard: never post the same loan + date + amount twice
            if (FinancialAnalyticsEngine.hasDuplicateLoanEmi(existingTxs, freshLoan, txDate, emiTotal)) {
                posted = false
                return@runAtomic
            }

            val activeRatePct = com.example.domain.LoanStrategyEngine.resolveEffectiveRatePct(
                loan = freshLoan,
                rateChanges = dao.getRateChangesForLoan(freshLoan.id),
                asOfYmd = txDate
            )
            val split = BalanceLedgerCalculator.computeLoanEmiSplit(
                balanceBefore = freshLoan.outstanding,
                annualRate = activeRatePct,
                emiAmount = safeEmi,
                manualInterestOverride = manualInterestAmount
            )
            val balanceBefore = split.balanceBefore
            val actualInterest = split.interestPart
            val emiPrincipal = split.principalPart
            val balanceAfterEmi = split.balanceAfterEmi
            val newOut = BalanceLedgerCalculator.applyLoanPrincipalEffect(balanceAfterEmi, safeExtra, +1)
            dao.upsertLoan(freshLoan.copy(outstanding = newOut))

            // Resolve bank/cash account to deduct EMI from
            val resolvedPm = when {
                paidFromAccountKey.startsWith("a:") -> paidFromAccountKey
                else -> {
                    val allAccounts = dao.getAllAccounts()
                    val preferredBank = allAccounts.firstOrNull {
                        val n = it.name.lowercase()
                        !n.contains("cash") && !n.contains("wallet")
                    } ?: allAccounts.firstOrNull()
                    preferredBank?.let { "a:${it.id}" } ?: ""
                }
            }

            val interestSourceTag = if (split.isInterestFromStatement) "interest_src:statement" else "interest_src:formula"
            val nowTs = System.currentTimeMillis()
            val emiTx = TransactionEntity(
                id = IdGenerator.nextId(),
                amount = emiTotal,
                category = "Bills",
                isIncome = false,
                note = "EMI – ${freshLoan.name}",
                tags = "emi,loan:${freshLoan.id},bal_before:$balanceBefore,bal_after:$balanceAfterEmi,rate:$activeRatePct,$interestSourceTag",
                date = txDate,
                paymentMode = resolvedPm.ifBlank { "Bank" },
                txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
                principalPart = emiPrincipal,
                interestPart = actualInterest,
                chargesPart = safeCharges,
                createdAt = nowTs,
                updatedAt = nowTs
            )
            dao.upsertTransaction(emiTx)
            if (resolvedPm.startsWith("a:")) {
                adjustAccountOrCard(resolvedPm, -emiTotal)
            }
            posted = true
            if (safeExtra > 0.0) {
                val extraTx = TransactionEntity(
                    id = IdGenerator.nextId(),
                    amount = safeExtra,
                    category = "Bills",
                    isIncome = false,
                    note = "Prepayment – ${freshLoan.name}",
                    tags = "emi,prepayment,loan:${freshLoan.id},bal_before:$balanceAfterEmi,bal_after:$newOut,rate:${freshLoan.interestRate}",
                    date = txDate,
                    paymentMode = resolvedPm.ifBlank { "Bank" },
                    txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
                    principalPart = safeExtra,
                    interestPart = 0.0,
                    chargesPart = 0.0,
                    createdAt = nowTs,
                    updatedAt = nowTs
                )
                dao.upsertTransaction(extraTx)
                if (resolvedPm.startsWith("a:")) {
                    adjustAccountOrCard(resolvedPm, -safeExtra)
                }
            }
            if (safeIns > 0.0) {
                val insTx = TransactionEntity(
                    id = IdGenerator.nextId(),
                    amount = safeIns,
                    category = "Bills",
                    isIncome = false,
                    note = "Loan Insurance – ${freshLoan.name}",
                    tags = "insurance,loan-insurance",
                    date = txDate,
                    paymentMode = resolvedPm.ifBlank { "Bank" },
                    txKind = TransactionKind.INSURANCE_PREMIUM.name,
                    createdAt = nowTs,
                    updatedAt = nowTs
                )
                dao.upsertTransaction(insTx)
                if (resolvedPm.startsWith("a:")) {
                    adjustAccountOrCard(resolvedPm, -safeIns)
                }
            }
        }
        posted
    }

    suspend fun saveCard(card: CreditCardEntity) = withContext(Dispatchers.IO) {
        dao.upsertCard(card)
    }

    suspend fun deleteCard(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteCard(id)
    }

    suspend fun payCardBill(
        card: CreditCardEntity,
        amount: Double,
        logInLedger: Boolean,
        paidFromAccountKey: String = "",
        dateYmd: String = MoneyUtils.todayYmd()
    ) = withContext(Dispatchers.IO) {
        val safeAmt = MoneyUtils.round2(amount)
        require(safeAmt > 0.0) { "Card payment amount must be positive" }
        runAtomic {
            val freshCard = dao.getCardById(card.id) ?: card
            val newOut = BalanceLedgerCalculator.applyCardBillPayment(freshCard.outstanding, safeAmt, +1)
            dao.upsertCard(freshCard.copy(outstanding = newOut))
            if (paidFromAccountKey.isNotBlank() && paidFromAccountKey.startsWith("a:")) {
                adjustAccountOrCard(paidFromAccountKey, -safeAmt)
            }
            if (logInLedger) {
                val nowTs = System.currentTimeMillis()
                dao.upsertTransaction(
                    TransactionEntity(
                        id = IdGenerator.nextId(),
                        amount = safeAmt,
                        category = "Bills",
                        isIncome = false,
                        note = "Card bill – ${freshCard.name}",
                        tags = "card-payment,card:${freshCard.id}",
                        date = dateYmd.ifBlank { MoneyUtils.todayYmd() },
                        paymentMode = paidFromAccountKey.ifBlank { "Bank" },
                        txKind = TransactionKind.CREDIT_CARD_PAYMENT.name,
                        createdAt = nowTs,
                        updatedAt = nowTs
                    )
                )
            }
        }
    }

    suspend fun addCardOutstanding(
        card: CreditCardEntity,
        amount: Double,
        note: String,
        category: String,
        date: String,
        recordAsTransaction: Boolean
    ) = withContext(Dispatchers.IO) {
        val safeAmt = MoneyUtils.round2(amount)
        require(safeAmt > 0.0) { "Card charge amount must be positive" }
        runAtomic {
            if (recordAsTransaction) {
                val nowTs = System.currentTimeMillis()
                val tx = TransactionEntity(
                    id = IdGenerator.nextId(),
                    amount = safeAmt,
                    category = category.ifBlank { "Other" },
                    isIncome = false,
                    note = note.ifBlank { "${card.name} charge" },
                    tags = "credit-card",
                    date = date.ifBlank { MoneyUtils.todayYmd() },
                    paymentMode = "c:${card.id}",
                    createdAt = nowTs,
                    updatedAt = nowTs
                )
                dao.upsertTransaction(tx)
                applyTxBalanceEffect(tx, 1)
            } else {
                val freshCard = dao.getCardById(card.id) ?: card
                val newOut = MoneyUtils.addMoney(freshCard.outstanding, safeAmt)
                dao.upsertCard(freshCard.copy(outstanding = newOut))
            }
        }
    }

    suspend fun restoreTransaction(tx: TransactionEntity) = withContext(Dispatchers.IO) {
        val safeTx = if (tx.id > 0L) tx else tx.copy(id = IdGenerator.nextId())
        runAtomic {
            dao.upsertTransaction(safeTx)
            applyTxBalanceEffect(safeTx, 1)
        }
    }

    suspend fun addIou(iou: IouEntity) = withContext(Dispatchers.IO) {
        runAtomic {
            dao.upsertIou(iou)
            adjustAccountOrCard(iou.accountKey, if (iou.isLent) -iou.amount else iou.amount)
        }
    }

    suspend fun settleIou(iou: IouEntity, settleAccountKey: String) = withContext(Dispatchers.IO) {
        runAtomic {
            adjustAccountOrCard(settleAccountKey, if (iou.isLent) iou.amount else -iou.amount)
            dao.upsertIou(iou.copy(isSettled = true))
        }
    }

    suspend fun deleteIou(iou: IouEntity) = withContext(Dispatchers.IO) {
        runAtomic {
            if (!iou.isSettled) {
                adjustAccountOrCard(iou.accountKey, if (iou.isLent) iou.amount else -iou.amount)
            }
            dao.deleteIou(iou.id)
        }
    }

    // ============================================================
    // TRIP & HOUSEHOLD SPLITS
    // ============================================================

    suspend fun saveSplitGroup(
        id: Long? = null,
        name: String,
        groupType: String,
        members: List<String>,
        selfMemberName: String = "Me"
    ): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Group name cannot be empty" }
        val existing = id?.let { dao.getSplitGroupById(it) }
        val targetId = existing?.id ?: IdGenerator.nextId()
        val selfClean = selfMemberName.trim().ifBlank { "Me" }
        val csv = com.example.domain.SplitGroupEngine.formatMembersCsv(members, selfClean)
        dao.upsertSplitGroup(
            SplitGroupEntity(
                id = targetId,
                name = cleanName,
                groupType = com.example.domain.SplitGroupType.fromCode(groupType).code,
                selfMemberName = selfClean,
                membersCsv = csv,
                isArchived = existing?.isArchived ?: false,
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
        )
        targetId
    }

    suspend fun deleteSplitGroup(groupId: Long) = withContext(Dispatchers.IO) {
        runAtomic {
            val allTxsById = dao.getAllTransactions().associateBy { it.id }
            val expenses = dao.getSplitExpensesForGroup(groupId)
            expenses.forEach { exp ->
                exp.linkedTxIdsCsv.split(",")
                    .mapNotNull { it.trim().toLongOrNull() }
                    .forEach { txId ->
                        allTxsById[txId]?.let { tx ->
                            applyTxBalanceEffect(tx, -1)
                            dao.deleteTransaction(tx.id)
                        }
                    }
            }
            dao.deleteSplitSharesForGroup(groupId)
            dao.deleteSplitExpensesForGroup(groupId)
            dao.deleteSplitGroup(groupId)
        }
    }

    /**
     * Records a group split expense and, when [paidByMember] is the local user ([group.selfMemberName])
     * with a chosen [accountKey], atomically writes separate ledger transactions so ONLY my share
     * counts as consumption spending while friends' share is recorded as a reimbursement receivable.
     */
    suspend fun addSplitExpense(
        group: SplitGroupEntity,
        title: String,
        totalAmount: Double,
        category: String,
        dateYmd: String,
        paidByMember: String,
        splitMode: com.example.domain.SplitMode,
        shares: List<com.example.domain.ComputedSplitShare>,
        accountKey: String = ""
    ): Long = withContext(Dispatchers.IO) {
        val safeTotal = MoneyUtils.round2(totalAmount)
        require(safeTotal > 0.0) { "Amount must be positive" }
        require(shares.isNotEmpty()) { "At least one split share is required" }

        val cleanTitle = title.trim().ifBlank { "Shared expense" }
        val cleanDate = dateYmd.trim().take(10).ifBlank { MoneyUtils.todayYmd() }
        val selfName = group.selfMemberName.trim().ifBlank { "Me" }
        val myShare = MoneyUtils.round2(
            shares.filter { it.memberName.equals(selfName, ignoreCase = true) }
                .fold(0.0) { acc, s -> MoneyUtils.addMoney(acc, s.shareAmount) }
                .coerceIn(0.0, safeTotal)
        )
        val friendsShare = MoneyUtils.round2(max(0.0, MoneyUtils.subMoney(safeTotal, myShare)))

        val expId = IdGenerator.nextId()
        val now = System.currentTimeMillis()
        val linkedTxIds = mutableListOf<Long>()

        runAtomic {
            val freshGroup = dao.getSplitGroupById(group.id) ?: group
            // Ensure all share members exist in group CSV
            val updatedCsv = com.example.domain.SplitGroupEngine.formatMembersCsv(
                com.example.domain.SplitGroupEngine.parseMembersCsv(freshGroup.membersCsv, selfName) +
                    listOf(paidByMember) + shares.map { it.memberName },
                selfName
            )
            if (updatedCsv != freshGroup.membersCsv) {
                dao.upsertSplitGroup(freshGroup.copy(membersCsv = updatedCsv))
            }

            if (paidByMember.trim().equals(selfName, ignoreCase = true) && accountKey.isNotBlank()) {
                if (myShare > 0.005) {
                    val myTxId = IdGenerator.nextId()
                    val myTx = TransactionEntity(
                        id = myTxId,
                        amount = myShare,
                        category = category.ifBlank { "Other" },
                        isIncome = false,
                        note = "$cleanTitle (${freshGroup.name})",
                        tags = "split,split-group:${freshGroup.id},split-exp:$expId,split-my-share",
                        date = cleanDate,
                        paymentMode = accountKey,
                        txKind = TransactionKind.CONSUMPTION_EXPENSE.name,
                        createdAt = now,
                        updatedAt = now
                    )
                    dao.upsertTransaction(myTx)
                    applyTxBalanceEffect(myTx, 1)
                    linkedTxIds.add(myTxId)
                }
                if (friendsShare > 0.005) {
                    val friendsTxId = IdGenerator.nextId()
                    val friendsTx = TransactionEntity(
                        id = friendsTxId,
                        amount = friendsShare,
                        category = category.ifBlank { "Other" },
                        isIncome = false,
                        note = "$cleanTitle (${freshGroup.name} – friends' share)",
                        tags = "split,split-group:${freshGroup.id},split-exp:$expId,split-friends-share,reimbursement",
                        date = cleanDate,
                        paymentMode = accountKey,
                        txKind = TransactionKind.REIMBURSEMENT.name,
                        createdAt = now,
                        updatedAt = now
                    )
                    dao.upsertTransaction(friendsTx)
                    applyTxBalanceEffect(friendsTx, 1)
                    linkedTxIds.add(friendsTxId)
                }
            }

            dao.upsertSplitExpense(
                SplitExpenseEntity(
                    id = expId,
                    groupId = freshGroup.id,
                    title = cleanTitle,
                    totalAmount = safeTotal,
                    category = category.ifBlank { "Other" },
                    dateYmd = cleanDate,
                    paidByMember = paidByMember.trim(),
                    splitMode = splitMode.code,
                    myShareAmount = myShare,
                    accountKey = if (paidByMember.trim().equals(selfName, ignoreCase = true)) accountKey else "",
                    linkedTxIdsCsv = linkedTxIds.joinToString(","),
                    createdAt = now
                )
            )
            dao.upsertSplitShares(
                shares.map { sh ->
                    SplitShareEntity(
                        id = IdGenerator.nextId(),
                        expenseId = expId,
                        groupId = freshGroup.id,
                        memberName = sh.memberName.trim(),
                        shareAmount = MoneyUtils.round2(sh.shareAmount),
                        sharePercent = MoneyUtils.round2(sh.sharePercent),
                        itemLabel = sh.itemLabel.trim()
                    )
                }
            )
        }
        expId
    }

    /**
     * Records a one-tap settlement between [fromMember] and [toMember].
     * When involving [group.selfMemberName] and a non-blank [accountKey], atomically updates
     * the chosen account/card balance while preserving clean consumption vs reimbursement separation.
     */
    suspend fun recordSplitSettlement(
        group: SplitGroupEntity,
        fromMember: String,
        toMember: String,
        amount: Double,
        dateYmd: String = MoneyUtils.todayYmd(),
        accountKey: String = ""
    ): Long = withContext(Dispatchers.IO) {
        val safeAmt = MoneyUtils.round2(amount)
        require(safeAmt > 0.0) { "Settlement amount must be positive" }
        val fromClean = fromMember.trim()
        val toClean = toMember.trim()
        require(fromClean.isNotEmpty() && toClean.isNotEmpty() && !fromClean.equals(toClean, ignoreCase = true)) {
            "Payer and recipient must differ"
        }
        val cleanDate = dateYmd.trim().take(10).ifBlank { MoneyUtils.todayYmd() }
        val selfName = group.selfMemberName.trim().ifBlank { "Me" }
        val expId = IdGenerator.nextId()
        val now = System.currentTimeMillis()
        val linkedTxIds = mutableListOf<Long>()

        runAtomic {
            if (accountKey.isNotBlank()) {
                when {
                    toClean.equals(selfName, ignoreCase = true) -> {
                        val txId = IdGenerator.nextId()
                        val tx = TransactionEntity(
                            id = txId,
                            amount = safeAmt,
                            category = "Other",
                            isIncome = true,
                            note = "Settled by $fromClean (${group.name})",
                            tags = "split,split-settlement,split-group:${group.id},split-exp:$expId,reimbursement",
                            date = cleanDate,
                            paymentMode = accountKey,
                            txKind = TransactionKind.REIMBURSEMENT.name,
                            createdAt = now,
                            updatedAt = now
                        )
                        dao.upsertTransaction(tx)
                        applyTxBalanceEffect(tx, 1)
                        linkedTxIds.add(txId)
                    }
                    fromClean.equals(selfName, ignoreCase = true) -> {
                        val txId = IdGenerator.nextId()
                        val tx = TransactionEntity(
                            id = txId,
                            amount = safeAmt,
                            category = "Other",
                            isIncome = false,
                            note = "Settle up to $toClean (${group.name})",
                            tags = "split,split-settlement,split-group:${group.id},split-exp:$expId",
                            date = cleanDate,
                            paymentMode = accountKey,
                            txKind = TransactionKind.CONSUMPTION_EXPENSE.name,
                            createdAt = now,
                            updatedAt = now
                        )
                        dao.upsertTransaction(tx)
                        applyTxBalanceEffect(tx, 1)
                        linkedTxIds.add(txId)
                    }
                }
            }

            dao.upsertSplitExpense(
                SplitExpenseEntity(
                    id = expId,
                    groupId = group.id,
                    title = "Settlement: $fromClean -> $toClean",
                    totalAmount = safeAmt,
                    category = "Other",
                    dateYmd = cleanDate,
                    paidByMember = fromClean,
                    splitMode = com.example.domain.SplitMode.SETTLEMENT.code,
                    myShareAmount = if (fromClean.equals(selfName, ignoreCase = true)) safeAmt else 0.0,
                    accountKey = accountKey,
                    linkedTxIdsCsv = linkedTxIds.joinToString(","),
                    createdAt = now
                )
            )
            dao.upsertSplitShares(
                listOf(
                    SplitShareEntity(
                        id = IdGenerator.nextId(),
                        expenseId = expId,
                        groupId = group.id,
                        memberName = toClean,
                        shareAmount = safeAmt,
                        sharePercent = 100.0,
                        itemLabel = "Settlement"
                    )
                )
            )
        }
        expId
    }

    suspend fun deleteSplitExpense(expense: SplitExpenseEntity) = withContext(Dispatchers.IO) {
        runAtomic {
            val allTxsById = dao.getAllTransactions().associateBy { it.id }
            expense.linkedTxIdsCsv.split(",")
                .mapNotNull { it.trim().toLongOrNull() }
                .forEach { txId ->
                    allTxsById[txId]?.let { tx ->
                        applyTxBalanceEffect(tx, -1)
                        dao.deleteTransaction(tx.id)
                    }
                }
            dao.deleteSplitSharesForExpense(expense.id)
            dao.deleteSplitExpense(expense.id)
        }
    }

    suspend fun createGoal(name: String, target: Double, targetDate: String) = withContext(Dispatchers.IO) {
        dao.upsertGoal(
            SavingsGoalEntity(
                id = IdGenerator.nextId(),
                name = name,
                targetAmount = target,
                savedAmount = 0.0,
                targetDate = targetDate
            )
        )
    }

    suspend fun addFundsToGoal(goal: SavingsGoalEntity, amount: Double, fromAccountKey: String) = withContext(Dispatchers.IO) {
        runAtomic {
            adjustAccountOrCard(fromAccountKey, -amount)
            dao.upsertGoal(goal.copy(savedAmount = MoneyUtils.addMoney(goal.savedAmount, amount)))
        }
    }

    suspend fun deleteGoal(goal: SavingsGoalEntity, returnAccountKey: String) = withContext(Dispatchers.IO) {
        runAtomic {
            if (goal.savedAmount > 0) {
                adjustAccountOrCard(returnAccountKey, goal.savedAmount)
            }
            dao.deleteGoal(goal.id)
        }
    }

    suspend fun saveCategory(oldName: String?, newCat: CategoryEntity) = withContext(Dispatchers.IO) {
        runAtomic {
            if (oldName != null && oldName != newCat.name) {
                val oldEntity = dao.getAllCategories().firstOrNull { it.name == oldName }
                dao.deleteCategory(oldName)
                dao.upsertCategory(
                    newCat.copy(
                        budgetLimit = oldEntity?.budgetLimit ?: newCat.budgetLimit,
                        rolloverEnabled = oldEntity?.rolloverEnabled ?: newCat.rolloverEnabled,
                        budgetPeriod = oldEntity?.budgetPeriod ?: newCat.budgetPeriod
                    )
                )
                dao.renameTransactionCategory(oldName, newCat.name)
                dao.renameRecurringCategory(oldName, newCat.name)
                dao.renameRuleCategory(oldName, newCat.name)
            } else {
                dao.upsertCategory(newCat)
            }
        }
    }

    suspend fun setCategoryBudget(
        name: String,
        limit: Double,
        rolloverEnabled: Boolean? = null,
        budgetPeriod: String? = null
    ) = withContext(Dispatchers.IO) {
        val cat = dao.getAllCategories().firstOrNull { it.name == name } ?: return@withContext
        val normalizedPeriod = budgetPeriod?.let { com.example.domain.BudgetPeriod.fromCode(it).code } ?: cat.budgetPeriod
        dao.upsertCategory(
            cat.copy(
                budgetLimit = MoneyUtils.round2(limit.coerceAtLeast(0.0)),
                rolloverEnabled = rolloverEnabled ?: cat.rolloverEnabled,
                budgetPeriod = normalizedPeriod
            )
        )
    }

    suspend fun applyStarter503020Budgets(
        suggestions: List<com.example.domain.StarterBudgetCategorySuggestion>
    ) = withContext(Dispatchers.IO) {
        if (suggestions.isEmpty()) return@withContext
        runAtomic {
            val all = dao.getAllCategories().associateBy { it.name }
            suggestions.forEach { s ->
                val cat = all[s.categoryName] ?: return@forEach
                dao.upsertCategory(
                    cat.copy(
                        budgetLimit = MoneyUtils.round2(s.suggestedLimit.coerceAtLeast(0.0)),
                        budgetPeriod = com.example.domain.BudgetPeriod.MONTHLY.code
                    )
                )
            }
        }
    }

    suspend fun deleteCategory(name: String) = withContext(Dispatchers.IO) {
        if (name == "Other") return@withContext
        runAtomic {
            dao.renameTransactionCategory(name, "Other")
            dao.renameRecurringCategory(name, "Other")
            dao.renameRuleCategory(name, "Other")
            dao.deleteCategory(name)
        }
    }

    suspend fun addRecurring(
        name: String,
        amount: Double,
        category: String,
        dayOfMonth: Int,
        alreadyPaidThisMonth: Boolean? = null,
        logHistoryWithoutBalanceChange: Boolean = false
    ) = withContext(Dispatchers.IO) {
        saveRecurring(
            existing = null,
            name = name,
            amount = amount,
            category = category,
            dayOfMonth = dayOfMonth,
            alreadyPaidThisMonth = alreadyPaidThisMonth,
            logHistoryWithoutBalanceChange = logHistoryWithoutBalanceChange
        )
    }

    suspend fun saveRecurring(
        existing: RecurringEntity?,
        name: String,
        amount: Double,
        category: String,
        dayOfMonth: Int,
        alreadyPaidThisMonth: Boolean? = null,
        logHistoryWithoutBalanceChange: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val now = Calendar.getInstance()
        val curYear = now.get(Calendar.YEAR)
        val curMonth = now.get(Calendar.MONTH)
        val curYm = curYear * 12 + curMonth
        val recId = existing?.id ?: IdGenerator.nextId()

        val lastYm: Int? = when (alreadyPaidThisMonth) {
            true -> curYm
            false -> {
                val prev = existing?.lastPostedYearMonth
                if (prev != null && prev >= curYm) curYm - 1 else prev
            }
            null -> existing?.lastPostedYearMonth ?: if (dayOfMonth < now.get(Calendar.DAY_OF_MONTH)) {
                curYm
            } else null
        }

        runAtomic {
            dao.upsertRecurring(
                RecurringEntity(
                    id = recId,
                    name = name,
                    amount = amount,
                    category = category,
                    dayOfMonth = dayOfMonth,
                    lastPostedYearMonth = lastYm
                )
            )

            if (alreadyPaidThisMonth == true && logHistoryWithoutBalanceChange) {
                val ymPrefix = MoneyUtils.yearMonthKey(curYear, curMonth)
                val alreadyLogged = dao.getAllTransactions().any { tx ->
                    !tx.isIncome &&
                        tx.date.startsWith(ymPrefix) &&
                        tx.note.equals(name, ignoreCase = true) &&
                        tx.tags.contains("recurring", ignoreCase = true)
                }
                if (!alreadyLogged) {
                    val maxDay = MoneyUtils.daysInMonth(curYear, curMonth)
                    val clampedDay = dayOfMonth.coerceIn(1, maxDay).coerceAtMost(now.get(Calendar.DAY_OF_MONTH))
                    val txDate = MoneyUtils.formatYmd(curYear, curMonth, clampedDay)
                    dao.upsertTransaction(
                        TransactionEntity(
                            id = IdGenerator.nextId(),
                            amount = MoneyUtils.round2(amount.coerceAtLeast(0.01)),
                            category = category,
                            isIncome = false,
                            note = name,
                            tags = "recurring,no-bal",
                            date = txDate,
                            paymentMode = ""
                        )
                    )
                }
            }
        }
        if (alreadyPaidThisMonth == true) {
            prefs.clearRecurringSkipped(recId, curYm)
        }
    }

    /** Logs a recurring entry once the user confirms it was done/paid, optionally deducting from chosen paymentMode. */
    suspend fun confirmRecurringDone(
        rec: RecurringEntity,
        year: Int,
        monthZeroBased: Int,
        actualAmount: Double = rec.amount,
        paymentMode: String = "",
        dateYmd: String = MoneyUtils.todayYmd(),
        adjustBalance: Boolean = true
    ): TransactionEntity = withContext(Dispatchers.IO) {
        val ym = year * 12 + monthZeroBased
        val safeAmt = MoneyUtils.round2(actualAmount.coerceAtLeast(0.01))
        val tx = TransactionEntity(
            id = IdGenerator.nextId(),
            amount = safeAmt,
            category = rec.category,
            isIncome = false,
            note = rec.name,
            tags = if (adjustBalance) "recurring" else "recurring,no-bal",
            date = dateYmd,
            paymentMode = paymentMode
        )
        runAtomic {
            val existing = dao.getAllTransactions()
            val alreadyPosted = existing.any { e ->
                !e.isIncome &&
                    e.date.trim().take(10) == dateYmd.trim().take(10) &&
                    kotlin.math.abs(e.amount - safeAmt) < 0.01 &&
                    (e.note.equals(rec.name, ignoreCase = true) ||
                        (FinancialAnalyticsEngine.classifyTransaction(tx) == TransactionKind.LOAN_EMI_REPAYMENT &&
                            FinancialAnalyticsEngine.classifyTransaction(e) == TransactionKind.LOAN_EMI_REPAYMENT))
            }
            if (!alreadyPosted) {
                dao.upsertTransaction(tx)
                applyTxBalanceEffect(tx, 1)
            }
            val updatedLastYm = max(rec.lastPostedYearMonth ?: -1, ym)
            dao.upsertRecurring(rec.copy(lastPostedYearMonth = updatedLastYm))
        }
        prefs.clearRecurringSkipped(rec.id, ym)
        tx
    }

    suspend fun skipRecurringForMonth(recId: Long, year: Int, monthZeroBased: Int) = withContext(Dispatchers.IO) {
        prefs.markRecurringSkipped(recId, year * 12 + monthZeroBased)
    }

    suspend fun unskipRecurringForMonth(recId: Long, year: Int, monthZeroBased: Int) = withContext(Dispatchers.IO) {
        prefs.clearRecurringSkipped(recId, year * 12 + monthZeroBased)
    }

    suspend fun deleteRecurring(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteRecurring(id)
    }

    suspend fun setBudgetAndCurrency(budget: Double, currency: String) = prefs.setBudgetAndCurrency(budget, currency)
    suspend fun setPalette(key: String) = prefs.setPalette(key)
    suspend fun setThemeMode(mode: String) = prefs.setThemeMode(mode)
    suspend fun setHideBalances(hide: Boolean) = prefs.setHideBalances(hide)
    suspend fun setGitHubRepo(repo: String) = prefs.setGitHubRepo(repo)
    suspend fun setLastNotifiedUpdateCode(code: Int) = prefs.setLastNotifiedUpdateCode(code)
    suspend fun setDriveSyncFile(uri: String, fileName: String) = prefs.setDriveSyncFile(uri, fileName)
    suspend fun clearDriveSyncFile() = prefs.clearDriveSyncFile()
    suspend fun setAutoDriveSync(enabled: Boolean) = prefs.setAutoDriveSync(enabled)
    suspend fun markDriveSyncNow() = prefs.markDriveSyncNow()
    suspend fun setRecurringRemindersEnabled(enabled: Boolean) = prefs.setRecurringRemindersEnabled(enabled)
    suspend fun setRecurringReminderHour(hour: Int) = prefs.setRecurringReminderHour(hour)
    suspend fun setPinHash(hash: String?) = prefs.setPinHash(hash)
    suspend fun setPinLockoutState(failedAttempts: Int, lockoutUntilMs: Long) =
        prefs.setPinLockoutState(failedAttempts, lockoutUntilMs)
    suspend fun markBackupNow() = prefs.markBackupNow()

    /** Exports complete app data as a JSON snapshot (used by Google Drive sync & encrypted backups). */
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val p = prefs.getSnapshot()
        val root = JSONObject()
        root.put("schema", "XPM_DRIVE_V1")
        root.put("backupFormatVersion", 2)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("budget", p.monthlyBudget)
        root.put("cur", p.currency)
        root.put("last", p.lastCategory)
        root.put("schemaVersion", ExpenseDatabase.SCHEMA_VERSION)
        root.put("lpm", p.lastPaymentMode)
        root.put("ui", JSONObject().apply {
            put("pal", p.paletteKey)
            put("mode", p.themeMode)
        })

        val itemsArr = JSONArray()
        dao.getAllTransactions().forEach { tx ->
            itemsArr.put(JSONObject().apply {
                put("id", tx.id)
                put("amt", tx.amount)
                put("cat", tx.category)
                if (tx.isIncome) put("t", "i")
                put("note", tx.note)
                put("tags", tx.tags)
                put("date", tx.date)
                if (tx.paymentMode.isNotEmpty()) put("pm", tx.paymentMode)
                if (tx.ref != null) put("ref", tx.ref)
                if (tx.txKind.isNotEmpty()) put("kind", tx.txKind)
                if (tx.principalPart > 0.0) put("prin", tx.principalPart)
                if (tx.interestPart > 0.0) put("intr", tx.interestPart)
                if (tx.chargesPart > 0.0) put("chg", tx.chargesPart)
                if (tx.receiptUri.isNotEmpty()) put("rcpt", tx.receiptUri)
                if (tx.createdAt > 0L) put("catTs", tx.createdAt)
                if (tx.updatedAt > 0L) put("updTs", tx.updatedAt)
                if (tx.importBatchId > 0L) put("batchId", tx.importBatchId)
            })
        }
        root.put("items", itemsArr)

        val clArr = JSONArray()
        val budObj = JSONObject()
        val catCfgObj = JSONObject()
        dao.getAllCategories().forEach { c ->
            clArr.put(JSONArray().apply { put(c.name); put(c.emoji); put(c.colorHex) })
            if (c.budgetLimit > 0) budObj.put(c.name, c.budgetLimit)
            if (c.rolloverEnabled || c.budgetPeriod != "MONTHLY") {
                catCfgObj.put(c.name, JSONObject().apply {
                    put("rollover", c.rolloverEnabled)
                    put("period", c.budgetPeriod)
                })
            }
        }
        root.put("cl", clArr)
        root.put("bud", budObj)
        if (catCfgObj.length() > 0) root.put("catCfg", catCfgObj)

        val accArr = JSONArray()
        dao.getAllAccounts().forEach { a ->
            accArr.put(JSONObject().apply {
                put("id", a.id); put("name", a.name); put("bal", a.balance)
                put("type", a.accountType); put("inst", a.institutionName)
                put("last4", a.accountLast4); put("recAt", a.lastReconciledAt)
            })
        }
        root.put("acc", accArr)

        val loansArr = JSONArray()
        dao.getAllLoans().forEach { l ->
            loansArr.put(JSONObject().apply {
                put("id", l.id); put("name", l.name); put("orig", l.originalAmount)
                put("out", l.outstanding); put("emi", l.emi); put("rate", l.interestRate); put("day", l.dueDay)
                put("start", l.startDate); put("mat", l.maturityDate); put("lender", l.lender); put("insName", l.loanInsuranceName)
                if (l.foreclosureChargePct > 0.0) put("fcPct", l.foreclosureChargePct)
                if (l.processingFee > 0.0) put("procFee", l.processingFee)
            })
        }
        root.put("loans", loansArr)

        val cardsArr = JSONArray()
        dao.getAllCards().forEach { c ->
            cardsArr.put(JSONObject().apply {
                put("id", c.id); put("name", c.name); put("last4", c.last4)
                put("limit", c.creditLimit); put("out", c.outstanding); put("day", c.dueDay)
                put("stmt", c.statementBalance); put("minDue", c.minDue); put("cycleDay", c.billingCycleDay)
            })
        }
        root.put("cards", cardsArr)

        val trArr = JSONArray()
        dao.getAllTransfers().forEach { tr ->
            trArr.put(JSONObject().apply {
                put("id", tr.id); put("amt", tr.amount); put("from", tr.fromAccount)
                put("to", tr.toAccount); put("date", tr.date)
            })
        }
        root.put("tr", trArr)

        val iouArr = JSONArray()
        dao.getAllIous().forEach { o ->
            iouArr.put(JSONObject().apply {
                put("id", o.id); put("who", o.person); put("amt", o.amount)
                put("dir", if (o.isLent) "l" else "b"); put("note", o.note)
                put("date", o.date); put("p", o.accountKey)
                if (o.isSettled) put("done", 1)
            })
        }
        root.put("iou", iouArr)

        val goalsArr = JSONArray()
        dao.getAllGoals().forEach { g ->
            goalsArr.put(JSONObject().apply {
                put("id", g.id); put("name", g.name); put("target", g.targetAmount)
                put("saved", g.savedAmount); put("date", g.targetDate)
            })
        }
        root.put("goals", goalsArr)

        val recArr = JSONArray()
        dao.getAllRecurring().forEach { r ->
            recArr.put(JSONObject().apply {
                put("id", r.id); put("name", r.name); put("amt", r.amount)
                put("cat", r.category); put("day", r.dayOfMonth)
                if (r.lastPostedYearMonth != null) put("last", r.lastPostedYearMonth)
            })
        }
        root.put("rec", recArr)

        val rulesObj = JSONObject()
        dao.getAllRules().forEach { r -> rulesObj.put(r.keyword, r.categoryName) }
        root.put("rules", rulesObj)

        val insArr = JSONArray()
        dao.getAllInsurances().forEach { ins ->
            insArr.put(JSONObject().apply {
                put("id", ins.id); put("name", ins.name); put("type", ins.type)
                put("insurer", ins.insurer); put("policyNo", ins.policyNumber)
                put("cover", ins.coverageAmount); put("prem", ins.premiumAmount)
                put("freq", ins.frequency); put("due", ins.nextDueDate)
                put("paid", ins.totalPaid); put("loan", ins.linkedLoanName)
                put("notes", ins.notes)
            })
        }
        root.put("insurances", insArr)

        val reconArr = JSONArray()
        dao.getAllReconciliations().forEach { r ->
            reconArr.put(JSONObject().apply {
                put("id", r.id); put("accId", r.accountId); put("accName", r.accountName)
                put("exp", r.expectedBalance); put("act", r.actualBalance)
                put("diff", r.difference); put("note", r.note); put("ts", r.createdAt)
            })
        }
        root.put("reconciliations", reconArr)

        val nwArr = JSONArray()
        dao.getAllNetWorthSnapshots().forEach { s ->
            nwArr.put(JSONObject().apply {
                put("id", s.id); put("date", s.date); put("liq", s.liquidAssets)
                put("inv", s.investments); put("liab", s.totalLiabilities)
                put("nw", s.netWorth); put("ts", s.createdAt)
            })
        }
        root.put("netWorthSnapshots", nwArr)

        val assetsArr = JSONArray()
        dao.getAllAssets().forEach { a ->
            assetsArr.put(JSONObject().apply {
                put("id", a.id); put("name", a.name); put("cat", a.category)
                put("val", a.currentValue); put("date", a.lastUpdatedDate)
                if (a.linkedLoanId != null) put("loanId", a.linkedLoanId)
                put("notes", a.notes); put("ts", a.updatedAt)
            })
        }
        root.put("assets", assetsArr)

        val rateChangesArr = JSONArray()
        dao.getAllLoanRateChanges().forEach { rc ->
            rateChangesArr.put(JSONObject().apply {
                put("id", rc.id); put("loanId", rc.loanId); put("date", rc.effectiveDateYmd)
                put("rate", rc.newAnnualRatePct); put("note", rc.note); put("ts", rc.createdAt)
            })
        }
        root.put("loanRateChanges", rateChangesArr)

        val splitGroupsArr = JSONArray()
        dao.getAllSplitGroups().forEach { sg ->
            splitGroupsArr.put(JSONObject().apply {
                put("id", sg.id); put("name", sg.name); put("type", sg.groupType)
                put("self", sg.selfMemberName); put("members", sg.membersCsv)
                put("arch", sg.isArchived); put("ts", sg.createdAt)
            })
        }
        root.put("splitGroups", splitGroupsArr)

        val splitExpArr = JSONArray()
        dao.getAllSplitExpenses().forEach { se ->
            splitExpArr.put(JSONObject().apply {
                put("id", se.id); put("groupId", se.groupId); put("title", se.title)
                put("amt", se.totalAmount); put("cat", se.category); put("date", se.dateYmd)
                put("paidBy", se.paidByMember); put("mode", se.splitMode)
                put("myShare", se.myShareAmount); put("acc", se.accountKey)
                put("txIds", se.linkedTxIdsCsv); put("ts", se.createdAt)
            })
        }
        root.put("splitExpenses", splitExpArr)

        val splitShareArr = JSONArray()
        dao.getAllSplitShares().forEach { sh ->
            splitShareArr.put(JSONObject().apply {
                put("id", sh.id); put("expId", sh.expenseId); put("groupId", sh.groupId)
                put("member", sh.memberName); put("amt", sh.shareAmount)
                put("pct", sh.sharePercent); put("item", sh.itemLabel)
            })
        }
        root.put("splitShares", splitShareArr)

        val importProfilesArr = JSONArray()
        dao.getAllImportProfiles().forEach { ip ->
            importProfilesArr.put(JSONObject().apply {
                put("id", ip.id); put("name", ip.name); put("acc", ip.accountKey)
                put("dCol", ip.dateColIndex); put("descCol", ip.descColIndex)
                put("drCol", ip.debitColIndex); put("crCol", ip.creditColIndex)
                put("amtCol", ip.amountColIndex); put("typeCol", ip.typeColIndex)
                put("hdr", ip.hasHeaderRow); put("delim", ip.delimiter); put("ts", ip.updatedAt)
            })
        }
        root.put("importProfiles", importProfilesArr)

        val importBatchesArr = JSONArray()
        dao.getAllImportBatches().forEach { ib ->
            importBatchesArr.put(JSONObject().apply {
                put("id", ib.id); put("prof", ib.profileName); put("src", ib.sourceType)
                put("file", ib.fileName); put("acc", ib.accountKey)
                put("rows", ib.rowCount); put("total", ib.totalAmount)
                put("bal", ib.appliedToAccountBalance); put("ts", ib.importedAt)
            })
        }
        root.put("importBatches", importBatchesArr)
        root.put("sha256Checksum", SecurityUtils.computeBackupPayloadSha256(root))

        root.toString()
    }

    /** Exports complete state as encrypted XPM1 backup string interoperable with the web Expense Manager. */
    suspend fun createEncryptedBackup(passphrase: String): String = withContext(Dispatchers.IO) {
        require(passphrase.length >= 6) { "Backup passphrase must be at least 6 characters" }
        val json = exportBackupJson()
        val encrypted = SecurityUtils.encryptBackup(json, passphrase)
        val verified = SecurityUtils.decryptBackup(encrypted, passphrase)
        require(verified == json) { "Encrypted backup integrity verification failed" }
        prefs.markBackupNow()
        encrypted
    }

    /** Decrypts and validates an encrypted backup WITHOUT modifying local data, returning preview counts. */
    suspend fun verifyEncryptedBackup(payload: String, passphrase: String): BackupPreviewSummary = withContext(Dispatchers.IO) {
        val plain = SecurityUtils.decryptBackup(payload, passphrase)
        val root = JSONObject(plain)
        val checksumValid = SecurityUtils.verifyBackupPayloadChecksum(root)
        require(checksumValid != false) {
            "Backup SHA-256 checksum mismatch — archive may be corrupted or modified."
        }
        BackupPreviewSummary(
            backupFormatVersion = root.optInt("backupFormatVersion", 1),
            schemaVersion = root.optInt("schemaVersion", 5),
            exportedAtMillis = root.optLong("exportedAt", 0L),
            checksumValid = checksumValid,
            transactionsCount = root.optJSONArray("items")?.length() ?: 0,
            accountsCount = root.optJSONArray("acc")?.length() ?: 0,
            loansCount = root.optJSONArray("loans")?.length() ?: 0,
            cardsCount = root.optJSONArray("cards")?.length() ?: 0,
            insurancesCount = root.optJSONArray("insurances")?.length() ?: 0,
            assetsCount = root.optJSONArray("assets")?.length() ?: 0,
            goalsCount = root.optJSONArray("goals")?.length() ?: 0,
            transfersCount = root.optJSONArray("tr")?.length() ?: 0
        )
    }

    suspend fun restoreEncryptedBackup(
        payload: String,
        passphrase: String,
        mode: BackupRestoreMode = BackupRestoreMode.REPLACE_ALL
    ) = withContext(Dispatchers.IO) {
        val plain = SecurityUtils.decryptBackup(payload, passphrase)
        restoreBackupJson(plain, mode)
    }

    suspend fun restoreBackupJson(
        plainJson: String,
        restoreMode: BackupRestoreMode = BackupRestoreMode.REPLACE_ALL
    ) = withContext(Dispatchers.IO) {
        val root = JSONObject(plainJson)
        val checksumValid = SecurityUtils.verifyBackupPayloadChecksum(root)
        require(checksumValid != false) {
            "Backup SHA-256 checksum mismatch — restore aborted to protect existing data."
        }

        val budget = root.optDouble("budget", 0.0)
        val cur = root.optString("cur", "₹").ifBlank { "₹" }
        val lastCat = root.optString("last", "Food").ifBlank { "Food" }
        val lastPm = root.optString("lpm", "a:1").ifBlank { "a:1" }
        val ui = root.optJSONObject("ui")
        val pal = ui?.optString("pal", "espresso")?.ifBlank { "espresso" } ?: "espresso"
        val themeMode = ui?.optString("mode", "dark")?.ifBlank { "dark" } ?: "dark"

        val budObj = root.optJSONObject("bud") ?: JSONObject()
        val catCfgObj = root.optJSONObject("catCfg")
        val clArr = root.optJSONArray("cl")
        val cats = mutableListOf<CategoryEntity>()
        if (clArr != null && clArr.length() > 0) {
            for (i in 0 until clArr.length()) {
                val arr = clArr.optJSONArray(i) ?: continue
                val name = arr.optString(0)
                if (name.isBlank()) continue
                val cfgObj = catCfgObj?.optJSONObject(name)
                cats.add(
                    CategoryEntity(
                        name = name,
                        emoji = arr.optString(1, "🏷️"),
                        colorHex = arr.optString(2, "#64748B"),
                        budgetLimit = budObj.optDouble(name, 0.0),
                        sortOrder = i,
                        rolloverEnabled = cfgObj?.optBoolean("rollover", false) ?: false,
                        budgetPeriod = cfgObj?.optString("period", "MONTHLY")?.ifBlank { "MONTHLY" } ?: "MONTHLY"
                    )
                )
            }
        } else {
            MoneyUtils.DEFAULT_CATEGORIES.forEach {
                val cfgObj = catCfgObj?.optJSONObject(it.name)
                cats.add(
                    it.copy(
                        budgetLimit = budObj.optDouble(it.name, 0.0),
                        rolloverEnabled = cfgObj?.optBoolean("rollover", false) ?: false,
                        budgetPeriod = cfgObj?.optString("period", "MONTHLY")?.ifBlank { "MONTHLY" } ?: "MONTHLY"
                    )
                )
            }
        }

        fun restoredId(o: JSONObject): Long {
            val existing = if (o.has("id") && !o.isNull("id")) o.optLong("id", 0L) else 0L
            return if (existing > 0L) {
                IdGenerator.ensureAtLeast(existing)
                existing
            } else {
                IdGenerator.nextId()
            }
        }

        val items = mutableListOf<TransactionEntity>()
        val itemsArr = root.optJSONArray("items") ?: JSONArray()
        for (i in 0 until itemsArr.length()) {
            val o = itemsArr.optJSONObject(i) ?: continue
            items.add(
                TransactionEntity(
                    id = restoredId(o),
                    amount = o.optDouble("amt", 0.0),
                    category = o.optString("cat", "Other"),
                    isIncome = o.optString("t", "") == "i",
                    note = o.optString("note", ""),
                    tags = o.optString("tags", ""),
                    date = o.optString("date", MoneyUtils.todayYmd()),
                    paymentMode = o.optString("pm", ""),
                    ref = if (o.has("ref") && !o.isNull("ref")) o.optString("ref") else null,
                    txKind = o.optString("kind", ""),
                    principalPart = o.optDouble("prin", 0.0),
                    interestPart = o.optDouble("intr", 0.0),
                    chargesPart = o.optDouble("chg", 0.0),
                    receiptUri = o.optString("rcpt", ""),
                    createdAt = o.optLong("catTs", 0L),
                    updatedAt = o.optLong("updTs", 0L),
                    importBatchId = o.optLong("batchId", 0L)
                )
            )
        }

        val accounts = mutableListOf<AccountEntity>()
        val accArr = root.optJSONArray("acc")
        if (accArr != null && accArr.length() > 0) {
            for (i in 0 until accArr.length()) {
                val o = accArr.optJSONObject(i) ?: continue
                accounts.add(
                    AccountEntity(
                        id = o.optLong("id", i + 1L).also { IdGenerator.ensureAtLeast(it) },
                        name = o.optString("name", "Account"),
                        balance = o.optDouble("bal", 0.0),
                        accountType = o.optString("type", "Bank"),
                        institutionName = o.optString("inst", ""),
                        accountLast4 = o.optString("last4", ""),
                        lastReconciledAt = o.optLong("recAt", 0L)
                    )
                )
            }
        } else {
            accounts.add(AccountEntity(1L, "UPI / Bank", 0.0))
            accounts.add(AccountEntity(2L, "Cash", 0.0))
        }

        val loans = mutableListOf<LoanEntity>()
        val loansArr = root.optJSONArray("loans") ?: JSONArray()
        for (i in 0 until loansArr.length()) {
            val o = loansArr.optJSONObject(i) ?: continue
            loans.add(
                LoanEntity(
                    id = restoredId(o),
                    name = o.optString("name", "Loan"),
                    originalAmount = o.optDouble("orig", 0.0),
                    outstanding = o.optDouble("out", 0.0),
                    emi = o.optDouble("emi", 0.0),
                    interestRate = o.optDouble("rate", 0.0),
                    dueDay = o.optInt("day", 1),
                    startDate = o.optString("start", ""),
                    maturityDate = o.optString("mat", ""),
                    lender = o.optString("lender", ""),
                    loanInsuranceName = o.optString("insName", ""),
                    foreclosureChargePct = o.optDouble("fcPct", 0.0),
                    processingFee = o.optDouble("procFee", 0.0)
                )
            )
        }

        val cards = mutableListOf<CreditCardEntity>()
        val cardsArr = root.optJSONArray("cards") ?: JSONArray()
        for (i in 0 until cardsArr.length()) {
            val o = cardsArr.optJSONObject(i) ?: continue
            cards.add(
                CreditCardEntity(
                    id = restoredId(o),
                    name = o.optString("name", "Card"),
                    last4 = o.optString("last4", ""),
                    creditLimit = o.optDouble("limit", 0.0),
                    outstanding = o.optDouble("out", 0.0),
                    dueDay = o.optInt("day", 1),
                    statementBalance = o.optDouble("stmt", 0.0),
                    minDue = o.optDouble("minDue", 0.0),
                    billingCycleDay = o.optInt("cycleDay", 1)
                )
            )
        }

        val transfers = mutableListOf<TransferEntity>()
        val trArr = root.optJSONArray("tr") ?: JSONArray()
        for (i in 0 until trArr.length()) {
            val o = trArr.optJSONObject(i) ?: continue
            transfers.add(
                TransferEntity(
                    id = restoredId(o),
                    amount = o.optDouble("amt", 0.0),
                    fromAccount = o.optString("from", "a:1"),
                    toAccount = o.optString("to", "a:2"),
                    date = o.optString("date", MoneyUtils.todayYmd())
                )
            )
        }

        val ious = mutableListOf<IouEntity>()
        val iouArr = root.optJSONArray("iou") ?: JSONArray()
        for (i in 0 until iouArr.length()) {
            val o = iouArr.optJSONObject(i) ?: continue
            ious.add(
                IouEntity(
                    id = restoredId(o),
                    person = o.optString("who", ""),
                    amount = o.optDouble("amt", 0.0),
                    isLent = o.optString("dir", "l") == "l",
                    note = o.optString("note", ""),
                    date = o.optString("date", MoneyUtils.todayYmd()),
                    accountKey = o.optString("p", "a:1"),
                    isSettled = o.optInt("done", 0) == 1 || o.optBoolean("done", false)
                )
            )
        }

        val goals = mutableListOf<SavingsGoalEntity>()
        val goalsArr = root.optJSONArray("goals") ?: JSONArray()
        for (i in 0 until goalsArr.length()) {
            val o = goalsArr.optJSONObject(i) ?: continue
            goals.add(
                SavingsGoalEntity(
                    id = restoredId(o),
                    name = o.optString("name", "Goal"),
                    targetAmount = o.optDouble("target", 0.0),
                    savedAmount = o.optDouble("saved", 0.0),
                    targetDate = o.optString("date", "")
                )
            )
        }

        val recs = mutableListOf<RecurringEntity>()
        val recArr = root.optJSONArray("rec") ?: JSONArray()
        for (i in 0 until recArr.length()) {
            val o = recArr.optJSONObject(i) ?: continue
            recs.add(
                RecurringEntity(
                    id = restoredId(o),
                    name = o.optString("name", ""),
                    amount = o.optDouble("amt", 0.0),
                    category = o.optString("cat", "Bills"),
                    dayOfMonth = o.optInt("day", 1),
                    lastPostedYearMonth = if (o.has("last") && !o.isNull("last")) o.optInt("last") else null
                )
            )
        }

        val rulesList = mutableListOf<CategoryRuleEntity>()
        val rulesObj = root.optJSONObject("rules") ?: JSONObject()
        val keys = rulesObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            rulesList.add(CategoryRuleEntity(k, rulesObj.optString(k, "Other")))
        }

        val insurancesList = mutableListOf<InsuranceEntity>()
        val insArr = root.optJSONArray("insurances") ?: JSONArray()
        for (i in 0 until insArr.length()) {
            val o = insArr.optJSONObject(i) ?: continue
            insurancesList.add(
                InsuranceEntity(
                    id = restoredId(o),
                    name = o.optString("name", "Insurance"),
                    type = o.optString("type", "Health"),
                    insurer = o.optString("insurer", ""),
                    policyNumber = o.optString("policyNo", ""),
                    coverageAmount = o.optDouble("cover", 0.0),
                    premiumAmount = o.optDouble("prem", 0.0),
                    frequency = o.optString("freq", "Yearly"),
                    nextDueDate = o.optString("due", ""),
                    totalPaid = o.optDouble("paid", 0.0),
                    linkedLoanName = o.optString("loan", ""),
                    notes = o.optString("notes", "")
                )
            )
        }

        val reconciliationsList = mutableListOf<AccountReconciliationEntity>()
        val reconArr = root.optJSONArray("reconciliations") ?: JSONArray()
        for (i in 0 until reconArr.length()) {
            val o = reconArr.optJSONObject(i) ?: continue
            reconciliationsList.add(
                AccountReconciliationEntity(
                    id = restoredId(o),
                    accountId = o.optLong("accId", 0L),
                    accountName = o.optString("accName", "Account"),
                    expectedBalance = o.optDouble("exp", 0.0),
                    actualBalance = o.optDouble("act", 0.0),
                    difference = o.optDouble("diff", 0.0),
                    note = o.optString("note", ""),
                    createdAt = o.optLong("ts", System.currentTimeMillis())
                )
            )
        }

        val nwList = mutableListOf<NetWorthSnapshotEntity>()
        val nwArr = root.optJSONArray("netWorthSnapshots") ?: JSONArray()
        for (i in 0 until nwArr.length()) {
            val o = nwArr.optJSONObject(i) ?: continue
            nwList.add(
                NetWorthSnapshotEntity(
                    id = restoredId(o),
                    date = o.optString("date", MoneyUtils.todayYmd()),
                    liquidAssets = o.optDouble("liq", 0.0),
                    investments = o.optDouble("inv", 0.0),
                    totalLiabilities = o.optDouble("liab", 0.0),
                    netWorth = o.optDouble("nw", 0.0),
                    createdAt = o.optLong("ts", System.currentTimeMillis())
                )
            )
        }

        val assetsList = mutableListOf<AssetEntity>()
        val assetsArr = root.optJSONArray("assets") ?: JSONArray()
        for (i in 0 until assetsArr.length()) {
            val o = assetsArr.optJSONObject(i) ?: continue
            val loanIdRaw = if (o.has("loanId") && !o.isNull("loanId")) o.optLong("loanId", 0L) else 0L
            assetsList.add(
                AssetEntity(
                    id = restoredId(o),
                    name = o.optString("name", "Asset"),
                    category = o.optString("cat", "Other"),
                    currentValue = o.optDouble("val", 0.0),
                    lastUpdatedDate = o.optString("date", MoneyUtils.todayYmd()),
                    linkedLoanId = if (loanIdRaw > 0L) loanIdRaw else null,
                    notes = o.optString("notes", ""),
                    updatedAt = o.optLong("ts", System.currentTimeMillis())
                )
            )
        }

        val rateChangesList = mutableListOf<LoanRateChangeEntity>()
        val rcArr = root.optJSONArray("loanRateChanges") ?: JSONArray()
        for (i in 0 until rcArr.length()) {
            val o = rcArr.optJSONObject(i) ?: continue
            rateChangesList.add(
                LoanRateChangeEntity(
                    id = restoredId(o),
                    loanId = o.optLong("loanId", 0L),
                    effectiveDateYmd = o.optString("date", MoneyUtils.todayYmd()),
                    newAnnualRatePct = o.optDouble("rate", 0.0),
                    note = o.optString("note", ""),
                    createdAt = o.optLong("ts", System.currentTimeMillis())
                )
            )
        }

        val splitGroupsList = mutableListOf<SplitGroupEntity>()
        val sgArr = root.optJSONArray("splitGroups") ?: JSONArray()
        for (i in 0 until sgArr.length()) {
            val o = sgArr.optJSONObject(i) ?: continue
            splitGroupsList.add(
                SplitGroupEntity(
                    id = restoredId(o),
                    name = o.optString("name", "Group"),
                    groupType = o.optString("type", "TRIP"),
                    selfMemberName = o.optString("self", "Me"),
                    membersCsv = o.optString("members", "Me"),
                    isArchived = o.optBoolean("arch", false),
                    createdAt = o.optLong("ts", System.currentTimeMillis())
                )
            )
        }

        val splitExpList = mutableListOf<SplitExpenseEntity>()
        val seArr = root.optJSONArray("splitExpenses") ?: JSONArray()
        for (i in 0 until seArr.length()) {
            val o = seArr.optJSONObject(i) ?: continue
            splitExpList.add(
                SplitExpenseEntity(
                    id = restoredId(o),
                    groupId = o.optLong("groupId", 0L),
                    title = o.optString("title", "Expense"),
                    totalAmount = o.optDouble("amt", 0.0),
                    category = o.optString("cat", "Other"),
                    dateYmd = o.optString("date", MoneyUtils.todayYmd()),
                    paidByMember = o.optString("paidBy", "Me"),
                    splitMode = o.optString("mode", "EQUAL"),
                    myShareAmount = o.optDouble("myShare", 0.0),
                    accountKey = o.optString("acc", ""),
                    linkedTxIdsCsv = o.optString("txIds", ""),
                    createdAt = o.optLong("ts", System.currentTimeMillis())
                )
            )
        }

        val splitShareList = mutableListOf<SplitShareEntity>()
        val ssArr = root.optJSONArray("splitShares") ?: JSONArray()
        for (i in 0 until ssArr.length()) {
            val o = ssArr.optJSONObject(i) ?: continue
            splitShareList.add(
                SplitShareEntity(
                    id = restoredId(o),
                    expenseId = o.optLong("expId", 0L),
                    groupId = o.optLong("groupId", 0L),
                    memberName = o.optString("member", "Me"),
                    shareAmount = o.optDouble("amt", 0.0),
                    sharePercent = o.optDouble("pct", 0.0),
                    itemLabel = o.optString("item", "")
                )
            )
        }

        val importProfilesList = mutableListOf<ImportProfileEntity>()
        val ipArr = root.optJSONArray("importProfiles") ?: JSONArray()
        for (i in 0 until ipArr.length()) {
            val o = ipArr.optJSONObject(i) ?: continue
            importProfilesList.add(
                ImportProfileEntity(
                    id = restoredId(o),
                    name = o.optString("name", "Bank Profile"),
                    accountKey = o.optString("acc", ""),
                    dateColIndex = o.optInt("dCol", 0),
                    descColIndex = o.optInt("descCol", 1),
                    debitColIndex = o.optInt("drCol", -1),
                    creditColIndex = o.optInt("crCol", -1),
                    amountColIndex = o.optInt("amtCol", 2),
                    typeColIndex = o.optInt("typeCol", -1),
                    hasHeaderRow = o.optBoolean("hdr", true),
                    delimiter = o.optString("delim", ","),
                    updatedAt = o.optLong("ts", System.currentTimeMillis())
                )
            )
        }

        val importBatchesList = mutableListOf<ImportBatchEntity>()
        val ibArr = root.optJSONArray("importBatches") ?: JSONArray()
        for (i in 0 until ibArr.length()) {
            val o = ibArr.optJSONObject(i) ?: continue
            importBatchesList.add(
                ImportBatchEntity(
                    id = restoredId(o),
                    profileName = o.optString("prof", "Default"),
                    sourceType = o.optString("src", "CSV"),
                    fileName = o.optString("file", "Statement"),
                    accountKey = o.optString("acc", ""),
                    rowCount = o.optInt("rows", 0),
                    totalAmount = o.optDouble("total", 0.0),
                    appliedToAccountBalance = o.optBoolean("bal", false),
                    importedAt = o.optLong("ts", System.currentTimeMillis())
                )
            )
        }

        if (restoreMode == BackupRestoreMode.REPLACE_ALL) {
            runAtomic {
                dao.clearTransactions()
                dao.clearCategories()
                dao.clearAccounts()
                dao.clearLoans()
                dao.clearLoanRateChanges()
                dao.clearCards()
                dao.clearTransfers()
                dao.clearIous()
                dao.clearGoals()
                dao.clearRecurring()
                dao.clearRules()
                dao.clearInsurances()
                dao.clearReconciliations()
                dao.clearNetWorthSnapshots()
                dao.clearAssets()
                dao.clearSplitShares()
                dao.clearSplitExpenses()
                dao.clearSplitGroups()
                dao.clearImportProfiles()
                dao.clearImportBatches()

                dao.upsertCategories(cats)
                dao.upsertAccounts(accounts)
                dao.upsertTransactions(items)
                dao.upsertLoans(loans)
                if (rateChangesList.isNotEmpty()) dao.upsertLoanRateChanges(rateChangesList)
                dao.upsertCards(cards)
                dao.upsertTransfers(transfers)
                dao.upsertIous(ious)
                dao.upsertGoals(goals)
                dao.upsertRecurrings(recs)
                dao.upsertRules(rulesList)
                dao.upsertInsurances(insurancesList)
                if (reconciliationsList.isNotEmpty()) dao.upsertReconciliations(reconciliationsList)
                if (nwList.isNotEmpty()) dao.upsertNetWorthSnapshots(nwList)
                if (assetsList.isNotEmpty()) dao.upsertAssets(assetsList)
                if (splitGroupsList.isNotEmpty()) dao.upsertSplitGroups(splitGroupsList)
                if (splitExpList.isNotEmpty()) dao.upsertSplitExpenses(splitExpList)
                if (splitShareList.isNotEmpty()) dao.upsertSplitShares(splitShareList)
                if (importProfilesList.isNotEmpty()) dao.upsertImportProfiles(importProfilesList)
                if (importBatchesList.isNotEmpty()) dao.upsertImportBatches(importBatchesList)
            }
            prefs.restoreFromBackup(budget, cur, pal, themeMode, lastCat, lastPm)
        } else {
            mergeNewerBackupRecordsAtomic(
                cats = cats,
                accounts = accounts,
                items = items,
                loans = loans,
                rateChangesList = rateChangesList,
                cards = cards,
                transfers = transfers,
                ious = ious,
                goals = goals,
                recs = recs,
                rulesList = rulesList,
                insurancesList = insurancesList,
                reconciliationsList = reconciliationsList,
                nwList = nwList,
                assetsList = assetsList,
                splitGroupsList = splitGroupsList,
                splitExpList = splitExpList,
                splitShareList = splitShareList,
                importProfilesList = importProfilesList,
                importBatchesList = importBatchesList
            )
        }
    }

    private suspend fun mergeNewerBackupRecordsAtomic(
        cats: List<CategoryEntity>,
        accounts: List<AccountEntity>,
        items: List<TransactionEntity>,
        loans: List<LoanEntity>,
        rateChangesList: List<LoanRateChangeEntity>,
        cards: List<CreditCardEntity>,
        transfers: List<TransferEntity>,
        ious: List<IouEntity>,
        goals: List<SavingsGoalEntity>,
        recs: List<RecurringEntity>,
        rulesList: List<CategoryRuleEntity>,
        insurancesList: List<InsuranceEntity>,
        reconciliationsList: List<AccountReconciliationEntity>,
        nwList: List<NetWorthSnapshotEntity>,
        assetsList: List<AssetEntity>,
        splitGroupsList: List<SplitGroupEntity>,
        splitExpList: List<SplitExpenseEntity>,
        splitShareList: List<SplitShareEntity>,
        importProfilesList: List<ImportProfileEntity>,
        importBatchesList: List<ImportBatchEntity>
    ) {
        runAtomic {
            val existingCategories = dao.getAllCategories().associateBy { it.name.lowercase() }
            val newCategories = cats.filter { it.name.lowercase() !in existingCategories }
            if (newCategories.isNotEmpty()) dao.upsertCategories(newCategories)

            val existingAccounts = dao.getAllAccounts().associateBy { it.id }
            val preExistingAccountIds = existingAccounts.keys
            val accountsToUpsert = accounts.mapNotNull { inc ->
                val curAcc = existingAccounts[inc.id]
                when {
                    curAcc == null -> inc
                    inc.lastReconciledAt > curAcc.lastReconciledAt -> curAcc.copy(
                        name = inc.name,
                        accountType = inc.accountType,
                        institutionName = inc.institutionName,
                        accountLast4 = inc.accountLast4
                    )
                    else -> null
                }
            }
            if (accountsToUpsert.isNotEmpty()) dao.upsertAccounts(accountsToUpsert)

            val existingLoans = dao.getAllLoans().associateBy { it.id }
            val preExistingLoanIds = existingLoans.keys
            val missingLoans = loans.filter { it.id !in existingLoans }
            if (missingLoans.isNotEmpty()) dao.upsertLoans(missingLoans)

            val existingCards = dao.getAllCards().associateBy { it.id }
            val preExistingCardIds = existingCards.keys
            val missingCards = cards.filter { it.id !in existingCards }
            if (missingCards.isNotEmpty()) dao.upsertCards(missingCards)

            val existingTxs = dao.getAllTransactions().associateBy { it.id }
            items.forEach { inc ->
                val curTx = existingTxs[inc.id]
                if (curTx == null) {
                    dao.upsertTransaction(inc)
                    applyMergedTxEffectIfPreExistingTarget(inc, preExistingAccountIds, preExistingCardIds, preExistingLoanIds, +1)
                } else if (inc.updatedAt > curTx.updatedAt) {
                    applyTxBalanceEffect(curTx, -1)
                    dao.upsertTransaction(inc)
                    applyTxBalanceEffect(inc, 1)
                }
            }

            val existingTransfers = dao.getAllTransfers().associateBy { it.id }
            transfers.filter { it.id !in existingTransfers }.forEach { tr ->
                dao.upsertTransfer(tr)
                val fromAccId = tr.fromAccount.takeIf { it.startsWith("a:") }?.removePrefix("a:")?.toLongOrNull()
                if (fromAccId != null && fromAccId in preExistingAccountIds) {
                    adjustAccountOrCard(tr.fromAccount, -tr.amount)
                } else if (tr.fromAccount.startsWith("c:")) {
                    val cId = tr.fromAccount.removePrefix("c:").toLongOrNull()
                    if (cId != null && cId in preExistingCardIds) adjustAccountOrCard(tr.fromAccount, -tr.amount)
                }
                val toAccId = tr.toAccount.takeIf { it.startsWith("a:") }?.removePrefix("a:")?.toLongOrNull()
                if (toAccId != null && toAccId in preExistingAccountIds) {
                    adjustAccountOrCard(tr.toAccount, tr.amount)
                } else if (tr.toAccount.startsWith("c:")) {
                    val cId = tr.toAccount.removePrefix("c:").toLongOrNull()
                    if (cId != null && cId in preExistingCardIds) adjustAccountOrCard(tr.toAccount, tr.amount)
                }
            }

            val existingIous = dao.getAllIous().associateBy { it.id }
            val missingIous = ious.filter { it.id !in existingIous }
            if (missingIous.isNotEmpty()) dao.upsertIous(missingIous)

            val existingGoals = dao.getAllGoals().associateBy { it.id }
            val missingGoals = goals.filter { it.id !in existingGoals }
            if (missingGoals.isNotEmpty()) dao.upsertGoals(missingGoals)

            val existingRecs = dao.getAllRecurring().associateBy { it.id }
            val missingRecs = recs.filter { it.id !in existingRecs }
            if (missingRecs.isNotEmpty()) dao.upsertRecurrings(missingRecs)

            val existingRules = dao.getAllRules().associateBy { it.keyword.lowercase() }
            val missingRules = rulesList.filter { it.keyword.lowercase() !in existingRules }
            if (missingRules.isNotEmpty()) dao.upsertRules(missingRules)

            val existingIns = dao.getAllInsurances().associateBy { it.id }
            val missingIns = insurancesList.filter { it.id !in existingIns }
            if (missingIns.isNotEmpty()) dao.upsertInsurances(missingIns)

            val existingRecon = dao.getAllReconciliations().associateBy { it.id }
            val missingRecon = reconciliationsList.filter { it.id !in existingRecon }
            if (missingRecon.isNotEmpty()) dao.upsertReconciliations(missingRecon)

            val existingNw = dao.getAllNetWorthSnapshots().associateBy { it.id }
            val missingNw = nwList.filter { it.id !in existingNw }
            if (missingNw.isNotEmpty()) dao.upsertNetWorthSnapshots(missingNw)

            val existingAssets = dao.getAllAssets().associateBy { it.id }
            val mergeAssets = assetsList.filter { inc ->
                val cur = existingAssets[inc.id]
                cur == null || inc.updatedAt > cur.updatedAt
            }
            if (mergeAssets.isNotEmpty()) dao.upsertAssets(mergeAssets)

            val existingRc = dao.getAllLoanRateChanges().associateBy { it.id }
            val missingRc = rateChangesList.filter { it.id !in existingRc }
            if (missingRc.isNotEmpty()) dao.upsertLoanRateChanges(missingRc)

            val existingSg = dao.getAllSplitGroups().associateBy { it.id }
            val missingSg = splitGroupsList.filter { it.id !in existingSg }
            if (missingSg.isNotEmpty()) dao.upsertSplitGroups(missingSg)

            val existingSe = dao.getAllSplitExpenses().associateBy { it.id }
            val missingSe = splitExpList.filter { it.id !in existingSe }
            if (missingSe.isNotEmpty()) dao.upsertSplitExpenses(missingSe)

            val existingSs = dao.getAllSplitShares().associateBy { it.id }
            val missingSs = splitShareList.filter { it.id !in existingSs }
            if (missingSs.isNotEmpty()) dao.upsertSplitShares(missingSs)

            val existingIp = dao.getAllImportProfiles().associateBy { it.id }
            val mergeIp = importProfilesList.filter { inc ->
                val cur = existingIp[inc.id]
                cur == null || inc.updatedAt > cur.updatedAt
            }
            if (mergeIp.isNotEmpty()) dao.upsertImportProfiles(mergeIp)

            val existingIb = dao.getAllImportBatches().associateBy { it.id }
            val missingIb = importBatchesList.filter { it.id !in existingIb }
            if (missingIb.isNotEmpty()) dao.upsertImportBatches(missingIb)
        }
    }

    private suspend fun applyMergedTxEffectIfPreExistingTarget(
        tx: TransactionEntity,
        preExistingAccountIds: Set<Long>,
        preExistingCardIds: Set<Long>,
        preExistingLoanIds: Set<Long>,
        sign: Int
    ) {
        if (hasNoBalanceTag(tx.tags)) return
        if (tx.paymentMode.isNotBlank()) {
            val delta = sign * (if (tx.isIncome) tx.amount else -tx.amount)
            val accId = tx.paymentMode.takeIf { it.startsWith("a:") }?.removePrefix("a:")?.toLongOrNull()
            val pmCardId = tx.paymentMode.takeIf { it.startsWith("c:") }?.removePrefix("c:")?.toLongOrNull()
            if ((accId != null && accId in preExistingAccountIds) || (pmCardId != null && pmCardId in preExistingCardIds)) {
                adjustAccountOrCard(tx.paymentMode, delta)
            }
        }
        if (MoneyUtils.isCardBillPayment(tx) && !BalanceLedgerCalculator.hasCardNoBalanceTag(tx.tags)) {
            val cardId = MoneyUtils.extractCardIdFromTags(tx.tags)
            if (cardId != null && cardId in preExistingCardIds) {
                dao.getCardById(cardId)?.let { card ->
                    val newOut = BalanceLedgerCalculator.applyCardBillPayment(card.outstanding, tx.amount, sign)
                    dao.upsertCard(card.copy(outstanding = newOut))
                }
            }
        }
        if (!BalanceLedgerCalculator.hasLoanNoBalanceTag(tx.tags)) {
            val loanId = Regex("""loan:(\d+)""").find(tx.tags.lowercase())?.groupValues?.get(1)?.toLongOrNull()
            if (loanId != null && loanId in preExistingLoanIds) {
                dao.getLoanById(loanId)?.let { loan ->
                    val principalEffect = BalanceLedgerCalculator.resolveLoanPrincipalEffect(tx)
                    val newOut = BalanceLedgerCalculator.applyLoanPrincipalEffect(loan.outstanding, principalEffect, sign)
                    dao.upsertLoan(loan.copy(outstanding = newOut))
                }
            }
        }
    }

    /**
     * Toggles Keystore AES-256-GCM encrypted at-rest ledger sealing with rollback safety:
     * creates a verified backup/verification before updating preference state so failures never leave partial state.
     */
    suspend fun setDbEncryptionEnabledWithRollback(
        context: android.content.Context,
        enabled: Boolean
    ): com.example.domain.SealedDatabaseStatus = withContext(Dispatchers.IO) {
        ExpenseDatabase.createPreUpgradeBackupIfNeeded(context)
        if (enabled) {
            val json = exportBackupJson()
            val status = com.example.domain.DatabaseEncryptionManager.sealLedgerSnapshot(context, json)
            prefs.setDbEncryptionState(true, status.lastSealedAtMs)
            status
        } else {
            val json = exportBackupJson()
            // Confirm current DB is readable before unsealing
            require(json.isNotBlank()) { "Ledger readability check failed." }
            com.example.domain.DatabaseEncryptionManager.removeSealedLedger(context)
            prefs.setDbEncryptionState(false, 0L)
            com.example.domain.SealedDatabaseStatus(
                enabled = false,
                sealedFileExists = false,
                lastSealedAtMs = 0L,
                byteSize = 0L,
                sha256Hex = ""
            )
        }
    }

    suspend fun runDataHealthAudit(triggerReason: String): DataHealthAuditReport = withContext(Dispatchers.IO) {
        val snap = prefs.getSnapshot()
        val now = System.currentTimeMillis()
        val report = DataHealthEngine.auditLedgerHealth(
            transactions = dao.getAllTransactions(),
            accounts = dao.getAllAccounts(),
            loans = dao.getAllLoans(),
            cards = dao.getAllCards(),
            dismissedKeys = snap.dismissedHealthKeys,
            triggerReason = triggerReason,
            nowMs = now,
            currency = snap.currency
        )
        prefs.recordDataHealthCheck(now, ExpenseDatabase.SCHEMA_VERSION, triggerReason)
        report
    }

    suspend fun applyDataHealthFix(finding: DataHealthFinding): DataHealthUndoRecord? = withContext(Dispatchers.IO) {
        if (!finding.canApplyDirectFix) return@withContext null
        val txId = finding.primaryTxId ?: return@withContext null
        val now = System.currentTimeMillis()
        var undoRecord: DataHealthUndoRecord? = null

        runAtomic {
            val allTxs = dao.getAllTransactions()
            val targetTx = allTxs.firstOrNull { it.id == txId } ?: return@runAtomic
            val loans = dao.getAllLoans()
            val cards = dao.getAllCards()

            when (finding.kind) {
                DataHealthFindingKind.INVALID_RECORD -> {
                    val cleanDate = finding.suggestedDateYmd?.take(10) ?: return@runAtomic
                    if (!MoneyUtils.isValidYmd(cleanDate)) return@runAtomic
                    val fixed = targetTx.copy(date = cleanDate, updatedAt = now)
                    dao.upsertTransaction(fixed)
                    undoRecord = DataHealthUndoRecord(
                        id = IdGenerator.nextId(),
                        findingId = finding.id,
                        description = "Fix date on '${targetTx.note.ifBlank { targetTx.category }}'",
                        appliedAtMs = now,
                        beforeTransaction = targetTx,
                        deletedTransaction = null
                    )
                }
                DataHealthFindingKind.DUPLICATE_ENTRY -> {
                    applyTxBalanceEffect(targetTx, -1)
                    dao.deleteTransaction(targetTx.id)
                    undoRecord = DataHealthUndoRecord(
                        id = IdGenerator.nextId(),
                        findingId = finding.id,
                        description = "Remove duplicate '${targetTx.note.ifBlank { targetTx.category }}'",
                        appliedAtMs = now,
                        beforeTransaction = null,
                        deletedTransaction = targetTx
                    )
                }
                DataHealthFindingKind.MISCLASSIFIED_INVESTMENT -> {
                    val fixed = targetTx.copy(
                        txKind = TransactionKind.INVESTMENT_CONTRIBUTION.name,
                        category = MoneyUtils.CATEGORY_SAVINGS_INVESTMENTS,
                        updatedAt = now
                    )
                    dao.upsertTransaction(fixed)
                    undoRecord = DataHealthUndoRecord(
                        id = IdGenerator.nextId(),
                        findingId = finding.id,
                        description = "Reclassify '${targetTx.note.ifBlank { targetTx.category }}' as investment",
                        appliedAtMs = now,
                        beforeTransaction = targetTx,
                        deletedTransaction = null
                    )
                }
                DataHealthFindingKind.ORPHANED_TAG -> {
                    val cleanedTags = DataHealthEngine.stripOrphanedLinkTags(
                        rawTags = targetTx.tags,
                        validLoanIds = loans.map { it.id }.toSet(),
                        validCardIds = cards.map { it.id }.toSet()
                    )
                    val fixed = targetTx.copy(tags = cleanedTags, updatedAt = now)
                    dao.upsertTransaction(fixed)
                    undoRecord = DataHealthUndoRecord(
                        id = IdGenerator.nextId(),
                        findingId = finding.id,
                        description = "Clean broken link on '${targetTx.note.ifBlank { targetTx.category }}'",
                        appliedAtMs = now,
                        beforeTransaction = targetTx,
                        deletedTransaction = null
                    )
                }
                DataHealthFindingKind.UNSPLIT_EMI -> {
                    val matchedLoan = loans.firstOrNull {
                        FinancialAnalyticsEngine.extractLoanIdFromTags(targetTx.tags) == it.id
                    } ?: FinancialAnalyticsEngine.findBestMatchingLoan(targetTx, loans)
                        ?: if (loans.size == 1) loans.first() else null
                        ?: return@runAtomic
                    val est = FinancialAnalyticsEngine.estimateLoanEmiSplitAtDate(targetTx, matchedLoan, allTxs)
                    applyTxBalanceEffect(targetTx, -1)
                    val hadExistingLoanLink = FinancialAnalyticsEngine.extractLoanIdFromTags(targetTx.tags) != null
                    val strippedTags = targetTx.tags.split(",")
                        .map { it.trim() }
                        .filter { tok ->
                            tok.isNotEmpty() &&
                                !tok.startsWith("interest_src:", ignoreCase = true) &&
                                !tok.startsWith("bal_before:", ignoreCase = true) &&
                                !tok.startsWith("bal_after:", ignoreCase = true) &&
                                !tok.startsWith("rate:", ignoreCase = true)
                        }
                        .toMutableList()
                    if (strippedTags.none { it.equals("emi", ignoreCase = true) }) strippedTags.add("emi")
                    if (!hadExistingLoanLink) {
                        strippedTags.add("loan:${matchedLoan.id}")
                        if (strippedTags.none { it.equals("loan_no_bal", ignoreCase = true) }) {
                            strippedTags.add("loan_no_bal")
                        }
                    }
                    est.outstandingBefore?.takeIf { it > 0.0 }?.let { strippedTags.add("bal_before:${MoneyUtils.round2(it)}") }
                    est.outstandingAfter?.let { strippedTags.add("bal_after:${MoneyUtils.round2(it)}") }
                    strippedTags.add("rate:${matchedLoan.interestRate}")
                    strippedTags.add("interest_src:estimated")
                    val fixed = targetTx.copy(
                        txKind = TransactionKind.LOAN_EMI_REPAYMENT.name,
                        tags = strippedTags.distinct().joinToString(","),
                        principalPart = est.principal,
                        interestPart = est.interest,
                        updatedAt = now
                    )
                    dao.upsertTransaction(fixed)
                    applyTxBalanceEffect(fixed, 1)
                    undoRecord = DataHealthUndoRecord(
                        id = IdGenerator.nextId(),
                        findingId = finding.id,
                        description = "Estimate EMI split on '${targetTx.note.ifBlank { matchedLoan.name }}'",
                        appliedAtMs = now,
                        beforeTransaction = targetTx,
                        deletedTransaction = null
                    )
                }
                DataHealthFindingKind.UNRECONCILED_ACCOUNT -> Unit
            }
        }
        undoRecord
    }

    suspend fun undoDataHealthFix(record: DataHealthUndoRecord): Boolean = withContext(Dispatchers.IO) {
        var undone = false
        runAtomic {
            val prev = record.beforeTransaction
            val deleted = record.deletedTransaction
            when {
                deleted != null -> {
                    dao.upsertTransaction(deleted)
                    applyTxBalanceEffect(deleted, 1)
                    undone = true
                }
                prev != null -> {
                    val current = dao.getAllTransactions().firstOrNull { it.id == prev.id }
                    if (current != null) {
                        applyTxBalanceEffect(current, -1)
                    }
                    dao.upsertTransaction(prev)
                    applyTxBalanceEffect(prev, 1)
                    undone = true
                }
            }
        }
        undone
    }
}
