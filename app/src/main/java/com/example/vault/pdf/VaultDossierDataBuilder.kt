package com.example.vault.pdf

import com.example.domain.MoneyUtils
import com.example.vault.data.*
import com.example.vault.domain.FamilyReadinessAssessment
import com.example.vault.domain.ReadinessCategoryKey
import com.example.vault.domain.ReadinessScoringEngine
import com.example.vault.domain.VaultDashboardSummary
import com.example.vault.domain.VaultSummaryCalculator
import com.example.vault.ui.VaultUiState
import java.util.Calendar
import java.util.Locale

enum class VaultReportType(val title: String, val subtitle: String) {
    COMPLETE_DOSSIER(
        "Complete Family Legacy Dossier",
        "All 24 sections — full personal, financial, insurance, nominee, document & emergency details"
    ),
    EMERGENCY_QUICK_REFERENCE(
        "Emergency Quick Reference",
        "Concise emergency contacts, family profiles, insurance claims, banks, loans, nominees & action guide"
    ),
    FINANCIAL_SUMMARY(
        "Financial Summary Report",
        "Executive dashboard, visual charts, assets, liabilities, net position, insurance, investments & readiness score"
    ),
    CUSTOM_REPORT(
        "Custom Family Vault Report",
        "Choose exactly which dossier sections, charts, table of contents & verification history to include"
    )
}

enum class VaultPdfCategory(val label: String) {
    DASHBOARD("Executive Dashboard"),
    READINESS("Financial Readiness Score"),
    PERSONAL("Family Member Profiles"),
    BANKS("Bank Accounts & Lockers"),
    DEPOSITS("Fixed & Recurring Deposits"),
    INVESTMENTS("Investments & Retirement (MF/Demat/EPF/NPS/PPF)"),
    INSURANCE("Complete Insurance Portfolio"),
    ASSETS("Property & Physical Assets"),
    LIABILITIES("Loans & Liabilities"),
    NOMINEES("Nominee & Beneficiary Directory"),
    DOCUMENTS("Important Document Directory"),
    CONTACTS("Emergency Contact Directory"),
    EMERGENCY_GUIDE("Emergency Action Guide"),
    INSTRUCTIONS_WILL("Family Instructions & Will Info"),
    VERIFICATION_HISTORY("Financial Verification History"),
    ACTION_PLAN("Annual Verification & Action Plan"),
    BACKUP_SECURITY("Backup & Security Info")
}

data class VaultPdfConfig(
    val reportType: VaultReportType = VaultReportType.COMPLETE_DOSSIER,
    val reportTitle: String = "",
    val familyName: String = "",
    val selectedMemberIds: Set<Long> = emptySet(), // empty = All family members
    val includedCategories: Set<VaultPdfCategory> = VaultPdfCategory.entries.toSet(),
    val includeTableOfContents: Boolean = true,
    val includeCharts: Boolean = true,
    val includeVerificationHistory: Boolean = true,
    val reportDateYmd: String = MoneyUtils.todayYmd(),
    val pdfPassword: String = ""
) {
    val resolvedTitle: String
        get() = reportTitle.trim().ifBlank { reportType.title }
}

data class ParsedPersonalIds(
    val aadhaar: String,
    val pan: String,
    val passport: String,
    val otherIds: String
)

data class MemberProfileDossierRow(
    val member: VaultMember,
    val dobDisplay: String,
    val ageLabel: String,
    val ids: ParsedPersonalIds,
    val isMinor: Boolean,
    val guardianInfo: String,
    val bankCount: Int,
    val bankSummary: String,
    val insuranceCount: Int,
    val insuranceSummary: String,
    val investmentCount: Int,
    val investmentSummary: String,
    val loanCount: Int,
    val nomineeRolesSummary: String,
    val verificationLabel: String
)

data class CalendarEventRow(
    val eventDateYmd: String,
    val eventDateDisplay: String,
    val category: String,
    val title: String,
    val holder: String,
    val amountDisplay: String,
    val statusLabel: String,
    val isOverdue: Boolean,
    val isUpcomingSoon: Boolean
)

data class VerificationHistoryRow(
    val recordType: String,
    val institution: String,
    val owner: String,
    val lastUpdatedDisplay: String,
    val lastVerifiedDisplay: String,
    val verificationMethod: String,
    val verificationSource: String,
    val verificationStatus: String
)

data class AnnualActionPlanRow(
    val item: String,
    val currentStatus: String,
    val priority: String,
    val responsibleMember: String,
    val recommendedAction: String,
    val dueDateDisplay: String,
    val completionDateDisplay: String,
    val lastVerifiedDisplay: String
)

data class ChartSlice(
    val label: String,
    val value: Double,
    val valueFormatted: String,
    val colorHex: String
)

data class DossierExecutiveMetrics(
    val financialAssetsTotal: Double, // Bank & Deposits + Investments & Retirement
    val physicalAssetsTotal: Double,  // Real Estate + Vehicles + Gold + Physical
    val totalRecordedAssets: Double,  // Financial + Physical (reconciles with summary.totalFinancialAssets)
    val totalLiabilities: Double,
    val netRecordedPosition: Double,  // Total Recorded Assets - Total Liabilities
    val verifiedAssetsTotal: Double,
    val estimatedAssetsTotal: Double,
    val lifeCoverTotal: Double,       // Term + Whole/Endowment
    val termLifeCover: Double,
    val wholeLifeCover: Double,
    val healthCoverTotal: Double,
    val accidentCoverTotal: Double,
    val motorCoverTotal: Double,
    val homeInsuranceCoverTotal: Double,
    val otherCoverTotal: Double,
    val annualPremiumCommitment: Double,
    val monthlyEquivalentPremium: Double,
    val totalInvestments: Double,
    val totalRetirementCorpus: Double,
    val totalMonthlyEmi: Double,
    val totalFamilyMembers: Int,
    val totalBankAccounts: Int,
    val totalPolicies: Int,
    val totalNomineesRecorded: Int,
    val missingNomineeCount: Int,
    val missingDocumentCount: Int,
    val recordsRequiringVerification: Int,
    val hasBankRecords: Boolean,
    val hasInvestmentRecords: Boolean,
    val hasPhysicalAssetRecords: Boolean,
    val hasLiabilityRecords: Boolean,
    val hasInsuranceRecords: Boolean
)

data class VaultDossierData(
    val config: VaultPdfConfig,
    val reportTitle: String,
    val familyName: String,
    val preparedFor: String,
    val reportDateYmd: String,
    val reportDateDisplay: String,
    val reportVersion: String,
    val confidentialityLabel: String,
    val currency: String,
    val summary: VaultDashboardSummary,
    val readiness: FamilyReadinessAssessment,
    val metrics: DossierExecutiveMetrics,
    val members: List<MemberProfileDossierRow>,
    val bankAccounts: List<VaultBankAccount>,
    val deposits: List<VaultBankAccount>,
    val mutualFunds: List<VaultInvestment>,
    val dematShares: List<VaultInvestment>,
    val epfAccounts: List<VaultInvestment>,
    val npsAccounts: List<VaultInvestment>,
    val ppfAccounts: List<VaultInvestment>,
    val otherInvestments: List<VaultInvestment>,
    val termInsurances: List<VaultInsurance>,
    val wholeLifeInsurances: List<VaultInsurance>,
    val healthInsurances: List<VaultInsurance>,
    val accidentInsurances: List<VaultInsurance>,
    val motorInsurances: List<VaultInsurance>,
    val homeInsurances: List<VaultInsurance>,
    val otherInsurances: List<VaultInsurance>,
    val allInsurances: List<VaultInsurance>,
    val realEstateAssets: List<VaultAsset>,
    val vehicleAssets: List<VaultAsset>,
    val goldAndValuablesAssets: List<VaultAsset>,
    val otherPhysicalAssets: List<VaultAsset>,
    val liabilities: List<VaultLiability>,
    val nomineesByRecord: Map<Pair<String, Long>, List<VaultNominee>>,
    val missingNomineeActions: List<String>,
    val documentsByGroup: Map<String, List<VaultDocument>>,
    val contacts: List<VaultContact>,
    val trustedContacts: List<VaultTrustedContact>,
    val instructions: List<VaultInstruction>,
    val depositMaturityCalendar: List<CalendarEventRow>,
    val insuranceRenewalCalendar: List<CalendarEventRow>,
    val verificationHistory: List<VerificationHistoryRow>,
    val annualActionPlan: List<AnnualActionPlanRow>,
    val lastBackupDateDisplay: String,
    val lastBackupStatus: String,
    val memberNameLookup: Map<Long, String>,
    val documentById: Map<Long, VaultDocument>,
    val assetAllocationChart: List<ChartSlice>,
    val investmentAllocationChart: List<ChartSlice>,
    val insuranceCoverageChart: List<ChartSlice>,
    val loanDistributionChart: List<ChartSlice>
) {
    fun memberName(id: Long?): String = if (id == null) "Family-Wide" else memberNameLookup[id] ?: "Not provided"
}

/**
 * Pure-JVM data preparation, validation, and financial reconciliation engine for the
 * Family Financial & Legacy Dossier PDF.
 *
 * Guarantees:
 * - Zero masking, hiding, or truncation of stored personal or financial identifiers.
 * - Strict DD-MM-YYYY date validation and formatting (rejecting impossible dates).
 * - Exact Indian currency formatting with consistent two-decimal precision (e.g. ₹1,00,000.00).
 * - Single source of truth: reconciles 100% with [VaultSummaryCalculator] and [ReadinessScoringEngine].
 */
object VaultDossierDataBuilder {

    const val NOT_PROVIDED = "Not provided"
    const val NOT_APPLICABLE = "Not applicable"
    const val NOT_VERIFIED = "Not verified"
    const val REPORT_VERSION = "v2.0 · Encrypted AES-256 Dossier"

    private val RETIREMENT_CATS = setOf("epf", "nps", "ppf", "other retirement")
    private val PROPERTY_TYPES = setOf("Residential Property", "Commercial Property", "Land & Plot")
    private val GOLD_TYPES = setOf("Gold & Jewellery", "Physical Valuables")

    /**
     * Formats currency with consistent 2-decimal Indian grouping (e.g. ₹1,00,000.00, ₹1,25,00,000.00).
     */
    fun formatCurrency(amount: Double, currency: String = "₹"): String {
        val (prefix, intPart, fracPart) = MoneyUtils.formatBigParts(amount, currency)
        return "$prefix$intPart$fracPart"
    }

    /** Formats percentages consistently (e.g. 7.40%, 100%, 50%). */
    fun formatPercent(value: Double, decimals: Int = 2): String {
        if (value.isNaN() || value.isInfinite()) return NOT_PROVIDED
        return if (decimals == 0 || value == value.toLong().toDouble()) {
            "${MoneyUtils.round2(value).toString().removeSuffix(".0")}%"
        } else {
            String.format(Locale.US, "%.${decimals}f%%", value)
        }
    }

    /**
     * Validates a date string strictly and formats as DD-MM-YYYY.
     * Never emits impossible dates such as 2027-17-18.
     */
    fun safeFormatDate(raw: String, emptyFallback: String = NOT_PROVIDED): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return emptyFallback
        val canonical = MoneyUtils.parseDmyToYmd(clean)
        if (canonical != null && MoneyUtils.isValidYmd(canonical)) {
            return MoneyUtils.formatDisplayDate(canonical)
        }
        return if (clean.startsWith("Day ", ignoreCase = true)) {
            clean // e.g. "Day 10 monthly" for synced EMI due day
        } else {
            "Invalid date (verify record)"
        }
    }

    /** Returns validated canonical YYYY-MM-DD or null if blank/invalid. */
    fun validatedYmdOrNull(raw: String): String? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        val canonical = MoneyUtils.parseDmyToYmd(clean)
        return if (canonical != null && MoneyUtils.isValidYmd(canonical)) canonical else null
    }

    /** Returns raw unmasked stored value, or "Not provided" if empty. Never masks or redacts. */
    fun fullValueOrNotProvided(raw: String, fallback: String = ""): String {
        val clean = raw.trim()
        if (clean.isNotEmpty()) return clean
        val fb = fallback.trim()
        if (fb.isNotEmpty()) return fb
        return NOT_PROVIDED
    }

    /** Honest balance label distinguishing verified balance, user-entered, estimate, confirmed zero, or not updated. */
    fun formatBalanceWithHonestSource(
        amount: Double,
        verificationStatus: String,
        isLinkedLive: Boolean,
        currency: String
    ): Pair<String, String> {
        val safeAmt = if (amount.isNaN() || amount.isInfinite()) 0.0 else amount
        val sourceLabel = when {
            isLinkedLive -> "Linked app balance (user-maintained)"
            verificationStatus == VaultVerificationStatus.VERIFIED -> "Verified institution statement"
            verificationStatus == VaultVerificationStatus.NEEDS_REVIEW -> "Requires verification"
            else -> "User-entered estimate"
        }
        if (safeAmt == 0.0) {
            return when {
                isLinkedLive || verificationStatus == VaultVerificationStatus.VERIFIED ->
                    "${formatCurrency(0.0, currency)} (Confirmed zero)" to sourceLabel
                else -> "Balance not updated" to "Not verified — update from statement"
            }
        }
        val tag = when (verificationStatus) {
            VaultVerificationStatus.VERIFIED -> "Verified value"
            VaultVerificationStatus.NEEDS_REVIEW -> "Not verified"
            else -> "Estimated value"
        }
        return "${formatCurrency(safeAmt, currency)} ($tag)" to sourceLabel
    }

    /** Computes exact age in years as of [reportDateYmd], or null if DOB is missing/invalid/future. */
    fun computeAgeYears(dobRaw: String, reportDateYmd: String): Int? {
        val dobYmd = validatedYmdOrNull(dobRaw) ?: return null
        val refYmd = validatedYmdOrNull(reportDateYmd) ?: MoneyUtils.todayYmd()
        if (dobYmd > refYmd) return null
        val dParts = dobYmd.split("-").map { it.toInt() }
        val rParts = refYmd.split("-").map { it.toInt() }
        var age = rParts[0] - dParts[0]
        if (rParts[1] < dParts[1] || (rParts[1] == dParts[1] && rParts[2] < dParts[2])) {
            age--
        }
        return age.coerceAtLeast(0)
    }

    /**
     * Parses free-form or structured `idRefs` without inventing any missing identifiers.
     * Always preserves the complete stored values without masking.
     */
    fun parsePersonalIds(idRefs: String): ParsedPersonalIds {
        val raw = idRefs.trim()
        if (raw.isEmpty()) {
            return ParsedPersonalIds(NOT_PROVIDED, NOT_PROVIDED, NOT_PROVIDED, NOT_PROVIDED)
        }
        val aadhaarMatch = Regex("""(?i)aadhaa?r\s*[:=\-#]?\s*([0-9\s-]{10,20})""").find(raw)
            ?: Regex("""\b(\d{4}[\s-]?\d{4}[\s-]?\d{4})\b""").find(raw)
        val panMatch = Regex("""(?i)pan\s*[:=\-#]?\s*([A-Z0-9]{10})""").find(raw)
            ?: Regex("""\b([A-Z]{5}\d{4}[A-Z])\b""").find(raw)
        val passportMatch = Regex("""(?i)passport\s*[:=\-#]?\s*([A-Z0-9\-/]{6,20})""").find(raw)

        val aadhaar = aadhaarMatch?.groupValues?.get(1)?.trim()?.ifBlank { null } ?: NOT_PROVIDED
        val pan = panMatch?.groupValues?.get(1)?.trim()?.uppercase(Locale.US)?.ifBlank { null } ?: NOT_PROVIDED
        val passport = passportMatch?.groupValues?.get(1)?.trim()?.uppercase(Locale.US)?.ifBlank { null } ?: NOT_PROVIDED

        val matchedAny = aadhaar != NOT_PROVIDED || pan != NOT_PROVIDED || passport != NOT_PROVIDED
        val other = if (!matchedAny) raw else {
            var remainder = raw
            aadhaarMatch?.let { remainder = remainder.replace(it.value, "") }
            panMatch?.let { remainder = remainder.replace(it.value, "") }
            passportMatch?.let { remainder = remainder.replace(it.value, "") }
            remainder.replace(Regex("""[,;|/·\s]+"""), " ").trim().ifBlank { NOT_PROVIDED }
        }
        return ParsedPersonalIds(aadhaar = aadhaar, pan = pan, passport = passport, otherIds = other)
    }

    fun annualizePremium(amount: Double, frequency: String): Double {
        val safe = amount.coerceAtLeast(0.0)
        return when (frequency.trim().lowercase(Locale.US)) {
            "monthly" -> MoneyUtils.round2(safe * 12.0)
            "quarterly" -> MoneyUtils.round2(safe * 4.0)
            "half-yearly", "half yearly", "semi-annual" -> MoneyUtils.round2(safe * 2.0)
            "one-time", "single" -> 0.0
            else -> MoneyUtils.round2(safe) // Yearly default
        }
    }

    fun deriveDefaultFamilyName(members: List<VaultMember>): String {
        val primary = members.firstOrNull { it.relationship.equals("Self", true) } ?: members.firstOrNull()
        val fullName = primary?.fullName?.trim().orEmpty()
        if (fullName.isEmpty()) return "Family Legacy Vault"
        val parts = fullName.split(Regex("""\s+""")).filter { it.isNotBlank() }
        return if (parts.size >= 2) "${parts.last()} Family" else "$fullName Family"
    }

    fun build(
        state: VaultUiState,
        config: VaultPdfConfig,
        nowMillis: Long = System.currentTimeMillis()
    ): VaultDossierData {
        val validReportYmd = validatedYmdOrNull(config.reportDateYmd) ?: MoneyUtils.todayYmd()
        val reportDateDisplay = MoneyUtils.formatDisplayDate(validReportYmd)
        val cur = state.currency.ifBlank { "₹" }

        val memberIds = config.selectedMemberIds
        val members = if (memberIds.isEmpty()) state.members else state.members.filter { it.id in memberIds }
        val memberMap = state.members.associateBy { it.id }
        val memberNameLookup = state.members.associate { it.id to it.fullName }
        val docById = state.documents.associateBy { it.id }

        val allBanks = if (memberIds.isEmpty()) state.bankAccounts else state.bankAccounts.filter { it.memberId in memberIds }
        val investments = if (memberIds.isEmpty()) state.investments else state.investments.filter { it.memberId in memberIds }
        val insurances = if (memberIds.isEmpty()) state.insurances else state.insurances.filter { it.memberId in memberIds }
        val assets = if (memberIds.isEmpty()) state.assets else state.assets.filter { it.memberId in memberIds }
        val liabilities = if (memberIds.isEmpty()) state.liabilities else state.liabilities.filter { it.memberId in memberIds }
        val documents = if (memberIds.isEmpty()) state.documents else state.documents.filter { it.memberId == null || it.memberId in memberIds }
        val contacts = if (memberIds.isEmpty()) state.contacts else state.contacts.filter { it.memberId == null || it.memberId in memberIds }
        val instructions = state.instructions
        val trustedContacts = state.trustedContacts
        val nominees = if (memberIds.isEmpty()) state.nominees else state.nominees.filter { it.memberId in memberIds }

        // Single source of truth: VaultSummaryCalculator & ReadinessScoringEngine
        val summary = VaultSummaryCalculator.computeSummary(
            members = members,
            bankAccounts = allBanks,
            investments = investments,
            insurances = insurances,
            assets = assets,
            liabilities = liabilities,
            documents = documents,
            contacts = contacts,
            selectedMemberId = null,
            nowMillis = nowMillis,
            nominees = nominees
        )

        // Reuse exact in-app readiness score when scope matches; otherwise compute via exact same engine
        val readiness = if (memberIds.isEmpty() && state.selectedMemberId == null) {
            state.readiness
        } else if (memberIds.size == 1 && state.selectedMemberId == memberIds.first()) {
            state.readiness
        } else {
            val reportLog = state.auditLogs.firstOrNull {
                it.action.contains("PDF", true) || it.action.contains("BACKUP", true)
            }
            ReadinessScoringEngine.evaluate(
                members = members,
                bankAccounts = allBanks,
                investments = investments,
                insurances = insurances,
                assets = assets,
                liabilities = liabilities,
                documents = documents,
                contacts = contacts,
                instructions = instructions,
                trustedContacts = trustedContacts,
                nominees = nominees,
                selectedMemberId = if (memberIds.size == 1) memberIds.first() else null,
                reviewIntervals = state.reviewIntervals,
                lastVaultReportAt = reportLog?.timestamp ?: 0L,
                nowMillis = nowMillis
            )
        }

        val bankAccounts = allBanks.filter { !it.accountType.contains("Deposit", ignoreCase = true) }
        val deposits = allBanks.filter { it.accountType.contains("Deposit", ignoreCase = true) }

        val mutualFunds = investments.filter { it.category.equals("Mutual Funds", true) }
        val dematShares = investments.filter {
            it.category.equals("Demat & Shares", true) || it.category.equals("Shares", true)
        }
        val epfAccounts = investments.filter { it.category.equals("EPF", true) }
        val npsAccounts = investments.filter { it.category.equals("NPS", true) }
        val ppfAccounts = investments.filter { it.category.equals("PPF", true) }
        val coreInvIds = (mutualFunds + dematShares + epfAccounts + npsAccounts + ppfAccounts).map { it.id }.toSet()
        val otherInvestments = investments.filter { it.id !in coreInvIds }

        // Separate insurance categories cleanly (never combine life + health into one misleading figure)
        val termInsurances = insurances.filter {
            it.section.equals("Term Life", true) &&
                !it.planType.contains("Whole", true) &&
                !it.planType.contains("Endowment", true)
        }
        val wholeLifeInsurances = insurances.filter {
            (it.section.equals("Term Life", true) && (it.planType.contains("Whole", true) || it.planType.contains("Endowment", true))) ||
                it.section.contains("Whole", true) || it.section.contains("Endowment", true)
        }
        val healthInsurances = insurances.filter { it.section.equals("Health", true) }
        val accidentInsurances = insurances.filter { it.section.contains("Accident", true) }
        val motorInsurances = insurances.filter {
            it.section.contains("Vehicle", true) || it.section.contains("Motor", true)
        }
        val homeInsurances = insurances.filter { it.section.contains("Home", true) }
        val categorizedInsIds = (
            termInsurances + wholeLifeInsurances + healthInsurances +
                accidentInsurances + motorInsurances + homeInsurances
            ).map { it.id }.toSet()
        val otherInsurances = insurances.filter { it.id !in categorizedInsIds }

        val realEstateAssets = assets.filter { it.assetType in PROPERTY_TYPES }
        val vehicleAssets = assets.filter { it.assetType.equals("Vehicle", true) }
        val goldAndValuablesAssets = assets.filter { it.assetType in GOLD_TYPES }
        val categorizedAssetIds = (realEstateAssets + vehicleAssets + goldAndValuablesAssets).map { it.id }.toSet()
        val otherPhysicalAssets = assets.filter { it.id !in categorizedAssetIds }

        // Compute Executive Metrics (strictly reconciled with VaultSummaryCalculator)
        val financialAssetsOnly = MoneyUtils.addMoney(summary.totalBankDeposits, summary.totalInvestments)
        val physicalAssetsOnly = summary.totalPhysicalAssets
        val totalRecordedAssets = summary.totalFinancialAssets // bank + inv + physical
        val totalLiabilities = summary.totalLiabilities
        val netRecordedPosition = MoneyUtils.subMoney(totalRecordedAssets, totalLiabilities)

        val termCover = termInsurances.fold(0.0) { acc, i -> MoneyUtils.addMoney(acc, i.sumAssured.coerceAtLeast(0.0)) }
        val wholeLifeCover = wholeLifeInsurances.fold(0.0) { acc, i -> MoneyUtils.addMoney(acc, i.sumAssured.coerceAtLeast(0.0)) }
        val lifeCover = MoneyUtils.addMoney(termCover, wholeLifeCover)
        val healthCover = healthInsurances.fold(0.0) { acc, i -> MoneyUtils.addMoney(acc, i.sumAssured.coerceAtLeast(0.0)) }
        val accidentCover = accidentInsurances.fold(0.0) { acc, i -> MoneyUtils.addMoney(acc, i.sumAssured.coerceAtLeast(0.0)) }
        val motorCover = motorInsurances.fold(0.0) { acc, i -> MoneyUtils.addMoney(acc, i.sumAssured.coerceAtLeast(0.0)) }
        val homeCover = homeInsurances.fold(0.0) { acc, i -> MoneyUtils.addMoney(acc, i.sumAssured.coerceAtLeast(0.0)) }
        val otherCover = otherInsurances.fold(0.0) { acc, i -> MoneyUtils.addMoney(acc, i.sumAssured.coerceAtLeast(0.0)) }

        val annualPrem = insurances.fold(0.0) { acc, i ->
            MoneyUtils.addMoney(acc, annualizePremium(i.premiumAmount, i.premiumFrequency))
        }
        val monthlyPrem = MoneyUtils.round2(annualPrem / 12.0)
        val retirementCorpus = investments
            .filter { it.category.lowercase(Locale.US) in RETIREMENT_CATS }
            .fold(0.0) { acc, inv -> MoneyUtils.addMoney(acc, inv.approxValue.coerceAtLeast(0.0)) }
        val monthlyEmi = liabilities.fold(0.0) { acc, l -> MoneyUtils.addMoney(acc, l.emi.coerceAtLeast(0.0)) }

        val nomineesByRecord = nominees.groupBy { it.recordType to it.recordId }
        val activeDedicatedNomineesCount = nominees.count {
            it.status != VaultNomineeStatus.NOT_APPLICABLE && it.fullName.isNotBlank()
        }
        val legacyOnlyNomineesCount = summary.nomineeItems.count { item ->
            item.nominees.isEmpty() && item.hasNominee && item.nomineeStatus != VaultNomineeStatus.NOT_APPLICABLE
        }
        val totalNomineesRecorded = activeDedicatedNomineesCount + legacyOnlyNomineesCount

        val docsCat = readiness.categories.firstOrNull { it.category == ReadinessCategoryKey.DOCUMENTS }
        val missingDocCount = docsCat?.missingItemsCount ?: 0

        val metrics = DossierExecutiveMetrics(
            financialAssetsTotal = financialAssetsOnly,
            physicalAssetsTotal = physicalAssetsOnly,
            totalRecordedAssets = totalRecordedAssets,
            totalLiabilities = totalLiabilities,
            netRecordedPosition = netRecordedPosition,
            verifiedAssetsTotal = summary.verifiedAssetsTotal,
            estimatedAssetsTotal = summary.estimatedAssetsTotal,
            lifeCoverTotal = lifeCover,
            termLifeCover = termCover,
            wholeLifeCover = wholeLifeCover,
            healthCoverTotal = healthCover,
            accidentCoverTotal = accidentCover,
            motorCoverTotal = motorCover,
            homeInsuranceCoverTotal = homeCover,
            otherCoverTotal = otherCover,
            annualPremiumCommitment = annualPrem,
            monthlyEquivalentPremium = monthlyPrem,
            totalInvestments = summary.totalInvestments,
            totalRetirementCorpus = retirementCorpus,
            totalMonthlyEmi = monthlyEmi,
            totalFamilyMembers = members.size,
            totalBankAccounts = allBanks.size,
            totalPolicies = insurances.size,
            totalNomineesRecorded = totalNomineesRecorded,
            missingNomineeCount = summary.missingNomineeCount,
            missingDocumentCount = missingDocCount,
            recordsRequiringVerification = summary.recordsNeedingVerificationCount,
            hasBankRecords = allBanks.isNotEmpty(),
            hasInvestmentRecords = investments.isNotEmpty(),
            hasPhysicalAssetRecords = assets.isNotEmpty(),
            hasLiabilityRecords = liabilities.isNotEmpty(),
            hasInsuranceRecords = insurances.isNotEmpty()
        )

        // Detailed member profiles with financial relationships & minor guardian lookup
        val memberRows = members.map { m ->
            val age = computeAgeYears(m.dateOfBirth, validReportYmd)
            val isMinor = age != null && age < 18
            val mBanks = allBanks.filter { it.memberId == m.id }
            val mIns = insurances.filter { it.memberId == m.id }
            val mInv = investments.filter { it.memberId == m.id }
            val mLoans = liabilities.filter { it.memberId == m.id }
            val nominatedOn = nominees.filter {
                it.status != VaultNomineeStatus.NOT_APPLICABLE &&
                    it.fullName.equals(m.fullName, ignoreCase = true)
            }
            val minorGuardians = nominatedOn
                .filter { it.isMinor && it.guardianName.isNotBlank() }
                .map { "${it.guardianName} (${it.guardianRelationship.ifBlank { "Guardian" }})${if (it.guardianContact.isNotBlank()) " · ${it.guardianContact}" else ""}" }
                .distinct()
            val guardianInfo = when {
                !isMinor -> NOT_APPLICABLE
                minorGuardians.isNotEmpty() -> minorGuardians.joinToString("; ")
                m.emergencyContact.isNotBlank() -> "Emergency / Parent contact: ${m.emergencyContact}"
                else -> NOT_PROVIDED
            }
            val nomRoles = buildList {
                if (nominatedOn.isNotEmpty()) {
                    add("Named nominee on ${nominatedOn.size} record(s)")
                }
                val ownMissing = summary.nomineeItems.count {
                    it.memberId == m.id && !it.hasNominee && it.nomineeStatus != VaultNomineeStatus.NOT_APPLICABLE
                }
                if (ownMissing > 0) add("$ownMissing own account(s) missing nominee")
            }.joinToString(" · ").ifBlank { "No linked nominee records yet" }

            MemberProfileDossierRow(
                member = m,
                dobDisplay = safeFormatDate(m.dateOfBirth),
                ageLabel = age?.let { "$it years" } ?: NOT_PROVIDED,
                ids = parsePersonalIds(m.idRefs),
                isMinor = isMinor,
                guardianInfo = guardianInfo,
                bankCount = mBanks.size,
                bankSummary = if (mBanks.isEmpty()) "None recorded"
                else mBanks.joinToString(", ") { "${it.bankName} (${it.accountType})" },
                insuranceCount = mIns.size,
                insuranceSummary = if (mIns.isEmpty()) "None recorded"
                else mIns.joinToString(", ") { "${it.insurer} (${it.section})" },
                investmentCount = mInv.size,
                investmentSummary = if (mInv.isEmpty()) "None recorded"
                else mInv.joinToString(", ") { "${it.institutionName} (${it.category})" },
                loanCount = mLoans.size,
                nomineeRolesSummary = nomRoles,
                verificationLabel = verificationDisplayLabel(m.verificationStatus, m.lastVerifiedAt)
            )
        }

        // Deposit Maturity Calendar
        val depositMaturityCalendar = buildList {
            deposits.forEach { dep ->
                val ymd = validatedYmdOrNull(dep.maturityDate)
                val days = ymd?.let { VaultSummaryCalculator.daysUntilYmd(it, nowMillis) }
                add(
                    CalendarEventRow(
                        eventDateYmd = ymd ?: "9999-99-99",
                        eventDateDisplay = safeFormatDate(dep.maturityDate),
                        category = dep.accountType,
                        title = "${dep.bankName} — ${fullValueOrNotProvided(dep.accountNumber, dep.maskedAccountNumber)}",
                        holder = dep.accountHolder.ifBlank { memberMap[dep.memberId]?.fullName ?: NOT_PROVIDED },
                        amountDisplay = formatCurrency(
                            when {
                                dep.maturityAmount > 0.0 -> dep.maturityAmount
                                dep.approxBalance > 0.0 -> dep.approxBalance
                                else -> dep.investmentAmount
                            },
                            cur
                        ),
                        statusLabel = maturityStatusText(days),
                        isOverdue = days != null && days < 0,
                        isUpcomingSoon = days != null && days in 0..45
                    )
                )
            }
            investments.filter { it.maturityDate.isNotBlank() }.forEach { inv ->
                val ymd = validatedYmdOrNull(inv.maturityDate)
                val days = ymd?.let { VaultSummaryCalculator.daysUntilYmd(it, nowMillis) }
                add(
                    CalendarEventRow(
                        eventDateYmd = ymd ?: "9999-99-99",
                        eventDateDisplay = safeFormatDate(inv.maturityDate),
                        category = inv.category,
                        title = "${inv.institutionName}${if (inv.schemeOrPortfolioName.isNotBlank()) " · ${inv.schemeOrPortfolioName}" else ""}",
                        holder = inv.holderName.ifBlank { memberMap[inv.memberId]?.fullName ?: NOT_PROVIDED },
                        amountDisplay = formatCurrency(inv.approxValue, cur),
                        statusLabel = maturityStatusText(days),
                        isOverdue = days != null && days < 0,
                        isUpcomingSoon = days != null && days in 0..60
                    )
                )
            }
        }.sortedBy { it.eventDateYmd }

        // Insurance Renewal & Expiry Calendar
        val insuranceRenewalCalendar = buildList {
            insurances.forEach { ins ->
                val holder = ins.policyholder.ifBlank { memberMap[ins.memberId]?.fullName ?: NOT_PROVIDED }
                val dueYmd = validatedYmdOrNull(ins.nextPremiumDueDate)
                if (dueYmd != null) {
                    val days = VaultSummaryCalculator.daysUntilYmd(dueYmd, nowMillis)
                    add(
                        CalendarEventRow(
                            eventDateYmd = dueYmd,
                            eventDateDisplay = MoneyUtils.formatDisplayDate(dueYmd),
                            category = "Premium Due",
                            title = "${ins.insurer} (${ins.section}) · ${fullValueOrNotProvided(ins.policyNumber, ins.maskedPolicyNumber)}",
                            holder = holder,
                            amountDisplay = "${formatCurrency(ins.premiumAmount, cur)} / ${ins.premiumFrequency}",
                            statusLabel = renewalStatusText(days, "Due"),
                            isOverdue = days != null && days < 0,
                            isUpcomingSoon = days != null && days in 0..45
                        )
                    )
                }
                val expYmd = validatedYmdOrNull(ins.policyExpiryDate)
                if (expYmd != null) {
                    val days = VaultSummaryCalculator.daysUntilYmd(expYmd, nowMillis)
                    add(
                        CalendarEventRow(
                            eventDateYmd = expYmd,
                            eventDateDisplay = MoneyUtils.formatDisplayDate(expYmd),
                            category = "Policy Expiry",
                            title = "${ins.insurer} (${ins.section}) · ${fullValueOrNotProvided(ins.policyNumber, ins.maskedPolicyNumber)}",
                            holder = holder,
                            amountDisplay = formatCurrency(ins.sumAssured, cur),
                            statusLabel = renewalStatusText(days, "Expires"),
                            isOverdue = days != null && days < 0,
                            isUpcomingSoon = days != null && days in 0..60
                        )
                    )
                }
            }
        }.sortedBy { it.eventDateYmd }

        // Missing & Unverified Nominee Action List
        val missingNomineeActions = buildList {
            summary.nomineeItems.forEach { item ->
                when (item.nomineeStatus) {
                    VaultNomineeStatus.MISSING ->
                        add("Add nominee to ${item.recordTitle} (${item.recordType} · ${item.memberName}).")
                    VaultNomineeStatus.INCOMPLETE ->
                        add("Complete nominee details / 100% allocation for ${item.recordTitle} (currently ${item.totalAllocationPercent.toInt()}%).")
                    VaultNomineeStatus.VERIFICATION_REQUIRED ->
                        add("Verify nominee details with ${item.institution.ifBlank { item.recordTitle }} for ${item.recordTitle}.")
                    else -> if (item.isOutdated) {
                        add("Re-verify outdated nominee record for ${item.recordTitle} (last verified ${safeFormatDate(item.nomineeVerifiedDate, NOT_VERIFIED)}).")
                    }
                }
            }
        }

        // Document Inventory grouped into the 5 canonical categories
        val documentsByGroup = linkedMapOf<String, MutableList<VaultDocument>>(
            "Personal Documents" to mutableListOf(),
            "Financial Documents" to mutableListOf(),
            "Insurance Documents" to mutableListOf(),
            "Property Documents" to mutableListOf(),
            "Legal Documents" to mutableListOf()
        )
        documents.forEach { d ->
            val grp = classifyDocumentGroup(d.category)
            documentsByGroup.getOrPut(grp) { mutableListOf() }.add(d)
        }

        // Financial Verification History across all major records
        val verificationHistory = buildVerificationHistory(
            banks = allBanks,
            investments = investments,
            insurances = insurances,
            assets = assets,
            liabilities = liabilities,
            documents = documents,
            memberNameLookup = memberNameLookup,
            nowMillis = nowMillis
        )

        // Annual Verification & Action Plan (10 core areas)
        val primaryOwner = members.firstOrNull { it.relationship.equals("Self", true) }?.fullName
            ?: members.firstOrNull()?.fullName ?: "Primary Record Holder"
        val backupAudit = state.auditLogs.firstOrNull {
            it.action.contains("BACKUP", true) || it.summary.contains("backup", true)
        }
        val annualActionPlan = buildAnnualActionPlan(
            banks = allBanks,
            investments = investments,
            insurances = insurances,
            assets = assets,
            liabilities = liabilities,
            documents = documents,
            contacts = contacts,
            instructions = instructions,
            summary = summary,
            lastBackupTimestamp = backupAudit?.timestamp ?: 0L,
            primaryOwner = primaryOwner,
            nowMillis = nowMillis
        )

        // Charts Data
        val assetAllocationChart = listOf(
            ChartSlice("Bank & Deposits", summary.totalBankDeposits, formatCurrency(summary.totalBankDeposits, cur), "#0F233F"),
            ChartSlice("Investments & Retirement", summary.totalInvestments, formatCurrency(summary.totalInvestments, cur), "#B86B35"),
            ChartSlice("Property & Physical Assets", summary.totalPhysicalAssets, formatCurrency(summary.totalPhysicalAssets, cur), "#2D6A4F")
        ).filter { it.value > 0.0 }

        val investmentAllocationChart = buildList {
            fun addCat(label: String, list: List<VaultInvestment>, hex: String) {
                val sum = list.fold(0.0) { acc, i -> MoneyUtils.addMoney(acc, i.approxValue.coerceAtLeast(0.0)) }
                if (sum > 0.0) add(ChartSlice(label, sum, formatCurrency(sum, cur), hex))
            }
            addCat("Mutual Funds", mutualFunds, "#0F233F")
            addCat("Demat & Shares", dematShares, "#1E4E79")
            addCat("EPF", epfAccounts, "#B86B35")
            addCat("NPS", npsAccounts, "#2D6A4F")
            addCat("PPF", ppfAccounts, "#6D4C41")
            addCat("Other Investments", otherInvestments, "#64748B")
        }

        val insuranceCoverageChart = buildList {
            if (lifeCover > 0.0) add(ChartSlice("Life Cover (Term / Endowment)", lifeCover, formatCurrency(lifeCover, cur), "#0F233F"))
            if (healthCover > 0.0) add(ChartSlice("Health Insurance", healthCover, formatCurrency(healthCover, cur), "#0F766E"))
            if (accidentCover > 0.0) add(ChartSlice("Personal Accident", accidentCover, formatCurrency(accidentCover, cur), "#B86B35"))
            if (motorCover > 0.0) add(ChartSlice("Motor / Vehicle", motorCover, formatCurrency(motorCover, cur), "#475569"))
            val homeAndOther = MoneyUtils.addMoney(homeCover, otherCover)
            if (homeAndOther > 0.0) add(ChartSlice("Home & Other Cover", homeAndOther, formatCurrency(homeAndOther, cur), "#7C3AED"))
        }

        val loanDistributionChart = liabilities
            .filter { it.outstandingPrincipal > 0.0 }
            .sortedByDescending { it.outstandingPrincipal }
            .take(8)
            .mapIndexed { idx, l ->
                val palette = listOf("#991B1B", "#B86B35", "#0F233F", "#B45309", "#475569", "#7C2D12", "#1E3A5F", "#64748B")
                ChartSlice(
                    label = "${l.lender} (${l.liabilityType})",
                    value = l.outstandingPrincipal,
                    valueFormatted = formatCurrency(l.outstandingPrincipal, cur),
                    colorHex = palette[idx % palette.size]
                )
            }

        val familyName = config.familyName.trim().ifBlank { deriveDefaultFamilyName(members) }
        val preparedFor = when {
            members.isEmpty() -> "Authorised Family Members"
            memberIds.size == 1 -> members.first().fullName
            memberIds.isEmpty() -> "$familyName (${members.size} member${if (members.size == 1) "" else "s"})"
            else -> members.joinToString(", ") { it.fullName }
        }

        val lastBackupDisplay = if (backupAudit != null && backupAudit.timestamp > 0L) {
            MoneyUtils.formatTimestampDmy(backupAudit.timestamp)
        } else "Not recorded"
        val lastBackupStatus = if (backupAudit != null && backupAudit.timestamp > 0L) {
            "Encrypted backup recorded on $lastBackupDisplay"
        } else "No encrypted Vault backup logged yet — create one from Security & Backup"

        return VaultDossierData(
            config = config,
            reportTitle = config.resolvedTitle,
            familyName = familyName,
            preparedFor = preparedFor,
            reportDateYmd = validReportYmd,
            reportDateDisplay = reportDateDisplay,
            reportVersion = REPORT_VERSION,
            confidentialityLabel = "STRICTLY CONFIDENTIAL · AUTHORISED FAMILY USE ONLY",
            currency = cur,
            summary = summary,
            readiness = readiness,
            metrics = metrics,
            members = memberRows,
            bankAccounts = bankAccounts,
            deposits = deposits,
            mutualFunds = mutualFunds,
            dematShares = dematShares,
            epfAccounts = epfAccounts,
            npsAccounts = npsAccounts,
            ppfAccounts = ppfAccounts,
            otherInvestments = otherInvestments,
            termInsurances = termInsurances,
            wholeLifeInsurances = wholeLifeInsurances,
            healthInsurances = healthInsurances,
            accidentInsurances = accidentInsurances,
            motorInsurances = motorInsurances,
            homeInsurances = homeInsurances,
            otherInsurances = otherInsurances,
            allInsurances = insurances,
            realEstateAssets = realEstateAssets,
            vehicleAssets = vehicleAssets,
            goldAndValuablesAssets = goldAndValuablesAssets,
            otherPhysicalAssets = otherPhysicalAssets,
            liabilities = liabilities,
            nomineesByRecord = nomineesByRecord,
            missingNomineeActions = missingNomineeActions,
            documentsByGroup = documentsByGroup,
            contacts = contacts,
            trustedContacts = trustedContacts,
            instructions = instructions,
            depositMaturityCalendar = depositMaturityCalendar,
            insuranceRenewalCalendar = insuranceRenewalCalendar,
            verificationHistory = verificationHistory,
            annualActionPlan = annualActionPlan,
            lastBackupDateDisplay = lastBackupDisplay,
            lastBackupStatus = lastBackupStatus,
            memberNameLookup = memberNameLookup,
            documentById = docById,
            assetAllocationChart = assetAllocationChart,
            investmentAllocationChart = investmentAllocationChart,
            insuranceCoverageChart = insuranceCoverageChart,
            loanDistributionChart = loanDistributionChart
        )
    }

    private fun maturityStatusText(days: Int?): String = when {
        days == null -> "Date not provided"
        days < 0 -> "Matured ${-days} days ago"
        days == 0 -> "Matures today"
        days <= 45 -> "Upcoming ($days days)"
        else -> "In $days days"
    }

    private fun renewalStatusText(days: Int?, verb: String): String = when {
        days == null -> "Date not provided"
        days < 0 -> "OVERDUE by ${-days} days"
        days == 0 -> "$verb today"
        days <= 30 -> "UPCOMING ($days days)"
        else -> "$verb in $days days"
    }

    fun verificationDisplayLabel(status: String, lastVerifiedAt: Long): String {
        val dateStr = if (lastVerifiedAt > 0L) MoneyUtils.formatTimestampDmy(lastVerifiedAt) else NOT_VERIFIED
        return when (status) {
            VaultVerificationStatus.VERIFIED -> "Verified ($dateStr)"
            VaultVerificationStatus.NEEDS_REVIEW -> "Not verified · Review required"
            VaultVerificationStatus.OUTDATED -> "Outdated ($dateStr)"
            VaultVerificationStatus.NOT_APPLICABLE -> NOT_APPLICABLE
            else -> "User-entered estimate ($dateStr)"
        }
    }

    private fun classifyDocumentGroup(category: String): String = when (category.trim().lowercase(Locale.US)) {
        "aadhaar", "pan", "passport", "birth certificate", "marriage certificate", "driving licence", "voter id" ->
            "Personal Documents"
        "bank statement", "investment statement", "nps statement", "epf document", "fd certificate", "ppf passbook", "tax return" ->
            "Financial Documents"
        "insurance policy", "premium receipt", "claim document" ->
            "Insurance Documents"
        "property registry", "sale deed", "mutation", "loan document", "mortgage document" ->
            "Property Documents"
        else -> "Legal Documents"
    }

    private fun buildVerificationHistory(
        banks: List<VaultBankAccount>,
        investments: List<VaultInvestment>,
        insurances: List<VaultInsurance>,
        assets: List<VaultAsset>,
        liabilities: List<VaultLiability>,
        documents: List<VaultDocument>,
        memberNameLookup: Map<Long, String>,
        nowMillis: Long
    ): List<VerificationHistoryRow> {
        val staleMs = 180L * 24L * 60L * 60L * 1000L
        fun makeRow(
            type: String,
            institution: String,
            memberId: Long?,
            updatedAt: Long,
            verifiedAt: Long,
            status: String,
            hasLinkedDoc: Boolean
        ): VerificationHistoryRow {
            val isStale = verifiedAt in 1L until (nowMillis - staleMs)
            val method = when {
                status == VaultVerificationStatus.VERIFIED && hasLinkedDoc -> "Verified against document"
                status == VaultVerificationStatus.VERIFIED -> "User confirmed"
                status == VaultVerificationStatus.NEEDS_REVIEW -> "Not verified"
                else -> "Manually entered"
            }
            val source = when {
                status == VaultVerificationStatus.VERIFIED && hasLinkedDoc -> "Supporting document attached in Vault"
                status == VaultVerificationStatus.VERIFIED -> "Self-confirmed by record holder"
                else -> "Manual entry (unverified against institution)"
            }
            val stLabel = when {
                status == VaultVerificationStatus.NEEDS_REVIEW -> "Not verified"
                isStale -> "Outdated information"
                status == VaultVerificationStatus.VERIFIED -> "Verified"
                else -> "Manually entered"
            }
            return VerificationHistoryRow(
                recordType = type,
                institution = institution.ifBlank { NOT_PROVIDED },
                owner = memberId?.let { memberNameLookup[it] } ?: "Family-Wide",
                lastUpdatedDisplay = if (updatedAt > 0L) MoneyUtils.formatTimestampDmy(updatedAt) else NOT_PROVIDED,
                lastVerifiedDisplay = if (verifiedAt > 0L && status == VaultVerificationStatus.VERIFIED) {
                    MoneyUtils.formatTimestampDmy(verifiedAt)
                } else NOT_VERIFIED,
                verificationMethod = method,
                verificationSource = source,
                verificationStatus = stLabel
            )
        }

        return buildList {
            banks.forEach { add(makeRow("Bank (${it.accountType})", it.bankName, it.memberId, it.updatedAt, it.lastVerifiedAt, it.verificationStatus, it.documentId != null)) }
            investments.forEach { add(makeRow("Investment (${it.category})", it.institutionName, it.memberId, it.updatedAt, it.lastVerifiedAt, it.verificationStatus, it.documentId != null)) }
            insurances.forEach { add(makeRow("Insurance (${it.section})", it.insurer, it.memberId, it.updatedAt, it.lastVerifiedAt, it.verificationStatus, it.documentId != null)) }
            assets.forEach { add(makeRow("Asset (${it.assetType})", it.description, it.memberId, it.updatedAt, it.lastVerifiedAt, it.verificationStatus, it.documentId != null)) }
            liabilities.forEach { add(makeRow("Liability (${it.liabilityType})", it.lender, it.memberId, it.updatedAt, it.lastVerifiedAt, it.verificationStatus, it.documentId != null)) }
            documents.forEach { add(makeRow("Document (${it.category})", it.title, it.memberId, it.updatedAt, it.lastVerifiedAt, it.verificationStatus, it.internalFileName.isNotBlank())) }
        }
    }

    private fun buildAnnualActionPlan(
        banks: List<VaultBankAccount>,
        investments: List<VaultInvestment>,
        insurances: List<VaultInsurance>,
        assets: List<VaultAsset>,
        liabilities: List<VaultLiability>,
        documents: List<VaultDocument>,
        contacts: List<VaultContact>,
        instructions: List<VaultInstruction>,
        summary: VaultDashboardSummary,
        lastBackupTimestamp: Long,
        primaryOwner: String,
        nowMillis: Long
    ): List<AnnualActionPlanRow> {
        fun latestDate(list: List<Long>): String {
            val maxTs = list.maxOrNull() ?: 0L
            return if (maxTs > 0L) MoneyUtils.formatTimestampDmy(maxTs) else NOT_VERIFIED
        }
        val nextReviewYmd = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            add(Calendar.MONTH, 6)
        }.let { c -> MoneyUtils.formatDisplayDate(MoneyUtils.formatYmd(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))) }

        val overdueRenewals = summary.upcomingRenewals.count { (it.daysRemaining ?: 1) < 0 }

        return listOf(
            AnnualActionPlanRow(
                item = "Bank balance verification",
                currentStatus = when {
                    banks.isEmpty() -> "Pending"
                    banks.all { it.verificationStatus == VaultVerificationStatus.VERIFIED } -> "Completed"
                    else -> "Requires verification"
                },
                priority = if (banks.any { it.verificationStatus != VaultVerificationStatus.VERIFIED }) "High" else "Medium",
                responsibleMember = primaryOwner,
                recommendedAction = "Reconcile all bank & FD balances against latest institution statements",
                dueDateDisplay = nextReviewYmd,
                completionDateDisplay = if (banks.isNotEmpty() && banks.all { it.verificationStatus == VaultVerificationStatus.VERIFIED }) latestDate(banks.map { it.lastVerifiedAt }) else "Pending",
                lastVerifiedDisplay = latestDate(banks.map { it.lastVerifiedAt })
            ),
            AnnualActionPlanRow(
                item = "Investment valuation updates",
                currentStatus = when {
                    investments.isEmpty() -> "Pending"
                    investments.all { it.verificationStatus == VaultVerificationStatus.VERIFIED } -> "Completed"
                    else -> "Requires verification"
                },
                priority = "Medium",
                responsibleMember = primaryOwner,
                recommendedAction = "Update MF CAS, Demat holdings, EPF passbook, NPS & PPF balances",
                dueDateDisplay = nextReviewYmd,
                completionDateDisplay = if (investments.isNotEmpty() && investments.all { it.verificationStatus == VaultVerificationStatus.VERIFIED }) latestDate(investments.map { it.lastVerifiedAt }) else "Pending",
                lastVerifiedDisplay = latestDate(investments.map { it.lastVerifiedAt })
            ),
            AnnualActionPlanRow(
                item = "Insurance renewal review",
                currentStatus = when {
                    insurances.isEmpty() -> "Pending"
                    overdueRenewals > 0 -> "Overdue"
                    summary.upcomingRenewals.isNotEmpty() -> "Pending"
                    else -> "Completed"
                },
                priority = if (overdueRenewals > 0 || insurances.isEmpty()) "Critical" else "High",
                responsibleMember = primaryOwner,
                recommendedAction = "Verify active policy coverage, auto-debit renewal dates, and claim helplines",
                dueDateDisplay = summary.upcomingRenewals.firstOrNull()?.dateYmd?.let { safeFormatDate(it, nextReviewYmd) } ?: nextReviewYmd,
                completionDateDisplay = if (insurances.isNotEmpty() && overdueRenewals == 0) latestDate(insurances.map { it.lastVerifiedAt }) else "Pending",
                lastVerifiedDisplay = latestDate(insurances.map { it.lastVerifiedAt })
            ),
            AnnualActionPlanRow(
                item = "Nominee verification",
                currentStatus = when {
                    summary.nomineeItems.isEmpty() -> "Not applicable"
                    summary.missingNomineeCount > 0 -> "Overdue"
                    summary.outdatedNomineeCount > 0 -> "Requires verification"
                    else -> "Completed"
                },
                priority = if (summary.missingNomineeCount > 0) "Critical" else "High",
                responsibleMember = primaryOwner,
                recommendedAction = if (summary.missingNomineeCount > 0) "Register nominees on ${summary.missingNomineeCount} un-nominated account(s) / policy(s)"
                else "Confirm 100% nominee allocations with institutions annually",
                dueDateDisplay = nextReviewYmd,
                completionDateDisplay = if (summary.missingNomineeCount == 0 && summary.nomineeItems.isNotEmpty()) MoneyUtils.formatTimestampDmy(nowMillis) else "Pending",
                lastVerifiedDisplay = summary.nomineeItems.mapNotNull { validatedYmdOrNull(it.nomineeVerifiedDate) }.maxOrNull()?.let { MoneyUtils.formatDisplayDate(it) } ?: NOT_VERIFIED
            ),
            AnnualActionPlanRow(
                item = "Loan balance verification",
                currentStatus = when {
                    liabilities.isEmpty() -> "Not applicable"
                    liabilities.all { it.verificationStatus == VaultVerificationStatus.VERIFIED } -> "Completed"
                    else -> "Requires verification"
                },
                priority = if (liabilities.isNotEmpty()) "High" else "Low",
                responsibleMember = primaryOwner,
                recommendedAction = "Verify outstanding principal, EMI auto-debit, linked insurance, and closure contacts",
                dueDateDisplay = nextReviewYmd,
                completionDateDisplay = if (liabilities.isNotEmpty() && liabilities.all { it.verificationStatus == VaultVerificationStatus.VERIFIED }) latestDate(liabilities.map { it.lastVerifiedAt }) else "Pending",
                lastVerifiedDisplay = latestDate(liabilities.map { it.lastVerifiedAt })
            ),
            AnnualActionPlanRow(
                item = "Document availability",
                currentStatus = if (documents.isNotEmpty()) "Completed" else "Pending",
                priority = if (documents.isEmpty()) "Critical" else "Medium",
                responsibleMember = primaryOwner,
                recommendedAction = "Confirm physical storage locations for Aadhaar, PAN, Passport, Registry, Policies & Will",
                dueDateDisplay = nextReviewYmd,
                completionDateDisplay = if (documents.isNotEmpty()) latestDate(documents.map { it.updatedAt }) else "Pending",
                lastVerifiedDisplay = latestDate(documents.map { it.lastVerifiedAt })
            ),
            AnnualActionPlanRow(
                item = "Family contact updates",
                currentStatus = if (contacts.isNotEmpty()) "Completed" else "Pending",
                priority = if (contacts.isEmpty()) "Critical" else "Medium",
                responsibleMember = primaryOwner,
                recommendedAction = "Verify mobile numbers & emails for trusted family, CA, lawyer, banker & insurer agent",
                dueDateDisplay = nextReviewYmd,
                completionDateDisplay = if (contacts.isNotEmpty()) latestDate(contacts.map { it.updatedAt }) else "Pending",
                lastVerifiedDisplay = latestDate(contacts.map { it.lastVerifiedAt })
            ),
            AnnualActionPlanRow(
                item = "Property information",
                currentStatus = when {
                    assets.isEmpty() -> "Not applicable"
                    assets.all { it.verificationStatus == VaultVerificationStatus.VERIFIED } -> "Completed"
                    else -> "Requires verification"
                },
                priority = "Medium",
                responsibleMember = primaryOwner,
                recommendedAction = "Review property registry, mutation, vehicle insurance/PUC, and locker/valuables inventory",
                dueDateDisplay = nextReviewYmd,
                completionDateDisplay = if (assets.isNotEmpty() && assets.all { it.verificationStatus == VaultVerificationStatus.VERIFIED }) latestDate(assets.map { it.lastVerifiedAt }) else "Pending",
                lastVerifiedDisplay = latestDate(assets.map { it.lastVerifiedAt })
            ),
            AnnualActionPlanRow(
                item = "Emergency instructions",
                currentStatus = if (instructions.isNotEmpty()) "Completed" else "Pending",
                priority = if (instructions.isEmpty()) "High" else "Medium",
                responsibleMember = primaryOwner,
                recommendedAction = "Ensure emergency action steps, Will location, and recurring family responsibilities are clear",
                dueDateDisplay = nextReviewYmd,
                completionDateDisplay = if (instructions.isNotEmpty()) latestDate(instructions.map { it.updatedAt }) else "Pending",
                lastVerifiedDisplay = latestDate(instructions.map { it.lastVerifiedAt })
            ),
            AnnualActionPlanRow(
                item = "Encrypted backup verification",
                currentStatus = if (lastBackupTimestamp > 0L) "Completed" else "Pending",
                priority = if (lastBackupTimestamp == 0L) "Critical" else "High",
                responsibleMember = primaryOwner,
                recommendedAction = "Export an encrypted Vault backup & AES-256 password-protected PDF; test restore periodically",
                dueDateDisplay = nextReviewYmd,
                completionDateDisplay = if (lastBackupTimestamp > 0L) MoneyUtils.formatTimestampDmy(lastBackupTimestamp) else "Pending",
                lastVerifiedDisplay = if (lastBackupTimestamp > 0L) MoneyUtils.formatTimestampDmy(lastBackupTimestamp) else NOT_VERIFIED
            )
        ).sortedBy {
            when (it.priority) {
                "Critical" -> 0
                "High" -> 1
                "Medium" -> 2
                else -> 3
            }
        }
    }
}
