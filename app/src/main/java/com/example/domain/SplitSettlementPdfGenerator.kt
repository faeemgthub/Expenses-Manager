package com.example.domain

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.data.SplitExpenseEntity
import com.example.data.SplitShareEntity
import java.io.File
import java.io.FileOutputStream

data class SettlementPdfBalanceRow(
    val memberName: String,
    val paidLabel: String,
    val shareLabel: String,
    val netLabel: String
)

data class SettlementPdfEntryRow(
    val headerLine: String,
    val amountLabel: String,
    val detailLine: String
)

data class SettlementPdfModel(
    val titleLine: String,
    val subtitleLine: String,
    val totalSpendLine: String,
    val splitBreakdownLine: String,
    val balanceRows: List<SettlementPdfBalanceRow>,
    val transferLines: List<String>,
    val entryRows: List<SettlementPdfEntryRow>
)

/**
 * Generates an on-device A4 Settlement Summary PDF for a Trip or Household split group
 * showing member balances, minimum settle-up transfers, and itemized expense log.
 */
object SplitSettlementPdfGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 40f

    fun buildSettlementModel(
        summary: SplitGroupSummary,
        expenses: List<SplitExpenseEntity>,
        shares: List<SplitShareEntity>,
        currency: String
    ): SettlementPdfModel {
        val groupTypeLabel = SplitGroupType.fromCode(summary.group.groupType).label
        val titleLine = "${summary.group.name} — Settlement Summary"
        val subtitleLine =
            "$groupTypeLabel · ${summary.members.size} members · Generated ${MoneyUtils.formatDisplayDate(MoneyUtils.todayYmd())}"
        val totalSpendLine = "Total Group Spend: ${MoneyUtils.formatMoney(summary.totalGroupSpend, currency)}"
        val splitBreakdownLine =
            "My Consumption Share: ${MoneyUtils.formatMoney(summary.myTotalConsumptionShare, currency)}   |   Others' Share (excl. from my spending): ${MoneyUtils.formatMoney(summary.friendsShareTotal, currency)}"

        val balanceRows = summary.memberBalances.map { mb ->
            val netLabel = when {
                mb.netBalance > 0.005 -> "+${MoneyUtils.formatMoney(mb.netBalance, currency)} owed"
                mb.netBalance < -0.005 -> "-${MoneyUtils.formatMoney(-mb.netBalance, currency)} owes"
                else -> "Settled"
            }
            SettlementPdfBalanceRow(
                memberName = mb.memberName.take(22),
                paidLabel = MoneyUtils.formatMoney(mb.totalPaid, currency),
                shareLabel = MoneyUtils.formatMoney(mb.fairShare, currency),
                netLabel = netLabel
            )
        }

        val transferLines = summary.suggestedTransfers.mapIndexed { idx, t ->
            "${idx + 1}. ${t.fromMember}  ->  ${t.toMember} :  ${MoneyUtils.formatMoney(t.amount, currency)}"
        }

        val groupExpenses = expenses
            .filter { it.groupId == summary.group.id }
            .sortedWith(compareByDescending<SplitExpenseEntity> { it.dateYmd }.thenByDescending { it.id })
        val sharesByExp = shares.filter { it.groupId == summary.group.id }.groupBy { it.expenseId }

        val entryRows = groupExpenses.map { exp ->
            val dateDisp = MoneyUtils.formatDisplayDate(exp.dateYmd)
            val modeLabel = SplitMode.fromCode(exp.splitMode).label
            val expShares = sharesByExp[exp.id].orEmpty()
            val detailLine = if (exp.splitMode.equals(SplitMode.SETTLEMENT.code, ignoreCase = true)) {
                val toName = expShares.firstOrNull()?.memberName ?: ""
                "Paid by ${exp.paidByMember} to $toName"
            } else {
                val shareTxt = expShares.joinToString(", ") { sh ->
                    "${sh.memberName}: ${MoneyUtils.formatMoney(sh.shareAmount, currency)}"
                }
                "Paid by ${exp.paidByMember} · $shareTxt"
            }
            SettlementPdfEntryRow(
                headerLine = "$dateDisp · ${exp.title.take(36)} ($modeLabel)",
                amountLabel = MoneyUtils.formatMoney(exp.totalAmount, currency),
                detailLine = detailLine.take(86)
            )
        }

        return SettlementPdfModel(
            titleLine = titleLine,
            subtitleLine = subtitleLine,
            totalSpendLine = totalSpendLine,
            splitBreakdownLine = splitBreakdownLine,
            balanceRows = balanceRows,
            transferLines = transferLines,
            entryRows = entryRows
        )
    }

    fun generateSettlementPdf(
        context: Context,
        summary: SplitGroupSummary,
        expenses: List<SplitExpenseEntity>,
        shares: List<SplitShareEntity>,
        currency: String
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = summary.group.name
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .take(36)
            .ifBlank { "group" }
        val file = File(dir, "settlement_${safeName}_${MoneyUtils.todayYmd()}.pdf")
        val model = buildSettlementModel(summary, expenses, shares, currency)

        val doc = PdfDocument()
        try {
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(28, 22, 18)
                textSize = 18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(100, 90, 82)
                textSize = 10f
            }
            val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(180, 95, 45)
                textSize = 12f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(34, 30, 27)
                textSize = 10.5f
            }
            val boldBodyPaint = Paint(bodyPaint).apply {
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val linePaint = Paint().apply {
                color = Color.rgb(222, 214, 206)
                strokeWidth = 1f
            }

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
            var canvas = page.canvas
            var y = MARGIN + 10f

            fun newPageIfNeeded(requiredHeight: Float) {
                if (y + requiredHeight > PAGE_H - MARGIN) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
                    canvas = page.canvas
                    y = MARGIN + 10f
                }
            }

            canvas.drawText(model.titleLine, MARGIN, y, titlePaint)
            y += 18f
            canvas.drawText(model.subtitleLine, MARGIN, y, subPaint)
            y += 12f
            canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, linePaint)
            y += 20f

            canvas.drawText("OVERVIEW", MARGIN, y, sectionPaint)
            y += 16f
            canvas.drawText(model.totalSpendLine, MARGIN, y, boldBodyPaint)
            y += 14f
            canvas.drawText(model.splitBreakdownLine, MARGIN, y, bodyPaint)
            y += 22f

            newPageIfNeeded(40f + model.balanceRows.size * 18f)
            canvas.drawText("MEMBER BALANCES", MARGIN, y, sectionPaint)
            y += 16f
            canvas.drawText("Member", MARGIN, y, boldBodyPaint)
            canvas.drawText("Paid", 220f, y, boldBodyPaint)
            canvas.drawText("Fair Share", 320f, y, boldBodyPaint)
            canvas.drawText("Net Balance", 435f, y, boldBodyPaint)
            y += 6f
            canvas.drawLine(MARGIN, y, PAGE_W - MARGIN, y, linePaint)
            y += 14f

            for (mb in model.balanceRows) {
                newPageIfNeeded(20f)
                canvas.drawText(mb.memberName, MARGIN, y, bodyPaint)
                canvas.drawText(mb.paidLabel, 220f, y, bodyPaint)
                canvas.drawText(mb.shareLabel, 320f, y, bodyPaint)
                canvas.drawText(mb.netLabel, 435f, y, boldBodyPaint)
                y += 16f
            }
            y += 14f

            newPageIfNeeded(40f + model.transferLines.size * 18f)
            canvas.drawText("MINIMUM TRANSFERS TO SETTLE UP", MARGIN, y, sectionPaint)
            y += 16f
            if (model.transferLines.isEmpty()) {
                canvas.drawText("All members are settled up.", MARGIN, y, bodyPaint)
                y += 18f
            } else {
                for (line in model.transferLines) {
                    newPageIfNeeded(20f)
                    canvas.drawText(line, MARGIN, y, boldBodyPaint)
                    y += 16f
                }
                y += 10f
            }

            newPageIfNeeded(40f)
            canvas.drawText("EXPENSES & SETTLEMENTS (${model.entryRows.size})", MARGIN, y, sectionPaint)
            y += 16f
            if (model.entryRows.isEmpty()) {
                canvas.drawText("No entries recorded yet.", MARGIN, y, bodyPaint)
            } else {
                for (row in model.entryRows) {
                    newPageIfNeeded(32f)
                    canvas.drawText(row.headerLine, MARGIN, y, boldBodyPaint)
                    canvas.drawText(row.amountLabel, 450f, y, boldBodyPaint)
                    y += 13f
                    canvas.drawText(row.detailLine, MARGIN + 8f, y, subPaint)
                    y += 16f
                }
            }

            doc.finishPage(page)
            FileOutputStream(file).use { out -> doc.writeTo(out) }
        } finally {
            doc.close()
        }
        return file
    }
}
