package com.example.vault.data

import androidx.room.withTransaction
import com.example.data.ExpenseDatabase
import com.example.vault.security.VaultSecurityManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

/**
 * Repository for Family Legacy Vault handling transparent AES-256-GCM encryption on write,
 * decryption on read, audit trail logging, atomic multi-table operations, and encrypted JSON backup/restore.
 */
class VaultRepository(
    private val dao: VaultDao,
    private val db: ExpenseDatabase? = null
) {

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
                id = System.nanoTime(),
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
        val id = if (isNew) now else member.id
        dao.upsertMember(
            VaultMemberEntity(
                id = id,
                fullName = member.fullName.trim(),
                relationship = member.relationship.trim().ifBlank { "Other" },
                dateOfBirth = member.dateOfBirth.trim(),
                mobileEnc = VaultSecurityManager.encryptField(member.mobile),
                emailEnc = VaultSecurityManager.encryptField(member.email),
                addressEnc = VaultSecurityManager.encryptField(member.address),
                emergencyContactEnc = VaultSecurityManager.encryptField(member.emergencyContact),
                idRefsEnc = VaultSecurityManager.encryptField(member.idRefs),
                photoFileName = member.photoFileName.trim(),
                consentConfirmed = member.consentConfirmed,
                consentNote = member.consentNote.trim(),
                notesEnc = VaultSecurityManager.encryptField(member.notes),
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
        val id = if (isNew) now else account.id
        val masked = if (account.accountNumber.isNotBlank()) {
            VaultSecurityManager.maskSensitiveNumber(account.accountNumber)
        } else account.maskedAccountNumber.trim()
        dao.upsertBankAccount(
            VaultBankAccountEntity(
                id = id,
                memberId = account.memberId,
                linkedExpenseAccountId = account.linkedExpenseAccountId,
                bankName = account.bankName.trim(),
                branch = account.branch.trim(),
                accountHolder = account.accountHolder.trim(),
                accountType = account.accountType.trim().ifBlank { "Savings Account" },
                accountNumberEnc = VaultSecurityManager.encryptField(account.accountNumber),
                maskedAccountNumber = masked,
                ifscEnc = VaultSecurityManager.encryptField(account.ifsc.uppercase()),
                jointHolder = account.jointHolder.trim(),
                nomineeName = account.nomineeName.trim(),
                nomineeRelationship = account.nomineeRelationship.trim(),
                nomineeContactEnc = VaultSecurityManager.encryptField(account.nomineeContact),
                nomineeVerifiedDate = account.nomineeVerifiedDate.trim(),
                internetBankingUrl = account.internetBankingUrl.trim(),
                branchContactEnc = VaultSecurityManager.encryptField(account.branchContact),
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
        val id = if (isNew) now else investment.id
        val masked = if (investment.accountOrFolio.isNotBlank()) {
            VaultSecurityManager.maskSensitiveNumber(investment.accountOrFolio)
        } else investment.maskedAccountOrFolio.trim()
        dao.upsertInvestment(
            VaultInvestmentEntity(
                id = id,
                memberId = investment.memberId,
                category = investment.category.trim().ifBlank { "Mutual Funds" },
                institutionName = investment.institutionName.trim(),
                schemeOrPortfolioName = investment.schemeOrPortfolioName.trim(),
                accountOrFolioEnc = VaultSecurityManager.encryptField(investment.accountOrFolio),
                maskedAccountOrFolio = masked,
                secondaryIdEnc = VaultSecurityManager.encryptField(investment.secondaryId),
                holderName = investment.holderName.trim(),
                jointHolder = investment.jointHolder.trim(),
                nomineeName = investment.nomineeName.trim(),
                nomineeRelationship = investment.nomineeRelationship.trim(),
                nomineeContactEnc = VaultSecurityManager.encryptField(investment.nomineeContact),
                nomineeVerifiedDate = investment.nomineeVerifiedDate.trim(),
                approxValue = investment.approxValue,
                statementDate = investment.statementDate.trim(),
                maturityDate = investment.maturityDate.trim(),
                supportContactEnc = VaultSecurityManager.encryptField(investment.supportContact),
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
        val id = if (isNew) now else insurance.id
        val masked = if (insurance.policyNumber.isNotBlank()) {
            VaultSecurityManager.maskSensitiveNumber(insurance.policyNumber)
        } else insurance.maskedPolicyNumber.trim()
        dao.upsertInsurance(
            VaultInsuranceEntity(
                id = id,
                memberId = insurance.memberId,
                linkedExpenseInsuranceId = insurance.linkedExpenseInsuranceId,
                section = insurance.section.trim().ifBlank { "Term Life" },
                insurer = insurance.insurer.trim(),
                policyNumberEnc = VaultSecurityManager.encryptField(insurance.policyNumber),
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
                nomineeContactEnc = VaultSecurityManager.encryptField(insurance.nomineeContact),
                nomineeVerifiedDate = insurance.nomineeVerifiedDate.trim(),
                beneficiaryDetails = insurance.beneficiaryDetails.trim(),
                cashlessNetworkOrTpa = insurance.cashlessNetworkOrTpa.trim(),
                agentContactEnc = VaultSecurityManager.encryptField(insurance.agentContact),
                claimHelplineEnc = VaultSecurityManager.encryptField(insurance.claimHelpline),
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
        val id = if (isNew) now else asset.id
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
                documentRefEnc = VaultSecurityManager.encryptField(asset.documentRef),
                storageLocationEnc = VaultSecurityManager.encryptField(asset.storageLocation),
                nomineeName = asset.nomineeName.trim(),
                nomineeRelationship = asset.nomineeRelationship.trim(),
                nomineeVerifiedDate = asset.nomineeVerifiedDate.trim(),
                successionNotes = asset.successionNotes.trim(),
                importantContactEnc = VaultSecurityManager.encryptField(asset.importantContact),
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
        val id = if (isNew) now else liability.id
        val masked = if (liability.accountRef.isNotBlank()) {
            VaultSecurityManager.maskSensitiveNumber(liability.accountRef)
        } else liability.maskedAccountRef.trim()
        dao.upsertLiability(
            VaultLiabilityEntity(
                id = id,
                memberId = liability.memberId,
                linkedExpenseLoanId = liability.linkedExpenseLoanId,
                linkedExpenseCardId = liability.linkedExpenseCardId,
                liabilityType = liability.liabilityType.trim().ifBlank { "Home Loan" },
                lender = liability.lender.trim(),
                loanHolder = liability.loanHolder.trim(),
                accountRefEnc = VaultSecurityManager.encryptField(liability.accountRef),
                maskedAccountRef = masked,
                outstandingPrincipal = liability.outstandingPrincipal,
                emi = liability.emi,
                interestRate = liability.interestRate,
                nextDueDate = liability.nextDueDate.trim(),
                maturityDate = liability.maturityDate.trim(),
                coBorrower = liability.coBorrower.trim(),
                guarantor = liability.guarantor.trim(),
                lenderContactEnc = VaultSecurityManager.encryptField(liability.lenderContact),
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
        val id = if (isNew) now else doc.id
        dao.upsertDocument(
            VaultDocumentEntity(
                id = id,
                memberId = doc.memberId,
                title = doc.title.trim(),
                category = doc.category.trim().ifBlank { "Other Legal" },
                fileNameEnc = VaultSecurityManager.encryptField(doc.internalFileName),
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
        val id = if (isNew) now else contact.id
        dao.upsertContact(
            VaultContactEntity(
                id = id,
                memberId = contact.memberId,
                name = contact.name.trim(),
                roleCategory = contact.roleCategory.trim().ifBlank { "Trusted Family" },
                organization = contact.organization.trim(),
                phoneEnc = VaultSecurityManager.encryptField(contact.phone),
                emailEnc = VaultSecurityManager.encryptField(contact.email),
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
        val id = if (isNew) now else instruction.id
        dao.upsertInstruction(
            VaultInstructionEntity(
                id = id,
                category = instruction.category.trim().ifBlank { "Physical Documents" },
                title = instruction.title.trim(),
                contentEnc = VaultSecurityManager.encryptField(instruction.content),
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
        val id = if (isNew) now else tc.id
        dao.upsertTrustedContact(
            VaultTrustedContactEntity(
                id = id,
                name = tc.name.trim(),
                relationship = tc.relationship.trim(),
                phoneEnc = VaultSecurityManager.encryptField(tc.phone),
                emailEnc = VaultSecurityManager.encryptField(tc.email),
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
        val now = System.currentTimeMillis()
        val isNew = insurance.id <= 0L
        val id = if (isNew) now else insurance.id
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
        val id = if (isNew) System.nanoTime() else nominee.id

        // If saving an active nominee, clear any prior NOT_APPLICABLE marker for the same record
        if (nominee.status != VaultNomineeStatus.NOT_APPLICABLE) {
            dao.getNomineesForRecord(nominee.recordType, nominee.recordId)
                .filter { it.status == VaultNomineeStatus.NOT_APPLICABLE }
                .forEach { dao.deleteNominee(it.id) }
        } else {
            // Marking N/A supersedes any prior nominees on this record
            dao.deleteNomineesForRecord(nominee.recordType, nominee.recordId)
        }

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
                contactEnc = VaultSecurityManager.encryptField(nominee.contact),
                addressEnc = VaultSecurityManager.encryptField(nominee.address),
                allocationPercent = if (effectiveStatus == VaultNomineeStatus.NOT_APPLICABLE) 0.0 else nominee.allocationPercent.coerceIn(0.0, 100.0),
                isMinor = nominee.isMinor,
                guardianName = if (nominee.isMinor) nominee.guardianName.trim() else "",
                guardianRelationship = if (nominee.isMinor) nominee.guardianRelationship.trim() else "",
                guardianContactEnc = if (nominee.isMinor) VaultSecurityManager.encryptField(nominee.guardianContact) else "",
                notesEnc = VaultSecurityManager.encryptField(nominee.notes),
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
        val summaryContactEnc = VaultSecurityManager.encryptField(primary?.contact.orEmpty())
        val latestVerified = active.map { it.verifiedDate }.filter { it.isNotBlank() }.maxOrNull().orEmpty()
        val now = System.currentTimeMillis()

        when (recordType) {
            VaultNomineeRecordType.BANK -> {
                val existing = dao.getBankAccountsOnce().firstOrNull { it.id == recordId } ?: return
                dao.upsertBankAccount(
                    existing.copy(
                        nomineeName = summaryName,
                        nomineeRelationship = summaryRel,
                        nomineeContactEnc = summaryContactEnc,
                        nomineeVerifiedDate = latestVerified,
                        updatedAt = now
                    )
                )
            }
            VaultNomineeRecordType.INVESTMENT -> {
                val existing = dao.getInvestmentsOnce().firstOrNull { it.id == recordId } ?: return
                dao.upsertInvestment(
                    existing.copy(
                        nomineeName = summaryName,
                        nomineeRelationship = summaryRel,
                        nomineeContactEnc = summaryContactEnc,
                        nomineeVerifiedDate = latestVerified,
                        updatedAt = now
                    )
                )
            }
            VaultNomineeRecordType.INSURANCE -> {
                val existing = dao.getInsurancesOnce().firstOrNull { it.id == recordId } ?: return
                dao.upsertInsurance(
                    existing.copy(
                        nomineeName = summaryName,
                        nomineeRelationship = summaryRel,
                        nomineeContactEnc = summaryContactEnc,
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

    /** Exports all Family Legacy Vault records into an AES-256-GCM encrypted backup string. */
    suspend fun exportEncryptedBackup(passphrase: String): String {
        val root = JSONObject().apply {
            put("schema", "family_legacy_vault_v1")
            put("exportedAt", System.currentTimeMillis())
            put("members", JSONArray().apply {
                dao.getMembersOnce().map { it.toDomain() }.forEach { m ->
                    put(JSONObject().apply {
                        put("id", m.id); put("fullName", m.fullName); put("relationship", m.relationship)
                        put("dob", m.dateOfBirth); put("mobile", m.mobile); put("email", m.email)
                        put("address", m.address); put("emergencyContact", m.emergencyContact)
                        put("idRefs", m.idRefs); put("consentConfirmed", m.consentConfirmed)
                        put("consentNote", m.consentNote); put("notes", m.notes)
                        put("createdAt", m.createdAt); put("updatedAt", m.updatedAt)
                        put("lastVerifiedAt", m.lastVerifiedAt); put("verificationStatus", m.verificationStatus)
                    })
                }
            })
            put("banks", JSONArray().apply {
                dao.getBankAccountsOnce().map { it.toDomain() }.forEach { b ->
                    put(JSONObject().apply {
                        put("id", b.id); put("memberId", b.memberId)
                        put("linkedExpenseAccountId", b.linkedExpenseAccountId ?: JSONObject.NULL)
                        put("bankName", b.bankName); put("branch", b.branch); put("accountHolder", b.accountHolder)
                        put("accountType", b.accountType); put("accountNumber", b.accountNumber)
                        put("maskedAccountNumber", b.maskedAccountNumber); put("ifsc", b.ifsc)
                        put("jointHolder", b.jointHolder); put("nomineeName", b.nomineeName)
                        put("nomineeRelationship", b.nomineeRelationship); put("nomineeContact", b.nomineeContact)
                        put("nomineeVerifiedDate", b.nomineeVerifiedDate); put("internetBankingUrl", b.internetBankingUrl)
                        put("branchContact", b.branchContact); put("approxBalance", b.approxBalance)
                        put("investmentAmount", b.investmentAmount); put("maturityAmount", b.maturityAmount)
                        put("maturityDate", b.maturityDate); put("notes", b.notes)
                        put("createdAt", b.createdAt); put("updatedAt", b.updatedAt)
                        put("lastVerifiedAt", b.lastVerifiedAt); put("verificationStatus", b.verificationStatus)
                    })
                }
            })
            put("investments", JSONArray().apply {
                dao.getInvestmentsOnce().map { it.toDomain() }.forEach { inv ->
                    put(JSONObject().apply {
                        put("id", inv.id); put("memberId", inv.memberId); put("category", inv.category)
                        put("institutionName", inv.institutionName); put("scheme", inv.schemeOrPortfolioName)
                        put("accountOrFolio", inv.accountOrFolio); put("secondaryId", inv.secondaryId)
                        put("holderName", inv.holderName); put("jointHolder", inv.jointHolder)
                        put("nomineeName", inv.nomineeName); put("nomineeRelationship", inv.nomineeRelationship)
                        put("nomineeContact", inv.nomineeContact); put("nomineeVerifiedDate", inv.nomineeVerifiedDate)
                        put("approxValue", inv.approxValue); put("statementDate", inv.statementDate)
                        put("maturityDate", inv.maturityDate); put("supportContact", inv.supportContact)
                        put("notes", inv.notes); put("createdAt", inv.createdAt); put("updatedAt", inv.updatedAt)
                        put("lastVerifiedAt", inv.lastVerifiedAt); put("verificationStatus", inv.verificationStatus)
                    })
                }
            })
            put("insurances", JSONArray().apply {
                dao.getInsurancesOnce().map { it.toDomain() }.forEach { ins ->
                    put(JSONObject().apply {
                        put("id", ins.id); put("memberId", ins.memberId)
                        put("linkedExpenseInsuranceId", ins.linkedExpenseInsuranceId ?: JSONObject.NULL)
                        put("section", ins.section); put("insurer", ins.insurer)
                        put("policyNumber", ins.policyNumber); put("policyholder", ins.policyholder)
                        put("lifeAssuredOrMembers", ins.lifeAssuredOrMembers); put("planType", ins.planType)
                        put("sumAssured", ins.sumAssured); put("commencementDate", ins.commencementDate)
                        put("premiumAmount", ins.premiumAmount); put("premiumFrequency", ins.premiumFrequency)
                        put("nextPremiumDueDate", ins.nextPremiumDueDate); put("policyExpiryDate", ins.policyExpiryDate)
                        put("nomineeName", ins.nomineeName); put("nomineeRelationship", ins.nomineeRelationship)
                        put("nomineeContact", ins.nomineeContact); put("nomineeVerifiedDate", ins.nomineeVerifiedDate)
                        put("beneficiaryDetails", ins.beneficiaryDetails); put("cashlessNetworkOrTpa", ins.cashlessNetworkOrTpa)
                        put("agentContact", ins.agentContact); put("claimHelpline", ins.claimHelpline)
                        put("notes", ins.notes); put("createdAt", ins.createdAt); put("updatedAt", ins.updatedAt)
                        put("lastVerifiedAt", ins.lastVerifiedAt); put("verificationStatus", ins.verificationStatus)
                    })
                }
            })
            put("assets", JSONArray().apply {
                dao.getAssetsOnce().map { it.toDomain() }.forEach { a ->
                    put(JSONObject().apply {
                        put("id", a.id); put("memberId", a.memberId); put("assetType", a.assetType)
                        put("description", a.description); put("ownerName", a.ownerName); put("jointOwner", a.jointOwner)
                        put("purchaseDate", a.purchaseDate); put("approxValue", a.approxValue)
                        put("documentRef", a.documentRef); put("storageLocation", a.storageLocation)
                        put("nomineeName", a.nomineeName); put("nomineeRelationship", a.nomineeRelationship)
                        put("nomineeVerifiedDate", a.nomineeVerifiedDate); put("successionNotes", a.successionNotes)
                        put("importantContact", a.importantContact); put("notes", a.notes)
                        put("createdAt", a.createdAt); put("updatedAt", a.updatedAt)
                        put("lastVerifiedAt", a.lastVerifiedAt); put("verificationStatus", a.verificationStatus)
                    })
                }
            })
            put("liabilities", JSONArray().apply {
                dao.getLiabilitiesOnce().map { it.toDomain() }.forEach { l ->
                    put(JSONObject().apply {
                        put("id", l.id); put("memberId", l.memberId)
                        put("linkedExpenseLoanId", l.linkedExpenseLoanId ?: JSONObject.NULL)
                        put("linkedExpenseCardId", l.linkedExpenseCardId ?: JSONObject.NULL)
                        put("liabilityType", l.liabilityType); put("lender", l.lender); put("loanHolder", l.loanHolder)
                        put("accountRef", l.accountRef); put("outstandingPrincipal", l.outstandingPrincipal)
                        put("emi", l.emi); put("interestRate", l.interestRate)
                        put("nextDueDate", l.nextDueDate); put("maturityDate", l.maturityDate)
                        put("coBorrower", l.coBorrower); put("guarantor", l.guarantor)
                        put("lenderContact", l.lenderContact); put("notes", l.notes)
                        put("createdAt", l.createdAt); put("updatedAt", l.updatedAt)
                        put("lastVerifiedAt", l.lastVerifiedAt); put("verificationStatus", l.verificationStatus)
                    })
                }
            })
            put("contacts", JSONArray().apply {
                dao.getContactsOnce().map { it.toDomain() }.forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id); put("memberId", c.memberId ?: JSONObject.NULL)
                        put("name", c.name); put("roleCategory", c.roleCategory); put("organization", c.organization)
                        put("phone", c.phone); put("email", c.email); put("website", c.website); put("notes", c.notes)
                        put("createdAt", c.createdAt); put("updatedAt", c.updatedAt)
                        put("lastVerifiedAt", c.lastVerifiedAt); put("verificationStatus", c.verificationStatus)
                    })
                }
            })
            put("instructions", JSONArray().apply {
                dao.getInstructionsOnce().map { it.toDomain() }.forEach { ins ->
                    put(JSONObject().apply {
                        put("id", ins.id); put("category", ins.category); put("title", ins.title)
                        put("content", ins.content); put("isChecklistItem", ins.isChecklistItem)
                        put("isCompleted", ins.isCompleted); put("sortOrder", ins.sortOrder)
                        put("createdAt", ins.createdAt); put("updatedAt", ins.updatedAt)
                        put("lastVerifiedAt", ins.lastVerifiedAt); put("verificationStatus", ins.verificationStatus)
                    })
                }
            })
            put("trustedContacts", JSONArray().apply {
                dao.getTrustedContactsOnce().map { it.toDomain() }.forEach { tc ->
                    put(JSONObject().apply {
                        put("id", tc.id); put("name", tc.name); put("relationship", tc.relationship)
                        put("phone", tc.phone); put("email", tc.email)
                        put("permittedScopes", tc.permittedScopes.joinToString(","))
                        put("verificationRequirement", tc.verificationRequirement)
                        put("isRevoked", tc.isRevoked); put("grantedAt", tc.grantedAt)
                        put("revokedAt", tc.revokedAt ?: JSONObject.NULL); put("notes", tc.notes)
                    })
                }
            })
            put("documents", JSONArray().apply {
                dao.getDocumentsOnce().map { it.toDomain() }.forEach { d ->
                    put(JSONObject().apply {
                        put("id", d.id); put("memberId", d.memberId ?: JSONObject.NULL)
                        put("title", d.title); put("category", d.category)
                        put("internalFileName", d.internalFileName); put("originalFileName", d.originalFileName)
                        put("mimeType", d.mimeType); put("fileSizeBytes", d.fileSizeBytes)
                        put("physicalLocation", d.physicalLocation); put("expiryDate", d.expiryDate)
                        put("notes", d.notes); put("createdAt", d.createdAt); put("updatedAt", d.updatedAt)
                        put("lastVerifiedAt", d.lastVerifiedAt); put("verificationStatus", d.verificationStatus)
                    })
                }
            })
            put("nominees", JSONArray().apply {
                dao.getNomineesOnce().map { it.toDomain() }.forEach { n ->
                    put(JSONObject().apply {
                        put("id", n.id); put("recordType", n.recordType); put("recordId", n.recordId)
                        put("memberId", n.memberId); put("fullName", n.fullName); put("relationship", n.relationship)
                        put("dateOfBirth", n.dateOfBirth); put("contact", n.contact); put("address", n.address)
                        put("allocationPercent", n.allocationPercent); put("isMinor", n.isMinor)
                        put("guardianName", n.guardianName); put("guardianRelationship", n.guardianRelationship)
                        put("guardianContact", n.guardianContact); put("notes", n.notes)
                        put("status", n.status); put("verifiedDate", n.verifiedDate)
                        put("createdAt", n.createdAt); put("updatedAt", n.updatedAt)
                    })
                }
            })
        }
        val encrypted = VaultSecurityManager.encryptVaultBackup(root.toString(), passphrase)
        logAudit("BACKUP_EXPORT", "Created encrypted Family Legacy Vault backup")
        return encrypted
    }

    /** Atomically restores Family Legacy Vault tables from an encrypted backup without touching Expense Manager data. */
    suspend fun restoreEncryptedBackup(encryptedPayload: String, passphrase: String) {
        val plainJson = VaultSecurityManager.decryptVaultBackup(encryptedPayload, passphrase)
        val root = JSONObject(plainJson)
        require(root.optString("schema") == "family_legacy_vault_v1") { "Unsupported Family Vault backup version" }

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
                saveMember(
                    VaultMember(
                        id = o.optLong("id", System.nanoTime()),
                        fullName = o.optString("fullName"),
                        relationship = o.optString("relationship", "Other"),
                        dateOfBirth = o.optString("dob"),
                        mobile = o.optString("mobile"),
                        email = o.optString("email"),
                        address = o.optString("address"),
                        emergencyContact = o.optString("emergencyContact"),
                        idRefs = o.optString("idRefs"),
                        consentConfirmed = o.optBoolean("consentConfirmed", true),
                        consentNote = o.optString("consentNote"),
                        notes = o.optString("notes"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                        lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                        verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.ESTIMATE)
                    )
                )
            }
        }
        root.optJSONArray("banks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                saveBankAccount(
                    VaultBankAccount(
                        id = o.optLong("id", System.nanoTime()),
                        memberId = o.optLong("memberId"),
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
                        notes = o.optString("notes"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                        lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                        verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.ESTIMATE)
                    )
                )
            }
        }
        root.optJSONArray("investments")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                saveInvestment(
                    VaultInvestment(
                        id = o.optLong("id", System.nanoTime()),
                        memberId = o.optLong("memberId"),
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
                        notes = o.optString("notes"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                        lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                        verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.ESTIMATE)
                    )
                )
            }
        }
        root.optJSONArray("insurances")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                saveInsurance(
                    VaultInsurance(
                        id = o.optLong("id", System.nanoTime()),
                        memberId = o.optLong("memberId"),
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
                        notes = o.optString("notes"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                        lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                        verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.ESTIMATE)
                    )
                )
            }
        }
        root.optJSONArray("assets")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                saveAsset(
                    VaultAsset(
                        id = o.optLong("id", System.nanoTime()),
                        memberId = o.optLong("memberId"),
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
                        notes = o.optString("notes"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                        lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                        verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.ESTIMATE)
                    )
                )
            }
        }
        root.optJSONArray("liabilities")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                saveLiability(
                    VaultLiability(
                        id = o.optLong("id", System.nanoTime()),
                        memberId = o.optLong("memberId"),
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
                        notes = o.optString("notes"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                        lastVerifiedAt = o.optLong("lastVerifiedAt", System.currentTimeMillis()),
                        verificationStatus = o.optString("verificationStatus", VaultVerificationStatus.ESTIMATE)
                    )
                )
            }
        }
        root.optJSONArray("contacts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                saveContact(
                    VaultContact(
                        id = o.optLong("id", System.nanoTime()),
                        memberId = if (o.isNull("memberId")) null else o.optLong("memberId"),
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
            }
        }
        root.optJSONArray("instructions")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                saveInstruction(
                    VaultInstruction(
                        id = o.optLong("id", System.nanoTime()),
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
            }
        }
        root.optJSONArray("trustedContacts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                saveTrustedContact(
                    VaultTrustedContact(
                        id = o.optLong("id", System.nanoTime()),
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
            }
        }
            root.optJSONArray("documents")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    saveDocument(
                        VaultDocument(
                            id = o.optLong("id", System.nanoTime()),
                            memberId = if (o.isNull("memberId")) null else o.optLong("memberId"),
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
                }
            }
            root.optJSONArray("nominees")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val now = System.currentTimeMillis()
                    dao.upsertNominee(
                        VaultNomineeEntity(
                            id = o.optLong("id", System.nanoTime()),
                            recordType = o.optString("recordType", VaultNomineeRecordType.BANK),
                            recordId = o.optLong("recordId"),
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
                }
            }
            logAudit("BACKUP_RESTORE", "Restored Family Legacy Vault from encrypted backup")
        }
    }

    private fun VaultMemberEntity.toDomain() = VaultMember(
        id = id,
        fullName = fullName,
        relationship = relationship,
        dateOfBirth = dateOfBirth,
        mobile = VaultSecurityManager.decryptField(mobileEnc),
        email = VaultSecurityManager.decryptField(emailEnc),
        address = VaultSecurityManager.decryptField(addressEnc),
        emergencyContact = VaultSecurityManager.decryptField(emergencyContactEnc),
        idRefs = VaultSecurityManager.decryptField(idRefsEnc),
        photoFileName = photoFileName,
        consentConfirmed = consentConfirmed,
        consentNote = consentNote,
        notes = VaultSecurityManager.decryptField(notesEnc),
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
        accountNumber = VaultSecurityManager.decryptField(accountNumberEnc),
        maskedAccountNumber = maskedAccountNumber,
        ifsc = VaultSecurityManager.decryptField(ifscEnc),
        jointHolder = jointHolder,
        nomineeName = nomineeName,
        nomineeRelationship = nomineeRelationship,
        nomineeContact = VaultSecurityManager.decryptField(nomineeContactEnc),
        nomineeVerifiedDate = nomineeVerifiedDate,
        internetBankingUrl = internetBankingUrl,
        branchContact = VaultSecurityManager.decryptField(branchContactEnc),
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
        accountOrFolio = VaultSecurityManager.decryptField(accountOrFolioEnc),
        maskedAccountOrFolio = maskedAccountOrFolio,
        secondaryId = VaultSecurityManager.decryptField(secondaryIdEnc),
        holderName = holderName,
        jointHolder = jointHolder,
        nomineeName = nomineeName,
        nomineeRelationship = nomineeRelationship,
        nomineeContact = VaultSecurityManager.decryptField(nomineeContactEnc),
        nomineeVerifiedDate = nomineeVerifiedDate,
        approxValue = approxValue,
        statementDate = statementDate,
        maturityDate = maturityDate,
        supportContact = VaultSecurityManager.decryptField(supportContactEnc),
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
        policyNumber = VaultSecurityManager.decryptField(policyNumberEnc),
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
        nomineeContact = VaultSecurityManager.decryptField(nomineeContactEnc),
        nomineeVerifiedDate = nomineeVerifiedDate,
        beneficiaryDetails = beneficiaryDetails,
        cashlessNetworkOrTpa = cashlessNetworkOrTpa,
        agentContact = VaultSecurityManager.decryptField(agentContactEnc),
        claimHelpline = VaultSecurityManager.decryptField(claimHelplineEnc),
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
        documentRef = VaultSecurityManager.decryptField(documentRefEnc),
        storageLocation = VaultSecurityManager.decryptField(storageLocationEnc),
        nomineeName = nomineeName,
        nomineeRelationship = nomineeRelationship,
        nomineeVerifiedDate = nomineeVerifiedDate,
        successionNotes = successionNotes,
        importantContact = VaultSecurityManager.decryptField(importantContactEnc),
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
        accountRef = VaultSecurityManager.decryptField(accountRefEnc),
        maskedAccountRef = maskedAccountRef,
        outstandingPrincipal = outstandingPrincipal,
        emi = emi,
        interestRate = interestRate,
        nextDueDate = nextDueDate,
        maturityDate = maturityDate,
        coBorrower = coBorrower,
        guarantor = guarantor,
        lenderContact = VaultSecurityManager.decryptField(lenderContactEnc),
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
        internalFileName = VaultSecurityManager.decryptField(fileNameEnc),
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
        phone = VaultSecurityManager.decryptField(phoneEnc),
        email = VaultSecurityManager.decryptField(emailEnc),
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
        content = VaultSecurityManager.decryptField(contentEnc),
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
        phone = VaultSecurityManager.decryptField(phoneEnc),
        email = VaultSecurityManager.decryptField(emailEnc),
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
        contact = VaultSecurityManager.decryptField(contactEnc),
        address = VaultSecurityManager.decryptField(addressEnc),
        allocationPercent = allocationPercent,
        isMinor = isMinor,
        guardianName = guardianName,
        guardianRelationship = guardianRelationship,
        guardianContact = VaultSecurityManager.decryptField(guardianContactEnc),
        notes = VaultSecurityManager.decryptField(notesEnc),
        status = status,
        verifiedDate = verifiedDate,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}
