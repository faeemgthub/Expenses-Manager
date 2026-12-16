package com.example.vault.data

import androidx.room.withTransaction
import com.example.data.ExpenseDatabase
import com.example.domain.IdGenerator
import com.example.vault.security.VaultDecryptionResult
import com.example.vault.security.VaultSecurityManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.Collections

data class VaultDecryptionHealth(
    val failedFieldCount: Int = 0,
    val lastErrorReason: String? = null
)

/**
 * Repository for Family Legacy Vault handling transparent AES-256-GCM encryption on write,
 * structured decryption error tracking on read, overwrite protection for undecryptable ciphertext,
 * audit trail logging, atomic multi-table operations, and v2 encrypted Migration Bundles with attachments.
 */
class VaultRepository(
    private val dao: VaultDao,
    private val db: ExpenseDatabase? = null
) {

    private val failedCiphertextKeys: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val _decryptionHealth = MutableStateFlow(VaultDecryptionHealth())
    val decryptionHealthFlow: StateFlow<VaultDecryptionHealth> = _decryptionHealth.asStateFlow()

    private fun clearDecryptionHealth() {
        failedCiphertextKeys.clear()
        _decryptionHealth.value = VaultDecryptionHealth()
    }

    private fun decryptTracked(storedValue: String): String {
        return VaultSecurityManager.decryptFieldOrReport(storedValue) { err ->
            val key = "${err.javaClass.simpleName}:${storedValue.take(48)}"
            failedCiphertextKeys.add(key)
            _decryptionHealth.value = VaultDecryptionHealth(
                failedFieldCount = failedCiphertextKeys.size,
                lastErrorReason = err.errorMessage ?: "Some encrypted Family Vault fields could not be unlocked with this device's Keystore."
            )
        }
    }

    private suspend fun <T> runAtomic(block: suspend () -> T): T {
        return if (db != null) db.withTransaction { block() } else block()
    }

    val membersFlow: Flow<List<VaultMember>> = dao.observeMembers().map { list -> list.map { it.toDomain() } }
    val bankAccountsFlow: Flow<List<VaultBankAccount>> = dao.observeBankAccounts().map { list -> list.map { it.toDomain() } }
    val investmentsFlow: Flow<List<VaultInvestment>> = dao.observeInvestments().map { list -> list.map { it.toDomain() } }
    val insurancesFlow: Flow<List<VaultInsurance>> = dao.observeInsurances().map { list -> list.map { it.toDomain() } }
    val assetsFlow: Flow<List<VaultAsset>> = dao.observeAssets().map { list -> list.map { it.toDomain() } }
    val liabilitiesFlow: Flow<List<VaultLiability>> = dao.observeLiabilities().map { list -> list.map { it.toDomain() } }
    val documentsFlow: Flow<List<VaultDocument>> = dao.observeDocuments().map { list -> list.map { it.toDomain() } }
    val contactsFlow: Flow<List<VaultContact>> = dao.observeContacts().map { list -> list.map { it.toDomain() } }
    val instructionsFlow: Flow<List<VaultInstruction>> = dao.observeInstructions().map { list -> list.map { it.toDomain() } }
    val trustedContactsFlow: Flow<List<VaultTrustedContact>> = dao.observeTrustedContacts().map { list -> list.map { it.toDomain() } }
    val nomineesFlow: Flow<List<VaultNominee>> = dao.observeNominees().map { list -> list.map { it.toDomain() } }
    val auditLogsFlow: Flow<List<VaultAuditLog>> = dao.observeAuditLogs().map { list ->
        list.map { VaultAuditLog(it.id, it.timestamp, it.action, it.actor, it.summary) }
    }
    val readinessSnapshotsFlow: Flow<List<VaultReadinessSnapshotEntity>> = dao.observeReadinessSnapshots()
    val readinessNaFlow: Flow<List<VaultReadinessNaEntity>> = dao.observeReadinessNa()

    suspend fun saveReadinessSnapshot(snapshot: VaultReadinessSnapshotEntity) {
        dao.insertReadinessSnapshot(snapshot)
    }

    suspend fun setCategoryNotApplicable(
        scopeKey: String,
        categoryKey: String,
        notApplicable: Boolean,
        reason: String = ""
    ) {
        if (notApplicable) {
            dao.upsertReadinessNa(
                VaultReadinessNaEntity(
                    scopeKey = scopeKey,
                    categoryKey = categoryKey,
                    confirmedAt = System.currentTimeMillis(),
                    reason = reason.trim()
                )
            )
            logAudit("READINESS_NA_SET", "Confirmed $categoryKey as Not Applicable ($scopeKey)")
        } else {
            dao.deleteReadinessNa(scopeKey, categoryKey)
            logAudit("READINESS_NA_CLEARED", "Re-enabled $categoryKey in Readiness scoring ($scopeKey)")
        }
    }

    suspend fun logAudit(action: String, summary: String, actor: String = "Owner") {
        dao.insertAuditLog(
            VaultAuditLogEntity(
                id = IdGenerator.nextId(),
                timestamp = System.currentTimeMillis(),
                action = action,
                actor = actor,
                summary = summary
            )
        )
    }

    suspend fun saveMember(member: VaultMember) {
        val now = System.currentTimeMillis()
        val isNew = member.id <= 0L
        val id = if (isNew) IdGenerator.nextId() else member.id
        val existing = if (isNew) null else dao.getMembersOnce().firstOrNull { it.id == id }
        dao.upsertMember(
            VaultMemberEntity(
                id = id,
                fullName = member.fullName.trim(),
                relationship = member.relationship.trim().ifBlank { "Other" },
                dateOfBirth = member.dateOfBirth.trim(),
                mobileEnc = VaultSecurityManager.preserveOrEncryptField(member.mobile, existing?.mobileEnc),
                emailEnc = VaultSecurityManager.preserveOrEncryptField(member.email, existing?.emailEnc),
                addressEnc = VaultSecurityManager.preserveOrEncryptField(member.address, existing?.addressEnc),
                emergencyContactEnc = VaultSecurityManager.preserveOrEncryptField(member.emergencyContact, existing?.emergencyContactEnc),
                idRefsEnc = VaultSecurityManager.preserveOrEncryptField(member.idRefs, existing?.idRefsEnc),
                photoFileName = member.photoFileName.trim(),
                consentConfirmed = member.consentConfirmed,
                consentNote = member.consentNote.trim(),
                notesEnc = VaultSecurityManager.preserveOrEncryptField(member.notes, existing?.notesEnc),
                createdAt = if (isNew) now else member.createdAt,
                updatedAt = now,
                lastVerifiedAt = member.lastVerifiedAt,
                verificationStatus = member.verificationStatus
            )
        )
        logAudit(
            action = if (isNew) "RECORD_CREATED" else "RECORD_UPDATED",
            summary = "Family member profile: ${member.fullName.trim()} (${member.relationship})"
        )
    }

    suspend fun deleteMember(id: Long, name: String) {
        dao.deleteMember(id)
        logAudit("RECORD_DELETED", "Removed family member profile: $name")
    }

    suspend fun saveBankAccount(account: VaultBankAccount) {
        val now = System.currentTimeMillis()
        val isNew = account.id <= 0L
        val id = if (isNew) IdGenerator.nextId() else account.id
        val existing = if (isNew) null else dao.getBankAccountsOnce().firstOrNull { it.id == id }
        val masked = if (account.accountNumber.isNotBlank()) {
            VaultSecurityManager.maskSensitiveNumber(account.accountNumber)
        } else account.maskedAccountNumber.trim().ifBlank { existing?.maskedAccountNumber.orEmpty() }
        dao.upsertBankAccount(
            VaultBankAccountEntity(
                id = id,
                memberId = account.memberId,
                linkedExpenseAccountId = account.linkedExpenseAccountId,
                bankName = account.bankName.trim(),
                branch = account.branch.trim(),
                accountHolder = account.accountHolder.trim(),
                accountType = account.accountType.trim().ifBlank { "Savings Account" },
                accountNumberEnc = VaultSecurityManager.preserveOrEncryptField(account.accountNumber, existing?.accountNumberEnc),
                maskedAccountNumber = masked,
                ifscEnc = VaultSecurityManager.preserveOrEncryptField(account.ifsc.uppercase(), existing?.ifscEnc),
                jointHolder = account.jointHolder.trim(),
                nomineeName = account.nomineeName.trim(),
                nomineeRelationship = account.nomineeRelationship.trim(),
                nomineeContactEnc = VaultSecurityManager.preserveOrEncryptField(account.nomineeContact, existing?.nomineeContactEnc),
                nomineeVerifiedDate = account.nomineeVerifiedDate.trim(),
                internetBankingUrl = account.internetBankingUrl.trim(),
                branchContactEnc = VaultSecurityManager.preserveOrEncryptField(account.branchContact, existing?.branchContactEnc),
                approxBalance = account.approxBalance,
                investmentAmount = account.investmentAmount,
                maturityAmount = account.maturityAmount,
                maturityDate = account.maturityDate.trim(),
                documentId = account.documentId,
                notes = account.notes.trim(),
                createdAt = if (isNew) now else account.createdAt,
                updatedAt = now,
                lastVerifiedAt = account.lastVerifiedAt,
                verificationStatus = account.verificationStatus
            )
        )
        logAudit(
            action = if (isNew) "RECORD_CREATED" else "RECORD_UPDATED",
            summary = "Bank record: ${account.bankName.trim()} (${account.accountType})"
        )
    }

    suspend fun deleteBankAccount(id: Long, label: String) = runAtomic {
        dao.deleteBankAccount(id)
        dao.deleteNomineesForRecord(VaultNomineeRecordType.BANK, id)
        logAudit("RECORD_DELETED", "Deleted bank record: $label")
    }

    suspend fun saveInvestment(investment: VaultInvestment) {
        val now = System.currentTimeMillis()
        val isNew = investment.id <= 0L
        val id = if (isNew) IdGenerator.nextId() else investment.id
        val existing = if (isNew) null else dao.getInvestmentsOnce().firstOrNull { it.id == id }
        val masked = if (investment.accountOrFolio.isNotBlank()) {
            VaultSecurityManager.maskSensitiveNumber(investment.accountOrFolio)
        } else investment.maskedAccountOrFolio.trim().ifBlank { existing?.maskedAccountOrFolio.orEmpty() }
        dao.upsertInvestment(
            VaultInvestmentEntity(
                id = id,
                memberId = investment.memberId,
                category = investment.category.trim().ifBlank { "Mutual Funds" },
                institutionName = investment.institutionName.trim(),
                schemeOrPortfolioName = investment.schemeOrPortfolioName.trim(),
                accountOrFolioEnc = VaultSecurityManager.preserveOrEncryptField(investment.accountOrFolio, existing?.accountOrFolioEnc),
                maskedAccountOrFolio = masked,
                secondaryIdEnc = VaultSecurityManager.preserveOrEncryptField(investment.secondaryId, existing?.secondaryIdEnc),
                holderName = investment.holderName.trim(),
                jointHolder = investment.jointHolder.trim(),
                nomineeName = investment.nomineeName.trim(),
                nomineeRelationship = investment.nomineeRelationship.trim(),
                nomineeContactEnc = VaultSecurityManager.preserveOrEncryptField(investment.nomineeContact, existing?.nomineeContactEnc),
                nomineeVerifiedDate = investment.nomineeVerifiedDate.trim(),
                approxValue = investment.approxValue,
                statementDate = investment.statementDate.trim(),
                maturityDate = investment.maturityDate.trim(),
                supportContactEnc = VaultSecurityManager.preserveOrEncryptField(investment.supportContact, existing?.supportContactEnc),
                documentId = investment.documentId,
                notes = investment.notes.trim(),
                createdAt = if (isNew) now else investment.createdAt,
                updatedAt = now,
                lastVerifiedAt = investment.lastVerifiedAt,
                verificationStatus = investment.verificationStatus
            )
        )
        logAudit(
            action = if (isNew) "RECORD_CREATED" else "RECORD_UPDATED",
            summary = "Investment (${investment.category}): ${investment.institutionName.trim()}"
        )
    }

    suspend fun deleteInvestment(id: Long, label: String) = runAtomic {
        dao.deleteInvestment(id)
        dao.deleteNomineesForRecord(VaultNomineeRecordType.INVESTMENT, id)
        logAudit("RECORD_DELETED", "Deleted investment: $label")
    }

    suspend fun saveInsurance(insurance: VaultInsurance) {
        val now = System.currentTimeMillis()
        val isNew = insurance.id <= 0L
        val id = if (isNew) IdGenerator.nextId() else insurance.id
        val existing = if (isNew) null else dao.getInsurancesOnce().firstOrNull { it.id == id }
        val masked = if (insurance.policyNumber.isNotBlank()) {
            VaultSecurityManager.maskSensitiveNumber(insurance.policyNumber)
        } else insurance.maskedPolicyNumber.trim().ifBlank { existing?.maskedPolicyNumber.orEmpty() }
        dao.upsertInsurance(
            VaultInsuranceEntity(
                id = id,
                memberId = insurance.memberId,
                linkedExpenseInsuranceId = insurance.linkedExpenseInsuranceId,
                section = insurance.section.trim().ifBlank { "Term Life" },
                insurer = insurance.insurer.trim(),
                policyNumberEnc = VaultSecurityManager.preserveOrEncryptField(insurance.policyNumber, existing?.policyNumberEnc),
                maskedPolicyNumber = masked,
                policyholder = insurance.policyholder.trim(),
                lifeAssuredOrMembers = insurance.lifeAssuredOrMembers.trim(),
                planType = insurance.planType.trim().ifBlank { "Individual" },
                sumAssured = insurance.sumAssured,
                commencementDate = insurance.commencementDate.trim(),
                premiumAmount = insurance.premiumAmount,
                premiumFrequency = insurance.premiumFrequency.trim().ifBlank { "Yearly" },
                nextPremiumDueDate = insurance.nextPremiumDueDate.trim(),
                policyExpiryDate = insurance.policyExpiryDate.trim(),
                nomineeName = insurance.nomineeName.trim(),
                nomineeRelationship = insurance.nomineeRelationship.trim(),
                nomineeContactEnc = VaultSecurityManager.preserveOrEncryptField(insurance.nomineeContact, existing?.nomineeContactEnc),
                nomineeVerifiedDate = insurance.nomineeVerifiedDate.trim(),
                beneficiaryDetails = insurance.beneficiaryDetails.trim(),
                cashlessNetworkOrTpa = insurance.cashlessNetworkOrTpa.trim(),
                agentContactEnc = VaultSecurityManager.preserveOrEncryptField(insurance.agentContact, existing?.agentContactEnc),
                claimHelplineEnc = VaultSecurityManager.preserveOrEncryptField(insurance.claimHelpline, existing?.claimHelplineEnc),
                documentId = insurance.documentId,
                notes = insurance.notes.trim(),
                createdAt = if (isNew) now else insurance.createdAt,
                updatedAt = now,
                lastVerifiedAt = insurance.lastVerifiedAt,
                verificationStatus = insurance.verificationStatus
            )
        )
        logAudit(
            action = if (isNew) "RECORD_CREATED" else "RECORD_UPDATED",
            summary = "Insurance (${insurance.section}): ${insurance.insurer.trim()}"
        )
    }

    suspend fun deleteInsurance(id: Long, label: String) = runAtomic {
        dao.deleteInsurance(id)
        dao.deleteNomineesForRecord(VaultNomineeRecordType.INSURANCE, id)
        logAudit("RECORD_DELETED", "Deleted insurance record: $label")
    }

    suspend fun saveAsset(asset: VaultAsset) {
        val now = System.currentTimeMillis()
        val isNew = asset.id <= 0L
        val id = if (isNew) IdGenerator.nextId() else asset.id
        val existing = if (isNew) null else dao.getAssetsOnce().firstOrNull { it.id == id }
        dao.upsertAsset(
            VaultAssetEntity(
                id = id,
                memberId = asset.memberId,
                assetType = asset.assetType.trim().ifBlank { "Residential Property" },
                description = asset.description.trim(),
                ownerName = asset.ownerName.trim(),
                jointOwner = asset.jointOwner.trim(),
                purchaseDate = asset.purchaseDate.trim(),
                approxValue = asset.approxValue,
                documentRefEnc = VaultSecurityManager.preserveOrEncryptField(asset.documentRef, existing?.documentRefEnc),
                storageLocationEnc = VaultSecurityManager.preserveOrEncryptField(asset.storageLocation, existing?.storageLocationEnc),
                nomineeName = asset.nomineeName.trim(),
                nomineeRelationship = asset.nomineeRelationship.trim(),
                nomineeVerifiedDate = asset.nomineeVerifiedDate.trim(),
                successionNotes = asset.successionNotes.trim(),
                importantContactEnc = VaultSecurityManager.preserveOrEncryptField(asset.importantContact, existing?.importantContactEnc),
                documentId = asset.documentId,
                notes = asset.notes.trim(),
                createdAt = if (isNew) now else asset.createdAt,
                updatedAt = now,
                lastVerifiedAt = asset.lastVerifiedAt,
                verificationStatus = asset.verificationStatus
            )
        )
        logAudit(
            action = if (isNew) "RECORD_CREATED" else "RECORD_UPDATED",
            summary = "Asset (${asset.assetType}): ${asset.description.trim()}"
        )
    }

    suspend fun deleteAsset(id: Long, label: String) = runAtomic {
        dao.deleteAsset(id)
        dao.deleteNomineesForRecord(VaultNomineeRecordType.ASSET, id)
        logAudit("RECORD_DELETED", "Deleted asset record: $label")
    }

    suspend fun saveLiability(liability: VaultLiability) {
        val now = System.currentTimeMillis()
        val isNew = liability.id <= 0L
        val id = if (isNew) IdGenerator.nextId() else liability.id
        val existing = if (isNew) null else dao.getLiabilitiesOnce().firstOrNull { it.id == id }
        val masked = if (liability.accountRef.isNotBlank()) {
            VaultSecurityManager.maskSensitiveNumber(liability.accountRef)
        } else liability.maskedAccountRef.trim().ifBlank { existing?.maskedAccountRef.orEmpty() }
        dao.upsertLiability(
            VaultLiabilityEntity(
                id = id,
                memberId = liability.memberId,
                linkedExpenseLoanId = liability.linkedExpenseLoanId,
                linkedExpenseCardId = liability.linkedExpenseCardId,
                liabilityType = liability.liabilityType.trim().ifBlank { "Home Loan" },
                lender = liability.lender.trim(),
                loanHolder = liability.loanHolder.trim(),
                accountRefEnc = VaultSecurityManager.preserveOrEncryptField(liability.accountRef, existing?.accountRefEnc),
                maskedAccountRef = masked,
                outstandingPrincipal = liability.outstandingPrincipal,
                emi = liability.emi,
                interestRate = liability.interestRate,
                nextDueDate = liability.nextDueDate.trim(),
                maturityDate = liability.maturityDate.trim(),
                coBorrower = liability.coBorrower.trim(),
                guarantor = liability.guarantor.trim(),
                lenderContactEnc = VaultSecurityManager.preserveOrEncryptField(liability.lenderContact, existing?.lenderContactEnc),
                documentId = liability.documentId,
                notes = liability.notes.trim(),
                createdAt = if (isNew) now else liability.createdAt,
                updatedAt = now,
                lastVerifiedAt = liability.lastVerifiedAt,
                verificationStatus = liability.verificationStatus
            )
        )
        logAudit(
            action = if (isNew) "RECORD_CREATED" else "RECORD_UPDATED",
            summary = "Liability (${liability.liabilityType}): ${liability.lender.trim()}"
        )
    }

    suspend fun deleteLiability(id: Long, label: String) {
        dao.deleteLiability(id)
        logAudit("RECORD_DELETED", "Deleted liability record: $label")
    }

    suspend fun saveDocument(doc: VaultDocument) {
        val now = System.currentTimeMillis()
        val isNew = doc.id <= 0L
        val id = if (isNew) IdGenerator.nextId() else doc.id
        val existing = if (isNew) null else dao.getDocumentsOnce().firstOrNull { it.id == id }
        dao.upsertDocument(
            VaultDocumentEntity(
                id = id,
                memberId = doc.memberId,
                title = doc.title.trim(),
                category = doc.category.trim().ifBlank { "Other Legal" },
                fileNameEnc = VaultSecurityManager.preserveOrEncryptField(doc.internalFileName, existing?.fileNameEnc),
                originalFileName = doc.originalFileName.trim(),
                mimeType = doc.mimeType.trim().ifBlank { "application/pdf" },
                fileSizeBytes = doc.fileSizeBytes,
                physicalLocation = doc.physicalLocation.trim(),
                expiryDate = doc.expiryDate.trim(),
                notes = doc.notes.trim(),
                createdAt = if (isNew) now else doc.createdAt,
                updatedAt = now,
                lastVerifiedAt = doc.lastVerifiedAt,
                verificationStatus = doc.verificationStatus
            )
        )
        logAudit(
            action = if (isNew) "DOCUMENT_ATTACHED" else "RECORD_UPDATED",
            summary = "Document (${doc.category}): ${doc.title.trim()}"
        )
    }

    suspend fun deleteDocument(id: Long, label: String) {
        dao.deleteDocument(id)
        logAudit("RECORD_DELETED", "Deleted document record: $label")
    }

    suspend fun saveContact(contact: VaultContact) {
        val now = System.currentTimeMillis()
        val isNew = contact.id <= 0L
        val id = if (isNew) IdGenerator.nextId() else contact.id
        val existing = if (isNew) null else dao.getContactsOnce().firstOrNull { it.id == id }
        dao.upsertContact(
            VaultContactEntity(
                id = id,
                memberId = contact.memberId,
                name = contact.name.trim(),
                roleCategory = contact.roleCategory.trim().ifBlank { "Trusted Family" },
                organization = contact.organization.trim(),
                phoneEnc = VaultSecurityManager.preserveOrEncryptField(contact.phone, existing?.phoneEnc),
                emailEnc = VaultSecurityManager.preserveOrEncryptField(contact.email, existing?.emailEnc),
                website = contact.website.trim(),
                notes = contact.notes.trim(),
                createdAt = if (isNew) now else contact.createdAt,
                updatedAt = now,
                lastVerifiedAt = contact.lastVerifiedAt,
                verificationStatus = contact.verificationStatus
            )
        )
        logAudit(
            action = if (isNew) "RECORD_CREATED" else "RECORD_UPDATED",
            summary = "Emergency contact (${contact.roleCategory}): ${contact.name.trim()}"
        )
    }

    suspend fun deleteContact(id: Long, label: String) {
        dao.deleteContact(id)
        logAudit("RECORD_DELETED", "Deleted contact: $label")
    }

    suspend fun saveInstruction(instruction: VaultInstruction) {
        val now = System.currentTimeMillis()
        val isNew = instruction.id <= 0L
        val id = if (isNew) IdGenerator.nextId() else instruction.id
        val existing = if (isNew) null else dao.getInstructionsOnce().firstOrNull { it.id == id }
        dao.upsertInstruction(
            VaultInstructionEntity(
                id = id,
                category = instruction.category.trim().ifBlank { "Physical Documents" },
                title = instruction.title.trim(),
                contentEnc = VaultSecurityManager.preserveOrEncryptField(instruction.content, existing?.contentEnc),
                isChecklistItem = instruction.isChecklistItem,
                isCompleted = instruction.isCompleted,
                sortOrder = instruction.sortOrder,
                createdAt = if (isNew) now else instruction.createdAt,
                updatedAt = now,
                lastVerifiedAt = instruction.lastVerifiedAt,
                verificationStatus = instruction.verificationStatus
            )
        )
        logAudit(
            action = if (isNew) "RECORD_CREATED" else "RECORD_UPDATED",
            summary = "Emergency instruction: ${instruction.title.trim()}"
        )
    }

    suspend fun deleteInstruction(id: Long, label: String) {
        dao.deleteInstruction(id)
        logAudit("RECORD_DELETED", "Deleted emergency instruction: $label")
    }

    suspend fun saveTrustedContact(tc: VaultTrustedContact) {
        val now = System.currentTimeMillis()
        val isNew = tc.id <= 0L
        val id = if (isNew) IdGenerator.nextId() else tc.id
        val existing = if (isNew) null else dao.getTrustedContactsOnce().firstOrNull { it.id == id }
        dao.upsertTrustedContact(
            VaultTrustedContactEntity(
                id = id,
                name = tc.name.trim(),
                relationship = tc.relationship.trim(),
                phoneEnc = VaultSecurityManager.preserveOrEncryptField(tc.phone, existing?.phoneEnc),
                emailEnc = VaultSecurityManager.preserveOrEncryptField(tc.email, existing?.emailEnc),
                permittedScopes = tc.permittedScopes.joinToString(","),
                verificationRequirement = tc.verificationRequirement.trim(),
                isRevoked = tc.isRevoked,
                grantedAt = if (isNew) now else tc.grantedAt,
                revokedAt = tc.revokedAt,
                notes = tc.notes.trim()
            )
        )
        logAudit(
            action = if (tc.isRevoked) "TRUSTED_ACCESS_REVOKED" else "TRUSTED_ACCESS_GRANTED",
            summary = "${if (tc.isRevoked) "Revoked" else "Configured"} trusted contact: ${tc.name.trim()}"
        )
    }

    suspend fun deleteTrustedContact(id: Long, name: String) {
        dao.deleteTrustedContact(id)
        logAudit("TRUSTED_ACCESS_REVOKED", "Removed trusted contact: $name")
    }

    /** Saves a VaultInsurance and returns its assigned Room primary key ID. */
    suspend fun saveInsuranceReturningId(insurance: VaultInsurance): Long {
        val isNew = insurance.id <= 0L
        val id = if (isNew) IdGenerator.nextId() else insurance.id
        saveInsurance(insurance.copy(id = id))
        return id
    }

    suspend fun getNomineesForRecord(recordType: String, recordId: Long): List<VaultNominee> {
        return dao.getNomineesForRecord(recordType, recordId).map { it.toDomain() }
    }

    /** Atomically saves a nominee and synchronises primary nominee summary fields on the parent record. */
    suspend fun saveNominee(nominee: VaultNominee) = runAtomic {
        val now = System.currentTimeMillis()
        val isNew = nominee.id <= 0L
        val id = if (isNew) IdGenerator.nextId() else nominee.id

        // If saving an active nominee, clear any prior NOT_APPLICABLE marker for the same record
        if (nominee.status != VaultNomineeStatus.NOT_APPLICABLE) {
            dao.getNomineesForRecord(nominee.recordType, nominee.recordId)
                .filter { it.status == VaultNomineeStatus.NOT_APPLICABLE }
                .forEach { dao.deleteNominee(it.id) }
        } else {
            // Marking N/A supersedes any prior nominees on this record
            dao.deleteNomineesForRecord(nominee.recordType, nominee.recordId)
        }

        val existing = if (isNew) null else dao.getNomineesForRecord(nominee.recordType, nominee.recordId).firstOrNull { it.id == id }

        val effectiveStatus = if (nominee.status == VaultNomineeStatus.NOT_APPLICABLE) {
            VaultNomineeStatus.NOT_APPLICABLE
        } else {
            nominee.status.ifBlank { VaultNomineeValidator.deriveEffectiveStatus(nominee) }
        }

        dao.upsertNominee(
            VaultNomineeEntity(
                id = id,
                recordType = nominee.recordType,
                recordId = nominee.recordId,
                memberId = nominee.memberId,
                fullName = nominee.fullName.trim(),
                relationship = nominee.relationship.trim(),
                dateOfBirth = nominee.dateOfBirth.trim(),
                contactEnc = VaultSecurityManager.preserveOrEncryptField(nominee.contact, existing?.contactEnc),
                addressEnc = VaultSecurityManager.preserveOrEncryptField(nominee.address, existing?.addressEnc),
                allocationPercent = if (effectiveStatus == VaultNomineeStatus.NOT_APPLICABLE) 0.0 else nominee.allocationPercent.coerceIn(0.0, 100.0),
                isMinor = nominee.isMinor,
                guardianName = if (nominee.isMinor) nominee.guardianName.trim() else "",
                guardianRelationship = if (nominee.isMinor) nominee.guardianRelationship.trim() else "",
                guardianContactEnc = if (nominee.isMinor) {
                    VaultSecurityManager.preserveOrEncryptField(nominee.guardianContact, existing?.guardianContactEnc)
                } else "",
                notesEnc = VaultSecurityManager.preserveOrEncryptField(nominee.notes, existing?.notesEnc),
                status = effectiveStatus,
                verifiedDate = nominee.verifiedDate.trim(),
                createdAt = if (isNew) now else nominee.createdAt,
                updatedAt = now
            )
        )
        syncParentNomineeSummary(nominee.recordType, nominee.recordId)
        val label = if (effectiveStatus == VaultNomineeStatus.NOT_APPLICABLE) {
            "Marked ${VaultNomineeRecordType.label(nominee.recordType)} nominee as Not Applicable"
        } else {
            "Nominee ${nominee.fullName.trim()} (${nominee.allocationPercent.toInt()}%) on ${VaultNomineeRecordType.label(nominee.recordType)}"
        }
        logAudit(if (isNew) "NOMINEE_ADDED" else "NOMINEE_UPDATED", label)
    }

    /** Atomically removes a nominee and updates parent record summary fields. */
    suspend fun deleteNominee(nominee: VaultNominee) = runAtomic {
        dao.deleteNominee(nominee.id)
        syncParentNomineeSummary(nominee.recordType, nominee.recordId)
        logAudit(
            "NOMINEE_DELETED",
            "Removed nominee ${nominee.fullName.ifBlank { "entry" }} from ${VaultNomineeRecordType.label(nominee.recordType)}"
        )
    }

    /** Atomically marks a record's nomination as Not Applicable. */
    suspend fun markRecordNomineeNotApplicable(
        recordType: String,
        recordId: Long,
        memberId: Long,
        reason: String = ""
    ) = saveNominee(
        VaultNominee(
            id = 0L,
            recordType = recordType,
            recordId = recordId,
            memberId = memberId,
            fullName = "Not Applicable",
            relationship = "",
            allocationPercent = 0.0,
            notes = reason.trim(),
            status = VaultNomineeStatus.NOT_APPLICABLE
        )
    )

    private suspend fun syncParentNomineeSummary(recordType: String, recordId: Long) {
        val list = dao.getNomineesForRecord(recordType, recordId).map { it.toDomain() }
        val active = list.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE && it.fullName.isNotBlank() }
        val summaryName = when {
            active.isEmpty() -> ""
            active.size == 1 -> active.first().fullName
            else -> active.joinToString(", ") { "${it.fullName} (${it.allocationPercent.toInt()}%)" }
        }
        val primary = active.firstOrNull()
        val summaryRel = primary?.relationship.orEmpty()
        val latestVerified = active.map { it.verifiedDate }.filter { it.isNotBlank() }.maxOrNull().orEmpty()
        val now = System.currentTimeMillis()

        when (recordType) {
            VaultNomineeRecordType.BANK -> {
                val existing = dao.getBankAccountsOnce().firstOrNull { it.id == recordId } ?: return
                val contactEnc = if (primary == null) "" else VaultSecurityManager.preserveOrEncryptField(primary.contact, existing.nomineeContactEnc)
                dao.upsertBankAccount(
                    existing.copy(
                        nomineeName = summaryName,
                        nomineeRelationship = summaryRel,
                        nomineeContactEnc = contactEnc,
                        nomineeVerifiedDate = latestVerified,
                        updatedAt = now
                    )
                )
            }
            VaultNomineeRecordType.INVESTMENT -> {
                val existing = dao.getInvestmentsOnce().firstOrNull { it.id == recordId } ?: return
                val contactEnc = if (primary == null) "" else VaultSecurityManager.preserveOrEncryptField(primary.contact, existing.nomineeContactEnc)
                dao.upsertInvestment(
                    existing.copy(
                        nomineeName = summaryName,
                        nomineeRelationship = summaryRel,
                        nomineeContactEnc = contactEnc,
                        nomineeVerifiedDate = latestVerified,
                        updatedAt = now
                    )
                )
            }
            VaultNomineeRecordType.INSURANCE -> {
                val existing = dao.getInsurancesOnce().firstOrNull { it.id == recordId } ?: return
                val contactEnc = if (primary == null) "" else VaultSecurityManager.preserveOrEncryptField(primary.contact, existing.nomineeContactEnc)
                dao.upsertInsurance(
                    existing.copy(
                        nomineeName = summaryName,
                        nomineeRelationship = summaryRel,
                        nomineeContactEnc = contactEnc,
                        nomineeVerifiedDate = latestVerified,
                        updatedAt = now
                    )
                )
            }
            VaultNomineeRecordType.ASSET -> {
                val existing = dao.getAssetsOnce().firstOrNull { it.id == recordId } ?: return
                dao.upsertAsset(
                    existing.copy(
                        nomineeName = summaryName,
                        nomineeRelationship = summaryRel,
                        nomineeVerifiedDate = latestVerified,
                        updatedAt = now
                    )
                )
            }
        }
    }

    /**
     * Exports a complete, verified v2 Family Vault Migration Bundle protected by [passphrase]
     * (PBKDF2-HMAC-SHA256 + AES-256-GCM) containing ALL 11 Vault record collections,
     * relationships, manifest with SHA-256 checksum, and actual encrypted document attachment bytes.
     */
    suspend fun exportEncryptedBackup(
        passphrase: String,
        secureDocsDir: File? = null
    ): String {
        val docs = dao.getDocumentsOnce().map { it.toDomain() }
        val attachments = mutableListOf<VaultBackupAttachmentPayload>()
        val missingAtExport = mutableListOf<String>()

        if (secureDocsDir != null) {
            val seen = mutableSetOf<String>()
            docs.forEach { d ->
                val internal = d.internalFileName.trim()
                if (internal.isNotEmpty() && seen.add(internal)) {
                    val plainBytes = try {
                        VaultSecurityManager.readDecryptedAttachmentBytes(secureDocsDir, internal)
                    } catch (_: Exception) {
                        null
                    }
                    if (plainBytes != null) {
                        attachments.add(
                            VaultBackupAttachmentPayload(
                                internalFileName = internal,
                                originalFileName = d.originalFileName,
                                mimeType = d.mimeType,
                                fileSizeBytes = plainBytes.size.toLong(),
                                sha256 = VaultSecurityManager.sha256Hex(plainBytes),
                                plainBytes = plainBytes
                            )
                        )
                    } else {
                        missingAtExport.add(d.originalFileName.ifBlank { d.title.ifBlank { internal } })
                    }
                }
            }
        }

        val snapshot = VaultBackupSnapshot(
            members = dao.getMembersOnce().map { it.toDomain() },
            banks = dao.getBankAccountsOnce().map { it.toDomain() },
            investments = dao.getInvestmentsOnce().map { it.toDomain() },
            insurances = dao.getInsurancesOnce().map { it.toDomain() },
            assets = dao.getAssetsOnce().map { it.toDomain() },
            liabilities = dao.getLiabilitiesOnce().map { it.toDomain() },
            documents = docs,
            contacts = dao.getContactsOnce().map { it.toDomain() },
            instructions = dao.getInstructionsOnce().map { it.toDomain() },
            trustedContacts = dao.getTrustedContactsOnce().map { it.toDomain() },
            nominees = dao.getNomineesOnce().map { it.toDomain() },
            attachments = attachments,
            missingAttachmentsAtExport = missingAtExport
        )

        val encrypted = try {
            VaultBackupCodec.encodeAndVerify(
                snapshot = snapshot,
                passphrase = passphrase,
                dbVersion = VaultBackupCodec.CURRENT_DB_VERSION
            )
        } finally {
            attachments.forEach { it.plainBytes.fill(0) }
        }
        logAudit(
            "BACKUP_EXPORT",
            "Created verified v2 encrypted Family Vault backup (${attachments.size} attachment(s) bundled)"
        )
        return encrypted
    }

    /**
     * Decrypts and verifies a backup bundle to return a non-destructive [VaultBackupPreview]
     * before asking the user to confirm restoration.
     */
    fun previewEncryptedBackup(encryptedPayload: String, passphrase: String): VaultBackupPreview {
        return VaultBackupCodec.decodeAndVerify(encryptedPayload, passphrase).preview
    }

    /**
     * Atomically restores all Family Legacy Vault tables and attachment files from an encrypted
     * v2 (or legacy v1) backup without touching Expense Manager data.
     * Re-encrypts EVERY sensitive field and attachment file using the destination device's Keystore.
     */
    suspend fun restoreEncryptedBackup(
        encryptedPayload: String,
        passphrase: String,
        secureDocsDir: File? = null
    ): VaultRestoreReport {
        val decoded = VaultBackupCodec.decodeAndVerify(encryptedPayload, passphrase)
        val root = decoded.dataRoot
        VaultBackupCodec.advanceIdWatermark(root)

        val restoredMemberIds = mutableSetOf<Long>()
        val restoredDocumentIds = mutableSetOf<Long>()
        val restoredBankIds = mutableSetOf<Long>()
        val restoredInvestmentIds = mutableSetOf<Long>()
        val restoredInsuranceIds = mutableSetOf<Long>()
        val restoredAssetIds = mutableSetOf<Long>()
        val orphanedRefs = mutableListOf<String>()

        var memberCount = 0
        var bankCount = 0
        var investmentCount = 0
        var insuranceCount = 0
        var assetCount = 0
        var liabilityCount = 0
        var contactCount = 0
        var instructionCount = 0
        var trustedCount = 0
        var documentCount = 0
        var nomineeCount = 0

        runAtomic {
            dao.clearMembers()
            dao.clearBankAccounts()
            dao.clearInvestments()
            dao.clearInsurances()
            dao.clearAssets()
            dao.clearLiabilities()
            dao.clearDocuments()
            dao.clearContacts()
            dao.clearInstructions()
            dao.clearTrustedContacts()
            dao.clearNominees()

            root.optJSONArray("members")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optLong("id", IdGenerator.nextId())
                    restoredMemberIds.add(id)
                    saveMember(
                        VaultMember(
                            id = id,
                            fullName = o.optString("fullName"),
                            relationship = o.optString("relationship", "Other"),
                            dateOfBirth = o.optString("dob"),
                            mobile = o.optString("mobile"),
                            email = o.optString("email"),
                            address = o.optString("address"),
                            emergencyContact = o.optString("emergencyContact"),
                            idRefs = o.optString("idRefs"),
                            photoFileName = o.optString("photoFileName"),
                            consentConfirmed = o.optBoolean("consentConfirmed", true),
                            consentNote = o.optString("consentNote"),
                            notes = o.optString("notes"),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                            lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                            verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.ESTIMATE)
                        )
                    )
                    memberCount++
                }
            }
            root.optJSONArray("documents")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optLong("id", IdGenerator.nextId())
                    val mId = if (o.isNull("memberId")) null else o.optLong("memberId")
                    if (mId != null && mId > 0L && restoredMemberIds.isNotEmpty() && mId !in restoredMemberIds) {
                        orphanedRefs.add("Document '${o.optString("title")}' references unknown memberId=$mId")
                    }
                    restoredDocumentIds.add(id)
                    saveDocument(
                        VaultDocument(
                            id = id,
                            memberId = mId,
                            title = o.optString("title"),
                            category = o.optString("category", "Other Legal"),
                            internalFileName = o.optString("internalFileName"),
                            originalFileName = o.optString("originalFileName"),
                            mimeType = o.optString("mimeType", "application/pdf"),
                            fileSizeBytes = o.optLong("fileSizeBytes", 0L),
                            physicalLocation = o.optString("physicalLocation"),
                            expiryDate = o.optString("expiryDate"),
                            notes = o.optString("notes"),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                            lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                            verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.VERIFIED)
                        )
                    )
                    documentCount++
                }
            }
            root.optJSONArray("banks")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val mId = o.optLong("memberId")
                    val docId = if (o.isNull("documentId")) null else o.optLong("documentId")
                    if (mId > 0L && restoredMemberIds.isNotEmpty() && mId !in restoredMemberIds) {
                        orphanedRefs.add("Bank '${o.optString("bankName")}' references unknown memberId=$mId")
                    }
                    if (docId != null && docId > 0L && docId !in restoredDocumentIds) {
                        orphanedRefs.add("Bank '${o.optString("bankName")}' references missing documentId=$docId")
                    }
                    val bankId = o.optLong("id", IdGenerator.nextId())
                    restoredBankIds.add(bankId)
                    saveBankAccount(
                        VaultBankAccount(
                            id = bankId,
                            memberId = mId,
                            linkedExpenseAccountId = if (o.isNull("linkedExpenseAccountId")) null else o.optLong("linkedExpenseAccountId"),
                            bankName = o.optString("bankName"),
                            branch = o.optString("branch"),
                            accountHolder = o.optString("accountHolder"),
                            accountType = o.optString("accountType", "Savings Account"),
                            accountNumber = o.optString("accountNumber"),
                            maskedAccountNumber = o.optString("maskedAccountNumber"),
                            ifsc = o.optString("ifsc"),
                            jointHolder = o.optString("jointHolder"),
                            nomineeName = o.optString("nomineeName"),
                            nomineeRelationship = o.optString("nomineeRelationship"),
                            nomineeContact = o.optString("nomineeContact"),
                            nomineeVerifiedDate = o.optString("nomineeVerifiedDate"),
                            internetBankingUrl = o.optString("internetBankingUrl"),
                            branchContact = o.optString("branchContact"),
                            approxBalance = o.optDouble("approxBalance", 0.0),
                            investmentAmount = o.optDouble("investmentAmount", 0.0),
                            maturityAmount = o.optDouble("maturityAmount", 0.0),
                            maturityDate = o.optString("maturityDate"),
                            documentId = docId,
                            notes = o.optString("notes"),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                            lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                            verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.ESTIMATE)
                        )
                    )
                    bankCount++
                }
            }
            root.optJSONArray("investments")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val mId = o.optLong("memberId")
                    val docId = if (o.isNull("documentId")) null else o.optLong("documentId")
                    if (mId > 0L && restoredMemberIds.isNotEmpty() && mId !in restoredMemberIds) {
                        orphanedRefs.add("Investment '${o.optString("institutionName")}' references unknown memberId=$mId")
                    }
                    if (docId != null && docId > 0L && docId !in restoredDocumentIds) {
                        orphanedRefs.add("Investment '${o.optString("institutionName")}' references missing documentId=$docId")
                    }
                    val invId = o.optLong("id", IdGenerator.nextId())
                    restoredInvestmentIds.add(invId)
                    saveInvestment(
                        VaultInvestment(
                            id = invId,
                            memberId = mId,
                            category = o.optString("category", "Mutual Funds"),
                            institutionName = o.optString("institutionName"),
                            schemeOrPortfolioName = o.optString("scheme"),
                            accountOrFolio = o.optString("accountOrFolio"),
                            secondaryId = o.optString("secondaryId"),
                            holderName = o.optString("holderName"),
                            jointHolder = o.optString("jointHolder"),
                            nomineeName = o.optString("nomineeName"),
                            nomineeRelationship = o.optString("nomineeRelationship"),
                            nomineeContact = o.optString("nomineeContact"),
                            nomineeVerifiedDate = o.optString("nomineeVerifiedDate"),
                            approxValue = o.optDouble("approxValue", 0.0),
                            statementDate = o.optString("statementDate"),
                            maturityDate = o.optString("maturityDate"),
                            supportContact = o.optString("supportContact"),
                            documentId = docId,
                            notes = o.optString("notes"),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                            lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                            verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.ESTIMATE)
                        )
                    )
                    investmentCount++
                }
            }
            root.optJSONArray("insurances")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val mId = o.optLong("memberId")
                    val docId = if (o.isNull("documentId")) null else o.optLong("documentId")
                    if (mId > 0L && restoredMemberIds.isNotEmpty() && mId !in restoredMemberIds) {
                        orphanedRefs.add("Insurance '${o.optString("insurer")}' references unknown memberId=$mId")
                    }
                    if (docId != null && docId > 0L && docId !in restoredDocumentIds) {
                        orphanedRefs.add("Insurance '${o.optString("insurer")}' references missing documentId=$docId")
                    }
                    val insId = o.optLong("id", IdGenerator.nextId())
                    restoredInsuranceIds.add(insId)
                    saveInsurance(
                        VaultInsurance(
                            id = insId,
                            memberId = mId,
                            linkedExpenseInsuranceId = if (o.isNull("linkedExpenseInsuranceId")) null else o.optLong("linkedExpenseInsuranceId"),
                            section = o.optString("section", "Term Life"),
                            insurer = o.optString("insurer"),
                            policyNumber = o.optString("policyNumber"),
                            policyholder = o.optString("policyholder"),
                            lifeAssuredOrMembers = o.optString("lifeAssuredOrMembers"),
                            planType = o.optString("planType", "Individual"),
                            sumAssured = o.optDouble("sumAssured", 0.0),
                            commencementDate = o.optString("commencementDate"),
                            premiumAmount = o.optDouble("premiumAmount", 0.0),
                            premiumFrequency = o.optString("premiumFrequency", "Yearly"),
                            nextPremiumDueDate = o.optString("nextPremiumDueDate"),
                            policyExpiryDate = o.optString("policyExpiryDate"),
                            nomineeName = o.optString("nomineeName"),
                            nomineeRelationship = o.optString("nomineeRelationship"),
                            nomineeContact = o.optString("nomineeContact"),
                            nomineeVerifiedDate = o.optString("nomineeVerifiedDate"),
                            beneficiaryDetails = o.optString("beneficiaryDetails"),
                            cashlessNetworkOrTpa = o.optString("cashlessNetworkOrTpa"),
                            agentContact = o.optString("agentContact"),
                            claimHelpline = o.optString("claimHelpline"),
                            documentId = docId,
                            notes = o.optString("notes"),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                            lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                            verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.ESTIMATE)
                        )
                    )
                    insuranceCount++
                }
            }
            root.optJSONArray("assets")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val mId = o.optLong("memberId")
                    val docId = if (o.isNull("documentId")) null else o.optLong("documentId")
                    if (mId > 0L && restoredMemberIds.isNotEmpty() && mId !in restoredMemberIds) {
                        orphanedRefs.add("Asset '${o.optString("description")}' references unknown memberId=$mId")
                    }
                    if (docId != null && docId > 0L && docId !in restoredDocumentIds) {
                        orphanedRefs.add("Asset '${o.optString("description")}' references missing documentId=$docId")
                    }
                    val assetId = o.optLong("id", IdGenerator.nextId())
                    restoredAssetIds.add(assetId)
                    saveAsset(
                        VaultAsset(
                            id = assetId,
                            memberId = mId,
                            assetType = o.optString("assetType", "Residential Property"),
                            description = o.optString("description"),
                            ownerName = o.optString("ownerName"),
                            jointOwner = o.optString("jointOwner"),
                            purchaseDate = o.optString("purchaseDate"),
                            approxValue = o.optDouble("approxValue", 0.0),
                            documentRef = o.optString("documentRef"),
                            storageLocation = o.optString("storageLocation"),
                            nomineeName = o.optString("nomineeName"),
                            nomineeRelationship = o.optString("nomineeRelationship"),
                            nomineeVerifiedDate = o.optString("nomineeVerifiedDate"),
                            successionNotes = o.optString("successionNotes"),
                            importantContact = o.optString("importantContact"),
                            documentId = docId,
                            notes = o.optString("notes"),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                            lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                            verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.ESTIMATE)
                        )
                    )
                    assetCount++
                }
            }
            root.optJSONArray("liabilities")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val mId = o.optLong("memberId")
                    val docId = if (o.isNull("documentId")) null else o.optLong("documentId")
                    if (mId > 0L && restoredMemberIds.isNotEmpty() && mId !in restoredMemberIds) {
                        orphanedRefs.add("Liability '${o.optString("lender")}' references unknown memberId=$mId")
                    }
                    if (docId != null && docId > 0L && docId !in restoredDocumentIds) {
                        orphanedRefs.add("Liability '${o.optString("lender")}' references missing documentId=$docId")
                    }
                    saveLiability(
                        VaultLiability(
                            id = o.optLong("id", IdGenerator.nextId()),
                            memberId = mId,
                            linkedExpenseLoanId = if (o.isNull("linkedExpenseLoanId")) null else o.optLong("linkedExpenseLoanId"),
                            linkedExpenseCardId = if (o.isNull("linkedExpenseCardId")) null else o.optLong("linkedExpenseCardId"),
                            liabilityType = o.optString("liabilityType", "Home Loan"),
                            lender = o.optString("lender"),
                            loanHolder = o.optString("loanHolder"),
                            accountRef = o.optString("accountRef"),
                            outstandingPrincipal = o.optDouble("outstandingPrincipal", 0.0),
                            emi = o.optDouble("emi", 0.0),
                            interestRate = o.optDouble("interestRate", 0.0),
                            nextDueDate = o.optString("nextDueDate"),
                            maturityDate = o.optString("maturityDate"),
                            coBorrower = o.optString("coBorrower"),
                            guarantor = o.optString("guarantor"),
                            lenderContact = o.optString("lenderContact"),
                            documentId = docId,
                            notes = o.optString("notes"),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                            lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                            verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.ESTIMATE)
                        )
                    )
                    liabilityCount++
                }
            }
            root.optJSONArray("contacts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val contactMemberId = if (o.isNull("memberId")) null else o.optLong("memberId")
                    if (contactMemberId != null && contactMemberId > 0L && restoredMemberIds.isNotEmpty() && contactMemberId !in restoredMemberIds) {
                        orphanedRefs.add("Contact '${o.optString("name")}' references unknown memberId=$contactMemberId")
                    }
                    saveContact(
                        VaultContact(
                            id = o.optLong("id", IdGenerator.nextId()),
                            memberId = contactMemberId,
                            name = o.optString("name"),
                            roleCategory = o.optString("roleCategory", "Trusted Family"),
                            organization = o.optString("organization"),
                            phone = o.optString("phone"),
                            email = o.optString("email"),
                            website = o.optString("website"),
                            notes = o.optString("notes"),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                            lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                            verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.VERIFIED)
                        )
                    )
                    contactCount++
                }
            }
            root.optJSONArray("instructions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    saveInstruction(
                        VaultInstruction(
                            id = o.optLong("id", IdGenerator.nextId()),
                            category = o.optString("category", "Physical Documents"),
                            title = o.optString("title"),
                            content = o.optString("content"),
                            isChecklistItem = o.optBoolean("isChecklistItem", false),
                            isCompleted = o.optBoolean("isCompleted", false),
                            sortOrder = o.optInt("sortOrder", 0),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                            lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                            verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.VERIFIED)
                        )
                    )
                    instructionCount++
                }
            }
            root.optJSONArray("trustedContacts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    saveTrustedContact(
                        VaultTrustedContact(
                            id = o.optLong("id", IdGenerator.nextId()),
                            name = o.optString("name"),
                            relationship = o.optString("relationship"),
                            phone = o.optString("phone"),
                            email = o.optString("email"),
                            permittedScopes = o.optString("permittedScopes").split(",").filter { it.isNotBlank() }.toSet(),
                            verificationRequirement = o.optString("verificationRequirement"),
                            isRevoked = o.optBoolean("isRevoked", false),
                            grantedAt = o.optLong("grantedAt", System.currentTimeMillis()),
                            revokedAt = if (o.isNull("revokedAt")) null else o.optLong("revokedAt"),
                            notes = o.optString("notes")
                        )
                    )
                    trustedCount++
                }
            }
            root.optJSONArray("nominees")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val recType = o.optString("recordType", VaultNomineeRecordType.BANK)
                    val recId = o.optLong("recordId")
                    val nomMemberId = o.optLong("memberId")
                    if (nomMemberId > 0L && restoredMemberIds.isNotEmpty() && nomMemberId !in restoredMemberIds) {
                        orphanedRefs.add("Nominee '${o.optString("fullName")}' references unknown memberId=$nomMemberId")
                    }
                    val parentExists = when (recType) {
                        VaultNomineeRecordType.BANK -> recId in restoredBankIds
                        VaultNomineeRecordType.INVESTMENT -> recId in restoredInvestmentIds
                        VaultNomineeRecordType.INSURANCE -> recId in restoredInsuranceIds
                        VaultNomineeRecordType.ASSET -> recId in restoredAssetIds
                        else -> true
                    }
                    if (recId > 0L && !parentExists) {
                        orphanedRefs.add("Nominee '${o.optString("fullName")}' references missing $recType recordId=$recId")
                    }
                    val now = System.currentTimeMillis()
                    dao.upsertNominee(
                        VaultNomineeEntity(
                            id = o.optLong("id", IdGenerator.nextId()),
                            recordType = recType,
                            recordId = recId,
                            memberId = o.optLong("memberId"),
                            fullName = o.optString("fullName"),
                            relationship = o.optString("relationship"),
                            dateOfBirth = o.optString("dateOfBirth"),
                            contactEnc = VaultSecurityManager.encryptField(o.optString("contact")),
                            addressEnc = VaultSecurityManager.encryptField(o.optString("address")),
                            allocationPercent = o.optDouble("allocationPercent", 100.0),
                            isMinor = o.optBoolean("isMinor", false),
                            guardianName = o.optString("guardianName"),
                            guardianRelationship = o.optString("guardianRelationship"),
                            guardianContactEnc = VaultSecurityManager.encryptField(o.optString("guardianContact")),
                            notesEnc = VaultSecurityManager.encryptField(o.optString("notes")),
                            status = o.optString("status", VaultNomineeStatus.RECORDED),
                            verifiedDate = o.optString("verifiedDate"),
                            createdAt = o.optLong("createdAt", now),
                            updatedAt = o.optLong("updatedAt", now)
                        )
                    )
                    nomineeCount++
                }
            }
        }

        // Restore & re-encrypt attachment files onto destination device's Keystore
        val expectedAttachments = run {
            val docsArr = root.optJSONArray("documents") ?: VaultJsonArray()
            var count = 0
            for (i in 0 until docsArr.length()) {
                if (docsArr.optJSONObject(i)?.optString("internalFileName").orEmpty().isNotBlank()) count++
            }
            count
        }
        val (attRestored, missingAtts, corruptedAtts) = if (secureDocsDir != null) {
            VaultBackupCodec.restoreAttachmentsToDir(decoded, secureDocsDir)
        } else {
            Triple(0, decoded.preview.missingAttachmentsInBundle, emptyList())
        }

        clearDecryptionHealth()

        val totalRecords = memberCount + bankCount + investmentCount + insuranceCount + assetCount +
            liabilityCount + contactCount + instructionCount + trustedCount + documentCount + nomineeCount
        logAudit(
            "BACKUP_RESTORE",
            "Restored $totalRecords Family Vault records and $attRestored/$expectedAttachments attachments (re-encrypted with device Keystore)"
        )

        return VaultRestoreReport(
            schema = decoded.preview.schema,
            dbVersion = decoded.preview.dbVersion,
            restoredAt = System.currentTimeMillis(),
            totalRecordsRestored = totalRecords,
            memberCount = memberCount,
            bankCount = bankCount,
            investmentCount = investmentCount,
            insuranceCount = insuranceCount,
            assetCount = assetCount,
            liabilityCount = liabilityCount,
            documentCount = documentCount,
            nomineeCount = nomineeCount,
            attachmentsExpected = expectedAttachments,
            attachmentsRestored = attRestored,
            missingAttachments = missingAtts,
            corruptedAttachments = corruptedAtts,
            orphanedReferences = orphanedRefs,
            reEncryptedWithCurrentKeystore = true
        )
    }

    private fun VaultMemberEntity.toDomain() = VaultMember(
        id = id,
        fullName = fullName,
        relationship = relationship,
        dateOfBirth = dateOfBirth,
        mobile = decryptTracked(mobileEnc),
        email = decryptTracked(emailEnc),
        address = decryptTracked(addressEnc),
        emergencyContact = decryptTracked(emergencyContactEnc),
        idRefs = decryptTracked(idRefsEnc),
        photoFileName = photoFileName,
        consentConfirmed = consentConfirmed,
        consentNote = consentNote,
        notes = decryptTracked(notesEnc),
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastVerifiedAt = lastVerifiedAt,
        verificationStatus = verificationStatus
    )

    private fun VaultBankAccountEntity.toDomain() = VaultBankAccount(
        id = id,
        memberId = memberId,
        linkedExpenseAccountId = linkedExpenseAccountId,
        bankName = bankName,
        branch = branch,
        accountHolder = accountHolder,
        accountType = accountType,
        accountNumber = decryptTracked(accountNumberEnc),
        maskedAccountNumber = maskedAccountNumber,
        ifsc = decryptTracked(ifscEnc),
        jointHolder = jointHolder,
        nomineeName = nomineeName,
        nomineeRelationship = nomineeRelationship,
        nomineeContact = decryptTracked(nomineeContactEnc),
        nomineeVerifiedDate = nomineeVerifiedDate,
        internetBankingUrl = internetBankingUrl,
        branchContact = decryptTracked(branchContactEnc),
        approxBalance = approxBalance,
        investmentAmount = investmentAmount,
        maturityAmount = maturityAmount,
        maturityDate = maturityDate,
        documentId = documentId,
        notes = notes,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastVerifiedAt = lastVerifiedAt,
        verificationStatus = verificationStatus
    )

    private fun VaultInvestmentEntity.toDomain() = VaultInvestment(
        id = id,
        memberId = memberId,
        category = category,
        institutionName = institutionName,
        schemeOrPortfolioName = schemeOrPortfolioName,
        accountOrFolio = decryptTracked(accountOrFolioEnc),
        maskedAccountOrFolio = maskedAccountOrFolio,
        secondaryId = decryptTracked(secondaryIdEnc),
        holderName = holderName,
        jointHolder = jointHolder,
        nomineeName = nomineeName,
        nomineeRelationship = nomineeRelationship,
        nomineeContact = decryptTracked(nomineeContactEnc),
        nomineeVerifiedDate = nomineeVerifiedDate,
        approxValue = approxValue,
        statementDate = statementDate,
        maturityDate = maturityDate,
        supportContact = decryptTracked(supportContactEnc),
        documentId = documentId,
        notes = notes,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastVerifiedAt = lastVerifiedAt,
        verificationStatus = verificationStatus
    )

    private fun VaultInsuranceEntity.toDomain() = VaultInsurance(
        id = id,
        memberId = memberId,
        linkedExpenseInsuranceId = linkedExpenseInsuranceId,
        section = section,
        insurer = insurer,
        policyNumber = decryptTracked(policyNumberEnc),
        maskedPolicyNumber = maskedPolicyNumber,
        policyholder = policyholder,
        lifeAssuredOrMembers = lifeAssuredOrMembers,
        planType = planType,
        sumAssured = sumAssured,
        commencementDate = commencementDate,
        premiumAmount = premiumAmount,
        premiumFrequency = premiumFrequency,
        nextPremiumDueDate = nextPremiumDueDate,
        policyExpiryDate = policyExpiryDate,
        nomineeName = nomineeName,
        nomineeRelationship = nomineeRelationship,
        nomineeContact = decryptTracked(nomineeContactEnc),
        nomineeVerifiedDate = nomineeVerifiedDate,
        beneficiaryDetails = beneficiaryDetails,
        cashlessNetworkOrTpa = cashlessNetworkOrTpa,
        agentContact = decryptTracked(agentContactEnc),
        claimHelpline = decryptTracked(claimHelplineEnc),
        documentId = documentId,
        notes = notes,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastVerifiedAt = lastVerifiedAt,
        verificationStatus = verificationStatus
    )

    private fun VaultAssetEntity.toDomain() = VaultAsset(
        id = id,
        memberId = memberId,
        assetType = assetType,
        description = description,
        ownerName = ownerName,
        jointOwner = jointOwner,
        purchaseDate = purchaseDate,
        approxValue = approxValue,
        documentRef = decryptTracked(documentRefEnc),
        storageLocation = decryptTracked(storageLocationEnc),
        nomineeName = nomineeName,
        nomineeRelationship = nomineeRelationship,
        nomineeVerifiedDate = nomineeVerifiedDate,
        successionNotes = successionNotes,
        importantContact = decryptTracked(importantContactEnc),
        documentId = documentId,
        notes = notes,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastVerifiedAt = lastVerifiedAt,
        verificationStatus = verificationStatus
    )

    private fun VaultLiabilityEntity.toDomain() = VaultLiability(
        id = id,
        memberId = memberId,
        linkedExpenseLoanId = linkedExpenseLoanId,
        linkedExpenseCardId = linkedExpenseCardId,
        liabilityType = liabilityType,
        lender = lender,
        loanHolder = loanHolder,
        accountRef = decryptTracked(accountRefEnc),
        maskedAccountRef = maskedAccountRef,
        outstandingPrincipal = outstandingPrincipal,
        emi = emi,
        interestRate = interestRate,
        nextDueDate = nextDueDate,
        maturityDate = maturityDate,
        coBorrower = coBorrower,
        guarantor = guarantor,
        lenderContact = decryptTracked(lenderContactEnc),
        documentId = documentId,
        notes = notes,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastVerifiedAt = lastVerifiedAt,
        verificationStatus = verificationStatus
    )

    private fun VaultDocumentEntity.toDomain() = VaultDocument(
        id = id,
        memberId = memberId,
        title = title,
        category = category,
        internalFileName = decryptTracked(fileNameEnc),
        originalFileName = originalFileName,
        mimeType = mimeType,
        fileSizeBytes = fileSizeBytes,
        physicalLocation = physicalLocation,
        expiryDate = expiryDate,
        notes = notes,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastVerifiedAt = lastVerifiedAt,
        verificationStatus = verificationStatus
    )

    private fun VaultContactEntity.toDomain() = VaultContact(
        id = id,
        memberId = memberId,
        name = name,
        roleCategory = roleCategory,
        organization = organization,
        phone = decryptTracked(phoneEnc),
        email = decryptTracked(emailEnc),
        website = website,
        notes = notes,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastVerifiedAt = lastVerifiedAt,
        verificationStatus = verificationStatus
    )

    private fun VaultInstructionEntity.toDomain() = VaultInstruction(
        id = id,
        category = category,
        title = title,
        content = decryptTracked(contentEnc),
        isChecklistItem = isChecklistItem,
        isCompleted = isCompleted,
        sortOrder = sortOrder,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastVerifiedAt = lastVerifiedAt,
        verificationStatus = verificationStatus
    )

    private fun VaultTrustedContactEntity.toDomain() = VaultTrustedContact(
        id = id,
        name = name,
        relationship = relationship,
        phone = decryptTracked(phoneEnc),
        email = decryptTracked(emailEnc),
        permittedScopes = permittedScopes.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
        verificationRequirement = verificationRequirement,
        isRevoked = isRevoked,
        grantedAt = grantedAt,
        revokedAt = revokedAt,
        notes = notes
    )

    private fun VaultNomineeEntity.toDomain() = VaultNominee(
        id = id,
        recordType = recordType,
        recordId = recordId,
        memberId = memberId,
        fullName = fullName,
        relationship = relationship,
        dateOfBirth = dateOfBirth,
        contact = decryptTracked(contactEnc),
        address = decryptTracked(addressEnc),
        allocationPercent = allocationPercent,
        isMinor = isMinor,
        guardianName = guardianName,
        guardianRelationship = guardianRelationship,
        guardianContact = decryptTracked(guardianContactEnc),
        notes = decryptTracked(notesEnc),
        status = status,
        verifiedDate = verifiedDate,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}
