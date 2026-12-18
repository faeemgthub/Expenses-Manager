package com.example.domain

import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class DataHealthSeverity(val label: String) {
    HIGH("High"),
    MEDIUM("Medium"),
    LOW("Low")
}

enum class DataHealthFindingKind {
    INVALID_RECORD,
    DUPLICATE_ENTRY,
    MISCLASSIFIED_INVESTMENT,
    UNSPLIT_EMI,
    ORPHANED_TAG,
    UNRECONCILED_ACCOUNT
}

data class DataHealthFinding(
    val id: String,
    val kind: DataHealthFindingKind,
    val severity: DataHealthSeverity,
    val title: String,
    val plainEnglishDetail: String,
    val fixPreview: String,
    val actionLabel: String,
    val canApplyDirectFix: Boolean,
    val primaryTxId: Long? = null,
    val duplicateKeepTxId: Long? = null,
    val duplicateGroupKey: String? = null,
    val accountId: Long? = null,
    val suggestedDateYmd: String? = null
)

data class DataHealthAuditReport(
    val checkedAtMs: Long,
    val triggerReason: String,
    val findings: List<DataHealthFinding>,
    val invariantsChecked: Int,
    val invariantsPassed: Int
) {
    val highCount: Int get() = findings.count { it.severity == DataHealthSeverity.HIGH }
    val issueCount: Int get() = findings.size
    val isHealthy: Boolean get() = findings.isEmpty()

    fun checkedAtDisplay(): String {
        if (checkedAtMs <= 0L) return "Not yet run"
        val fmt = SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.getDefault())
        return fmt.format(Date(checkedAtMs))
    }
}

data class DataHealthUndoRecord(
    val id: Long,
    val findingId: String,
    val description: String,
    val appliedAtMs: Long,
    val beforeTransaction: TransactionEntity?,
    val deletedTransaction: TransactionEntity?
)

object DataHealthEngine {
    const val WEEKLY_CHECK_INTERVAL_MS: Long = 7L * 86_400_000L

    fun shouldRunAutoHealthCheck(
        lastCheckedAtMs: Long,
        lastDbVersion: Int,
        currentDbVersion: Int,
        nowMs: Long = System.currentTimeMillis()
    ): String? {
        if (lastDbVersion in 1 until currentDbVersion) {
            return "Post-migration (v$lastDbVersion -> v$currentDbVersion)"
        }
        if (lastCheckedAtMs <= 0L) {
            return "Initial audit"
        }
        if (nowMs - lastCheckedAtMs >= WEEKLY_CHECK_INTERVAL_MS) {
            return "Weekly scheduled check"
        }
        return null
    }

    fun auditLedgerHealth(
        transactions: List<TransactionEntity>,
        accounts: List<AccountEntity>,
        loans: List<LoanEntity>,
        cards: List<CreditCardEntity>,
        dismissedKeys: Set<String> = emptySet(),
        triggerReason: String = "Manual check",
        nowMs: Long = System.currentTimeMillis(),
        currency: String = "₹"
    ): DataHealthAuditReport {
        val uniqueTxs = transactions.distinctBy { it.id }
        val findings = mutableListOf<DataHealthFinding>()
        val loanIds = loans.map { it.id }.toSet()
        val cardIds = cards.map { it.id }.toSet()

        // 1. Invalid amounts or malformed YYYY-MM-DD dates
        var invalidPassed = true
        for (tx in uniqueTxs) {
            val cleanDate = tx.date.trim().take(10)
            val badAmt = tx.amount <= 0.0 || tx.amount.isNaN() || tx.amount.isInfinite()
            val badDate = !MoneyUtils.isValidYmd(cleanDate)
            if (badAmt || badDate) {
                invalidPassed = false
                val findingId = "invalid_${tx.id}"
                if (findingId in dismissedKeys) continue
                val fallbackDate = if (tx.createdAt > 0L) {
                    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(tx.createdAt))
                } else {
                    MoneyUtils.todayYmd()
                }
                val issueText = when {
                    badAmt && badDate -> "Amount (${tx.amount}) is non-positive and date ('${tx.date}') is invalid."
                    badAmt -> "Amount (${tx.amount}) must be greater than zero."
                    else -> "Date ('${tx.date}') is not a valid YYYY-MM-DD date."
                }
                val preview = when {
                    !badAmt && badDate -> "Will change date from '${tx.date}' to '$fallbackDate' without changing any balance."
                    else -> "Opens the entry editor so you can enter the exact amount and date."
                }
                findings.add(
                    DataHealthFinding(
                        id = findingId,
                        kind = DataHealthFindingKind.INVALID_RECORD,
                        severity = DataHealthSeverity.HIGH,
                        title = "Invalid entry: ${tx.note.ifBlank { tx.category }}",
                        plainEnglishDetail = issueText,
                        fixPreview = preview,
                        actionLabel = if (!badAmt && badDate) "Fix Date" else "Edit Entry",
                        canApplyDirectFix = !badAmt && badDate,
                        primaryTxId = tx.id,
                        suggestedDateYmd = if (!badAmt && badDate) fallbackDate else null
                    )
                )
            }
        }

        // 2. Duplicate entries (general + EMI duplicates)
        val duplicateGroups = FinancialAnalyticsEngine.findPotentialDuplicates(uniqueTxs, loans)
        val dupPassed = duplicateGroups.isEmpty()
        for (group in duplicateGroups) {
            val findingId = "dup_${group.key}"
            if (findingId in dismissedKeys || group.key in dismissedKeys) continue
            val removeCandidate = group.transactions.last()
            val keepCandidate = group.transactions.first()
            findings.add(
                DataHealthFinding(
                    id = findingId,
                    kind = DataHealthFindingKind.DUPLICATE_ENTRY,
                    severity = DataHealthSeverity.MEDIUM,
                    title = "${group.transactions.size}× possible duplicate (${MoneyUtils.formatMoney(group.amount, currency)})",
                    plainEnglishDetail = "Recorded ${group.transactions.size} times on ${MoneyUtils.formatDisplayDate(group.date)} with matching amount and category/loan.",
                    fixPreview = "Will remove copy #${group.transactions.size} ('${removeCandidate.note.ifBlank { removeCandidate.category }}') and reverse its balance impact, keeping #1 ('${keepCandidate.note.ifBlank { keepCandidate.category }}'). Reversible via Undo.",
                    actionLabel = "Remove Copy",
                    canApplyDirectFix = true,
                    primaryTxId = removeCandidate.id,
                    duplicateKeepTxId = keepCandidate.id,
                    duplicateGroupKey = group.key
                )
            )
        }

        // 3. Misclassified investments logged as regular spending
        val misclassified = uniqueTxs.filter { FinancialAnalyticsEngine.looksLikeMisclassifiedInvestment(it) }
        val invPassed = misclassified.isEmpty()
        for (tx in misclassified) {
            val findingId = "misinv_${tx.id}"
            if (findingId in dismissedKeys) continue
            findings.add(
                DataHealthFinding(
                    id = findingId,
                    kind = DataHealthFindingKind.MISCLASSIFIED_INVESTMENT,
                    severity = DataHealthSeverity.LOW,
                    title = "Looks like Savings & Investment: ${tx.note.ifBlank { tx.category }}",
                    plainEnglishDetail = "This ${MoneyUtils.formatMoney(tx.amount, currency)} entry on ${MoneyUtils.formatDisplayDate(tx.date)} looks like a SIP/FD/mutual fund investment currently counted in spending.",
                    fixPreview = "Will reclassify to '${TransactionKind.INVESTMENT_CONTRIBUTION.label}' & category '${MoneyUtils.CATEGORY_SAVINGS_INVESTMENTS}'. Account balances remain unchanged. Reversible via Undo.",
                    actionLabel = "Move to Investments",
                    canApplyDirectFix = true,
                    primaryTxId = tx.id
                )
            )
        }

        // 4. Orphaned loan:<id> or card:<id> tags pointing to deleted/missing loans or cards
        var orphanPassed = true
        for (tx in uniqueTxs) {
            val deadLoanId = FinancialAnalyticsEngine.extractLoanIdFromTags(tx.tags)?.takeIf { it !in loanIds }
            val deadCardId = MoneyUtils.extractCardIdFromTags(tx.tags)?.takeIf { it !in cardIds }
            if (deadLoanId != null || deadCardId != null) {
                orphanPassed = false
                val findingId = "orphan_${tx.id}"
                if (findingId in dismissedKeys) continue
                val targetDesc = listOfNotNull(
                    deadLoanId?.let { "loan #$it" },
                    deadCardId?.let { "card #$it" }
                ).joinToString(" & ")
                findings.add(
                    DataHealthFinding(
                        id = findingId,
                        kind = DataHealthFindingKind.ORPHANED_TAG,
                        severity = DataHealthSeverity.MEDIUM,
                        title = "Broken link on '${tx.note.ifBlank { tx.category }}'",
                        plainEnglishDetail = "References $targetDesc which no longer exists in your Accounts tab.",
                        fixPreview = "Will remove the stale $targetDesc link tag so balance edits never mismatch. Amount and history stay intact. Reversible via Undo.",
                        actionLabel = "Clean Link Tag",
                        canApplyDirectFix = true,
                        primaryTxId = tx.id
                    )
                )
            }
        }

        // 5. Unsplit EMIs missing interest breakdown
        val unsplitEmis = uniqueTxs.filter { tx ->
            !tx.isIncome &&
                FinancialAnalyticsEngine.inspectClassification(tx, loans, cards).kind == TransactionKind.LOAN_EMI_REPAYMENT &&
                !FinancialAnalyticsEngine.hasStoredEmiSplit(tx) &&
                !Regex("\\bprepayment\\b", RegexOption.IGNORE_CASE).containsMatchIn("${tx.note} ${tx.tags}")
        }
        val emiSplitPassed = unsplitEmis.isEmpty()
        for (tx in unsplitEmis) {
            val matchedLoan = loans.firstOrNull {
                FinancialAnalyticsEngine.extractLoanIdFromTags(tx.tags) == it.id
            } ?: FinancialAnalyticsEngine.findBestMatchingLoan(tx, loans)
                ?: if (loans.size == 1) loans.first() else null
            val findingId = "emisplit_${tx.id}"
            if (findingId in dismissedKeys) continue
            if (matchedLoan != null) {
                val est = FinancialAnalyticsEngine.estimateLoanEmiSplitAtDate(tx, matchedLoan, uniqueTxs)
                findings.add(
                    DataHealthFinding(
                        id = findingId,
                        kind = DataHealthFindingKind.UNSPLIT_EMI,
                        severity = DataHealthSeverity.LOW,
                        title = "EMI missing interest split: ${tx.note.ifBlank { matchedLoan.name }}",
                        plainEnglishDetail = "No interest split stored for ${MoneyUtils.formatMoney(tx.amount, currency)} on ${MoneyUtils.formatDisplayDate(tx.date)}. Reports currently show an amber 'up to' caution on savings rate.",
                        fixPreview = "Will estimate using ${matchedLoan.name} (${matchedLoan.interestRate}% p.a.): ${MoneyUtils.formatMoney(est.principal, currency)} principal + ${MoneyUtils.formatMoney(est.interest, currency)} interest (marked Estimated). Reversible via Undo.",
                        actionLabel = "Estimate Split",
                        canApplyDirectFix = true,
                        primaryTxId = tx.id
                    )
                )
            }
        }

        // 6. Unreconciled accounts (> 30 days)
        val staleCutoff = nowMs - 30L * 86_400_000L
        val unreconciled = accounts.filter { it.lastReconciledAt == 0L || it.lastReconciledAt < staleCutoff }
        val reconPassed = unreconciled.isEmpty()
        if (unreconciled.isNotEmpty() && "unreconciled_accounts" !in dismissedKeys) {
            findings.add(
                DataHealthFinding(
                    id = "unreconciled_accounts",
                    kind = DataHealthFindingKind.UNRECONCILED_ACCOUNT,
                    severity = DataHealthSeverity.LOW,
                    title = "${unreconciled.size} account(s) not reconciled in 30+ days",
                    plainEnglishDetail = "Accounts needing check: ${unreconciled.joinToString(", ") { it.name }}.",
                    fixPreview = "Opens Reconcile Balances so you can compare app balances against your bank passbook.",
                    actionLabel = "Reconcile Now",
                    canApplyDirectFix = false,
                    accountId = unreconciled.firstOrNull()?.id
                )
            )
        }

        val checks = listOf(invalidPassed, dupPassed, invPassed, orphanPassed, emiSplitPassed, reconPassed)
        val sortedFindings = findings.sortedWith(compareBy<DataHealthFinding> { it.severity.ordinal }.thenBy { it.title })

        return DataHealthAuditReport(
            checkedAtMs = nowMs,
            triggerReason = triggerReason,
            findings = sortedFindings,
            invariantsChecked = checks.size,
            invariantsPassed = checks.count { it }
        )
    }

    /** Strips orphaned `loan:<id>` or `card:<id>` tags without disturbing unrelated tags or balances. */
    fun stripOrphanedLinkTags(
        rawTags: String,
        validLoanIds: Set<Long>,
        validCardIds: Set<Long>
    ): String {
        return rawTags.split(",")
            .map { it.trim() }
            .filter { tok ->
                if (tok.isEmpty()) return@filter false
                if (tok.startsWith("loan:", ignoreCase = true)) {
                    val id = tok.substringAfter(":").toLongOrNull()
                    return@filter id != null && id in validLoanIds
                }
                if (tok.startsWith("card:", ignoreCase = true)) {
                    val id = tok.substringAfter(":").toLongOrNull()
                    return@filter id != null && id in validCardIds
                }
                true
            }
            .joinToString(",")
    }
}
