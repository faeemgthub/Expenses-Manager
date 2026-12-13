package com.example.data

import com.example.domain.MoneyUtils
import com.example.domain.SecurityUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.max

class ExpenseRepository(
    private val dao: ExpenseDao,
    private val prefs: PreferencesRepository
) {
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
    val preferences: Flow<AppPreferences> = prefs.preferencesFlow

    suspend fun initializeAndRunRecurring() = withContext(Dispatchers.IO) {
        if (dao.getAllCategories().isEmpty()) {
            dao.upsertCategories(MoneyUtils.DEFAULT_CATEGORIES)
        }
        if (dao.getAllAccounts().isEmpty()) {
            dao.upsertAccounts(
                listOf(
                    AccountEntity(1L, "UPI / Bank", 0.0),
                    AccountEntity(2L, "Cash", 0.0)
                )
            )
        }
    }

    suspend fun adjustAccountOrCard(paymentKey: String, delta: Double) {
        if (paymentKey.startsWith("a:")) {
            val id = paymentKey.removePrefix("a:").toLongOrNull() ?: return
            val acc = dao.getAccountById(id) ?: return
            dao.upsertAccount(acc.copy(balance = MoneyUtils.addMoney(acc.balance, delta)))
        } else if (paymentKey.startsWith("c:")) {
            val id = paymentKey.removePrefix("c:").toLongOrNull() ?: return
            val card = dao.getCardById(id) ?: return
            dao.upsertCard(card.copy(outstanding = max(0.0, MoneyUtils.subMoney(card.outstanding, delta))))
        }
    }

    private fun hasNoBalanceTag(tags: String): Boolean =
        tags.split(Regex("""\s*,\s*""")).any { it.trim().equals("no-bal", ignoreCase = true) }

    private fun withNoBalanceTag(tags: String): String {
        if (hasNoBalanceTag(tags)) return tags
        val trimmed = tags.trim().trimEnd(',')
        return if (trimmed.isEmpty()) "no-bal" else "$trimmed,no-bal"
    }

    private suspend fun applyTxBalanceEffect(tx: TransactionEntity, sign: Int) {
        if (tx.paymentMode.isNotBlank() && !hasNoBalanceTag(tx.tags)) {
            val delta = sign * (if (tx.isIncome) tx.amount else -tx.amount)
            adjustAccountOrCard(tx.paymentMode, delta)
        }
    }

    suspend fun saveTransaction(
        tx: TransactionEntity,
        existing: TransactionEntity?,
        adjustBalance: Boolean = true
    ) = withContext(Dispatchers.IO) {
        val finalTx = if (adjustBalance) tx else tx.copy(tags = withNoBalanceTag(tx.tags))
        if (existing != null) {
            applyTxBalanceEffect(existing, -1)
        }
        dao.upsertTransaction(finalTx)
        applyTxBalanceEffect(finalTx, 1)
        if (!finalTx.isIncome) {
            prefs.setLastSelection(finalTx.category, finalTx.paymentMode)
            if (finalTx.note.length in 3..30) {
                dao.upsertRule(CategoryRuleEntity(finalTx.note.lowercase(), finalTx.category))
            }
        }
    }

    suspend fun deleteTransaction(tx: TransactionEntity) = withContext(Dispatchers.IO) {
        applyTxBalanceEffect(tx, -1)
        dao.deleteTransaction(tx.id)
    }

    suspend fun deleteTransactionsBatch(txs: List<TransactionEntity>) = withContext(Dispatchers.IO) {
        txs.forEach { tx ->
            applyTxBalanceEffect(tx, -1)
            dao.deleteTransaction(tx.id)
        }
    }

    suspend fun restoreTransactionsBatch(txs: List<TransactionEntity>) = withContext(Dispatchers.IO) {
        txs.forEach { tx ->
            dao.upsertTransaction(tx)
            applyTxBalanceEffect(tx, 1)
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        prefs.setBiometricEnabled(enabled)
    }

    suspend fun addImportedTransactions(list: List<TransactionEntity>): Int = withContext(Dispatchers.IO) {
        val existing = dao.getAllTransactions()
        val cats = dao.getAllCategories().map { it.name }.toSet()
        var added = 0
        var seq = 0L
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
                toInsert.add(raw.copy(id = System.currentTimeMillis() + (seq++), category = validCat))
                added++
            }
        }
        if (toInsert.isNotEmpty()) {
            dao.upsertTransactions(toInsert)
        }
        added
    }

    suspend fun recordSplit(
        note: String,
        date: String,
        paymentMode: String,
        parts: List<Pair<String, Double>>
    ) = withContext(Dispatchers.IO) {
        val baseId = System.currentTimeMillis()
        parts.forEachIndexed { idx, (cat, amt) ->
            val tx = TransactionEntity(
                id = baseId + idx,
                amount = amt,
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
        parts.firstOrNull()?.let { prefs.setLastCategory(it.first) }
    }

    suspend fun recordTransfer(fromKey: String, toKey: String, amount: Double, date: String) = withContext(Dispatchers.IO) {
        dao.upsertTransfer(
            TransferEntity(
                id = System.currentTimeMillis(),
                amount = amount,
                fromAccount = fromKey,
                toAccount = toKey,
                date = date
            )
        )
        adjustAccountOrCard(fromKey, -amount)
        adjustAccountOrCard(toKey, amount)
    }

    suspend fun deleteTransfer(tr: TransferEntity) = withContext(Dispatchers.IO) {
        adjustAccountOrCard(tr.fromAccount, tr.amount)
        adjustAccountOrCard(tr.toAccount, -tr.amount)
        dao.deleteTransfer(tr.id)
    }

    suspend fun saveAccount(account: AccountEntity) = withContext(Dispatchers.IO) {
        dao.upsertAccount(account)
    }

    suspend fun saveAccounts(accounts: List<AccountEntity>) = withContext(Dispatchers.IO) {
        if (accounts.isNotEmpty()) {
            dao.upsertAccounts(accounts)
        }
    }

    suspend fun saveLoan(loan: LoanEntity) = withContext(Dispatchers.IO) {
        dao.upsertLoan(loan)
    }

    suspend fun deleteLoan(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteLoan(id)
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
        val nextDue = com.example.domain.InsuranceUtils.advanceDueDate(
            currentYmd = insurance.nextDueDate,
            frequency = insurance.frequency,
            fallbackTodayYmd = dateYmd
        )
        val updated = insurance.copy(
            totalPaid = MoneyUtils.addMoney(insurance.totalPaid, amount),
            nextDueDate = nextDue
        )
        dao.upsertInsurance(updated)
        val typeTag = insurance.type.lowercase(java.util.Locale.US).replace(" ", "-")
        val tx = TransactionEntity(
            id = System.currentTimeMillis(),
            amount = amount,
            category = "Bills",
            isIncome = false,
            note = "Insurance – ${insurance.name}",
            tags = "insurance,$typeTag,ins:${insurance.id}",
            date = dateYmd,
            paymentMode = paymentMode
        )
        dao.upsertTransaction(tx)
        applyTxBalanceEffect(tx, 1)
    }

    suspend fun payLoanEmi(loan: LoanEntity, emiAmount: Double, extraPrepayment: Double, date: String) = withContext(Dispatchers.IO) {
        val monthlyInterest = MoneyUtils.round2(loan.outstanding * loan.interestRate / 1200.0)
        val principalPaid = MoneyUtils.addMoney(max(0.0, MoneyUtils.subMoney(emiAmount, monthlyInterest)), extraPrepayment)
        val newOut = max(0.0, MoneyUtils.subMoney(loan.outstanding, principalPaid))
        dao.upsertLoan(loan.copy(outstanding = newOut))
        val nowId = System.currentTimeMillis()
        dao.upsertTransaction(
            TransactionEntity(
                id = nowId,
                amount = emiAmount,
                category = "Bills",
                isIncome = false,
                note = "EMI – ${loan.name}",
                tags = "emi",
                date = date,
                paymentMode = "Bank"
            )
        )
        if (extraPrepayment > 0) {
            dao.upsertTransaction(
                TransactionEntity(
                    id = nowId + 1,
                    amount = extraPrepayment,
                    category = "Bills",
                    isIncome = false,
                    note = "Prepayment – ${loan.name}",
                    tags = "emi",
                    date = date,
                    paymentMode = "Bank"
                )
            )
        }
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
        paidFromAccountKey: String = ""
    ) = withContext(Dispatchers.IO) {
        val newOut = max(0.0, MoneyUtils.subMoney(card.outstanding, amount))
        dao.upsertCard(card.copy(outstanding = newOut))
        if (paidFromAccountKey.isNotBlank() && paidFromAccountKey.startsWith("a:")) {
            adjustAccountOrCard(paidFromAccountKey, -amount)
        }
        if (logInLedger) {
            dao.upsertTransaction(
                TransactionEntity(
                    id = System.currentTimeMillis(),
                    amount = amount,
                    category = "Bills",
                    isIncome = false,
                    note = "Card bill – ${card.name}",
                    tags = "card-payment,card:${card.id}",
                    date = MoneyUtils.todayYmd(),
                    paymentMode = paidFromAccountKey.ifBlank { "Bank" }
                )
            )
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
        if (recordAsTransaction) {
            val tx = TransactionEntity(
                id = System.currentTimeMillis(),
                amount = amount,
                category = category.ifBlank { "Other" },
                isIncome = false,
                note = note.ifBlank { "${card.name} charge" },
                tags = "credit-card",
                date = date.ifBlank { MoneyUtils.todayYmd() },
                paymentMode = "c:${card.id}"
            )
            dao.upsertTransaction(tx)
            applyTxBalanceEffect(tx, 1)
        } else {
            val newOut = max(0.0, MoneyUtils.addMoney(card.outstanding, amount))
            dao.upsertCard(card.copy(outstanding = newOut))
        }
    }

    suspend fun restoreTransaction(tx: TransactionEntity) = withContext(Dispatchers.IO) {
        dao.upsertTransaction(tx)
        applyTxBalanceEffect(tx, 1)
    }

    suspend fun addIou(iou: IouEntity) = withContext(Dispatchers.IO) {
        dao.upsertIou(iou)
        adjustAccountOrCard(iou.accountKey, if (iou.isLent) -iou.amount else iou.amount)
    }

    suspend fun settleIou(iou: IouEntity, settleAccountKey: String) = withContext(Dispatchers.IO) {
        adjustAccountOrCard(settleAccountKey, if (iou.isLent) iou.amount else -iou.amount)
        dao.upsertIou(iou.copy(isSettled = true))
    }

    suspend fun deleteIou(iou: IouEntity) = withContext(Dispatchers.IO) {
        if (!iou.isSettled) {
            adjustAccountOrCard(iou.accountKey, if (iou.isLent) iou.amount else -iou.amount)
        }
        dao.deleteIou(iou.id)
    }

    suspend fun createGoal(name: String, target: Double, targetDate: String) = withContext(Dispatchers.IO) {
        dao.upsertGoal(
            SavingsGoalEntity(
                id = System.currentTimeMillis(),
                name = name,
                targetAmount = target,
                savedAmount = 0.0,
                targetDate = targetDate
            )
        )
    }

    suspend fun addFundsToGoal(goal: SavingsGoalEntity, amount: Double, fromAccountKey: String) = withContext(Dispatchers.IO) {
        adjustAccountOrCard(fromAccountKey, -amount)
        dao.upsertGoal(goal.copy(savedAmount = MoneyUtils.round2(goal.savedAmount + amount)))
    }

    suspend fun deleteGoal(goal: SavingsGoalEntity, returnAccountKey: String) = withContext(Dispatchers.IO) {
        if (goal.savedAmount > 0) {
            adjustAccountOrCard(returnAccountKey, goal.savedAmount)
        }
        dao.deleteGoal(goal.id)
    }

    suspend fun saveCategory(oldName: String?, newCat: CategoryEntity) = withContext(Dispatchers.IO) {
        if (oldName != null && oldName != newCat.name) {
            val oldEntity = dao.getAllCategories().firstOrNull { it.name == oldName }
            dao.deleteCategory(oldName)
            dao.upsertCategory(newCat.copy(budgetLimit = oldEntity?.budgetLimit ?: newCat.budgetLimit))
            dao.renameTransactionCategory(oldName, newCat.name)
            dao.renameRecurringCategory(oldName, newCat.name)
            dao.renameRuleCategory(oldName, newCat.name)
        } else {
            dao.upsertCategory(newCat)
        }
    }

    suspend fun setCategoryBudget(name: String, limit: Double) = withContext(Dispatchers.IO) {
        val cat = dao.getAllCategories().firstOrNull { it.name == name } ?: return@withContext
        dao.upsertCategory(cat.copy(budgetLimit = limit.coerceAtLeast(0.0)))
    }

    suspend fun deleteCategory(name: String) = withContext(Dispatchers.IO) {
        if (name == "Other") return@withContext
        dao.renameTransactionCategory(name, "Other")
        dao.renameRecurringCategory(name, "Other")
        dao.renameRuleCategory(name, "Other")
        dao.deleteCategory(name)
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
        val recId = existing?.id ?: System.currentTimeMillis()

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

        if (alreadyPaidThisMonth == true) {
            prefs.clearRecurringSkipped(recId, curYm)
            if (logHistoryWithoutBalanceChange) {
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
                            id = System.currentTimeMillis() + 1L,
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
        val tx = TransactionEntity(
            id = System.currentTimeMillis(),
            amount = MoneyUtils.round2(actualAmount.coerceAtLeast(0.01)),
            category = rec.category,
            isIncome = false,
            note = rec.name,
            tags = if (adjustBalance) "recurring" else "recurring,no-bal",
            date = dateYmd,
            paymentMode = paymentMode
        )
        dao.upsertTransaction(tx)
        applyTxBalanceEffect(tx, 1)
        val updatedLastYm = max(rec.lastPostedYearMonth ?: -1, ym)
        dao.upsertRecurring(rec.copy(lastPostedYearMonth = updatedLastYm))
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
    suspend fun markBackupNow() = prefs.markBackupNow()

    /** Exports complete app data as a JSON snapshot (used by Google Drive sync & encrypted backups). */
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val p = prefs.getSnapshot()
        val root = JSONObject()
        root.put("schema", "XPM_DRIVE_V1")
        root.put("exportedAt", System.currentTimeMillis())
        root.put("budget", p.monthlyBudget)
        root.put("cur", p.currency)
        root.put("last", p.lastCategory)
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
            })
        }
        root.put("items", itemsArr)

        val clArr = JSONArray()
        val budObj = JSONObject()
        dao.getAllCategories().forEach { c ->
            clArr.put(JSONArray().apply { put(c.name); put(c.emoji); put(c.colorHex) })
            if (c.budgetLimit > 0) budObj.put(c.name, c.budgetLimit)
        }
        root.put("cl", clArr)
        root.put("bud", budObj)

        val accArr = JSONArray()
        dao.getAllAccounts().forEach { a ->
            accArr.put(JSONObject().apply { put("id", a.id); put("name", a.name); put("bal", a.balance) })
        }
        root.put("acc", accArr)

        val loansArr = JSONArray()
        dao.getAllLoans().forEach { l ->
            loansArr.put(JSONObject().apply {
                put("id", l.id); put("name", l.name); put("orig", l.originalAmount)
                put("out", l.outstanding); put("emi", l.emi); put("rate", l.interestRate); put("day", l.dueDay)
            })
        }
        root.put("loans", loansArr)

        val cardsArr = JSONArray()
        dao.getAllCards().forEach { c ->
            cardsArr.put(JSONObject().apply {
                put("id", c.id); put("name", c.name); put("last4", c.last4)
                put("limit", c.creditLimit); put("out", c.outstanding); put("day", c.dueDay)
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

        root.toString()
    }

    /** Exports complete state as encrypted XPM1 backup string interoperable with the web Expense Manager. */
    suspend fun createEncryptedBackup(passphrase: String): String = withContext(Dispatchers.IO) {
        val json = exportBackupJson()
        prefs.markBackupNow()
        SecurityUtils.encryptBackup(json, passphrase)
    }

    suspend fun restoreEncryptedBackup(payload: String, passphrase: String) = withContext(Dispatchers.IO) {
        val plain = SecurityUtils.decryptBackup(payload, passphrase)
        restoreBackupJson(plain)
    }

    suspend fun restoreBackupJson(plainJson: String) = withContext(Dispatchers.IO) {
        val root = JSONObject(plainJson)

        val budget = root.optDouble("budget", 0.0)
        val cur = root.optString("cur", "₹").ifBlank { "₹" }
        val lastCat = root.optString("last", "Food").ifBlank { "Food" }
        val lastPm = root.optString("lpm", "a:1").ifBlank { "a:1" }
        val ui = root.optJSONObject("ui")
        val pal = ui?.optString("pal", "espresso")?.ifBlank { "espresso" } ?: "espresso"
        val mode = ui?.optString("mode", "dark")?.ifBlank { "dark" } ?: "dark"

        val budObj = root.optJSONObject("bud") ?: JSONObject()
        val clArr = root.optJSONArray("cl")
        val cats = mutableListOf<CategoryEntity>()
        if (clArr != null && clArr.length() > 0) {
            for (i in 0 until clArr.length()) {
                val arr = clArr.optJSONArray(i) ?: continue
                val name = arr.optString(0)
                if (name.isBlank()) continue
                cats.add(
                    CategoryEntity(
                        name = name,
                        emoji = arr.optString(1, "🏷️"),
                        colorHex = arr.optString(2, "#64748B"),
                        budgetLimit = budObj.optDouble(name, 0.0),
                        sortOrder = i
                    )
                )
            }
        } else {
            MoneyUtils.DEFAULT_CATEGORIES.forEach {
                cats.add(it.copy(budgetLimit = budObj.optDouble(it.name, 0.0)))
            }
        }

        val items = mutableListOf<TransactionEntity>()
        val itemsArr = root.optJSONArray("items") ?: JSONArray()
        for (i in 0 until itemsArr.length()) {
            val o = itemsArr.optJSONObject(i) ?: continue
            items.add(
                TransactionEntity(
                    id = o.optLong("id", System.currentTimeMillis() + i),
                    amount = o.optDouble("amt", 0.0),
                    category = o.optString("cat", "Other"),
                    isIncome = o.optString("t", "") == "i",
                    note = o.optString("note", ""),
                    tags = o.optString("tags", ""),
                    date = o.optString("date", MoneyUtils.todayYmd()),
                    paymentMode = o.optString("pm", ""),
                    ref = if (o.has("ref") && !o.isNull("ref")) o.optString("ref") else null
                )
            )
        }

        val accounts = mutableListOf<AccountEntity>()
        val accArr = root.optJSONArray("acc")
        if (accArr != null && accArr.length() > 0) {
            for (i in 0 until accArr.length()) {
                val o = accArr.optJSONObject(i) ?: continue
                accounts.add(AccountEntity(o.optLong("id", i + 1L), o.optString("name", "Account"), o.optDouble("bal", 0.0)))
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
                    id = o.optLong("id", System.currentTimeMillis() + i),
                    name = o.optString("name", "Loan"),
                    originalAmount = o.optDouble("orig", 0.0),
                    outstanding = o.optDouble("out", 0.0),
                    emi = o.optDouble("emi", 0.0),
                    interestRate = o.optDouble("rate", 0.0),
                    dueDay = o.optInt("day", 1)
                )
            )
        }

        val cards = mutableListOf<CreditCardEntity>()
        val cardsArr = root.optJSONArray("cards") ?: JSONArray()
        for (i in 0 until cardsArr.length()) {
            val o = cardsArr.optJSONObject(i) ?: continue
            cards.add(
                CreditCardEntity(
                    id = o.optLong("id", System.currentTimeMillis() + i),
                    name = o.optString("name", "Card"),
                    last4 = o.optString("last4", ""),
                    creditLimit = o.optDouble("limit", 0.0),
                    outstanding = o.optDouble("out", 0.0),
                    dueDay = o.optInt("day", 1)
                )
            )
        }

        val transfers = mutableListOf<TransferEntity>()
        val trArr = root.optJSONArray("tr") ?: JSONArray()
        for (i in 0 until trArr.length()) {
            val o = trArr.optJSONObject(i) ?: continue
            transfers.add(
                TransferEntity(
                    id = o.optLong("id", System.currentTimeMillis() + i),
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
                    id = o.optLong("id", System.currentTimeMillis() + i),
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
                    id = o.optLong("id", System.currentTimeMillis() + i),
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
                    id = o.optLong("id", System.currentTimeMillis() + i),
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
                    id = o.optLong("id", System.currentTimeMillis() + i),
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

        dao.clearTransactions()
        dao.clearCategories()
        dao.clearAccounts()
        dao.clearLoans()
        dao.clearCards()
        dao.clearTransfers()
        dao.clearIous()
        dao.clearGoals()
        dao.clearRecurring()
        dao.clearRules()
        dao.clearInsurances()

        dao.upsertCategories(cats)
        dao.upsertAccounts(accounts)
        dao.upsertTransactions(items)
        dao.upsertLoans(loans)
        dao.upsertCards(cards)
        dao.upsertTransfers(transfers)
        dao.upsertIous(ious)
        dao.upsertGoals(goals)
        dao.upsertRecurrings(recs)
        dao.upsertRules(rulesList)
        dao.upsertInsurances(insurancesList)

        prefs.restoreFromBackup(budget, cur, pal, mode, lastCat, lastPm)
    }
}
