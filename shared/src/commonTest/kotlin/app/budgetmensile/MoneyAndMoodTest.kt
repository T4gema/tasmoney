package app.budgetmensile

import app.budgetmensile.db.Period
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate

class MoneyAndMoodTest {
    private val euro = MoneyFormat("€")
    private val dollar = MoneyFormat("$", decimal = '.', group = ',', symbolFirst = true)
    private val yen = MoneyFormat("¥", decimals = 0, decimal = '.', group = ',', symbolFirst = true)

    private fun MoneyFormat.parses(vararg cases: Pair<String, Long?>) =
        cases.forEach { (text, cents) -> assertEquals(cents, parse(text), text) }

    @Test fun parsesAmounts() {
        euro.parses(
            "12,50" to 1250, "12.5" to 1250, "12" to 1200, "1.234,56" to 123456, "1.234" to 123400,
            " 1.234.567 € " to 123456700, "0,05" to 5, "0" to 0,
            "" to null, "abc" to null, "1,234" to null, "1,2,3" to null, "12.34,5" to null, "-5" to null,
            ",50" to null, "12," to null, "12345678901" to null,
        )
        dollar.parses("12.50" to 1250, "12,5" to 1250, "$1,234.56" to 123456, "1,234" to 123400, "1.234" to null)
        yen.parses("1,234" to 1234, "1234" to 1234, "12.5" to null)
    }

    @Test fun formatsAmounts() {
        assertEquals("1.234.567,05\u00A0€", euro.format(123456705))
        assertEquals("−0,50\u00A0€", euro.format(-50))
        assertEquals("-1234,56", euro.plain(-123456))
        assertEquals("−$1,234.56", dollar.format(-123456))
        assertEquals("¥1,234", yen.format(1234))
        assertEquals("CHF\u00A01’234.50", MoneyFormat("CHF", 2, '.', '’', true).format(123450))
    }

    @Test fun billsDoNotAlarmTheMascot() {
        val p = Period(1, LocalDate(2026, 12, 1), LocalDate(2026, 12, 31), null, 100_000, 50, 30)
        fun mood(spent: Long, reserved: Long, paid: Long) = moodOf(
            p, summarize(p.budget_cents, spent, p.start_date, p.next_payday, p.start_date, reserved, paid),
        )
        assertEquals(Mood.Calm, mood(0, 70_000, 0))
        assertEquals(Mood.Calm, mood(70_000, 0, 70_000))
        assertEquals(Mood.Alert, mood(70_000, 0, 0))
        assertEquals(Mood.Alert, mood(50_000, 60_000, 0))
    }

    @Test fun moodFollowsTheBudget() {
        val p = Period(1, LocalDate(2026, 12, 1), LocalDate(2026, 12, 31), null, 30_000, 50, 30)
        fun mood(day: Int, spent: Long) =
            moodOf(p, summarize(p.budget_cents, spent, p.start_date, p.next_payday, LocalDate(2026, 12, day)))
        assertEquals(Mood.Calm, mood(1, 0))
        assertEquals(Mood.Calm, mood(16, 15_000))
        assertEquals(Mood.Alert, mood(16, 20_000))
        assertEquals(Mood.Alert, mood(16, 30_000))
        assertEquals(Mood.Worried, mood(16, 30_001))
        assertEquals(Mood.Asleep, mood(31, 0))
    }

    @Test fun hiddenAmountsSayNothing() {
        val euro = MoneyFormat("€", hidden = true)
        assertEquals("••••\u00A0€", euro.format(5))
        assertEquals(euro.format(5), euro.format(-123_456_789))
        assertEquals("$••••", MoneyFormat("$", 2, '.', ',', symbolFirst = true, hidden = true).format(-100))
        assertEquals("1234,56", euro.plain(123_456))
    }
}
