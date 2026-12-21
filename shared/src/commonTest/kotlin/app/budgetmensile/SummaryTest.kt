package app.budgetmensile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

class SummaryTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun at(today: String, budget: Long = 100_000, spent: Long = 0) =
        summarize(budget, spent, d("2026-11-27"), d("2026-12-27"), d(today))

    @Test fun remainingAndDailyAverage() {
        val s = at("2026-12-17", spent = 40_005)
        assertEquals(59_995, s.remainingCents)
        assertEquals(10, s.daysLeft)
        assertEquals(5_999, s.dailyCents)
    }

    @Test fun lastDayCountsAsOne() = assertEquals(1, at("2026-12-26").daysLeft)

    @Test fun onPaydayPeriodIsExpired() {
        val s = at("2026-12-27")
        assertTrue(s.expired)
        assertNull(s.dailyCents)
        assertNull(at("2027-01-10").dailyCents)
    }

    @Test fun overBudgetHasNegativeRemainderAndZeroAverage() {
        val s = at("2026-12-17", budget = 1_000, spent = 1_500)
        assertEquals(-500, s.remainingCents)
        assertEquals(0, s.dailyCents)
    }

    @Test fun defaultPaydayIsClampedToShortMonths() {
        assertEquals(d("2027-01-27"), defaultNextPayday(d("2026-12-27")))
        assertEquals(d("2027-02-28"), defaultNextPayday(d("2027-01-31")))
        assertEquals(d("2028-02-29"), defaultNextPayday(d("2028-01-30")))
    }
}
