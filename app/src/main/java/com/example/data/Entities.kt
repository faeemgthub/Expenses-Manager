package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey val id: Long,
    val amount: Double,
    val category: String,
    val isIncome: Boolean = false,
    val note: String = "",
    val tags: String = "",
    val date: String, // YYYY-MM-DD
    val paymentMode: String = "", // "a:<id>", "c:<id>", or legacy string like "Bank"
    val ref: String? = null
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val emoji: String,
    val colorHex: String,
    val budgetLimit: Double = 0.0,
    val sortOrder: Int = 0
)

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val balance: Double
)

@Entity(tableName = "loans")
data class LoanEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val originalAmount: Double = 0.0,
    val outstanding: Double,
    val emi: Double,
    val interestRate: Double = 0.0,
    val dueDay: Int
)

@Entity(tableName = "credit_cards")
data class CreditCardEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val last4: String = "",
    val creditLimit: Double = 0.0,
    val outstanding: Double,
    val dueDay: Int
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
