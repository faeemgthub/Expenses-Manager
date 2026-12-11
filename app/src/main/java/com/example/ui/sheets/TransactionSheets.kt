package com.example.ui.sheets

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.TransactionEntity
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalMoneyColors

enum class AddSheetMode { EXPENSE, INCOME, TRANSFER, SPLIT, SMS }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditTransactionSheetContent(
    uiState: ExpenseUiState,
    editing: TransactionEntity?,
    initialMode: AddSheetMode = AddSheetMode.EXPENSE,
    initialSmsText: String = "",
    onSaveTransaction: (TransactionEntity, TransactionEntity?) -> Unit,
    onQuickRepeat: (TransactionEntity) -> Unit,
    onSaveTransfer: (String, String, Double, String) -> Unit,
    onSaveSplit: (String, String, String, List<Pair<String, Double>>) -> Unit,
    onParseSms: (String) -> String?,
    onDismiss: () -> Unit
) {
    var mode by remember {
        mutableStateOf(
            when {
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
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (editing != null) "Edit" else "Add",
                style = MaterialTheme.typography.headlineSmall
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PillChip(
                    label = "Expense",
                    selected = mode == AddSheetMode.EXPENSE,
                    onClick = { mode = AddSheetMode.EXPENSE },
                    modifier = Modifier.testTag("mode_expense")
                )
                PillChip(
                    label = "Income",
                    selected = mode == AddSheetMode.INCOME,
                    onClick = { mode = AddSheetMode.INCOME },
                    modifier = Modifier.testTag("mode_income")
                )
                if (editing == null) {
                    PillChip(
                        label = "Transfer",
                        selected = mode == AddSheetMode.TRANSFER,
                        onClick = { mode = AddSheetMode.TRANSFER },
                        modifier = Modifier.testTag("mode_transfer")
                    )
                    PillChip(
                        label = "Split",
                        selected = mode == AddSheetMode.SPLIT,
                        onClick = { mode = AddSheetMode.SPLIT },
                        modifier = Modifier.testTag("mode_split")
                    )
                    PillChip(
                        label = "SMS",
                        selected = mode == AddSheetMode.SMS,
                        onClick = { mode = AddSheetMode.SMS },
                        modifier = Modifier.testTag("mode_sms")
                    )
                }
            }
        }

        when (mode) {
            AddSheetMode.EXPENSE, AddSheetMode.INCOME -> {
                ExpenseIncomeForm(
                    uiState = uiState,
                    editing = editing,
                    isIncome = mode == AddSheetMode.INCOME,
                    onSave = { tx ->
                        onSaveTransaction(tx, editing)
                        onDismiss()
                    },
                    onQuickRepeat = { tx ->
                        onQuickRepeat(tx)
                        onDismiss()
                    },
                    onDismiss = onDismiss
                )
            }
            AddSheetMode.TRANSFER -> {
                TransferForm(
                    uiState = uiState,
                    onSave = { from, to, amt, dt ->
                        onSaveTransfer(from, to, amt, dt)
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
            AddSheetMode.SMS -> {
                BankSmsForm(
                    initialText = initialSmsText,
                    onSubmit = { text ->
                        val err = onParseSms(text)
                        if (err == null) onDismiss()
                        err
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
    onSave: (TransactionEntity) -> Unit,
    onQuickRepeat: (TransactionEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val defaultDate = remember(editing, uiState.viewYear, uiState.viewMonth) {
        if (editing != null) editing.date
        else {
            val (cy, cm) = MoneyUtils.currentYearMonth()
            if (uiState.viewYear == cy && uiState.viewMonth == cm) MoneyUtils.todayYmd()
            else MoneyUtils.formatYmd(uiState.viewYear, uiState.viewMonth, 1)
        }
    }

    val initialCat = remember(editing, uiState.categories, uiState.prefs.lastCategory) {
        val candidate = if (editing != null && !editing.isIncome) editing.category else uiState.prefs.lastCategory
        if (uiState.categories.any { it.name == candidate }) candidate
        else uiState.categories.firstOrNull()?.name ?: "Food"
    }

    val accOptions = remember(uiState.accounts, uiState.cards) { uiState.accountOptions() }
    val initialPm = remember(editing, accOptions, uiState.prefs.lastPaymentMode) {
        val candidate = editing?.paymentMode?.ifBlank { null } ?: uiState.prefs.lastPaymentMode
        if (accOptions.any { it.key == candidate }) candidate
        else accOptions.firstOrNull()?.key ?: ""
    }

    var amountExpr by remember { mutableStateOf(editing?.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "") }
    var selectedCategory by remember { mutableStateOf(initialCat) }
    var note by remember { mutableStateOf(editing?.note ?: "") }
    var tags by remember { mutableStateOf(editing?.tags ?: "") }
    var paymentMode by remember { mutableStateOf(initialPm) }
    var date by remember { mutableStateOf(defaultDate) }
    var errorMsg by remember { mutableStateOf("") }

    // Recent repeat chips (up to 4 unique recent expenses when adding new)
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

    if (recentRepeats.isNotEmpty() && !isIncome) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            recentRepeats.forEach { item ->
                PillChip(
                    label = "${item.note} ${MoneyUtils.formatMoney(item.amount, uiState.currency)}",
                    selected = false,
                    onClick = { onQuickRepeat(item) }
                )
            }
        }
    }

    // Amount Display Box
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = mc.surfacePill
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = uiState.currency,
                fontFamily = JetBrainsMono,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = mc.mutedText
            )
            Text(
                text = amountExpr.ifEmpty { "0" },
                fontFamily = JetBrainsMono,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = if (amountExpr.isEmpty()) mc.mutedText else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("amount_display")
            )
        }
    }

    CalculatorKeypad(
        onKeyPress = { key ->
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

    if (!isIncome) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            uiState.categories.forEach { cat ->
                PillChip(
                    label = "${cat.emoji} ${cat.name}",
                    selected = selectedCategory == cat.name,
                    onClick = { selectedCategory = cat.name }
                )
            }
        }
    }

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
        placeholder = "Note (optional)",
        modifier = Modifier.testTag("tx_note_input")
    )

    MoneyTextField(
        value = tags,
        onValueChange = { tags = it.take(60) },
        label = "",
        placeholder = "Tags, e.g. goa-trip, work",
        modifier = Modifier.testTag("tx_tags_input")
    )

    if (accOptions.isNotEmpty()) {
        val currentIdx = accOptions.indexOfFirst { it.key == paymentMode }.coerceAtLeast(0)
        MoneyDropdown(
            label = "Account / Card",
            selectedLabel = accOptions[currentIdx].label,
            options = accOptions.map { it.label },
            onSelect = { idx -> paymentMode = accOptions[idx].key }
        )
    }

    DatePickerField(
        label = "Date",
        dateYmd = date,
        onDateSelected = { date = it }
    )

    if (errorMsg.isNotEmpty()) {
        Text(text = errorMsg, color = mc.danger, style = MaterialTheme.typography.bodySmall)
    }

    PrimaryActionButton(
        text = if (editing != null) "Save changes" else if (isIncome) "Save income" else "Save expense",
        onClick = {
            val evaluated = MoneyUtils.evalMathExpression(amountExpr)
            if (evaluated == null || evaluated <= 0.0) {
                errorMsg = "Enter an amount greater than 0."
                return@PrimaryActionButton
            }
            val tx = TransactionEntity(
                id = editing?.id ?: System.currentTimeMillis(),
                amount = evaluated,
                category = if (isIncome) "Income" else selectedCategory,
                isIncome = isIncome,
                note = note.trim(),
                tags = tags.trim(),
                date = date.ifBlank { MoneyUtils.todayYmd() },
                paymentMode = paymentMode,
                ref = editing?.ref
            )
            onSave(tx)
        },
        modifier = Modifier.testTag("save_tx_button")
    )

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
    onSave: (String, String, Double, String) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val options = remember(uiState.accounts, uiState.cards) { uiState.accountOptions() }
    var fromIdx by remember { mutableIntStateOf(0) }
    var toIdx by remember { mutableIntStateOf(if (options.size > 1) 1 else 0) }
    var amountText by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(MoneyUtils.todayYmd()) }
    var errorMsg by remember { mutableStateOf("") }

    if (options.isNotEmpty()) {
        MoneyDropdown(
            label = "From",
            selectedLabel = options.getOrElse(fromIdx) { options.first() }.label,
            options = options.map { it.label },
            onSelect = { fromIdx = it }
        )
        MoneyDropdown(
            label = "To",
            selectedLabel = options.getOrElse(toIdx) { options.first() }.label,
            options = options.map { it.label },
            onSelect = { toIdx = it }
        )
    }

    MoneyTextField(
        value = amountText,
        onValueChange = { amountText = it; errorMsg = "" },
        label = "Amount (math allowed)",
        placeholder = "e.g. 5000",
        keyboardType = KeyboardType.Text
    )

    DatePickerField(
        label = "Date",
        dateYmd = date,
        onDateSelected = { date = it }
    )

    if (errorMsg.isNotEmpty()) {
        Text(errorMsg, color = mc.danger, style = MaterialTheme.typography.bodySmall)
    }

    PrimaryActionButton(
        text = "Transfer",
        onClick = {
            if (options.size < 2) {
                errorMsg = "Add at least two accounts first."
                return@PrimaryActionButton
            }
            val amt = MoneyUtils.evalMathExpression(amountText)
            val fromKey = options[fromIdx].key
            val toKey = options[toIdx].key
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
    var pmIdx by remember {
        mutableIntStateOf(accOptions.indexOfFirst { it.key == uiState.prefs.lastPaymentMode }.coerceAtLeast(0))
    }
    var c1 by remember { mutableIntStateOf(catNames.indexOf("Food").coerceAtLeast(0)) }
    var a1 by remember { mutableStateOf("") }
    var c2 by remember { mutableIntStateOf(catNames.indexOf("Shopping").coerceAtLeast(0)) }
    var a2 by remember { mutableStateOf("") }
    var c3 by remember { mutableIntStateOf(catNames.indexOf("Other").coerceAtLeast(0)) }
    var a3 by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    MoneyTextField(value = note, onValueChange = { note = it }, label = "Note (optional)", placeholder = "Supermarket")
    DatePickerField(label = "Date", dateYmd = date, onDateSelected = { date = it })
    if (accOptions.isNotEmpty()) {
        MoneyDropdown(
            label = "Paid from",
            selectedLabel = accOptions[pmIdx].label,
            options = accOptions.map { it.label },
            onSelect = { pmIdx = it }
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
            val pmKey = accOptions.getOrNull(pmIdx)?.key ?: ""
            onSave(note.trim(), date.ifBlank { MoneyUtils.todayYmd() }, pmKey, parts)
        },
        modifier = Modifier.testTag("save_split_button")
    )
    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
        Text("Cancel", color = mc.mutedText)
    }
}

@Composable
fun BankSmsForm(
    initialText: String = "",
    onSubmit: (String) -> String?,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    var smsText by remember { mutableStateOf(initialText) }
    var errorMsg by remember { mutableStateOf("") }

    Text("Paste bank SMS", style = MaterialTheme.typography.titleMedium)
    MoneyTextField(
        value = smsText,
        onValueChange = { smsText = it; errorMsg = "" },
        label = "Messages (blank line between each)",
        placeholder = "Rs. 450 debited at Swiggy on 11-12-2026...",
        singleLine = false,
        minLines = 5
    )
    if (errorMsg.isNotEmpty()) {
        Text(errorMsg, color = mc.danger, style = MaterialTheme.typography.bodySmall)
    }
    PrimaryActionButton(
        text = "Add",
        onClick = {
            val err = onSubmit(smsText)
            if (err != null) errorMsg = err
        },
        modifier = Modifier.testTag("import_sms_button")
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
        mutableStateOf(if (currentBudget > 0) (if (currentBudget % 1.0 == 0.0) currentBudget.toLong().toString() else currentBudget.toString()) else "")
    }
    var curIdx by remember { mutableIntStateOf(MoneyUtils.CURRENCIES.indexOf(currentCurrency).coerceAtLeast(0)) }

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
        MoneyDropdown(
            label = "Currency symbol",
            selectedLabel = MoneyUtils.CURRENCIES[curIdx],
            options = MoneyUtils.CURRENCIES,
            onSelect = { curIdx = it }
        )
        PrimaryActionButton(
            text = "Save",
            onClick = {
                val b = budgetText.trim().toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                onSave(b, MoneyUtils.CURRENCIES[curIdx])
                onDismiss()
            },
            modifier = Modifier.testTag("save_budget_button")
        )
        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
            Text("Cancel", color = mc.mutedText)
        }
    }
}
