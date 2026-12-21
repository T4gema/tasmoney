package app.budgetmensile

import app.budgetmensile.db.BudgetDatabase
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

class AccountsTest {
    private val driver = JdbcSqliteDriver(
        JdbcSqliteDriver.IN_MEMORY,
        Properties().apply { put("foreign_keys", "true") },
    ).also { BudgetDatabase.Schema.create(it) }

    /** Ogni lettura avanza di un minuto, così l'ordine è certo. */
    private val clock = object : Clock {
        var now = Instant.parse("2026-12-17T10:00:00Z")
        override fun now(): Instant = now.also { now += 1.minutes }
    }
    private val repo = BudgetRepository(createDatabase(driver), clock)
    private val today = LocalDate(2026, 12, 17)

    init {
        repo.startPeriod(LocalDate(2026, 11, 27), 100_000, today)
    }

    private fun account(name: String, cents: Long): Long {
        repo.addAccount(name, cents, today)
        return repo.accounts().last().id
    }
    private fun balances() = repo.accounts().map { it.balanceCents }

    @Test fun incomeTransfersAndExpensesMoveBalances() {
        val main = account("Corrente", 100_000)
        val card = account("Carta", 0)
        repo.addIncome(200_000, today, "Stipendio", main)
        repo.addTransfer(50_000, today, main, card)
        repo.addExpense(1_250, today, accountId = card)
        repo.addExpense(-250, today, accountId = card)
        repo.addExpense(9_999, today)
        assertEquals(listOf(250_000L, 49_000L), balances())
        assertEquals(card, repo.lastExpenseAccount())
        // Il budget è tutta l'entrata; un giroconto non è una spesa.
        assertEquals(189_001, repo.summary(repo.openPeriod()!!, today).remainingCents)
    }

    @Test fun whatHappenedBeforeTheDeclaredBalanceIsAlreadyInIt() {
        val sameDay = repo.addExpense(1_000, today)
        val main = account("Corrente", 50_000)
        repo.updateExpense(sameDay.id, 1_000, today, "", null, main, null)
        repo.addExpense(2_000, LocalDate(2026, 12, 10), accountId = main)
        assertEquals(listOf(50_000L), balances())
        repo.addExpense(3_000, today, accountId = main)
        assertEquals(listOf(47_000L), balances())
    }

    @Test fun correctingTheBalanceStartsAgainFromThere() {
        val main = account("Corrente", 50_000)
        repo.addExpense(1_000, today, accountId = main)
        repo.updateAccount(main, "Banca", 49_000, today, null)
        assertEquals(listOf(AccountBalance(main, "Banca", 49_000)), repo.accounts())
        repo.updateAccount(main, "Banca", -700, today, null)
        repo.addExpense(300, today, accountId = main)
        assertEquals(listOf(-1_000L), balances())
    }

    @Test fun deletingAnAccountKeepsOtherBalancesAndExpenses() {
        val main = account("Corrente", 100_000)
        val card = account("Carta", 0)
        repo.addTransfer(50_000, today, main, card)
        repo.addTransfer(10_000, today, card, main)
        repo.addIncome(5_000, today, accountId = card)
        repo.addExpense(1_000, today, accountId = card)
        repo.addBill("Luce", 3_000, accountId = card)
        repo.deleteAccount(card)
        assertEquals(listOf(60_000L), balances())
        assertNull(repo.movements().single().to_id)
        assertNull(repo.expensesOf(repo.openPeriod()!!.id).single().account_id)
        assertNull(repo.bills().single().account_id)
    }

    @Test fun billIsPaidFromItsAccount() {
        val main = account("Corrente", 100_000)
        repo.addBill("Affitto", 60_000, accountId = main)
        repo.payBill(repo.bills().single().id, today)
        assertEquals(listOf(40_000L), balances())
    }

    @Test fun monthsAddUpIncomeAndExpensesButNotTransfers() {
        val main = account("Corrente", 100_000)
        val card = account("Carta", 0)
        repo.addIncome(200_000, today, "Stipendio", main)
        repo.addTransfer(160_000, today, main, card)
        repo.addExpense(150_000, today, accountId = card)
        repo.addExpense(2_000, LocalDate(2026, 11, 30))
        val (december, november) = repo.months()
        assertEquals(MonthFlow(2026, 12, 200_000, 150_000), december)
        assertEquals(50_000, december.savedCents)
        assertEquals(25, december.savingPercent)
        assertEquals(-2_000, november.savedCents)
        assertNull(november.savingPercent)
    }

    @Test fun invalidMovementsAreRefused() {
        val main = account("Corrente", 100_000)
        assertFailsWith<BudgetException> { repo.addIncome(0, today) }
        assertFailsWith<BudgetException> { repo.addTransfer(100, today, main, main) }
        assertFailsWith<BudgetException> { repo.addTransfer(100, today, main, null) }
        assertFailsWith<BudgetException> { repo.addAccount(" ", 0, today) }
        assertEquals(emptyList(), repo.movements())
    }

    @Test fun changesMadeTogetherAreAllOrNothing() {
        assertFailsWith<BudgetException> {
            repo.atomically {
                startPeriod(today, 50_000, today)
                addIncome(0, today)
            }
        }
        assertEquals(LocalDate(2026, 11, 27), repo.openPeriod()!!.start_date)
    }
}
