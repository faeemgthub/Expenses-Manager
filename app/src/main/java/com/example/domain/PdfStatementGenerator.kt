package com.example.domain

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.TransactionEntity
import com.example.ui.ExpenseUiState
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object PdfStatementGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private val BRAND_COPPER = Color.parseColor("#1A73E8")
    private val BRAND_GOLD = Color.parseColor("#8AB4F8")
    private val GREEN = Color.parseColor("#16A34A")
    private val RED = Color.parseColor("#DC2626")
    private val TEXT_DARK = Color.parseColor("#111827")
    private val TEXT_MUTED = Color.parseColor("#6B7280")
    private val BG_STRIP = Color.parseColor("#F5F5F6")
    private val BG_HEADER = Color.parseColor("#EFEFEF")
    private val BORDER = Color.parseColor("#E5E7EB")
    private val RULE_DARK = Color.parseColor("#1F2937")
    private val SLATE = Color.parseColor("#64748B")

    fun generatePdfFile(context: Context, state: ExpenseUiState, year: Int, month: Int): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "Report-${MoneyUtils.yearMonthKey(year, month)}.pdf")
        val doc = buildPdfDocument(context, state, year, month)
        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()
        return file
    }

    fun writePdfToStream(context: Context, state: ExpenseUiState, year: Int, month: Int, output: FileOutputStream) {
        val doc = buildPdfDocument(context, state, year, month)
        doc.writeTo(output)
        doc.close()
    }

    fun printStatement(context: Context, state: ExpenseUiState, year: Int, month: Int) {
        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val jobName = "Report-${MoneyUtils.yearMonthKey(year, month)}"
        val file = generatePdfFile(context, state, year, month)
        pm.print(jobName, object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                try {
                    file.inputStream().use { input ->
                        FileOutputStream(destination!!.fileDescriptor).use { out ->
                            input.copyTo(out)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                }
            }
        }, null)
    }

    private fun buildPdfDocument(context: Context, state: ExpenseUiState, year: Int, month: Int): PdfDocument {
        val doc = PdfDocument()
        val gsBase = try {
            ResourcesCompat.getFont(context, R.font.google_sans_flex)
        } catch (_: Exception) {
            null
        } ?: Typeface.DEFAULT
        val gsRegular = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(gsBase, 500, false)
        } else {
            Typeface.create(gsBase, Typeface.NORMAL)
        }
        val gsBold = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(gsBase, 800, false)
        } else {
            Typeface.create(gsBase, Typeface.BOLD)
        }
        val key = MoneyUtils.yearMonthKey(year, month)
        val (prevY, prevM) = MoneyUtils.prevYearMonth(year, month)
        val prevKey = MoneyUtils.yearMonthKey(prevY, prevM)
        val monthLabel = MoneyUtils.monthLongLabel(year, month)
        val genDate = MoneyUtils.formatTimestampDmyTime(System.currentTimeMillis())
        val currencyCode = MoneyUtils.currencyCode(state.currency)

        val items = state.transactions
            .filter { it.date.startsWith(key) }
            .sortedWith(compareBy<TransactionEntity> { it.date }.thenBy { it.id })
        val prevItems = state.transactions.filter { it.date.startsWith(prevKey) }

        val inc = items.filter { it.isIncome }.sumOf { it.amount }
        val exp = items.filter { MoneyUtils.isOperatingExpense(it) }.sumOf { it.amount }
        val net = inc - exp
        val prevInc = prevItems.filter { it.isIncome }.sumOf { it.amount }
        val prevExp = prevItems.filter { MoneyUtils.isOperatingExpense(it) }.sumOf { it.amount }
        val incDelta = MoneyUtils.pctChange(inc, prevInc)
        val expDelta = MoneyUtils.pctChange(exp, prevExp)
        val savingsRate = if (inc > 0) (net / inc * 100.0) else null

        data class CatRow(val name: String, val entries: Int, val amount: Double, val share: Double, val perEntry: Double, val colorInt: Int)
        val expCats = items.filter { MoneyUtils.isOperatingExpense(it) }.groupBy { it.category }.map { (catName, list) ->
            val sum = list.sumOf { it.amount }
            val col = try { Color.parseColor(state.categoryInfo(catName).colorHex) } catch (_: Exception) { SLATE }
            CatRow(catName, list.size, sum, if (exp > 0) sum / exp * 100.0 else 0.0, sum / list.size, col)
        }.sortedByDescending { it.amount }

        val incCats = items.filter { it.isIncome }.groupBy { it.note.ifBlank { "Income" } }.map { (lbl, list) ->
            val sum = list.sumOf { it.amount }
            CatRow(lbl, list.size, sum, if (inc > 0) sum / inc * 100.0 else 0.0, sum / list.size, Color.parseColor("#EC4899"))
        }.sortedByDescending { it.amount }

        fun fmt(n: Double) = MoneyUtils.formatMoney(n, state.currency)

        val paintFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val paintStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val paintText = Paint(Paint.ANTI_ALIAS_FLAG)

        fun drawText(
            c: Canvas,
            text: String,
            x: Float,
            y: Float,
            size: Float,
            bold: Boolean = false,
            color: Int = TEXT_DARK,
            align: Paint.Align = Paint.Align.LEFT,
            maxWidth: Float? = null
        ) {
            paintText.textSize = size
            paintText.typeface = if (bold) gsBold else gsRegular
            paintText.color = color
            paintText.textAlign = align
            var str = text
            if (maxWidth != null && paintText.measureText(str) > maxWidth) {
                while (str.length > 1 && paintText.measureText("$str..") > maxWidth) {
                    str = str.dropLast(1)
                }
                str = "$str.."
            }
            c.drawText(str, x, y, paintText)
        }

        fun drawExecutiveHeader(c: Canvas, reportTitle: String) {
            // Warm wallet emblem + App Title on left
            paintFill.color = BRAND_COPPER
            c.drawRoundRect(RectF(28f, 24f, 54f, 50f), 7f, 7f, paintFill)
            paintFill.color = BRAND_GOLD
            c.drawRoundRect(RectF(33f, 34f, 52f, 46f), 4f, 4f, paintFill)
            drawText(c, "Expense Manager", 62f, 43f, 15f, true, TEXT_DARK)

            // Report title & month on right
            drawText(c, reportTitle, 567f, 37f, 18f, true, TEXT_DARK, Paint.Align.RIGHT)
            drawText(c, monthLabel, 567f, 52f, 10f, false, TEXT_MUTED, Paint.Align.RIGHT)

            // Crisp dark rule
            paintStroke.color = RULE_DARK
            paintStroke.strokeWidth = 1.1f
            c.drawLine(28f, 64f, 567f, 64f, paintStroke)

            // Meta strip: Transactions | Currency | Generated on
            drawText(c, "Transactions", 28f, 82f, 8f, false, TEXT_MUTED)
            drawText(c, items.size.toString(), 28f, 95f, 10f, true, TEXT_DARK)

            drawText(c, "Currency", 220f, 82f, 8f, false, TEXT_MUTED)
            drawText(c, currencyCode, 220f, 95f, 10f, true, TEXT_DARK)

            drawText(c, "Generated on", 405f, 82f, 8f, false, TEXT_MUTED)
            drawText(c, genDate, 405f, 95f, 10f, true, TEXT_DARK)

            // Soft KPI Strip
            paintFill.color = BG_STRIP
            c.drawRoundRect(RectF(28f, 110f, 567f, 174f), 10f, 10f, paintFill)

            val colW = (539f) / 4f
            // Income
            drawText(c, "Income", 40f, 128f, 8.5f, false, TEXT_MUTED)
            drawText(c, fmt(inc), 40f, 146f, 13f, true, GREEN, maxWidth = colW - 14f)
            if (incDelta != null) {
                val sign = if (incDelta >= 0) "+" else ""
                drawText(c, String.format(Locale.US, "%s%.1f%% vs previous period", sign, incDelta), 40f, 162f, 7.5f, false, TEXT_MUTED, maxWidth = colW - 10f)
            }
            // Expense
            val x2 = 40f + colW
            drawText(c, "Expense", x2, 128f, 8.5f, false, TEXT_MUTED)
            drawText(c, fmt(exp), x2, 146f, 13f, true, RED, maxWidth = colW - 14f)
            if (expDelta != null) {
                val sign = if (expDelta >= 0) "+" else ""
                drawText(c, String.format(Locale.US, "%s%.1f%% vs previous period", sign, expDelta), x2, 162f, 7.5f, false, TEXT_MUTED, maxWidth = colW - 10f)
            }
            // Net
            val x3 = 40f + colW * 2f
            drawText(c, "Net", x3, 128f, 8.5f, false, TEXT_MUTED)
            drawText(c, fmt(net), x3, 146f, 13f, true, if (net >= 0) GREEN else RED, maxWidth = colW - 14f)
            // Savings Rate
            val x4 = 40f + colW * 3f
            drawText(c, "Savings Rate", x4, 128f, 8.5f, false, TEXT_MUTED)
            drawText(
                c,
                if (savingsRate != null) String.format(Locale.US, "%.1f%%", savingsRate) else "n/a",
                x4,
                146f,
                13f,
                true,
                TEXT_DARK
            )
        }

        fun drawFooter(c: Canvas, pageNum: Int) {
            paintStroke.color = BORDER
            paintStroke.strokeWidth = 0.6f
            c.drawLine(28f, 816f, 567f, 816f, paintStroke)
            drawText(c, "Generated offline by Expense Manager · 100% Private Local Data", 28f, 829f, 7.5f, false, TEXT_MUTED)
            drawText(c, "Page $pageNum", 567f, 829f, 7.5f, false, TEXT_MUTED, Paint.Align.RIGHT)
        }

        // ==================== PAGE 1: MONTH SUMMARY (Screenshot 5) ====================
        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
        var c = page.canvas
        drawExecutiveHeader(c, "Month Summary")

        var y = 200f
        fun drawCategoryTable(title: String, rows: List<CatRow>, grandTotal: Double) {
            drawText(c, title, 28f, y, 11.5f, true, TEXT_DARK)
            drawText(c, fmt(grandTotal), 567f, y, 9.5f, false, TEXT_MUTED, Paint.Align.RIGHT)
            y += 10f
            paintFill.color = BG_HEADER
            c.drawRect(28f, y, 567f, y + 18f, paintFill)
            drawText(c, "Category", 34f, y + 12f, 8.5f, true, TEXT_DARK)
            drawText(c, "Entries", 280f, y + 12f, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
            drawText(c, "Amount", 390f, y + 12f, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
            drawText(c, "Share", 465f, y + 12f, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
            drawText(c, "Per entry", 561f, y + 12f, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
            y += 18f

            if (rows.isEmpty()) {
                drawText(c, "No entries this month", 34f, y + 15f, 8.5f, false, TEXT_MUTED)
                y += 24f
            } else {
                rows.take(10).forEach { r ->
                    y += 18f
                    paintFill.color = r.colorInt
                    c.drawCircle(38f, y - 3f, 3.2f, paintFill)
                    drawText(c, r.name, 48f, y, 8.5f, false, TEXT_DARK, maxWidth = 180f)
                    drawText(c, r.entries.toString(), 280f, y, 8.5f, false, TEXT_DARK, Paint.Align.RIGHT)
                    drawText(c, fmt(r.amount), 390f, y, 8.5f, false, TEXT_DARK, Paint.Align.RIGHT)
                    drawText(c, String.format(Locale.US, "%.1f%%", r.share), 465f, y, 8.5f, false, TEXT_DARK, Paint.Align.RIGHT)
                    drawText(c, fmt(r.perEntry), 561f, y, 8.5f, false, TEXT_DARK, Paint.Align.RIGHT)
                    paintStroke.color = BORDER
                    paintStroke.strokeWidth = 0.5f
                    c.drawLine(28f, y + 5f, 567f, y + 5f, paintStroke)
                }
                // Total row
                val totalEntries = rows.sumOf { it.entries }
                val avgAll = if (totalEntries > 0) grandTotal / totalEntries else 0.0
                paintFill.color = BG_STRIP
                c.drawRect(28f, y + 6f, 567f, y + 24f, paintFill)
                y += 19f
                drawText(c, "Total", 34f, y, 8.5f, true, TEXT_DARK)
                drawText(c, totalEntries.toString(), 280f, y, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
                drawText(c, fmt(grandTotal), 390f, y, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
                drawText(c, "100.0%", 465f, y, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
                drawText(c, fmt(avgAll), 561f, y, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
                y += 26f
            }
        }

        drawCategoryTable("Expense Categories", expCats, exp)
        drawCategoryTable("Income Categories", incCats, inc)

        // Transactions preview on Page 1 if room remains
        if (y < 690f) {
            drawText(c, "Transactions", 28f, y, 11.5f, true, TEXT_DARK)
            drawText(c, items.size.toString(), 567f, y, 9.5f, false, TEXT_MUTED, Paint.Align.RIGHT)
            y += 10f
            paintFill.color = BG_HEADER
            c.drawRect(28f, y, 567f, y + 18f, paintFill)
            drawText(c, "Date", 34f, y + 12f, 8.5f, true, TEXT_DARK)
            drawText(c, "Description", 104f, y + 12f, 8.5f, true, TEXT_DARK)
            drawText(c, "Category", 268f, y + 12f, 8.5f, true, TEXT_DARK)
            drawText(c, "Account", 374f, y + 12f, 8.5f, true, TEXT_DARK)
            drawText(c, "Amount", 561f, y + 12f, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
            y += 18f

            items.take(((795f - y) / 18f).toInt().coerceAtLeast(0)).forEach { tx ->
                y += 16f
                drawText(c, MoneyUtils.formatDisplayDate(tx.date), 34f, y, 8f, false, TEXT_DARK)
                drawText(c, tx.note.ifBlank { tx.category }, 104f, y, 8f, false, TEXT_DARK, maxWidth = 156f)
                drawText(c, tx.category, 268f, y, 8f, false, TEXT_DARK, maxWidth = 98f)
                drawText(c, state.paymentModeName(tx.paymentMode).ifBlank { "-" }, 374f, y, 8f, false, TEXT_DARK, maxWidth = 100f)
                drawText(
                    c,
                    (if (tx.isIncome) "+" else "-") + fmt(tx.amount),
                    561f,
                    y,
                    8f,
                    true,
                    if (tx.isIncome) GREEN else RED,
                    Paint.Align.RIGHT
                )
                paintStroke.color = BORDER
                paintStroke.strokeWidth = 0.4f
                c.drawLine(28f, y + 4f, 567f, y + 4f, paintStroke)
            }
        }

        drawFooter(c, pageNum)
        doc.finishPage(page)

        // ==================== PAGE 2: CASH FLOW ANALYSIS (Screenshot 3) ====================
        pageNum++
        page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
        c = page.canvas
        drawExecutiveHeader(c, "Cash Flow Analysis")

        var y2 = 200f
        drawText(c, "Cash Flow Insights", 28f, y2, 11.5f, true, TEXT_DARK)
        y2 += 18f
        if (inc > 0) {
            val keptPct = (net / inc * 100.0)
            val spentPct = (exp / inc * 100.0)
            val line1 = if (keptPct >= 0) String.format(Locale.US, "You kept %.1f%% of what came in.", keptPct)
            else String.format(Locale.US, "Spending exceeded income by %.1f%% this month.", abs(keptPct))
            val line2 = if (keptPct >= 0) String.format(Locale.US, "Spending took %.1f%% of income, leaving room to save.", spentPct)
            else String.format(Locale.US, "Total outflow was %s against %s income.", fmt(exp), fmt(inc))
            drawText(c, line1, 28f, y2, 9f, false, TEXT_MUTED)
            y2 += 15f
            drawText(c, line2, 28f, y2, 9f, false, TEXT_MUTED)
        } else {
            drawText(c, "No income entries recorded for $monthLabel. Total expenses: ${fmt(exp)}.", 28f, y2, 9f, false, TEXT_MUTED)
        }

        // Monthly Cash Flow (last 6 months with activity or current month)
        y2 += 30f
        drawText(c, "Monthly Cash Flow", 28f, y2, 11.5f, true, TEXT_DARK)
        y2 += 10f
        paintFill.color = BG_HEADER
        c.drawRect(28f, y2, 567f, y2 + 18f, paintFill)
        drawText(c, "Month", 34f, y2 + 12f, 8.5f, true, TEXT_DARK)
        drawText(c, "Entries", 230f, y2 + 12f, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
        drawText(c, "Income", 345f, y2 + 12f, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
        drawText(c, "Expense", 455f, y2 + 12f, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
        drawText(c, "Net", 561f, y2 + 12f, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
        y2 += 18f

        var totEntries = 0
        var totInc6 = 0.0
        var totExp6 = 0.0
        for (offset in 5 downTo 0) {
            val cal = Calendar.getInstance().apply {
                set(year, month, 1)
                add(Calendar.MONTH, -offset)
            }
            val cy = cal.get(Calendar.YEAR)
            val cm = cal.get(Calendar.MONTH)
            val mk = MoneyUtils.yearMonthKey(cy, cm)
            val mList = state.transactions.filter { it.date.startsWith(mk) }
            if (mList.isEmpty() && offset != 0) continue
            val mInc = mList.filter { it.isIncome }.sumOf { it.amount }
            val mExp = mList.filter { MoneyUtils.isOperatingExpense(it) }.sumOf { it.amount }
            val mNet = mInc - mExp
            totEntries += mList.size
            totInc6 += mInc
            totExp6 += mExp
            y2 += 17f
            drawText(c, MoneyUtils.monthLongLabel(cy, cm), 34f, y2, 8.5f, false, TEXT_DARK)
            drawText(c, mList.size.toString(), 230f, y2, 8.5f, false, TEXT_DARK, Paint.Align.RIGHT)
            drawText(c, fmt(mInc), 345f, y2, 8.5f, false, GREEN, Paint.Align.RIGHT)
            drawText(c, fmt(mExp), 455f, y2, 8.5f, false, RED, Paint.Align.RIGHT)
            drawText(c, fmt(mNet), 561f, y2, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
            paintStroke.color = BORDER
            paintStroke.strokeWidth = 0.4f
            c.drawLine(28f, y2 + 5f, 567f, y2 + 5f, paintStroke)
        }
        paintFill.color = BG_STRIP
        c.drawRect(28f, y2 + 6f, 567f, y2 + 24f, paintFill)
        y2 += 19f
        drawText(c, "Total", 34f, y2, 8.5f, true, TEXT_DARK)
        drawText(c, totEntries.toString(), 230f, y2, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
        drawText(c, fmt(totInc6), 345f, y2, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
        drawText(c, fmt(totExp6), 455f, y2, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
        drawText(c, fmt(totInc6 - totExp6), 561f, y2, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)

        // Largest transactions
        y2 += 34f
        drawText(c, "Largest transactions", 28f, y2, 11.5f, true, TEXT_DARK)
        y2 += 10f
        paintFill.color = BG_HEADER
        c.drawRect(28f, y2, 567f, y2 + 18f, paintFill)
        drawText(c, "Date", 34f, y2 + 12f, 8.5f, true, TEXT_DARK)
        drawText(c, "Description", 104f, y2 + 12f, 8.5f, true, TEXT_DARK)
        drawText(c, "Category", 268f, y2 + 12f, 8.5f, true, TEXT_DARK)
        drawText(c, "Account", 374f, y2 + 12f, 8.5f, true, TEXT_DARK)
        drawText(c, "Amount", 561f, y2 + 12f, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
        y2 += 18f

        val largest = items.sortedByDescending { it.amount }.take(12)
        if (largest.isEmpty()) {
            drawText(c, "No transactions this month", 34f, y2 + 16f, 8.5f, false, TEXT_MUTED)
        } else {
            largest.forEach { tx ->
                if (y2 > 790f) return@forEach
                y2 += 17f
                drawText(c, MoneyUtils.formatDisplayDate(tx.date), 34f, y2, 8f, false, TEXT_DARK)
                drawText(c, tx.note.ifBlank { tx.category }, 104f, y2, 8f, false, TEXT_DARK, maxWidth = 156f)
                drawText(c, tx.category, 268f, y2, 8f, false, TEXT_DARK, maxWidth = 98f)
                drawText(c, state.paymentModeName(tx.paymentMode).ifBlank { "-" }, 374f, y2, 8f, false, TEXT_DARK, maxWidth = 100f)
                drawText(
                    c,
                    (if (tx.isIncome) "+" else "-") + fmt(tx.amount),
                    561f,
                    y2,
                    8f,
                    true,
                    if (tx.isIncome) GREEN else RED,
                    Paint.Align.RIGHT
                )
                paintStroke.color = BORDER
                paintStroke.strokeWidth = 0.4f
                c.drawLine(28f, y2 + 5f, 567f, y2 + 5f, paintStroke)
            }
        }

        drawFooter(c, pageNum)
        doc.finishPage(page)
        return doc
    }
}
