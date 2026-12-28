package app.budgetmensile

import app.budgetmensile.db.Pending
import kotlin.math.absoluteValue
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** L'origine dei pagamenti letti da un estratto conto: una per conto, così due file non si confondono. */
private const val STATEMENT = "statement:"

/** Da un file scelto dall'utente, non da un'app che manda notifiche. */
fun isImported(sourceId: String) = sourceId == SCREENSHOT || sourceId.startsWith(STATEMENT)
val Pending.imported: Boolean get() = isImported(source_id)

/** I movimenti di un file della banca. [skipped] sono quelli annullati o in un'altra valuta. */
data class Statement(val rows: List<Row>, val skipped: Int = 0) {
    /** Importo negativo per un'uscita, come lo scrive la banca. */
    data class Row(val date: LocalDate, val cents: Long, val text: String)

    /** Alcune carte scrivono le spese senza segno e i rimborsi con il meno. */
    fun inverted() = copy(rows = rows.map { it.copy(cents = -it.cents) })
}

private const val MAX_CSV_ROWS = 20_000

/** Un file .xlsx è un archivio ZIP. */
fun isZip(bytes: ByteArray) = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

/** Il testo di un CSV, scritto in UTF-8, UTF-16 o nella codifica di Windows. Solleva [UnreadableFile] se non è testo. */
fun readCsv(bytes: ByteArray): Sheet {
    fun byte(i: Int) = bytes.getOrElse(i) { 0 }.toInt() and 0xFF
    val text = when {
        byte(0) == 0xFF && byte(1) == 0xFE -> utf16(bytes, low = 0)
        byte(0) == 0xFE && byte(1) == 0xFF -> utf16(bytes, low = 1)
        bytes.any { it == 0.toByte() } -> throw UnreadableFile("binario")
        else -> try {
            bytes.decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            CharArray(bytes.size) { i -> byte(i).let { if (it == 0x80) '€' else it.toChar() } }.concatToString()
        }
    }.removePrefix("\uFEFF")
    val start = text.trimStart().take(5)
    // PDF e pagine web rinominate in .xls.
    if (start.startsWith("%PDF") || start.startsWith("<")) throw UnreadableFile("non è un CSV")
    // Vince il separatore che divide più righe nello stesso numero di colonne.
    val best = listOf(';', '\t', ',', '|').map { split(text, it) }.maxBy { rows ->
        rows.take(200).filter { it.size > 1 }.groupingBy { it.size }.eachCount().maxOfOrNull { (columns, n) -> n * minOf(columns, 12) } ?: 0
    }
    return Sheet("", best.map { row -> row.map { cell -> cell.trim().ifEmpty { null }?.let { Cell(it) } } })
}

private fun utf16(bytes: ByteArray, low: Int) = CharArray(bytes.size / 2) { i ->
    ((bytes[i * 2 + 1 - low].toInt() and 0xFF shl 8) or (bytes[i * 2 + low].toInt() and 0xFF)).toChar()
}.concatToString()

private fun split(text: String, separator: Char): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val cell = StringBuilder()
    var quoted = false
    var i = 0
    fun endCell() {
        row += cell.toString()
        cell.clear()
    }
    fun endRow() {
        endCell()
        rows += row
        row = mutableListOf()
    }
    while (i < text.length && rows.size < MAX_CSV_ROWS) {
        val c = text[i]
        when {
            quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
            quoted && c == '"' -> quoted = false
            quoted -> cell.append(c)
            // Le virgolette contano solo all'inizio: altrove fanno parte del testo.
            c == '"' && cell.isBlank() -> { cell.clear(); quoted = true }
            c == separator -> endCell()
            c == '\n' -> endRow()
            c != '\r' -> cell.append(c)
        }
        i++
    }
    if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
    return rows
}

private fun words(list: String) = Regex(list, RegexOption.IGNORE_CASE)

private val DATE = words("\\bdat[ae]\\b|\\bdate\\b|^giorno|^day$|buchungstag|^fecha")
private val BEST_DATE = words("operazione|transaction|started|movimento")
private val VALUE_DATE = words("valuta|value")
private val AMOUNT = words("^importo|^amount|^ammontare|^betrag|^importe|^montant|^lordo|^gross")
private val OUT = words("^uscit|^addebit|^dare\\b|^debit|paid out|money out|withdraw|^spese$")
private val IN = words("^entrat|^accredit|^avere\\b|^credit|paid in|money in|^deposit")
private val OTHER_AMOUNT = words("original|foreign|commission|\\bfee")
private val DIRECTION = words("^segno|direction|debit.*credit|credit.*debit|dare.*avere|avere.*dare|addebit.*accredit|accredit.*addebit")
private val OUTGOING = words("^(-|d|dbit|dr|debit|dare|addebito|uscita|out)$")
private val SHOP = words("esercente|merchant|partner name|payee|beneficiari|controparte|counterparty|^nome$|^name$")
private val DETAILS = words("descri|operazion|causale|dettagl|details|reference|riferiment|concept|verwendung|narrative|memo|^note")
private val CURRENCY = words("^(valuta|divisa|currency)$")
private val STATE = words("^(stato|status|state)\\b")
private val CANCELLED = words("revert|declin|fail|cancel|annull|rifiut|storn")
private val TOTALS = words("^(saldo|totale|total|balance)\\b")

/** Ciò che le banche aggiungono attorno al nome del negozio. */
private val NOISE = words(
    "\\bdata\\s+(?:operazione|contabile|valuta)\\b|\\b(?:pagament[oi]|acquist[oi]|operazione|addebito|transazione|payment|purchase)\\b(?:\\s+(?:pos|carta|con carta|visa|mastercard|debit|contactless|su|sdd|diretto|to|at))*|" +
        "\\bpos\\b|\\bcarta\\s+(?:n\\.?\\s*)?[*x•\\d]+(?:\\s?\\d{2,4}\\b)?|[*x•]{2,}\\s?\\d+|\\b(?:del|il|in data|data|ore|alle ore|on)\\s+\\d[\\d/.:-]*|" +
        "\\b\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}\\b|\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b|\\b\\d{6,}\\b|\\b(?:presso|c/o)\\b",
)

/** Riconosce i movimenti dalle intestazioni, qualunque sia la banca. Vuoto se non ne trova. */
fun readStatement(sheets: List<Sheet>, money: MoneyFormat, currency: String, today: LocalDate): Statement =
    sheets.flatMap { sheet -> sheet.rows.indices.take(60).mapNotNull { StatementTable.at(sheet, it) } }
        .map { it.read(money, currency, today) }.maxByOrNull { it.rows.size } ?: Statement(emptyList())

private class StatementTable(
    val sheet: Sheet, val headerRow: Int, val names: List<String>,
    val date: Int, val amount: Int, val out: Int, val into: Int,
) {
    fun find(regex: Regex, vararg not: Int) = names.indices.firstOrNull { it !in not && names[it].contains(regex) } ?: -1

    fun read(money: MoneyFormat, currency: String, today: LocalDate): Statement {
        val scale = 10.0.pow(money.decimals)
        val parser = PaymentParser(money, currency)
        val body = sheet.rows.drop(headerRow + 1)
        fun List<Cell?>.text(i: Int) = getOrNull(i)?.text?.trim().orEmpty()
        fun List<Cell?>.cents(i: Int): Long? {
            val cell = getOrNull(i) ?: return null
            return cell.number?.let { (it * scale).roundToLong() } ?: parser.signed(cell.text)
        }
        val dayFirst = dayFirst(body.map { it.text(date) }) ?: (currency != "USD")
        val unit = find(CURRENCY)
        val state = find(STATE)
        val direction = find(DIRECTION).takeIf { it != out && it != into && it != amount } ?: -1
        val text = textColumn(body)
        var skipped = 0
        val rows = body.mapNotNull { r ->
            val day = r.getOrNull(date)?.let { day(it, dayFirst, parser, today) } ?: return@mapNotNull null
            var cents = if (amount >= 0) r.cents(amount) ?: 0 else (r.cents(into) ?: 0).absoluteValue - (r.cents(out) ?: 0).absoluteValue
            if (direction >= 0 && r.text(direction).contains(OUTGOING)) cents = -cents.absoluteValue
            val note = text.firstNotNullOfOrNull { c -> r.text(c).ifEmpty { null } }.orEmpty()
            val other = unit >= 0 && r.text(unit).let { it.length == 3 && !it.equals(currency, ignoreCase = true) }
            when {
                cents == 0L || note.contains(TOTALS) -> null
                other || state >= 0 && r.text(state).contains(CANCELLED) -> { skipped++; null }
                else -> Statement.Row(day, cents, shop(note, parser))
            }
        }
        val found = Statement(rows, skipped)
        // Nessun segno in tutto il file: è l'elenco delle spese di una carta.
        return if (amount >= 0 && direction < 0 && rows.isNotEmpty() && rows.none { it.cents < 0 }) found.inverted() else found
    }

    /**
     * Prima il nome del negozio, se ha una colonna sua. Altrimenti la descrizione che distingue meglio le righe:
     * "Pagamento POS" ripetuto ovunque non dice nulla. A parità, la più corta.
     */
    private fun textColumn(body: List<List<Cell?>>): List<Int> {
        val used = setOf(date, amount, out, into)
        val shop = names.indices.filter { it !in used && names[it].contains(SHOP) }
        val sample = body.take(300)
        fun values(i: Int) = sample.mapNotNull { it.getOrNull(i)?.takeIf { c -> c.number == null }?.text?.trim()?.ifEmpty { null } }
        val details = names.indices.filter { it !in used && it !in shop && names[it].contains(DETAILS) && !names[it].contains(DATE) }
        val variety = details.associateWith { values(it).distinct().size }
        val most = variety.values.maxOrNull() ?: 0
        val ranked = details.sortedWith(
            compareBy({ variety.getValue(it) * 10 < most * 7 }, { i -> values(i).let { v -> if (v.isEmpty()) 0.0 else v.sumOf { it.length }.toDouble() / v.size } }),
        )
        return shop + ranked
    }

    private fun day(cell: Cell, dayFirst: Boolean, parser: PaymentParser, today: LocalDate): LocalDate? {
        cell.number?.let {
            if (it !in 20_000.0..80_000.0) return null
            return (if (sheet.from1904) LocalDate(1904, 1, 1) else LocalDate(1899, 12, 30)).plus(it.toInt(), DateTimeUnit.DAY)
        }
        fun date(y: Int, m: Int, d: Int) = try {
            LocalDate(if (y < 100) 2000 + y else y, m, d)
        } catch (_: IllegalArgumentException) {
            null
        }
        YEAR_FIRST.find(cell.text)?.let { val (y, m, d) = it.destructured; return date(y.toInt(), m.toInt(), d.toInt()) }
        YEAR_LAST.find(cell.text)?.let {
            val (a, b, y) = it.destructured
            return if (dayFirst) date(y.toInt(), b.toInt(), a.toInt()) else date(y.toInt(), a.toInt(), b.toInt())
        }
        return parser.parseDate(cell.text, today, wholeLine = true)
    }

    companion object {
        private val YEAR_FIRST = Regex("^\\s*(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})(?!\\d)")
        private val YEAR_LAST = Regex("^\\s*(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{4}|\\d{2})(?!\\d)")

        fun at(sheet: Sheet, i: Int): StatementTable? {
            // Un numero in un'intestazione vuol dire che è già una riga di dati. "Data_Operazione" si legge come due parole.
            val names = sheet.rows[i].map { if (it?.number != null) "" else it?.text?.replace('_', ' ')?.trim().orEmpty() }
            if (names.count { it.isNotEmpty() } < 2) return null
            fun find(regex: Regex, not: Regex? = null) =
                names.indices.firstOrNull { names[it].length < 60 && names[it].contains(regex) && (not == null || !names[it].contains(not)) } ?: -1
            val dates = names.indices.filter { names[it].length < 60 && names[it].contains(DATE) }
            val date = dates.firstOrNull { names[it].contains(BEST_DATE) } ?: dates.firstOrNull { !names[it].contains(VALUE_DATE) } ?: dates.firstOrNull() ?: return null
            val out = find(OUT, DIRECTION)
            val into = find(IN, DIRECTION)
            val amount = if (out >= 0 && into >= 0) -1 else find(AMOUNT, OTHER_AMOUNT)
            if (amount < 0 && (out < 0 || into < 0)) return null
            return StatementTable(sheet, i, names, date, amount, out, into)
        }

        /** Un numero oltre il 12 rivela se viene prima il giorno o il mese. Null se il file non lo dice. */
        private fun dayFirst(dates: List<String>): Boolean? = dates.firstNotNullOfOrNull { s ->
            YEAR_LAST.find(s)?.let { m ->
                val (a, b) = m.destructured
                if (a.toInt() > 12) true else if (b.toInt() > 12) false else null
            }
        }
    }
}

private fun shop(text: String, parser: PaymentParser): String {
    val clean = text.replace(NOISE, " ").replace(Regex("\\s+"), " ").trim(' ', '-', '.', ',', ':', '/', '*')
    return parser.tidy(clean.takeIf { s -> s.count { it.isLetter() } >= 2 } ?: text)
}

/** La banca registra una spesa anche giorni dopo che è stata fatta. */
private const val BANK_DELAY = 5

/** [fresh] mancano nell'app; [known] ci sono già; [old] sono precedenti al primo periodo, o future. */
data class StatementCheck(val fresh: List<Statement.Row>, val known: Int, val old: Int)

/**
 * Cerca nell'app ogni riga dell'estratto conto: stesso importo e stesso verso, a pochi giorni di distanza.
 * Ogni spesa vale per una riga sola, così due caffè uguali con uno solo registrato ne lasciano uno da aggiungere.
 */
fun BudgetRepository.compare(statement: Statement, accountId: Long?, today: LocalDate): StatementCheck {
    class Known(val date: LocalDate, val cents: Long)
    fun here(account: Long?) = accountId == null || account == null || account == accountId
    val known = mutableListOf<Known>()
    q.allExpenses().executeAsList().filter { here(it.account_id) }.mapTo(known) { Known(it.date, -it.amount_cents) }
    movements().forEach { m ->
        if (m.isTransfer) {
            if (accountId != null && m.from_id == accountId) known += Known(m.date, -m.amount_cents)
            if (accountId != null && m.to_id == accountId) known += Known(m.date, m.amount_cents)
        } else if (here(m.to_id)) known += Known(m.date, m.amount_cents)
    }
    trades().filter { here(it.account_id) }.mapTo(known) { Known(it.date, -it.amount_cents) }
    pending().filter { here(it.account_id) }.mapTo(known) { Known(it.date, -it.amount_cents) }
    val seen = seen(accountId)
    val first = q.allPeriods().executeAsList().firstOrNull()?.start_date
    var already = 0
    var old = 0
    val fresh = numbered(statement.rows).filter { (row, fingerprint) ->
        val match = known.filter { it.cents == row.cents && row.date.toEpochDays() - it.date.toEpochDays() in -1..BANK_DELAY }
            .minByOrNull { (row.date.toEpochDays() - it.date.toEpochDays()).absoluteValue }
        if (match != null) known.remove(match)
        when {
            match != null || fingerprint in seen -> { already++; false }
            row.date > today || row.cents < 0 && (first == null || row.date < first) -> { old++; false }
            else -> true
        }
    }.map { it.first }
    return StatementCheck(fresh, already, old)
}

/** Due righe identiche nello stesso file restano distinte. */
private fun numbered(rows: List<Statement.Row>): List<Pair<Statement.Row, Long>> {
    val times = mutableMapOf<Statement.Row, Int>()
    return rows.map { row ->
        val n = (times[row] ?: 0) + 1
        times[row] = n
        row to "${row.date}\n${row.cents.absoluteValue}\n${row.text}\n$n".hashCode().toLong()
    }
}

private fun sourceOf(accountId: Long?) = STATEMENT + (accountId ?: "")

/** Già proposte da un file precedente, anche se poi scartate. */
private fun BudgetRepository.seen(accountId: Long?): Set<Long> = q.fingerprintsOf(sourceOf(accountId)).executeAsList().toSet()

/** Mette tra i pagamenti da confermare solo ciò che manca. */
fun BudgetRepository.importStatement(statement: Statement, accountId: Long?, name: String, today: LocalDate): StatementCheck =
    q.transactionWithResult {
        val check = compare(statement, accountId, today)
        val source = sourceOf(accountId)
        q.addSource(source, name)
        q.setSourceAccount(accountId, source)
        val left = check.fresh.toMutableList()
        numbered(statement.rows).forEach { (row, fingerprint) ->
            if (left.remove(row)) q.insertDetected(source, -row.cents, row.text, row.date, clock.now(), fingerprint)
        }
        check
    }
