package com.example.vault.data

/**
 * Decrypted in-memory domain models used strictly while the Family Legacy Vault session is unlocked.
 * Sensitive values remain AES-256-GCM encrypted in Room at rest.
 */

data class VaultMember(
    val id: Long,
    val fullName: String,
    val relationship: String = "Self",
    val dateOfBirth: String = "",
    val mobile: String = "",
    val email: String = "",
    val address: String = "",
    val emergencyContact: String = "",
    val idRefs: String = "",
    val photoFileName: String = "",
    val consentConfirmed: Boolean = true,
    val consentNote: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.ESTIMATE
)

data class VaultBankAccount(
    val id: Long,
    val memberId: Long,
    val linkedExpenseAccountId: Long? = null,
    val bankName: String,
    val branch: String = "",
    val accountHolder: String = "",
    val accountType: String = "Savings Account",
    val accountNumber: String = "",
    val maskedAccountNumber: String = "",
    val ifsc: String = "",
    val jointHolder: String = "",
    val nomineeName: String = "",
    val nomineeRelationship: String = "",
    val nomineeContact: String = "",
    val nomineeVerifiedDate: String = "",
    val internetBankingUrl: String = "",
    val branchContact: String = "",
    val approxBalance: Double = 0.0,
    val maturityDate: String = "",
    val documentId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.ESTIMATE
)

data class VaultInvestment(
    val id: Long,
    val memberId: Long,
    val category: String = "Mutual Funds",
    val institutionName: String,
    val schemeOrPortfolioName: String = "",
    val accountOrFolio: String = "",
    val maskedAccountOrFolio: String = "",
    val secondaryId: String = "",
    val holderName: String = "",
    val jointHolder: String = "",
    val nomineeName: String = "",
    val nomineeRelationship: String = "",
    val nomineeContact: String = "",
    val nomineeVerifiedDate: String = "",
    val approxValue: Double = 0.0,
    val statementDate: String = "",
    val maturityDate: String = "",
    val supportContact: String = "",
    val documentId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.ESTIMATE
)

data class VaultInsurance(
    val id: Long,
    val memberId: Long,
    val linkedExpenseInsuranceId: Long? = null,
    val section: String = "Term Life",
    val insurer: String,
    val policyNumber: String = "",
    val maskedPolicyNumber: String = "",
    val policyholder: String = "",
    val lifeAssuredOrMembers: String = "",
    val planType: String = "Individual",
    val sumAssured: Double = 0.0,
    val commencementDate: String = "",
    val premiumAmount: Double = 0.0,
    val premiumFrequency: String = "Yearly",
    val nextPremiumDueDate: String = "",
    val policyExpiryDate: String = "",
    val nomineeName: String = "",
    val nomineeRelationship: String = "",
    val nomineeContact: String = "",
    val nomineeVerifiedDate: String = "",
    val beneficiaryDetails: String = "",
    val cashlessNetworkOrTpa: String = "",
    val agentContact: String = "",
    val claimHelpline: String = "",
    val documentId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.ESTIMATE,
    val isFromExpenseManager: Boolean = false
)

data class VaultAsset(
    val id: Long,
    val memberId: Long,
    val assetType: String = "Residential Property",
    val description: String,
    val ownerName: String = "",
    val jointOwner: String = "",
    val purchaseDate: String = "",
    val approxValue: Double = 0.0,
    val documentRef: String = "",
    val storageLocation: String = "",
    val nomineeName: String = "",
    val nomineeRelationship: String = "",
    val nomineeVerifiedDate: String = "",
    val successionNotes: String = "",
    val importantContact: String = "",
    val documentId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.ESTIMATE
)

data class VaultLiability(
    val id: Long,
    val memberId: Long,
    val linkedExpenseLoanId: Long? = null,
    val linkedExpenseCardId: Long? = null,
    val liabilityType: String = "Home Loan",
    val lender: String,
    val loanHolder: String = "",
    val accountRef: String = "",
    val maskedAccountRef: String = "",
    val outstandingPrincipal: Double = 0.0,
    val emi: Double = 0.0,
    val interestRate: Double = 0.0,
    val nextDueDate: String = "",
    val maturityDate: String = "",
    val coBorrower: String = "",
    val guarantor: String = "",
    val lenderContact: String = "",
    val documentId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.ESTIMATE,
    val isFromExpenseManager: Boolean = false
)

data class VaultDocument(
    val id: Long,
    val memberId: Long?,
    val title: String,
    val category: String = "Other Legal",
    val internalFileName: String = "",
    val originalFileName: String = "",
    val mimeType: String = "application/pdf",
    val fileSizeBytes: Long = 0L,
    val physicalLocation: String = "",
    val expiryDate: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.VERIFIED
)

data class VaultContact(
    val id: Long,
    val memberId: Long? = null,
    val name: String,
    val roleCategory: String = "Trusted Family",
    val organization: String = "",
    val phone: String = "",
    val email: String = "",
    val website: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.VERIFIED
)

data class VaultInstruction(
    val id: Long,
    val category: String = "Physical Documents",
    val title: String,
    val content: String = "",
    val isChecklistItem: Boolean = false,
    val isCompleted: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.VERIFIED
)

data class VaultTrustedContact(
    val id: Long,
    val name: String,
    val relationship: String = "",
    val phone: String = "",
    val email: String = "",
    val permittedScopes: Set<String> = setOf("OVERVIEW", "CONTACTS", "INSURANCE", "INSTRUCTIONS"),
    val verificationRequirement: String = "Vault owner authentication & identity check",
    val isRevoked: Boolean = false,
    val grantedAt: Long = System.currentTimeMillis(),
    val revokedAt: Long? = null,
    val notes: String = ""
)

data class VaultAuditLog(
    val id: Long,
    val timestamp: Long,
    val action: String,
    val actor: String,
    val summary: String
)

data class VaultNominee(
    val id: Long = 0L,
    val recordType: String, // VaultNomineeRecordType.*
    val recordId: Long,
    val memberId: Long,
    val fullName: String,
    val relationship: String = "",
    val dateOfBirth: String = "", // Canonical YYYY-MM-DD
    val contact: String = "",
    val address: String = "",
    val allocationPercent: Double = 100.0,
    val isMinor: Boolean = false,
    val guardianName: String = "",
    val guardianRelationship: String = "",
    val guardianContact: String = "",
    val notes: String = "",
    val status: String = VaultNomineeStatus.RECORDED,
    val verifiedDate: String = "", // Canonical YYYY-MM-DD
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class NomineeValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val warningMessage: String? = null,
    val totalAllocationAfterSave: Double = 0.0
)

object VaultNomineeValidator {
    fun validate(
        candidate: VaultNominee,
        existingForRecord: List<VaultNominee>,
        todayYmd: String = com.example.domain.MoneyUtils.todayYmd()
    ): NomineeValidationResult {
        if (candidate.status == VaultNomineeStatus.NOT_APPLICABLE) {
            return NomineeValidationResult(isValid = true, totalAllocationAfterSave = 0.0)
        }
        if (candidate.fullName.trim().isEmpty()) {
            return NomineeValidationResult(false, "Enter the nominee's full name.")
        }
        if (candidate.relationship.trim().isEmpty()) {
            return NomineeValidationResult(false, "Select or enter the nominee's relationship.")
        }
        if (candidate.dateOfBirth.isNotBlank()) {
            val dob = candidate.dateOfBirth.trim()
            if (!com.example.domain.MoneyUtils.isValidYmd(dob)) {
                return NomineeValidationResult(false, "Select a valid date of birth.")
            }
            if (dob > todayYmd) {
                return NomineeValidationResult(false, "Date of birth cannot be in the future.")
            }
        }
        if (candidate.verifiedDate.isNotBlank() && !com.example.domain.MoneyUtils.isValidYmd(candidate.verifiedDate.trim())) {
            return NomineeValidationResult(false, "Select a valid verification date.")
        }
        if (candidate.allocationPercent.isNaN() || candidate.allocationPercent <= 0.0 || candidate.allocationPercent > 100.0) {
            return NomineeValidationResult(false, "Allocation percentage must be between 1% and 100%.")
        }
        if (candidate.isMinor) {
            if (candidate.guardianName.trim().isEmpty()) {
                return NomineeValidationResult(false, "Guardian full name is required for a minor nominee.")
            }
            if (candidate.guardianRelationship.trim().isEmpty()) {
                return NomineeValidationResult(false, "Guardian relationship is required for a minor nominee.")
            }
        }
        val otherActive = existingForRecord.filter {
            it.id != candidate.id && it.status != VaultNomineeStatus.NOT_APPLICABLE
        }
        val otherSum = otherActive.sumOf { it.allocationPercent.coerceAtLeast(0.0) }
        val newTotal = com.example.domain.MoneyUtils.round2(otherSum + candidate.allocationPercent)
        if (newTotal > 100.01) {
            val remaining = com.example.domain.MoneyUtils.round2((100.0 - otherSum).coerceAtLeast(0.0))
            return NomineeValidationResult(
                isValid = false,
                errorMessage = "Total nominee allocation cannot exceed 100% (remaining available: ${remaining.toInt()}%).",
                totalAllocationAfterSave = newTotal
            )
        }
        val warning = if (newTotal < 99.99) {
            "Total allocation is ${com.example.domain.MoneyUtils.round2(newTotal)}% — ${com.example.domain.MoneyUtils.round2(100.0 - newTotal)}% unallocated."
        } else null
        return NomineeValidationResult(
            isValid = true,
            warningMessage = warning,
            totalAllocationAfterSave = newTotal
        )
    }

    /** Computes an honest status for a nominee record based on completeness. */
    fun deriveEffectiveStatus(nominee: VaultNominee): String {
        if (nominee.status == VaultNomineeStatus.NOT_APPLICABLE) return VaultNomineeStatus.NOT_APPLICABLE
        if (nominee.fullName.isBlank()) return VaultNomineeStatus.MISSING
        if (nominee.relationship.isBlank() || (nominee.isMinor && nominee.guardianName.isBlank())) {
            return VaultNomineeStatus.INCOMPLETE
        }
        if (nominee.status == VaultNomineeStatus.VERIFICATION_REQUIRED) return VaultNomineeStatus.VERIFICATION_REQUIRED
        if (nominee.verifiedDate.isBlank() && nominee.contact.isBlank()) return VaultNomineeStatus.VERIFICATION_REQUIRED
        return VaultNomineeStatus.RECORDED
    }

    /** Computes the aggregate nominee status for a parent Vault record across dedicated nominees + legacy fallback. */
    fun deriveEffectiveStatus(nominees: List<VaultNominee>, legacyNomineeName: String): String {
        if (nominees.any { it.status == VaultNomineeStatus.NOT_APPLICABLE }) {
            return VaultNomineeStatus.NOT_APPLICABLE
        }
        val active = nominees.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE && it.fullName.isNotBlank() }
        if (active.isNotEmpty()) {
            val statuses = active.map { deriveEffectiveStatus(it) }
            val totalAlloc = active.sumOf { it.allocationPercent.coerceAtLeast(0.0) }
            return when {
                statuses.any { it == VaultNomineeStatus.INCOMPLETE } -> VaultNomineeStatus.INCOMPLETE
                totalAlloc < 99.99 -> VaultNomineeStatus.INCOMPLETE
                statuses.any { it == VaultNomineeStatus.VERIFICATION_REQUIRED } -> VaultNomineeStatus.VERIFICATION_REQUIRED
                else -> VaultNomineeStatus.RECORDED
            }
        }
        return if (legacyNomineeName.isNotBlank()) VaultNomineeStatus.RECORDED else VaultNomineeStatus.MISSING
    }
}

