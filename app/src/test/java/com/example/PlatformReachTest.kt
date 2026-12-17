package com.example

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.example.data.AccountEntity
import com.example.data.AppPreferences
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import com.example.domain.QuickAddTileService
import com.example.widget.TodaySpendWidgetProvider
import com.example.widget.UpcomingDuesWidgetProvider
import com.example.widget.WidgetRoute
import com.example.widget.computeUpcomingDuesWidgetData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlatformReachTest {

    @Test
    fun upcomingDuesWidgetComputesSortedUnpaidCommitmentsAndSkipsPaid() {
        val accounts = listOf(AccountEntity(id = 1L, name = "HDFC", balance = 40_000.0))
        val loans = listOf(
            LoanEntity(id = 1L, name = "Home Loan", originalAmount = 2_000_000.0, outstanding = 1_500_000.0, emi = 25_000.0, interestRate = 8.5, dueDay = 5),
            LoanEntity(id = 2L, name = "Car Loan", originalAmount = 600_000.0, outstanding = 300_000.0, emi = 12_000.0, interestRate = 9.0, dueDay = 15)
        )
        val cards = listOf(
            CreditCardEntity(id = 10L, name = "SBI Card", last4 = "4321", creditLimit = 100_000.0, outstanding = 6_500.0, dueDay = 10)
        )
        val insurances = listOf(
            InsuranceEntity(id = 20L, name = "Term Shield", policyNumber = "POL-1", insurer = "LIC", coverageAmount = 5_000_000.0, premiumAmount = 18_000.0, nextDueDate = "2026-05-20")
        )
        val recurring = listOf(
            RecurringEntity(id = 30L, name = "Fiber Internet", amount = 999.0, category = "Bills", dayOfMonth = 12),
            RecurringEntity(id = 31L, name = "Music App", amount = 199.0, category = "Fun", dayOfMonth = 25)
        )
        // Mark Home Loan (day 5) as already paid this month via transaction
        val txs = listOf(
            TransactionEntity(
                id = 101L,
                amount = 25_000.0,
                note = "Home Loan EMI",
                category = "Bills",
                date = "2026-05-05",
                paymentMode = "a:1",
                tags = "emi,loan:1"
            )
        )

        val data = computeUpcomingDuesWidgetData(
            accounts = accounts,
            transactions = txs,
            cards = cards,
            loans = loans,
            recurring = recurring,
            insurances = insurances,
            prefs = AppPreferences(),
            yearMonth = 2026 to 4, // May 2026 (0-based month)
            todayDay = 10
        )

        // Unpaid items: SBI Card (6500, day 10), Fiber Internet (999, day 12), Car Loan (12000, day 15), Term Shield (18000, day 20), Music App (199, day 25) = 5 total
        assertEquals(5, data.totalUnpaidCount)
        assertEquals(4, data.rows.size)
        assertEquals(37_698.0, data.totalUpcomingAmount, 0.01)

        // First row is SBI Card due today (day 10)
        assertEquals("SBI Card ••4321 Bill", data.rows[0].name)
        assertTrue(data.rows[0].isUrgent)
        assertTrue(data.rows[0].subtitle.contains("Due Today"))

        // Second row is Fiber Internet (day 12, soon <= 3 days)
        assertEquals("Fiber Internet", data.rows[1].name)
        assertTrue(data.rows[1].isUrgent)

        // RemoteViews builds without crashing in both normal & hidden modes
        val context = ApplicationProvider.getApplicationContext<Context>()
        val viewsVisible = UpcomingDuesWidgetProvider.buildViews(context, 42, data, AppPreferences(hideBalances = false))
        assertNotNull(viewsVisible)
        val viewsHidden = UpcomingDuesWidgetProvider.buildViews(context, 42, data, AppPreferences(hideBalances = true))
        assertNotNull(viewsHidden)
    }

    @Test
    fun hindiLocalizationAndPlatformReachComponentsAreRegistered() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val hiConfig = Configuration(baseContext.resources.configuration).apply {
            setLocale(Locale.forLanguageTag("hi"))
        }
        val hiContext = baseContext.createConfigurationContext(hiConfig)

        val enSpend = baseContext.getString(R.string.tab_spend)
        val hiSpend = hiContext.getString(R.string.tab_spend)
        assertEquals("Spend", enSpend)
        assertEquals("खर्च", hiSpend)
        assertFalse(hiContext.getString(R.string.widget_upcoming_dues_label).isBlank())
        assertFalse(hiContext.getString(R.string.tile_quick_add_label).isBlank())

        // Verify Quick Settings Tile & 2nd Widget are registered in manifest
        val pm = baseContext.packageManager
        val tileInfo = pm.getServiceInfo(
            ComponentName(baseContext, QuickAddTileService::class.java),
            PackageManager.GET_META_DATA
        )
        assertTrue(tileInfo.exported)
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", tileInfo.permission)

        val duesWidgetInfo = pm.getReceiverInfo(
            ComponentName(baseContext, UpcomingDuesWidgetProvider::class.java),
            PackageManager.GET_META_DATA
        )
        assertTrue(duesWidgetInfo.exported)

        // Verify WidgetRoute scan receipt constant
        assertEquals("SCAN_RECEIPT", WidgetRoute.SCAN_RECEIPT)
        val mainIntent = Intent(baseContext, MainActivity::class.java).apply {
            putExtra(TodaySpendWidgetProvider.EXTRA_WIDGET_ROUTE, WidgetRoute.SCAN_RECEIPT)
        }
        assertEquals(WidgetRoute.SCAN_RECEIPT, mainIntent.getStringExtra(TodaySpendWidgetProvider.EXTRA_WIDGET_ROUTE))
    }
}
