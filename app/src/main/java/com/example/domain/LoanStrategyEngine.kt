package com.example.domain

import com.example.data.LoanEntity
import com.example.data.LoanRateChangeEntity
import com.example.data.TransactionEntity
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Calendar
import java.util.Locale
import kotlin.math.min

/**
 * Exact BigDecimal loan strategy, floating-rate recomputation, prepayment comparison,
 * "Prepay Next" ranking, and actual-vs-planned amortization overlay engine.
 */
object LoanStrategyEngine {

    private val MC = MathContext.DECIMAL128
    private val HUNDRED = BigDecimal("100")
    private val TWELVE_HUNDRED = BigDecimal("1200")
    private val EPSILON = BigDecimal("0.01")
    private const val MAX_MONTHS = 600

    data class PlannedMonthRow(
        val monthIndex: Int,
        val ym: String,
        val monthLabel: String,
        val appliedRatePct: Double,
        val payment: Double,
        val principalPart: Double,
        val interestPart: Double,
        val extraPaid: Double,
        val endingBalance: Double
    )

    data class ScheduleSimulationResult(
        val months: Int,
        val totalInterest: Double,
        val totalPaid: Double,
        val totalExtraPaid: Double,
        val payoffDateLabel: String,
        val effectiveInitialRatePct: Double,
        val emiCoversInterest: Boolean,
        val rows: List<PlannedMonthRow>
    )

    data class PrepaymentModeResult(
        val modeLabel: String,
        val newEmi: Double,
        val monthlyEmiReduction: Double,
        val newMonths: Int,
        val monthsSaved: Int,
        val newTotalInterest: Double,
        val grossInterestSaved: Double,
        val totalFees: Double,
        val netSavings: Double,
        val newPayoffDateLabel: String
    )

    data class PrepaymentSideBySide(
        val extraAmount: Double,
        val baselineMonths: Int,
        val baselineInterest: Double,
        val reduceTenure: PrepaymentModeResult,
        val reduceEmi: PrepaymentModeResult
    )

    data class PrepayNextLoanOption(
        val rankByRate: Int,
        val loan: LoanEntity,
        val effectiveRatePct: Double,
        val baselineInterest: Double,
        val baselineMonths: Int,
        val interestSaved: Double,
        val feesPaid: Double,
        val netSavings: Double,
        val monthsSaved: Int,
        val newPayoffDateLabel: String,
        val isBestChoice: Boolean,
        val note: String
    )

    data class PrepayNextAdvice(
        val extraAmount: Double,
        val isMonthly: Boolean,
        val rankedOptions: List<PrepayNextLoanOption>,
        val bestLoanId: Long?,
        val summary: String
    )

    data class AmortizationOverlayRow(
        val key: String,
        val ym: String,
        val monthLabel: String,
        val isCurrentMonth: Boolean,
        val isPastOrLogged: Boolean,
        val plannedPayment: Double,
        val plannedPrincipal: Double,
        val plannedInterest: Double,
        val plannedEndingBalance: Double,
        val appliedRatePct: Double,
        val actualPayment: Double?,
        val actualPrincipal: Double?,
        val actualInterest: Double?,
        val actualDateYmd: String?,
        val actualIsEstimated: Boolean
    )

    fun parseYm(ymdOrYm: String): Pair<Int, Int>? {
        val clean = ymdOrYm.trim()
        if (clean.length < 7) return null
        val y = clean.substring(0, 4).toIntOrNull() ?: return null
        val m = clean.substring(5, 7).toIntOrNull() ?: return null
        if (y !in 1900..2200 || m !in 1..12) return null
        return y to (m - 1) // 0-based month
    }

    fun addMonthsToYm(year: Int, monthZeroBased: Int, offsetMonths: Int): Pair<Int, Int> {
        val total = year * 12 + monthZeroBased + offsetMonths
        val ny = Math.floorDiv(total, 12)
        val nm = ((total % 12) + 12) % 12
        return ny to nm
    }

    fun formatMonthShortYear(year: Int, monthZeroBased: Int): String {
        val c = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return String.format(Locale.US, "%tb %tY", c, c)
    }

    /**
     * Resolves the annual interest rate active for [loan] on [asOfYmd], considering dated floating-rate
     * changes up to and including [asOfYmd]. Past entries before a change remain unaffected.
     */
    fun resolveEffectiveRatePct(
        loan: LoanEntity,
        rateChanges: List<LoanRateChangeEntity>,
        asOfYmd: String = MoneyUtils.todayYmd()
    ): Double {
        val cutoff = asOfYmd.trim().take(10).ifBlank { MoneyUtils.todayYmd() }
        val applicable = rateChanges
            .asSequence()
            .filter { it.loanId == loan.id && it.effectiveDateYmd.trim().length >= 7 }
            .sortedWith(compareBy<LoanRateChangeEntity> { it.effectiveDateYmd.trim().take(10) }.thenBy { it.id })
            .lastOrNull { change ->
                val d = change.effectiveDateYmd.trim().take(10)
                if (d.length == 7) d <= cutoff.take(7) else d <= cutoff
            }
        return MoneyUtils.round2((applicable?.newAnnualRatePct ?: loan.interestRate).coerceAtLeast(0.0))
    }

    private fun resolveRateForMonth(
        loan: LoanEntity,
        rateChanges: List<LoanRateChangeEntity>,
        monthYm: String,
        asOfYmd: String
    ): Double {
        val (y, m0) = parseYm(monthYm) ?: return loan.interestRate.coerceAtLeast(0.0)
        val endDay = MoneyUtils.daysInMonthExact(y, m0 + 1)
        val monthEndYmd = MoneyUtils.formatYmd(y, m0, endDay)
        // Only rate changes active on or before monthEndYmd take effect in this month.
        val sorted = rateChanges
            .asSequence()
            .filter { it.loanId == loan.id && it.effectiveDateYmd.trim().length >= 7 }
            .sortedWith(compareBy<LoanRateChangeEntity> { it.effectiveDateYmd.trim().take(10) }.thenBy { it.id })
            .toList()
        if (sorted.isEmpty()) return loan.interestRate.coerceAtLeast(0.0)

        val match = sorted.lastOrNull { change ->
            val d = change.effectiveDateYmd.trim().take(10)
            if (d.length == 7) d <= monthYm else d <= monthEndYmd
        }
        return (match?.newAnnualRatePct ?: loan.interestRate).coerceAtLeast(0.0)
    }

    private fun roundBd2(value: BigDecimal): BigDecimal =
        value.setScale(2, RoundingMode.HALF_UP)

    /**
     * Simulates future loan amortization starting from [loan.outstanding] using exact BigDecimal arithmetic,
     * applying dated [rateChanges] as each future month arrives, optional lump-sum [initialPrepayment],
     * optional recurring [monthlyExtra], and optional [emiOverride].
     */
    fun simulateFutureSchedule(
        loan: LoanEntity,
        rateChanges: List<LoanRateChangeEntity> = emptyList(),
        initialPrepayment: Double = 0.0,
        monthlyExtra: Double = 0.0,
        emiOverride: Double? = null,
        asOfYmd: String = MoneyUtils.todayYmd(),
        startOffsetMonths: Int = 1,
        settleRoundingAtMonth: Int? = null
    ): ScheduleSimulationResult {
        val baseParsed = parseYm(asOfYmd) ?: MoneyUtils.currentYearMonth()
        val initialRate = resolveEffectiveRatePct(loan, rateChanges, asOfYmd)

        val startingBal = BigDecimal.valueOf(loan.outstanding.coerceAtLeast(0.0))
        val prepayBd = BigDecimal.valueOf(initialPrepayment.coerceAtLeast(0.0)).min(startingBal)
        var rem = roundBd2(startingBal.subtract(prepayBd))
        val extraMonthlyBd = BigDecimal.valueOf(monthlyExtra.coerceAtLeast(0.0))
        val baseEmi = BigDecimal.valueOf((emiOverride ?: loan.emi).coerceAtLeast(0.0))

        if (rem <= EPSILON) {
            return ScheduleSimulationResult(
                months = 0,
                totalInterest = 0.0,
                totalPaid = roundBd2(prepayBd).toDouble(),
                totalExtraPaid = roundBd2(prepayBd).toDouble(),
                payoffDateLabel = "Paid off immediately",
                effectiveInitialRatePct = initialRate,
                emiCoversInterest = true,
                rows = emptyList()
            )
        }

        val firstRateBd = BigDecimal.valueOf(initialRate)
        val firstMonthInterest = roundBd2(rem.multiply(firstRateBd, MC).divide(TWELVE_HUNDRED, MC))
        val effectiveFirstInstallment = baseEmi.add(extraMonthlyBd)
        val coversFirst = effectiveFirstInstallment > BigDecimal.ZERO &&
            (firstRateBd <= BigDecimal.ZERO || effectiveFirstInstallment > firstMonthInterest.add(EPSILON))

        if (!coversFirst) {
            return ScheduleSimulationResult(
                months = 0,
                totalInterest = 0.0,
                totalPaid = 0.0,
                totalExtraPaid = roundBd2(prepayBd).toDouble(),
                payoffDateLabel = "EMI below interest",
                effectiveInitialRatePct = initialRate,
                emiCoversInterest = false,
                rows = emptyList()
            )
        }

        var months = 0
        var totalInterest = BigDecimal.ZERO
        var totalPaid = prepayBd
        var totalExtraPaid = prepayBd
        val rows = mutableListOf<PlannedMonthRow>()

        while (rem > EPSILON && months < MAX_MONTHS) {
            months++
            val offset = (startOffsetMonths - 1) + months
            val (y, m0) = addMonthsToYm(baseParsed.first, baseParsed.second, offset)
            val ym = MoneyUtils.yearMonthKey(y, m0)
            val activeRate = resolveRateForMonth(loan, rateChanges, ym, asOfYmd)
            val rateBd = BigDecimal.valueOf(activeRate)
            val interest = roundBd2(rem.multiply(rateBd, MC).divide(TWELVE_HUNDRED, MC))

            val regularPrincipalCap = baseEmi.subtract(interest).max(BigDecimal.ZERO)
            var principalPaid = regularPrincipalCap.min(rem)
            val afterRegular = rem.subtract(principalPaid)
            if (settleRoundingAtMonth != null && months == settleRoundingAtMonth && afterRegular > BigDecimal.ZERO && afterRegular <= BigDecimal("2.00")) {
                principalPaid = rem
            }
            val remAfterRegular = rem.subtract(principalPaid)

            val extraApplied = if (remAfterRegular > BigDecimal.ZERO && extraMonthlyBd > BigDecimal.ZERO) {
                extraMonthlyBd.min(remAfterRegular)
            } else BigDecimal.ZERO

            principalPaid = principalPaid.add(extraApplied)
            rem = roundBd2(rem.subtract(principalPaid).max(BigDecimal.ZERO))

            val payment = roundBd2(principalPaid.add(interest))
            totalInterest = totalInterest.add(interest)
            totalPaid = totalPaid.add(payment)
            totalExtraPaid = totalExtraPaid.add(extraApplied)

            rows.add(
                PlannedMonthRow(
                    monthIndex = months,
                    ym = ym,
                    monthLabel = formatMonthShortYear(y, m0),
                    appliedRatePct = MoneyUtils.round2(activeRate),
                    payment = payment.toDouble(),
                    principalPart = roundBd2(principalPaid).toDouble(),
                    interestPart = interest.toDouble(),
                    extraPaid = roundBd2(extraApplied).toDouble(),
                    endingBalance = rem.toDouble()
                )
            )
        }

        val lastYm = rows.lastOrNull()?.monthLabel ?: "Paid off"
        return ScheduleSimulationResult(
            months = months,
            totalInterest = roundBd2(totalInterest).toDouble(),
            totalPaid = roundBd2(totalPaid).toDouble(),
            totalExtraPaid = roundBd2(totalExtraPaid).toDouble(),
            payoffDateLabel = if (rem > EPSILON) "600+ mos" else lastYm,
            effectiveInitialRatePct = initialRate,
            emiCoversInterest = true,
            rows = rows
        )
    }

    /** Computes standard exact annuity EMI for principal [principal], [annualRatePct], over [months]. */
    fun computeExactEmi(principal: Double, annualRatePct: Double, months: Int): Double {
        if (principal <= 0.01 || months <= 0) return 0.0
        val p = BigDecimal.valueOf(principal)
        if (annualRatePct <= 0.0) {
            return roundBd2(p.divide(BigDecimal.valueOf(months.toLong()), MC)).toDouble()
        }
        val r = BigDecimal.valueOf(annualRatePct).divide(TWELVE_HUNDRED, MC)
        val onePlusR = BigDecimal.ONE.add(r, MC)
        val factor = onePlusR.pow(months, MC)
        val numerator = p.multiply(r, MC).multiply(factor, MC)
        val denominator = factor.subtract(BigDecimal.ONE, MC)
        if (denominator <= BigDecimal.ZERO) return roundBd2(p).toDouble()
        return roundBd2(numerator.divide(denominator, MC)).toDouble()
    }

    /**
     * Compares prepayment options side-by-side for [loan]:
     * 1) Reduce Tenure (keep EMI constant)
     * 2) Reduce EMI (keep remaining tenure constant)
     * Includes optional foreclosure charge % and processing fee.
     */
    fun comparePrepaymentModes(
        loan: LoanEntity,
        extraAmount: Double,
        rateChanges: List<LoanRateChangeEntity> = emptyList(),
        foreclosureChargePct: Double = loan.foreclosureChargePct,
        processingFee: Double = loan.processingFee,
        asOfYmd: String = MoneyUtils.todayYmd()
    ): PrepaymentSideBySide? {
        if (loan.outstanding <= 0.01 || loan.emi <= 0.0 || extraAmount <= 0.0) return null
        val base = simulateFutureSchedule(loan, rateChanges, asOfYmd = asOfYmd)
        if (!base.emiCoversInterest || base.months <= 0) return null

        val appliedExtra = min(extraAmount, loan.outstanding)
        val feePct = foreclosureChargePct.coerceAtLeast(0.0)
        val procFee = processingFee.coerceAtLeast(0.0)
        val totalFees = BigDecimal.valueOf(procFee)
            .add(
                BigDecimal.valueOf(appliedExtra)
                    .multiply(BigDecimal.valueOf(feePct), MC)
                    .divide(HUNDRED, MC)
            )
            .setScale(2, RoundingMode.HALF_UP)
            .toDouble()

        // Option 1: Reduce Tenure (EMI stays constant)
        val tenureSim = simulateFutureSchedule(
            loan = loan,
            rateChanges = rateChanges,
            initialPrepayment = appliedExtra,
            asOfYmd = asOfYmd
        )
        val tenureGrossSaved = MoneyUtils.subMoney(base.totalInterest, tenureSim.totalInterest).coerceAtLeast(0.0)
        val tenureResult = PrepaymentModeResult(
            modeLabel = "Reduce Tenure",
            newEmi = if (tenureSim.months == 0) 0.0 else MoneyUtils.round2(loan.emi),
            monthlyEmiReduction = if (tenureSim.months == 0) MoneyUtils.round2(loan.emi) else 0.0,
            newMonths = tenureSim.months,
            monthsSaved = (base.months - tenureSim.months).coerceAtLeast(0),
            newTotalInterest = tenureSim.totalInterest,
            grossInterestSaved = tenureGrossSaved,
            totalFees = totalFees,
            netSavings = MoneyUtils.subMoney(tenureGrossSaved, totalFees),
            newPayoffDateLabel = tenureSim.payoffDateLabel
        )

        // Option 2: Reduce EMI (Tenure stays at base.months)
        val newPrincipal = MoneyUtils.subMoney(loan.outstanding, appliedExtra).coerceAtLeast(0.0)
        val activeRate = resolveEffectiveRatePct(loan, rateChanges, asOfYmd)
        val reducedEmiRaw = if (newPrincipal <= 0.01) 0.0 else computeExactEmi(newPrincipal, activeRate, base.months)
        val reducedEmi = if (reducedEmiRaw <= 0.0) 0.0 else min(loan.emi, reducedEmiRaw)
        val emiSim = if (newPrincipal <= 0.01) {
            tenureSim
        } else {
            simulateFutureSchedule(
                loan = loan,
                rateChanges = rateChanges,
                initialPrepayment = appliedExtra,
                emiOverride = reducedEmi,
                asOfYmd = asOfYmd,
                settleRoundingAtMonth = base.months
            )
        }
        val emiGrossSaved = MoneyUtils.subMoney(base.totalInterest, emiSim.totalInterest).coerceAtLeast(0.0)
        val emiResult = PrepaymentModeResult(
            modeLabel = "Reduce EMI",
            newEmi = MoneyUtils.round2(reducedEmi),
            monthlyEmiReduction = MoneyUtils.subMoney(loan.emi, reducedEmi).coerceAtLeast(0.0),
            newMonths = emiSim.months,
            monthsSaved = (base.months - emiSim.months).coerceAtLeast(0),
            newTotalInterest = emiSim.totalInterest,
            grossInterestSaved = emiGrossSaved,
            totalFees = totalFees,
            netSavings = MoneyUtils.subMoney(emiGrossSaved, totalFees),
            newPayoffDateLabel = emiSim.payoffDateLabel
        )

        return PrepaymentSideBySide(
            extraAmount = MoneyUtils.round2(appliedExtra),
            baselineMonths = base.months,
            baselineInterest = base.totalInterest,
            reduceTenure = tenureResult,
            reduceEmi = emiResult
        )
    }

    /**
     * "Prepay Next" Advisor: ranks active loans by interest rate and calculates exact interest saved,
     * months saved, fees, and net savings for a chosen extra amount (one-time or monthly).
     */
    fun advisePrepayNext(
        loans: List<LoanEntity>,
        rateChanges: List<LoanRateChangeEntity> = emptyList(),
        extraAmount: Double,
        isMonthly: Boolean = false,
        foreclosureChargePctOverride: Double? = null,
        processingFeeOverride: Double? = null,
        asOfYmd: String = MoneyUtils.todayYmd()
    ): PrepayNextAdvice {
        val safeExtra = MoneyUtils.round2(extraAmount.coerceAtLeast(0.0))
        val active = loans.filter { it.outstanding > 0.01 && it.emi > 0.0 }
        if (active.isEmpty() || safeExtra <= 0.0) {
            return PrepayNextAdvice(
                extraAmount = safeExtra,
                isMonthly = isMonthly,
                rankedOptions = emptyList(),
                bestLoanId = null,
                summary = if (active.isEmpty()) "No active loans with outstanding balance." else "Enter a positive extra amount to rank your loans."
            )
        }

        val candidates = active.map { loan ->
            val effectiveRate = resolveEffectiveRatePct(loan, rateChanges, asOfYmd)
            val base = simulateFutureSchedule(loan, rateChanges, asOfYmd = asOfYmd)
            val feePct = (foreclosureChargePctOverride ?: loan.foreclosureChargePct).coerceAtLeast(0.0)
            val procFee = (processingFeeOverride ?: loan.processingFee).coerceAtLeast(0.0)

            val sim = if (!base.emiCoversInterest) {
                null
            } else if (isMonthly) {
                simulateFutureSchedule(loan, rateChanges, monthlyExtra = safeExtra, asOfYmd = asOfYmd)
            } else {
                simulateFutureSchedule(loan, rateChanges, initialPrepayment = min(safeExtra, loan.outstanding), asOfYmd = asOfYmd)
            }

            val grossSaved = if (sim != null) MoneyUtils.subMoney(base.totalInterest, sim.totalInterest).coerceAtLeast(0.0) else 0.0
            val extraBaseForPct = if (sim != null) sim.totalExtraPaid else min(safeExtra, loan.outstanding)
            val fees = BigDecimal.valueOf(procFee)
                .add(BigDecimal.valueOf(extraBaseForPct).multiply(BigDecimal.valueOf(feePct), MC).divide(HUNDRED, MC))
                .setScale(2, RoundingMode.HALF_UP)
                .toDouble()
            val netSavings = MoneyUtils.subMoney(grossSaved, fees)
            val monthsSaved = if (sim != null) (base.months - sim.months).coerceAtLeast(0) else 0
            val newPayoff = sim?.payoffDateLabel ?: "EMI below interest"
            val note = when {
                !base.emiCoversInterest -> "Current EMI does not cover monthly interest"
                fees > grossSaved && fees > 0.0 -> "Fees exceed interest savings — consider fee-free loan"
                !isMonthly && safeExtra >= loan.outstanding -> "Closes this loan immediately"
                else -> "Saves ${MoneyUtils.round2(effectiveRate)}% APR interest"
            }

            PrepayNextLoanOption(
                rankByRate = 0,
                loan = loan,
                effectiveRatePct = effectiveRate,
                baselineInterest = base.totalInterest,
                baselineMonths = base.months,
                interestSaved = grossSaved,
                feesPaid = fees,
                netSavings = netSavings,
                monthsSaved = monthsSaved,
                newPayoffDateLabel = newPayoff,
                isBestChoice = false,
                note = note
            )
        }.sortedWith(
            compareByDescending<PrepayNextLoanOption> { it.effectiveRatePct }
                .thenByDescending { it.netSavings }
                .thenBy { it.loan.outstanding }
        )

        val bestId = candidates
            .filter { it.interestSaved > 0.0 || it.monthsSaved > 0 }
            .maxWithOrNull(compareBy<PrepayNextLoanOption> { it.netSavings }.thenBy { it.effectiveRatePct }.thenBy { it.monthsSaved })
            ?.loan?.id

        val ranked = candidates.mapIndexed { idx, opt ->
            opt.copy(
                rankByRate = idx + 1,
                isBestChoice = opt.loan.id == bestId
            )
        }
        val bestOpt = ranked.firstOrNull { it.isBestChoice }
        val summary = if (bestOpt != null) {
            "Best choice: ${bestOpt.loan.name} (${bestOpt.effectiveRatePct}% p.a.)"
        } else {
            "Review EMI coverage and prepayment fees below."
        }

        return PrepayNextAdvice(
            extraAmount = safeExtra,
            isMonthly = isMonthly,
            rankedOptions = ranked,
            bestLoanId = bestId,
            summary = summary
        )
    }

    /**
     * Builds an amortization view for [loan] combining historical logged EMI/prepayment transactions
     * with the recomputed future planned schedule, highlighting [todayYmd]'s current month.
     */
    fun buildAmortizationOverlay(
        loan: LoanEntity,
        transactions: List<TransactionEntity>,
        rateChanges: List<LoanRateChangeEntity> = emptyList(),
        todayYmd: String = MoneyUtils.todayYmd()
    ): List<AmortizationOverlayRow> {
        val currentYm = todayYmd.trim().take(7)
        val currentParsed = parseYm(todayYmd) ?: MoneyUtils.currentYearMonth()

        val loanPayments = transactions
            .distinctBy { it.id }
            .filter { tx ->
                !tx.isIncome && (
                    FinancialAnalyticsEngine.extractLoanIdFromTags(tx.tags) == loan.id ||
                        (tx.note.contains(loan.name, ignoreCase = true) &&
                            FinancialAnalyticsEngine.classifyTransaction(tx) == TransactionKind.LOAN_EMI_REPAYMENT)
                    )
            }
            .sortedWith(compareBy<TransactionEntity> { it.date.trim().take(10) }.thenBy { it.id })

        val actualByYm = loanPayments.groupBy { it.date.trim().take(7) }
        val actualInCurrentMonth = actualByYm[currentYm].orEmpty()

        // Planned future schedule: if current month already has an actual logged payment, start planned at +1 month;
        // otherwise start planned at month 0 (current month) so current month shows its upcoming planned EMI.
        val futureStartOffset = if (actualInCurrentMonth.isNotEmpty() || loan.outstanding <= 0.01) 1 else 0
        val plannedSim = if (loan.outstanding > 0.01) {
            simulateFutureSchedule(
                loan = loan,
                rateChanges = rateChanges,
                asOfYmd = todayYmd,
                startOffsetMonths = futureStartOffset
            )
        } else {
            ScheduleSimulationResult(0, 0.0, 0.0, 0.0, "Paid off", loan.interestRate, true, emptyList())
        }
        val plannedByYm = plannedSim.rows.associateBy { it.ym }

        val result = mutableListOf<AmortizationOverlayRow>()

        // 1. Historical + Current actual months
        val pastAndCurrentYms = actualByYm.keys
            .filter { it.length == 7 && it <= currentYm }
            .sorted()

        for (ym in pastAndCurrentYms) {
            val txs = actualByYm[ym].orEmpty()
            val totalActual = MoneyUtils.round2(txs.sumOf { it.amount })
            val splits = txs.map { FinancialAnalyticsEngine.splitLoanEmiPaymentDetailed(it, listOf(loan)) }
            val actualPrin = MoneyUtils.round2(splits.sumOf { it.principal })
            val actualInt = MoneyUtils.round2(splits.sumOf { it.interest })
            val anyEstimated = splits.any { it.isEstimated }
            val parsed = parseYm(ym)
            val label = if (parsed != null) formatMonthShortYear(parsed.first, parsed.second) else ym
            val plannedRow = plannedByYm[ym]
            val balAfter = txs.lastOrNull()?.tags
                ?.split(",")
                ?.firstOrNull { it.trim().startsWith("bal_after:", ignoreCase = true) }
                ?.trim()
                ?.substringAfter(":")
                ?.toDoubleOrNull()
                ?: plannedRow?.endingBalance
                ?: if (ym == currentYm) loan.outstanding else 0.0
            val rateForYm = resolveRateForMonth(loan, rateChanges, ym, todayYmd)

            result.add(
                AmortizationOverlayRow(
                    key = "act_$ym",
                    ym = ym,
                    monthLabel = label,
                    isCurrentMonth = ym == currentYm,
                    isPastOrLogged = true,
                    plannedPayment = plannedRow?.payment ?: MoneyUtils.round2(loan.emi),
                    plannedPrincipal = plannedRow?.principalPart ?: 0.0,
                    plannedInterest = plannedRow?.interestPart ?: 0.0,
                    plannedEndingBalance = MoneyUtils.round2(balAfter),
                    appliedRatePct = MoneyUtils.round2(rateForYm),
                    actualPayment = totalActual,
                    actualPrincipal = actualPrin,
                    actualInterest = actualInt,
                    actualDateYmd = txs.lastOrNull()?.date?.trim()?.take(10),
                    actualIsEstimated = anyEstimated
                )
            )
        }

        // 2. Planned rows (current month if unpaid + future months)
        for (row in plannedSim.rows) {
            if (pastAndCurrentYms.contains(row.ym)) continue
            result.add(
                AmortizationOverlayRow(
                    key = "plan_${row.ym}",
                    ym = row.ym,
                    monthLabel = row.monthLabel,
                    isCurrentMonth = row.ym == currentYm,
                    isPastOrLogged = false,
                    plannedPayment = row.payment,
                    plannedPrincipal = row.principalPart,
                    plannedInterest = row.interestPart,
                    plannedEndingBalance = row.endingBalance,
                    appliedRatePct = row.appliedRatePct,
                    actualPayment = null,
                    actualPrincipal = null,
                    actualInterest = null,
                    actualDateYmd = null,
                    actualIsEstimated = false
                )
            )
        }

        // Ensure current month appears highlighted even if EMI covers nothing or loan was just paid off
        if (result.none { it.isCurrentMonth } && loan.outstanding > 0.01) {
            val rateNow = resolveEffectiveRatePct(loan, rateChanges, todayYmd)
            val monthlyInt = MoneyUtils.round2(loan.outstanding * rateNow / 1200.0)
            val estPrin = MoneyUtils.subMoney(loan.emi, monthlyInt).coerceAtLeast(0.0)
            result.add(
                0,
                AmortizationOverlayRow(
                    key = "cur_$currentYm",
                    ym = currentYm,
                    monthLabel = formatMonthShortYear(currentParsed.first, currentParsed.second),
                    isCurrentMonth = true,
                    isPastOrLogged = false,
                    plannedPayment = MoneyUtils.round2(loan.emi),
                    plannedPrincipal = estPrin,
                    plannedInterest = monthlyInt,
                    plannedEndingBalance = loan.outstanding,
                    appliedRatePct = rateNow,
                    actualPayment = null,
                    actualPrincipal = null,
                    actualInterest = null,
                    actualDateYmd = null,
                    actualIsEstimated = false
                )
            )
            result.sortBy { it.ym }
        }

        return result
    }
}
