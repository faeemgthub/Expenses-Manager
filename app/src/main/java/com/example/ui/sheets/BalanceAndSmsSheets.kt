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
import com.example.domain.MoneyUtils
import com.example.ui.components.MoneyTextField
import com.example.ui.components.PrimaryActionButton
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
