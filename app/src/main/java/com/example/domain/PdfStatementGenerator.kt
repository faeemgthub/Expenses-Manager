package com.example.domain

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.example.ui.ExpenseUiState
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

object PdfStatementGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private val TEAL = Color.parseColor("#0F766E")
    private val LIGHT_TEAL = Color.parseColor("#CCFBF1")
    private val MINT = Color.parseColor("#5EEAD4")
    private val GREEN = Color.parseColor("#16A34A")
    private val RED = Color.parseColor("#EF4444")
    private val PURPLE = Color.parseColor("#7C3AED")
    private val SLATE = Color.parseColor("#94A3B8")
    private val TEXT_DARK = Color.parseColor("#111827")
    private val TEXT_MUTED = Color.parseColor("#6B7280")
    private val BG_LIGHT = Color.parseColor("#F8FAFC")
    private val BORDER = Color.parseColor("#E5E7EB")

    fun generatePdfFile(context: Context, state: ExpenseUiState, year: Int, month: Int): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "Statement-${MoneyUtils.yearMonthKey(year, month)}.pdf")
        val doc = buildPdfDocument(state, year, month)
        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()
        return file
    }

    fun writePdfToStream(state: ExpenseUiState, year: Int, month: Int, output: FileOutputStream) {
        val doc = buildPdfDocument(state, year, month)
        doc.writeTo(output)
        doc.close()
    }

    fun printStatement(context: Context, state: ExpenseUiState, year: Int, month: Int) {
        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val jobName = "Statement-${MoneyUtils.yearMonthKey(year, month)}"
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

    private fun buildPdfDocument(state: ExpenseUiState, year: Int, month: Int): PdfDocument {
        val doc = PdfDocument()
        val key = MoneyUtils.yearMonthKey(year, month)
        val daysInMonth = MoneyUtils.daysInMonth(year, month)
        val monthLabel = MoneyUtils.monthLongLabel(year, month)
        val monthShort = MoneyUtils.monthShortLabel(year, month)
        val genDate = SimpleDateFormat("d MMM yyyy", Locale.US).format(Date())
        val items = state.transactions
            .filter { it.date.startsWith(key) }
            .sortedWith(compareBy<com.example.data.TransactionEntity> { it.date }.thenBy { it.id })

        var inc = 0.0
        var exp = 0.0
        var incCount = 0
        val byCat = mutableMapOf<String, Double>()
        val cntCat = mutableMapOf<String, Int>()
        val daily = DoubleArray(daysInMonth + 1)

        for (tx in items) {
            if (tx.isIncome) {
                inc += tx.amount
                incCount++
            } else {
                exp += tx.amount
                byCat[tx.category] = (byCat[tx.category] ?: 0.0) + tx.amount
                cntCat[tx.category] = (cntCat[tx.category] ?: 0) + 1
                val d = tx.date.takeLast(2).toIntOrNull()
                if (d != null && d in 1..daysInMonth) daily[d] += tx.amount
            }
        }

        val net = inc - exp
        val savingsRate = if (inc > 0) (net / inc * 100.0) else null
        val sortedCats = byCat.entries.sortedByDescending { it.value }
        val budget = state.prefs.monthlyBudget
        val budgetLeft = budget - exp
        val budgetPct = if (budget > 0) min(100.0, exp / budget * 100.0) else 0.0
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
            paintText.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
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

        fun drawFooter(c: Canvas, pageNum: Int) {
            paintStroke.color = BORDER
            paintStroke.strokeWidth = 0.6f
            c.drawLine(28f, 818f, 567f, 818f, paintStroke)
            drawText(c, "Generated offline by Expense Manager · 100% Private Local Data", 28f, 830f, 7f, false, Color.parseColor("#9CA3AF"))
            drawText(c, "Page $pageNum", 567f, 830f, 7f, false, Color.parseColor("#9CA3AF"), Paint.Align.RIGHT)
        }

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
        var c = page.canvas

        // Header banner
        paintFill.color = TEAL
        c.drawRect(0f, 0f, PAGE_W.toFloat(), 84f, paintFill)
        drawText(c, "Monthly Financial Statement", 28f, 36f, 19f, true, Color.WHITE)
        drawText(c, monthLabel, 28f, 58f, 12f, false, LIGHT_TEAL)
        drawText(c, "Generated $genDate", 567f, 36f, 8f, false, LIGHT_TEAL, Paint.Align.RIGHT)
        drawText(c, "Currency ${state.currency}", 567f, 50f, 8f, false, LIGHT_TEAL, Paint.Align.RIGHT)

        // 4 KPI Cards
        val kpis = listOf(
            Triple("TOTAL INCOME", fmt(inc), "$incCount credits" to GREEN),
            Triple("TOTAL EXPENSES", fmt(exp), "${items.size - incCount} transactions" to RED),
            Triple("NET SAVINGS", fmt(net), (if (savingsRate == null) "Savings rate n/a" else String.format(Locale.US, "Savings rate %.1f%%", savingsRate)) to TEAL),
            Triple(
                "BUDGET STATUS",
                if (budget > 0) "${fmt(exp)} / ${fmt(budget)}" else "Not set",
                (if (budget > 0) (if (budgetLeft >= 0) "${fmt(budgetLeft)} remaining" else "${fmt(-budgetLeft)} over") else "No monthly budget") to PURPLE
            )
        )
        val bw = (595f - 56f - 24f) / 4f
        kpis.forEachIndexed { idx, (label, value, subPair) ->
            val (sub, color) = subPair
            val x = 28f + idx * (bw + 8f)
            paintFill.color = BG_LIGHT
            c.drawRoundRect(RectF(x, 98f, x + bw, 160f), 6f, 6f, paintFill)
            paintFill.color = color
            c.drawRect(x, 98f, x + bw, 101f, paintFill)
            drawText(c, label, x + 8f, 114f, 6.5f, false, TEXT_MUTED)
            drawText(c, value, x + 8f, 132f, 11f, true, color, maxWidth = bw - 16f)
            drawText(c, sub, x + 8f, 146f, 7f, false, TEXT_MUTED, maxWidth = bw - 16f)
            if (idx == 3 && budget > 0) {
                paintFill.color = BORDER
                c.drawRect(x + 8f, 152f, x + bw - 8f, 156f, paintFill)
                paintFill.color = if (budgetLeft < 0) RED else PURPLE
                c.drawRect(x + 8f, 152f, x + 8f + (bw - 16f) * (budgetPct.toFloat() / 100f), 156f, paintFill)
            }
        }

        // Left: Category Donut & Table
        drawText(c, "SPENDING BY CATEGORY", 28f, 190f, 8f, true, TEAL)
        val cx = 80f
        val cy = 248f
        if (exp > 0) {
            val oval = RectF(cx - 39f, cy - 39f, cx + 39f, cy + 39f)
            paintStroke.strokeWidth = 22f
            var startA = -90f
            sortedCats.forEach { (catName, amt) ->
                val sweep = (amt / exp * 360.0).toFloat()
                paintStroke.color = try { Color.parseColor(state.categoryInfo(catName).colorHex) } catch (_: Exception) { SLATE }
                c.drawArc(oval, startA, sweep, false, paintStroke)
                startA += sweep
            }
            drawText(c, "Spent", cx, cy - 2f, 6.5f, false, TEXT_MUTED, Paint.Align.CENTER)
            drawText(c, fmt(exp), cx, cy + 9f, 8f, true, TEXT_DARK, Paint.Align.CENTER)
        } else {
            drawText(c, "No expenses", cx, cy, 8f, false, TEXT_MUTED, Paint.Align.CENTER)
        }

        drawText(c, "Top category", 150f, 230f, 7f, false, TEXT_MUTED)
        val topCat = sortedCats.firstOrNull()
        drawText(c, topCat?.key ?: "-", 150f, 243f, 11f, true, TEXT_DARK, maxWidth = 140f)
        if (topCat != null && exp > 0) {
            drawText(c, String.format(Locale.US, "%.1f%% of spend", topCat.value / exp * 100.0), 150f, 257f, 8f, false, TEXT_MUTED)
        }
        drawText(c, "Categories used", 150f, 280f, 7f, false, TEXT_MUTED)
        drawText(c, sortedCats.size.toString(), 150f, 293f, 11f, true, TEXT_DARK)

        drawText(c, "CATEGORY", 28f, 326f, 6.5f, true, TEXT_MUTED)
        drawText(c, "TXNS", 168f, 326f, 6.5f, true, TEXT_MUTED, Paint.Align.RIGHT)
        drawText(c, "AMOUNT", 226f, 326f, 6.5f, true, TEXT_MUTED, Paint.Align.RIGHT)
        drawText(c, "SHARE", 258f, 326f, 6.5f, true, TEXT_MUTED, Paint.Align.RIGHT)
        drawText(c, "LIMIT", 293f, 326f, 6.5f, true, TEXT_MUTED, Paint.Align.RIGHT)
        paintStroke.color = Color.parseColor("#D1D5DB")
        paintStroke.strokeWidth = 0.6f
        c.drawLine(28f, 331f, 293f, 331f, paintStroke)

        var yy = 345f
        if (sortedCats.isEmpty()) {
            drawText(c, "No expenses this month", 28f, yy, 8f, false, TEXT_MUTED)
            yy += 14f
        } else {
            sortedCats.forEach { (catName, amt) ->
                val cat = state.categoryInfo(catName)
                paintFill.color = try { Color.parseColor(cat.colorHex) } catch (_: Exception) { SLATE }
                c.drawRect(28f, yy - 6f, 34f, yy, paintFill)
                drawText(c, catName, 38f, yy, 8f, false, TEXT_DARK, maxWidth = 100f)
                drawText(c, (cntCat[catName] ?: 0).toString(), 168f, yy, 8f, false, TEXT_DARK, Paint.Align.RIGHT)
                drawText(c, fmt(amt), 226f, yy, 8f, false, TEXT_DARK, Paint.Align.RIGHT)
                drawText(c, String.format(Locale.US, "%.1f%%", amt / exp * 100.0), 258f, yy, 8f, false, TEXT_DARK, Paint.Align.RIGHT)
                val lim = cat.budgetLimit
                val limTxt = if (lim > 0) (if (amt > lim) "Over ${fmt(amt - lim)}" else "${fmt(lim - amt)} left") else "-"
                drawText(c, limTxt, 293f, yy, 7f, false, if (lim > 0 && amt > lim) RED else TEXT_MUTED, Paint.Align.RIGHT)
                yy += 14f
            }
        }

        // Right: Daily Spending Trend & Top 5
        drawText(c, "DAILY SPENDING TREND", 302f, 190f, 8f, true, TEAL)
        val maxD = daily.maxOrNull() ?: 0.0
        val highestDay = daily.indices.maxByOrNull { daily[it] } ?: 0
        val barW = 265f / daysInMonth
        val avg = exp / daysInMonth
        for (d in 1..daysInMonth) {
            val h = if (maxD > 0) (daily[d] / maxD * 62.0).toFloat() else 0f
            if (h > 0f) {
                paintFill.color = if (d == highestDay) RED else MINT
                c.drawRect(302f + (d - 1) * barW + 0.5f, 270f - h, 302f + d * barW - 0.5f, 270f, paintFill)
            }
        }
        paintStroke.color = Color.parseColor("#D1D5DB")
        paintStroke.strokeWidth = 0.6f
        c.drawLine(302f, 270f, 567f, 270f, paintStroke)
        if (maxD > 0) {
            paintStroke.color = TEAL
            paintStroke.strokeWidth = 0.8f
            val avgY = 270f - (avg / maxD * 62.0).toFloat()
            c.drawLine(302f, avgY, 567f, avgY, paintStroke)
        }
        drawText(c, "1", 302f, 280f, 6f, false, TEXT_MUTED)
        drawText(c, ((daysInMonth + 1) / 2).toString(), 434f, 280f, 6f, false, TEXT_MUTED, Paint.Align.CENTER)
        drawText(c, daysInMonth.toString(), 567f, 280f, 6f, false, TEXT_MUTED, Paint.Align.RIGHT)
        drawText(
            c,
            "Highest day: ${if (maxD > 0) "$highestDay $monthShort - ${fmt(maxD)}" else "-"}   Daily avg: ${fmt(avg)}",
            302f,
            294f,
            7.5f,
            false,
            Color.parseColor("#374151")
        )

        drawText(c, "TOP 5 BIGGEST EXPENSES", 302f, 318f, 8f, true, TEAL)
        val top5 = items.filter { !it.isIncome }.sortedByDescending { it.amount }.take(5)
        if (top5.isEmpty()) {
            drawText(c, "No expenses this month", 302f, 336f, 8f, false, TEXT_MUTED)
        } else {
            top5.forEachIndexed { idx, tx ->
                val ty = 336f + idx * 16f
                drawText(c, "${idx + 1}. ${tx.note.ifBlank { tx.category }}", 302f, ty, 8.5f, false, TEXT_DARK, maxWidth = 175f)
                drawText(c, fmt(tx.amount), 567f, ty, 8.5f, true, TEXT_DARK, Paint.Align.RIGHT)
            }
        }

        var y0 = max(yy, 336f + max(top5.size, 1) * 16f) + 14f

        // Liabilities section
        if (state.loans.isNotEmpty() || state.cards.isNotEmpty()) {
            val lo = state.loans.sumOf { it.outstanding }
            val emiDue = state.loans.filter { it.outstanding > 0 }.sumOf { it.emi }
            val emiPaid = items.filter { !it.isIncome && it.tags.contains("emi") && it.note.startsWith("EMI") }.sumOf { it.amount }
            val cardUsed = state.cards.sumOf { it.outstanding }
            val cardLim = state.cards.sumOf { it.creditLimit }
            drawText(c, "LIABILITIES AND CREDIT CARDS (CURRENT)", 28f, y0, 8f, true, TEAL)
            val lw = (539f - 16f) / 3f
            val liabCards = listOf(
                Triple("LOANS OUTSTANDING", fmt(lo), "${state.loans.size} loan(s)"),
                Triple("EMI PAID THIS MONTH", fmt(emiPaid), "Due each month: ${fmt(emiDue)}"),
                Triple(
                    "CARD UTILISATION",
                    if (cardLim > 0) "${(cardUsed / cardLim * 100).toInt()}%" else "n/a",
                    "${fmt(cardUsed)} owed" + if (cardLim > 0) " of ${fmt(cardLim)}" else ""
                )
            )
            liabCards.forEachIndexed { idx, (lbl, v, s) ->
                val x = 28f + idx * (lw + 8f)
                paintFill.color = BG_LIGHT
                c.drawRoundRect(RectF(x, y0 + 8f, x + lw, y0 + 50f), 6f, 6f, paintFill)
                paintFill.color = SLATE
                c.drawRect(x, y0 + 8f, x + lw, y0 + 11f, paintFill)
                drawText(c, lbl, x + 8f, y0 + 23f, 6.5f, false, TEXT_MUTED)
                drawText(c, v, x + 8f, y0 + 37f, 11f, true, TEXT_DARK, maxWidth = lw - 16f)
                drawText(c, s, x + 8f, y0 + 47f, 7f, false, TEXT_MUTED, maxWidth = lw - 16f)
            }
            y0 += 66f
        }

        // Itemized Ledger
        drawText(c, "ITEMIZED LEDGER (${items.size} ENTRIES)", 28f, y0 + 8f, 8f, true, TEAL)
        var ly = y0 + 24f

        fun drawTableHeader(canvas: Canvas, yPos: Float) {
            paintFill.color = Color.parseColor("#F1F5F9")
            canvas.drawRect(28f, yPos - 9f, 567f, yPos + 4f, paintFill)
            drawText(canvas, "DATE", 32f, yPos, 6.5f, true, TEXT_MUTED)
            drawText(canvas, "DESCRIPTION", 66f, yPos, 6.5f, true, TEXT_MUTED)
            drawText(canvas, "CATEGORY", 246f, yPos, 6.5f, true, TEXT_MUTED)
            drawText(canvas, "ACCOUNT", 334f, yPos, 6.5f, true, TEXT_MUTED)
            drawText(canvas, "TAGS", 414f, yPos, 6.5f, true, TEXT_MUTED)
            drawText(canvas, "AMOUNT", 563f, yPos, 6.5f, true, TEXT_MUTED, Paint.Align.RIGHT)
        }

        if (ly > 780f) {
            drawFooter(c, pageNum)
            doc.finishPage(page)
            pageNum++
            page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
            c = page.canvas
            ly = 40f
        }
        drawTableHeader(c, ly)
        ly += 14f

        if (items.isEmpty()) {
            drawText(c, "No entries this month", 32f, ly, 8f, false, TEXT_MUTED)
        } else {
            items.forEachIndexed { idx, tx ->
                if (ly > 800f) {
                    drawFooter(c, pageNum)
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
                    c = page.canvas
                    ly = 40f
                    drawTableHeader(c, ly)
                    ly += 14f
                }
                if (idx % 2 == 1) {
                    paintFill.color = BG_LIGHT
                    c.drawRect(28f, ly - 9f, 567f, ly + 4f, paintFill)
                }
                val cat = state.categoryInfo(tx.category)
                val catColor = try { Color.parseColor(cat.colorHex) } catch (_: Exception) { SLATE }
                val dateDisp = if (tx.date.length >= 10) "${tx.date.substring(8, 10)}/${tx.date.substring(5, 7)}" else tx.date
                drawText(c, dateDisp, 32f, ly, 7.5f, false, TEXT_DARK)
                drawText(c, tx.note.ifBlank { tx.category }, 66f, ly, 7.5f, false, TEXT_DARK, maxWidth = 172f)
                drawText(c, tx.category, 246f, ly, 7f, true, catColor, maxWidth = 82f)
                drawText(c, state.paymentModeName(tx.paymentMode).ifBlank { "-" }, 334f, ly, 7.5f, false, TEXT_DARK, maxWidth = 74f)
                drawText(c, tx.tags, 414f, ly, 7.5f, false, TEXT_MUTED, maxWidth = 92f)
                drawText(
                    c,
                    (if (tx.isIncome) "+" else "") + fmt(tx.amount),
                    563f,
                    ly,
                    7.5f,
                    true,
                    if (tx.isIncome) GREEN else TEXT_DARK,
                    Paint.Align.RIGHT
                )
                ly += 13f
            }
        }

        drawFooter(c, pageNum)
        doc.finishPage(page)
        return doc
    }
}
