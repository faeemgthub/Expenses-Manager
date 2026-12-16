package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CreditCardEntity
import com.example.data.LoanEntity
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.MoneyUtils
import com.example.domain.TransactionKind
import com.example.ui.ExpenseUiState
import com.example.ui.theme.LocalMoneyColors

/**
 * Displays the non-final "Auto-classified: <type>" pill on an inferred transaction row along
 * with one-tap Confirm, Change, and Link matching loan / card actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoClassificationActionRow(
    tx: TransactionEntity,
    uiState: ExpenseUiState,
    onConfirm: (FinancialAnalyticsEngine.TransactionClassificationInfo) -> Unit,
    onChangeClick: () -> Unit,
    onLinkLoanClick: () -> Unit,
    onLinkCardClick: () -> Unit,
    testTagPrefix: String
) {
    val mc = LocalMoneyColors.current
    val info = remember(
        tx.id, tx.txKind, tx.tags, tx.note, tx.category, tx.isIncome,
        uiState.loans, uiState.cards
    ) {
        FinancialAnalyticsEngine.inspectClassification(tx, uiState.loans, uiState.cards)
    }

    val showUnlinkedLoanPrompt = info.needsLoanLink && uiState.loans.isNotEmpty()
    val showUnlinkedCardPrompt = info.needsCardLink && uiState.cards.isNotEmpty()

    if (!info.isAutoSuggested && !showUnlinkedLoanPrompt && !showUnlinkedCardPrompt) return

    Spacer(modifier = Modifier.height(6.dp))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (info.isAutoSuggested) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = mc.warning.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, mc.warning.copy(alpha = 0.35f)),
                modifier = Modifier.testTag("${testTagPrefix}_auto_badge_${tx.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Auto-classified as ${info.kind.label}",
                        tint = mc.warning,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Auto-classified: ${info.kind.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.warning,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                onClick = { onConfirm(info) },
                shape = RoundedCornerShape(8.dp),
                color = mc.income.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, mc.income.copy(alpha = 0.40f)),
                modifier = Modifier.testTag("${testTagPrefix}_auto_confirm_${tx.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Confirm classification",
                        tint = mc.income,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Confirm",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.income,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Surface(
                onClick = onChangeClick,
                shape = RoundedCornerShape(8.dp),
                color = mc.surfacePill,
                border = BorderStroke(1.dp, mc.dividerLine),
                modifier = Modifier.testTag("${testTagPrefix}_auto_change_${tx.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Change classification",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Change",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (showUnlinkedLoanPrompt) {
            val loanLabel = info.suggestedLoan?.let { "Link: ${it.name}" } ?: "Link Loan"
            Surface(
                onClick = onLinkLoanClick,
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)),
                modifier = Modifier.testTag("${testTagPrefix}_link_loan_${tx.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = loanLabel,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = loanLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (showUnlinkedCardPrompt) {
            val cardLabel = info.suggestedCard?.let { "Link: ${it.name}" } ?: "Link Card"
            Surface(
                onClick = onLinkCardClick,
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)),
                modifier = Modifier.testTag("${testTagPrefix}_link_card_${tx.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = cardLabel,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = cardLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun ChangeTransactionClassificationDialog(
    tx: TransactionEntity,
    currentKind: TransactionKind,
    onSelectKind: (TransactionKind) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    val options = listOf(
        TransactionKind.CONSUMPTION_EXPENSE,
        TransactionKind.LOAN_EMI_REPAYMENT,
        TransactionKind.CREDIT_CARD_PAYMENT,
        TransactionKind.INVESTMENT_CONTRIBUTION,
        TransactionKind.INSURANCE_PREMIUM
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = mc.cardBackground,
        title = {
            Text(
                text = "Change Classification",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "${tx.note.ifBlank { tx.category }} · Choose how this entry is classified:",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
                Spacer(modifier = Modifier.height(4.dp))
                options.forEach { kind ->
                    val selected = kind == currentKind
                    Surface(
                        onClick = { onSelectKind(kind) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else mc.surfacePill,
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else mc.dividerLine
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pick_kind_${kind.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = kind.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected: ${kind.label}",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = mc.mutedText)
            }
        }
    )
}

@Composable
fun LinkMatchingLoanDialog(
    tx: TransactionEntity,
    loans: List<LoanEntity>,
    suggestedLoan: LoanEntity?,
    currency: String,
    onLink: (LoanEntity, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    var selectedId by remember(tx.id, loans) {
        mutableStateOf((suggestedLoan ?: loans.firstOrNull())?.id)
    }
    var adjustBalance by remember(tx.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = mc.cardBackground,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AccountBalance,
                contentDescription = "Link matching loan",
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Link Matching Loan",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Link \"${tx.note.ifBlank { tx.category }}\" (${MoneyUtils.formatMoney(tx.amount, currency)}) to a loan so EMI splits and reports stay accurate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
                loans.forEach { loan ->
                    val isSelected = selectedId == loan.id
                    val isSuggested = suggestedLoan?.id == loan.id
                    Surface(
                        onClick = { selectedId = loan.id },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else mc.surfacePill,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else mc.dividerLine
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedId = loan.id }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isSuggested) "${loan.name} (Best match)" else loan.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Outstanding ${MoneyUtils.formatMoney(loan.outstanding, currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { adjustBalance = !adjustBalance }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = adjustBalance,
                        onCheckedChange = { adjustBalance = it }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Also reduce loan outstanding",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Leave unchecked if your loan balance already includes this payment.",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText
                        )
                    }
                }
            }
        },
        confirmButton = {
            val chosen = loans.firstOrNull { it.id == selectedId }
            Button(
                enabled = chosen != null,
                onClick = { chosen?.let { onLink(it, adjustBalance) } }
            ) {
                Text("Link Loan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Not Now", color = mc.mutedText)
            }
        }
    )
}

@Composable
fun LinkMatchingCardDialog(
    tx: TransactionEntity,
    cards: List<CreditCardEntity>,
    suggestedCard: CreditCardEntity?,
    currency: String,
    onLink: (CreditCardEntity, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val mc = LocalMoneyColors.current
    var selectedId by remember(tx.id, cards) {
        mutableStateOf((suggestedCard ?: cards.firstOrNull())?.id)
    }
    var adjustBalance by remember(tx.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = mc.cardBackground,
        icon = {
            Icon(
                imageVector = Icons.Rounded.CreditCard,
                contentDescription = "Link matching credit card",
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Link Matching Credit Card",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Link \"${tx.note.ifBlank { tx.category }}\" (${MoneyUtils.formatMoney(tx.amount, currency)}) to the card you settled.",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
                cards.forEach { card ->
                    val isSelected = selectedId == card.id
                    val isSuggested = suggestedCard?.id == card.id
                    Surface(
                        onClick = { selectedId = card.id },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else mc.surfacePill,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else mc.dividerLine
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { selectedId = card.id }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = buildString {
                                        append(card.name)
                                        if (card.last4.isNotBlank()) append(" ••${card.last4}")
                                        if (isSuggested) append(" (Best match)")
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Current due ${MoneyUtils.formatMoney(card.outstanding, currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { adjustBalance = !adjustBalance }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = adjustBalance,
                        onCheckedChange = { adjustBalance = it }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Also reduce card outstanding due",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Leave unchecked if your card due already reflects this payment.",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText
                        )
                    }
                }
            }
        },
        confirmButton = {
            val chosen = cards.firstOrNull { it.id == selectedId }
            Button(
                enabled = chosen != null,
                onClick = { chosen?.let { onLink(it, adjustBalance) } }
            ) {
                Text("Link Card")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Not Now", color = mc.mutedText)
            }
        }
    )
}
