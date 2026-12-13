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
