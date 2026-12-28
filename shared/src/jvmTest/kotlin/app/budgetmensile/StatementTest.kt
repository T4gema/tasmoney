package app.budgetmensile

import app.budgetmensile.db.BudgetDatabase
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus

/** Movimenti inventati, con le colonne che usano le banche. */
class StatementTest {
    private val repo = BudgetRepository(
        createDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { BudgetDatabase.Schema.create(it) }),
    )
    private val today = LocalDate(2026, 12, 28)
    private val euro = MoneyFormat("€")

    private fun csv(text: String) = read(readCsv(text.trimIndent().encodeToByteArray()))
    private fun read(sheet: Sheet, currency: String = "EUR") = readStatement(listOf(sheet), euro, currency, today)
    private fun row(day: Int, cents: Long, text: String) = Statement.Row(LocalDate(2026, 12, day), cents, text)

    @Test fun onlineBankWithSignedAmounts() {
        val s = csv(
            """
            "Booking Date","Value Date","Partner Name","Partner Iban",Type,"Payment Reference","Account Name","Amount (EUR)","Original Amount","Original Currency"
            2026-12-14,2026-12-15,"Bar Sport, Milano",,Presentment,,Main,-2.5,-2.5,EUR
            2026-12-15,2026-12-15,ACME SRL,IT00X,Credit Transfer,"Stipendio ""di"" dicembre",Main,1500.0,,
            """,
        )
        assertEquals(listOf(row(14, -250, "Bar Sport, Milano"), row(15, 150_000, "Acme Srl")), s.rows)
    }

    @Test fun twoColumnsAndLinesBeforeTheTable() {
        val s = csv(
            """
            Conto Corrente: 0001;;;;;
            Periodo dal 01/12/2026 al 28/12/2026;;;;;
            ;;;;;
            Data_Operazione;Data_Valuta;Entrate;Uscite;Descrizione;Descrizione_Completa
            14/12/2026;12/12/2026;;1.045,30;Pagamento Visa Debit;ESSELUNGA MILANO Carta N. ***** 123 Data operazione 12/12/26
            15/12/2026;15/12/2026;1.500,00;;Bonifico;ACME STIPENDIO DICEMBRE
            16/12/2026;16/12/2026;;-3,00;Pagamento Visa Debit;FARMACIA CENTRALE
            Totale;;1.500,00;1.048,30;;
            """,
        )
        assertEquals(listOf(-104_530L, 150_000L, -300L), s.rows.map { it.cents })
        assertEquals(LocalDate(2026, 12, 14), s.rows[0].date)
        assertTrue(s.rows[0].text.startsWith("Esselunga Milano"), s.rows[0].text)
        assertEquals("Farmacia Centrale", s.rows[2].text)
    }

    @Test fun excelWithCategoryAndCurrency() {
        fun d(day: Int) = LocalDate(1899, 12, 30).daysUntil(LocalDate(2026, 12, day)).toDouble().let { Cell("$it", it) }
        fun n(x: Double) = Cell("$x", x)
        fun c(s: String) = Cell(s)
        val s = read(
            Sheet(
                "Lista Movimenti",
                listOf(
                    listOf(c("Conto"), c("0001")),
                    listOf(c("Data"), c("Operazione"), c("Dettagli"), c("Conto o carta"), c("Categoria "), c("Valuta"), c("Importo")),
                    listOf(d(14), c("Esselunga"), c("PAGAMENTO POS 14/12/2026 ESSELUNGA VIA ROMA"), c("Carta"), c("Alimentari"), c("EUR"), n(-45.3)),
                    listOf(d(15), c("Hotel"), c("LONDON HOTEL PAGATO IN STERLINE"), c("Carta"), c("Viaggi"), c("GBP"), n(-80.0)),
                ),
            ),
        )
        assertEquals(Statement(listOf(row(14, -4_530, "Esselunga")), skipped = 1), s)
    }

    @Test fun cancelledRowsAndMonthFirstDates() {
        val s = read(
            readCsv(
                """
                Type,Started Date,Completed Date,Description,Amount,Fee,Currency,State,Balance
                CARD,12/14/2026,12/16/2026,Coffee House,-3.20,0.00,USD,COMPLETED,90.00
                CARD,12/05/2026,12/06/2026,Book Shop,-20.00,0.00,USD,REVERTED,90.00
                CARD,12/06/2026,12/07/2026,Book Shop,-12.00,0.00,USD,COMPLETED,78.00
                """.trimIndent().encodeToByteArray(),
            ),
            "USD",
        )
        assertEquals(Statement(listOf(row(14, -320, "Coffee House"), row(6, -1_200, "Book Shop")), skipped = 1), s)
    }

    @Test fun aCardListWithoutSignsIsAllSpending() {
        val s = csv("Data;Descrizione;Importo\n14/12/2026;Cinema;9,50\n15/12/2026;Pizzeria;18,00 €")
        assertEquals(listOf(-950L, -1_800L), s.rows.map { it.cents })
        assertEquals(listOf(950L, 1_800L), s.inverted().rows.map { it.cents })
    }

    @Test fun oldEncodingsAreReadAndOtherFilesRefused() {
        val text = "Data;Descrizione;Importo\n14/12/2026;Caffè;-1,20"
        val expected = listOf(row(14, -120, "Caffè"))
        assertEquals(expected, read(readCsv(text.toByteArray(Charsets.ISO_8859_1))).rows)
        assertEquals(expected, read(readCsv(byteArrayOf(-1, -2) + text.toByteArray(Charsets.UTF_16LE))).rows)
        assertEquals(expected, read(readCsv("\uFEFF$text".toByteArray())).rows)
        listOf("%PDF-1.7 ciao", "<html><table>", "\u0000\u0001").forEach { assertFailsWith<UnreadableFile> { readCsv(it.toByteArray()) } }
        assertTrue(csv("solo;testo\nsenza;movimenti").rows.isEmpty())
    }

    private fun MoneyFormat.check(vararg pairs: Pair<String, Long?>) = pairs.forEach { (s, cents) ->
        assertEquals(cents, PaymentParser(this, "EUR").signed(s), s)
    }

    @Test fun signedNumbers() = euro.check(
        "-1.234,56 €" to -123_456, "+12.5" to 1_250, "12,50-" to -1_250, "(12.50)" to -1_250, "−3" to -300, "1,234.56" to 123_456, "EUR" to null, "" to null,
        "12/12/2026 x" to null,
    )

    private fun setUp(): Long {
        repo.startPeriod(LocalDate(2026, 12, 1), 100_000, today)
        repo.addAccount("Corrente", 50_000, LocalDate(2026, 12, 1))
        return repo.accounts().single().id
    }

    @Test fun onlyWhatIsMissingIsProposed() {
        val account = setUp()
        repo.addAccount("Risparmi", 0, today)
        val savings = repo.accounts().last().id
        // Registrata il giorno della spesa, contabilizzata tre giorni dopo.
        repo.addExpense(4_530, LocalDate(2026, 12, 10), "Spesa", accountId = account)
        repo.addExpense(120, LocalDate(2026, 12, 12), "Caffè", accountId = account)
        repo.addTransfer(10_000, LocalDate(2026, 12, 12), account, savings)
        val statement = Statement(
            listOf(
                row(13, -4_530, "Esselunga"), row(12, -120, "Bar"), row(12, -120, "Bar"), row(12, -10_000, "Giroconto"),
                row(15, -3_800, "Palestra"), row(16, 2_000, "Rimborso"), Statement.Row(LocalDate(2026, 11, 3), -700, "Vecchia"),
            ),
        )
        val check = repo.importStatement(statement, account, "Estratto conto", today)
        assertEquals(listOf("Bar", "Palestra", "Rimborso"), check.fresh.map { it.text })
        assertEquals(3 to 1, check.known to check.old)
        assertEquals(setOf(120L, 3_800L, -2_000L), repo.pending().map { it.amount_cents }.toSet())
        assertTrue(repo.pending().all { it.account_id == account && it.imported })
        // Non è un'app che manda notifiche.
        assertTrue(repo.sources().isEmpty())
        // Lo stesso file, anche dopo aver scartato qualcosa, non ripropone nulla.
        repo.discard(repo.pending().first { it.amount_cents == 3_800L })
        assertEquals(emptyList(), repo.importStatement(statement, account, "Estratto conto", today).fresh)
        // Per un altro conto è tutto da vedere, tranne ciò che lì c'è già.
        assertEquals(6, repo.compare(Statement(statement.rows.dropLast(1)), savings, today).fresh.size)
    }

    @Test fun sameAmountFarAwayIsAnotherExpense() {
        val account = setUp()
        repo.addExpense(999, LocalDate(2026, 12, 2), "Abbonamento", accountId = account)
        assertEquals(1, repo.compare(Statement(listOf(row(20, -999, "Abbonamento"))), account, today).fresh.size)
        assertEquals(0, repo.compare(Statement(listOf(row(7, -999, "Abbonamento"))), account, today).fresh.size)
        assertEquals(1, repo.compare(Statement(listOf(row(2, 999, "Rimborso"))), account, today).fresh.size)
        assertEquals(1, repo.compare(Statement(listOf(Statement.Row(today.minus(-1, DateTimeUnit.DAY), -5, "Domani"))), account, today).old)
    }
}
