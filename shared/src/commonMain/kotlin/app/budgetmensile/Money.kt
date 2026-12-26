package app.budgetmensile

import kotlin.math.absoluteValue
import kotlin.math.roundToLong

/**
 * Come scrivere gli importi, salvati in unità minime (centesimi). Dipende dalla valuta e dal paese:
 * "1.234,56 €" in Italia, "$1,234.56" negli Stati Uniti, "¥1,234" in Giappone.
 */
data class MoneyFormat(
    val symbol: String,
    val decimals: Int = 2,
    val decimal: Char = ',',
    val group: Char = '.',
    val symbolFirst: Boolean = false,
    /** Al posto delle cifre, puntini sempre uguali: né l'importo né quanto è grande o se è negativo. */
    val hidden: Boolean = false,
) {
    private val scale: Long = scaleOf(decimals)

    private fun scaleOf(digits: Int) = (1..digits).fold(1L) { acc, _ -> acc * 10 }

    /** Per lo schermo, con simbolo e separatore delle migliaia. */
    fun format(cents: Long): String {
        val whole = (cents.absoluteValue / scale).toString().reversed().chunked(3).joinToString(group.toString()).reversed()
        val number = secret(whole + fraction(cents))
        val sign = if (cents < 0 && !hidden) "−" else ""
        return when {
            !symbolFirst -> "$sign$number\u00A0$symbol"
            symbol.last().isLetter() -> "$sign$symbol\u00A0$number"
            else -> "$sign$symbol$number"
        }
    }

    /** Un numero che farebbe capire l'importo, come le quote possedute. */
    fun secret(text: String): String = if (hidden) DOTS else text

    /** Solo il numero, per i campi di testo e il CSV: "-1234,56". */
    fun plain(cents: Long): String =
        (if (cents < 0) "-" else "") + cents.absoluteValue / scale + fraction(cents)

    /**
     * Legge un importo positivo; null se non è valido. Accetta anche il separatore decimale "sbagliato"
     * ("12.5" in Italia), perché molte tastiere numeriche ne offrono uno solo.
     */
    fun parse(text: String): Long? = parse(text, decimals)

    /** Come [parse], per quote, prezzi e percentuali: [digits] cifre decimali, restituite come intero. */
    fun parse(text: String, digits: Int): Long? {
        var s = text.replace(symbol, "").filterNot { it.isWhitespace() || it == '\'' || it == '’' }
        val other = if (decimal == ',') '.' else ','
        val whole = s.substringBefore(decimal)
        if (Regex("""\d{1,3}(\Q$other\E\d{3})+""").matches(whole)) {
            s = whole.replace(other.toString(), "") + s.drop(whole.length)
        } else if (decimal in s && other in s) {
            return null
        }
        val match = Regex("""(\d{1,9})(?:\.(\d+))?""").matchEntire(s.replace(',', '.')) ?: return null
        val (units, cents) = match.destructured
        if (cents.length > digits) return null
        return units.toLong() * scaleOf(digits) + (cents.padEnd(digits, '0').ifEmpty { "0" }).toLong()
    }

    /** Intero con [digits] cifre decimali, senza zeri inutili oltre le prime [min]: "100,1234". */
    fun decimal(value: Long, digits: Int, min: Int = 0): String {
        val s = scaleOf(digits)
        val tail = (value.absoluteValue % s).toString().padStart(digits, '0').trimEnd('0').padEnd(min, '0')
        return (if (value < 0) "−" else "") + value.absoluteValue / s + if (tail.isEmpty()) "" else "$decimal$tail"
    }

    /** Da centesimi di punto percentuale: "84,7%". */
    fun percent(bp: Long): String = decimal((bp / 10.0).roundToLong(), 1) + "%"

    companion object {
        const val DOTS = "••••"
    }

    private fun fraction(cents: Long) =
        if (decimals == 0) "" else decimal + (cents.absoluteValue % scale).toString().padStart(decimals, '0')
}
