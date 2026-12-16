package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.InsuranceEntity
import com.example.domain.InsuranceUtils
import com.example.domain.MoneyUtils
import com.example.ui.components.FintechCard
import com.example.ui.components.FintechHairlineDivider
import com.example.ui.sheets.insuranceTypeAccent
import com.example.ui.sheets.insuranceTypeIcon
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import kotlin.math.abs

@Composable
internal fun FintechInsuranceCard(
    insurance: InsuranceEntity,
    currency: String,
    hideBalances: Boolean,
    isDeleteArmed: Boolean,
    onPayPremium: () -> Unit,
    onDetails: () -> Unit,
    onEdit: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val accent = insuranceTypeAccent(
        type = insurance.type,
        defaultPrimary = MaterialTheme.colorScheme.primary,
        income = mc.income,
        warning = mc.warning
    )
    val due = remember(insurance.nextDueDate, insurance.frequency) {
        InsuranceUtils.dueInfo(insurance.nextDueDate, insurance.frequency)
    }
    val freqSuffix = InsuranceUtils.frequencyShortSuffix(insurance.frequency)
    val monthlyEq = InsuranceUtils.monthlyEquivalent(insurance.premiumAmount, insurance.frequency)

    FintechCard(
        contentPadding = 18.dp,
        modifier = Modifier.testTag("insurance_card_${insurance.id}")
    ) {
        // Header Row: Icon + Policy Name + Type Pill + Delete
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = insuranceTypeIcon(insurance.type),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Text(
                    text = insurance.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = insurance.type,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            IconButton(
                onClick = onDeleteClick
            ) {
                Icon(
                    imageVector = if (isDeleteArmed) Icons.Rounded.DeleteForever else Icons.Rounded.DeleteOutline,
                    contentDescription = if (isDeleteArmed) "Confirm delete insurance" else "Delete insurance",
                    tint = if (isDeleteArmed) mc.danger else mc.mutedText.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Main Coverage (Left) & Premium + Renewal Status (Right, strictly right-aligned)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "COVERAGE",
                    style = MoneyTextStyles.sectionOverline.copy(fontSize = 10.sp),
                    color = mc.mutedText,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = if (insurance.coverageAmount > 0.0) {
                        MoneyUtils.displayMoney(
                            insurance.coverageAmount,
                            currency,
                            hideBalances,
                            compact = abs(insurance.coverageAmount) >= 10_000_000.0
                        )
                    } else "Active Cover",
                    style = MoneyTextStyles.kpiAmount.copy(fontSize = 23.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = MoneyUtils.displayMoney(insurance.premiumAmount, currency, hideBalances) + freqSuffix,
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    maxLines = 1
                )
                if (monthlyEq > 0.0 && !insurance.frequency.equals("Monthly", ignoreCase = true)) {
                    Text(
                        text = "${MoneyUtils.displayMoney(monthlyEq, currency, hideBalances)}/mo eq.",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                        textAlign = TextAlign.End,
                        maxLines = 1
                    )
                }
                Text(
                    text = due.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = when {
                        due.isOverdue -> mc.danger
                        due.isUrgent -> mc.warning
                        else -> mc.mutedText
                    },
                    textAlign = TextAlign.End,
                    maxLines = 1
                )
            }
        }

        // Metadata line: Insurer / Linked Loan / Total Paid
        val metaParts = buildList {
            if (insurance.insurer.isNotBlank()) add(insurance.insurer)
            if (insurance.linkedLoanName.isNotBlank()) add("Linked: ${insurance.linkedLoanName}")
            if (insurance.policyNumber.isNotBlank()) add("#${insurance.policyNumber}")
        }
        Spacer(modifier = Modifier.height(10.dp))
        FintechHairlineDivider()
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (metaParts.isNotEmpty()) metaParts.joinToString(" · ") else "${insurance.type} policy",
                style = MaterialTheme.typography.labelSmall,
                color = mc.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (insurance.totalPaid > 0.0) {
                Text(
                    text = "Paid ${MoneyUtils.displayMoney(insurance.totalPaid, currency, hideBalances, compact = abs(insurance.totalPaid) >= 100000)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = mc.income,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Action Buttons Row (mirrors FintechLoanCard)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier
                    .weight(1.25f)
                    .minimumInteractiveComponentSize()
                    .height(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onPayPremium)
                    .testTag("insurance_pay_${insurance.id}"),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primary
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Pay Premium",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
            Surface(
                modifier = Modifier
                    .weight(0.9f)
                    .minimumInteractiveComponentSize()
                    .height(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onDetails)
                    .testTag("insurance_details_${insurance.id}"),
                shape = RoundedCornerShape(12.dp),
                color = mc.surfacePill,
                border = BorderStroke(1.dp, mc.dividerLine)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Details",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Surface(
                modifier = Modifier
                    .weight(0.75f)
                    .minimumInteractiveComponentSize()
                    .height(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onEdit)
                    .testTag("insurance_edit_${insurance.id}"),
                shape = RoundedCornerShape(12.dp),
                color = mc.surfacePill,
                border = BorderStroke(1.dp, mc.dividerLine)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Edit",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
