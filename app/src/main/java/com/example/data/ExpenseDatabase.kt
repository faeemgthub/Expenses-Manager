package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TransactionEntity::class,
        CategoryEntity::class,
        AccountEntity::class,
        LoanEntity::class,
        CreditCardEntity::class,
        TransferEntity::class,
        IouEntity::class,
        SavingsGoalEntity::class,
        RecurringEntity::class,
        CategoryRuleEntity::class,
        InsuranceEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class ExpenseDatabase : RoomDatabase() {
    abstract fun expenseDao(): ExpenseDao

    companion object {
        @Volatile
        private var INSTANCE: ExpenseDatabase? = null

        /** Safe, non-destructive migration preserving all existing user records while adding insurances. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `insurances` (
                        `id` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `insurer` TEXT NOT NULL,
                        `policyNumber` TEXT NOT NULL,
                        `coverageAmount` REAL NOT NULL,
                        `premiumAmount` REAL NOT NULL,
                        `frequency` TEXT NOT NULL,
                        `nextDueDate` TEXT NOT NULL,
                        `totalPaid` REAL NOT NULL,
                        `linkedLoanName` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): ExpenseDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ExpenseDatabase::class.java,
                    "expense_manager.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
