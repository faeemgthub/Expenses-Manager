package com.example.vault.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object VaultVerificationStatus {
    const val VERIFIED = "VERIFIED"
    const val ESTIMATE = "ESTIMATE"
    const val NEEDS_REVIEW = "NEEDS_REVIEW"
    const val OUTDATED = "OUTDATED"
    const val MISSING = "MISSING"
    const val NOT_APPLICABLE = "NOT_APPLICABLE"

    val ALL = listOf(VERIFIED, ESTIMATE, NEEDS_REVIEW)

    fun label(status: String): String = when (status) {
        VERIFIED -> "Document Reviewed"
        ESTIMATE -> "User Confirmed"
        NEEDS_REVIEW -> "Needs Verification"
        OUTDATED -> "Outdated"
        MISSING -> "Missing Information"
        NOT_APPLICABLE -> "Not Applicable"
        else -> "User Confirmed"
    }
}

object VaultVerificationSource {
    const val USER_CONFIRMED = "USER_CONFIRMED"
    const val DOCUMENT_REVIEWED = "DOCUMENT_REVIEWED"
    const val INSTITUTION_CONFIRMED = "INSTITUTION_CONFIRMED"

    fun label(source: String): String = when (source) {
        INSTITUTION_CONFIRMED -> "Institution Confirmed"
        DOCUMENT_REVIEWED -> "Document Reviewed"
        else -> "User Confirmed"
    }

    fun fromStatus(status: String, hasLinkedDoc: Boolean = false): String = when {
        status == VaultVerificationStatus.VERIFIED && hasLinkedDoc -> DOCUMENT_REVIEWED
        status == VaultVerificationStatus.VERIFIED -> USER_CONFIRMED
        else -> USER_CONFIRMED
    }
}

object VaultConstants {
    val RELATIONSHIPS = listOf("Self", "Spouse", "Father", "Mother", "Son", "Daughter", "Sibling", "Other")

    val BANK_ACCOUNT_TYPES = listOf(
        "Savings Account",
        "Current Account",
        "Salary Account",
        "Fixed Deposit",
        "Recurring Deposit",
        "Joint Account",
        "Bank Locker"
    )

    val DEFAULT_INVESTMENT_CATEGORIES = listOf(
        "Mutual Funds",
        "Demat & Shares",
        "EPF",
        "NPS",
        "PPF",
        "Sovereign Gold Bonds",
        "Bonds",
        "ETFs",
        "Shares",
        "Gold",
        "Other Retirement"
    )

    val INSURANCE_SECTIONS = listOf(
        "Term Life",
        "Health",
        "Personal Accident",
        "Vehicle",
        "Home",
        "Travel",
        "Other"
    )

    val ASSET_TYPES = listOf(
        "Residential Property",
        "Commercial Property",
        "Land & Plot",
        "Vehicle",
        "Gold & Jewellery",
        "Physical Valuables",
        "Other Asset"
    )

    val LIABILITY_TYPES = listOf(
        "Home Loan",
        "Personal Loan",
        "Vehicle Loan",
        "Education Loan",
        "Credit Card",
        "Other Liability"
    )

    val DOCUMENT_CATEGORIES = listOf(
        "Aadhaar",
        "PAN",
        "Passport",
        "Birth Certificate",
        "Marriage Certificate",
        "Property Registry",
        "Will",
        "Insurance Policy",
        "Bank Statement",
        "Investment Statement",
        "NPS Statement",
        "EPF Document",
        "Loan Document",
        "Other Legal"
    )

    val CONTACT_ROLES = listOf(
        "Bank Contact",
        "Insurance Helpline",
        "Insurance Agent",
        "CA",
        "Lawyer",
        "Financial Adviser",
        "Employer HR",
        "Trusted Family",
        "Property Contact"
    )

    val INSTRUCTION_CATEGORIES = listOf(
        "Physical Documents",
        "Financial Records",
        "Insurance Claims",
        "Investment Statements",
        "Loan Providers",
        "Will Location",
        "Key Professionals",
        "Recurring Responsibilities",
        "Emergency Checklist"
    )

    val TRUSTED_SCOPES = listOf(
        "OVERVIEW" to "Family Overview",
        "BANKS" to "Bank Accounts & Deposits",
        "INVESTMENTS" to "Investments & Retirement",
        "INSURANCE" to "Insurance Policies",
        "ASSETS" to "Property & Physical Assets",
        "LIABILITIES" to "Loans & Liabilities",
        "NOMINEES" to "Nominee Directory",
        "CONTACTS" to "Emergency Contacts",
        "DOCUMENTS" to "Document Directory",
        "INSTRUCTIONS" to "Emergency Instructions"
    )
}

@Entity(tableName = "vault_members")
data class VaultMemberEntity(
    @PrimaryKey val id: Long,
    val fullName: String,
    val relationship: String = "Self",
    val dateOfBirth: String = "",
    val mobileEnc: String = "",
    val emailEnc: String = "",
    val addressEnc: String = "",
    val emergencyContactEnc: String = "",
    val idRefsEnc: String = "",
    val photoFileName: String = "",
    val consentConfirmed: Boolean = true,
    val consentNote: String = "",
    val notesEnc: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.ESTIMATE
)

@Entity(
    tableName = "vault_bank_accounts",
    indices = [Index(value = ["memberId"], name = "index_vault_bank_accounts_memberId")]
)
data class VaultBankAccountEntity(
    @PrimaryKey val id: Long,
    val memberId: Long,
    val linkedExpenseAccountId: Long? = null,
    val bankName: String,
    val branch: String = "",
    val accountHolder: String = "",
    val accountType: String = "Savings Account",
    val accountNumberEnc: String = "",
    val maskedAccountNumber: String = "",
    val ifscEnc: String = "",
    val jointHolder: String = "",
    val nomineeName: String = "",
    val nomineeRelationship: String = "",
    val nomineeContactEnc: String = "",
    val nomineeVerifiedDate: String = "",
    val internetBankingUrl: String = "",
    val branchContactEnc: String = "",
    val approxBalance: Double = 0.0,
    val investmentAmount: Double = 0.0,
    val maturityAmount: Double = 0.0,
    val maturityDate: String = "",
    val documentId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.ESTIMATE
)

@Entity(
    tableName = "vault_investments",
    indices = [Index(value = ["memberId"], name = "index_vault_investments_memberId")]
)
data class VaultInvestmentEntity(
    @PrimaryKey val id: Long,
    val memberId: Long,
    val category: String = "Mutual Funds",
    val institutionName: String,
    val schemeOrPortfolioName: String = "",
    val accountOrFolioEnc: String = "",
    val maskedAccountOrFolio: String = "",
    val secondaryIdEnc: String = "",
    val holderName: String = "",
    val jointHolder: String = "",
    val nomineeName: String = "",
    val nomineeRelationship: String = "",
    val nomineeContactEnc: String = "",
    val nomineeVerifiedDate: String = "",
    val approxValue: Double = 0.0,
    val statementDate: String = "",
    val maturityDate: String = "",
    val supportContactEnc: String = "",
    val documentId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.ESTIMATE
)

@Entity(
    tableName = "vault_insurances",
    indices = [Index(value = ["memberId"], name = "index_vault_insurances_memberId")]
)
data class VaultInsuranceEntity(
    @PrimaryKey val id: Long,
    val memberId: Long,
    val linkedExpenseInsuranceId: Long? = null,
    val section: String = "Term Life",
    val insurer: String,
    val policyNumberEnc: String = "",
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
    val nomineeContactEnc: String = "",
    val nomineeVerifiedDate: String = "",
    val beneficiaryDetails: String = "",
    val cashlessNetworkOrTpa: String = "",
    val agentContactEnc: String = "",
    val claimHelplineEnc: String = "",
    val documentId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.ESTIMATE
)

@Entity(
    tableName = "vault_assets",
    indices = [Index(value = ["memberId"], name = "index_vault_assets_memberId")]
)
data class VaultAssetEntity(
    @PrimaryKey val id: Long,
    val memberId: Long,
    val assetType: String = "Residential Property",
    val description: String,
    val ownerName: String = "",
    val jointOwner: String = "",
    val purchaseDate: String = "",
    val approxValue: Double = 0.0,
    val documentRefEnc: String = "",
    val storageLocationEnc: String = "",
    val nomineeName: String = "",
    val nomineeRelationship: String = "",
    val nomineeVerifiedDate: String = "",
    val successionNotes: String = "",
    val importantContactEnc: String = "",
    val documentId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.ESTIMATE
)

@Entity(
    tableName = "vault_liabilities",
    indices = [Index(value = ["memberId"], name = "index_vault_liabilities_memberId")]
)
data class VaultLiabilityEntity(
    @PrimaryKey val id: Long,
    val memberId: Long,
    val linkedExpenseLoanId: Long? = null,
    val linkedExpenseCardId: Long? = null,
    val liabilityType: String = "Home Loan",
    val lender: String,
    val loanHolder: String = "",
    val accountRefEnc: String = "",
    val maskedAccountRef: String = "",
    val outstandingPrincipal: Double = 0.0,
    val emi: Double = 0.0,
    val interestRate: Double = 0.0,
    val nextDueDate: String = "",
    val maturityDate: String = "",
    val coBorrower: String = "",
    val guarantor: String = "",
    val lenderContactEnc: String = "",
    val documentId: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.ESTIMATE
)

@Entity(
    tableName = "vault_documents",
    indices = [Index(value = ["memberId"], name = "index_vault_documents_memberId")]
)
data class VaultDocumentEntity(
    @PrimaryKey val id: Long,
    val memberId: Long?,
    val title: String,
    val category: String = "Other Legal",
    val fileNameEnc: String = "",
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

@Entity(
    tableName = "vault_contacts",
    indices = [Index(value = ["memberId"], name = "index_vault_contacts_memberId")]
)
data class VaultContactEntity(
    @PrimaryKey val id: Long,
    val memberId: Long? = null,
    val name: String,
    val roleCategory: String = "Trusted Family",
    val organization: String = "",
    val phoneEnc: String = "",
    val emailEnc: String = "",
    val website: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.VERIFIED
)

@Entity(tableName = "vault_instructions")
data class VaultInstructionEntity(
    @PrimaryKey val id: Long,
    val category: String = "Physical Documents",
    val title: String,
    val contentEnc: String = "",
    val isChecklistItem: Boolean = false,
    val isCompleted: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val verificationStatus: String = VaultVerificationStatus.VERIFIED
)

@Entity(tableName = "vault_trusted_contacts")
data class VaultTrustedContactEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val relationship: String = "",
    val phoneEnc: String = "",
    val emailEnc: String = "",
    val permittedScopes: String = "OVERVIEW,CONTACTS,INSURANCE,INSTRUCTIONS",
    val verificationRequirement: String = "Vault owner authentication & identity check",
    val isRevoked: Boolean = false,
    val grantedAt: Long = System.currentTimeMillis(),
    val revokedAt: Long? = null,
    val notes: String = ""
)

@Entity(tableName = "vault_audit_logs")
data class VaultAuditLogEntity(
    @PrimaryKey val id: Long,
    val timestamp: Long = System.currentTimeMillis(),
    val action: String,
    val actor: String = "Owner",
    val summary: String
)

/**
 * Immutable historical snapshot of Family Financial Readiness Score so past history
 * never mutates when underlying financial records are later updated.
 */
@Entity(tableName = "vault_readiness_snapshots")
data class VaultReadinessSnapshotEntity(
    @PrimaryKey val id: Long,
    val recordedAt: Long = System.currentTimeMillis(),
    val dateYmd: String,
    val scopeKey: String = "FAMILY", // "FAMILY" or "MEMBER:<id>"
    val overallScore: Int,
    val effectiveDenominator: Int = 100,
    val completedChecks: Int = 0,
    val pendingChecks: Int = 0,
    val criticalIssues: Int = 0,
    val outdatedRecords: Int = 0,
    val categoryScoresJson: String = "{}", // JSON map: categoryKey -> rounded score
    val excludedCategoriesCsv: String = "",
    val completedActionSummary: String = "",
    val newGapsSummary: String = ""
)

/**
 * Explicitly user-confirmed Not Applicable categories for Readiness scoring.
 * A category is NEVER auto-excluded merely because records have not yet been entered.
 */
@Entity(tableName = "vault_readiness_na", primaryKeys = ["scopeKey", "categoryKey"])
data class VaultReadinessNaEntity(
    val scopeKey: String, // "FAMILY" or "MEMBER:<id>"
    val categoryKey: String,
    val confirmedAt: Long = System.currentTimeMillis(),
    val reason: String = ""
)

object VaultNomineeRecordType {
    const val BANK = "BANK"
    const val INVESTMENT = "INVESTMENT"
    const val INSURANCE = "INSURANCE"
    const val ASSET = "ASSET"

    val ALL = listOf(BANK, INVESTMENT, INSURANCE, ASSET)

    fun label(type: String): String = when (type) {
        BANK -> "Bank Account"
        INVESTMENT -> "Investment"
        INSURANCE -> "Insurance Policy"
        ASSET -> "Property / Asset"
        else -> "Financial Record"
    }
}

object VaultNomineeStatus {
    const val RECORDED = "RECORDED"
    const val MISSING = "MISSING"
    const val INCOMPLETE = "INCOMPLETE"
    const val VERIFICATION_REQUIRED = "VERIFICATION_REQUIRED"
    const val NOT_APPLICABLE = "NOT_APPLICABLE"

    val EDITABLE = listOf(RECORDED, VERIFICATION_REQUIRED, INCOMPLETE, NOT_APPLICABLE)

    fun label(status: String): String = when (status) {
        RECORDED -> "Nominee Recorded"
        MISSING -> "Nominee Missing"
        INCOMPLETE -> "Incomplete Details"
        VERIFICATION_REQUIRED -> "Verification Required"
        NOT_APPLICABLE -> "Not Applicable"
        else -> "Nominee Recorded"
    }
}

/**
 * Dedicated Family Legacy Vault nominee record linked to a specific Bank Account,
 * Investment, Insurance Policy, or Property/Asset. Supports multiple nominees per record,
 * allocation percentages, minor guardian details, encrypted contact/address/notes, and status tracking.
 */
@Entity(
    tableName = "vault_nominees",
    indices = [
        Index(value = ["recordType", "recordId"], name = "index_vault_nominees_recordType_recordId"),
        Index(value = ["memberId"], name = "index_vault_nominees_memberId")
    ]
)
data class VaultNomineeEntity(
    @PrimaryKey val id: Long,
    val recordType: String, // VaultNomineeRecordType.*
    val recordId: Long,
    val memberId: Long,
    val fullName: String,
    val relationship: String = "",
    val dateOfBirth: String = "", // Canonical YYYY-MM-DD (displayed as DD-MM-YYYY)
    val contactEnc: String = "",
    val addressEnc: String = "",
    val allocationPercent: Double = 100.0,
    val isMinor: Boolean = false,
    val guardianName: String = "",
    val guardianRelationship: String = "",
    val guardianContactEnc: String = "",
    val notesEnc: String = "",
    val status: String = VaultNomineeStatus.RECORDED,
    val verifiedDate: String = "", // Canonical YYYY-MM-DD (displayed as DD-MM-YYYY)
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

