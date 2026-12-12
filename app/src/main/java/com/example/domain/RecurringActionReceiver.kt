package com.example.domain

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.ExpenseDatabase
import com.example.data.ExpenseRepository
import com.example.data.PreferencesRepository
import com.example.widget.TodaySpendWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles inline notification confirmation actions (Mark Done, Not Yet, Skip Month)
 * silently in the background without forcing the user to open the app.
 */
class RecurringActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val recId = intent.getLongExtra(RecurringReminderManager.EXTRA_RECURRING_ID, -1L)
        if (recId <= 0L) return
        val ym = intent.getIntExtra(RecurringReminderManager.EXTRA_RECURRING_YM, -1)

        val appContext = context.applicationContext
        RecurringReminderManager.cancelNotificationFor(appContext, recId)

        if (action == RecurringReminderManager.ACTION_NOT_YET) {
            // Keep pending in-app; it will gently remind again tomorrow if still unpaid
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = ExpenseDatabase.getInstance(appContext)
                val prefsRepo = PreferencesRepository(appContext)
                val repo = ExpenseRepository(db.expenseDao(), prefsRepo)
                val prefs = prefsRepo.getSnapshot()
                val (curY, curM) = MoneyUtils.currentYearMonth()
                val targetYear = if (ym >= 0) ym / 12 else curY
                val targetMonth = if (ym >= 0) ym % 12 else curM

                when (action) {
                    RecurringReminderManager.ACTION_MARK_DONE -> {
                        val rec = db.expenseDao().getAllRecurring().firstOrNull { it.id == recId }
                        if (rec != null) {
                            val defaultPm = prefs.lastPaymentMode.takeIf { it.startsWith("a:") || it.startsWith("c:") }
                                ?: db.expenseDao().getAllAccounts().firstOrNull()?.let { "a:${it.id}" }
                                ?: ""
                            repo.confirmRecurringDone(
                                rec = rec,
                                year = targetYear,
                                monthZeroBased = targetMonth,
                                actualAmount = rec.amount,
                                paymentMode = defaultPm,
                                dateYmd = MoneyUtils.todayYmd()
                            )
                            TodaySpendWidgetProvider.updateAllWidgets(appContext)
                            if (prefs.autoDriveSync && prefs.driveSyncUri.isNotBlank()) {
                                val json = repo.exportBackupJson()
                                val res = GoogleDriveSyncManager.writeBackupToUri(
                                    appContext,
                                    Uri.parse(prefs.driveSyncUri),
                                    json
                                )
                                if (res.isSuccess) repo.markDriveSyncNow()
                            }
                            RecurringReminderManager.postLoggedConfirmation(
                                appContext,
                                rec.name,
                                MoneyUtils.formatMoney(rec.amount, prefs.currency)
                            )
                        }
                    }
                    RecurringReminderManager.ACTION_SKIP_MONTH -> {
                        repo.skipRecurringForMonth(recId, targetYear, targetMonth)
                        TodaySpendWidgetProvider.updateAllWidgets(appContext)
                    }
                }
            } catch (_: Exception) {
                // Keep receiver resilient
            } finally {
                pendingResult.finish()
            }
        }
    }
}
