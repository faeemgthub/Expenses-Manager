package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.InsuranceEntity
import com.example.domain.InsuranceUtils
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import com.example.ui.components.DatePickerField
import com.example.ui.components.FintechCard
import com.example.ui.components.FintechHairlineDivider
import com.example.ui.components.MoneyTextField
import com.example.ui.components.PrimaryActionButton
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import java.util.Locale

fun insuranceTypeIcon(type: String): ImageVector = when (type.trim().lowercase(Locale.US)) {
    "health" -> Icons.Rounded.HealthAndSafety
    "term" -> Icons.Rounded.VerifiedUser
    "home loan" -> Icons.Rounded.HomeWork
    "vehicle" -> Icons.Rounded.DirectionsCar
    "life" -> Icons.Rounded.Favorite
    "travel" -> Icons.Rounded.FlightTakeoff
    else -> Icons.Rounded.Shield
}

fun insuranceTypeAccent(type: String, defaultPrimary: Color, income: Color, warning: Color): Color =
    when (type.trim().lowercase(Locale.US)) {
        "health" -> income
        "term" -> Color(0xFF60A5FA)
        "home loan" -> defaultPrimary
        "vehicle" -> warning
        "life" -> Color(0xFFF472B6)
        "travel" -> Color(0xFFA78BFA)
        else -> defaultPrimary
    }

@Composable
fun AddEditInsuranceSheetContent(
    existing: InsuranceEntity?,
    presetType: String?,
    uiState: ExpenseUiState,
    onSave: (InsuranceEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val initialType = existing?.type ?: presetType ?: "Health"
    var selectedType by remember(existing, presetType) { mutableStateOf(initialType) }
    var name by remember(existing, presetType) {
        mutableStateOf(
            existing?.name ?: when (presetType) {
                "Health" -> "Health Insurance"
                "Term" -> "Term Life Insurance"
                "Home Loan" -> "Home Loan Insurance"
                else -> ""
            }
        )
    }
    var insurer by remember(existing) { mutableStateOf(existing?.insurer ?: "") }
    var policyNo by remember(existing) { mutableStateOf(existing?.policyNumber ?: "") }
    var coverage by remember(existing) {
        mutableStateOf(
            if (existing != null && existing.coverageAmount > 0.0) existing.coverageAmount.toString() else ""
        )
    }
    var premium by remember(existing) {
        mutableStateOf(
            if (existing != null && existing.premiumAmount > 0.0) existing.premiumAmount.toString() else ""
        )
    }
    var frequency by remember(existing) { mutableStateOf(existing?.frequency ?: "Yearly") }
    var nextDueDate by remember(existing) {
        mutableStateOf(
            existing?.nextDueDate?.ifBlank { "" }
                ?: InsuranceUtils.advanceDueDate(MoneyUtils.todayYmd(), "Yearly")
        )
    }
    var linkedLoan by remember(existing) { mutableStateOf(existing?.linkedLoanName ?: "") }
    var notes by remember(existing) { mutableStateOf(existing?.notes ?: "") }
    var err by remember { mutableStateOf("") }

    val namePlaceholder = when (selectedType) {
        "Health" -> "e.g., HDFC Ergo Optima Secure"
        "Term" -> "e.g., LIC Tech Term / Max Life"
        "Home Loan" -> "e.g., SBI Rinn Raksha / Home Shield"
        "Vehicle" -> "e.g., Car Comprehensive Policy"
        "Life" -> "e.g., Endowment / ULIP Plan"
        else -> "Policy name"
    }

    Text(
        text = if (existing == null) "Add Insurance Policy" else "Edit Insurance Policy",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold
    )

    // Policy Type Chips
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "INSURANCE TYPE",
            style = MoneyTextStyles.sectionOverline.copy(fontSize = 10.sp),
            color = mc.mutedText
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InsuranceUtils.INSURANCE_TYPES.forEach { t ->
                val active = selectedType == t
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            selectedType = t
                            if (t == "Home Loan" && linkedLoan.isBlank()) {
                                linkedLoan = uiState.loans.firstOrNull {
                                    it.name.contains("home", ignoreCase = true)
                                }?.name ?: uiState.loans.firstOrNull()?.name ?: ""
                            }
                        }
                        .testTag("ins_type_${t.lowercase(Locale.US).replace(" ", "_")}"),
                    shape = CircleShape,
                    color = if (active) MaterialTheme.colorScheme.primary else mc.surfacePill,
                    border = BorderStroke(
                        1.dp,
                        if (active) MaterialTheme.colorScheme.primary else mc.dividerLine
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = insuranceTypeIcon(t),
                            contentDescription = null,
                            tint = if (active) MaterialTheme.colorScheme.onPrimary else mc.mutedText,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = t,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }

    MoneyTextField(
        value = name,
        onValueChange = { name = it; err = "" },
        label = "Policy name",
        placeholder = namePlaceholder
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MoneyTextField(
            value = insurer,
            onValueChange = { insurer = it },
            label = "Insurer (optional)",
            placeholder = "HDFC Ergo, LIC",
            modifier = Modifier.weight(1f)
        )
        MoneyTextField(
            value = policyNo,
            onValueChange = { policyNo = it },
            label = "Policy # (optional)",
            placeholder = "POL-1234",
            modifier = Modifier.weight(1f)
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MoneyTextField(
            value = coverage,
            onValueChange = { coverage = it; err = "" },
            label = "Coverage (${uiState.currency})",
            placeholder = "1000000",
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.weight(1f)
        )
        MoneyTextField(
            value = premium,
            onValueChange = { premium = it; err = "" },
            label = "Premium (${uiState.currency})",
            placeholder = "18500",
            keyboardType = KeyboardType.Decimal,
            modifier = Modifier.weight(1f)
        )
    }

    // Billing Frequency Chips
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "PREMIUM FREQUENCY",
            style = MoneyTextStyles.sectionOverline.copy(fontSize = 10.sp),
            color = mc.mutedText
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InsuranceUtils.FREQUENCIES.forEach { freq ->
                val active = frequency == freq
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { frequency = freq },
                    shape = CircleShape,
                    color = if (active) MaterialTheme.colorScheme.primary else mc.surfacePill,
                    border = BorderStroke(
                        1.dp,
                        if (active) MaterialTheme.colorScheme.primary else mc.dividerLine
                    )
                ) {
                    Text(
                        text = freq,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }

    if (frequency != "One-Time") {
        DatePickerField(
            label = "Next renewal / due date",
            dateYmd = nextDueDate,
            onDateSelected = { nextDueDate = it },
            allowClear = true
        )
    }

    // Optional Linked Loan picker (especially helpful for Home Loan Insurance)
    if (uiState.loans.isNotEmpty() && (selectedType == "Home Loan" || linkedLoan.isNotBlank())) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "LINKED LOAN (OPTIONAL)",
                style = MoneyTextStyles.sectionOverline.copy(fontSize = 10.sp),
                color = mc.mutedText
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val noneActive = linkedLoan.isBlank()
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { linkedLoan = "" },
                    shape = CircleShape,
                    color = if (noneActive) MaterialTheme.colorScheme.primary else mc.surfacePill
                ) {
                    Text(
                        text = "None",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (noneActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
                uiState.loans.forEach { loan ->
                    val active = linkedLoan == loan.name
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { linkedLoan = loan.name },
                        shape = CircleShape,
                        color = if (active) MaterialTheme.colorScheme.primary else mc.surfacePill
                    ) {
                        Text(
                            text = loan.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }

    MoneyTextField(
        value = notes,
        onValueChange = { notes = it },
        label = "Notes / Nominee (optional)",
        placeholder = "Family floater, nominee, waiting period"
    )

    if (err.isNotEmpty()) {
        Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
    }

    PrimaryActionButton(
        text = if (existing == null) "Save Insurance" else "Update Insurance",
        onClick = {
            val cleanName = name.trim()
            val covVal = MoneyUtils.parseDecimalInput(coverage) ?: 0.0
            val premVal = MoneyUtils.parseDecimalInput(premium)
            when {
                cleanName.isBlank() -> err = "Enter a policy name."
                premVal == null || premVal < 0.0 -> err = "Enter a valid premium amount."
                covVal < 0.0 -> err = "Coverage amount cannot be negative."
                else -> {
                    val due = if (frequency == "One-Time") "" else nextDueDate.trim()
                    onSave(
                        InsuranceEntity(
                            id = existing?.id ?: com.example.domain.IdGenerator.nextId(),
                            name = cleanName,
                            type = selectedType,
                            insurer = insurer.trim(),
                            policyNumber = policyNo.trim(),
                            coverageAmount = MoneyUtils.round2(covVal),
                            premiumAmount = MoneyUtils.round2(premVal),
                            frequency = frequency,
                            nextDueDate = due,
                            totalPaid = existing?.totalPaid ?: if (frequency == "One-Time") MoneyUtils.round2(premVal) else 0.0,
                            linkedLoanName = linkedLoan.trim(),
                            notes = notes.trim()
                        )
                    )
                }
            }
        },
        modifier = Modifier.testTag("save_insurance_btn")
    )

    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
        Text("Cancel", color = mc.mutedText)
    }
}

@Composable
fun PayInsurancePremiumSheetContent(
    insurance: InsuranceEntity,
    uiState: ExpenseUiState,
    onPayPremium: (InsuranceEntity, Double, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    var amountText by remember(insurance) { mutableStateOf(insurance.premiumAmount.toString()) }
    var dateText by remember(insurance) { mutableStateOf(MoneyUtils.todayYmd()) }
    val options = remember(uiState.accounts, uiState.cards) { uiState.accountOptions() }
    var selectedPm by remember(options) {
        mutableStateOf(
            uiState.prefs.lastPaymentMode.takeIf { key -> options.any { it.key == key } }
                ?: options.firstOrNull()?.key
                ?: ""
        )
    }
    var err by remember { mutableStateOf("") }

    val nextRenewalPreview = remember(insurance.nextDueDate, insurance.frequency, dateText) {
        InsuranceUtils.advanceDueDate(insurance.nextDueDate, insurance.frequency, dateText)
    }

    Text(
        text = "Pay Premium",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "${insurance.name} · ${insurance.type} Insurance",
        style = MaterialTheme.typography.bodyMedium,
        color = mc.mutedText
    )

    MoneyTextField(
        value = amountText,
        onValueChange = { amountText = it; err = "" },
        label = "Premium amount (${uiState.currency})",
        keyboardType = KeyboardType.Decimal
    )
    DatePickerField(
        label = "Payment date",
        dateYmd = dateText,
        onDateSelected = { dateText = it }
    )

    if (options.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "PAY FROM",
                style = MoneyTextStyles.sectionOverline.copy(fontSize = 10.sp),
                color = mc.mutedText
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                options.forEach { opt ->
                    val active = selectedPm == opt.key
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { selectedPm = opt.key },
                        shape = CircleShape,
                        color = if (active) MaterialTheme.colorScheme.primary else mc.surfacePill,
                        border = BorderStroke(
                            1.dp,
                            if (active) MaterialTheme.colorScheme.primary else mc.dividerLine
                        )
                    ) {
                        Text(
                            text = opt.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }

    if (nextRenewalPreview.isNotBlank() && insurance.frequency != "One-Time") {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = mc.surfacePill,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.EventRepeat,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Next renewal date will automatically update to ${MoneyUtils.formatDisplayDate(nextRenewalPreview)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }

    if (err.isNotEmpty()) {
        Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
    }

    PrimaryActionButton(
        text = "Record Premium Payment",
        onClick = {
            val amt = MoneyUtils.parseDecimalInput(amountText)
            if (amt == null || amt <= 0.0) {
                err = "Enter a valid premium amount."
            } else {
                onPayPremium(insurance, MoneyUtils.round2(amt), dateText.trim().ifBlank { MoneyUtils.todayYmd() }, selectedPm)
            }
        },
        modifier = Modifier.testTag("confirm_pay_premium_btn")
    )

    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
        Text("Cancel", color = mc.mutedText)
    }
}

@Composable
fun InsuranceDetailSheetContent(
    insurance: InsuranceEntity,
    uiState: ExpenseUiState,
    onPayPremium: () -> Unit,
    onEditInsurance: () -> Unit,
    onClose: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val cur = uiState.currency
    val hide = uiState.hideBalances
    val accent = insuranceTypeAccent(insurance.type, MaterialTheme.colorScheme.primary, mc.income, mc.warning)
    val due = remember(insurance.nextDueDate, insurance.frequency) {
        InsuranceUtils.dueInfo(insurance.nextDueDate, insurance.frequency)
    }
    val annual = InsuranceUtils.annualizedPremium(insurance.premiumAmount, insurance.frequency)
    val monthlyEq = InsuranceUtils.monthlyEquivalent(insurance.premiumAmount, insurance.frequency)

    val relatedTxs = remember(uiState.transactions, insurance.id, insurance.name) {
        val tagKey = "ins:${insurance.id}"
        uiState.transactions.filter { tx ->
            tx.tags.contains(tagKey) ||
                (tx.tags.contains("insurance") && tx.note.contains(insurance.name, ignoreCase = true))
        }.sortedByDescending { it.date }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = insuranceTypeIcon(insurance.type),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = insurance.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append("${insurance.type} Insurance")
                    if (insurance.insurer.isNotBlank()) append(" · ${insurance.insurer}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = mc.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    FintechCard(contentPadding = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "COVERAGE",
                    style = MoneyTextStyles.sectionOverline.copy(fontSize = 10.sp),
                    color = mc.mutedText
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = if (insurance.coverageAmount > 0.0) {
                        MoneyUtils.displayMoney(insurance.coverageAmount, cur, hide)
                    } else "Not set",
                    style = MoneyTextStyles.kpiAmount.copy(fontSize = 22.sp),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "PREMIUM",
                    style = MoneyTextStyles.sectionOverline.copy(fontSize = 10.sp),
                    color = mc.mutedText,
                    textAlign = TextAlign.End
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = MoneyUtils.displayMoney(insurance.premiumAmount, cur, hide) +
                        InsuranceUtils.frequencyShortSuffix(insurance.frequency),
                    style = MoneyTextStyles.rowAmount.copy(fontSize = 16.sp),
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        FintechHairlineDivider()
        Spacer(modifier = Modifier.height(12.dp))

        DetailInfoLine(label = "Renewal Status", value = due.label, valueColor = when {
            due.isOverdue -> mc.danger
            due.isUrgent -> mc.warning
            else -> MaterialTheme.colorScheme.onSurface
        })
        if (annual > 0.0) {
            DetailInfoLine(
                label = "Annual / Monthly Cost",
                value = "${MoneyUtils.displayMoney(annual, cur, hide)}/yr · ${MoneyUtils.displayMoney(monthlyEq, cur, hide)}/mo"
            )
        }
        DetailInfoLine(
            label = "Total Premiums Paid",
            value = MoneyUtils.displayMoney(insurance.totalPaid, cur, hide),
            valueColor = mc.income
        )
        if (insurance.policyNumber.isNotBlank()) {
            DetailInfoLine(label = "Policy Number", value = insurance.policyNumber)
        }
        if (insurance.linkedLoanName.isNotBlank()) {
            DetailInfoLine(label = "Linked Loan", value = insurance.linkedLoanName)
        }
        if (insurance.notes.isNotBlank()) {
            DetailInfoLine(label = "Notes", value = insurance.notes)
        }
    }

    if (relatedTxs.isNotEmpty()) {
        Text(
            text = "PAYMENT HISTORY (${relatedTxs.size})",
            style = MoneyTextStyles.sectionOverline.copy(fontSize = 10.sp),
            color = mc.mutedText
        )
        FintechCard(contentPadding = 12.dp) {
            relatedTxs.take(5).forEachIndexed { idx, tx ->
                if (idx > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    FintechHairlineDivider()
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tx.note.ifBlank { "Premium payment" },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = MoneyUtils.formatDisplayDate(tx.date),
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText
                        )
                    }
                    Text(
                        text = MoneyUtils.displayMoney(tx.amount, cur, hide),
                        style = MoneyTextStyles.rowAmount,
                        color = mc.danger
                    )
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PrimaryActionButton(
            text = "Pay Premium",
            onClick = onPayPremium,
            modifier = Modifier.weight(1.2f)
        )
        OutlinedButton(
            onClick = onEditInsurance,
            modifier = Modifier
                .weight(0.9f)
                .heightIn(min = 50.dp)
        ) {
            Text("Edit", fontWeight = FontWeight.SemiBold)
        }
    }

    TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
        Text("Close", color = mc.mutedText)
    }
}

@Composable
private fun DetailInfoLine(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val mc = LocalMoneyColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = mc.mutedText,
            modifier = Modifier.weight(0.9f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.1f)
        )
    }
}
