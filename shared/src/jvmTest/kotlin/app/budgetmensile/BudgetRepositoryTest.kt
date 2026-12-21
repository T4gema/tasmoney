package app.budgetmensile

import app.budgetmensile.db.BudgetDatabase
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.util.Properties
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.datetime.LocalDate

class BudgetRepositoryTest {
    private val driver = JdbcSqliteDriver(
        JdbcSqliteDriver.IN_MEMORY,
        Properties().apply { put("foreign_keys", "true") },
    ).also { BudgetDatabase.Schema.create(it) }
    private val repo = BudgetRepository(createDatabase(driver))
    private val today = d("2026-12-31")

    private fun d(s: String) = LocalDate.parse(s)
    private fun start(date: String, budget: Long = 100_000) = repo.startPeriod(d(date), budget, today)

    @AfterTest fun close() = driver.close()

    @Test fun paydayIsChosenByUserOrDefaultsToOneMonth() {
        assertEquals(d("2026-12-27"), start("2026-11-27").next_payday)
        val p = repo.startPeriod(d("2026-12-23"), 100_000, today, nextPayday = d("2027-01-29"))
        assertEquals(d("2027-01-29"), p.next_payday)
        assertEquals(29, repo.summary(p, today).daysLeft)
    }

    @Test fun openingClosesPreviousOnTheDayBefore() {
        val first = start("2026-11-27")
        val second = start("2026-12-23")
        assertEquals(second, repo.openPeriod())
        assertEquals(listOf(first.copy(end_date = d("2026-12-22"))), repo.closedPeriods())
    }

    @Test fun backdatedPeriodTakesItsExpenses() {
        val first = start("2026-11-27")
        repo.addExpense(1_000, d("2026-12-22"))
        repo.addExpense(2_000, d("2026-12-23"))
        val second = start("2026-12-23")
        assertEquals(listOf(1_000L), repo.expensesOf(first.id).map { it.amount_cents })
        assertEquals(listOf(2_000L), repo.expensesOf(second.id).map { it.amount_cents })
    }

    @Test fun invalidPeriodsAreRefusedWithoutChanges() {
        val first = start("2026-11-27")
        assertFailsWith<IllegalArgumentException> { start("2026-11-27") }
        assertFailsWith<IllegalArgumentException> { start("2026-11-01") }
        assertFailsWith<IllegalArgumentException> { start("2027-01-01") }
        assertFailsWith<IllegalArgumentException> { start("2026-12-23", budget = -1) }
        assertFailsWith<IllegalArgumentException> {
            repo.startPeriod(d("2026-12-23"), 1, today, nextPayday = d("2026-12-23"))
        }
        assertEquals(first, repo.openPeriod())
        assertEquals(emptyList(), repo.closedPeriods())
    }

    @Test fun movingDatesUpdatesPreviousPeriodAndExpenses() {
        val first = start("2026-11-27")
        val second = start("2026-12-27")
        repo.addExpense(500, d("2026-12-24"))
        repo.updateOpenPeriodDates(d("2026-12-23"), d("2027-01-27"), today)
        assertEquals(d("2026-12-22"), repo.closedPeriods().single().end_date)
        assertEquals(emptyList(), repo.expensesOf(first.id))
        assertEquals(1, repo.expensesOf(second.id).size)

        repo.updateOpenPeriodDates(d("2026-12-28"), d("2027-01-27"), today)
        assertEquals(d("2026-12-27"), repo.closedPeriods().single().end_date)
        assertEquals(1, repo.expensesOf(first.id).size)
        assertFailsWith<IllegalArgumentException> {
            repo.updateOpenPeriodDates(d("2026-11-27"), d("2027-01-27"), today)
        }
    }

    @Test fun firstPeriodCannotLeaveExpensesBehind() {
        val p = start("2026-12-01")
        repo.addExpense(500, d("2026-12-02"))
        assertFailsWith<IllegalArgumentException> {
            repo.updateOpenPeriodDates(d("2026-12-05"), d("2027-01-05"), today)
        }
        assertEquals(p, repo.openPeriod())
    }

    @Test fun budgetChangeKeepsExpensesAndRefundsCount() {
        val p = start("2026-12-01")
        repo.addExpense(1_250, d("2026-12-02"))
        repo.addExpense(-250, d("2026-12-03"), note = "Reso")
        repo.updateBudget(p.id, 50_000)
        val s = repo.summary(repo.openPeriod()!!, today)
        assertEquals(1_000, s.spentCents)
        assertEquals(49_000, s.remainingCents)
    }

    @Test fun expenseAddEditDelete() {
        val first = start("2026-11-27")
        val second = start("2026-12-27")
        val e = repo.addExpense(1_250, d("2026-12-28"), note = "  ", category = " ")
        assertEquals("", e.note)
        assertNull(e.category)

        repo.updateExpense(e.id, 1_300, d("2026-12-20"), "Pane", "Cibo", null, null)
        assertEquals(emptyList(), repo.expensesOf(second.id))
        val edited = repo.expensesOf(first.id).single()
        assertEquals(listOf<Any?>(1_300L, "Pane", "Cibo", e.created_at), edited.run { listOf(amount_cents, note, category, created_at) })

        repo.deleteExpense(e.id)
        assertEquals(emptyList(), repo.expensesOf(first.id))
    }

    @Test fun billsStayAsideUntilPaidInEveryPeriod() {
        val first = start("2026-11-27")
        repo.addBill("Affitto", 60_000, "Casa")
        val rent = repo.bills().single()
        assertEquals(60_000, repo.summary(first, d("2026-11-27")).reservedCents)
        assertEquals(40_000, repo.summary(first, d("2026-11-27")).availableCents)

        repo.payBill(rent.id, d("2026-12-01"))
        val paid = repo.summary(first, d("2026-12-01"))
        assertEquals(listOf(0L, 60_000L, 40_000L), listOf(paid.reservedCents, paid.billsPaidCents, paid.availableCents))
        assertFailsWith<BudgetException> { repo.payBill(rent.id, d("2026-12-02")) }

        val second = start("2026-12-27")
        assertEquals(60_000, repo.summary(second, today).reservedCents)
        assertEquals(0, repo.summary(repo.closedPeriods().single(), today).reservedCents)

        repo.deleteExpense(repo.expensesOf(first.id).single().id)
        repo.payBill(rent.id, today)
        repo.deleteBill(rent.id)
        assertEquals(1, repo.expensesOf(second.id).size)
        assertEquals(0, repo.summary(second, today).reservedCents)
        assertFailsWith<BudgetException> { repo.addBill(" ", 100) }
        assertFailsWith<BudgetException> { repo.addBill("Luce", 0) }
    }

    @Test fun categoriesAreSuggested() {
        start("2026-12-01")
        repo.addExpense(100, today, "Pane", "Cibo")
        repo.addExpense(100, today, "Latte", "Cibo")
        repo.addExpense(100, today, "Bus", "Trasporti")
        assertEquals(listOf("Cibo", "Trasporti"), repo.frequentCategories())
        assertEquals("Cibo", repo.categoryFor(" pane "))
        assertNull(repo.categoryFor("Cinema"))
    }

    @Test fun expensesNeedAnAmountAndAPeriod() {
        assertFailsWith<IllegalArgumentException> { repo.addExpense(100, today) }
        start("2026-12-01")
        assertFailsWith<IllegalArgumentException> { repo.addExpense(0, today) }
        assertFailsWith<IllegalArgumentException> { repo.addExpense(100, d("2026-11-30")) }
    }
}
