package com.example

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.RecurringEntity
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import com.example.domain.AppUpdateManager
import com.example.domain.BatteryOptimizationHelper
import com.example.domain.CrashLogManager
import com.example.domain.FinancialReportType
import com.example.domain.MoneyUtils
import com.example.domain.PdfStatementGenerator
import com.example.domain.ReceiptOcrHelper
import com.example.domain.RecurringReminderManager
import com.example.ui.ExpenseViewModel
import com.example.ui.MainTab
import com.example.ui.UpdateInstallState
import com.example.ui.components.MoneyTextField
import com.example.ui.components.PrimaryActionButton
import com.example.ui.screens.*
import com.example.ui.sheets.AddEditRecurringSheetContent
import com.example.ui.sheets.AddEditTransactionSheetContent
import com.example.ui.sheets.AddSheetMode
import com.example.ui.sheets.AdjustBalancesSheetContent
import com.example.ui.sheets.ConfirmRecurringSheetContent
import com.example.ui.sheets.MonthlyBudgetSheetContent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ExpenseManagerTheme
import com.example.ui.theme.LocalMoneyColors
import com.example.vault.ui.FamilyVaultScreen
import com.example.vault.ui.VaultViewModel
import com.example.widget.TodaySpendWidgetProvider
import com.example.widget.UpcomingDuesWidgetProvider
import com.example.widget.WidgetRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private data class ExportPayload(
    val title: String,
    val content: String,
    val fileName: String,
    val mimeType: String
)

private data class PdfExportPromptRequest(
    val isShare: Boolean,
    val reportType: FinancialReportType,
    val startYmd: String,
    val endYmd: String,
    val year: Int,
    val month: Int
)

class MainActivity : ComponentActivity() {
    private val viewModel: ExpenseViewModel by viewModels()
    private val vaultViewModel: VaultViewModel by viewModels()
    private val pendingOpenUpdate = mutableStateOf(false)
    private val pendingQuickAddMode = mutableStateOf<String?>(null)
    private val pendingWidgetRoute = mutableStateOf<Pair<Int, String>?>(null)
    private var widgetRouteSeq = 0
    private val pendingEditTxId = mutableStateOf<Long?>(null)
    private val pendingConfirmRecurringId = mutableStateOf<Long?>(null)
    private val pendingPayLoanId = mutableStateOf<Long?>(null)
    private val pendingPayCardId = mutableStateOf<Long?>(null)
    private val pendingPayInsuranceId = mutableStateOf<Long?>(null)
    private val resumeCounter = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLogManager.install(applicationContext)
        AppUpdateManager.ensureNotificationChannel(this)
        RecurringReminderManager.ensureNotificationChannel(this)
        handleIncomingIntent(intent)
        enableEdgeToEdge()
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            ExpenseManagerTheme(
                paletteKey = uiState.prefs.paletteKey,
                themeMode = uiState.prefs.themeMode
            ) {
                val isDark = LocalMoneyColors.current.isDark
                LaunchedEffect(isDark) {
                    enableEdgeToEdge(
                        statusBarStyle = if (isDark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                        navigationBarStyle = if (isDark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    )
                }

                val flagSecureActive = uiState.prefs.isFlagSecureActive()
                LaunchedEffect(flagSecureActive) {
                    if (flagSecureActive) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }

                ExpenseManagerApp(
                    viewModel = viewModel,
                    vaultViewModel = vaultViewModel,
                    openUpdateRequested = pendingOpenUpdate.value,
                    onConsumeOpenUpdate = { pendingOpenUpdate.value = false },
                    quickAddModeFromWidget = pendingQuickAddMode.value,
                    onConsumeQuickAddMode = { pendingQuickAddMode.value = null },
                    widgetRouteRequest = pendingWidgetRoute.value,
                    onConsumeWidgetRoute = { pendingWidgetRoute.value = null },
                    editTxIdFromNotification = pendingEditTxId.value,
                    onConsumeEditTxId = { pendingEditTxId.value = null },
                    confirmRecurringIdFromNotification = pendingConfirmRecurringId.value,
                    onConsumeConfirmRecurringId = { pendingConfirmRecurringId.value = null },
                    payLoanIdFromNotification = pendingPayLoanId.value,
                    onConsumePayLoanId = { pendingPayLoanId.value = null },
                    payCardIdFromNotification = pendingPayCardId.value,
                    onConsumePayCardId = { pendingPayCardId.value = null },
                    payInsuranceIdFromNotification = pendingPayInsuranceId.value,
                    onConsumePayInsuranceId = { pendingPayInsuranceId.value = null },
                    resumeCounter = resumeCounter.intValue
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        resumeCounter.intValue += 1
        TodaySpendWidgetProvider.updateAllWidgets(this)
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackgrounded()
        vaultViewModel.onAppBackgrounded()
        TodaySpendWidgetProvider.updateAllWidgets(this)
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForegrounded()
        vaultViewModel.onAppForegrounded()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(AppUpdateManager.EXTRA_OPEN_UPDATE, false) == true) {
            pendingOpenUpdate.value = true
        }
        val widgetRoute = intent?.getStringExtra(TodaySpendWidgetProvider.EXTRA_WIDGET_ROUTE)?.takeIf { it.isNotBlank() }
        if (widgetRoute != null) {
            widgetRouteSeq += 1
            pendingWidgetRoute.value = widgetRouteSeq to widgetRoute
        } else {
            intent?.getStringExtra(TodaySpendWidgetProvider.EXTRA_QUICK_ADD_MODE)?.takeIf { it.isNotBlank() }?.let {
                pendingQuickAddMode.value = it
            }
        }
        val recConfirmId = intent?.getLongExtra(RecurringReminderManager.EXTRA_CONFIRM_RECURRING_ID, -1L) ?: -1L
        if (recConfirmId > 0L) {
            pendingConfirmRecurringId.value = recConfirmId
        }
        val payLoanId = intent?.getLongExtra(RecurringReminderManager.EXTRA_PAY_LOAN_ID, -1L) ?: -1L
        if (payLoanId > 0L) {
            pendingPayLoanId.value = payLoanId
        }
        val payCardId = intent?.getLongExtra(RecurringReminderManager.EXTRA_PAY_CARD_ID, -1L) ?: -1L
        if (payCardId > 0L) {
            pendingPayCardId.value = payCardId
        }
        val payInsuranceId = intent?.getLongExtra(RecurringReminderManager.EXTRA_PAY_INSURANCE_ID, -1L) ?: -1L
        if (payInsuranceId > 0L) {
            pendingPayInsuranceId.value = payInsuranceId
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpenseManagerApp(
    viewModel: ExpenseViewModel,
    vaultViewModel: VaultViewModel,
    openUpdateRequested: Boolean,
    onConsumeOpenUpdate: () -> Unit,
    quickAddModeFromWidget: String?,
    onConsumeQuickAddMode: () -> Unit,
    widgetRouteRequest: Pair<Int, String>?,
    onConsumeWidgetRoute: () -> Unit,
    editTxIdFromNotification: Long?,
    onConsumeEditTxId: () -> Unit,
    confirmRecurringIdFromNotification: Long?,
    onConsumeConfirmRecurringId: () -> Unit,
    payLoanIdFromNotification: Long?,
    onConsumePayLoanId: () -> Unit,
    payCardIdFromNotification: Long?,
    onConsumePayCardId: () -> Unit,
    payInsuranceIdFromNotification: Long?,
    onConsumePayInsuranceId: () -> Unit,
    resumeCounter: Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val updateInstallState by viewModel.updateInstallState.collectAsStateWithLifecycle()
    val mc = LocalMoneyColors.current

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }
    LaunchedEffect(Unit) {
        vaultViewModel.toastEvents.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }
    LaunchedEffect(Unit) {
        viewModel.deletedTxForUndo.collect { deletedTx ->
            snackbarHostState.currentSnackbarData?.dismiss()
            val label = deletedTx.note.ifBlank { deletedTx.category }
            val result = snackbarHostState.showSnackbar(
                message = "Deleted $label",
                actionLabel = "Undo",
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.undoDeleteTransaction(deletedTx)
            }
        }
    }
    LaunchedEffect(Unit) {
        viewModel.deletedBatchForUndo.collect { batch ->
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = "Deleted ${batch.size} transactions",
                actionLabel = "Undo",
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.undoDeleteTransactionsBatch(batch)
            }
        }
    }

    // Predictive Back: return to Home tab when pressing back from a secondary tab
    BackHandler(enabled = uiState.selectedTab != MainTab.SPEND) {
        viewModel.selectTab(MainTab.SPEND)
    }

    // Active sheets & overlays
    var showAddTxSheet by remember { mutableStateOf(false) }
    var editingTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var editingTransfer by remember { mutableStateOf<TransferEntity?>(null) }
    var addSheetInitialMode by remember { mutableStateOf(AddSheetMode.EXPENSE) }
    var addSheetInitialPm by remember { mutableStateOf<String?>(null) }
    var ocrAmountPrefill by remember { mutableStateOf("") }
    var ocrNotePrefill by remember { mutableStateOf("") }
    var ocrDatePrefill by remember { mutableStateOf("") }
    var ocrCategoryPrefill by remember { mutableStateOf<String?>(null) }
    var showBudgetSheet by remember { mutableStateOf(false) }
    var debtSheet by remember { mutableStateOf<DebtSheetState?>(null) }
    var exportPayload by remember { mutableStateOf<ExportPayload?>(null) }
    var pendingTextExportWrite by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var pdfReportTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var pendingPdfConfig by remember { mutableStateOf(Triple(FinancialReportType.MONTHLY_SUMMARY, "", "")) }
    var pendingPdfPassword by remember { mutableStateOf<String?>(null) }
    var pdfExportPrompt by remember { mutableStateOf<PdfExportPromptRequest?>(null) }
    var showSpendingFlow by remember { mutableStateOf(false) }
    var showFinancialTools by remember { mutableStateOf(false) }
    var financialToolsInitialTab by remember { mutableStateOf(com.example.ui.screens.FinancialToolTab.DATA_QUALITY) }
    var showHowNumbersSheet by remember { mutableStateOf(false) }
    var showFamilyVault by remember { mutableStateOf(false) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var showRecurringSheet by remember { mutableStateOf(false) }
    var editingRecurring by remember { mutableStateOf<RecurringEntity?>(null) }
    var confirmingRecurring by remember { mutableStateOf<RecurringEntity?>(null) }
    var showAdjustBalancesSheet by remember { mutableStateOf(false) }
    var openCommitmentsTrigger by remember { mutableIntStateOf(0) }
    var todayFilterTrigger by remember { mutableIntStateOf(0) }
    var focusedAccountGroup by remember { mutableStateOf<String?>(null) }
    var widgetReportFilter by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    var reportFilterSeq by remember { mutableIntStateOf(0) }

    fun clearOcrPrefills() {
        ocrAmountPrefill = ""
        ocrNotePrefill = ""
        ocrDatePrefill = ""
        ocrCategoryPrefill = null
    }

    fun triggerExportExcel() {
        val xml = MoneyUtils.exportToExcelXml(
            transactions = uiState.transactions,
            accounts = uiState.accounts,
            loans = uiState.loans,
            cards = uiState.cards,
            currency = uiState.currency
        )
        exportPayload = ExportPayload(
            title = "Excel Workbook (.xls)",
            content = xml,
            fileName = "ExpenseManager-${MoneyUtils.todayYmd()}.xls",
            mimeType = "application/vnd.ms-excel"
        )
    }

    // Zero-permission Android Photo Picker for On-Device ML Kit Receipt OCR
    val receiptPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.showToast("Scanning receipt...")
            scope.launch {
                val ocrRes = ReceiptOcrHelper.scanReceiptFromUri(context, uri, uiState.rules)
                val parsed = ocrRes.getOrNull()?.parsed
                if (parsed == null || (parsed.amount == null && parsed.merchant.isBlank())) {
                    viewModel.showToast("Could not read receipt text — enter manually")
                } else {
                    editingTx = null
                    addSheetInitialMode = AddSheetMode.EXPENSE
                    addSheetInitialPm = null
                    ocrAmountPrefill = parsed.amount?.let {
                        if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
                    } ?: ""
                    ocrNotePrefill = parsed.merchant
                    ocrDatePrefill = parsed.dateYmd
                    ocrCategoryPrefill = parsed.category
                    showAddTxSheet = true
                    val amtText = parsed.amount?.let { MoneyUtils.formatMoney(it, uiState.currency) } ?: "amount not found"
                    viewModel.showToast("Receipt scanned: $amtText")
                }
            }
        }
    }

    fun launchReceiptScanner() {
        receiptPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    // Open update sheet when user taps the update notification
    LaunchedEffect(openUpdateRequested) {
        if (openUpdateRequested) {
            showUpdateSheet = true
            if (uiState.updateInfo == null) {
                viewModel.checkForUpdates(manual = false)
            }
            onConsumeOpenUpdate()
        }
    }

    // Automatically check GitHub for updates on app launch if repo is configured
    LaunchedEffect(uiState.isInitialized, uiState.prefs.githubRepo) {
        if (uiState.isInitialized && uiState.prefs.githubRepo.isNotBlank()) {
            viewModel.checkForUpdates(manual = false)
        }
    }

    // Open Add Sheet automatically when launched from legacy widget quick-add extra
    LaunchedEffect(quickAddModeFromWidget, uiState.isInitialized) {
        if (uiState.isInitialized && !quickAddModeFromWidget.isNullOrBlank()) {
            editingTx = null
            when (quickAddModeFromWidget) {
                "INCOME" -> {
                    addSheetInitialMode = AddSheetMode.INCOME
                    addSheetInitialPm = null
                    viewModel.selectTab(MainTab.SPEND)
                    showAddTxSheet = true
                }
                "CARD" -> {
                    viewModel.selectTab(MainTab.DEBTS)
                    debtSheet = DebtSheetState.EditCard(null)
                }
                else -> {
                    addSheetInitialMode = AddSheetMode.EXPENSE
                    addSheetInitialPm = null
                    viewModel.selectTab(MainTab.SPEND)
                    showAddTxSheet = true
                }
            }
            onConsumeQuickAddMode()
        }
    }

    // Handle all Money Overview interactive widget deep-link routes
    LaunchedEffect(widgetRouteRequest, uiState.isInitialized) {
        if (uiState.isInitialized && widgetRouteRequest != null) {
            when (widgetRouteRequest.second) {
                WidgetRoute.HOME -> {
                    focusedAccountGroup = null
                    viewModel.selectTab(MainTab.SPEND)
                }
                WidgetRoute.ACCOUNTS_BANK -> {
                    focusedAccountGroup = "BANK"
                    viewModel.selectTab(MainTab.DEBTS)
                }
                WidgetRoute.ACCOUNTS_CASH -> {
                    focusedAccountGroup = "CASH"
                    viewModel.selectTab(MainTab.DEBTS)
                }
                WidgetRoute.REPORTS_INCOME -> {
                    reportFilterSeq += 1
                    widgetReportFilter = reportFilterSeq to true
                    viewModel.selectTab(MainTab.INSIGHTS)
                }
                WidgetRoute.REPORTS_EXPENSE -> {
                    reportFilterSeq += 1
                    widgetReportFilter = reportFilterSeq to false
                    viewModel.selectTab(MainTab.INSIGHTS)
                }
                WidgetRoute.COMMITMENTS -> {
                    viewModel.selectTab(MainTab.SPEND)
                    openCommitmentsTrigger += 1
                }
                WidgetRoute.TODAY_TRANSACTIONS -> {
                    viewModel.selectTab(MainTab.TRANSACTIONS)
                    todayFilterTrigger += 1
                }
                WidgetRoute.ADD_EXPENSE -> {
                    clearOcrPrefills()
                    editingTx = null
                    addSheetInitialMode = AddSheetMode.EXPENSE
                    addSheetInitialPm = null
                    viewModel.selectTab(MainTab.SPEND)
                    showAddTxSheet = true
                }
                WidgetRoute.ADD_INCOME -> {
                    clearOcrPrefills()
                    editingTx = null
                    addSheetInitialMode = AddSheetMode.INCOME
                    addSheetInitialPm = null
                    viewModel.selectTab(MainTab.SPEND)
                    showAddTxSheet = true
                }
                WidgetRoute.ADD_CARD -> {
                    focusedAccountGroup = null
                    viewModel.selectTab(MainTab.DEBTS)
                    debtSheet = DebtSheetState.EditCard(null)
                }
                WidgetRoute.BUDGET -> {
                    viewModel.selectTab(MainTab.SPEND)
                    showBudgetSheet = true
                }
                WidgetRoute.SCAN_RECEIPT -> {
                    viewModel.selectTab(MainTab.SPEND)
                    launchReceiptScanner()
                }
            }
            onConsumeWidgetRoute()
        }
    }

    // Open Edit Sheet automatically when user taps an auto-detected transaction notification
    LaunchedEffect(editTxIdFromNotification, uiState.transactions) {
        if (editTxIdFromNotification != null && uiState.transactions.isNotEmpty()) {
            val found = uiState.transactions.firstOrNull { it.id == editTxIdFromNotification }
            if (found != null) {
                editingTx = found
                addSheetInitialMode = if (found.isIncome) AddSheetMode.INCOME else AddSheetMode.EXPENSE
                addSheetInitialPm = found.paymentMode
                showAddTxSheet = true
                onConsumeEditTxId()
            }
        }
    }

    // Open Recurring Confirmation Sheet when user taps a due-date reminder notification
    LaunchedEffect(confirmRecurringIdFromNotification, uiState.recurring) {
        if (confirmRecurringIdFromNotification != null && uiState.recurring.isNotEmpty()) {
            val found = uiState.recurring.firstOrNull { it.id == confirmRecurringIdFromNotification }
            if (found != null) {
                viewModel.selectTab(MainTab.SPEND)
                confirmingRecurring = found
                onConsumeConfirmRecurringId()
            }
        }
    }

    // Open Pay EMI Sheet when user taps a Loan EMI due notification
    LaunchedEffect(payLoanIdFromNotification, uiState.loans) {
        if (payLoanIdFromNotification != null && uiState.loans.isNotEmpty()) {
            val found = uiState.loans.firstOrNull { it.id == payLoanIdFromNotification }
            if (found != null) {
                viewModel.selectTab(MainTab.DEBTS)
                debtSheet = DebtSheetState.PayEmi(found)
                onConsumePayLoanId()
            }
        }
    }

    // Open Pay Card Bill Sheet when user taps a Credit Card due notification
    LaunchedEffect(payCardIdFromNotification, uiState.cards) {
        if (payCardIdFromNotification != null && uiState.cards.isNotEmpty()) {
            val found = uiState.cards.firstOrNull { it.id == payCardIdFromNotification }
            if (found != null) {
                viewModel.selectTab(MainTab.DEBTS)
                debtSheet = DebtSheetState.PayCard(found)
                onConsumePayCardId()
            }
        }
    }

    // Open Pay Insurance Sheet when user taps an Insurance renewal notification
    LaunchedEffect(payInsuranceIdFromNotification, uiState.insurances) {
        if (payInsuranceIdFromNotification != null && uiState.insurances.isNotEmpty()) {
            val found = uiState.insurances.firstOrNull { it.id == payInsuranceIdFromNotification }
            if (found != null) {
                viewModel.selectTab(MainTab.DEBTS)
                debtSheet = DebtSheetState.PayInsurance(found)
                onConsumePayInsuranceId()
            }
        }
    }

    // Runtime notification permission launcher for Android 13+
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.showToast("Update notifications enabled")
        } else {
            viewModel.showToast("Notifications permission denied")
        }
    }

    fun requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Google Drive SAF launchers (CreateDocument to link live sync file, OpenDocument to restore any Drive backup)
    val driveConnectLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.linkDriveSyncFile(uri)
        }
    }

    val driveRestorePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.restoreFromDriveUri(uri)
        }
    }

    // SAF CSV Import Picker
    val csvPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }
                if (!text.isNullOrBlank()) {
                    viewModel.importCsvText(text)
                }
            }
        }
    }

    // SAF Create Document for Text/CSV/Encrypted Export
    val textSaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val pending = pendingTextExportWrite ?: exportPayload?.let { Triple(it.content, it.fileName, it.mimeType) }
        pendingTextExportWrite = null
        val contentToWrite = pending?.first ?: return@rememberLauncherForActivityResult
        val fileNameWritten = pending.second
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(contentToWrite.toByteArray(Charsets.UTF_8)) }
                    if (fileNameWritten.startsWith("expense")) viewModel.markBackupNow()
                    viewModel.showToast("Saved $fileNameWritten")
                } catch (_: Exception) {
                    viewModel.showToast("Could not save file")
                }
            }
        }
    }

    // SAF Create Document for PDF Save
    val pdfSaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val target = pdfReportTarget ?: return@rememberLauncherForActivityResult
        val (rType, rStart, rEnd) = pendingPdfConfig
        val pwd = pendingPdfPassword
        pendingPdfPassword = null
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openFileDescriptor(uri, "w")?.use { pfd ->
                        FileOutputStream(pfd.fileDescriptor).use { out ->
                            PdfStatementGenerator.writePdfToStream(
                                context = context,
                                state = uiState,
                                year = target.first,
                                month = target.second,
                                output = out,
                                reportType = rType,
                                customStartYmd = rStart,
                                customEndYmd = rEnd,
                                password = pwd
                            )
                        }
                    }
                    val suffix = if (!pwd.isNullOrBlank()) " (AES-256 protected)" else ""
                    viewModel.showToast("Saved ${rType.title} PDF$suffix")
                } catch (_: Exception) {
                    viewModel.showToast("Could not save PDF")
                }
            }
        }
    }

    // List states for each tab
    val spendListState = rememberLazyListState()
    val transactionsListState = rememberLazyListState()
    val debtsListState = rememberLazyListState()
    val insightsListState = rememberLazyListState()
    val vaultListState = rememberLazyListState()
    val moreListState = rememberLazyListState()

    val alerts = remember(uiState.transactions, uiState.categories, uiState.loans, uiState.cards, uiState.prefs) {
        uiState.alerts()
    }

    fun tabIcon(tab: MainTab) = when (tab) {
        MainTab.SPEND -> Icons.Rounded.Home
        MainTab.TRANSACTIONS -> Icons.Rounded.ReceiptLong
        MainTab.DEBTS -> Icons.Rounded.CreditCard
        MainTab.INSIGHTS -> Icons.Rounded.DonutLarge
        MainTab.MORE -> Icons.Rounded.Tune
    }

    @Composable
    fun tabLabel(tab: MainTab): String = when (tab) {
        MainTab.SPEND -> stringResource(R.string.tab_spend)
        MainTab.TRANSACTIONS -> stringResource(R.string.tab_activity)
        MainTab.DEBTS -> stringResource(R.string.tab_debts)
        MainTab.INSIGHTS -> stringResource(R.string.tab_insights)
        MainTab.MORE -> stringResource(R.string.tab_more)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 600.dp
            val maxContentWidth = when {
                maxWidth >= 840.dp -> 960.dp
                maxWidth >= 600.dp -> 720.dp
                else -> 600.dp
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                if (isExpanded) {
                    NavigationRail(
                        containerColor = mc.navBarBackground,
                        modifier = Modifier.statusBarsPadding().navigationBarsPadding()
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        MainTab.entries.forEach { tab ->
                            val title = tabLabel(tab)
                            NavigationRailItem(
                                selected = uiState.selectedTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(tabIcon(tab), contentDescription = title) },
                                label = { Text(title, maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    indicatorColor = mc.navIndicator,
                                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.onBackground,
                                    unselectedIconColor = mc.mutedText,
                                    unselectedTextColor = mc.mutedText
                                ),
                                modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = {
                        SnackbarHost(snackbarHostState) { data ->
                            Snackbar(
                                snackbarData = data,
                                shape = CircleShape,
                                containerColor = mc.cardBackground,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                actionColor = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    bottomBar = {
                        if (!isExpanded) {
                            Surface(
                                color = mc.navBarBackground,
                                tonalElevation = 0.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    HorizontalDivider(
                                        thickness = 0.75.dp,
                                        color = mc.dividerLine.copy(alpha = 0.65f)
                                    )
                                    NavigationBar(
                                        containerColor = Color.Transparent,
                                        tonalElevation = 0.dp,
                                        windowInsets = NavigationBarDefaults.windowInsets,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp)
                                    ) {
                                        MainTab.entries.forEach { tab ->
                                            val selected = uiState.selectedTab == tab
                                            val title = tabLabel(tab)
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { viewModel.selectTab(tab) },
                                                icon = {
                                                    Icon(
                                                        imageVector = tabIcon(tab),
                                                        contentDescription = title,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                },
                                                label = {
                                                    Text(
                                                        text = title,
                                                        fontSize = 10.sp,
                                                        maxLines = 1,
                                                        softWrap = false,
                                                        overflow = TextOverflow.Ellipsis,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                    )
                                                },
                                                colors = NavigationBarItemDefaults.colors(
                                                    indicatorColor = mc.navIndicator,
                                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                                    unselectedIconColor = mc.mutedText,
                                                    unselectedTextColor = mc.mutedText
                                                ),
                                                modifier = Modifier.testTag("tab_${tab.name.lowercase()}")
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    floatingActionButton = {
                        if (uiState.selectedTab == MainTab.SPEND || uiState.selectedTab == MainTab.TRANSACTIONS || uiState.selectedTab == MainTab.DEBTS) {
                            val fabPulse = rememberInfiniteTransition(label = "fab_pulse")
                            val pulseScale by fabPulse.animateFloat(
                                initialValue = 1.0f,
                                targetValue = 1.045f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(1800, easing = FastOutSlowInEasing),
                                    repeatMode = RepeatMode.Reverse
                                ),
                                label = "fab_scale"
                            )
                            FloatingActionButton(
                                onClick = {
                                    if (uiState.selectedTab == MainTab.DEBTS) {
                                        debtSheet = DebtSheetState.ChooseType
                                    } else {
                                        clearOcrPrefills()
                                        editingTx = null
                                        addSheetInitialMode = AddSheetMode.EXPENSE
                                        addSheetInitialPm = null
                                        showAddTxSheet = true
                                    }
                                },
                                shape = RoundedCornerShape(20.dp),
                                containerColor = mc.fabContainer,
                                contentColor = mc.fabContent,
                                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                                modifier = Modifier
                                    .size(58.dp)
                                    .graphicsLayer {
                                        scaleX = pulseScale
                                        scaleY = pulseScale
                                    }
                                    .testTag("main_fab")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.action_add),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .widthIn(max = maxContentWidth)
                                .fillMaxWidth()
                        ) {
                            // Each of the 5 fintech screens owns its own minimal top header & controls.

                            // Screen Content
                            AnimatedContent(
                                targetState = uiState.selectedTab,
                                modifier = Modifier.weight(1f),
                                label = "tab_content"
                            ) { tab ->
                                when (tab) {
                                    MainTab.SPEND -> SpendScreen(
                                        uiState = uiState,
                                        alerts = alerts,
                                        listState = spendListState,
                                        onPrevMonth = viewModel::prevMonth,
                                        onNextMonth = viewModel::nextMonth,
                                        onToggleHideBalances = viewModel::toggleHideBalances,
                                        onSearchChange = viewModel::setSearchQuery,
                                        onEditBudget = { showBudgetSheet = true },
                                        onToggleCategoryFilter = viewModel::toggleCategoryFilter,
                                        onClearCategoryFilter = viewModel::clearCategoryFilter,
                                        onQuickAdd = { mode, pmKey ->
                                            clearOcrPrefills()
                                            editingTx = null
                                            addSheetInitialMode = mode
                                            addSheetInitialPm = pmKey
                                            showAddTxSheet = true
                                        },
                                        onOpenCardDetail = { card ->
                                            viewModel.selectTab(MainTab.DEBTS)
                                            debtSheet = DebtSheetState.CardDetail(card.id)
                                        },
                                        onQuickAddCard = {
                                            viewModel.selectTab(MainTab.DEBTS)
                                            debtSheet = DebtSheetState.EditCard(null)
                                        },
                                        onGoToAccounts = { viewModel.selectTab(MainTab.DEBTS) },
                                        onGoToReports = { viewModel.selectTab(MainTab.INSIGHTS) },
                                        onOpenSpendingFlow = { showSpendingFlow = true },
                                        onGoToMore = { viewModel.selectTab(MainTab.MORE) },
                                        onOpenUpdateSheet = { showUpdateSheet = true },
                                        onDismissUpdateBanner = viewModel::dismissUpdateBanner,
                                        onEditTransaction = { tx ->
                                            clearOcrPrefills()
                                            editingTx = tx
                                            addSheetInitialMode = if (tx.isIncome) AddSheetMode.INCOME else AddSheetMode.EXPENSE
                                            addSheetInitialPm = tx.paymentMode
                                            showAddTxSheet = true
                                        },
                                        onDeleteTransaction = viewModel::deleteTransaction,
                                        onAddRecurring = {
                                            requestNotificationsIfNeeded()
                                            editingRecurring = null
                                            showRecurringSheet = true
                                        },
                                        onEditRecurring = { rec ->
                                            editingRecurring = rec
                                            showRecurringSheet = true
                                        },
                                        onConfirmRecurring = { rec ->
                                            confirmingRecurring = rec
                                        },
                                        onUnskipRecurring = viewModel::unskipRecurringForMonth,
                                        onDeleteRecurring = viewModel::deleteRecurring,
                                        onPayLoan = { loan ->
                                            viewModel.selectTab(MainTab.DEBTS)
                                            debtSheet = DebtSheetState.PayEmi(loan)
                                        },
                                        onPayCard = { card ->
                                            viewModel.selectTab(MainTab.DEBTS)
                                            debtSheet = DebtSheetState.PayCard(card)
                                        },
                                        onPayInsurance = { ins ->
                                            viewModel.selectTab(MainTab.DEBTS)
                                            debtSheet = DebtSheetState.PayInsurance(ins)
                                        },
                                        onAdjustBalances = { showAdjustBalancesSheet = true },
                                        onGoToTransactions = { viewModel.selectTab(MainTab.TRANSACTIONS) },
                                        onScanReceipt = { launchReceiptScanner() },
                                        onOpenFinancialTools = {
                                            financialToolsInitialTab = com.example.ui.screens.FinancialToolTab.DATA_QUALITY
                                            showFinancialTools = true
                                        },
                                        onOpenFinancialHealth = {
                                            financialToolsInitialTab = com.example.ui.screens.FinancialToolTab.HEALTH
                                            showFinancialTools = true
                                        },
                                        onOpenHowNumbersCalculated = { showHowNumbersSheet = true },
                                        onReclassifyTransaction = { tx, kind -> viewModel.reclassifyTransaction(tx, kind) },
                                        onConfirmAutoClassification = viewModel::confirmAutoClassification,
                                        onLinkTransactionToLoan = viewModel::linkTransactionToLoan,
                                        onLinkTransactionToCard = viewModel::linkTransactionToCard,
                                        onEnterEmiInterest = viewModel::enterEmiStatementInterest,
                                        onEstimateEmiInterest = viewModel::estimateEmiInterestFromLoan,
                                        onAddAsset = {
                                            viewModel.selectTab(MainTab.DEBTS)
                                            debtSheet = DebtSheetState.EditAsset(null)
                                        },
                                        openCommitmentsTrigger = openCommitmentsTrigger
                                    )
                                    MainTab.TRANSACTIONS -> TransactionsScreen(
                                        uiState = uiState,
                                        listState = transactionsListState,
                                        onPrevMonth = viewModel::prevMonth,
                                        onNextMonth = viewModel::nextMonth,
                                        onEditTransaction = { tx ->
                                            clearOcrPrefills()
                                            editingTx = tx
                                            addSheetInitialMode = if (tx.isIncome) AddSheetMode.INCOME else AddSheetMode.EXPENSE
                                            addSheetInitialPm = tx.paymentMode
                                            showAddTxSheet = true
                                        },
                                        onDeleteTransaction = viewModel::deleteTransaction,
                                        onDuplicateTransaction = viewModel::duplicateTransaction,
                                        onDeleteTransactionsBatch = viewModel::deleteTransactionsBatch,
                                        onDuplicateTransactionsBatch = viewModel::duplicateTransactionsBatch,
                                        onDeleteTransfer = viewModel::deleteTransfer,
                                        onReclassifyTransaction = { tx, kind -> viewModel.reclassifyTransaction(tx, kind) },
                                        onConfirmAutoClassification = viewModel::confirmAutoClassification,
                                        onLinkTransactionToLoan = viewModel::linkTransactionToLoan,
                                        onLinkTransactionToCard = viewModel::linkTransactionToCard,
                                        onEnterEmiInterest = viewModel::enterEmiStatementInterest,
                                        onEstimateEmiInterest = viewModel::estimateEmiInterestFromLoan,
                                        onClearEmiSplit = viewModel::clearEmiInterestSplit,
                                        onSaveSearchPreset = viewModel::saveSearchPreset,
                                        onDeleteSearchPreset = viewModel::deleteSearchPreset,
                                        todayFilterTrigger = todayFilterTrigger
                                    )
                                    MainTab.DEBTS -> DebtsScreen(
                                        uiState = uiState,
                                        alerts = alerts,
                                        listState = debtsListState,
                                        activeSheet = debtSheet,
                                        onOpenSheet = { debtSheet = it },
                                        onDismissSheet = { debtSheet = null },
                                        onSpendOnCard = { card ->
                                            clearOcrPrefills()
                                            editingTx = null
                                            addSheetInitialMode = AddSheetMode.EXPENSE
                                            addSheetInitialPm = "c:${card.id}"
                                            showAddTxSheet = true
                                        },
                                        onEditTransaction = { tx ->
                                            clearOcrPrefills()
                                            editingTx = tx
                                            addSheetInitialMode = if (tx.isIncome) AddSheetMode.INCOME else AddSheetMode.EXPENSE
                                            addSheetInitialPm = tx.paymentMode
                                            showAddTxSheet = true
                                        },
                                        onDeleteTransaction = viewModel::deleteTransaction,
                                        onSaveAccount = viewModel::saveAccount,
                                        onSaveLoan = viewModel::saveLoan,
                                        onDeleteLoan = viewModel::deleteLoan,
                                        onPayEmi = viewModel::payLoanEmi,
                                        onPayEmiDetailed = viewModel::payLoanEmiDetailed,
                                        onSaveCard = viewModel::saveCard,
                                        onDeleteCard = viewModel::deleteCard,
                                        onPayCard = viewModel::payCardBill,
                                        onAddCardOutstanding = viewModel::addCardOutstanding,
                                        onAddIou = viewModel::addIou,
                                        onSettleIou = viewModel::settleIou,
                                        onDeleteIou = viewModel::deleteIou,
                                        onSaveInsurance = viewModel::saveInsurance,
                                        onDeleteInsurance = viewModel::deleteInsurance,
                                        onPayInsurancePremium = viewModel::payInsurancePremium,
                                        onSaveAsset = viewModel::saveAsset,
                                        onDeleteAsset = viewModel::deleteAsset,
                                        onSaveLoanRateChange = viewModel::saveLoanRateChange,
                                        onDeleteLoanRateChange = viewModel::deleteLoanRateChange,
                                        onSaveSplitGroup = viewModel::saveSplitGroup,
                                        onDeleteSplitGroup = viewModel::deleteSplitGroup,
                                        onAddSplitExpense = viewModel::addSplitExpense,
                                        onRecordSplitSettlement = viewModel::recordSplitSettlement,
                                        onDeleteSplitExpense = viewModel::deleteSplitExpense,
                                        onExportSplitSettlementPdf = { group ->
                                            val sum = com.example.domain.SplitGroupEngine.summarizeGroup(
                                                group,
                                                uiState.splitExpenses,
                                                uiState.splitShares
                                            )
                                            val pdfFile = com.example.domain.SplitSettlementPdfGenerator.generateSettlementPdf(
                                                context = context,
                                                summary = sum,
                                                expenses = uiState.splitExpenses,
                                                shares = uiState.splitShares,
                                                currency = uiState.currency
                                            )
                                            shareBinaryFile(context, pdfFile, "application/pdf")
                                        },
                                        onAdjustBalances = { showAdjustBalancesSheet = true },
                                        onOpenHowNumbersCalculated = { showHowNumbersSheet = true },
                                        focusedAccountGroup = focusedAccountGroup,
                                        onClearAccountGroupFocus = { focusedAccountGroup = null }
                                    )
                                    MainTab.INSIGHTS -> InsightsScreen(
                                        uiState = uiState,
                                        alerts = alerts,
                                        listState = insightsListState,
                                        onPrevMonth = viewModel::prevMonth,
                                        onNextMonth = viewModel::nextMonth,
                                        onOpenSpendingFlow = { showSpendingFlow = true },
                                        onOpenPdfReport = { y, m -> pdfReportTarget = y to m },
                                        onExportExcel = { triggerExportExcel() },
                                        onExportAllCsv = {
                                            exportPayload = ExportPayload(
                                                title = "Export CSV",
                                                content = MoneyUtils.exportToCsv(uiState.transactions),
                                                fileName = "expenses-${MoneyUtils.todayYmd()}.csv",
                                                mimeType = "text/csv"
                                            )
                                        },
                                        onTagFilterChange = viewModel::setTagFilter,
                                        onExportFilteredCsv = { title, items ->
                                            exportPayload = ExportPayload(
                                                title = title,
                                                content = MoneyUtils.exportToCsv(items),
                                                fileName = "summary-${MoneyUtils.todayYmd()}.csv",
                                                mimeType = "text/csv"
                                            )
                                        },
                                        onCreateGoal = viewModel::createGoal,
                                        onAddFundsToGoal = viewModel::addFundsToGoal,
                                        onDeleteGoal = viewModel::deleteGoal,
                                        onShowToast = viewModel::showToast,
                                        onOpenFinancialTools = {
                                            financialToolsInitialTab = com.example.ui.screens.FinancialToolTab.DATA_QUALITY
                                            showFinancialTools = true
                                        },
                                        onOpenHowNumbersCalculated = { showHowNumbersSheet = true },
                                        onAddAsset = {
                                            viewModel.selectTab(MainTab.DEBTS)
                                            debtSheet = DebtSheetState.EditAsset(null)
                                        },
                                        onSetCategoryBudget = viewModel::setCategoryBudget,
                                        onApplyStarter503020Budgets = viewModel::applyStarter503020Budgets,
                                        onEditTransaction = { tx ->
                                            clearOcrPrefills()
                                            editingTx = tx
                                            addSheetInitialMode = if (tx.isIncome) AddSheetMode.INCOME else AddSheetMode.EXPENSE
                                            addSheetInitialPm = tx.paymentMode
                                            showAddTxSheet = true
                                        },
                                        onOpenYearlyPdf = { targetYear ->
                                            pendingPdfConfig = Triple(FinancialReportType.YEARLY_FINANCIAL, "$targetYear-01-01", "$targetYear-12-31")
                                            pdfReportTarget = targetYear to 0
                                        },
                                        widgetReportFilter = widgetReportFilter
                                    )
                                    MainTab.MORE -> MoreScreen(
                                        uiState = uiState,
                                        alerts = alerts,
                                        listState = moreListState,
                                        onSelectPalette = viewModel::setPalette,
                                        onSelectThemeMode = viewModel::setThemeMode,
                                        onSaveAccount = viewModel::saveAccount,
                                        onRecordTransfer = viewModel::recordTransfer,
                                        onDeleteTransfer = viewModel::deleteTransfer,
                                        onSaveCategory = viewModel::saveCategory,
                                        onDeleteCategory = viewModel::deleteCategory,
                                        onSetCategoryBudget = { name, lim -> viewModel.setCategoryBudget(name, lim) },
                                        onSetCategoryBudgetDetailed = viewModel::setCategoryBudget,
                                        onApplyStarter503020Budgets = viewModel::applyStarter503020Budgets,
                                        onAddRecurring = viewModel::addRecurring,
                                        onDeleteRecurring = viewModel::deleteRecurring,
                                        onScanReceipt = { launchReceiptScanner() },
                                        onPickCsvFile = {
                                            csvPickerLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                                        },
                                        onSaveImportProfile = viewModel::saveImportProfile,
                                        onDeleteImportProfile = viewModel::deleteImportProfile,
                                        onCommitStatementImportBatch = viewModel::commitStatementImportBatch,
                                        onUndoImportBatch = viewModel::undoImportBatch,
                                        onExportAllCsv = {
                                            exportPayload = ExportPayload(
                                                title = "Export CSV",
                                                content = MoneyUtils.exportToCsv(uiState.transactions),
                                                fileName = "expenses-${MoneyUtils.todayYmd()}.csv",
                                                mimeType = "text/csv"
                                            )
                                        },
                                        onExportExcel = { triggerExportExcel() },
                                        onOpenPdfReport = { y, m -> pdfReportTarget = y to m },
                                        onUpdatePin = viewModel::updatePin,
                                        onSetBiometricEnabled = viewModel::setBiometricEnabled,
                                        onSetFlagSecureEnabled = viewModel::setFlagSecureEnabled,
                                        onSetDbEncryptionEnabled = viewModel::setDbEncryptionEnabled,
                                        onCreateBackup = viewModel::createBackup,
                                        onShowExportText = { title, text, fn, mime ->
                                            exportPayload = ExportPayload(title, text, fn, mime)
                                        },
                                        onRestoreBackup = viewModel::restoreBackup,
                                        onConnectDriveSync = {
                                            driveConnectLauncher.launch("ExpenseManager-DriveBackup.json")
                                        },
                                        onSyncDriveNow = { viewModel.syncToDriveNow(silent = false) },
                                        onSetAutoDriveSync = viewModel::setAutoDriveSync,
                                        onRestoreLinkedDrive = viewModel::restoreFromLinkedDrive,
                                        onPickDriveRestoreFile = {
                                            driveRestorePickerLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                        },
                                        onDisconnectDriveSync = viewModel::disconnectDriveSync,
                                        onCheckUpdates = {
                                            requestNotificationsIfNeeded()
                                            viewModel.checkForUpdates(manual = true)
                                        },
                                        onSaveGitHubRepo = { raw, onErr, onDone ->
                                            requestNotificationsIfNeeded()
                                            viewModel.saveGitHubRepo(raw, onErr, onDone)
                                        },
                                        onOpenUpdateSheet = { showUpdateSheet = true },
                                        onRequestNotificationPermission = { requestNotificationsIfNeeded() },
                                        resumeCounter = resumeCounter,
                                        onOpenBatteryOptimizationSettings = {
                                            if (!BatteryOptimizationHelper.openBatteryOptimizationSettings(context)) {
                                                viewModel.showToast("Open Settings → Battery → Expense Manager → Unrestricted")
                                            }
                                        },
                                        onAddHomeWidget = {
                                            if (!TodaySpendWidgetProvider.requestPinWidget(context)) {
                                                viewModel.showToast("Long-press your home screen → Widgets → Expense Manager")
                                            }
                                        },
                                        onAddUpcomingDuesWidget = {
                                            if (!UpcomingDuesWidgetProvider.requestPinWidget(context)) {
                                                viewModel.showToast("Long-press your home screen → Widgets → Upcoming Dues")
                                            }
                                        },
                                        onSetRecurringRemindersEnabled = { enabled ->
                                            if (enabled) requestNotificationsIfNeeded()
                                            viewModel.setRecurringRemindersEnabled(enabled)
                                        },
                                        onSetRecurringReminderHour = viewModel::setRecurringReminderHour,
                                        onTestRecurringReminder = {
                                            requestNotificationsIfNeeded()
                                            viewModel.triggerTestRecurringReminder()
                                        },
                                        onSaveItemReminderConfig = { cfg ->
                                            if (cfg.enabled) requestNotificationsIfNeeded()
                                            viewModel.saveItemReminderConfig(cfg)
                                        },
                                        onSetBudgetAlertsEnabled = { enabled ->
                                            if (enabled) requestNotificationsIfNeeded()
                                            viewModel.setBudgetAlertsEnabled(enabled)
                                        },
                                        onSetDailySummaryEnabled = { enabled ->
                                            if (enabled) requestNotificationsIfNeeded()
                                            viewModel.setDailySummaryEnabled(enabled)
                                        },
                                        onSetDailySummaryHour = viewModel::setDailySummaryHour,
                                        onRescheduleAllReminders = viewModel::rescheduleAllReminders,
                                        onSetExactAlarmPreferred = viewModel::setExactAlarmPreferred,
                                        onOpenFamilyVault = { showFamilyVault = true },
                                        onOpenFinancialTools = {
                                            financialToolsInitialTab = com.example.ui.screens.FinancialToolTab.DATA_QUALITY
                                            showFinancialTools = true
                                        },
                                        onEditTransfer = { tr ->
                                            clearOcrPrefills()
                                            editingTx = null
                                            editingTransfer = tr
                                            addSheetInitialMode = AddSheetMode.TRANSFER
                                            showAddTxSheet = true
                                        },
                                        onVerifyBackup = viewModel::verifyEncryptedBackup
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Add / Edit Transaction Modal Bottom Sheet (opens expanded for fast entry)
        if (showAddTxSheet) {
            val addSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = {
                    editingTransfer = null
                    showAddTxSheet = false
                },
                sheetState = addSheetState,
                containerColor = mc.cardBackground
            ) {
                AddEditTransactionSheetContent(
                    uiState = uiState,
                    editing = editingTx,
                    editingTransfer = editingTransfer,
                    initialMode = addSheetInitialMode,
                    initialPaymentMode = addSheetInitialPm,
                    initialAmount = ocrAmountPrefill,
                    initialNote = ocrNotePrefill,
                    initialDate = ocrDatePrefill,
                    initialCategory = ocrCategoryPrefill,
                    onScanReceipt = {
                        editingTransfer = null
                        showAddTxSheet = false
                        launchReceiptScanner()
                    },
                    onSaveTransaction = viewModel::saveTransaction,
                    onQuickRepeat = viewModel::quickRepeatTransaction,
                    onDuplicateTransaction = viewModel::duplicateTransaction,
                    onDeleteTransaction = viewModel::deleteTransaction,
                    onSaveTransfer = viewModel::recordTransfer,
                    onEditTransfer = viewModel::editTransfer,
                    onSaveSplit = viewModel::saveSplit,
                    onQuickAddCard = {
                        editingTransfer = null
                        showAddTxSheet = false
                        viewModel.selectTab(MainTab.DEBTS)
                        debtSheet = DebtSheetState.EditCard(null)
                    },
                    onDismiss = {
                        clearOcrPrefills()
                        editingTransfer = null
                        showAddTxSheet = false
                    }
                )
            }
        }

        // Monthly Budget & Currency Sheet
        if (showBudgetSheet) {
            ModalBottomSheet(
                onDismissRequest = { showBudgetSheet = false },
                containerColor = mc.cardBackground
            ) {
                MonthlyBudgetSheetContent(
                    currentBudget = uiState.prefs.monthlyBudget,
                    currentCurrency = uiState.prefs.currency,
                    onSave = viewModel::saveBudgetAndCurrency,
                    onDismiss = { showBudgetSheet = false }
                )
            }
        }

        // Add / Edit Recurring Entry Sheet
        if (showRecurringSheet) {
            val recSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showRecurringSheet = false },
                sheetState = recSheetState,
                containerColor = mc.cardBackground
            ) {
                AddEditRecurringSheetContent(
                    categories = uiState.categories,
                    editing = editingRecurring,
                    onSave = { existing, name, amt, cat, day, alreadyPaid, logHistory ->
                        viewModel.saveRecurring(
                            existing = existing,
                            name = name,
                            amount = amt,
                            category = cat,
                            dayOfMonth = day,
                            alreadyPaidThisMonth = alreadyPaid,
                            logHistoryWithoutBalanceChange = logHistory
                        )
                    },
                    onDelete = viewModel::deleteRecurring,
                    onDismiss = { showRecurringSheet = false }
                )
            }
        }

        // Confirm Recurring Bill Done / Not Yet / Skip Sheet
        confirmingRecurring?.let { rec ->
            val confirmSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { confirmingRecurring = null },
                sheetState = confirmSheetState,
                containerColor = mc.cardBackground
            ) {
                ConfirmRecurringSheetContent(
                    uiState = uiState,
                    recurring = rec,
                    monthName = MoneyUtils.monthNameOnly(uiState.viewYear, uiState.viewMonth),
                    onConfirmDone = { amount, pm, dateYmd, adjustBalance ->
                        viewModel.confirmRecurringDone(rec, amount, pm, dateYmd, adjustBalance)
                    },
                    onNotYet = {
                        RecurringReminderManager.cancelNotificationFor(context, rec.id)
                        viewModel.showToast("Kept pending — we'll remind you again tomorrow")
                    },
                    onSkipMonth = {
                        viewModel.skipRecurringForMonth(rec.id)
                    },
                    onDismiss = { confirmingRecurring = null }
                )
            }
        }

        // Quick Adjust Current Bank & Cash Balances Sheet
        if (showAdjustBalancesSheet) {
            val adjSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showAdjustBalancesSheet = false },
                sheetState = adjSheetState,
                containerColor = mc.cardBackground
            ) {
                AdjustBalancesSheetContent(
                    accounts = uiState.accounts,
                    currency = uiState.currency,
                    onSaveBalances = viewModel::updateAccountBalances,
                    onAddNewAccount = {
                        viewModel.selectTab(MainTab.DEBTS)
                        debtSheet = DebtSheetState.EditAccount(null)
                    },
                    onDismiss = { showAdjustBalancesSheet = false }
                )
            }
        }

        // Export Text / CSV / Backup Sheet
        exportPayload?.let { payload ->
            val isAlreadyEncrypted = payload.content.trimStart().startsWith("XPM1.") ||
                com.example.domain.ExportEncryptionManager.isEncryptedTextExport(payload.content)
            ModalBottomSheet(
                onDismissRequest = { exportPayload = null },
                containerColor = mc.cardBackground
            ) {
                ExportTextSheetContent(
                    title = payload.title,
                    text = payload.content,
                    defaultFileName = payload.fileName,
                    alreadyEncrypted = isAlreadyEncrypted,
                    onSaveFile = { finalText, finalFileName ->
                        pendingTextExportWrite = Triple(finalText, finalFileName, payload.mimeType)
                        textSaverLauncher.launch(finalFileName.ifBlank { payload.fileName })
                    },
                    onShare = { finalText, finalFileName ->
                        if (finalFileName.startsWith("expense")) viewModel.markBackupNow()
                        val shareMime = if (finalFileName.endsWith(".txt")) "text/plain" else payload.mimeType
                        shareTextFile(context, finalText, finalFileName.ifBlank { payload.fileName }, shareMime)
                    },
                    onCopy = { finalText ->
                        if (payload.fileName.startsWith("expense")) viewModel.markBackupNow()
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(payload.fileName, finalText))
                        viewModel.showToast("Copied")
                    },
                    onClose = { exportPayload = null }
                )
            }
        }

        // Interactive Spending Flow Full-Screen Overlay
        if (showSpendingFlow) {
            SpendingFlowScreen(
                uiState = uiState,
                onClose = { showSpendingFlow = false }
            )
        }

        // Interactive Financial Planning & Data Quality Tools Hub
        if (showFinancialTools) {
            FinancialToolsSheet(
                uiState = uiState,
                initialTab = financialToolsInitialTab,
                onReclassifyTransaction = { tx, kind -> viewModel.reclassifyTransaction(tx, kind) },
                onEditTransaction = { tx ->
                    showFinancialTools = false
                    clearOcrPrefills()
                    editingTransfer = null
                    editingTx = tx
                    addSheetInitialMode = if (tx.isIncome) AddSheetMode.INCOME else AddSheetMode.EXPENSE
                    addSheetInitialPm = tx.paymentMode
                    showAddTxSheet = true
                },
                onDeleteTransaction = viewModel::deleteTransaction,
                onDismissDuplicateGroup = viewModel::dismissDuplicateGroup,
                onAdjustBalances = {
                    showFinancialTools = false
                    showAdjustBalancesSheet = true
                },
                onRecordNetWorthSnapshot = viewModel::recordNetWorthSnapshot,
                onOpenYearlyPdf = { targetYear ->
                    showFinancialTools = false
                    pendingPdfConfig = Triple(FinancialReportType.YEARLY_FINANCIAL, "$targetYear-01-01", "$targetYear-12-31")
                    pdfReportTarget = targetYear to 0
                },
                onTrackDetectedSubscription = { det ->
                    val dueDay = det.lastDateYmd.takeLast(2).toIntOrNull()?.coerceIn(1, 28) ?: 1
                    viewModel.addRecurring(
                        name = det.displayName,
                        amount = det.latestAmount,
                        category = det.category,
                        dayOfMonth = dueDay,
                        alreadyPaidThisMonth = true,
                        logHistoryWithoutBalanceChange = true
                    )
                },
                onRunHealthCheck = viewModel::runDataHealthCheckNow,
                onApplyHealthFix = viewModel::applyDataHealthFix,
                onUndoHealthFix = viewModel::undoLastDataHealthFix,
                onDismissHealthFinding = viewModel::dismissDataHealthFinding,
                onClose = { showFinancialTools = false }
            )
        }

        if (showHowNumbersSheet) {
            val howSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showHowNumbersSheet = false },
                sheetState = howSheetState,
                containerColor = LocalMoneyColors.current.cardBackground
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 32.dp)
                ) {
                    com.example.ui.sheets.HowNumbersCalculatedSheetContent(uiState = uiState)
                }
            }
        }

        // Family Legacy Vault Full-Screen Overlay (single entry point from More screen)
        if (showFamilyVault) {
            BackHandler { showFamilyVault = false }
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing),
                    contentAlignment = Alignment.TopCenter
                ) {
                    FamilyVaultScreen(
                        vaultViewModel = vaultViewModel,
                        listState = vaultListState,
                        onBack = { showFamilyVault = false },
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(max = 840.dp)
                            .fillMaxWidth()
                    )
                }
            }
        }

        // Multi-Template Financial PDF Report Full-Screen Overlay
        pdfReportTarget?.let { (ry, rm) ->
            PdfReportScreen(
                uiState = uiState,
                year = ry,
                month = rm,
                onSavePdf = {
                    pdfExportPrompt = PdfExportPromptRequest(
                        isShare = false,
                        reportType = FinancialReportType.MONTHLY_SUMMARY,
                        startYmd = "",
                        endYmd = "",
                        year = ry,
                        month = rm
                    )
                },
                onSharePdf = {
                    pdfExportPrompt = PdfExportPromptRequest(
                        isShare = true,
                        reportType = FinancialReportType.MONTHLY_SUMMARY,
                        startYmd = "",
                        endYmd = "",
                        year = ry,
                        month = rm
                    )
                },
                onPrintPdf = {
                    PdfStatementGenerator.printStatement(context, uiState, ry, rm)
                },
                onSaveConfiguredPdf = { reportType, startYmd, endYmd ->
                    pdfExportPrompt = PdfExportPromptRequest(
                        isShare = false,
                        reportType = reportType,
                        startYmd = startYmd,
                        endYmd = endYmd,
                        year = ry,
                        month = rm
                    )
                },
                onShareConfiguredPdf = { reportType, startYmd, endYmd ->
                    pdfExportPrompt = PdfExportPromptRequest(
                        isShare = true,
                        reportType = reportType,
                        startYmd = startYmd,
                        endYmd = endYmd,
                        year = ry,
                        month = rm
                    )
                },
                onPrintConfiguredPdf = { reportType, startYmd, endYmd ->
                    PdfStatementGenerator.printStatement(context, uiState, ry, rm, reportType, startYmd, endYmd)
                },
                onClose = { pdfReportTarget = null }
            )
        }

        pdfExportPrompt?.let { req ->
            var protectPdf by remember { mutableStateOf(true) }
            var pdfPwd by remember { mutableStateOf("") }
            var pdfPwdConfirm by remember { mutableStateOf("") }
            var pdfErr by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { pdfExportPrompt = null },
                title = { Text(stringResource(if (req.isShare) R.string.pdf_share_title else R.string.pdf_save_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FilterChip(
                                selected = protectPdf,
                                onClick = { protectPdf = true; pdfErr = "" },
                                label = { Text(stringResource(R.string.pdf_protect_aes)) },
                                modifier = Modifier.weight(1f).testTag("pdf_protect_aes_chip")
                            )
                            FilterChip(
                                selected = !protectPdf,
                                onClick = { protectPdf = false; pdfErr = "" },
                                label = { Text(stringResource(R.string.export_unencrypted)) },
                                modifier = Modifier.weight(1f).testTag("pdf_unencrypted_chip")
                            )
                        }
                        if (!protectPdf) {
                            Text(
                                text = stringResource(R.string.pdf_unencrypted_warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.warning
                            )
                        } else {
                            MoneyTextField(
                                value = pdfPwd,
                                onValueChange = { pdfPwd = it; pdfErr = "" },
                                label = "PDF password (8+ characters)",
                                isPassword = true
                            )
                            MoneyTextField(
                                value = pdfPwdConfirm,
                                onValueChange = { pdfPwdConfirm = it; pdfErr = "" },
                                label = "Confirm PDF password",
                                isPassword = true
                            )
                        }
                        if (pdfErr.isNotEmpty()) {
                            Text(pdfErr, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val chosenPassword: String? = if (protectPdf) {
                                val clean = pdfPwd.trim()
                                if (clean.length < com.example.domain.ExportEncryptionManager.MIN_PASSWORD_LENGTH) {
                                    pdfErr = "Password must be at least ${com.example.domain.ExportEncryptionManager.MIN_PASSWORD_LENGTH} characters."
                                    return@TextButton
                                }
                                if (clean != pdfPwdConfirm.trim()) {
                                    pdfErr = "Passwords do not match."
                                    return@TextButton
                                }
                                clean
                            } else {
                                null
                            }
                            pdfExportPrompt = null
                            if (req.isShare) {
                                scope.launch {
                                    val file = withContext(Dispatchers.IO) {
                                        PdfStatementGenerator.generatePdfFile(
                                            context = context,
                                            state = uiState,
                                            year = req.year,
                                            month = req.month,
                                            reportType = req.reportType,
                                            customStartYmd = req.startYmd,
                                            customEndYmd = req.endYmd,
                                            password = chosenPassword
                                        )
                                    }
                                    shareBinaryFile(context, file, "application/pdf")
                                }
                            } else {
                                pendingPdfConfig = Triple(req.reportType, req.startYmd, req.endYmd)
                                pendingPdfPassword = chosenPassword
                                val slug = req.reportType.name.lowercase().replace("_", "-")
                                val suffix = if (req.reportType == FinancialReportType.YEARLY_FINANCIAL) "${req.year}" else MoneyUtils.yearMonthKey(req.year, req.month)
                                pdfSaverLauncher.launch("Report-$slug-$suffix.pdf")
                            }
                        }
                    ) {
                        Text(if (req.isShare) "Share" else "Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pdfExportPrompt = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        // In-App GitHub Update Details & PackageInstaller Bottom Sheet
        if (showUpdateSheet) {
            val info = uiState.updateInfo
            val driveLinked = uiState.prefs.driveSyncUri.isNotBlank()
            val installedKeyFull = remember { AppUpdateManager.getInstalledSignatureSha256(context) }
            val installedKeyShort = remember(installedKeyFull) { AppUpdateManager.shortFingerprint(installedKeyFull) }
            val preflightSigMismatch = remember(info, installedKeyFull) {
                val remote = info?.signingSha256.orEmpty()
                remote.isNotBlank() && installedKeyFull.isNotBlank() && !remote.equals(installedKeyFull, ignoreCase = true)
            }
            val updateSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

            ModalBottomSheet(
                onDismissRequest = {
                    showUpdateSheet = false
                    if (updateInstallState !is UpdateInstallState.Downloading) {
                        viewModel.resetUpdateInstallState()
                    }
                },
                sheetState = updateSheetState,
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = "App update",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (info != null) "Update v${info.versionName} ready" else "App update",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Installed: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) · Key $installedKeyShort",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                        }
                    }

                    if (info != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = mc.surfacePill,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "What's new",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = info.releaseNotes,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val metaParts = buildList {
                                    if (info.commitSha.isNotBlank()) add("Commit ${info.commitSha}")
                                    if (info.versionCode > 0) add("Build ${info.versionCode}")
                                    if (info.signingSha256.isNotBlank()) add("Key ${AppUpdateManager.shortFingerprint(info.signingSha256)}")
                                    if (info.apkSha256.isNotBlank()) add("SHA-256 ${info.apkSha256.take(12)}…")
                                }
                                if (metaParts.isNotEmpty()) {
                                    Text(
                                        text = metaParts.joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.mutedText
                                    )
                                }
                                Text(
                                    text = "Verified before install: matching app signing key" +
                                        if (info.apkSha256.isNotBlank()) " & SHA-256 checksum." else ".",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.income
                                )
                            }
                        }
                    }

                    // Live install status / diagnostic cards
                    when (val st = updateInstallState) {
                        is UpdateInstallState.Downloading -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Downloading APK inside app...", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                        Text("${st.progressPct}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                    }
                                    LinearProgressIndicator(
                                        progress = { (st.progressPct / 100f).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
                                    )
                                }
                            }
                        }

                        is UpdateInstallState.Verifying,
                        is UpdateInstallState.Installing -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.4.dp)
                                    Text(
                                        text = if (st is UpdateInstallState.Verifying) "Verifying APK signing key & version..." else "Installing update in-place...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        is UpdateInstallState.NeedsInstallPermission -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = mc.warning.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, mc.warning.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "One-time permission needed",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = mc.warning
                                    )
                                    Text(
                                        text = "Allow Expense Manager to install updates directly (this bypasses Chrome & OnePlus browser blocks).",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { AppUpdateManager.openInstallUnknownAppsSettings(context) },
                                            shape = CircleShape,
                                            modifier = Modifier.weight(1f).testTag("allow_unknown_apps_btn")
                                        ) {
                                            Text("Allow Permission", fontWeight = FontWeight.Bold)
                                        }
                                        FilledTonalButton(
                                            onClick = { viewModel.retryInstallDownloadedApk(st.apkPath) },
                                            shape = CircleShape,
                                            modifier = Modifier.weight(1f).testTag("continue_install_btn")
                                        ) {
                                            Text("Install Now", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }

                        is UpdateInstallState.SignatureMismatch -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = mc.danger.copy(alpha = 0.13f),
                                border = BorderStroke(1.dp, mc.danger.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Signing key mismatch found!",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = mc.danger
                                    )
                                    Text(
                                        text = "Installed key: ${st.installedKey}\nNew APK key: ${st.apkKey}\n\nAndroid blocks in-place updates whenever two builds have different signing keys (this causes 'App not installed').\n\nOne-time fix:\n1. Sync your data to Google Drive.\n2. Uninstall this older build ONCE.\n3. Install the new APK — after that, every future GitHub build uses the same key and updates in-place with zero data loss.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    if (driveLinked) {
                                        FilledTonalButton(
                                            onClick = { viewModel.syncToDriveNow(silent = false) },
                                            shape = CircleShape,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Sync Google Drive Backup Now", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }

                        is UpdateInstallState.Failed -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = mc.danger.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, mc.danger.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Update blocked: ${st.title}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = mc.danger
                                    )
                                    Text(
                                        text = st.message,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    if (st.rawReason.isNotBlank()) {
                                        Text(
                                            text = "System detail: ${st.rawReason}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = mc.mutedText
                                        )
                                    }
                                    st.apkPath?.let { path ->
                                        OutlinedButton(
                                            onClick = { viewModel.openDownloadedApkWithSystemInstaller(path) },
                                            shape = CircleShape,
                                            modifier = Modifier.fillMaxWidth().testTag("fallback_system_installer_btn")
                                        ) {
                                            Text("Open APK with System Installer", fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }

                        is UpdateInstallState.Succeeded -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = mc.income.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Update installed successfully!",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = mc.income,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }

                        UpdateInstallState.Idle -> {
                            if (preflightSigMismatch && info != null) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = mc.warning.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, mc.warning.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Notice: Your installed build key ($installedKeyShort) differs from the GitHub release key (${AppUpdateManager.shortFingerprint(info.signingSha256)}). Sync to Google Drive, uninstall this old build once, and install the new APK.",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = mc.income.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, mc.income.copy(alpha = 0.3f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.VerifiedUser,
                                            contentDescription = null,
                                            tint = mc.income,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "Updates directly inside the app via Android PackageInstaller (bypasses Chrome) with zero data loss.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = "OnePlus / OxygenOS note: If 'StdSP Core' blocks updates, go to Settings → Apps → App Management → ⋮ Show system → StdSP Core → Uninstall updates (or Disable), or allow Expense Manager under 'Install unknown apps'.",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText
                    )

                    if (info != null) {
                        val busy = updateInstallState is UpdateInstallState.Downloading ||
                            updateInstallState is UpdateInstallState.Verifying ||
                            updateInstallState is UpdateInstallState.Installing
                        PrimaryActionButton(
                            text = when {
                                busy -> "Updating..."
                                driveLinked -> "Sync Drive & Install In-App"
                                else -> "Download & Install In-App"
                            },
                            enabled = !busy,
                            onClick = { viewModel.downloadAndInstallUpdate(info) },
                            modifier = Modifier.testTag("sheet_download_update_btn")
                        )
                        TextButton(
                            onClick = {
                                if (!AppUpdateManager.openUpdateInBrowser(context, info)) {
                                    viewModel.showToast("Could not open browser for update")
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("sheet_browser_fallback_btn")
                        ) {
                            Text("Download manually in browser instead", color = mc.mutedText)
                        }
                    } else {
                        PrimaryActionButton(
                            text = if (uiState.isCheckingUpdate) "Checking GitHub..." else "Check GitHub Now",
                            onClick = { viewModel.checkForUpdates(manual = true) },
                            modifier = Modifier.testTag("sheet_check_update_btn")
                        )
                    }

                    TextButton(
                        onClick = {
                            showUpdateSheet = false
                            if (updateInstallState !is UpdateInstallState.Downloading) {
                                viewModel.resetUpdateInstallState()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Close", color = mc.mutedText)
                    }
                }
            }
        }

        // Encrypted Drive Backup Passphrase Sheet (when user picks an XPM1 encrypted file from Drive)
        uiState.pendingEncryptedDrivePayload?.let { encryptedPayload ->
            var pass by remember { mutableStateOf("") }
            var err by remember { mutableStateOf("") }
            ModalBottomSheet(
                onDismissRequest = { viewModel.clearPendingEncryptedDrivePayload() },
                containerColor = mc.cardBackground
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Decrypt Google Drive backup", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "This backup file is encrypted (XPM1). Enter its passphrase to restore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    MoneyTextField(
                        value = pass,
                        onValueChange = { pass = it; err = "" },
                        label = "Passphrase",
                        isPassword = true
                    )
                    if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                    PrimaryActionButton(
                        text = "Restore",
                        onClick = {
                            if (pass.isBlank()) err = "Enter your passphrase."
                            else {
                                viewModel.restoreBackup(encryptedPayload, pass) {
                                    viewModel.clearPendingEncryptedDrivePayload()
                                }
                            }
                        }
                    )
                    TextButton(
                        onClick = { viewModel.clearPendingEncryptedDrivePayload() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Cancel", color = mc.mutedText)
                    }
                }
            }
        }

        // Full-Screen PIN & Biometric Lock Gate
        if (uiState.isLocked) {
            PinLockOverlay(
                errorText = uiState.pinError,
                biometricEnabled = uiState.prefs.biometricEnabled,
                lockoutUntilMs = uiState.prefs.pinLockoutUntilMs,
                onUnlock = viewModel::verifyPin,
                onBiometricSuccess = viewModel::unlockWithBiometric,
                onResetPin = viewModel::resetPinFromRecovery
            )
        }
    }
}

private fun shareTextFile(context: Context, content: String, fileName: String, mimeType: String) {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val file = File(dir, fileName)
    file.writeText(content, Charsets.UTF_8)
    shareBinaryFile(context, file, mimeType)
}

private fun shareBinaryFile(context: Context, file: File, mimeType: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, file.name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
}
