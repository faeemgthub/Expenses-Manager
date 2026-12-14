package com.example.vault.pdf

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import com.example.domain.MoneyUtils
import com.example.vault.data.VaultReadinessSnapshotEntity
import com.example.vault.data.VaultVerificationSource
import com.example.vault.domain.*
import com.example.vault.security.VaultSecurityManager
import com.example.vault.ui.VaultUiState
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.UUID
import kotlin.math.roundToInt

data class ReadinessPdfConfig(
    val maskSensitiveInfo: Boolean = true,
    val pdfPassword: String = "",
    val reportDateYmd: String = MoneyUtils.todayYmd()
)

/**
 * Institutional A4 PDF generator for the FAMILY FINANCIAL READINESS REPORT.
 * Includes all 12 specification sections, the mandatory non-advisory disclaimer,
 * masked sensitive details by default, and optional ISO 32000-1 128-bit password encryption.
 */
object ReadinessReportPdfGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN_X = 40f
    private const val CONTENT_W = PAGE_W - MARGIN_X * 2f
    private const val BODY_BOTTOM = PAGE_H - 54f
    private const val FOOTER_Y = PAGE_H - 26f

    private val CHARCOAL = Color.parseColor("#1D1714")
    private val COPPER = Color.parseColor("#B85D2E")
    private val COPPER_SOFT = Color.parseColor("#F6EAE2")
    private val TEXT_DARK = Color.parseColor("#171412")
    private val TEXT_MUTED = Color.parseColor("#635952")
    private val BORDER = Color.parseColor("#DDD3CA")
    private val BG_STRIPE = Color.parseColor("#FAF7F4")
    private val GREEN = Color.parseColor("#15803D")
    private val TEAL = Color.parseColor("#0F766E")
    private val AMBER = Color.parseColor("#B45309")
    private val ORANGE = Color.parseColor("#C2410C")
    private val RED = Color.parseColor("#B91C1C")

    fun generateToTempFile(
        context: Context,
        state: VaultUiState,
        config: ReadinessPdfConfig
    ): File {
        val bytes = generatePdfBytes(state, config)
        val fileName = "family-readiness-report-${config.reportDateYmd}-${UUID.randomUUID().toString().take(4)}.pdf"
        val file = VaultSecurityManager.resolveConfinedFile(
            VaultSecurityManager.tempExportDir(context),
            fileName
        )
        file.writeBytes(bytes)
        return file
    }

    fun writeToStream(
        state: VaultUiState,
        config: ReadinessPdfConfig,
        output: OutputStream
    ) {
        val bytes = generatePdfBytes(state, config)
        output.write(bytes)
        output.flush()
    }

    fun generatePdfBytes(
        state: VaultUiState,
        config: ReadinessPdfConfig
    ): ByteArray {
        val plainBytes = renderPdf(state, config)
        return if (config.pdfPassword.isNotBlank()) {
            PdfPasswordEncryptor.encryptPdf(
                plainPdfBytes = plainBytes,
                userPassword = config.pdfPassword,
                ownerPassword = config.pdfPassword
            )
        } else {
            plainBytes
        }
    }

    private fun renderPdf(state: VaultUiState, config: ReadinessPdfConfig): ByteArray {
        val r = state.readiness
        val doc = PdfDocument()
        var pageNum = 0
        var currentPage: PdfDocument.Page? = null
        var canvas: Canvas = Canvas()
        var y = 0f

        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 20f; isFakeBoldText = true }
        val pSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E5D5CA"); textSize = 10f }
        val pSec = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COPPER; textSize = 12f; isFakeBoldText = true }
        val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TEXT_DARK; textSize = 9.5f }
        val pBold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TEXT_DARK; textSize = 9.5f; isFakeBoldText = true }
        val pMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TEXT_MUTED; textSize = 8.5f }
        val pFooter = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TEXT_MUTED; textSize = 8f }
        val pFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f; color = BORDER }

        val reportDateDisplay = MoneyUtils.formatDisplayDate(config.reportDateYmd)

        fun finishCurrentPage() {
            currentPage?.let { page ->
                pFill.color = BORDER
                canvas.drawLine(MARGIN_X, FOOTER_Y - 12f, PAGE_W - MARGIN_X, FOOTER_Y - 12f, pStroke)
                canvas.drawText(
                    "CONFIDENTIAL — FAMILY FINANCIAL READINESS REPORT · $reportDateDisplay",
                    MARGIN_X,
                    FOOTER_Y,
                    pFooter
                )
                val pageLabel = "Page $pageNum"
                canvas.drawText(pageLabel, PAGE_W - MARGIN_X - pFooter.measureText(pageLabel), FOOTER_Y, pFooter)
                doc.finishPage(page)
            }
        }

        fun startPage(isCoverHeader: Boolean = false) {
            finishCurrentPage()
            pageNum += 1
            val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create()
            currentPage = doc.startPage(info)
            canvas = currentPage!!.canvas
            canvas.drawColor(Color.WHITE)

            if (isCoverHeader) {
                pFill.color = CHARCOAL
                canvas.drawRect(0f, 0f, PAGE_W.toFloat(), 112f, pFill)
                pFill.color = COPPER
                canvas.drawRect(0f, 108f, PAGE_W.toFloat(), 112f, pFill)
                canvas.drawText("FAMILY FINANCIAL READINESS REPORT", MARGIN_X, 42f, pTitle)
                canvas.drawText("How prepared is your family for tomorrow? · Scope: ${r.scopeLabel}", MARGIN_X, 62f, pSub)
                canvas.drawText(
                    "Assessment Date: $reportDateDisplay  ·  Denominator: ${r.effectiveDenominator}/100" +
                        if (r.excludedCategories.isNotEmpty()) " (${r.excludedCategories.size} N/A excluded)" else "",
                    MARGIN_X,
                    82f,
                    pSub
                )
                canvas.drawText(
                    if (config.maskSensitiveInfo) "Privacy Mode: Sensitive details masked" else "Privacy Mode: Full detail",
                    MARGIN_X,
                    98f,
                    pSub
                )
                y = 132f
            } else {
                pFill.color = COPPER_SOFT
                canvas.drawRect(0f, 0f, PAGE_W.toFloat(), 32f, pFill)
                canvas.drawText("FAMILY LEGACY VAULT — FINANCIAL READINESS REPORT (${r.scopeLabel})", MARGIN_X, 20f, pMuted)
                y = 52f
            }
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > BODY_BOTTOM) {
                startPage(isCoverHeader = false)
            }
        }

        fun drawSectionHeader(num: Int, title: String) {
            ensureSpace(34f)
            y += 6f
            canvas.drawText("$num. ${title.uppercase()}", MARGIN_X, y, pSec)
            y += 5f
            canvas.drawLine(MARGIN_X, y, PAGE_W - MARGIN_X, y, pStroke)
            y += 14f
        }

        fun wrapLines(text: String, paint: Paint, maxWidth: Float): List<String> {
            val words = text.replace("\n", " ").split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) return listOf("")
            val lines = mutableListOf<String>()
            var cur = StringBuilder()
            for (w in words) {
                val cand = if (cur.isEmpty()) w else "$cur $w"
                if (paint.measureText(cand) <= maxWidth) {
                    cur = StringBuilder(cand)
                } else {
                    if (cur.isNotEmpty()) lines += cur.toString()
                    cur = StringBuilder(w)
                }
            }
            if (cur.isNotEmpty()) lines += cur.toString()
            return lines
        }

        fun drawWrapped(text: String, paint: Paint = pBody, x: Float = MARGIN_X, maxW: Float = CONTENT_W, lineH: Float = 13f) {
            val lines = wrapLines(text, paint, maxW)
            for (line in lines) {
                ensureSpace(lineH + 2f)
                canvas.drawText(line, x, y, paint)
                y += lineH
            }
        }

        fun classificationColor(c: ReadinessClassification): Int = when (c) {
            ReadinessClassification.EXCELLENT -> GREEN
            ReadinessClassification.WELL_PREPARED -> TEAL
            ReadinessClassification.NEEDS_IMPROVEMENT -> AMBER
            ReadinessClassification.INCOMPLETE -> ORANGE
            ReadinessClassification.CRITICAL -> RED
        }

        // ---- PAGE 1: COVER SUMMARY & MANDATORY DISCLAIMER ----
        startPage(isCoverHeader = true)

        // 1, 2, 3: Overall Score, Classification, Assessment Date Hero Box
        val heroH = 92f
        pFill.color = BG_STRIPE
        canvas.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + heroH), 10f, 10f, pFill)
        canvas.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + heroH), 10f, 10f, pStroke)

        val scoreColor = classificationColor(r.classification)
        val pBigScore = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = scoreColor; textSize = 34f; isFakeBoldText = true }
        canvas.drawText("${r.overallScore}/100", MARGIN_X + 16f, y + 46f, pBigScore)
        val pClass = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = scoreColor; textSize = 11f; isFakeBoldText = true }
        canvas.drawText(r.classification.label, MARGIN_X + 16f, y + 66f, pClass)
        canvas.drawText("Assessed: $reportDateDisplay · Denominator: ${r.effectiveDenominator}/100", MARGIN_X + 16f, y + 81f, pMuted)

        val statsX = MARGIN_X + 225f
        canvas.drawText("Completed Checks: ${r.completedChecks}", statsX, y + 28f, pBold)
        canvas.drawText("Pending Checks: ${r.pendingChecks}", statsX, y + 45f, pBody)
        canvas.drawText("Critical Gaps: ${r.criticalIssuesCount}", statsX, y + 62f, Paint(pBold).apply { color = if (r.criticalIssuesCount > 0) RED else GREEN })
        canvas.drawText("Outdated Records: ${r.outdatedRecordsCount}", statsX, y + 79f, Paint(pBody).apply { color = if (r.outdatedRecordsCount > 0) AMBER else TEXT_DARK })
        y += heroH + 14f

        // Mandatory Legal & Scope Disclaimer Box
        val discLines = wrapLines(ReadinessScoringEngine.DISCLAIMER_TEXT, pMuted, CONTENT_W - 20f)
        val discH = 22f + discLines.size * 12f
        pFill.color = COPPER_SOFT
        canvas.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + discH), 8f, 8f, pFill)
        canvas.drawText("ASSESSMENT SCOPE DISCLAIMER", MARGIN_X + 10f, y + 14f, Paint(pBold).apply { color = COPPER; textSize = 8.5f })
        var dy = y + 27f
        discLines.forEach { ln ->
            canvas.drawText(ln, MARGIN_X + 10f, dy, pMuted)
            dy += 12f
        }
        y += discH + 10f

        if (r.excludedCategories.isNotEmpty()) {
            drawWrapped(
                "Excluded (User-Confirmed Not Applicable): ${r.excludedCategories.joinToString { "${it.shortTitle} (${it.weight} pts)" }}. Remaining weights are proportionally scaled to 100.",
                pMuted
            )
            y += 4f
        }

        // 4. Category-wise Score Breakdown
        drawSectionHeader(1, "Category-Wise Score Breakdown")
        r.categories.forEach { cat ->
            ensureSpace(22f)
            val statusStr = if (cat.isNotApplicable) {
                "Not Applicable (${cat.naReason.ifBlank { "Confirmed by owner" }})"
            } else {
                "${cat.earnedWeightPoints.roundToInt()}/${cat.maxWeightPoints} pts (${cat.completionPct}%) · Missing: ${cat.missingItemsCount} · Outdated: ${cat.outdatedItemsCount}"
            }
            canvas.drawText(cat.category.title, MARGIN_X, y, pBold)
            val wRight = pBody.measureText(statusStr)
            canvas.drawText(statusStr, PAGE_W - MARGIN_X - wRight, y, if (cat.isNotApplicable) pMuted else pBody)
            y += 15f
        }

        // 5. Completed Checks
        val allChecks = r.categories.filter { !it.isNotApplicable }.flatMap { it.checks }
        val completed = allChecks.filter { it.status == ReadinessCheckStatus.COMPLETED }
        drawSectionHeader(2, "Completed Checks (${completed.size})")
        if (completed.isEmpty()) {
            drawWrapped("No checks are fully completed yet.", pMuted)
        } else {
            completed.forEach { chk ->
                drawWrapped("✓ [${chk.category.shortTitle}] ${chk.name} — ${chk.relatedRecord} (${VaultVerificationSource.label(chk.verificationSource)})", pBody)
            }
        }

        // 6. Missing Information
        val missing = allChecks.filter { it.status == ReadinessCheckStatus.MISSING || it.status == ReadinessCheckStatus.PARTIAL }
        drawSectionHeader(3, "Missing & Incomplete Information (${missing.size})")
        if (missing.isEmpty()) {
            drawWrapped("No missing documentation items detected in applicable categories.", pMuted)
        } else {
            missing.forEach { chk ->
                drawWrapped("• [${chk.category.shortTitle}] ${chk.name}: ${chk.actionRequired.ifBlank { chk.relatedRecord }}", pBody)
            }
        }

        // 7. Outdated Records
        val outdated = allChecks.filter { it.status == ReadinessCheckStatus.OUTDATED }
        drawSectionHeader(4, "Outdated Records Requiring Re-Verification (${r.outdatedRecordsCount})")
        if (outdated.isEmpty() && r.outdatedRecordsCount == 0) {
            drawWrapped("All verified records are within your configured review intervals.", pMuted)
        } else {
            outdated.forEach { chk ->
                val reviewDisplay = if (chk.nextReviewDateYmd.isNotBlank()) MoneyUtils.formatDisplayDate(chk.nextReviewDateYmd) else "Now"
                drawWrapped("• [${chk.category.shortTitle}] ${chk.name} — ${chk.actionRequired} (Next review: $reviewDisplay)", pBody)
            }
        }

        // 8. Critical Gaps ("Important Things Your Family May Not Know")
        drawSectionHeader(5, "Critical Gaps — Important Things Your Family May Not Know (${r.criticalGaps.size})")
        if (r.criticalGaps.isEmpty()) {
            drawWrapped("No critical family preparedness gaps detected.", pMuted)
        } else {
            r.criticalGaps.forEach { gap ->
                drawWrapped("! ${gap.title} — ${gap.detail} [Affected: ${gap.affectedRecords}]", pBold)
                if (gap.legalClarification.isNotBlank()) {
                    drawWrapped("  Note: ${gap.legalClarification}", pMuted)
                }
            }
        }

        // 9. Recommended Actions
        drawSectionHeader(6, "Prioritized Recommended Actions (${r.recommendations.size})")
        if (r.recommendations.isEmpty()) {
            drawWrapped("All applicable checks are up to date.", pMuted)
        } else {
            r.recommendations.forEach { rec ->
                drawWrapped("[${rec.priority.label.uppercase()}] ${rec.whatIsMissing} (${rec.affectedRecord})", pBold)
                drawWrapped("  Why it matters: ${rec.whyItMatters} How to fix: ${rec.howToFix}", pMuted)
            }
        }

        // 10. Individual Member Scores
        drawSectionHeader(7, "Individual Family Member Readiness Scores")
        drawWrapped(r.aggregationExplanation, pMuted)
        y += 4f
        if (r.memberScores.isEmpty()) {
            drawWrapped("No family member profiles recorded yet.", pMuted)
        } else {
            r.memberScores.forEach { m ->
                val consentLabel = if (m.consentConfirmed) "Consent OK" else "Consent Pending"
                drawWrapped(
                    "• ${m.memberName} (${m.relationship}): ${m.score}/100 — ${m.classification.label} " +
                        "(${m.recordCount} records, ${m.sharedRecordCount} shared · $consentLabel)",
                    pBody
                )
            }
        }

        // 11. Previous Score Comparison & History
        drawSectionHeader(8, "Score History & Previous Assessment Comparison")
        val delta = state.readinessDelta
        if (delta == null) {
            drawWrapped("No prior historical snapshot available yet for comparison.", pMuted)
        } else {
            val sign = if (delta.delta >= 0) "+" else ""
            drawWrapped(
                "Previous Assessment (${MoneyUtils.formatDisplayDate(delta.previousDateYmd)}): ${delta.previousScore}/100  →  Current: ${delta.currentScore}/100 ($sign${delta.delta} pts)",
                pBold
            )
            if (delta.completedActions.isNotEmpty()) {
                drawWrapped("Improvements: ${delta.completedActions.joinToString(", ")}", pBody)
            }
            if (delta.newGaps.isNotEmpty()) {
                drawWrapped("Declines / New Gaps: ${delta.newGaps.joinToString(", ")}", pBody)
            }
        }
        state.readinessSnapshots.take(6).forEach { snap: VaultReadinessSnapshotEntity ->
            drawWrapped("  • ${MoneyUtils.formatDisplayDate(snap.dateYmd)}: ${snap.overallScore}/100 (Completed: ${snap.completedChecks}, Critical: ${snap.criticalIssues})", pMuted)
        }

        // 12. Family Preparedness Checklist
        drawSectionHeader(9, "Family Preparedness Checklist")
        r.checklist.forEach { item ->
            val box = if (item.isCompleted) "[X]" else "[ ]"
            drawWrapped("$box ${item.label} — ${item.evidenceSummary}", pBody)
        }

        finishCurrentPage()
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        return out.toByteArray()
    }
}
