package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.AccountEntity
import com.example.data.BackupPreviewSummary
import com.example.data.CategoryEntity
import com.example.data.TransferEntity
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.theme.AppPalettes
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import com.example.ui.theme.parseHexColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class MoreSheetState {
    data object Categories : MoreSheetState()
    data class EditCategory(val category: CategoryEntity?) : MoreSheetState()
    data class CategoryLimit(val category: CategoryEntity) : MoreSheetState()
    data object AccountsAndTransfers : MoreSheetState()
    data class EditAccount(val account: AccountEntity?) : MoreSheetState()
    data object Transfer : MoreSheetState()
    data object RecurringAndReminders : MoreSheetState()
    data object AddRecurring : MoreSheetState()
    data object CategorizationRules : MoreSheetState()
    data object DriveSync : MoreSheetState()
    data object ConfirmDriveRestore : MoreSheetState()
    data object BackupAndRestore : MoreSheetState()
    data object CreateBackup : MoreSheetState()
    data object RestoreBackup : MoreSheetState()
    data object ImportExport : MoreSheetState()
    data object SetPin : MoreSheetState()
    data object Permissions : MoreSheetState()
    data object Appearance : MoreSheetState()
    data object AppUpdates : MoreSheetState()
    data object EditGitHubRepo : MoreSheetState()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MoreSettingsSheetHost(
    sheet: MoreSheetState?,
    uiState: ExpenseUiState,
    notificationsGranted: Boolean,
    batteryUnrestricted: Boolean,
    onNavigate: (MoreSheetState?) -> Unit,
    onSelectPalette: (String) -> Unit,
    onSelectThemeMode: (String) -> Unit,
    onSaveAccount: (Long?, String, Double) -> Unit,
    onRecordTransfer: (String, String, Double, String) -> Unit,
    onEditTransfer: (TransferEntity) -> Unit = {},
    onDeleteTransfer: (TransferEntity) -> Unit,
    onSaveCategory: (String?, String, String, String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onSetCategoryBudget: (String, Double) -> Unit,
    onAddRecurring: (String, Double, String, Int, Boolean, Boolean) -> Unit,
    onDeleteRecurring: (Long) -> Unit,
    onPickCsvFile: () -> Unit,
    onExportAllCsv: () -> Unit,
    onExportExcel: () -> Unit,
    onOpenPdfReport: (Int, Int) -> Unit,
    onUpdatePin: (String) -> Unit,
    onCreateBackup: (String, (String) -> Unit) -> Unit,
    onShowExportText: (String, String, String, String) -> Unit,
    onVerifyBackup: ((String, String, (Result<BackupPreviewSummary>) -> Unit) -> Unit)? = null,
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
    onOpenBatteryOptimizationSettings: () -> Unit,
    onSetRecurringRemindersEnabled: (Boolean) -> Unit,
    onSetRecurringReminderHour: (Int) -> Unit,
    onTestRecurringReminder: () -> Unit
) {
    if (sheet == null) return
    val mc = LocalMoneyColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = { onNavigate(null) },
        sheetState = sheetState,
        containerColor = mc.cardBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (sheet) {
                is MoreSheetState.Categories -> {
                    SheetTitleRow(
                        title = "Categories & Budgets",
                        actionLabel = "+ Add",
                        onAction = { onNavigate(MoreSheetState.EditCategory(null)) }
                    )
                    FintechCard(contentPadding = 0.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                        uiState.categories.forEachIndexed { idx, cat ->
                            val catColor = parseHexColor(cat.colorHex)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onNavigate(MoreSheetState.EditCategory(cat)) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CategoryIconTile(
                                    categoryName = cat.name,
                                    emoji = cat.emoji,
                                    color = catColor,
                                    size = 38.dp,
                                    cornerRadius = 12.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cat.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (cat.budgetLimit > 0) "Limit: ${MoneyUtils.formatMoney(cat.budgetLimit, uiState.currency)}/mo" else "No monthly limit",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = mc.mutedText
                                    )
                                }
                                TextButton(
                                    onClick = { onNavigate(MoreSheetState.CategoryLimit(cat)) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("Limit", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (idx < uiState.categories.lastIndex) {
                                FintechHairlineDivider(horizontalInset = 14.dp)
                            }
                        }
                    }
                }

                is MoreSheetState.EditCategory -> {
                    val c = sheet.category
                    val initialColorIdx = remember(c) {
                        val idx = MoneyUtils.CATEGORY_COLORS.indexOfFirst { it.second.equals(c?.colorHex, ignoreCase = true) }
                        if (idx >= 0) idx else uiState.categories.size % MoneyUtils.CATEGORY_COLORS.size
                    }
                    var name by remember { mutableStateOf(c?.name ?: "") }
                    var emoji by remember { mutableStateOf(c?.emoji ?: "🏷️") }
                    var colorIdx by remember { mutableIntStateOf(initialColorIdx) }
                    var confirmDelete by remember { mutableStateOf(false) }
                    var err by remember { mutableStateOf("") }

                    Text(
                        text = if (c != null) "Edit category" else "New category",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    MoneyTextField(name, { name = it }, "Name", placeholder = "Groceries")
                    MoneyTextField(emoji, { emoji = it }, "Emoji (fallback)", placeholder = "🏷️")
                    MoneyDropdown(
                        label = "Color",
                        selectedLabel = MoneyUtils.CATEGORY_COLORS[colorIdx].first,
                        options = MoneyUtils.CATEGORY_COLORS.map { it.first },
                        onSelect = { colorIdx = it }
                    )
                    if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                    PrimaryActionButton("Save category", onClick = {
                        val nm = name.replace(Regex("""["<>]"""), "").trim()
                        when {
                            nm.isEmpty() -> err = "Enter a name."
                            nm.equals("Income", ignoreCase = true) -> err = "That name is reserved."
                            c != null && c.name == "Other" && nm != "Other" -> err = "The Other category keeps its name."
                            uiState.categories.any { it.name != c?.name && it.name.equals(nm, ignoreCase = true) } -> err = "That category already exists."
                            else -> {
                                onSaveCategory(c?.name, nm, emoji.ifBlank { c?.emoji ?: "🏷️" }, MoneyUtils.CATEGORY_COLORS[colorIdx].second)
                                onNavigate(MoreSheetState.Categories)
                            }
                        }
                    })
                    if (c != null && c.name != "Other") {
                        if (!confirmDelete) {
                            TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Delete category", color = mc.danger, fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Text("Delete \"${c.name}\"? Its entries move to Other.", color = mc.danger, style = MaterialTheme.typography.bodySmall)
                            Button(
                                onClick = {
                                    onDeleteCategory(c.name)
                                    onNavigate(MoreSheetState.Categories)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = mc.danger),
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) { Text("Confirm delete") }
                        }
                    }
                }

                is MoreSheetState.CategoryLimit -> {
                    var lim by remember { mutableStateOf(if (sheet.category.budgetLimit > 0) sheet.category.budgetLimit.toString() else "") }
                    Text("Monthly limit · ${sheet.category.name}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    MoneyTextField(lim, { lim = it }, "Monthly limit (0 clears it)", keyboardType = KeyboardType.Decimal)
                    PrimaryActionButton("Save limit", onClick = {
                        onSetCategoryBudget(sheet.category.name, MoneyUtils.parseDecimalInput(lim) ?: 0.0)
                        onNavigate(MoreSheetState.Categories)
                    })
                }

                is MoreSheetState.AccountsAndTransfers -> {
                    SheetTitleRow(
                        title = "Accounts & Transfers",
                        actionLabel = "+ Account",
                        onAction = { onNavigate(MoreSheetState.EditAccount(null)) }
                    )
                    FintechCard(contentPadding = 0.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                        uiState.accounts.forEachIndexed { idx, acc ->
                            val isCash = acc.name.contains("cash", ignoreCase = true)
                            FintechSettingsRow(
                                icon = if (isCash) Icons.Rounded.Payments else Icons.Rounded.AccountBalance,
                                title = acc.name,
                                subtitle = "Tap to edit balance",
                                iconTint = if (isCash) mc.income else MaterialTheme.colorScheme.primary,
                                trailingText = MoneyUtils.displayMoney(acc.balance, uiState.currency, uiState.hideBalances),
                                trailingTextColor = if (acc.balance < 0) mc.danger else MaterialTheme.colorScheme.onSurface,
                                onClick = { onNavigate(MoreSheetState.EditAccount(acc)) }
                            )
                            if (idx < uiState.accounts.lastIndex) FintechHairlineDivider(horizontalInset = 14.dp)
                        }
                    }

                    PrimaryActionButton(
                        text = "New Transfer Between Accounts",
                        onClick = { onNavigate(MoreSheetState.Transfer) }
                    )

                    if (uiState.transfers.isNotEmpty()) {
                        Text(
                            text = "RECENT TRANSFERS",
                            style = MoneyTextStyles.sectionOverline,
                            color = mc.mutedText
                        )
                        FintechCard(contentPadding = 0.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                            uiState.transfers.take(8).forEachIndexed { idx, tr ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${uiState.paymentModeName(tr.fromAccount)} → ${uiState.paymentModeName(tr.toAccount)}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = MoneyUtils.formatDisplayDate(tr.date),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mc.mutedText
                                        )
                                    }
                                    Text(
                                        text = MoneyUtils.displayMoney(tr.amount, uiState.currency, uiState.hideBalances),
                                        style = MoneyTextStyles.rowAmount,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    IconButton(
                                        onClick = {
                                            onNavigate(null)
                                            onEditTransfer(tr)
                                        }
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit transfer", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { onDeleteTransfer(tr) }
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete transfer", tint = mc.danger, modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (idx < minOf(uiState.transfers.size, 8) - 1) FintechHairlineDivider(horizontalInset = 14.dp)
                            }
                        }
                    }
                }

                is MoreSheetState.EditAccount -> {
                    var name by remember { mutableStateOf(sheet.account?.name ?: "") }
                    var bal by remember { mutableStateOf(sheet.account?.balance?.toString() ?: "0") }
                    var err by remember { mutableStateOf("") }
                    Text(if (sheet.account != null) "Edit account" else "New account", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    MoneyTextField(name, { name = it }, "Name", placeholder = "Savings Bank")
                    MoneyTextField(bal, { bal = it }, "Current balance", keyboardType = KeyboardType.Decimal)
                    if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                    PrimaryActionButton("Save account", onClick = {
                        if (name.isBlank()) err = "Enter a name."
                        else {
                            onSaveAccount(sheet.account?.id, name.trim(), MoneyUtils.parseDecimalInput(bal) ?: 0.0)
                            onNavigate(MoreSheetState.AccountsAndTransfers)
                        }
                    })
                }

                is MoreSheetState.Transfer -> {
                    Text("Transfer Funds", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    TransferForm(
                        uiState = uiState,
                        onSave = { f, t, a, d ->
                            onRecordTransfer(f, t, a, d)
                            onNavigate(MoreSheetState.AccountsAndTransfers)
                        },
                        onDismiss = { onNavigate(MoreSheetState.AccountsAndTransfers) }
                    )
                }

                is MoreSheetState.RecurringAndReminders -> {
                    val recSummary = remember(
                        uiState.recurring, uiState.loans, uiState.cards,
                        uiState.transactions, uiState.accounts, uiState.prefs.skippedRecurringKeys,
                        uiState.viewYear, uiState.viewMonth
                    ) { uiState.recurringMonthSummary() }

                    SheetTitleRow(
                        title = "Recurring & Reminders",
                        actionLabel = "+ Bill",
                        onAction = { onNavigate(MoreSheetState.AddRecurring) }
                    )

                    FintechCard(contentPadding = 16.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Monthly commitments", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("Bills, active EMIs & credit card dues", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                            }
                            Text(
                                text = MoneyUtils.displayMoney(recSummary.totalRecurring, uiState.currency, uiState.hideBalances),
                                style = MoneyTextStyles.metricTileAmount,
                                color = mc.warning
                            )
                        }
                    }

                    // Daily Reminders Controls
                    FintechCard(contentPadding = 16.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Daily bill reminders", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("Notifies when a bill or EMI is due", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                            }
                            Switch(
                                checked = uiState.prefs.recurringRemindersEnabled,
                                onCheckedChange = onSetRecurringRemindersEnabled,
                                modifier = Modifier.testTag("toggle_recurring_reminders")
                            )
                        }
                        if (uiState.prefs.recurringRemindersEnabled) {
                            Spacer(modifier = Modifier.height(10.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(8 to "8 AM", 9 to "9 AM", 10 to "10 AM", 18 to "6 PM", 20 to "8 PM").forEach { (hour, label) ->
                                    PillChip(
                                        label = label,
                                        selected = uiState.prefs.recurringReminderHour == hour,
                                        onClick = { onSetRecurringReminderHour(hour) }
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onTestRecurringReminder,
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            ) {
                                Icon(Icons.Rounded.NotificationsActive, contentDescription = "Send test reminder", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Send test reminder")
                            }
                        }
                    }

                    if (uiState.recurring.isNotEmpty()) {
                        FintechCard(contentPadding = 0.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                            uiState.recurring.forEachIndexed { idx, rec ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(rec.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text("${rec.category} · Day ${rec.dayOfMonth}", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                                    }
                                    Text(
                                        text = MoneyUtils.displayMoney(rec.amount, uiState.currency, uiState.hideBalances),
                                        style = MoneyTextStyles.rowAmount,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    IconButton(onClick = { onDeleteRecurring(rec.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete bill", tint = mc.danger, modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (idx < uiState.recurring.lastIndex) FintechHairlineDivider(horizontalInset = 14.dp)
                            }
                        }
                    } else {
                        Text("No recurring bills added yet.", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                    }
                }

                is MoreSheetState.AddRecurring -> {
                    AddEditRecurringSheetContent(
                        categories = uiState.categories,
                        editing = null,
                        onSave = { _, name, amt, cat, day, alreadyPaid, logHistory ->
                            onAddRecurring(name, amt, cat, day, alreadyPaid, logHistory)
                        },
                        scrollable = false,
                        onDismiss = { onNavigate(MoreSheetState.RecurringAndReminders) }
                    )
                }

                is MoreSheetState.CategorizationRules -> {
                    Text("Auto-Categorization Rules", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Automatically learned from your past edits so recurring merchants get categorized on the first tap.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    if (uiState.rules.isEmpty()) {
                        FintechCard(contentPadding = 16.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                            Text("No merchant rules learned yet. Save transactions with notes to teach the app automatically.", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                        }
                    } else {
                        FintechCard(contentPadding = 0.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                            uiState.rules.take(25).forEachIndexed { idx, rule ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(rule.keyword, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)) {
                                        Text(
                                            text = rule.categoryName,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                if (idx < minOf(uiState.rules.size, 25) - 1) FintechHairlineDivider(horizontalInset = 14.dp)
                            }
                        }
                    }
                }

                is MoreSheetState.DriveSync -> {
                    val isLinked = uiState.prefs.driveSyncUri.isNotBlank()
                    Text("Google Drive Sync", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    FintechCard(contentPadding = 16.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                        Text(
                            text = if (isLinked) uiState.prefs.driveSyncFileName.ifBlank { "Google Drive Backup" } else "Not connected",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isLinked) formatSyncTimestamp(uiState.prefs.lastDriveSyncAt) else "Connect a Drive file for automatic cloud backup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                    if (!isLinked) {
                        PrimaryActionButton("Connect Google Drive", onClick = onConnectDriveSync, modifier = Modifier.testTag("connect_drive_btn"))
                        OutlinedButton(
                            onClick = onPickDriveRestoreFile,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) { Text("Restore from Existing Drive File") }
                    } else {
                        FintechCard(contentPadding = 14.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Auto-sync changes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Switch(
                                    checked = uiState.prefs.autoDriveSync,
                                    onCheckedChange = onSetAutoDriveSync
                                )
                            }
                        }
                        PrimaryActionButton(
                            text = if (uiState.isSyncingDrive) "Syncing..." else "Sync Now",
                            onClick = onSyncDriveNow,
                            enabled = !uiState.isSyncingDrive
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { onNavigate(MoreSheetState.ConfirmDriveRestore) },
                                shape = CircleShape,
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                            ) { Text("Restore") }
                            OutlinedButton(
                                onClick = onPickDriveRestoreFile,
                                shape = CircleShape,
                                modifier = Modifier.weight(1f).heightIn(min = 46.dp)
                            ) { Text("Pick File") }
                        }
                        TextButton(
                            onClick = onDisconnectDriveSync,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Disconnect Drive", color = mc.danger, fontWeight = FontWeight.SemiBold) }
                    }
                }

                is MoreSheetState.ConfirmDriveRestore -> {
                    val fileLabel = uiState.prefs.driveSyncFileName.ifBlank { "your Google Drive backup" }
                    Text("Restore from Google Drive?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "This will replace your current device data with the snapshot stored in \"$fileLabel\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = mc.mutedText
                    )
                    PrimaryActionButton("Restore now", onClick = {
                        onNavigate(null)
                        onRestoreLinkedDrive()
                    })
                    TextButton(onClick = { onNavigate(MoreSheetState.DriveSync) }, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
                }

                is MoreSheetState.BackupAndRestore -> {
                    Text("Encrypted Backup & Restore", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Protect your financial records with a passphrase-encrypted AES-256 archive that you can store anywhere.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    PrimaryActionButton("Create Encrypted Backup", onClick = { onNavigate(MoreSheetState.CreateBackup) })
                    OutlinedButton(
                        onClick = { onNavigate(MoreSheetState.RestoreBackup) },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) { Text("Restore from Encrypted Backup", fontWeight = FontWeight.SemiBold) }
                }

                is MoreSheetState.CreateBackup -> {
                    var pass by remember { mutableStateOf("") }
                    var confirmPass by remember { mutableStateOf("") }
                    var err by remember { mutableStateOf("") }
                    Text("Backup passphrase", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Minimum 8 characters (12+ recommended). Confirm carefully so you never lock yourself out of this archive.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    MoneyTextField(
                        value = pass,
                        onValueChange = { pass = it; err = "" },
                        label = "Passphrase (minimum 8 characters)",
                        isPassword = true
                    )
                    MoneyTextField(
                        value = confirmPass,
                        onValueChange = { confirmPass = it; err = "" },
                        label = "Confirm passphrase",
                        isPassword = true
                    )
                    if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                    PrimaryActionButton("Create backup", onClick = {
                        when {
                            pass.length < 8 -> err = "Use at least 8 characters."
                            pass != confirmPass -> err = "Passphrases do not match."
                            else -> onCreateBackup(pass) { encrypted ->
                                onNavigate(null)
                                onShowExportText(
                                    "Encrypted backup. Keep the file somewhere safe.",
                                    encrypted,
                                    "expense-backup-${MoneyUtils.todayYmd()}.txt",
                                    "text/plain"
                                )
                            }
                        }
                    })
                }

                is MoreSheetState.RestoreBackup -> {
                    var payload by remember { mutableStateOf("") }
                    var pass by remember { mutableStateOf("") }
                    var err by remember { mutableStateOf("") }
                    var preview by remember { mutableStateOf<BackupPreviewSummary?>(null) }
                    val fmt = remember { SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault()) }

                    Text("Verify & restore backup", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Decrypt and preview record counts first so you can confirm the archive before overwriting local data.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    MoneyTextField(
                        value = payload,
                        onValueChange = { payload = it; err = ""; preview = null },
                        label = "Backup text (XPM1....)",
                        singleLine = false,
                        minLines = 4
                    )
                    MoneyTextField(
                        value = pass,
                        onValueChange = { pass = it; err = ""; preview = null },
                        label = "Passphrase",
                        isPassword = true
                    )
                    if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)

                    if (onVerifyBackup != null) {
                        OutlinedButton(
                            onClick = {
                                if (payload.isBlank() || pass.isBlank()) {
                                    err = "Paste backup text and enter passphrase."
                                } else {
                                    onVerifyBackup(payload.trim(), pass) { res ->
                                        res.onSuccess {
                                            preview = it
                                            err = ""
                                        }.onFailure {
                                            preview = null
                                            err = it.message ?: "Could not verify backup."
                                        }
                                    }
                                }
                            },
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Verify & Preview Backup", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    preview?.let { p ->
                        FintechCard(
                            contentPadding = 14.dp,
                            cornerRadius = 16.dp,
                            containerColor = mc.income.copy(alpha = 0.12f),
                            borderColor = mc.income.copy(alpha = 0.4f)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Archive Verified (Schema v${p.schemaVersion})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = mc.income)
                                if (p.exportedAtMillis > 0L) {
                                    Text("Exported: ${fmt.format(Date(p.exportedAtMillis))}", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                }
                                Text(
                                    text = "${p.transactionsCount} transactions · ${p.accountsCount} accounts · ${p.loansCount} loans · ${p.cardsCount} cards · ${p.insurancesCount} policies",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Restoring will replace your current local ledger with this archive.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.warning
                                )
                            }
                        }
                    }

                    PrimaryActionButton(
                        text = if (preview != null) "Confirm & Restore Backup" else "Restore Backup",
                        onClick = {
                            if (payload.isBlank() || pass.isBlank()) err = "Paste backup text and enter passphrase."
                            else onRestoreBackup(payload.trim(), pass) { onNavigate(null) }
                        }
                    )
                }

                is MoreSheetState.ImportExport -> {
                    var reportYear by remember(uiState.viewYear) { mutableIntStateOf(uiState.viewYear) }
                    var reportMonth by remember(uiState.viewMonth) { mutableIntStateOf(uiState.viewMonth) }

                    Text("Import & Export", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    FintechCard(contentPadding = 0.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                        FintechSettingsRow(
                            icon = Icons.Rounded.UploadFile,
                            title = "Import CSV Transactions",
                            subtitle = "Load entries from bank CSV files",
                            onClick = { onNavigate(null); onPickCsvFile() }
                        )
                        FintechHairlineDivider(horizontalInset = 14.dp)
                        FintechSettingsRow(
                            icon = Icons.Rounded.TableView,
                            title = "Export All as Excel (.xls)",
                            subtitle = "Spreadsheet with summary & categories",
                            iconTint = mc.income,
                            onClick = { onNavigate(null); onExportExcel() }
                        )
                        FintechHairlineDivider(horizontalInset = 14.dp)
                        FintechSettingsRow(
                            icon = Icons.Rounded.Download,
                            title = "Export All as CSV",
                            subtitle = "${uiState.transactions.size} transactions",
                            iconTint = mc.income,
                            onClick = { onNavigate(null); onExportAllCsv() }
                        )
                    }

                    FintechCard(contentPadding = 16.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                        Text("Monthly PDF Statement", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                if (reportMonth == 0) { reportMonth = 11; reportYear -= 1 } else reportMonth -= 1
                            }) { Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous month") }
                            Text(
                                text = MoneyUtils.monthLongLabel(reportYear, reportMonth),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = {
                                if (reportMonth == 11) { reportMonth = 0; reportYear += 1 } else reportMonth += 1
                            }) { Icon(Icons.Rounded.ChevronRight, contentDescription = "Next month") }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        PrimaryActionButton("Generate PDF Statement", onClick = {
                            onNavigate(null)
                            onOpenPdfReport(reportYear, reportMonth)
                        })
                    }
                }

                is MoreSheetState.SetPin -> {
                    val hasExistingPin = !uiState.prefs.pinHash.isNullOrBlank()
                    var currentPin by remember { mutableStateOf("") }
                    var pin by remember { mutableStateOf("") }
                    var confirmPin by remember { mutableStateOf("") }
                    var err by remember { mutableStateOf("") }
                    Text("App PIN Lock", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    if (hasExistingPin) {
                        MoneyTextField(
                            value = currentPin,
                            onValueChange = { currentPin = it.filter(Char::isDigit).take(8); err = "" },
                            label = "Current PIN (required to change or remove)",
                            keyboardType = KeyboardType.NumberPassword,
                            isPassword = true
                        )
                    }
                    MoneyTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(8); err = "" },
                        label = if (hasExistingPin) "New PIN, 4–8 digits (empty removes lock)" else "New PIN, 4 to 8 digits",
                        keyboardType = KeyboardType.NumberPassword,
                        isPassword = true
                    )
                    if (pin.isNotEmpty()) {
                        MoneyTextField(
                            value = confirmPin,
                            onValueChange = { confirmPin = it.filter(Char::isDigit).take(8); err = "" },
                            label = "Confirm New PIN",
                            keyboardType = KeyboardType.NumberPassword,
                            isPassword = true
                        )
                    }
                    if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                    PrimaryActionButton(if (hasExistingPin && pin.isEmpty()) "Remove PIN" else "Save PIN", onClick = {
                        if (hasExistingPin && !com.example.domain.SecurityUtils.verifyPin(currentPin, uiState.prefs.pinHash).matched) {
                            err = "Current PIN is incorrect."
                        } else if (pin.isEmpty()) {
                            onUpdatePin("")
                            onNavigate(null)
                        } else if (pin.length !in 4..8) {
                            err = "Use 4 to 8 digits."
                        } else if (pin != confirmPin) {
                            err = "New PIN and confirmation do not match."
                        } else {
                            onUpdatePin(pin)
                            onNavigate(null)
                        }
                    })
                }

                is MoreSheetState.Permissions -> {
                    Text("Permissions & Background Access", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    FintechCard(contentPadding = 0.dp, cornerRadius = 18.dp, containerColor = mc.surfacePill) {
                        FintechSettingsRow(
                            icon = Icons.Rounded.Notifications,
                            title = "Notifications",
                            subtitle = "Bill reminders & app updates",
                            badgeText = if (notificationsGranted) "Allowed" else "Off",
                            badgeColor = if (notificationsGranted) mc.income else mc.warning,
                            onClick = if (!notificationsGranted) onRequestNotificationPermission else null
                        )
                        FintechHairlineDivider(horizontalInset = 14.dp)
                        FintechSettingsRow(
                            icon = Icons.Rounded.BatteryChargingFull,
                            title = "Battery Unrestricted",
                            subtitle = "Keeps bill reminders reliable",
                            badgeText = if (batteryUnrestricted) "Unrestricted" else "Optimized",
                            badgeColor = if (batteryUnrestricted) mc.income else mc.warning,
                            onClick = onOpenBatteryOptimizationSettings
                        )
                    }
                }

                is MoreSheetState.Appearance -> {
                    Text("Appearance", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

                    // Live preview card reflecting current theme mode & palette immediately
                    FintechCard(
                        contentPadding = 16.dp,
                        cornerRadius = 20.dp,
                        containerColor = mc.cardBackground,
                        modifier = Modifier.testTag("appearance_live_preview")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "LIVE PREVIEW",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = MoneyUtils.formatMoneyExact2(48250.0, uiState.currency),
                                    style = MoneyTextStyles.kpiAmount.copy(fontSize = 22.sp),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = mc.warning.copy(alpha = if (mc.isDark) 0.16f else 0.12f)
                            ) {
                                Text(
                                    text = "Due soon",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = mc.warning,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = mc.income.copy(alpha = if (mc.isDark) 0.16f else 0.12f)
                            ) {
                                Text(
                                    text = "+${MoneyUtils.formatMoney(12000.0, uiState.currency)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = mc.income,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = mc.danger.copy(alpha = if (mc.isDark) 0.16f else 0.12f)
                            ) {
                                Text(
                                    text = "−${MoneyUtils.formatMoney(3450.0, uiState.currency)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = mc.danger,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = "Active",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Text("Theme Mode", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("auto" to "System", "dark" to "Dark", "light" to "Light").forEach { (key, label) ->
                            PillChip(
                                label = label,
                                selected = uiState.prefs.themeMode == key,
                                onClick = { onSelectThemeMode(key) },
                                modifier = Modifier.testTag("theme_mode_$key")
                            )
                        }
                    }

                    Text("Color Palette", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                    val isExplicitLight = uiState.prefs.themeMode == "light"
                    FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp, containerColor = mc.cardBackground) {
                        AppPalettes.forEachIndexed { idx, palette ->
                            val selected = uiState.prefs.paletteKey == palette.key
                            val disabledInLight = isExplicitLight && palette.forceDark
                            val subtitleText = when {
                                disabledInLight -> "Dark mode only — switch to Dark or System"
                                palette.forceDark -> "Pure black AMOLED theme"
                                palette.key == "material_you" -> "Adapts to wallpaper on Android 12+"
                                else -> null
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clickable(enabled = !disabledInLight) { onSelectPalette(palette.key) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("palette_${palette.key}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val swatchPrimary = if (mc.isDark || palette.forceDark) palette.darkAccent else palette.lightAccent
                                val swatchBg = if (mc.isDark || palette.forceDark) palette.darkCard else palette.lightBg
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(swatchBg.copy(alpha = if (disabledInLight) 0.45f else 1f))
                                        .padding(4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(CircleShape)
                                            .background(swatchPrimary.copy(alpha = if (disabledInLight) 0.45f else 1f))
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = palette.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (disabledInLight) {
                                            mc.mutedText.copy(alpha = 0.7f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                    if (subtitleText != null) {
                                        Text(
                                            text = subtitleText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mc.mutedText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (selected && !disabledInLight) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            if (idx < AppPalettes.lastIndex) FintechHairlineDivider(horizontalInset = 14.dp)
                        }
                    }
                }

                is MoreSheetState.AppUpdates -> {
                    val updateInfo = uiState.updateInfo
                    val hasUpdate = updateInfo?.hasUpdate == true
                    var showAdvanced by remember { mutableStateOf(false) }
                    val shaLabel = if (BuildConfig.APP_COMMIT_SHA.isNotBlank() && BuildConfig.APP_COMMIT_SHA != "local") {
                        " · ${BuildConfig.APP_COMMIT_SHA}"
                    } else ""

                    Text("App Version & Updates", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    FintechCard(contentPadding = 16.dp, cornerRadius = 20.dp, containerColor = mc.surfacePill) {
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})$shaLabel",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (uiState.updateStatusMsg.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = uiState.updateStatusMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (hasUpdate) MaterialTheme.colorScheme.primary else mc.mutedText
                            )
                        }
                    }
                    if (hasUpdate && updateInfo != null) {
                        PrimaryActionButton(
                            text = "Install Update v${updateInfo.versionName}",
                            onClick = {
                                onNavigate(null)
                                onOpenUpdateSheet()
                            }
                        )
                    }
                    Button(
                        onClick = {
                            if (uiState.prefs.githubRepo.isBlank()) onNavigate(MoreSheetState.EditGitHubRepo)
                            else onCheckUpdates()
                        },
                        enabled = !uiState.isCheckingUpdate,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("check_updates_btn")
                    ) {
                        Text(
                            if (uiState.isCheckingUpdate) "Checking..." else "Check Updates",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Collapsible Advanced section containing Configure Repo
                    FintechCard(contentPadding = 0.dp, cornerRadius = 20.dp, containerColor = mc.surfacePill) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showAdvanced = !showAdvanced }
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag("updates_advanced_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Advanced",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (showAdvanced) "Collapse advanced options" else "Expand advanced options",
                                tint = mc.mutedText
                            )
                        }
                        if (showAdvanced) {
                            FintechHairlineDivider(horizontalInset = 16.dp)
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = if (uiState.prefs.githubRepo.isNotBlank()) "Repository: ${uiState.prefs.githubRepo}" else "No repository configured",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = mc.mutedText
                                )
                                OutlinedButton(
                                    onClick = { onNavigate(MoreSheetState.EditGitHubRepo) },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("edit_github_repo_btn")
                                ) {
                                    Text(
                                        "Configure Repo",
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = "Updates install in-place over your current app so all transactions, cards, loans, and settings stay intact.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                }

                is MoreSheetState.EditGitHubRepo -> {
                    var repoInput by remember { mutableStateOf(uiState.prefs.githubRepo) }
                    var err by remember { mutableStateOf("") }
                    val allowedOwner = remember(uiState.prefs.githubRepo) {
                        com.example.domain.AppUpdateManager.allowedRepoOwner(uiState.prefs.githubRepo)
                    }
                    Text("GitHub Repository", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (allowedOwner.isNotBlank()) {
                            "For your security, updates are restricted to repositories owned by '$allowedOwner', and every APK's signing key and SHA-256 checksum are verified before install."
                        } else {
                            "When you push changes to your repository, GitHub Actions builds a signed APK and the app verifies its signature and checksum before installing."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    MoneyTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it; err = "" },
                        label = "Repository (username/repo-name)",
                        placeholder = if (allowedOwner.isNotBlank()) "$allowedOwner/expense-manager" else "yourname/expense-manager"
                    )
                    if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                    PrimaryActionButton("Save & Check Updates", onClick = {
                        onSaveGitHubRepo(repoInput, { err = it }, { onNavigate(MoreSheetState.AppUpdates) })
                    })
                }
            }
        }
    }
}

@Composable
private fun SheetTitleRow(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = OutfitDisplay,
                fontWeight = FontWeight.Bold
            )
        )
        if (actionLabel != null && onAction != null) {
            FilledTonalButton(
                onClick = onAction,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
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
        else -> "Synced ${MoneyUtils.formatTimestampDmyTime(epochMs)}"
    }
}
