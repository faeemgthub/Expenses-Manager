package com.example.ui.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.TransactionEntity
import com.example.data.TransferEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.MoneyUtils
import com.example.domain.QuickTextEntryParser
import com.example.domain.TransactionKind
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.OutfitDisplay
import com.example.ui.theme.parseHexColor
import kotlin.math.max

enum class AddSheetMode { EXPENSE, INCOME, TRANSFER, SPLIT }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditTransactionSheetContent(
    uiState: ExpenseUiState,
    editing: TransactionEntity?,
    editingTransfer: TransferEntity? = null,
    initialMode: AddSheetMode = AddSheetMode.EXPENSE,
    initialPaymentMode: String? = null,
    initialAmount: String = "",
    initialNote: String = "",
    initialDate: String = "",
    initialCategory: String? = null,
    onScanReceipt: (() -> Unit)? = null,
    onSaveTransaction: (TransactionEntity, TransactionEntity?) -> Unit,
    onQuickRepeat: (TransactionEntity) -> Unit,
    onDuplicateTransaction: (TransactionEntity) -> Unit = {},
    onDeleteTransaction: (TransactionEntity) -> Unit = {},
    onSaveTransfer: (String, String, Double, String) -> Unit,
    onEditTransfer: (TransferEntity, String, String, Double, String) -> Unit = { _, _, _, _, _ -> },
    onSaveSplit: (String, String, String, List<Pair<String, Double>>) -> Unit,
    onQuickAddCard: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var mode by remember(editing, editingTransfer, initialMode) {
        mutableStateOf(
            when {
                editingTransfer != null -> AddSheetMode.TRANSFER
                editing != null && editing.isIncome -> AddSheetMode.INCOME
                editing != null -> AddSheetMode.EXPENSE
                else -> initialMode
            }
        )
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val mcSheet = LocalMoneyColors.current
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = when {
                    editingTransfer != null -> "Edit Transfer"
                    editing != null -> "Edit Transaction"
                    else -> "Add Transaction"
                },
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = OutfitDisplay,
                    fontWeight = FontWeight.Bold
                )
            )
            if (editing == null && editingTransfer == null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onScanReceipt != null) {
                        Surface(
                            shape = CircleShape,
                            color = mcSheet.surfacePill,
                            border = BorderStroke(1.dp, mcSheet.dividerLine.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onScanReceipt)
                                .testTag("sheet_scan_receipt_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DocumentScanner,
                                    contentDescription = "Scan receipt",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text("Scan", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (mode == AddSheetMode.SPLIT) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else mcSheet.surfacePill,
                        border = BorderStroke(1.dp, if (mode == AddSheetMode.SPLIT) MaterialTheme.colorScheme.primary else mcSheet.dividerLine.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { mode = AddSheetMode.SPLIT }
                            .testTag("mode_split")
                    ) {
                        Text(
                            text = "Split",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (mode == AddSheetMode.SPLIT) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        if (editing == null && editingTransfer == null && onScanReceipt != null) {
            Text(
                text = "Receipt OCR runs on-device; ML Kit may send anonymous usage metrics to Google.",
                style = MaterialTheme.typography.labelSmall,
                color = mcSheet.mutedText,
                modifier = Modifier.testTag("sheet_ocr_telemetry_notice")
            )
        }

        // Clean 3-way Fintech Segmented Selector (Expense | Income | Transfer)
        val primaryModes = if (editing == null) {
            listOf(
                Triple(AddSheetMode.EXPENSE, "Expense", mcSheet.danger),
                Triple(AddSheetMode.INCOME, "Income", mcSheet.income),
                Triple(AddSheetMode.TRANSFER, "Transfer", MaterialTheme.colorScheme.primary)
            )
        } else {
            listOf(
                Triple(AddSheetMode.EXPENSE, "Expense", mcSheet.danger),
                Triple(AddSheetMode.INCOME, "Income", mcSheet.income)
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = mcSheet.surfacePill,
            border = BorderStroke(1.dp, mcSheet.dividerLine.copy(alpha = 0.7f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                primaryModes.forEach { (m, label, activeTint) ->
                    val selected = mode == m
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { mode = m }
                            .testTag("mode_${m.name.lowercase()}"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) activeTint.copy(alpha = 0.20f) else Color.Transparent,
                        border = if (selected) BorderStroke(1.dp, activeTint.copy(alpha = 0.45f)) else null
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) activeTint else mcSheet.mutedText
                            )
                        }
                    }
                }
            }
        }

        when (mode) {
            AddSheetMode.EXPENSE, AddSheetMode.INCOME -> {
                ExpenseIncomeForm(
                    uiState = uiState,
                    editing = editing,
                    isIncome = mode == AddSheetMode.INCOME,
                    initialPaymentMode = initialPaymentMode,
                    initialAmount = initialAmount,
                    initialNote = initialNote,
                    initialDate = initialDate,
                    initialCategory = initialCategory,
                    onSave = { tx ->
                        onSaveTransaction(tx, editing)
                        onDismiss()
                    },
                    onQuickRepeat = { tx ->
                        onQuickRepeat(tx)
                        onDismiss()
                    },
                    onDuplicate = { tx ->
                        onDuplicateTransaction(tx)
                        onDismiss()
                    },
                    onDelete = { tx ->
                        onDeleteTransaction(tx)
                        onDismiss()
                    },
                    onQuickAddCard = onQuickAddCard,
                    onSwitchIncomeMode = { targetIncome ->
                        mode = if (targetIncome) AddSheetMode.INCOME else AddSheetMode.EXPENSE
                    },
                    onDismiss = onDismiss
                )
            }
            AddSheetMode.TRANSFER -> {
                TransferForm(
                    uiState = uiState,
                    editing = editingTransfer,
                    onSave = { from, to, amt, dt ->
                        if (editingTransfer != null) {
                            onEditTransfer(editingTransfer, from, to, amt, dt)
                        } else {
                            onSaveTransfer(from, to, amt, dt)
                        }
                        onDismiss()
                    },
                    onDismiss = onDismiss
                )
            }
            AddSheetMode.SPLIT -> {
                SplitBillForm(
                    uiState = uiState,
                    onSave = { note, dt, pm, parts ->
                        onSaveSplit(note, dt, pm, parts)
                        onDismiss()
                    },
                    onDismiss = onDismiss
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpenseIncomeForm(
    uiState: ExpenseUiState,
    editing: TransactionEntity?,
    isIncome: Boolean,
    initialPaymentMode: String?,
    initialAmount: String = "",
    initialNote: String = "",
    initialDate: String = "",
    initialCategory: String? = null,
    onSave: (TransactionEntity) -> Unit,
    onQuickRepeat: (TransactionEntity) -> Unit,
    onDuplicate: (TransactionEntity) -> Unit,
    onDelete: (TransactionEntity) -> Unit,
    onQuickAddCard: () -> Unit,
    onSwitchIncomeMode: (Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val haptics = LocalHapticFeedback.current
    val defaultDate = remember(editing, initialDate, uiState.viewYear, uiState.viewMonth) {
        when {
            editing != null -> editing.date
            initialDate.isNotBlank() -> initialDate
            else -> {
                val (cy, cm) = MoneyUtils.currentYearMonth()
                if (uiState.viewYear == cy && uiState.viewMonth == cm) MoneyUtils.todayYmd()
                else MoneyUtils.formatYmd(uiState.viewYear, uiState.viewMonth, 1)
            }
        }
    }

    val initialCat = remember(editing, initialCategory, uiState.categories, uiState.prefs.lastCategory) {
        val candidate = when {
            editing != null && !editing.isIncome -> editing.category
            !initialCategory.isNullOrBlank() -> initialCategory
            else -> uiState.prefs.lastCategory
        }
        if (uiState.categories.any { it.name == candidate }) candidate
        else uiState.categories.firstOrNull()?.name ?: "Food"
    }

    val accOptions = remember(uiState.accounts, uiState.cards, isIncome) {
        if (isIncome) uiState.bankAccountOptionsOnly() else uiState.accountOptions()
    }
    val initialPm = remember(editing, initialPaymentMode, accOptions, uiState.prefs.lastPaymentMode) {
        val candidate = initialPaymentMode?.ifBlank { null }
            ?: editing?.paymentMode?.ifBlank { null }
            ?: uiState.prefs.lastPaymentMode
        if (accOptions.any { it.key == candidate }) candidate
        else accOptions.firstOrNull()?.key ?: ""
    }

    var amountExpr by remember(editing, initialAmount) {
        mutableStateOf(
            editing?.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
                ?: initialAmount
        )
    }
    var selectedCategory by remember(initialCat) { mutableStateOf(initialCat) }
    var note by remember(editing, initialNote) { mutableStateOf(editing?.note ?: initialNote) }
    var tags by remember(editing) { mutableStateOf(editing?.tags ?: "") }
    var paymentMode by remember(isIncome) { mutableStateOf(initialPm) }
    var date by remember(defaultDate) { mutableStateOf(defaultDate) }
    var showTagsField by remember { mutableStateOf(!editing?.tags.isNullOrBlank()) }
    var errorMsg by remember { mutableStateOf("") }

    // Keep paymentMode valid if switching to Income (cards aren't income targets)
    LaunchedEffect(accOptions) {
        if (accOptions.isNotEmpty() && accOptions.none { it.key == paymentMode }) {
            paymentMode = accOptions.first().key
        }
    }

    // Recent 1-tap repeat chips
    val recentRepeats = remember(uiState.transactions, editing) {
        if (editing != null) emptyList()
        else {
            val seen = mutableSetOf<String>()
            val out = mutableListOf<TransactionEntity>()
            for (tx in uiState.transactions) {
                if (tx.note.isNotBlank() && !tx.isIncome) {
                    val key = "${tx.note}|${tx.amount}"
                    if (seen.add(key)) {
                        out.add(tx)
                        if (out.size >= 4) break
                    }
                }
            }
            out
        }
    }

    if (editing == null) {
        var quickText by remember { mutableStateOf("") }
        val applyQuickText: () -> Unit = {
            val parsed = QuickTextEntryParser.parse(
                raw = quickText,
                categories = uiState.categories,
                rules = uiState.rules,
                accounts = uiState.accounts,
                cards = uiState.cards
            )
            if (parsed != null) {
                parsed.amount?.let { amt ->
                    amountExpr = if (amt % 1.0 == 0.0) amt.toLong().toString() else amt.toString()
                }
                if (parsed.note.isNotBlank()) note = parsed.note
                parsed.categoryName?.let { cat ->
                    if (uiState.categories.any { it.name == cat }) selectedCategory = cat
                }
                if (parsed.tags.isNotBlank()) {
                    tags = parsed.tags
                    showTagsField = true
                }
                parsed.paymentModeKey?.let { pm ->
                    paymentMode = pm
                }
                onSwitchIncomeMode(parsed.isIncome)
                quickText = ""
                errorMsg = ""
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = quickText,
                onValueChange = { quickText = it },
                placeholder = { Text("Quick entry: e.g. Lunch 250 upi") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("quick_text_entry_input")
            )
            FilledTonalButton(
                onClick = applyQuickText,
                enabled = quickText.isNotBlank(),
                shape = CircleShape,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("quick_text_apply_btn")
            ) {
                Text("Fill", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (recentRepeats.isNotEmpty() && !isIncome) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            recentRepeats.forEach { item ->
                PillChip(
                    label = "⚡ ${item.note} · ${MoneyUtils.formatMoney(item.amount, uiState.currency)}",
                    selected = false,
                    onClick = { onQuickRepeat(item) }
                )
            }
        }
    }

    // Amount Display Card + Live Evaluated Preview
    val evaluatedPreview = remember(amountExpr) { MoneyUtils.evalMathExpression(amountExpr) }
    val selectedOption = accOptions.firstOrNull { it.key == paymentMode }
    val isCardSelected = selectedOption?.isCard == true

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = mc.surfacePill,
        border = BorderStroke(
            width = 1.5.dp,
            color = when {
                isIncome -> mc.income.copy(alpha = 0.55f)
                isCardSelected -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
                else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = uiState.currency,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = OutfitDisplay,
                        fontWeight = FontWeight.Black,
                        fontSize = 26.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (isIncome) mc.income else MaterialTheme.colorScheme.primary
                )
                Text(
                    text = amountExpr.ifEmpty { "0" },
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = OutfitDisplay,
                        fontWeight = FontWeight.Black,
                        fontSize = 38.sp,
                        letterSpacing = (-1.0).sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (amountExpr.isEmpty()) mc.mutedText else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("amount_display")
                )
            }
            if (evaluatedPreview != null && amountExpr.any { it in "+-*/×÷" }) {
                Text(
                    text = "= ${MoneyUtils.formatMoney(evaluatedPreview, uiState.currency)}",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }

    // Quick Amount Booster Chips (+50, +100, +200, +500, +1000, Clear)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf(50, 100, 200, 500, 1000).forEach { delta ->
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        errorMsg = ""
                        val cur = MoneyUtils.evalMathExpression(amountExpr) ?: 0.0
                        val next = MoneyUtils.addMoney(cur, delta.toDouble())
                        amountExpr = if (next % 1.0 == 0.0) next.toLong().toString() else next.toString()
                    }
                    .testTag("quick_amt_$delta"),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            ) {
                Text(
                    text = "+$delta",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        if (amountExpr.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        amountExpr = ""
                    },
                shape = CircleShape,
                color = mc.danger.copy(alpha = 0.12f)
            ) {
                Text(
                    text = "Clear",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = mc.danger,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }

    // Tactile 4x4 Calculator Keypad with Haptic Feedback
    CalculatorKeypad(
        onKeyPress = { key ->
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            errorMsg = ""
            when (key) {
                "=" -> {
                    MoneyUtils.evalMathExpression(amountExpr)?.let { res ->
                        amountExpr = if (res % 1.0 == 0.0) res.toLong().toString() else res.toString()
                    }
                }
                "b" -> {
                    if (amountExpr.isNotEmpty()) amountExpr = amountExpr.dropLast(1)
                }
                else -> {
                    amountExpr += key
                }
            }
        }
    )

    // Button-Style Payment Mode Selector (Bank / Cash / Credit Cards)
    AccountSelectorButtons(
        label = if (isIncome) "Receive into" else "Pay via (Bank, Cash or Credit Card)",
        options = accOptions,
        selectedKey = paymentMode,
        onSelect = { paymentMode = it },
        onAddCardClick = if (!isIncome) onQuickAddCard else null
    )

    // 4-Column Visual Category Icon Grid
    if (!isIncome) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Category",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = mc.mutedText,
                modifier = Modifier.padding(start = 4.dp)
            )
            val rows = remember(uiState.categories) { uiState.categories.chunked(4) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { rowCats ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowCats.forEach { cat ->
                            val isSel = selectedCategory == cat.name
                            val catColor = parseHexColor(cat.colorHex)
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedCategory = cat.name
                                    }
                                    .testTag("cat_chip_${cat.name}"),
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSel) catColor.copy(alpha = 0.18f) else mc.surfacePill,
                                border = BorderStroke(
                                    width = if (isSel) 1.5.dp else 1.dp,
                                    color = if (isSel) catColor else mc.dividerLine.copy(alpha = 0.65f)
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CategoryIconTile(
                                        categoryName = cat.name,
                                        emoji = cat.emoji,
                                        color = catColor,
                                        size = 36.dp,
                                        cornerRadius = 11.dp,
                                        selected = isSel
                                    )
                                    Text(
                                        text = cat.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSel) MaterialTheme.colorScheme.onSurface else mc.mutedText,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        repeat(4 - rowCats.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    // Note + Quick Date Row
    MoneyTextField(
        value = note,
        onValueChange = { newVal ->
            note = newVal.take(60)
            if (!isIncome) {
                val matched = MoneyUtils.ruleCategory(note, uiState.rules)
                if (matched != null && uiState.categories.any { it.name == matched }) {
                    selectedCategory = matched
                }
            }
        },
        label = "",
        placeholder = if (isCardSelected) "Merchant or note (e.g. Amazon, Fuel)" else "Note (optional)",
        modifier = Modifier.testTag("tx_note_input")
    )

    QuickDateSelector(
        dateYmd = date,
        onDateSelected = { date = it }
    )

    var txKindOverride by remember(editing) { mutableStateOf(editing?.txKind ?: "") }
    var statementInterestInput by remember(editing) {
        mutableStateOf(
            if (editing != null && editing.interestPart > 0.0) editing.interestPart.toString() else ""
        )
    }
    var pendingDuplicateTx by remember { mutableStateOf<TransactionEntity?>(null) }
    var duplicateMatches by remember { mutableStateOf<List<TransactionEntity>>(emptyList()) }

    // Direct entry type selector (allows recategorising existing entries like PPF to Savings & Investments without deleting)
    if (!isIncome) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Entry Type",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = mc.mutedText,
                modifier = Modifier.padding(start = 4.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val kindOptions = listOf(
                    "" to "Auto",
                    TransactionKind.CONSUMPTION_EXPENSE.name to "Expense",
                    TransactionKind.INVESTMENT_CONTRIBUTION.name to "Savings & Inv.",
                    TransactionKind.LOAN_EMI_REPAYMENT.name to "Loan EMI",
                    TransactionKind.CREDIT_CARD_PAYMENT.name to "Card Bill",
                    TransactionKind.INSURANCE_PREMIUM.name to "Insurance"
                )
                kindOptions.forEach { (code, lbl) ->
                    FilterChip(
                        selected = txKindOverride == code,
                        onClick = {
                            txKindOverride = code
                            if (code == TransactionKind.INVESTMENT_CONTRIBUTION.name &&
                                uiState.categories.any { it.name == MoneyUtils.CATEGORY_SAVINGS_INVESTMENTS }
                            ) {
                                selectedCategory = MoneyUtils.CATEGORY_SAVINGS_INVESTMENTS
                            }
                        },
                        label = { Text(lbl, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("tx_kind_chip_${code.ifBlank { "auto" }.lowercase()}")
                    )
                }
            }
            val isLoanEmiEntry = txKindOverride == TransactionKind.LOAN_EMI_REPAYMENT.name ||
                (txKindOverride.isBlank() && editing != null &&
                    FinancialAnalyticsEngine.classifyTransaction(editing) == TransactionKind.LOAN_EMI_REPAYMENT)
            if (isLoanEmiEntry) {
                MoneyTextField(
                    value = statementInterestInput,
                    onValueChange = { statementInterestInput = it },
                    label = "Interest from lender statement (optional)",
                    placeholder = "Enter exact interest portion to override estimate",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.testTag("tx_emi_statement_interest_input")
                )
            }
        }
    }

    // Collapsible Tags Row to keep the sheet compact and fast
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { showTagsField = !showTagsField }
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Tag, contentDescription = "Transaction tags", tint = mc.mutedText, modifier = Modifier.size(16.dp))
            Text(
                text = if (tags.isBlank()) "Add tags (optional)" else "Tags: $tags",
                style = MaterialTheme.typography.labelMedium,
                color = mc.mutedText
            )
        }
        Icon(
            imageVector = if (showTagsField) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = if (showTagsField) "Hide tags input" else "Show tags input",
            tint = mc.mutedText,
            modifier = Modifier.size(18.dp)
        )
    }

    AnimatedVisibility(visible = showTagsField) {
        MoneyTextField(
            value = tags,
            onValueChange = { tags = it.take(60) },
            label = "",
            placeholder = "Tags, e.g. goa-trip, work",
            modifier = Modifier.testTag("tx_tags_input")
        )
    }

    if (errorMsg.isNotEmpty()) {
        Text(text = errorMsg, color = mc.danger, style = MaterialTheme.typography.bodySmall)
    }

    val amtLabel = evaluatedPreview?.takeIf { it > 0 }?.let { " ${MoneyUtils.formatMoney(it, uiState.currency)}" } ?: ""
    val saveLabel = when {
        editing != null -> "Save changes$amtLabel"
        isIncome -> "Save$amtLabel income"
        isCardSelected -> "Charge$amtLabel to ${selectedOption?.label ?: "Card"}"
        else -> "Save$amtLabel expense"
    }

    PrimaryActionButton(
        text = saveLabel,
        onClick = {
            val evaluated = MoneyUtils.evalMathExpression(amountExpr)
            if (evaluated == null || evaluated <= 0.0) {
                errorMsg = "Enter an amount greater than 0."
                return@PrimaryActionButton
            }
            val finalDate = date.ifBlank { MoneyUtils.todayYmd() }
            val existingCharges = editing?.chargesPart ?: 0.0
            val isLoanEmiSave = !isIncome && (
                txKindOverride == TransactionKind.LOAN_EMI_REPAYMENT.name ||
                    (txKindOverride.isBlank() && editing != null &&
                        FinancialAnalyticsEngine.classifyTransaction(editing) == TransactionKind.LOAN_EMI_REPAYMENT)
                )
            val manualIntRaw = statementInterestInput.trim()
            val manualIntParsed = if (isLoanEmiSave && manualIntRaw.isNotEmpty()) MoneyUtils.parseDecimalInput(manualIntRaw) else null
            val netEmiForSplit = max(0.0, MoneyUtils.subMoney(evaluated, existingCharges))
            if (isLoanEmiSave && manualIntRaw.isNotEmpty() &&
                (manualIntParsed == null || manualIntParsed < 0.0 || manualIntParsed > netEmiForSplit)
            ) {
                errorMsg = "Statement interest must be between 0 and the EMI amount."
                return@PrimaryActionButton
            }
            val hasExistingSplit = editing != null &&
                (editing.principalPart > 0.0 || editing.interestPart > 0.0 || editing.chargesPart > 0.0)
            val finalInterestPart = when {
                isLoanEmiSave && manualIntParsed != null -> MoneyUtils.round2(manualIntParsed)
                isLoanEmiSave && hasExistingSplit -> MoneyUtils.round2(
                    (editing?.interestPart ?: 0.0).coerceIn(0.0, netEmiForSplit)
                )
                else -> editing?.interestPart ?: 0.0
            }
            val finalPrincipalPart = when {
                isLoanEmiSave && manualIntParsed != null -> MoneyUtils.subMoney(netEmiForSplit, finalInterestPart)
                isLoanEmiSave && hasExistingSplit -> MoneyUtils.subMoney(netEmiForSplit, finalInterestPart)
                else -> editing?.principalPart ?: 0.0
            }
            val finalTags = run {
                val baseTags = tags.trim()
                if (isLoanEmiSave && manualIntParsed != null) {
                    val cleaned = baseTags.split(",")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && !it.startsWith("interest_src:", ignoreCase = true) }
                    (cleaned + "interest_src:statement").joinToString(",")
                } else {
                    baseTags
                }
            }
            val tx = TransactionEntity(
                id = editing?.id ?: com.example.domain.IdGenerator.nextId(),
                amount = evaluated,
                category = if (isIncome) "Income" else selectedCategory,
                isIncome = isIncome,
                note = note.trim(),
                tags = finalTags,
                date = finalDate,
                paymentMode = paymentMode,
                ref = editing?.ref,
                txKind = if (isIncome) "" else txKindOverride,
                principalPart = finalPrincipalPart,
                interestPart = finalInterestPart,
                chargesPart = existingCharges,
                receiptUri = editing?.receiptUri ?: "",
                createdAt = editing?.createdAt ?: 0L,
                updatedAt = System.currentTimeMillis()
            )
            val matches = FinancialAnalyticsEngine.findMatchesForCandidate(
                existing = uiState.transactions,
                dateYmd = finalDate,
                amount = evaluated,
                isIncome = isIncome,
                paymentMode = paymentMode,
                excludeId = editing?.id
            )
            if (matches.isNotEmpty()) {
                duplicateMatches = matches
                pendingDuplicateTx = tx
            } else {
                onSave(tx)
            }
        },
        modifier = Modifier.testTag("save_tx_button")
    )

    pendingDuplicateTx?.let { candidate ->
        AlertDialog(
            onDismissRequest = { pendingDuplicateTx = null },
            title = { Text("Possible Duplicate Entry") },
            text = {
                val existing = duplicateMatches.firstOrNull()
                Text(
                    "An entry of ${MoneyUtils.formatMoney(candidate.amount, uiState.currency)} on ${MoneyUtils.formatDisplayDate(candidate.date)} already exists" +
                        (if (existing != null) " (${existing.note.ifBlank { existing.category }})" else "") +
                        ". Do you want to save both entries?"
                )
            },
            confirmButton = {
                Button(onClick = {
                    pendingDuplicateTx = null
                    onSave(candidate)
                }) { Text("Save Both") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDuplicateTx = null }) { Text("Cancel") }
            }
        )
    }

    if (editing != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onDuplicate(editing) },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate transaction", modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Duplicate")
            }
            OutlinedButton(
                onClick = { onDelete(editing) },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = mc.danger),
                border = BorderStroke(1.dp, mc.danger.copy(alpha = 0.5f)),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete transaction", modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Delete")
            }
        }
    }

    TextButton(
        onClick = onDismiss,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Cancel", color = mc.mutedText)
    }
}

@Composable
fun TransferForm(
    uiState: ExpenseUiState,
    editing: TransferEntity? = null,
    onSave: (String, String, Double, String) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val options = remember(uiState.accounts, uiState.cards) { uiState.accountOptions() }
    var fromKey by remember(options, editing) { mutableStateOf(editing?.fromAccount ?: options.firstOrNull()?.key ?: "") }
    var toKey by remember(options, editing) { mutableStateOf(editing?.toAccount ?: options.getOrNull(1)?.key ?: options.firstOrNull()?.key ?: "") }
    var amountText by remember(editing) {
        mutableStateOf(
            editing?.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: ""
        )
    }
    var date by remember(editing) { mutableStateOf(editing?.date ?: MoneyUtils.todayYmd()) }
    var errorMsg by remember { mutableStateOf("") }

    if (options.isNotEmpty()) {
        AccountSelectorButtons(
            label = "From",
            options = options,
            selectedKey = fromKey,
            onSelect = { fromKey = it }
        )
        AccountSelectorButtons(
            label = "To",
            options = options,
            selectedKey = toKey,
            onSelect = { toKey = it }
        )
    }

    MoneyTextField(
        value = amountText,
        onValueChange = { amountText = it; errorMsg = "" },
        label = "Amount (math allowed)",
        placeholder = "e.g. 5000",
        keyboardType = KeyboardType.Text
    )

    QuickDateSelector(dateYmd = date, onDateSelected = { date = it })

    if (errorMsg.isNotEmpty()) {
        Text(errorMsg, color = mc.danger, style = MaterialTheme.typography.bodySmall)
    }

    PrimaryActionButton(
        text = if (editing != null) "Save Transfer Changes" else "Transfer",
        onClick = {
            if (options.size < 2) {
                errorMsg = "Add at least two accounts first."
                return@PrimaryActionButton
            }
            val amt = MoneyUtils.evalMathExpression(amountText)
            if (amt == null || amt <= 0) {
                errorMsg = "Enter an amount."
                return@PrimaryActionButton
            }
            if (fromKey == toKey) {
                errorMsg = "Choose two different accounts."
                return@PrimaryActionButton
            }
            onSave(fromKey, toKey, amt, date.ifBlank { MoneyUtils.todayYmd() })
        },
        modifier = Modifier.testTag("confirm_transfer_button")
    )

    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
        Text("Cancel", color = mc.mutedText)
    }
}

@Composable
fun SplitBillForm(
    uiState: ExpenseUiState,
    onSave: (String, String, String, List<Pair<String, Double>>) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val catNames = remember(uiState.categories) { uiState.categories.map { it.name } }
    val accOptions = remember(uiState.accounts, uiState.cards) { uiState.accountOptions() }

    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(MoneyUtils.todayYmd()) }
    var pmKey by remember(accOptions) {
        mutableStateOf(
            if (accOptions.any { it.key == uiState.prefs.lastPaymentMode }) uiState.prefs.lastPaymentMode
            else accOptions.firstOrNull()?.key ?: ""
        )
    }
    var c1 by remember { mutableIntStateOf(catNames.indexOf("Food").coerceAtLeast(0)) }
    var a1 by remember { mutableStateOf("") }
    var c2 by remember { mutableIntStateOf(catNames.indexOf("Shopping").coerceAtLeast(0)) }
    var a2 by remember { mutableStateOf("") }
    var c3 by remember { mutableIntStateOf(catNames.indexOf("Other").coerceAtLeast(0)) }
    var a3 by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    MoneyTextField(value = note, onValueChange = { note = it }, label = "Note (optional)", placeholder = "Supermarket")
    QuickDateSelector(dateYmd = date, onDateSelected = { date = it })
    if (accOptions.isNotEmpty()) {
        AccountSelectorButtons(
            label = "Paid from",
            options = accOptions,
            selectedKey = pmKey,
            onSelect = { pmKey = it }
        )
    }
    if (catNames.isNotEmpty()) {
        MoneyDropdown(label = "Category 1", selectedLabel = catNames[c1], options = catNames, onSelect = { c1 = it })
        MoneyTextField(value = a1, onValueChange = { a1 = it }, label = "Amount 1 (math allowed)", placeholder = "0")
        MoneyDropdown(label = "Category 2", selectedLabel = catNames[c2], options = catNames, onSelect = { c2 = it })
        MoneyTextField(value = a2, onValueChange = { a2 = it }, label = "Amount 2", placeholder = "0")
        MoneyDropdown(label = "Category 3 (optional)", selectedLabel = catNames[c3], options = catNames, onSelect = { c3 = it })
        MoneyTextField(value = a3, onValueChange = { a3 = it }, label = "Amount 3 (optional)", placeholder = "0")
    }

    if (errorMsg.isNotEmpty()) {
        Text(errorMsg, color = mc.danger, style = MaterialTheme.typography.bodySmall)
    }

    PrimaryActionButton(
        text = "Save split",
        onClick = {
            val parts = listOfNotNull(
                MoneyUtils.evalMathExpression(a1)?.takeIf { it > 0 }?.let { catNames[c1] to it },
                MoneyUtils.evalMathExpression(a2)?.takeIf { it > 0 }?.let { catNames[c2] to it },
                MoneyUtils.evalMathExpression(a3)?.takeIf { it > 0 }?.let { catNames[c3] to it }
            )
            if (parts.size < 2) {
                errorMsg = "Enter at least two amounts."
                return@PrimaryActionButton
            }
            onSave(note.trim(), date.ifBlank { MoneyUtils.todayYmd() }, pmKey, parts)
        },
        modifier = Modifier.testTag("save_split_button")
    )
    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
        Text("Cancel", color = mc.mutedText)
    }
}

@Composable
fun MonthlyBudgetSheetContent(
    currentBudget: Double,
    currentCurrency: String,
    onSave: (Double, String) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    var budgetText by remember {
        mutableStateOf(
            if (currentBudget > 0) (if (currentBudget % 1.0 == 0.0) currentBudget.toLong().toString() else currentBudget.toString()) else ""
        )
    }
    var selectedCurrency by remember { mutableStateOf(currentCurrency) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Monthly budget", style = MaterialTheme.typography.headlineSmall)
        MoneyTextField(
            value = budgetText,
            onValueChange = { budgetText = it },
            label = "Monthly limit (0 clears budget)",
            placeholder = "e.g. 20000",
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.testTag("budget_amount_input")
        )
        Text("Currency symbol", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MoneyUtils.CURRENCIES.forEach { sym ->
                PillChip(
                    label = sym,
                    selected = selectedCurrency == sym,
                    onClick = { selectedCurrency = sym }
                )
            }
        }
        PrimaryActionButton(
            text = "Save",
            onClick = {
                val b = MoneyUtils.parseDecimalInput(budgetText)?.coerceAtLeast(0.0) ?: 0.0
                onSave(b, selectedCurrency)
                onDismiss()
            },
            modifier = Modifier.testTag("save_budget_button")
        )
        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
            Text("Cancel", color = mc.mutedText)
        }
    }
}
