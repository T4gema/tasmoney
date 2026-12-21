package app.budgetmensile

import app.budgetmensile.db.BudgetDatabase
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

class QuotesTest {
    private val etf = "IE00B4L5Y983"
    private val btp = "IT0005398406"
    private val header = "TradingDateTime,PublicationDateTime,MifidInstrumentID,MifidPrice,MifidPriceNotation,MifidCurrency," +
        "NotionalCurrency,MmtMarketMechanism,MmtNegotiationIndicator,MmtModificationIndicator"

    private fun row(
        time: String, isin: String, price: String, notation: String = "MONE", currency: String = "EUR",
        mechanism: String = "1", negotiated: String = "-", modified: String = "-",
    ) = listOf(
        "2026-12-17T$time.000000Z", "x", isin, price, notation, if (notation == "MONE") currency else "",
        if (notation == "PERC") currency else "", mechanism, negotiated, modified,
    ).joinToString(",") { "\"$it\"" }

    private fun zip(vararg lines: String) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry("a.csv")); it.write(lines.joinToString("\n").toByteArray()) }
    }.toByteArray()

    private fun read(vararg rows: String) =
        readQuotes(ByteArrayInputStream(zip("\uFEFF(c) Euronext, tutti i diritti, riservati", header, *rows)), setOf(etf, btp), "EUR")

    @Test fun lastMarketPriceWins() {
        val quotes = read(
            row("16:35:00", etf, "127.7000000"),
            row("09:00:00", etf, "120.0000000"), // i file non sono in ordine
            row("16:40:00", etf, "1.0000000", mechanism = "4"),
            row("16:41:00", etf, "2.0000000", negotiated = "NLIQ"),
            row("16:42:00", etf, "3.0000000", modified = "CANC"),
            row("16:43:00", etf, "4.0000000", currency = "USD"),
            row("16:44:00", etf, ""),
            row("16:45:00", "US0378331005", "9.0000000"),
            row("11:00:00", btp, "68.0800000", "PERC"),
            row("12:00:00", btp, "70.0000000", "PERC", currency = "USD"),
        )
        assertEquals(mapOf(etf to 12_770_000_000, btp to 68_080_000), quotes.mapValues { it.value.price })
        assertEquals(Instant.parse("2026-12-17T16:35:00Z"), quotes.getValue(etf).at)
    }

    @Test fun anUnknownFormatIsRefused() {
        assertFailsWith<IOException> { readQuotes(ByteArrayInputStream(zip("<html>", "ciao")), setOf(etf), "EUR") }
        assertFailsWith<IOException> { readQuotes(ByteArrayInputStream("<html>".toByteArray()), setOf(etf), "EUR") }
    }

    @Test fun isinHasACheckDigit() {
        assertTrue(listOf(etf, btp, "US0378331005", "NL0011585146").all(::isIsin))
        assertFalse(listOf("IE00B4L5Y984", "IE00B4L5Y98", "ie00b4l5y983", "").any(::isIsin))
    }

    @Test fun searchFindsAllTheWords() {
        val all = parseInstruments("E\t$etf\tiShares Core MSCI World\nE\tIE00BK5BQT80\tVanguard Ftse All-World\nrotta\nB\t$btp\tBTP TF 2,45% ST50")
        assertEquals(3, all.size)
        assertEquals(listOf(etf), all.search("world ishares").map { it.isin })
        assertEquals(listOf("IE00BK5BQT80"), all.search("all world").map { it.isin })
        assertEquals(listOf(btp), all.search("it00053984").map { it.isin })
        assertEquals(2, all.search("world").size)
        assertEquals(emptyList(), all.search("wo"))
    }

    private val repo = BudgetRepository(createDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { BudgetDatabase.Schema.create(it) }))
    private val today = LocalDate(2026, 12, 18)
    private fun quote(price: Long, day: Int) = Quote(price, Instant.parse("2026-12-${day}T12:00:00Z"))
    private fun apply(etag: String, quote: Quote) = repo.applyQuotes(repo.quoteRequests().first(), QuoteFile(etag, mapOf(etf to quote)), today)

    @Test fun pricesAreAppliedAndFilesAreNotReadTwice() {
        repo.addPillar("Lungo")
        val pillar = repo.pillars("").last().id
        assertEquals(emptyList(), repo.quoteRequests())
        repo.addHolding(pillar, "ETF", 200_000_000, null, 10_000_000_000, null, today, etf, InstrumentKind.Etf)
        assertNull(repo.quoteRequests().single().etag)
        // Il prezzo scritto oggi cede a quello di borsa di ieri: lo strumento è collegato.
        apply("a", quote(12_000_000_000, 17))
        val p = repo.positions().single()
        assertEquals(24_000L to LocalDate(2026, 12, 17), p.valueCents to p.pricedOn)
        assertNull(p.changeCents)
        assertEquals("a", repo.quoteRequests().single().etag)
        assertEquals(listOf(QuoteWindow.Previous, QuoteWindow.Today), repo.quoteRequests(now = true).map { it.window })
        apply("b", quote(12_100_000_000, 18))
        apply("c", quote(9_000_000_000, 16)) // più vecchio: resta nello storico, non cambia il prezzo
        assertEquals(24_200L to 200L, repo.positions().single().run { valueCents to changeCents })
        assertEquals(3, repo.quoteHistory(etf).size)
        repo.addHolding(pillar, "Altro", 100_000_000, null, 1, null, today, "IE00BK5BQT80", InstrumentKind.Etf)
        assertNull(repo.quoteRequests().single().etag)
        assertFailsWith<BudgetException> { repo.addHolding(pillar, "X", 1, null, 1, null, today, "IE00B4L5Y984", InstrumentKind.Etf) }
    }

    @Test fun aRestoredPriceDoesNotGoBack() {
        repo.addPillar("Lungo")
        repo.addHolding(repo.pillars("").last().id, "ETF", 100_000_000, null, 1, null, today, etf, InstrumentKind.Etf)
        apply("a", quote(12_000_000_000, 17))
        apply("b", quote(12_100_000_000, 18))
        repo.restore(repo.exportBackup())
        // Dopo il ripristino si rilegge il file del giorno prima.
        apply("a", quote(12_000_000_000, 17))
        assertEquals(12_100L to today, repo.positions().single().run { valueCents to pricedOn })
        repo.applyQuotes(repo.quoteRequests(now = true).last(), QuoteFile(null, mapOf(etf to quote(12_200_000_000, 18))), today)
        assertEquals(12_200L to 200L, repo.positions().single().run { valueCents to changeCents })
    }

    @Test fun nothingIsKeptForWhatIsNoLongerOwned() {
        repo.addPillar("Lungo")
        repo.addHolding(repo.pillars("").last().id, "ETF", 100_000_000, null, 1, null, today, etf, InstrumentKind.Etf)
        apply("a", quote(100, 17))
        val old = repo.quoteRequests().single()
        repo.applyQuotes(old, QuoteFile("b", mapOf(etf to Quote(90, Instant.parse("2025-01-10T12:00:00Z")))), today)
        assertEquals(1, repo.quoteHistory(etf).size)
        repo.deleteHolding(repo.positions().single().id)
        assertEquals(emptyList(), repo.quoteHistory(etf))
    }

    @Test fun gainCountsOnlyWhatHasACost() {
        repo.addPillar("Lungo")
        val pillar = repo.pillars("").last().id
        repo.addHolding(pillar, "A", 200_000_000, 10_000_000_000, 12_000_000_000, null, today)
        repo.addHolding(pillar, "B", 100_000_000, null, 5_000_000_000, null, today)
        assertEquals(Gain(20_000, 4_000, without = 1), repo.positions().gain())
        assertEquals(20.0, repo.positions().gain()?.percent)
        assertNull(repo.positions().drop(1).gain())
    }

    @Test fun worthIsRecordedDayByDay() {
        repo.addAccount("Conto", 100_000, LocalDate(2026, 10, 1))
        repo.recordMonth("Liquidità", LocalDate(2026, 12, 17))
        repo.restore(repo.exportBackup().let { b -> b.copy(snapshots = b.snapshots + BackupSnapshot("2026-10", 0, "Liquidità", 80_000)) })
        repo.addIncome(5_000, LocalDate(2026, 12, 18), "", repo.accounts().single().id)
        repo.recordMonth("Liquidità", today)
        repo.recordMonth("Liquidità", today)
        // Ottobre viene dalla fotografia di fine mese; dicembre dai giorni.
        assertEquals(
            listOf(LocalDate(2026, 10, 31) to 80_000L, LocalDate(2026, 12, 17) to 100_000L, today to 105_000L), repo.worthPoints(),
        )
    }
}
