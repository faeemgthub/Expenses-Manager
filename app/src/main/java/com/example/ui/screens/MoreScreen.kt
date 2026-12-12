package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.data.AccountEntity
import com.example.data.CategoryEntity
import com.example.data.TransferEntity
import com.example.domain.BatteryOptimizationHelper
import com.example.domain.BiometricAuthHelper
import com.example.domain.MoneyUtils
import com.example.domain.TransactionNotificationListener
import com.example.ui.AlertBannerItem
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.sheets.TransferForm
import com.example.ui.theme.AppPalettes
import com.example.ui.theme.LocalMoneyColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed class MoreSheetState {
    data class EditAccount(val account: AccountEntity?) : MoreSheetState()
    data object Transfer : MoreSheetState()
    data class EditCategory(val category: CategoryEntity?) : MoreSheetState()
    data class CategoryLimit(val category: CategoryEntity) : MoreSheetState()
    data object AddRecurring : MoreSheetState()
    data object SetPin : MoreSheetState()
    data object CreateBackup : MoreSheetState()
    data object RestoreBackup : MoreSheetState()
    data object EditGitHubRepo : MoreSheetState()
    data object ConfirmDriveRestore : MoreSheetState()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MoreScreen(
    uiState: ExpenseUiState,
    alerts: List<AlertBannerItem>,
    listState: LazyListState,
    onSelectPalette: (String) -> Unit,
    onSelectThemeMode: (String) -> Unit,
    onSaveAccount: (Long?, String, Double) -> Unit,
    onRecordTransfer: (String, String, Double, String) -> Unit,
    onDeleteTransfer: (TransferEntity) -> Unit,
    onSaveCategory: (String?, String, String, String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onSetCategoryBudget: (String, Double) -> Unit,
    onAddRecurring: (String, Double, String, Int, Boolean, Boolean) -> Unit,
    onDeleteRecurring: (Long) -> Unit,
    onOpenSmsImport: () -> Unit,
    onScanReceipt: () -> Unit = {},
    onPickCsvFile: () -> Unit,
    onExportAllCsv: () -> Unit,
    onExportExcel: () -> Unit = {},
    onOpenPdfReport: (Int, Int) -> Unit,
    onUpdatePin: (String) -> Unit,
    onSetBiometricEnabled: (Boolean) -> Unit = {},
    onCreateBackup: (String, (String) -> Unit) -> Unit,
    onShowExportText: (String, String, String, String) -> Unit,
    onRestoreBackup: (String, String, () -> Unit) -> Unit,
    onConnectDriveSync: () -> Unit,
    onSyncDriveNow: () -> Unit,
    onSetAutoDriveSync: (Boolean) -> Unit,
    onRestoreLinkedDrive: () -> Unit,
    onPickDriveRestoreFile: () -> Unit,
    onDisconnectDriveSync: () -> Unit,
    onCheckUpdates: () -> Unit,
    onSaveGitHubRepo: (String, (String) -> Unit, () -> Unit) -> Unit,
    onOpenUpdateSheet: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    resumeCounter: Int,
    onSetAutoSmsDetect: (Boolean) -> Unit,
    onRequestSmsPermission: () -> Unit,
    onScanRecentSms: () -> Unit,
    onSetAutoNotifDetect: (Boolean) -> Unit,
    onOpenNotificationListenerSettings: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit,
    onOpenAppBatteryDetails: () -> Unit,
    onAddHomeWidget: () -> Unit,
    onSetRecurringRemindersEnabled: (Boolean) -> Unit,
    onSetRecurringReminderHour: (Int) -> Unit,
    onTestRecurringReminder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    val biometricAvailable = remember { BiometricAuthHelper.isBiometricAvailable(context) }
    var sheet by remember { mutableStateOf<MoreSheetState?>(null) }
    var reportYear by remember(uiState.viewYear) { mutableIntStateOf(uiState.viewYear) }
    var reportMonth by remember(uiState.viewMonth) { mutableIntStateOf(uiState.viewMonth) }

    val notificationsGranted = remember(resumeCounter, uiState.updateStatusMsg, uiState.isCheckingUpdate) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }
    val smsReceiveGranted = remember(resumeCounter) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    }
    val smsReadGranted = remember(resumeCounter) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    }
    val notifListenerEnabled = remember(resumeCounter) {
        TransactionNotificationListener.isEnabled(context)
    }
    val batteryUnrestricted = remember(resumeCounter) {
        BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context)
    }

    val backupBannerText = remember(uiState.transactions.size, uiState.prefs.lastBackupAt, uiState.prefs.lastDriveSyncAt) {
        val last = maxOf(uiState.prefs.lastBackupAt, uiState.prefs.lastDriveSyncAt)
        if (uiState.transactions.isEmpty() && last == 0L) null
        else {
            val days = ((System.currentTimeMillis() - last) / 86_400_000L).toInt()
            when {
                last == 0L -> "You have not backed up yet. Connect Google Drive below for automatic cloud sync."
                days > 14 -> "Last backup was $days days ago. Sync to Google Drive or create an encrypted backup."
                else -> null
            }
        }
    }

    val recurringSummary = remember(
        uiState.recurring,
        uiState.loans,
        uiState.cards,
        uiState.transactions,
        uiState.accounts,
        uiState.prefs.monthlyBudget,
        uiState.prefs.skippedRecurringKeys,
        uiState.viewYear,
        uiState.viewMonth
    ) {
        uiState.recurringMonthSummary()
    }
    val bgActive = (smsReceiveGranted && uiState.prefs.autoSmsDetect) ||
        (notifListenerEnabled && uiState.prefs.autoNotifDetect)
    val isDriveLinked = uiState.prefs.driveSyncUri.isNotBlank()

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (alerts.isNotEmpty()) {
            item(key = "alerts") { Column { alerts.forEach { AlertBanner(it) } } }
        }

        if (backupBannerText != null) {
            item(key = "backup_banner") {
                AlertBanner(AlertBannerItem(backupBannerText, isUrgent = false))
            }
        }

        // Quick Status Overview Strip
        item(key = "more_status_strip") {
            MoneyCard(contentPadding = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MoreQuickStatChip(
                        icon = Icons.Rounded.AutoAwesome,
                        label = "Auto-log",
                        value = if (bgActive) "Active" else "Off",
                        accent = if (bgActive) mc.income else mc.mutedText,
                        modifier = Modifier.weight(1f)
                    )
                    MoreQuickStatChip(
                        icon = if (isDriveLinked) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                        label = "Drive",
                        value = if (isDriveLinked) "Linked" else "Not set",
                        accent = if (isDriveLinked) mc.income else mc.warning,
                        modifier = Modifier.weight(1f)
                    )
                    MoreQuickStatChip(
                        icon = if (uiState.updateInfo?.hasUpdate == true) Icons.Rounded.SystemUpdate else Icons.Rounded.Verified,
                        label = "Version",
                        value = "v${BuildConfig.VERSION_NAME}",
                        accent = if (uiState.updateInfo?.hasUpdate == true) MaterialTheme.colorScheme.primary else mc.income,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // ============================================================
        // 1. MANAGE (Recurring & Reminders, Accounts, Categories)
        // ============================================================
        item(key = "group_manage") { MoreGroupBanner("MANAGE", Icons.Rounded.Tune) }
        item(key = "rec_hdr") { SectionHeading("Recurring bills, EMIs & reminders") }
        item(key = "rec_card") {
            val activeLoans = uiState.loans.filter { it.outstanding > 0.0 && it.emi > 0.0 }
            val activeCards = uiState.cards.filter { it.outstanding > 0.0 }

            MoneyCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Total monthly commitments",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Includes recurring bills, active loan EMIs & card dues",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                    Text(
                        text = MoneyUtils.displayMoney(recurringSummary.totalRecurring, uiState.currency, uiState.hideBalances),
                        style = com.example.ui.theme.MoneyTextStyles.metricTileAmount,
                        color = mc.warning
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = mc.dividerLine, thickness = 0.8.dp)
                Spacer(modifier = Modifier.height(8.dp))

                if (uiState.recurring.isEmpty() && activeLoans.isEmpty() && activeCards.isEmpty()) {
                    Text("No recurring bills, EMIs, or card dues yet.", style = MaterialTheme.typography.bodyMedium, color = mc.mutedText)
                } else {
                    uiState.recurring.sortedBy { it.dayOfMonth }.forEach { r ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${r.category} · Day ${r.dayOfMonth}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    MoneyUtils.displayMoney(r.amount, uiState.currency, uiState.hideBalances),
                                    style = com.example.ui.theme.MoneyTextStyles.rowAmount
                                )
                                TextButton(
                                    onClick = { onDeleteRecurring(r.id) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text("Remove", color = mc.mutedText, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }

                    activeLoans.forEach { loan ->
                        val emiAmt = minOf(loan.emi, loan.outstanding)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${loan.name} EMI", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Auto-linked Loan EMI · Day ${loan.dueDay}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = androidx.compose.ui.graphics.Color(0xFF818CF8)
                                )
                            }
                            Text(
                                MoneyUtils.displayMoney(emiAmt, uiState.currency, uiState.hideBalances),
                                style = com.example.ui.theme.MoneyTextStyles.rowAmount
                            )
                        }
                    }

                    activeCards.forEach { card ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${card.name} Bill", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Auto-linked Card Due · Day ${card.dueDay}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                MoneyUtils.displayMoney(card.outstanding, uiState.currency, uiState.hideBalances),
                                style = com.example.ui.theme.MoneyTextStyles.rowAmount
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = { sheet = MoreSheetState.AddRecurring },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("add_recurring_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add recurring bill", fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = mc.dividerLine, thickness = 0.8.dp)
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Due-date confirmation reminders",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Notifies you on recurring, EMI & card due dates with quick confirm buttons",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                    Switch(
                        checked = uiState.prefs.recurringRemindersEnabled,
                        onCheckedChange = onSetRecurringRemindersEnabled,
                        modifier = Modifier.testTag("recurring_reminders_switch")
                    )
                }

                if (uiState.prefs.recurringRemindersEnabled) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Reminder time",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(8 to "8 AM", 9 to "9 AM", 10 to "10 AM", 18 to "6 PM", 20 to "8 PM").forEach { (hr, lbl) ->
                            PillChip(
                                label = lbl,
                                selected = uiState.prefs.recurringReminderHour == hr,
                                onClick = { onSetRecurringReminderHour(hr) },
                                modifier = Modifier.testTag("reminder_hour_$hr")
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onTestRecurringReminder,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("test_recurring_reminder_btn")
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Send reminder notification now", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        item(key = "acc_hdr") { SectionHeading("Accounts, wallets & transfers") }
        item(key = "acc_card") {
            MoneyCard {
                uiState.accounts.forEachIndexed { idx, acc ->
                    if (idx > 0) HorizontalDivider(color = mc.dividerLine, thickness = 0.6.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(acc.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { sheet = MoreSheetState.EditAccount(acc) }) {
                            Text(
                                MoneyUtils.displayMoney(acc.balance, uiState.currency, uiState.hideBalances),
                                style = com.example.ui.theme.MoneyTextStyles.rowAmount
                            )
                        }
                    }
                }
                uiState.cards.forEach { card ->
                    HorizontalDivider(color = mc.dividerLine, thickness = 0.6.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("💳 ${card.name}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Due ${MoneyUtils.displayMoney(card.outstanding, uiState.currency, uiState.hideBalances)}",
                            style = com.example.ui.theme.MoneyTextStyles.rowAmount,
                            color = if (card.outstanding > 0) mc.danger else mc.mutedText
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalButton(
                        onClick = { sheet = MoreSheetState.EditAccount(null) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add account", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { sheet = MoreSheetState.Transfer },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Transfer", fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text("Tap any bank balance above to update it directly.", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)

                val recentTr = uiState.transfers.take(4)
                if (recentTr.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = mc.dividerLine, thickness = 0.8.dp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Recent transfers", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
                    recentTr.forEach { tr ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    "${uiState.paymentModeName(tr.fromAccount)} → ${uiState.paymentModeName(tr.toAccount)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(shape = CircleShape, color = mc.transfer.copy(alpha = 0.14f)) {
                                    Text(
                                        MoneyUtils.displayMoney(tr.amount, uiState.currency, uiState.hideBalances),
                                        style = com.example.ui.theme.MoneyTextStyles.monoBadge,
                                        color = mc.transfer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            TextButton(onClick = { onDeleteTransfer(tr) }) {
                                Text("Remove", color = mc.mutedText, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }

        item(key = "cat_hdr") { SectionHeading("Categories & monthly budgets") }
        item(key = "cat_card") {
            MoneyCard {
                uiState.categories.forEachIndexed { idx, cat ->
                    if (idx > 0) HorizontalDivider(color = mc.dividerLine, thickness = 0.6.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                "${cat.emoji} ${cat.name}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            TextButton(
                                onClick = { sheet = MoreSheetState.EditCategory(cat) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Edit", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        TextButton(onClick = { sheet = MoreSheetState.CategoryLimit(cat) }) {
                            Text(
                                text = if (cat.budgetLimit > 0) MoneyUtils.displayMoney(cat.budgetLimit, uiState.currency, uiState.hideBalances) else "Set limit",
                                style = if (cat.budgetLimit > 0) com.example.ui.theme.MoneyTextStyles.rowAmount else MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                FilledTonalButton(
                    onClick = { sheet = MoreSheetState.EditCategory(null) },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("add_category_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add category", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // ============================================================
        // 2. AUTOMATION (SMS & UPI Auto-Detect, Receipt OCR, Widget)
        // ============================================================
        item(key = "group_automation") { MoreGroupBanner("AUTOMATION", Icons.Rounded.AutoAwesome) }
        item(key = "auto_hdr") { SectionHeading("Auto-detect & background reliability") }
        item(key = "auto_card") {
            MoneyCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background((if (bgActive) mc.income else MaterialTheme.colorScheme.primary).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Auto transaction detection",
                            tint = if (bgActive) mc.income else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (bgActive) "Background auto-logging active" else "Auto-detect transactions",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Logs bank SMS & UPI notifications silently · ${uiState.prefs.autoDetectedCount} auto-logged",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = mc.dividerLine, thickness = 0.8.dp)
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto SMS detection", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (smsReceiveGranted) "SMS permission granted · ignores OTPs" else "Grant SMS permission to auto-log bank SMS",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (smsReceiveGranted) mc.income else mc.warning
                        )
                    }
                    Switch(
                        checked = uiState.prefs.autoSmsDetect,
                        onCheckedChange = { enabled ->
                            if (enabled && !smsReceiveGranted) onRequestSmsPermission()
                            onSetAutoSmsDetect(enabled)
                        },
                        modifier = Modifier.testTag("auto_sms_switch")
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!smsReceiveGranted || !smsReadGranted) {
                        FilledTonalButton(
                            onClick = onRequestSmsPermission,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("grant_sms_permission_btn")
                        ) {
                            Icon(Icons.Rounded.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Grant SMS access", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    OutlinedButton(
                        onClick = { if (smsReadGranted) onScanRecentSms() else onRequestSmsPermission() },
                        enabled = !uiState.isScanningSms,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("scan_recent_sms_btn")
                    ) {
                        if (uiState.isScanningSms) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Scanning...")
                        } else {
                            Icon(Icons.Rounded.ManageSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Review last 7 days SMS", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Scans your last 7 days of bank/UPI SMS and lets you confirm each entry before saving (keeps your current balance safe).",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = mc.dividerLine, thickness = 0.8.dp)
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Notification detection (UPI & Banks)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (notifListenerEnabled) "Listening to GPay, PhonePe, Paytm, CRED & bank alerts" else "Enable Notification Access to detect UPI & app alerts",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (notifListenerEnabled) mc.income else mc.warning
                        )
                    }
                    Switch(
                        checked = uiState.prefs.autoNotifDetect,
                        onCheckedChange = { enabled ->
                            onSetAutoNotifDetect(enabled)
                            if (enabled && !notifListenerEnabled) onOpenNotificationListenerSettings()
                        },
                        modifier = Modifier.testTag("auto_notif_switch")
                    )
                }
                if (!notifListenerEnabled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    FilledTonalButton(
                        onClick = onOpenNotificationListenerSettings,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("grant_notif_listener_btn")
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Enable Notification Access", fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = mc.dividerLine, thickness = 0.8.dp)
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (batteryUnrestricted) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryAlert,
                        contentDescription = "Battery optimization status",
                        tint = if (batteryUnrestricted) mc.income else mc.warning,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (batteryUnrestricted) "Battery: Unrestricted (Optimal)" else "Battery: Optimized (May pause detection)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (batteryUnrestricted) mc.income else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (batteryUnrestricted) {
                                "Background SMS & notification processing runs reliably without Android Doze delays."
                            } else {
                                "Set Expense Manager to Unrestricted in Battery settings so background processing never stops."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenBatteryOptimizationSettings,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("battery_opt_settings_btn")
                    ) {
                        Icon(Icons.Rounded.BatterySaver, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (batteryUnrestricted) "Battery settings" else "Disable battery restriction", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = onOpenAppBatteryDetails,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("app_battery_details_btn")
                    ) {
                        Text("App Info → Battery", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        item(key = "widget_hdr") { SectionHeading("Home screen widget") }
        item(key = "widget_card") {
            MoneyCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Widgets,
                            contentDescription = "Home screen widget",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Today's Spending & Quick Add", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Live today's spend on your home screen with 1-tap + Expense, + Income, and + Card shortcuts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onAddHomeWidget,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth().testTag("pin_home_widget_btn")
                ) {
                    Icon(Icons.Rounded.AddToHomeScreen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Add Widget to Home Screen", fontWeight = FontWeight.Bold)
                }
            }
        }

        // ============================================================
        // 3. DATA MANAGEMENT (Drive Sync, Import/Export, Backups)
        // ============================================================
        item(key = "group_data") { MoreGroupBanner("DATA MANAGEMENT", Icons.Rounded.Storage) }
        item(key = "drive_hdr") { SectionHeading("Google Drive sync & backup") }
        item(key = "drive_card") {
            MoneyCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background((if (isDriveLinked) mc.income else MaterialTheme.colorScheme.primary).copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                uiState.isSyncingDrive -> Icons.Rounded.CloudSync
                                isDriveLinked -> Icons.Rounded.CloudDone
                                else -> Icons.Rounded.AddToDrive
                            },
                            contentDescription = "Google Drive sync",
                            tint = if (isDriveLinked) mc.income else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isDriveLinked) "Google Drive connected" else "Sync & backup to Google Drive",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isDriveLinked) {
                                val fileLabel = uiState.prefs.driveSyncFileName.ifBlank { "ExpenseManager-DriveBackup.json" }
                                val syncLabel = formatSyncTimestamp(uiState.prefs.lastDriveSyncAt)
                                "$fileLabel · $syncLabel"
                            } else {
                                "Choose a folder in Google Drive to auto-sync expenses, cards, loans & accounts."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (isDriveLinked) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-sync on changes", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Updates your Drive backup automatically after every entry", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                        }
                        Switch(
                            checked = uiState.prefs.autoDriveSync,
                            onCheckedChange = onSetAutoDriveSync,
                            modifier = Modifier.testTag("drive_auto_sync_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onSyncDriveNow,
                            enabled = !uiState.isSyncingDrive,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).testTag("drive_sync_now_btn")
                        ) {
                            if (uiState.isSyncingDrive) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Syncing...")
                            } else {
                                Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sync now", fontWeight = FontWeight.Bold)
                            }
                        }
                        FilledTonalButton(
                            onClick = { sheet = MoreSheetState.ConfirmDriveRestore },
                            enabled = !uiState.isSyncingDrive,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).testTag("drive_restore_linked_btn")
                        ) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restore", fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(onClick = onPickDriveRestoreFile, modifier = Modifier.testTag("drive_pick_other_file_btn")) {
                            Text("Restore other Drive file", fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = onConnectDriveSync, modifier = Modifier.testTag("drive_change_file_btn")) {
                            Text("Change file", fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = onDisconnectDriveSync, modifier = Modifier.testTag("drive_disconnect_btn")) {
                            Text("Disconnect", color = mc.danger, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onConnectDriveSync,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).testTag("drive_connect_btn")
                        ) {
                            Icon(Icons.Rounded.AddToDrive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Connect Drive", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        FilledTonalButton(
                            onClick = onPickDriveRestoreFile,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).testTag("drive_restore_picker_btn")
                        ) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restore", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
        }

        item(key = "io_hdr") { SectionHeading("Import, export, OCR & reports") }
        item(key = "io_card") {
            MoneyCard {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onScanReceipt,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("more_scan_receipt_btn")
                    ) {
                        Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Scan Receipt (OCR)", fontWeight = FontWeight.SemiBold)
                    }
                    FilledTonalButton(
                        onClick = onOpenSmsImport,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("more_sms_import")
                    ) {
                        Icon(Icons.Rounded.Sms, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Paste bank SMS", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = onPickCsvFile,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("more_csv_import")
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import CSV", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = onExportAllCsv,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("more_csv_export")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export CSV", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = onExportExcel,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("more_excel_export")
                    ) {
                        Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export Excel", fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = mc.dividerLine, thickness = 0.8.dp)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            if (reportMonth == 0) { reportMonth = 11; reportYear-- } else reportMonth--
                        }) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous report month")
                        }
                        Text(
                            MoneyUtils.monthLongLabel(reportYear, reportMonth),
                            style = MaterialTheme.typography.labelLarge
                        )
                        IconButton(onClick = {
                            if (reportMonth == 11) { reportMonth = 0; reportYear++ } else reportMonth++
                        }) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next report month")
                        }
                    }
                    FilledTonalButton(
                        onClick = { onOpenPdfReport(reportYear, reportMonth) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("more_pdf_report")
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("PDF Report", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // ============================================================
        // 4. SECURITY & PRIVACY (PIN Lock, Biometric Auth, Encrypted Backups)
        // ============================================================
        item(key = "group_security") { MoreGroupBanner("SECURITY & PRIVACY", Icons.Rounded.Security) }
        item(key = "priv_card") {
            val hasPin = !uiState.prefs.pinHash.isNullOrEmpty()
            MoneyCard {
                if (biometricAvailable) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric unlock", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (hasPin) "Unlock with fingerprint or face recognition" else "Set a PIN below first to enable biometric lock",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                        }
                        Switch(
                            checked = uiState.prefs.biometricEnabled && hasPin,
                            enabled = hasPin,
                            onCheckedChange = onSetBiometricEnabled,
                            modifier = Modifier.testTag("biometric_unlock_switch")
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = mc.dividerLine, thickness = 0.8.dp)
                    Spacer(modifier = Modifier.height(10.dp))
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { sheet = MoreSheetState.SetPin },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("privacy_pin_btn")
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (!hasPin) "Set PIN lock" else "Change / remove PIN",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    OutlinedButton(
                        onClick = { sheet = MoreSheetState.CreateBackup },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("privacy_backup_btn")
                    ) {
                        Icon(Icons.Rounded.EnhancedEncryption, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Encrypted backup", fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedButton(
                        onClick = { sheet = MoreSheetState.RestoreBackup },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("privacy_restore_btn")
                    ) {
                        Icon(Icons.Rounded.SettingsBackupRestore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restore backup", fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "All data stays private on this device (and your chosen Google Drive file). No ads, no tracking.",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
            }
        }

        // ============================================================
        // 5. APPEARANCE (Copper & Charcoal, Material You, Theme Mode)
        // ============================================================
        item(key = "group_appearance") { MoreGroupBanner("APPEARANCE", Icons.Rounded.Palette) }
        item(key = "app_card") {
            MoneyCard {
                Text("Color theme", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppPalettes.forEach { pal ->
                        PillChip(
                            label = pal.displayName,
                            selected = uiState.prefs.paletteKey == pal.key,
                            dotColor = pal.darkAccent,
                            onClick = { onSelectPalette(pal.key) },
                            modifier = Modifier.testTag("palette_${pal.key}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text("Mode", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to "Auto", "light" to "Light", "dark" to "Dark").forEach { (key, label) ->
                        PillChip(
                            label = label,
                            selected = uiState.prefs.themeMode == key,
                            onClick = { onSelectThemeMode(key) },
                            modifier = Modifier.testTag("theme_mode_$key")
                        )
                    }
                }
            }
        }

        // ============================================================
        // 6. APPLICATION SETTINGS (Updates & Build Info)
        // ============================================================
        item(key = "group_app_settings") { MoreGroupBanner("APPLICATION SETTINGS", Icons.Rounded.Settings) }
        item(key = "upd_card") {
            val updateInfo = uiState.updateInfo
            val hasUpdate = updateInfo?.hasUpdate == true
            val shaLabel = if (BuildConfig.APP_COMMIT_SHA.isNotBlank() && BuildConfig.APP_COMMIT_SHA != "local") {
                " · ${BuildConfig.APP_COMMIT_SHA}"
            } else ""

            MoneyCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (hasUpdate) Icons.Rounded.SystemUpdate else Icons.Rounded.Verified,
                            contentDescription = "App updates",
                            tint = if (hasUpdate) MaterialTheme.colorScheme.primary else mc.income,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})$shaLabel",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (uiState.prefs.githubRepo.isNotBlank()) "GitHub: ${uiState.prefs.githubRepo}"
                            else "Set your GitHub repo to get notified on every push.",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = { sheet = MoreSheetState.EditGitHubRepo },
                        modifier = Modifier.testTag("edit_github_repo_btn")
                    ) {
                        Text(if (uiState.prefs.githubRepo.isBlank()) "Set" else "Edit", fontWeight = FontWeight.Bold)
                    }
                }

                if (hasUpdate && updateInfo != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "New version v${updateInfo.versionName} ready",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = updateInfo.releaseNotes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = mc.mutedText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Button(
                                onClick = onOpenUpdateSheet,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("more_update_now_btn")
                            ) {
                                Text("Update", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (uiState.updateStatusMsg.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = uiState.updateStatusMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasUpdate) MaterialTheme.colorScheme.primary else mc.mutedText
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            if (uiState.prefs.githubRepo.isBlank()) sheet = MoreSheetState.EditGitHubRepo
                            else onCheckUpdates()
                        },
                        enabled = !uiState.isCheckingUpdate,
                        shape = CircleShape,
                        modifier = Modifier.testTag("check_updates_btn")
                    ) {
                        if (uiState.isCheckingUpdate) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Checking...")
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Check for updates", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (!notificationsGranted) {
                        OutlinedButton(
                            onClick = onRequestNotificationPermission,
                            shape = CircleShape,
                            modifier = Modifier.testTag("enable_update_notifications_btn")
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Allow alerts", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Updates install in-place over your current app so all transactions, cards, loans and settings stay intact.",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
            }
        }
    }

    if (sheet != null) {
        ModalBottomSheet(
            onDismissRequest = { sheet = null },
            containerColor = mc.cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (val s = sheet!!) {
                    is MoreSheetState.EditAccount -> {
                        var name by remember { mutableStateOf(s.account?.name ?: "") }
                        var bal by remember { mutableStateOf(s.account?.balance?.toString() ?: "0") }
                        var err by remember { mutableStateOf("") }
                        Text(if (s.account != null) "Edit account" else "New account", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(name, { name = it }, "Name", placeholder = "Savings Bank")
                        MoneyTextField(bal, { bal = it }, "Current balance", keyboardType = KeyboardType.Decimal)
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Save", onClick = {
                            if (name.isBlank()) err = "Enter a name."
                            else {
                                onSaveAccount(s.account?.id, name.trim(), bal.toDoubleOrNull() ?: 0.0)
                                sheet = null
                            }
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.Transfer -> {
                        Text("Transfer", style = MaterialTheme.typography.headlineSmall)
                        TransferForm(
                            uiState = uiState,
                            onSave = { f, t, a, d ->
                                onRecordTransfer(f, t, a, d)
                                sheet = null
                            },
                            onDismiss = { sheet = null }
                        )
                    }
                    is MoreSheetState.EditCategory -> {
                        val c = s.category
                        val initialColorIdx = remember(c) {
                            val idx = MoneyUtils.CATEGORY_COLORS.indexOfFirst { it.second.equals(c?.colorHex, ignoreCase = true) }
                            if (idx >= 0) idx else uiState.categories.size % MoneyUtils.CATEGORY_COLORS.size
                        }
                        var name by remember { mutableStateOf(c?.name ?: "") }
                        var emoji by remember { mutableStateOf(c?.emoji ?: "🏷️") }
                        var colorIdx by remember { mutableIntStateOf(initialColorIdx) }
                        var confirmDelete by remember { mutableStateOf(false) }
                        var err by remember { mutableStateOf("") }

                        Text(if (c != null) "Edit category" else "New category", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(name, { name = it }, "Name", placeholder = "Groceries")
                        MoneyTextField(emoji, { emoji = it }, "Emoji", placeholder = "🏷️")
                        MoneyDropdown(
                            label = "Color",
                            selectedLabel = MoneyUtils.CATEGORY_COLORS[colorIdx].first,
                            options = MoneyUtils.CATEGORY_COLORS.map { it.first },
                            onSelect = { colorIdx = it }
                        )
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Save", onClick = {
                            val nm = name.replace(Regex("""["<>]"""), "").trim()
                            when {
                                nm.isEmpty() -> err = "Enter a name."
                                nm.equals("Income", ignoreCase = true) -> err = "That name is reserved."
                                c != null && c.name == "Other" && nm != "Other" -> err = "The Other category keeps its name."
                                uiState.categories.any { it.name != c?.name && it.name.equals(nm, ignoreCase = true) } -> err = "That category already exists."
                                else -> {
                                    onSaveCategory(c?.name, nm, emoji.ifBlank { c?.emoji ?: "🏷️" }, MoneyUtils.CATEGORY_COLORS[colorIdx].second)
                                    sheet = null
                                }
                            }
                        })
                        if (c != null && c.name != "Other") {
                            if (!confirmDelete) {
                                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Delete category", color = mc.danger)
                                }
                            } else {
                                Text("Delete \"${c.name}\"? Its entries move to Other.", color = mc.danger, style = MaterialTheme.typography.bodySmall)
                                Button(
                                    onClick = {
                                        onDeleteCategory(c.name)
                                        sheet = null
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = mc.danger),
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Confirm delete")
                                }
                            }
                        }
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.CategoryLimit -> {
                        var lim by remember { mutableStateOf(if (s.category.budgetLimit > 0) s.category.budgetLimit.toString() else "") }
                        Text("Limit for ${s.category.name}", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(lim, { lim = it }, "Monthly limit (0 clears it)", keyboardType = KeyboardType.Decimal)
                        PrimaryActionButton("Save", onClick = {
                            onSetCategoryBudget(s.category.name, lim.toDoubleOrNull() ?: 0.0)
                            sheet = null
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.AddRecurring -> {
                        com.example.ui.sheets.AddEditRecurringSheetContent(
                            categories = uiState.categories,
                            editing = null,
                            onSave = { _, name, amt, cat, day, alreadyPaid, logHistory ->
                                onAddRecurring(name, amt, cat, day, alreadyPaid, logHistory)
                            },
                            scrollable = false,
                            onDismiss = { sheet = null }
                        )
                    }
                    is MoreSheetState.SetPin -> {
                        var pin by remember { mutableStateOf("") }
                        var err by remember { mutableStateOf("") }
                        Text("PIN lock", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(
                            value = pin,
                            onValueChange = { pin = it.filter(Char::isDigit).take(8); err = "" },
                            label = "New PIN, 4 to 8 digits (empty removes the lock)",
                            keyboardType = KeyboardType.NumberPassword,
                            isPassword = true
                        )
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Save", onClick = {
                            if (pin.isEmpty()) {
                                onUpdatePin("")
                                sheet = null
                            } else if (pin.length !in 4..8) {
                                err = "Use 4 to 8 digits."
                            } else {
                                onUpdatePin(pin)
                                sheet = null
                            }
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.CreateBackup -> {
                        var pass by remember { mutableStateOf("") }
                        var err by remember { mutableStateOf("") }
                        Text("Backup passphrase", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(
                            value = pass,
                            onValueChange = { pass = it; err = "" },
                            label = "Passphrase (you need it to restore)",
                            isPassword = true
                        )
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Create backup", onClick = {
                            if (pass.length < 6) err = "Use at least 6 characters."
                            else {
                                onCreateBackup(pass) { encrypted ->
                                    sheet = null
                                    onShowExportText(
                                        "Encrypted backup. Keep the file somewhere safe.",
                                        encrypted,
                                        "expense-backup-${MoneyUtils.todayYmd()}.txt",
                                        "text/plain"
                                    )
                                }
                            }
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.RestoreBackup -> {
                        var payload by remember { mutableStateOf("") }
                        var pass by remember { mutableStateOf("") }
                        var err by remember { mutableStateOf("") }
                        Text("Restore backup", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(
                            value = payload,
                            onValueChange = { payload = it; err = "" },
                            label = "Backup text (XPM1....)",
                            singleLine = false,
                            minLines = 4
                        )
                        MoneyTextField(
                            value = pass,
                            onValueChange = { pass = it; err = "" },
                            label = "Passphrase",
                            isPassword = true
                        )
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Restore", onClick = {
                            if (payload.isBlank() || pass.isBlank()) err = "Paste backup text and enter passphrase."
                            else onRestoreBackup(payload.trim(), pass) { sheet = null }
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.EditGitHubRepo -> {
                        var repoInput by remember { mutableStateOf(uiState.prefs.githubRepo) }
                        var err by remember { mutableStateOf("") }
                        Text("GitHub repository", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "When you push changes to this repository, GitHub Actions builds a new APK and the app notifies you to update.",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                        MoneyTextField(
                            value = repoInput,
                            onValueChange = { repoInput = it; err = "" },
                            label = "Repository (username/repo-name)",
                            placeholder = "yourname/expense-manager"
                        )
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Save & check updates", onClick = {
                            onSaveGitHubRepo(repoInput, { err = it }, { sheet = null })
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                    is MoreSheetState.ConfirmDriveRestore -> {
                        val fileLabel = uiState.prefs.driveSyncFileName.ifBlank { "your Google Drive backup" }
                        Text("Restore from Google Drive?", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "This will replace your current device data with the snapshot stored in \"$fileLabel\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = mc.mutedText
                        )
                        PrimaryActionButton("Restore now", onClick = {
                            sheet = null
                            onRestoreLinkedDrive()
                        })
                        TextButton(onClick = { sheet = null }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                    }
                }
            }
        }
    }
}

private fun formatSyncTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return "Not synced yet"
    val diffSec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "Synced just now"
        diffSec < 3600L -> "Synced ${diffSec / 60L}m ago"
        diffSec < 86_400L -> "Synced ${diffSec / 3600L}h ago"
        else -> {
            val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
            "Synced ${fmt.format(Date(epochMs))}"
        }
    }
}

@Composable
private fun MoreQuickStatChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = mc.surfacePill.copy(alpha = 0.72f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = com.example.ui.theme.MoneyTextStyles.rowAmount,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MoreGroupBanner(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    val mc = LocalMoneyColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 2.dp, start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = title,
            style = com.example.ui.theme.MoneyTextStyles.sectionOverline,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

