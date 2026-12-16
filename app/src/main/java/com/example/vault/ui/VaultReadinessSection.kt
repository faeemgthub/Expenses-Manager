package com.example.vault.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.FintechCard
import com.example.ui.components.FintechSectionHeader
import com.example.ui.theme.LocalMoneyColors
import com.example.ui.theme.MoneyTextStyles
import com.example.vault.domain.*

@Composable
fun VaultReadinessSection(
    state: VaultUiState,
    onSelectMemberFilter: (Long?) -> Unit,
    onNavigateSection: (VaultSection) -> Unit,
    onSetCategoryNotApplicable: (ReadinessCategoryKey, Boolean, String) -> Unit,
    onToggleChecklistItem: (ReadinessChecklistItem) -> Unit,
    onSaveSnapshot: () -> Unit,
    onSaveReviewIntervals: (ReviewIntervalConfig) -> Unit,
    onExportReadinessAudit: (Boolean, Boolean) -> Unit,
    onShowToast: (String) -> Unit
) {
    val mc = LocalMoneyColors.current
    val r = state.readiness

    var detailCategoryKey by remember { mutableStateOf<ReadinessCategoryKey?>(null) }
    var recFilter by remember { mutableStateOf<RecommendationPriority?>(null) }
    var expandedRecId by remember { mutableStateOf<String?>(null) }
    var showIntervalsDialog by remember { mutableStateOf(false) }
    var showReadinessPdfSheet by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 1. HERO CIRCULAR READINESS SCORE DASHBOARD
        ReadinessScoreHeroCard(
            assessment = r,
            onOpenIntervals = { showIntervalsDialog = true }
        )

        // 2. GENERATE FAMILY READINESS REPORT CTA
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showReadinessPdfSheet = true }
                .testTag("readiness_generate_pdf_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f)
                ) {
                    Icon(
                        Icons.Rounded.Assessment,
                        contentDescription = "Generate family readiness report",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(8.dp).size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "GENERATE FAMILY READINESS REPORT",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Text(
                        "12-section PDF scorecard, gaps, checklist & mandatory AES-256 password lock",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Open readiness report generator", tint = MaterialTheme.colorScheme.onPrimary)
            }
        }

        // 3. FAMILY MEMBER-WISE READINESS SCORES
        if (r.memberScores.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FintechSectionHeader(
                    title = "Member-Wise Readiness",
                    subtitle = "${r.sharedRecordsCount} shared/joint record(s) deduplicated in family total"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    r.memberScores.forEach { m ->
                        val isSelected = state.selectedMemberId == m.memberId
                        val accent = readinessColor(m.classification)
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else mc.cardBackground,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else mc.dividerLine.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier
                                .width(158.dp)
                                .clickable { onSelectMemberFilter(if (isSelected) null else m.memberId) }
                                .testTag("readiness_member_card_${m.memberId}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        m.relationship,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.mutedText,
                                        maxLines = 1
                                    )
                                    Text(
                                        "${m.score}/100",
                                        style = MoneyTextStyles.kpiAmount.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                        color = accent
                                    )
                                }
                                Text(
                                    m.memberName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${m.recordCount} records (${m.sharedRecordCount} shared)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText,
                                    maxLines = 1
                                )
                                if (!m.consentConfirmed) {
                                    Text(
                                        "Consent pending",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = mc.warning,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    text = r.aggregationExplanation,
                    style = MaterialTheme.typography.labelSmall,
                    color = mc.mutedText
                )
            }
        }

        // 4. CRITICAL GAP DETECTION: IMPORTANT THINGS YOUR FAMILY MAY NOT KNOW
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FintechSectionHeader(
                title = "Important Things Your Family May Not Know",
                subtitle = if (r.criticalGaps.isEmpty()) "No critical documentation blind spots detected"
                else "${r.criticalGaps.size} critical gap(s) needing attention"
            )
            if (r.criticalGaps.isEmpty()) {
                VaultLegalNoticeCard(
                    title = "No Critical Gaps Detected",
                    body = "Your recorded accounts, policies, documents, and emergency contacts cover key preparedness checks.",
                    icon = Icons.Rounded.CheckCircle
                )
            } else {
                r.criticalGaps.forEach { gap ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = mc.danger.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, mc.danger.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = mc.danger, modifier = Modifier.size(18.dp))
                                Text(
                                    gap.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Text(gap.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                            Text("Affected: ${gap.affectedRecords}", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)
                            if (gap.legalClarification.isNotBlank()) {
                                Text(
                                    gap.legalClarification,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = mc.mutedText
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(
                                    onClick = { onNavigateSection(gap.targetSection) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) {
                                    Text(gap.actionLabel, fontWeight = FontWeight.Bold)
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = gap.actionLabel, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. DETAILED 9-CATEGORY SCORECARD
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FintechSectionHeader(
                title = "Detailed Category Scorecard",
                subtitle = "9 weighted categories totalling 100 points · Tap for checks & N/A options"
            )
            r.categories.forEach { catScore ->
                ReadinessCategoryScoreCard(
                    catScore = catScore,
                    onViewDetails = { detailCategoryKey = catScore.category }
                )
            }
        }

        // 6. ACTIONABLE RECOMMENDATIONS
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FintechSectionHeader(
                title = "Actionable Recommendations",
                subtitle = if (r.recommendations.isEmpty()) "All active checks look healthy"
                else "${r.recommendations.size} evidence-backed improvement(s)"
            )
            if (r.recommendations.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = recFilter == null,
                        onClick = { recFilter = null },
                        label = { Text("All (${r.recommendations.size})") }
                    )
                    RecommendationPriority.entries.forEach { prio ->
                        val count = r.recommendations.count { it.priority == prio }
                        if (count > 0) {
                            FilterChip(
                                selected = recFilter == prio,
                                onClick = { recFilter = if (recFilter == prio) null else prio },
                                label = { Text("${prio.label} ($count)") }
                            )
                        }
                    }
                }
                val visibleRecs = r.recommendations.filter { recFilter == null || it.priority == recFilter }
                visibleRecs.forEach { rec ->
                    val expanded = expandedRecId == rec.id
                    val prioColor = when (rec.priority) {
                        RecommendationPriority.CRITICAL -> mc.danger
                        RecommendationPriority.HIGH -> Color(0xFFF97316)
                        RecommendationPriority.MEDIUM -> mc.warning
                        RecommendationPriority.LOW -> Color(0xFF14B8A6)
                    }
                    FintechCard(
                        contentPadding = 14.dp,
                        cornerRadius = 18.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedRecId = if (expanded) null else rec.id }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(shape = CircleShape, color = prioColor.copy(alpha = 0.16f)) {
                                    Text(
                                        rec.priority.label.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = prioColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                                Icon(
                                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (expanded) "Collapse" else "Expand",
                                    tint = mc.mutedText
                                )
                            }
                            Text(rec.whatIsMissing, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Affected: ${rec.affectedRecord}", style = MaterialTheme.typography.labelSmall, color = mc.mutedText)

                            AnimatedVisibility(visible = expanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.45f))
                                    Text("Why it matters: ${rec.whyItMatters}", style = MaterialTheme.typography.bodySmall, color = mc.mutedText)
                                    Text("How to fix: ${rec.howToFix}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                    Button(
                                        onClick = { onNavigateSection(rec.targetSection) },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(rec.actionLabel, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 7. READINESS SCORE HISTORY & TREND CHART
        ReadinessTrendHistoryCard(
            currentScore = r.overallScore,
            snapshots = state.readinessSnapshots,
            delta = state.readinessDelta,
            onSaveSnapshot = onSaveSnapshot
        )

        // 8. INTERACTIVE EVIDENCE-GATED FAMILY READINESS CHECKLIST
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val doneCount = r.checklist.count { it.isCompleted }
            FintechSectionHeader(
                title = "Family Readiness Checklist",
                subtitle = "$doneCount/${r.checklist.size} verified · Tasks require supporting vault records"
            )
            FintechCard(contentPadding = 12.dp, cornerRadius = 18.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    r.checklist.forEachIndexed { idx, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (item.hasSupportingEvidence) onToggleChecklistItem(item)
                                    else onNavigateSection(item.targetSection)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Checkbox(
                                checked = item.isCompleted,
                                onCheckedChange = { onToggleChecklistItem(item) },
                                enabled = item.hasSupportingEvidence
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (item.isCompleted) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (item.hasSupportingEvidence) MaterialTheme.colorScheme.onSurface else mc.mutedText
                                )
                                Text(
                                    text = item.evidenceSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (item.isCompleted) mc.income else mc.mutedText
                                )
                            }
                            if (!item.hasSupportingEvidence) {
                                IconButton(
                                    onClick = { onNavigateSection(item.targetSection) }
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = "Add supporting record",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                        if (idx < r.checklist.lastIndex) {
                            HorizontalDivider(color = mc.dividerLine.copy(alpha = 0.35f))
                        }
                    }
                }
            }
        }

        // 9. MANDATORY NON-WEALTH SCOPE DISCLAIMER
        VaultLegalNoticeCard(
            title = "About This Readiness Score",
            body = ReadinessScoringEngine.DISCLAIMER_TEXT,
            icon = Icons.Rounded.Info
        )
    }

    // Category Details & Confirmed N/A Sheet
    val activeCat = detailCategoryKey?.let { key -> r.categories.firstOrNull { it.category == key } }
    if (activeCat != null) {
        ReadinessCategoryDetailSheet(
            catScore = activeCat,
            onDismiss = { detailCategoryKey = null },
            onJumpToSection = onNavigateSection,
            onConfirmNotApplicable = { na, reason ->
                onSetCategoryNotApplicable(activeCat.category, na, reason)
            }
        )
    }

    // Custom Review Intervals Dialog
    if (showIntervalsDialog) {
        ReadinessReviewIntervalsDialog(
            current = state.reviewIntervals,
            onDismiss = { showIntervalsDialog = false },
            onSave = onSaveReviewIntervals
        )
    }

    // Readiness PDF Export Sheet
    if (showReadinessPdfSheet) {
        ReadinessPdfExportSheet(
            state = state,
            onDismiss = { showReadinessPdfSheet = false },
            onExportedAudit = onExportReadinessAudit,
            onShowToast = onShowToast
        )
    }
}
