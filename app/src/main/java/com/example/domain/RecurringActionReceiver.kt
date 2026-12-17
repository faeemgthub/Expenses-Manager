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
import kotlin.math.min

/**
 * Handles inline notification actions (Mark paid, Snooze 1 day, Skip Month)
 * explicitly and privately without opening the UI.
 */
class RecurringActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val itemTypePrefix = intent.getStringExtra(RecurringReminderManager.EXTRA_ITEM_TYPE)
            ?: ReminderItemType.RECURRING.prefix
        val itemId = intent.getLongExtra(
            RecurringReminderManager.EXTRA_ITEM_ID,
            intent.getLongExtra(RecurringReminderManager.EXTRA_RECURRING_ID, -1L)
        )
        if (itemId <= 0L) return

        val itemType = ReminderItemType.entries.firstOrNull { it.prefix == itemTypePrefix }
            ?: ReminderItemType.RECURRING
        val itemKey = intent.getStringExtra(RecurringReminderManager.EXTRA_ITEM_KEY)
            ?: ReminderPlannerEngine.itemKey(itemType, itemId)
        val notifId = intent.getIntExtra(
            RecurringReminderManager.EXTRA_NOTIF_ID,
            when (itemType) {
                ReminderItemType.LOAN -> RecurringReminderManager.notificationIdForLoan(itemId)
                ReminderItemType.CARD -> RecurringReminderManager.notificationIdForCard(itemId)
                ReminderItemType.INSURANCE -> RecurringReminderManager.notificationIdForInsurance(itemId)
                ReminderItemType.RECURRING -> RecurringReminderManager.notificationIdFor(itemId)
            }
        )
        val ym = intent.getIntExtra(RecurringReminderManager.EXTRA_RECURRING_YM, -1)

        val appContext = context.applicationContext
        RecurringReminderManager.cancelNotificationById(appContext, notifId)

        if (action == RecurringReminderManager.ACTION_NOT_YET) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = ExpenseDatabase.getInstance(appContext)
                val prefsRepo = PreferencesRepository(appContext)
                val repo = ExpenseRepository(db.expenseDao(), prefsRepo, db)
                val prefs = prefsRepo.getSnapshot()
                val todayYmd = MoneyUtils.todayYmd()

                if (action == RecurringReminderManager.ACTION_SNOOZE_ONE_DAY) {
                    val tomorrowYmd = ReminderPlannerEngine.addDaysToYmd(todayYmd, 1)
                    prefsRepo.snoozeItemReminder(itemKey, tomorrowYmd)
                    RecurringReminderManager.rescheduleAllReminders(appContext)
                    return@launch
                }

                val (curY, curM) = MoneyUtils.currentYearMonth()
                val targetYear = if (ym >= 0) ym / 12 else curY
                val targetMonth = if (ym >= 0) ym % 12 else curM
                val defaultBankAcc = prefs.lastPaymentMode.takeIf { it.startsWith("a:") }
                    ?: db.expenseDao().getAllAccounts().firstOrNull()?.let { "a:${it.id}" }
                    ?: ""
                val defaultPm = prefs.lastPaymentMode.takeIf { it.startsWith("a:") || it.startsWith("c:") }
                    ?: defaultBankAcc

                when (action) {
                    RecurringReminderManager.ACTION_MARK_DONE -> {
                        var confirmationTitle: String? = null
                        var confirmationAmount = 0.0
                        when (itemType) {
                            ReminderItemType.RECURRING -> {
                                val rec = db.expenseDao().getAllRecurring().firstOrNull { it.id == itemId }
                                if (rec != null) {
                                    repo.confirmRecurringDone(
                                        rec = rec,
                                        year = targetYear,
                                        monthZeroBased = targetMonth,
                                        actualAmount = rec.amount,
                                        paymentMode = defaultPm,
                                        dateYmd = todayYmd
                                    )
                                    confirmationTitle = rec.name
                                    confirmationAmount = rec.amount
                                }
                            }
                            ReminderItemType.LOAN -> {
                                val loan = db.expenseDao().getAllLoans().firstOrNull { it.id == itemId }
                                if (loan != null && loan.outstanding > 0.01 && defaultBankAcc.isNotBlank()) {
                                    val emiAmt = min(loan.emi, loan.outstanding)
                                    repo.payLoanEmi(
                                        loan = loan,
                                        emiAmount = emiAmt,
                                        extraPrepayment = 0.0,
                                        date = todayYmd,
                                        paidFromAccountKey = defaultBankAcc
                                    )
                                    confirmationTitle = "${loan.name} EMI"
                                    confirmationAmount = emiAmt
                                }
                            }
                            ReminderItemType.CARD -> {
                                val card = db.expenseDao().getAllCards().firstOrNull { it.id == itemId }
                                if (card != null && card.outstanding > 0.01 && defaultBankAcc.isNotBlank()) {
                                    val payAmt = card.outstanding
                                    repo.payCardBill(
                                        card = card,
                                        amount = payAmt,
                                        logInLedger = true,
                                        paidFromAccountKey = defaultBankAcc,
                                        dateYmd = todayYmd
                                    )
                                    confirmationTitle = "${card.name} Bill"
                                    confirmationAmount = payAmt
                                }
                            }
                            ReminderItemType.INSURANCE -> {
                                val ins = db.expenseDao().getAllInsurances().firstOrNull { it.id == itemId }
                                if (ins != null && ins.premiumAmount > 0.01) {
                                    repo.payInsurancePremium(
                                        insurance = ins,
                                        amount = ins.premiumAmount,
                                        dateYmd = todayYmd,
                                        paymentMode = defaultPm
                                    )
                                    confirmationTitle = "${ins.name} Premium"
                                    confirmationAmount = ins.premiumAmount
                                }
                            }
                        }

                        if (confirmationTitle != null) {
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
                                confirmationTitle,
                                MoneyUtils.formatMoney(confirmationAmount, prefs.currency)
                            )
                        }
                    }
                    RecurringReminderManager.ACTION_SKIP_MONTH -> {
                        if (itemType == ReminderItemType.RECURRING) {
                            repo.skipRecurringForMonth(itemId, targetYear, targetMonth)
                            TodaySpendWidgetProvider.updateAllWidgets(appContext)
                        }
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
