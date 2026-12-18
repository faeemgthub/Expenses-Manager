package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.ExpenseDatabase
import com.example.data.ExpenseRepository
import com.example.data.LoanEntity
import com.example.data.PreferencesRepository
import com.example.data.TransactionEntity
import com.example.domain.TransactionKind
import com.example.vault.data.VaultBankAccount
import com.example.vault.data.VaultDocument
import com.example.vault.data.VaultMember
import com.example.vault.data.VaultNominee
import com.example.vault.data.VaultNomineeRecordType
import com.example.vault.data.VaultNomineeStatus
import com.example.vault.data.VaultRepository
import com.example.vault.security.VaultSecurityManager
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomMigrationAndPersistenceTest {

    private lateinit var context: Context
    private lateinit var deviceAKey: SecretKey
    private lateinit var deviceBKey: SecretKey
    private val tempDbFiles = mutableListOf<String>()

    private fun newAesKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        deviceAKey = newAesKey()
        deviceBKey = newAesKey()
        VaultSecurityManager.testKeyProvider = { deviceAKey }
        VaultSecurityManager.clearCachedMasterKey()
    }

    @After
    fun tearDown() {
        VaultSecurityManager.testKeyProvider = null
        VaultSecurityManager.clearCachedMasterKey()
        tempDbFiles.forEach { dbName ->
            context.deleteDatabase(dbName)
        }
    }

    private fun createLegacyV1Db(dbName: String) {
        val helper = object : SQLiteOpenHelper(context, dbName, null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `isIncome` INTEGER NOT NULL, `note` TEXT NOT NULL, `tags` TEXT NOT NULL, `date` TEXT NOT NULL, `paymentMode` TEXT NOT NULL, `ref` TEXT, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `categories` (`name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `budgetLimit` REAL NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`name`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `balance` REAL NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `loans` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `originalAmount` REAL NOT NULL, `outstanding` REAL NOT NULL, `emi` REAL NOT NULL, `interestRate` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `credit_cards` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `last4` TEXT NOT NULL, `creditLimit` REAL NOT NULL, `outstanding` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `transfers` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `fromAccount` TEXT NOT NULL, `toAccount` TEXT NOT NULL, `date` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `ious` (`id` INTEGER NOT NULL, `person` TEXT NOT NULL, `amount` REAL NOT NULL, `isLent` INTEGER NOT NULL, `note` TEXT NOT NULL, `date` TEXT NOT NULL, `accountKey` TEXT NOT NULL, `isSettled` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `savings_goals` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `targetAmount` REAL NOT NULL, `savedAmount` REAL NOT NULL, `targetDate` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `recurring_entries` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `dayOfMonth` INTEGER NOT NULL, `lastPostedYearMonth` INTEGER, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `category_rules` (`keyword` TEXT NOT NULL, `categoryName` TEXT NOT NULL, PRIMARY KEY(`keyword`))")

                db.execSQL("INSERT INTO accounts (id, name, balance) VALUES (1, 'HDFC Bank', 125450.75)")
                db.execSQL("INSERT INTO transactions (id, amount, category, isIncome, note, tags, date, paymentMode, ref) VALUES (101, 4500.50, 'Food', 0, 'Organic Basket', 'groceries', '2025-11-18', 'a:1', 'REF-01')")
                db.execSQL("INSERT INTO loans (id, name, originalAmount, outstanding, emi, interestRate, dueDay) VALUES (201, 'Home Loan', 4000000.0, 3510000.0, 32000.0, 8.4, 5)")
                db.execSQL("INSERT INTO credit_cards (id, name, last4, creditLimit, outstanding, dueDay) VALUES (301, 'Axis Ace', '4321', 200000.0, 8450.25, 18)")
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        helper.writableDatabase.close()
        helper.close()
    }

    private fun createV7Db(dbName: String) {
        // Initialize v1 tables and run MIGRATION_1_2 .. MIGRATION_6_7 cleanly, then seed v7 Vault + FD + Nominee records

        // Use SupportSQLiteOpenHelper to run migrations 1..6 cleanly at SQLite level
        val sqDb = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(7) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `isIncome` INTEGER NOT NULL, `note` TEXT NOT NULL, `tags` TEXT NOT NULL, `date` TEXT NOT NULL, `paymentMode` TEXT NOT NULL, `ref` TEXT, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `categories` (`name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `budgetLimit` REAL NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`name`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `balance` REAL NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `loans` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `originalAmount` REAL NOT NULL, `outstanding` REAL NOT NULL, `emi` REAL NOT NULL, `interestRate` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `credit_cards` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `last4` TEXT NOT NULL, `creditLimit` REAL NOT NULL, `outstanding` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transfers` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `fromAccount` TEXT NOT NULL, `toAccount` TEXT NOT NULL, `date` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `ious` (`id` INTEGER NOT NULL, `person` TEXT NOT NULL, `amount` REAL NOT NULL, `isLent` INTEGER NOT NULL, `note` TEXT NOT NULL, `date` TEXT NOT NULL, `accountKey` TEXT NOT NULL, `isSettled` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `savings_goals` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `targetAmount` REAL NOT NULL, `savedAmount` REAL NOT NULL, `targetDate` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `recurring_entries` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `dayOfMonth` INTEGER NOT NULL, `lastPostedYearMonth` INTEGER, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `category_rules` (`keyword` TEXT NOT NULL, `categoryName` TEXT NOT NULL, PRIMARY KEY(`keyword`))")
                        ExpenseDatabase.ALL_MIGRATIONS.take(6).forEach { it.migrate(db) }
                    }

                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        sqDb.writableDatabase.use { db ->
            db.execSQL("INSERT INTO accounts (id, name, balance, accountType, institutionName, accountLast4, lastReconciledAt) VALUES (1, 'SBI Savings', 88000.0, 'Bank', 'SBI', '9012', 1700000000)")
            db.execSQL("INSERT INTO transactions (id, amount, category, isIncome, note, tags, date, paymentMode, ref, txKind, principalPart, interestPart, chargesPart, receiptUri, createdAt, updatedAt) VALUES (555, 19500.0, 'Bills', 0, 'Home EMI', 'emi,loan:7', '2026-11-10', 'a:1', NULL, 'LOAN_EMI_REPAYMENT', 4500.0, 15000.0, 0.0, '', 100, 100)")
            db.execSQL("INSERT INTO vault_members (id, fullName, relationship, dateOfBirth, mobileEnc, emailEnc, addressEnc, emergencyContactEnc, idRefsEnc, photoFileName, consentConfirmed, consentNote, notesEnc, createdAt, updatedAt, lastVerifiedAt, verificationStatus) VALUES (10, 'Rohan Verma', 'Self', '1988-04-12', '', '', '', '', '', '', 1, '', '', 100, 100, 100, 'VERIFIED')")
            db.execSQL("INSERT INTO vault_documents (id, memberId, title, category, fileNameEnc, originalFileName, mimeType, fileSizeBytes, physicalLocation, expiryDate, notes, createdAt, updatedAt, lastVerifiedAt, verificationStatus) VALUES (90, 10, 'FD Receipt', 'Deposit', '', 'fd_receipt.pdf', 'application/pdf', 2048, 'Locker 2', '', '', 100, 100, 100, 'VERIFIED')")
            db.execSQL("INSERT INTO vault_bank_accounts (id, memberId, linkedExpenseAccountId, bankName, branch, accountHolder, accountType, accountNumberEnc, maskedAccountNumber, ifscEnc, jointHolder, nomineeName, nomineeRelationship, nomineeContactEnc, nomineeVerifiedDate, internetBankingUrl, branchContactEnc, approxBalance, investmentAmount, maturityAmount, maturityDate, documentId, notes, createdAt, updatedAt, lastVerifiedAt, verificationStatus) VALUES (20, 10, NULL, 'ICICI FD', 'MG Road', 'Rohan Verma', 'Fixed Deposit', '', '•••• 4455', '', '', 'Neha Verma', 'Spouse', '', '', '', '', 550000.0, 500000.0, 575000.0, '2028-04-01', 90, '', 100, 100, 100, 'VERIFIED')")
            db.execSQL("INSERT INTO vault_nominees (id, recordType, recordId, memberId, fullName, relationship, dateOfBirth, contactEnc, addressEnc, allocationPercent, isMinor, guardianName, guardianRelationship, guardianContactEnc, notesEnc, status, verifiedDate, createdAt, updatedAt) VALUES (30, 'BANK', 20, 10, 'Neha Verma', 'Spouse', '1990-06-05', '', '', 100.0, 0, '', '', '', '', 'RECORDED', '2026-01-15', 100, 100)")
        }
        sqDb.close()
    }

    @Test
    fun migrateFromVersion1ToVersion8PreservesAllExistingRecordsAndPassesSchemaValidation() = runTest {
        val dbName = "migration_v1_v8_${System.nanoTime()}.db"
        tempDbFiles.add(dbName)
        createLegacyV1Db(dbName)

        val migratedDb = Room.databaseBuilder(context, ExpenseDatabase::class.java, dbName)
            .addMigrations(*ExpenseDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val expDao = migratedDb.expenseDao()
            val accounts = expDao.getAllAccounts()
            val txs = expDao.getAllTransactions()
            val loans = expDao.getAllLoans()
            val cards = expDao.getAllCards()

            assertEquals(1, accounts.size)
            assertEquals("HDFC Bank", accounts.single().name)
            assertEquals(125450.75, accounts.single().balance, 0.001)

            assertEquals(1, txs.size)
            assertEquals(101L, txs.single().id)
            assertEquals(4500.50, txs.single().amount, 0.001)
            assertEquals("Organic Basket", txs.single().note)
            assertEquals("REF-01", txs.single().ref)

            assertEquals(1, loans.size)
            assertEquals(3510000.0, loans.single().outstanding, 0.001)

            assertEquals(1, cards.size)
            assertEquals(8450.25, cards.single().outstanding, 0.001)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migrateFromVersion7ToVersion8PreservesVaultFdAmountsNomineesDocumentsAndAddsIndices() = runTest {
        val dbName = "migration_v7_v8_${System.nanoTime()}.db"
        tempDbFiles.add(dbName)
        createV7Db(dbName)

        val migratedDb = Room.databaseBuilder(context, ExpenseDatabase::class.java, dbName)
            .addMigrations(*ExpenseDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val expDao = migratedDb.expenseDao()
            val vDao = migratedDb.vaultDao()

            assertEquals(1, expDao.getAllAccounts().size)
            assertEquals(88000.0, expDao.getAllAccounts().single().balance, 0.001)
            val tx = expDao.getAllTransactions().single()
            assertEquals(555L, tx.id)
            assertEquals(4500.0, tx.principalPart, 0.001)
            assertEquals(15000.0, tx.interestPart, 0.001)

            val banks = vDao.getBankAccountsOnce()
            assertEquals(1, banks.size)
            assertEquals(500000.0, banks.single().investmentAmount, 0.001)
            assertEquals(575000.0, banks.single().maturityAmount, 0.001)
            assertEquals(90L, banks.single().documentId)

            val nominees = vDao.getNomineesOnce()
            assertEquals(1, nominees.size)
            assertEquals("Neha Verma", nominees.single().fullName)
            assertEquals(20L, nominees.single().recordId)

            // Verify all 14 indices from MIGRATION_7_8 + index_assets_linkedLoanId (v8->v9) + index_loan_rate_changes_loanId (v9->v10) + 3 split indices (v11->v12) exist in sqlite_master
            val cursor = migratedDb.openHelper.readableDatabase.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND name LIKE 'index_%'"
            )
            val indexNames = mutableSetOf<String>()
            cursor.use {
                while (it.moveToNext()) indexNames.add(it.getString(0))
            }
            assertTrue(indexNames.contains("index_transactions_date"))
            assertTrue(indexNames.contains("index_vault_nominees_recordType_recordId"))
            assertTrue(indexNames.contains("index_assets_linkedLoanId"))
            assertTrue(indexNames.contains("index_loan_rate_changes_loanId"))
            assertTrue(indexNames.contains("index_split_expenses_groupId"))
            assertTrue(indexNames.contains("index_split_shares_expenseId"))
            assertTrue(indexNames.contains("index_split_shares_groupId"))
            assertTrue(indexNames.contains("index_transactions_importBatchId"))
            assertTrue(indexNames.contains("index_transactions_date_isIncome"))
            assertTrue(indexNames.contains("index_transactions_category_date"))
            assertTrue(indexNames.contains("index_transactions_paymentMode_date"))
            assertEquals(23, indexNames.size)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun repositoryCrudBackupRestoreAndVaultOrphanDetectionWorkEndToEnd() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, ExpenseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dirSrc = File(context.cacheDir, "vault_src_${System.nanoTime()}").apply { mkdirs() }
        val dirDst = File(context.cacheDir, "vault_dst_${System.nanoTime()}").apply { mkdirs() }
        try {
            val prefs = PreferencesRepository(context)
            val repo = ExpenseRepository(db.expenseDao(), prefs, db)
            val vaultRepo = VaultRepository(db.vaultDao(), db)

            // Seed Expense Manager entities
            val acc = AccountEntity(1L, "Primary Bank", 50_000.0)
            val card = CreditCardEntity(1L, "HDFC Card", "5678", 100_000.0, 500.0, 15)
            val loan = LoanEntity(1L, "Car Loan", 500_000.0, 200_000.0, 10_000.0, 9.0, 5)
            repo.saveAccount(acc)
            repo.saveCard(card)
            repo.saveLoan(loan)

            // Overpay card -> -250.0, then add non-tx charge 100.0 -> -150.0 (exact, no clamp)
            repo.payCardBill(card, 750.0, logInLedger = true, paidFromAccountKey = "a:1", dateYmd = "2026-12-05")
            repo.addCardOutstanding(db.expenseDao().getCardById(1L)!!, 100.0, "Fee", "Bills", "2026-12-06", recordAsTransaction = false)
            assertEquals(-150.0, db.expenseDao().getCardById(1L)!!.outstanding, 0.001)
            assertEquals(49_250.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)

            // Edit transaction and verify single reversal + export JSON schemaVersion = 9
            val tx = TransactionEntity(200L, 1_000.0, "Food", false, "Dinner", "", "2026-12-07", "a:1")
            repo.saveTransaction(tx, null)
            assertEquals(48_250.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)
            val updated = tx.copy(amount = 1_500.0)
            repo.saveTransaction(updated, tx)
            assertEquals(47_750.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)

            val asset = com.example.data.AssetEntity(
                id = 300L,
                name = "Whitefield Flat",
                category = "Property",
                currentValue = 7_500_000.0,
                lastUpdatedDate = "2026-12-01",
                linkedLoanId = 1L,
                notes = "Primary residence"
            )
            repo.saveAsset(asset)

            val json = repo.exportBackupJson()
            val root = JSONObject(json)
            assertEquals(ExpenseDatabase.SCHEMA_VERSION, root.getInt("schemaVersion"))
            assertEquals(-150.0, root.getJSONArray("cards").getJSONObject(0).getDouble("out"), 0.001)
            assertEquals(1, root.getJSONArray("assets").length())

            // Duplicate JSON restore preserves negative card balance, assets, and exact records
            repo.restoreBackupJson(json)
            assertEquals(-150.0, db.expenseDao().getCardById(1L)!!.outstanding, 0.001)
            assertEquals(47_750.0, db.expenseDao().getAccountById(1L)!!.balance, 0.001)
            val restoredAsset = db.expenseDao().getAllAssets().single()
            assertEquals("Whitefield Flat", restoredAsset.name)
            assertEquals(7_500_000.0, restoredAsset.currentValue, 0.001)
            assertEquals(1L, restoredAsset.linkedLoanId)

            // Family Vault end-to-end backup, cross-Keystore restore & nominee ciphertext preservation
            val memberId = 100L
            vaultRepo.saveMember(VaultMember(id = memberId, fullName = "Ananya Roy", relationship = "Self", mobile = "9900112233"))
            val docBytes = "FD-Certificate-Bytes".toByteArray()
            VaultSecurityManager.writeEncryptedAttachmentBytes(dirSrc, "fd_cert.enc", docBytes)
            val docId = 300L
            vaultRepo.saveDocument(
                VaultDocument(
                    id = docId,
                    memberId = memberId,
                    title = "SBI FD Receipt",
                    category = "Bank",
                    internalFileName = "fd_cert.enc",
                    originalFileName = "fd_cert.pdf",
                    mimeType = "application/pdf",
                    fileSizeBytes = docBytes.size.toLong()
                )
            )
            vaultRepo.saveBankAccount(
                VaultBankAccount(
                    id = 400L, memberId = memberId, bankName = "SBI", accountType = "Fixed Deposit",
                    accountNumber = "112233445566", approxBalance = 225_000.0,
                    investmentAmount = 200_000.0, maturityAmount = 235_000.0, documentId = docId
                )
            )
            vaultRepo.saveNominee(
                VaultNominee(
                    id = 500L, recordType = VaultNomineeRecordType.BANK, recordId = 400L, memberId = memberId,
                    fullName = "Kabir Roy", relationship = "Spouse", contact = "9988776655",
                    allocationPercent = 100.0, status = VaultNomineeStatus.RECORDED
                )
            )

            // Verify preserveOrEncryptField protects nominee contact under Keystore swap
            VaultSecurityManager.testKeyProvider = { deviceBKey }
            VaultSecurityManager.clearCachedMasterKey()
            vaultRepo.saveNominee(
                VaultNominee(
                    id = 500L, recordType = VaultNomineeRecordType.BANK, recordId = 400L, memberId = memberId,
                    fullName = "Kabir Roy", relationship = "Spouse", contact = "", // unreadable -> UI passes empty
                    allocationPercent = 100.0, status = VaultNomineeStatus.RECORDED
                )
            )
            VaultSecurityManager.testKeyProvider = { deviceAKey }
            VaultSecurityManager.clearCachedMasterKey()
            val recoveredContact = VaultSecurityManager.decryptField(db.vaultDao().getNomineesOnce().single().contactEnc)
            assertEquals("9988776655", recoveredContact)

            // Export encrypted bundle on Device A, restore onto Device B
            val bundle = vaultRepo.exportEncryptedBackup("VaultMigration#2026", dirSrc)
            VaultSecurityManager.testKeyProvider = { deviceBKey }
            VaultSecurityManager.clearCachedMasterKey()
            val report = vaultRepo.restoreEncryptedBackup(bundle, "VaultMigration#2026", dirDst)
            assertEquals(1, report.memberCount)
            assertEquals(1, report.bankCount)
            assertEquals(1, report.nomineeCount)
            assertEquals(1, report.attachmentsRestored)
            assertTrue(report.missingAttachments.isEmpty())
            assertTrue(report.orphanedReferences.isEmpty())
            assertEquals(200_000.0, db.vaultDao().getBankAccountsOnce().single().investmentAmount, 0.001)
            assertEquals(235_000.0, db.vaultDao().getBankAccountsOnce().single().maturityAmount, 0.001)
            assertEquals("9988776655", VaultSecurityManager.decryptField(db.vaultDao().getNomineesOnce().single().contactEnc))
            assertFalse(dirDst.listFiles().isNullOrEmpty())

            // Verify orphaned nominee parent detection in VaultRepository.restoreEncryptedBackup
            VaultSecurityManager.testKeyProvider = { deviceAKey }
            VaultSecurityManager.clearCachedMasterKey()
            vaultRepo.saveNominee(
                VaultNominee(
                    id = 501L, recordType = VaultNomineeRecordType.BANK, recordId = 9999L, memberId = memberId,
                    fullName = "Orphaned Nominee", relationship = "Spouse", allocationPercent = 100.0,
                    status = VaultNomineeStatus.RECORDED
                )
            )
            val bundleWithOrphan = vaultRepo.exportEncryptedBackup("VaultMigration#2026", dirSrc)
            val orphanReport = vaultRepo.restoreEncryptedBackup(bundleWithOrphan, "VaultMigration#2026", dirDst)
            assertTrue("Expected orphan nominee parent warning, got ${orphanReport.orphanedReferences}", orphanReport.orphanedReferences.isNotEmpty())

            // Verify ExpenseRepository createEncryptedBackup + verifyEncryptedBackup + wrong-passphrase failure
            val expBundle = repo.createEncryptedBackup("ExpensePass#2026")
            val expPreview = repo.verifyEncryptedBackup(expBundle, "ExpensePass#2026")
            assertEquals(ExpenseDatabase.SCHEMA_VERSION, expPreview.schemaVersion)
            assertEquals(1, expPreview.accountsCount)
            assertEquals(1, expPreview.loansCount)
            assertEquals(1, expPreview.cardsCount)
            val wrongPassFailed = runCatching {
                repo.verifyEncryptedBackup(expBundle, "WrongPass#2026")
            }.isFailure
            assertTrue("Wrong passphrase must fail Expense backup verification", wrongPassFailed)
        } finally {
            db.close()
            dirSrc.deleteRecursively()
            dirDst.deleteRecursively()
        }
    }

    @Test
    fun migrateFromVersion8ToVersion9AddsAssetsTableWithoutAlteringExistingRecords() = runTest {
        val dbName = "migration_v8_v9_${System.nanoTime()}.db"
        tempDbFiles.add(dbName)
        val sqDb = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(8) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `isIncome` INTEGER NOT NULL, `note` TEXT NOT NULL, `tags` TEXT NOT NULL, `date` TEXT NOT NULL, `paymentMode` TEXT NOT NULL, `ref` TEXT, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `categories` (`name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `budgetLimit` REAL NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`name`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `balance` REAL NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `loans` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `originalAmount` REAL NOT NULL, `outstanding` REAL NOT NULL, `emi` REAL NOT NULL, `interestRate` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `credit_cards` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `last4` TEXT NOT NULL, `creditLimit` REAL NOT NULL, `outstanding` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transfers` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `fromAccount` TEXT NOT NULL, `toAccount` TEXT NOT NULL, `date` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `ious` (`id` INTEGER NOT NULL, `person` TEXT NOT NULL, `amount` REAL NOT NULL, `isLent` INTEGER NOT NULL, `note` TEXT NOT NULL, `date` TEXT NOT NULL, `accountKey` TEXT NOT NULL, `isSettled` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `savings_goals` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `targetAmount` REAL NOT NULL, `savedAmount` REAL NOT NULL, `targetDate` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `recurring_entries` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `dayOfMonth` INTEGER NOT NULL, `lastPostedYearMonth` INTEGER, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `category_rules` (`keyword` TEXT NOT NULL, `categoryName` TEXT NOT NULL, PRIMARY KEY(`keyword`))")
                        ExpenseDatabase.ALL_MIGRATIONS.take(7).forEach { it.migrate(db) }
                    }

                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        sqDb.writableDatabase.use { db ->
            db.execSQL("INSERT INTO accounts (id, name, balance, accountType, institutionName, accountLast4, lastReconciledAt) VALUES (1, 'Axis Bank', 42000.0, 'Bank', 'Axis', '1122', 0)")
            db.execSQL("INSERT INTO loans (id, name, originalAmount, outstanding, emi, interestRate, dueDay, startDate, maturityDate, lender, loanInsuranceName) VALUES (5, 'Bike Loan', 100000.0, 60000.0, 4500.0, 10.5, 5, '2025-01-01', '', 'HDFC', '')")
        }
        sqDb.close()

        val migratedDb = Room.databaseBuilder(context, ExpenseDatabase::class.java, dbName)
            .addMigrations(*ExpenseDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val expDao = migratedDb.expenseDao()
            assertEquals(42000.0, expDao.getAccountById(1L)!!.balance, 0.001)
            assertEquals(60000.0, expDao.getAllLoans().single().outstanding, 0.001)
            expDao.upsertAsset(
                com.example.data.AssetEntity(
                    id = 900L,
                    name = "Fixed Deposit",
                    category = "Fixed Deposit",
                    currentValue = 150000.0,
                    lastUpdatedDate = "2026-12-01",
                    linkedLoanId = 5L
                )
            )
            val saved = expDao.getAllAssets().single()
            assertEquals("Fixed Deposit", saved.name)
            assertEquals(5L, saved.linkedLoanId)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migrateFromVersion9ToVersion10PreservesLoansAndAddsRateHistory() = runTest {
        val dbName = "migration_v9_v10_${System.nanoTime()}.db"
        tempDbFiles.add(dbName)
        val sqDb = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(9) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `isIncome` INTEGER NOT NULL, `note` TEXT NOT NULL, `tags` TEXT NOT NULL, `date` TEXT NOT NULL, `paymentMode` TEXT NOT NULL, `ref` TEXT, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `categories` (`name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `budgetLimit` REAL NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`name`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `balance` REAL NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `loans` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `originalAmount` REAL NOT NULL, `outstanding` REAL NOT NULL, `emi` REAL NOT NULL, `interestRate` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `credit_cards` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `last4` TEXT NOT NULL, `creditLimit` REAL NOT NULL, `outstanding` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transfers` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `fromAccount` TEXT NOT NULL, `toAccount` TEXT NOT NULL, `date` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `ious` (`id` INTEGER NOT NULL, `person` TEXT NOT NULL, `amount` REAL NOT NULL, `isLent` INTEGER NOT NULL, `note` TEXT NOT NULL, `date` TEXT NOT NULL, `accountKey` TEXT NOT NULL, `isSettled` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `savings_goals` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `targetAmount` REAL NOT NULL, `savedAmount` REAL NOT NULL, `targetDate` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `recurring_entries` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `dayOfMonth` INTEGER NOT NULL, `lastPostedYearMonth` INTEGER, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `category_rules` (`keyword` TEXT NOT NULL, `categoryName` TEXT NOT NULL, PRIMARY KEY(`keyword`))")
                        ExpenseDatabase.ALL_MIGRATIONS.take(8).forEach { it.migrate(db) }
                    }

                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        sqDb.writableDatabase.use { db ->
            db.execSQL("INSERT INTO accounts (id, name, balance, accountType, institutionName, accountLast4, lastReconciledAt) VALUES (1, 'HDFC Salary', 95000.0, 'Bank', 'HDFC', '7788', 0)")
            db.execSQL("INSERT INTO loans (id, name, originalAmount, outstanding, emi, interestRate, dueDay, startDate, maturityDate, lender, loanInsuranceName) VALUES (11, 'Home Loan', 3000000.0, 2400000.0, 26000.0, 8.5, 5, '2024-06-01', '', 'SBI', '')")
        }
        sqDb.close()

        val migratedDb = Room.databaseBuilder(context, ExpenseDatabase::class.java, dbName)
            .addMigrations(*ExpenseDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val expDao = migratedDb.expenseDao()
            val prefs = PreferencesRepository(context)
            val repo = ExpenseRepository(expDao, prefs, migratedDb)

            val loan = expDao.getAllLoans().single()
            assertEquals(11L, loan.id)
            assertEquals(2400000.0, loan.outstanding, 0.001)
            assertEquals(0.0, loan.foreclosureChargePct, 0.001)
            assertEquals(0.0, loan.processingFee, 0.001)

            // Save a floating rate change & fee update, then verify v10 JSON backup/restore
            repo.saveLoan(loan.copy(foreclosureChargePct = 2.0, processingFee = 500.0))
            repo.saveLoanRateChange(
                com.example.data.LoanRateChangeEntity(
                    id = 0L,
                    loanId = 11L,
                    effectiveDateYmd = "2027-01-01",
                    newAnnualRatePct = 9.25,
                    note = "Repo hike"
                )
            )

            val json = repo.exportBackupJson()
            assertEquals(ExpenseDatabase.SCHEMA_VERSION, JSONObject(json).getInt("schemaVersion"))
            repo.restoreBackupJson(json)

            val restoredLoan = expDao.getAllLoans().single()
            assertEquals(2.0, restoredLoan.foreclosureChargePct, 0.001)
            assertEquals(500.0, restoredLoan.processingFee, 0.001)
            val restoredRateChange = expDao.getRateChangesForLoan(11L).single()
            assertEquals("2027-01-01", restoredRateChange.effectiveDateYmd)
            assertEquals(9.25, restoredRateChange.newAnnualRatePct, 0.001)
            assertEquals("Repo hike", restoredRateChange.note)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migrateFromVersion10ToVersion11PreservesCategoriesAndAddsBudgetSettings() = runTest {
        val dbName = "migration_v10_v11_${System.nanoTime()}.db"
        tempDbFiles.add(dbName)
        val sqDb = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(10) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `isIncome` INTEGER NOT NULL, `note` TEXT NOT NULL, `tags` TEXT NOT NULL, `date` TEXT NOT NULL, `paymentMode` TEXT NOT NULL, `ref` TEXT, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `categories` (`name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `budgetLimit` REAL NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`name`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `balance` REAL NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `loans` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `originalAmount` REAL NOT NULL, `outstanding` REAL NOT NULL, `emi` REAL NOT NULL, `interestRate` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `credit_cards` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `last4` TEXT NOT NULL, `creditLimit` REAL NOT NULL, `outstanding` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transfers` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `fromAccount` TEXT NOT NULL, `toAccount` TEXT NOT NULL, `date` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `ious` (`id` INTEGER NOT NULL, `person` TEXT NOT NULL, `amount` REAL NOT NULL, `isLent` INTEGER NOT NULL, `note` TEXT NOT NULL, `date` TEXT NOT NULL, `accountKey` TEXT NOT NULL, `isSettled` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `savings_goals` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `targetAmount` REAL NOT NULL, `savedAmount` REAL NOT NULL, `targetDate` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `recurring_entries` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `dayOfMonth` INTEGER NOT NULL, `lastPostedYearMonth` INTEGER, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `category_rules` (`keyword` TEXT NOT NULL, `categoryName` TEXT NOT NULL, PRIMARY KEY(`keyword`))")
                        ExpenseDatabase.ALL_MIGRATIONS.take(9).forEach { it.migrate(db) }
                    }

                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        sqDb.writableDatabase.use { db ->
            db.execSQL("INSERT INTO accounts (id, name, balance, accountType, institutionName, accountLast4, lastReconciledAt) VALUES (1, 'Salary Bank', 50000.0, 'Bank', 'HDFC', '1122', 0)")
            db.execSQL("INSERT INTO categories (name, emoji, colorHex, budgetLimit, sortOrder) VALUES ('Food', '🍽️', '#F97316', 12000.0, 0)")
        }
        sqDb.close()

        val migratedDb = Room.databaseBuilder(context, ExpenseDatabase::class.java, dbName)
            .addMigrations(*ExpenseDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val expDao = migratedDb.expenseDao()
            val prefs = PreferencesRepository(context)
            val repo = ExpenseRepository(expDao, prefs, migratedDb)

            val cat = expDao.getAllCategories().single()
            assertEquals("Food", cat.name)
            assertEquals(12000.0, cat.budgetLimit, 0.001)
            assertEquals(false, cat.rolloverEnabled)
            assertEquals("MONTHLY", cat.budgetPeriod)

            repo.setCategoryBudget("Food", 3500.0, rolloverEnabled = true, budgetPeriod = "WEEKLY")
            val json = repo.exportBackupJson()
            assertEquals(ExpenseDatabase.SCHEMA_VERSION, JSONObject(json).getInt("schemaVersion"))
            repo.restoreBackupJson(json)

            val restoredCat = expDao.getAllCategories().single()
            assertEquals(3500.0, restoredCat.budgetLimit, 0.001)
            assertEquals(true, restoredCat.rolloverEnabled)
            assertEquals("WEEKLY", restoredCat.budgetPeriod)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migrateFromVersion11ToVersion12PreservesDataAndAddsSplitTables() = runTest {
        val dbName = "migration_v11_v12_${System.nanoTime()}.db"
        tempDbFiles.add(dbName)
        val sqDb = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(11) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `isIncome` INTEGER NOT NULL, `note` TEXT NOT NULL, `tags` TEXT NOT NULL, `date` TEXT NOT NULL, `paymentMode` TEXT NOT NULL, `ref` TEXT, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `categories` (`name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `budgetLimit` REAL NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`name`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `balance` REAL NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `loans` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `originalAmount` REAL NOT NULL, `outstanding` REAL NOT NULL, `emi` REAL NOT NULL, `interestRate` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `credit_cards` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `last4` TEXT NOT NULL, `creditLimit` REAL NOT NULL, `outstanding` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transfers` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `fromAccount` TEXT NOT NULL, `toAccount` TEXT NOT NULL, `date` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `ious` (`id` INTEGER NOT NULL, `person` TEXT NOT NULL, `amount` REAL NOT NULL, `isLent` INTEGER NOT NULL, `note` TEXT NOT NULL, `date` TEXT NOT NULL, `accountKey` TEXT NOT NULL, `isSettled` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `savings_goals` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `targetAmount` REAL NOT NULL, `savedAmount` REAL NOT NULL, `targetDate` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `recurring_entries` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `dayOfMonth` INTEGER NOT NULL, `lastPostedYearMonth` INTEGER, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `category_rules` (`keyword` TEXT NOT NULL, `categoryName` TEXT NOT NULL, PRIMARY KEY(`keyword`))")
                        ExpenseDatabase.ALL_MIGRATIONS.take(10).forEach { it.migrate(db) }
                    }

                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        sqDb.writableDatabase.use { db ->
            db.execSQL("INSERT INTO accounts (id, name, balance, accountType, institutionName, accountLast4, lastReconciledAt) VALUES (1, 'HDFC Bank', 25000.0, 'Bank', 'HDFC', '3344', 0)")
            db.execSQL("INSERT INTO categories (name, emoji, colorHex, budgetLimit, sortOrder, rolloverEnabled, budgetPeriod) VALUES ('Food', '🍔', '#F97316', 8000.0, 0, 1, 'MONTHLY')")
        }
        sqDb.close()

        val migratedDb = Room.databaseBuilder(context, ExpenseDatabase::class.java, dbName)
            .addMigrations(*ExpenseDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val expDao = migratedDb.expenseDao()
            val prefs = PreferencesRepository(context)
            val repo = ExpenseRepository(expDao, prefs, migratedDb)

            assertEquals(25000.0, expDao.getAccountById(1L)!!.balance, 0.001)
            assertEquals(true, expDao.getAllCategories().single().rolloverEnabled)

            val groupId = repo.saveSplitGroup(
                name = "Flat 402",
                groupType = com.example.domain.SplitGroupType.HOUSEHOLD.code,
                members = listOf("Me", "Riya"),
                selfMemberName = "Me"
            )
            val group = expDao.getSplitGroupById(groupId)!!
            val shares = com.example.domain.SplitGroupEngine.computeEqualSplit(2000.0, listOf("Me", "Riya"))
            repo.addSplitExpense(
                group = group,
                title = "Electricity Bill",
                totalAmount = 2000.0,
                category = "Food",
                dateYmd = "2026-12-10",
                paidByMember = "Me",
                splitMode = com.example.domain.SplitMode.EQUAL,
                shares = shares,
                accountKey = "a:1"
            )
            repo.recordSplitSettlement(group, "Riya", "Me", 1000.0, "2026-12-11", "a:1")

            val json = repo.exportBackupJson()
            val root = JSONObject(json)
            assertEquals(ExpenseDatabase.SCHEMA_VERSION, root.getInt("schemaVersion"))
            assertEquals(1, root.getJSONArray("splitGroups").length())
            assertEquals(2, root.getJSONArray("splitExpenses").length())

            repo.restoreBackupJson(json)
            assertEquals(1, expDao.getAllSplitGroups().size)
            assertEquals(2, expDao.getAllSplitExpenses().size)
            assertEquals(3, expDao.getAllSplitShares().size)
            assertEquals(24000.0, expDao.getAccountById(1L)!!.balance, 0.001)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migrateFromVersion12ToVersion13PreservesSplitsAndAddsImportTables() = runTest {
        val dbName = "migration_v12_v13_${System.nanoTime()}.db"
        tempDbFiles.add(dbName)
        val sqDb = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(12) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `isIncome` INTEGER NOT NULL, `note` TEXT NOT NULL, `tags` TEXT NOT NULL, `date` TEXT NOT NULL, `paymentMode` TEXT NOT NULL, `ref` TEXT, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `categories` (`name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `budgetLimit` REAL NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`name`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `balance` REAL NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `loans` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `originalAmount` REAL NOT NULL, `outstanding` REAL NOT NULL, `emi` REAL NOT NULL, `interestRate` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `credit_cards` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `last4` TEXT NOT NULL, `creditLimit` REAL NOT NULL, `outstanding` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transfers` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `fromAccount` TEXT NOT NULL, `toAccount` TEXT NOT NULL, `date` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `ious` (`id` INTEGER NOT NULL, `person` TEXT NOT NULL, `amount` REAL NOT NULL, `isLent` INTEGER NOT NULL, `note` TEXT NOT NULL, `date` TEXT NOT NULL, `accountKey` TEXT NOT NULL, `isSettled` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `savings_goals` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `targetAmount` REAL NOT NULL, `savedAmount` REAL NOT NULL, `targetDate` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `recurring_entries` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `dayOfMonth` INTEGER NOT NULL, `lastPostedYearMonth` INTEGER, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `category_rules` (`keyword` TEXT NOT NULL, `categoryName` TEXT NOT NULL, PRIMARY KEY(`keyword`))")
                        ExpenseDatabase.ALL_MIGRATIONS.take(11).forEach { it.migrate(db) }
                    }

                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        sqDb.writableDatabase.use { db ->
            db.execSQL("INSERT INTO accounts (id, name, balance, accountType, institutionName, accountLast4, lastReconciledAt) VALUES (1, 'SBI Bank', 40000.0, 'Bank', 'SBI', '8899', 0)")
            db.execSQL("INSERT INTO split_groups (id, name, groupType, selfMemberName, membersCsv, isArchived, createdAt) VALUES (90, 'Coorg Trip', 'TRIP', 'Me', 'Me,Aman', 0, 100)")
        }
        sqDb.close()

        val migratedDb = Room.databaseBuilder(context, ExpenseDatabase::class.java, dbName)
            .addMigrations(*ExpenseDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val expDao = migratedDb.expenseDao()
            val prefs = PreferencesRepository(context)
            val repo = ExpenseRepository(expDao, prefs, migratedDb)

            assertEquals("Coorg Trip", expDao.getSplitGroupById(90L)!!.name)

            repo.saveImportProfile(
                com.example.data.ImportProfileEntity(
                    id = 0L,
                    name = "SBI Classic",
                    accountKey = "a:1",
                    dateColIndex = 0,
                    descColIndex = 1,
                    debitColIndex = 2,
                    creditColIndex = 3,
                    amountColIndex = -1
                )
            )
            val json = repo.exportBackupJson()
            assertEquals(ExpenseDatabase.SCHEMA_VERSION, JSONObject(json).getInt("schemaVersion"))
            assertEquals(1, JSONObject(json).getJSONArray("importProfiles").length())
            repo.restoreBackupJson(json)
            assertEquals("SBI Classic", expDao.getAllImportProfiles().single().name)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migrateFromVersion13ToVersion14AddsCompositeTransactionIndicesPreservingAllData() = runTest {
        val dbName = "migration_v13_v14_${System.nanoTime()}.db"
        tempDbFiles.add(dbName)
        val sqDb = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(13) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `isIncome` INTEGER NOT NULL, `note` TEXT NOT NULL, `tags` TEXT NOT NULL, `date` TEXT NOT NULL, `paymentMode` TEXT NOT NULL, `ref` TEXT, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `categories` (`name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `budgetLimit` REAL NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`name`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `balance` REAL NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `loans` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `originalAmount` REAL NOT NULL, `outstanding` REAL NOT NULL, `emi` REAL NOT NULL, `interestRate` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `credit_cards` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `last4` TEXT NOT NULL, `creditLimit` REAL NOT NULL, `outstanding` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `transfers` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `fromAccount` TEXT NOT NULL, `toAccount` TEXT NOT NULL, `date` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `ious` (`id` INTEGER NOT NULL, `person` TEXT NOT NULL, `amount` REAL NOT NULL, `isLent` INTEGER NOT NULL, `note` TEXT NOT NULL, `date` TEXT NOT NULL, `accountKey` TEXT NOT NULL, `isSettled` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `savings_goals` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `targetAmount` REAL NOT NULL, `savedAmount` REAL NOT NULL, `targetDate` TEXT NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `recurring_entries` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `dayOfMonth` INTEGER NOT NULL, `lastPostedYearMonth` INTEGER, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `category_rules` (`keyword` TEXT NOT NULL, `categoryName` TEXT NOT NULL, PRIMARY KEY(`keyword`))")
                        ExpenseDatabase.ALL_MIGRATIONS.take(12).forEach { it.migrate(db) }
                    }

                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        sqDb.writableDatabase.use { db ->
            db.execSQL("INSERT INTO accounts (id, name, balance, accountType, institutionName, accountLast4, lastReconciledAt) VALUES (1, 'HDFC Salary', 85000.0, 'Bank', 'HDFC', '4321', 0)")
            db.execSQL("INSERT INTO transactions (id, amount, category, isIncome, note, tags, date, paymentMode, ref, txKind, principalPart, interestPart, chargesPart, receiptUri, createdAt, updatedAt, importBatchId) VALUES (901, 450.0, 'Food', 0, 'Tiffin', '', '2026-12-15', 'a:1', NULL, '', 0.0, 0.0, 0.0, '', 100, 100, 0)")
        }
        sqDb.close()

        val migratedDb = Room.databaseBuilder(context, ExpenseDatabase::class.java, dbName)
            .addMigrations(*ExpenseDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val expDao = migratedDb.expenseDao()
            assertEquals(85000.0, expDao.getAccountById(1L)!!.balance, 0.001)
            assertEquals("Tiffin", expDao.getAllTransactions().single().note)

            val cursor = migratedDb.openHelper.readableDatabase.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'transactions' AND name LIKE 'index_%'"
            )
            val txIndices = mutableSetOf<String>()
            cursor.use {
                while (it.moveToNext()) txIndices.add(it.getString(0))
            }
            assertTrue(txIndices.contains("index_transactions_date_isIncome"))
            assertTrue(txIndices.contains("index_transactions_category_date"))
            assertTrue(txIndices.contains("index_transactions_paymentMode_date"))
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migrateFullChainFromVersion1ToLatestVersion14PreservesEverythingAndCreatesPreUpgradeBackup() = runTest {
        val dbName = "migration_full_v1_v14_${System.nanoTime()}.db"
        tempDbFiles.add(dbName)
        createLegacyV1Db(dbName)

        val backupFile = ExpenseDatabase.createPreUpgradeBackupIfNeeded(
            context = context,
            dbName = dbName,
            targetVersion = ExpenseDatabase.SCHEMA_VERSION
        )
        assertNotNull(backupFile)
        assertTrue(backupFile!!.exists())
        assertTrue(backupFile.length() >= 64L)
        assertTrue(backupFile.name.contains("_v1_to_v14_"))

        val migratedDb = Room.databaseBuilder(context, ExpenseDatabase::class.java, dbName)
            .addMigrations(*ExpenseDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val expDao = migratedDb.expenseDao()
            val acct = expDao.getAllAccounts().single()
            assertEquals("HDFC Bank", acct.name)
            assertEquals(125450.75, acct.balance, 0.001)

            val tx = expDao.getAllTransactions().single()
            assertEquals(101L, tx.id)
            assertEquals(4500.50, tx.amount, 0.001)
            assertEquals("Organic Basket", tx.note)
            assertEquals("REF-01", tx.ref)

            val loan = expDao.getAllLoans().single()
            assertEquals("Home Loan", loan.name)
            assertEquals(3510000.0, loan.outstanding, 0.001)

            val card = expDao.getAllCards().single()
            assertEquals("Axis Ace", card.name)
            assertEquals(8450.25, card.outstanding, 0.001)

            val cursor = migratedDb.openHelper.readableDatabase.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' AND name LIKE 'index_%'"
            )
            val indexNames = mutableSetOf<String>()
            cursor.use {
                while (it.moveToNext()) indexNames.add(it.getString(0))
            }
            assertEquals(23, indexNames.size)

            // Subsequent pre-upgrade check on already-v14 DB must not create a redundant copy
            assertEquals(null, ExpenseDatabase.createPreUpgradeBackupIfNeeded(context, dbName, ExpenseDatabase.SCHEMA_VERSION))
        } finally {
            migratedDb.close()
            backupFile.delete()
        }
    }

    @Test
    fun migrateFromEverySingleVersion1Through14MatchesExportedSchema14JsonAndPreservesRecords() = runTest {
        val schemaFile = listOf(
            File("schemas/com.example.data.ExpenseDatabase/14.json"),
            File("app/schemas/com.example.data.ExpenseDatabase/14.json")
        ).firstOrNull { it.exists() }
        assertNotNull("Expected exported Room schema 14.json to exist", schemaFile)

        val schemaRoot = JSONObject(schemaFile!!.readText())
        val schemaEntities = schemaRoot.getJSONObject("database").getJSONArray("entities")
        val expectedTables = mutableMapOf<String, JSONObject>()
        for (i in 0 until schemaEntities.length()) {
            val e = schemaEntities.getJSONObject(i)
            expectedTables[e.getString("tableName")] = e
        }
        assertTrue("Expected at least 30 tables in schema 14.json", expectedTables.size >= 30)

        for (startVersion in 1..ExpenseDatabase.SCHEMA_VERSION) {
            val dbName = "migration_exhaustive_v${startVersion}_to_v14_${System.nanoTime()}.db"
            tempDbFiles.add(dbName)

            val sqDb = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
                androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbName)
                    .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(startVersion) {
                        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `isIncome` INTEGER NOT NULL, `note` TEXT NOT NULL, `tags` TEXT NOT NULL, `date` TEXT NOT NULL, `paymentMode` TEXT NOT NULL, `ref` TEXT, PRIMARY KEY(`id`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `categories` (`name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `budgetLimit` REAL NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`name`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `balance` REAL NOT NULL, PRIMARY KEY(`id`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `loans` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `originalAmount` REAL NOT NULL, `outstanding` REAL NOT NULL, `emi` REAL NOT NULL, `interestRate` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `credit_cards` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `last4` TEXT NOT NULL, `creditLimit` REAL NOT NULL, `outstanding` REAL NOT NULL, `dueDay` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `transfers` (`id` INTEGER NOT NULL, `amount` REAL NOT NULL, `fromAccount` TEXT NOT NULL, `toAccount` TEXT NOT NULL, `date` TEXT NOT NULL, PRIMARY KEY(`id`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `ious` (`id` INTEGER NOT NULL, `person` TEXT NOT NULL, `amount` REAL NOT NULL, `isLent` INTEGER NOT NULL, `note` TEXT NOT NULL, `date` TEXT NOT NULL, `accountKey` TEXT NOT NULL, `isSettled` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `savings_goals` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `targetAmount` REAL NOT NULL, `savedAmount` REAL NOT NULL, `targetDate` TEXT NOT NULL, PRIMARY KEY(`id`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `recurring_entries` (`id` INTEGER NOT NULL, `name` TEXT NOT NULL, `amount` REAL NOT NULL, `category` TEXT NOT NULL, `dayOfMonth` INTEGER NOT NULL, `lastPostedYearMonth` INTEGER, PRIMARY KEY(`id`))")
                            db.execSQL("CREATE TABLE IF NOT EXISTS `category_rules` (`keyword` TEXT NOT NULL, `categoryName` TEXT NOT NULL, PRIMARY KEY(`keyword`))")
                            if (startVersion > 1) {
                                ExpenseDatabase.ALL_MIGRATIONS.take(startVersion - 1).forEach { it.migrate(db) }
                            }
                        }

                        override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            sqDb.writableDatabase.use { db ->
                db.execSQL("INSERT INTO accounts (id, name, balance) VALUES (1, 'Primary Bank v$startVersion', 77500.25)")
                db.execSQL("INSERT INTO transactions (id, amount, category, isIncome, note, tags, date, paymentMode, ref) VALUES (10, 1250.50, 'Food', 0, 'Seed v$startVersion', 'tag1', '2026-10-01', 'a:1', 'R-$startVersion')")
                if (startVersion >= 9) {
                    db.execSQL("INSERT INTO assets (id, name, category, currentValue, lastUpdatedDate, linkedLoanId, notes, updatedAt) VALUES (50, 'Gold Bond', 'Gold', 120000.0, '2026-10-01', NULL, '', 100)")
                }
                if (startVersion >= 12) {
                    db.execSQL("INSERT INTO split_groups (id, name, groupType, selfMemberName, membersCsv, isArchived, createdAt) VALUES (70, 'Split v$startVersion', 'TRIP', 'Me', 'Me,Sam', 0, 100)")
                }
            }
            sqDb.close()

            val backup = ExpenseDatabase.createPreUpgradeBackupIfNeeded(
                context = context,
                dbName = dbName,
                targetVersion = ExpenseDatabase.SCHEMA_VERSION
            )
            if (startVersion < ExpenseDatabase.SCHEMA_VERSION) {
                assertNotNull("Expected pre-upgrade backup for v$startVersion", backup)
            } else {
                assertEquals(null, backup)
            }

            val migratedDb = Room.databaseBuilder(context, ExpenseDatabase::class.java, dbName)
                .addMigrations(*ExpenseDatabase.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            try {
                val expDao = migratedDb.expenseDao()
                val acc = expDao.getAllAccounts().single()
                assertEquals("Primary Bank v$startVersion", acc.name)
                assertEquals(77500.25, acc.balance, 0.001)
                val tx = expDao.getAllTransactions().single()
                assertEquals("Seed v$startVersion", tx.note)
                assertEquals(1250.50, tx.amount, 0.001)
                if (startVersion >= 9) {
                    assertEquals("Gold Bond", expDao.getAllAssets().single().name)
                }
                if (startVersion >= 12) {
                    assertEquals("Split v$startVersion", expDao.getAllSplitGroups().single().name)
                }

                // Compare every table, column name, nullability, PK order, and index against schemas/13.json
                val rawDb = migratedDb.openHelper.readableDatabase
                for ((tableName, entityJson) in expectedTables) {
                    val colCursor = rawDb.query("PRAGMA table_info(`$tableName`)")
                    val actualCols = mutableMapOf<String, Triple<String, Boolean, Int>>()
                    colCursor.use { c ->
                        val nameIdx = c.getColumnIndexOrThrow("name")
                        val typeIdx = c.getColumnIndexOrThrow("type")
                        val notNullIdx = c.getColumnIndexOrThrow("notnull")
                        val pkIdx = c.getColumnIndexOrThrow("pk")
                        while (c.moveToNext()) {
                            actualCols[c.getString(nameIdx)] = Triple(
                                c.getString(typeIdx),
                                c.getInt(notNullIdx) == 1,
                                c.getInt(pkIdx)
                            )
                        }
                    }
                    assertTrue("Missing table $tableName after v$startVersion->13 migration", actualCols.isNotEmpty())

                    val fields = entityJson.getJSONArray("fields")
                    assertEquals("Column count mismatch for $tableName from v$startVersion", fields.length(), actualCols.size)
                    for (fi in 0 until fields.length()) {
                        val f = fields.getJSONObject(fi)
                        val colName = f.getString("columnName")
                        val expectedNotNull = f.optBoolean("notNull", false)
                        val actual = actualCols[colName]
                        assertNotNull("Missing column $tableName.$colName after v$startVersion->13", actual)
                        assertEquals("Affinity mismatch on $tableName.$colName from v$startVersion", f.getString("affinity"), actual!!.first)
                        assertEquals("NotNull mismatch on $tableName.$colName from v$startVersion", expectedNotNull, actual.second)
                    }

                    val expectedIndices = entityJson.optJSONArray("indices")
                    if (expectedIndices != null && expectedIndices.length() > 0) {
                        val idxCursor = rawDb.query(
                            "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = ?",
                            arrayOf(tableName)
                        )
                        val actualIdxNames = mutableSetOf<String>()
                        idxCursor.use { ic ->
                            while (ic.moveToNext()) actualIdxNames.add(ic.getString(0))
                        }
                        for (ii in 0 until expectedIndices.length()) {
                            val idxName = expectedIndices.getJSONObject(ii).getString("name")
                            assertTrue(
                                "Missing index $idxName on $tableName after v$startVersion->13",
                                actualIdxNames.contains(idxName)
                            )
                        }
                    }
                }
            } finally {
                migratedDb.close()
                backup?.delete()
            }
        }
    }
}

