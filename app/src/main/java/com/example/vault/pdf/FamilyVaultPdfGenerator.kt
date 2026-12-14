package com.example.vault.pdf

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.os.Build
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.domain.MoneyUtils
import com.example.vault.data.*
import com.example.vault.domain.VaultSummaryCalculator
import com.example.vault.security.VaultSecurityManager
import com.example.vault.ui.VaultUiState
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.UUID

enum class VaultReportType(val title: String, val subtitle: String) {
    COMPLETE_FAMILY(
        "Complete Family Financial Report",
        "All 21 institutional sections, cover page, table of contents & checklist"
    ),
    EMERGENCY_QUICK_GUIDE(
        "Emergency Quick Guide",
        "Contacts, key banks, claim helplines, document locations & action steps"
    ),
    INDIVIDUAL_MEMBER(
        "Individual Member Report",
        "Dedicated financial dossier for a single selected family member"
    ),
    INSURANCE_REPORT(
        "Insurance Portfolio Report",
        "Term life, health & general policies, nominees & claim helplines"
    ),
    INVESTMENT_REPORT(
        "Investments & Retirement Report",
        "FDs, Mutual Funds, Demat, EPF, NPS, PPF & other investments"
    ),
    ASSET_LIABILITY_REPORT(
        "Asset & Liability Statement",
        "Consolidated recorded assets, verified vs. estimates & outstanding debts"
    )
}

enum class VaultPdfCategory(val label: String) {
    PERSONAL("Personal Details"),
    BANKS("Bank Accounts & FDs"),
    INVESTMENTS("Investments & Retirement"),
    INSURANCE("Insurance Policies"),
    ASSETS("Property & Physical Assets"),
    LIABILITIES("Loans & Liabilities"),
    NOMINEES("Nominee Information"),
    CONTACTS("Important Contacts"),
    DOCUMENTS("Document Directory"),
    INSTRUCTIONS("Emergency Instructions")
}

data class VaultPdfConfig(
    val reportType: VaultReportType = VaultReportType.COMPLETE_FAMILY,
    val selectedMemberIds: Set<Long> = emptySet(), // empty = All family members
    val includedCategories: Set<VaultPdfCategory> = VaultPdfCategory.entries.toSet(),
    val maskAccountNumbers: Boolean = true,
    val includePersonalIdentifiers: Boolean = false,
    val includeDocumentReferences: Boolean = true,
    val includeLastVerifiedDates: Boolean = true,
    val includeConfidentialityNotice: Boolean = true,
    val reportDateYmd: String = MoneyUtils.todayYmd(),
    val pdfPassword: String = ""
)

/**
 * Institutional-grade multi-page PDF report generator for Family Legacy Vault.
 * Features a formal cover page, dynamic two-pass Table of Contents with exact page numbers,
 * structured tables, copper-and-charcoal editorial accents, verified-vs-estimate clarity,
 * optional account masking, and optional ISO 32000-1 password protection.
 */
object FamilyVaultPdfGenerator {

    private const val PAGE_W = 595 // A4 width in PostScript points
    private const val PAGE_H = 842 // A4 height in PostScript points
    private const val MARGIN_X = 40f
    private const val CONTENT_W = PAGE_W - MARGIN_X * 2f
    private const val FOOTER_Y = PAGE_H - 28f
    private const val BODY_BOTTOM = PAGE_H - 52f

    // Formal Financial Palette (warm charcoal & refined copper)
    private val CHARCOAL = Color.parseColor("#1D1714")
    private val COPPER = Color.parseColor("#B85D2E")
    private val COPPER_LIGHT = Color.parseColor("#F6EAE2")
    private val TEXT_DARK = Color.parseColor("#171412")
    private val TEXT_MUTED = Color.parseColor("#635952")
    private val BG_STRIPE = Color.parseColor("#FAF7F4")
    private val BG_HEADER = Color.parseColor("#EFE9E3")
    private val BORDER = Color.parseColor("#DDD3CA")
    private val GREEN = Color.parseColor("#15803D")
    private val AMBER = Color.parseColor("#B45309")
    private val RED = Color.parseColor("#B91C1C")

    fun generateToTempFile(
        context: Context,
        state: VaultUiState,
        config: VaultPdfConfig
    ): File {
        val bytes = generatePdfBytes(context, state, config)
        val slug = config.reportType.name.lowercase().replace('_', '-')
        val fileName = "family-vault-$slug-${config.reportDateYmd}-${UUID.randomUUID().toString().take(4)}.pdf"
        val file = VaultSecurityManager.resolveConfinedFile(
            VaultSecurityManager.tempExportDir(context),
            fileName
        )
        file.writeBytes(bytes)
        return file
    }

    fun writeToStream(
        context: Context,
        state: VaultUiState,
        config: VaultPdfConfig,
        output: OutputStream
    ) {
        val bytes = generatePdfBytes(context, state, config)
        output.write(bytes)
        output.flush()
    }

    fun generatePdfBytes(
        context: Context,
        state: VaultUiState,
        config: VaultPdfConfig
    ): ByteArray {
        // Two-pass rendering: Pass 1 measures exact TOC page numbers and total page count;
        // Pass 2 renders final PDF with accurate TOC entries and "Page X of Y" footers.
        val pass1 = renderDocument(context, state, config, tocEntries = null, knownTotalPages = 0)
        val rawPass2 = renderDocument(
            context,
            state,
            config,
            tocEntries = pass1.recordedToc,
            knownTotalPages = pass1.totalPages
        )
        val plainBytes = rawPass2.pdfBytes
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

    private data class TocEntry(val number: String, val title: String, val pageNumber: Int)
    private data class RenderOutput(val pdfBytes: ByteArray, val recordedToc: List<TocEntry>, val totalPages: Int)

    private fun renderDocument(
        context: Context,
        state: VaultUiState,
        config: VaultPdfConfig,
        tocEntries: List<TocEntry>?,
        knownTotalPages: Int
    ): RenderOutput {
        val doc = PdfDocument()
        val gsBase = try {
            ResourcesCompat.getFont(context, R.font.google_sans_flex)
        } catch (_: Exception) {
            null
        } ?: Typeface.DEFAULT
        val fontRegular = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(gsBase, 450, false)
        } else Typeface.create(gsBase, Typeface.NORMAL)
        val fontBold = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(gsBase, 750, false)
        } else Typeface.create(gsBase, Typeface.BOLD)

        val cur = state.currency
        fun money(v: Double) = MoneyUtils.formatMoney(v, cur)
        fun maskOrReveal(raw: String, masked: String): String {
            if (raw.isBlank() && masked.isBlank()) return "—"
            return if (config.maskAccountNumbers) {
                masked.ifBlank { VaultSecurityManager.maskSensitiveNumber(raw) }
            } else raw.ifBlank { masked }
        }
        fun verLabel(status: String, verifiedAt: Long): String {
            val tag = VaultVerificationStatus.label(status)
            return if (config.includeLastVerifiedDates) {
                "$tag (${VaultSummaryCalculator.formatDateTimestamp(verifiedAt)})"
            } else tag
        }

        // Filter scope by selected members
        val memberIds = config.selectedMemberIds
        val members = if (memberIds.isEmpty()) state.members else state.members.filter { it.id in memberIds }
        val memberMap = state.members.associateBy { it.id }
        fun memberName(id: Long?): String = if (id == null) "Family-Wide" else memberMap[id]?.fullName ?: "Family"

        val banks = if (memberIds.isEmpty()) state.bankAccounts else state.bankAccounts.filter { it.memberId in memberIds }
        val investments = if (memberIds.isEmpty()) state.investments else state.investments.filter { it.memberId in memberIds }
        val insurances = if (memberIds.isEmpty()) state.insurances else state.insurances.filter { it.memberId in memberIds }
        val assets = if (memberIds.isEmpty()) state.assets else state.assets.filter { it.memberId in memberIds }
        val liabilities = if (memberIds.isEmpty()) state.liabilities else state.liabilities.filter { it.memberId in memberIds }
        val documents = if (memberIds.isEmpty()) state.documents else state.documents.filter { it.memberId == null || it.memberId in memberIds }
        val contacts = if (memberIds.isEmpty()) state.contacts else state.contacts.filter { it.memberId == null || it.memberId in memberIds }
        val instructions = state.instructions

        val summary = VaultSummaryCalculator.computeSummary(
            members = members,
            bankAccounts = banks,
            investments = investments,
            insurances = insurances,
            assets = assets,
            liabilities = liabilities,
            documents = documents,
            contacts = contacts,
            nominees = state.nominees,
            selectedMemberId = null
        )
        val reportDateDisplay = MoneyUtils.formatDisplayDate(config.reportDateYmd)
        fun dmy(ymd: String): String = MoneyUtils.formatDisplayDate(ymd).ifBlank { "—" }
        val nomineesByRecord = state.nominees.groupBy { it.recordType to it.recordId }
        fun nomineeCell(recordType: String, recordId: Long, legacyName: String, legacyRel: String = ""): String {
            val recs = nomineesByRecord[recordType to recordId].orEmpty()
            val eff = VaultNomineeValidator.deriveEffectiveStatus(recs, legacyName)
            if (eff == VaultNomineeStatus.NOT_APPLICABLE) return "Not Applicable"
            val active = recs.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE }
            if (active.isNotEmpty()) {
                return active.joinToString("\n") { n ->
                    val rel = if (n.relationship.isNotBlank()) " (${n.relationship})" else ""
                    val minorTag = if (n.isMinor) " [Minor·Gdn:${n.guardianName}]" else ""
                    "${n.fullName}$rel ${n.allocationPercent.toInt()}%$minorTag"
                }
            }
            if (legacyName.isNotBlank()) {
                return if (legacyRel.isNotBlank()) "$legacyName ($legacyRel)" else legacyName
            }
            return "MISSING"
        }

        val scopeLabel = when {
            members.isEmpty() -> "Family-Wide"
            memberIds.size == 1 -> members.first().fullName
            memberIds.isEmpty() -> "All Family Members (${members.size})"
            else -> members.joinToString(", ") { it.fullName }
        }

        val recordedToc = mutableListOf<TocEntry>()
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        var currentPage: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var pageNum = 0
        var y = 0f

        fun drawText(
            c: Canvas,
            text: String,
            x: Float,
            yPos: Float,
            size: Float,
            bold: Boolean = false,
            color: Int = TEXT_DARK,
            align: Paint.Align = Paint.Align.LEFT,
            maxWidth: Float? = null
        ) {
            textPaint.typeface = if (bold) fontBold else fontRegular
            textPaint.textSize = size
            textPaint.color = color
            textPaint.textAlign = align
            var s = text.replace("\n", " ").trim()
            if (maxWidth != null && textPaint.measureText(s) > maxWidth) {
                while (s.length > 2 && textPaint.measureText("$s…") > maxWidth) {
                    s = s.dropLast(1)
                }
                s = "$s…"
            }
            c.drawText(s, x, yPos, textPaint)
        }

        fun wrapLines(text: String, size: Float, bold: Boolean, maxWidth: Float): List<String> {
            textPaint.typeface = if (bold) fontBold else fontRegular
            textPaint.textSize = size
            val result = mutableListOf<String>()
            for (para in text.split("\n")) {
                val words = para.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
                if (words.isEmpty()) continue
                var line = words[0]
                for (w in words.drop(1)) {
                    val trial = "$line $w"
                    if (textPaint.measureText(trial) <= maxWidth) {
                        line = trial
                    } else {
                        result.add(line)
                        line = w
                    }
                }
                result.add(line)
            }
            return result
        }

        fun finishCurrentPage() {
            val c = canvas ?: return
            val p = currentPage ?: return
            if (pageNum > 1) {
                strokePaint.color = BORDER
                strokePaint.strokeWidth = 0.7f
                c.drawLine(MARGIN_X, FOOTER_Y - 12f, PAGE_W - MARGIN_X, FOOTER_Y - 12f, strokePaint)
                val footerLeft = if (config.includeConfidentialityNotice) {
                    "CONFIDENTIAL · FAMILY LEGACY VAULT · $reportDateDisplay"
                } else {
                    "FAMILY LEGACY VAULT · $reportDateDisplay"
                }
                drawText(c, footerLeft, MARGIN_X, FOOTER_Y, 7.5f, false, TEXT_MUTED)
                val pgText = if (knownTotalPages > 0) "Page $pageNum of $knownTotalPages" else "Page $pageNum"
                drawText(c, pgText, PAGE_W - MARGIN_X, FOOTER_Y, 7.5f, true, TEXT_MUTED, Paint.Align.RIGHT)
            }
            doc.finishPage(p)
            currentPage = null
            canvas = null
        }

        fun startPage(drawRunningHeader: Boolean = true): Canvas {
            finishCurrentPage()
            pageNum++
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create()
            val page = doc.startPage(pageInfo)
            currentPage = page
            val c = page.canvas
            canvas = c
            fillPaint.color = Color.WHITE
            c.drawRect(0f, 0f, PAGE_W.toFloat(), PAGE_H.toFloat(), fillPaint)
            if (drawRunningHeader) {
                fillPaint.color = CHARCOAL
                c.drawRect(0f, 0f, PAGE_W.toFloat(), 32f, fillPaint)
                fillPaint.color = COPPER
                c.drawRect(0f, 32f, PAGE_W.toFloat(), 34.5f, fillPaint)
                drawText(c, "FAMILY LEGACY VAULT", MARGIN_X, 21f, 8.5f, true, Color.WHITE)
                drawText(c, config.reportType.title.uppercase(), PAGE_W - MARGIN_X, 21f, 7.5f, false, Color.parseColor("#E5CFC2"), Paint.Align.RIGHT)
                y = 56f
            } else {
                y = 40f
            }
            return c
        }

        fun ensureSpace(neededHeight: Float) {
            if (canvas == null || y + neededHeight > BODY_BOTTOM) {
                startPage(true)
            }
        }

        fun drawSectionHeader(sectionNumber: String, title: String, subtitle: String? = null) {
            ensureSpace(58f)
            val c = canvas!!
            recordedToc.add(TocEntry(sectionNumber, title, pageNum))
            fillPaint.color = COPPER_LIGHT
            c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + 24f), 5f, 5f, fillPaint)
            fillPaint.color = COPPER
            c.drawRoundRect(RectF(MARGIN_X, y, MARGIN_X + 4f, y + 24f), 2f, 2f, fillPaint)
            drawText(c, "$sectionNumber  $title", MARGIN_X + 12f, y + 16f, 11f, true, CHARCOAL)
            y += 30f
            if (!subtitle.isNullOrBlank()) {
                drawText(c, subtitle, MARGIN_X, y, 8f, false, TEXT_MUTED, maxWidth = CONTENT_W)
                y += 14f
            }
        }

        fun drawNoteBanner(text: String, bgColor: Int = BG_STRIPE, accentColor: Int = COPPER) {
            val lines = wrapLines(text, 8f, false, CONTENT_W - 22f)
            val boxH = lines.size * 11f + 14f
            ensureSpace(boxH + 8f)
            val c = canvas!!
            fillPaint.color = bgColor
            c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + boxH), 4f, 4f, fillPaint)
            fillPaint.color = accentColor
            c.drawRect(MARGIN_X, y, MARGIN_X + 3f, y + boxH, fillPaint)
            var ly = y + 14f
            lines.forEach { ln ->
                drawText(c, ln, MARGIN_X + 11f, ly, 8f, false, TEXT_DARK)
                ly += 11f
            }
            y += boxH + 8f
        }

        fun drawTable(
            headers: List<String>,
            colWeights: List<Float>,
            rows: List<List<String>>,
            emptyMessage: String = "No records entered in this section."
        ) {
            if (rows.isEmpty()) {
                ensureSpace(22f)
                drawText(canvas!!, emptyMessage, MARGIN_X + 4f, y + 10f, 8.5f, false, TEXT_MUTED)
                y += 22f
                return
            }
            val totalWeight = colWeights.sum()
            val colWidths = colWeights.map { (it / totalWeight) * CONTENT_W }
            val colXs = mutableListOf<Float>()
            var cx = MARGIN_X
            colWidths.forEach { w -> colXs.add(cx); cx += w }

            fun drawHeaderRow() {
                val c = canvas!!
                fillPaint.color = BG_HEADER
                c.drawRect(MARGIN_X, y, PAGE_W - MARGIN_X, y + 20f, fillPaint)
                strokePaint.color = BORDER
                strokePaint.strokeWidth = 0.6f
                c.drawLine(MARGIN_X, y + 20f, PAGE_W - MARGIN_X, y + 20f, strokePaint)
                headers.forEachIndexed { idx, h ->
                    drawText(c, h, colXs[idx] + 4f, y + 13.5f, 7.5f, true, CHARCOAL, maxWidth = colWidths[idx] - 8f)
                }
                y += 20f
            }

            ensureSpace(44f)
            drawHeaderRow()

            rows.forEachIndexed { rIdx, row ->
                val wrappedCols = row.mapIndexed { idx, cell ->
                    wrapLines(cell.ifBlank { "—" }, 7.6f, false, (colWidths.getOrElse(idx) { 80f } - 8f).coerceAtLeast(30f))
                        .ifEmpty { listOf("—") }
                }
                val maxLines = wrappedCols.maxOf { it.size }.coerceAtMost(6)
                val rowH = maxLines * 10.5f + 9f
                if (y + rowH > BODY_BOTTOM) {
                    startPage(true)
                    drawHeaderRow()
                }
                val c = canvas!!
                if (rIdx % 2 == 1) {
                    fillPaint.color = BG_STRIPE
                    c.drawRect(MARGIN_X, y, PAGE_W - MARGIN_X, y + rowH, fillPaint)
                }
                strokePaint.color = BORDER
                strokePaint.strokeWidth = 0.45f
                c.drawLine(MARGIN_X, y + rowH, PAGE_W - MARGIN_X, y + rowH, strokePaint)
                wrappedCols.forEachIndexed { idx, lines ->
                    var ly = y + 12f
                    lines.take(6).forEach { ln ->
                        drawText(c, ln, colXs[idx] + 4f, ly, 7.6f, idx == 0, TEXT_DARK, maxWidth = colWidths[idx] - 8f)
                        ly += 10.5f
                    }
                }
                y += rowH
            }
            y += 12f
        }

        // ============================================================
        // 1. COVER PAGE
        // ============================================================
        run {
            val c = startPage(drawRunningHeader = false)
            // Deep executive charcoal banner
            fillPaint.color = CHARCOAL
            c.drawRect(0f, 0f, PAGE_W.toFloat(), 255f, fillPaint)
            fillPaint.color = COPPER
            c.drawRect(0f, 255f, PAGE_W.toFloat(), 261f, fillPaint)

            drawText(c, "FAMILY LEGACY VAULT", MARGIN_X, 74f, 11f, true, Color.parseColor("#E99A70"))
            drawText(c, config.reportType.title, MARGIN_X, 112f, 23f, true, Color.WHITE, maxWidth = CONTENT_W)
            drawText(
                c,
                "Everything your family needs to know, securely organised for the future.",
                MARGIN_X, 140f, 10.5f, false, Color.parseColor("#D8CDC4"), maxWidth = CONTENT_W
            )

            // Metadata pills inside cover banner
            drawText(c, "PREPARED FOR", MARGIN_X, 188f, 7.5f, true, Color.parseColor("#B8ADA3"))
            drawText(c, scopeLabel, MARGIN_X, 203f, 11f, true, Color.WHITE, maxWidth = 260f)

            drawText(c, "REPORT DATE", MARGIN_X + 290f, 188f, 7.5f, true, Color.parseColor("#B8ADA3"))
            drawText(c, reportDateDisplay, MARGIN_X + 290f, 203f, 11f, true, Color.WHITE)

            drawText(c, "SECURITY LEVEL", MARGIN_X, 230f, 7.5f, true, Color.parseColor("#B8ADA3"))
            val secSummary = buildString {
                append(if (config.pdfPassword.isNotBlank()) "Password-Protected PDF" else "Standard PDF")
                append(" · ")
                append(if (config.maskAccountNumbers) "Account Numbers Masked" else "Full Account Numbers Shown")
                if (!config.includePersonalIdentifiers) append(" · Personal IDs Omitted")
            }
            drawText(c, secSummary, MARGIN_X, 244f, 9f, false, Color.parseColor("#F5E2D4"), maxWidth = CONTENT_W)

            // Executive Snapshot Grid on Cover
            y = 290f
            drawText(c, "EXECUTIVE FINANCIAL SNAPSHOT", MARGIN_X, y, 9.5f, true, COPPER)
            y += 14f

            val kpis = listOf(
                Triple("Recorded Assets", money(summary.totalFinancialAssets), "Verified ${money(summary.verifiedAssetsTotal)} · Est. ${money(summary.estimatedAssetsTotal)}"),
                Triple("Total Liabilities", money(summary.totalLiabilities), "${summary.liabilityCount} active loan / card account(s)"),
                Triple("Insurance Coverage", money(summary.totalInsuranceCoverage), "Term ${money(summary.termLifeCoverage)} · Health ${money(summary.healthCoverage)}"),
                Triple("Total Investments", money(summary.totalInvestments), "${summary.investmentCount} investments · ${summary.retirementAccountCount} retirement")
            )
            val cardW = (CONTENT_W - 14f) / 2f
            val cardH = 68f
            kpis.forEachIndexed { idx, (label, value, sub) ->
                val col = idx % 2
                val row = idx / 2
                val left = MARGIN_X + col * (cardW + 14f)
                val top = y + row * (cardH + 12f)
                fillPaint.color = BG_STRIPE
                c.drawRoundRect(RectF(left, top, left + cardW, top + cardH), 8f, 8f, fillPaint)
                strokePaint.color = BORDER
                strokePaint.strokeWidth = 0.8f
                c.drawRoundRect(RectF(left, top, left + cardW, top + cardH), 8f, 8f, strokePaint)
                drawText(c, label.uppercase(), left + 12f, top + 18f, 7.5f, true, TEXT_MUTED)
                drawText(c, value, left + 12f, top + 40f, 15.5f, true, CHARCOAL, maxWidth = cardW - 24f)
                drawText(c, sub, left + 12f, top + 56f, 7.2f, false, TEXT_MUTED, maxWidth = cardW - 24f)
            }
            y += (cardH + 12f) * 2f + 14f

            // Record Count Strip
            fillPaint.color = COPPER_LIGHT
            c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + 48f), 8f, 8f, fillPaint)
            val stats = listOf(
                "Members" to "${members.size}",
                "Banks/FDs" to "${banks.size}",
                "Investments" to "${investments.size}",
                "Policies" to "${insurances.size}",
                "Documents" to "${documents.size}",
                "Missing Nominee" to "${summary.missingNomineeCount}"
            )
            val stepW = CONTENT_W / stats.size
            stats.forEachIndexed { idx, (lbl, cnt) ->
                val cx = MARGIN_X + idx * stepW + stepW / 2f
                drawText(c, cnt, cx, y + 23f, 13f, true, if (lbl == "Missing Nominee" && summary.missingNomineeCount > 0) RED else CHARCOAL, Paint.Align.CENTER)
                drawText(c, lbl, cx, y + 38f, 7.2f, false, TEXT_MUTED, Paint.Align.CENTER)
            }
            y += 72f

            // Confidentiality & Legal Notice Box at bottom of Cover Page
            if (config.includeConfidentialityNotice) {
                fillPaint.color = Color.parseColor("#FFF8F3")
                c.drawRoundRect(RectF(MARGIN_X, 648f, PAGE_W - MARGIN_X, 784f), 8f, 8f, fillPaint)
                strokePaint.color = COPPER
                strokePaint.strokeWidth = 0.9f
                c.drawRoundRect(RectF(MARGIN_X, 648f, PAGE_W - MARGIN_X, 784f), 8f, 8f, strokePaint)
                drawText(c, "CONFIDENTIALITY & IMPORTANT LEGAL NOTICE", MARGIN_X + 14f, 668f, 8.5f, true, COPPER)
                val noticeLines = wrapLines(
                    "This document contains private personal and family financial records compiled for authorised family reference during emergencies or estate administration. " +
                        "Store securely and share only with authorised persons. No banking passwords, PINs, CVVs, or OTPs are recorded in this report. " +
                        "Values marked 'Manual Estimate' are user-entered approximations and must be confirmed with the respective financial institutions. " +
                        "Nominee listings do not establish legal ownership and this report is not a substitute for professional legal advice or a legally valid Will.",
                    7.8f, false, CONTENT_W - 28f
                )
                var ny = 684f
                noticeLines.forEach { ln ->
                    drawText(c, ln, MARGIN_X + 14f, ny, 7.8f, false, TEXT_DARK)
                    ny += 11.5f
                }
            }
            drawText(c, "Generated privately on-device · Family Legacy Vault", MARGIN_X, 814f, 7.5f, false, TEXT_MUTED)
            val totalStr = if (knownTotalPages > 0) "Total Pages: $knownTotalPages" else ""
            drawText(c, totalStr, PAGE_W - MARGIN_X, 814f, 7.5f, true, TEXT_MUTED, Paint.Align.RIGHT)
        }

        // ============================================================
        // TABLE OF CONTENTS PAGE (Pass 2 fills real page numbers)
        // ============================================================
        if (config.reportType != VaultReportType.EMERGENCY_QUICK_GUIDE) {
            val c = startPage(true)
            drawText(c, "TABLE OF CONTENTS", MARGIN_X, y + 6f, 14f, true, CHARCOAL)
            y += 20f
            drawText(c, "Structured directory of all sections included in this report.", MARGIN_X, y, 8.5f, false, TEXT_MUTED)
            y += 20f
            val entriesToDraw = tocEntries ?: List(18) { TocEntry("${it + 1}.", "Section", 0) }
            entriesToDraw.forEachIndexed { idx, entry ->
                if (y + 18f > BODY_BOTTOM) startPage(true)
                val cc = canvas!!
                if (idx % 2 == 0) {
                    fillPaint.color = BG_STRIPE
                    cc.drawRect(MARGIN_X, y - 11f, PAGE_W - MARGIN_X, y + 5f, fillPaint)
                }
                drawText(cc, "${entry.number}  ${entry.title}", MARGIN_X + 6f, y, 9f, true, TEXT_DARK)
                val pStr = if (entry.pageNumber > 0) "Page ${entry.pageNumber}" else "—"
                drawText(cc, pStr, PAGE_W - MARGIN_X - 6f, y, 9f, false, COPPER, Paint.Align.RIGHT)
                y += 18f
            }
        }

        // Start main sections on a fresh page
        startPage(true)
        var secCounter = 1
        fun nextNum(): String = "${secCounter++}."
        fun catEnabled(cat: VaultPdfCategory): Boolean = cat in config.includedCategories

        // ============================================================
        // EMERGENCY QUICK GUIDE MODE (Concise Actionable Dossier)
        // ============================================================
        if (config.reportType == VaultReportType.EMERGENCY_QUICK_GUIDE) {
            drawSectionHeader(nextNum(), "Essential Family & Professional Contacts")
            drawTable(
                headers = listOf("Name", "Role", "Organisation", "Phone / Email"),
                colWeights = listOf(1.2f, 1f, 1.1f, 1.5f),
                rows = contacts.map { ct ->
                    listOf(ct.name, ct.roleCategory, ct.organization, listOf(ct.phone, ct.email).filter { it.isNotBlank() }.joinToString(" · "))
                },
                emptyMessage = "No emergency contacts recorded yet."
            )

            drawSectionHeader(nextNum(), "Key Banks & Deposit Institutions")
            drawTable(
                headers = listOf("Bank & Branch", "Holder", "Type & A/C", "Nominee", "Branch Contact"),
                colWeights = listOf(1.3f, 1f, 1.2f, 1f, 1f),
                rows = banks.map { b ->
                    listOf(
                        "${b.bankName} ${b.branch}".trim(),
                        b.accountHolder.ifBlank { memberName(b.memberId) },
                        "${b.accountType} · ${maskOrReveal(b.accountNumber, b.maskedAccountNumber)}",
                        nomineeCell(VaultNomineeRecordType.BANK, b.id, b.nomineeName, b.nomineeRelationship),
                        b.branchContact
                    )
                }
            )

            drawSectionHeader(nextNum(), "Insurance Policies & Claim Helplines")
            drawTable(
                headers = listOf("Insurer & Section", "Policy #", "Sum Assured", "Nominee", "Claim Helpline / Agent"),
                colWeights = listOf(1.3f, 1f, 0.9f, 0.9f, 1.4f),
                rows = insurances.map { ins ->
                    listOf(
                        "${ins.insurer} (${ins.section})",
                        maskOrReveal(ins.policyNumber, ins.maskedPolicyNumber),
                        money(ins.sumAssured),
                        nomineeCell(VaultNomineeRecordType.INSURANCE, ins.id, ins.nomineeName, ins.nomineeRelationship),
                        listOf(ins.claimHelpline, ins.agentContact).filter { it.isNotBlank() }.joinToString(" / ")
                    )
                }
            )

            drawSectionHeader(nextNum(), "Investment & Retirement Institutions")
            drawTable(
                headers = listOf("Category", "Institution", "Reference", "Nominee", "Support"),
                colWeights = listOf(1f, 1.3f, 1.1f, 1f, 1f),
                rows = investments.map { inv ->
                    listOf(
                        inv.category,
                        inv.institutionName,
                        maskOrReveal(inv.accountOrFolio, inv.maskedAccountOrFolio),
                        nomineeCell(VaultNomineeRecordType.INVESTMENT, inv.id, inv.nomineeName, inv.nomineeRelationship),
                        inv.supportContact
                    )
                }
            )

            drawSectionHeader(nextNum(), "Active Loan & Liability Providers")
            drawTable(
                headers = listOf("Lender", "Type", "Outstanding", "EMI", "Lender Contact"),
                colWeights = listOf(1.3f, 1f, 1f, 0.8f, 1.2f),
                rows = liabilities.map { l ->
                    listOf(l.lender, l.liabilityType, money(l.outstandingPrincipal), money(l.emi), l.lenderContact)
                }
            )

            if (config.includeDocumentReferences) {
                drawSectionHeader(nextNum(), "Where Important Documents Are Stored")
                drawTable(
                    headers = listOf("Document", "Category", "Member", "Physical Location"),
                    colWeights = listOf(1.3f, 1f, 1f, 1.5f),
                    rows = documents.map { d -> listOf(d.title, d.category, memberName(d.memberId), d.physicalLocation.ifBlank { "Digital Vault Copy" }) }
                )
            }

            drawSectionHeader(nextNum(), "Immediate Family Action Checklist")
            drawNoteBanner("Informational guide only — not legal advice or a substitute for a legally valid Will.")
            drawTable(
                headers = listOf("Category", "Instruction / Action Item", "Details"),
                colWeights = listOf(1f, 1.4f, 2.2f),
                rows = instructions.map { i -> listOf(i.category, if (i.isChecklistItem) "[${if (i.isCompleted) "Done" else "Action"}] ${i.title}" else i.title, i.content) },
                emptyMessage = "No emergency instructions recorded yet."
            )
        } else {
            // ============================================================
            // FULL / SPECIALISED REPORT SECTIONS
            // ============================================================
            val isComplete = config.reportType == VaultReportType.COMPLETE_FAMILY || config.reportType == VaultReportType.INDIVIDUAL_MEMBER
            val showInsuranceOnly = config.reportType == VaultReportType.INSURANCE_REPORT
            val showInvestmentOnly = config.reportType == VaultReportType.INVESTMENT_REPORT
            val showAssetLiabilityOnly = config.reportType == VaultReportType.ASSET_LIABILITY_REPORT

            // 2. Family Overview
            drawSectionHeader(
                nextNum(),
                "Family Overview & Verification Summary",
                "Clearly distinguishes Verified Institution Statements from Manual Estimates."
            )
            drawTable(
                headers = listOf("Summary Metric", "Amount / Count", "Notes"),
                colWeights = listOf(1.6f, 1.2f, 2f),
                rows = listOf(
                    listOf("Total Recorded Financial & Physical Assets", money(summary.totalFinancialAssets), "Verified: ${money(summary.verifiedAssetsTotal)} · Estimates: ${money(summary.estimatedAssetsTotal)}"),
                    listOf("Bank Accounts & Deposits", money(summary.totalBankDeposits), "${summary.bankAccountCount} account(s) / deposit(s)"),
                    listOf("Investments & Retirement Corpus", money(summary.totalInvestments), "${summary.investmentCount} total (${summary.retirementAccountCount} retirement)"),
                    listOf("Property & Physical Assets", money(summary.totalPhysicalAssets), "${summary.physicalAssetCount} recorded asset(s)"),
                    listOf("Total Recorded Liabilities", money(summary.totalLiabilities), "${summary.liabilityCount} active loan / credit card obligation(s)"),
                    listOf("Net Recorded Estate Estimate", money(MoneyUtils.subMoney(summary.totalFinancialAssets, summary.totalLiabilities)), "Recorded assets minus recorded liabilities"),
                    listOf("Total Insurance Sum Assured", money(summary.totalInsuranceCoverage), "Term: ${money(summary.termLifeCoverage)} · Health: ${money(summary.healthCoverage)} · Other: ${money(summary.otherInsuranceCoverage)}"),
                    listOf("Nomination & Verification Warnings", "${summary.missingNomineeCount} missing nominees", "${summary.recordsNeedingVerificationCount} record(s) require verification")
                )
            )

            // 3. Personal Details
            if (isComplete && catEnabled(VaultPdfCategory.PERSONAL)) {
                drawSectionHeader(nextNum(), "Personal Details & Family Profiles")
                drawTable(
                    headers = listOf("Member", "Relation & DOB", "Contact Details", "Address & Emergency", if (config.includePersonalIdentifiers) "ID References" else "Verification"),
                    colWeights = listOf(1.1f, 0.9f, 1.2f, 1.3f, 1.1f),
                    rows = members.map { m ->
                        val contact = listOf(m.mobile, m.email).filter { it.isNotBlank() }.joinToString("\n")
                        val addr = listOf(m.address, if (m.emergencyContact.isNotBlank()) "Emerg: ${m.emergencyContact}" else "").filter { it.isNotBlank() }.joinToString("\n")
                        val lastCol = if (config.includePersonalIdentifiers) {
                            m.idRefs.ifBlank { "—" }
                        } else verLabel(m.verificationStatus, m.lastVerifiedAt)
                        listOf(m.fullName, "${m.relationship}\n${MoneyUtils.formatDisplayDate(m.dateOfBirth)}".trim(), contact, addr, lastCol)
                    },
                    emptyMessage = "No family member profiles created."
                )
            }

            // 4. Bank Accounts & 5. Fixed Deposits
            if ((isComplete || showInvestmentOnly || showAssetLiabilityOnly) && catEnabled(VaultPdfCategory.BANKS)) {
                val nonFdBanks = banks.filter { !it.accountType.contains("Deposit", ignoreCase = true) }
                val deposits = banks.filter { it.accountType.contains("Deposit", ignoreCase = true) }

                if (!showInvestmentOnly) {
                    drawSectionHeader(nextNum(), "Bank Accounts & Lockers")
                    drawTable(
                        headers = listOf("Bank & Branch", "Holder & Type", "A/C & IFSC", "Nominee & Joint", "Balance & Status"),
                        colWeights = listOf(1.2f, 1.1f, 1.2f, 1.1f, 1.2f),
                        rows = nonFdBanks.map { b ->
                            listOf(
                                "${b.bankName}\n${b.branch}".trim(),
                                "${b.accountHolder.ifBlank { memberName(b.memberId) }}\n${b.accountType}",
                                "${maskOrReveal(b.accountNumber, b.maskedAccountNumber)}\nIFSC: ${b.ifsc.ifBlank { "—" }}",
                                "Nom: ${nomineeCell(VaultNomineeRecordType.BANK, b.id, b.nomineeName, b.nomineeRelationship)}\n${if (b.jointHolder.isNotBlank()) "Joint: ${b.jointHolder}" else ""}".trim(),
                                "${money(b.approxBalance)}\n${verLabel(b.verificationStatus, b.lastVerifiedAt)}"
                            )
                        },
                        emptyMessage = "No bank accounts or lockers recorded."
                    )
                }

                drawSectionHeader(nextNum(), "Fixed & Recurring Deposits")
                drawTable(
                    headers = listOf("Bank & Type", "Holder", "Account / Ref", "Maturity & Nominee", "Approx Value & Status"),
                    colWeights = listOf(1.2f, 1f, 1.1f, 1.2f, 1.2f),
                    rows = deposits.map { b ->
                        listOf(
                            "${b.bankName}\n${b.accountType}",
                            b.accountHolder.ifBlank { memberName(b.memberId) },
                            maskOrReveal(b.accountNumber, b.maskedAccountNumber),
                            "Mat: ${dmy(b.maturityDate)}\nNom: ${nomineeCell(VaultNomineeRecordType.BANK, b.id, b.nomineeName, b.nomineeRelationship)}",
                            "${money(b.approxBalance)}\n${verLabel(b.verificationStatus, b.lastVerifiedAt)}"
                        )
                    },
                    emptyMessage = "No Fixed or Recurring Deposits recorded."
                )
            }

            // 6-10. Investments: Mutual Funds, Demat & Shares, EPF, NPS, PPF, Other
            if ((isComplete || showInvestmentOnly || showAssetLiabilityOnly) && catEnabled(VaultPdfCategory.INVESTMENTS)) {
                fun drawInvestmentGroup(title: String, predicate: (VaultInvestment) -> Boolean, idColLabel: String) {
                    val list = investments.filter(predicate)
                    if (!isComplete && !showInvestmentOnly && list.isEmpty()) return
                    drawSectionHeader(nextNum(), title)
                    drawTable(
                        headers = listOf("Institution & Scheme", "Holder", idColLabel, "Nominee & Dates", "Value & Status"),
                        colWeights = listOf(1.3f, 0.9f, 1.1f, 1.1f, 1.2f),
                        rows = list.map { inv ->
                            val idText = buildString {
                                append(maskOrReveal(inv.accountOrFolio, inv.maskedAccountOrFolio))
                                if (inv.secondaryId.isNotBlank()) {
                                    append("\n")
                                    append(if (config.maskAccountNumbers) VaultSecurityManager.maskSensitiveNumber(inv.secondaryId) else inv.secondaryId)
                                }
                            }
                            val dates = listOfNotNull(
                                inv.statementDate.takeIf { it.isNotBlank() }?.let { "Stmt: ${dmy(it)}" },
                                inv.maturityDate.takeIf { it.isNotBlank() }?.let { "Mat: ${dmy(it)}" }
                            ).joinToString(" · ")
                            listOf(
                                "${inv.institutionName}\n${inv.schemeOrPortfolioName}".trim(),
                                "${inv.holderName.ifBlank { memberName(inv.memberId) }}${if (inv.jointHolder.isNotBlank()) "\nJoint: ${inv.jointHolder}" else ""}",
                                idText,
                                "Nom: ${nomineeCell(VaultNomineeRecordType.INVESTMENT, inv.id, inv.nomineeName, inv.nomineeRelationship)}\n$dates".trim(),
                                "${money(inv.approxValue)}\n${verLabel(inv.verificationStatus, inv.lastVerifiedAt)}"
                            )
                        },
                        emptyMessage = "No $title records entered."
                    )
                }

                drawInvestmentGroup("Mutual Funds", { it.category.equals("Mutual Funds", true) }, "Folio Number")
                drawInvestmentGroup("Demat & Shares", { it.category.equals("Demat & Shares", true) || it.category.equals("Shares", true) }, "Demat / Client ID")
                drawInvestmentGroup("EPF (Employee Provident Fund)", { it.category.equals("EPF", true) }, "UAN / Member ID")
                drawInvestmentGroup("NPS (National Pension System)", { it.category.equals("NPS", true) }, "PRAN / POP")
                drawInvestmentGroup("PPF (Public Provident Fund)", { it.category.equals("PPF", true) }, "PPF Account")
                val coreCats = setOf("mutual funds", "demat & shares", "shares", "epf", "nps", "ppf")
                val otherInvs = investments.filter { it.category.lowercase() !in coreCats }
                if (otherInvs.isNotEmpty() || showInvestmentOnly) {
                    drawInvestmentGroup("Other Investments (SGB, Bonds, ETFs, Gold & Retirement)", { it.category.lowercase() !in coreCats }, "Reference")
                }
            }

            // 11-13. Insurance: Term, Health, Other
            if ((isComplete || showInsuranceOnly) && catEnabled(VaultPdfCategory.INSURANCE)) {
                fun drawInsuranceGroup(title: String, predicate: (VaultInsurance) -> Boolean) {
                    val list = insurances.filter(predicate)
                    drawSectionHeader(nextNum(), title)
                    drawTable(
                        headers = listOf("Insurer & Plan", "Policy # & Holder", "Sum Assured & Premium", "Due / Expiry & Nominee", "Claim Helpline & TPA"),
                        colWeights = listOf(1.2f, 1.1f, 1.1f, 1.1f, 1.2f),
                        rows = list.map { ins ->
                            listOf(
                                "${ins.insurer}\n${ins.planType} · ${ins.lifeAssuredOrMembers}".trim(),
                                "${maskOrReveal(ins.policyNumber, ins.maskedPolicyNumber)}\n${ins.policyholder.ifBlank { memberName(ins.memberId) }}",
                                "${money(ins.sumAssured)}\n${money(ins.premiumAmount)} / ${ins.premiumFrequency}",
                                "Due: ${dmy(ins.nextPremiumDueDate)}\nExp: ${dmy(ins.policyExpiryDate)}\nNom: ${nomineeCell(VaultNomineeRecordType.INSURANCE, ins.id, ins.nomineeName, ins.nomineeRelationship)}",
                                listOf(ins.claimHelpline, ins.cashlessNetworkOrTpa, ins.agentContact).filter { it.isNotBlank() }.joinToString("\n")
                            )
                        },
                        emptyMessage = "No $title policies recorded."
                    )
                }
                drawInsuranceGroup("Term Life Insurance", { it.section.equals("Term Life", true) })
                drawInsuranceGroup("Health Insurance", { it.section.equals("Health", true) })
                drawInsuranceGroup("Other Insurance Policies", { !it.section.equals("Term Life", true) && !it.section.equals("Health", true) })
            }

            // 14-15. Property & Physical Assets
            if ((isComplete || showAssetLiabilityOnly) && catEnabled(VaultPdfCategory.ASSETS)) {
                val propertyTypes = setOf("Residential Property", "Commercial Property", "Land & Plot")
                val properties = assets.filter { it.assetType in propertyTypes }
                val physicals = assets.filter { it.assetType !in propertyTypes }

                drawSectionHeader(nextNum(), "Real Estate & Property Assets")
                drawTable(
                    headers = listOf("Property & Type", "Owner & Joint", "Document & Storage", "Succession / Nominee", "Approx Value & Status"),
                    colWeights = listOf(1.3f, 1f, 1.2f, 1.1f, 1.1f),
                    rows = properties.map { a ->
                        listOf(
                            "${a.description}\n${a.assetType}",
                            "${a.ownerName.ifBlank { memberName(a.memberId) }}${if (a.jointOwner.isNotBlank()) "\nJoint: ${a.jointOwner}" else ""}",
                            listOf(if (config.includeDocumentReferences) a.documentRef else "", a.storageLocation).filter { it.isNotBlank() }.joinToString("\n"),
                            listOf(a.nomineeName, a.successionNotes).filter { it.isNotBlank() }.joinToString("\n"),
                            "${money(a.approxValue)}\n${verLabel(a.verificationStatus, a.lastVerifiedAt)}"
                        )
                    },
                    emptyMessage = "No property records entered."
                )

                drawSectionHeader(nextNum(), "Physical Assets (Vehicles, Gold & Valuables)")
                drawTable(
                    headers = listOf("Asset & Category", "Owner", "Storage & Reference", "Nominee / Notes", "Approx Value & Status"),
                    colWeights = listOf(1.3f, 1f, 1.2f, 1.1f, 1.1f),
                    rows = physicals.map { a ->
                        listOf(
                            "${a.description}\n${a.assetType}",
                            a.ownerName.ifBlank { memberName(a.memberId) },
                            listOf(a.storageLocation, if (config.includeDocumentReferences) a.documentRef else "").filter { it.isNotBlank() }.joinToString("\n"),
                            listOf(a.nomineeName, a.successionNotes).filter { it.isNotBlank() }.joinToString("\n"),
                            "${money(a.approxValue)}\n${verLabel(a.verificationStatus, a.lastVerifiedAt)}"
                        )
                    },
                    emptyMessage = "No physical assets recorded."
                )
            }

            // 16. Loans & Liabilities
            if ((isComplete || showAssetLiabilityOnly) && catEnabled(VaultPdfCategory.LIABILITIES)) {
                drawSectionHeader(nextNum(), "Loans & Liabilities")
                drawTable(
                    headers = listOf("Lender & Type", "Holder & Co-Borrower", "Ref & Contact", "EMI / Rate / Maturity", "Outstanding & Status"),
                    colWeights = listOf(1.2f, 1.1f, 1.1f, 1.1f, 1.2f),
                    rows = liabilities.map { l ->
                        listOf(
                            "${l.lender}\n${l.liabilityType}",
                            "${l.loanHolder.ifBlank { memberName(l.memberId) }}${if (l.coBorrower.isNotBlank()) "\nCo: ${l.coBorrower}" else ""}${if (l.guarantor.isNotBlank()) "\nGuar: ${l.guarantor}" else ""}",
                            "${maskOrReveal(l.accountRef, l.maskedAccountRef)}\n${l.lenderContact}".trim(),
                            "EMI: ${money(l.emi)}\nRate: ${l.interestRate}% · Mat: ${dmy(l.maturityDate)}",
                            "${money(l.outstandingPrincipal)}\n${verLabel(l.verificationStatus, l.lastVerifiedAt)}"
                        )
                    },
                    emptyMessage = "No loans or liabilities recorded."
                )
            }

            // 17. Nominee Information
            if ((isComplete || showInsuranceOnly || showInvestmentOnly) && catEnabled(VaultPdfCategory.NOMINEES)) {
                drawSectionHeader(nextNum(), "Nominee & Beneficiary Directory")
                drawNoteBanner(
                    "Important: A nominee is a custodian authorised to receive proceeds for settlement. Nomination does not automatically confer legal ownership over legal heirs under applicable succession law or a valid Will."
                )
                drawTable(
                    headers = listOf("Record & Institution", "Member", "Nominee, Relation & Share", "Joint / Beneficiary", "Status & Verified"),
                    colWeights = listOf(1.35f, 0.85f, 1.35f, 1.05f, 1.0f),
                    rows = summary.nomineeItems.map { n ->
                        val activeNoms = n.nominees.filter { it.status != VaultNomineeStatus.NOT_APPLICABLE }
                        val nomText = when {
                            n.nomineeStatus == VaultNomineeStatus.NOT_APPLICABLE -> "Not Applicable"
                            activeNoms.isNotEmpty() -> activeNoms.joinToString("\n") { nom ->
                                val rel = if (nom.relationship.isNotBlank()) " (${nom.relationship})" else ""
                                val dobStr = if (nom.dateOfBirth.isNotBlank()) " · DOB ${MoneyUtils.formatDisplayDate(nom.dateOfBirth)}" else ""
                                val minorStr = if (nom.isMinor) "\nGuardian: ${nom.guardianName} (${nom.guardianRelationship})" else ""
                                "${nom.fullName}$rel · ${nom.allocationPercent.toInt()}%$dobStr$minorStr"
                            }
                            n.hasNominee -> "${n.nomineeName}${if (n.nomineeRelationship.isNotBlank()) " (${n.nomineeRelationship})" else ""}"
                            else -> "MISSING NOMINEE"
                        }
                        val jointOrBen = listOfNotNull(
                            n.jointHolder.takeIf { it.isNotBlank() }?.let { "Joint: $it" },
                            n.beneficiaryDetails.takeIf { it.isNotBlank() }?.let { "Ben: $it" }
                        ).joinToString("\n")
                        val verifiedCell = if (n.nomineeStatus == VaultNomineeStatus.NOT_APPLICABLE) {
                            "Not Applicable"
                        } else {
                            val stLabel = VaultNomineeStatus.label(n.nomineeStatus)
                            val verStr = if (n.nomineeVerifiedDate.isNotBlank()) MoneyUtils.formatDisplayDate(n.nomineeVerifiedDate) else "Not verified"
                            "$stLabel\n$verStr"
                        }
                        listOf(
                            "${n.recordTitle}\n${n.recordType}",
                            n.memberName,
                            nomText,
                            jointOrBen,
                            verifiedCell
                        )
                    },
                    emptyMessage = "No nominee-tracked accounts recorded."
                )
            }

            // 18. Important Contacts
            if (isComplete && catEnabled(VaultPdfCategory.CONTACTS)) {
                drawSectionHeader(nextNum(), "Important Family & Professional Contacts")
                drawTable(
                    headers = listOf("Name", "Role", "Organisation", "Phone & Email", "Notes"),
                    colWeights = listOf(1.1f, 0.9f, 1f, 1.4f, 1.1f),
                    rows = contacts.map { ct ->
                        listOf(
                            ct.name,
                            ct.roleCategory,
                            ct.organization,
                            listOf(ct.phone, ct.email, ct.website).filter { it.isNotBlank() }.joinToString("\n"),
                            ct.notes
                        )
                    },
                    emptyMessage = "No contacts recorded."
                )
            }

            // 19. Document Directory
            if (isComplete && catEnabled(VaultPdfCategory.DOCUMENTS) && config.includeDocumentReferences) {
                drawSectionHeader(nextNum(), "Important Document Directory")
                drawTable(
                    headers = listOf("Document Title", "Category", "Member", "Physical Storage Location", "Expiry / Updated"),
                    colWeights = listOf(1.3f, 1f, 0.9f, 1.4f, 1f),
                    rows = documents.map { d ->
                        val digitalTag = if (d.internalFileName.isNotBlank()) "Encrypted copy in Vault" else "Reference only"
                        listOf(
                            d.title,
                            d.category,
                            memberName(d.memberId),
                            "${d.physicalLocation.ifBlank { "—" }}\n($digitalTag)",
                            "${if (d.expiryDate.isNotBlank()) "Exp: ${MoneyUtils.formatDisplayDate(d.expiryDate)}\n" else ""}${VaultSummaryCalculator.formatDateTimestamp(d.updatedAt)}"
                        )
                    },
                    emptyMessage = "No documents indexed in Document Vault."
                )
            }

            // 20. Emergency Instructions
            if (isComplete && catEnabled(VaultPdfCategory.INSTRUCTIONS)) {
                drawSectionHeader(nextNum(), "Family Emergency Instructions")
                drawNoteBanner(
                    "Disclaimer: These emergency instructions are practical guidance written by the family record holder. They are not legal advice and do not replace a legally valid Will."
                )
                drawTable(
                    headers = listOf("Topic", "Title", "Instructions"),
                    colWeights = listOf(1f, 1.3f, 2.5f),
                    rows = instructions.map { ins ->
                        listOf(
                            ins.category,
                            if (ins.isChecklistItem) "[${if (ins.isCompleted) "Done" else "Pending"}] ${ins.title}" else ins.title,
                            ins.content
                        )
                    },
                    emptyMessage = "No emergency instructions written yet."
                )
            }

            // 21. Verification Checklist
            if (isComplete) {
                drawSectionHeader(nextNum(), "Annual Verification & Readiness Checklist")
                val checklistRows = listOf(
                    listOf("Bank & Deposit Balances", if (banks.all { it.verificationStatus == VaultVerificationStatus.VERIFIED } && banks.isNotEmpty()) "Verified" else "Review Recommended", "Confirm latest balances against institution statements"),
                    listOf("Nomination Completeness", if (summary.missingNomineeCount == 0 && summary.nomineeItems.isNotEmpty()) "Complete" else "${summary.missingNomineeCount} Missing", "Verify nominees on all bank, demat, EPF, NPS, PPF & insurance accounts"),
                    listOf("Insurance Renewals", if (summary.upcomingRenewals.isEmpty()) "Up to Date" else "${summary.upcomingRenewals.size} Upcoming", "Confirm auto-debit / renewal dates and claim helpline accuracy"),
                    listOf("Physical Document Storage", if (documents.isNotEmpty()) "${documents.size} Indexed" else "Add Key Docs", "Ensure Aadhaar, PAN, Passport, Property Registry & Will locations are current"),
                    listOf("Trusted Contact Review", if (state.trustedContacts.any { !it.isRevoked }) "${state.trustedContacts.count { !it.isRevoked }} Active" else "Optional", "Review who is authorised and how they should verify access"),
                    listOf("Encrypted Vault Backup", "Recommended", "Keep an encrypted Family Vault backup & password-protected PDF in secure family storage")
                )
                drawTable(
                    headers = listOf("Readiness Check", "Current Status", "Action Guidance"),
                    colWeights = listOf(1.3f, 1.1f, 2.4f),
                    rows = checklistRows
                )
            }
        }

        finishCurrentPage()
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        return RenderOutput(out.toByteArray(), recordedToc, pageNum)
    }
}
