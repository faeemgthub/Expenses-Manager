package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AccountEntity
import com.example.data.TransactionEntity
import com.example.domain.MoneyUtils
import com.example.domain.TransactionAutoProcessor
import com.example.ui.ExpenseUiState
import com.example.ui.components.MoneyTextField
import com.example.ui.components.PillChip
import com.example.ui.components.PrimaryActionButton
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import kotlin.math.abs

private fun formatEditableNumber(value: Double): String {
    val rounded = MoneyUtils.round2(value)
    return if (rounded == rounded.toLong().toDouble()) {
        rounded.toLong().toString()
    } else {
        "%.2f".format(rounded)
    }
}

@Composable
fun AdjustBalancesSheetContent(
    accounts: List<AccountEntity>,
    currency: String,
    onSaveBalances: (List<AccountEntity>) -> Unit,
    onAddNewAccount: () -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val inputMap = remember(accounts) {
        mutableStateMapOf<Long, String>().apply {
            accounts.forEach { acc -> put(acc.id, formatEditableNumber(acc.balance)) }
        }
    }
    var err by remember { mutableStateOf("") }

    val previousTotal = remember(accounts) { accounts.sumOf { it.balance } }
    val newTotal = accounts.sumOf { acc ->
        inputMap[acc.id]?.trim()?.toDoubleOrNull() ?: acc.balance
    }
    val delta = MoneyUtils.round2(newTotal - previousTotal)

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
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountBalanceWallet,
                    contentDescription = "Adjust balances",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Adjust current balances",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Correct your real Bank & Cash balances today — no fake transactions added.",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
            }
        }

        // Live preview card of Total Bank & Cash
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = mc.surfacePill,
            border = BorderStroke(1.dp, mc.dividerLine)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Updated Bank & Cash total",
                        style = MaterialTheme.typography.labelMedium,
                        color = mc.mutedText
                    )
                    Text(
                        text = MoneyUtils.formatMoney(newTotal, currency),
                        style = MoneyTextStyles.kpiAmount,
                        color = if (newTotal < 0.0) mc.danger else MaterialTheme.colorScheme.onSurface
                    )
                }
                if (abs(delta) >= 0.01) {
                    val sign = if (delta > 0) "+" else "-"
                    val chipColor = if (delta > 0) mc.income else mc.warning
                    Surface(
                        shape = CircleShape,
                        color = chipColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "$sign${MoneyUtils.formatMoney(abs(delta), currency)}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = chipColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        accounts.forEach { acc ->
            val isCash = acc.name.contains("cash", ignoreCase = true)
            val currentText = inputMap[acc.id] ?: formatEditableNumber(acc.balance)
            val parsedVal = currentText.trim().toDoubleOrNull()
            val isNegative = (parsedVal ?: acc.balance) < 0.0

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = mc.surfacePill.copy(alpha = 0.55f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isNegative) mc.danger.copy(alpha = 0.45f) else mc.dividerLine
                )
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isCash) Icons.Rounded.Payments else Icons.Rounded.AccountBalance,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = acc.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Current: ${MoneyUtils.formatMoney(acc.balance, currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (acc.balance < 0.0) mc.danger else mc.mutedText
                                )
                            }
                        }

                        if (isNegative || (parsedVal != null && parsedVal != 0.0)) {
                            TextButton(
                                onClick = {
                                    inputMap[acc.id] = "0"
                                    err = ""
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.testTag("reset_account_zero_${acc.id}")
                            ) {
                                Text("Set 0", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                            }
                        }
                    }

                    MoneyTextField(
                        value = currentText,
                        onValueChange = { raw ->
                            inputMap[acc.id] = raw
                            err = ""
                        },
                        label = "Exact balance right now ($currency)",
                        placeholder = "0",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.testTag("adjust_balance_input_${acc.id}")
                    )
                }
            }
        }

        if (err.isNotEmpty()) {
            Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
        }

        PrimaryActionButton(
            text = "Save Balances",
            onClick = {
                val updated = mutableListOf<AccountEntity>()
                for (acc in accounts) {
                    val raw = (inputMap[acc.id] ?: "").trim()
                    val parsed = if (raw.isEmpty()) 0.0 else raw.toDoubleOrNull()
                    if (parsed == null) {
                        err = "Enter a valid number for ${acc.name}."
                        return@PrimaryActionButton
                    }
                    updated.add(acc.copy(balance = MoneyUtils.round2(parsed)))
                }
                onSaveBalances(updated)
                onDismiss()
            },
            modifier = Modifier.testTag("save_adjusted_balances_btn")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = {
                    onDismiss()
                    onAddNewAccount()
                },
                modifier = Modifier.testTag("adjust_balances_add_account_btn")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add new wallet", fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = mc.mutedText)
            }
        }
    }
}

private data class SmsCandidateDraft(
    val amountText: String,
    val note: String,
    val isIncome: Boolean,
    val category: String,
    val paymentMode: String,
    val date: String
)

@Composable
fun ReviewScannedSmsSheetContent(
    uiState: ExpenseUiState,
    candidates: List<TransactionAutoProcessor.ScannedSmsCandidate>,
    onConfirmOne: (candidateId: Long, txToSave: TransactionEntity, adjustBalance: Boolean) -> Unit,
    onConfirmAll: (items: List<Pair<Long, TransactionEntity>>, adjustBalance: Boolean) -> Unit,
    onSkipOne: (candidateId: Long) -> Unit,
    onDismissAll: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val accountOptions = uiState.accountOptions()

    // Default OFF so scanning past 7 days SMS never corrupts today's real Bank/Cash balance
    var adjustBalance by remember { mutableStateOf(false) }

    val drafts = remember { mutableStateMapOf<Long, SmsCandidateDraft>() }
    LaunchedEffect(candidates) {
        candidates.forEach { c ->
            if (!drafts.containsKey(c.id)) {
                drafts[c.id] = SmsCandidateDraft(
                    amountText = formatEditableNumber(c.tx.amount),
                    note = c.tx.note,
                    isIncome = c.tx.isIncome,
                    category = c.tx.category,
                    paymentMode = c.tx.paymentMode,
                    date = c.tx.date
                )
            }
        }
        val activeIds = candidates.map { it.id }.toSet()
        drafts.keys.filter { it !in activeIds }.forEach { drafts.remove(it) }
    }

    fun buildTransaction(candidate: TransactionAutoProcessor.ScannedSmsCandidate): TransactionEntity? {
        val d = drafts[candidate.id] ?: return candidate.tx
        val amt = d.amountText.trim().toDoubleOrNull() ?: return null
        if (amt <= 0.0) return null
        return candidate.tx.copy(
            amount = MoneyUtils.round2(amt),
            note = d.note.trim().ifBlank { candidate.sender },
            isIncome = d.isIncome,
            category = if (d.isIncome) "Income" else d.category,
            paymentMode = d.paymentMode,
            date = d.date
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(bottom = 24.dp),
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
                    .background(mc.warning.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sms,
                    contentDescription = "Review scanned SMS",
                    tint = mc.warning,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Confirm SMS (${candidates.size} found)",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Review and confirm each transaction. Nothing is saved until you confirm.",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
            }
        }

        // Balance protection toggle (Default OFF for past 7 days SMS)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = if (adjustBalance) mc.warning.copy(alpha = 0.13f) else mc.income.copy(alpha = 0.12f),
            border = BorderStroke(
                1.dp,
                if (adjustBalance) mc.warning.copy(alpha = 0.4f) else mc.income.copy(alpha = 0.35f)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (adjustBalance) Icons.Rounded.WarningAmber else Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = if (adjustBalance) mc.warning else mc.income,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Also adjust Bank & Cash balance",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (adjustBalance) {
                            "ON: Confirmed SMS will deduct/add to your current account balance."
                        } else {
                            "OFF (Recommended): Logs past SMS for reports without changing today's Bank & Cash balance."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                }
                Switch(
                    checked = adjustBalance,
                    onCheckedChange = { adjustBalance = it },
                    modifier = Modifier.testTag("sms_review_adjust_balance_switch")
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(candidates, key = { it.id }) { candidate ->
                val draft = drafts[candidate.id] ?: SmsCandidateDraft(
                    amountText = formatEditableNumber(candidate.tx.amount),
                    note = candidate.tx.note,
                    isIncome = candidate.tx.isIncome,
                    category = candidate.tx.category,
                    paymentMode = candidate.tx.paymentMode,
                    date = candidate.tx.date
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sms_candidate_card_${candidate.id}"),
                    shape = RoundedCornerShape(18.dp),
                    color = mc.surfacePill.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, mc.dividerLine)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Top metadata row: Sender + Date + Expense/Income toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = candidate.sender.take(14),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMono,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = MoneyUtils.friendlyDateHeader(draft.date),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText,
                                    maxLines = 1
                                )
                            }

                            val typeAccent = if (draft.isIncome) mc.income else mc.danger
                            Surface(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        val nextInc = !draft.isIncome
                                        drafts[candidate.id] = draft.copy(
                                            isIncome = nextInc,
                                            category = if (nextInc) "Income" else (uiState.categories.firstOrNull()?.name ?: "Other")
                                        )
                                    },
                                shape = CircleShape,
                                color = typeAccent.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = if (draft.isIncome) "+ Income" else "- Expense",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = typeAccent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Original SMS preview snippet
                        Text(
                            text = candidate.rawSnippet,
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        // Editable Amount & Note row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MoneyTextField(
                                value = draft.amountText,
                                onValueChange = { drafts[candidate.id] = draft.copy(amountText = it) },
                                label = "Amount (${uiState.currency})",
                                keyboardType = KeyboardType.Decimal,
                                modifier = Modifier.weight(0.42f)
                            )
                            MoneyTextField(
                                value = draft.note,
                                onValueChange = { drafts[candidate.id] = draft.copy(note = it) },
                                label = "Merchant / Note",
                                modifier = Modifier.weight(0.58f)
                            )
                        }

                        // Category selector (for expenses)
                        if (!draft.isIncome && uiState.categories.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                uiState.categories.forEach { cat ->
                                    PillChip(
                                        label = "${cat.emoji} ${cat.name}",
                                        selected = draft.category == cat.name,
                                        onClick = { drafts[candidate.id] = draft.copy(category = cat.name) }
                                    )
                                }
                            }
                        }

                        // Account / Card selector
                        if (accountOptions.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                accountOptions.forEach { opt ->
                                    PillChip(
                                        label = if (opt.isCard) "💳 ${opt.label}" else opt.label,
                                        selected = draft.paymentMode == opt.key,
                                        onClick = { drafts[candidate.id] = draft.copy(paymentMode = opt.key) }
                                    )
                                }
                            }
                        }

                        // Per-item Confirm / Skip buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onSkipOne(candidate.id) },
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp)
                                    .testTag("sms_candidate_skip_${candidate.id}")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Skip", fontWeight = FontWeight.SemiBold, color = mc.mutedText)
                            }
                            Button(
                                onClick = {
                                    val tx = buildTransaction(candidate) ?: return@Button
                                    onConfirmOne(candidate.id, tx, adjustBalance)
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = mc.income,
                                    contentColor = androidx.compose.ui.graphics.Color.White
                                ),
                                modifier = Modifier
                                    .weight(1.25f)
                                    .heightIn(min = 44.dp)
                                    .testTag("sms_candidate_confirm_${candidate.id}")
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Confirm", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Bottom Bulk Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onDismissAll,
                shape = CircleShape,
                modifier = Modifier
                    .weight(0.85f)
                    .heightIn(min = 48.dp)
                    .testTag("sms_review_dismiss_all_btn")
            ) {
                Text("Dismiss All", fontWeight = FontWeight.SemiBold, color = mc.mutedText)
            }
            PrimaryActionButton(
                text = "Confirm All (${candidates.size})",
                onClick = {
                    val valid = candidates.mapNotNull { c ->
                        buildTransaction(c)?.let { c.id to it }
                    }
                    if (valid.isNotEmpty()) {
                        onConfirmAll(valid, adjustBalance)
                    }
                },
                modifier = Modifier
                    .weight(1.35f)
                    .testTag("sms_review_confirm_all_btn")
            )
        }
    }
}
