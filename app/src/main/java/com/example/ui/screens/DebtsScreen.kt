package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.CreditCardEntity
import com.example.data.IouEntity
import com.example.data.LoanEntity
import com.example.domain.MoneyUtils
import com.example.ui.AlertBannerItem
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.theme.LocalMoneyColors
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

sealed class DebtSheetState {
    data object ChooseType : DebtSheetState()
    data class EditLoan(val loan: LoanEntity?) : DebtSheetState()
    data class EditCard(val card: CreditCardEntity?) : DebtSheetState()
    data class PayEmi(val loan: LoanEntity) : DebtSheetState()
    data class PayCard(val card: CreditCardEntity) : DebtSheetState()
    data object AddIou : DebtSheetState()
    data class SettleIou(val iou: IouEntity) : DebtSheetState()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtsScreen(
    uiState: ExpenseUiState,
    alerts: List<AlertBannerItem>,
    listState: LazyListState,
    activeSheet: DebtSheetState?,
    onOpenSheet: (DebtSheetState) -> Unit,
    onDismissSheet: () -> Unit,
    onSaveLoan: (LoanEntity) -> Unit,
    onDeleteLoan: (Long) -> Unit,
    onPayEmi: (LoanEntity, Double, Double, String) -> Unit,
    onSaveCard: (CreditCardEntity) -> Unit,
    onDeleteCard: (Long) -> Unit,
    onPayCard: (CreditCardEntity, Double, Boolean) -> Unit,
    onAddIou: (String, Double, Boolean, String, String, String) -> Unit,
    onSettleIou: (IouEntity, String) -> Unit,
    onDeleteIou: (IouEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var armedDeleteId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(armedDeleteId) {
        if (armedDeleteId != null) {
            delay(3000)
            armedDeleteId = null
        }
    }

    val totalLoans = uiState.loans.sumOf { it.outstanding }
    val totalCards = uiState.cards.sumOf { it.outstanding }
    val monthlyEmi = uiState.loans.filter { it.outstanding > 0 }.sumOf { it.emi }
    val unsettledIous = uiState.ious.filter { !it.isSettled }
    val toReceive = unsettledIous.filter { it.isLent }.sumOf { it.amount }
    val toPay = unsettledIous.filter { !it.isLent }.sumOf { it.amount }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (alerts.isNotEmpty()) {
            item(key = "alerts") {
                Column { alerts.forEach { AlertBanner(it) } }
            }
        }

        // Total Owed Summary
        item(key = "summary") {
            MoneyCard {
                Text("Total owed", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = MoneyUtils.formatMoney(totalLoans + totalCards, uiState.currency),
                    style = MaterialTheme.typography.displaySmall,
                    modifier = Modifier.testTag("total_owed_amount")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Loans ${MoneyUtils.formatMoney(totalLoans, uiState.currency)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    Text(
                        "Cards ${MoneyUtils.formatMoney(totalCards, uiState.currency)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "EMIs due each month: ${MoneyUtils.formatMoney(monthlyEmi, uiState.currency)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
            }
        }

        // Loans Header & List
        item(key = "loans_hdr") { SectionHeading("Loans") }
        if (uiState.loans.isEmpty()) {
            item(key = "loans_empty") {
                EmptyStateBox(
                    icon = Icons.Rounded.AccountBalance,
                    title = "No loans added.",
                    subtitle = "Tap + Add to track an EMI or loan."
                )
            }
        } else {
            items(uiState.loans, key = { "loan_${it.id}" }) { loan ->
                val repaidRatio = if (loan.originalAmount > 0) {
                    ((1.0 - loan.outstanding / loan.originalAmount).coerceIn(0.0, 1.0)).toFloat()
                } else null
                val due = MoneyUtils.dueInfo(loan.dueDay)
                val isArmed = armedDeleteId == loan.id

                MoneyCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(loan.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(MoneyUtils.formatMoney(loan.outstanding, uiState.currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    if (repaidRatio != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        AnimatedProgressBar(fraction = repaidRatio, color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("${(repaidRatio * 100).roundToInt()}% repaid", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "EMI ${MoneyUtils.formatMoney(loan.emi, uiState.currency)}" +
                            if (loan.interestRate > 0) " · ${loan.interestRate}% p.a." else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    Text(
                        text = if (loan.outstanding > 0) due.label else "Fully repaid 🎉",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (loan.outstanding > 0 && due.daysUntil <= 3) mc.danger else mc.mutedText
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (loan.outstanding > 0) {
                            TextButton(onClick = { onOpenSheet(DebtSheetState.PayEmi(loan)) }) {
                                Text("Pay EMI")
                            }
                        }
                        TextButton(onClick = { onOpenSheet(DebtSheetState.EditLoan(loan)) }) {
                            Text("Edit")
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            if (isArmed) {
                                armedDeleteId = null
                                onDeleteLoan(loan.id)
                            } else armedDeleteId = loan.id
                        }) {
                            Text(
                                text = if (isArmed) "Sure?" else "Delete",
                                color = if (isArmed) mc.danger else mc.mutedText
                            )
                        }
                    }
                }
            }
        }

        // Credit Cards Header & List
        item(key = "cards_hdr") { SectionHeading("Credit cards") }
        if (uiState.cards.isEmpty()) {
            item(key = "cards_empty") {
                EmptyStateBox(
                    icon = Icons.Rounded.CreditCard,
                    title = "No cards added.",
                    subtitle = "Tap + Add to monitor limit and bill due date."
                )
            }
        } else {
            items(uiState.cards, key = { "card_${it.id}" }) { card ->
                val util = if (card.creditLimit > 0) (card.outstanding / card.creditLimit).toFloat() else null
                val due = MoneyUtils.dueInfo(card.dueDay)
                val isArmed = armedDeleteId == card.id

                MoneyCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = card.name + if (card.last4.isNotBlank()) " ••${card.last4}" else "",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = MoneyUtils.formatMoney(card.outstanding, uiState.currency),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (util != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        AnimatedProgressBar(
                            fraction = util.coerceAtMost(1f),
                            color = if (util > 0.7f) mc.danger else MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${(util * 100).roundToInt()}% of ${MoneyUtils.formatMoney(card.creditLimit, uiState.currency)} limit used · " +
                                "${MoneyUtils.formatMoney(max(0.0, card.creditLimit - card.outstanding), uiState.currency)} available",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (card.outstanding > 0) due.label else "No bill pending",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (card.outstanding > 0 && due.daysUntil <= 3) mc.danger else mc.mutedText
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(onClick = { onOpenSheet(DebtSheetState.PayCard(card)) }) {
                            Text("Pay bill")
                        }
                        TextButton(onClick = { onOpenSheet(DebtSheetState.EditCard(card)) }) {
                            Text("Edit")
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            if (isArmed) {
                                armedDeleteId = null
                                onDeleteCard(card.id)
                            } else armedDeleteId = card.id
                        }) {
                            Text(
                                text = if (isArmed) "Sure?" else "Delete",
                                color = if (isArmed) mc.danger else mc.mutedText
                            )
                        }
                    }
                }
            }
        }

        // IOUs Section
        item(key = "ious_hdr") { SectionHeading("IOUs") }
        item(key = "iou_summary") {
            MoneyCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("To receive", style = MaterialTheme.typography.bodyMedium, color = mc.mutedText)
                    Text(MoneyUtils.formatMoney(toReceive, uiState.currency), fontWeight = FontWeight.Bold, color = mc.income)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("To pay", style = MaterialTheme.typography.bodyMedium, color = mc.mutedText)
                    Text(MoneyUtils.formatMoney(toPay, uiState.currency), fontWeight = FontWeight.Bold, color = mc.danger)
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = mc.dividerLine)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Net", style = MaterialTheme.typography.bodyMedium, color = mc.mutedText)
                    Text(MoneyUtils.formatMoney(toReceive - toPay, uiState.currency), fontWeight = FontWeight.Bold)
                }
            }
        }

        items(unsettledIous, key = { "iou_${it.id}" }) { iou ->
            MoneyCard(contentPadding = 14.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(iou.person, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = (if (iou.isLent) "Lent" else "Borrowed") +
                                (if (iou.note.isNotBlank()) " · ${iou.note}" else "") + " · ${iou.date}",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                    Text(
                        text = MoneyUtils.formatMoney(iou.amount, uiState.currency),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { onOpenSheet(DebtSheetState.SettleIou(iou)) }) {
                        Text("Settle")
                    }
                    TextButton(onClick = { onDeleteIou(iou) }) {
                        Text("✕", color = mc.mutedText)
                    }
                }
            }
        }

        item(key = "add_iou_btn") {
            TextButton(
                onClick = { onOpenSheet(DebtSheetState.AddIou) },
                modifier = Modifier.testTag("add_iou_button")
            ) {
                Text("+ Add IOU", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (activeSheet != null) {
        ModalBottomSheet(
            onDismissRequest = onDismissSheet,
            containerColor = mc.cardBackground
        ) {
            DebtBottomSheetHost(
                sheet = activeSheet,
                uiState = uiState,
                onSelectType = onOpenSheet,
                onSaveLoan = { onSaveLoan(it); onDismissSheet() },
                onPayEmi = { loan, emi, extra, dt -> onPayEmi(loan, emi, extra, dt); onDismissSheet() },
                onSaveCard = { onSaveCard(it); onDismissSheet() },
                onPayCard = { card, amt, log -> onPayCard(card, amt, log); onDismissSheet() },
                onAddIou = { who, amt, lent, note, dt, acc -> onAddIou(who, amt, lent, note, dt, acc); onDismissSheet() },
                onSettleIou = { iou, acc -> onSettleIou(iou, acc); onDismissSheet() },
                onDismiss = onDismissSheet
            )
        }
    }
}

@Composable
private fun DebtBottomSheetHost(
    sheet: DebtSheetState,
    uiState: ExpenseUiState,
    onSelectType: (DebtSheetState) -> Unit,
    onSaveLoan: (LoanEntity) -> Unit,
    onPayEmi: (LoanEntity, Double, Double, String) -> Unit,
    onSaveCard: (CreditCardEntity) -> Unit,
    onPayCard: (CreditCardEntity, Double, Boolean) -> Unit,
    onAddIou: (String, Double, Boolean, String, String, String) -> Unit,
    onSettleIou: (IouEntity, String) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (sheet) {
            is DebtSheetState.ChooseType -> {
                Text("Add", style = MaterialTheme.typography.headlineSmall)
                PrimaryActionButton(
                    text = "Add a loan",
                    onClick = { onSelectType(DebtSheetState.EditLoan(null)) },
                    modifier = Modifier.testTag("choose_add_loan")
                )
                OutlinedButton(
                    onClick = { onSelectType(DebtSheetState.EditCard(null)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("choose_add_card")
                ) {
                    Text("Add a credit card", fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel", color = mc.mutedText)
                }
            }
            is DebtSheetState.EditLoan -> {
                val o = sheet.loan
                var name by remember { mutableStateOf(o?.name ?: "") }
                var orig by remember { mutableStateOf(o?.originalAmount?.takeIf { it > 0 }?.toString() ?: "") }
                var out by remember { mutableStateOf(o?.outstanding?.toString() ?: "") }
                var emi by remember { mutableStateOf(o?.emi?.toString() ?: "") }
                var rate by remember { mutableStateOf(o?.interestRate?.takeIf { it > 0 }?.toString() ?: "") }
                var day by remember { mutableStateOf(o?.dueDay?.toString() ?: "") }
                var err by remember { mutableStateOf("") }

                Text(if (o != null) "Edit loan" else "Add loan", style = MaterialTheme.typography.headlineSmall)
                MoneyTextField(name, { name = it }, "Loan name", placeholder = "Home loan")
                MoneyTextField(orig, { orig = it }, "Original amount (optional)", keyboardType = KeyboardType.Decimal)
                MoneyTextField(out, { out = it }, "Outstanding amount", keyboardType = KeyboardType.Decimal)
                MoneyTextField(emi, { emi = it }, "Monthly EMI", keyboardType = KeyboardType.Decimal)
                MoneyTextField(rate, { rate = it }, "Interest rate % per year (optional)", keyboardType = KeyboardType.Decimal)
                MoneyTextField(day, { day = it }, "EMI day of month (1–31)", keyboardType = KeyboardType.Number)
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Save", onClick = {
                    val outVal = out.toDoubleOrNull()
                    val emiVal = emi.toDoubleOrNull()
                    val dayVal = day.toIntOrNull()
                    when {
                        name.isBlank() || outVal == null || outVal < 0 -> err = "Enter a name and the outstanding amount."
                        dayVal == null || dayVal !in 1..31 -> err = "Day must be between 1 and 31."
                        emiVal == null || emiVal <= 0 -> err = "Enter the monthly EMI."
                        else -> onSaveLoan(
                            LoanEntity(
                                id = o?.id ?: System.currentTimeMillis(),
                                name = name.trim(),
                                originalAmount = orig.toDoubleOrNull() ?: 0.0,
                                outstanding = outVal,
                                emi = emiVal,
                                interestRate = rate.toDoubleOrNull() ?: 0.0,
                                dueDay = dayVal
                            )
                        )
                    }
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.EditCard -> {
                val o = sheet.card
                var name by remember { mutableStateOf(o?.name ?: "") }
                var last4 by remember { mutableStateOf(o?.last4 ?: "") }
                var limit by remember { mutableStateOf(o?.creditLimit?.takeIf { it > 0 }?.toString() ?: "") }
                var out by remember { mutableStateOf(o?.outstanding?.toString() ?: "") }
                var day by remember { mutableStateOf(o?.dueDay?.toString() ?: "") }
                var err by remember { mutableStateOf("") }

                Text(if (o != null) "Edit credit card" else "Add credit card", style = MaterialTheme.typography.headlineSmall)
                MoneyTextField(name, { name = it }, "Card name", placeholder = "HDFC Regalia")
                MoneyTextField(last4, { last4 = it.filter(Char::isDigit).take(4) }, "Last 4 digits (optional)", placeholder = "1234", keyboardType = KeyboardType.Number)
                MoneyTextField(limit, { limit = it }, "Credit limit", keyboardType = KeyboardType.Decimal)
                MoneyTextField(out, { out = it }, "Outstanding amount", keyboardType = KeyboardType.Decimal)
                MoneyTextField(day, { day = it }, "Bill due day of month (1–31)", keyboardType = KeyboardType.Number)
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Save", onClick = {
                    val outVal = out.toDoubleOrNull()
                    val dayVal = day.toIntOrNull()
                    when {
                        name.isBlank() || outVal == null || outVal < 0 -> err = "Enter a name and the outstanding amount."
                        dayVal == null || dayVal !in 1..31 -> err = "Day must be between 1 and 31."
                        else -> onSaveCard(
                            CreditCardEntity(
                                id = o?.id ?: System.currentTimeMillis(),
                                name = name.trim(),
                                last4 = last4,
                                creditLimit = limit.toDoubleOrNull() ?: 0.0,
                                outstanding = outVal,
                                dueDay = dayVal
                            )
                        )
                    }
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.PayEmi -> {
                var emiAmt by remember { mutableStateOf(sheet.loan.emi.toString()) }
                var extraAmt by remember { mutableStateOf("0") }
                var date by remember { mutableStateOf(MoneyUtils.todayYmd()) }
                var err by remember { mutableStateOf("") }

                Text("Pay EMI: ${sheet.loan.name}", style = MaterialTheme.typography.headlineSmall)
                MoneyTextField(emiAmt, { emiAmt = it }, "EMI amount", keyboardType = KeyboardType.Decimal)
                MoneyTextField(extraAmt, { extraAmt = it }, "Extra prepayment (optional)", keyboardType = KeyboardType.Decimal)
                DatePickerField("Date", date, { date = it })
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Confirm payment", onClick = {
                    val a = emiAmt.toDoubleOrNull()
                    val x = extraAmt.toDoubleOrNull() ?: 0.0
                    if (a == null || a <= 0) err = "Enter the EMI amount."
                    else onPayEmi(sheet.loan, a, max(0.0, x), date.ifBlank { MoneyUtils.todayYmd() })
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.PayCard -> {
                var payAmt by remember { mutableStateOf(sheet.card.outstanding.toString()) }
                var logLedger by remember { mutableStateOf(false) }
                var err by remember { mutableStateOf("") }

                Text("Pay ${sheet.card.name}", style = MaterialTheme.typography.headlineSmall)
                Text("Outstanding ${MoneyUtils.formatMoney(sheet.card.outstanding, uiState.currency)}", color = mc.mutedText)
                MoneyTextField(payAmt, { payAmt = it }, "Payment amount", keyboardType = KeyboardType.Decimal)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = logLedger, onCheckedChange = { logLedger = it })
                    Text("Also log this payment in the ledger as a Bills entry", style = MaterialTheme.typography.bodyMedium)
                }
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Record payment", onClick = {
                    val a = payAmt.toDoubleOrNull()
                    if (a == null || a <= 0) err = "Enter an amount greater than 0."
                    else onPayCard(sheet.card, a, logLedger)
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.AddIou -> {
                val options = uiState.accountOptions()
                var typeIdx by remember { mutableIntStateOf(0) }
                var person by remember { mutableStateOf("") }
                var amount by remember { mutableStateOf("") }
                var note by remember { mutableStateOf("") }
                var date by remember { mutableStateOf(MoneyUtils.todayYmd()) }
                var accIdx by remember { mutableIntStateOf(options.indexOfFirst { it.key == uiState.prefs.lastPaymentMode }.coerceAtLeast(0)) }
                var err by remember { mutableStateOf("") }

                Text("New IOU", style = MaterialTheme.typography.headlineSmall)
                MoneyDropdown(
                    label = "Type",
                    selectedLabel = if (typeIdx == 0) "Lent (they owe me)" else "Borrowed (I owe them)",
                    options = listOf("Lent (they owe me)", "Borrowed (I owe them)"),
                    onSelect = { typeIdx = it }
                )
                MoneyTextField(person, { person = it }, "Person", placeholder = "Alex")
                MoneyTextField(amount, { amount = it }, "Amount (math allowed)")
                MoneyTextField(note, { note = it }, "Note (optional)")
                DatePickerField("Date", date, { date = it })
                if (options.isNotEmpty()) {
                    MoneyDropdown("Account used", options[accIdx].label, options.map { it.label }, { accIdx = it })
                }
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Add", onClick = {
                    val a = MoneyUtils.evalMathExpression(amount)
                    if (person.isBlank() || a == null || a <= 0) err = "Enter a name and amount."
                    else onAddIou(
                        person.trim(),
                        a,
                        typeIdx == 0,
                        note.trim(),
                        date.ifBlank { MoneyUtils.todayYmd() },
                        options.getOrNull(accIdx)?.key ?: ""
                    )
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.SettleIou -> {
                val options = uiState.accountOptions()
                var accIdx by remember { mutableIntStateOf(options.indexOfFirst { it.key == sheet.iou.accountKey }.coerceAtLeast(0)) }
                Text("Settle with ${sheet.iou.person}", style = MaterialTheme.typography.headlineSmall)
                if (options.isNotEmpty()) {
                    MoneyDropdown(
                        label = if (sheet.iou.isLent) "Received into" else "Paid from",
                        selectedLabel = options[accIdx].label,
                        options = options.map { it.label },
                        onSelect = { accIdx = it }
                    )
                }
                PrimaryActionButton("Settle", onClick = {
                    onSettleIou(sheet.iou, options.getOrNull(accIdx)?.key ?: "")
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
        }
    }
}
