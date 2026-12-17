package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ExpenseDatabase
import com.example.data.TransactionEntity
import com.example.domain.CrashLogManager
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrashLogAndPagingTest {

    private lateinit var context: Context
    private lateinit var db: ExpenseDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CrashLogManager.clearLogs(context)
        db = Room.inMemoryDatabaseBuilder(context, ExpenseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        CrashLogManager.clearLogs(context)
        db.close()
    }

    @Test
    fun crashLogSanitizerRedactsSecretsAndIdentifiersWhileKeepingTrace() {
        val raw = "Failed for user@example.com pin=4829 password:mySecret99! " +
            "PAN=ABCDE1234F card=4111-2222-3333-4444 acct=987654321012 " +
            "jwt=eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3OCJ9.SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c " +
            "uri=content://docs/file?secret=xyz&id=42"

        val sanitized = CrashLogManager.sanitizeText(raw)
        assertFalse(sanitized.contains("user@example.com"))
        assertFalse(sanitized.contains("4829"))
        assertFalse(sanitized.contains("mySecret99!"))
        assertFalse(sanitized.contains("ABCDE1234F"))
        assertFalse(sanitized.contains("4111-2222-3333-4444"))
        assertFalse(sanitized.contains("987654321012"))
        assertFalse(sanitized.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(sanitized.contains("secret=xyz"))
        assertTrue(sanitized.contains("[EMAIL_REDACTED]"))
        assertTrue(sanitized.contains("[REDACTED]"))
        assertTrue(sanitized.contains("[PAN_REDACTED]"))
        assertTrue(sanitized.contains("[NUM_REDACTED]"))
        assertTrue(sanitized.contains("[TOKEN_REDACTED]"))
        assertTrue(sanitized.contains("?[QUERY_REDACTED]"))
    }

    @Test
    fun crashLogManagerStoresLatestTenEntriesAndClearsCleanly() {
        repeat(12) { idx ->
            CrashLogManager.recordThrowable(
                context = context,
                threadName = "worker-$idx",
                throwable = IllegalStateException("Crash #$idx pin=999$idx email=a$idx@b.com")
            )
        }

        val entries = CrashLogManager.readEntries(context)
        assertEquals(10, entries.size)
        assertTrue(entries.first().message.contains("Crash #11"))
        assertFalse(entries.first().message.contains("99911"))
        assertFalse(entries.first().message.contains("a11@b.com"))

        val copied = CrashLogManager.formatForCopy(context)
        assertTrue(copied.contains("Expense Manager Crash Diagnostics"))
        assertFalse(copied.contains("a11@b.com"))

        CrashLogManager.clearLogs(context)
        assertTrue(CrashLogManager.readEntries(context).isEmpty())
    }

    @Test
    fun daoPagingReturnsDeterministicNonOverlappingOrderedPages() = runTest {
        val dao = db.expenseDao()
        val inserted = (1..125).map { idx ->
            val day = ((idx - 1) % 28) + 1
            val month = if (idx <= 60) "01" else if (idx <= 120) "02" else "03"
            TransactionEntity(
                id = idx.toLong(),
                amount = idx * 10.0,
                category = "Food",
                isIncome = false,
                note = "Entry #$idx",
                tags = "",
                date = "2026-$month-${day.toString().padStart(2, '0')}",
                paymentMode = "a:1"
            )
        }
        dao.upsertTransactions(inserted)

        assertEquals(125, dao.getTransactionCount())

        val page0 = dao.getTransactionsPaged(limit = 50, offset = 0)
        val page1 = dao.getTransactionsPaged(limit = 50, offset = 50)
        val page2 = dao.getTransactionsPaged(limit = 50, offset = 100)
        val page3 = dao.getTransactionsPaged(limit = 50, offset = 150)

        assertEquals(50, page0.size)
        assertEquals(50, page1.size)
        assertEquals(25, page2.size)
        assertEquals(0, page3.size)

        val combined = page0 + page1 + page2
        assertEquals(125, combined.map { it.id }.toSet().size)
        assertEquals(dao.getAllTransactions().map { it.id }, combined.map { it.id })
    }
}
