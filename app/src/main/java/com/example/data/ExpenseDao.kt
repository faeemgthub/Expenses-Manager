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

    @Query("SELECT * FROM transactions ORDER BY date DESC, id DESC LIMIT :limit OFFSET :offset")
    suspend fun getTransactionsPaged(limit: Int, offset: Int): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE date BETWEEN :startDate AND :endDate AND isIncome = :isIncome ORDER BY date DESC, id DESC")
    suspend fun getTransactionsInDateRange(startDate: String, endDate: String, isIncome: Boolean): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE category = :category AND date BETWEEN :startDate AND :endDate ORDER BY date DESC, id DESC")
    suspend fun getTransactionsByCategoryInDateRange(category: String, startDate: String, endDate: String): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE paymentMode = :paymentMode AND date BETWEEN :startDate AND :endDate ORDER BY date DESC, id DESC")
    suspend fun getTransactionsByAccountInDateRange(paymentMode: String, startDate: String, endDate: String): List<TransactionEntity>

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun getTransactionCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransaction(tx: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransactions(txs: List<TransactionEntity>)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransaction(id: Long)

    @Query("UPDATE transactions SET category = :newName WHERE category = :oldName")
    suspend fun renameTransactionCategory(oldName: String, newName: String)

    @Query("DELETE FROM transactions WHERE importBatchId = :batchId")
    suspend fun deleteTransactionsByImportBatch(batchId: Long)

    @Query("SELECT * FROM transactions WHERE importBatchId = :batchId ORDER BY date DESC, id DESC")
    suspend fun getTransactionsByImportBatch(batchId: Long): List<TransactionEntity>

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

    // Loan Rate Changes (Floating Rates)
    @Query("SELECT * FROM loan_rate_changes ORDER BY effectiveDateYmd ASC, id ASC")
    fun observeLoanRateChanges(): Flow<List<LoanRateChangeEntity>>

    @Query("SELECT * FROM loan_rate_changes ORDER BY effectiveDateYmd ASC, id ASC")
    suspend fun getAllLoanRateChanges(): List<LoanRateChangeEntity>

    @Query("SELECT * FROM loan_rate_changes WHERE loanId = :loanId ORDER BY effectiveDateYmd ASC, id ASC")
    suspend fun getRateChangesForLoan(loanId: Long): List<LoanRateChangeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLoanRateChange(change: LoanRateChangeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLoanRateChanges(changes: List<LoanRateChangeEntity>)

    @Query("DELETE FROM loan_rate_changes WHERE id = :id")
    suspend fun deleteLoanRateChange(id: Long)

    @Query("DELETE FROM loan_rate_changes WHERE loanId = :loanId")
    suspend fun deleteRateChangesForLoan(loanId: Long)

    @Query("DELETE FROM loan_rate_changes")
    suspend fun clearLoanRateChanges()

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

    // Trip & Household Split Groups
    @Query("SELECT * FROM split_groups ORDER BY createdAt DESC, id DESC")
    fun observeSplitGroups(): Flow<List<SplitGroupEntity>>

    @Query("SELECT * FROM split_groups ORDER BY createdAt DESC, id DESC")
    suspend fun getAllSplitGroups(): List<SplitGroupEntity>

    @Query("SELECT * FROM split_groups WHERE id = :id")
    suspend fun getSplitGroupById(id: Long): SplitGroupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSplitGroup(group: SplitGroupEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSplitGroups(groups: List<SplitGroupEntity>)

    @Query("DELETE FROM split_groups WHERE id = :id")
    suspend fun deleteSplitGroup(id: Long)

    @Query("DELETE FROM split_groups")
    suspend fun clearSplitGroups()

    // Split Expenses
    @Query("SELECT * FROM split_expenses ORDER BY dateYmd DESC, id DESC")
    fun observeSplitExpenses(): Flow<List<SplitExpenseEntity>>

    @Query("SELECT * FROM split_expenses ORDER BY dateYmd DESC, id DESC")
    suspend fun getAllSplitExpenses(): List<SplitExpenseEntity>

    @Query("SELECT * FROM split_expenses WHERE groupId = :groupId ORDER BY dateYmd DESC, id DESC")
    suspend fun getSplitExpensesForGroup(groupId: Long): List<SplitExpenseEntity>

    @Query("SELECT * FROM split_expenses WHERE id = :id")
    suspend fun getSplitExpenseById(id: Long): SplitExpenseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSplitExpense(expense: SplitExpenseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSplitExpenses(expenses: List<SplitExpenseEntity>)

    @Query("DELETE FROM split_expenses WHERE id = :id")
    suspend fun deleteSplitExpense(id: Long)

    @Query("DELETE FROM split_expenses WHERE groupId = :groupId")
    suspend fun deleteSplitExpensesForGroup(groupId: Long)

    @Query("DELETE FROM split_expenses")
    suspend fun clearSplitExpenses()

    // Split Shares
    @Query("SELECT * FROM split_shares ORDER BY id ASC")
    fun observeSplitShares(): Flow<List<SplitShareEntity>>

    @Query("SELECT * FROM split_shares ORDER BY id ASC")
    suspend fun getAllSplitShares(): List<SplitShareEntity>

    @Query("SELECT * FROM split_shares WHERE expenseId = :expenseId ORDER BY id ASC")
    suspend fun getSplitSharesForExpense(expenseId: Long): List<SplitShareEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSplitShares(shares: List<SplitShareEntity>)

    @Query("DELETE FROM split_shares WHERE expenseId = :expenseId")
    suspend fun deleteSplitSharesForExpense(expenseId: Long)

    @Query("DELETE FROM split_shares WHERE groupId = :groupId")
    suspend fun deleteSplitSharesForGroup(groupId: Long)

    @Query("DELETE FROM split_shares")
    suspend fun clearSplitShares()

    // Import Profiles (Column Mapping Wizard presets)
    @Query("SELECT * FROM import_profiles ORDER BY updatedAt DESC, id DESC")
    fun observeImportProfiles(): Flow<List<ImportProfileEntity>>

    @Query("SELECT * FROM import_profiles ORDER BY updatedAt DESC, id DESC")
    suspend fun getAllImportProfiles(): List<ImportProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertImportProfile(profile: ImportProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertImportProfiles(profiles: List<ImportProfileEntity>)

    @Query("DELETE FROM import_profiles WHERE id = :id")
    suspend fun deleteImportProfile(id: Long)

    @Query("DELETE FROM import_profiles")
    suspend fun clearImportProfiles()

    // Import Batches (Undo whole import batch)
    @Query("SELECT * FROM import_batches ORDER BY importedAt DESC, id DESC")
    fun observeImportBatches(): Flow<List<ImportBatchEntity>>

    @Query("SELECT * FROM import_batches ORDER BY importedAt DESC, id DESC")
    suspend fun getAllImportBatches(): List<ImportBatchEntity>

    @Query("SELECT * FROM import_batches WHERE id = :id")
    suspend fun getImportBatchById(id: Long): ImportBatchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertImportBatch(batch: ImportBatchEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertImportBatches(batches: List<ImportBatchEntity>)

    @Query("DELETE FROM import_batches WHERE id = :id")
    suspend fun deleteImportBatch(id: Long)

    @Query("DELETE FROM import_batches")
    suspend fun clearImportBatches()
}

