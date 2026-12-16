package com.example.vault.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.domain.MoneyUtils
import com.example.ui.components.FintechCard
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.ui.theme.OutfitDisplay
import java.util.Locale
import com.example.vault.data.VaultReadinessSnapshotEntity
import com.example.vault.data.VaultVerificationSource
import com.example.vault.domain.*
import com.example.vault.pdf.ReadinessPdfConfig
import com.example.vault.pdf.ReadinessReportPdfGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

fun readinessColor(classification: ReadinessClassification): Color = Color(classification.hexColor)

@Composable
fun ReadinessScoreHeroCard(
    assessment: FamilyReadinessAssessment,
    onOpenIntervals: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val ringColor = readinessColor(assessment.classification)
    val animatedProgress by animateFloatAsState(
        targetValue = (assessment.overallScore / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "readiness_ring"
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, ringColor.copy(alpha = 0.34f)),
        color = mc.cardBackground,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(ringColor.copy(alpha = 0.13f), mc.cardBackground)
                    )
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "FAMILY FINANCIAL READINESS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "How prepared is your family for tomorrow?",
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                }
                IconButton(
                    onClick = onOpenIntervals,
                    modifier = Modifier.testTag("readiness_intervals_button")
                ) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = "Customise review intervals",
                        tint = mc.mutedText
                    )
                }
            }

            // Circular Animated Gauge + Classification
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(124.dp)
                ) {
                    val trackColor = mc.dividerLine.copy(alpha = 0.45f)
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokeW = 12.dp.toPx()
                        val pad = strokeW / 2f
                        val arcSize = Size(size.width - strokeW, size.height - strokeW)
                        drawArc(
                            color = trackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * animatedProgress,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${assessment.overallScore}",
                            style = MoneyTextStyles.kpiAmount.copy(
                                fontFamily = OutfitDisplay,
                                fontSize = 34.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "out of 100",
                            style = MaterialTheme.typography.labelSmall,
                            color = mc.mutedText
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = ringColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, ringColor.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = assessment.classification.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ringColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "Scope: ${assessment.scopeLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Assessed: ${MoneyUtils.formatDisplayDate(assessment.assessedDateYmd)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText
                    )
                    Text(
                        text = if (assessment.excludedCategories.isEmpty()) {
                            "Weighted base: ${assessment.rawWeightedEarned.roundToInt()}/${assessment.effectiveDenominator} pts"
                        } else {
                            "Weighted base: ${assessment.rawWeightedEarned.roundToInt()}/${assessment.effectiveDenominator} pts (${assessment.excludedCategories.size} N/A excluded)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText
                    )
                }
            }

            if (assessment.excludedCategories.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = mc.surfacePill
                ) {
                    Text(
                        text = "Excluded (User-Confirmed N/A): ${assessment.excludedCategories.joinToString { "${it.shortTitle} (${it.weight})" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.5f))

            // 4 KPI Counters
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReadinessStatChip("Completed", "${assessment.completedChecks}", mc.income, Modifier.weight(1f))
                ReadinessStatChip("Pending", "${assessment.pendingChecks}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                ReadinessStatChip("Critical", "${assessment.criticalIssuesCount}", if (assessment.criticalIssuesCount > 0) mc.danger else mc.income, Modifier.weight(1f))
                ReadinessStatChip("Outdated", "${assessment.outdatedRecordsCount}", if (assessment.outdatedRecordsCount > 0) mc.warning else mc.income, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ReadinessStatChip(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = mc.surfacePill,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MoneyTextStyles.kpiAmount.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = mc.mutedText,
                maxLines = 1
            )
        }
    }
}

@Composable
fun ReadinessCategoryScoreCard(
    catScore: CategoryReadinessScore,
    onViewDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    val progressColor = when {
        catScore.isNotApplicable -> mc.mutedText
        catScore.completionPct >= 85 -> Color(0xFF36C98B)
        catScore.completionPct >= 60 -> Color(0xFFF59E0B)
        else -> Color(0xFFF07878)
    }

    FintechCard(
        contentPadding = 14.dp,
        cornerRadius = 18.dp,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onViewDetails)
            .testTag("readiness_cat_${catScore.category.name.lowercase()}")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = catScore.category.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (catScore.isNotApplicable) {
                            "Marked Not Applicable (excluded proportionally)"
                        } else {
                            "${catScore.completionPct}% complete · ${catScore.missingItemsCount} missing · ${catScore.outdatedItemsCount} outdated"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = progressColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = if (catScore.isNotApplicable) "N/A" else "${catScore.earnedWeightPoints.roundToInt()}/${catScore.maxWeightPoints}",
                        style = MoneyTextStyles.kpiAmount.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                        color = progressColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (!catScore.isNotApplicable) {
                LinearProgressIndicator(
                    progress = { (catScore.completionPct / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = progressColor,
                    trackColor = mc.dividerLine.copy(alpha = 0.4f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "View Details",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadinessCategoryDetailSheet(
    catScore: CategoryReadinessScore,
    onDismiss: () -> Unit,
    onJumpToSection: (VaultSection) -> Unit,
    onConfirmNotApplicable: (Boolean, String) -> Unit
) {
    val mc = LocalMoneyColors.current
    var showNaConfirmDialog by remember { mutableStateOf(false) }
    var naReason by remember { mutableStateOf(catScore.naReason) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = mc.cardBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(catScore.category.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (catScore.isNotApplicable) {
                            "Excluded as Not Applicable (${catScore.maxWeightPoints} pts excluded from denominator)"
                        } else {
                            "Score: ${catScore.earnedWeightPoints.roundToInt()} / ${catScore.maxWeightPoints} pts (${catScore.completionPct}%)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = mc.mutedText
                    )
                }
            }

            if (catScore.note.isNotBlank()) {
                VaultLegalNoticeCard(title = "Scope Note", body = catScore.note)
            }

            if (catScore.isNotApplicable) {
                VaultLegalNoticeCard(
                    title = "Confirmed Not Applicable",
                    body = catScore.naReason.ifBlank { "This category is currently excluded from your denominator." },
                    isWarning = false
                )
                Button(
                    onClick = {
                        onConfirmNotApplicable(false, "")
                        onDismiss()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Restore Category to Readiness Score")
                }
            } else {
                catScore.checks.forEach { chk ->
                    val statusColor = when (chk.status) {
                        ReadinessCheckStatus.COMPLETED -> mc.income
                        ReadinessCheckStatus.OUTDATED -> mc.warning
                        ReadinessCheckStatus.PARTIAL -> Color(0xFFF97316)
                        ReadinessCheckStatus.MISSING -> mc.danger
                        ReadinessCheckStatus.NOT_APPLICABLE -> mc.mutedText
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = mc.surfacePill,
                        border = BorderStroke(1.dp, mc.dividerLine.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = chk.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Text(
                                    text = "${String.format(Locale.US, "%.1f", chk.awardedPoints)}/${String.format(Locale.US, "%.1f", chk.maxPoints)}",
                                    style = MoneyTextStyles.kpiAmount.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                    color = statusColor
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(shape = CircleShape, color = statusColor.copy(alpha = 0.16f)) {
                                    Text(
                                        chk.status.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusColor,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    VaultVerificationSource.label(chk.verificationSource),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText
                                )
                            }
                            Text(
                                "Record: ${chk.relatedRecord}" +
                                    if (chk.lastUpdatedAt > 0L) " · Updated ${MoneyUtils.formatDisplayDate(ReadinessScoringEngine.formatEpochYmd(chk.lastUpdatedAt))}" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = mc.mutedText
                            )
                            if (chk.actionRequired.isNotBlank()) {
                                Text(
                                    "Action: ${chk.actionRequired}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showNaConfirmDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).testTag("readiness_mark_na_button")
                    ) {
                        Text("Mark N/A", fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            onDismiss()
                            onJumpToSection(catScore.category.targetSection)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f).testTag("readiness_fix_category_button")
                    ) {
                        Text("Open ${catScore.category.targetSection.title}", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    // Rule 9: Require explicit user confirmation before treating a category as Not Applicable
    if (showNaConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showNaConfirmDialog = false },
            icon = { Icon(Icons.Rounded.HelpOutline, contentDescription = null, tint = mc.warning) },
            title = { Text("Confirm Not Applicable") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Only mark '${catScore.category.title}' as Not Applicable if your family genuinely has no records in this category (not merely because details haven't been entered yet).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Its ${catScore.maxWeightPoints}-point weight will be excluded proportionally from the denominator and displayed transparently.",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.mutedText
                    )
                    OutlinedTextField(
                        value = naReason,
                        onValueChange = { naReason = it },
                        label = { Text("Optional reason (e.g., Currently debt-free)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showNaConfirmDialog = false
                    onConfirmNotApplicable(true, naReason)
                    onDismiss()
                }) { Text("Confirm N/A") }
            },
            dismissButton = {
                TextButton(onClick = { showNaConfirmDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun ReadinessTrendHistoryCard(
    currentScore: Int,
    snapshots: List<VaultReadinessSnapshotEntity>,
    delta: ReadinessHistoryDelta?,
    onSaveSnapshot: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mc = LocalMoneyColors.current
    var rangeMonths by remember { mutableStateOf(6) }
    val cutoff = remember(rangeMonths) {
        System.currentTimeMillis() - TimeUnit.DAYS.toMillis(rangeMonths.toLong() * 31L)
    }
    val chartPoints = remember(snapshots, rangeMonths, currentScore) {
        val hist = snapshots
            .filter { it.recordedAt >= cutoff }
            .sortedBy { it.recordedAt }
            .map { MoneyUtils.formatDisplayDate(it.dateYmd).take(5) to it.overallScore }
        if (hist.isEmpty()) listOf("Now" to currentScore) else hist
    }

    FintechCard(contentPadding = 16.dp, cornerRadius = 20.dp, modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Readiness Score History", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        if (delta == null) "Save snapshots to track preparedness progress over time"
                        else {
                            val sign = if (delta.delta >= 0) "+" else ""
                            "Previous (${MoneyUtils.formatDisplayDate(delta.previousDateYmd)}): ${delta.previousScore} → Now: ${delta.currentScore} ($sign${delta.delta} pts)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            delta == null -> mc.mutedText
                            delta.delta > 0 -> mc.income
                            delta.delta < 0 -> mc.danger
                            else -> mc.mutedText
                        }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(6, 12).forEach { m ->
                        FilterChip(
                            selected = rangeMonths == m,
                            onClick = { rangeMonths = m },
                            label = { Text("${m}M", fontSize = 11.sp) }
                        )
                    }
                }
            }

            // Interactive Line Trend Canvas
            val lineColor = MaterialTheme.colorScheme.primary
            val gridColor = mc.dividerLine.copy(alpha = 0.45f)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            ) {
                val w = size.width
                val h = size.height
                val padY = 12.dp.toPx()
                val usableH = (h - padY * 2f).coerceAtLeast(1f)

                // Horizontal 0 / 50 / 100 guide lines
                listOf(0f, 0.5f, 1f).forEach { frac ->
                    val y = padY + usableH * (1f - frac)
                    drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                }

                val pts = chartPoints.mapIndexed { idx, (_, score) ->
                    val x = if (chartPoints.size == 1) w / 2f
                    else (idx.toFloat() / (chartPoints.size - 1).toFloat()) * (w - 16.dp.toPx()) + 8.dp.toPx()
                    val y = padY + usableH * (1f - (score.coerceIn(0, 100) / 100f))
                    Offset(x, y)
                }

                if (pts.size >= 2) {
                    val areaPath = Path().apply {
                        moveTo(pts.first().x, h - padY)
                        pts.forEach { lineTo(it.x, it.y) }
                        lineTo(pts.last().x, h - padY)
                        close()
                    }
                    drawPath(
                        path = areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(lineColor.copy(alpha = 0.25f), Color.Transparent)
                        )
                    )
                    val linePath = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        pts.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(
                        path = linePath,
                        color = lineColor,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                pts.forEach { p ->
                    drawCircle(color = lineColor, radius = 4.5.dp.toPx(), center = p)
                }
            }

            if (delta != null && (delta.completedActions.isNotEmpty() || delta.newGaps.isNotEmpty())) {
                if (delta.completedActions.isNotEmpty()) {
                    Text(
                        "Improved: ${delta.completedActions.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.income
                    )
                }
                if (delta.newGaps.isNotEmpty()) {
                    Text(
                        "New gaps: ${delta.newGaps.joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = mc.danger
                    )
                }
            }

            OutlinedButton(
                onClick = onSaveSnapshot,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("readiness_save_snapshot")
            ) {
                Icon(Icons.Rounded.History, contentDescription = "Save assessment snapshot", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save Immutable Assessment Snapshot (${snapshots.size} saved)", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun ReadinessReviewIntervalsDialog(
    current: ReviewIntervalConfig,
    onDismiss: () -> Unit,
    onSave: (ReviewIntervalConfig) -> Unit
) {
    var bank by remember { mutableStateOf(current.bankMonths.toString()) }
    var inv by remember { mutableStateOf(current.investmentMonths.toString()) }
    var ins by remember { mutableStateOf(current.insuranceMonths.toString()) }
    var nom by remember { mutableStateOf(current.nomineeMonths.toString()) }
    var prop by remember { mutableStateOf(current.propertyMonths.toString()) }
    var ctc by remember { mutableStateOf(current.contactMonths.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customise Review Intervals (Months)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Records older than these intervals are flagged as Outdated and receive reduced verification points until reviewed.",
                    style = MaterialTheme.typography.bodySmall
                )
                VaultFormField(bank, { bank = it.filter(Char::isDigit) }, "Bank Accounts (default 12 mo)")
                VaultFormField(inv, { inv = it.filter(Char::isDigit) }, "Investments (default 9 mo)")
                VaultFormField(ins, { ins = it.filter(Char::isDigit) }, "Insurance Policies (default 6 mo)")
                VaultFormField(nom, { nom = it.filter(Char::isDigit) }, "Nominee Details (default 12 mo)")
                VaultFormField(prop, { prop = it.filter(Char::isDigit) }, "Property Records (default 24 mo)")
                VaultFormField(ctc, { ctc = it.filter(Char::isDigit) }, "Emergency Contacts (default 6 mo)")
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    ReviewIntervalConfig(
                        bankMonths = (bank.toIntOrNull() ?: 12).coerceIn(3, 36),
                        investmentMonths = (inv.toIntOrNull() ?: 9).coerceIn(3, 36),
                        insuranceMonths = (ins.toIntOrNull() ?: 6).coerceIn(3, 24),
                        nomineeMonths = (nom.toIntOrNull() ?: 12).coerceIn(3, 36),
                        propertyMonths = (prop.toIntOrNull() ?: 24).coerceIn(6, 60),
                        contactMonths = (ctc.toIntOrNull() ?: 6).coerceIn(3, 24)
                    )
                )
                onDismiss()
            }) { Text("Save Intervals") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadinessPdfExportSheet(
    state: VaultUiState,
    onDismiss: () -> Unit,
    onExportedAudit: (passwordProtected: Boolean, masked: Boolean) -> Unit,
    onShowToast: (String) -> Unit
) {
    val mc = LocalMoneyColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pdfPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPwd by remember { mutableStateOf(false) }
    var showConfirmPwd by remember { mutableStateOf(false) }
    var passwordTouched by remember { mutableStateOf(false) }
    var isGenerating by remember { mutableStateOf(false) }
    var pendingMode by remember { mutableStateOf<String?>(null) } // SAVE or SHARE
    var successInfo by remember { mutableStateOf<PdfExportSuccessInfo?>(null) }

    val passwordValidation = remember(pdfPassword, confirmPassword) {
        com.example.vault.pdf.PdfPasswordEncryptor.validatePassword(pdfPassword, confirmPassword)
    }

    fun clearPasswordFields() {
        pdfPassword = ""
        confirmPassword = ""
        showPwd = false
        showConfirmPwd = false
        passwordTouched = false
    }

    fun buildConfig() = ReadinessPdfConfig(
        maskSensitiveInfo = false,
        pdfPassword = pdfPassword.trim(),
        reportDateYmd = MoneyUtils.todayYmd()
    )

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val check = com.example.vault.pdf.PdfPasswordEncryptor.validatePassword(pdfPassword, confirmPassword)
        if (!check.isValid) {
            passwordTouched = true
            onShowToast(check.errorMessage ?: "A valid PDF password is required.")
            return@rememberLauncherForActivityResult
        }
        val cfg = buildConfig()
        isGenerating = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        ReadinessReportPdfGenerator.writeToStream(state, cfg, out)
                    } ?: throw IllegalStateException("Could not write PDF")
                }
                onExportedAudit(true, false)
                successInfo = PdfExportSuccessInfo(
                    reportName = "Family Financial Readiness Report",
                    fileName = "Family-Readiness-Report-${cfg.reportDateYmd}.pdf",
                    fileLocation = uri.lastPathSegment?.ifBlank { "Selected Device Folder" } ?: "Selected Device Folder",
                    encryptionSpec = com.example.vault.pdf.PdfPasswordEncryptor.ENCRYPTION_SPEC_LABEL,
                    shareUri = uri
                )
            } catch (e: Exception) {
                onShowToast("Could not save Readiness PDF: ${e.message}")
            } finally {
                clearPasswordFields()
                isGenerating = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (!isGenerating) {
                clearPasswordFields()
                onDismiss()
            }
        },
        containerColor = mc.cardBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Generate Family Readiness Report", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Exports your ${state.readiness.overallScore}/100 readiness assessment, 9 category scores, critical gaps, recommendations, member scores, score history, and preparedness checklist with mandatory AES-256 password protection.",
                style = MaterialTheme.typography.bodySmall,
                color = mc.mutedText
            )

            VaultLegalNoticeCard(
                title = "Mandatory Assessment Disclaimer Included",
                body = ReadinessScoringEngine.DISCLAIMER_TEXT
            )

            MandatoryPdfPasswordCard(
                password = pdfPassword,
                confirmPassword = confirmPassword,
                showPassword = showPwd,
                showConfirmPassword = showConfirmPwd,
                validation = passwordValidation,
                showErrors = passwordTouched || confirmPassword.isNotEmpty() || pdfPassword.isNotEmpty(),
                onPasswordChange = {
                    pdfPassword = it
                    passwordTouched = true
                },
                onConfirmPasswordChange = {
                    confirmPassword = it
                    passwordTouched = true
                },
                onToggleShowPassword = { showPwd = !showPwd },
                onToggleShowConfirmPassword = { showConfirmPwd = !showConfirmPwd }
            )

            if (isGenerating) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Generating AES-256 Encrypted Readiness PDF…")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            passwordTouched = true
                            if (passwordValidation.isValid) pendingMode = "SAVE"
                            else onShowToast(passwordValidation.errorMessage ?: "Set and confirm a valid PDF password.")
                        },
                        enabled = passwordValidation.isValid,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Save PDF", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            passwordTouched = true
                            if (passwordValidation.isValid) pendingMode = "SHARE"
                            else onShowToast(passwordValidation.errorMessage ?: "Set and confirm a valid PDF password.")
                        },
                        enabled = passwordValidation.isValid,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Share PDF", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    val mode = pendingMode
    if (mode != null) {
        AlertDialog(
            onDismissRequest = { pendingMode = null },
            title = { Text("Confirm Encrypted Readiness Export") },
            text = {
                Text(
                    "This PDF will be encrypted with mandatory ${com.example.vault.pdf.PdfPasswordEncryptor.ENCRYPTION_SPEC_LABEL}. Exported files leave the app's vault storage — share the password separately from the PDF. Confirm to ${if (mode == "SAVE") "save" else "share"} now."
                )
            },
            confirmButton = {
                Button(onClick = {
                    val chosen = mode
                    pendingMode = null
                    val check = com.example.vault.pdf.PdfPasswordEncryptor.validatePassword(pdfPassword, confirmPassword)
                    if (!check.isValid) {
                        passwordTouched = true
                        onShowToast(check.errorMessage ?: "Set and confirm a valid PDF password.")
                        return@Button
                    }
                    val cfg = buildConfig()
                    if (chosen == "SAVE") {
                        saveLauncher.launch("Family-Readiness-Report-${cfg.reportDateYmd}.pdf")
                    } else {
                        isGenerating = true
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    ReadinessReportPdfGenerator.generateEncryptedFileWithMetadata(context, state, cfg)
                                }
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", result.file)
                                onExportedAudit(true, false)
                                successInfo = PdfExportSuccessInfo(
                                    reportName = result.reportTitle,
                                    fileName = result.fileName,
                                    fileLocation = result.displayLocation,
                                    encryptionSpec = result.encryptionSpec,
                                    shareUri = uri
                                )
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/pdf"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    putExtra(Intent.EXTRA_SUBJECT, "Family Financial Readiness Report")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(share, "Share Encrypted Family Readiness Report"))
                            } catch (e: Exception) {
                                onShowToast("Share failed: ${e.message}")
                            } finally {
                                clearPasswordFields()
                                isGenerating = false
                            }
                        }
                    }
                }) { Text(if (mode == "SAVE") "Encrypt & Save" else "Encrypt & Share") }
            },
            dismissButton = {
                TextButton(onClick = { pendingMode = null }) { Text("Cancel") }
            }
        )
    }

    val generated = successInfo
    if (generated != null) {
        EncryptedPdfSuccessDialog(
            info = generated,
            onShareAgain = generated.shareUri?.let { uri ->
                {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, generated.reportName)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(share, "Share Encrypted PDF"))
                }
            },
            onDismiss = {
                successInfo = null
                onDismiss()
            }
        )
    }
}
