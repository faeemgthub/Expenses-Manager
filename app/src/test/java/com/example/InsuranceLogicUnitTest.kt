package com.example

import com.example.data.InsuranceEntity
import com.example.domain.InsuranceUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InsuranceLogicUnitTest {

    @Test
    fun `annualized and monthly equivalent premium calculations are exact across frequencies`() {
        assertEquals(24000.0, InsuranceUtils.annualizedPremium(2000.0, "Monthly"), 0.001)
        assertEquals(2000.0, InsuranceUtils.monthlyEquivalent(2000.0, "Monthly"), 0.001)

        assertEquals(16000.0, InsuranceUtils.annualizedPremium(4000.0, "Quarterly"), 0.001)
        assertEquals(1333.33, InsuranceUtils.monthlyEquivalent(4000.0, "Quarterly"), 0.001)

        assertEquals(18000.0, InsuranceUtils.annualizedPremium(9000.0, "Half-Yearly"), 0.001)
        assertEquals(1500.0, InsuranceUtils.monthlyEquivalent(9000.0, "Half-Yearly"), 0.001)

        assertEquals(18500.0, InsuranceUtils.annualizedPremium(18500.0, "Yearly"), 0.001)
        assertEquals(1541.67, InsuranceUtils.monthlyEquivalent(18500.0, "Yearly"), 0.001)

        assertEquals(0.0, InsuranceUtils.annualizedPremium(75000.0, "One-Time"), 0.001)
        assertEquals(0.0, InsuranceUtils.monthlyEquivalent(75000.0, "One-Time"), 0.001)
    }

    @Test
    fun `advanceDueDate rolls forward correctly for yearly half-yearly quarterly monthly and one-time`() {
        assertEquals("2027-12-13", InsuranceUtils.advanceDueDate("2026-12-13", "Yearly"))
        assertEquals("2027-06-13", InsuranceUtils.advanceDueDate("2026-12-13", "Half-Yearly"))
        assertEquals("2027-03-13", InsuranceUtils.advanceDueDate("2026-12-13", "Quarterly"))
        assertEquals("2027-01-13", InsuranceUtils.advanceDueDate("2026-12-13", "Monthly"))
        assertEquals("", InsuranceUtils.advanceDueDate("", "One-Time"))
    }

    @Test
    fun `dueInfo flags overdue due today due soon and future renewals accurately`() {
        val overdue = InsuranceUtils.dueInfo("2026-12-10", "Yearly", todayYmd = "2026-12-13")
        assertTrue(overdue.isOverdue)
        assertTrue(overdue.isUrgent)
        assertEquals(-3, overdue.daysUntil)

        val today = InsuranceUtils.dueInfo("2026-12-13", "Yearly", todayYmd = "2026-12-13")
        assertFalse(today.isOverdue)
        assertTrue(today.isUrgent)
        assertEquals(0, today.daysUntil)

        val soon = InsuranceUtils.dueInfo("2026-12-23", "Yearly", todayYmd = "2026-12-13")
        assertFalse(soon.isOverdue)
        assertTrue(soon.isUrgent)
        assertEquals(10, soon.daysUntil)

        val later = InsuranceUtils.dueInfo("2027-08-15", "Yearly", todayYmd = "2026-12-13")
        assertFalse(later.isOverdue)
        assertFalse(later.isUrgent)
        assertTrue(later.label.startsWith("Renews"))

        val oneTime = InsuranceUtils.dueInfo("", "One-Time", todayYmd = "2026-12-13")
        assertFalse(oneTime.isUrgent)
        assertEquals("Single premium · Active", oneTime.label)
    }

    @Test
    fun `portfolio summary aggregates health term and home loan insurance coverage and premiums`() {
        val policies = listOf(
            InsuranceEntity(
                id = 1L, name = "HDFC Ergo Health", type = "Health", insurer = "HDFC Ergo",
                coverageAmount = 1_500_000.0, premiumAmount = 18_000.0, frequency = "Yearly",
                nextDueDate = "2026-12-20"
            ),
            InsuranceEntity(
                id = 2L, name = "LIC Tech Term", type = "Term", insurer = "LIC",
                coverageAmount = 10_000_000.0, premiumAmount = 1_500.0, frequency = "Monthly",
                nextDueDate = "2027-01-10"
            ),
            InsuranceEntity(
                id = 3L, name = "SBI Home Shield", type = "Home Loan", insurer = "SBI General",
                coverageAmount = 3_500_000.0, premiumAmount = 85_000.0, frequency = "One-Time",
                linkedLoanName = "Home Loan"
            )
        )

        val summary = InsuranceUtils.summarizePortfolio(policies, todayYmd = "2026-12-13")
        assertEquals(3, summary.policyCount)
        assertEquals(15_000_000.0, summary.totalCoverage, 0.001)
        assertEquals(36_000.0, summary.annualPremium, 0.001)
        assertEquals(3_000.0, summary.monthlyEquivalent, 0.001)
        assertEquals(1, summary.dueSoonCount)
    }
}
