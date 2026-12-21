package app.budgetmensile

import app.budgetmensile.db.BudgetDatabase
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

class InterestTest {
    private val repo = BudgetRepository(
        createDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { BudgetDatabase.Schema.create(it) }),
    )
    private val start = LocalDate(2026, 1, 1)
    private fun after(days: Int) = start.plus(days, DateTimeUnit.DAY)
    private fun deposit(cents: Long = 1_000_000, rate: Long? = 365, tax: Long = 0): Long {
        repo.addAccount("Deposito", cents, start, rateBp = rate, taxBp = tax)
        return repo.accounts(start).last().id
    }
    private fun at(day: Int, id: Long) = repo.accounts(after(day)).single { it.id == id }

    @Test fun growsEveryDayAndCompounds() {
        // 3,65% annuo: un decimillesimo al giorno.
        val id = deposit()
        assertEquals(listOf(1_000_000L, 1_000_100L, 1_000_200L), (0..2).map { at(it, id).balanceCents })
        // 1.000.000 × 1,0001^365
        assertEquals(1_037_172, at(365, id).balanceCents)
        assertEquals(Interest(365, 0, start, 37_172, 104), at(365, id).interest)
        // Guardare un giorno non cambia gli altri.
        assertEquals(1_000_100, at(1, id).balanceCents)
    }

    @Test fun taxIsTakenAway() {
        val id = deposit(tax = 2_600)
        assertEquals(1_000_074, at(1, id).balanceCents)
        assertEquals(74, at(1, id).interest!!.dailyCents)
    }

    @Test fun smallAmountsAddUp() {
        // Meno di un centesimo al giorno: non deve sparire negli arrotondamenti.
        val id = deposit(cents = 1_000)
        assertEquals(1_000, at(1, id).balanceCents)
        assertEquals(1_010, at(100, id).balanceCents)
    }

    @Test fun movementsEarnFromTheirDay() {
        val id = deposit()
        repo.addIncome(1_000_000, after(1), accountId = id)
        // Il primo giorno rende solo il saldo iniziale, il secondo anche l'entrata.
        assertEquals(listOf(2_000_100L, 2_000_300L), listOf(1, 2).map { at(it, id).balanceCents })
        repo.startPeriod(start, 0, start)
        repo.addExpense(2_000_300, after(2), accountId = id)
        assertEquals(0, at(2, id).balanceCents)
        assertEquals(0, at(50, id).balanceCents)
    }

    @Test fun overdraftEarnsNothing() = assertEquals(-5_000, at(100, deposit(cents = -5_000)).balanceCents)

    @Test fun aNewRateCountsFromToday() {
        val id = deposit()
        val before = at(10, id).balanceCents
        repo.updateAccount(id, "Deposito", before, after(10), null, 730, 0)
        assertEquals(before, at(10, id).balanceCents)
        assertEquals(before + 200, at(11, id).balanceCents)
        // Cambiare solo il nome non azzera gli interessi maturati.
        repo.updateAccount(id, "Altro", at(20, id).balanceCents, after(20), null, 730, 0)
        assertEquals(after(10), at(20, id).interest!!.since)
        repo.updateAccount(id, "Altro", at(20, id).balanceCents, after(20), null)
        assertNull(at(30, id).interest)
        assertEquals(at(20, id).balanceCents, at(30, id).balanceCents)
    }

    @Test fun deletingTheOtherAccountKeepsTheBalance() {
        val id = deposit()
        repo.addAccount("Corrente", 500_000, start)
        val main = repo.accounts(start).last().id
        repo.addTransfer(300_000, after(5), main, id)
        val before = repo.accounts().first().balanceCents
        repo.deleteAccount(main)
        assertEquals(0L, (repo.accounts().single().balanceCents - before) / 2)
    }

    @Test fun theMonthKeepsTheGrownValue() {
        deposit()
        repo.recordMonth("Liquidità", after(1))
        assertEquals(1_000_100, repo.worthHistory().single().totalCents)
    }

    @Test fun wrongRatesAreRefused() {
        listOf(0L to 0L, -1L to 0L, 10_001L to 0L, 100L to 10_001L).forEach { (rate, tax) ->
            assertFailsWith<BudgetException> { repo.addAccount("X", 0, start, rateBp = rate, taxBp = tax) }
        }
    }
}
