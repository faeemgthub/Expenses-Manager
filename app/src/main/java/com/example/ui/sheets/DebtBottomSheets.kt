package com.example.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AccountEntity
import com.example.data.AssetEntity
import com.example.data.CreditCardEntity
import com.example.data.InsuranceEntity
import com.example.data.IouEntity
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.screens.DebtSheetState
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.parseHexColor
import kotlin.math.max
import kotlin.math.min

@Composable
fun DebtBottomSheetHost(
    sheet: DebtSheetState,
    uiState: ExpenseUiState,
    onSelectType: (DebtSheetState) -> Unit,
    onSpendOnCard: (CreditCardEntity) -> Unit,
    onEditTransaction: (TransactionEntity) -> Unit,
    onDeleteTransaction: (TransactionEntity) -> Unit,
    onSaveAccount: (Long?, String, Double) -> Unit,
    onSaveAccountFull: ((AccountEntity) -> Unit)? = null,
    onSaveLoan: (LoanEntity) -> Unit,
    onDeleteLoan: (Long) -> Unit = {},
    onPayEmi: (LoanEntity, Double, Double, String, String) -> Unit,
    onPayEmiDetailed: ((LoanEntity, Double, Double, String, String, Double, Double, Double?) -> Unit)? = null,
    onSaveCard: (CreditCardEntity) -> Unit,
    onPayCard: (CreditCardEntity, Double, Boolean, String, String) -> Unit,
    onAddCardOutstanding: (CreditCardEntity, Double, String, String, String, Boolean) -> Unit,
    onAddIou: (String, Double, Boolean, String, String, String) -> Unit,
    onSettleIou: (IouEntity, String) -> Unit,
    onSaveInsurance: (InsuranceEntity) -> Unit,
    onPayInsurancePremium: (InsuranceEntity, Double, String, String) -> Unit,
    onSaveAsset: (AssetEntity) -> Unit = {},
    onDeleteAsset: (Long) -> Unit = {},
    onAddLoanRateChange: (Long, String, Double, String) -> Unit = { _, _, _, _ -> },
    onDeleteLoanRateChange: (Long) -> Unit = {},
    onSaveSplitGroup: (Long?, String, String, List<String>) -> Unit = { _, _, _, _ -> },
    onDeleteSplitGroup: (Long) -> Unit = {},
    onAddSplitExpense: (com.example.data.SplitGroupEntity, String, Double, String, String, String, com.example.domain.SplitMode, List<com.example.domain.ComputedSplitShare>, String) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onRecordSplitSettlement: (com.example.data.SplitGroupEntity, String, String, Double, String, String) -> Unit = { _, _, _, _, _, _ -> },
    onDeleteSplitExpense: (com.example.data.SplitExpenseEntity) -> Unit = {},
    onExportSplitSettlementPdf: (com.example.data.SplitGroupEntity) -> Unit = {},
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
                Text("Add Account, Card, Loan or Insurance", style = MaterialTheme.typography.headlineSmall)
                PrimaryActionButton(
                    text = "Add a credit card",
                    onClick = { onSelectType(DebtSheetState.EditCard(null)) },
                    modifier = Modifier.testTag("choose_add_card")
                )
                OutlinedButton(
                    onClick = { onSelectType(DebtSheetState.EditAccount(null)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("choose_add_account")
                ) {
                    Text("Add a bank / cash account", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { onSelectType(DebtSheetState.EditLoan(null)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("choose_add_loan")
                ) {
                    Text("Add a loan", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { onSelectType(DebtSheetState.EditInsurance(null)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("choose_add_insurance")
                ) {
                    Text("Add an insurance policy", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { onSelectType(DebtSheetState.EditAsset(null)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("choose_add_asset")
                ) {
                    Text("Add an asset (Property, Gold, FD, MF)", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { onSelectType(DebtSheetState.EditSplitGroup(null)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("choose_add_split_group")
                ) {
                    Text("Create a Trip / Household split group", fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel", color = mc.mutedText)
                }
            }
            is DebtSheetState.EditSplitGroup -> {
                EditSplitGroupSheetContent(
                    existing = sheet.group,
                    onSave = onSaveSplitGroup,
                    onDeleteGroup = onDeleteSplitGroup,
                    onDismiss = onDismiss
                )
            }
            is DebtSheetState.SplitGroupDetail -> {
                val grp = uiState.splitGroups.firstOrNull { it.id == sheet.groupId }
                if (grp == null) {
                    Text("Split group not found", color = mc.mutedText)
                } else {
                    SplitGroupDetailSheetContent(
                        group = grp,
                        uiState = uiState,
                        onAddExpense = onAddSplitExpense,
                        onRecordSettlement = onRecordSplitSettlement,
                        onDeleteExpense = onDeleteSplitExpense,
                        onEditGroup = { onSelectType(DebtSheetState.EditSplitGroup(grp)) },
                        onExportPdf = { onExportSplitSettlementPdf(grp) },
                        onClose = onDismiss
                    )
                }
            }
            is DebtSheetState.EditAsset -> {
                AddEditAssetSheetContent(
                    existing = sheet.asset,
                    loans = uiState.loans,
                    onSave = onSaveAsset,
                    onDelete = onDeleteAsset,
                    onDismiss = onDismiss
                )
            }
            is DebtSheetState.EditInsurance -> {
                AddEditInsuranceSheetContent(
                    existing = sheet.insurance,
                    presetType = sheet.presetType,
                    uiState = uiState,
                    onSave = onSaveInsurance,
                    onDismiss = onDismiss
                )
            }
            is DebtSheetState.PayInsurance -> {
                PayInsurancePremiumSheetContent(
                    insurance = sheet.insurance,
                    uiState = uiState,
                    onPayPremium = onPayInsurancePremium,
                    onDismiss = onDismiss
                )
            }
            is DebtSheetState.InsuranceDetail -> {
                val ins = uiState.insurances.firstOrNull { it.id == sheet.insuranceId }
                if (ins == null) {
                    Text("Insurance policy not found", color = mc.mutedText)
                } else {
                    InsuranceDetailSheetContent(
                        insurance = ins,
                        uiState = uiState,
                        onPayPremium = { onSelectType(DebtSheetState.PayInsurance(ins)) },
                        onEditInsurance = { onSelectType(DebtSheetState.EditInsurance(ins)) },
                        onClose = onDismiss
                    )
                }
            }
            is DebtSheetState.EditAccount -> {
                val acc = sheet.account
                var name by remember(acc) { mutableStateOf(acc?.name ?: "") }
                var bal by remember(acc) { mutableStateOf(acc?.balance?.toString() ?: "0") }
                var institution by remember(acc) { mutableStateOf(acc?.institutionName ?: "") }
                var accType by remember(acc) { mutableStateOf(acc?.accountType?.ifBlank { "Bank" } ?: "Bank") }
                var last4 by remember(acc) { mutableStateOf(acc?.accountLast4 ?: "") }
                var err by remember { mutableStateOf("") }

                Text(
                    text = if (acc == null) "New account" else "Edit account",
                    style = MaterialTheme.typography.headlineSmall
                )
                MoneyTextField(name, { name = it }, "Account name", placeholder = "SBI Savings, HDFC Bank, Cash")
                MoneyTextField(bal, { bal = it }, "Current balance", keyboardType = KeyboardType.Decimal)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Bank", "Cash", "Wallet", "FD/RD").forEach { t ->
                        PillChip(label = t, selected = accType == t, onClick = { accType = t })
                    }
                }
                MoneyTextField(institution, { institution = it.take(50) }, "Institution / Bank (optional)", placeholder = "e.g. SBI, HDFC")
                MoneyTextField(last4, { last4 = it.filter(Char::isDigit).take(4) }, "Last 4 digits (optional)", placeholder = "e.g. 4821", keyboardType = KeyboardType.Number)
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Save", onClick = {
                    val b = MoneyUtils.parseDecimalInput(bal)
                    if (name.isBlank() || b == null) err = "Enter an account name and valid balance."
                    else if (onSaveAccountFull != null) {
                        onSaveAccountFull(
                            AccountEntity(
                                id = acc?.id ?: com.example.domain.IdGenerator.nextId(),
                                name = name.trim(),
                                balance = MoneyUtils.round2(b),
                                accountType = accType,
                                institutionName = institution.trim(),
                                accountLast4 = last4.trim(),
                                lastReconciledAt = acc?.lastReconciledAt ?: 0L
                            )
                        )
                    } else {
                        onSaveAccount(acc?.id, name.trim(), b)
                    }
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel", color = mc.mutedText)
                }
            }
            is DebtSheetState.LoanDetail -> {
                val loan = uiState.loans.firstOrNull { it.id == sheet.loanId }
                if (loan == null) {
                    Text("Loan not found", color = mc.mutedText)
                } else {
                    LoanDetailSheetContent(
                        loan = loan,
                        currency = uiState.currency,
                        hideBalances = uiState.hideBalances,
                        transactions = uiState.transactions,
                        rateChanges = uiState.loanRateChanges,
                        onAddRateChange = { dateYmd, newRate, note ->
                            onAddLoanRateChange(loan.id, dateYmd, newRate, note)
                        },
                        onDeleteRateChange = onDeleteLoanRateChange,
                        onPayEmi = { onSelectType(DebtSheetState.PayEmi(loan)) },
                        onEditLoan = { onSelectType(DebtSheetState.EditLoan(loan)) },
                        onClose = onDismiss
                    )
                }
            }
            is DebtSheetState.CardDetail -> {
                val card = uiState.cards.firstOrNull { it.id == sheet.cardId }
                if (card == null) {
                    Text("Card not found", color = mc.mutedText)
                } else {
                    val cardTxs = uiState.transactionsForCard(card.id)
                    val curMonthKey = MoneyUtils.yearMonthKey(uiState.viewYear, uiState.viewMonth)
                    val monthCardSpend = cardTxs
                        .filter { it.paymentMode == "c:${card.id}" && it.date.startsWith(curMonthKey) }
                        .sumOf { it.amount }
                    val availableLimit = max(0.0, MoneyUtils.subMoney(card.creditLimit, card.outstanding))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = card.name + if (card.last4.isNotBlank()) " ••${card.last4}" else "",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Due ${MoneyUtils.formatMoney(card.outstanding, uiState.currency)} · This month ${MoneyUtils.formatMoney(monthCardSpend, uiState.currency)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                            if (card.creditLimit > 0.0 || card.statementBalance > 0.0 || card.minDue > 0.0) {
                                val meta = buildList {
                                    if (card.creditLimit > 0.0) add("Avail ${MoneyUtils.formatMoney(availableLimit, uiState.currency)} / ${MoneyUtils.formatMoney(card.creditLimit, uiState.currency)}")
                                    if (card.statementBalance > 0.0) add("Stmt ${MoneyUtils.formatMoney(card.statementBalance, uiState.currency)}")
                                    if (card.minDue > 0.0) add("Min due ${MoneyUtils.formatMoney(card.minDue, uiState.currency)}")
                                    if (card.billingCycleDay in 1..31) add("Cycle day ${card.billingCycleDay}")
                                }.joinToString(" · ")
                                Text(meta, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onSpendOnCard(card) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) { Text("+ Spend") }
                        OutlinedButton(
                            onClick = { onSelectType(DebtSheetState.AddCardOutstanding(card)) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) { Text("+ Due") }
                        OutlinedButton(
                            onClick = { onSelectType(DebtSheetState.PayCard(card)) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) { Text("Pay") }
                    }

                    HorizontalDivider(color = mc.dividerLine)
                    Text(
                        text = "Card transactions (${cardTxs.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = mc.mutedText
                    )

                    if (cardTxs.isEmpty()) {
                        EmptyStateBox(
                            icon = Icons.Rounded.ReceiptLong,
                            title = "No transactions on this card yet.",
                            subtitle = "Tap + Spend to log an expense directly to this card."
                        )
                    } else {
                        cardTxs.forEach { tx ->
                            val cat = uiState.categoryInfo(tx.category)
                            val isPayment = tx.tags.contains("card-payment")
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onEditTransaction(tx) },
                                shape = RoundedCornerShape(16.dp),
                                color = mc.surfacePill
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CategoryIconTile(
                                        categoryName = tx.category,
                                        emoji = cat.emoji,
                                        color = if (isPayment) mc.income else parseHexColor(cat.colorHex),
                                        size = 38.dp,
                                        cornerRadius = 11.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tx.note.ifBlank { tx.category },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${MoneyUtils.formatDisplayDate(tx.date)} · ${if (isPayment) "Bill payment" else tx.category}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = mc.mutedText
                                        )
                                    }
                                    Text(
                                        text = (if (isPayment) "−" else "+") + MoneyUtils.formatMoney(tx.amount, uiState.currency),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPayment) mc.income else mc.danger
                                    )
                                    IconButton(
                                        onClick = { onDeleteTransaction(tx) }
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Delete",
                                            tint = mc.mutedText,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                        Text("Close", color = mc.mutedText)
                    }
                }
            }
            is DebtSheetState.AddCardOutstanding -> {
                val catNames = uiState.categories.map { it.name }
                var amountText by remember { mutableStateOf("") }
                var note by remember { mutableStateOf("") }
                var recordAsTx by remember { mutableStateOf(true) }
                var selectedCat by remember { mutableStateOf(catNames.firstOrNull() ?: "Shopping") }
                var date by remember { mutableStateOf(MoneyUtils.todayYmd()) }
                var err by remember { mutableStateOf("") }

                Text("Add to ${sheet.card.name}", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Current outstanding: ${MoneyUtils.formatMoney(sheet.card.outstanding, uiState.currency)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
                MoneyTextField(
                    value = amountText,
                    onValueChange = { amountText = it; err = "" },
                    label = "Amount to add (math allowed)",
                    placeholder = "e.g. 2450"
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(checked = recordAsTx, onCheckedChange = { recordAsTx = it })
                    Column {
                        Text("Record as an expense transaction", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Uncheck to only increase card outstanding (e.g. fees or previous due)",
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                }
                if (recordAsTx) {
                    MoneyTextField(note, { note = it }, "Merchant / Note", placeholder = "e.g. Amazon, Annual fee")
                    MoneyDropdown(
                        label = "Category",
                        selectedLabel = selectedCat,
                        options = catNames,
                        onSelect = { selectedCat = catNames[it] }
                    )
                    QuickDateSelector(dateYmd = date, onDateSelected = { date = it })
                }
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton(
                    text = if (recordAsTx) "Add Card Charge" else "Increase Outstanding",
                    onClick = {
                        val a = MoneyUtils.evalMathExpression(amountText)
                        if (a == null || a <= 0) err = "Enter an amount greater than 0."
                        else onAddCardOutstanding(sheet.card, a, note.trim(), selectedCat, date, recordAsTx)
                    },
                    modifier = Modifier.testTag("confirm_add_card_due")
                )
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.EditLoan -> {
                val o = sheet.loan
                var name by remember { mutableStateOf(o?.name ?: "") }
                var orig by remember { mutableStateOf(o?.originalAmount?.takeIf { it > 0 }?.toString() ?: "") }
                var lender by remember { mutableStateOf(o?.lender ?: "") }
                var out by remember { mutableStateOf(o?.outstanding?.toString() ?: "") }
                var emi by remember { mutableStateOf(o?.emi?.toString() ?: "") }
                var rate by remember { mutableStateOf(o?.interestRate?.takeIf { it > 0 }?.toString() ?: "") }
                var day by remember { mutableStateOf(o?.dueDay?.toString() ?: "") }
                var startDate by remember { mutableStateOf(o?.startDate ?: "") }
                var maturityDate by remember { mutableStateOf(o?.maturityDate ?: "") }
                var foreclosurePct by remember { mutableStateOf(o?.foreclosureChargePct?.takeIf { it > 0 }?.toString() ?: "") }
                var processingFee by remember { mutableStateOf(o?.processingFee?.takeIf { it > 0 }?.toString() ?: "") }
                var err by remember { mutableStateOf("") }
                var showDeleteConfirm by remember { mutableStateOf(false) }

                Text(if (o != null) "Edit loan" else "Add loan", style = MaterialTheme.typography.headlineSmall)
                MoneyTextField(name, { name = it }, "Loan name", placeholder = "Home loan")
                MoneyTextField(lender, { lender = it }, "Lender / Bank (optional)", placeholder = "e.g. SBI, HDFC")
                MoneyTextField(orig, { orig = it }, "Sanctioned / Original amount (optional)", keyboardType = KeyboardType.Decimal)
                MoneyTextField(out, { out = it }, "Current outstanding principal", keyboardType = KeyboardType.Decimal)
                MoneyTextField(emi, { emi = it }, "Monthly EMI", keyboardType = KeyboardType.Decimal)
                MoneyTextField(rate, { rate = it }, "Interest rate % per year (optional)", keyboardType = KeyboardType.Decimal)
                MoneyTextField(day, { day = it }, "EMI day of month (1–31)", keyboardType = KeyboardType.Number)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoneyTextField(
                        value = foreclosurePct,
                        onValueChange = { foreclosurePct = it },
                        label = "Foreclosure % (opt.)",
                        placeholder = "0",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f)
                    )
                    MoneyTextField(
                        value = processingFee,
                        onValueChange = { processingFee = it },
                        label = "Processing fee (opt.)",
                        placeholder = "0",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DatePickerField(
                        dateYmd = startDate,
                        onDateSelected = { startDate = it },
                        label = "Start date",
                        placeholder = "DD-MM-YYYY",
                        modifier = Modifier.weight(1f)
                    )
                    DatePickerField(
                        dateYmd = maturityDate,
                        onDateSelected = { maturityDate = it },
                        label = "Maturity date",
                        placeholder = "DD-MM-YYYY",
                        modifier = Modifier.weight(1f)
                    )
                }
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Save", onClick = {
                    val outVal = MoneyUtils.parseDecimalInput(out)
                    val emiVal = MoneyUtils.parseDecimalInput(emi)
                    val dayVal = day.toIntOrNull()
                    when {
                        name.isBlank() || outVal == null || outVal < 0 -> err = "Enter a name and the outstanding amount."
                        dayVal == null || dayVal !in 1..31 -> err = "Day must be between 1 and 31."
                        emiVal == null || emiVal <= 0 -> err = "Enter the monthly EMI."
                        else -> onSaveLoan(
                            LoanEntity(
                                id = o?.id ?: com.example.domain.IdGenerator.nextId(),
                                name = name.trim(),
                                originalAmount = MoneyUtils.parseDecimalInput(orig) ?: 0.0,
                                outstanding = outVal,
                                emi = emiVal,
                                interestRate = MoneyUtils.parseDecimalInput(rate) ?: 0.0,
                                dueDay = dayVal,
                                startDate = startDate,
                                maturityDate = maturityDate,
                                lender = lender.trim(),
                                loanInsuranceName = o?.loanInsuranceName ?: "",
                                foreclosureChargePct = (MoneyUtils.parseDecimalInput(foreclosurePct) ?: 0.0).coerceAtLeast(0.0),
                                processingFee = (MoneyUtils.parseDecimalInput(processingFee) ?: 0.0).coerceAtLeast(0.0)
                            )
                        )
                    }
                })
                if (o != null) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        border = BorderStroke(1.dp, mc.danger.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = mc.danger),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("edit_loan_delete_btn")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete loan", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Delete Loan", fontWeight = FontWeight.SemiBold)
                    }
                    if (showDeleteConfirm) {
                        AlertDialog(
                            onDismissRequest = { showDeleteConfirm = false },
                            title = { Text("Delete ${o.name}?") },
                            text = {
                                Text("This removes the loan record from Accounts. Past EMI transactions in your ledger will be kept intact.")
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        showDeleteConfirm = false
                                        onDeleteLoan(o.id)
                                    },
                                    modifier = Modifier.testTag("confirm_delete_loan_btn")
                                ) {
                                    Text("Delete", color = mc.danger, fontWeight = FontWeight.Bold)
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showDeleteConfirm = false }) {
                                    Text("Cancel")
                                }
                            }
                        )
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.EditCard -> {
                val o = sheet.card
                var name by remember { mutableStateOf(o?.name ?: "") }
                var last4 by remember { mutableStateOf(o?.last4 ?: "") }
                var limit by remember { mutableStateOf(o?.creditLimit?.takeIf { it > 0 }?.toString() ?: "") }
                var out by remember { mutableStateOf(o?.outstanding?.toString() ?: "0") }
                var stmtBal by remember { mutableStateOf(o?.statementBalance?.takeIf { it > 0 }?.toString() ?: "") }
                var minDue by remember { mutableStateOf(o?.minDue?.takeIf { it > 0 }?.toString() ?: "") }
                var cycleDay by remember { mutableStateOf(o?.billingCycleDay?.takeIf { it > 0 }?.toString() ?: "") }
                var day by remember { mutableStateOf(o?.dueDay?.toString() ?: "15") }
                var err by remember { mutableStateOf("") }

                Text(if (o != null) "Edit credit card" else "Add credit card", style = MaterialTheme.typography.headlineSmall)
                MoneyTextField(name, { name = it }, "Card name", placeholder = "HDFC Regalia")
                MoneyTextField(last4, { last4 = it.filter(Char::isDigit).take(4) }, "Last 4 digits (optional)", placeholder = "1234", keyboardType = KeyboardType.Number)
                MoneyTextField(limit, { limit = it }, "Credit limit", placeholder = "100000", keyboardType = KeyboardType.Decimal)
                MoneyTextField(out, { out = it }, "Current outstanding amount", placeholder = "0", keyboardType = KeyboardType.Decimal)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoneyTextField(stmtBal, { stmtBal = it }, "Statement bal", placeholder = "0", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    MoneyTextField(minDue, { minDue = it }, "Minimum due", placeholder = "0", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoneyTextField(cycleDay, { cycleDay = it.filter(Char::isDigit).take(2) }, "Billing cycle day", placeholder = "1", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                    MoneyTextField(day, { day = it.filter(Char::isDigit).take(2) }, "Due day (1–31)", placeholder = "15", keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
                }
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Save", onClick = {
                    val outVal = MoneyUtils.parseDecimalInput(out)
                    val dayVal = day.toIntOrNull()
                    when {
                        name.isBlank() || outVal == null || outVal < 0 -> err = "Enter a name and the outstanding amount."
                        dayVal == null || dayVal !in 1..31 -> err = "Day must be between 1 and 31."
                        else -> onSaveCard(
                            CreditCardEntity(
                                id = o?.id ?: com.example.domain.IdGenerator.nextId(),
                                name = name.trim(),
                                last4 = last4,
                                creditLimit = MoneyUtils.parseDecimalInput(limit) ?: 0.0,
                                outstanding = outVal,
                                dueDay = dayVal,
                                statementBalance = MoneyUtils.parseDecimalInput(stmtBal) ?: 0.0,
                                minDue = MoneyUtils.parseDecimalInput(minDue) ?: 0.0,
                                billingCycleDay = cycleDay.toIntOrNull()?.coerceIn(1, 31) ?: 1
                            )
                        )
                    }
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.PayEmi -> {
                val bankOptions = remember(uiState.accounts) { uiState.bankAccountOptionsOnly() }
                var emiAmt by remember { mutableStateOf(sheet.loan.emi.toString()) }
                var manualInterestAmt by remember { mutableStateOf("") }
                var extraAmt by remember { mutableStateOf("0") }
                var chargesAmt by remember { mutableStateOf("0") }
                var insuranceAmt by remember { mutableStateOf("0") }
                var paidFromKey by remember(bankOptions) { mutableStateOf(bankOptions.firstOrNull()?.key ?: "") }
                var date by remember { mutableStateOf(MoneyUtils.todayYmd()) }
                var err by remember { mutableStateOf("") }

                val parsedEmi = MoneyUtils.parseDecimalInput(emiAmt) ?: 0.0
                val parsedManualInterest = manualInterestAmt.trim().takeIf { it.isNotEmpty() }?.let { MoneyUtils.parseDecimalInput(it) }
                val formulaInterest = MoneyUtils.round2(
                    min(max(0.0, parsedEmi), max(0.0, sheet.loan.outstanding) * sheet.loan.interestRate / 1200.0)
                )
                val usingStatementInterest = parsedManualInterest != null && parsedManualInterest >= 0.0 && parsedManualInterest <= parsedEmi
                val effectiveInterest = if (parsedManualInterest != null && parsedManualInterest >= 0.0 && parsedManualInterest <= parsedEmi) {
                    MoneyUtils.round2(parsedManualInterest)
                } else {
                    formulaInterest
                }
                val effectivePrincipal = MoneyUtils.round2(max(0.0, MoneyUtils.subMoney(parsedEmi, effectiveInterest)))

                Text("Pay EMI: ${sheet.loan.name}", style = MaterialTheme.typography.headlineSmall)
                if (parsedEmi > 0.0) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = mc.surfacePill
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${if (usingStatementInterest) "Principal" else "Est. Principal"}: ${MoneyUtils.formatMoney(effectivePrincipal, uiState.currency)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = mc.income,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${if (usingStatementInterest) "Statement Int." else "Est. Interest"}: ${MoneyUtils.formatMoney(effectiveInterest, uiState.currency)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = mc.warning,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (usingStatementInterest) {
                                Text(
                                    text = "Using exact interest from your lender statement instead of formula estimate.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText
                                )
                            }
                        }
                    }
                }
                MoneyTextField(emiAmt, { emiAmt = it }, "EMI amount", keyboardType = KeyboardType.Decimal)
                MoneyTextField(
                    value = manualInterestAmt,
                    onValueChange = { manualInterestAmt = it },
                    label = "Interest from lender statement (optional)",
                    placeholder = "Leave blank to use estimate (${MoneyUtils.formatMoney(formulaInterest, uiState.currency)})",
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.testTag("emi_manual_interest_input")
                )
                MoneyTextField(extraAmt, { extraAmt = it }, "Extra principal prepayment (optional)", keyboardType = KeyboardType.Decimal)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoneyTextField(chargesAmt, { chargesAmt = it }, "Other charges", placeholder = "0", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    MoneyTextField(insuranceAmt, { insuranceAmt = it }, "Loan insurance", placeholder = "0", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                }
                Text(
                    text = "Loan insurance is logged separately as Insurance Premium so principal & interest stay exact.",
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.mutedText
                )
                if (bankOptions.isNotEmpty()) {
                    AccountSelectorButtons(
                        label = "Pay from account",
                        options = bankOptions,
                        selectedKey = paidFromKey,
                        onSelect = { paidFromKey = it }
                    )
                }
                QuickDateSelector(dateYmd = date, onDateSelected = { date = it })
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Confirm payment", onClick = {
                    val a = MoneyUtils.parseDecimalInput(emiAmt)
                    val manualRaw = manualInterestAmt.trim()
                    val manualInt = if (manualRaw.isEmpty()) null else MoneyUtils.parseDecimalInput(manualRaw)
                    val x = max(0.0, MoneyUtils.parseDecimalInput(extraAmt) ?: 0.0)
                    val ch = max(0.0, MoneyUtils.parseDecimalInput(chargesAmt) ?: 0.0)
                    val ins = max(0.0, MoneyUtils.parseDecimalInput(insuranceAmt) ?: 0.0)
                    when {
                        a == null || a <= 0 -> err = "Enter the EMI amount."
                        manualRaw.isNotEmpty() && (manualInt == null || manualInt < 0.0 || manualInt > a) ->
                            err = "Interest from statement must be between 0 and the EMI amount."
                        onPayEmiDetailed != null -> {
                            onPayEmiDetailed(sheet.loan, a, x, date.ifBlank { MoneyUtils.todayYmd() }, paidFromKey, ch, ins, manualInt)
                        }
                        else -> {
                            onPayEmi(sheet.loan, a, x, date.ifBlank { MoneyUtils.todayYmd() }, paidFromKey)
                        }
                    }
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.PayCard -> {
                val bankOptions = remember(uiState.accounts) { uiState.bankAccountOptionsOnly() }
                var payAmt by remember { mutableStateOf(max(0.0, sheet.card.outstanding).toString()) }
                var paidFromKey by remember(bankOptions) { mutableStateOf(bankOptions.firstOrNull()?.key ?: "") }
                var date by remember { mutableStateOf(MoneyUtils.todayYmd()) }
                var logLedger by remember { mutableStateOf(true) }
                var err by remember { mutableStateOf("") }

                Text("Pay ${sheet.card.name}", style = MaterialTheme.typography.headlineSmall)
                Text("Outstanding ${MoneyUtils.formatMoney(sheet.card.outstanding, uiState.currency)}", color = mc.mutedText)
                MoneyTextField(payAmt, { payAmt = it }, "Payment amount", keyboardType = KeyboardType.Decimal)
                if (bankOptions.isNotEmpty()) {
                    AccountSelectorButtons(
                        label = "Pay from account",
                        options = bankOptions,
                        selectedKey = paidFromKey,
                        onSelect = { paidFromKey = it }
                    )
                }
                QuickDateSelector(dateYmd = date, onDateSelected = { date = it })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = logLedger, onCheckedChange = { logLedger = it })
                    Text("Log bill payment in Activity (excluded from expense totals to avoid double-counting)", style = MaterialTheme.typography.bodySmall)
                }
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Record payment", onClick = {
                    val a = MoneyUtils.parseDecimalInput(payAmt)
                    if (a == null || a <= 0) err = "Enter an amount greater than 0."
                    else onPayCard(sheet.card, a, logLedger, paidFromKey, date.ifBlank { MoneyUtils.todayYmd() })
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.AddIou -> {
                val options = uiState.accountOptions()
                var isLent by remember { mutableStateOf(true) }
                var person by remember { mutableStateOf("") }
                var amount by remember { mutableStateOf("") }
                var note by remember { mutableStateOf("") }
                var date by remember { mutableStateOf(MoneyUtils.todayYmd()) }
                var accKey by remember(options) {
                    mutableStateOf(
                        if (options.any { it.key == uiState.prefs.lastPaymentMode }) uiState.prefs.lastPaymentMode
                        else options.firstOrNull()?.key ?: ""
                    )
                }
                var err by remember { mutableStateOf("") }

                Text("New IOU", style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillChip("Lent (they owe me)", isLent, { isLent = true })
                    PillChip("Borrowed (I owe)", !isLent, { isLent = false })
                }
                MoneyTextField(person, { person = it }, "Person", placeholder = "Alex")
                MoneyTextField(amount, { amount = it }, "Amount (math allowed)")
                MoneyTextField(note, { note = it }, "Note (optional)")
                QuickDateSelector(dateYmd = date, onDateSelected = { date = it })
                if (options.isNotEmpty()) {
                    AccountSelectorButtons("Account used", options, accKey, { accKey = it })
                }
                if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                PrimaryActionButton("Add", onClick = {
                    val a = MoneyUtils.evalMathExpression(amount)
                    if (person.isBlank() || a == null || a <= 0) err = "Enter a name and amount."
                    else onAddIou(
                        person.trim(),
                        a,
                        isLent,
                        note.trim(),
                        date.ifBlank { MoneyUtils.todayYmd() },
                        accKey
                    )
                })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
            is DebtSheetState.SettleIou -> {
                val options = uiState.accountOptions()
                var accKey by remember(options) {
                    mutableStateOf(
                        if (options.any { it.key == sheet.iou.accountKey }) sheet.iou.accountKey
                        else options.firstOrNull()?.key ?: ""
                    )
                }
                Text("Settle with ${sheet.iou.person}", style = MaterialTheme.typography.headlineSmall)
                if (options.isNotEmpty()) {
                    AccountSelectorButtons(
                        label = if (sheet.iou.isLent) "Received into" else "Paid from",
                        options = options,
                        selectedKey = accKey,
                        onSelect = { accKey = it }
                    )
                }
                PrimaryActionButton("Settle", onClick = { onSettleIou(sheet.iou, accKey) })
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel", color = mc.mutedText) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddEditAssetSheetContent(
    existing: AssetEntity?,
    loans: List<LoanEntity>,
    onSave: (AssetEntity) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    var name by remember(existing) { mutableStateOf(existing?.name ?: "") }
    var category by remember(existing) { mutableStateOf(existing?.category?.ifBlank { "Property" } ?: "Property") }
    var valueText by remember(existing) { mutableStateOf(if (existing != null && existing.currentValue > 0.0) existing.currentValue.toString() else "") }
    var lastUpdated by remember(existing) { mutableStateOf(existing?.lastUpdatedDate?.ifBlank { MoneyUtils.todayYmd() } ?: MoneyUtils.todayYmd()) }
    var linkedLoanId by remember(existing) { mutableStateOf(existing?.linkedLoanId) }
    var notes by remember(existing) { mutableStateOf(existing?.notes ?: "") }
    var err by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }

    Text(
        text = if (existing == null) "Add Asset" else "Edit Asset",
        style = MaterialTheme.typography.headlineSmall
    )
    Text(
        text = "Included in your shared Net Worth across Home, Accounts, Reports, Vault & PDF.",
        style = MaterialTheme.typography.bodySmall,
        color = mc.mutedText
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Category", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
        @Suppress("DEPRECATION")
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MoneyUtils.ASSET_CATEGORIES.forEach { cat ->
                PillChip(
                    label = cat,
                    selected = category == cat,
                    onClick = { category = cat },
                    modifier = Modifier.testTag("asset_cat_${cat.lowercase(java.util.Locale.US).replace(" ", "_")}")
                )
            }
        }
    }

    MoneyTextField(
        value = name,
        onValueChange = { name = it },
        label = "Asset name",
        placeholder = "e.g. Whitefield Flat, SBI PPF, Sovereign Gold",
        modifier = Modifier.testTag("asset_name_input")
    )
    MoneyTextField(
        value = valueText,
        onValueChange = { valueText = it },
        label = "Current value (math allowed)",
        placeholder = "e.g. 4500000",
        keyboardType = KeyboardType.Decimal,
        modifier = Modifier.testTag("asset_value_input")
    )
    DatePickerField(
        label = "Last updated date",
        dateYmd = lastUpdated,
        onDateSelected = { lastUpdated = it }
    )

    if (loans.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Linked loan (optional)", style = MaterialTheme.typography.labelMedium, color = mc.mutedText)
            @Suppress("DEPRECATION")
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PillChip(
                    label = "None",
                    selected = linkedLoanId == null,
                    onClick = { linkedLoanId = null }
                )
                loans.forEach { loan ->
                    PillChip(
                        label = loan.name,
                        selected = linkedLoanId == loan.id,
                        onClick = { linkedLoanId = loan.id }
                    )
                }
            }
        }
    }

    MoneyTextField(
        value = notes,
        onValueChange = { notes = it },
        label = "Notes (optional)",
        placeholder = "Folio, locker, registration or valuation note"
    )

    if (err.isNotEmpty()) {
        Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
    }

    PrimaryActionButton(
        text = if (existing == null) "Save Asset" else "Update Asset",
        onClick = {
            val v = MoneyUtils.evalMathExpression(valueText) ?: MoneyUtils.parseDecimalInput(valueText)
            when {
                name.isBlank() -> err = "Enter an asset name."
                v == null || v < 0.0 -> err = "Enter a valid non-negative asset value."
                else -> {
                    onSave(
                        AssetEntity(
                            id = existing?.id ?: com.example.domain.IdGenerator.nextId(),
                            name = name.trim(),
                            category = category,
                            currentValue = MoneyUtils.round2(v),
                            lastUpdatedDate = lastUpdated.ifBlank { MoneyUtils.todayYmd() },
                            linkedLoanId = linkedLoanId,
                            notes = notes.trim(),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
        },
        modifier = Modifier.testTag("asset_save_btn")
    )

    if (existing != null) {
        if (confirmDelete) {
            OutlinedButton(
                onClick = { onDelete(existing.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("asset_delete_confirm_btn")
            ) {
                Text("Confirm delete asset", color = mc.danger, fontWeight = FontWeight.Bold)
            }
        } else {
            TextButton(
                onClick = { confirmDelete = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("asset_delete_btn")
            ) {
                Text("Delete asset", color = mc.danger)
            }
        }
    }

    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text("Cancel", color = mc.mutedText)
    }
}

