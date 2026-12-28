package app.budgetmensile

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** Un pagamento letto da una notifica o da uno screenshot. Importo negativo per un'entrata o un rimborso. */
data class Payment(val amountCents: Long, val merchant: String, val date: LocalDate? = null)

/** Testo riconosciuto in un'immagine, con la sua posizione in pixel. */
data class TextBox(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val middle get() = (top + bottom) / 2
    val height get() = bottom - top
}

private val THOUSANDS = Regex("[-−–+]?\\d{1,3}")
private val HUNDREDS = Regex("\\d{3}[.,]\\d{2}")

/**
 * Unisce le parole vicine della stessa riga, da un lettore che le dà una per una.
 * Quelle lontane restano separate: a sinistra c'è il nome, a destra l'importo. "1" e "129,99" vicini tornano "1 129,99".
 */
fun joinWords(words: List<TextBox>): List<TextBox> {
    val lines = mutableListOf<MutableList<TextBox>>()
    for (word in words.sortedBy { it.left }) {
        val line = lines.lastOrNull { line ->
            // Si guarda solo l'ultima parola: l'icona tonda di un movimento è alta due righe e le unirebbe.
            val last = line.last()
            val low = minOf(last.height, word.height)
            val high = maxOf(last.height, word.height)
            // Il punto delle migliaia può sparire e lasciare un vuoto più largo: "-1" e "129,99" sono "-1.129,99".
            val gap = if (THOUSANDS.matches(last.text) && HUNDREDS.matches(word.text)) low else maxOf(low * 6 / 10, high / 4)
            // Un meno o una virgola sono bassi, ma stanno a metà della riga.
            kotlin.math.abs(last.middle - word.middle) <= maxOf(low / 2, high / 4) && word.left - last.right in -low..gap
        }
        if (line == null) lines += mutableListOf(word) else line += word
    }
    return lines.map { line ->
        TextBox(line.joinToString(" ") { it.text }, line.first().left, line.minOf { it.top }, line.maxOf { it.right }, line.maxOf { it.bottom })
    }.sortedBy { it.top }
}

private const val NUMBER = "\\d{1,3}(?:[.,'’\\s]\\d{3})+(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?"
private const val SIGN = "[-−–+]?"

private fun words(list: String) = Regex("(?<!\\p{L})(?:$list)")

private val PAID = words(
    "pagament|pagat|speso|spesa|acquist|addebit|transazion|preliev|prelevat|hai inviato|bonifico|paid|payment|purchase|spent|" +
        "charged|debit|withdraw|you sent|transaction|pago|compra|gastad|paiement|achat|bezahl|zahlung|abbuchung|lastschrift",
)
private val RECEIVED = words(
    "ricevut[oi](?!\\p{L})|accredit|in arrivo|stipendio|rimborso|rimborsat|storno|received|credited|incoming|salary|refund|recibid|reçu|erhalten|gutschrift",
)
/** Un rimborso resta un'entrata anche se il testo nomina l'acquisto. */
private val REFUND = words("rimborso|rimborsat|storno|refund")
/** Dicono che i soldi sono usciti, a differenza di "pagamento" o "bonifico", che valgono nei due versi. */
private val OUT = words(
    "speso|addebit|acquist|hai pagato|preliev|prelevat|hai inviato|ricevuto il tuo pagamento|spent|you paid|purchase|charged|debit|withdraw|" +
        "you sent|received your payment|gastad|compra|achat|abbuchung|lastschrift",
)
private val NOT_DONE = words(
    "rifiutat|negat[oa]|non autorizzat|non riuscit|non andat|fallit|annullat|declined|refused|failed|cancel|insufficient|abgelehnt|rechazad|refusé|" +
        "autorizza(?!\\p{L})|conferma (?:il|l|la|questo)|approva(?!\\p{L})|approve|confirm (?:the|this|your)|richiest[ao]|request|codice|otp(?!\\p{L})|" +
        "scadenza|scade(?!\\p{L})|is due|reminder|promemoria",
)
private val PROMO = words(
    "sconto|offert[ae](?!\\p{L})|promo|risparmia(?!\\p{L})|gratis|vinci(?!\\p{L})|coupon|fino a|a partire da|rate(?!\\p{L})|avresti|discount|" +
        "offer(?!\\p{L})|save(?!\\p{L})|free(?!\\p{L})|win(?!\\p{L})|up to|starting at",
)
private val BALANCE = words("saldo|disponibil|residuo|balance|available|remaining|plafond|totale|total|limite")
private val MASKED_CARD = Regex("[•*·]{2,}\\s?\\d{3,4}|[xX]{4}\\d{4}")
private val MERCHANT_STARTS = listOf("presso", "a favore di", "c/o", "at", "chez", "bei", "da parte di", "da", "from", "to", "en", "in", "a", "su")
private val MERCHANT_END = Regex(
    "\\s(?:con|with|il|on|alle|del|di|carta|card|tramite|using|per|è|is|was|mit|avec|am|le)\\s|\\s(?:con|with)$|[,;\\n!?(]|\\.(?:\\s|$)|\\s[-–—|]\\s|\\s\\d{1,2}[/.:]\\d{2}",
    RegexOption.IGNORE_CASE,
)
private val NOT_A_NAME = words("tuo|tua|il|la|un|una|your|the|my|conto|account|carta|card|data|date|oggi|today|ore|euro|eur|usd")

/** Legge i pagamenti da testi qualsiasi. Nel dubbio non propone nulla. */
class PaymentParser(private val money: MoneyFormat, currency: String) {
    private val sign = (listOf(money.symbol, currency) + SYMBOLS[currency].orEmpty()).filter { it.isNotEmpty() }
        .distinct().sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
    private val amount = Regex(
        "($SIGN)\\s?(?:$sign)\\s?($SIGN)\\s?($NUMBER)(?![\\d%])|(?<![\\w.,])($SIGN)\\s?($NUMBER)\\s?(?:$sign)(?!\\p{L})",
        RegexOption.IGNORE_CASE,
    )
    /** Negli elenchi dei movimenti il simbolo spesso manca, ma i decimali no. */
    private val bareAmount =
        if (money.decimals == 0) null else Regex("^($SIGN)\\s?(\\d{1,3}(?:[.,\\s]\\d{3})*|\\d+)([.,]\\d{${money.decimals}})$")
    private val dayFirst = currency != "USD"

    private class Found(val cents: Long, val sign: Char?, val range: IntRange)

    private fun amounts(text: String): List<Found> = amount.findAll(text).mapNotNull { m ->
        val g = m.groupValues
        val number = g[3].ifEmpty { g[5] }
        val mark = (g[1] + g[2] + g[4]).firstOrNull()
        cents(number)?.let { Found(it, if (mark == null || mark == '+') mark else '-', m.range) }
    }.toList()

    private fun cents(number: String): Long? {
        val s = number.filterNot { it.isWhitespace() || it == '\'' || it == '’' }
        val last = s.indexOfLast { it == '.' || it == ',' }
        val decimals = if (last >= 0 && money.decimals > 0 && s.length - last - 1 in 1..2) s.drop(last + 1) else ""
        val whole = (if (decimals.isEmpty()) s else s.take(last)).filter { it.isDigit() }
        if (whole.length > 9) return null
        var scale = 1L
        repeat(money.decimals) { scale *= 10 }
        return ((whole.ifEmpty { "0" }).toLong() * scale + decimals.padEnd(money.decimals, '0').ifEmpty { "0" }.toLong()).takeIf { it > 0 }
    }

    /** Un importo di una tabella, con il segno: "-1.234,56", "12,50-", "(12.50)". Null se non è un numero. */
    internal fun signed(text: String): Long? {
        val s = text.replace(Regex("\\s?(?:$sign)\\s?", RegexOption.IGNORE_CASE), "").trim()
        // Solo cifre, separatori e segno: una data o un codice non è un importo.
        if (s.any { !it.isDigit() && !it.isWhitespace() && it !in "+-−–().,'’" }) return null
        val cents = cents(s.trim('+', '-', '−', '–', '(', ')', ' ', '\u00A0')) ?: return null
        return if (s.first() in "-−–(" || s.last() in "-−–") -cents else cents
    }

    /** Null se la notifica non racconta un pagamento avvenuto. */
    fun notification(title: String, text: String, app: String = ""): Payment? {
        val full = "$title\n$text"
        val lower = full.lowercase()
        if (PROMO.containsMatchIn(lower) || NOT_DONE.containsMatchIn(lower)) return null
        val found = amounts(full).firstOrNull { f ->
            val before = lower.take(f.range.first)
            val sentence = before.substring(before.indexOfLast { it == '\n' || it == ';' }.coerceAtLeast(before.lastIndexOf(". ")) + 1)
            !BALANCE.containsMatchIn(sentence.takeLast(40))
        } ?: return null
        val income = found.sign == '+' || found.sign == null && isIncome(lower, found.range)
        // Google Wallet scrive il negozio nel titolo e, sotto, solo importo e carta.
        val known = income || PAID.containsMatchIn(lower) || found.sign == '-' || MASKED_CARD.containsMatchIn(full)
        if (!known) return null
        return Payment(if (income) -found.cents else found.cents, merchant(title, text, app))
    }

    /** Se il testo parla sia di entrate sia di uscite, vale la parola più vicina all'importo. */
    private fun isIncome(text: String, amount: IntRange): Boolean {
        if (REFUND.containsMatchIn(text)) return true
        fun distance(words: Regex) = words.findAll(text)
            .minOfOrNull { if (it.range.last < amount.first) amount.first - it.range.last else it.range.first - amount.last }
        val received = distance(RECEIVED) ?: return false
        return received < (distance(OUT) ?: Int.MAX_VALUE)
    }

    private fun merchant(title: String, text: String, app: String): String {
        for (start in MERCHANT_STARTS) {
            for (m in Regex("(?<![\\p{L}/])${Regex.escape(start)}\\s+", RegexOption.IGNORE_CASE).findAll(text)) {
                val rest = text.substring(m.range.last + 1)
                val amountAt = amount.find(rest)?.range?.first ?: rest.length
                val name = rest.take(minOf(amountAt, MERCHANT_END.find(rest)?.range?.first ?: rest.length)).trim(' ', '.', ':', '-', '"', '*')
                val lower = name.lowercase()
                if (name.length >= 2 && name.first().isLetterOrDigit() && name.any { it.isLetter() } &&
                    NOT_A_NAME.find(lower)?.range?.first != 0 && parseDate(name, LocalDate(2000, 1, 1)) == null
                ) return tidy(name)
            }
        }
        val lower = title.lowercase()
        val useful = title.isNotBlank() && amount.find(title) == null && !title.equals(app, ignoreCase = true) &&
            !PAID.containsMatchIn(lower) && !RECEIVED.containsMatchIn(lower)
        return if (useful) tidy(title) else ""
    }

    internal fun tidy(name: String): String {
        val clean = name.trim().replace(Regex("\\s+"), " ").take(40).trim()
        if (clean.length <= 3 || clean.any { it.isLowerCase() }) return clean
        return clean.split(" ").joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }
    }

    /** Elenco di movimenti: a destra l'importo, a sinistra il negozio, la data accanto o nel titolo sopra. */
    fun screenshot(boxes: List<TextBox>, today: LocalDate): List<Payment> {
        class Row(val cents: Long, val sign: Char?, val merchant: String, val date: LocalDate?)
        val used = mutableSetOf<TextBox>()
        var heading: LocalDate? = null
        val sorted = boxes.filter { it.text.isNotBlank() }.sortedBy { it.middle }
        val withAmount = sorted.mapNotNull { box -> amountIn(box.text.trim())?.let { box to it } }
        val rows = mutableListOf<Row>()
        for (box in sorted) {
            val found = withAmount.find { it.first === box }?.second
            if (found == null) {
                // Una data da sola sulla riga vale per i movimenti sotto.
                val alone = withAmount.none { (a, _) -> (a.middle - box.middle) in -a.height..a.height }
                if (alone && box !in used) parseDate(box.text, today, wholeLine = true)?.let { heading = it }
                continue
            }
            val rest = box.text.trim().removeRange(found.range).trim(' ', '-', '−', '·')
            val near = sorted.filter { other ->
                other !== box && withAmount.none { it.first === other } && other.left < box.left &&
                    (other.middle - box.middle) in -box.height * 2..box.height * 2 &&
                    // La riga più vicina tra gli importi è questa.
                    withAmount.minBy { (a, _) -> kotlin.math.abs(a.middle - other.middle) }.first === box
            }
            used += near
            val date = near.firstNotNullOfOrNull { parseDate(it.text, today) }
            val names = (listOf(rest) + near.sortedBy { it.top }.map { it.text.trim() })
                .filter { s -> s.count { it.isLetter() } >= 2 && parseDate(s, today, wholeLine = true) == null && !MASKED_CARD.containsMatchIn(s) }
            val around = (names + rest).joinToString(" ").lowercase()
            if (BALANCE.containsMatchIn(around) || NOT_DONE.containsMatchIn(around)) continue
            rows += Row(found.cents, found.sign, names.firstOrNull()?.let(::tidy).orEmpty(), date ?: heading)
        }
        // Un meno sottile può sfuggire a chi legge l'immagine: senza segno è un'entrata solo se lo dice il nome.
        return rows.map {
            val income = it.sign == '+' || it.sign == null && RECEIVED.containsMatchIn(it.merchant.lowercase())
            Payment(if (income) -it.cents else it.cents, it.merchant, it.date)
        }
    }

    private fun amountIn(text: String): Found? {
        amounts(text).lastOrNull()?.let { return it }
        val m = bareAmount?.matchEntire(text) ?: return null
        val (mark, whole, tail) = m.destructured
        return cents(whole + tail)?.let { Found(it, mark.firstOrNull()?.let { c -> if (c == '+') '+' else '-' }, m.range) }
    }

    /** "Oggi", "ieri", "4 lug", "Jul 4, 2026", "04/07/2026". Senza anno, il più recente non futuro. */
    internal fun parseDate(text: String, today: LocalDate, wholeLine: Boolean = false): LocalDate? {
        val s = text.trim().lowercase()
        if (wholeLine && s.length > 30) return null
        fun date(day: String, month: Int, year: String): LocalDate? {
            val y = year.toIntOrNull()?.let { if (it < 100) 2000 + it else it }
            return try {
                if (y != null) LocalDate(y, month, day.toInt())
                else LocalDate(today.year, month, day.toInt()).let { if (it > today) LocalDate(today.year - 1, month, day.toInt()) else it }
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        if (Regex("^(oggi|today)(?!\\p{L})").containsMatchIn(s)) return today
        if (Regex("^(ieri|yesterday)(?!\\p{L})").containsMatchIn(s)) return today.minus(1, DateTimeUnit.DAY)
        Regex("(?<!\\d)(\\d{1,2})[/.-](\\d{1,2})(?:[/.-](\\d{4}|\\d{2}))?(?![\\d/])").find(s)?.let { m ->
            val (a, b, y) = m.destructured
            // "12.50" è un importo, non una data.
            if ('/' in m.value || y.isNotEmpty()) {
                return if (dayFirst) date(a, b.toIntOrNull() ?: 0, y) else date(b, a.toIntOrNull() ?: 0, y)
            }
        }
        val months = MONTHS.joinToString("|")
        Regex("(?<!\\d)(\\d{1,2})\\s+($months)\\p{L}*\\.?(?:\\s+(\\d{4}))?").find(s)?.let { m ->
            val (d, name, y) = m.destructured
            return date(d, monthOf(name), y)
        }
        Regex("(?<!\\p{L})($months)\\p{L}*\\.?\\s+(\\d{1,2})(?!\\d)(?:,?\\s+(\\d{4}))?").find(s)?.let { m ->
            val (name, d, y) = m.destructured
            return date(d, monthOf(name), y)
        }
        return null
    }

    private fun monthOf(name: String) = MONTHS.indexOf(name) % 12 + 1

    private companion object {
        /** Il telefono può scrivere "USD" dove la banca scrive "$". */
        val SYMBOLS = listOf("USD", "CAD", "AUD", "NZD", "HKD", "SGD", "MXN", "ARS", "CLP", "COP").associateWith { listOf("$") } + mapOf(
            "EUR" to listOf("€", "euro"), "GBP" to listOf("£"), "JPY" to listOf("¥", "円"), "CNY" to listOf("¥", "元"),
            "INR" to listOf("₹", "Rs."), "BRL" to listOf("R$"), "PLN" to listOf("zł"), "CZK" to listOf("Kč"), "TRY" to listOf("₺"),
            "UAH" to listOf("₴"), "KRW" to listOf("₩"), "SEK" to listOf("kr"), "NOK" to listOf("kr"), "DKK" to listOf("kr"),
        )
        val MONTHS = "gen feb mar apr mag giu lug ago set ott nov dic jan feb mar apr may jun jul aug sep oct nov dec".split(" ")
    }
}
