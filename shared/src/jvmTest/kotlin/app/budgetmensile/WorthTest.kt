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

class WorthTest {
    private val driver = JdbcSqliteDriver(
        JdbcSqliteDriver.IN_MEMORY,
        Properties().apply { put("foreign_keys", "true") },
    ).also { BudgetDatabase.Schema.create(it) }
    private val clock = object : Clock {
        var now = Instant.parse("2026-12-17T10:00:00Z")
        override fun now(): Instant = now.also { now += 1.minutes }
    }
    private val repo = BudgetRepository(createDatabase(driver), clock)
    private val today = LocalDate(2026, 12, 17)
    private val euro = MoneyFormat("€")

    private fun units(s: String) = euro.parse(s, QUANTITY_DIGITS)!!
    private fun price(s: String) = euro.parse(s, 2 + PRICE_EXTRA_DIGITS)!!
    private fun pillar(name: String): Long {
        repo.addPillar(name)
        return repo.pillars("").last().id!!
    }
    private fun holding(pillar: Long, name: String, quantity: String?, cost: String?, price: String, target: Long? = null): Long {
        repo.addHolding(pillar, name, quantity?.let(::units), cost?.let(::price), price(price), target, today)
        return repo.positions().last().id
    }
    private fun at(id: Long) = repo.positions().single { it.id == id }

    @Test fun valueAndGainUseFractionalPrices() {
        val p = at(holding(pillar("Lungo"), "ETF", "2,5", "100,1234", "110,5"))
        assertEquals(27_625, p.valueCents)
        assertEquals(25_031, p.investedCents)
        assertEquals(2_594, p.gainCents)
        assertEquals(price("100,124"), p.averageCost)
    }

    @Test fun purchasesMoveMoneyAndAverageTheCost() {
        repo.startPeriod(today, 100_000, today)
        repo.addAccount("Corrente", 100_000, today)
        val account = repo.accounts().single().id
        val etf = holding(pillar("Lungo"), "ETF", "2", "100", "120")
        repo.addTrade(etf, 24_000, units("2"), today, account)
        assertEquals(units("4"), at(etf).quantity)
        assertEquals(price("110"), at(etf).averageCost)
        assertEquals(76_000, repo.accounts().single().balanceCents)
        // Vendere non cambia il costo medio.
        repo.addTrade(etf, -13_000, -units("1"), today, account)
        assertEquals(price("110"), at(etf).averageCost)
        assertEquals(36_000, at(etf).valueCents)
        assertEquals(89_000, repo.accounts().single().balanceCents)
        // Investire non è una spesa, vendere non è un'entrata.
        assertEquals(100_000, repo.summary(repo.openPeriod()!!, today).remainingCents)
        assertEquals(emptyList(), repo.months())
        // Annullare un'operazione riporta tutto com'era.
        repo.trades().forEach { repo.deleteTrade(it) }
        assertEquals(units("2"), at(etf).quantity)
        assertEquals(price("100"), at(etf).averageCost)
        assertEquals(100_000, repo.accounts().single().balanceCents)
    }

    @Test fun cannotSellMoreThanOwned() {
        val p = pillar("Lungo")
        val etf = holding(p, "ETF", "0", null, "100")
        val fund = holding(p, "Fondo", null, "50", "60")
        repo.addTrade(etf, 10_000, units("1"), today, null)
        val buy = repo.trades().single()
        assertFailsWith<BudgetException> { repo.addTrade(etf, -20_000, -units("2"), today, null) }
        assertFailsWith<BudgetException> { repo.addTrade(fund, -6_001, null, today, null) }
        assertFailsWith<BudgetException> { repo.addTrade(etf, 100, null, today, null) }
        assertFailsWith<BudgetException> { repo.addTrade(etf, 100, -units("1"), today, null) }
        repo.addTrade(etf, -10_000, -units("1"), today, null)
        assertFailsWith<BudgetException> { repo.deleteTrade(buy) }
        assertEquals(2, repo.trades().size)
    }

    @Test fun holdingByValueFollowsPaymentsAndNewValues() {
        val fund = holding(pillar("Pensione"), "Fondo", null, "1000", "1100")
        repo.addTrade(fund, 10_000, null, today, null)
        assertEquals(120_000, at(fund).valueCents)
        assertEquals(110_000, at(fund).investedCents)
        repo.updatePrice(fund, price("1250"), today)
        assertEquals(125_000, at(fund).valueCents)
        assertEquals(110_000, at(fund).investedCents)
        repo.addTrade(fund, -62_500, null, today, null)
        assertEquals(62_500, at(fund).valueCents)
        assertEquals(55_000, at(fund).investedCents)
    }

    @Test fun editingOnlyThePriceKeepsTradesUndoable() {
        val p = pillar("Lungo")
        val etf = holding(p, "ETF", "3", "100,1234", "138")
        repo.addTrade(etf, 13_900, units("1"), today, null)
        val now = at(etf)
        repo.updateHolding(etf, p, "ETF mondo", now.quantity, now.averageCost, price("140"), 9_000, today)
        repo.deleteTrade(repo.trades().single())
        assertEquals(units("3"), at(etf).quantity)
        assertEquals(42_000, at(etf).valueCents)
        assertEquals("ETF mondo", at(etf).name)
    }

    @Test fun renamingDoesNotRefreshThePriceDate() {
        val p = pillar("Pensione")
        val fund = holding(p, "Fondo", null, "1000", "1100")
        repo.addTrade(fund, 10_000, null, today, null)
        val later = LocalDate(2027, 1, 5)
        repo.updateHolding(fund, p, "Fondo pensione", null, at(fund).averageCost, at(fund).price, null, later)
        assertEquals(today, at(fund).pricedOn)
        repo.updatePrice(fund, at(fund).price, later)
        assertEquals(later, at(fund).pricedOn)
        repo.deleteTrade(repo.trades().single())
        assertEquals(110_000, at(fund).valueCents)
    }

    @Test fun weightsIgnoreHoldingsWithoutTarget() {
        val p = pillar("Lungo")
        holding(p, "Mondo", "1", null, "850", target = 9_000)
        holding(p, "Emergenti", "1", null, "150", target = 1_000)
        holding(p, "Fondo pensione", null, null, "5000")
        val view = repo.pillars("").last()
        val (world, emerging, pension) = view.positions.map { view.weight(it) }
        assertEquals(Weight(8_500, 9_000, 5_000), world)
        assertEquals(Weight.Status.Below, world?.status)
        assertEquals(Weight.Status.Above, emerging?.status)
        assertNull(pension)
        assertEquals(10_000, view.targetSumBp)
        assertEquals(600_000, view.totalCents)
    }

    @Test fun accountsCanBelongToAPillar() {
        val emergency = pillar("Emergenza")
        repo.addAccount("Corrente", 10_000, today)
        repo.addAccount("Deposito", 50_000, today, emergency)
        assertEquals(listOf(10_000L, 50_000L), repo.pillars("").map { it.totalCents })
        repo.deletePillar(emergency)
        assertEquals(listOf(60_000L), repo.pillars("").map { it.totalCents })
    }

    @Test fun deletingKeepsBalancesAndRefusesFullPillars() {
        repo.addAccount("Corrente", 100_000, today)
        val p = pillar("Lungo")
        val etf = holding(p, "ETF", "0", "0", "100")
        repo.addTrade(etf, 10_000, units("1"), today, repo.accounts().single().id)
        assertFailsWith<BudgetException> { repo.deletePillar(p) }
        repo.deleteHolding(etf)
        repo.deletePillar(p)
        assertEquals(90_000, repo.accounts().single().balanceCents)
    }

    @Test fun lastSnapshotOfAMonthStays() {
        repo.recordMonth("Liquidità", today)
        assertEquals(emptyList(), repo.worthHistory())
        repo.addAccount("Corrente", 100_000, today)
        repo.recordMonth("Liquidità", today)
        repo.updateAccount(1, "Corrente", 120_000, today, null)
        repo.recordMonth("Liquidità", LocalDate(2026, 12, 30))
        repo.updateAccount(1, "Corrente", 90_000, today, null)
        repo.recordMonth("Liquidità", LocalDate(2027, 1, 3))
        assertEquals(listOf(90_000L, 120_000L), repo.worthHistory().map { it.totalCents })
        assertEquals(listOf(2027 to 1, 2026 to 12), repo.worthHistory().map { it.year to it.month })
    }

    @Test fun invalidDataIsRefused() {
        val p = pillar("Lungo")
        assertFailsWith<BudgetException> { repo.addPillar(" ") }
        assertFailsWith<BudgetException> { repo.addHolding(null, "ETF", null, null, 1, null, today) }
        assertFailsWith<BudgetException> { repo.addHolding(p, "ETF", null, null, 1, 10_001, today) }
        assertEquals(emptyList(), repo.positions())
    }

    @Test fun decimalsAreWrittenWithoutUselessZeros() {
        assertEquals("100,1234", euro.decimal(price("100,1234"), 8, min = 2))
        assertEquals("120,00", euro.decimal(price("120"), 8, min = 2))
        assertEquals("3", euro.decimal(units("3"), QUANTITY_DIGITS))
        assertEquals("0,00012345", euro.decimal(units("0,00012345"), QUANTITY_DIGITS))
        assertEquals("84,7%", euro.percent(8_472))
        assertEquals("−5,3%", euro.percent(-528))
    }

    @Test fun aPurchaseMovesMoneyWithoutChangingTheTotal() {
        val today = LocalDate(2026, 12, 22)
        val repo = BudgetRepository(createDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { BudgetDatabase.Schema.create(it) }))
        repo.addAccount("Broker", 100_000, LocalDate(2026, 12, 1))
        repo.addPillar("Lungo")
        val account = repo.accounts().single().id
        val pillar = repo.pillars("").last().id
        fun total() = repo.pillars("").sumOf { it.totalCents }
        repo.buyHolding(pillar, "ETF", 300_000_000, 30_150, null, LocalDate(2026, 12, 10), account, today)
        repo.buyHolding(pillar, "Fondo", null, 10_000, null, today, account, today)
        assertEquals(100_000, total())
        assertEquals(59_850, repo.accounts().single().balanceCents)
        assertEquals(listOf(30_150L, 10_000L), repo.positions().map { it.investedCents })
        // L'acquisto si corregge anche spostandolo indietro, ed eliminandolo i soldi tornano.
        val trade = repo.trades().single { it.quantity != null }
        repo.updateTrade(trade.id, trade.holding_id, 31_000, 300_000_000, LocalDate(2026, 12, 5), account)
        assertEquals(59_000, repo.accounts().single().balanceCents)
        assertEquals(31_000, repo.positions().first().investedCents)
        val backup = repo.exportBackup()
        repo.restore(parseBackup(backup.toJson()))
        assertEquals(backup, repo.exportBackup())
        repo.deleteTrade(repo.trades().single { it.quantity != null })
        assertEquals(90_000, repo.accounts().single().balanceCents)
        assertFailsWith<BudgetException> { repo.buyHolding(pillar, "X", 1, 100, null, today, null, today) }
        assertFailsWith<BudgetException> { repo.buyHolding(pillar, "X", 0, 100, null, today, account, today) }
        assertEquals(2, repo.positions().size)
    }

    @Test fun changesAreSplitBetweenSavingAndTheRest() {
        fun worth(year: Int, month: Int, cents: Long) = MonthWorth(year, month, listOf(MonthWorth.Part(0, "", cents)))
        val flows = listOf(MonthFlow(2027, 1, 200_000, 150_000), MonthFlow(2026, 12, 200_000, 230_000), MonthFlow(2026, 11, 100_000, 90_000), MonthFlow(2026, 10, 1, 0))
        // Novembre manca: il suo risparmio finisce in dicembre.
        val changes = worthChanges(listOf(worth(2027, 1, 1_070_000), worth(2026, 12, 1_000_000), worth(2026, 10, 1_015_000)), flows)
        assertEquals(listOf(WorthChange(2027, 1, 70_000, 50_000), WorthChange(2026, 12, -15_000, -20_000)), changes)
        assertEquals(listOf(20_000L, 5_000L), changes.map { it.otherCents })
        assertEquals(emptyList(), worthChanges(listOf(worth(2026, 12, 1)), flows))
    }
}
