package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.TransactionEntity
import com.example.domain.MoneyUtils
import com.example.domain.PdfStatementGenerator
import com.example.ui.ExpenseViewModel
import com.example.ui.MainTab
import com.example.ui.screens.*
import com.example.ui.sheets.AddEditTransactionSheetContent
import com.example.ui.sheets.AddSheetMode
import com.example.ui.sheets.MonthlyBudgetSheetContent
import com.example.ui.theme.ExpenseManagerTheme
import com.example.ui.theme.LocalMoneyColors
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

class MainActivity : ComponentActivity() {
    private val viewModel: ExpenseViewModel by viewModels()
    private val pendingSharedSms = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

                ExpenseManagerApp(
                    viewModel = viewModel,
                    sharedSmsText = pendingSharedSms.value,
                    onConsumeSharedSms = { pendingSharedSms.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackgrounded()
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForegrounded()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let {
                pendingSharedSms.value = it
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpenseManagerApp(
    viewModel: ExpenseViewModel,
    sharedSmsText: String?,
    onConsumeSharedSms: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val mc = LocalMoneyColors.current

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.toastEvents.collect { msg ->
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    // Active sheets & overlays
    var showAddTxSheet by remember { mutableStateOf(false) }
    var editingTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var addSheetInitialMode by remember { mutableStateOf(AddSheetMode.EXPENSE) }
    var smsPrefill by remember { mutableStateOf("") }
    var showBudgetSheet by remember { mutableStateOf(false) }
    var debtSheet by remember { mutableStateOf<DebtSheetState?>(null) }
    var exportPayload by remember { mutableStateOf<ExportPayload?>(null) }
    var pdfReportTarget by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    // Open SMS sheet automatically when text is shared into app
    LaunchedEffect(sharedSmsText) {
        if (!sharedSmsText.isNullOrBlank()) {
            editingTx = null
            addSheetInitialMode = AddSheetMode.SMS
            smsPrefill = sharedSmsText
            showAddTxSheet = true
            onConsumeSharedSms()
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

    // SAF Create Document for Text/CSV Export
    val textSaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val payload = exportPayload ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(payload.content.toByteArray(Charsets.UTF_8)) }
                    if (payload.fileName.startsWith("expense")) viewModel.markBackupNow()
                    viewModel.showToast("Saved ${payload.fileName}")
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
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    context.contentResolver.openFileDescriptor(uri, "w")?.use { pfd ->
                        FileOutputStream(pfd.fileDescriptor).use { out ->
                            PdfStatementGenerator.writePdfToStream(uiState, target.first, target.second, out)
                        }
                    }
                    viewModel.showToast("Saved Statement-${MoneyUtils.yearMonthKey(target.first, target.second)}.pdf")
                } catch (_: Exception) {
                    viewModel.showToast("Could not save PDF")
                }
            }
        }
    }

    // List states for each tab & scroll-aware collapsing FAB
    val spendListState = rememberLazyListState()
    val debtsListState = rememberLazyListState()
    val insightsListState = rememberLazyListState()
    val moreListState = rememberLazyListState()

    val activeListState = when (uiState.selectedTab) {
        MainTab.SPEND -> spendListState
        MainTab.DEBTS -> debtsListState
        MainTab.INSIGHTS -> insightsListState
        MainTab.MORE -> moreListState
    }
    val fabExpanded by remember(activeListState) {
        derivedStateOf { activeListState.firstVisibleItemIndex == 0 && activeListState.firstVisibleItemScrollOffset < 60 }
    }

    val alerts = remember(uiState.transactions, uiState.categories, uiState.loans, uiState.cards, uiState.prefs) {
        uiState.alerts()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 840.dp

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                if (isExpanded) {
                    NavigationRail(
                        containerColor = mc.cardBackground,
                        modifier = Modifier.statusBarsPadding().navigationBarsPadding()
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        MainTab.entries.forEach { tab ->
                            val icon = when (tab) {
                                MainTab.SPEND -> Icons.Rounded.AccountBalanceWallet
                                MainTab.DEBTS -> Icons.Rounded.CreditCard
                                MainTab.INSIGHTS -> Icons.Rounded.Insights
                                MainTab.MORE -> Icons.Rounded.Tune
                            }
                            NavigationRailItem(
                                selected = uiState.selectedTab == tab,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(icon, contentDescription = tab.title) },
                                label = { Text(tab.title) }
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
                                containerColor = Color(0xFF111827),
                                contentColor = Color.White
                            )
                        }
                    },
                    floatingActionButton = {
                        if (uiState.selectedTab == MainTab.SPEND || uiState.selectedTab == MainTab.DEBTS) {
                            ExtendedFloatingActionButton(
                                onClick = {
                                    if (uiState.selectedTab == MainTab.DEBTS) {
                                        debtSheet = DebtSheetState.ChooseType
                                    } else {
                                        editingTx = null
                                        addSheetInitialMode = AddSheetMode.EXPENSE
                                        smsPrefill = ""
                                        showAddTxSheet = true
                                    }
                                },
                                expanded = fabExpanded,
                                shape = CircleShape,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                icon = { Icon(Icons.Rounded.Add, contentDescription = "Add") },
                                text = { Text("Add", fontWeight = FontWeight.Bold) },
                                modifier = Modifier.testTag("main_fab")
                            )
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
                                .widthIn(max = 600.dp)
                                .fillMaxWidth()
                        ) {
                            // Sticky Header: Money + Month Switcher + Pill Tabs
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Money",
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    AnimatedVisibility(
                                        visible = uiState.selectedTab == MainTab.SPEND || uiState.selectedTab == MainTab.INSIGHTS,
                                        enter = fadeIn(),
                                        exit = fadeOut()
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            IconButton(
                                                onClick = { viewModel.prevMonth() },
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(mc.surfacePill)
                                                    .testTag("prev_month_btn")
                                            ) {
                                                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous month")
                                            }
                                            Text(
                                                text = MoneyUtils.monthLongLabel(uiState.viewYear, uiState.viewMonth),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.widthIn(min = 118.dp)
                                            )
                                            IconButton(
                                                onClick = { viewModel.nextMonth() },
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .background(mc.surfacePill)
                                                    .testTag("next_month_btn")
                                            ) {
                                                Icon(Icons.Rounded.ChevronRight, contentDescription = "Next month")
                                            }
                                        }
                                    }
                                }

                                if (!isExpanded) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = CircleShape,
                                        color = mc.surfacePill
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            MainTab.entries.forEach { tab ->
                                                val selected = uiState.selectedTab == tab
                                                Surface(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .heightIn(min = 40.dp)
                                                        .clip(CircleShape)
                                                        .clickable { viewModel.selectTab(tab) }
                                                        .testTag("tab_${tab.name.lowercase()}"),
                                                    shape = CircleShape,
                                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                                    shadowElevation = if (selected) 2.dp else 0.dp
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Text(
                                                            text = tab.title,
                                                            style = MaterialTheme.typography.labelLarge,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = if (selected) MaterialTheme.colorScheme.onPrimary else mc.mutedText
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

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
                                        onSearchChange = viewModel::setSearchQuery,
                                        onEditBudget = { showBudgetSheet = true },
                                        onToggleCategoryFilter = viewModel::toggleCategoryFilter,
                                        onClearCategoryFilter = viewModel::clearCategoryFilter,
                                        onEditTransaction = { tx ->
                                            editingTx = tx
                                            addSheetInitialMode = if (tx.isIncome) AddSheetMode.INCOME else AddSheetMode.EXPENSE
                                            showAddTxSheet = true
                                        },
                                        onDeleteTransaction = viewModel::deleteTransaction
                                    )
                                    MainTab.DEBTS -> DebtsScreen(
                                        uiState = uiState,
                                        alerts = alerts,
                                        listState = debtsListState,
                                        activeSheet = debtSheet,
                                        onOpenSheet = { debtSheet = it },
                                        onDismissSheet = { debtSheet = null },
                                        onSaveLoan = viewModel::saveLoan,
                                        onDeleteLoan = viewModel::deleteLoan,
                                        onPayEmi = viewModel::payLoanEmi,
                                        onSaveCard = viewModel::saveCard,
                                        onDeleteCard = viewModel::deleteCard,
                                        onPayCard = viewModel::payCardBill,
                                        onAddIou = viewModel::addIou,
                                        onSettleIou = viewModel::settleIou,
                                        onDeleteIou = viewModel::deleteIou
                                    )
                                    MainTab.INSIGHTS -> InsightsScreen(
                                        uiState = uiState,
                                        alerts = alerts,
                                        listState = insightsListState,
                                        onOpenPdfReport = { y, m -> pdfReportTarget = y to m },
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
                                        onShowToast = viewModel::showToast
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
                                        onSetCategoryBudget = viewModel::setCategoryBudget,
                                        onAddRecurring = viewModel::addRecurring,
                                        onDeleteRecurring = viewModel::deleteRecurring,
                                        onOpenSmsImport = {
                                            editingTx = null
                                            addSheetInitialMode = AddSheetMode.SMS
                                            smsPrefill = ""
                                            showAddTxSheet = true
                                        },
                                        onPickCsvFile = {
                                            csvPickerLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                                        },
                                        onExportAllCsv = {
                                            exportPayload = ExportPayload(
                                                title = "Export CSV",
                                                content = MoneyUtils.exportToCsv(uiState.transactions),
                                                fileName = "expenses-${MoneyUtils.todayYmd()}.csv",
                                                mimeType = "text/csv"
                                            )
                                        },
                                        onOpenPdfReport = { y, m -> pdfReportTarget = y to m },
                                        onUpdatePin = viewModel::updatePin,
                                        onCreateBackup = viewModel::createBackup,
                                        onShowExportText = { title, text, fn, mime ->
                                            exportPayload = ExportPayload(title, text, fn, mime)
                                        },
                                        onRestoreBackup = viewModel::restoreBackup
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Add / Edit Transaction Modal Bottom Sheet
        if (showAddTxSheet) {
            ModalBottomSheet(
                onDismissRequest = { showAddTxSheet = false },
                containerColor = mc.cardBackground
            ) {
                AddEditTransactionSheetContent(
                    uiState = uiState,
                    editing = editingTx,
                    initialMode = addSheetInitialMode,
                    initialSmsText = smsPrefill,
                    onSaveTransaction = viewModel::saveTransaction,
                    onQuickRepeat = viewModel::quickRepeatTransaction,
                    onSaveTransfer = viewModel::recordTransfer,
                    onSaveSplit = viewModel::saveSplit,
                    onParseSms = viewModel::importSmsText,
                    onDismiss = { showAddTxSheet = false }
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

        // Export Text / CSV / Backup Sheet
        exportPayload?.let { payload ->
            ModalBottomSheet(
                onDismissRequest = { exportPayload = null },
                containerColor = mc.cardBackground
            ) {
                ExportTextSheetContent(
                    title = payload.title,
                    text = payload.content,
                    onSaveFile = { textSaverLauncher.launch(payload.fileName) },
                    onShare = {
                        if (payload.fileName.startsWith("expense")) viewModel.markBackupNow()
                        shareTextFile(context, payload.content, payload.fileName, payload.mimeType)
                    },
                    onCopy = {
                        if (payload.fileName.startsWith("expense")) viewModel.markBackupNow()
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(payload.fileName, payload.content))
                        viewModel.showToast("Copied")
                    },
                    onClose = { exportPayload = null }
                )
            }
        }

        // Monthly PDF Report Full-Screen Overlay
        pdfReportTarget?.let { (ry, rm) ->
            PdfReportScreen(
                uiState = uiState,
                year = ry,
                month = rm,
                onSavePdf = {
                    pdfSaverLauncher.launch("Statement-${MoneyUtils.yearMonthKey(ry, rm)}.pdf")
                },
                onSharePdf = {
                    scope.launch {
                        val file = withContext(Dispatchers.IO) {
                            PdfStatementGenerator.generatePdfFile(context, uiState, ry, rm)
                        }
                        shareBinaryFile(context, file, "application/pdf")
                    }
                },
                onPrintPdf = {
                    PdfStatementGenerator.printStatement(context, uiState, ry, rm)
                },
                onClose = { pdfReportTarget = null }
            )
        }

        // Full-Screen PIN Lock Gate
        if (uiState.isLocked) {
            PinLockOverlay(
                errorText = uiState.pinError,
                onUnlock = viewModel::verifyPin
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
