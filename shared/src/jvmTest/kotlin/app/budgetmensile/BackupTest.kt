package app.budgetmensile

import app.budgetmensile.db.BudgetDatabase
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

class BackupTest {
    private fun d(s: String) = LocalDate.parse(s)
    private fun newRepo() = BudgetRepository(
        createDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { BudgetDatabase.Schema.create(it) }),
    )
    private fun filledRepo() = newRepo().apply {
        startPeriod(d("2026-11-27"), 100_000, d("2026-12-31"))
        startPeriod(d("2026-12-23"), 120_000, d("2026-12-31"), d("2027-01-27"))
        addExpense(1_250, d("2026-12-01"), "Pane; \"latte\"", "Cibo")
        addExpense(-300, d("2026-12-24"), "Reso è ok")
        currency = "EUR"
    }

    private val header = listOf("data", "importo", "nota", "categoria", "inizio_periodo", "conto")

    @Test fun roundTripKeepsEverything() {
        val source = filledRepo()
        source.addAccount("Corrente", 100_000, d("2026-12-20"))
        source.addAccount("Carta", 0, d("2026-12-20"), rateBp = 250, taxBp = 2_600)
        val (main, card) = source.accounts().map { it.id }
        source.addIncome(200_000, d("2026-12-23"), "Stipendio", main)
        source.addTransfer(50_000, d("2026-12-24"), main, card)
        source.addExpense(700, d("2026-12-25"), accountId = card)
        source.addBill("Affitto", 60_000, "Casa", main)
        source.addPillar("Lungo termine", 900_000)
        val pillar = source.pillars("Liquidità").last().id!!
        source.addHolding(pillar, "ETF", 300_000_000, 10_012_340_000, 10_550_000_000, 9_000, d("2026-12-26"), "IE00B4L5Y983", InstrumentKind.Etf)
        source.applyQuotes(
            source.quoteRequests().single(),
            QuoteFile("x", mapOf("IE00B4L5Y983" to Quote(10_550_000_000, Instant.parse("2026-12-24T12:00:00Z")))), d("2026-12-26"),
        )
        source.addHolding(pillar, "Fondo", null, null, 100_000_000_000, null, d("2026-12-26"))
        source.addTrade(source.positions().first().id, 14_000, 100_000_000, d("2026-12-27"), card)
        source.recordMonth("Liquidità", d("2026-12-31"))
        source.payBill(source.bills().single().id, d("2026-12-28"))
        val backup = source.exportBackup()
        val target = newRepo().apply { startPeriod(d("2026-01-01"), 1, d("2026-12-31")) }
        target.restore(parseBackup(backup.toJson()))
        assertEquals(backup, target.exportBackup())
        assertEquals(1, target.closedPeriods().size)
        assertEquals(listOf(190_000L, 35_300L), target.accounts(d("2026-12-20")).map { it.balanceCents })
        assertEquals(source.pillars("Liquidità").map { it.totalCents }, target.pillars("Liquidità").map { it.totalCents })
        // Dopo un ripristino il prezzo va ricercato.
        assertEquals(null, target.quoteRequests().single().etag)
        assertEquals(source.worthHistory(), target.worthHistory())
    }

    @Test fun invalidBackupsAreRefusedAndKeepData() {
        val repo = filledRepo()
        val good = repo.exportBackup()
        assertFailsWith<IllegalArgumentException> { parseBackup("ciao") }
        assertFailsWith<IllegalArgumentException> { parseBackup("{}") }
        assertFailsWith<IllegalArgumentException> { parseBackup(good.toJson().replace("2026-12-24", "2026-99-24")) }
        listOf(
            good.copy(version = 8),
            good.copy(currency = "euro"),
            good.copy(periods = good.periods.map { it.copy(endDate = null) }),
            good.copy(periods = emptyList()),
            good.copy(expenses = good.expenses + good.expenses),
            good.copy(expenses = good.expenses.map { it.copy(accountId = 9) }),
            good.copy(snapshots = listOf(BackupSnapshot("2026-13", 0, "Liquidità", 1))),
            good.copy(trades = listOf(BackupTrade(1, 9, null, 100, null, d("2026-12-24"), good.expenses[0].createdAt))),
            good.copy(movements = listOf(BackupMovement(1, 100, null, 9, "", d("2026-12-24"), good.expenses[0].createdAt))),
        ).forEach { assertFailsWith<IllegalArgumentException> { repo.restore(it) } }
        assertEquals(good, repo.exportBackup())
    }

    @Test fun csvUsesItalianFormat() = assertEquals(
        "\uFEFFdata;importo;nota;categoria;inizio_periodo;conto\r\n" +
            "2026-12-01;12,50;\"Pane; \"\"latte\"\"\";Cibo;2026-11-27;\r\n" +
            "2026-12-24;-3,00;Reso è ok;;2026-12-23;\r\n",
        filledRepo().exportCsv(header, MoneyFormat("€")),
    )

    @Test fun csvFollowsTheCountry() = assertEquals(
        "2026-12-01,12.50,\"Pane; \"\"latte\"\"\",Cibo,2026-11-27,",
        filledRepo().exportCsv(header, MoneyFormat("$", decimal = '.', group = ',')).lines()[1].trim(),
    )

    @Test fun readsVersionOneBackups() {
        val v1 = """{"schema_version":1,"periods":[{"id":1,"start_date":"2026-12-16","next_payday":"2027-01-16",
            "end_date":null,"budget_cents":120000}],"expenses":[{"id":1,"period_id":1,"amount_cents":1250,
            "note":"Pane","category":null,"date":"2026-12-16","created_at":"2026-12-16T21:46:25.864Z"}]}"""
        val repo = newRepo().apply { currency = "EUR"; restore(parseBackup(v1)) }
        assertEquals(1_250, repo.expensesOf(1).single().amount_cents)
        assertEquals("EUR", repo.currency)
    }

    /** Ricrea il database della versione 1, quello già installato sul telefono, e lo aggiorna. */
    @Test fun versionOneDatabaseIsMigrated() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        listOf(
            "CREATE TABLE period (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, start_date TEXT NOT NULL UNIQUE, " +
                "next_payday TEXT NOT NULL, end_date TEXT, budget_cents INTEGER NOT NULL)",
            "CREATE TABLE expense (id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, period_id INTEGER NOT NULL " +
                "REFERENCES period(id), amount_cents INTEGER NOT NULL, note TEXT NOT NULL, category TEXT, " +
                "date TEXT NOT NULL, created_at INTEGER NOT NULL)",
            "CREATE TABLE setting (key TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)",
            "INSERT INTO period VALUES (1, '2026-12-16', '2027-01-16', NULL, 120000)",
            "INSERT INTO expense VALUES (1, 1, 1250, 'Pane', NULL, '2026-12-16', 0)",
        ).forEach { driver.execute(null, it, 0) }
        BudgetDatabase.Schema.migrate(driver, 1, BudgetDatabase.Schema.version)
        val repo = BudgetRepository(createDatabase(driver))
        assertEquals("EUR", repo.currency)
        assertEquals("Pane", repo.expensesOf(1).single().note)
        repo.addBill("Affitto", 60_000)
        repo.payBill(repo.bills().single().id, d("2026-12-17"))
        repo.addAccount("Corrente", 10_000, d("2026-12-17"))
        repo.addExpense(50, d("2026-12-18"), accountId = repo.accounts().single().id)
        assertEquals(9_950, repo.accounts().single().balanceCents)
        repo.addPillar("Lungo termine")
        assertEquals(2, repo.pillars("Liquidità").size)
        repo.deleteExpense(repo.expensesOfAccount(repo.accounts().single().id).single().id)
        assertEquals(58_750, repo.summary(repo.openPeriod()!!, d("2026-12-17")).availableCents)
    }

    @Test fun mascotSettingIsSaved() {
        val repo = newRepo()
        assertEquals(true, repo.mascotEnabled)
        repo.mascotEnabled = false
        assertEquals(false, repo.mascotEnabled)
    }
}
