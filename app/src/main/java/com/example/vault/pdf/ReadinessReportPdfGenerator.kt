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
    val maskSensitiveInfo: Boolean = false,
    val pdfPassword: String = "",
    val reportDateYmd: String = MoneyUtils.todayYmd()
)

/**
 * Institutional A4 PDF generator for the FAMILY FINANCIAL READINESS REPORT.
 *
 * - Enforces mandatory ISO 32000-2 V=5 R=6 (AES-256) password protection without exception.
 * - Uses Deep Navy + Copper/Bronze wealth-management styling with Unicode-safe [Typeface.SANS_SERIF].
 * - Displays full unmasked details, strict DD-MM-YYYY dates, two-pass "Page X of Y" footers,
 *   and the mandatory non-advisory readiness scope disclaimer.
 */
object ReadinessReportPdfGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN_X = 36f
    private const val CONTENT_W = PAGE_W - MARGIN_X * 2f
    private const val BODY_BOTTOM = PAGE_H - 50f
    private const val FOOTER_Y = PAGE_H - 24f

    fun generateToTempFile(
        context: Context,
        state: VaultUiState,
        config: ReadinessPdfConfig
    ): File = generateEncryptedFileWithMetadata(context, state, config).file

    fun generateEncryptedFileWithMetadata(
        context: Context,
        state: VaultUiState,
        config: ReadinessPdfConfig
    ): GeneratedPdfResult {
        val encryptedBytes = generatePdfBytes(state, config)
        val safeDate = VaultDossierDataBuilder.validatedYmdOrNull(config.reportDateYmd)
            ?: MoneyUtils.todayYmd()
        val fileName = "Family-Readiness-Report-$safeDate-${UUID.randomUUID().toString().take(4)}.pdf"
        val file = VaultSecurityManager.resolveConfinedFile(
            VaultSecurityManager.tempExportDir(context),
            fileName
        )
        try {
            file.writeBytes(encryptedBytes)
        } catch (t: Throwable) {
            VaultSecurityManager.secureDeleteFile(file)
            throw t
        }
        return GeneratedPdfResult(
            file = file,
            fileName = fileName,
            displayLocation = "App Secure Export Cache / $fileName",
            reportTitle = "Family Financial Readiness Report",
            encryptionSpec = PdfPasswordEncryptor.ENCRYPTION_SPEC_LABEL
        )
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

    /**
     * Generates a mandatory AES-256 (ISO 32000-2 V=5, R=6) encrypted Readiness Report PDF.
     * Throws [IllegalArgumentException] if password is missing or shorter than 6 characters.
     */
    fun generatePdfBytes(
        state: VaultUiState,
        config: ReadinessPdfConfig
    ): ByteArray {
        val cleanPwd = config.pdfPassword.trim()
        require(cleanPwd.length >= PdfPasswordEncryptor.MIN_PASSWORD_LENGTH) {
            "Mandatory PDF password protection requires at least ${PdfPasswordEncryptor.MIN_PASSWORD_LENGTH} characters."
        }
        val pass1 = renderPdf(state, config, knownTotalPages = 0)
        val pass2 = renderPdf(state, config, knownTotalPages = pass1.second)
        val plainBytes = pass2.first
        return try {
            PdfPasswordEncryptor.encryptPdf(
                plainPdfBytes = plainBytes,
                userPassword = cleanPwd,
                ownerPassword = cleanPwd
            )
        } finally {
            plainBytes.fill(0)
        }
    }

    private fun renderPdf(
        state: VaultUiState,
        config: ReadinessPdfConfig,
        knownTotalPages: Int
    ): Pair<ByteArray, Int> {
        val r = state.readiness
        val doc = PdfDocument()
        var pageNum = 0
        var currentPage: PdfDocument.Page? = null
        var canvas = Canvas()
        var y = 0f

        val fontRegular = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val fontBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

        val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 19f; typeface = fontBold }
        val pSub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = VaultPdfPalette.BRONZE_LIGHT_TEXT; textSize = 9.2f; typeface = fontRegular }
        val pSec = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = VaultPdfPalette.NAVY; textSize = 11.5f; typeface = fontBold }
        val pBody = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = VaultPdfPalette.TEXT_DARK; textSize = 8.8f; typeface = fontRegular }
        val pBold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = VaultPdfPalette.TEXT_DARK; textSize = 8.8f; typeface = fontBold }
        val pMuted = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = VaultPdfPalette.TEXT_MUTED; textSize = 8.0f; typeface = fontRegular }
        val pFooter = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = VaultPdfPalette.TEXT_MUTED; textSize = 7.4f; typeface = fontRegular }
        val pFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.75f; color = VaultPdfPalette.BORDER }

        val reportDateDisplay = VaultDossierDataBuilder.safeFormatDate(config.reportDateYmd, MoneyUtils.formatDisplayDate(MoneyUtils.todayYmd()))

        fun finishCurrentPage() {
            currentPage?.let { page ->
                canvas.drawLine(MARGIN_X, FOOTER_Y - 12f, PAGE_W - MARGIN_X, FOOTER_Y - 12f, pStroke)
                canvas.drawText(
                    "STRICTLY CONFIDENTIAL  |  FAMILY FINANCIAL READINESS REPORT  |  $reportDateDisplay  |  AES-256 PROTECTED",
                    MARGIN_X,
                    FOOTER_Y,
                    pFooter
                )
                val pageLabel = if (knownTotalPages > 0) "Page $pageNum of $knownTotalPages" else "Page $pageNum"
                val pPage = Paint(pFooter).apply { typeface = fontBold; color = VaultPdfPalette.NAVY }
                canvas.drawText(pageLabel, PAGE_W - MARGIN_X - pPage.measureText(pageLabel), FOOTER_Y, pPage)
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
                pFill.color = VaultPdfPalette.NAVY_DEEP
                canvas.drawRect(0f, 0f, PAGE_W.toFloat(), 114f, pFill)
                pFill.color = VaultPdfPalette.BRONZE
                canvas.drawRect(0f, 110f, PAGE_W.toFloat(), 114f, pFill)
                canvas.drawText("FAMILY FINANCIAL READINESS REPORT", MARGIN_X, 42f, pTitle)
                canvas.drawText("How prepared is your family for tomorrow?  ·  Scope: ${r.scopeLabel}", MARGIN_X, 62f, pSub)
                canvas.drawText(
                    "Assessment Date: $reportDateDisplay  ·  Effective Denominator: ${r.effectiveDenominator}/100" +
                        if (r.excludedCategories.isNotEmpty()) " (${r.excludedCategories.size} N/A excluded)" else "",
                    MARGIN_X,
                    81f,
                    pSub
                )
                canvas.drawText(
                    "Security: Password-Protected ${PdfPasswordEncryptor.ENCRYPTION_SPEC_LABEL}  ·  Full Unmasked Record Visibility",
                    MARGIN_X,
                    98f,
                    pSub
                )
                y = 132f
            } else {
                pFill.color = VaultPdfPalette.NAVY
                canvas.drawRect(0f, 0f, PAGE_W.toFloat(), 28f, pFill)
                pFill.color = VaultPdfPalette.BRONZE
                canvas.drawRect(0f, 28f, PAGE_W.toFloat(), 30.5f, pFill)
                val pRun = Paint(pMuted).apply { color = Color.WHITE; typeface = fontBold }
                canvas.drawText("FAMILY LEGACY VAULT — FINANCIAL READINESS REPORT (${r.scopeLabel})", MARGIN_X, 18.5f, pRun)
                y = 48f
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
            val badge = num.toString().padStart(2, '0')
            pFill.color = VaultPdfPalette.BRONZE
            canvas.drawRoundRect(RectF(MARGIN_X, y - 11f, MARGIN_X + 22f, y + 3f), 3f, 3f, pFill)
            val pBadge = Paint(pBold).apply { color = Color.WHITE; textSize = 8f }
            canvas.drawText(badge, MARGIN_X + 11f - pBadge.measureText(badge) / 2f, y - 1f, pBadge)
            canvas.drawText(title.uppercase(), MARGIN_X + 28f, y, pSec)
            y += 6f
            canvas.drawLine(MARGIN_X, y, PAGE_W - MARGIN_X, y, pStroke)
            y += 14f
        }

        fun wrapLines(text: String, paint: Paint, maxWidth: Float): List<String> {
            val clean = text.replace("\r\n", "\n").replace("\r", "\n")
            val result = mutableListOf<String>()
            for (para in clean.split("\n")) {
                val words = para.split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (words.isEmpty()) {
                    if (result.isEmpty()) result += ""
                    continue
                }
                var cur = StringBuilder()
                for (w in words) {
                    val cand = if (cur.isEmpty()) w else "$cur $w"
                    if (paint.measureText(cand) <= maxWidth) {
                        cur = StringBuilder(cand)
                    } else {
                        if (cur.isNotEmpty()) {
                            result += cur.toString()
                            cur = StringBuilder()
                        }
                        if (paint.measureText(w) <= maxWidth) {
                            cur.append(w)
                        } else {
                            // Never silently truncate long tokens
                            var chunk = StringBuilder()
                            for (ch in w) {
                                if (paint.measureText(chunk.toString() + ch) > maxWidth && chunk.isNotEmpty()) {
                                    result += chunk.toString()
                                    chunk = StringBuilder()
                                }
                                chunk.append(ch)
                            }
                            if (chunk.isNotEmpty()) cur = chunk
                        }
                    }
                }
                if (cur.isNotEmpty()) result += cur.toString()
            }
            return result.ifEmpty { listOf("") }
        }

        fun drawWrapped(text: String, paint: Paint = pBody, x: Float = MARGIN_X, maxW: Float = CONTENT_W, lineH: Float = 12.5f) {
            val lines = wrapLines(text, paint, maxW)
            for (line in lines) {
                ensureSpace(lineH + 2f)
                canvas.drawText(line, x, y, paint)
                y += lineH
            }
        }

        // ---- PAGE 1: COVER SUMMARY & MANDATORY DISCLAIMER ----
        startPage(isCoverHeader = true)

        val heroH = 96f
        pFill.color = VaultPdfPalette.BG_CARD
        canvas.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + heroH), 10f, 10f, pFill)
        canvas.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + heroH), 10f, 10f, pStroke)

        val scoreColor = VaultPdfPalette.classificationColor(r.classification)
        val pBigScore = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = scoreColor; textSize = 32f; typeface = fontBold }
        canvas.drawText("${r.overallScore}/100", MARGIN_X + 16f, y + 46f, pBigScore)
        val pClass = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = scoreColor; textSize = 10.5f; typeface = fontBold }
        canvas.drawText(r.classification.label, MARGIN_X + 16f, y + 66f, pClass)
        canvas.drawText("Assessed: $reportDateDisplay  ·  Denominator: ${r.effectiveDenominator}/100", MARGIN_X + 16f, y + 83f, pMuted)

        val statsX = MARGIN_X + 240f
        canvas.drawText("Completed Checks: ${r.completedChecks}", statsX, y + 26f, pBold)
        canvas.drawText("Pending Checks: ${r.pendingChecks}", statsX, y + 44f, pBody)
        canvas.drawText(
            "Critical Gaps: ${r.criticalIssuesCount}",
            statsX,
            y + 62f,
            Paint(pBold).apply { color = if (r.criticalIssuesCount > 0) VaultPdfPalette.RED else VaultPdfPalette.GREEN }
        )
        canvas.drawText(
            "Outdated Records: ${r.outdatedRecordsCount}",
            statsX,
            y + 80f,
            Paint(pBody).apply { color = if (r.outdatedRecordsCount > 0) VaultPdfPalette.AMBER else VaultPdfPalette.TEXT_DARK }
        )
        y += heroH + 14f

        // Mandatory Legal & Scope Disclaimer Box
        val discLines = wrapLines(ReadinessScoringEngine.DISCLAIMER_TEXT, pMuted, CONTENT_W - 22f)
        val discH = 24f + discLines.size * 11.5f
        pFill.color = VaultPdfPalette.BRONZE_SOFT
        canvas.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + discH), 7f, 7f, pFill)
        pFill.color = VaultPdfPalette.BRONZE
        canvas.drawRect(MARGIN_X, y, MARGIN_X + 3.5f, y + discH, pFill)
        canvas.drawText(
            "ASSESSMENT SCOPE DISCLAIMER",
            MARGIN_X + 11f,
            y + 14f,
            Paint(pBold).apply { color = VaultPdfPalette.BRONZE; textSize = 8.2f }
        )
        var dy = y + 27f
        discLines.forEach { ln ->
            canvas.drawText(ln, MARGIN_X + 11f, dy, pMuted)
            dy += 11.5f
        }
        y += discH + 10f

        if (r.excludedCategories.isNotEmpty()) {
            drawWrapped(
                "Excluded (User-Confirmed Not Applicable): ${r.excludedCategories.joinToString { "${it.shortTitle} (${it.weight} pts)" }}. Remaining weights are proportionally scaled to 100.",
                pMuted
            )
            y += 4f
        }

        // 1. Category-wise Score Breakdown
        drawSectionHeader(1, "Category-Wise Score Breakdown")
        r.categories.forEach { cat ->
            ensureSpace(20f)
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

        // 2. Completed Checks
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

        // 3. Missing Information
        val missing = allChecks.filter { it.status == ReadinessCheckStatus.MISSING || it.status == ReadinessCheckStatus.PARTIAL }
        drawSectionHeader(3, "Missing & Incomplete Information (${missing.size})")
        if (missing.isEmpty()) {
            drawWrapped("No missing documentation items detected in applicable categories.", pMuted)
        } else {
            missing.forEach { chk ->
                drawWrapped("• [${chk.category.shortTitle}] ${chk.name}: ${chk.actionRequired.ifBlank { chk.relatedRecord }}", pBody)
            }
        }

        // 4. Outdated Records
        val outdated = allChecks.filter { it.status == ReadinessCheckStatus.OUTDATED }
        drawSectionHeader(4, "Outdated Records Requiring Re-Verification (${r.outdatedRecordsCount})")
        if (outdated.isEmpty() && r.outdatedRecordsCount == 0) {
            drawWrapped("All verified records are within your configured review intervals.", pMuted)
        } else {
            outdated.forEach { chk ->
                val reviewDisplay = VaultDossierDataBuilder.safeFormatDate(chk.nextReviewDateYmd, "Review now")
                drawWrapped("• [${chk.category.shortTitle}] ${chk.name} — ${chk.actionRequired} (Next review: $reviewDisplay)", pBody)
            }
        }

        // 5. Critical Gaps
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

        // 6. Recommended Actions
        drawSectionHeader(6, "Prioritized Recommended Actions (${r.recommendations.size})")
        if (r.recommendations.isEmpty()) {
            drawWrapped("All applicable checks are up to date.", pMuted)
        } else {
            r.recommendations.forEach { rec ->
                drawWrapped("[${rec.priority.label.uppercase()}] ${rec.whatIsMissing} (${rec.affectedRecord})", pBold)
                drawWrapped("  Why it matters: ${rec.whyItMatters} How to fix: ${rec.howToFix}", pMuted)
            }
        }

        // 7. Individual Member Scores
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

        // 8. Previous Score Comparison & History
        drawSectionHeader(8, "Score History & Previous Assessment Comparison")
        val delta = state.readinessDelta
        if (delta == null) {
            drawWrapped("No prior historical snapshot available yet for comparison.", pMuted)
        } else {
            val sign = if (delta.delta >= 0) "+" else ""
            drawWrapped(
                "Previous Assessment (${VaultDossierDataBuilder.safeFormatDate(delta.previousDateYmd)}): ${delta.previousScore}/100  →  Current: ${delta.currentScore}/100 ($sign${delta.delta} pts)",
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
            drawWrapped(
                "  • ${VaultDossierDataBuilder.safeFormatDate(snap.dateYmd)}: ${snap.overallScore}/100 (Completed: ${snap.completedChecks}, Critical: ${snap.criticalIssues})",
                pMuted
            )
        }

        // 9. Family Preparedness Checklist
        drawSectionHeader(9, "Family Preparedness Checklist")
        r.checklist.forEach { item ->
            val box = if (item.isCompleted) "[X]" else "[ ]"
            drawWrapped("$box ${item.label} — ${item.evidenceSummary}", pBody)
        }

        finishCurrentPage()
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        return out.toByteArray() to pageNum
    }
}
