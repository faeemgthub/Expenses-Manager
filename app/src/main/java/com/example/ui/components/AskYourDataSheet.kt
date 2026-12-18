package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.AskDataAnswer
import com.example.domain.SearchAndInsightsEngine
import com.example.ui.ExpenseUiState
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.OutfitDisplay

@Composable
fun AskYourDataSheetContent(
    uiState: ExpenseUiState,
    onOpenMatchingTransactions: ((Set<Long>) -> Unit)? = null,
    onClose: () -> Unit
) {
    val mc = LocalMoneyColors.current
    var askQuestionText by remember { mutableStateOf("") }

    val askAnswer: AskDataAnswer? = remember(
        askQuestionText,
        uiState.transactions,
        uiState.transfers,
        uiState.accounts,
        uiState.loans,
        uiState.categories,
        uiState.recurring,
        uiState.cards,
        uiState.insurances,
        uiState.currency,
        uiState.hideBalances,
        uiState.viewYear,
        uiState.viewMonth
    ) {
        if (askQuestionText.isBlank()) null
        else SearchAndInsightsEngine.answerQuery(
            rawQuery = askQuestionText,
            transactions = uiState.transactions,
            transfers = uiState.transfers,
            accounts = uiState.accounts,
            loans = uiState.loans,
            categories = uiState.categories,
            recurring = uiState.recurring,
            cards = uiState.cards,
            insurances = uiState.insurances,
            currency = uiState.currency,
            hideBalances = uiState.hideBalances,
            referenceYear = uiState.viewYear,
            referenceMonth = uiState.viewMonth
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 32.dp)
            .testTag("ask_your_data_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "Ask your data",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = "Ask your data",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = OutfitDisplay,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = "Runs 100% on-device against your ledger",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText
                    )
                }
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = mc.mutedText)
            }
        }

        OutlinedTextField(
            value = askQuestionText,
            onValueChange = { askQuestionText = it },
            placeholder = { Text("e.g. how much on food last month") },
            singleLine = true,
            trailingIcon = if (askQuestionText.isNotBlank()) {
                {
                    IconButton(onClick = { askQuestionText = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear question")
                    }
                }
            } else null,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ask_sheet_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "how much on food last month",
                "total emi interest this year",
                "biggest expense this month",
                "savings rate last month",
                "subscriptions total",
                "total spent this month"
            ).forEach { sample ->
                FilterChip(
                    selected = askQuestionText.equals(sample, ignoreCase = true),
                    onClick = { askQuestionText = sample },
                    label = { Text(sample, style = MaterialTheme.typography.labelSmall) },
                    shape = CircleShape
                )
            }
        }

        if (askAnswer != null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = mc.surfacePill,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ask_sheet_answer_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = askAnswer.headline,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (askAnswer.understood) MaterialTheme.colorScheme.primary else mc.warning
                    )
                    Text(
                        text = askAnswer.detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    askAnswer.warningNote?.let { warn ->
                        Text(
                            text = warn,
                            style = MaterialTheme.typography.labelMedium,
                            color = mc.warning
                        )
                    }
                    if (askAnswer.matchingTxIds.isNotEmpty() && onOpenMatchingTransactions != null) {
                        OutlinedButton(
                            onClick = {
                                onClose()
                                onOpenMatchingTransactions(askAnswer.matchingTxIds.toSet())
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("ask_sheet_view_matches_btn")
                        ) {
                            Text("View ${askAnswer.matchingTxIds.size} matching entries in Activity")
                        }
                    }
                }
            }
        }
    }
}
