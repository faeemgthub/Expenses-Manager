package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.data.AccountEntity
import com.example.data.ExpenseDatabase
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.TransactionKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device Android instrumentation tests executed in CI emulator builds.
 */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun useAppContextAndVerifyApplicationId() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(BuildConfig.APPLICATION_ID, appContext.packageName)
    }

    @Test
    fun mainActivityLaunchesAndDisplaysPrimaryNavigation() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("main_fab").assertIsDisplayed()
    }

    @Test
    fun roomInMemoryDatabaseAndAnalyticsWorkEndToEnd() = runBlocking {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(appContext, ExpenseDatabase::class.java).build()
        try {
            val dao = db.expenseDao()
            dao.upsertAccount(AccountEntity(id = 1L, name = "Main Bank", balance = 10_000.0))
            dao.upsertTransaction(
                TransactionEntity(
                    id = 100L,
                    amount = 500.0,
                    category = "Food",
                    isIncome = false,
                    note = "Lunch",
                    tags = "",
                    date = "2026-12-10",
                    paymentMode = "a:1"
                )
            )
            val txs = dao.getAllTransactions()
            assertEquals(1, txs.size)
            assertEquals(TransactionKind.CONSUMPTION_EXPENSE, FinancialAnalyticsEngine.classifyTransaction(txs.first()))
        } finally {
            db.close()
        }
    }
}
