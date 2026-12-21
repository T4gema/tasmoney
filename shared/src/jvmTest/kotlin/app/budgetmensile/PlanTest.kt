package app.budgetmensile

import app.budgetmensile.db.BudgetDatabase
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Clock
import kotlinx.datetime.LocalDate

class PlanTest {
    private val driver = JdbcSqliteDriver(
        JdbcSqliteDriver.IN_MEMORY,
        Properties().apply { put("foreign_keys", "true") },
    ).also { BudgetDatabase.Schema.create(it) }
    private val repo = BudgetRepository(createDatabase(driver))
    private val today = LocalDate(2026, 12, 17)
    private val payday = LocalDate(2027, 1, 10)
    private val now = Clock.System.now()

    private fun salary(cents: Long = 200_000, account: Long? = null) =
        repo.startWithSalary(LocalDate(2026, 12, 10), cents, today, payday, "Stipendio", account)
    private fun view() = repo.planView(repo.openPeriod()!!)!!
    private fun summary() = repo.summary(repo.openPeriod()!!, today)

    @Test fun theSplitIsOnlyAnIdea() {
        salary()
        val v = view()
        assertEquals(listOf(100_000L, 60_000L, 40_000L), listOf(v.needsTarget, v.wantsTarget, v.savingsTarget))
        assertEquals(200_000, summary().budgetCents)
        // Un premio nel periodo si somma.
        repo.addIncome(10_000, today)
        assertEquals(210_000, summary().budgetCents)
        repo.setPlan(Plan(60, 20))
        assertEquals(210_000, summary().budgetCents)
        assertEquals(126_000, view().needsTarget)
        assertFailsWith<BudgetException> { repo.setPlan(Plan(80, 30)) }
        val next = repo.startWithSalary(today, 100_000, today, payday, "", null)
        assertEquals(Plan(60, 20), next.plan)
        // Il periodo chiuso conserva solo le sue entrate.
        assertEquals(200_000, repo.summary(repo.closedPeriods().single(), today).budgetCents)
    }

    @Test fun partsAlwaysAddUp() {
        val p = Plan(33, 33)
        assertEquals(101, p.needsOf(101) + p.wantsOf(101) + p.savingsOf(101))
    }

    @Test fun withoutIncomeTheOldBudgetStays() {
        repo.startPeriod(today, 100_000, today)
        assertNull(repo.planView(repo.openPeriod()!!))
        assertEquals(100_000, summary().budgetCents)
    }

    @Test fun expensesAndUnpaidBillsFillTheirPart() {
        salary()
        repo.addExpense(5_000, today, "Conad", need = true)
        repo.addExpense(2_000, today, "Cinema", need = false)
        repo.addExpense(700, today)
        repo.addBill("Affitto", 60_000)
        repo.addBill("Netflix", 1_000, need = false)
        assertEquals(listOf(65_000L, 3_000L, 700L), view().run { listOf(needsCents, wantsCents, unsortedCents) })
        repo.payBill(repo.bills().first().id, today)
        assertEquals(65_000, view().needsCents)
        repo.setNeed(repo.expensesOf(repo.openPeriod()!!.id).first { it.need == null }.id, false)
        assertEquals(0, view().unsortedCount)
        assertEquals(3_700, view().wantsCents)
    }

    @Test fun savingsAreWhatMovesToPillars() {
        repo.addPillar("Emergenza")
        val pillar = repo.pillars("").last().id
        repo.addAccount("Corrente", 0, today)
        repo.addAccount("Broker", 0, today)
        repo.addAccount("Deposito", 0, today, pillar)
        val (main, broker, deposit) = repo.accounts().map { it.id }
        salary(account = main)
        repo.addTransfer(30_000, today, main, deposit)
        repo.addTransfer(5_000, today, deposit, main)
        repo.addTransfer(20_000, today, main, broker)
        assertEquals(25_000, view().savedCents)
        // Ciò che metti da parte non è più da spendere.
        assertEquals(175_000, summary().budgetCents)
        repo.addHolding(pillar, "ETF", 0, null, 1, null, today)
        repo.addTrade(repo.positions().single().id, 10_000, 100_000_000, today, broker)
        assertEquals(35_000, view().savedCents)
        // Comprare con soldi già nel pilastro non è un nuovo risparmio.
        repo.addTrade(repo.positions().single().id, 10_000, 100_000_000, today, deposit)
        assertEquals(35_000, view().savedCents)
    }

    @Test fun needIsLearnedThenGuessed() {
        salary()
        assertEquals(true, repo.suggestNeed("Conad Superstore", null))
        assertEquals(false, repo.suggestNeed("Bar Sport", null))
        assertNull(repo.suggestNeed("Sbarco", null))
        assertNull(repo.suggestNeed("", null))
        repo.addExpense(100, today, "Bar Sport", "Pranzi", need = true)
        assertEquals(true, repo.suggestNeed("bar sport", null))
        assertEquals(true, repo.suggestNeed("Altro", "pranzi"))
        assertEquals(Kind.EatingOut, guessKind("Uber Eats"))
        assertNull(guessKind("Prelievo ATM"))
    }

    private val coffee = Payment(250, "Bar Sport")
    private fun detect(source: String, p: Payment, raw: String, after: Int = 0) =
        repo.detect(source, source, p, raw, now + after.seconds, today)

    @Test fun samePaymentFromBankAndWalletCountsOnce() {
        assertTrue(detect("banca", Payment(250, ""), "Hai speso 2,50"))
        assertFalse(detect("banca", Payment(250, ""), "Hai speso 2,50", after = 60))
        assertFalse(detect("wallet", coffee, "2,50 con Visa", after = 5))
        assertEquals("Bar Sport", repo.pending().single().merchant)
        // Un altro caffè, più tardi.
        assertTrue(detect("wallet", coffee, "2,50 con Visa", after = 3_600))
        assertEquals(2, repo.pending().size)
    }

    @Test fun confirmedPaymentsDoNotComeBackAndAccountIsRemembered() {
        repo.addAccount("Corrente", 10_000, today)
        val account = repo.accounts().single().id
        detect("banca", coffee, "a")
        repo.finish(repo.pending().single(), account)
        assertEquals(emptyList(), repo.pending())
        assertFalse(detect("banca", coffee, "a", after = 5))
        detect("banca", Payment(900, "Conad"), "b")
        assertEquals(account, repo.pending().single().account_id)
        repo.blockSource("banca", true)
        assertEquals(emptyList(), repo.pending())
        assertFalse(detect("banca", Payment(901, "Conad"), "c"))
        repo.deleteAccount(account)
        assertNull(repo.sources().single().account_id)
    }

    @Test fun screenshotSkipsWhatIsKnownOrTooOld() {
        salary()
        repo.addExpense(1_832, LocalDate(2026, 12, 14), "Esselunga")
        val list = listOf(
            Payment(1_832, "Esselunga", LocalDate(2026, 12, 15)), Payment(250, "Bar", today), Payment(250, "Bar", today),
            Payment(999, "Vecchia", LocalDate(2026, 11, 1)), Payment(-200_000, "Stipendio", LocalDate(2026, 12, 10)),
        )
        assertEquals(ImportResult(2, 2, 1), repo.importScreenshot(list, "Screenshot", today))
        assertEquals(ImportResult(0, 4, 1), repo.importScreenshot(list, "Screenshot", today))
    }
}
