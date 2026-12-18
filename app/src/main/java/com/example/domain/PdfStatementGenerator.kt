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
import com.example.data.TransactionEntity
import com.example.ui.ExpenseUiState
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * Multi-template Financial Statement & Analytics PDF Generator.
 *
 * Key guarantees:
 * - Uses standard Android `Typeface.SANS_SERIF` (Normal / Bold) so Unicode glyphs (`₹`, `–`, `%`)
 *   and PDF text extraction never garble or break (replaces variable font `google_sans_flex`).
 * - Matches the app's Copper & Espresso design system (#83452A copper accent, #1D1714 espresso ink).
 * - Two-pass layout pagination guaranteeing accurate `"Page X of Y"` footers and ZERO clipped or
 *   dropped transactions regardless of transaction count.
 * - Powered 100% by `FinancialAnalyticsEngine` so Income, Consumption Expenses, Loan Principal,
 *   Loan Interest, Investments, Insurance, Total Cash Outflow, Net Cash Flow, and Savings Rate
 *   match the live UI and underlying database to the exact paisa/cent.
 */
object PdfStatementGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN_L = 32f
    private const val MARGIN_R = 563f
    private const val CONTENT_W = MARGIN_R - MARGIN_L
    private const val FOOTER_Y = 812f

    // Copper & Espresso editorial palette (pure ARGB ints so resolvePeriodBounds is 100% JVM-testable)
    private const val COPPER = 0xFF83452A.toInt()
    private const val COPPER_LIGHT = 0xFFB86B35.toInt()
    private const val ESPRESSO = 0xFF1D1714.toInt()
    private const val TEXT_MUTED = 0xFF6B5E57.toInt()
    private const val BG_WARM = 0xFFF9F6F3.toInt()
    private const val BG_HEADER = 0xFFEFE8E2.toInt()
    private const val BORDER = 0xFFDDD3CB.toInt()
    private const val GREEN = 0xFF15803D.toInt()
    private const val RED = 0xFFB91C1C.toInt()
    private const val AMBER = 0xFFB45309.toInt()

    fun resolvePeriodBounds(
        year: Int,
        monthZeroBased: Int,
        reportType: FinancialReportType,
        customStartYmd: String = "",
        customEndYmd: String = ""
    ): Triple<String, String, String> {
        return when (reportType) {
            FinancialReportType.YEARLY_FINANCIAL -> {
                Triple("$year-01-01", "$year-12-31", "Financial Year $year")
            }
            FinancialReportType.CUSTOM_DATE_RANGE -> {
                val start = customStartYmd.ifBlank { MoneyUtils.formatYmd(year, monthZeroBased, 1) }
                val cal = Calendar.getInstance().apply { set(year, monthZeroBased, 1) }
                val fallbackEnd = MoneyUtils.formatYmd(year, monthZeroBased, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
                val end = customEndYmd.ifBlank { fallbackEnd }
                val label = "${MoneyUtils.formatDisplayDate(start)} to ${MoneyUtils.formatDisplayDate(end)}"
                Triple(minOf(start, end), maxOf(start, end), label)
            }
            else -> {
                val cal = Calendar.getInstance().apply { set(year, monthZeroBased, 1) }
                val start = MoneyUtils.formatYmd(year, monthZeroBased, 1)
                val end = MoneyUtils.formatYmd(year, monthZeroBased, cal.getActualMaximum(Calendar.DAY_OF_MONTH))
                Triple(start, end, MoneyUtils.monthLongLabel(year, monthZeroBased))
            }
        }
    }

    fun generatePdfFile(
        context: Context,
        state: ExpenseUiState,
        year: Int,
        month: Int,
        reportType: FinancialReportType = FinancialReportType.MONTHLY_SUMMARY,
        customStartYmd: String = "",
        customEndYmd: String = "",
        password: String? = null
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val slug = reportType.name.lowercase(Locale.US).replace("_", "-")
        val suffix = if (reportType == FinancialReportType.YEARLY_FINANCIAL) "$year" else MoneyUtils.yearMonthKey(year, month)
        val file = File(dir, "Report-$slug-$suffix.pdf")
        val bytes = generatePdfBytes(state, year, month, reportType, customStartYmd, customEndYmd, password)
        FileOutputStream(file).use { out -> out.write(bytes) }
        return file
    }

    fun generatePdfBytes(
        state: ExpenseUiState,
        year: Int,
        month: Int,
        reportType: FinancialReportType = FinancialReportType.MONTHLY_SUMMARY,
        customStartYmd: String = "",
        customEndYmd: String = "",
        password: String? = null
    ): ByteArray {
        val doc = buildPdfDocument(state, year, month, reportType, customStartYmd, customEndYmd)
        val baos = java.io.ByteArrayOutputStream()
        doc.writeTo(baos)
        doc.close()
        val raw = baos.toByteArray()
        return if (!password.isNullOrBlank()) {
            ExportEncryptionManager.encryptPdfExport(raw, password)
        } else {
            raw
        }
    }

    fun writePdfToStream(
        context: Context,
        state: ExpenseUiState,
        year: Int,
        month: Int,
        output: FileOutputStream,
        reportType: FinancialReportType = FinancialReportType.MONTHLY_SUMMARY,
        customStartYmd: String = "",
        customEndYmd: String = "",
        password: String? = null
    ) {
        val bytes = generatePdfBytes(state, year, month, reportType, customStartYmd, customEndYmd, password)
        output.write(bytes)
    }

    fun printStatement(
        context: Context,
        state: ExpenseUiState,
        year: Int,
        month: Int,
        reportType: FinancialReportType = FinancialReportType.MONTHLY_SUMMARY,
        customStartYmd: String = "",
        customEndYmd: String = ""
    ) {
        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val jobName = "Report-${reportType.title.replace(" ", "")}-${MoneyUtils.yearMonthKey(year, month)}"
        val file = generatePdfFile(context, state, year, month, reportType, customStartYmd, customEndYmd)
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

    private fun buildPdfDocument(
        state: ExpenseUiState,
        year: Int,
        month: Int,
        reportType: FinancialReportType,
        customStartYmd: String,
        customEndYmd: String
    ): PdfDocument {
        val (startYmd, endYmd, periodLabel) = resolvePeriodBounds(year, month, reportType, customStartYmd, customEndYmd)
        val periodTxs = state.transactions
            .distinctBy { it.id }
            .filter {
                val d = it.date.trim().take(10)
                d >= startYmd && d <= endYmd
            }
            .sortedWith(compareBy<TransactionEntity> { it.date.trim().take(10) }.thenBy { it.id })

        val summary = FinancialAnalyticsEngine.summarizePeriod(
            transactions = periodTxs,
            transfers = state.transfers,
            accounts = state.accounts,
            startYmd = startYmd,
            endYmd = endYmd,
            allTransactionsForBalance = state.transactions,
            loans = state.loans
        )
        val accountSummaries = FinancialAnalyticsEngine.summarizeByAccount(
            accounts = state.accounts,
            transactions = state.transactions,
            transfers = state.transfers,
            startYmd = startYmd,
            endYmd = endYmd
        )
        val yearlyRows = if (reportType == FinancialReportType.YEARLY_FINANCIAL || reportType == FinancialReportType.CASH_FLOW_ANALYSIS) {
            FinancialAnalyticsEngine.computeYearlyComparison(state.transactions, year)
        } else emptyList()

        val filteredLedger: List<TransactionEntity> = when (reportType) {
            FinancialReportType.INCOME_REPORT -> periodTxs.filter { it.isIncome }
            FinancialReportType.EXPENSE_REPORT -> periodTxs.filter {
                FinancialAnalyticsEngine.classifyTransaction(it) == TransactionKind.CONSUMPTION_EXPENSE
            }
            FinancialReportType.LOAN_REPAYMENT_REPORT -> periodTxs.filter {
                FinancialAnalyticsEngine.classifyTransaction(it) == TransactionKind.LOAN_EMI_REPAYMENT
            }
            FinancialReportType.INVESTMENT_CONTRIBUTION_REPORT -> periodTxs.filter {
                FinancialAnalyticsEngine.classifyTransaction(it) == TransactionKind.INVESTMENT_CONTRIBUTION
            }
            else -> periodTxs
        }

        val genTimestamp = MoneyUtils.formatTimestampDmyTime(System.currentTimeMillis())
        val currencyCode = MoneyUtils.currencyCode(state.currency)
        fun fmt(v: Double): String = MoneyUtils.formatMoneyExact2(v, state.currency)

        // Two-pass rendering so every page gets exact "Page X of Y"
        val pass1 = PdfDocument()
        val totalPages = renderAllPages(
            doc = pass1,
            totalPagesKnown = 1,
            state = state,
            year = year,
            reportType = reportType,
            periodLabel = periodLabel,
            startYmd = startYmd,
            endYmd = endYmd,
            genTimestamp = genTimestamp,
            currencyCode = currencyCode,
            summary = summary,
            accountSummaries = accountSummaries,
            yearlyRows = yearlyRows,
            periodTxs = periodTxs,
            ledgerTxs = filteredLedger,
            fmt = ::fmt
        )
        pass1.close()

        val finalDoc = PdfDocument()
        renderAllPages(
            doc = finalDoc,
            totalPagesKnown = totalPages,
            state = state,
            year = year,
            reportType = reportType,
            periodLabel = periodLabel,
            startYmd = startYmd,
            endYmd = endYmd,
            genTimestamp = genTimestamp,
            currencyCode = currencyCode,
            summary = summary,
            accountSummaries = accountSummaries,
            yearlyRows = yearlyRows,
            periodTxs = periodTxs,
            ledgerTxs = filteredLedger,
            fmt = ::fmt
        )
        return finalDoc
    }

    private fun renderAllPages(
        doc: PdfDocument,
        totalPagesKnown: Int,
        state: ExpenseUiState,
        year: Int,
        reportType: FinancialReportType,
        periodLabel: String,
        startYmd: String,
        endYmd: String,
        genTimestamp: String,
        currencyCode: String,
        summary: PeriodFinancialSummary,
        accountSummaries: List<AccountPeriodSummary>,
        yearlyRows: List<MonthComparisonRow>,
        periodTxs: List<TransactionEntity>,
        ledgerTxs: List<TransactionEntity>,
        fmt: (Double) -> String
    ): Int {
        val tfRegular = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val tfBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val pFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val pText = Paint(Paint.ANTI_ALIAS_FLAG)

        fun text(
            c: Canvas,
            str: String,
            x: Float,
            y: Float,
            size: Float,
            bold: Boolean = false,
            color: Int = ESPRESSO,
            align: Paint.Align = Paint.Align.LEFT,
            maxWidth: Float? = null
        ) {
            pText.textSize = size
            pText.typeface = if (bold) tfBold else tfRegular
            pText.color = color
            pText.textAlign = align
            var out = str
            if (maxWidth != null && pText.measureText(out) > maxWidth) {
                while (out.length > 1 && pText.measureText("$out...") > maxWidth) {
                    out = out.dropLast(1)
                }
                out = "$out..."
            }
            c.drawText(out, x, y, pText)
        }

        var pageNum = 0
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var y = 0f

        fun drawFooter(c: Canvas, pNum: Int) {
            pStroke.color = BORDER
            pStroke.strokeWidth = 0.7f
            c.drawLine(MARGIN_L, FOOTER_Y - 10f, MARGIN_R, FOOTER_Y - 10f, pStroke)
            text(c, "Expense Manager · Local-First Private Financial Statement · $genTimestamp", MARGIN_L, FOOTER_Y + 4f, 7.5f, false, TEXT_MUTED)
            text(c, "Page $pNum of $totalPagesKnown", MARGIN_R, FOOTER_Y + 4f, 8f, true, ESPRESSO, Paint.Align.RIGHT)
        }

        fun startNewPage(isFirstPage: Boolean = false) {
            page?.let { p ->
                canvas?.let { drawFooter(it, pageNum) }
                doc.finishPage(p)
            }
            pageNum++
            page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
            canvas = page!!.canvas
            val c = canvas!!

            // Top copper bar
            pFill.color = COPPER
            c.drawRect(0f, 0f, PAGE_W.toFloat(), 6f, pFill)

            if (isFirstPage) {
                // Brand emblem + title
                pFill.color = COPPER
                c.drawRoundRect(RectF(MARGIN_L, 22f, MARGIN_L + 24f, 46f), 6f, 6f, pFill)
                pFill.color = COPPER_LIGHT
                c.drawRoundRect(RectF(MARGIN_L + 5f, 30f, MARGIN_L + 20f, 42f), 3f, 3f, pFill)
                text(c, "Expense Manager", MARGIN_L + 32f, 39f, 14f, true, ESPRESSO)

                text(c, reportType.title, MARGIN_R, 35f, 16f, true, ESPRESSO, Paint.Align.RIGHT)
                val statusTag = if (summary.isMonthToDate) "Month-to-Date Report" else "Completed Period Report"
                text(c, "$periodLabel · $statusTag", MARGIN_R, 49f, 8.8f, false, COPPER, Paint.Align.RIGHT)

                pStroke.color = ESPRESSO
                pStroke.strokeWidth = 1f
                c.drawLine(MARGIN_L, 58f, MARGIN_R, 58f, pStroke)

                // Meta strip
                text(c, "Period: ${MoneyUtils.formatDisplayDate(startYmd)} to ${MoneyUtils.formatDisplayDate(endYmd)}", MARGIN_L, 73f, 8.2f, false, TEXT_MUTED)
                text(c, "Entries: ${ledgerTxs.size} · Currency: $currencyCode", MARGIN_R, 73f, 8.2f, false, TEXT_MUTED, Paint.Align.RIGHT)
                y = 88f
            } else {
                text(c, "${reportType.title} — $periodLabel (Continued)", MARGIN_L, 28f, 9.5f, true, COPPER)
                pStroke.color = BORDER
                pStroke.strokeWidth = 0.7f
                c.drawLine(MARGIN_L, 35f, MARGIN_R, 35f, pStroke)
                y = 50f
            }
        }

        fun ensureSpace(needed: Float) {
            if (y + needed > FOOTER_Y - 18f) {
                startNewPage(false)
            }
        }

        fun sectionTitle(title: String) {
            ensureSpace(26f)
            val c = canvas!!
            pFill.color = COPPER
            c.drawRect(MARGIN_L, y - 10f, MARGIN_L + 3.5f, y + 3f, pFill)
            text(c, title.uppercase(Locale.US), MARGIN_L + 10f, y, 10f, true, ESPRESSO)
            y += 14f
        }

        fun drawKeyValueTable(rows: List<Triple<String, String, Int>>) {
            val rowH = 20f
            ensureSpace(rows.size * rowH + 10f)
            val c = canvas!!
            rows.forEachIndexed { idx, (label, value, color) ->
                pFill.color = if (idx % 2 == 0) BG_WARM else Color.WHITE
                c.drawRect(MARGIN_L, y, MARGIN_R, y + rowH, pFill)
                pStroke.color = BORDER
                pStroke.strokeWidth = 0.5f
                c.drawLine(MARGIN_L, y + rowH, MARGIN_R, y + rowH, pStroke)
                text(c, label, MARGIN_L + 10f, y + 13.5f, 8.8f, false, ESPRESSO, maxWidth = 320f)
                text(c, value, MARGIN_R - 10f, y + 13.5f, 9f, true, color, Paint.Align.RIGHT)
                y += rowH
            }
            y += 10f
        }

        // Start Page 1
        startNewPage(true)

        // 1. EXECUTIVE KPI SUMMARY STRIP
        run {
            ensureSpace(74f)
            val c = canvas!!
            pFill.color = BG_WARM
            c.drawRoundRect(RectF(MARGIN_L, y, MARGIN_R, y + 64f), 8f, 8f, pFill)
            pStroke.color = BORDER
            pStroke.strokeWidth = 0.8f
            c.drawRoundRect(RectF(MARGIN_L, y, MARGIN_R, y + 64f), 8f, 8f, pStroke)

            val colW = CONTENT_W / 4f
            val savingsStr = when {
                summary.savingsRatePercent == null -> "N/A (No income)"
                summary.isCashDeficit -> String.format(Locale.US, "%.1f%%", kotlin.math.abs(summary.savingsRatePercent))
                else -> String.format(Locale.US, "%.1f%%", summary.savingsRatePercent)
            }
            val kpis = listOf(
                Triple("TOTAL INCOME", fmt(summary.totalIncome), GREEN),
                Triple("REAL EXPENSES", fmt(summary.totalRealExpenses), RED),
                Triple("LOAN REPAYMENTS", fmt(summary.totalLoanRepayments), COPPER),
                Triple(
                    if (summary.savingsAmount >= 0) "NET SAVINGS" else "NET CASH DEFICIT",
                    (if (summary.savingsAmount >= 0) "+" else "-") + fmt(abs(summary.savingsAmount)),
                    if (summary.savingsAmount >= 0) GREEN else RED
                )
            )
            kpis.forEachIndexed { i, (lbl, v, col) ->
                val bx = MARGIN_L + 10f + i * colW
                text(c, lbl, bx, y + 18f, 7.2f, true, TEXT_MUTED, maxWidth = colW - 14f)
                text(c, v, bx, y + 37f, 11.5f, true, col, maxWidth = colW - 14f)
                if (i == 3) {
                    val rateLabel = when {
                        summary.savingsRatePercent == null -> "Rate: $savingsStr"
                        summary.missingInterestEmiCount > 0 && summary.savingsRatePercent >= 0 ->
                            "Rate: up to $savingsStr (${summary.missingInterestEmiCount} w/o interest)"
                        summary.isCashDeficit -> "Deficit rate: $savingsStr"
                        else -> "Savings rate: $savingsStr"
                    }
                    text(c, rateLabel, bx, y + 53f, 7.5f, false, TEXT_MUTED, maxWidth = colW - 14f)
                } else if (i == 2) {
                    text(c, "Principal ${fmt(summary.loanPrincipalPaid)}", bx, y + 53f, 7.5f, false, TEXT_MUTED, maxWidth = colW - 14f)
                } else if (i == 1) {
                    text(c, "Incl. interest ${fmt(summary.loanInterestPaid)}", bx, y + 53f, 7.5f, false, TEXT_MUTED, maxWidth = colW - 14f)
                } else {
                    text(c, "Closing Bal: ${fmt(summary.closingBalance)}", bx, y + 53f, 7.5f, false, TEXT_MUTED, maxWidth = colW - 14f)
                }
            }
            y += 78f
        }

        // 2. SEPARATED CASH FLOW & CLASSIFICATION SUMMARY (Core Accounting Accuracy)
        sectionTitle("Financial Classification Breakdown")
        val interestLabel = if (summary.hasEstimatedLoanSplits) {
            "  • Loan Interest Paid (Includes ${summary.estimatedLoanSplitCount} estimated legacy EMI split)"
        } else {
            "  • Loan Interest Paid (Expense part of EMI)"
        }
        val breakdownRows = mutableListOf(
            Triple("Total Income (${summary.incomeCount} entries)", fmt(summary.totalIncome), GREEN),
            Triple("Real Expenses (Consumption + Loan Interest + Insurance)", fmt(summary.totalRealExpenses), RED),
            Triple("  • Consumption Spending (Net of refunds)", fmt(summary.consumptionExpenses), RED),
            Triple(interestLabel, fmt(summary.loanInterestPaid), AMBER),
            Triple("  • Insurance Premiums Paid", fmt(summary.insurancePremiums), ESPRESSO),
            Triple("Loan Repayments — Principal Paid (Debt reduction, not expense)", fmt(summary.loanPrincipalPaid), COPPER),
            Triple("Loan Repayments — Total EMI (${summary.loanEmiCount} entries)", fmt(summary.totalLoanRepayments), COPPER),
            Triple("Savings & Investments (${summary.investmentCount} entries, excluded from spending)", fmt(summary.investmentContributions), COPPER_LIGHT),
            Triple("Credit Card Purchases (Counted in consumption, not bank debit)", fmt(summary.creditCardPurchases), TEXT_MUTED),
            Triple("Credit Card Bill Payments (Bank debit; liability settlement only)", fmt(summary.creditCardPayments), TEXT_MUTED),
            Triple("Internal Transfers (Neutral to P&L)", fmt(summary.internalTransfers), TEXT_MUTED)
        )
        if (summary.refundsTotal > 0.005) {
            breakdownRows.add(Triple("Refunds Offset (Deducted from consumption)", fmt(summary.refundsTotal), GREEN))
        }
        if (summary.reimbursementsTotal > 0.005) {
            breakdownRows.add(Triple("Reimbursements (Tracked separately)", fmt(summary.reimbursementsTotal), TEXT_MUTED))
        }
        breakdownRows.addAll(
            listOf(
                Triple("Total Bank/Cash Outflow (Non-transfer cash debits; no card double-count)", fmt(summary.totalCashOutflow), ESPRESSO),
                Triple("Net Savings (Income - Real Expenses)", (if (summary.savingsAmount >= 0) "+" else "-") + fmt(abs(summary.savingsAmount)), if (summary.savingsAmount >= 0) GREEN else RED),
                Triple("Net Cash Flow (Income - Total Bank/Cash Outflow)", (if (summary.netCashFlow >= 0) "+" else "-") + fmt(abs(summary.netCashFlow)), if (summary.netCashFlow >= 0) GREEN else RED)
            )
        )
        drawKeyValueTable(breakdownRows)

        // 3. REPORT-SPECIFIC ANALYTICAL SECTIONS
        if (reportType == FinancialReportType.ACCOUNT_WISE_REPORT || reportType == FinancialReportType.MONTHLY_SUMMARY || reportType == FinancialReportType.CASH_FLOW_ANALYSIS) {
            if (accountSummaries.isNotEmpty()) {
                sectionTitle("Account-Wise Opening & Closing Reconciliation")
                ensureSpace(22f)
                val c0 = canvas!!
                pFill.color = BG_HEADER
                c0.drawRect(MARGIN_L, y, MARGIN_R, y + 18f, pFill)
                text(c0, "Account", MARGIN_L + 6f, y + 12.5f, 8f, true, ESPRESSO)
                text(c0, "Opening", MARGIN_L + 195f, y + 12.5f, 8f, true, ESPRESSO, Paint.Align.RIGHT)
                text(c0, "Credits", MARGIN_L + 295f, y + 12.5f, 8f, true, ESPRESSO, Paint.Align.RIGHT)
                text(c0, "Debits", MARGIN_L + 395f, y + 12.5f, 8f, true, ESPRESSO, Paint.Align.RIGHT)
                text(c0, "Closing", MARGIN_R - 6f, y + 12.5f, 8f, true, ESPRESSO, Paint.Align.RIGHT)
                y += 18f

                accountSummaries.forEachIndexed { idx, row ->
                    ensureSpace(19f)
                    val c = canvas!!
                    pFill.color = if (idx % 2 == 0) Color.WHITE else BG_WARM
                    c.drawRect(MARGIN_L, y, MARGIN_R, y + 18f, pFill)
                    pStroke.color = BORDER
                    pStroke.strokeWidth = 0.4f
                    c.drawLine(MARGIN_L, y + 18f, MARGIN_R, y + 18f, pStroke)
                    text(c, row.account.name, MARGIN_L + 6f, y + 12.5f, 8.2f, true, ESPRESSO, maxWidth = 115f)
                    text(c, fmt(row.openingBalance), MARGIN_L + 195f, y + 12.5f, 8.2f, false, ESPRESSO, Paint.Align.RIGHT)
                    text(c, fmt(row.totalCredits), MARGIN_L + 295f, y + 12.5f, 8.2f, false, GREEN, Paint.Align.RIGHT)
                    text(c, fmt(row.totalDebits), MARGIN_L + 395f, y + 12.5f, 8.2f, false, RED, Paint.Align.RIGHT)
                    text(c, fmt(row.closingBalance), MARGIN_R - 6f, y + 12.5f, 8.2f, true, ESPRESSO, Paint.Align.RIGHT)
                    y += 18f
                }
                y += 12f
            }
        }

        if (reportType == FinancialReportType.CATEGORY_ANALYSIS || reportType == FinancialReportType.MONTHLY_SUMMARY || reportType == FinancialReportType.EXPENSE_REPORT) {
            val catGroups = periodTxs
                .filter { FinancialAnalyticsEngine.isSpendingCategoryTransaction(it) }
                .groupBy { it.category }
                .map { (cat, list) -> Triple(cat, list.size, list.fold(0.0) { acc, t -> MoneyUtils.addMoney(acc, t.amount) }) }
                .sortedByDescending { it.third }
            if (catGroups.isNotEmpty()) {
                sectionTitle("Spending Breakdown by Category (Excludes Loan EMIs & Savings)")
                val totalCons = max(0.01, catGroups.fold(0.0) { acc, g -> MoneyUtils.addMoney(acc, g.third) })

                // Visual Spending Breakdown Donut Chart + Legend
                val chartPalette = intArrayOf(
                    COPPER,
                    Color.parseColor("#2A7F62"),
                    Color.parseColor("#3B6FA0"),
                    AMBER,
                    Color.parseColor("#7C4D8A"),
                    Color.parseColor("#C45B4D"),
                    Color.parseColor("#6B5E57")
                )
                val chartSlices: List<Pair<String, Double>> = if (catGroups.size <= 6) {
                    catGroups.map { it.first to it.third }
                } else {
                    val top6 = catGroups.take(6).map { it.first to it.third }
                    val otherAmt = catGroups.drop(6).fold(0.0) { acc, g -> MoneyUtils.addMoney(acc, g.third) }
                    top6 + ("Other (${catGroups.size - 6})" to otherAmt)
                }

                ensureSpace(132f)
                run {
                    val c = canvas!!
                    pFill.color = BG_WARM
                    c.drawRoundRect(RectF(MARGIN_L, y, MARGIN_R, y + 120f), 8f, 8f, pFill)
                    pStroke.color = BORDER
                    pStroke.strokeWidth = 0.7f
                    c.drawRoundRect(RectF(MARGIN_L, y, MARGIN_R, y + 120f), 8f, 8f, pStroke)

                    val cx = MARGIN_L + 78f
                    val cy = y + 60f
                    val outerR = 46f
                    val innerR = 26f
                    val oval = RectF(cx - outerR, cy - outerR, cx + outerR, cy + outerR)

                    var startAngle = -90f
                    chartSlices.forEachIndexed { idx, (_, amt) ->
                        val sweep = ((amt / totalCons) * 360.0).toFloat().coerceAtLeast(1.5f)
                        pFill.color = chartPalette[idx % chartPalette.size]
                        c.drawArc(oval, startAngle, sweep, true, pFill)
                        startAngle += sweep
                    }

                    // Donut hole + center total
                    pFill.color = BG_WARM
                    c.drawCircle(cx, cy, innerR, pFill)
                    text(c, "SPENT", cx, cy - 3f, 6.8f, true, TEXT_MUTED, Paint.Align.CENTER)
                    text(c, fmt(totalCons), cx, cy + 9f, 7.6f, true, ESPRESSO, Paint.Align.CENTER, maxWidth = innerR * 1.9f)

                    // Right-side legend
                    val legendX = MARGIN_L + 150f
                    var ly = y + 19f
                    val rowStep = 14.5f
                    chartSlices.forEachIndexed { idx, (name, amt) ->
                        val pct = (amt / totalCons) * 100.0
                        pFill.color = chartPalette[idx % chartPalette.size]
                        c.drawRoundRect(RectF(legendX, ly - 7f, legendX + 8f, ly + 1f), 2f, 2f, pFill)
                        text(c, name, legendX + 14f, ly, 8.2f, true, ESPRESSO, maxWidth = 175f)
                        text(
                            c,
                            String.format(Locale.US, "%.1f%%", pct),
                            MARGIN_R - 108f,
                            ly,
                            8f,
                            false,
                            TEXT_MUTED,
                            Paint.Align.RIGHT
                        )
                        text(c, fmt(amt), MARGIN_R - 12f, ly, 8.2f, true, ESPRESSO, Paint.Align.RIGHT)
                        ly += rowStep
                    }
                    y += 128f
                }

                ensureSpace(22f)
                val c0 = canvas!!
                pFill.color = BG_HEADER
                c0.drawRect(MARGIN_L, y, MARGIN_R, y + 18f, pFill)
                text(c0, "Category", MARGIN_L + 6f, y + 12.5f, 8f, true, ESPRESSO)
                text(c0, "Entries", MARGIN_L + 260f, y + 12.5f, 8f, true, ESPRESSO, Paint.Align.RIGHT)
                text(c0, "Share", MARGIN_L + 365f, y + 12.5f, 8f, true, ESPRESSO, Paint.Align.RIGHT)
                text(c0, "Amount", MARGIN_R - 6f, y + 12.5f, 8f, true, ESPRESSO, Paint.Align.RIGHT)
                y += 18f

                catGroups.forEachIndexed { idx, (cat, count, amt) ->
                    ensureSpace(19f)
                    val c = canvas!!
                    pFill.color = if (idx % 2 == 0) Color.WHITE else BG_WARM
                    c.drawRect(MARGIN_L, y, MARGIN_R, y + 18f, pFill)
                    text(c, cat, MARGIN_L + 6f, y + 12.5f, 8.3f, false, ESPRESSO, maxWidth = 180f)
                    text(c, count.toString(), MARGIN_L + 260f, y + 12.5f, 8.3f, false, TEXT_MUTED, Paint.Align.RIGHT)
                    text(c, String.format(Locale.US, "%.1f%%", (amt / totalCons) * 100.0), MARGIN_L + 365f, y + 12.5f, 8.3f, false, TEXT_MUTED, Paint.Align.RIGHT)
                    text(c, fmt(amt), MARGIN_R - 6f, y + 12.5f, 8.3f, true, ESPRESSO, Paint.Align.RIGHT)
                    y += 18f
                }
                y += 12f
            }
        }

        if (reportType == FinancialReportType.BUDGET_PERFORMANCE) {
            sectionTitle("Budget Performance Report")
            val overallBudget = state.prefs.monthlyBudget
            val rows = mutableListOf<Triple<String, String, Int>>()
            if (overallBudget > 0.0) {
                val pct = (summary.totalRealExpenses / overallBudget) * 100.0
                rows.add(
                    Triple(
                        "Overall Monthly Budget (${fmt(overallBudget)})",
                        "Spent ${fmt(summary.totalRealExpenses)} (${String.format(Locale.US, "%.1f%%", pct)})",
                        if (pct > 100.0) RED else GREEN
                    )
                )
            }
            state.categories.filter { it.budgetLimit > 0.0 }.forEach { cat ->
                val spent = periodTxs
                    .distinctBy { it.id }
                    .filter { it.category == cat.name && FinancialAnalyticsEngine.isSpendingCategoryTransaction(it) }
                    .fold(0.0) { acc, tx -> MoneyUtils.addMoney(acc, tx.amount) }
                val pct = (spent / cat.budgetLimit) * 100.0
                rows.add(
                    Triple(
                        "${cat.name} (Limit ${fmt(cat.budgetLimit)})",
                        "${fmt(spent)} (${String.format(Locale.US, "%.1f%%", pct)})",
                        if (pct > 100.0) RED else if (pct > 80.0) AMBER else GREEN
                    )
                )
            }
            if (rows.isEmpty()) {
                rows.add(Triple("No budgets configured yet", "Set monthly or category budgets in Settings", TEXT_MUTED))
            }
            drawKeyValueTable(rows)
        }

        if (reportType == FinancialReportType.NET_WORTH_REPORT) {
            sectionTitle("Net Worth Statement")
            val nwB = state.netWorthBreakdown
            val rows = mutableListOf(
                Triple("Liquid Bank & Cash Balances", fmt(nwB.liquidAssets), GREEN),
                Triple("Tracked Assets (Property, Vehicle, Gold, FD, PPF, MF)", fmt(nwB.recordedAssets), GREEN),
                Triple("Savings Goals Accumulated", fmt(nwB.goalsAssets), GREEN),
                Triple("Receivables (Lent IOUs)", fmt(nwB.receivables), GREEN)
            )
            if (nwB.vaultUnlinkedAssets > 0.0) {
                rows.add(Triple("Vault Investments & Physical Assets", fmt(nwB.vaultUnlinkedAssets), GREEN))
            }
            rows.add(Triple("Total Recorded Assets", fmt(nwB.totalAssets), GREEN))
            rows.add(Triple("Active Loans Outstanding", fmt(nwB.loanLiabilities), RED))
            rows.add(Triple("Credit Card Dues", fmt(nwB.cardLiabilities), RED))
            rows.add(Triple("Payables (Borrowed IOUs)", fmt(nwB.payables), RED))
            if (nwB.vaultUnlinkedLiabilities > 0.0) {
                rows.add(Triple("Other Vault Liabilities", fmt(nwB.vaultUnlinkedLiabilities), RED))
            }
            rows.add(Triple("Total Recorded Liabilities", fmt(nwB.totalLiabilities), RED))
            rows.add(
                Triple(
                    "NET WORTH (Assets - Liabilities)",
                    (if (nwB.netWorth >= 0) "+" else "-") + fmt(abs(nwB.netWorth)),
                    if (nwB.netWorth >= 0) GREEN else RED
                )
            )
            drawKeyValueTable(rows)
        }

        if (yearlyRows.isNotEmpty()) {
            sectionTitle("Month-by-Month Cash Flow Summary ($year)")
            ensureSpace(22f)
            val c0 = canvas!!
            pFill.color = BG_HEADER
            c0.drawRect(MARGIN_L, y, MARGIN_R, y + 18f, pFill)
            text(c0, "Month", MARGIN_L + 6f, y + 12.5f, 8f, true, ESPRESSO)
            text(c0, "Income", MARGIN_L + 175f, y + 12.5f, 8f, true, ESPRESSO, Paint.Align.RIGHT)
            text(c0, "Consumption", MARGIN_L + 285f, y + 12.5f, 8f, true, ESPRESSO, Paint.Align.RIGHT)
            text(c0, "EMIs & Inv.", MARGIN_L + 400f, y + 12.5f, 8f, true, ESPRESSO, Paint.Align.RIGHT)
            text(c0, "Net Flow", MARGIN_R - 6f, y + 12.5f, 8f, true, ESPRESSO, Paint.Align.RIGHT)
            y += 18f

            yearlyRows.forEachIndexed { idx, row ->
                ensureSpace(19f)
                val c = canvas!!
                pFill.color = if (idx % 2 == 0) Color.WHITE else BG_WARM
                c.drawRect(MARGIN_L, y, MARGIN_R, y + 18f, pFill)
                val emiInv = MoneyUtils.addMoney(row.loanRepayments, row.investments)
                text(c, row.monthLabel, MARGIN_L + 6f, y + 12.5f, 8.2f, true, ESPRESSO)
                text(c, fmt(row.income), MARGIN_L + 175f, y + 12.5f, 8.2f, false, GREEN, Paint.Align.RIGHT)
                text(c, fmt(row.consumption), MARGIN_L + 285f, y + 12.5f, 8.2f, false, RED, Paint.Align.RIGHT)
                text(c, fmt(emiInv), MARGIN_L + 400f, y + 12.5f, 8.2f, false, COPPER, Paint.Align.RIGHT)
                text(
                    c,
                    (if (row.netCashFlow >= 0) "+" else "-") + fmt(abs(row.netCashFlow)),
                    MARGIN_R - 6f,
                    y + 12.5f,
                    8.2f,
                    true,
                    if (row.netCashFlow >= 0) GREEN else RED,
                    Paint.Align.RIGHT
                )
                y += 18f
            }
            y += 12f
        }

        // 3B. LARGEST TRANSACTIONS (TOP 5)
        if (reportType == FinancialReportType.MONTHLY_SUMMARY ||
            reportType == FinancialReportType.EXPENSE_REPORT ||
            reportType == FinancialReportType.CATEGORY_ANALYSIS ||
            reportType == FinancialReportType.YEARLY_FINANCIAL ||
            reportType == FinancialReportType.CASH_FLOW_ANALYSIS
        ) {
            val topFive = FinancialAnalyticsEngine.topLargestTransactions(periodTxs, limit = 5)
            if (topFive.isNotEmpty()) {
                sectionTitle("Largest Transactions (Top ${topFive.size})")
                ensureSpace(22f)
                val cTop0 = canvas!!
                pFill.color = BG_HEADER
                cTop0.drawRect(MARGIN_L, y, MARGIN_R, y + 18f, pFill)
                text(cTop0, "#", MARGIN_L + 6f, y + 12.5f, 7.8f, true, ESPRESSO)
                text(cTop0, "Date", MARGIN_L + 26f, y + 12.5f, 7.8f, true, ESPRESSO)
                text(cTop0, "Description", MARGIN_L + 92f, y + 12.5f, 7.8f, true, ESPRESSO)
                text(cTop0, "Category / Type", MARGIN_L + 312f, y + 12.5f, 7.8f, true, ESPRESSO)
                text(cTop0, "Amount", MARGIN_R - 6f, y + 12.5f, 7.8f, true, ESPRESSO, Paint.Align.RIGHT)
                y += 18f

                topFive.forEachIndexed { idx, tx ->
                    ensureSpace(18f)
                    val c = canvas!!
                    pFill.color = if (idx % 2 == 0) Color.WHITE else BG_WARM
                    c.drawRect(MARGIN_L, y, MARGIN_R, y + 17.5f, pFill)
                    pStroke.color = BORDER
                    pStroke.strokeWidth = 0.35f
                    c.drawLine(MARGIN_L, y + 17.5f, MARGIN_R, y + 17.5f, pStroke)
                    val kind = FinancialAnalyticsEngine.classifyTransaction(tx)
                    val catText = if (kind == TransactionKind.CONSUMPTION_EXPENSE) tx.category else "${tx.category} (${kind.label})"
                    text(c, "${idx + 1}", MARGIN_L + 6f, y + 12f, 8f, true, COPPER)
                    text(c, MoneyUtils.formatDisplayDate(tx.date), MARGIN_L + 26f, y + 12f, 7.6f, false, TEXT_MUTED)
                    text(c, tx.note.ifBlank { tx.category }, MARGIN_L + 92f, y + 12f, 8f, true, ESPRESSO, maxWidth = 212f)
                    text(c, catText, MARGIN_L + 312f, y + 12f, 7.6f, false, TEXT_MUTED, maxWidth = 115f)
                    text(c, fmt(tx.amount), MARGIN_R - 6f, y + 12f, 8.3f, true, RED, Paint.Align.RIGHT)
                    y += 17.5f
                }
                y += 12f
            }
        }

        // 4. COMPLETE PAGINATED TRANSACTION LEDGER (ZERO TRUNCATION!)
        sectionTitle("Complete Transaction Ledger (${ledgerTxs.size} Entries)")
        if (ledgerTxs.isEmpty()) {
            ensureSpace(22f)
            text(canvas!!, "No transactions recorded for this period and report filter.", MARGIN_L + 6f, y + 12f, 8.8f, false, TEXT_MUTED)
            y += 22f
        } else {
            fun drawLedgerHeader() {
                ensureSpace(22f)
                val c = canvas!!
                pFill.color = BG_HEADER
                c.drawRect(MARGIN_L, y, MARGIN_R, y + 18f, pFill)
                text(c, "Date", MARGIN_L + 6f, y + 12.5f, 7.8f, true, ESPRESSO)
                text(c, "Description", MARGIN_L + 68f, y + 12.5f, 7.8f, true, ESPRESSO)
                text(c, "Type / Category", MARGIN_L + 262f, y + 12.5f, 7.8f, true, ESPRESSO)
                text(c, "Account", MARGIN_L + 378f, y + 12.5f, 7.8f, true, ESPRESSO)
                text(c, "Amount", MARGIN_R - 6f, y + 12.5f, 7.8f, true, ESPRESSO, Paint.Align.RIGHT)
                y += 18f
            }

            drawLedgerHeader()
            ledgerTxs.forEachIndexed { idx, tx ->
                if (y + 18f > FOOTER_Y - 18f) {
                    startNewPage(false)
                    drawLedgerHeader()
                }
                val c = canvas!!
                pFill.color = if (idx % 2 == 0) Color.WHITE else BG_WARM
                c.drawRect(MARGIN_L, y, MARGIN_R, y + 17f, pFill)
                pStroke.color = BORDER
                pStroke.strokeWidth = 0.35f
                c.drawLine(MARGIN_L, y + 17f, MARGIN_R, y + 17f, pStroke)

                val kind = FinancialAnalyticsEngine.classifyTransaction(tx)
                val catCol = if (kind == TransactionKind.CONSUMPTION_EXPENSE || kind == TransactionKind.INCOME) {
                    tx.category
                } else {
                    "${tx.category} (${kind.label})"
                }
                val accName = state.paymentModeName(tx.paymentMode).ifBlank { "-" }
                val amtStr = (if (tx.isIncome) "+" else "-") + fmt(tx.amount)

                text(c, MoneyUtils.formatDisplayDate(tx.date), MARGIN_L + 6f, y + 11.8f, 7.5f, false, TEXT_MUTED)
                text(c, tx.note.ifBlank { tx.category }, MARGIN_L + 68f, y + 11.8f, 8f, false, ESPRESSO, maxWidth = 188f)
                text(c, catCol, MARGIN_L + 262f, y + 11.8f, 7.6f, false, TEXT_MUTED, maxWidth = 110f)
                text(c, accName, MARGIN_L + 378f, y + 11.8f, 7.6f, false, TEXT_MUTED, maxWidth = 90f)
                text(c, amtStr, MARGIN_R - 6f, y + 11.8f, 8.2f, true, if (tx.isIncome) GREEN else ESPRESSO, Paint.Align.RIGHT)
                y += 17f
            }
        }

        // Finish final page
        page?.let { p ->
            canvas?.let { drawFooter(it, pageNum) }
            doc.finishPage(p)
        }
        return pageNum
    }
}
