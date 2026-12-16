package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Wallet
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.CategoryEntity
import com.example.data.RecurringEntity
import com.example.domain.MoneyUtils
import com.example.ui.components.DatePickerField
import com.example.ui.components.MoneyTextField
import com.example.ui.components.PillChip
import com.example.ui.components.PrimaryActionButton
import com.example.ui.theme.LocalMoneyColors
import java.util.Calendar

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
    onSave: (
        existing: RecurringEntity?,
        name: String,
        amount: Double,
        category: String,
        dayOfMonth: Int,
        alreadyPaidThisMonth: Boolean,
        logHistoryWithoutBalanceChange: Boolean
    ) -> Unit,
    onDelete: ((Long) -> Unit)? = null,
    scrollable: Boolean = true,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val defaultCat = categories.firstOrNull { it.name == "Bills" }?.name
        ?: categories.firstOrNull()?.name
        ?: "Bills"

    val now = remember { Calendar.getInstance() }
    val curYear = now.get(Calendar.YEAR)
    val curMonth = now.get(Calendar.MONTH)
    val curYm = curYear * 12 + curMonth
    val todayDay = now.get(Calendar.DAY_OF_MONTH)
    val currentMonthName = remember(curYear, curMonth) { MoneyUtils.monthNameOnly(curYear, curMonth) }

    var name by remember(editing) { mutableStateOf(editing?.name ?: "") }
    var amt by remember(editing) { mutableStateOf(editing?.amount?.toString() ?: "") }
    var selectedCategory by remember(editing) { mutableStateOf(editing?.category ?: defaultCat) }
    var day by remember(editing) { mutableStateOf((editing?.dayOfMonth ?: 1).toString()) }
    var alreadyPaidThisMonth by remember(editing) {
        mutableStateOf(
            if (editing != null) (editing.lastPostedYearMonth ?: -1) >= curYm
            else 1 < todayDay
        )
    }
    var userToggledPaid by remember(editing) { mutableStateOf(editing != null) }
    var logInMonthReport by remember(editing) { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }

    fun onDayUpdated(newDayStr: String) {
        day = newDayStr
        err = ""
        if (!userToggledPaid && editing == null) {
            val d = newDayStr.toIntOrNull()
            if (d != null && d in 1..31) {
                alreadyPaidThisMonth = d < todayDay
            }
        }
    }

    val containerModifier = if (scrollable) {
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    } else {
        Modifier.fillMaxWidth()
    }

    Column(
        modifier = containerModifier,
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
            onValueChange = { onDayUpdated(it.filter(Char::isDigit).take(2)) },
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
                    onClick = { onDayUpdated(qd.toString()) }
                )
            }
        }

        // Explicit "Already paid this month?" toggle so current Bank/Cash balance is never double-deducted
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = if (alreadyPaidThisMonth) mc.income.copy(alpha = 0.12f) else mc.surfacePill,
            border = BorderStroke(
                1.dp,
                if (alreadyPaidThisMonth) mc.income.copy(alpha = 0.35f) else mc.dividerLine
            )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (alreadyPaidThisMonth) Icons.Rounded.CheckCircle else Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = if (alreadyPaidThisMonth) mc.income else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Already paid in $currentMonthName?",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (alreadyPaidThisMonth) {
                                "Marked Done for $currentMonthName — will NOT deduct from your current Bank/Cash balance or In-hand cash."
                            } else {
                                "Pending for $currentMonthName — deducted from upcoming In-hand projection & reminded on Day ${day.ifBlank { "1" }}."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = mc.mutedText
                        )
                    }
                    Switch(
                        checked = alreadyPaidThisMonth,
                        onCheckedChange = {
                            alreadyPaidThisMonth = it
                            userToggledPaid = true
                        },
                        modifier = Modifier.testTag("recurring_already_paid_switch")
                    )
                }

                if (alreadyPaidThisMonth && editing == null) {
                    HorizontalDivider(color = mc.dividerLine, thickness = 0.7.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Include in $currentMonthName spend chart",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Logs expense history only — Bank/Cash balance stays untouched.",
                                style = MaterialTheme.typography.bodySmall,
                                color = mc.mutedText
                            )
                        }
                        Checkbox(
                            checked = logInMonthReport,
                            onCheckedChange = { logInMonthReport = it },
                            modifier = Modifier.testTag("recurring_log_history_checkbox")
                        )
                    }
                }
            }
        }

        if (err.isNotEmpty()) {
            Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
        }

        PrimaryActionButton(
            text = if (editing != null) "Update recurring" else "Save recurring",
            onClick = {
                val a = MoneyUtils.parseDecimalInput(amt)
                val d = day.toIntOrNull()
                when {
                    name.isBlank() || a == null || a <= 0.0 -> err = "Enter a name and valid amount."
                    d == null || d !in 1..31 -> err = "Day must be between 1 and 31."
                    else -> {
                        onSave(
                            editing,
                            name.trim(),
                            a,
                            selectedCategory,
                            d,
                            alreadyPaidThisMonth,
                            alreadyPaidThisMonth && logInMonthReport
                        )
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
    onConfirmDone: (actualAmount: Double, paymentMode: String, dateYmd: String, adjustBalance: Boolean) -> Unit,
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
    var dateYmd by remember(recurring.id) { mutableStateOf(MoneyUtils.todayYmd()) }
    var adjustBalance by remember(recurring.id) { mutableStateOf(true) }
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
            text = "${cat.emoji} ${recurring.category} · Due day ${recurring.dayOfMonth} ($monthName). Confirm to mark it done for this month.",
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

        // Safe toggle: prevent double-deducting if today's bank/cash balance already reflects this payment
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = if (adjustBalance) mc.surfacePill else mc.income.copy(alpha = 0.12f),
            border = BorderStroke(
                1.dp,
                if (adjustBalance) mc.dividerLine else mc.income.copy(alpha = 0.35f)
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
                    imageVector = if (adjustBalance) Icons.Rounded.Wallet else Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = if (adjustBalance) MaterialTheme.colorScheme.primary else mc.income,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Deduct from Bank/Cash balance",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (adjustBalance) {
                            "Turn OFF if your current Bank/Cash balance already reflects this payment."
                        } else {
                            "Safe: marks Done for $monthName without deducting from your current Bank/Cash balance."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                }
                Switch(
                    checked = adjustBalance,
                    onCheckedChange = { adjustBalance = it },
                    modifier = Modifier.testTag("confirm_recurring_adjust_balance_switch")
                )
            }
        }

        if (accountOptions.isNotEmpty()) {
            Text(
                text = if (adjustBalance) "Paid from (will be deducted)" else "Paid from (for record only — balance unchanged)",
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

        DatePickerField(
            label = "Payment date",
            dateYmd = dateYmd,
            onDateSelected = { dateYmd = it }
        )

        if (err.isNotEmpty()) {
            Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
        }

        PrimaryActionButton(
            text = if (adjustBalance) "Yes, Mark Done & Deduct" else "Mark Done (Keep Balance Unchanged)",
            onClick = {
                val parsed = MoneyUtils.parseDecimalInput(amountText)
                if (parsed == null || parsed <= 0.0) {
                    err = "Enter a valid amount."
                } else {
                    onConfirmDone(parsed, selectedPm, dateYmd, adjustBalance)
                    onDismiss()
                }
            },
            modifier = Modifier.testTag("confirm_recurring_yes_btn")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    onNotYet()
                    onDismiss()
                },
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 46.dp)
                    .testTag("confirm_recurring_not_yet_btn")
            ) {
                Text("Not yet", fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = {
                    onSkipMonth()
                    onDismiss()
                },
                shape = CircleShape,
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
