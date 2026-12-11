package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import com.example.ui.theme.parseHexColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PdfReportScreen(
    uiState: ExpenseUiState,
    year: Int,
    month: Int,
    onSavePdf: () -> Unit,
    onSharePdf: () -> Unit,
    onPrintPdf: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val key = MoneyUtils.yearMonthKey(year, month)
    val monthLabel = MoneyUtils.monthLongLabel(year, month)
    val genDate = remember { SimpleDateFormat("d MMM yyyy", Locale.US).format(Date()) }
    val items = remember(uiState.transactions, key) {
        uiState.transactions.filter { it.date.startsWith(key) }
            .sortedWith(compareBy<com.example.data.TransactionEntity> { it.date }.thenBy { it.id })
    }
    val inc = items.filter { it.isIncome }.sumOf { it.amount }
    val exp = items.filter { !it.isIncome }.sumOf { it.amount }
    val net = inc - exp
    val byCat = items.filter { !it.isIncome }.groupBy { it.category }.mapValues { e -> e.value.sumOf { it.amount } }
        .entries.sortedByDescending { it.value }
    val top5 = items.filter { !it.isIncome }.sortedByDescending { it.amount }.take(5)

    fun fmt(v: Double) = MoneyUtils.formatMoney(v, uiState.currency)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF525659))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Sticky Action Bar
        Surface(color = Color(0xFF111827)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onSavePdf,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).testTag("pdf_save_button")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save PDF", fontWeight = FontWeight.Bold)
                }
                IconButton(
                    onClick = onSharePdf,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .testTag("pdf_share_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share PDF", tint = Color.White)
                }
                IconButton(
                    onClick = onPrintPdf,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .testTag("pdf_print_button")
                ) {
                    Icon(Icons.Rounded.Print, contentDescription = "Print statement", tint = Color.White)
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .testTag("pdf_close_button")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close report", tint = Color.White)
                }
            }
        }

        // Paper Sheet Preview
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = Color.White,
                shadowElevation = 6.dp
            ) {
                Column {
                    // Teal Header
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0F766E))
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text("Monthly Financial Statement", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Text(monthLabel, color = Color(0xFFCCFBF1), fontSize = 13.sp)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Generated $genDate", color = Color(0xFFCCFBF1), fontSize = 11.sp)
                                Text("Currency ${uiState.currency}", color = Color(0xFFCCFBF1), fontSize = 11.sp)
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // 2x2 KPI Grid
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatementKpiBox("TOTAL INCOME", fmt(inc), Color(0xFF16A34A), Modifier.weight(1f))
                            StatementKpiBox("TOTAL EXPENSES", fmt(exp), Color(0xFFEF4444), Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatementKpiBox("NET SAVINGS", fmt(net), Color(0xFF0F766E), Modifier.weight(1f))
                            StatementKpiBox(
                                "BUDGET",
                                if (uiState.prefs.monthlyBudget > 0) "${fmt(exp)} / ${fmt(uiState.prefs.monthlyBudget)}" else "Not set",
                                Color(0xFF7C3AED),
                                Modifier.weight(1f)
                            )
                        }

                        // Category Breakdown
                        Text("SPENDING BY CATEGORY", color = Color(0xFF0F766E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        if (byCat.isEmpty()) {
                            Text("No expenses this month", color = Color(0xFF6B7280), fontSize = 13.sp)
                        } else {
                            byCat.forEach { (catName, amt) ->
                                val cat = uiState.categoryInfo(catName)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${cat.emoji} $catName", color = Color(0xFF111827), fontSize = 13.sp)
                                    Text(
                                        "${fmt(amt)} (${String.format(Locale.US, "%.1f", amt / exp * 100)}%)",
                                        color = Color(0xFF111827),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = Color(0xFFE5E7EB))

                        // Top 5 Biggest Expenses
                        Text("TOP 5 BIGGEST EXPENSES", color = Color(0xFF0F766E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        if (top5.isEmpty()) {
                            Text("No expenses this month", color = Color(0xFF6B7280), fontSize = 13.sp)
                        } else {
                            top5.forEachIndexed { idx, tx ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "${idx + 1}. ${tx.note.ifBlank { tx.category }}",
                                        color = Color(0xFF111827),
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(fmt(tx.amount), color = Color(0xFF111827), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        HorizontalDivider(color = Color(0xFFE5E7EB))

                        // Itemized Ledger
                        Text("ITEMIZED LEDGER (${items.size} ENTRIES)", color = Color(0xFF0F766E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        if (items.isEmpty()) {
                            Text("No entries this month", color = Color(0xFF6B7280), fontSize = 13.sp)
                        } else {
                            items.forEachIndexed { idx, tx ->
                                val cat = uiState.categoryInfo(tx.category)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (idx % 2 == 1) Color(0xFFF8FAFC) else Color.White)
                                        .padding(vertical = 5.dp, horizontal = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tx.note.ifBlank { tx.category },
                                            color = Color(0xFF111827),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${tx.date} · ${tx.category}",
                                            color = parseHexColor(cat.colorHex),
                                            fontSize = 11.sp
                                        )
                                    }
                                    Text(
                                        text = (if (tx.isIncome) "+" else "") + fmt(tx.amount),
                                        color = if (tx.isIncome) Color(0xFF16A34A) else Color(0xFF111827),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = Color(0xFFE5E7EB))
                        Text(
                            text = "Generated offline by Expense Manager · 100% Private Local Data",
                            color = Color(0xFF9CA3AF),
                            fontSize = 11.sp,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatementKpiBox(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFFF8FAFC)
    ) {
        Column {
            Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(accent))
            Column(modifier = Modifier.padding(10.dp)) {
                Text(label, fontSize = 10.sp, color = Color(0xFF6B7280), fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(value, fontSize = 14.sp, color = accent, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
