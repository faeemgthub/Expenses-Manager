package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpenseDao {
    // Transactions
    @Query("SELECT * FROM transactions ORDER BY date DESC, id DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY date DESC, id DESC")
    suspend fun getAllTransactions(): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransaction(tx: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransactions(txs: List<TransactionEntity>)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransaction(id: Long)

    @Query("UPDATE transactions SET category = :newName WHERE category = :oldName")
    suspend fun renameTransactionCategory(oldName: String, newName: String)

    @Query("DELETE FROM transactions")
    suspend fun clearTransactions()

    // Categories
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder ASC")
    suspend fun getAllCategories(): List<CategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategory(cat: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(cats: List<CategoryEntity>)

    @Query("DELETE FROM categories WHERE name = :name")
    suspend fun deleteCategory(name: String)

    @Query("DELETE FROM categories")
    suspend fun clearCategories()

    // Accounts
    @Query("SELECT * FROM accounts ORDER BY id ASC")
    fun observeAccounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY id ASC")
    suspend fun getAllAccounts(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun getAccountById(id: Long): AccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccounts(accounts: List<AccountEntity>)

    @Query("DELETE FROM accounts")
    suspend fun clearAccounts()

    // Loans
    @Query("SELECT * FROM loans ORDER BY id ASC")
    fun observeLoans(): Flow<List<LoanEntity>>

    @Query("SELECT * FROM loans ORDER BY id ASC")
    suspend fun getAllLoans(): List<LoanEntity>

    @Query("SELECT * FROM loans WHERE id = :id")
    suspend fun getLoanById(id: Long): LoanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLoan(loan: LoanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLoans(loans: List<LoanEntity>)

    @Query("DELETE FROM loans WHERE id = :id")
    suspend fun deleteLoan(id: Long)

    @Query("DELETE FROM loans")
    suspend fun clearLoans()

    // Credit Cards
    @Query("SELECT * FROM credit_cards ORDER BY id ASC")
    fun observeCards(): Flow<List<CreditCardEntity>>

    @Query("SELECT * FROM credit_cards ORDER BY id ASC")
    suspend fun getAllCards(): List<CreditCardEntity>

    @Query("SELECT * FROM credit_cards WHERE id = :id")
    suspend fun getCardById(id: Long): CreditCardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCard(card: CreditCardEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCards(cards: List<CreditCardEntity>)

    @Query("DELETE FROM credit_cards WHERE id = :id")
    suspend fun deleteCard(id: Long)

    @Query("DELETE FROM credit_cards")
    suspend fun clearCards()

    // Transfers
    @Query("SELECT * FROM transfers ORDER BY id DESC")
    fun observeTransfers(): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers ORDER BY id DESC")
    suspend fun getAllTransfers(): List<TransferEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransfer(transfer: TransferEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransfers(transfers: List<TransferEntity>)

    @Query("DELETE FROM transfers WHERE id = :id")
    suspend fun deleteTransfer(id: Long)

    @Query("DELETE FROM transfers")
    suspend fun clearTransfers()

    // IOUs
    @Query("SELECT * FROM ious ORDER BY id DESC")
    fun observeIous(): Flow<List<IouEntity>>

    @Query("SELECT * FROM ious ORDER BY id DESC")
    suspend fun getAllIous(): List<IouEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIou(iou: IouEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIous(ious: List<IouEntity>)

    @Query("DELETE FROM ious WHERE id = :id")
    suspend fun deleteIou(id: Long)

    @Query("DELETE FROM ious")
    suspend fun clearIous()

    // Savings Goals
    @Query("SELECT * FROM savings_goals ORDER BY id ASC")
    fun observeGoals(): Flow<List<SavingsGoalEntity>>

    @Query("SELECT * FROM savings_goals ORDER BY id ASC")
    suspend fun getAllGoals(): List<SavingsGoalEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoal(goal: SavingsGoalEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGoals(goals: List<SavingsGoalEntity>)

    @Query("DELETE FROM savings_goals WHERE id = :id")
    suspend fun deleteGoal(id: Long)

    @Query("DELETE FROM savings_goals")
    suspend fun clearGoals()

    // Recurring Entries
    @Query("SELECT * FROM recurring_entries ORDER BY id ASC")
    fun observeRecurring(): Flow<List<RecurringEntity>>

    @Query("SELECT * FROM recurring_entries ORDER BY id ASC")
    suspend fun getAllRecurring(): List<RecurringEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecurring(rec: RecurringEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecurrings(recs: List<RecurringEntity>)

    @Query("DELETE FROM recurring_entries WHERE id = :id")
    suspend fun deleteRecurring(id: Long)

    @Query("UPDATE recurring_entries SET category = :newName WHERE category = :oldName")
    suspend fun renameRecurringCategory(oldName: String, newName: String)

    @Query("DELETE FROM recurring_entries")
    suspend fun clearRecurring()

    // Auto-categorization Rules
    @Query("SELECT * FROM category_rules")
    fun observeRules(): Flow<List<CategoryRuleEntity>>

    @Query("SELECT * FROM category_rules")
    suspend fun getAllRules(): List<CategoryRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRule(rule: CategoryRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRules(rules: List<CategoryRuleEntity>)

    @Query("UPDATE category_rules SET categoryName = :newName WHERE categoryName = :oldName")
    suspend fun renameRuleCategory(oldName: String, newName: String)

    @Query("DELETE FROM category_rules")
    suspend fun clearRules()

    // Insurances
    @Query("SELECT * FROM insurances ORDER BY id ASC")
    fun observeInsurances(): Flow<List<InsuranceEntity>>

    @Query("SELECT * FROM insurances ORDER BY id ASC")
    suspend fun getAllInsurances(): List<InsuranceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInsurance(insurance: InsuranceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInsurances(insurances: List<InsuranceEntity>)

    @Query("DELETE FROM insurances WHERE id = :id")
    suspend fun deleteInsurance(id: Long)

    @Query("DELETE FROM insurances")
    suspend fun clearInsurances()

    // Account Reconciliations
    @Query("SELECT * FROM account_reconciliations ORDER BY createdAt DESC, id DESC")
    fun observeReconciliations(): Flow<List<AccountReconciliationEntity>>

    @Query("SELECT * FROM account_reconciliations ORDER BY createdAt DESC, id DESC")
    suspend fun getAllReconciliations(): List<AccountReconciliationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReconciliation(rec: AccountReconciliationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReconciliations(recs: List<AccountReconciliationEntity>)

    @Query("DELETE FROM account_reconciliations")
    suspend fun clearReconciliations()

    // Net Worth Snapshots
    @Query("SELECT * FROM net_worth_snapshots ORDER BY date DESC, id DESC")
    fun observeNetWorthSnapshots(): Flow<List<NetWorthSnapshotEntity>>

    @Query("SELECT * FROM net_worth_snapshots ORDER BY date DESC, id DESC")
    suspend fun getAllNetWorthSnapshots(): List<NetWorthSnapshotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNetWorthSnapshot(snapshot: NetWorthSnapshotEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNetWorthSnapshots(snapshots: List<NetWorthSnapshotEntity>)

    @Query("DELETE FROM net_worth_snapshots")
    suspend fun clearNetWorthSnapshots()

    // Assets (Property, Vehicle, Gold, FD, PPF, EPF, NPS, Mutual Funds, Other)
    @Query("SELECT * FROM assets ORDER BY id ASC")
    fun observeAssets(): Flow<List<AssetEntity>>

    @Query("SELECT * FROM assets ORDER BY id ASC")
    suspend fun getAllAssets(): List<AssetEntity>

    @Query("SELECT * FROM assets WHERE id = :id")
    suspend fun getAssetById(id: Long): AssetEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAsset(asset: AssetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAssets(assets: List<AssetEntity>)

    @Query("DELETE FROM assets WHERE id = :id")
    suspend fun deleteAsset(id: Long)

    @Query("DELETE FROM assets")
    suspend fun clearAssets()
}
