package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.TransactionEntity
import com.example.domain.FinancialAnalyticsEngine
import com.example.domain.FinancialReportType
import com.example.domain.MoneyUtils
import com.example.domain.PdfStatementGenerator
import com.example.domain.TransactionKind
import com.example.ui.ExpenseUiState
import com.example.ui.components.DatePickerField
import com.example.ui.theme.LocalMoneyColors
import java.util.Locale
import kotlin.math.abs

@Composable
fun PdfReportScreen(
    uiState: ExpenseUiState,
    year: Int,
    month: Int,
    onSavePdf: () -> Unit,
    onSharePdf: () -> Unit,
    onPrintPdf: () -> Unit,
    onSaveConfiguredPdf: ((FinancialReportType, String, String) -> Unit)? = null,
    onShareConfiguredPdf: ((FinancialReportType, String, String) -> Unit)? = null,
    onPrintConfiguredPdf: ((FinancialReportType, String, String) -> Unit)? = null,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val mc = LocalMoneyColors.current
    var selectedType by remember { mutableStateOf(FinancialReportType.MONTHLY_SUMMARY) }
    var customStart by remember(year, month) { mutableStateOf(MoneyUtils.formatYmd(year, month, 1)) }
    var customEnd by remember(year, month) { mutableStateOf(MoneyUtils.todayYmd()) }

    val (startYmd, endYmd, periodLabel) = remember(year, month, selectedType, customStart, customEnd) {
        PdfStatementGenerator.resolvePeriodBounds(year, month, selectedType, customStart, customEnd)
    }

    val periodTxs = remember(uiState.transactions, startYmd, endYmd) {
        uiState.transactions
            .distinctBy { it.id }
            .filter {
                val d = it.date.trim().take(10)
                d >= startYmd && d <= endYmd
            }
            .sortedWith(compareBy<TransactionEntity> { it.date.trim().take(10) }.thenBy { it.id })
    }

    val summary = remember(periodTxs, uiState.transfers, uiState.accounts, uiState.loans, startYmd, endYmd) {
        FinancialAnalyticsEngine.summarizePeriod(
            transactions = periodTxs,
            transfers = uiState.transfers,
            accounts = uiState.accounts,
            startYmd = startYmd,
            endYmd = endYmd,
            allTransactionsForBalance = uiState.transactions,
            loans = uiState.loans
        )
    }

    val accountSummaries = remember(uiState.accounts, uiState.transactions, uiState.transfers, startYmd, endYmd) {
        FinancialAnalyticsEngine.summarizeByAccount(
            accounts = uiState.accounts,
            transactions = uiState.transactions,
            transfers = uiState.transfers,
            startYmd = startYmd,
            endYmd = endYmd
        )
    }

    val genDate = remember { MoneyUtils.formatTimestampDmyTime(System.currentTimeMillis()) }
    fun fmt(v: Double) = MoneyUtils.formatMoneyExact2(v, uiState.currency)
    val topLargest = remember(periodTxs) { FinancialAnalyticsEngine.topLargestTransactions(periodTxs, limit = 5) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF211B18))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Action Bar + 12-Report Template Selector
        Surface(color = Color(0xFF1A1412)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            if (onSaveConfiguredPdf != null) onSaveConfiguredPdf(selectedType, startYmd, endYmd)
                            else onSavePdf()
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = mc.heroPrimary,
                            contentColor = Color(0xFFFCEEE6)
                        ),
                        modifier = Modifier.weight(1f).testTag("pdf_save_button")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = "Save PDF", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save PDF", fontWeight = FontWeight.Bold)
                    }
                    IconButton(
                        onClick = {
                            if (onShareConfiguredPdf != null) onShareConfiguredPdf(selectedType, startYmd, endYmd)
                            else onSharePdf()
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .testTag("pdf_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share PDF", tint = Color.White)
                    }
                    IconButton(
                        onClick = {
                            if (onPrintConfiguredPdf != null) onPrintConfiguredPdf(selectedType, startYmd, endYmd)
                            else onPrintPdf()
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .testTag("pdf_print_button")
                    ) {
                        Icon(Icons.Rounded.Print, contentDescription = "Print statement", tint = Color.White)
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .testTag("pdf_close_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close report", tint = Color.White)
                    }
                }

                // 12-Report Template Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FinancialReportType.entries.forEach { rt ->
                        val active = selectedType == rt
                        Surface(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { selectedType = rt }
                                .testTag("pdf_type_${rt.name.lowercase()}"),
                            shape = CircleShape,
                            color = if (active) mc.heroPrimary else Color.White.copy(alpha = 0.1f),
                            border = BorderStroke(1.dp, if (active) mc.heroPrimary else Color.White.copy(alpha = 0.16f))
                        ) {
                            Text(
                                text = rt.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) Color(0xFFFCEEE6) else Color.White.copy(alpha = 0.82f),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                if (selectedType == FinancialReportType.CUSTOM_DATE_RANGE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DatePickerField(
                            dateYmd = customStart,
                            onDateSelected = { customStart = it },
                            label = "Start date",
                            placeholder = "DD-MM-YYYY",
                            modifier = Modifier.weight(1f)
                        )
                        DatePickerField(
                            dateYmd = customEnd,
                            onDateSelected = { customEnd = it },
                            label = "End date",
                            placeholder = "DD-MM-YYYY",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Paper Preview Sheet
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = Color.White,
                shadowElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Editorial Copper & Espresso Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "EXPENSE MANAGER",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF83452A),
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = selectedType.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF1D1714)
                            )
                            Text(
                                text = "$periodLabel · ${if (summary.isMonthToDate) "Month-to-Date" else "Completed Period"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF6B5E57)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFF9F6F3),
                            border = BorderStroke(1.dp, Color(0xFFDDD3CB))
                        ) {
                            Text(
                                text = "${periodTxs.size} entries",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF83452A),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = Color(0xFF1D1714), thickness = 1.dp)

                    // Accurate 2x2 KPI Grid
                    val savingsText = when {
                        summary.savingsRatePercent == null -> "N/A (No income)"
                        summary.savingsRatePercent < 0.0 -> String.format(Locale.US, "%.1f%% deficit", abs(summary.savingsRatePercent))
                        else -> String.format(Locale.US, "%.1f%% saved", summary.savingsRatePercent)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PreviewKpiBox("Total Income", fmt(summary.totalIncome), Color(0xFF15803D), Modifier.weight(1f))
                        PreviewKpiBox("Real Expenses", fmt(summary.totalRealExpenses), Color(0xFFB91C1C), Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PreviewKpiBox("Loan Repayments", fmt(summary.totalLoanRepayments), Color(0xFF1D1714), Modifier.weight(1f))
                        PreviewKpiBox(
                            "Net Savings ($savingsText)",
                            (if (summary.savingsAmount >= 0) "+" else "-") + fmt(abs(summary.savingsAmount)),
                            if (summary.savingsAmount >= 0) Color(0xFF15803D) else Color(0xFFB91C1C),
                            Modifier.weight(1f)
                        )
                    }

                    // Classification Breakdown Table
                    Text(
                        text = "FINANCIAL CLASSIFICATION BREAKDOWN",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF83452A)
                    )
                    PreviewRow("Opening Liquid Balance", fmt(summary.openingBalance))
                    PreviewRow("Loan Repayments (Principal)", fmt(summary.loanPrincipalPaid))
                    PreviewRow("Loan Repayments (Interest)", fmt(summary.loanInterestPaid))
                    PreviewRow("Investments & Savings", fmt(summary.investmentContributions))
                    PreviewRow("Insurance Premiums", fmt(summary.insurancePremiums))
                    PreviewRow("Credit Card Bill Payments", fmt(summary.creditCardPayments))
                    PreviewRow("Internal Transfers (Neutral)", fmt(summary.internalTransfers))
                    PreviewRow("Closing Liquid Balance", fmt(summary.closingBalance), bold = true)

                    // Account Reconciliation Summary
                    if (accountSummaries.isNotEmpty()) {
                        HorizontalDivider(color = Color(0xFFDDD3CB))
                        Text(
                            text = "ACCOUNT RECONCILIATION SUMMARY",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF83452A)
                        )
                        accountSummaries.forEach { acc ->
                            PreviewRow(
                                label = "${acc.account.name} (Open ${fmt(acc.openingBalance)})",
                                value = "Close ${fmt(acc.closingBalance)}",
                                bold = true
                            )
                        }
                    }

                    // Top 5 Largest Transactions Preview
                    if (topLargest.isNotEmpty()) {
                        HorizontalDivider(color = Color(0xFFDDD3CB))
                        Text(
                            text = "LARGEST TRANSACTIONS (TOP ${topLargest.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF83452A)
                        )
                        topLargest.forEachIndexed { idx, tx ->
                            PreviewRow(
                                label = "${idx + 1}. ${MoneyUtils.formatDisplayDate(tx.date)} · ${tx.note.ifBlank { tx.category }}",
                                value = fmt(tx.amount),
                                bold = true
                            )
                        }
                    }

                    // Preview first 12 entries + note that exported PDF includes ALL entries paginated
                    HorizontalDivider(color = Color(0xFFDDD3CB))
                    Text(
                        text = "LEDGER PREVIEW (${periodTxs.size} TOTAL IN EXPORTED PDF)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF83452A)
                    )
                    if (periodTxs.isEmpty()) {
                        Text(
                            text = "No transactions in this period.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF6B5E57)
                        )
                    } else {
                        periodTxs.take(12).forEach { tx ->
                            val kind = FinancialAnalyticsEngine.classifyTransaction(tx)
                            PreviewRow(
                                label = "${MoneyUtils.formatDisplayDate(tx.date)} · ${tx.note.ifBlank { tx.category }} (${kind.label})",
                                value = (if (tx.isIncome) "+" else "-") + fmt(tx.amount),
                                valueColor = if (tx.isIncome) Color(0xFF15803D) else Color(0xFF1D1714)
                            )
                        }
                        if (periodTxs.size > 12) {
                            Text(
                                text = "+ ${periodTxs.size - 12} more entries included automatically across paginated pages in the exported PDF.",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF83452A)
                            )
                        }
                    }

                    HorizontalDivider(color = Color(0xFFDDD3CB))
                    Text(
                        text = "Generated offline on $genDate · Standard Unicode font · Exact Page X of Y pagination",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF6B5E57),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewKpiBox(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFFF9F6F3),
        border = BorderStroke(1.dp, Color(0xFFDDD3CB))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF6B5E57),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.ExtraBold,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PreviewRow(
    label: String,
    value: String,
    bold: Boolean = false,
    valueColor: Color = Color(0xFF1D1714)
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = Color(0xFF1D1714),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 10.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}
