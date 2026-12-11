package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SavingsGoalEntity
import com.example.data.TransactionEntity
import com.example.domain.MoneyUtils
import com.example.ui.AlertBannerItem
import com.example.ui.ExpenseUiState
import com.example.ui.components.*
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.parseHexColor
import java.util.Calendar
import kotlin.math.max
import kotlin.math.roundToInt

private sealed class GoalSheetState {
    data object NewGoal : GoalSheetState()
    data class AddFunds(val goal: SavingsGoalEntity) : GoalSheetState()
    data class DeleteGoal(val goal: SavingsGoalEntity) : GoalSheetState()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(
    uiState: ExpenseUiState,
    alerts: List<AlertBannerItem>,
    listState: LazyListState,
    onOpenPdfReport: (Int, Int) -> Unit,
    onTagFilterChange: (String, String, String) -> Unit,
    onExportFilteredCsv: (String, List<TransactionEntity>) -> Unit,
    onCreateGoal: (String, Double, String) -> Unit,
    onAddFundsToGoal: (SavingsGoalEntity, Double, String) -> Unit,
    onDeleteGoal: (SavingsGoalEntity, String) -> Unit,
    onShowToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var goalSheet by remember { mutableStateOf<GoalSheetState?>(null) }

    val curKey = MoneyUtils.yearMonthKey(uiState.viewYear, uiState.viewMonth)
    val byCat = remember(uiState.transactions, curKey) {
        val m = mutableMapOf<String, Double>()
        uiState.transactions.forEach { tx ->
            if (!tx.isIncome && tx.date.startsWith(curKey)) {
                m[tx.category] = (m[tx.category] ?: 0.0) + tx.amount
            }
        }
        m.entries.sortedByDescending { it.value }
    }
    val totalSpent = remember(byCat) { byCat.sumOf { it.value } }

    // 6-month Income vs Expense
    data class MonthBar(val label: String, val income: Double, val expense: Double)
    val sixMonths = remember(uiState.transactions, uiState.viewYear, uiState.viewMonth) {
        (5 downTo 0).map { offset ->
            val cal = Calendar.getInstance().apply {
                set(uiState.viewYear, uiState.viewMonth, 1)
                add(Calendar.MONTH, -offset)
            }
            val y = cal.get(Calendar.YEAR)
            val m = cal.get(Calendar.MONTH)
            val k = MoneyUtils.yearMonthKey(y, m)
            var inc = 0.0
            var exp = 0.0
            uiState.transactions.forEach { tx ->
                if (tx.date.startsWith(k)) {
                    if (tx.isIncome) inc += tx.amount else exp += tx.amount
                }
            }
            MonthBar(MoneyUtils.monthShortLabel(y, m), inc, exp)
        }
    }
    val maxBar = remember(sixMonths) { max(1.0, sixMonths.maxOf { max(it.income, it.expense) }) }
    val thisMonthNet = sixMonths.lastOrNull()?.let { it.income - it.expense } ?: 0.0

    // Unusual changes
    val anomalies = remember(uiState.transactions, uiState.viewYear, uiState.viewMonth, uiState.currency) {
        val prevCal = Calendar.getInstance().apply {
            set(uiState.viewYear, uiState.viewMonth, 1)
            add(Calendar.MONTH, -1)
        }
        val prevKey = MoneyUtils.yearMonthKey(prevCal.get(Calendar.YEAR), prevCal.get(Calendar.MONTH))
        val prevCat = mutableMapOf<String, Double>()
        uiState.transactions.forEach { tx ->
            if (!tx.isIncome && tx.date.startsWith(prevKey)) {
                prevCat[tx.category] = (prevCat[tx.category] ?: 0.0) + tx.amount
            }
        }
        val out = mutableListOf<String>()
        byCat.forEach { (cat, curAmt) ->
            val prevAmt = prevCat[cat] ?: 0.0
            if (prevAmt > 0 && curAmt > prevAmt * 1.3) {
                val pct = ((curAmt / prevAmt - 1.0) * 100.0).roundToInt()
                out.add("$cat is up $pct% on last month (${MoneyUtils.formatMoney(prevAmt, uiState.currency)} → ${MoneyUtils.formatMoney(curAmt, uiState.currency)})")
            }
        }
        val byNote = mutableMapOf<String, MutableList<TransactionEntity>>()
        uiState.transactions.forEach { tx ->
            if (!tx.isIncome && tx.note.isNotBlank()) {
                byNote.getOrPut(tx.note) { mutableListOf() }.add(tx)
            }
        }
        byNote.forEach { (note, list) ->
            if (list.size > 1) {
                val sorted = list.sortedBy { it.date }
                val a = sorted[sorted.size - 2]
                val b = sorted[sorted.size - 1]
                if (a.date.take(7) != b.date.take(7) && b.amount > a.amount * 1.05 && b.date.startsWith(curKey)) {
                    out.add("$note went from ${MoneyUtils.formatMoney(a.amount, uiState.currency)} to ${MoneyUtils.formatMoney(b.amount, uiState.currency)}")
                }
            }
        }
        out
    }

    // Daily heatmap data
    val daysInMonth = MoneyUtils.daysInMonth(uiState.viewYear, uiState.viewMonth)
    val firstDayOffset = MoneyUtils.firstDayOfWeekInMonth(uiState.viewYear, uiState.viewMonth)
    val dailyTotals = remember(uiState.transactions, curKey) {
        val map = mutableMapOf<Int, Double>()
        uiState.transactions.forEach { tx ->
            if (!tx.isIncome && tx.date.startsWith(curKey)) {
                val d = tx.date.takeLast(2).toIntOrNull() ?: return@forEach
                map[d] = (map[d] ?: 0.0) + tx.amount
            }
        }
        map
    }
    val maxDaySpend = remember(dailyTotals) { dailyTotals.values.maxOrNull() ?: 0.0 }

    // Tag & Date range
    val allTags = remember(uiState.transactions) {
        val set = sortedSetOf<String>()
        uiState.transactions.forEach { tx ->
            tx.tags.lowercase().split(Regex("""\s*,\s*""")).forEach { t ->
                if (t.isNotBlank()) set.add(t)
            }
        }
        set.toList()
    }
    val tagFilteredItems = remember(uiState.transactions, uiState.tagFilter, uiState.tagFromDate, uiState.tagToDate) {
        uiState.transactions.filter { tx ->
            if (tx.isIncome) return@filter false
            val ts = tx.tags.lowercase().split(Regex("""\s*,\s*"""))
            if (uiState.tagFilter.isNotBlank() && uiState.tagFilter !in ts) return@filter false
            if (uiState.tagFromDate.isNotBlank() && tx.date < uiState.tagFromDate) return@filter false
            if (uiState.tagToDate.isNotBlank() && tx.date > uiState.tagToDate) return@filter false
            true
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (alerts.isNotEmpty()) {
            item(key = "alerts") { Column { alerts.forEach { AlertBanner(it) } } }
        }

        // PDF Report Button
        item(key = "pdf_btn") {
            Button(
                onClick = { onOpenPdfReport(uiState.viewYear, uiState.viewMonth) },
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("insights_pdf_report_button")
            ) {
                Icon(Icons.Rounded.Description, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Monthly PDF Report", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }

        // Donut Chart Card
        item(key = "donut") {
            MoneyCard {
                Text("Spending by category", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                if (totalSpent <= 0) {
                    EmptyStateBox(
                        icon = Icons.Rounded.DonutLarge,
                        title = "No spending this month."
                    )
                } else {
                    var startAnim by remember(curKey) { mutableStateOf(false) }
                    LaunchedEffect(curKey) { startAnim = true }
                    val sweepProgress by animateFloatAsState(
                        targetValue = if (startAnim) 1f else 0f,
                        animationSpec = spring(stiffness = Spring.StiffnessVeryLow),
                        label = "donut_sweep"
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(168.dp)) {
                            val strokeW = 28.dp.toPx()
                            val inset = strokeW / 2f
                            val arcSize = Size(size.width - strokeW, size.height - strokeW)
                            var startAngle = -90f
                            byCat.forEach { (catName, amt) ->
                                val sweep = (amt / totalSpent * 360.0).toFloat() * sweepProgress
                                val color = parseHexColor(uiState.categoryInfo(catName).colorHex)
                                drawArc(
                                    color = color,
                                    startAngle = startAngle,
                                    sweepAngle = sweep.coerceAtLeast(0.5f),
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Butt)
                                )
                                startAngle += sweep
                            }
                        }
                        Text(
                            text = MoneyUtils.formatMoney(totalSpent, uiState.currency),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    byCat.forEach { (catName, amt) ->
                        val cat = uiState.categoryInfo(catName)
                        val pct = (amt / totalSpent * 100.0).roundToInt()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(parseHexColor(cat.colorHex))
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(catName, style = MaterialTheme.typography.bodyMedium)
                            }
                            Text("$pct%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // 6-Month Income vs Expense
        item(key = "cashflow") {
            MoneyCard {
                Text("Income vs expense, last 6 months", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sixMonths.forEach { bar ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                val incFrac = (bar.income / maxBar).toFloat().coerceIn(0f, 1f)
                                val expFrac = (bar.expense / maxBar).toFloat().coerceIn(0f, 1f)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(if (bar.income > 0) incFrac.coerceAtLeast(0.03f) else 0.02f)
                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                        .background(mc.income)
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(if (bar.expense > 0) expFrac.coerceAtLeast(0.03f) else 0.02f)
                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                        .background(mc.danger)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(bar.label, style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Green is income, red is expense. Net this month: ${MoneyUtils.formatMoney(thisMonthNet, uiState.currency)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = mc.mutedText
                )
            }
        }

        // Unusual Changes
        item(key = "anomalies") {
            MoneyCard {
                Text("Unusual changes", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                Spacer(modifier = Modifier.height(8.dp))
                if (anomalies.isEmpty()) {
                    Text("Nothing unusual this month 👍", style = MaterialTheme.typography.bodyMedium)
                } else {
                    anomalies.forEach { note ->
                        Text(
                            text = "⚠️ $note",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    }
                }
            }
        }

        // Daily Spend Heatmap
        item(key = "heatmap") {
            MoneyCard {
                Text("Daily spend (darker means higher)", style = MaterialTheme.typography.labelLarge, color = mc.mutedText)
                Spacer(modifier = Modifier.height(8.dp))
                val totalCells = firstDayOffset + daysInMonth
                val rows = (totalCells + 6) / 7
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf("S", "M", "T", "W", "T", "F", "S").forEach { wd ->
                            Text(
                                text = wd,
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    for (r in 0 until rows) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            for (c in 0 until 7) {
                                val cellIndex = r * 7 + c
                                val dayNum = cellIndex - firstDayOffset + 1
                                if (dayNum in 1..daysInMonth) {
                                    val spent = dailyTotals[dayNum] ?: 0.0
                                    val alpha = if (spent > 0 && maxDaySpend > 0) {
                                        (0.16f + 0.84f * (spent / maxDaySpend).toFloat()).coerceIn(0.16f, 1f)
                                    } else 0.06f
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFFDC2626).copy(alpha = alpha))
                                            .clickable {
                                                onShowToast(
                                                    "$dayNum ${MoneyUtils.monthShortLabel(uiState.viewYear, uiState.viewMonth)}: " +
                                                        MoneyUtils.formatMoney(spent, uiState.currency)
                                                )
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "$dayNum",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (alpha > 0.55f) Color.White else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Savings Goals
        item(key = "goals_hdr") { SectionHeading("Savings goals") }
        if (uiState.goals.isEmpty()) {
            item(key = "goals_empty") {
                EmptyStateBox(
                    icon = Icons.Rounded.Savings,
                    title = "No goals yet.",
                    subtitle = "Create a target and allocate funds from your accounts."
                )
            }
        } else {
            items(uiState.goals, key = { "goal_${it.id}" }) { goal ->
                val ratio = if (goal.targetAmount > 0) (goal.savedAmount / goal.targetAmount).toFloat().coerceIn(0f, 1f) else 0f
                val need = MoneyUtils.goalMonthlyNeed(goal.savedAmount, goal.targetAmount, goal.targetDate, uiState.currency)

                MoneyCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(goal.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "${MoneyUtils.formatMoney(goal.savedAmount, uiState.currency)} / ${MoneyUtils.formatMoney(goal.targetAmount, uiState.currency)}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    AnimatedProgressBar(fraction = ratio, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${(ratio * 100).roundToInt()}%" +
                            if (goal.targetDate.isNotBlank()) " · target ${goal.targetDate}$need" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { goalSheet = GoalSheetState.AddFunds(goal) }) { Text("Add funds") }
                        TextButton(onClick = { goalSheet = GoalSheetState.DeleteGoal(goal) }) {
                            Text("Delete", color = mc.mutedText)
                        }
                    }
                }
            }
        }
        item(key = "new_goal_btn") {
            TextButton(
                onClick = { goalSheet = GoalSheetState.NewGoal },
                modifier = Modifier.testTag("new_goal_button")
            ) {
                Text("+ New goal", fontWeight = FontWeight.SemiBold)
            }
        }

        // Tag & Date Range Summary
        item(key = "tag_range_hdr") { SectionHeading("Tag and date range") }
        item(key = "tag_range_card") {
            MoneyCard {
                val tagOptions = listOf("All tags") + allTags
                val selIdx = if (uiState.tagFilter.isBlank()) 0 else (allTags.indexOf(uiState.tagFilter) + 1).coerceAtLeast(0)
                MoneyDropdown(
                    label = "Filter by tag",
                    selectedLabel = tagOptions[selIdx],
                    options = tagOptions,
                    onSelect = { idx ->
                        val chosen = if (idx == 0) "" else allTags[idx - 1]
                        onTagFilterChange(chosen, uiState.tagFromDate, uiState.tagToDate)
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DatePickerField(
                        label = "From",
                        dateYmd = uiState.tagFromDate,
                        onDateSelected = { onTagFilterChange(uiState.tagFilter, it, uiState.tagToDate) },
                        allowClear = true,
                        modifier = Modifier.weight(1f)
                    )
                    DatePickerField(
                        label = "To",
                        dateYmd = uiState.tagToDate,
                        onDateSelected = { onTagFilterChange(uiState.tagFilter, uiState.tagFromDate, it) },
                        allowClear = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                val filteredTotal = tagFilteredItems.sumOf { it.amount }
                val filteredByCat = tagFilteredItems.groupBy { it.category }.mapValues { e -> e.value.sumOf { it.amount } }
                    .entries.sortedByDescending { it.value }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(MoneyUtils.formatMoney(filteredTotal, uiState.currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${tagFilteredItems.size} items", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                }
                Spacer(modifier = Modifier.height(6.dp))
                filteredByCat.forEach { (catName, amt) ->
                    val cat = uiState.categoryInfo(catName)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${cat.emoji} $catName", style = MaterialTheme.typography.bodyMedium)
                        Text(MoneyUtils.formatMoney(amt, uiState.currency), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        val title = "Summary" + if (uiState.tagFilter.isNotBlank()) " #${uiState.tagFilter}" else ""
                        onExportFilteredCsv(title, tagFilteredItems)
                    },
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text("Export summary CSV", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (goalSheet != null) {
        ModalBottomSheet(
            onDismissRequest = { goalSheet = null },
            containerColor = mc.cardBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val accOptions = uiState.accountOptions()
                when (val s = goalSheet!!) {
                    is GoalSheetState.NewGoal -> {
                        var name by remember { mutableStateOf("") }
                        var target by remember { mutableStateOf("") }
                        var targetDate by remember { mutableStateOf("") }
                        var err by remember { mutableStateOf("") }
                        Text("New goal", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(name, { name = it }, "Name", placeholder = "Emergency fund")
                        MoneyTextField(target, { target = it }, "Target amount", keyboardType = KeyboardType.Decimal)
                        DatePickerField("Target date (optional)", targetDate, { targetDate = it }, allowClear = true)
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Create", onClick = {
                            val t = target.toDoubleOrNull()
                            if (name.isBlank() || t == null || t <= 0) err = "Enter a name and target."
                            else {
                                onCreateGoal(name.trim(), t, targetDate)
                                goalSheet = null
                            }
                        })
                    }
                    is GoalSheetState.AddFunds -> {
                        var amount by remember { mutableStateOf("") }
                        var accIdx by remember { mutableIntStateOf(accOptions.indexOfFirst { it.key == uiState.prefs.lastPaymentMode }.coerceAtLeast(0)) }
                        var err by remember { mutableStateOf("") }
                        Text("Add funds to ${s.goal.name}", style = MaterialTheme.typography.headlineSmall)
                        MoneyTextField(amount, { amount = it }, "Amount (math allowed)")
                        if (accOptions.isNotEmpty()) {
                            MoneyDropdown("Take from", accOptions[accIdx].label, accOptions.map { it.label }, { accIdx = it })
                        }
                        if (err.isNotEmpty()) Text(err, color = mc.danger, style = MaterialTheme.typography.bodySmall)
                        PrimaryActionButton("Add", onClick = {
                            val a = MoneyUtils.evalMathExpression(amount)
                            if (a == null || a <= 0) err = "Enter an amount."
                            else {
                                onAddFundsToGoal(s.goal, a, accOptions.getOrNull(accIdx)?.key ?: "")
                                goalSheet = null
                            }
                        })
                    }
                    is GoalSheetState.DeleteGoal -> {
                        var accIdx by remember { mutableIntStateOf(accOptions.indexOfFirst { it.key == uiState.prefs.lastPaymentMode }.coerceAtLeast(0)) }
                        Text("Delete ${s.goal.name}", style = MaterialTheme.typography.headlineSmall)
                        if (accOptions.isNotEmpty()) {
                            MoneyDropdown(
                                label = "Return ${MoneyUtils.formatMoney(s.goal.savedAmount, uiState.currency)} to",
                                selectedLabel = accOptions[accIdx].label,
                                options = accOptions.map { it.label },
                                onSelect = { accIdx = it }
                            )
                        }
                        PrimaryActionButton("Delete goal", onClick = {
                            onDeleteGoal(s.goal, accOptions.getOrNull(accIdx)?.key ?: "")
                            goalSheet = null
                        })
                    }
                }
                TextButton(onClick = { goalSheet = null }, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel", color = mc.mutedText)
                }
            }
        }
    }
}
