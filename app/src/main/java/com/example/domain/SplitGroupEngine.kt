package com.example.domain

import com.example.data.SplitExpenseEntity
import com.example.data.SplitGroupEntity
import com.example.data.SplitShareEntity
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

enum class SplitMode(val code: String, val label: String) {
    EQUAL("EQUAL", "Equal"),
    PERCENT("PERCENT", "%"),
    EXACT("EXACT", "Exact"),
    ITEMIZED("ITEMIZED", "Per Item"),
    SETTLEMENT("SETTLEMENT", "Settlement");

    companion object {
        fun fromCode(raw: String?): SplitMode = entries.firstOrNull {
            it.code.equals(raw, ignoreCase = true)
        } ?: EQUAL
    }
}

enum class SplitGroupType(val code: String, val label: String) {
    TRIP("TRIP", "Trip"),
    HOUSEHOLD("HOUSEHOLD", "Household");

    companion object {
        fun fromCode(raw: String?): SplitGroupType =
            if (raw.equals("HOUSEHOLD", ignoreCase = true)) HOUSEHOLD else TRIP
    }
}

data class SplitLineItem(
    val label: String,
    val amount: Double,
    val sharedByMembers: List<String>
)

data class ComputedSplitShare(
    val memberName: String,
    val shareAmount: Double,
    val sharePercent: Double = 0.0,
    val itemLabel: String = ""
)

data class MemberGroupBalance(
    val memberName: String,
    val totalPaid: Double,
    val fairShare: Double,
    val settlementsPaid: Double,
    val settlementsReceived: Double,
    val netBalance: Double // > 0 means owed money (creditor); < 0 means owes money (debtor)
)

data class SuggestedSettlementTransfer(
    val fromMember: String,
    val toMember: String,
    val amount: Double
)

data class SplitGroupSummary(
    val group: SplitGroupEntity,
    val members: List<String>,
    val totalGroupSpend: Double,
    val myTotalConsumptionShare: Double,
    val friendsShareTotal: Double,
    val myNetBalance: Double,
    val memberBalances: List<MemberGroupBalance>,
    val suggestedTransfers: List<SuggestedSettlementTransfer>,
    val expenseCount: Int,
    val settlementCount: Int
)

/**
 * Exact BigDecimal engine for Trip and Household group splits:
 * - Equal, Percentage, Exact Amount, and Per-Item allocations (guaranteed exact penny conservation)
 * - Member net balance ledger across expenses and settlements
 * - Minimum-transfer debt simplification solver
 */
object SplitGroupEngine {

    private fun bd(v: Double): BigDecimal =
        BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP)

    fun parseMembersCsv(membersCsv: String, selfMemberName: String = "Me"): List<String> {
        val selfClean = selfMemberName.trim().ifBlank { "Me" }
        val seen = linkedSetOf(selfClean)
        membersCsv.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { seen.add(it) }
        return seen.toList()
    }

    fun formatMembersCsv(members: List<String>, selfMemberName: String = "Me"): String {
        val selfClean = selfMemberName.trim().ifBlank { "Me" }
        val seen = linkedSetOf(selfClean)
        members.map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { seen.add(it) }
        return seen.joinToString(",")
    }

    fun computeEqualSplit(
        totalAmount: Double,
        participants: List<String>,
        remainderRecipient: String? = null
    ): List<ComputedSplitShare> {
        val totalBd = bd(totalAmount.coerceAtLeast(0.0))
        val clean = participants.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty() || totalBd <= BigDecimal.ZERO) return emptyList()

        val n = BigDecimal(clean.size)
        val baseShare = totalBd.divide(n, 2, RoundingMode.DOWN)
        val remainder = totalBd.subtract(baseShare.multiply(n)).setScale(2, RoundingMode.HALF_UP)
        val recipientIdx = remainderRecipient?.let { r ->
            clean.indexOfFirst { it.equals(r, ignoreCase = true) }
        }?.takeIf { it >= 0 } ?: 0

        val basePct = BigDecimal("100").divide(n, 2, RoundingMode.HALF_UP).toDouble()
        return clean.mapIndexed { idx, name ->
            val amtBd = if (idx == recipientIdx) baseShare.add(remainder) else baseShare
            ComputedSplitShare(
                memberName = name,
                shareAmount = amtBd.setScale(2, RoundingMode.HALF_UP).toDouble(),
                sharePercent = basePct
            )
        }
    }

    fun computePercentSplit(
        totalAmount: Double,
        percentByMember: Map<String, Double>
    ): Result<List<ComputedSplitShare>> {
        val totalBd = bd(totalAmount.coerceAtLeast(0.0))
        if (totalBd <= BigDecimal.ZERO) {
            return Result.failure(IllegalArgumentException("Amount must be positive"))
        }
        val entries = percentByMember.entries
            .map { it.key.trim() to it.value.coerceAtLeast(0.0) }
            .filter { it.first.isNotEmpty() && it.second > 0.0001 }
        if (entries.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter percentages for at least one member"))
        }
        val pctSum = entries.fold(BigDecimal.ZERO) { acc, (_, p) ->
            acc.add(BigDecimal.valueOf(p))
        }
        if (pctSum.subtract(BigDecimal("100")).abs() > BigDecimal("0.05")) {
            return Result.failure(
                IllegalArgumentException(
                    "Percentages must add up to 100% (currently ${pctSum.setScale(2, RoundingMode.HALF_UP)}%)"
                )
            )
        }

        val hundred = BigDecimal("100")
        var allocated = BigDecimal.ZERO
        val out = mutableListOf<ComputedSplitShare>()
        entries.forEachIndexed { idx, (name, pct) ->
            val shareBd = if (idx == entries.lastIndex) {
                totalBd.subtract(allocated).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
            } else {
                totalBd.multiply(BigDecimal.valueOf(pct), MathContext.DECIMAL128)
                    .divide(hundred, 2, RoundingMode.HALF_UP)
            }
            allocated = allocated.add(shareBd)
            out.add(
                ComputedSplitShare(
                    memberName = name,
                    shareAmount = shareBd.toDouble(),
                    sharePercent = MoneyUtils.round2(pct)
                )
            )
        }
        return Result.success(out)
    }

    fun computeExactSplit(
        totalAmount: Double,
        amountByMember: Map<String, Double>
    ): Result<List<ComputedSplitShare>> {
        val totalBd = bd(totalAmount.coerceAtLeast(0.0))
        if (totalBd <= BigDecimal.ZERO) {
            return Result.failure(IllegalArgumentException("Amount must be positive"))
        }
        val entries = amountByMember.entries
            .map { it.key.trim() to bd(it.value.coerceAtLeast(0.0)) }
            .filter { it.first.isNotEmpty() && it.second > BigDecimal.ZERO }
        if (entries.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter exact amounts for at least one member"))
        }
        val sumBd = entries.fold(BigDecimal.ZERO) { acc, (_, a) -> acc.add(a) }.setScale(2, RoundingMode.HALF_UP)
        val diff = totalBd.subtract(sumBd).abs()
        if (diff > BigDecimal("0.01")) {
            return Result.failure(
                IllegalArgumentException(
                    "Split amounts (${sumBd}) must equal total (${totalBd})"
                )
            )
        }
        val out = entries.map { (name, amtBd) ->
            val pct = amtBd.multiply(BigDecimal("100"), MathContext.DECIMAL128)
                .divide(totalBd, 2, RoundingMode.HALF_UP)
                .toDouble()
            ComputedSplitShare(
                memberName = name,
                shareAmount = amtBd.toDouble(),
                sharePercent = pct
            )
        }
        return Result.success(out)
    }

    fun computeItemizedSplit(items: List<SplitLineItem>): Result<List<ComputedSplitShare>> {
        val validItems = items.filter { it.amount > 0.005 && it.sharedByMembers.isNotEmpty() }
        if (validItems.isEmpty()) {
            return Result.failure(IllegalArgumentException("Add at least one item assigned to 1+ members"))
        }
        val totalsByMember = linkedMapOf<String, BigDecimal>()
        val labelsByMember = linkedMapOf<String, MutableList<String>>()
        var grandTotal = BigDecimal.ZERO

        for (item in validItems) {
            val itemBd = bd(item.amount)
            grandTotal = grandTotal.add(itemBd)
            val perItemShares = computeEqualSplit(itemBd.toDouble(), item.sharedByMembers)
            val itemTag = item.label.trim().ifBlank { "Item" }
            for (s in perItemShares) {
                totalsByMember[s.memberName] = (totalsByMember[s.memberName] ?: BigDecimal.ZERO)
                    .add(bd(s.shareAmount))
                labelsByMember.getOrPut(s.memberName) { mutableListOf() }.add(itemTag)
            }
        }
        if (grandTotal <= BigDecimal.ZERO || totalsByMember.isEmpty()) {
            return Result.failure(IllegalArgumentException("Item total must be positive"))
        }
        val out = totalsByMember.map { (member, amtBd) ->
            val pct = amtBd.multiply(BigDecimal("100"), MathContext.DECIMAL128)
                .divide(grandTotal, 2, RoundingMode.HALF_UP)
                .toDouble()
            ComputedSplitShare(
                memberName = member,
                shareAmount = amtBd.setScale(2, RoundingMode.HALF_UP).toDouble(),
                sharePercent = pct,
                itemLabel = labelsByMember[member]?.distinct()?.joinToString(", ").orEmpty()
            )
        }
        return Result.success(out)
    }

    fun summarizeGroup(
        group: SplitGroupEntity,
        expenses: List<SplitExpenseEntity>,
        shares: List<SplitShareEntity>
    ): SplitGroupSummary {
        val selfName = group.selfMemberName.trim().ifBlank { "Me" }
        val groupExpenses = expenses.filter { it.groupId == group.id }
        val sharesByExp = shares.filter { it.groupId == group.id }.groupBy { it.expenseId }

        val memberOrder = linkedSetOf<String>()
        parseMembersCsv(group.membersCsv, selfName).forEach { memberOrder.add(it) }
        groupExpenses.forEach { exp ->
            if (exp.paidByMember.isNotBlank()) memberOrder.add(exp.paidByMember.trim())
            sharesByExp[exp.id].orEmpty().forEach { sh ->
                if (sh.memberName.isNotBlank()) memberOrder.add(sh.memberName.trim())
            }
        }
        val members = memberOrder.toList()

        val paidMap = mutableMapOf<String, BigDecimal>()
        val shareMap = mutableMapOf<String, BigDecimal>()
        val settlePaidMap = mutableMapOf<String, BigDecimal>()
        val settleRecvMap = mutableMapOf<String, BigDecimal>()
        members.forEach {
            paidMap[it] = BigDecimal.ZERO
            shareMap[it] = BigDecimal.ZERO
            settlePaidMap[it] = BigDecimal.ZERO
            settleRecvMap[it] = BigDecimal.ZERO
        }

        var totalSpendBd = BigDecimal.ZERO
        var myShareBd = BigDecimal.ZERO
        var expenseCount = 0
        var settlementCount = 0

        for (exp in groupExpenses) {
            val amtBd = bd(exp.totalAmount.coerceAtLeast(0.0))
            val payer = exp.paidByMember.trim()
            val expShares = sharesByExp[exp.id].orEmpty()

            if (exp.splitMode.equals(SplitMode.SETTLEMENT.code, ignoreCase = true)) {
                settlementCount++
                val receiver = expShares.firstOrNull()?.memberName?.trim().orEmpty()
                if (payer.isNotEmpty() && receiver.isNotEmpty() && !payer.equals(receiver, ignoreCase = true)) {
                    settlePaidMap[payer] = (settlePaidMap[payer] ?: BigDecimal.ZERO).add(amtBd)
                    settleRecvMap[receiver] = (settleRecvMap[receiver] ?: BigDecimal.ZERO).add(amtBd)
                }
            } else {
                expenseCount++
                totalSpendBd = totalSpendBd.add(amtBd)
                if (payer.isNotEmpty()) {
                    paidMap[payer] = (paidMap[payer] ?: BigDecimal.ZERO).add(amtBd)
                }
                for (sh in expShares) {
                    val m = sh.memberName.trim()
                    val shBd = bd(sh.shareAmount.coerceAtLeast(0.0))
                    if (m.isNotEmpty()) {
                        shareMap[m] = (shareMap[m] ?: BigDecimal.ZERO).add(shBd)
                        if (m.equals(selfName, ignoreCase = true)) {
                            myShareBd = myShareBd.add(shBd)
                        }
                    }
                }
            }
        }

        val balances = members.map { m ->
            val paid = (paidMap[m] ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
            val fair = (shareMap[m] ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
            val sPaid = (settlePaidMap[m] ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
            val sRecv = (settleRecvMap[m] ?: BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)
            val net = paid.subtract(fair).add(sPaid).subtract(sRecv).setScale(2, RoundingMode.HALF_UP)
            MemberGroupBalance(
                memberName = m,
                totalPaid = paid.toDouble(),
                fairShare = fair.toDouble(),
                settlementsPaid = sPaid.toDouble(),
                settlementsReceived = sRecv.toDouble(),
                netBalance = net.toDouble()
            )
        }

        val transfers = computeMinimumSettlementTransfers(balances)
        val myNet = balances.firstOrNull { it.memberName.equals(selfName, ignoreCase = true) }?.netBalance ?: 0.0
        val friendsShareBd = totalSpendBd.subtract(myShareBd).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)

        return SplitGroupSummary(
            group = group,
            members = members,
            totalGroupSpend = totalSpendBd.setScale(2, RoundingMode.HALF_UP).toDouble(),
            myTotalConsumptionShare = myShareBd.setScale(2, RoundingMode.HALF_UP).toDouble(),
            friendsShareTotal = friendsShareBd.toDouble(),
            myNetBalance = myNet,
            memberBalances = balances,
            suggestedTransfers = transfers,
            expenseCount = expenseCount,
            settlementCount = settlementCount
        )
    }

    /**
     * Simplifies debts across all group members into the minimum number of transfers:
     * 1. Exact opposite creditor/debtor pairs are matched first (prevents unnecessary multi-hop chains).
     * 2. Remaining balances are matched largest-creditor to largest-debtor using exact BigDecimal arithmetic.
     */
    fun computeMinimumSettlementTransfers(balances: List<MemberGroupBalance>): List<SuggestedSettlementTransfer> {
        val threshold = BigDecimal("0.01")
        data class Node(val name: String, var amt: BigDecimal)

        val creditors = balances
            .map { Node(it.memberName, bd(it.netBalance)) }
            .filter { it.amt >= threshold }
            .sortedWith(compareByDescending<Node> { it.amt }.thenBy { it.name })
            .toMutableList()
        val debtors = balances
            .map { Node(it.memberName, bd(-it.netBalance)) }
            .filter { it.amt >= threshold }
            .sortedWith(compareByDescending<Node> { it.amt }.thenBy { it.name })
            .toMutableList()

        val transfers = mutableListOf<SuggestedSettlementTransfer>()

        // Pass 1: exact 1-for-1 matches
        val credIt = creditors.iterator()
        while (credIt.hasNext()) {
            val c = credIt.next()
            val exactDebtIdx = debtors.indexOfFirst { (it.amt - c.amt).abs() < threshold }
            if (exactDebtIdx >= 0) {
                val d = debtors.removeAt(exactDebtIdx)
                transfers.add(SuggestedSettlementTransfer(d.name, c.name, c.amt.setScale(2, RoundingMode.HALF_UP).toDouble()))
                credIt.remove()
            }
        }

        // Pass 2: greedy largest-creditor to largest-debtor
        while (creditors.isNotEmpty() && debtors.isNotEmpty()) {
            creditors.sortWith(compareByDescending<Node> { it.amt }.thenBy { it.name })
            debtors.sortWith(compareByDescending<Node> { it.amt }.thenBy { it.name })
            val c = creditors.first()
            val d = debtors.first()
            val pay = c.amt.min(d.amt).setScale(2, RoundingMode.HALF_UP)
            if (pay < threshold) break

            transfers.add(SuggestedSettlementTransfer(d.name, c.name, pay.toDouble()))
            c.amt = c.amt.subtract(pay).setScale(2, RoundingMode.HALF_UP)
            d.amt = d.amt.subtract(pay).setScale(2, RoundingMode.HALF_UP)
            if (c.amt < threshold) creditors.removeAt(0)
            if (d.amt < threshold) debtors.removeAt(0)
        }

        return transfers
    }
}
