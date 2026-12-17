package com.example

import com.example.data.LoanEntity
import com.example.data.LoanRateChangeEntity
import com.example.data.TransactionEntity
import com.example.domain.LoanStrategyEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmarterDebtStrategyTest {

    @Test
    fun exactAnnuityEmiAndBaselineScheduleMatchKnownFigures() {
        // Known textbook loan: ₹1,00,000 at 12% p.a. for 12 months => EMI = ₹8,884.88
        val emi = LoanStrategyEngine.computeExactEmi(principal = 100_000.0, annualRatePct = 12.0, months = 12)
        assertEquals(8884.88, emi, 0.01)

        val loan = LoanEntity(
            id = 1L,
            name = "Personal Loan",
            originalAmount = 100_000.0,
            outstanding = 100_000.0,
            emi = 8884.88,
            interestRate = 12.0,
            dueDay = 5
        )
        val baseline = LoanStrategyEngine.simulateFutureSchedule(loan = loan, asOfYmd = "2026-01-01")
        assertTrue(baseline.emiCoversInterest)
        assertEquals(12, baseline.months)
        // Month 1 interest = 100000 * 1% = 1000.00, ending balance = 92115.12
        assertEquals(1000.00, baseline.rows.first().interestPart, 0.01)
        assertEquals(7884.88, baseline.rows.first().principalPart, 0.01)
        assertEquals(92115.12, baseline.rows.first().endingBalance, 0.01)
        // Total interest across 12 EMIs = 12 * 8884.88 - 100000 (+ rounding dust ~0.04) = 6618.52..6618.60
        assertEquals(6618.52, baseline.totalInterest, 0.15)
        assertEquals(0.0, baseline.rows.last().endingBalance, 0.01)
    }

    @Test
    fun comparePrepaymentModesSideBySideReduceTenureVsReduceEmiWithFees() {
        val loan = LoanEntity(
            id = 1L,
            name = "Car Loan",
            originalAmount = 100_000.0,
            outstanding = 100_000.0,
            emi = 8884.88,
            interestRate = 12.0,
            dueDay = 10,
            foreclosureChargePct = 2.0,
            processingFee = 250.0
        )

        // Prepay ₹50,000 today -> new balance = ₹50,000.
        // Expected fees = 2% of 50,000 (=1,000) + 250 = ₹1,250.00
        // Option 1 (Reduce Tenure): ₹50,000 at 12% with ₹8,884.88 EMI pays off in 6 months.
        // Option 2 (Reduce EMI): ₹50,000 over 12 months => EMI = ₹4,442.44 (exactly 50% reduction).
        val comparison = LoanStrategyEngine.comparePrepaymentModes(
            loan = loan,
            extraAmount = 50_000.0,
            asOfYmd = "2026-01-01"
        )
        assertNotNull(comparison)
        comparison!!

        assertEquals(12, comparison.baselineMonths)
        assertEquals(1250.0, comparison.reduceTenure.totalFees, 0.01)
        assertEquals(1250.0, comparison.reduceEmi.totalFees, 0.01)

        // Reduce Tenure assertions
        assertEquals(8884.88, comparison.reduceTenure.newEmi, 0.01)
        assertEquals(6, comparison.reduceTenure.newMonths)
        assertEquals(6, comparison.reduceTenure.monthsSaved)
        // Month-by-month interest on 50k @ 12% with 8884.88 EMI is 1725.37 -> gross saved = 6618.53 - 1725.37 = 4893.16
        assertEquals(4893.16, comparison.reduceTenure.grossInterestSaved, 0.05)
        assertEquals(comparison.reduceTenure.grossInterestSaved - 1250.0, comparison.reduceTenure.netSavings, 0.02)

        // Reduce EMI assertions
        assertEquals(4442.44, comparison.reduceEmi.newEmi, 0.01)
        assertEquals(4442.44, comparison.reduceEmi.monthlyEmiReduction, 0.02)
        assertEquals(12, comparison.reduceEmi.newMonths)
        assertEquals(0, comparison.reduceEmi.monthsSaved)
        assertTrue(
            "Reduce Tenure (${comparison.reduceTenure.grossInterestSaved}) must save more gross interest than Reduce EMI (${comparison.reduceEmi.grossInterestSaved})",
            comparison.reduceTenure.grossInterestSaved > comparison.reduceEmi.grossInterestSaved
        )
    }

    @Test
    fun prepayNextAdvisorRanksByRateAndAccountsForFeesOneTimeAndMonthly() {
        val highRateLoan = LoanEntity(
            id = 1L, name = "Personal Loan", originalAmount = 100_000.0,
            outstanding = 100_000.0, emi = 8884.88, interestRate = 12.0, dueDay = 5
        )
        val lowRateLoan = LoanEntity(
            id = 2L, name = "Home Loan", originalAmount = 100_000.0,
            outstanding = 100_000.0, emi = 8700.00, interestRate = 8.0, dueDay = 10
        )

        // 1) One-time extra ₹25,000 without fees -> higher-rate Personal Loan is rank #1 & Best Choice
        val oneTime = LoanStrategyEngine.advisePrepayNext(
            loans = listOf(lowRateLoan, highRateLoan),
            extraAmount = 25_000.0,
            isMonthly = false,
            asOfYmd = "2026-01-01"
        )
        assertEquals(2, oneTime.rankedOptions.size)
        assertEquals(1L, oneTime.rankedOptions[0].loan.id)
        assertEquals(1, oneTime.rankedOptions[0].rankByRate)
        assertEquals(2L, oneTime.rankedOptions[1].loan.id)
        assertEquals(2, oneTime.rankedOptions[1].rankByRate)
        assertEquals(1L, oneTime.bestLoanId)
        assertTrue(oneTime.rankedOptions[0].interestSaved > oneTime.rankedOptions[1].interestSaved)

        // 2) Monthly extra ₹2,000 without fees -> Personal Loan yields higher interest savings & Best Choice
        val monthly = LoanStrategyEngine.advisePrepayNext(
            loans = listOf(lowRateLoan, highRateLoan),
            extraAmount = 2_000.0,
            isMonthly = true,
            asOfYmd = "2026-01-01"
        )
        assertEquals(1L, monthly.bestLoanId)
        assertTrue(monthly.rankedOptions[0].monthsSaved >= 2)
        assertTrue(monthly.rankedOptions[0].interestSaved > monthly.rankedOptions[1].interestSaved)

        // 3) High foreclosure charge on Personal Loan (5% + ₹2,000 fee) makes fee-free Home Loan Best Choice by net savings
        val highFeeLoan = highRateLoan.copy(foreclosureChargePct = 5.0, processingFee = 2_000.0)
        val feeAware = LoanStrategyEngine.advisePrepayNext(
            loans = listOf(lowRateLoan, highFeeLoan),
            extraAmount = 25_000.0,
            isMonthly = false,
            asOfYmd = "2026-01-01"
        )
        assertEquals(1L, feeAware.rankedOptions[0].loan.id) // Still #1 by interest rate
        assertEquals(3250.0, feeAware.rankedOptions[0].feesPaid, 0.01) // 5% of 25000 + 2000 = 3250
        assertEquals(2L, feeAware.bestLoanId) // Home Loan wins net savings
        assertTrue(feeAware.rankedOptions[1].isBestChoice)
        assertFalse(feeAware.rankedOptions[0].isBestChoice)
    }

    @Test
    fun floatingRateChangeRecomputesFutureScheduleAndPreservesHistoricalPayments() {
        val loan = LoanEntity(
            id = 7L,
            name = "Floating Home Loan",
            originalAmount = 100_000.0,
            outstanding = 100_000.0,
            emi = 8884.88,
            interestRate = 12.0,
            dueDay = 5
        )
        // Rate drops from 12% to 9% starting 2026-04-01 (Month 4 onward)
        val rateChange = LoanRateChangeEntity(
            id = 1L,
            loanId = 7L,
            effectiveDateYmd = "2026-04-01",
            newAnnualRatePct = 9.0,
            note = "RBI rate cut"
        )

        // Past rate lookup before effective date stays 12%, on/after becomes 9%
        assertEquals(12.0, LoanStrategyEngine.resolveEffectiveRatePct(loan, listOf(rateChange), "2026-03-15"), 0.001)
        assertEquals(9.0, LoanStrategyEngine.resolveEffectiveRatePct(loan, listOf(rateChange), "2026-04-01"), 0.001)

        val fixedSim = LoanStrategyEngine.simulateFutureSchedule(loan, emptyList(), asOfYmd = "2026-01-01")
        val floatingSim = LoanStrategyEngine.simulateFutureSchedule(loan, listOf(rateChange), asOfYmd = "2026-01-01")

        // Months 1..2 (Feb & Mar 2026) use 12%, Month 3+ (Apr 2026 onward) use 9%
        assertEquals("2026-02", floatingSim.rows[0].ym)
        assertEquals(12.0, floatingSim.rows[0].appliedRatePct, 0.001)
        assertEquals("2026-03", floatingSim.rows[1].ym)
        assertEquals(12.0, floatingSim.rows[1].appliedRatePct, 0.001)
        assertEquals("2026-04", floatingSim.rows[2].ym)
        assertEquals(9.0, floatingSim.rows[2].appliedRatePct, 0.001)
        // Feb & Mar rows match fixed schedule untouched
        assertEquals(fixedSim.rows[0].interestPart, floatingSim.rows[0].interestPart, 0.01)
        assertEquals(fixedSim.rows[1].interestPart, floatingSim.rows[1].interestPart, 0.01)
        // Apr+ has lower interest than fixed 12%
        assertTrue(floatingSim.rows[2].interestPart < fixedSim.rows[2].interestPart)
        assertTrue(floatingSim.totalInterest < fixedSim.totalInterest)

        // Past logged EMI transaction retains its exact stored statement principal/interest split
        val historicalTx = TransactionEntity(
            id = 90L,
            amount = 8884.88,
            category = "Loan EMI",
            isIncome = false,
            note = "Home Loan EMI",
            tags = "emi,loan:7,bal_before:100000.00,bal_after:92115.12",
            date = "2026-01-05",
            paymentMode = "a:1",
            txKind = "LOAN_EMI_REPAYMENT",
            principalPart = 7884.88,
            interestPart = 1000.00
        )

        val overlay = LoanStrategyEngine.buildAmortizationOverlay(
            loan = loan.copy(outstanding = 92115.12),
            transactions = listOf(historicalTx),
            rateChanges = listOf(rateChange),
            todayYmd = "2026-02-10"
        )
        val pastRow = overlay.first { it.ym == "2026-01" }
        assertTrue(pastRow.isPastOrLogged)
        assertEquals(8884.88, pastRow.actualPayment!!, 0.01)
        assertEquals(7884.88, pastRow.actualPrincipal!!, 0.01)
        assertEquals(1000.00, pastRow.actualInterest!!, 0.01)
        assertFalse(pastRow.actualIsEstimated)

        val currentRow = overlay.single { it.isCurrentMonth }
        assertEquals("2026-02", currentRow.ym)
        val aprRow = overlay.first { it.ym == "2026-04" }
        assertEquals(9.0, aprRow.appliedRatePct, 0.001)
    }
}
