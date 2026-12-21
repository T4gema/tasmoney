package app.budgetmensile

import app.budgetmensile.db.BudgetDatabase
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus

/** Foglio con dati inventati. */
class SheetImportTest {
    private val repo = BudgetRepository(
        createDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
                .also { BudgetDatabase.Schema.create(it) },
        ),
    )
    private val today = LocalDate(2026, 12, 17)

    private fun d(y: Int, m: Int, day: Int) = LocalDate(1899, 12, 30).daysUntil(LocalDate(y, m, day))

    private fun table(name: String, vararg rows: List<Any?>) = Sheet(name, rows.map { row ->
        row.map { v -> v?.let { if (it is Number) Cell(it.toString(), it.toDouble()) else Cell(it.toString()) } }
    })

    private val sheets = listOf(
        table(
            "Portafoglio",
            listOf("STRUMENTI"),
            listOf("Nome Strumento / ETF", "ISIN", "Ticker", "Quote Possedute", "PMC (€)", "Prezzo Attuale (€)", "Controvalore (€)"),
            listOf("Indice Mondo UCITS", "X", "AAAA.MI", 4, 100.5, 110.25, 441),
            listOf("Indice Monetario Overnight", "X", "BBBB.MI", 2.5, 10, 11, 27.5),
            listOf("Obbligazioni vuote", null, null, null, null, null, 0),
            listOf("Fondo Pensione", null, null, null, null, null, 1500),
            emptyList(),
            listOf("Asset", "Target % (Quota Azioni)", "Target % (Effettivo)", "Valore Attuale (€)"),
            listOf("AAAA (Mondo)", 0.9, 0.9, 441),
            listOf("TOTALE", 1, 1, 441),
        ),
        table(
            "Conti",
            listOf("Conto / Banca", "Saldo Iniziale (€)", "Spese (€)", "Saldo Attuale Disponibile (€)", null, "Mese", "Saldo Iniziale A"),
            listOf("Banca A", 1000, 200, 800, null, d(2026, 9, 1), 5),
            listOf("Banca B (spiccioli)", 50, 0, 49.99),
            listOf("TOTALE LIQUIDITÀ", 1050, 200, 849.99),
        ),
        table(
            "Storico",
            listOf("Data Snapshot", "1° Pilastro - Liquidità (Conti)", "2° Pilastro - Fondo Emergenza (X)", "3° Pilastro - Obbligazioni (Medio Termine)", "4° Pilastro - Portafoglio (Lungo termine)", "NET WORTH TOTALE", "Delta"),
            listOf(d(2026, 8, 31), 900, 100, 0, 300, 1300, "-"),
            listOf(d(2026, 9, 30), 850, 101, 0, 310.5, 1261.5, 5),
        ),
        table(
            "Dashboard",
            listOf("Mese Selezionato", 9, 2026, null, null, null, "Mese", "Stipendio/Ingressi", "Ricarica"),
            listOf(null, null, null, null, null, null, d(2026, 8, 1), 0, 0),
            listOf(null, null, null, null, null, null, d(2026, 9, 1), 1500, 700),
        ),
        table(
            "Spese",
            listOf("Data", "Categoria / Descrizione", "Importo (€)", "Conto Utilizzato", "Mese (Auto)"),
            listOf(d(2026, 8, 1), null, 42.5),
            listOf(d(2026, 8, 25), "Supermercato Uno", 12.5, "Banca A", "08/2026"),
            listOf(d(2026, 9, 2), "Cinema", 9, "Banca B", "09/2026"),
            listOf(d(2026, 9, 2), "Cinema", 9, "Banca B", "09/2026"),
            listOf(d(2027, 9, 2), "Futura", 9, "Banca B", "09/2026"),
        ),
    )

    private fun import(preview: Boolean = false) = repo.importSheet(readSheets(sheets), today, 2, preview) { guessKind(it)?.name }

    @Test fun everythingIsRecognized() {
        repo.startPeriod(LocalDate(2026, 12, 1), 100_000, today)
        repo.addPillar("Fondo emergenza")
        repo.addPillar("Lungo termine")
        val before = repo.exportBackup()

        assertEquals(SheetResult(3, 1, 2, 3, 2, 0), import(preview = true))
        assertEquals(before, repo.exportBackup())
        assertFalse(repo.canUndoImport())

        import()
        val backup = repo.exportBackup()
        backup.validate()
        assertEquals(
            listOf("2026-08-01" to "2026-08-31", "2026-09-01" to "2026-11-30", "2026-12-01" to "null"),
            backup.periods.map { it.startDate.toString() to it.endDate.toString() },
        )
        val (september, august) = repo.closedPeriods()
        assertEquals(1_250, repo.summary(august, today).budgetCents)
        assertEquals(150_000, repo.summary(september, today).budgetCents)
        assertEquals(1_800, repo.summary(september, today).spentCents)
        // Il periodo aperto resta com'era, e i saldi sono quelli del foglio.
        assertEquals(100_000, repo.summary(repo.openPeriod()!!, today).budgetCents)
        assertEquals(listOf("Banca A" to 80_000L, "Banca B (spiccioli)" to 4_999L), repo.accounts().map { it.name to it.balanceCents })
        val shop = backup.expenses.single { it.note == "Supermercato Uno" }
        assertEquals(Triple("Groceries", true, repo.accounts().first().id), Triple(shop.category, shop.need, shop.accountId))
        assertEquals(repo.accounts().last().id, backup.expenses.last().accountId)

        val pillars = repo.pillars("Liquidità").associateBy { it.name }
        // L'obbligazionario a zero crea solo il suo pilastro, per i mesi a venire.
        assertEquals(setOf("Liquidità", "Fondo emergenza", "Lungo termine", "Obbligazioni"), pillars.keys)
        assertEquals(listOf("Indice Monetario Overnight"), pillars.getValue("Fondo emergenza").positions.map { it.name })
        val world = pillars.getValue("Lungo termine").positions.first { it.quantity != null }
        assertEquals(listOf(44_100L, 40_200L, 9_000L), listOf(world.valueCents, world.investedCents, world.targetBp))
        assertEquals(150_000, pillars.getValue("Lungo termine").positions.first { it.quantity == null }.valueCents)
        val history = repo.worthHistory().associate { it.month to it.totalCents }
        assertEquals(mapOf(8 to 130_000L, 9 to 126_150L), history)

        // Una seconda volta non aggiunge nulla.
        assertTrue(import(preview = true).isEmpty)
        repo.undoImport()
        assertEquals(before, repo.exportBackup())
        assertFalse(repo.canUndoImport())
    }

    @Test fun emptyAppGetsAnOpenPeriod() {
        import()
        repo.exportBackup().validate()
        assertEquals(LocalDate(2026, 9, 1), repo.openPeriod()?.start_date)
    }

    @Test fun unknownTablesAreIgnored() {
        val other = listOf(table("Lista", listOf("Film", "Voto"), listOf("Uno", 8)), table("Vuoto"))
        assertTrue(readSheets(other).isEmpty)
    }

    private fun zip(vararg files: Pair<String, String>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (n, s) -> z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray()) } }
    }.toByteArray().let(::ByteArrayInputStream)

    @Test fun xlsxCells() {
        val main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
        val rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val sheet = readXlsx(
            zip(
                "xl/workbook.xml" to "<workbook xmlns='$main' xmlns:r='$rel'><sheets><sheet name='A &amp; B' sheetId='1' r:id='r7'/></sheets></workbook>",
                "xl/_rels/workbook.xml.rels" to "<Relationships><Relationship Id='r7' Target='worksheets/sheet1.xml'/></Relationships>",
                "xl/sharedStrings.xml" to "<sst xmlns='$main'><si><t>Uno</t></si><si><r><t>Du</t></r><r><t>e</t></r></si></sst>",
                "xl/worksheets/sheet1.xml" to "<worksheet xmlns='$main'><sheetData><row r='2'><c r='A2' t='s'><v>1</v></c>" +
                    "<c r='C2'><f>1+1</f><v>2.5</v></c><c r='AA2' t='str'><v>x</v></c><c r='D2' t='e'><v>#N/A</v></c></row></sheetData></worksheet>",
            ),
        ).single()
        assertEquals("A & B", sheet.name)
        assertEquals(emptyList(), sheet.rows[0])
        assertEquals(listOf(Cell("Due"), null, Cell("2.5", 2.5), null), sheet.rows[1].take(4))
        assertEquals(Cell("x"), sheet.rows[1][26])
        assertFailsWith<IOException> { readXlsx(ByteArrayInputStream("non è un foglio".toByteArray())) }
    }
}
