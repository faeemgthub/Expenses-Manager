package com.example.ui.sheets

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.CategoryEntity
import com.example.data.RecurringEntity
import com.example.ui.components.MoneyTextField
import com.example.ui.components.PillChip
import com.example.ui.components.PrimaryActionButton
import com.example.ui.theme.LocalMoneyColors

private val RECURRING_PRESETS = listOf(
    "Rent" to "Bills",
    "WiFi" to "Bills",
    "Electricity" to "Bills",
    "SIP" to "Other",
    "Netflix" to "Fun",
    "Gym" to "Health",
    "Mobile" to "Bills",
    "EMI" to "Bills"
)

private val QUICK_DAYS = listOf(1, 5, 10, 15, 20, 28)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditRecurringSheetContent(
    categories: List<CategoryEntity>,
    editing: RecurringEntity?,
    onSave: (existing: RecurringEntity?, name: String, amount: Double, category: String, dayOfMonth: Int) -> Unit,
    onDelete: ((Long) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val defaultCat = categories.firstOrNull { it.name == "Bills" }?.name
        ?: categories.firstOrNull()?.name
        ?: "Bills"

    var name by remember(editing) { mutableStateOf(editing?.name ?: "") }
    var amt by remember(editing) { mutableStateOf(editing?.amount?.toString() ?: "") }
    var selectedCategory by remember(editing) { mutableStateOf(editing?.category ?: defaultCat) }
    var day by remember(editing) { mutableStateOf((editing?.dayOfMonth ?: 1).toString()) }
    var err by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (editing != null) "Edit recurring entry" else "New recurring entry",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )

        if (editing == null) {
            Text(
                text = "Quick presets",
                style = MaterialTheme.typography.labelMedium,
                color = mc.mutedText
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RECURRING_PRESETS.forEach { (presetName, presetCat) ->
                    PillChip(
                        label = presetName,
                        selected = name.equals(presetName, ignoreCase = true),
                        onClick = {
                            name = presetName
                            if (categories.any { it.name == presetCat }) {
                                selectedCategory = presetCat
                            }
                            err = ""
                        }
                    )
                }
            }
        }

        MoneyTextField(
            value = name,
            onValueChange = { name = it; err = "" },
            label = "Name (e.g. Rent, SIP, Netflix)",
            placeholder = "Monthly bill or subscription",
            modifier = Modifier.testTag("recurring_name_input")
        )

        MoneyTextField(
            value = amt,
            onValueChange = { amt = it; err = "" },
            label = "Monthly amount",
            placeholder = "0",
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.testTag("recurring_amount_input")
        )

        if (categories.isNotEmpty()) {
            Text(
                text = "Category",
                style = MaterialTheme.typography.labelMedium,
                color = mc.mutedText
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    PillChip(
                        label = "${cat.emoji} ${cat.name}",
                        selected = selectedCategory == cat.name,
                        onClick = { selectedCategory = cat.name }
                    )
                }
            }
        }

        MoneyTextField(
            value = day,
            onValueChange = { day = it.filter(Char::isDigit).take(2); err = "" },
            label = "Day of month (1 to 31)",
            placeholder = "1",
            keyboardType = KeyboardType.Number,
            modifier = Modifier.testTag("recurring_day_input")
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            QUICK_DAYS.forEach { qd ->
                PillChip(
                    label = "Day $qd",
                    selected = day.toIntOrNull() == qd,
                    onClick = { day = qd.toString(); err = "" }
                )
            }
        }

        if (err.isNotEmpty()) {
            Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
        }

        PrimaryActionButton(
            text = if (editing != null) "Update recurring" else "Save recurring",
            onClick = {
                val a = amt.toDoubleOrNull()
                val d = day.toIntOrNull()
                when {
                    name.isBlank() || a == null || a <= 0.0 -> err = "Enter a name and valid amount."
                    d == null || d !in 1..31 -> err = "Day must be between 1 and 31."
                    else -> {
                        onSave(editing, name.trim(), a, selectedCategory, d)
                        onDismiss()
                    }
                }
            },
            modifier = Modifier.testTag("save_recurring_submit_btn")
        )

        if (editing != null && onDelete != null) {
            TextButton(
                onClick = {
                    onDelete(editing.id)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Remove recurring entry", color = mc.danger, fontWeight = FontWeight.SemiBold)
            }
        }

        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
            Text("Cancel", color = mc.mutedText)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConfirmRecurringSheetContent(
    uiState: com.example.ui.ExpenseUiState,
    recurring: RecurringEntity,
    monthName: String,
    onConfirmDone: (actualAmount: Double, paymentMode: String, dateYmd: String) -> Unit,
    onNotYet: () -> Unit,
    onSkipMonth: () -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val cat = uiState.categoryInfo(recurring.category)
    val accountOptions = uiState.accountOptions()
    val defaultPm = remember(uiState.prefs.lastPaymentMode, accountOptions) {
        val last = uiState.prefs.lastPaymentMode
        if (accountOptions.any { it.key == last }) last
        else accountOptions.firstOrNull()?.key ?: ""
    }

    var amountText by remember(recurring.id) { mutableStateOf(recurring.amount.toString()) }
    var selectedPm by remember(recurring.id) { mutableStateOf(defaultPm) }
    var dateYmd by remember(recurring.id) { mutableStateOf(com.example.domain.MoneyUtils.todayYmd()) }
    var err by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Did you pay ${recurring.name}?",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "${cat.emoji} ${recurring.category} · Due day ${recurring.dayOfMonth} ($monthName). Confirm to log it into your expenses.",
            style = MaterialTheme.typography.bodySmall,
            color = mc.mutedText
        )

        MoneyTextField(
            value = amountText,
            onValueChange = { amountText = it; err = "" },
            label = "Amount paid (${uiState.currency})",
            placeholder = recurring.amount.toString(),
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.testTag("confirm_recurring_amount_input")
        )

        if (accountOptions.isNotEmpty()) {
            Text(
                text = "Paid from",
                style = MaterialTheme.typography.labelMedium,
                color = mc.mutedText
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                accountOptions.forEach { opt ->
                    PillChip(
                        label = if (opt.isCard) "💳 ${opt.label}" else opt.label,
                        selected = selectedPm == opt.key,
                        onClick = { selectedPm = opt.key }
                    )
                }
            }
        }

        com.example.ui.components.DatePickerField(
            label = "Payment date",
            dateYmd = dateYmd,
            onDateSelected = { dateYmd = it }
        )

        if (err.isNotEmpty()) {
            Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
        }

        PrimaryActionButton(
            text = "Yes, Mark Done & Log",
            onClick = {
                val parsed = amountText.toDoubleOrNull()
                if (parsed == null || parsed <= 0.0) {
                    err = "Enter a valid amount."
                } else {
                    onConfirmDone(parsed, selectedPm, dateYmd)
                    onDismiss()
                }
            },
            modifier = Modifier.testTag("confirm_recurring_yes_btn")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    onNotYet()
                    onDismiss()
                },
                shape = androidx.compose.foundation.shape.CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 46.dp)
                    .testTag("confirm_recurring_not_yet_btn")
            ) {
                Text("Not yet", fontWeight = FontWeight.SemiBold)
            }
            androidx.compose.material3.OutlinedButton(
                onClick = {
                    onSkipMonth()
                    onDismiss()
                },
                shape = androidx.compose.foundation.shape.CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 46.dp)
                    .testTag("confirm_recurring_skip_btn")
            ) {
                Text("Skip month", fontWeight = FontWeight.SemiBold, color = mc.mutedText)
            }
        }
    }
}
