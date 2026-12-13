package com.example.vault.domain

import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.domain.MoneyUtils
import com.example.vault.data.*
import com.example.vault.security.VaultSecurityManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

data class NomineeTrackerItem(
    val recordId: Long,
    val recordType: String,
    val institution: String,
    val recordTitle: String,
    val memberName: String,
    val hasNominee: Boolean,
    val nomineeName: String,
    val nomineeRelationship: String,
    val nomineeContact: String,
    val jointHolder: String,
    val beneficiaryDetails: String,
    val nomineeVerifiedDate: String,
    val isOutdated: Boolean
)

data class VaultReminderAlert(
    val id: String,
    val category: String, // RENEWAL, MATURITY, EXPIRY, NOMINEE, VERIFICATION, REPORT
    val title: String,
    val subtitle: String,
    val dateYmd: String,
    val daysRemaining: Int?,
    val isUrgent: Boolean
)

data class VaultDashboardSummary(
    val memberCount: Int,
    val totalFinancialAssets: Double,
    val verifiedAssetsTotal: Double,
    val estimatedAssetsTotal: Double,
    val totalBankDeposits: Double,
    val totalInvestments: Double,
    val totalPhysicalAssets: Double,
    val totalLiabilities: Double,
    val totalInsuranceCoverage: Double,
    val termLifeCoverage: Double,
    val healthCoverage: Double,
    val otherInsuranceCoverage: Double,
    val bankAccountCount: Int,
    val insurancePolicyCount: Int,
    val retirementAccountCount: Int,
    val investmentCount: Int,
    val physicalAssetCount: Int,
    val liabilityCount: Int,
    val documentCount: Int,
    val contactCount: Int,
    val missingNomineeCount: Int,
    val outdatedNomineeCount: Int,
    val recordsNeedingVerificationCount: Int,
    val upcomingRenewals: List<VaultReminderAlert>,
    val nomineeItems: List<NomineeTrackerItem>,
    val allAlerts: List<VaultReminderAlert>
)

/**
 * Pure JVM calculator powering the Family Legacy Vault dashboard, nominee audit,
 * renewal/expiry reminders, and non-duplicate Expense Manager integration.
 */
object VaultSummaryCalculator {

    private val RETIREMENT_CATEGORIES = setOf("EPF", "NPS", "PPF", "Other Retirement")
    private const val STALE_VERIFICATION_DAYS = 180L
    private const val STALE_NOMINEE_DAYS = 365L
    private const val UPCOMING_WINDOW_DAYS = 45

    /**
     * Merges Expense Manager [AccountEntity] balances into linked [VaultBankAccount] entries
     * so users never have to manually double-maintain live balances.
     */
    fun resolveBankAccounts(
        vaultBanks: List<VaultBankAccount>,
        expenseAccounts: List<AccountEntity>
    ): List<VaultBankAccount> {
        val accMap = expenseAccounts.associateBy { it.id }
        return vaultBanks.map { vb ->
            val linked = vb.linkedExpenseAccountId?.let { accMap[it] }
            if (linked != null) {
                vb.copy(approxBalance = MoneyUtils.round2(linked.balance))
            } else vb
        }
    }

    /**
     * Reuses existing Expense Manager [InsuranceEntity] policies that are not already linked
     * in Vault so insurance totals are never double-counted.
     */
    fun mergeInsurances(
        vaultInsurances: List<VaultInsurance>,
        expenseInsurances: List<InsuranceEntity>,
        defaultMemberId: Long
    ): List<VaultInsurance> {
        val linkedIds = vaultInsurances.mapNotNull { it.linkedExpenseInsuranceId }.toSet()
        val mappedExpense = expenseInsurances
            .filter { it.id !in linkedIds }
            .map { ins ->
                val section = when {
                    ins.type.contains("Term", ignoreCase = true) || ins.type.equals("Life", ignoreCase = true) -> "Term Life"
                    ins.type.contains("Health", ignoreCase = true) -> "Health"
                    ins.type.contains("Vehicle", ignoreCase = true) -> "Vehicle"
                    ins.type.contains("Home", ignoreCase = true) -> "Home"
                    ins.type.contains("Travel", ignoreCase = true) -> "Travel"
                    ins.type.contains("Accident", ignoreCase = true) -> "Personal Accident"
                    else -> "Other"
                }
                VaultInsurance(
                    id = -100_000L - ins.id,
                    memberId = defaultMemberId,
                    linkedExpenseInsuranceId = ins.id,
                    section = section,
                    insurer = ins.insurer.ifBlank { ins.name },
                    policyNumber = ins.policyNumber,
                    maskedPolicyNumber = VaultSecurityManager.maskSensitiveNumber(ins.policyNumber),
                    policyholder = "Expense Manager Record",
                    lifeAssuredOrMembers = ins.name,
                    planType = ins.type,
                    sumAssured = ins.coverageAmount,
                    premiumAmount = ins.premiumAmount,
                    premiumFrequency = ins.frequency,
                    nextPremiumDueDate = ins.nextDueDate,
                    notes = ins.notes,
                    verificationStatus = VaultVerificationStatus.ESTIMATE,
                    isFromExpenseManager = true
                )
            }
        return vaultInsurances + mappedExpense
    }

    /**
     * Reuses existing Expense Manager [LoanEntity] and [CreditCardEntity] records that are not
     * already linked in Vault so liabilities are never double-counted.
     */
    fun mergeLiabilities(
        vaultLiabilities: List<VaultLiability>,
        expenseLoans: List<LoanEntity>,
        expenseCards: List<CreditCardEntity>,
        defaultMemberId: Long
    ): List<VaultLiability> {
        val linkedLoanIds = vaultLiabilities.mapNotNull { it.linkedExpenseLoanId }.toSet()
        val linkedCardIds = vaultLiabilities.mapNotNull { it.linkedExpenseCardId }.toSet()

        val syncedVault = vaultLiabilities.map { vl ->
            val loan = vl.linkedExpenseLoanId?.let { lid -> expenseLoans.firstOrNull { it.id == lid } }
            val card = vl.linkedExpenseCardId?.let { cid -> expenseCards.firstOrNull { it.id == cid } }
            when {
                loan != null -> vl.copy(
                    outstandingPrincipal = MoneyUtils.round2(loan.outstanding),
                    emi = MoneyUtils.round2(loan.emi),
                    interestRate = loan.interestRate
                )
                card != null -> vl.copy(
                    outstandingPrincipal = MoneyUtils.round2(card.outstanding)
                )
                else -> vl
            }
        }

        val unlinkedLoans = expenseLoans
            .filter { it.id !in linkedLoanIds && it.outstanding > 0.01 }
            .map { loan ->
                val type = when {
                    loan.name.contains("Home", ignoreCase = true) -> "Home Loan"
                    loan.name.contains("Car", ignoreCase = true) || loan.name.contains("Vehicle", ignoreCase = true) || loan.name.contains("Auto", ignoreCase = true) -> "Vehicle Loan"
                    loan.name.contains("Edu", ignoreCase = true) -> "Education Loan"
                    loan.name.contains("Personal", ignoreCase = true) -> "Personal Loan"
                    else -> "Other Liability"
                }
                VaultLiability(
                    id = -200_000L - loan.id,
                    memberId = defaultMemberId,
                    linkedExpenseLoanId = loan.id,
                    liabilityType = type,
                    lender = loan.name,
                    loanHolder = "Synced from Expense Manager",
                    outstandingPrincipal = MoneyUtils.round2(loan.outstanding),
                    emi = MoneyUtils.round2(loan.emi),
                    interestRate = loan.interestRate,
                    nextDueDate = "Day ${loan.dueDay} monthly",
                    verificationStatus = VaultVerificationStatus.ESTIMATE,
                    isFromExpenseManager = true
                )
            }

        val unlinkedCards = expenseCards
            .filter { it.id !in linkedCardIds && it.outstanding > 0.01 }
            .map { card ->
                VaultLiability(
                    id = -300_000L - card.id,
                    memberId = defaultMemberId,
                    linkedExpenseCardId = card.id,
                    liabilityType = "Credit Card",
                    lender = card.name,
                    loanHolder = "Synced from Expense Manager",
                    maskedAccountRef = if (card.last4.isNotBlank()) "•••• ${card.last4}" else "",
                    outstandingPrincipal = MoneyUtils.round2(card.outstanding),
                    nextDueDate = "Day ${card.dueDay} monthly",
                    verificationStatus = VaultVerificationStatus.ESTIMATE,
                    isFromExpenseManager = true
                )
            }

        return syncedVault + unlinkedLoans + unlinkedCards
    }

    fun computeSummary(
        members: List<VaultMember>,
        bankAccounts: List<VaultBankAccount>,
        investments: List<VaultInvestment>,
        insurances: List<VaultInsurance>,
        assets: List<VaultAsset>,
        liabilities: List<VaultLiability>,
        documents: List<VaultDocument>,
        contacts: List<VaultContact>,
        selectedMemberId: Long? = null,
        lastVaultReportAt: Long = 0L,
        nowMillis: Long = System.currentTimeMillis()
    ): VaultDashboardSummary {
        val memberMap = members.associateBy { it.id }
        val filteredBanks = if (selectedMemberId == null) bankAccounts else bankAccounts.filter { it.memberId == selectedMemberId }
        val filteredInvestments = if (selectedMemberId == null) investments else investments.filter { it.memberId == selectedMemberId }
        val filteredInsurances = if (selectedMemberId == null) insurances else insurances.filter { it.memberId == selectedMemberId }
        val filteredAssets = if (selectedMemberId == null) assets else assets.filter { it.memberId == selectedMemberId }
        val filteredLiabilities = if (selectedMemberId == null) liabilities else liabilities.filter { it.memberId == selectedMemberId }
        val filteredDocs = if (selectedMemberId == null) documents else documents.filter { it.memberId == null || it.memberId == selectedMemberId }
        val filteredContacts = if (selectedMemberId == null) contacts else contacts.filter { it.memberId == null || it.memberId == selectedMemberId }

        var totalBank = 0.0
        var totalInv = 0.0
        var totalPhys = 0.0
        var verifiedAssets = 0.0
        var estimatedAssets = 0.0

        filteredBanks.forEach { b ->
            val v = b.approxBalance.coerceAtLeast(0.0)
            totalBank = MoneyUtils.addMoney(totalBank, v)
            if (b.verificationStatus == VaultVerificationStatus.VERIFIED) {
                verifiedAssets = MoneyUtils.addMoney(verifiedAssets, v)
            } else {
                estimatedAssets = MoneyUtils.addMoney(estimatedAssets, v)
            }
        }
        filteredInvestments.forEach { inv ->
            val v = inv.approxValue.coerceAtLeast(0.0)
            totalInv = MoneyUtils.addMoney(totalInv, v)
            if (inv.verificationStatus == VaultVerificationStatus.VERIFIED) {
                verifiedAssets = MoneyUtils.addMoney(verifiedAssets, v)
            } else {
                estimatedAssets = MoneyUtils.addMoney(estimatedAssets, v)
            }
        }
        filteredAssets.forEach { a ->
            val v = a.approxValue.coerceAtLeast(0.0)
            totalPhys = MoneyUtils.addMoney(totalPhys, v)
            if (a.verificationStatus == VaultVerificationStatus.VERIFIED) {
                verifiedAssets = MoneyUtils.addMoney(verifiedAssets, v)
            } else {
                estimatedAssets = MoneyUtils.addMoney(estimatedAssets, v)
            }
        }

        val totalAssets = MoneyUtils.addMoney(MoneyUtils.addMoney(totalBank, totalInv), totalPhys)
        val totalLiabilities = filteredLiabilities.fold(0.0) { acc, l ->
            MoneyUtils.addMoney(acc, l.outstandingPrincipal.coerceAtLeast(0.0))
        }

        var termCov = 0.0
        var healthCov = 0.0
        var otherCov = 0.0
        filteredInsurances.forEach { ins ->
            val cov = ins.sumAssured.coerceAtLeast(0.0)
            when (ins.section) {
                "Term Life" -> termCov = MoneyUtils.addMoney(termCov, cov)
                "Health" -> healthCov = MoneyUtils.addMoney(healthCov, cov)
                else -> otherCov = MoneyUtils.addMoney(otherCov, cov)
            }
        }
        val totalInsuranceCov = MoneyUtils.addMoney(MoneyUtils.addMoney(termCov, healthCov), otherCov)
        val retirementCount = filteredInvestments.count { it.category in RETIREMENT_CATEGORIES }

        // Nominee audit across Banks, Investments, Insurances, Assets
        val nomineeItems = mutableListOf<NomineeTrackerItem>()
        fun memberLabel(id: Long) = memberMap[id]?.fullName ?: "Family"

        filteredBanks.forEach { b ->
            nomineeItems.add(
                NomineeTrackerItem(
                    recordId = b.id,
                    recordType = "Bank (${b.accountType})",
                    institution = b.bankName,
                    recordTitle = "${b.bankName} ${b.maskedAccountNumber}".trim(),
                    memberName = memberLabel(b.memberId),
                    hasNominee = b.nomineeName.isNotBlank(),
                    nomineeName = b.nomineeName,
                    nomineeRelationship = b.nomineeRelationship,
                    nomineeContact = b.nomineeContact,
                    jointHolder = b.jointHolder,
                    beneficiaryDetails = "",
                    nomineeVerifiedDate = b.nomineeVerifiedDate,
                    isOutdated = b.nomineeName.isNotBlank() && isDateOlderThanDays(b.nomineeVerifiedDate, STALE_NOMINEE_DAYS, nowMillis)
                )
            )
        }
        filteredInvestments.forEach { inv ->
            nomineeItems.add(
                NomineeTrackerItem(
                    recordId = inv.id,
                    recordType = inv.category,
                    institution = inv.institutionName,
                    recordTitle = inv.schemeOrPortfolioName.ifBlank { inv.institutionName },
                    memberName = memberLabel(inv.memberId),
                    hasNominee = inv.nomineeName.isNotBlank(),
                    nomineeName = inv.nomineeName,
                    nomineeRelationship = inv.nomineeRelationship,
                    nomineeContact = inv.nomineeContact,
                    jointHolder = inv.jointHolder,
                    beneficiaryDetails = "",
                    nomineeVerifiedDate = inv.nomineeVerifiedDate,
                    isOutdated = inv.nomineeName.isNotBlank() && isDateOlderThanDays(inv.nomineeVerifiedDate, STALE_NOMINEE_DAYS, nowMillis)
                )
            )
        }
        filteredInsurances.forEach { ins ->
            nomineeItems.add(
                NomineeTrackerItem(
                    recordId = ins.id,
                    recordType = "Insurance (${ins.section})",
                    institution = ins.insurer,
                    recordTitle = "${ins.insurer} · ${ins.section}",
                    memberName = memberLabel(ins.memberId),
                    hasNominee = ins.nomineeName.isNotBlank(),
                    nomineeName = ins.nomineeName,
                    nomineeRelationship = ins.nomineeRelationship,
                    nomineeContact = ins.nomineeContact,
                    jointHolder = "",
                    beneficiaryDetails = ins.beneficiaryDetails,
                    nomineeVerifiedDate = ins.nomineeVerifiedDate,
                    isOutdated = ins.nomineeName.isNotBlank() && isDateOlderThanDays(ins.nomineeVerifiedDate, STALE_NOMINEE_DAYS, nowMillis)
                )
            )
        }
        filteredAssets.forEach { a ->
            nomineeItems.add(
                NomineeTrackerItem(
                    recordId = a.id,
                    recordType = a.assetType,
                    institution = a.storageLocation.ifBlank { "Physical Asset" },
                    recordTitle = a.description,
                    memberName = memberLabel(a.memberId),
                    hasNominee = a.nomineeName.isNotBlank() || a.successionNotes.isNotBlank(),
                    nomineeName = a.nomineeName,
                    nomineeRelationship = a.nomineeRelationship,
                    nomineeContact = "",
                    jointHolder = a.jointOwner,
                    beneficiaryDetails = a.successionNotes,
                    nomineeVerifiedDate = a.nomineeVerifiedDate,
                    isOutdated = a.nomineeName.isNotBlank() && isDateOlderThanDays(a.nomineeVerifiedDate, STALE_NOMINEE_DAYS, nowMillis)
                )
            )
        }

        val missingNomineeCount = nomineeItems.count { !it.hasNominee }
        val outdatedNomineeCount = nomineeItems.count { it.isOutdated }

        // Records needing verification (status == NEEDS_REVIEW or lastVerifiedAt > 180 days ago)
        val staleCutoff = nowMillis - TimeUnit.DAYS.toMillis(STALE_VERIFICATION_DAYS)
        fun needsVerification(status: String, lastVerifiedAt: Long): Boolean =
            status == VaultVerificationStatus.NEEDS_REVIEW || (lastVerifiedAt in 1L until staleCutoff)

        var verifyCount = 0
        filteredBanks.forEach { if (needsVerification(it.verificationStatus, it.lastVerifiedAt)) verifyCount++ }
        filteredInvestments.forEach { if (needsVerification(it.verificationStatus, it.lastVerifiedAt)) verifyCount++ }
        filteredInsurances.forEach { if (needsVerification(it.verificationStatus, it.lastVerifiedAt)) verifyCount++ }
        filteredAssets.forEach { if (needsVerification(it.verificationStatus, it.lastVerifiedAt)) verifyCount++ }
        filteredLiabilities.forEach { if (needsVerification(it.verificationStatus, it.lastVerifiedAt)) verifyCount++ }
        filteredDocs.forEach { if (needsVerification(it.verificationStatus, it.lastVerifiedAt)) verifyCount++ }

        // Upcoming renewals, FD/PPF maturities, policy expiries, document expiries
        val renewals = mutableListOf<VaultReminderAlert>()
        filteredInsurances.forEach { ins ->
            daysUntilYmd(ins.nextPremiumDueDate, nowMillis)?.let { d ->
                if (d <= UPCOMING_WINDOW_DAYS) {
                    renewals.add(
                        VaultReminderAlert(
                            id = "ins_due_${ins.id}",
                            category = "RENEWAL",
                            title = "${ins.insurer} (${ins.section}) Premium",
                            subtitle = if (d < 0) "Overdue by ${-d} days (${ins.nextPremiumDueDate})" else if (d == 0) "Due today" else "Due in $d days · ${ins.nextPremiumDueDate}",
                            dateYmd = ins.nextPremiumDueDate,
                            daysRemaining = d,
                            isUrgent = d <= 7
                        )
                    )
                }
            }
            daysUntilYmd(ins.policyExpiryDate, nowMillis)?.let { d ->
                if (d <= 60) {
                    renewals.add(
                        VaultReminderAlert(
                            id = "ins_exp_${ins.id}",
                            category = "EXPIRY",
                            title = "${ins.insurer} Policy Expiry",
                            subtitle = if (d < 0) "Expired ${-d} days ago" else "Expires in $d days · ${ins.policyExpiryDate}",
                            dateYmd = ins.policyExpiryDate,
                            daysRemaining = d,
                            isUrgent = d <= 15
                        )
                    )
                }
            }
        }
        filteredBanks.forEach { b ->
            daysUntilYmd(b.maturityDate, nowMillis)?.let { d ->
                if (d <= UPCOMING_WINDOW_DAYS) {
                    renewals.add(
                        VaultReminderAlert(
                            id = "fd_mat_${b.id}",
                            category = "MATURITY",
                            title = "${b.bankName} ${b.accountType} Maturity",
                            subtitle = if (d < 0) "Matured ${-d} days ago" else "Matures in $d days · ${b.maturityDate}",
                            dateYmd = b.maturityDate,
                            daysRemaining = d,
                            isUrgent = d <= 7
                        )
                    )
                }
            }
        }
        filteredInvestments.forEach { inv ->
            daysUntilYmd(inv.maturityDate, nowMillis)?.let { d ->
                if (d <= 60) {
                    renewals.add(
                        VaultReminderAlert(
                            id = "inv_mat_${inv.id}",
                            category = "MATURITY",
                            title = "${inv.institutionName} (${inv.category}) Maturity",
                            subtitle = if (d < 0) "Matured ${-d} days ago" else "Matures in $d days · ${inv.maturityDate}",
                            dateYmd = inv.maturityDate,
                            daysRemaining = d,
                            isUrgent = d <= 14
                        )
                    )
                }
            }
        }
        filteredDocs.forEach { doc ->
            daysUntilYmd(doc.expiryDate, nowMillis)?.let { d ->
                if (d <= 60) {
                    renewals.add(
                        VaultReminderAlert(
                            id = "doc_exp_${doc.id}",
                            category = "EXPIRY",
                            title = "${doc.title} (${doc.category}) Expiry",
                            subtitle = if (d < 0) "Expired ${-d} days ago" else "Expires in $d days · ${doc.expiryDate}",
                            dateYmd = doc.expiryDate,
                            daysRemaining = d,
                            isUrgent = d <= 15
                        )
                    )
                }
            }
        }

        val sortedRenewals = renewals.sortedBy { it.daysRemaining ?: Int.MAX_VALUE }
        val allAlerts = mutableListOf<VaultReminderAlert>().apply {
            addAll(sortedRenewals)
            if (missingNomineeCount > 0) {
                add(
                    VaultReminderAlert(
                        id = "nominee_missing",
                        category = "NOMINEE",
                        title = "$missingNomineeCount record${if (missingNomineeCount == 1) "" else "s"} missing nominee",
                        subtitle = "Review Nominee Tracker so claims are smooth for your family",
                        dateYmd = "",
                        daysRemaining = null,
                        isUrgent = true
                    )
                )
            }
            if (verifyCount > 0) {
                add(
                    VaultReminderAlert(
                        id = "verify_stale",
                        category = "VERIFICATION",
                        title = "$verifyCount record${if (verifyCount == 1) "" else "s"} need verification",
                        subtitle = "Marked for review or not verified in 6+ months",
                        dateYmd = "",
                        daysRemaining = null,
                        isUrgent = false
                    )
                )
            }
            val totalRecords = filteredBanks.size + filteredInvestments.size + filteredInsurances.size + filteredAssets.size
            if (totalRecords > 0 && (lastVaultReportAt == 0L || nowMillis - lastVaultReportAt > TimeUnit.DAYS.toMillis(90))) {
                add(
                    VaultReminderAlert(
                        id = "report_refresh",
                        category = "REPORT",
                        title = if (lastVaultReportAt == 0L) "Generate your first Family PDF Report" else "Periodic Family PDF update due",
                        subtitle = "Export a password-protected copy for authorised family storage",
                        dateYmd = "",
                        daysRemaining = null,
                        isUrgent = false
                    )
                )
            }
        }

        return VaultDashboardSummary(
            memberCount = members.size,
            totalFinancialAssets = totalAssets,
            verifiedAssetsTotal = verifiedAssets,
            estimatedAssetsTotal = estimatedAssets,
            totalBankDeposits = totalBank,
            totalInvestments = totalInv,
            totalPhysicalAssets = totalPhys,
            totalLiabilities = totalLiabilities,
            totalInsuranceCoverage = totalInsuranceCov,
            termLifeCoverage = termCov,
            healthCoverage = healthCov,
            otherInsuranceCoverage = otherCov,
            bankAccountCount = filteredBanks.size,
            insurancePolicyCount = filteredInsurances.size,
            retirementAccountCount = retirementCount,
            investmentCount = filteredInvestments.size,
            physicalAssetCount = filteredAssets.size,
            liabilityCount = filteredLiabilities.size,
            documentCount = filteredDocs.size,
            contactCount = filteredContacts.size,
            missingNomineeCount = missingNomineeCount,
            outdatedNomineeCount = outdatedNomineeCount,
            recordsNeedingVerificationCount = verifyCount,
            upcomingRenewals = sortedRenewals,
            nomineeItems = nomineeItems,
            allAlerts = allAlerts
        )
    }

    fun daysUntilYmd(ymd: String, nowMillis: Long = System.currentTimeMillis()): Int? {
        val clean = ymd.trim()
        if (clean.length < 10) return null
        return try {
            val parts = clean.take(10).split("-")
            if (parts.size != 3) return null
            val target = Calendar.getInstance().apply {
                set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt(), 0, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val today = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            TimeUnit.MILLISECONDS.toDays(target.timeInMillis - today.timeInMillis).toInt()
        } catch (_: Exception) {
            null
        }
    }

    fun isDateOlderThanDays(ymd: String, daysThreshold: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val days = daysUntilYmd(ymd, nowMillis) ?: return false
        return -days > daysThreshold
    }

    fun formatDateTimestamp(millis: Long): String {
        if (millis <= 0L) return "Never"
        return SimpleDateFormat("dd MMM yyyy", Locale.US).format(millis)
    }
}
