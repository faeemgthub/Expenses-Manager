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
    val isOutdated: Boolean,
    val recordCategoryKey: String = VaultNomineeRecordType.BANK,
    val memberId: Long = 0L,
    val nominees: List<VaultNominee> = emptyList(),
    val nomineeStatus: String = if (hasNominee) VaultNomineeStatus.RECORDED else VaultNomineeStatus.MISSING,
    val totalAllocationPercent: Double = if (hasNominee) 100.0 else 0.0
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
        nowMillis: Long = System.currentTimeMillis(),
        nominees: List<VaultNominee> = emptyList()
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
            val v = when {
                b.approxBalance > 0.0 -> b.approxBalance
                b.investmentAmount > 0.0 -> b.investmentAmount
                else -> 0.0
            }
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

        // Nominee audit across Banks, Investments, Insurances, Assets (dedicated vault_nominees + legacy fallback)
        val nomineeItems = mutableListOf<NomineeTrackerItem>()
        val nomineesByKey = nominees.groupBy { it.recordType to it.recordId }
        fun memberLabel(id: Long) = memberMap[id]?.fullName ?: "Family"

        fun buildTrackerItem(
            recordCategoryKey: String,
            recordId: Long,
            memberId: Long,
            recordTypeLabel: String,
            institution: String,
            recordTitle: String,
            legacyName: String,
            legacyRelationship: String,
            legacyContact: String,
            legacyVerifiedDate: String,
            jointHolder: String,
            beneficiaryDetails: String,
            treatBeneficiaryAsNominee: Boolean = false
        ): NomineeTrackerItem {
            val dedicated = nomineesByKey[recordCategoryKey to recordId].orEmpty()
            val isNa = dedicated.any { it.status == VaultNomineeStatus.NOT_APPLICABLE }
            val active = dedicated.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE && it.fullName.isNotBlank() }

            if (isNa) {
                return NomineeTrackerItem(
                    recordId = recordId,
                    recordType = recordTypeLabel,
                    institution = institution,
                    recordTitle = recordTitle,
                    memberName = memberLabel(memberId),
                    hasNominee = true,
                    nomineeName = "Not Applicable",
                    nomineeRelationship = "",
                    nomineeContact = "",
                    jointHolder = jointHolder,
                    beneficiaryDetails = beneficiaryDetails,
                    nomineeVerifiedDate = "",
                    isOutdated = false,
                    recordCategoryKey = recordCategoryKey,
                    memberId = memberId,
                    nominees = dedicated,
                    nomineeStatus = VaultNomineeStatus.NOT_APPLICABLE,
                    totalAllocationPercent = 0.0
                )
            }

            if (active.isNotEmpty()) {
                val totalAlloc = MoneyUtils.round2(active.sumOf { it.allocationPercent.coerceAtLeast(0.0) })
                val summaryName = if (active.size == 1) {
                    val n = active.first()
                    if (totalAlloc in 99.9..100.1) n.fullName else "${n.fullName} (${n.allocationPercent.toInt()}%)"
                } else {
                    active.joinToString(", ") { "${it.fullName} (${it.allocationPercent.toInt()}%)" }
                }
                val primary = active.first()
                val latestVerified = active.map { it.verifiedDate }.filter { it.isNotBlank() }.maxOrNull().orEmpty()
                val anyIncomplete = active.any {
                    it.status == VaultNomineeStatus.INCOMPLETE ||
                        it.relationship.isBlank() ||
                        (it.isMinor && it.guardianName.isBlank())
                } || totalAlloc < 99.99 || totalAlloc > 100.01
                val anyNeedsVer = active.any { it.status == VaultNomineeStatus.VERIFICATION_REQUIRED }
                val effectiveStatus = when {
                    anyIncomplete -> VaultNomineeStatus.INCOMPLETE
                    anyNeedsVer -> VaultNomineeStatus.VERIFICATION_REQUIRED
                    else -> VaultNomineeStatus.RECORDED
                }
                return NomineeTrackerItem(
                    recordId = recordId,
                    recordType = recordTypeLabel,
                    institution = institution,
                    recordTitle = recordTitle,
                    memberName = memberLabel(memberId),
                    hasNominee = true,
                    nomineeName = summaryName,
                    nomineeRelationship = primary.relationship,
                    nomineeContact = primary.contact,
                    jointHolder = jointHolder,
                    beneficiaryDetails = beneficiaryDetails,
                    nomineeVerifiedDate = latestVerified,
                    isOutdated = isDateOlderThanDays(latestVerified, STALE_NOMINEE_DAYS, nowMillis),
                    recordCategoryKey = recordCategoryKey,
                    memberId = memberId,
                    nominees = active,
                    nomineeStatus = effectiveStatus,
                    totalAllocationPercent = totalAlloc
                )
            }

            // Fallback to legacy inline nominee fields on existing records
            val hasLegacy = legacyName.isNotBlank() || (treatBeneficiaryAsNominee && beneficiaryDetails.isNotBlank())
            val effectiveStatus = when {
                !hasLegacy -> VaultNomineeStatus.MISSING
                legacyName.isNotBlank() && legacyRelationship.isBlank() -> VaultNomineeStatus.INCOMPLETE
                legacyName.isNotBlank() && legacyVerifiedDate.isBlank() -> VaultNomineeStatus.VERIFICATION_REQUIRED
                else -> VaultNomineeStatus.RECORDED
            }
            return NomineeTrackerItem(
                recordId = recordId,
                recordType = recordTypeLabel,
                institution = institution,
                recordTitle = recordTitle,
                memberName = memberLabel(memberId),
                hasNominee = hasLegacy,
                nomineeName = legacyName,
                nomineeRelationship = legacyRelationship,
                nomineeContact = legacyContact,
                jointHolder = jointHolder,
                beneficiaryDetails = beneficiaryDetails,
                nomineeVerifiedDate = legacyVerifiedDate,
                isOutdated = legacyName.isNotBlank() && isDateOlderThanDays(legacyVerifiedDate, STALE_NOMINEE_DAYS, nowMillis),
                recordCategoryKey = recordCategoryKey,
                memberId = memberId,
                nominees = emptyList(),
                nomineeStatus = effectiveStatus,
                totalAllocationPercent = if (hasLegacy) 100.0 else 0.0
            )
        }

        filteredBanks.forEach { b ->
            nomineeItems.add(
                buildTrackerItem(
                    recordCategoryKey = VaultNomineeRecordType.BANK,
                    recordId = b.id,
                    memberId = b.memberId,
                    recordTypeLabel = "Bank (${b.accountType})",
                    institution = b.bankName,
                    recordTitle = "${b.bankName} ${b.maskedAccountNumber}".trim(),
                    legacyName = b.nomineeName,
                    legacyRelationship = b.nomineeRelationship,
                    legacyContact = b.nomineeContact,
                    legacyVerifiedDate = b.nomineeVerifiedDate,
                    jointHolder = b.jointHolder,
                    beneficiaryDetails = ""
                )
            )
        }
        filteredInvestments.forEach { inv ->
            nomineeItems.add(
                buildTrackerItem(
                    recordCategoryKey = VaultNomineeRecordType.INVESTMENT,
                    recordId = inv.id,
                    memberId = inv.memberId,
                    recordTypeLabel = inv.category,
                    institution = inv.institutionName,
                    recordTitle = inv.schemeOrPortfolioName.ifBlank { inv.institutionName },
                    legacyName = inv.nomineeName,
                    legacyRelationship = inv.nomineeRelationship,
                    legacyContact = inv.nomineeContact,
                    legacyVerifiedDate = inv.nomineeVerifiedDate,
                    jointHolder = inv.jointHolder,
                    beneficiaryDetails = ""
                )
            )
        }
        filteredInsurances.forEach { ins ->
            nomineeItems.add(
                buildTrackerItem(
                    recordCategoryKey = VaultNomineeRecordType.INSURANCE,
                    recordId = ins.id,
                    memberId = ins.memberId,
                    recordTypeLabel = "Insurance (${ins.section})",
                    institution = ins.insurer,
                    recordTitle = "${ins.insurer} · ${ins.section}",
                    legacyName = ins.nomineeName,
                    legacyRelationship = ins.nomineeRelationship,
                    legacyContact = ins.nomineeContact,
                    legacyVerifiedDate = ins.nomineeVerifiedDate,
                    jointHolder = "",
                    beneficiaryDetails = ins.beneficiaryDetails
                )
            )
        }
        filteredAssets.forEach { a ->
            nomineeItems.add(
                buildTrackerItem(
                    recordCategoryKey = VaultNomineeRecordType.ASSET,
                    recordId = a.id,
                    memberId = a.memberId,
                    recordTypeLabel = a.assetType,
                    institution = a.storageLocation.ifBlank { "Physical Asset" },
                    recordTitle = a.description,
                    legacyName = a.nomineeName,
                    legacyRelationship = a.nomineeRelationship,
                    legacyContact = "",
                    legacyVerifiedDate = a.nomineeVerifiedDate,
                    jointHolder = a.jointOwner,
                    beneficiaryDetails = a.successionNotes,
                    treatBeneficiaryAsNominee = true
                )
            )
        }

        val missingNomineeCount = nomineeItems.count { !it.hasNominee && it.nomineeStatus != VaultNomineeStatus.NOT_APPLICABLE }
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
                    val dmy = MoneyUtils.formatDisplayDate(ins.nextPremiumDueDate)
                    renewals.add(
                        VaultReminderAlert(
                            id = "ins_due_${ins.id}",
                            category = "RENEWAL",
                            title = "${ins.insurer} (${ins.section}) Premium",
                            subtitle = if (d < 0) "Overdue by ${-d} days ($dmy)" else if (d == 0) "Due today" else "Due in $d days · $dmy",
                            dateYmd = ins.nextPremiumDueDate,
                            daysRemaining = d,
                            isUrgent = d <= 7
                        )
                    )
                }
            }
            daysUntilYmd(ins.policyExpiryDate, nowMillis)?.let { d ->
                if (d <= 60) {
                    val dmy = MoneyUtils.formatDisplayDate(ins.policyExpiryDate)
                    renewals.add(
                        VaultReminderAlert(
                            id = "ins_exp_${ins.id}",
                            category = "EXPIRY",
                            title = "${ins.insurer} Policy Expiry",
                            subtitle = if (d < 0) "Expired ${-d} days ago ($dmy)" else "Expires in $d days · $dmy",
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
                    val dmy = MoneyUtils.formatDisplayDate(b.maturityDate)
                    renewals.add(
                        VaultReminderAlert(
                            id = "fd_mat_${b.id}",
                            category = "MATURITY",
                            title = "${b.bankName} ${b.accountType} Maturity",
                            subtitle = if (d < 0) "Matured ${-d} days ago ($dmy)" else "Matures in $d days · $dmy",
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
                    val dmy = MoneyUtils.formatDisplayDate(inv.maturityDate)
                    renewals.add(
                        VaultReminderAlert(
                            id = "inv_mat_${inv.id}",
                            category = "MATURITY",
                            title = "${inv.institutionName} (${inv.category}) Maturity",
                            subtitle = if (d < 0) "Matured ${-d} days ago ($dmy)" else "Matures in $d days · $dmy",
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
                    val dmy = MoneyUtils.formatDisplayDate(doc.expiryDate)
                    renewals.add(
                        VaultReminderAlert(
                            id = "doc_exp_${doc.id}",
                            category = "EXPIRY",
                            title = "${doc.title} (${doc.category}) Expiry",
                            subtitle = if (d < 0) "Expired ${-d} days ago ($dmy)" else "Expires in $d days · $dmy",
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
        return MoneyUtils.formatTimestampDmy(millis)
    }
}
