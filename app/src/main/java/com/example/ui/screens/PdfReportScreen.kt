package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import com.example.domain.MoneyUtils
import com.example.ui.ExpenseUiState
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.parseHexColor
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class PdfPreviewTab(val label: String) {
    MONTH_SUMMARY("Month Summary"),
    CASH_FLOW("Cash Flow Analysis")
}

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
    val mc = LocalMoneyColors.current
    var activeTab by remember { mutableStateOf(PdfPreviewTab.MONTH_SUMMARY) }

    val key = MoneyUtils.yearMonthKey(year, month)
    val (prevY, prevM) = MoneyUtils.prevYearMonth(year, month)
    val prevKey = MoneyUtils.yearMonthKey(prevY, prevM)
    val monthLabel = MoneyUtils.monthLongLabel(year, month)
    val genDate = remember { MoneyUtils.formatTimestampDmyTime(System.currentTimeMillis()) }
    val currencyCode = MoneyUtils.currencyCode(uiState.currency)

    val items = remember(uiState.transactions, key) {
        uiState.transactions.filter { it.date.startsWith(key) }
            .sortedWith(compareBy<TransactionEntity> { it.date }.thenBy { it.id })
    }
    val prevItems = remember(uiState.transactions, prevKey) {
        uiState.transactions.filter { it.date.startsWith(prevKey) }
    }

    val inc = items.filter { it.isIncome }.sumOf { it.amount }
    val exp = items.filter { MoneyUtils.isOperatingExpense(it) }.sumOf { it.amount }
    val net = inc - exp
    val prevInc = prevItems.filter { it.isIncome }.sumOf { it.amount }
    val prevExp = prevItems.filter { MoneyUtils.isOperatingExpense(it) }.sumOf { it.amount }
    val incDelta = MoneyUtils.pctChange(inc, prevInc)
    val expDelta = MoneyUtils.pctChange(exp, prevExp)
    val savingsRate = if (inc > 0) (net / inc * 100.0) else null

    data class ReportCatRow(val name: String, val color: Color, val entries: Int, val amount: Double, val share: Double, val perEntry: Double)
    val expCats = remember(items, uiState.categories) {
        items.filter { MoneyUtils.isOperatingExpense(it) }.groupBy { it.category }.map { (catName, list) ->
            val sum = list.sumOf { it.amount }
            ReportCatRow(
                name = catName,
                color = parseHexColor(uiState.categoryInfo(catName).colorHex),
                entries = list.size,
                amount = sum,
                share = if (exp > 0) sum / exp * 100.0 else 0.0,
                perEntry = sum / list.size
            )
        }.sortedByDescending { it.amount }
    }
    val incCats = remember(items) {
        items.filter { it.isIncome }.groupBy { it.note.ifBlank { "Income" } }.map { (lbl, list) ->
            val sum = list.sumOf { it.amount }
            ReportCatRow(
                name = lbl,
                color = Color(0xFFEC4899),
                entries = list.size,
                amount = sum,
                share = if (inc > 0) sum / inc * 100.0 else 0.0,
                perEntry = sum / list.size
            )
        }.sortedByDescending { it.amount }
    }
    val largest = remember(items) { items.sortedByDescending { it.amount }.take(10) }

    data class MonthlyFlowRow(val label: String, val entries: Int, val inc: Double, val exp: Double, val net: Double)
    val monthlyRows = remember(uiState.transactions, year, month) {
        (5 downTo 0).mapNotNull { offset ->
            val cal = Calendar.getInstance().apply {
                set(year, month, 1)
                add(Calendar.MONTH, -offset)
            }
            val cy = cal.get(Calendar.YEAR)
            val cm = cal.get(Calendar.MONTH)
            val mk = MoneyUtils.yearMonthKey(cy, cm)
            val mList = uiState.transactions.filter { it.date.startsWith(mk) }
            if (mList.isEmpty() && offset != 0) null
            else {
                val mi = mList.filter { it.isIncome }.sumOf { it.amount }
                val me = mList.filter { MoneyUtils.isOperatingExpense(it) }.sumOf { it.amount }
                MonthlyFlowRow(MoneyUtils.monthLongLabel(cy, cm), mList.size, mi, me, mi - me)
            }
        }
    }

    fun fmt(v: Double) = MoneyUtils.formatMoney(v, uiState.currency)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF211B18))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Action Bar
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
                        onClick = onSavePdf,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = mc.heroPrimary,
                            contentColor = Color(0xFFFCEEE6)
                        ),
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
                            .background(Color.White.copy(alpha = 0.12f))
                            .testTag("pdf_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share PDF", tint = Color.White)
                    }
                    IconButton(
                        onClick = onPrintPdf,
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

                // 2-Tab Switcher: Month Summary | Cash Flow Analysis
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.1f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PdfPreviewTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 38.dp)
                                    .clip(CircleShape)
                                    .clickable { activeTab = tab }
                                    .testTag("pdf_tab_${tab.name.lowercase()}"),
                                shape = CircleShape,
                                color = if (selected) mc.heroPrimary else Color.Transparent
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) Color(0xFFFCEEE6) else Color.White.copy(alpha = 0.72f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // White Executive Paper Preview (Screenshots 3 & 5)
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
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Clean Editorial Header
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
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF83452A)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = Color(0xFFF5D5B8),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = "Expense Manager",
                                color = Color(0xFF111827),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = activeTab.label,
                                color = Color(0xFF111827),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = monthLabel,
                                color = Color(0xFF6B7280),
                                fontSize = 11.sp
                            )
                        }
                    }

                    HorizontalDivider(color = Color(0xFF1F2937), thickness = 1.dp)

                    // Meta Strip: Transactions | Currency | Generated on
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MetaCol("Transactions", items.size.toString())
                        MetaCol("Currency", currencyCode)
                        MetaCol("Generated on", genDate, alignEnd = true)
                    }

                    // Soft Gray KPI Strip with vs previous period deltas
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFF5F5F6),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReportKpiCell(
                                    label = "Income",
                                    value = fmt(inc),
                                    valueColor = Color(0xFF16A34A),
                                    deltaText = incDelta?.let {
                                        val s = if (it >= 0) "+" else ""
                                        String.format(Locale.US, "%s%.1f%% vs prev", s, it)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                ReportKpiCell(
                                    label = "Expense",
                                    value = fmt(exp),
                                    valueColor = Color(0xFFDC2626),
                                    deltaText = expDelta?.let {
                                        val s = if (it >= 0) "+" else ""
                                        String.format(Locale.US, "%s%.1f%% vs prev", s, it)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReportKpiCell(
                                    label = "Net",
                                    value = fmt(net),
                                    valueColor = if (net >= 0) Color(0xFF16A34A) else Color(0xFFDC2626),
                                    deltaText = null,
                                    modifier = Modifier.weight(1f)
                                )
                                ReportKpiCell(
                                    label = "Savings Rate",
                                    value = if (savingsRate != null) String.format(Locale.US, "%.1f%%", savingsRate) else "n/a",
                                    valueColor = Color(0xFF111827),
                                    deltaText = null,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    if (activeTab == PdfPreviewTab.MONTH_SUMMARY) {
                        // Expense Categories Table (Screenshot 5)
                        ReportSectionHeader("Expense Categories", fmt(exp))
                        CategorySummaryTable(
                            rows = expCats.map { Quintuple(it.name, it.color, it.entries, it.amount, it.share to it.perEntry) },
                            totalEntries = expCats.sumOf { it.entries },
                            totalAmount = exp,
                            fmt = ::fmt
                        )

                        // Income Categories Table (Screenshot 5)
                        ReportSectionHeader("Income Categories", fmt(inc))
                        CategorySummaryTable(
                            rows = incCats.map { Quintuple(it.name, it.color, it.entries, it.amount, it.share to it.perEntry) },
                            totalEntries = incCats.sumOf { it.entries },
                            totalAmount = inc,
                            fmt = ::fmt
                        )

                        // Transactions Table
                        ReportSectionHeader("Transactions", items.size.toString())
                        TransactionMiniTable(items = items, uiState = uiState, fmt = ::fmt)
                    } else {
                        // Cash Flow Insights Narrative (Screenshot 3)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Cash Flow Insights",
                                color = Color(0xFF111827),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (inc > 0) {
                                val keptPct = net / inc * 100.0
                                val spentPct = exp / inc * 100.0
                                Text(
                                    text = if (keptPct >= 0) String.format(Locale.US, "You kept %.1f%% of what came in.", keptPct)
                                    else String.format(Locale.US, "Spending exceeded income by %.1f%% this month.", abs(keptPct)),
                                    color = Color(0xFF4B5563),
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = if (keptPct >= 0) String.format(Locale.US, "Spending took %.1f%% of income, leaving room to save.", spentPct)
                                    else "Total spending was ${fmt(exp)} against ${fmt(inc)} income.",
                                    color = Color(0xFF4B5563),
                                    fontSize = 12.sp
                                )
                            } else {
                                Text(
                                    text = "No income logged in $monthLabel. Total expenses recorded: ${fmt(exp)}.",
                                    color = Color(0xFF4B5563),
                                    fontSize = 12.sp
                                )
                            }
                        }

                        // Monthly Cash Flow Table (Screenshot 3)
                        ReportSectionHeader("Monthly Cash Flow", "")
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFEFEFEF))
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text("Month", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), modifier = Modifier.weight(1.4f))
                                Text("Income", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                                Text("Expense", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                                Text("Net", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                            }
                            monthlyRows.forEach { r ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    Text(r.label, fontSize = 10.sp, color = Color(0xFF111827), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.4f))
                                    Text(fmt(r.inc), fontSize = 10.sp, color = Color(0xFF16A34A), textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(1f))
                                    Text(fmt(r.exp), fontSize = 10.sp, color = Color(0xFFDC2626), textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(1f))
                                    Text(fmt(r.net), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF111827), textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(1f))
                                }
                                HorizontalDivider(color = Color(0xFFE5E7EB), thickness = 0.5.dp)
                            }
                            val tInc = monthlyRows.sumOf { it.inc }
                            val tExp = monthlyRows.sumOf { it.exp }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFF5F5F6))
                                    .padding(horizontal = 8.dp, vertical = 7.dp)
                            ) {
                                Text("Total", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), modifier = Modifier.weight(1.4f))
                                Text(fmt(tInc), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                                Text(fmt(tExp), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                                Text(fmt(tInc - tExp), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                            }
                        }

                        // Largest Transactions Table (Screenshot 3)
                        ReportSectionHeader("Largest transactions", "")
                        TransactionMiniTable(items = largest, uiState = uiState, fmt = ::fmt)
                    }

                    HorizontalDivider(color = Color(0xFFE5E7EB))
                    Text(
                        text = "Generated offline by Expense Manager · 100% Private Local Data",
                        color = Color(0xFF9CA3AF),
                        fontSize = 10.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
        }
    }
}

private data class Quintuple<A, B, C, D, E>(val first: A, val second: B, val third: C, val fourth: D, val fifth: E)

@Composable
private fun MetaCol(label: String, value: String, alignEnd: Boolean = false) {
    Column(horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        Text(label, fontSize = 10.sp, color = Color(0xFF6B7280))
        Text(value, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF111827))
    }
}

@Composable
private fun ReportKpiCell(
    label: String,
    value: String,
    valueColor: Color,
    deltaText: String?,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(label, fontSize = 10.sp, color = Color(0xFF6B7280))
        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!deltaText.isNullOrBlank()) {
            Text(deltaText, fontSize = 9.5.sp, color = Color(0xFF6B7280), maxLines = 1)
        }
    }
}

@Composable
private fun ReportSectionHeader(title: String, rightText: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
        if (rightText.isNotEmpty()) {
            Text(rightText, fontSize = 11.sp, color = Color(0xFF6B7280))
        }
    }
}

@Composable
private fun CategorySummaryTable(
    rows: List<Quintuple<String, Color, Int, Double, Pair<Double, Double>>>,
    totalEntries: Int,
    totalAmount: Double,
    fmt: (Double) -> String
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFEFEFEF))
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Text("Category", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), modifier = Modifier.weight(1.7f))
            Text("Qty", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(0.55f))
            Text("Amount", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(1.05f))
            Text("Share", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
            Text("Per entry", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
        if (rows.isEmpty()) {
            Text("No entries this month", fontSize = 11.sp, color = Color(0xFF6B7280), modifier = Modifier.padding(8.dp))
        } else {
            rows.forEach { (name, color, qty, amt, sp) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.weight(1.7f)
                    ) {
                        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
                        Text(name, fontSize = 10.sp, color = Color(0xFF111827), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("$qty", fontSize = 10.sp, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(0.55f))
                    Text(fmt(amt), fontSize = 10.sp, color = Color(0xFF111827), textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(1.05f))
                    Text(String.format(Locale.US, "%.1f%%", sp.first), fontSize = 10.sp, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                    Text(fmt(sp.second), fontSize = 10.sp, color = Color(0xFF111827), textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(1f))
                }
                HorizontalDivider(color = Color(0xFFE5E7EB), thickness = 0.5.dp)
            }
            val avg = if (totalEntries > 0) totalAmount / totalEntries else 0.0
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF5F5F6))
                    .padding(horizontal = 8.dp, vertical = 7.dp)
            ) {
                Text("Total", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), modifier = Modifier.weight(1.7f))
                Text("$totalEntries", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(0.55f))
                Text(fmt(totalAmount), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(1.05f))
                Text("100%", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(0.8f))
                Text(fmt(avg), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TransactionMiniTable(
    items: List<TransactionEntity>,
    uiState: ExpenseUiState,
    fmt: (Double) -> String
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFFEFEFEF))
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Text("Description", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), modifier = Modifier.weight(1.8f))
            Text("Account", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), modifier = Modifier.weight(1f))
            Text("Amount", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827), textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
        if (items.isEmpty()) {
            Text("No transactions this month", fontSize = 11.sp, color = Color(0xFF6B7280), modifier = Modifier.padding(8.dp))
        } else {
            items.forEach { tx ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1.8f)) {
                        Text(
                            text = tx.note.ifBlank { tx.category },
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF111827),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${MoneyUtils.formatDisplayDate(tx.date)} · ${tx.category}",
                            fontSize = 9.sp,
                            color = Color(0xFF6B7280),
                            maxLines = 1
                        )
                    }
                    Text(
                        text = uiState.paymentModeName(tx.paymentMode).ifBlank { "-" },
                        fontSize = 10.sp,
                        color = Color(0xFF4B5563),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = (if (tx.isIncome) "+" else "-") + fmt(tx.amount),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (tx.isIncome) Color(0xFF16A34A) else Color(0xFFDC2626),
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f)
                    )
                }
                HorizontalDivider(color = Color(0xFFE5E7EB), thickness = 0.5.dp)
            }
        }
    }
}
