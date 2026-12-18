package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.data.AccountEntity
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import com.example.ui.ExpenseUiState
import com.example.ui.screens.DebtsScreen
import com.example.ui.screens.InsightsScreen
import com.example.ui.screens.MoreScreen
import com.example.ui.screens.PinLockOverlay
import com.example.ui.screens.SpendScreen
import com.example.ui.screens.TransactionDetailAuditSheet
import com.example.ui.screens.TransactionsScreen
import com.example.ui.theme.AppPalettes
import com.example.ui.theme.DangerRedDark
import com.example.ui.theme.DangerRedLight
import com.example.ui.theme.ExpenseManagerTheme
import com.example.ui.theme.IncomeGreen
import com.example.ui.theme.IncomeGreenDeep
import com.example.ui.theme.WarningAmberDark
import com.example.ui.theme.WarningAmberLight
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.max
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiConfigLayoutAndA11yTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = fg.luminance().toDouble()
        val l2 = bg.luminance().toDouble()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun sampleState(): ExpenseUiState {
        return ExpenseUiState(
            viewYear = 2026,
            viewMonth = 11,
            accounts = listOf(
                AccountEntity(id = 1L, name = "HDFC Bank", balance = 75_000.0, accountType = "Bank"),
                AccountEntity(id = 2L, name = "Cash Wallet", balance = 5_000.0, accountType = "Cash")
            ),
            loans = listOf(
                LoanEntity(
                    id = 1L, name = "Home Loan", originalAmount = 2_500_000.0,
                    outstanding = 1_800_000.0, emi = 25_000.0, interestRate = 8.5, dueDay = 5
                )
            ),
            cards = listOf(
                CreditCardEntity(
                    id = 1L, name = "Millennia", last4 = "4321",
                    creditLimit = 150_000.0, outstanding = 12_000.0, dueDay = 8, billingCycleDay = 15
                )
            ),
            insurances = listOf(
                InsuranceEntity(
                    id = 1L, name = "Health Shield", insurer = "HDFC Ergo", policyNumber = "H-123",
                    type = "Health", coverageAmount = 1_000_000.0, premiumAmount = 15_000.0,
                    frequency = "Yearly", nextDueDate = "2026-12-28"
                )
            ),
            transactions = listOf(
                TransactionEntity(1L, 120_000.0, "Income", true, "Salary", "", "2026-12-01", "a:1"),
                TransactionEntity(
                    2L, 25_000.0, "Bills", false, "Home Loan EMI",
                    "txkind:emi,loan:1,intsrc:statement", "2026-12-05", "a:1",
                    principalPart = 15_000.0, interestPart = 10_000.0
                ),
                TransactionEntity(3L, 2_400.0, "Food", false, "Grocery Mart", "", "2026-12-10", "c:1")
            ),
            isInitialized = true
        )
    }

    private fun collectAllNodes(node: SemanticsNode, out: MutableList<SemanticsNode>) {
        out += node
        node.children.forEach { child -> collectAllNodes(child, out) }
    }

    private fun assertAccessibilityAndVisibleBounds(minTouchTargetDp: Float = 48f) {
        composeRule.waitForIdle()
        val root = composeRule.onRoot().fetchSemanticsNode()
        val all = mutableListOf<SemanticsNode>()
        collectAllNodes(root, all)
        val density = composeRule.density.density
        val minPx = (minTouchTargetDp - 0.5f) * density

        all.forEach { node ->
            if (!node.layoutInfo.isPlaced) return@forEach
            val bounds = node.boundsInRoot
            val measuredSize = node.size
            val hasText = !node.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty()
            val isButton = node.config.getOrNull(SemanticsProperties.Role) == Role.Button
            val hasClick = node.config.getOrNull(SemanticsActions.OnClick) != null
            val tag = node.config.getOrNull(SemanticsProperties.TestTag)
            val txt = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
            val cd = node.config.getOrNull(SemanticsProperties.ContentDescription)

            if (isButton && hasClick) {
                assertTrue(
                    "Interactive button (tag=$tag, text=$txt, cd=$cd) measured 0x0: $measuredSize",
                    measuredSize.width > 0 && measuredSize.height > 0
                )
                // Skip off-viewport LazyColumn prefetch items (not placed into viewport coordinates)
                if (!bounds.isEmpty) {
                    assertTrue(
                        "Button (tag=$tag, text=$txt, cd=$cd) touch target smaller than ${minTouchTargetDp}dp (${bounds.width / density}dp x ${bounds.height / density}dp)",
                        bounds.width >= minPx || bounds.height >= minPx
                    )
                }
                assertTrue(
                    "Button (tag=$tag) with no visible text must expose TalkBack contentDescription",
                    hasText || (!cd.isNullOrEmpty() && cd.any { it.isNotBlank() })
                )
            }
        }
    }

    @Test
    fun allPalettesMeetWcagAaTextAndAccentContrastInLightAndDarkModes() {
        AppPalettes.forEach { palette ->
            if (!palette.forceDark) {
                assertTrue(
                    "${palette.key} lightText on lightBg below 4.5:1",
                    contrastRatio(palette.lightText, palette.lightBg) >= 4.5
                )
                assertTrue(
                    "${palette.key} lightText on lightCard below 4.5:1",
                    contrastRatio(palette.lightText, palette.lightCard) >= 4.5
                )
                assertTrue(
                    "${palette.key} lightMuted on lightBg below 4.5:1",
                    contrastRatio(palette.lightMuted, palette.lightBg) >= 4.5
                )
                assertTrue(
                    "${palette.key} lightMuted on lightCard below 4.5:1",
                    contrastRatio(palette.lightMuted, palette.lightCard) >= 4.5
                )
                assertTrue(
                    "${palette.key} lightMuted on lightSurfaceVariant below 4.5:1",
                    contrastRatio(palette.lightMuted, palette.lightSurfaceVariant) >= 4.5
                )
                assertTrue(
                    "${palette.key} lightAccent on lightCard below 4.5:1",
                    contrastRatio(palette.lightAccent, palette.lightCard) >= 4.5
                )
                assertTrue(
                    "${palette.key} light Semantic colors below 4.5:1",
                    contrastRatio(IncomeGreenDeep, palette.lightCard) >= 4.5 &&
                        contrastRatio(WarningAmberLight, palette.lightCard) >= 4.5 &&
                        contrastRatio(DangerRedLight, palette.lightCard) >= 4.5
                )
            }

            assertTrue(
                "${palette.key} darkText on darkBg below 4.5:1",
                contrastRatio(palette.darkText, palette.darkBg) >= 4.5
            )
            assertTrue(
                "${palette.key} darkText on darkCard below 4.5:1",
                contrastRatio(palette.darkText, palette.darkCard) >= 4.5
            )
            assertTrue(
                "${palette.key} darkMuted on darkBg below 4.5:1",
                contrastRatio(palette.darkMuted, palette.darkBg) >= 4.5
            )
            assertTrue(
                "${palette.key} darkMuted on darkCard below 4.5:1",
                contrastRatio(palette.darkMuted, palette.darkCard) >= 4.5
            )
            assertTrue(
                "${palette.key} darkMuted on darkSurfaceVariant below 4.5:1",
                contrastRatio(palette.darkMuted, palette.darkSurfaceVariant) >= 4.5
            )
            assertTrue(
                "${palette.key} darkAccent on darkCard below 4.5:1",
                contrastRatio(palette.darkAccent, palette.darkCard) >= 4.5
            )
            assertTrue(
                "${palette.key} dark Semantic colors below 4.5:1",
                contrastRatio(IncomeGreen, palette.darkCard) >= 4.5 &&
                    contrastRatio(WarningAmberDark, palette.darkCard) >= 4.5 &&
                    contrastRatio(DangerRedDark, palette.darkCard) >= 4.5
            )
        }
    }

    @Test
    fun homeScreenRendersWithoutClippingAcrossWidthsThemesAndFontScales() {
        val state = sampleState()
        val widths = listOf(360.dp, 411.dp, 600.dp)
        val fontScales = listOf(1.0f, 1.3f, 2.0f)

        var currentWidth by mutableStateOf(360.dp)
        var currentFontScale by mutableFloatStateOf(1.0f)
        var currentThemeMode by mutableStateOf("dark")

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = currentFontScale)
            ) {
                ExpenseManagerTheme(paletteKey = "espresso", themeMode = currentThemeMode) {
                    Box(modifier = Modifier.width(currentWidth).height(820.dp)) {
                        SpendScreen(
                            uiState = state,
                            alerts = emptyList(),
                            listState = rememberLazyListState(),
                            onPrevMonth = {},
                            onNextMonth = {},
                            onToggleHideBalances = {},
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
            }
        }

        widths.forEach { screenW ->
            fontScales.forEach { scale ->
                currentWidth = screenW
                currentFontScale = scale
                currentThemeMode = if (scale > 1.2f) "light" else "dark"
                composeRule.waitForIdle()
                composeRule.onNodeWithTag("home_screen_list").assertIsDisplayed()
                composeRule.onNodeWithTag("home_balance_hero").assertIsDisplayed()
                assertAccessibilityAndVisibleBounds()
            }
        }
    }

    @Test
    @Config(qualifiers = "hi-w360dp-h800dp", fontScale = 2.0f)
    fun hindiHome200PercentFontScale360dpRendersAndMeetsA11y() {
        val state = sampleState()
        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = "light") {
                SpendScreen(
                    uiState = state,
                    alerts = emptyList(),
                    listState = rememberLazyListState(),
                    onPrevMonth = {},
                    onNextMonth = {},
                    onToggleHideBalances = {},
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
        composeRule.onNodeWithText("उपलब्ध शेष").assertIsDisplayed()
        assertAccessibilityAndVisibleBounds()
    }

    @Test
    @Config(qualifiers = "hi-w360dp-h800dp", fontScale = 2.0f)
    fun hindiActivityAndDetail200PercentFontScale360dpRendersAndMeetsA11y() {
        val state = sampleState()
        var showDetail by mutableStateOf(false)
        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = "dark") {
                if (!showDetail) {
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
                } else {
                    TransactionDetailAuditSheet(
                        tx = state.transactions[1],
                        uiState = state,
                        onReclassify = {},
                        onConfirmAutoClassification = {},
                        onChangeClassification = {},
                        onLinkLoan = {},
                        onLinkCard = {},
                        onEdit = {},
                        onDuplicate = {},
                        onDelete = {},
                        onClose = {}
                    )
                }
            }
        }
        composeRule.onNodeWithText("गतिविधि").assertIsDisplayed()
        assertAccessibilityAndVisibleBounds()

        showDetail = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("यह कैसे गिना जाता है").assertIsDisplayed()
        composeRule.onNodeWithText("ऋण चुकाया").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "hi-w411dp-h891dp", fontScale = 1.3f)
    fun hindiAccountsReportsMoreAndPinRenderAndMeetA11y() {
        val state = sampleState()
        var page by mutableStateOf(0)
        composeRule.setContent {
            ExpenseManagerTheme(paletteKey = "espresso", themeMode = if (page % 2 == 0) "dark" else "light") {
                when (page) {
                    0 -> DebtsScreen(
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
                    1 -> InsightsScreen(
                        uiState = state,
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
                    2 -> MoreScreen(
                        uiState = state,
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
                    3 -> PinLockOverlay(errorText = "", onUnlock = {})
                    else -> com.example.ui.sheets.PrivacyPolicySheetContent()
                }
            }
        }

        composeRule.onNodeWithText("खाते").assertIsDisplayed()
        assertAccessibilityAndVisibleBounds()

        page = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithText("रिपोर्ट").assertIsDisplayed()
        assertAccessibilityAndVisibleBounds()

        page = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithText("अधिक").assertIsDisplayed()
        assertAccessibilityAndVisibleBounds()

        page = 3
        composeRule.waitForIdle()
        composeRule.onNodeWithText("PIN दर्ज करें").assertIsDisplayed()

        page = 4
        composeRule.waitForIdle()
        composeRule.onNodeWithText("गोपनीयता और डेटा प्रबंधन").assertIsDisplayed()
    }
}
