package com.example.vault.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {
    // Members
    @Query("SELECT * FROM vault_members ORDER BY CASE WHEN relationship = 'Self' THEN 0 ELSE 1 END, fullName ASC")
    fun observeMembers(): Flow<List<VaultMemberEntity>>

    @Query("SELECT * FROM vault_members")
    suspend fun getMembersOnce(): List<VaultMemberEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMember(member: VaultMemberEntity)

    @Query("DELETE FROM vault_members WHERE id = :id")
    suspend fun deleteMember(id: Long)

    // Bank Accounts & Deposits
    @Query("SELECT * FROM vault_bank_accounts ORDER BY bankName ASC, id DESC")
    fun observeBankAccounts(): Flow<List<VaultBankAccountEntity>>

    @Query("SELECT * FROM vault_bank_accounts")
    suspend fun getBankAccountsOnce(): List<VaultBankAccountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBankAccount(account: VaultBankAccountEntity)

    @Query("DELETE FROM vault_bank_accounts WHERE id = :id")
    suspend fun deleteBankAccount(id: Long)

    // Investments & Retirement
    @Query("SELECT * FROM vault_investments ORDER BY category ASC, institutionName ASC")
    fun observeInvestments(): Flow<List<VaultInvestmentEntity>>

    @Query("SELECT * FROM vault_investments")
    suspend fun getInvestmentsOnce(): List<VaultInvestmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInvestment(investment: VaultInvestmentEntity)

    @Query("DELETE FROM vault_investments WHERE id = :id")
    suspend fun deleteInvestment(id: Long)

    // Insurance Policies
    @Query("SELECT * FROM vault_insurances ORDER BY section ASC, insurer ASC")
    fun observeInsurances(): Flow<List<VaultInsuranceEntity>>

    @Query("SELECT * FROM vault_insurances")
    suspend fun getInsurancesOnce(): List<VaultInsuranceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInsurance(insurance: VaultInsuranceEntity)

    @Query("DELETE FROM vault_insurances WHERE id = :id")
    suspend fun deleteInsurance(id: Long)

    // Property & Physical Assets
    @Query("SELECT * FROM vault_assets ORDER BY assetType ASC, description ASC")
    fun observeAssets(): Flow<List<VaultAssetEntity>>

    @Query("SELECT * FROM vault_assets")
    suspend fun getAssetsOnce(): List<VaultAssetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAsset(asset: VaultAssetEntity)

    @Query("DELETE FROM vault_assets WHERE id = :id")
    suspend fun deleteAsset(id: Long)

    // Loans & Liabilities
    @Query("SELECT * FROM vault_liabilities ORDER BY liabilityType ASC, lender ASC")
    fun observeLiabilities(): Flow<List<VaultLiabilityEntity>>

    @Query("SELECT * FROM vault_liabilities")
    suspend fun getLiabilitiesOnce(): List<VaultLiabilityEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLiability(liability: VaultLiabilityEntity)

    @Query("DELETE FROM vault_liabilities WHERE id = :id")
    suspend fun deleteLiability(id: Long)

    // Documents
    @Query("SELECT * FROM vault_documents ORDER BY updatedAt DESC")
    fun observeDocuments(): Flow<List<VaultDocumentEntity>>

    @Query("SELECT * FROM vault_documents")
    suspend fun getDocumentsOnce(): List<VaultDocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(document: VaultDocumentEntity)

    @Query("DELETE FROM vault_documents WHERE id = :id")
    suspend fun deleteDocument(id: Long)

    // Contacts
    @Query("SELECT * FROM vault_contacts ORDER BY roleCategory ASC, name ASC")
    fun observeContacts(): Flow<List<VaultContactEntity>>

    @Query("SELECT * FROM vault_contacts")
    suspend fun getContactsOnce(): List<VaultContactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContact(contact: VaultContactEntity)

    @Query("DELETE FROM vault_contacts WHERE id = :id")
    suspend fun deleteContact(id: Long)

    // Emergency Instructions & Checklists
    @Query("SELECT * FROM vault_instructions ORDER BY isChecklistItem ASC, sortOrder ASC, id ASC")
    fun observeInstructions(): Flow<List<VaultInstructionEntity>>

    @Query("SELECT * FROM vault_instructions")
    suspend fun getInstructionsOnce(): List<VaultInstructionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInstruction(instruction: VaultInstructionEntity)

    @Query("DELETE FROM vault_instructions WHERE id = :id")
    suspend fun deleteInstruction(id: Long)

    // Trusted Contacts
    @Query("SELECT * FROM vault_trusted_contacts ORDER BY isRevoked ASC, grantedAt DESC")
    fun observeTrustedContacts(): Flow<List<VaultTrustedContactEntity>>

    @Query("SELECT * FROM vault_trusted_contacts")
    suspend fun getTrustedContactsOnce(): List<VaultTrustedContactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrustedContact(contact: VaultTrustedContactEntity)

    @Query("DELETE FROM vault_trusted_contacts WHERE id = :id")
    suspend fun deleteTrustedContact(id: Long)

    // Audit Logs
    @Query("SELECT * FROM vault_audit_logs ORDER BY timestamp DESC LIMIT 150")
    fun observeAuditLogs(): Flow<List<VaultAuditLogEntity>>

    @Query("SELECT * FROM vault_audit_logs ORDER BY timestamp DESC LIMIT 500")
    suspend fun getAuditLogsOnce(): List<VaultAuditLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLog(log: VaultAuditLogEntity)

    // Bulk Restore (preserving non-vault tables completely)
    @Query("DELETE FROM vault_members")
    suspend fun clearMembers()

    @Query("DELETE FROM vault_bank_accounts")
    suspend fun clearBankAccounts()

    @Query("DELETE FROM vault_investments")
    suspend fun clearInvestments()

    @Query("DELETE FROM vault_insurances")
    suspend fun clearInsurances()

    @Query("DELETE FROM vault_assets")
    suspend fun clearAssets()

    @Query("DELETE FROM vault_liabilities")
    suspend fun clearLiabilities()

    @Query("DELETE FROM vault_documents")
    suspend fun clearDocuments()

    @Query("DELETE FROM vault_contacts")
    suspend fun clearContacts()

    @Query("DELETE FROM vault_instructions")
    suspend fun clearInstructions()

    @Query("DELETE FROM vault_trusted_contacts")
    suspend fun clearTrustedContacts()

    // Readiness Score Snapshots (Immutable History)
    @Query("SELECT * FROM vault_readiness_snapshots ORDER BY recordedAt DESC LIMIT 120")
    fun observeReadinessSnapshots(): Flow<List<VaultReadinessSnapshotEntity>>

    @Query("SELECT * FROM vault_readiness_snapshots ORDER BY recordedAt DESC LIMIT 120")
    suspend fun getReadinessSnapshotsOnce(): List<VaultReadinessSnapshotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReadinessSnapshot(snapshot: VaultReadinessSnapshotEntity)

    // Confirmed Not Applicable Categories
    @Query("SELECT * FROM vault_readiness_na ORDER BY confirmedAt DESC")
    fun observeReadinessNa(): Flow<List<VaultReadinessNaEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadinessNa(entry: VaultReadinessNaEntity)

    @Query("DELETE FROM vault_readiness_na WHERE scopeKey = :scopeKey AND categoryKey = :categoryKey")
    suspend fun deleteReadinessNa(scopeKey: String, categoryKey: String)

    // Dedicated Family Legacy Vault Nominees
    @Query("SELECT * FROM vault_nominees ORDER BY recordType ASC, recordId ASC, id ASC")
    fun observeNominees(): Flow<List<VaultNomineeEntity>>

    @Query("SELECT * FROM vault_nominees")
    suspend fun getNomineesOnce(): List<VaultNomineeEntity>

    @Query("SELECT * FROM vault_nominees WHERE recordType = :recordType AND recordId = :recordId ORDER BY id ASC")
    suspend fun getNomineesForRecord(recordType: String, recordId: Long): List<VaultNomineeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNominee(nominee: VaultNomineeEntity)

    @Query("DELETE FROM vault_nominees WHERE id = :id")
    suspend fun deleteNominee(id: Long)

    @Query("DELETE FROM vault_nominees WHERE recordType = :recordType AND recordId = :recordId")
    suspend fun deleteNomineesForRecord(recordType: String, recordId: Long)

    @Query("DELETE FROM vault_nominees")
    suspend fun clearNominees()
}

