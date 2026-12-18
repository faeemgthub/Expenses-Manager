package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.R
import com.example.data.BackupPreviewSummary
import com.example.data.TransferEntity
import com.example.domain.BatteryOptimizationHelper
import com.example.domain.BiometricAuthHelper
import com.example.domain.CrashLogManager
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.MoneyUtils
import com.example.ui.AlertBannerItem
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.sheets.MoreSettingsSheetHost
import com.example.ui.sheets.MoreSheetState
import com.example.ui.theme.AppPalettes
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.OutfitDisplay

/**
 * Redesigned Settings & Tools ("More") Screen.
 * Clean grouped settings containers inspired by Revolut, Monzo, and Material 3 Expressive.
 * All 100% of settings, automation, Drive sync, backups, security, and updater tools are preserved
 * inside dedicated tappable bottom sheets.
 */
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
    onSetCategoryBudgetDetailed: (String, Double, Boolean?, String?) -> Unit = { name, lim, _, _ -> onSetCategoryBudget(name, lim) },
    onApplyStarter503020Budgets: (com.example.domain.StarterBudget503020Suggestion) -> Unit = {},
    onAddRecurring: (String, Double, String, Int, Boolean, Boolean) -> Unit,
    onDeleteRecurring: (Long) -> Unit,
    onScanReceipt: () -> Unit = {},
    onPickCsvFile: () -> Unit,
    onExportAllCsv: () -> Unit,
    onExportExcel: () -> Unit = {},
    onOpenPdfReport: (Int, Int) -> Unit,
    onUpdatePin: (String) -> Unit,
    onSetBiometricEnabled: (Boolean) -> Unit = {},
    onSetFlagSecureEnabled: (Boolean) -> Unit = {},
    onSetDbEncryptionEnabled: (Boolean) -> Unit = {},
    onCreateBackup: (String, (String) -> Unit) -> Unit,
    onShowExportText: (String, String, String, String) -> Unit,
    onRestoreBackup: (String, String, com.example.data.BackupRestoreMode, () -> Unit) -> Unit,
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
    onOpenBatteryOptimizationSettings: () -> Unit,
    onAddHomeWidget: () -> Unit,
    onAddUpcomingDuesWidget: () -> Unit = {},
    onSetRecurringRemindersEnabled: (Boolean) -> Unit,
    onSetRecurringReminderHour: (Int) -> Unit,
    onTestRecurringReminder: () -> Unit,
    onSaveItemReminderConfig: (com.example.domain.ItemReminderConfig) -> Unit = {},
    onSetBudgetAlertsEnabled: (Boolean) -> Unit = {},
    onSetDailySummaryEnabled: (Boolean) -> Unit = {},
    onSetDailySummaryHour: (Int) -> Unit = {},
    onRescheduleAllReminders: () -> Unit = {},
    onSetExactAlarmPreferred: (Boolean) -> Unit = {},
    onOpenFamilyVault: () -> Unit = {},
    onOpenFinancialTools: () -> Unit = {},
    onEditTransfer: (TransferEntity) -> Unit = {},
    onVerifyBackup: ((String, String, (Result<BackupPreviewSummary>) -> Unit) -> Unit)? = null,
    onSaveImportProfile: (com.example.data.ImportProfileEntity) -> Unit = {},
    onDeleteImportProfile: (Long) -> Unit = {},
    onCommitStatementImportBatch: (
        List<com.example.domain.StatementRowCandidate>,
        String,
        String,
        String,
        String,
        Boolean,
        () -> Unit
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onUndoImportBatch: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    val biometricAvailable = remember { BiometricAuthHelper.isBiometricAvailable(context) }
    var sheet by remember { mutableStateOf<MoreSheetState?>(null) }

    val notificationsGranted = remember(resumeCounter, uiState.updateStatusMsg, uiState.isCheckingUpdate) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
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
                last == 0L -> "Back up your data with Google Drive sync or an encrypted file."
                days > 14 -> "Last backup was $days days ago. Tap Google Drive Sync to back up."
                else -> null
            }
        }
    }

    val isDriveLinked = uiState.prefs.driveSyncUri.isNotBlank()
    val hasPin = !uiState.prefs.pinHash.isNullOrBlank()
    val currentPaletteName = remember(uiState.prefs.paletteKey) {
        AppPalettes.firstOrNull { it.key == uiState.prefs.paletteKey }?.displayName ?: "Copper & Espresso"
    }
    val currentThemeModeLabel = when (uiState.prefs.themeMode) {
        "dark" -> "Dark"
        "light" -> "Light"
        else -> "System"
    }
    val hasUpdate = uiState.updateInfo?.hasUpdate == true
    val crashLogCount = remember(resumeCounter, sheet) { CrashLogManager.readEntries(context).size }
    val dataQuality = remember(uiState.transactions, uiState.accounts, uiState.loans, uiState.dismissedDuplicateKeys) {
        val raw = FinancialAnalyticsEngine.scanDataQuality(uiState.transactions, uiState.accounts, uiState.loans)
        raw.copy(duplicateGroups = raw.duplicateGroups.filter { it.key !in uiState.dismissedDuplicateKeys })
    }
    val bottomClearance = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 168.dp

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomClearance),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // ============================================================
        // HEADER
        // ============================================================
        item(key = "more_header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.more_title),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = OutfitDisplay,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        letterSpacing = (-0.5).sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Surface(
                    shape = CircleShape,
                    color = if (hasUpdate) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else mc.surfacePill,
                    modifier = Modifier.clickable { sheet = MoreSheetState.AppUpdates }
                ) {
                    Text(
                        text = if (hasUpdate) "Update v${uiState.updateInfo?.versionName}" else "v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (hasUpdate) MaterialTheme.colorScheme.primary else mc.mutedText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (backupBannerText != null) {
            item(key = "more_backup_notice") {
                FintechCard(
                    contentPadding = 14.dp,
                    cornerRadius = 18.dp,
                    containerColor = mc.warning.copy(alpha = 0.12f),
                    borderColor = mc.warning.copy(alpha = 0.35f),
                    modifier = Modifier.clickable { sheet = MoreSheetState.DriveSync }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.CloudSync, contentDescription = "Backup reminder", tint = mc.warning, modifier = Modifier.size(20.dp))
                        Text(
                            text = backupBannerText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "Open Google Drive sync", tint = mc.mutedText, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // ============================================================
        // 0. FAMILY LEGACY VAULT FLAGSHIP ENTRY
        // ============================================================
        item(key = "more_family_vault_card") {
            FintechCard(
                contentPadding = 16.dp,
                cornerRadius = 20.dp,
                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                modifier = Modifier
                    .clickable(onClick = onOpenFamilyVault)
                    .testTag("more_open_family_vault")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                    ) {
                        Icon(
                            Icons.Rounded.VerifiedUser,
                            contentDescription = stringResource(R.string.more_family_vault_title),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(10.dp).size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.more_family_vault_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.more_family_vault_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = stringResource(R.string.more_family_vault_title),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // ============================================================
        // 1. MANAGE
        // ============================================================
        item(key = "section_manage") {
            FintechGroupedSection(overline = stringResource(R.string.more_section_manage)) {
                FintechSettingsRow(
                    icon = Icons.Rounded.Category,
                    title = stringResource(R.string.more_categories_title),
                    subtitle = "${uiState.categories.size} categories configured",
                    iconTint = MaterialTheme.colorScheme.primary,
                    onClick = { sheet = MoreSheetState.Categories },
                    modifier = Modifier.testTag("more_row_categories")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.AccountBalance,
                    title = stringResource(R.string.more_accounts_title),
                    subtitle = "${uiState.accounts.size} accounts · ${uiState.transfers.size} transfers",
                    iconTint = mc.income,
                    onClick = { sheet = MoreSheetState.AccountsAndTransfers },
                    modifier = Modifier.testTag("more_row_accounts")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.EventRepeat,
                    title = stringResource(R.string.more_recurring_title),
                    subtitle = "${uiState.recurring.size} bills · ${if (uiState.prefs.recurringRemindersEnabled) "Daily ${uiState.prefs.recurringReminderHour}:00" else "Reminders off"}",
                    iconTint = mc.warning,
                    onClick = { sheet = MoreSheetState.RecurringAndReminders },
                    modifier = Modifier.testTag("more_row_recurring")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = stringResource(R.string.more_reminders_health_title),
                    subtitle = stringResource(R.string.more_reminders_health_subtitle),
                    iconTint = if (notificationsGranted && batteryUnrestricted) mc.income else mc.warning,
                    badgeText = if (notificationsGranted && batteryUnrestricted) "Ready" else "Check",
                    badgeColor = if (notificationsGranted && batteryUnrestricted) mc.income else mc.warning,
                    onClick = { sheet = MoreSheetState.RemindersHealth },
                    modifier = Modifier.testTag("more_row_reminders_health")
                )
            }
        }

        // ============================================================
        // 2. SMART TOOLS
        // ============================================================
        item(key = "section_automation") {
            FintechGroupedSection(overline = stringResource(R.string.more_section_smart_tools)) {
                FintechSettingsRow(
                    icon = Icons.Rounded.HealthAndSafety,
                    title = stringResource(R.string.more_planning_tools_title),
                    subtitle = stringResource(R.string.more_planning_tools_subtitle),
                    iconTint = if (dataQuality.totalIssues > 0) mc.warning else mc.income,
                    badgeText = if (dataQuality.totalIssues > 0) "${dataQuality.totalIssues} review" else "Clean",
                    badgeColor = if (dataQuality.totalIssues > 0) mc.warning else mc.income,
                    onClick = onOpenFinancialTools,
                    modifier = Modifier.testTag("more_row_financial_tools")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.HelpOutline,
                    title = stringResource(R.string.how_numbers_calculated),
                    subtitle = stringResource(R.string.more_how_calc_subtitle),
                    iconTint = MaterialTheme.colorScheme.primary,
                    onClick = { sheet = MoreSheetState.HowNumbersCalculated },
                    modifier = Modifier.testTag("more_row_how_calculated")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.DocumentScanner,
                    title = stringResource(R.string.more_ocr_title),
                    subtitle = stringResource(R.string.more_ocr_subtitle),
                    iconTint = mc.income,
                    onClick = onScanReceipt,
                    modifier = Modifier.testTag("more_row_ocr")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = stringResource(R.string.more_rules_title),
                    subtitle = "${uiState.rules.size} merchant rules learned",
                    iconTint = mc.warning,
                    onClick = { sheet = MoreSheetState.CategorizationRules },
                    modifier = Modifier.testTag("more_row_rules")
                )
            }
        }

        // ============================================================
        // 3. DATA
        // ============================================================
        item(key = "section_data") {
            FintechGroupedSection(overline = stringResource(R.string.more_section_data)) {
                FintechSettingsRow(
                    icon = if (isDriveLinked) Icons.Rounded.CloudDone else Icons.Rounded.CloudUpload,
                    title = stringResource(R.string.more_drive_title),
                    subtitle = if (isDriveLinked) uiState.prefs.driveSyncFileName.ifBlank { "Connected" } else "Automatic cloud backup",
                    iconTint = if (isDriveLinked) mc.income else MaterialTheme.colorScheme.primary,
                    badgeText = if (isDriveLinked) "Linked" else "Off",
                    badgeColor = if (isDriveLinked) mc.income else mc.mutedText,
                    onClick = { sheet = MoreSheetState.DriveSync },
                    modifier = Modifier.testTag("more_row_drive")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.EnhancedEncryption,
                    title = stringResource(R.string.more_backup_title),
                    subtitle = stringResource(R.string.more_backup_subtitle),
                    iconTint = MaterialTheme.colorScheme.primary,
                    onClick = { sheet = MoreSheetState.BackupAndRestore },
                    modifier = Modifier.testTag("more_row_backup")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.ImportExport,
                    title = stringResource(R.string.more_import_export_title),
                    subtitle = stringResource(R.string.more_import_export_subtitle),
                    iconTint = mc.income,
                    onClick = { sheet = MoreSheetState.ImportExport },
                    modifier = Modifier.testTag("more_row_export")
                )
            }
        }

        // ============================================================
        // 4. SECURITY
        // ============================================================
        item(key = "section_security") {
            FintechGroupedSection(overline = stringResource(R.string.more_section_security)) {
                FintechSettingsRow(
                    icon = Icons.Rounded.Fingerprint,
                    title = stringResource(R.string.more_biometric_title),
                    subtitle = when {
                        !biometricAvailable -> "Not available on this device"
                        !hasPin -> "Set an App PIN first"
                        else -> "Unlock with fingerprint or face"
                    },
                    iconTint = MaterialTheme.colorScheme.primary,
                    showChevron = false,
                    trailingContent = {
                        Switch(
                            checked = uiState.prefs.biometricEnabled && hasPin,
                            enabled = biometricAvailable && hasPin,
                            onCheckedChange = onSetBiometricEnabled,
                            modifier = Modifier.testTag("toggle_biometric_lock")
                        )
                    }
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.Pin,
                    title = stringResource(R.string.more_pin_title),
                    subtitle = if (hasPin) "4–8 digit PIN active" else "Protect app with a PIN",
                    iconTint = if (hasPin) mc.income else MaterialTheme.colorScheme.primary,
                    badgeText = if (hasPin) "On" else "Off",
                    badgeColor = if (hasPin) mc.income else mc.mutedText,
                    onClick = { sheet = MoreSheetState.SetPin },
                    modifier = Modifier.testTag("more_row_pin")
                )
                FintechHairlineDivider()
                val flagSecureActive = uiState.prefs.isFlagSecureActive()
                FintechSettingsRow(
                    icon = Icons.Rounded.EnhancedEncryption,
                    title = stringResource(R.string.more_flag_secure_title),
                    subtitle = when {
                        flagSecureActive && hasPin -> "FLAG_SECURE active (on by default with PIN)"
                        flagSecureActive -> "FLAG_SECURE blocks screenshots & screen recordings"
                        else -> "Prevent screenshots, screen recordings & app-switcher previews"
                    },
                    iconTint = if (flagSecureActive) mc.income else mc.mutedText,
                    showChevron = false,
                    trailingContent = {
                        Switch(
                            checked = flagSecureActive,
                            onCheckedChange = onSetFlagSecureEnabled,
                            modifier = Modifier.testTag("toggle_flag_secure")
                        )
                    }
                )
                FintechHairlineDivider()
                val dbSealed = uiState.prefs.dbEncryptionEnabled
                FintechSettingsRow(
                    icon = Icons.Rounded.Lock,
                    title = stringResource(R.string.more_db_encryption_title),
                    subtitle = if (dbSealed && uiState.prefs.lastDbSealedAtMs > 0L)
                        "Keystore AES-256-GCM sealed copy · Last updated ${MoneyUtils.formatTimestampDmyTime(uiState.prefs.lastDbSealedAtMs)}"
                    else if (dbSealed)
                        "Keystore AES-256-GCM sealed ledger copy active"
                    else
                        "Maintain an Android Keystore AES-256-GCM sealed ledger copy with rollback safety",
                    iconTint = if (dbSealed) mc.income else mc.mutedText,
                    showChevron = false,
                    trailingContent = {
                        Switch(
                            checked = dbSealed,
                            onCheckedChange = onSetDbEncryptionEnabled,
                            modifier = Modifier.testTag("toggle_db_encryption")
                        )
                    }
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.AdminPanelSettings,
                    title = stringResource(R.string.more_permissions_title),
                    subtitle = "Notifications & battery status",
                    iconTint = mc.warning,
                    onClick = { sheet = MoreSheetState.Permissions },
                    modifier = Modifier.testTag("more_row_permissions")
                )
            }
        }

        // ============================================================
        // 5. APPEARANCE
        // ============================================================
        item(key = "section_appearance") {
            FintechGroupedSection(overline = stringResource(R.string.more_section_appearance)) {
                FintechSettingsRow(
                    icon = Icons.Rounded.Palette,
                    title = stringResource(R.string.more_appearance_title),
                    subtitle = "Switch between dark, light, or system theme and accent palette",
                    valueText = "$currentThemeModeLabel · $currentPaletteName",
                    iconTint = MaterialTheme.colorScheme.primary,
                    onClick = { sheet = MoreSheetState.Appearance },
                    modifier = Modifier.testTag("more_row_theme")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.Widgets,
                    title = stringResource(R.string.more_widget_overview_title),
                    subtitle = stringResource(R.string.more_widget_overview_subtitle),
                    iconTint = mc.income,
                    onClick = onAddHomeWidget,
                    modifier = Modifier.testTag("more_row_widget")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.EventNote,
                    title = stringResource(R.string.more_widget_dues_title),
                    subtitle = stringResource(R.string.more_widget_dues_subtitle),
                    iconTint = mc.warning,
                    onClick = onAddUpcomingDuesWidget,
                    modifier = Modifier.testTag("more_row_dues_widget")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.Translate,
                    title = stringResource(R.string.more_language_title),
                    subtitle = stringResource(R.string.more_language_subtitle),
                    iconTint = MaterialTheme.colorScheme.primary,
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val intent = android.content.Intent(
                                android.provider.Settings.ACTION_APP_LOCALE_SETTINGS,
                                android.net.Uri.fromParts("package", context.packageName, null)
                            )
                            runCatching { context.startActivity(intent) }
                        }
                    },
                    modifier = Modifier.testTag("more_row_language")
                )
            }
        }

        // ============================================================
        // 6. ABOUT
        // ============================================================
        item(key = "section_about") {
            FintechGroupedSection(overline = stringResource(R.string.more_section_about)) {
                FintechSettingsRow(
                    icon = if (hasUpdate) Icons.Rounded.SystemUpdate else Icons.Rounded.Verified,
                    title = stringResource(R.string.more_updates_title),
                    subtitle = if (uiState.prefs.githubRepo.isNotBlank()) "GitHub: ${uiState.prefs.githubRepo}" else "Build ${BuildConfig.VERSION_CODE}",
                    iconTint = if (hasUpdate) MaterialTheme.colorScheme.primary else mc.income,
                    badgeText = if (hasUpdate) "Update" else "v${BuildConfig.VERSION_NAME}",
                    badgeColor = if (hasUpdate) MaterialTheme.colorScheme.primary else mc.income,
                    onClick = { sheet = MoreSheetState.AppUpdates },
                    modifier = Modifier.testTag("more_row_updates")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.NewReleases,
                    title = stringResource(R.string.more_release_notes_title),
                    subtitle = "Version highlights, build info, and signing fingerprint",
                    iconTint = MaterialTheme.colorScheme.primary,
                    onClick = { sheet = MoreSheetState.ReleaseNotes },
                    modifier = Modifier.testTag("more_row_release_notes")
                )
                FintechHairlineDivider()
                FintechSettingsRow(
                    icon = Icons.Rounded.BugReport,
                    title = stringResource(R.string.more_crash_logs_title),
                    subtitle = "Offline sanitized crash history with sensitive data redacted",
                    iconTint = if (crashLogCount > 0) mc.warning else mc.income,
                    badgeText = if (crashLogCount > 0) "$crashLogCount logged" else "Clean",
                    badgeColor = if (crashLogCount > 0) mc.warning else mc.income,
                    onClick = { sheet = MoreSheetState.CrashLogs },
                    modifier = Modifier.testTag("more_row_crash_logs")
                )
                FintechHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { sheet = MoreSheetState.PrivacyPolicy }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("more_privacy_telemetry_notice"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = stringResource(R.string.more_privacy_title),
                        tint = mc.mutedText,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.more_privacy_title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.more_privacy_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = stringResource(R.string.more_privacy_title),
                        tint = mc.mutedText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    MoreSettingsSheetHost(
        sheet = sheet,
        uiState = uiState,
        notificationsGranted = notificationsGranted,
        batteryUnrestricted = batteryUnrestricted,
        onNavigate = { sheet = it },
        onSelectPalette = onSelectPalette,
        onSelectThemeMode = onSelectThemeMode,
        onSaveAccount = onSaveAccount,
        onRecordTransfer = onRecordTransfer,
        onEditTransfer = onEditTransfer,
        onDeleteTransfer = onDeleteTransfer,
        onSaveCategory = onSaveCategory,
        onDeleteCategory = onDeleteCategory,
        onSetCategoryBudget = onSetCategoryBudget,
        onSetCategoryBudgetDetailed = onSetCategoryBudgetDetailed,
        onApplyStarter503020Budgets = onApplyStarter503020Budgets,
        onAddRecurring = onAddRecurring,
        onDeleteRecurring = onDeleteRecurring,
        onPickCsvFile = onPickCsvFile,
        onExportAllCsv = onExportAllCsv,
        onExportExcel = onExportExcel,
        onOpenPdfReport = onOpenPdfReport,
        onUpdatePin = onUpdatePin,
        onCreateBackup = onCreateBackup,
        onShowExportText = onShowExportText,
        onVerifyBackup = onVerifyBackup,
        onRestoreBackup = onRestoreBackup,
        onConnectDriveSync = onConnectDriveSync,
        onSyncDriveNow = onSyncDriveNow,
        onSetAutoDriveSync = onSetAutoDriveSync,
        onRestoreLinkedDrive = onRestoreLinkedDrive,
        onPickDriveRestoreFile = onPickDriveRestoreFile,
        onDisconnectDriveSync = onDisconnectDriveSync,
        onCheckUpdates = onCheckUpdates,
        onSaveGitHubRepo = onSaveGitHubRepo,
        onOpenUpdateSheet = onOpenUpdateSheet,
        onRequestNotificationPermission = onRequestNotificationPermission,
        onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
        onSetRecurringRemindersEnabled = onSetRecurringRemindersEnabled,
        onSetRecurringReminderHour = onSetRecurringReminderHour,
        onTestRecurringReminder = onTestRecurringReminder,
        onSaveItemReminderConfig = onSaveItemReminderConfig,
        onSetBudgetAlertsEnabled = onSetBudgetAlertsEnabled,
        onSetDailySummaryEnabled = onSetDailySummaryEnabled,
        onSetDailySummaryHour = onSetDailySummaryHour,
        onRescheduleAllReminders = onRescheduleAllReminders,
        onSetExactAlarmPreferred = onSetExactAlarmPreferred,
        onScanReceipt = onScanReceipt,
        onSaveImportProfile = onSaveImportProfile,
        onDeleteImportProfile = onDeleteImportProfile,
        onCommitStatementImportBatch = onCommitStatementImportBatch,
        onUndoImportBatch = onUndoImportBatch
    )
}
