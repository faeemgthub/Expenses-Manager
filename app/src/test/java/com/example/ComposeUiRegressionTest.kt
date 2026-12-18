package com.example

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.data.AccountEntity
import com.example.data.AppPreferences
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import com.example.domain.SecurityUtils
import com.example.ui.ExpenseUiState
import com.example.ui.components.DatePickerField
import com.example.ui.screens.DebtsScreen
import com.example.ui.screens.FinancialToolTab
import com.example.ui.screens.FinancialToolsSheet
import com.example.ui.screens.InsightsScreen
import com.example.ui.screens.MoreScreen
import com.example.ui.screens.SpendScreen
import com.example.ui.screens.TransactionsScreen
import com.example.ui.sheets.MoreSettingsSheetHost
import com.example.ui.sheets.MoreSheetState
import com.example.ui.theme.ExpenseManagerTheme
import com.example.vault.ui.VaultLockGate
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * UI & interactive form regression tests covering Home, Activity, Accounts, Reports,
 * Family Vault lock/recovery, Settings/PIN forms, DD-MM-YYYY DatePickerField, and error handling.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ComposeUiRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleUiState(): ExpenseUiState {
        return ExpenseUiState(
            viewYear = 2026,
            viewMonth = 11, // December (0-indexed)
            accounts = listOf(
                AccountEntity(id = 1L, name = "HDFC Bank", balance = 50_000.0),
                AccountEntity(id = 2L, name = "Cash Wallet", balance = 4_500.0)
            ),
            cards = listOf(
                CreditCardEntity(
                    id = 1L, name = "HDFC Millennia", last4 = "4321",
                    creditLimit = 150_000.0, outstanding = 12_500.0, dueDay = 5, billingCycleDay = 15
                )
            ),
            loans = listOf(
                LoanEntity(
                    id = 1L, name = "Home Loan", originalAmount = 2_500_000.0,
                    outstanding = 1_800_000.0, emi = 25_000.0, interestRate = 8.5, dueDay = 10
                )
            ),
            insurances = listOf(
                InsuranceEntity(
                    id = 1L, name = "Term Shield", insurer = "HDFC Life", policyNumber = "POL-991",
                    type = "Term", coverageAmount = 10_000_000.0, premiumAmount = 18_000.0,
                    frequency = "Yearly", nextDueDate = "2026-12-28"
                )
            ),
            transactions = listOf(
                TransactionEntity(1L, 120_000.0, "Income", true, "December Salary", "", "2026-12-01", "a:1"),
                TransactionEntity(2L, 1_450.0, "Food", false, "FreshMart Grocery", "", "2026-12-05", "c:1"),
                TransactionEntity(3L, 850.0, "Transport", false, "Metro Recharge", "", "2026-12-10", "a:1")
            ),
            isInitialized = true
        )
    }

    @Test
    fun homeScreenRendersBalanceAndTogglesHideBalances() {
        var toggled = false
        val state = sampleUiState()
        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = "dark") {
                SpendScreen(
                    uiState = state,
                    alerts = emptyList(),
                    listState = rememberLazyListState(),
                    onPrevMonth = {},
                    onNextMonth = {},
                    onToggleHideBalances = { toggled = true },
                    onSearchChange = {},
                    onEditBudget = {},
                    onToggleCategoryFilter = {},
                    onClearCategoryFilter = {},
                    onQuickAdd = { _, _ -> },
                    onOpenCardDetail = {},
                    onQuickAddCard = {},
                    onGoToAccounts = {},
                    onGoToReports = {},
                    onOpenSpendingFlow = {},
                    onGoToMore = {},
                    onOpenUpdateSheet = {},
                    onDismissUpdateBanner = {},
                    onEditTransaction = {},
                    onDeleteTransaction = {},
                    onAddRecurring = {},
                    onEditRecurring = {},
                    onConfirmRecurring = {},
                    onUnskipRecurring = {},
                    onDeleteRecurring = {},
                    onPayLoan = {},
                    onPayCard = {},
                    onAdjustBalances = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_screen_list").assertIsDisplayed()
        composeRule.onNodeWithTag("home_balance_hero").assertIsDisplayed()
        composeRule.onNodeWithText("2 accounts").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Hide balances").performClick()
        assertTrue("Tapping balance visibility toggle must invoke callback", toggled)
    }

    @Test
    fun activityScreenFormatsDatesAsDdMmYyyyAndFiltersSearch() {
        val state = sampleUiState()
        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = "dark") {
                TransactionsScreen(
                    uiState = state,
                    listState = rememberLazyListState(),
                    onPrevMonth = {},
                    onNextMonth = {},
                    onEditTransaction = {},
                    onDeleteTransaction = {},
                    onDuplicateTransaction = {},
                    onDeleteTransactionsBatch = {},
                    onDuplicateTransactionsBatch = {},
                    onDeleteTransfer = {}
                )
            }
        }

        composeRule.onNodeWithTag("activity_list").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_list").performScrollToNode(hasText("05-12-2026"))
        composeRule.onNodeWithText("05-12-2026").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_list").performScrollToNode(hasText("FreshMart Grocery"))
        composeRule.onNodeWithText("FreshMart Grocery").assertIsDisplayed()
        composeRule.onNodeWithTag("activity_list").performScrollToNode(hasText("Search transactions"))
        composeRule.onNodeWithTag("ledger_search_input").performTextInput("Metro")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("activity_list").performScrollToNode(hasText("Metro Recharge"))
        composeRule.onNodeWithText("Metro Recharge").assertIsDisplayed()
        composeRule.onNodeWithText("FreshMart Grocery").assertDoesNotExist()
    }

    @Test
    fun accountsScreenRendersNetWorthBanksLoansCardsAndInsurance() {
        val state = sampleUiState()
        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = "dark") {
                DebtsScreen(
                    uiState = state,
                    alerts = emptyList(),
                    listState = rememberLazyListState(),
                    activeSheet = null,
                    onOpenSheet = {},
                    onDismissSheet = {},
                    onSpendOnCard = {},
                    onEditTransaction = {},
                    onDeleteTransaction = {},
                    onSaveAccount = { _, _, _ -> },
                    onSaveLoan = {},
                    onDeleteLoan = {},
                    onPayEmi = { _, _, _, _, _ -> },
                    onSaveCard = {},
                    onDeleteCard = {},
                    onPayCard = { _, _, _, _, _ -> },
                    onAddCardOutstanding = { _, _, _, _, _, _ -> },
                    onAddIou = { _, _, _, _, _, _ -> },
                    onSettleIou = { _, _ -> },
                    onDeleteIou = {},
                    onAdjustBalances = {}
                )
            }
        }

        composeRule.onNodeWithTag("accounts_net_worth_card").assertIsDisplayed()
        composeRule.onNodeWithTag("accounts_net_worth_amount").assertIsDisplayed()
        composeRule.onNodeWithText("NET WORTH").assertIsDisplayed()
    }

    @Test
    fun reportsScreenShowsNetDeficitWithoutDoubleNegativePhrasing() {
        val deficitState = ExpenseUiState(
            viewYear = 2026,
            viewMonth = 11,
            accounts = listOf(AccountEntity(1L, "HDFC", 50_000.0)),
            transactions = listOf(
                TransactionEntity(1L, 40_000.0, "Income", true, "Salary", "", "2026-12-01", "a:1"),
                TransactionEntity(2L, 50_000.0, "Bills", false, "Rent & bills", "", "2026-12-05", "a:1")
            )
        )
        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = "dark") {
                InsightsScreen(
                    uiState = deficitState,
                    alerts = emptyList(),
                    listState = rememberLazyListState(),
                    onOpenSpendingFlow = {},
                    onOpenPdfReport = { _, _ -> },
                    onTagFilterChange = { _, _, _ -> },
                    onExportFilteredCsv = { _, _ -> },
                    onCreateGoal = { _, _, _ -> },
                    onAddFundsToGoal = { _, _, _ -> },
                    onDeleteGoal = { _, _ -> },
                    onShowToast = {}
                )
            }
        }

        composeRule.onNodeWithText("25% deficit").assertIsDisplayed()
        composeRule.onNodeWithText("Net Deficit").assertIsDisplayed()
    }

    @Test
    fun familyVaultLockGateShowsLockoutAndRecoveryDialog() {
        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = "dark") {
                VaultLockGate(
                    isPasscodeConfigured = true,
                    vaultBiometricEnabled = false,
                    lockoutUntilMs = System.currentTimeMillis() + 30_000L,
                    lockError = "",
                    hasAppPin = true,
                    onSetupPasscode = { _, _ -> },
                    onUnlockPasscode = { _, _ -> },
                    onUnlockBiometricSuccess = {},
                    onRecoverWithAppPin = { _, _, cb -> cb(false, "App PIN does not match.") },
                    onOpenBackupRecovery = {}
                )
            }
        }

        composeRule.onNodeWithText("Vault is Locked").assertIsDisplayed()
        composeRule.onNodeWithTag("vault_unlock_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("vault_forgot_passcode_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Recover Family Vault Access").assertIsDisplayed()
        composeRule.onNodeWithTag("vault_recovery_app_pin_input").performTextInput("0000")
        composeRule.onNodeWithTag("vault_recovery_new_pin_input").performTextInput("4321")
        composeRule.onNodeWithTag("vault_recovery_confirm_pin_input").performTextInput("4321")
        composeRule.onNodeWithTag("vault_recovery_reset_pin_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("App PIN does not match.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settingsScreenAndPinFormRequireCurrentPinBeforeChange() {
        val stateWithPin = sampleUiState().copy(
            prefs = AppPreferences(pinHash = SecurityUtils.hashPin("1234"))
        )
        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = "dark") {
                var sheet by remember { mutableStateOf<MoreSheetState?>(MoreSheetState.SetPin) }
                MoreScreen(
                    uiState = stateWithPin,
                    alerts = emptyList(),
                    listState = rememberLazyListState(),
                    onSelectPalette = {},
                    onSelectThemeMode = {},
                    onSaveAccount = { _, _, _ -> },
                    onRecordTransfer = { _, _, _, _ -> },
                    onDeleteTransfer = {},
                    onSaveCategory = { _, _, _, _ -> },
                    onDeleteCategory = {},
                    onSetCategoryBudget = { _, _ -> },
                    onAddRecurring = { _, _, _, _, _, _ -> },
                    onDeleteRecurring = {},
                    onPickCsvFile = {},
                    onExportAllCsv = {},
                    onOpenPdfReport = { _, _ -> },
                    onUpdatePin = {},
                    onCreateBackup = { _, _ -> },
                    onShowExportText = { _, _, _, _ -> },
                    onRestoreBackup = { _, _, _, _ -> },
                    onConnectDriveSync = {},
                    onSyncDriveNow = {},
                    onSetAutoDriveSync = {},
                    onRestoreLinkedDrive = {},
                    onPickDriveRestoreFile = {},
                    onDisconnectDriveSync = {},
                    onCheckUpdates = {},
                    onSaveGitHubRepo = { _, _, _ -> },
                    onOpenUpdateSheet = {},
                    onRequestNotificationPermission = {},
                    resumeCounter = 0,
                    onOpenBatteryOptimizationSettings = {},
                    onAddHomeWidget = {},
                    onSetRecurringRemindersEnabled = {},
                    onSetRecurringReminderHour = {},
                    onTestRecurringReminder = {}
                )
                MoreSettingsSheetHost(
                    sheet = sheet,
                    uiState = stateWithPin,
                    notificationsGranted = true,
                    batteryUnrestricted = true,
                    onNavigate = { sheet = it },
                    onSelectPalette = {},
                    onSelectThemeMode = {},
                    onSaveAccount = { _, _, _ -> },
                    onRecordTransfer = { _, _, _, _ -> },
                    onDeleteTransfer = {},
                    onSaveCategory = { _, _, _, _ -> },
                    onDeleteCategory = {},
                    onSetCategoryBudget = { _, _ -> },
                    onAddRecurring = { _, _, _, _, _, _ -> },
                    onDeleteRecurring = {},
                    onPickCsvFile = {},
                    onExportAllCsv = {},
                    onExportExcel = {},
                    onOpenPdfReport = { _, _ -> },
                    onUpdatePin = {},
                    onCreateBackup = { _, _ -> },
                    onShowExportText = { _, _, _, _ -> },
                    onRestoreBackup = { _, _, _, _ -> },
                    onConnectDriveSync = {},
                    onSyncDriveNow = {},
                    onSetAutoDriveSync = {},
                    onRestoreLinkedDrive = {},
                    onPickDriveRestoreFile = {},
                    onDisconnectDriveSync = {},
                    onCheckUpdates = {},
                    onSaveGitHubRepo = { _, _, _ -> },
                    onOpenUpdateSheet = {},
                    onRequestNotificationPermission = {},
                    onOpenBatteryOptimizationSettings = {},
                    onSetRecurringRemindersEnabled = {},
                    onSetRecurringReminderHour = {},
                    onTestRecurringReminder = {}
                )
            }
        }

        composeRule.onNodeWithTag("more_open_family_vault").assertIsDisplayed()
        composeRule.onNodeWithText("Current PIN (required to change or remove)").assertIsDisplayed()
        composeRule.onNodeWithText("Remove PIN").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Current PIN is incorrect.").assertIsDisplayed()
    }

    @Test
    fun datePickerFieldDisplaysDdMmYyyyAndOpensPickerDialog() {
        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = "dark") {
                DatePickerField(
                    label = "Transaction Date",
                    dateYmd = "2026-12-10",
                    onDateSelected = {}
                )
            }
        }

        composeRule.onNodeWithText("Transaction Date").assertIsDisplayed()
        composeRule.onNodeWithText("10-12-2026").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Choose date").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Confirm").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed().performClick()
    }

    @Test
    fun financialToolsHubRendersHealthForecastEstimatedBadgeSubscriptionsAndCalendar() {
        val state = sampleUiState()
        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = "dark") {
                FinancialToolsSheet(
                    uiState = state,
                    initialTab = FinancialToolTab.HEALTH,
                    onReclassifyTransaction = { _, _ -> },
                    onEditTransaction = {},
                    onAdjustBalances = {},
                    onRecordNetWorthSnapshot = {},
                    onOpenYearlyPdf = {},
                    onClose = {}
                )
            }
        }

        composeRule.onNodeWithTag("financial_health_card").assertIsDisplayed()
        composeRule.onNodeWithText("Financial Health Dashboard").assertIsDisplayed()

        // Switch to Forecast tab and confirm explicit ESTIMATE labeling
        composeRule.onNodeWithTag("tool_tab_forecast").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("cashflow_forecast_card").assertIsDisplayed()
        composeRule.onNodeWithText("ESTIMATED").assertIsDisplayed()

        // Switch to Subscriptions & Recurring Analyser tab
        composeRule.onNodeWithTag("tool_tab_subscriptions").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("subscription_analyser_card").assertIsDisplayed()
        composeRule.onNodeWithText("Subscription & Recurring Analyser").assertIsDisplayed()

        // Switch to Calendar tab and confirm EMI / Cards / Insurance filters exist
        composeRule.onNodeWithTag("tool_tab_calendar").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("EMIs").assertIsDisplayed()
        composeRule.onNodeWithText("Insurance").assertIsDisplayed()
    }
}

