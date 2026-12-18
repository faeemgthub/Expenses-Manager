package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

import com.example.vault.data.VaultAssetEntity
import com.example.vault.data.VaultAuditLogEntity
import com.example.vault.data.VaultBankAccountEntity
import com.example.vault.data.VaultContactEntity
import com.example.vault.data.VaultDao
import com.example.vault.data.VaultDocumentEntity
import com.example.vault.data.VaultInstructionEntity
import com.example.vault.data.VaultInsuranceEntity
import com.example.vault.data.VaultInvestmentEntity
import com.example.vault.data.VaultLiabilityEntity
import com.example.vault.data.VaultMemberEntity
import com.example.vault.data.VaultNomineeEntity
import com.example.vault.data.VaultReadinessNaEntity
import com.example.vault.data.VaultReadinessSnapshotEntity
import com.example.vault.data.VaultTrustedContactEntity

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
        InsuranceEntity::class,
        VaultMemberEntity::class,
        VaultBankAccountEntity::class,
        VaultInvestmentEntity::class,
        VaultInsuranceEntity::class,
        VaultAssetEntity::class,
        VaultLiabilityEntity::class,
        VaultDocumentEntity::class,
        VaultContactEntity::class,
        VaultInstructionEntity::class,
        VaultTrustedContactEntity::class,
        VaultAuditLogEntity::class,
        VaultReadinessSnapshotEntity::class,
        VaultReadinessNaEntity::class,
        VaultNomineeEntity::class,
        AccountReconciliationEntity::class,
        NetWorthSnapshotEntity::class,
        AssetEntity::class,
        LoanRateChangeEntity::class,
        SplitGroupEntity::class,
        SplitExpenseEntity::class,
        SplitShareEntity::class,
        ImportProfileEntity::class,
        ImportBatchEntity::class
    ],
    version = ExpenseDatabase.SCHEMA_VERSION,
    exportSchema = true
)
abstract class ExpenseDatabase : RoomDatabase() {
    abstract fun expenseDao(): ExpenseDao
    abstract fun vaultDao(): VaultDao

    companion object {
        const val SCHEMA_VERSION = 14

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

        /** Safe, non-destructive migration adding Family Legacy Vault tables while keeping all Expense Manager data untouched. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_members` (
                        `id` INTEGER NOT NULL,
                        `fullName` TEXT NOT NULL,
                        `relationship` TEXT NOT NULL,
                        `dateOfBirth` TEXT NOT NULL,
                        `mobileEnc` TEXT NOT NULL,
                        `emailEnc` TEXT NOT NULL,
                        `addressEnc` TEXT NOT NULL,
                        `emergencyContactEnc` TEXT NOT NULL,
                        `idRefsEnc` TEXT NOT NULL,
                        `photoFileName` TEXT NOT NULL,
                        `consentConfirmed` INTEGER NOT NULL,
                        `consentNote` TEXT NOT NULL,
                        `notesEnc` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastVerifiedAt` INTEGER NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_bank_accounts` (
                        `id` INTEGER NOT NULL,
                        `memberId` INTEGER NOT NULL,
                        `linkedExpenseAccountId` INTEGER,
                        `bankName` TEXT NOT NULL,
                        `branch` TEXT NOT NULL,
                        `accountHolder` TEXT NOT NULL,
                        `accountType` TEXT NOT NULL,
                        `accountNumberEnc` TEXT NOT NULL,
                        `maskedAccountNumber` TEXT NOT NULL,
                        `ifscEnc` TEXT NOT NULL,
                        `jointHolder` TEXT NOT NULL,
                        `nomineeName` TEXT NOT NULL,
                        `nomineeRelationship` TEXT NOT NULL,
                        `nomineeContactEnc` TEXT NOT NULL,
                        `nomineeVerifiedDate` TEXT NOT NULL,
                        `internetBankingUrl` TEXT NOT NULL,
                        `branchContactEnc` TEXT NOT NULL,
                        `approxBalance` REAL NOT NULL,
                        `maturityDate` TEXT NOT NULL,
                        `documentId` INTEGER,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastVerifiedAt` INTEGER NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_investments` (
                        `id` INTEGER NOT NULL,
                        `memberId` INTEGER NOT NULL,
                        `category` TEXT NOT NULL,
                        `institutionName` TEXT NOT NULL,
                        `schemeOrPortfolioName` TEXT NOT NULL,
                        `accountOrFolioEnc` TEXT NOT NULL,
                        `maskedAccountOrFolio` TEXT NOT NULL,
                        `secondaryIdEnc` TEXT NOT NULL,
                        `holderName` TEXT NOT NULL,
                        `jointHolder` TEXT NOT NULL,
                        `nomineeName` TEXT NOT NULL,
                        `nomineeRelationship` TEXT NOT NULL,
                        `nomineeContactEnc` TEXT NOT NULL,
                        `nomineeVerifiedDate` TEXT NOT NULL,
                        `approxValue` REAL NOT NULL,
                        `statementDate` TEXT NOT NULL,
                        `maturityDate` TEXT NOT NULL,
                        `supportContactEnc` TEXT NOT NULL,
                        `documentId` INTEGER,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastVerifiedAt` INTEGER NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_insurances` (
                        `id` INTEGER NOT NULL,
                        `memberId` INTEGER NOT NULL,
                        `linkedExpenseInsuranceId` INTEGER,
                        `section` TEXT NOT NULL,
                        `insurer` TEXT NOT NULL,
                        `policyNumberEnc` TEXT NOT NULL,
                        `maskedPolicyNumber` TEXT NOT NULL,
                        `policyholder` TEXT NOT NULL,
                        `lifeAssuredOrMembers` TEXT NOT NULL,
                        `planType` TEXT NOT NULL,
                        `sumAssured` REAL NOT NULL,
                        `commencementDate` TEXT NOT NULL,
                        `premiumAmount` REAL NOT NULL,
                        `premiumFrequency` TEXT NOT NULL,
                        `nextPremiumDueDate` TEXT NOT NULL,
                        `policyExpiryDate` TEXT NOT NULL,
                        `nomineeName` TEXT NOT NULL,
                        `nomineeRelationship` TEXT NOT NULL,
                        `nomineeContactEnc` TEXT NOT NULL,
                        `nomineeVerifiedDate` TEXT NOT NULL,
                        `beneficiaryDetails` TEXT NOT NULL,
                        `cashlessNetworkOrTpa` TEXT NOT NULL,
                        `agentContactEnc` TEXT NOT NULL,
                        `claimHelplineEnc` TEXT NOT NULL,
                        `documentId` INTEGER,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastVerifiedAt` INTEGER NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_assets` (
                        `id` INTEGER NOT NULL,
                        `memberId` INTEGER NOT NULL,
                        `assetType` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `ownerName` TEXT NOT NULL,
                        `jointOwner` TEXT NOT NULL,
                        `purchaseDate` TEXT NOT NULL,
                        `approxValue` REAL NOT NULL,
                        `documentRefEnc` TEXT NOT NULL,
                        `storageLocationEnc` TEXT NOT NULL,
                        `nomineeName` TEXT NOT NULL,
                        `nomineeRelationship` TEXT NOT NULL,
                        `nomineeVerifiedDate` TEXT NOT NULL,
                        `successionNotes` TEXT NOT NULL,
                        `importantContactEnc` TEXT NOT NULL,
                        `documentId` INTEGER,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastVerifiedAt` INTEGER NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_liabilities` (
                        `id` INTEGER NOT NULL,
                        `memberId` INTEGER NOT NULL,
                        `linkedExpenseLoanId` INTEGER,
                        `linkedExpenseCardId` INTEGER,
                        `liabilityType` TEXT NOT NULL,
                        `lender` TEXT NOT NULL,
                        `loanHolder` TEXT NOT NULL,
                        `accountRefEnc` TEXT NOT NULL,
                        `maskedAccountRef` TEXT NOT NULL,
                        `outstandingPrincipal` REAL NOT NULL,
                        `emi` REAL NOT NULL,
                        `interestRate` REAL NOT NULL,
                        `nextDueDate` TEXT NOT NULL,
                        `maturityDate` TEXT NOT NULL,
                        `coBorrower` TEXT NOT NULL,
                        `guarantor` TEXT NOT NULL,
                        `lenderContactEnc` TEXT NOT NULL,
                        `documentId` INTEGER,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastVerifiedAt` INTEGER NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_documents` (
                        `id` INTEGER NOT NULL,
                        `memberId` INTEGER,
                        `title` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `fileNameEnc` TEXT NOT NULL,
                        `originalFileName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `physicalLocation` TEXT NOT NULL,
                        `expiryDate` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastVerifiedAt` INTEGER NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_contacts` (
                        `id` INTEGER NOT NULL,
                        `memberId` INTEGER,
                        `name` TEXT NOT NULL,
                        `roleCategory` TEXT NOT NULL,
                        `organization` TEXT NOT NULL,
                        `phoneEnc` TEXT NOT NULL,
                        `emailEnc` TEXT NOT NULL,
                        `website` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastVerifiedAt` INTEGER NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_instructions` (
                        `id` INTEGER NOT NULL,
                        `category` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `contentEnc` TEXT NOT NULL,
                        `isChecklistItem` INTEGER NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `lastVerifiedAt` INTEGER NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_trusted_contacts` (
                        `id` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `relationship` TEXT NOT NULL,
                        `phoneEnc` TEXT NOT NULL,
                        `emailEnc` TEXT NOT NULL,
                        `permittedScopes` TEXT NOT NULL,
                        `verificationRequirement` TEXT NOT NULL,
                        `isRevoked` INTEGER NOT NULL,
                        `grantedAt` INTEGER NOT NULL,
                        `revokedAt` INTEGER,
                        `notes` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_audit_logs` (
                        `id` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `action` TEXT NOT NULL,
                        `actor` TEXT NOT NULL,
                        `summary` TEXT NOT NULL
                    , PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        /** Safe, non-destructive migration adding Readiness Score history & Not Applicable confirmations. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_readiness_snapshots` (
                        `id` INTEGER NOT NULL,
                        `recordedAt` INTEGER NOT NULL,
                        `dateYmd` TEXT NOT NULL,
                        `scopeKey` TEXT NOT NULL,
                        `overallScore` INTEGER NOT NULL,
                        `effectiveDenominator` INTEGER NOT NULL,
                        `completedChecks` INTEGER NOT NULL,
                        `pendingChecks` INTEGER NOT NULL,
                        `criticalIssues` INTEGER NOT NULL,
                        `outdatedRecords` INTEGER NOT NULL,
                        `categoryScoresJson` TEXT NOT NULL,
                        `excludedCategoriesCsv` TEXT NOT NULL,
                        `completedActionSummary` TEXT NOT NULL,
                        `newGapsSummary` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_readiness_na` (
                        `scopeKey` TEXT NOT NULL,
                        `categoryKey` TEXT NOT NULL,
                        `confirmedAt` INTEGER NOT NULL,
                        `reason` TEXT NOT NULL,
                        PRIMARY KEY(`scopeKey`, `categoryKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        /** Safe, non-destructive migration adding dedicated multi-nominee vault_nominees table. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `vault_nominees` (
                        `id` INTEGER NOT NULL,
                        `recordType` TEXT NOT NULL,
                        `recordId` INTEGER NOT NULL,
                        `memberId` INTEGER NOT NULL,
                        `fullName` TEXT NOT NULL,
                        `relationship` TEXT NOT NULL,
                        `dateOfBirth` TEXT NOT NULL,
                        `contactEnc` TEXT NOT NULL,
                        `addressEnc` TEXT NOT NULL,
                        `allocationPercent` REAL NOT NULL,
                        `isMinor` INTEGER NOT NULL,
                        `guardianName` TEXT NOT NULL,
                        `guardianRelationship` TEXT NOT NULL,
                        `guardianContactEnc` TEXT NOT NULL,
                        `notesEnc` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `verifiedDate` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        /** Safe, non-destructive migration v5 → v6 adding classification, reconciliation, loan/card metadata & net worth snapshots while preserving 100% of user data. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `txKind` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `principalPart` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `interestPart` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `chargesPart` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `receiptUri` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `createdAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `accountType` TEXT NOT NULL DEFAULT 'Bank'")
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `institutionName` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `accountLast4` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `accounts` ADD COLUMN `lastReconciledAt` INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE `loans` ADD COLUMN `startDate` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `loans` ADD COLUMN `maturityDate` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `loans` ADD COLUMN `lender` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `loans` ADD COLUMN `loanInsuranceName` TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE `credit_cards` ADD COLUMN `statementBalance` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `credit_cards` ADD COLUMN `minDue` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `credit_cards` ADD COLUMN `billingCycleDay` INTEGER NOT NULL DEFAULT 1")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `account_reconciliations` (
                        `id` INTEGER NOT NULL,
                        `accountId` INTEGER NOT NULL,
                        `accountName` TEXT NOT NULL,
                        `expectedBalance` REAL NOT NULL,
                        `actualBalance` REAL NOT NULL,
                        `difference` REAL NOT NULL,
                        `note` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `net_worth_snapshots` (
                        `id` INTEGER NOT NULL,
                        `date` TEXT NOT NULL,
                        `liquidAssets` REAL NOT NULL,
                        `investments` REAL NOT NULL,
                        `totalLiabilities` REAL NOT NULL,
                        `netWorth` REAL NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        /** Safe, non-destructive migration v6 → v7 adding Fixed/Recurring Deposit investmentAmount & maturityAmount columns. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `vault_bank_accounts` ADD COLUMN `investmentAmount` REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE `vault_bank_accounts` ADD COLUMN `maturityAmount` REAL NOT NULL DEFAULT 0.0")
            }
        }

        /**
         * Safe, non-destructive additive migration v7 → v8 adding query indices across transactions,
         * reconciliation/net-worth history, and Family Legacy Vault tables. Preserves 100% of records.
         */
        val MIGRATION_7_8_STATEMENTS: List<String> = listOf(
            "CREATE INDEX IF NOT EXISTS `index_transactions_date` ON `transactions` (`date`)",
            "CREATE INDEX IF NOT EXISTS `index_transactions_paymentMode` ON `transactions` (`paymentMode`)",
            "CREATE INDEX IF NOT EXISTS `index_transactions_category` ON `transactions` (`category`)",
            "CREATE INDEX IF NOT EXISTS `index_account_reconciliations_accountId` ON `account_reconciliations` (`accountId`)",
            "CREATE INDEX IF NOT EXISTS `index_net_worth_snapshots_date` ON `net_worth_snapshots` (`date`)",
            "CREATE INDEX IF NOT EXISTS `index_vault_bank_accounts_memberId` ON `vault_bank_accounts` (`memberId`)",
            "CREATE INDEX IF NOT EXISTS `index_vault_investments_memberId` ON `vault_investments` (`memberId`)",
            "CREATE INDEX IF NOT EXISTS `index_vault_insurances_memberId` ON `vault_insurances` (`memberId`)",
            "CREATE INDEX IF NOT EXISTS `index_vault_assets_memberId` ON `vault_assets` (`memberId`)",
            "CREATE INDEX IF NOT EXISTS `index_vault_liabilities_memberId` ON `vault_liabilities` (`memberId`)",
            "CREATE INDEX IF NOT EXISTS `index_vault_documents_memberId` ON `vault_documents` (`memberId`)",
            "CREATE INDEX IF NOT EXISTS `index_vault_contacts_memberId` ON `vault_contacts` (`memberId`)",
            "CREATE INDEX IF NOT EXISTS `index_vault_nominees_recordType_recordId` ON `vault_nominees` (`recordType`, `recordId`)",
            "CREATE INDEX IF NOT EXISTS `index_vault_nominees_memberId` ON `vault_nominees` (`memberId`)"
        )

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_7_8_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        val MIGRATION_8_9_STATEMENTS: List<String> = listOf(
            """
            CREATE TABLE IF NOT EXISTS `assets` (
                `id` INTEGER NOT NULL,
                `name` TEXT NOT NULL,
                `category` TEXT NOT NULL,
                `currentValue` REAL NOT NULL,
                `lastUpdatedDate` TEXT NOT NULL,
                `linkedLoanId` INTEGER,
                `notes` TEXT NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS `index_assets_linkedLoanId` ON `assets` (`linkedLoanId`)"
        )

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_8_9_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        val MIGRATION_9_10_STATEMENTS: List<String> = listOf(
            "ALTER TABLE `loans` ADD COLUMN `foreclosureChargePct` REAL NOT NULL DEFAULT 0.0",
            "ALTER TABLE `loans` ADD COLUMN `processingFee` REAL NOT NULL DEFAULT 0.0",
            """
            CREATE TABLE IF NOT EXISTS `loan_rate_changes` (
                `id` INTEGER NOT NULL,
                `loanId` INTEGER NOT NULL,
                `effectiveDateYmd` TEXT NOT NULL,
                `newAnnualRatePct` REAL NOT NULL,
                `note` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS `index_loan_rate_changes_loanId` ON `loan_rate_changes` (`loanId`)"
        )

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_9_10_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        val MIGRATION_10_11_STATEMENTS: List<String> = listOf(
            "ALTER TABLE `categories` ADD COLUMN `rolloverEnabled` INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE `categories` ADD COLUMN `budgetPeriod` TEXT NOT NULL DEFAULT 'MONTHLY'"
        )

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_10_11_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        val MIGRATION_11_12_STATEMENTS: List<String> = listOf(
            """
            CREATE TABLE IF NOT EXISTS `split_groups` (
                `id` INTEGER NOT NULL,
                `name` TEXT NOT NULL,
                `groupType` TEXT NOT NULL,
                `selfMemberName` TEXT NOT NULL,
                `membersCsv` TEXT NOT NULL,
                `isArchived` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
            """
            CREATE TABLE IF NOT EXISTS `split_expenses` (
                `id` INTEGER NOT NULL,
                `groupId` INTEGER NOT NULL,
                `title` TEXT NOT NULL,
                `totalAmount` REAL NOT NULL,
                `category` TEXT NOT NULL,
                `dateYmd` TEXT NOT NULL,
                `paidByMember` TEXT NOT NULL,
                `splitMode` TEXT NOT NULL,
                `myShareAmount` REAL NOT NULL,
                `accountKey` TEXT NOT NULL,
                `linkedTxIdsCsv` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS `index_split_expenses_groupId` ON `split_expenses` (`groupId`)",
            """
            CREATE TABLE IF NOT EXISTS `split_shares` (
                `id` INTEGER NOT NULL,
                `expenseId` INTEGER NOT NULL,
                `groupId` INTEGER NOT NULL,
                `memberName` TEXT NOT NULL,
                `shareAmount` REAL NOT NULL,
                `sharePercent` REAL NOT NULL,
                `itemLabel` TEXT NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
            "CREATE INDEX IF NOT EXISTS `index_split_shares_expenseId` ON `split_shares` (`expenseId`)",
            "CREATE INDEX IF NOT EXISTS `index_split_shares_groupId` ON `split_shares` (`groupId`)"
        )

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_11_12_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        val MIGRATION_12_13_STATEMENTS: List<String> = listOf(
            "ALTER TABLE `transactions` ADD COLUMN `importBatchId` INTEGER NOT NULL DEFAULT 0",
            "CREATE INDEX IF NOT EXISTS `index_transactions_importBatchId` ON `transactions` (`importBatchId`)",
            """
            CREATE TABLE IF NOT EXISTS `import_profiles` (
                `id` INTEGER NOT NULL,
                `name` TEXT NOT NULL,
                `accountKey` TEXT NOT NULL,
                `dateColIndex` INTEGER NOT NULL,
                `descColIndex` INTEGER NOT NULL,
                `debitColIndex` INTEGER NOT NULL,
                `creditColIndex` INTEGER NOT NULL,
                `amountColIndex` INTEGER NOT NULL,
                `typeColIndex` INTEGER NOT NULL,
                `hasHeaderRow` INTEGER NOT NULL,
                `delimiter` TEXT NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
            """
            CREATE TABLE IF NOT EXISTS `import_batches` (
                `id` INTEGER NOT NULL,
                `profileName` TEXT NOT NULL,
                `sourceType` TEXT NOT NULL,
                `fileName` TEXT NOT NULL,
                `accountKey` TEXT NOT NULL,
                `rowCount` INTEGER NOT NULL,
                `totalAmount` REAL NOT NULL,
                `appliedToAccountBalance` INTEGER NOT NULL,
                `importedAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_12_13_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        val MIGRATION_13_14_STATEMENTS: List<String> = listOf(
            "CREATE INDEX IF NOT EXISTS `index_transactions_date_isIncome` ON `transactions` (`date`, `isIncome`)",
            "CREATE INDEX IF NOT EXISTS `index_transactions_category_date` ON `transactions` (`category`, `date`)",
            "CREATE INDEX IF NOT EXISTS `index_transactions_paymentMode_date` ON `transactions` (`paymentMode`, `date`)"
        )

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_13_14_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14
        )

        /**
         * Reads SQLite header user_version (bytes 60..63 big-endian) and creates a local
         * pre-upgrade copy of the database before Room executes any schema migration.
         */
        fun createPreUpgradeBackupIfNeeded(
            context: Context,
            dbName: String = "expense_manager.db",
            targetVersion: Int = SCHEMA_VERSION
        ): File? {
            val dbFile = context.getDatabasePath(dbName)
            if (!dbFile.exists() || dbFile.length() < 64L) return null
            val diskVersion = runCatching {
                RandomAccessFile(dbFile, "r").use { raf ->
                    raf.seek(60L)
                    val buf = ByteArray(4)
                    raf.readFully(buf)
                    ByteBuffer.wrap(buf).order(ByteOrder.BIG_ENDIAN).int
                }
            }.getOrNull() ?: return null

            if (diskVersion !in 1 until targetVersion) return null

            return runCatching {
                val backupDir = File(context.filesDir, "pre_upgrade_backups").apply { mkdirs() }
                val baseName = "${dbName.removeSuffix(".db")}_v${diskVersion}_to_v${targetVersion}_${System.currentTimeMillis()}"
                val backupFile = File(backupDir, "$baseName.db")
                dbFile.copyTo(backupFile, overwrite = true)

                listOf("-wal", "-shm").forEach { suffix ->
                    val sidecar = File(dbFile.parentFile, dbFile.name + suffix)
                    if (sidecar.exists() && sidecar.length() > 0L) {
                        sidecar.copyTo(File(backupDir, "$baseName.db$suffix"), overwrite = true)
                    }
                }

                // Prune older pre-upgrade backups beyond the latest 5 db snapshots
                val oldBackups = backupDir.listFiles { f -> f.isFile && f.name.endsWith(".db") }
                    ?.sortedByDescending { it.lastModified() }
                    .orEmpty()
                if (oldBackups.size > 5) {
                    oldBackups.drop(5).forEach { stale ->
                        stale.delete()
                        File(backupDir, "${stale.name}-wal").delete()
                        File(backupDir, "${stale.name}-shm").delete()
                    }
                }
                backupFile
            }.getOrNull()
        }

        fun getInstance(context: Context): ExpenseDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    val appCtx = context.applicationContext
                    createPreUpgradeBackupIfNeeded(appCtx)
                    Room.databaseBuilder(
                        appCtx,
                        ExpenseDatabase::class.java,
                        "expense_manager.db"
                    )
                        .addMigrations(*ALL_MIGRATIONS)
                        .build()
                        .also { INSTANCE = it }
                }
            }
        }
    }
}
