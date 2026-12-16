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
import com.example.data.AccountReconciliationEntity
import com.example.domain.MoneyUtils
import com.example.ui.components.MoneyTextField
import com.example.ui.components.PrimaryActionButton
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
    reconciliations: List<AccountReconciliationEntity> = emptyList(),
    onSaveBalances: (List<AccountEntity>) -> Unit,
    onReconcileAccounts: ((List<Pair<AccountEntity, Double>>, String) -> Unit)? = null,
    onAddNewAccount: () -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val inputMap = remember(accounts) {
        mutableStateMapOf<Long, String>().apply {
            accounts.forEach { acc -> put(acc.id, formatEditableNumber(acc.balance)) }
        }
    }
    var reconNote by remember { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }
    val dateFmt = remember { SimpleDateFormat("dd-MM-yyyy", Locale.US) }

    val previousTotal = remember(accounts) { accounts.sumOf { it.balance } }
    val newTotal = accounts.sumOf { acc ->
        inputMap[acc.id]?.let { MoneyUtils.parseDecimalInput(it) } ?: acc.balance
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
                    text = "Reconcile Account Balances",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Verify actual bank & cash balances against expected figures. Logs reconciliation history without adding fake transactions.",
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
            val parsedVal = MoneyUtils.parseDecimalInput(currentText)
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
                                    text = buildString {
                                        append("Expected: ${MoneyUtils.formatMoney(acc.balance, currency)}")
                                        if (acc.lastReconciledAt > 0L) {
                                            append(" · Last: ${dateFmt.format(Date(acc.lastReconciledAt))}")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (acc.balance < 0.0) mc.danger else mc.mutedText
                                )
                            }
                        }

                        val accDiff = parsedVal?.let { MoneyUtils.subMoney(it, acc.balance) }
                        if (accDiff != null) {
                            val matched = abs(accDiff) < 0.01
                            val badgeColor = if (matched) mc.income else mc.warning
                            Surface(
                                shape = CircleShape,
                                color = badgeColor.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = if (matched) "Matched" else {
                                        (if (accDiff > 0) "+" else "−") + MoneyUtils.formatMoney(abs(accDiff), currency)
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    MoneyTextField(
                        value = currentText,
                        onValueChange = { raw ->
                            inputMap[acc.id] = raw
                            err = ""
                        },
                        label = "Actual balance right now ($currency)",
                        placeholder = "0",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.testTag("adjust_balance_input_${acc.id}")
                    )
                }
            }
        }

        MoneyTextField(
            value = reconNote,
            onValueChange = { reconNote = it.take(80) },
            label = "Reconciliation note (optional)",
            placeholder = "e.g. Checked passbook / UPI app"
        )

        if (err.isNotEmpty()) {
            Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
        }

        PrimaryActionButton(
            text = "Reconcile & Save Balances",
            onClick = {
                val pairs = mutableListOf<Pair<AccountEntity, Double>>()
                val updated = mutableListOf<AccountEntity>()
                for (acc in accounts) {
                    val raw = (inputMap[acc.id] ?: "").trim()
                    val parsed = if (raw.isEmpty()) 0.0 else MoneyUtils.parseDecimalInput(raw)
                    if (parsed == null) {
                        err = "Enter a valid number for ${acc.name}."
                        return@PrimaryActionButton
                    }
                    val rounded = MoneyUtils.round2(parsed)
                    pairs.add(acc to rounded)
                    updated.add(acc.copy(balance = rounded))
                }
                if (onReconcileAccounts != null) {
                    onReconcileAccounts(pairs, reconNote.trim())
                } else {
                    onSaveBalances(updated)
                }
                onDismiss()
            },
            modifier = Modifier.testTag("save_adjusted_balances_btn")
        )

        if (reconciliations.isNotEmpty()) {
            TextButton(
                onClick = { showHistory = !showHistory },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (showHistory) "Hide reconciliation history (${reconciliations.size})"
                    else "View reconciliation history (${reconciliations.size})"
                )
            }
            if (showHistory) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    reconciliations.take(6).forEach { r ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = mc.surfacePill,
                            border = BorderStroke(1.dp, mc.dividerLine)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val isMatched = abs(r.difference) < 0.01
                                val statusLabel = if (isMatched) "MATCHED" else "ADJUSTED"
                                val reconDate = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date(r.createdAt))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${r.accountName} · $reconDate",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val desc = buildString {
                                        append("Exp ${MoneyUtils.formatMoney(r.expectedBalance, currency)} → Act ${MoneyUtils.formatMoney(r.actualBalance, currency)}")
                                        if (r.note.isNotBlank()) append(" · ${r.note}")
                                    }
                                    Text(desc, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                                }
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isMatched) mc.income else mc.warning
                                )
                            }
                        }
                    }
                }
            }
        }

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
                Icon(Icons.Rounded.Add, contentDescription = "Add new wallet", modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add new wallet", fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = mc.mutedText)
            }
        }
    }
}
