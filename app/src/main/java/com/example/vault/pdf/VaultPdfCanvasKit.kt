package com.example.vault.pdf

import android.graphics.*
import android.graphics.pdf.PdfDocument
import com.example.vault.domain.FamilyReadinessAssessment
import com.example.vault.domain.ReadinessClassification
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class PdfTocEntry(
    val number: String,
    val title: String,
    val pageNumber: Int
)

data class PdfKpiCard(
    val label: String,
    val value: String,
    val subtitle: String,
    val valueColor: Int = VaultPdfPalette.NAVY
)

/**
 * Private wealth-management & estate-planning color system:
 * Deep Navy, refined Copper/Bronze accents, pure White page canvas,
 * soft cool-grey table rows, and high-contrast semantic status badges.
 */
object VaultPdfPalette {
    val NAVY: Int = Color.parseColor("#0F233F")
    val NAVY_DEEP: Int = Color.parseColor("#09172B")
    val NAVY_SOFT: Int = Color.parseColor("#EDF2F8")
    val BRONZE: Int = Color.parseColor("#B86B35")
    val BRONZE_SOFT: Int = Color.parseColor("#FBF3EC")
    val BRONZE_LIGHT_TEXT: Int = Color.parseColor("#E8B48A")
    val TEXT_DARK: Int = Color.parseColor("#121B26")
    val TEXT_MUTED: Int = Color.parseColor("#546375")
    val BG_STRIPE: Int = Color.parseColor("#F6F8FB")
    val BG_CARD: Int = Color.parseColor("#F8FAFC")
    val BORDER: Int = Color.parseColor("#D5DEE8")
    val GREEN: Int = Color.parseColor("#15803D")
    val GREEN_SOFT: Int = Color.parseColor("#ECFDF3")
    val TEAL: Int = Color.parseColor("#0F766E")
    val AMBER: Int = Color.parseColor("#B45309")
    val AMBER_SOFT: Int = Color.parseColor("#FEF7EC")
    val ORANGE: Int = Color.parseColor("#C2410C")
    val RED: Int = Color.parseColor("#B91C1C")
    val RED_SOFT: Int = Color.parseColor("#FEF2F2")

    fun classificationColor(c: ReadinessClassification): Int = when (c) {
        ReadinessClassification.EXCELLENT -> GREEN
        ReadinessClassification.WELL_PREPARED -> TEAL
        ReadinessClassification.NEEDS_IMPROVEMENT -> AMBER
        ReadinessClassification.INCOMPLETE -> ORANGE
        ReadinessClassification.CRITICAL -> RED
    }

    fun statusColor(statusText: String): Int {
        val s = statusText.lowercase()
        return when {
            s.contains("missing") || s.contains("overdue") || s.contains("critical") || s.contains("invalid") -> RED
            s.contains("incomplete") || s.contains("requires verification") || s.contains("not verified") || s.contains("outdated") || s.contains("upcoming") -> AMBER
            s.contains("not applicable") || s.contains("not provided") -> TEXT_MUTED
            s.contains("verified") || s.contains("recorded") || s.contains("completed") -> GREEN
            else -> TEXT_DARK
        }
    }
}

/**
 * Reusable A4 PDF layout engine, typography controller, multi-page table renderer,
 * structured key-value card renderer, and vector chart builder.
 *
 * Typography note: Uses Android's full-coverage [Typeface.SANS_SERIF] (with full system
 * fallback to Noto Sans for Indian Rupee ₹ U+20B9, Devanagari/Hindi, and Unicode symbols)
 * instead of variable TTF fonts that cause Skia PDF subsetting/tofu artefacts.
 */
class VaultPdfWriter(
    private val headerTitle: String,
    private val reportDateDisplay: String,
    private val knownTotalPages: Int
) {
    companion object {
        const val PAGE_W = 595
        const val PAGE_H = 842
        const val MARGIN_X = 36f
        const val CONTENT_W = PAGE_W - MARGIN_X * 2f
        const val FOOTER_Y = PAGE_H - 24f
        const val BODY_BOTTOM = PAGE_H - 46f
    }

    private val doc = PdfDocument()
    private val fontRegular: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    private val fontBold: Typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    val recordedToc = mutableListOf<PdfTocEntry>()
    var pageNum: Int = 0
        private set
    var y: Float = 0f
    private var currentPage: PdfDocument.Page? = null
    private var activeCanvas: Canvas? = null

    val canvas: Canvas
        get() = activeCanvas ?: startPage(true)

    fun startPage(drawRunningHeader: Boolean = true): Canvas {
        finishCurrentPage()
        pageNum++
        val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create()
        val page = doc.startPage(info)
        currentPage = page
        val c = page.canvas
        activeCanvas = c

        fillPaint.color = Color.WHITE
        c.drawRect(0f, 0f, PAGE_W.toFloat(), PAGE_H.toFloat(), fillPaint)

        if (drawRunningHeader) {
            fillPaint.color = VaultPdfPalette.NAVY
            c.drawRect(0f, 0f, PAGE_W.toFloat(), 30f, fillPaint)
            fillPaint.color = VaultPdfPalette.BRONZE
            c.drawRect(0f, 30f, PAGE_W.toFloat(), 32.5f, fillPaint)
            drawSingleLine(c, "FAMILY LEGACY VAULT", MARGIN_X, 19.5f, 8.2f, true, Color.WHITE)
            drawSingleLine(
                c,
                headerTitle.uppercase(),
                PAGE_W - MARGIN_X,
                19.5f,
                7.6f,
                false,
                VaultPdfPalette.BRONZE_LIGHT_TEXT,
                Paint.Align.RIGHT,
                maxWidth = CONTENT_W * 0.62f
            )
            y = 48f
        } else {
            y = 36f
        }
        return c
    }

    fun ensureSpace(neededHeight: Float) {
        if (activeCanvas == null || y + neededHeight > BODY_BOTTOM) {
            startPage(true)
        }
    }

    fun finishCurrentPage() {
        val c = activeCanvas ?: return
        val p = currentPage ?: return
        if (pageNum > 1) {
            strokePaint.color = VaultPdfPalette.BORDER
            strokePaint.strokeWidth = 0.65f
            c.drawLine(MARGIN_X, FOOTER_Y - 12f, PAGE_W - MARGIN_X, FOOTER_Y - 12f, strokePaint)
            drawSingleLine(
                c,
                "STRICTLY CONFIDENTIAL  |  FAMILY LEGACY VAULT  |  $reportDateDisplay  |  AES-256 PROTECTED",
                MARGIN_X,
                FOOTER_Y,
                7.2f,
                false,
                VaultPdfPalette.TEXT_MUTED
            )
            val pgLabel = if (knownTotalPages > 0) "Page $pageNum of $knownTotalPages" else "Page $pageNum"
            drawSingleLine(
                c,
                pgLabel,
                PAGE_W - MARGIN_X,
                FOOTER_Y,
                7.5f,
                true,
                VaultPdfPalette.NAVY,
                Paint.Align.RIGHT
            )
        }
        doc.finishPage(p)
        currentPage = null
        activeCanvas = null
    }

    fun finishToBytes(): ByteArray {
        finishCurrentPage()
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        return out.toByteArray()
    }

    /** Cleans control chars while preserving all Unicode letters (Hindi/Devanagari), ₹, numbers, and symbols. */
    private fun cleanForPdf(raw: String): String =
        raw.replace("\r\n", "\n").replace("\r", "\n").replace("\t", " ")

    fun drawSingleLine(
        c: Canvas,
        text: String,
        x: Float,
        yPos: Float,
        size: Float,
        bold: Boolean = false,
        color: Int = VaultPdfPalette.TEXT_DARK,
        align: Paint.Align = Paint.Align.LEFT,
        maxWidth: Float? = null
    ) {
        textPaint.typeface = if (bold) fontBold else fontRegular
        textPaint.textSize = size
        textPaint.color = color
        textPaint.textAlign = align
        var s = cleanForPdf(text).replace("\n", " ").trim()
        if (maxWidth != null && textPaint.measureText(s) > maxWidth) {
            while (s.length > 2 && textPaint.measureText("$s...") > maxWidth) {
                s = s.dropLast(1)
            }
            s = "$s..."
        }
        c.drawText(s, x, yPos, textPaint)
    }

    /**
     * Full non-truncating multi-line wrapper. Also wraps extra-long unbroken tokens
     * (such as 18-digit account numbers, URLs, or emails) cleanly across lines so
     * NO personal or financial identifier is ever clipped or silently lost.
     */
    fun wrapLines(text: String, size: Float, bold: Boolean, maxWidth: Float): List<String> {
        val safeW = maxWidth.coerceAtLeast(28f)
        textPaint.typeface = if (bold) fontBold else fontRegular
        textPaint.textSize = size
        val result = mutableListOf<String>()
        val cleaned = cleanForPdf(text)
        if (cleaned.isBlank()) return emptyList()

        fun splitOversizedToken(token: String): List<String> {
            if (textPaint.measureText(token) <= safeW) return listOf(token)
            val chunks = mutableListOf<String>()
            var start = 0
            while (start < token.length) {
                var end = start + 1
                while (end < token.length && textPaint.measureText(token.substring(start, end + 1)) <= safeW) {
                    end++
                }
                chunks.add(token.substring(start, end))
                start = end
            }
            return chunks
        }

        for (para in cleaned.split("\n")) {
            val trimmed = para.trim()
            if (trimmed.isEmpty()) continue
            val words = trimmed.split(Regex("""\s+""")).filter { it.isNotEmpty() }
            var current = ""
            for (word in words) {
                if (textPaint.measureText(word) > safeW) {
                    if (current.isNotEmpty()) {
                        result.add(current)
                        current = ""
                    }
                    val parts = splitOversizedToken(word)
                    for (idx in 0 until parts.size - 1) result.add(parts[idx])
                    current = parts.last()
                } else {
                    val trial = if (current.isEmpty()) word else "$current $word"
                    if (textPaint.measureText(trial) <= safeW) {
                        current = trial
                    } else {
                        if (current.isNotEmpty()) result.add(current)
                        current = word
                    }
                }
            }
            if (current.isNotEmpty()) result.add(current)
        }
        return result
    }

    fun drawSectionHeader(sectionNumber: String, title: String, subtitle: String? = null) {
        val subLines = if (!subtitle.isNullOrBlank()) wrapLines(subtitle, 8.2f, false, CONTENT_W) else emptyList()
        ensureSpace(46f + subLines.size * 11f)
        val c = canvas
        recordedToc.add(PdfTocEntry(sectionNumber, title, pageNum))

        // Navy header strip with Bronze left accent
        fillPaint.color = VaultPdfPalette.NAVY_SOFT
        c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + 25f), 5f, 5f, fillPaint)
        fillPaint.color = VaultPdfPalette.BRONZE
        c.drawRoundRect(RectF(MARGIN_X, y, MARGIN_X + 4.5f, y + 25f), 2f, 2f, fillPaint)
        drawSingleLine(c, "$sectionNumber  $title", MARGIN_X + 12f, y + 16.5f, 11.2f, true, VaultPdfPalette.NAVY)
        y += 31f
        subLines.forEach { ln ->
            drawSingleLine(c, ln, MARGIN_X + 2f, y, 8.2f, false, VaultPdfPalette.TEXT_MUTED)
            y += 11f
        }
        if (subLines.isNotEmpty()) y += 4f
    }

    fun drawSubSectionTitle(title: String, countBadge: String? = null) {
        ensureSpace(24f)
        val c = canvas
        drawSingleLine(c, title, MARGIN_X + 2f, y + 11f, 9.6f, true, VaultPdfPalette.BRONZE)
        if (!countBadge.isNullOrBlank()) {
            drawSingleLine(c, countBadge, PAGE_W - MARGIN_X - 2f, y + 11f, 8f, true, VaultPdfPalette.TEXT_MUTED, Paint.Align.RIGHT)
        }
        strokePaint.color = VaultPdfPalette.BORDER
        strokePaint.strokeWidth = 0.7f
        c.drawLine(MARGIN_X, y + 15.5f, PAGE_W - MARGIN_X, y + 15.5f, strokePaint)
        y += 21f
    }

    fun drawCompactEmptySection(message: String, suggestion: String) {
        val lines = wrapLines("$message $suggestion", 8.2f, false, CONTENT_W - 22f)
        val h = lines.size * 11f + 14f
        ensureSpace(h + 8f)
        val c = canvas
        fillPaint.color = VaultPdfPalette.BG_STRIPE
        c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + h), 5f, 5f, fillPaint)
        strokePaint.color = VaultPdfPalette.BORDER
        strokePaint.strokeWidth = 0.6f
        c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + h), 5f, 5f, strokePaint)
        var ly = y + 14f
        lines.forEach { ln ->
            drawSingleLine(c, ln, MARGIN_X + 11f, ly, 8.2f, false, VaultPdfPalette.TEXT_MUTED)
            ly += 11f
        }
        y += h + 9f
    }

    fun drawCalloutBanner(
        title: String?,
        body: String,
        bgColor: Int = VaultPdfPalette.BRONZE_SOFT,
        accentColor: Int = VaultPdfPalette.BRONZE,
        textColor: Int = VaultPdfPalette.TEXT_DARK
    ) {
        val bodyLines = wrapLines(body, 8.1f, false, CONTENT_W - 22f)
        val titleOffset = if (!title.isNullOrBlank()) 14f else 0f
        val boxH = titleOffset + bodyLines.size * 11f + 14f
        ensureSpace(boxH + 8f)
        val c = canvas
        fillPaint.color = bgColor
        c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + boxH), 5f, 5f, fillPaint)
        fillPaint.color = accentColor
        c.drawRect(MARGIN_X, y, MARGIN_X + 3.5f, y + boxH, fillPaint)
        var ly = y + 14f
        if (!title.isNullOrBlank()) {
            drawSingleLine(c, title, MARGIN_X + 11f, ly, 8.4f, true, accentColor)
            ly += 13f
        }
        bodyLines.forEach { ln ->
            drawSingleLine(c, ln, MARGIN_X + 11f, ly, 8.1f, false, textColor)
            ly += 11f
        }
        y += boxH + 8f
    }

    fun drawParagraph(text: String, size: Float = 8.4f, bold: Boolean = false, color: Int = VaultPdfPalette.TEXT_DARK, indent: Float = 0f) {
        val lines = wrapLines(text, size, bold, CONTENT_W - indent)
        lines.forEach { ln ->
            ensureSpace(12f)
            drawSingleLine(canvas, ln, MARGIN_X + indent, y + 9f, size, bold, color)
            y += 11.5f
        }
        y += 3f
    }

    fun drawKpiGrid(cards: List<PdfKpiCard>, columns: Int = 3, cardHeight: Float = 54f) {
        if (cards.isEmpty()) return
        val gap = 8f
        val colW = (CONTENT_W - gap * (columns - 1)) / columns
        cards.chunked(columns).forEach { rowCards ->
            ensureSpace(cardHeight + 8f)
            val c = canvas
            rowCards.forEachIndexed { idx, card ->
                val left = MARGIN_X + idx * (colW + gap)
                val top = y
                fillPaint.color = VaultPdfPalette.BG_CARD
                c.drawRoundRect(RectF(left, top, left + colW, top + cardHeight), 6f, 6f, fillPaint)
                strokePaint.color = VaultPdfPalette.BORDER
                strokePaint.strokeWidth = 0.7f
                c.drawRoundRect(RectF(left, top, left + colW, top + cardHeight), 6f, 6f, strokePaint)
                // Subtle top accent line
                fillPaint.color = VaultPdfPalette.BRONZE
                c.drawRect(left + 8f, top, left + 30f, top + 2f, fillPaint)

                drawSingleLine(c, card.label.uppercase(), left + 8f, top + 14f, 6.9f, true, VaultPdfPalette.TEXT_MUTED, maxWidth = colW - 16f)
                val valSize = if (card.value.length > 16) 10.2f else 12.2f
                drawSingleLine(c, card.value, left + 8f, top + 32f, valSize, true, card.valueColor, maxWidth = colW - 16f)
                drawSingleLine(c, card.subtitle, left + 8f, top + 45.5f, 6.8f, false, VaultPdfPalette.TEXT_MUTED, maxWidth = colW - 16f)
            }
            y += cardHeight + 8f
        }
        y += 4f
    }

    /**
     * Structured 2-column Key-Value Detail Card for rich records (Members, Banks, Policies,
     * Properties, Loans) so EVERY stored identifier, address, and note wraps cleanly in full
     * without truncation or mid-card awkward breaks.
     */
    fun drawDetailCard(
        title: String,
        subtitleRight: String,
        fields: List<Pair<String, String>>,
        accentColor: Int = VaultPdfPalette.NAVY
    ) {
        val innerPad = 10f
        val colGap = 14f
        val colW = (CONTENT_W - innerPad * 2f - colGap) / 2f
        val labelSize = 7.2f
        val valueSize = 8.2f
        val lineH = 10.6f

        val pairs = fields.chunked(2)
        val rowLayouts = pairs.map { row ->
            val leftPair = row[0]
            val rightPair = row.getOrNull(1)
            val leftLines = wrapLines(leftPair.second.ifBlank { VaultDossierDataBuilder.NOT_PROVIDED }, valueSize, false, colW).ifEmpty { listOf(VaultDossierDataBuilder.NOT_PROVIDED) }
            val rightLines = rightPair?.let {
                wrapLines(it.second.ifBlank { VaultDossierDataBuilder.NOT_PROVIDED }, valueSize, false, colW).ifEmpty { listOf(VaultDossierDataBuilder.NOT_PROVIDED) }
            } ?: emptyList()
            val maxLines = max(leftLines.size, rightLines.size).coerceAtLeast(1)
            Triple(row, leftLines to rightLines, 10f + maxLines * lineH + 5f)
        }

        val headerH = 23f
        val totalBodyH = rowLayouts.sumOf { it.third.toDouble() }.toFloat()
        val totalCardH = headerH + totalBodyH + 8f

        // Keep entire card intact if it fits on a single page; otherwise start cleanly on next page
        if (totalCardH <= (BODY_BOTTOM - 52f) && y + totalCardH > BODY_BOTTOM) {
            startPage(true)
        } else {
            ensureSpace(headerH + 34f)
        }

        fun drawCardHeader(isContinuation: Boolean) {
            val c = canvas
            fillPaint.color = accentColor
            c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + headerH), 5f, 5f, fillPaint)
            val displayTitle = if (isContinuation) "$title (continued)" else title
            drawSingleLine(c, displayTitle, MARGIN_X + 10f, y + 15f, 9f, true, Color.WHITE, maxWidth = CONTENT_W * 0.64f)
            if (subtitleRight.isNotBlank()) {
                drawSingleLine(c, subtitleRight, PAGE_W - MARGIN_X - 10f, y + 15f, 7.6f, false, VaultPdfPalette.BRONZE_LIGHT_TEXT, Paint.Align.RIGHT, maxWidth = CONTENT_W * 0.34f)
            }
            y += headerH
        }

        drawCardHeader(isContinuation = false)

        rowLayouts.forEachIndexed { idx, (row, linesPair, rowH) ->
            if (y + rowH > BODY_BOTTOM) {
                startPage(true)
                drawCardHeader(isContinuation = true)
            }
            val c = canvas
            fillPaint.color = if (idx % 2 == 0) Color.WHITE else VaultPdfPalette.BG_STRIPE
            c.drawRect(MARGIN_X, y, PAGE_W - MARGIN_X, y + rowH, fillPaint)
            strokePaint.color = VaultPdfPalette.BORDER
            strokePaint.strokeWidth = 0.45f
            c.drawRect(MARGIN_X, y, PAGE_W - MARGIN_X, y + rowH, strokePaint)

            val leftX = MARGIN_X + innerPad
            val rightX = MARGIN_X + innerPad + colW + colGap

            // Left column
            drawSingleLine(c, row[0].first.uppercase(), leftX, y + 9.5f, labelSize, true, VaultPdfPalette.TEXT_MUTED, maxWidth = colW)
            var ly = y + 19.5f
            val leftColor = VaultPdfPalette.statusColor(row[0].second)
            linesPair.first.forEach { ln ->
                drawSingleLine(c, ln, leftX, ly, valueSize, false, leftColor)
                ly += lineH
            }

            // Right column
            val rightItem = row.getOrNull(1)
            if (rightItem != null) {
                drawSingleLine(c, rightItem.first.uppercase(), rightX, y + 9.5f, labelSize, true, VaultPdfPalette.TEXT_MUTED, maxWidth = colW)
                var ry = y + 19.5f
                val rightColor = VaultPdfPalette.statusColor(rightItem.second)
                linesPair.second.forEach { ln ->
                    drawSingleLine(c, ln, rightX, ry, valueSize, false, rightColor)
                    ry += lineH
                }
            }
            y += rowH
        }
        y += 9f
    }

    /**
     * Multi-page auto-paginating table with repeated Deep Navy header rows on page breaks,
     * alternating soft-grey rows, full non-truncating line wrapping, and semantic status colors.
     */
    fun drawTable(
        headers: List<String>,
        colWeights: List<Float>,
        rows: List<List<String>>,
        statusColIndex: Int = -1,
        emptyMessage: String = "No records added.",
        emptySuggestion: String = ""
    ) {
        if (rows.isEmpty()) {
            drawCompactEmptySection(emptyMessage, emptySuggestion)
            return
        }
        val totalWeight = colWeights.sum()
        val colWidths = colWeights.map { (it / totalWeight) * CONTENT_W }
        val colXs = mutableListOf<Float>()
        var cx = MARGIN_X
        colWidths.forEach { w -> colXs.add(cx); cx += w }

        val headerH = 21f
        val fontSize = 7.7f
        val lineH = 10.4f

        fun drawHeaderRow() {
            val c = canvas
            fillPaint.color = VaultPdfPalette.NAVY
            c.drawRect(MARGIN_X, y, PAGE_W - MARGIN_X, y + headerH, fillPaint)
            headers.forEachIndexed { idx, h ->
                drawSingleLine(c, h, colXs[idx] + 4f, y + 14f, 7.5f, true, Color.WHITE, maxWidth = colWidths[idx] - 8f)
            }
            y += headerH
        }

        ensureSpace(headerH + 28f)
        drawHeaderRow()

        rows.forEachIndexed { rIdx, row ->
            val wrappedCols = row.mapIndexed { idx, cell ->
                val w = (colWidths.getOrElse(idx) { 80f } - 8f).coerceAtLeast(28f)
                wrapLines(cell.ifBlank { VaultDossierDataBuilder.NOT_PROVIDED }, fontSize, idx == 0, w)
                    .ifEmpty { listOf(VaultDossierDataBuilder.NOT_PROVIDED) }
            }
            val maxLines = wrappedCols.maxOf { it.size }.coerceAtLeast(1)
            val rowH = maxLines * lineH + 9f
            if (y + rowH > BODY_BOTTOM) {
                startPage(true)
                drawHeaderRow()
            }
            val c = canvas
            fillPaint.color = if (rIdx % 2 == 1) VaultPdfPalette.BG_STRIPE else Color.WHITE
            c.drawRect(MARGIN_X, y, PAGE_W - MARGIN_X, y + rowH, fillPaint)
            strokePaint.color = VaultPdfPalette.BORDER
            strokePaint.strokeWidth = 0.45f
            c.drawLine(MARGIN_X, y + rowH, PAGE_W - MARGIN_X, y + rowH, strokePaint)

            wrappedCols.forEachIndexed { idx, lines ->
                var ly = y + 12f
                val cellColor = if (idx == statusColIndex) VaultPdfPalette.statusColor(row[idx]) else VaultPdfPalette.TEXT_DARK
                lines.forEach { ln ->
                    drawSingleLine(c, ln, colXs[idx] + 4f, ly, fontSize, idx == 0 || idx == statusColIndex, cellColor)
                    ly += lineH
                }
            }
            y += rowH
        }
        y += 10f
    }

    // =========================================================================
    // VECTOR FINANCIAL CHARTS (Clean, print-sharp Canvas visuals)
    // =========================================================================

    fun drawAssetsVsLiabilitiesChart(
        totalAssets: Double,
        totalLiabilities: Double,
        netPosition: Double,
        currency: String
    ) {
        val boxH = 88f
        ensureSpace(boxH + 10f)
        val c = canvas
        fillPaint.color = VaultPdfPalette.BG_CARD
        c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + boxH), 7f, 7f, fillPaint)
        strokePaint.color = VaultPdfPalette.BORDER
        strokePaint.strokeWidth = 0.7f
        c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + boxH), 7f, 7f, strokePaint)

        drawSingleLine(c, "ASSETS VS. LIABILITIES OVERVIEW", MARGIN_X + 12f, y + 16f, 8.4f, true, VaultPdfPalette.NAVY)
        val netText = "Net Recorded Position: ${VaultDossierDataBuilder.formatCurrency(netPosition, currency)}"
        drawSingleLine(
            c,
            netText,
            PAGE_W - MARGIN_X - 12f,
            y + 16f,
            8.2f,
            true,
            if (netPosition >= 0.0) VaultPdfPalette.GREEN else VaultPdfPalette.RED,
            Paint.Align.RIGHT
        )

        val maxVal = max(totalAssets, totalLiabilities).coerceAtLeast(1.0)
        val barLeft = MARGIN_X + 115f
        val barMaxW = CONTENT_W - 235f

        fun drawRow(rowY: Float, label: String, amount: Double, barColor: Int) {
            drawSingleLine(c, label, MARGIN_X + 12f, rowY + 11f, 8.2f, true, VaultPdfPalette.TEXT_DARK)
            fillPaint.color = VaultPdfPalette.NAVY_SOFT
            c.drawRoundRect(RectF(barLeft, rowY, barLeft + barMaxW, rowY + 14f), 4f, 4f, fillPaint)
            val w = if (amount > 0.0) ((amount / maxVal) * barMaxW).toFloat().coerceAtLeast(6f) else 0f
            if (w > 0f) {
                fillPaint.color = barColor
                c.drawRoundRect(RectF(barLeft, rowY, barLeft + w, rowY + 14f), 4f, 4f, fillPaint)
            }
            drawSingleLine(
                c,
                VaultDossierDataBuilder.formatCurrency(amount, currency),
                PAGE_W - MARGIN_X - 12f,
                rowY + 11f,
                8.2f,
                true,
                barColor,
                Paint.Align.RIGHT
            )
        }

        drawRow(y + 28f, "Recorded Assets", totalAssets, VaultPdfPalette.NAVY)
        drawRow(y + 50f, "Total Liabilities", totalLiabilities, VaultPdfPalette.RED)
        drawSingleLine(
            c,
            "Note: Excludes insurance sum assured. Includes only recorded Vault assets and liabilities.",
            MARGIN_X + 12f,
            y + 78f,
            7.2f,
            false,
            VaultPdfPalette.TEXT_MUTED
        )
        y += boxH + 10f
    }

    fun drawHorizontalBarChart(
        title: String,
        subtitle: String,
        slices: List<ChartSlice>,
        showPercentOfTotal: Boolean = true
    ) {
        if (slices.isEmpty()) return
        val rowH = 19f
        val boxH = 38f + slices.size * rowH + 8f
        ensureSpace(boxH + 10f)
        val c = canvas
        fillPaint.color = VaultPdfPalette.BG_CARD
        c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + boxH), 7f, 7f, fillPaint)
        strokePaint.color = VaultPdfPalette.BORDER
        strokePaint.strokeWidth = 0.7f
        c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + boxH), 7f, 7f, strokePaint)

        drawSingleLine(c, title.uppercase(), MARGIN_X + 12f, y + 16f, 8.3f, true, VaultPdfPalette.NAVY)
        drawSingleLine(c, subtitle, MARGIN_X + 12f, y + 27f, 7.2f, false, VaultPdfPalette.TEXT_MUTED, maxWidth = CONTENT_W - 24f)

        val total = slices.sumOf { it.value }.coerceAtLeast(1.0)
        val maxSlice = slices.maxOf { it.value }.coerceAtLeast(1.0)
        val labelW = 148f
        val valColW = 118f
        val barLeft = MARGIN_X + 12f + labelW
        val barMaxW = (CONTENT_W - 24f - labelW - valColW).coerceAtLeast(80f)

        var ry = y + 36f
        slices.forEach { sl ->
            val barColor = try { Color.parseColor(sl.colorHex) } catch (_: Exception) { VaultPdfPalette.NAVY }
            drawSingleLine(c, sl.label, MARGIN_X + 12f, ry + 10f, 7.8f, false, VaultPdfPalette.TEXT_DARK, maxWidth = labelW - 6f)
            fillPaint.color = VaultPdfPalette.NAVY_SOFT
            c.drawRoundRect(RectF(barLeft, ry + 1f, barLeft + barMaxW, ry + 12f), 3.5f, 3.5f, fillPaint)
            val ratio = (sl.value / maxSlice).toFloat().coerceIn(0f, 1f)
            val fillW = (ratio * barMaxW).coerceAtLeast(5f)
            fillPaint.color = barColor
            c.drawRoundRect(RectF(barLeft, ry + 1f, barLeft + fillW, ry + 12f), 3.5f, 3.5f, fillPaint)

            val rightText = if (showPercentOfTotal) {
                val pct = ((sl.value / total) * 100.0).roundToInt()
                "${sl.valueFormatted} ($pct%)"
            } else sl.valueFormatted
            drawSingleLine(c, rightText, PAGE_W - MARGIN_X - 12f, ry + 10f, 7.6f, true, VaultPdfPalette.NAVY, Paint.Align.RIGHT, maxWidth = valColW)
            ry += rowH
        }
        y += boxH + 10f
    }

    fun drawReadinessGaugeCard(readiness: FamilyReadinessAssessment) {
        val boxH = 112f
        ensureSpace(boxH + 10f)
        val c = canvas
        fillPaint.color = VaultPdfPalette.BG_CARD
        c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + boxH), 8f, 8f, fillPaint)
        strokePaint.color = VaultPdfPalette.BORDER
        strokePaint.strokeWidth = 0.8f
        c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + boxH), 8f, 8f, strokePaint)

        val scoreColor = VaultPdfPalette.classificationColor(readiness.classification)
        // Vector circular arc gauge on left
        val cx = MARGIN_X + 54f
        val cy = y + 56f
        val radius = 34f
        val arcRect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        strokePaint.color = VaultPdfPalette.NAVY_SOFT
        strokePaint.strokeWidth = 8.5f
        strokePaint.strokeCap = Paint.Cap.ROUND
        c.drawArc(arcRect, -90f, 360f, false, strokePaint)

        strokePaint.color = scoreColor
        val sweep = (readiness.overallScore.coerceIn(0, 100) / 100f) * 360f
        if (sweep > 0f) {
            c.drawArc(arcRect, -90f, sweep, false, strokePaint)
        }
        drawSingleLine(c, "${readiness.overallScore}", cx, cy + 5f, 18f, true, scoreColor, Paint.Align.CENTER)
        drawSingleLine(c, "/ 100", cx, cy + 17f, 7.5f, false, VaultPdfPalette.TEXT_MUTED, Paint.Align.CENTER)

        val textLeft = MARGIN_X + 106f
        drawSingleLine(c, "FAMILY FINANCIAL READINESS SCORE", textLeft, y + 22f, 7.8f, true, VaultPdfPalette.BRONZE)
        drawSingleLine(c, readiness.classification.label, textLeft, y + 40f, 14f, true, scoreColor)
        drawSingleLine(
            c,
            "Completed Checks: ${readiness.completedChecks}  |  Pending: ${readiness.pendingChecks}  |  Critical Warnings: ${readiness.criticalIssuesCount}  |  Outdated: ${readiness.outdatedRecordsCount}",
            textLeft,
            y + 57f,
            8f,
            false,
            VaultPdfPalette.TEXT_DARK,
            maxWidth = CONTENT_W - 116f
        )
        val noteLines = wrapLines(
            "Measures record completeness and family preparedness only — not creditworthiness, wealth, or financial adequacy. A 100/100 score indicates complete documentation, not guaranteed financial security.",
            7.4f,
            false,
            CONTENT_W - 116f
        )
        var ny = y + 73f
        noteLines.forEach { ln ->
            drawSingleLine(c, ln, textLeft, ny, 7.4f, false, VaultPdfPalette.TEXT_MUTED)
            ny += 10f
        }
        y += boxH + 10f
    }
}
