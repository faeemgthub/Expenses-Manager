package com.example.vault.domain

import com.example.domain.MoneyUtils
import com.example.vault.data.*
import com.example.vault.ui.VaultSection
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

enum class ReadinessCategoryKey(
    val title: String,
    val shortTitle: String,
    val weight: Int,
    val targetSection: VaultSection
) {
    FAMILY_INFO("Family Information", "Family Info", 10, VaultSection.MEMBERS),
    BANK_ACCOUNTS("Bank Accounts & Deposits", "Bank Accounts", 10, VaultSection.BANKS),
    INVESTMENTS("Investments & Retirement", "Investments", 15, VaultSection.INVESTMENTS),
    INSURANCE("Insurance Protection Records", "Insurance", 15, VaultSection.INSURANCE),
    PROPERTY_ASSETS("Property & Physical Assets", "Property", 10, VaultSection.ASSETS),
    LOANS_LIABILITIES("Loans & Liabilities", "Loans", 10, VaultSection.LIABILITIES),
    NOMINEES("Nominee & Beneficiary Readiness", "Nominees", 10, VaultSection.NOMINEES),
    DOCUMENTS("Important Documents & Legal Records", "Documents", 10, VaultSection.DOCUMENTS),
    EMERGENCY_PREP("Emergency Preparedness", "Emergency Prep", 10, VaultSection.INSTRUCTIONS)
}

enum class ReadinessClassification(val label: String, val hexColor: Long) {
    EXCELLENT("Excellent preparation", 0xFF36C98BL),
    WELL_PREPARED("Well prepared", 0xFF14B8A6L),
    NEEDS_IMPROVEMENT("Needs improvement", 0xFFF59E0BL),
    INCOMPLETE("Incomplete preparation", 0xFFF97316L),
    CRITICAL("Critical information missing", 0xFFF07878L);

    companion object {
        fun fromScore(score: Int): ReadinessClassification = when {
            score >= 90 -> EXCELLENT
            score >= 75 -> WELL_PREPARED
            score >= 60 -> NEEDS_IMPROVEMENT
            score >= 40 -> INCOMPLETE
            else -> CRITICAL
        }
    }
}

enum class ReadinessCheckStatus(val label: String) {
    COMPLETED("Completed"),
    PARTIAL("Needs Attention"),
    OUTDATED("Outdated"),
    MISSING("Missing"),
    NOT_APPLICABLE("Not Applicable")
}

enum class RecommendationPriority(val label: String, val sortOrder: Int) {
    CRITICAL("Critical", 0),
    HIGH("High Priority", 1),
    MEDIUM("Medium Priority", 2),
    LOW("Low Priority", 3)
}

data class ReviewIntervalConfig(
    val bankMonths: Int = 12,
    val investmentMonths: Int = 9,
    val insuranceMonths: Int = 6,
    val nomineeMonths: Int = 12,
    val propertyMonths: Int = 24,
    val contactMonths: Int = 6
)

data class ReadinessCheckItem(
    val id: String,
    val category: ReadinessCategoryKey,
    val name: String,
    val maxPoints: Double,
    val awardedPoints: Double,
    val status: ReadinessCheckStatus,
    val verificationStatus: String,
    val verificationSource: String,
    val lastUpdatedAt: Long,
    val nextReviewDateYmd: String,
    val actionRequired: String,
    val relatedRecord: String
)

data class CategoryReadinessScore(
    val category: ReadinessCategoryKey,
    val isNotApplicable: Boolean,
    val naReason: String = "",
    val earnedWeightPoints: Double,
    val maxWeightPoints: Int,
    val rawPointsEarned: Double,
    val rawPointsMax: Double,
    val completionPct: Int,
    val completedChecks: Int,
    val missingItemsCount: Int,
    val outdatedItemsCount: Int,
    val checks: List<ReadinessCheckItem>,
    val note: String = ""
)

data class ReadinessRecommendation(
    val id: String,
    val priority: RecommendationPriority,
    val category: ReadinessCategoryKey,
    val whatIsMissing: String,
    val whyItMatters: String,
    val affectedRecord: String,
    val howToFix: String,
    val targetSection: VaultSection,
    val actionLabel: String
)

data class CriticalGapAlert(
    val id: String,
    val title: String,
    val detail: String,
    val affectedRecords: String,
    val legalClarification: String = "",
    val targetSection: VaultSection,
    val actionLabel: String
)

data class ReadinessChecklistItem(
    val key: String,
    val label: String,
    val category: ReadinessCategoryKey,
    val hasSupportingEvidence: Boolean,
    val evidenceSummary: String,
    val requiresManualConfirmation: Boolean,
    val isCompleted: Boolean,
    val targetSection: VaultSection
)

data class MemberReadinessSummary(
    val memberId: Long,
    val memberName: String,
    val relationship: String,
    val consentConfirmed: Boolean,
    val score: Int,
    val effectiveDenominator: Int,
    val classification: ReadinessClassification,
    val recordCount: Int,
    val sharedRecordCount: Int,
    val criticalGapCount: Int
)

data class ReadinessHistoryDelta(
    val previousScore: Int,
    val currentScore: Int,
    val delta: Int,
    val previousDateYmd: String,
    val categoryDeltas: Map<ReadinessCategoryKey, Int>,
    val completedActions: List<String>,
    val newGaps: List<String>
)

data class FamilyReadinessAssessment(
    val scopeKey: String,
    val scopeLabel: String,
    val assessedAt: Long,
    val assessedDateYmd: String,
    val overallScore: Int,
    val rawWeightedEarned: Double,
    val effectiveDenominator: Int,
    val excludedCategories: List<ReadinessCategoryKey>,
    val classification: ReadinessClassification,
    val completedChecks: Int,
    val pendingChecks: Int,
    val criticalIssuesCount: Int,
    val outdatedRecordsCount: Int,
    val sharedRecordsCount: Int,
    val categories: List<CategoryReadinessScore>,
    val recommendations: List<ReadinessRecommendation>,
    val criticalGaps: List<CriticalGapAlert>,
    val checklist: List<ReadinessChecklistItem>,
    val memberScores: List<MemberReadinessSummary>,
    val aggregationExplanation: String
)

/**
 * Transparent 100-point weighted scoring engine for Family Financial Readiness.
 *
 * Strictly measures the completeness, documentation, verification freshness, and emergency
 * accessibility of family financial records — NEVER wealth, creditworthiness, investment
 * performance, insurance financial adequacy, or legal ownership.
 */
object ReadinessScoringEngine {

    const val DISCLAIMER_TEXT =
        "This assessment measures the completeness and organisation of family financial records. " +
            "It does not assess financial strength, investment performance, insurance adequacy, " +
            "legal ownership or actual entitlement to assets."

    fun scopeKeyFor(memberId: Long?): String =
        if (memberId == null) "FAMILY" else "MEMBER:$memberId"

    fun formatEpochYmd(epochMillis: Long): String {
        if (epochMillis <= 0L) return ""
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date(epochMillis))
    }

    fun evaluate(
        members: List<VaultMember>,
        bankAccounts: List<VaultBankAccount>,
        investments: List<VaultInvestment>,
        insurances: List<VaultInsurance>,
        assets: List<VaultAsset>,
        liabilities: List<VaultLiability>,
        documents: List<VaultDocument>,
        contacts: List<VaultContact>,
        instructions: List<VaultInstruction>,
        trustedContacts: List<VaultTrustedContact>,
        selectedMemberId: Long? = null,
        confirmedNaByScope: Map<String, Map<String, String>> = emptyMap(),
        confirmedChecklistKeys: Set<String> = emptySet(),
        lastVaultReportAt: Long = 0L,
        reviewIntervals: ReviewIntervalConfig = ReviewIntervalConfig(),
        nowMillis: Long = System.currentTimeMillis(),
        nominees: List<VaultNominee> = emptyList()
    ): FamilyReadinessAssessment {
        val scopeKey = scopeKeyFor(selectedMemberId)
        val selectedMember = selectedMemberId?.let { id -> members.firstOrNull { it.id == id } }
        val scopeLabel = selectedMember?.let { "${it.fullName} (${it.relationship})" } ?: "Entire Family"

        val assessmentCore = evaluateScope(
            scopeKey = scopeKey,
            scopeLabel = scopeLabel,
            selectedMember = selectedMember,
            allMembers = members,
            bankAccounts = bankAccounts,
            investments = investments,
            insurances = insurances,
            assets = assets,
            liabilities = liabilities,
            documents = documents,
            contacts = contacts,
            instructions = instructions,
            trustedContacts = trustedContacts,
            naReasons = confirmedNaByScope[scopeKey].orEmpty(),
            confirmedChecklistKeys = confirmedChecklistKeys,
            lastVaultReportAt = lastVaultReportAt,
            reviewIntervals = reviewIntervals,
            nowMillis = nowMillis,
            nominees = nominees
        )

        // Compute per-member readiness scores (avoiding naive arithmetic averaging for family-wide score)
        val memberSummaries = members.map { member ->
            val mKey = scopeKeyFor(member.id)
            val mEval = evaluateScope(
                scopeKey = mKey,
                scopeLabel = "${member.fullName} (${member.relationship})",
                selectedMember = member,
                allMembers = members,
                bankAccounts = bankAccounts,
                investments = investments,
                insurances = insurances,
                assets = assets,
                liabilities = liabilities,
                documents = documents,
                contacts = contacts,
                instructions = instructions,
                trustedContacts = trustedContacts,
                naReasons = confirmedNaByScope[mKey].orEmpty(),
                confirmedChecklistKeys = confirmedChecklistKeys,
                lastVaultReportAt = lastVaultReportAt,
                reviewIntervals = reviewIntervals,
                nowMillis = nowMillis,
                nominees = nominees
            )
            val memberRecords = countRecordsForMember(member, bankAccounts, investments, insurances, assets, liabilities, documents)
            MemberReadinessSummary(
                memberId = member.id,
                memberName = member.fullName,
                relationship = member.relationship,
                consentConfirmed = member.relationship.equals("Self", ignoreCase = true) || member.consentConfirmed,
                score = mEval.overallScore,
                effectiveDenominator = mEval.effectiveDenominator,
                classification = mEval.classification,
                recordCount = memberRecords.first,
                sharedRecordCount = memberRecords.second,
                criticalGapCount = mEval.criticalGaps.size
            )
        }

        return assessmentCore.copy(memberScores = memberSummaries)
    }

    private fun evaluateScope(
        scopeKey: String,
        scopeLabel: String,
        selectedMember: VaultMember?,
        allMembers: List<VaultMember>,
        bankAccounts: List<VaultBankAccount>,
        investments: List<VaultInvestment>,
        insurances: List<VaultInsurance>,
        assets: List<VaultAsset>,
        liabilities: List<VaultLiability>,
        documents: List<VaultDocument>,
        contacts: List<VaultContact>,
        instructions: List<VaultInstruction>,
        trustedContacts: List<VaultTrustedContact>,
        naReasons: Map<String, String>,
        confirmedChecklistKeys: Set<String>,
        lastVaultReportAt: Long,
        reviewIntervals: ReviewIntervalConfig,
        nowMillis: Long,
        nominees: List<VaultNominee> = emptyList()
    ): FamilyReadinessAssessment {
        // Filter records for the selected member (including shared/joint records where they are named)
        // For Entire Family (selectedMember == null), evaluate deduplicated unique records ONCE!
        val membersInScope = if (selectedMember == null) allMembers else listOf(selectedMember)
        val memberNameLower = selectedMember?.fullName?.trim()?.lowercase().orEmpty()

        val banks = if (selectedMember == null) bankAccounts.distinctBy { it.id }
        else bankAccounts.filter {
            it.memberId == selectedMember.id ||
                (memberNameLower.isNotBlank() && it.jointHolder.lowercase().contains(memberNameLower))
        }.distinctBy { it.id }

        val invs = if (selectedMember == null) investments.distinctBy { it.id }
        else investments.filter {
            it.memberId == selectedMember.id ||
                (memberNameLower.isNotBlank() && it.jointHolder.lowercase().contains(memberNameLower))
        }.distinctBy { it.id }

        val ins = if (selectedMember == null) insurances.distinctBy { it.id }
        else insurances.filter {
            it.memberId == selectedMember.id ||
                it.planType.equals("Family Floater", ignoreCase = true) ||
                (memberNameLower.isNotBlank() && it.lifeAssuredOrMembers.lowercase().contains(memberNameLower))
        }.distinctBy { it.id }

        val asts = if (selectedMember == null) assets.distinctBy { it.id }
        else assets.filter {
            it.memberId == selectedMember.id ||
                (memberNameLower.isNotBlank() && it.jointOwner.lowercase().contains(memberNameLower))
        }.distinctBy { it.id }

        val liabs = if (selectedMember == null) liabilities.distinctBy { it.id }
        else liabilities.filter {
            it.memberId == selectedMember.id ||
                (memberNameLower.isNotBlank() && (it.coBorrower.lowercase().contains(memberNameLower) || it.guarantor.lowercase().contains(memberNameLower)))
        }.distinctBy { it.id }

        val docs = if (selectedMember == null) documents.distinctBy { it.id }
        else documents.filter { it.memberId == null || it.memberId == selectedMember.id }.distinctBy { it.id }

        val ctcs = if (selectedMember == null) contacts.distinctBy { it.id }
        else contacts.filter { it.memberId == null || it.memberId == selectedMember.id }.distinctBy { it.id }

        val sharedCount = banks.count { it.jointHolder.isNotBlank() || it.accountType.contains("Joint", ignoreCase = true) } +
            invs.count { it.jointHolder.isNotBlank() } +
            ins.count { it.planType.equals("Family Floater", ignoreCase = true) } +
            asts.count { it.jointOwner.isNotBlank() } +
            liabs.count { it.coBorrower.isNotBlank() }

        val recommendations = mutableListOf<ReadinessRecommendation>()
        val criticalGaps = mutableListOf<CriticalGapAlert>()
        var outdatedRecordsCount = 0

        val bankCutoffMs = monthsToMs(reviewIntervals.bankMonths)
        val invCutoffMs = monthsToMs(reviewIntervals.investmentMonths)
        val insCutoffMs = monthsToMs(reviewIntervals.insuranceMonths)
        val nomCutoffMs = monthsToMs(reviewIntervals.nomineeMonths)
        val propCutoffMs = monthsToMs(reviewIntervals.propertyMonths)
        val contactCutoffMs = monthsToMs(reviewIntervals.contactMonths)

        fun isStale(ts: Long, windowMs: Long): Boolean = ts <= 0L || (nowMillis - ts) > windowMs
        fun isDateStale(ymd: String, windowMs: Long): Boolean {
            if (ymd.isBlank()) return true
            val parsed = parseYmdMillis(ymd) ?: return true
            return (nowMillis - parsed) > windowMs
        }

        // Count outdated records across vault
        val outdatedBanks = banks.filter { isStale(it.lastVerifiedAt, bankCutoffMs) || it.verificationStatus == VaultVerificationStatus.NEEDS_REVIEW }
        val outdatedInvs = invs.filter { isStale(it.lastVerifiedAt, invCutoffMs) || it.verificationStatus == VaultVerificationStatus.NEEDS_REVIEW }
        val outdatedIns = ins.filter { isStale(it.lastVerifiedAt, insCutoffMs) || it.verificationStatus == VaultVerificationStatus.NEEDS_REVIEW }
        val outdatedAsts = asts.filter { isStale(it.lastVerifiedAt, propCutoffMs) || it.verificationStatus == VaultVerificationStatus.NEEDS_REVIEW }
        val outdatedLiabs = liabs.filter { isStale(it.lastVerifiedAt, bankCutoffMs) || it.verificationStatus == VaultVerificationStatus.NEEDS_REVIEW }
        val outdatedCtcs = ctcs.filter { isStale(it.lastVerifiedAt, contactCutoffMs) }
        outdatedRecordsCount = outdatedBanks.size + outdatedInvs.size + outdatedIns.size +
            outdatedAsts.size + outdatedLiabs.size + outdatedCtcs.size

        // ============================================================
        // A. FAMILY INFORMATION (10 pts)
        // ============================================================
        val familyCat = buildCategory(
            category = ReadinessCategoryKey.FAMILY_INFO,
            naReasons = naReasons
        ) {
            val checks = mutableListOf<ReadinessCheckItem>()
            val hasProfiles = membersInScope.isNotEmpty()
            val latestMemberTs = membersInScope.maxOfOrNull { it.updatedAt } ?: 0L
            checks += checkItem(
                id = "fam_profiles",
                cat = ReadinessCategoryKey.FAMILY_INFO,
                name = "Family member profiles exist",
                maxPts = 2.5,
                awardedPts = if (hasProfiles) 2.5 else 0.0,
                status = if (hasProfiles) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasProfiles) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestMemberTs,
                reviewMonths = reviewIntervals.contactMonths,
                action = if (hasProfiles) "" else "Create profiles for yourself and family members",
                record = if (hasProfiles) "${membersInScope.size} profile(s)" else "None"
            )
            if (!hasProfiles) {
                recommendations += ReadinessRecommendation(
                    id = "rec_no_members",
                    priority = RecommendationPriority.CRITICAL,
                    category = ReadinessCategoryKey.FAMILY_INFO,
                    whatIsMissing = "No family member profiles created",
                    whyItMatters = "Financial accounts, policies, and nominee records must be linked to clearly identified family members.",
                    affectedRecord = "Family Profiles",
                    howToFix = "Add yourself (Self) and key family members with DOB and contact info.",
                    targetSection = VaultSection.MEMBERS,
                    actionLabel = "Add Member"
                )
            }

            val completePersonal = membersInScope.count {
                it.dateOfBirth.isNotBlank() && (it.mobile.isNotBlank() || it.email.isNotBlank()) && it.address.isNotBlank()
            }
            val personalRatio = ratio(completePersonal, membersInScope.size)
            checks += checkItem(
                id = "fam_personal",
                cat = ReadinessCategoryKey.FAMILY_INFO,
                name = "Personal details complete (DOB, phone/email, address)",
                maxPts = 2.5,
                awardedPts = 2.5 * personalRatio,
                status = statusFromRatio(personalRatio, hasProfiles),
                verStatus = if (personalRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestMemberTs,
                reviewMonths = reviewIntervals.contactMonths,
                action = if (personalRatio >= 1.0) "" else "Complete DOB, mobile/email & address on ${membersInScope.size - completePersonal} profile(s)",
                record = if (hasProfiles) "$completePersonal/${membersInScope.size} complete" else "None"
            )
            if (hasProfiles && completePersonal < membersInScope.size) {
                recommendations += ReadinessRecommendation(
                    id = "rec_incomplete_profiles",
                    priority = RecommendationPriority.LOW,
                    category = ReadinessCategoryKey.FAMILY_INFO,
                    whatIsMissing = "Incomplete personal details on ${membersInScope.size - completePersonal} member profile(s)",
                    whyItMatters = "Insurers and banks require exact DOB, contact number, and residential address during claims.",
                    affectedRecord = membersInScope.filter { it.dateOfBirth.isBlank() || it.address.isBlank() }.joinToString { it.fullName },
                    howToFix = "Edit member profiles to add missing DOB, phone, email, or residential address.",
                    targetSection = VaultSection.MEMBERS,
                    actionLabel = "Review Profiles"
                )
            }

            val withEmergency = membersInScope.count { it.emergencyContact.isNotBlank() }
            val emergRatio = ratio(withEmergency, membersInScope.size)
            checks += checkItem(
                id = "fam_emergency",
                cat = ReadinessCategoryKey.FAMILY_INFO,
                name = "Member emergency contact details recorded",
                maxPts = 2.0,
                awardedPts = 2.0 * emergRatio,
                status = statusFromRatio(emergRatio, hasProfiles),
                verStatus = if (emergRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestMemberTs,
                reviewMonths = reviewIntervals.contactMonths,
                action = if (emergRatio >= 1.0) "" else "Add emergency contact on member profiles",
                record = if (hasProfiles) "$withEmergency/${membersInScope.size} recorded" else "None"
            )

            val validRel = membersInScope.count { it.relationship.isNotBlank() }
            val relRatio = ratio(validRel, membersInScope.size)
            checks += checkItem(
                id = "fam_relations",
                cat = ReadinessCategoryKey.FAMILY_INFO,
                name = "Family relationships recorded",
                maxPts = 1.5,
                awardedPts = 1.5 * relRatio,
                status = statusFromRatio(relRatio, hasProfiles),
                verStatus = if (relRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestMemberTs,
                reviewMonths = reviewIntervals.contactMonths,
                action = if (relRatio >= 1.0) "" else "Specify relationship for every family member",
                record = if (hasProfiles) "$validRel/${membersInScope.size} linked" else "None"
            )

            val nonSelfMembers = membersInScope.filter { !it.relationship.equals("Self", ignoreCase = true) }
            val consented = nonSelfMembers.count { it.consentConfirmed }
            val consentRatio = if (!hasProfiles) 0.0 else if (nonSelfMembers.isEmpty()) 1.0 else ratio(consented, nonSelfMembers.size)
            checks += checkItem(
                id = "fam_consent",
                cat = ReadinessCategoryKey.FAMILY_INFO,
                name = "Adult family member consent confirmed",
                maxPts = 1.5,
                awardedPts = 1.5 * consentRatio,
                status = statusFromRatio(consentRatio, hasProfiles),
                verStatus = if (consentRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestMemberTs,
                reviewMonths = reviewIntervals.contactMonths,
                action = if (consentRatio >= 1.0) "" else "Confirm consent for ${nonSelfMembers.size - consented} adult member(s)",
                record = if (nonSelfMembers.isEmpty()) "Self profile" else "$consented/${nonSelfMembers.size} consented"
            )
            if (nonSelfMembers.size > consented) {
                recommendations += ReadinessRecommendation(
                    id = "rec_member_consent",
                    priority = RecommendationPriority.HIGH,
                    category = ReadinessCategoryKey.FAMILY_INFO,
                    whatIsMissing = "Consent confirmation pending for ${nonSelfMembers.size - consented} adult member(s)",
                    whyItMatters = "Storing another adult's personal financial details requires explicit authorisation.",
                    affectedRecord = nonSelfMembers.filter { !it.consentConfirmed }.joinToString { it.fullName },
                    howToFix = "Open the member profile and confirm consent before storing their records.",
                    targetSection = VaultSection.MEMBERS,
                    actionLabel = "Confirm Consent"
                )
            }
            checks
        }

        // ============================================================
        // B. BANK ACCOUNTS & DEPOSITS (10 pts)
        // (Nominee scoring lives in Category G to strictly avoid double-counting)
        // ============================================================
        val bankCat = buildCategory(
            category = ReadinessCategoryKey.BANK_ACCOUNTS,
            naReasons = naReasons
        ) {
            val checks = mutableListOf<ReadinessCheckItem>()
            val hasBanks = banks.isNotEmpty()
            val latestBankTs = banks.maxOfOrNull { it.updatedAt } ?: 0L

            checks += checkItem(
                id = "bank_recorded",
                cat = ReadinessCategoryKey.BANK_ACCOUNTS,
                name = "Known bank accounts & deposits documented",
                maxPts = 2.5,
                awardedPts = if (hasBanks) 2.5 else 0.0,
                status = if (hasBanks) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasBanks) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestBankTs,
                reviewMonths = reviewIntervals.bankMonths,
                action = if (hasBanks) "" else "Add bank accounts, FDs, RDs, or lockers (or mark N/A if genuinely none)",
                record = if (hasBanks) "${banks.size} account(s)" else "None recorded"
            )
            if (!hasBanks && !naReasons.containsKey(ReadinessCategoryKey.BANK_ACCOUNTS.name)) {
                recommendations += ReadinessRecommendation(
                    id = "rec_no_banks",
                    priority = RecommendationPriority.HIGH,
                    category = ReadinessCategoryKey.BANK_ACCOUNTS,
                    whatIsMissing = "No bank accounts or deposits recorded in Family Vault",
                    whyItMatters = "Without a list of banks and branches, family members may never discover dormant accounts or fixed deposits.",
                    affectedRecord = "Banks & Deposits",
                    howToFix = "Add savings, salary, FD, RD, or locker entries (never store PINs or passwords).",
                    targetSection = VaultSection.BANKS,
                    actionLabel = "Add Bank"
                )
            }

            val completeHolderAndRef = banks.count { it.bankName.isNotBlank() && it.accountHolder.isNotBlank() && it.accountNumber.isNotBlank() }
            val refRatio = ratio(completeHolderAndRef, banks.size)
            checks += checkItem(
                id = "bank_holder_ref",
                cat = ReadinessCategoryKey.BANK_ACCOUNTS,
                name = "Account holder, bank name & masked account reference recorded",
                maxPts = 2.5,
                awardedPts = 2.5 * refRatio,
                status = statusFromRatio(refRatio, hasBanks),
                verStatus = if (refRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestBankTs,
                reviewMonths = reviewIntervals.bankMonths,
                action = if (refRatio >= 1.0) "" else "Complete holder name & account number on ${banks.size - completeHolderAndRef} account(s)",
                record = if (hasBanks) "$completeHolderAndRef/${banks.size} complete" else "None"
            )

            val nonLockerBanks = banks.filter { !it.accountType.contains("Locker", ignoreCase = true) }
            val withBranchIfsc = nonLockerBanks.count { it.branch.isNotBlank() && it.ifsc.isNotBlank() }
            val ifscRatio = if (!hasBanks) 0.0 else if (nonLockerBanks.isEmpty()) 1.0 else ratio(withBranchIfsc, nonLockerBanks.size)
            checks += checkItem(
                id = "bank_ifsc",
                cat = ReadinessCategoryKey.BANK_ACCOUNTS,
                name = "Branch & IFSC details available where applicable",
                maxPts = 2.0,
                awardedPts = 2.0 * ifscRatio,
                status = statusFromRatio(ifscRatio, hasBanks),
                verStatus = if (ifscRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestBankTs,
                reviewMonths = reviewIntervals.bankMonths,
                action = if (ifscRatio >= 1.0) "" else "Add branch name & IFSC for ${nonLockerBanks.size - withBranchIfsc} account(s)",
                record = if (hasBanks) "$withBranchIfsc/${nonLockerBanks.size} with branch/IFSC" else "None"
            )
            if (hasBanks && (completeHolderAndRef < banks.size || withBranchIfsc < nonLockerBanks.size)) {
                recommendations += ReadinessRecommendation(
                    id = "rec_bank_incomplete",
                    priority = RecommendationPriority.HIGH,
                    category = ReadinessCategoryKey.BANK_ACCOUNTS,
                    whatIsMissing = "Family bank accounts have incomplete details (holder, IFSC, or branch)",
                    whyItMatters = "Home branch and IFSC codes speed up account transmission and claim settlement.",
                    affectedRecord = banks.filter { it.accountHolder.isBlank() || it.branch.isBlank() || it.ifsc.isBlank() }.take(3).joinToString { it.bankName },
                    howToFix = "Update each bank entry with account holder name, branch, and IFSC code.",
                    targetSection = VaultSection.BANKS,
                    actionLabel = "Update Banks"
                )
            }

            val withContactOrDepositDetails = banks.count {
                it.branchContact.isNotBlank() || it.internetBankingUrl.isNotBlank() || it.jointHolder.isNotBlank() || it.maturityDate.isNotBlank()
            }
            val contactRatio = ratio(withContactOrDepositDetails, banks.size)
            checks += checkItem(
                id = "bank_contacts_deposits",
                cat = ReadinessCategoryKey.BANK_ACCOUNTS,
                name = "Branch contacts, joint holders & FD/RD details documented",
                maxPts = 1.5,
                awardedPts = 1.5 * contactRatio,
                status = statusFromRatio(contactRatio, hasBanks),
                verStatus = if (contactRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestBankTs,
                reviewMonths = reviewIntervals.bankMonths,
                action = if (contactRatio >= 1.0) "" else "Record branch contact, portal URL, joint holder or maturity dates",
                record = if (hasBanks) "$withContactOrDepositDetails/${banks.size} enriched" else "None"
            )

            // Verification freshness (Rule 2: outdated records NEVER receive full verification points)
            val freshBanks = banks.count { !isStale(it.lastVerifiedAt, bankCutoffMs) && it.verificationStatus != VaultVerificationStatus.NEEDS_REVIEW }
            val freshRatio = ratio(freshBanks, banks.size)
            val bankVerifyPts = if (!hasBanks) 0.0 else if (freshBanks == banks.size) 1.5 else 1.5 * (freshRatio * 0.6)
            checks += checkItem(
                id = "bank_freshness",
                cat = ReadinessCategoryKey.BANK_ACCOUNTS,
                name = "Bank records verified within ${reviewIntervals.bankMonths} months",
                maxPts = 1.5,
                awardedPts = bankVerifyPts,
                status = when {
                    !hasBanks -> ReadinessCheckStatus.MISSING
                    freshBanks == banks.size -> ReadinessCheckStatus.COMPLETED
                    else -> ReadinessCheckStatus.OUTDATED
                },
                verStatus = if (freshBanks == banks.size && hasBanks) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.OUTDATED,
                verSource = VaultVerificationSource.fromStatus(
                    if (banks.all { it.verificationStatus == VaultVerificationStatus.VERIFIED }) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.ESTIMATE
                ),
                lastUpdatedAt = banks.minOfOrNull { it.lastVerifiedAt } ?: 0L,
                reviewMonths = reviewIntervals.bankMonths,
                action = if (freshBanks == banks.size && hasBanks) "" else "Re-verify ${banks.size - freshBanks} outdated bank record(s)",
                record = if (hasBanks) "$freshBanks/${banks.size} current" else "None"
            )
            if (hasBanks && freshBanks < banks.size) {
                recommendations += ReadinessRecommendation(
                    id = "rec_bank_stale",
                    priority = RecommendationPriority.MEDIUM,
                    category = ReadinessCategoryKey.BANK_ACCOUNTS,
                    whatIsMissing = "Update bank account verification dates (${banks.size - freshBanks} outdated)",
                    whyItMatters = "Outdated records reduce confidence that accounts are still active and accurate.",
                    affectedRecord = outdatedBanks.take(3).joinToString { it.bankName },
                    howToFix = "Review each bank statement and save the updated verification status.",
                    targetSection = VaultSection.BANKS,
                    actionLabel = "Verify Banks"
                )
            }
            checks
        }

        // ============================================================
        // C. INVESTMENTS & RETIREMENT (15 pts)
        // ============================================================
        val invCat = buildCategory(
            category = ReadinessCategoryKey.INVESTMENTS,
            naReasons = naReasons
        ) {
            val checks = mutableListOf<ReadinessCheckItem>()
            val hasInv = invs.isNotEmpty()
            val latestInvTs = invs.maxOfOrNull { it.updatedAt } ?: 0L

            checks += checkItem(
                id = "inv_recorded",
                cat = ReadinessCategoryKey.INVESTMENTS,
                name = "Mutual funds, Demat & investment accounts documented",
                maxPts = 4.0,
                awardedPts = if (hasInv) 4.0 else 0.0,
                status = if (hasInv) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasInv) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestInvTs,
                reviewMonths = reviewIntervals.investmentMonths,
                action = if (hasInv) "" else "Document Mutual Funds, Demat, EPF, NPS, PPF, or Bonds",
                record = if (hasInv) "${invs.size} holding(s)" else "None recorded"
            )

            val retirementHoldings = invs.filter {
                it.category.contains("EPF", true) || it.category.contains("NPS", true) ||
                    it.category.contains("PPF", true) || it.category.contains("Retirement", true)
            }
            val hasRetirement = retirementHoldings.isNotEmpty()
            val retIdsComplete = retirementHoldings.count { it.accountOrFolio.isNotBlank() || it.secondaryId.isNotBlank() }
            val retPts = when {
                !hasRetirement -> 0.0
                retIdsComplete == retirementHoldings.size -> 4.0
                else -> 4.0 * (0.4 + 0.6 * ratio(retIdsComplete, retirementHoldings.size))
            }
            checks += checkItem(
                id = "inv_retirement",
                cat = ReadinessCategoryKey.INVESTMENTS,
                name = "Retirement accounts (EPF/UAN, NPS/PRAN, PPF) documented",
                maxPts = 4.0,
                awardedPts = retPts,
                status = when {
                    !hasRetirement -> ReadinessCheckStatus.MISSING
                    retIdsComplete == retirementHoldings.size -> ReadinessCheckStatus.COMPLETED
                    else -> ReadinessCheckStatus.PARTIAL
                },
                verStatus = if (hasRetirement && retIdsComplete == retirementHoldings.size) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = retirementHoldings.maxOfOrNull { it.updatedAt } ?: 0L,
                reviewMonths = reviewIntervals.investmentMonths,
                action = if (hasRetirement && retIdsComplete == retirementHoldings.size) "" else "Add EPF (UAN), NPS (PRAN), or PPF details",
                record = if (hasRetirement) "${retirementHoldings.size} retirement account(s)" else "None recorded"
            )
            if (!hasRetirement && !naReasons.containsKey(ReadinessCategoryKey.INVESTMENTS.name)) {
                criticalGaps += CriticalGapAlert(
                    id = "gap_missing_epf_nps",
                    title = "Missing EPF, NPS, or PPF retirement records",
                    detail = "No retirement corpus accounts (UAN / PRAN / PPF) are recorded for your family.",
                    affectedRecords = "Investments & Retirement",
                    targetSection = VaultSection.INVESTMENTS,
                    actionLabel = "Add Retirement"
                )
            }

            val completeInstAndRef = invs.count { it.institutionName.isNotBlank() && (it.accountOrFolio.isNotBlank() || it.secondaryId.isNotBlank()) }
            val instRatio = ratio(completeInstAndRef, invs.size)
            checks += checkItem(
                id = "inv_institution_folio",
                cat = ReadinessCategoryKey.INVESTMENTS,
                name = "Institution name & folio / DP / Client ID recorded",
                maxPts = 4.0,
                awardedPts = 4.0 * instRatio,
                status = statusFromRatio(instRatio, hasInv),
                verStatus = if (instRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestInvTs,
                reviewMonths = reviewIntervals.investmentMonths,
                action = if (instRatio >= 1.0) "" else "Add institution & folio/account ID on ${invs.size - completeInstAndRef} record(s)",
                record = if (hasInv) "$completeInstAndRef/${invs.size} complete" else "None"
            )
            val missingInstInvs = invs.filter { it.institutionName.isBlank() || (it.accountOrFolio.isBlank() && it.secondaryId.isBlank()) }
            if (missingInstInvs.isNotEmpty()) {
                criticalGaps += CriticalGapAlert(
                    id = "gap_inv_no_institution",
                    title = "Investment records missing folio or institution details",
                    detail = "${missingInstInvs.size} investment(s) lack a folio, DP ID, UAN, or PRAN reference.",
                    affectedRecords = missingInstInvs.take(3).joinToString { it.institutionName.ifBlank { it.category } },
                    targetSection = VaultSection.INVESTMENTS,
                    actionLabel = "Complete Details"
                )
            }

            val freshStatement = invs.count {
                it.statementDate.isNotBlank() && !isDateStale(it.statementDate, invCutoffMs) &&
                    !isStale(it.lastVerifiedAt, invCutoffMs)
            }
            val stmtRatio = ratio(freshStatement, invs.size)
            checks += checkItem(
                id = "inv_statement_date",
                cat = ReadinessCategoryKey.INVESTMENTS,
                name = "Latest statement & verification date within ${reviewIntervals.investmentMonths} months",
                maxPts = 3.0,
                awardedPts = if (!hasInv) 0.0 else if (freshStatement == invs.size) 3.0 else 3.0 * (stmtRatio * 0.6),
                status = when {
                    !hasInv -> ReadinessCheckStatus.MISSING
                    freshStatement == invs.size -> ReadinessCheckStatus.COMPLETED
                    else -> ReadinessCheckStatus.OUTDATED
                },
                verStatus = if (freshStatement == invs.size && hasInv) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.OUTDATED,
                verSource = if (invs.any { it.statementDate.isNotBlank() }) VaultVerificationSource.DOCUMENT_REVIEWED else VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = invs.minOfOrNull { it.lastVerifiedAt } ?: 0L,
                reviewMonths = reviewIntervals.investmentMonths,
                action = if (freshStatement == invs.size && hasInv) "" else "Update statement date for ${invs.size - freshStatement} investment(s)",
                record = if (hasInv) "$freshStatement/${invs.size} up to date" else "None"
            )
            if (hasInv && freshStatement < invs.size) {
                recommendations += ReadinessRecommendation(
                    id = "rec_inv_statements",
                    priority = RecommendationPriority.MEDIUM,
                    category = ReadinessCategoryKey.INVESTMENTS,
                    whatIsMissing = "Update latest investment statement dates (${invs.size - freshStatement} outdated)",
                    whyItMatters = "Recent CAS/folio statement dates confirm holdings are active and accurately tracked.",
                    affectedRecord = invs.filter { it.statementDate.isBlank() || isDateStale(it.statementDate, invCutoffMs) }.take(3).joinToString { it.institutionName },
                    howToFix = "Review your latest CAS, Demat, or EPF statement and update the statement date.",
                    targetSection = VaultSection.INVESTMENTS,
                    actionLabel = "Update Investments"
                )
            }
            checks
        }

        // ============================================================
        // D. INSURANCE PROTECTION RECORDS (15 pts)
        // Measures documentation completeness ONLY — NEVER coverage adequacy!
        // ============================================================
        val insCat = buildCategory(
            category = ReadinessCategoryKey.INSURANCE,
            naReasons = naReasons,
            note = "Measures policy documentation completeness only — not whether coverage is financially adequate."
        ) {
            val checks = mutableListOf<ReadinessCheckItem>()
            val hasIns = ins.isNotEmpty()
            val latestInsTs = ins.maxOfOrNull { it.updatedAt } ?: 0L

            val hasTerm = ins.any { it.section.contains("Term", true) || it.section.contains("Life", true) }
            val hasHealth = ins.any { it.section.contains("Health", true) }
            val coreTypesPts = (if (hasTerm) 2.0 else 0.0) + (if (hasHealth) 2.0 else 0.0)
            checks += checkItem(
                id = "ins_core_types",
                cat = ReadinessCategoryKey.INSURANCE,
                name = "Term life & health insurance policies documented",
                maxPts = 4.0,
                awardedPts = coreTypesPts,
                status = when {
                    hasTerm && hasHealth -> ReadinessCheckStatus.COMPLETED
                    hasTerm || hasHealth || hasIns -> ReadinessCheckStatus.PARTIAL
                    else -> ReadinessCheckStatus.MISSING
                },
                verStatus = if (hasTerm && hasHealth) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestInsTs,
                reviewMonths = reviewIntervals.insuranceMonths,
                action = when {
                    !hasTerm && !hasHealth -> "Record your Term Life and Health insurance policies"
                    !hasTerm -> "Document any Term Life policy if held"
                    !hasHealth -> "Document any Health insurance policy if held"
                    else -> ""
                },
                record = "Term: ${if (hasTerm) "Recorded" else "None"} · Health: ${if (hasHealth) "Recorded" else "None"}"
            )

            val withPolicyAndSum = ins.count { it.policyNumber.isNotBlank() && it.sumAssured > 0.0 && it.insurer.isNotBlank() }
            val polRatio = ratio(withPolicyAndSum, ins.size)
            checks += checkItem(
                id = "ins_policy_sum",
                cat = ReadinessCategoryKey.INSURANCE,
                name = "Insurer, policy numbers & sum assured documented",
                maxPts = 3.0,
                awardedPts = 3.0 * polRatio,
                status = statusFromRatio(polRatio, hasIns),
                verStatus = if (polRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestInsTs,
                reviewMonths = reviewIntervals.insuranceMonths,
                action = if (polRatio >= 1.0) "" else "Add policy number & sum assured on ${ins.size - withPolicyAndSum} policy(s)",
                record = if (hasIns) "$withPolicyAndSum/${ins.size} documented" else "None"
            )

            val withHolders = ins.count { it.policyholder.isNotBlank() || it.lifeAssuredOrMembers.isNotBlank() }
            val holderRatio = ratio(withHolders, ins.size)
            checks += checkItem(
                id = "ins_holders",
                cat = ReadinessCategoryKey.INSURANCE,
                name = "Policyholders & covered members identified",
                maxPts = 2.0,
                awardedPts = 2.0 * holderRatio,
                status = statusFromRatio(holderRatio, hasIns),
                verStatus = if (holderRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestInsTs,
                reviewMonths = reviewIntervals.insuranceMonths,
                action = if (holderRatio >= 1.0) "" else "Identify policyholder & covered members on ${ins.size - withHolders} policy(s)",
                record = if (hasIns) "$withHolders/${ins.size} identified" else "None"
            )

            val withDates = ins.count { it.nextPremiumDueDate.isNotBlank() || it.policyExpiryDate.isNotBlank() }
            val datesRatio = ratio(withDates, ins.size)
            checks += checkItem(
                id = "ins_dates",
                cat = ReadinessCategoryKey.INSURANCE,
                name = "Premium due dates & renewal dates recorded",
                maxPts = 2.0,
                awardedPts = 2.0 * datesRatio,
                status = statusFromRatio(datesRatio, hasIns),
                verStatus = if (datesRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestInsTs,
                reviewMonths = reviewIntervals.insuranceMonths,
                action = if (datesRatio >= 1.0) "" else "Add renewal or due date for ${ins.size - withDates} policy(s)",
                record = if (hasIns) "$withDates/${ins.size} dated" else "None"
            )

            val withHelpline = ins.count { it.claimHelpline.isNotBlank() || it.agentContact.isNotBlank() }
            val helpRatio = ratio(withHelpline, ins.size)
            checks += checkItem(
                id = "ins_helpline",
                cat = ReadinessCategoryKey.INSURANCE,
                name = "Claim helpline & insurer contact available",
                maxPts = 2.0,
                awardedPts = 2.0 * helpRatio,
                status = statusFromRatio(helpRatio, hasIns),
                verStatus = if (helpRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestInsTs,
                reviewMonths = reviewIntervals.insuranceMonths,
                action = if (helpRatio >= 1.0) "" else "Add claim helpline for ${ins.size - withHelpline} policy(s)",
                record = if (hasIns) "$withHelpline/${ins.size} with helpline" else "None"
            )
            val missingHelplineIns = ins.filter { it.claimHelpline.isBlank() && it.agentContact.isBlank() }
            if (missingHelplineIns.isNotEmpty()) {
                criticalGaps += CriticalGapAlert(
                    id = "gap_ins_helpline",
                    title = "${missingHelplineIns.size} insurance policy(s) missing claim helpline",
                    detail = "During a medical or bereavement emergency, family members need immediate claim contact numbers.",
                    affectedRecords = missingHelplineIns.take(3).joinToString { "${it.insurer} (${it.section})" },
                    targetSection = VaultSection.INSURANCE,
                    actionLabel = "Add Helpline"
                )
                recommendations += ReadinessRecommendation(
                    id = "rec_ins_helpline",
                    priority = RecommendationPriority.MEDIUM,
                    category = ReadinessCategoryKey.INSURANCE,
                    whatIsMissing = "Update insurance claim helpline details (${missingHelplineIns.size} policies)",
                    whyItMatters = "Direct toll-free claim helplines and TPA numbers avoid delays during hospitalisation or claims.",
                    affectedRecord = missingHelplineIns.take(3).joinToString { it.insurer },
                    howToFix = "Edit each insurance policy to record the 24x7 claim helpline or agent phone.",
                    targetSection = VaultSection.INSURANCE,
                    actionLabel = "Edit Policies"
                )
            }

            val insDocs = docs.filter { it.category.contains("Insurance", true) }
            val hasPolicyDocs = insDocs.any { it.internalFileName.isNotBlank() || it.physicalLocation.isNotBlank() }
            val policiesLinkedOrDocAvailable = if (!hasIns) 0.0 else if (hasPolicyDocs) 1.0 else 0.0
            checks += checkItem(
                id = "ins_docs",
                cat = ReadinessCategoryKey.INSURANCE,
                name = "Policy documents attached or physical location recorded",
                maxPts = 2.0,
                awardedPts = 2.0 * policiesLinkedOrDocAvailable,
                status = if (!hasIns) ReadinessCheckStatus.MISSING else if (hasPolicyDocs) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasPolicyDocs) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = if (hasPolicyDocs) VaultVerificationSource.DOCUMENT_REVIEWED else VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = insDocs.maxOfOrNull { it.updatedAt } ?: latestInsTs,
                reviewMonths = reviewIntervals.insuranceMonths,
                action = if (hasPolicyDocs) "" else "Upload insurance policy PDFs or record where paper policies are stored",
                record = if (hasPolicyDocs) "${insDocs.size} policy doc(s)" else "Not recorded"
            )
            if (hasIns && !hasPolicyDocs) {
                recommendations += ReadinessRecommendation(
                    id = "rec_ins_doc_missing",
                    priority = RecommendationPriority.CRITICAL,
                    category = ReadinessCategoryKey.INSURANCE,
                    whatIsMissing = "Important insurance policy documents not available",
                    whyItMatters = "Policy schedule copies are essential to file cashless health or death claims.",
                    affectedRecord = "Insurance Policy Documents",
                    howToFix = "Upload encrypted policy PDFs in Document Vault or note their physical folder location.",
                    targetSection = VaultSection.DOCUMENTS,
                    actionLabel = "Add Document"
                )
            }
            checks
        }

        // ============================================================
        // E. PROPERTY & PHYSICAL ASSETS (10 pts)
        // ============================================================
        val propCat = buildCategory(
            category = ReadinessCategoryKey.PROPERTY_ASSETS,
            naReasons = naReasons
        ) {
            val checks = mutableListOf<ReadinessCheckItem>()
            val hasAssets = asts.isNotEmpty()
            val latestAstTs = asts.maxOfOrNull { it.updatedAt } ?: 0L

            checks += checkItem(
                id = "prop_recorded",
                cat = ReadinessCategoryKey.PROPERTY_ASSETS,
                name = "Properties, vehicles, gold & valuables documented",
                maxPts = 3.0,
                awardedPts = if (hasAssets) 3.0 else 0.0,
                status = if (hasAssets) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasAssets) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestAstTs,
                reviewMonths = reviewIntervals.propertyMonths,
                action = if (hasAssets) "" else "Record owned property, vehicles, or gold (or confirm N/A)",
                record = if (hasAssets) "${asts.size} asset(s)" else "None recorded"
            )

            val withOwners = asts.count { it.ownerName.isNotBlank() }
            val ownerRatio = ratio(withOwners, asts.size)
            checks += checkItem(
                id = "prop_ownership",
                cat = ReadinessCategoryKey.PROPERTY_ASSETS,
                name = "Ownership & co-ownership clearly documented",
                maxPts = 2.5,
                awardedPts = 2.5 * ownerRatio,
                status = statusFromRatio(ownerRatio, hasAssets),
                verStatus = if (ownerRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestAstTs,
                reviewMonths = reviewIntervals.propertyMonths,
                action = if (ownerRatio >= 1.0) "" else "Specify registered owner & co-owner on ${asts.size - withOwners} asset(s)",
                record = if (hasAssets) "$withOwners/${asts.size} complete" else "None"
            )

            val withDocRef = asts.count { it.documentRef.isNotBlank() }
            val docRefRatio = ratio(withDocRef, asts.size)
            checks += checkItem(
                id = "prop_doc_ref",
                cat = ReadinessCategoryKey.PROPERTY_ASSETS,
                name = "Property registry / title / RC document references recorded",
                maxPts = 2.5,
                awardedPts = 2.5 * docRefRatio,
                status = statusFromRatio(docRefRatio, hasAssets),
                verStatus = if (docRefRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = if (docRefRatio >= 1.0) VaultVerificationSource.DOCUMENT_REVIEWED else VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestAstTs,
                reviewMonths = reviewIntervals.propertyMonths,
                action = if (docRefRatio >= 1.0) "" else "Add registry/deed reference for ${asts.size - withDocRef} asset(s)",
                record = if (hasAssets) "$withDocRef/${asts.size} referenced" else "None"
            )
            val missingPropDocs = asts.filter { it.documentRef.isBlank() }
            if (missingPropDocs.isNotEmpty()) {
                criticalGaps += CriticalGapAlert(
                    id = "gap_prop_no_doc_ref",
                    title = "${missingPropDocs.size} property/asset record(s) missing document references",
                    detail = "Registry numbers, sale deed IDs, or vehicle RC references are not recorded.",
                    affectedRecords = missingPropDocs.take(3).joinToString { it.description },
                    targetSection = VaultSection.ASSETS,
                    actionLabel = "Add References"
                )
                recommendations += ReadinessRecommendation(
                    id = "rec_prop_docs",
                    priority = RecommendationPriority.HIGH,
                    category = ReadinessCategoryKey.PROPERTY_ASSETS,
                    whatIsMissing = "Property ownership document references are missing (${missingPropDocs.size} items)",
                    whyItMatters = "Original registry references and storage locations are needed for property mutation and transfer.",
                    affectedRecord = missingPropDocs.take(3).joinToString { it.description },
                    howToFix = "Edit each asset to add registry/deed numbers and where original papers are kept.",
                    targetSection = VaultSection.ASSETS,
                    actionLabel = "Update Assets"
                )
            }

            val withStorage = asts.count { it.storageLocation.isNotBlank() }
            val storageRatio = ratio(withStorage, asts.size)
            checks += checkItem(
                id = "prop_storage",
                cat = ReadinessCategoryKey.PROPERTY_ASSETS,
                name = "Physical document & valuable storage locations known",
                maxPts = 2.0,
                awardedPts = 2.0 * storageRatio,
                status = statusFromRatio(storageRatio, hasAssets),
                verStatus = if (storageRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestAstTs,
                reviewMonths = reviewIntervals.propertyMonths,
                action = if (storageRatio >= 1.0) "" else "Record locker or home safe location for ${asts.size - withStorage} asset(s)",
                record = if (hasAssets) "$withStorage/${asts.size} located" else "None"
            )
            checks
        }

        // ============================================================
        // F. LOANS & LIABILITIES (10 pts)
        // ============================================================
        val liabCat = buildCategory(
            category = ReadinessCategoryKey.LOANS_LIABILITIES,
            naReasons = naReasons
        ) {
            val checks = mutableListOf<ReadinessCheckItem>()
            val hasLiabs = liabs.isNotEmpty()
            val latestLiabTs = liabs.maxOfOrNull { it.updatedAt } ?: 0L

            checks += checkItem(
                id = "liab_recorded",
                cat = ReadinessCategoryKey.LOANS_LIABILITIES,
                name = "Known loans & credit card liabilities documented",
                maxPts = 3.0,
                awardedPts = if (hasLiabs) 3.0 else 0.0,
                status = if (hasLiabs) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasLiabs) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestLiabTs,
                reviewMonths = reviewIntervals.bankMonths,
                action = if (hasLiabs) "" else "Record active loans/cards or confirm Not Applicable if debt-free",
                record = if (hasLiabs) "${liabs.size} liability(s)" else "None recorded"
            )

            val withAmounts = liabs.count { it.outstandingPrincipal >= 0.0 && (it.liabilityType.contains("Credit", true) || it.emi > 0.0) }
            val amtRatio = ratio(withAmounts, liabs.size)
            checks += checkItem(
                id = "liab_amounts",
                cat = ReadinessCategoryKey.LOANS_LIABILITIES,
                name = "Outstanding balances & EMI schedules recorded",
                maxPts = 2.5,
                awardedPts = 2.5 * amtRatio,
                status = statusFromRatio(amtRatio, hasLiabs),
                verStatus = if (amtRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestLiabTs,
                reviewMonths = reviewIntervals.bankMonths,
                action = if (amtRatio >= 1.0) "" else "Add EMI & outstanding balance details",
                record = if (hasLiabs) "$withAmounts/${liabs.size} complete" else "None"
            )

            val withLenderContact = liabs.count { it.lenderContact.isNotBlank() }
            val lenderRatio = ratio(withLenderContact, liabs.size)
            checks += checkItem(
                id = "liab_contact",
                cat = ReadinessCategoryKey.LOANS_LIABILITIES,
                name = "Lender contact details recorded",
                maxPts = 2.5,
                awardedPts = 2.5 * lenderRatio,
                status = statusFromRatio(lenderRatio, hasLiabs),
                verStatus = if (lenderRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestLiabTs,
                reviewMonths = reviewIntervals.bankMonths,
                action = if (lenderRatio >= 1.0) "" else "Add lender helpline or branch contact for ${liabs.size - withLenderContact} loan(s)",
                record = if (hasLiabs) "$withLenderContact/${liabs.size} with contact" else "None"
            )
            val missingLenderContacts = liabs.filter { it.lenderContact.isBlank() }
            if (missingLenderContacts.isNotEmpty()) {
                criticalGaps += CriticalGapAlert(
                    id = "gap_loan_lender_contact",
                    title = "${missingLenderContacts.size} loan/liability record(s) missing lender contact",
                    detail = "Family members need lender support contacts to settle dues, claim loan protection, or avoid penalty interest.",
                    affectedRecords = missingLenderContacts.take(3).joinToString { it.lender },
                    targetSection = VaultSection.LIABILITIES,
                    actionLabel = "Add Contact"
                )
            }

            val freshLiabs = liabs.count { !isStale(it.lastVerifiedAt, bankCutoffMs) && it.verificationStatus != VaultVerificationStatus.NEEDS_REVIEW }
            val liabFreshRatio = ratio(freshLiabs, liabs.size)
            checks += checkItem(
                id = "liab_freshness",
                cat = ReadinessCategoryKey.LOANS_LIABILITIES,
                name = "Co-borrowers & last updated dates current",
                maxPts = 2.0,
                awardedPts = if (!hasLiabs) 0.0 else if (freshLiabs == liabs.size) 2.0 else 2.0 * (liabFreshRatio * 0.6),
                status = when {
                    !hasLiabs -> ReadinessCheckStatus.MISSING
                    freshLiabs == liabs.size -> ReadinessCheckStatus.COMPLETED
                    else -> ReadinessCheckStatus.OUTDATED
                },
                verStatus = if (freshLiabs == liabs.size && hasLiabs) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.OUTDATED,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = liabs.minOfOrNull { it.lastVerifiedAt } ?: 0L,
                reviewMonths = reviewIntervals.bankMonths,
                action = if (freshLiabs == liabs.size && hasLiabs) "" else "Verify outstanding balances on ${liabs.size - freshLiabs} loan(s)",
                record = if (hasLiabs) "$freshLiabs/${liabs.size} current" else "None"
            )
            checks
        }

        // ============================================================
        // G. NOMINEE & BENEFICIARY READINESS (10 pts)
        // Owns ALL nominee completeness & freshness checks across Banks, Insurance, Investments & Retirement
        // ============================================================
        val nomineeCat = buildCategory(
            category = ReadinessCategoryKey.NOMINEES,
            naReasons = naReasons,
            note = "Nomination facilitates payout/transmission but does not automatically establish legal ownership under all succession laws."
        ) {
            val checks = mutableListOf<ReadinessCheckItem>()
            val nomByKey = nominees.groupBy { it.recordType to it.recordId }

            fun isRecordNomineeResolved(recordType: String, recordId: Long, legacyName: String): Boolean {
                val list = nomByKey[recordType to recordId].orEmpty()
                if (list.any { it.status == VaultNomineeStatus.NOT_APPLICABLE }) return true
                val active = list.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE && it.fullName.isNotBlank() }
                if (active.isNotEmpty()) {
                    return active.all { !it.isMinor || it.guardianName.isNotBlank() }
                }
                return legacyName.isNotBlank()
            }

            fun latestVerifiedDateForRecord(recordType: String, recordId: Long, legacyName: String, legacyVerifiedDate: String): String? {
                val list = nomByKey[recordType to recordId].orEmpty()
                if (list.any { it.status == VaultNomineeStatus.NOT_APPLICABLE }) return null
                val active = list.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE && it.fullName.isNotBlank() }
                if (active.isNotEmpty()) {
                    return active.map { it.verifiedDate }.filter { it.isNotBlank() }.maxOrNull().orEmpty()
                }
                return if (legacyName.isNotBlank()) legacyVerifiedDate else null
            }

            // 1. Bank nominees (2.5)
            val banksWithNom = banks.count { isRecordNomineeResolved(VaultNomineeRecordType.BANK, it.id, it.nomineeName) }
            val bankNomRatio = ratio(banksWithNom, banks.size)
            checks += checkItem(
                id = "nom_banks",
                cat = ReadinessCategoryKey.NOMINEES,
                name = "Bank account & FD nominee details recorded",
                maxPts = 2.5,
                awardedPts = 2.5 * bankNomRatio,
                status = statusFromRatio(bankNomRatio, banks.isNotEmpty()),
                verStatus = if (bankNomRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = banks.maxOfOrNull { it.updatedAt } ?: 0L,
                reviewMonths = reviewIntervals.nomineeMonths,
                action = if (bankNomRatio >= 1.0) "" else "Record nominee on ${banks.size - banksWithNom} bank account(s)",
                record = if (banks.isEmpty()) "No banks recorded" else "$banksWithNom/${banks.size} nominated"
            )
            val missingBankNom = banks.filter { !isRecordNomineeResolved(VaultNomineeRecordType.BANK, it.id, it.nomineeName) }
            if (missingBankNom.isNotEmpty()) {
                criticalGaps += CriticalGapAlert(
                    id = "gap_bank_nominee",
                    title = "${missingBankNom.size} bank account(s) without nominee information",
                    detail = "Accounts without a registered nominee often require lengthy succession certificates to claim funds.",
                    affectedRecords = missingBankNom.take(3).joinToString { "${it.bankName} (${it.accountType})" },
                    legalClarification = "A bank nominee receives funds as custodian; final legal entitlement follows succession law or a valid Will.",
                    targetSection = VaultSection.NOMINEES,
                    actionLabel = "Add Nominee"
                )
            }

            // 2. Insurance nominees (2.5)
            val insWithNom = ins.count { isRecordNomineeResolved(VaultNomineeRecordType.INSURANCE, it.id, it.nomineeName) }
            val insNomRatio = ratio(insWithNom, ins.size)
            checks += checkItem(
                id = "nom_insurance",
                cat = ReadinessCategoryKey.NOMINEES,
                name = "Insurance policy nominees & beneficiaries recorded",
                maxPts = 2.5,
                awardedPts = 2.5 * insNomRatio,
                status = statusFromRatio(insNomRatio, ins.isNotEmpty()),
                verStatus = if (insNomRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = ins.maxOfOrNull { it.updatedAt } ?: 0L,
                reviewMonths = reviewIntervals.nomineeMonths,
                action = if (insNomRatio >= 1.0) "" else "Record nominee on ${ins.size - insWithNom} insurance policy(s)",
                record = if (ins.isEmpty()) "No policies recorded" else "$insWithNom/${ins.size} nominated"
            )
            val missingInsNom = ins.filter { !isRecordNomineeResolved(VaultNomineeRecordType.INSURANCE, it.id, it.nomineeName) }
            if (missingInsNom.isNotEmpty()) {
                criticalGaps += CriticalGapAlert(
                    id = "gap_ins_nominee",
                    title = "${missingInsNom.size} insurance policy(s) missing nominee details",
                    detail = "Claims on life and accident policies require clearly recorded nominee details.",
                    affectedRecords = missingInsNom.take(3).joinToString { "${it.insurer} (${it.section})" },
                    targetSection = VaultSection.NOMINEES,
                    actionLabel = "Add Nominee"
                )
                val hasMissingTermNom = missingInsNom.any { it.section.contains("Term", true) || it.section.contains("Life", true) }
                recommendations += ReadinessRecommendation(
                    id = "rec_ins_nominee",
                    priority = if (hasMissingTermNom) RecommendationPriority.CRITICAL else RecommendationPriority.HIGH,
                    category = ReadinessCategoryKey.NOMINEES,
                    whatIsMissing = if (hasMissingTermNom) "Term life insurance nominee details missing" else "Insurance policy nominee details missing",
                    whyItMatters = "Clear nominee records prevent months of claim settlement delays for dependents.",
                    affectedRecord = missingInsNom.take(3).joinToString { "${it.insurer} (${it.section})" },
                    howToFix = "Tap Add Nominee on the policy to record nominee name, relationship, allocation %, and verification date.",
                    targetSection = VaultSection.NOMINEES,
                    actionLabel = "Add Nominee"
                )
            }

            // 3. Investments & Retirement nominees (2.5)
            val invWithNom = invs.count { isRecordNomineeResolved(VaultNomineeRecordType.INVESTMENT, it.id, it.nomineeName) }
            val invNomRatio = ratio(invWithNom, invs.size)
            checks += checkItem(
                id = "nom_investments",
                cat = ReadinessCategoryKey.NOMINEES,
                name = "Investments & EPF/NPS/PPF nominations recorded",
                maxPts = 2.5,
                awardedPts = 2.5 * invNomRatio,
                status = statusFromRatio(invNomRatio, invs.isNotEmpty()),
                verStatus = if (invNomRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = invs.maxOfOrNull { it.updatedAt } ?: 0L,
                reviewMonths = reviewIntervals.nomineeMonths,
                action = if (invNomRatio >= 1.0) "" else "Record nominee on ${invs.size - invWithNom} investment/retirement account(s)",
                record = if (invs.isEmpty()) "No investments recorded" else "$invWithNom/${invs.size} nominated"
            )
            val missingInvNom = invs.filter { !isRecordNomineeResolved(VaultNomineeRecordType.INVESTMENT, it.id, it.nomineeName) }
            if (missingInvNom.isNotEmpty()) {
                recommendations += ReadinessRecommendation(
                    id = "rec_inv_nominee",
                    priority = RecommendationPriority.HIGH,
                    category = ReadinessCategoryKey.NOMINEES,
                    whatIsMissing = "Investment / retirement nominee information missing (${missingInvNom.size} accounts)",
                    whyItMatters = "EPF e-nomination, NPS PRAN, Demat, and Mutual Fund nominations are vital for smooth transmission.",
                    affectedRecord = missingInvNom.take(3).joinToString { "${it.institutionName} (${it.category})" },
                    howToFix = "Verify nomination with the institution and tap Add Nominee in Nominees or Investments.",
                    targetSection = VaultSection.NOMINEES,
                    actionLabel = "Add Nominee"
                )
            }

            // 4. Nominee verification date freshness (2.5)
            val allNominatedDates = banks.mapNotNull { latestVerifiedDateForRecord(VaultNomineeRecordType.BANK, it.id, it.nomineeName, it.nomineeVerifiedDate) } +
                ins.mapNotNull { latestVerifiedDateForRecord(VaultNomineeRecordType.INSURANCE, it.id, it.nomineeName, it.nomineeVerifiedDate) } +
                invs.mapNotNull { latestVerifiedDateForRecord(VaultNomineeRecordType.INVESTMENT, it.id, it.nomineeName, it.nomineeVerifiedDate) }
            val freshNomDates = allNominatedDates.count { !isDateStale(it, nomCutoffMs) }
            val nomDateRatio = ratio(freshNomDates, allNominatedDates.size)
            checks += checkItem(
                id = "nom_verified_dates",
                cat = ReadinessCategoryKey.NOMINEES,
                name = "Nominee verification dates current (within ${reviewIntervals.nomineeMonths} months)",
                maxPts = 2.5,
                awardedPts = if (allNominatedDates.isEmpty()) 0.0 else if (freshNomDates == allNominatedDates.size) 2.5 else 2.5 * (nomDateRatio * 0.6),
                status = when {
                    allNominatedDates.isEmpty() -> ReadinessCheckStatus.MISSING
                    freshNomDates == allNominatedDates.size -> ReadinessCheckStatus.COMPLETED
                    else -> ReadinessCheckStatus.OUTDATED
                },
                verStatus = if (allNominatedDates.isNotEmpty() && freshNomDates == allNominatedDates.size) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.OUTDATED,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = nowMillis,
                reviewMonths = reviewIntervals.nomineeMonths,
                action = if (allNominatedDates.isNotEmpty() && freshNomDates == allNominatedDates.size) "" else "Confirm & date ${allNominatedDates.size - freshNomDates} nominee record(s)",
                record = if (allNominatedDates.isEmpty()) "No nominees yet" else "$freshNomDates/${allNominatedDates.size} verified recently"
            )
            checks
        }

        // ============================================================
        // H. IMPORTANT DOCUMENTS & LEGAL RECORDS (10 pts)
        // ============================================================
        val docsCat = buildCategory(
            category = ReadinessCategoryKey.DOCUMENTS,
            naReasons = naReasons
        ) {
            val checks = mutableListOf<ReadinessCheckItem>()
            val latestDocTs = docs.maxOfOrNull { it.updatedAt } ?: 0L

            val hasIdDocs = docs.any {
                it.category in listOf("Aadhaar", "PAN", "Passport", "Birth Certificate", "Marriage Certificate")
            } || membersInScope.any { it.idRefs.isNotBlank() }
            checks += checkItem(
                id = "doc_identity",
                cat = ReadinessCategoryKey.DOCUMENTS,
                name = "Identity document references available (PAN, Aadhaar, Passport)",
                maxPts = 2.0,
                awardedPts = if (hasIdDocs) 2.0 else 0.0,
                status = if (hasIdDocs) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasIdDocs) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.DOCUMENT_REVIEWED,
                lastUpdatedAt = latestDocTs,
                reviewMonths = reviewIntervals.propertyMonths,
                action = if (hasIdDocs) "" else "Add identity references on member profiles or upload ID copies",
                record = if (hasIdDocs) "Available" else "Missing"
            )

            val hasFinancialDocs = docs.any {
                it.category in listOf("Insurance Policy", "Bank Statement", "Investment Statement", "NPS Statement", "EPF Document")
            }
            checks += checkItem(
                id = "doc_financial",
                cat = ReadinessCategoryKey.DOCUMENTS,
                name = "Insurance, bank & investment statements accessible",
                maxPts = 2.5,
                awardedPts = if (hasFinancialDocs) 2.5 else 0.0,
                status = if (hasFinancialDocs) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasFinancialDocs) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.DOCUMENT_REVIEWED,
                lastUpdatedAt = latestDocTs,
                reviewMonths = reviewIntervals.investmentMonths,
                action = if (hasFinancialDocs) "" else "Store encrypted PDF statements or note their folder location",
                record = "${docs.count { it.category in listOf("Insurance Policy", "Bank Statement", "Investment Statement", "NPS Statement", "EPF Document") }} document(s)"
            )

            val hasPropOrLoanDocs = docs.any { it.category in listOf("Property Registry", "Loan Document") } ||
                (asts.isEmpty() && liabs.isEmpty() && docs.isNotEmpty())
            checks += checkItem(
                id = "doc_prop_loan",
                cat = ReadinessCategoryKey.DOCUMENTS,
                name = "Property registry & loan documents accessible",
                maxPts = 2.0,
                awardedPts = if (hasPropOrLoanDocs) 2.0 else 0.0,
                status = if (hasPropOrLoanDocs) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasPropOrLoanDocs) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.DOCUMENT_REVIEWED,
                lastUpdatedAt = latestDocTs,
                reviewMonths = reviewIntervals.propertyMonths,
                action = if (hasPropOrLoanDocs) "" else "Record property deed or loan sanction document locations",
                record = "${docs.count { it.category in listOf("Property Registry", "Loan Document") }} document(s)"
            )

            val hasWill = docs.any { it.category.equals("Will", true) } ||
                instructions.any { it.category.equals("Will Location", true) && it.content.isNotBlank() }
            checks += checkItem(
                id = "doc_will",
                cat = ReadinessCategoryKey.DOCUMENTS,
                name = "Will location / succession documentation noted",
                maxPts = 1.5,
                awardedPts = if (hasWill) 1.5 else 0.0,
                status = if (hasWill) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasWill) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestDocTs,
                reviewMonths = reviewIntervals.propertyMonths,
                action = if (hasWill) "" else "Record where a Will is stored (if one exists) or note estate planning status",
                record = if (hasWill) "Documented" else "No Will record"
            )
            if (!hasWill) {
                criticalGaps += CriticalGapAlert(
                    id = "gap_no_will",
                    title = "No Will documentation recorded",
                    detail = "No Will copy or physical storage location is currently documented in the vault.",
                    affectedRecords = "Documents & Legal Records",
                    legalClarification = "This is a documentation gap only — not a statement about your family's legal inheritance rights under applicable succession laws.",
                    targetSection = VaultSection.DOCUMENTS,
                    actionLabel = "Record Status"
                )
            }

            val docsWithLocation = docs.count { it.physicalLocation.isNotBlank() || it.internalFileName.isNotBlank() }
            val locRatio = ratio(docsWithLocation, docs.size)
            checks += checkItem(
                id = "doc_locations",
                cat = ReadinessCategoryKey.DOCUMENTS,
                name = "Document storage locations known & accessible",
                maxPts = 2.0,
                awardedPts = 2.0 * locRatio,
                status = statusFromRatio(locRatio, docs.isNotEmpty()),
                verStatus = if (locRatio >= 1.0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestDocTs,
                reviewMonths = reviewIntervals.propertyMonths,
                action = if (locRatio >= 1.0) "" else "Specify physical storage location or attach encrypted PDFs",
                record = if (docs.isEmpty()) "No documents yet" else "$docsWithLocation/${docs.size} accessible"
            )
            if (docs.isNotEmpty() && docsWithLocation < docs.size) {
                recommendations += ReadinessRecommendation(
                    id = "rec_doc_locations",
                    priority = RecommendationPriority.LOW,
                    category = ReadinessCategoryKey.DOCUMENTS,
                    whatIsMissing = "Update physical document locations (${docs.size - docsWithLocation} entries)",
                    whyItMatters = "Knowing the exact file cabinet, safe, or bank locker saves families hours of searching.",
                    affectedRecord = docs.filter { it.physicalLocation.isBlank() && it.internalFileName.isBlank() }.take(3).joinToString { it.title },
                    howToFix = "Edit the document entry to record where the original paper copy is stored.",
                    targetSection = VaultSection.DOCUMENTS,
                    actionLabel = "Update Docs"
                )
            }
            checks
        }

        // ============================================================
        // I. EMERGENCY PREPAREDNESS (10 pts)
        // ============================================================
        val emergCat = buildCategory(
            category = ReadinessCategoryKey.EMERGENCY_PREP,
            naReasons = naReasons
        ) {
            val checks = mutableListOf<ReadinessCheckItem>()
            val hasContacts = ctcs.isNotEmpty()
            val latestContactTs = ctcs.maxOfOrNull { it.updatedAt } ?: 0L

            checks += checkItem(
                id = "em_contacts",
                cat = ReadinessCategoryKey.EMERGENCY_PREP,
                name = "Emergency family contacts recorded",
                maxPts = 2.0,
                awardedPts = if (hasContacts) 2.0 else 0.0,
                status = if (hasContacts) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasContacts) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestContactTs,
                reviewMonths = reviewIntervals.contactMonths,
                action = if (hasContacts) "" else "Add trusted family & institutional emergency contacts",
                record = "${ctcs.size} contact(s)"
            )
            if (!hasContacts) {
                criticalGaps += CriticalGapAlert(
                    id = "gap_no_emergency_contact",
                    title = "No emergency contact recorded",
                    detail = "There are no emergency family or institutional contacts saved in your vault directory.",
                    affectedRecords = "Emergency Contacts",
                    targetSection = VaultSection.CONTACTS,
                    actionLabel = "Add Contact"
                )
                recommendations += ReadinessRecommendation(
                    id = "rec_no_emergency_contact",
                    priority = RecommendationPriority.CRITICAL,
                    category = ReadinessCategoryKey.EMERGENCY_PREP,
                    whatIsMissing = "No emergency contact recorded",
                    whyItMatters = "Your family needs one-tap phone numbers for trusted relatives, banks, and advisers.",
                    affectedRecord = "Emergency Contacts",
                    howToFix = "Add at least one trusted family contact and key institutional contacts.",
                    targetSection = VaultSection.CONTACTS,
                    actionLabel = "Add Contact"
                )
            }

            val hasBankInsAdvisers = ctcs.any {
                it.roleCategory in listOf("Bank Contact", "Insurance Helpline", "Insurance Agent", "CA", "Lawyer", "Financial Adviser")
            }
            checks += checkItem(
                id = "em_advisers",
                cat = ReadinessCategoryKey.EMERGENCY_PREP,
                name = "Bank, claim & professional advisers listed (CA/Lawyer/Adviser)",
                maxPts = 1.5,
                awardedPts = if (hasBankInsAdvisers) 1.5 else 0.0,
                status = if (hasBankInsAdvisers) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasBankInsAdvisers) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = latestContactTs,
                reviewMonths = reviewIntervals.contactMonths,
                action = if (hasBankInsAdvisers) "" else "Add your CA, lawyer, bank manager, or insurance agent",
                record = if (hasBankInsAdvisers) "Listed" else "Not listed"
            )

            val guideNotes = instructions.filter { !it.isChecklistItem && it.content.isNotBlank() }
            val hasInstructions = guideNotes.isNotEmpty()
            checks += checkItem(
                id = "em_instructions",
                cat = ReadinessCategoryKey.EMERGENCY_PREP,
                name = "Family emergency instructions written",
                maxPts = 2.0,
                awardedPts = if (hasInstructions) 2.0 else 0.0,
                status = if (hasInstructions) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (hasInstructions) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = guideNotes.maxOfOrNull { it.updatedAt } ?: 0L,
                reviewMonths = reviewIntervals.contactMonths,
                action = if (hasInstructions) "" else "Write clear step-by-step instructions for your family",
                record = "${guideNotes.size} note(s)"
            )
            if (!hasInstructions) {
                criticalGaps += CriticalGapAlert(
                    id = "gap_no_instructions",
                    title = "No family emergency instructions written",
                    detail = "No step-by-step guidance explaining where documents are kept and whom to call first.",
                    affectedRecords = "Emergency Guide",
                    targetSection = VaultSection.INSTRUCTIONS,
                    actionLabel = "Write Guide"
                )
                recommendations += ReadinessRecommendation(
                    id = "rec_no_instructions",
                    priority = RecommendationPriority.CRITICAL,
                    category = ReadinessCategoryKey.EMERGENCY_PREP,
                    whatIsMissing = "No emergency instructions recorded",
                    whyItMatters = "Clear written instructions guide family members calmly through the first 30 days of an emergency.",
                    affectedRecord = "Emergency Instructions",
                    howToFix = "Add instructions covering physical file locations, insurance claim steps, and recurring bills.",
                    targetSection = VaultSection.INSTRUCTIONS,
                    actionLabel = "Add Instructions"
                )
            }

            val reportFresh = lastVaultReportAt > 0L && (nowMillis - lastVaultReportAt) <= monthsToMs(6)
            val reportExists = lastVaultReportAt > 0L
            checks += checkItem(
                id = "em_report",
                cat = ReadinessCategoryKey.EMERGENCY_PREP,
                name = "Latest Family Emergency PDF Report generated (within 6 months)",
                maxPts = 1.5,
                awardedPts = when {
                    reportFresh -> 1.5
                    reportExists -> 0.75
                    else -> 0.0
                },
                status = when {
                    reportFresh -> ReadinessCheckStatus.COMPLETED
                    reportExists -> ReadinessCheckStatus.OUTDATED
                    else -> ReadinessCheckStatus.MISSING
                },
                verStatus = if (reportFresh) VaultVerificationStatus.VERIFIED else if (reportExists) VaultVerificationStatus.OUTDATED else VaultVerificationStatus.MISSING,
                verSource = VaultVerificationSource.DOCUMENT_REVIEWED,
                lastUpdatedAt = lastVaultReportAt,
                reviewMonths = 6,
                action = if (reportFresh) "" else "Generate a fresh password-protected Family PDF Report",
                record = if (reportExists) "Last generated ${formatEpochYmd(lastVaultReportAt)}" else "Never generated"
            )

            val familyKnowsLocation = confirmedChecklistKeys.contains("family_knows_report_location") &&
                (reportExists || docs.any { it.physicalLocation.isNotBlank() } || hasInstructions)
            checks += checkItem(
                id = "em_family_aware",
                cat = ReadinessCategoryKey.EMERGENCY_PREP,
                name = "Family members know where important records & report are stored",
                maxPts = 1.5,
                awardedPts = if (familyKnowsLocation) 1.5 else 0.0,
                status = if (familyKnowsLocation) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (familyKnowsLocation) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = if (familyKnowsLocation) nowMillis else 0L,
                reviewMonths = 6,
                action = if (familyKnowsLocation) "" else "Confirm in the Family Readiness Checklist once shared with family",
                record = if (familyKnowsLocation) "Owner confirmed" else "Pending confirmation"
            )

            val activeTrusted = trustedContacts.count { !it.isRevoked }
            checks += checkItem(
                id = "em_trusted",
                cat = ReadinessCategoryKey.EMERGENCY_PREP,
                name = "Trusted contact / authorised access arrangement configured",
                maxPts = 1.5,
                awardedPts = if (activeTrusted > 0) 1.5 else 0.0,
                status = if (activeTrusted > 0) ReadinessCheckStatus.COMPLETED else ReadinessCheckStatus.MISSING,
                verStatus = if (activeTrusted > 0) VaultVerificationStatus.VERIFIED else VaultVerificationStatus.NEEDS_REVIEW,
                verSource = VaultVerificationSource.USER_CONFIRMED,
                lastUpdatedAt = trustedContacts.maxOfOrNull { it.grantedAt } ?: 0L,
                reviewMonths = reviewIntervals.contactMonths,
                action = if (activeTrusted > 0) "" else "Configure an authorised trusted contact in Access & Audit",
                record = if (activeTrusted > 0) "$activeTrusted active trusted contact(s)" else "None configured"
            )
            checks
        }

        // ============================================================
        // AGGREGATE WEIGHTED SCORE WITH TRANSPARENT DENOMINATOR
        // ============================================================
        val allCategories = listOf(familyCat, bankCat, invCat, insCat, propCat, liabCat, nomineeCat, docsCat, emergCat)
        val excludedCategories = allCategories.filter { it.isNotApplicable }.map { it.category }
        val applicableCategories = allCategories.filter { !it.isNotApplicable }
        val effectiveDenominator = applicableCategories.sumOf { it.maxWeightPoints }
        val rawWeightedEarned = applicableCategories.sumOf { it.earnedWeightPoints }
        val overallScore = if (effectiveDenominator <= 0) 0
        else ((rawWeightedEarned / effectiveDenominator.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)

        val applicableChecks = applicableCategories.flatMap { it.checks }
        val completedChecks = applicableChecks.count { it.status == ReadinessCheckStatus.COMPLETED }
        val pendingChecks = applicableChecks.count { it.status != ReadinessCheckStatus.COMPLETED && it.status != ReadinessCheckStatus.NOT_APPLICABLE }

        // ============================================================
        // 12-ITEM EVIDENCE-GATED INTERACTIVE CHECKLIST
        // ============================================================
        val checklist = buildChecklist(
            banks = banks,
            investments = invs,
            insurances = ins,
            assets = asts,
            liabilities = liabs,
            documents = docs,
            contacts = ctcs,
            instructions = instructions,
            lastVaultReportAt = lastVaultReportAt,
            confirmedKeys = confirmedChecklistKeys,
            nominees = nominees
        )

        val sortedRecs = recommendations.sortedWith(
            compareBy<ReadinessRecommendation> { it.priority.sortOrder }
                .thenBy { it.category.ordinal }
        )

        val aggregationNote = if (selectedMember == null) {
            "Family-wide readiness evaluates all unique family records once across 9 weighted categories " +
                "(deduplicating $sharedCount shared/joint record(s)) rather than taking a simple average of member scores."
        } else {
            "Individual readiness evaluates records owned by ${selectedMember.fullName} plus shared/joint records where they are named."
        }

        return FamilyReadinessAssessment(
            scopeKey = scopeKey,
            scopeLabel = scopeLabel,
            assessedAt = nowMillis,
            assessedDateYmd = formatEpochYmd(nowMillis),
            overallScore = overallScore,
            rawWeightedEarned = rawWeightedEarned,
            effectiveDenominator = effectiveDenominator,
            excludedCategories = excludedCategories,
            classification = ReadinessClassification.fromScore(overallScore),
            completedChecks = completedChecks,
            pendingChecks = pendingChecks,
            criticalIssuesCount = criticalGaps.size,
            outdatedRecordsCount = outdatedRecordsCount,
            sharedRecordsCount = sharedCount,
            categories = allCategories,
            recommendations = sortedRecs,
            criticalGaps = criticalGaps,
            checklist = checklist,
            memberScores = emptyList(),
            aggregationExplanation = aggregationNote
        )
    }

    private fun buildCategory(
        category: ReadinessCategoryKey,
        naReasons: Map<String, String>,
        note: String = "",
        checksBuilder: () -> List<ReadinessCheckItem>
    ): CategoryReadinessScore {
        val isNa = naReasons.containsKey(category.name)
        if (isNa) {
            return CategoryReadinessScore(
                category = category,
                isNotApplicable = true,
                naReason = naReasons[category.name].orEmpty(),
                earnedWeightPoints = 0.0,
                maxWeightPoints = category.weight,
                rawPointsEarned = 0.0,
                rawPointsMax = 0.0,
                completionPct = 100,
                completedChecks = 0,
                missingItemsCount = 0,
                outdatedItemsCount = 0,
                checks = emptyList(),
                note = note
            )
        }
        val checks = checksBuilder()
        val rawMax = checks.sumOf { it.maxPoints }
        val rawEarned = checks.sumOf { it.awardedPoints }.coerceIn(0.0, rawMax)
        val earnedWeight = if (rawMax > 0.0) (rawEarned / rawMax) * category.weight.toDouble() else 0.0
        val pct = if (rawMax > 0.0) ((rawEarned / rawMax) * 100.0).roundToInt().coerceIn(0, 100) else 0
        return CategoryReadinessScore(
            category = category,
            isNotApplicable = false,
            earnedWeightPoints = earnedWeight,
            maxWeightPoints = category.weight,
            rawPointsEarned = rawEarned,
            rawPointsMax = rawMax,
            completionPct = pct,
            completedChecks = checks.count { it.status == ReadinessCheckStatus.COMPLETED },
            missingItemsCount = checks.count { it.status == ReadinessCheckStatus.MISSING || it.status == ReadinessCheckStatus.PARTIAL },
            outdatedItemsCount = checks.count { it.status == ReadinessCheckStatus.OUTDATED },
            checks = checks,
            note = note
        )
    }

    private fun buildChecklist(
        banks: List<VaultBankAccount>,
        investments: List<VaultInvestment>,
        insurances: List<VaultInsurance>,
        assets: List<VaultAsset>,
        liabilities: List<VaultLiability>,
        documents: List<VaultDocument>,
        contacts: List<VaultContact>,
        instructions: List<VaultInstruction>,
        lastVaultReportAt: Long,
        confirmedKeys: Set<String>,
        nominees: List<VaultNominee> = emptyList()
    ): List<ReadinessChecklistItem> {
        fun item(
            key: String,
            label: String,
            cat: ReadinessCategoryKey,
            hasEvidence: Boolean,
            evidence: String,
            requiresManual: Boolean = false
        ): ReadinessChecklistItem {
            val isCompleted = if (requiresManual) hasEvidence && confirmedKeys.contains(key) else hasEvidence
            return ReadinessChecklistItem(
                key = key,
                label = label,
                category = cat,
                hasSupportingEvidence = hasEvidence,
                evidenceSummary = evidence,
                requiresManualConfirmation = requiresManual,
                isCompleted = isCompleted,
                targetSection = cat.targetSection
            )
        }

        val nomByKey = nominees.groupBy { it.recordType to it.recordId }
        fun hasNom(type: String, id: Long, legacyName: String): Boolean {
            val list = nomByKey[type to id].orEmpty()
            if (list.any { it.status == VaultNomineeStatus.NOT_APPLICABLE }) return true
            if (list.any { it.status != VaultNomineeStatus.NOT_APPLICABLE && it.fullName.isNotBlank() }) return true
            return legacyName.isNotBlank()
        }

        val hasTerm = insurances.any { it.section.contains("Term", true) || it.section.contains("Life", true) }
        val hasHealth = insurances.any { it.section.contains("Health", true) }
        val allNomineesSet = (banks.isNotEmpty() || insurances.isNotEmpty() || investments.isNotEmpty()) &&
            banks.all { hasNom(VaultNomineeRecordType.BANK, it.id, it.nomineeName) } &&
            insurances.all { hasNom(VaultNomineeRecordType.INSURANCE, it.id, it.nomineeName) } &&
            investments.all { hasNom(VaultNomineeRecordType.INVESTMENT, it.id, it.nomineeName) }
        val hasInstructions = instructions.any { !it.isChecklistItem && it.content.isNotBlank() }
        val hasReport = lastVaultReportAt > 0L

        return listOf(
            item("chk_banks", "All known bank accounts documented", ReadinessCategoryKey.BANK_ACCOUNTS, banks.isNotEmpty(), if (banks.isNotEmpty()) "${banks.size} bank account(s) saved" else "Add bank accounts first", requiresManual = true),
            item("chk_investments", "All known investment accounts documented", ReadinessCategoryKey.INVESTMENTS, investments.isNotEmpty(), if (investments.isNotEmpty()) "${investments.size} holding(s) saved" else "Add investments or retirement accounts first", requiresManual = true),
            item("chk_term", "Term insurance policies recorded", ReadinessCategoryKey.INSURANCE, hasTerm, if (hasTerm) "Term life policy documented" else "No Term Life policy recorded"),
            item("chk_health", "Health insurance policies recorded", ReadinessCategoryKey.INSURANCE, hasHealth, if (hasHealth) "Health policy documented" else "No Health policy recorded"),
            item("chk_nominees", "Nominee information reviewed", ReadinessCategoryKey.NOMINEES, allNomineesSet, if (allNomineesSet) "All recorded accounts & policies have nominees" else "Some accounts/policies are still missing nominees"),
            item("chk_documents", "Important documents organised", ReadinessCategoryKey.DOCUMENTS, documents.isNotEmpty(), if (documents.isNotEmpty()) "${documents.size} document(s) in vault" else "Add documents or physical file locations first", requiresManual = true),
            item("chk_property", "Property information documented", ReadinessCategoryKey.PROPERTY_ASSETS, assets.isNotEmpty(), if (assets.isNotEmpty()) "${assets.size} property/asset record(s)" else "Add owned property/assets first", requiresManual = true),
            item("chk_loans", "Loan information updated", ReadinessCategoryKey.LOANS_LIABILITIES, liabilities.isNotEmpty(), if (liabilities.isNotEmpty()) "${liabilities.size} loan/card record(s)" else "Add active loans or cards first", requiresManual = true),
            item("chk_contacts", "Emergency contacts available", ReadinessCategoryKey.EMERGENCY_PREP, contacts.isNotEmpty(), if (contacts.isNotEmpty()) "${contacts.size} emergency contact(s)" else "Add emergency contacts first"),
            item("chk_instructions", "Emergency instructions prepared", ReadinessCategoryKey.EMERGENCY_PREP, hasInstructions, if (hasInstructions) "Emergency instructions written" else "Write family emergency instructions first"),
            item("chk_report", "Latest family report generated", ReadinessCategoryKey.EMERGENCY_PREP, hasReport, if (hasReport) "Generated on ${MoneyUtils.formatTimestampDmy(lastVaultReportAt)}" else "Generate a Family PDF Report first"),
            item(
                "family_knows_report_location",
                "Family members know where the emergency report is stored",
                ReadinessCategoryKey.EMERGENCY_PREP,
                hasReport || hasInstructions || documents.any { it.physicalLocation.isNotBlank() },
                if (hasReport || hasInstructions) "Confirm once you have informed your family" else "Generate a report or add instructions first",
                requiresManual = true
            )
        )
    }

    fun buildSnapshotEntity(
        assessment: FamilyReadinessAssessment,
        previousSnapshot: VaultReadinessSnapshotEntity?
    ): VaultReadinessSnapshotEntity {
        val catJson = assessment.categories.joinToString(prefix = "{", postfix = "}") { c ->
            val rounded = if (c.isNotApplicable) -1 else c.earnedWeightPoints.roundToInt()
            "\"${c.category.name}\":$rounded"
        }
        val delta = previousSnapshot?.let { compareWithSnapshot(assessment, it) }
        return VaultReadinessSnapshotEntity(
            id = com.example.domain.IdGenerator.nextId(),
            recordedAt = assessment.assessedAt,
            dateYmd = assessment.assessedDateYmd,
            scopeKey = assessment.scopeKey,
            overallScore = assessment.overallScore,
            effectiveDenominator = assessment.effectiveDenominator,
            completedChecks = assessment.completedChecks,
            pendingChecks = assessment.pendingChecks,
            criticalIssues = assessment.criticalIssuesCount,
            outdatedRecords = assessment.outdatedRecordsCount,
            categoryScoresJson = catJson,
            excludedCategoriesCsv = assessment.excludedCategories.joinToString(",") { it.name },
            completedActionSummary = delta?.completedActions?.take(3)?.joinToString("; ").orEmpty(),
            newGapsSummary = delta?.newGaps?.take(3)?.joinToString("; ").orEmpty()
        )
    }

    fun compareWithSnapshot(
        current: FamilyReadinessAssessment,
        previous: VaultReadinessSnapshotEntity
    ): ReadinessHistoryDelta {
        val prevMap = parseCategoryScoresJson(previous.categoryScoresJson)
        val catDeltas = mutableMapOf<ReadinessCategoryKey, Int>()
        val improved = mutableListOf<String>()
        val declined = mutableListOf<String>()

        current.categories.forEach { cat ->
            if (!cat.isNotApplicable) {
                val currPts = cat.earnedWeightPoints.roundToInt()
                val prevPts = prevMap[cat.category.name]
                if (prevPts != null && prevPts >= 0) {
                    val diff = currPts - prevPts
                    catDeltas[cat.category] = diff
                    if (diff > 0) improved += "${cat.category.shortTitle} (+$diff)"
                    else if (diff < 0) declined += "${cat.category.shortTitle} ($diff)"
                }
            }
        }

        return ReadinessHistoryDelta(
            previousScore = previous.overallScore,
            currentScore = current.overallScore,
            delta = current.overallScore - previous.overallScore,
            previousDateYmd = previous.dateYmd,
            categoryDeltas = catDeltas,
            completedActions = improved,
            newGaps = declined
        )
    }

    fun parseCategoryScoresJson(json: String): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        val regex = Regex(""""([A-Z_]+)"\s*:\s*(-?\d+)""")
        regex.findAll(json).forEach { m ->
            map[m.groupValues[1]] = m.groupValues[2].toIntOrNull() ?: 0
        }
        return map
    }

    private fun countRecordsForMember(
        member: VaultMember,
        banks: List<VaultBankAccount>,
        investments: List<VaultInvestment>,
        insurances: List<VaultInsurance>,
        assets: List<VaultAsset>,
        liabilities: List<VaultLiability>,
        documents: List<VaultDocument>
    ): Pair<Int, Int> {
        val lower = member.fullName.trim().lowercase()
        val owned = banks.count { it.memberId == member.id } +
            investments.count { it.memberId == member.id } +
            insurances.count { it.memberId == member.id } +
            assets.count { it.memberId == member.id } +
            liabilities.count { it.memberId == member.id } +
            documents.count { it.memberId == member.id }
        val shared = banks.count { it.memberId != member.id && lower.isNotBlank() && it.jointHolder.lowercase().contains(lower) } +
            investments.count { it.memberId != member.id && lower.isNotBlank() && it.jointHolder.lowercase().contains(lower) } +
            insurances.count { it.memberId != member.id && (it.planType.equals("Family Floater", true) || (lower.isNotBlank() && it.lifeAssuredOrMembers.lowercase().contains(lower))) } +
            assets.count { it.memberId != member.id && lower.isNotBlank() && it.jointOwner.lowercase().contains(lower) } +
            liabilities.count { it.memberId != member.id && lower.isNotBlank() && it.coBorrower.lowercase().contains(lower) }
        return (owned + shared) to shared
    }

    private fun checkItem(
        id: String,
        cat: ReadinessCategoryKey,
        name: String,
        maxPts: Double,
        awardedPts: Double,
        status: ReadinessCheckStatus,
        verStatus: String,
        verSource: String,
        lastUpdatedAt: Long,
        reviewMonths: Int,
        action: String,
        record: String
    ): ReadinessCheckItem {
        val nextReview = if (lastUpdatedAt > 0L) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = lastUpdatedAt
                add(Calendar.MONTH, reviewMonths)
            }
            formatEpochYmd(cal.timeInMillis)
        } else ""
        return ReadinessCheckItem(
            id = id,
            category = cat,
            name = name,
            maxPoints = maxPts,
            awardedPoints = awardedPts.coerceIn(0.0, maxPts),
            status = status,
            verificationStatus = verStatus,
            verificationSource = verSource,
            lastUpdatedAt = lastUpdatedAt,
            nextReviewDateYmd = nextReview,
            actionRequired = action,
            relatedRecord = record
        )
    }

    private fun ratio(num: Int, den: Int): Double = if (den <= 0) 0.0 else (num.toDouble() / den.toDouble()).coerceIn(0.0, 1.0)

    private fun statusFromRatio(r: Double, hasBaseRecords: Boolean): ReadinessCheckStatus = when {
        !hasBaseRecords -> ReadinessCheckStatus.MISSING
        r >= 0.999 -> ReadinessCheckStatus.COMPLETED
        r > 0.0 -> ReadinessCheckStatus.PARTIAL
        else -> ReadinessCheckStatus.MISSING
    }

    private fun monthsToMs(months: Int): Long = TimeUnit.DAYS.toMillis(months.toLong().coerceAtLeast(1L) * 30L)

    private fun parseYmdMillis(ymd: String): Long? {
        return try {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(ymd.trim())?.time
        } catch (_: Exception) {
            null
        }
    }
}
