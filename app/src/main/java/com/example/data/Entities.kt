package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transactions",
    indices = [
        Index(value = ["date"], name = "index_transactions_date"),
        Index(value = ["paymentMode"], name = "index_transactions_paymentMode"),
        Index(value = ["category"], name = "index_transactions_category"),
        Index(value = ["importBatchId"], name = "index_transactions_importBatchId"),
        Index(value = ["date", "isIncome"], name = "index_transactions_date_isIncome"),
        Index(value = ["category", "date"], name = "index_transactions_category_date"),
        Index(value = ["paymentMode", "date"], name = "index_transactions_paymentMode_date")
    ]
)
data class TransactionEntity(
    @PrimaryKey val id: Long,
    val amount: Double,
    val category: String,
    val isIncome: Boolean = false,
    val note: String = "",
    val tags: String = "",
    val date: String, // YYYY-MM-DD
    val paymentMode: String = "", // "a:<id>", "c:<id>", or legacy string like "Bank"
    val ref: String? = null,
    val txKind: String = "", // Optional explicit TransactionKind override (empty = auto-classified)
    val principalPart: Double = 0.0,
    val interestPart: Double = 0.0,
    val chargesPart: Double = 0.0,
    val receiptUri: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val importBatchId: Long = 0L
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val emoji: String,
    val colorHex: String,
    val budgetLimit: Double = 0.0,
    val sortOrder: Int = 0,
    val rolloverEnabled: Boolean = false,
    val budgetPeriod: String = "MONTHLY" // MONTHLY or WEEKLY
)

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val balance: Double,
    val accountType: String = "Bank", // Bank, Cash, Wallet, Investment, Other
    val institutionName: String = "",
    val accountLast4: String = "",
    val lastReconciledAt: Long = 0L
)

@Entity(tableName = "loans")
data class LoanEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val originalAmount: Double = 0.0,
    val outstanding: Double,
    val emi: Double,
    val interestRate: Double = 0.0,
    val dueDay: Int,
    val startDate: String = "",
    val maturityDate: String = "",
    val lender: String = "",
    val loanInsuranceName: String = "",
    val foreclosureChargePct: Double = 0.0,
    val processingFee: Double = 0.0
)

@Entity(
    tableName = "loan_rate_changes",
    indices = [Index(value = ["loanId"], name = "index_loan_rate_changes_loanId")]
)
data class LoanRateChangeEntity(
    @PrimaryKey val id: Long,
    val loanId: Long,
    val effectiveDateYmd: String, // YYYY-MM-DD
    val newAnnualRatePct: Double,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "credit_cards")
data class CreditCardEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val last4: String = "",
    val creditLimit: Double = 0.0,
    val outstanding: Double,
    val dueDay: Int,
    val statementBalance: Double = 0.0,
    val minDue: Double = 0.0,
    val billingCycleDay: Int = 1
)

@Entity(tableName = "transfers")
data class TransferEntity(
    @PrimaryKey val id: Long,
    val amount: Double,
    val fromAccount: String, // "a:<id>" or "c:<id>"
    val toAccount: String,
    val date: String // YYYY-MM-DD
)

@Entity(tableName = "ious")
data class IouEntity(
    @PrimaryKey val id: Long,
    val person: String,
    val amount: Double,
    val isLent: Boolean, // true = they owe me, false = I owe them
    val note: String = "",
    val date: String,
    val accountKey: String = "",
    val isSettled: Boolean = false
)

@Entity(tableName = "savings_goals")
data class SavingsGoalEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val targetAmount: Double,
    val savedAmount: Double = 0.0,
    val targetDate: String = ""
)

@Entity(tableName = "recurring_entries")
data class RecurringEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val amount: Double,
    val category: String,
    val dayOfMonth: Int,
    val lastPostedYearMonth: Int? = null // year * 12 + monthIndex(0..11)
)

@Entity(tableName = "category_rules")
data class CategoryRuleEntity(
    @PrimaryKey val keyword: String,
    val categoryName: String
)

@Entity(tableName = "insurances")
data class InsuranceEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val type: String = "Health",          // Health, Term, Home Loan, Vehicle, Life, Travel, Other
    val insurer: String = "",
    val policyNumber: String = "",
    val coverageAmount: Double = 0.0,     // Sum assured / Coverage
    val premiumAmount: Double = 0.0,      // Premium per billing cycle
    val frequency: String = "Yearly",     // Yearly, Half-Yearly, Quarterly, Monthly, One-Time
    val nextDueDate: String = "",         // YYYY-MM-DD
    val totalPaid: Double = 0.0,
    val linkedLoanName: String = "",
    val notes: String = ""
)

@Entity(
    tableName = "account_reconciliations",
    indices = [Index(value = ["accountId"], name = "index_account_reconciliations_accountId")]
)
data class AccountReconciliationEntity(
    @PrimaryKey val id: Long,
    val accountId: Long,
    val accountName: String,
    val expectedBalance: Double,
    val actualBalance: Double,
    val difference: Double,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "net_worth_snapshots",
    indices = [Index(value = ["date"], name = "index_net_worth_snapshots_date")]
)
data class NetWorthSnapshotEntity(
    @PrimaryKey val id: Long,
    val date: String, // YYYY-MM-DD
    val liquidAssets: Double,
    val investments: Double,
    val totalLiabilities: Double,
    val netWorth: Double,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "assets",
    indices = [Index(value = ["linkedLoanId"], name = "index_assets_linkedLoanId")]
)
data class AssetEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val category: String = "Other", // Property, Vehicle, Gold, Fixed Deposit, PPF, EPF, NPS, Mutual Funds, Other
    val currentValue: Double,
    val lastUpdatedDate: String = "", // YYYY-MM-DD
    val linkedLoanId: Long? = null,
    val notes: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "split_groups")
data class SplitGroupEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val groupType: String = "TRIP", // TRIP or HOUSEHOLD
    val selfMemberName: String = "Me",
    val membersCsv: String = "Me",
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "split_expenses",
    indices = [Index(value = ["groupId"], name = "index_split_expenses_groupId")]
)
data class SplitExpenseEntity(
    @PrimaryKey val id: Long,
    val groupId: Long,
    val title: String,
    val totalAmount: Double,
    val category: String = "Other",
    val dateYmd: String,
    val paidByMember: String,
    val splitMode: String = "EQUAL", // EQUAL, PERCENT, EXACT, ITEMIZED, SETTLEMENT
    val myShareAmount: Double = 0.0,
    val accountKey: String = "",
    val linkedTxIdsCsv: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "split_shares",
    indices = [
        Index(value = ["expenseId"], name = "index_split_shares_expenseId"),
        Index(value = ["groupId"], name = "index_split_shares_groupId")
    ]
)
data class SplitShareEntity(
    @PrimaryKey val id: Long,
    val expenseId: Long,
    val groupId: Long,
    val memberName: String,
    val shareAmount: Double,
    val sharePercent: Double = 0.0,
    val itemLabel: String = ""
)

@Entity(tableName = "import_profiles")
data class ImportProfileEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val accountKey: String = "",
    val dateColIndex: Int = 0,
    val descColIndex: Int = 1,
    val debitColIndex: Int = -1,
    val creditColIndex: Int = -1,
    val amountColIndex: Int = 2,
    val typeColIndex: Int = -1,
    val hasHeaderRow: Boolean = true,
    val delimiter: String = ",",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "import_batches")
data class ImportBatchEntity(
    @PrimaryKey val id: Long,
    val profileName: String,
    val sourceType: String, // "CSV" or "PDF"
    val fileName: String,
    val accountKey: String,
    val rowCount: Int,
    val totalAmount: Double,
    val appliedToAccountBalance: Boolean = false,
    val importedAt: Long = System.currentTimeMillis()
)

