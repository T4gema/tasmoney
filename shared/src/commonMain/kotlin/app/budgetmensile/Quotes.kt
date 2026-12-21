package app.budgetmensile

import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

/** [file] è il nome del file di Euronext in cui si trova quel tipo di strumento. */
enum class InstrumentKind(val code: String, val file: String) {
    Etf("E", "ETFS_FUNDS"), Stock("S", "EQUITIES"), Bond("B", "FIXED_INCOME");

    companion object {
        fun of(code: String?) = entries.find { it.code == code }
    }
}

data class Instrument(val isin: String, val name: String, val kind: InstrumentKind)

/** Dall'elenco incluso nell'app: tipo, ISIN e nome separati da tabulazioni. */
fun parseInstruments(text: String): List<Instrument> = text.lineSequence().mapNotNull { line ->
    val (code, isin, name) = line.split('\t').takeIf { it.size == 3 } ?: return@mapNotNull null
    InstrumentKind.of(code)?.let { Instrument(isin, name, it) }
}.toList()

private fun words(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

/** Gli strumenti che contengono tutte le parole, o con quell'ISIN. Prima i nomi più corti, di solito i più semplici. */
fun List<Instrument>.search(query: String, limit: Int = 6): List<Instrument> {
    val wanted = words(query)
    if (wanted.sumOf { it.length } < 3) return emptyList()
    return filter { i -> val name = i.name.lowercase(); wanted.all { it in name || i.isin.lowercase().startsWith(it) } }
        .sortedWith(compareBy({ !it.name.lowercase().startsWith(wanted.first()) }, { it.name.length }, { it.name }))
        .take(limit)
}

/** Controlla anche l'ultima cifra, quella di verifica: un errore di battitura si scopre subito. */
fun isIsin(text: String): Boolean {
    if (!Regex("[A-Z]{2}[A-Z0-9]{9}[0-9]").matches(text)) return false
    val digits = text.map { it.digitToInt(36) }.joinToString("")
    return digits.reversed().mapIndexed { i, c ->
        val d = c.digitToInt() * (if (i % 2 == 1) 2 else 1)
        d / 10 + d % 10
    }.sum() % 10 == 0
}

/** [price] come in [Position]: per un'obbligazione, di un'unità di valore nominale. */
data class Quote(val price: Long, val at: Instant)

/**
 * Legge riga per riga un file di contratti di Euronext e tiene solo l'ultimo prezzo degli strumenti chiesti.
 * Il file non viene mai conservato, né in memoria né sul telefono.
 */
class QuoteReader(private val isins: Set<String>, private val currency: String) {
    private var columns: Map<String, Int>? = null
    private val last = mutableMapOf<String, Pair<String, Long>>()

    /** Falso se il file non ha il formato previsto. */
    val understood: Boolean get() = columns != null
    val quotes: Map<String, Quote> get() = last.mapValues { (_, v) -> Quote(v.second, Instant.parse(v.first)) }

    fun line(text: String) {
        val known = columns
        if (known == null) {
            val names = text.split(',')
            if (REQUIRED.all { it in names }) columns = names.withIndex().associate { it.value to it.index }
            return
        }
        // Quasi tutte le righe riguardano altri strumenti: si scartano prima di dividerle.
        if (isins.none { it in text }) return
        val fields = text.removeSurrounding("\"").split("\",\"")
        fun field(name: String) = known[name]?.let(fields::getOrNull).orEmpty()
        val isin = field("MifidInstrumentID")
        if (isin !in isins) return
        // I contratti conclusi fuori dal mercato, negoziati o annullati non dicono il prezzo di borsa.
        if (field("MmtMarketMechanism") == "4" || field("MmtNegotiationIndicator") != "-" || field("MmtModificationIndicator") != "-") return
        val percent = field("MifidPriceNotation") == "PERC"
        if (!percent && field("MifidPriceNotation") != "MONE") return
        if (field(if (percent) "NotionalCurrency" else "MifidCurrency") != currency) return
        val price = parseQuote(field("MifidPrice"), percent) ?: return
        val time = field("TradingDateTime")
        if (time >= (last[isin]?.first ?: "")) last[isin] = time to price
    }

    private companion object {
        val REQUIRED = listOf(
            "TradingDateTime", "MifidInstrumentID", "MifidPrice", "MifidPriceNotation",
            "MmtMarketMechanism", "MmtNegotiationIndicator", "MmtModificationIndicator",
        )
    }
}

/** "252.4600000" in milionesimi di centesimo; una percentuale diventa il prezzo di un'unità di nominale. */
internal fun parseQuote(text: String, percent: Boolean): Long? {
    val (whole, part) = Regex("(\\d{1,9})(?:\\.(\\d+))?").matchEntire(text)?.destructured ?: return null
    val digits = if (percent) 6 else 8
    val scale = if (percent) 1_000_000L else 100_000_000L
    return (whole.toLong() * scale + part.take(digits).padEnd(digits, '0').toLong()).takeIf { it > 0 }
}

/** Quale parte dei contratti serve. I prezzi arrivano sempre con almeno 15 minuti di ritardo. */
enum class QuoteWindow(val file: String) {
    /** Il giorno di borsa precedente, completo. */
    Previous("PREVIOUS_TRADING_DAY"),
    Today("CURRENT_TRADING_DAY"),
    /** Gli ultimi 15 minuti: pochi KB, ma solo gli strumenti appena scambiati. */
    Latest("LAST_15_MINUTES"),
}

/** Un file da scaricare. [etag] evita di riscaricarlo se non è cambiato. */
data class QuoteRequest(val kind: InstrumentKind, val isins: Set<String>, val window: QuoteWindow, val etag: String? = null) {
    /**
     * Contratti della borsa di Milano, che Euronext deve pubblicare gratis dopo 15 minuti (articolo 13 del regolamento MiFIR).
     * Il file è uguale per tutti: la richiesta non dice quali strumenti si possiedono.
     */
    val url: String
        get() = "https://marketdata.euronext.com/data-reporting-service/trades-file/download/${kind.file}/${window.file}/MIL"
}

/** [quotes] è null se il file non è cambiato dall'ultima volta. */
data class QuoteFile(val etag: String?, val quotes: Map<String, Quote>?)

private const val KEEP_DAYS = 400

private fun stateKey(kind: InstrumentKind) = "quotes_" + kind.code

var BudgetRepository.autoQuotes: Boolean
    get() = appearance("auto_quotes") != "off"
    set(value) = setAppearance("auto_quotes", if (value) "on" else "off")

var BudgetRepository.quotesOnlyOnWifi: Boolean
    get() = appearance("quotes_wifi") == "on"
    set(value) = setAppearance("quotes_wifi", if (value) "on" else "off")

/**
 * Solo i tipi posseduti. Di norma il file del giorno di borsa precedente, che è completo;
 * con [now] anche quello di oggi, ritardato di 15 minuti.
 */
fun BudgetRepository.quoteRequests(now: Boolean = false): List<QuoteRequest> =
    q.holdings().executeAsList().filter { it.isin != null && it.quantity != null }
        .groupBy { InstrumentKind.of(it.kind) }.flatMap { (kind, list) ->
            if (kind == null) return@flatMap emptyList()
            val isins = list.mapNotNull { it.isin }.toSet()
            val saved = appearance(stateKey(kind))?.split("|")
            // Uno strumento aggiunto dopo non è stato cercato: il file va riletto anche se è lo stesso.
            val etag = saved?.first()?.takeIf { saved.last().split(",").containsAll(isins) }
            listOfNotNull(QuoteRequest(kind, isins, QuoteWindow.Previous, etag), if (now) QuoteRequest(kind, isins, QuoteWindow.Today) else null)
        }

/** Per seguire i prezzi mentre si guardano. */
fun liveRequests(positions: List<Position>, window: QuoteWindow): List<QuoteRequest> =
    positions.filter { it.automatic && it.kind != null }.groupBy { it.kind!! }
        .map { (kind, list) -> QuoteRequest(kind, list.mapNotNull { it.isin }.toSet(), window) }

/** Conserva un prezzo al giorno per strumento, per poco più di un anno. */
fun BudgetRepository.applyQuotes(request: QuoteRequest, file: QuoteFile, today: LocalDate) = q.transaction {
    val quotes = file.quotes ?: return@transaction
    quotes.forEach { (isin, quote) ->
        val day = quote.at.toLocalDateTime(TimeZone.currentSystemDefault()).date
        q.setQuote(quote.price, day, quote.at, isin)
        q.saveQuote(isin, day, quote.price)
    }
    if (request.window == QuoteWindow.Previous && file.etag != null) setAppearance(stateKey(request.kind), file.etag + "|" + request.isins.joinToString(","))
    forgetOldQuotes(today)
}

internal fun BudgetRepository.forgetOldQuotes(today: LocalDate) {
    q.forgetQuotes(today.minus(KEEP_DAYS, DateTimeUnit.DAY))
}

/** Dopo un ripristino i file vanno riletti. */
internal fun BudgetRepository.resetQuoteFiles() = InstrumentKind.entries.forEach { q.deleteSetting(stateKey(it)) }

/** Prezzi salvati di uno strumento, dal più vecchio. */
fun BudgetRepository.quoteHistory(isin: String): List<Pair<LocalDate, Long>> =
    q.quotesOf(isin).executeAsList().map { it.day to it.price }
