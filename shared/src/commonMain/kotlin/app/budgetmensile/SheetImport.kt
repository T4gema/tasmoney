package app.budgetmensile

import kotlin.math.absoluteValue
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Una cella: [number] c'è solo se il foglio la salva come numero. Le date sono numeri di giorni. */
data class Cell(val text: String, val number: Double? = null)

class Sheet(val name: String, val rows: List<List<Cell?>>, val from1904: Boolean = false)

/** Ciò che si riconosce in un foglio di calcolo, dalle intestazioni delle tabelle e non dalla loro posizione. */
data class SheetData(
    val expenses: List<SheetExpense>,
    val incomes: List<SheetIncome>,
    val accounts: List<SheetAccount>,
    val holdings: List<SheetHolding>,
    val worth: List<SheetWorth>,
) {
    val isEmpty get() = expenses.isEmpty() && incomes.isEmpty() && accounts.isEmpty() && holdings.isEmpty() && worth.isEmpty()
}

data class SheetExpense(val date: LocalDate, val note: String, val category: String?, val amount: Double, val account: String?)
data class SheetIncome(val month: LocalDate, val amount: Double)
data class SheetAccount(val name: String, val balance: Double)
data class SheetHolding(val name: String, val quantity: Double?, val cost: Double?, val price: Double, val target: Double?)
data class SheetWorth(val date: LocalDate, val pillar: String, val amount: Double)

private fun header(words: String) = Regex(words, RegexOption.IGNORE_CASE)

private val DATE = header("^(data|date|giorno|day)\\b")
private val MONTH = header("^(mese|month)$")
private val AMOUNT = header("^(importo|amount|spesa|costo|prezzo|cost)\\b")
private val DESCRIPTION = header("descri|^not[ae]|causale|esercente|negozio|dettagli|merchant|payee")
private val CATEGORY = header("categor")
private val ACCOUNT = header("^(conto|banca|account|bank)\\b")
private val BALANCE = header("saldo|balance")
private val BALANCE_NOW = header("(saldo|balance).*(attuale|disponibil|current|available)|(current|available).*balance")
private val INCOME = header("stipend|ingress|entrat|income|salary")
private val INSTRUMENT = header("strumento|^nome|^asset|^titolo|^name|security|^etf")
private val QUANTITY = header("^quote|quantit|^shares|^units|^pezzi")
private val COST = header("\\bpmc\\b|prezzo medio|average|\\bavg|carico")
private val PRICE = header("prezzo (attuale|corrente)|current price|^prezzo( \\(.*\\))?$|^price( \\(.*\\))?$")
private val VALUE = header("controvalore|^valore|^value|market value")
private val TICKER = header("ticker|symbol|simbolo")
private val TARGET = header("target|obiettivo")
private val PILLAR = header("pilastro|pillar|liquidit|^cash")
private val TOTAL = header("^(total[ei]?|somma|sum)\\b")

private class Table(val sheet: Sheet, val headerRow: Int, val header: List<Cell?>) {
    fun column(name: Regex, vararg not: Int): Int =
        header.indices.firstOrNull { i -> i !in not && header[i]?.number == null && header[i]?.text?.trim()?.contains(name) == true } ?: -1

    val below get() = sheet.rows.drop(headerRow + 1)

    /** Fino alla prima riga senza nome o al totale. */
    fun named(column: Int) = below.takeWhile { r -> r.getOrNull(column)?.text?.trim()?.let { !it.contains(TOTAL) } == true }

    fun date(cell: Cell?): LocalDate? = cell?.number?.takeIf { it in 20_000.0..80_000.0 }?.let {
        val start = if (sheet.from1904) LocalDate(1904, 1, 1) else LocalDate(1899, 12, 30)
        start.plus(it.toInt(), DateTimeUnit.DAY)
    }
}

private fun List<Cell?>.number(i: Int) = getOrNull(i)?.number
private fun List<Cell?>.text(i: Int) = getOrNull(i)?.text?.trim()?.ifEmpty { null }

fun readSheets(sheets: List<Sheet>): SheetData {
    val expenses = mutableListOf<SheetExpense>()
    val incomes = mutableListOf<SheetIncome>()
    val accounts = mutableListOf<SheetAccount>()
    val holdings = mutableListOf<Pair<SheetHolding, String?>>()
    val targets = mutableListOf<Pair<String, Double>>()
    val worth = mutableListOf<SheetWorth>()
    for (sheet in sheets) sheet.rows.forEachIndexed { i, row ->
        if (row.count { it != null && it.number == null } < 2) return@forEachIndexed
        val t = Table(sheet, i, row)
        val date = t.column(DATE)
        val amount = t.column(AMOUNT)
        val pillars = row.indices.filter { c -> row[c]?.text?.let { it.contains(PILLAR) && !it.contains(TOTAL) && '%' !in it } == true }
        val description = t.column(DESCRIPTION).takeIf { it >= 0 } ?: t.column(CATEGORY)
        if (date >= 0 && pillars.size >= 2) {
            t.below.forEach { r ->
                val day = t.date(r.getOrNull(date)) ?: return@forEach
                pillars.forEach { c -> r.number(c)?.let { worth += SheetWorth(day, row[c]!!.text.trim(), it) } }
            }
        } else if (date >= 0 && amount >= 0 && description >= 0) {
            val category = t.column(CATEGORY, description)
            val account = t.column(ACCOUNT)
            val rows = t.below.mapNotNull { r ->
                val day = t.date(r.getOrNull(date))
                val note = r.text(description)
                val value = r.number(amount)
                if (day == null || note == null || value == null || value == 0.0) null
                else SheetExpense(day, note, r.text(category), value, r.text(account))
            }
            // C'è chi scrive le spese con il meno davanti.
            val negative = rows.isNotEmpty() && rows.all { it.amount < 0 }
            expenses += if (negative) rows.map { it.copy(amount = -it.amount) } else rows
        }
        val month = t.column(MONTH)
        val income = t.column(INCOME)
        if (month >= 0 && income >= 0) t.below.forEach { r ->
            val day = t.date(r.getOrNull(month))
            val value = r.number(income)
            if (day != null && value != null && value > 0) incomes += SheetIncome(LocalDate(day.year, day.month, 1), value)
        }
        val account = t.column(ACCOUNT)
        val balance = t.column(BALANCE_NOW).takeIf { it >= 0 } ?: t.column(BALANCE)
        if (account >= 0 && balance > account && date < 0) t.named(account).forEach { r ->
            r.number(balance)?.let { accounts += SheetAccount(r.text(account)!!, it) }
        }
        val name = t.column(INSTRUMENT)
        val quantity = t.column(QUANTITY)
        val price = t.column(PRICE)
        val value = t.column(VALUE)
        val target = t.column(TARGET)
        if (name >= 0 && quantity >= 0 && (price >= 0 || value >= 0)) t.named(name).forEach { r ->
            val owned = r.number(quantity)?.takeIf { it > 0 }
            val unit = r.number(price) ?: owned?.let { q -> r.number(value)?.div(q) }
            val total = r.number(value)
            val label = r.text(name)!!
            val goal = r.number(target)
            if (owned != null && unit != null) holdings += SheetHolding(label, owned, r.number(t.column(COST)), unit, goal) to r.text(t.column(TICKER))
            else if (owned == null && total != null && total > 0) holdings += SheetHolding(label, null, null, total, goal) to null
        } else if (name >= 0 && target >= 0) t.named(name).forEach { r -> r.number(target)?.let { targets += r.text(name)!! to it } }
    }
    return SheetData(
        expenses, incomes.distinct(), accounts.distinctBy { it.name },
        holdings.map { (h, ticker) ->
            val found = targets.firstOrNull { (label, _) ->
                label.equals(h.name, ignoreCase = true) ||
                    ticker != null && label.split(' ', '(').first().equals(ticker.substringBefore('.'), ignoreCase = true)
            }
            if (h.target == null && found != null) h.copy(target = found.second) else h
        },
        worth,
    )
}

/** Scopo di un pilastro, per far corrispondere nomi diversi: "2° Pilastro - Fondo Emergenza" e "Fondo emergenza". */
private enum class Purpose(words: String) {
    Liquidity("liquidit|cash|conti corrent"),
    Emergency("emergen|monetari|overnight|money market"),
    Medium("obbligazion|medio|medium|\\bbond|\\bbtp"),
    Long("portafogli|azionari|lungo|\\blong|stock|equity|crescita|pension|\\betf|msci|world|share"),
    ;

    val regex = header(words)
}

private fun purposeOf(name: String) = Purpose.entries.firstOrNull { it.regex.containsMatchIn(name) }

/** Quanti elementi nuovi, e quanti c'erano già. */
data class SheetResult(
    val expenses: Int = 0, val incomes: Int = 0, val accounts: Int = 0, val holdings: Int = 0, val months: Int = 0, val known: Int = 0,
) {
    val isEmpty get() = expenses + incomes + accounts + holdings + months == 0
}

private const val UNDO = "before_import"

/**
 * Aggiunge i dati del foglio a quelli presenti, senza cambiarli. Con [preview] calcola soltanto l'esito.
 * Prima di importare mette da parte lo stato attuale, per poter annullare.
 */
fun BudgetRepository.importSheet(
    data: SheetData, today: LocalDate, decimals: Int, preview: Boolean, categoryOf: (String) -> String?,
): SheetResult = q.transactionWithResult {
    if (!preview) q.setSetting(UNDO, exportBackup().toJson())
    fun cents(x: Double) = (x * 10.0.pow(decimals)).roundToLong()
    fun price(x: Double) = (x * 10.0.pow(decimals + PRICE_EXTRA_DIGITS)).roundToLong()
    var known = 0

    val newAccounts = data.accounts.filter { a -> matching(a.name) == null }
    known += data.accounts.size - newAccounts.size
    newAccounts.forEach { addAccount(it.name, cents(it.balance), today) }

    val expenses = data.expenses.filter { it.date <= today && cents(it.amount) != 0L }
    val incomes = data.incomes.filter { it.month <= today }
    openPastPeriods((expenses.map { it.date } + incomes.map { it.month }).map { LocalDate(it.year, it.month, 1) }.distinct())
    val before = q.allExpenses().executeAsList().map { Triple(it.date, it.amount_cents, it.note.lowercase()) }.toSet()
    val newExpenses = expenses.filter { Triple(it.date, cents(it.amount), it.note.lowercase()) !in before }
    known += expenses.size - newExpenses.size
    newExpenses.sortedBy { it.date }.forEach {
        val category = it.category ?: categoryOf(it.note)
        addExpense(cents(it.amount), it.date, it.note, category, it.account?.let(::matching), suggestNeed(it.note, category))
    }

    val incomeBefore = movements().filter { it.from_id == null }.map { Triple(it.date.year, it.date.month, it.amount_cents) }.toSet()
    val newIncomes = incomes.filter { Triple(it.month.year, it.month.month, cents(it.amount)) !in incomeBefore }
    known += incomes.size - newIncomes.size
    newIncomes.forEach { addIncome(cents(it.amount), it.month) }
    // Senza entrate non si sa quale fosse il budget: si prende quanto è stato speso.
    closedPeriods().filter { it.budget_cents == 0L }.forEach { q.updateBudget(q.spentIn(it.id).executeAsOne().coerceAtLeast(0), it.id) }

    val owned = positions().map { it.name.lowercase() }.toSet()
    val newHoldings = data.holdings.filter { it.name.lowercase() !in owned }
    known += data.holdings.size - newHoldings.size
    newHoldings.forEach { h ->
        val target = h.target?.let { (if (it <= 1) it * 10_000 else it * 100).roundToLong() }?.takeIf { it in 1..10_000 }
        addHolding(
            pillarFor(purposeOf(h.name)?.takeIf { it != Purpose.Liquidity } ?: Purpose.Long, h.name), h.name,
            h.quantity?.let { (it * 10.0.pow(QUANTITY_DIGITS)).roundToLong() }, h.cost?.let(::price), price(h.price), target, today,
        )
    }

    val savedMonths = q.snapshots().executeAsList().map { it.month }.toSet()
    // Di un mese con più righe vale l'ultima, come nell'app.
    val months = data.worth.groupBy { it.date.toString().take(7) }.filterKeys { it < today.toString().take(7) }
    val newMonths = months.filterKeys { it !in savedMonths }
    known += months.size - newMonths.size
    newMonths.forEach { (month, rows) ->
        val last = rows.maxOf { it.date }
        rows.filter { it.date == last }.groupBy { w ->
            val purpose = purposeOf(w.pillar)
            if (purpose == Purpose.Liquidity) 0L else if (w.amount == 0.0 && purpose == null) null else pillarFor(purpose, w.pillar)
        }.forEach { (pillar, parts) ->
            val sum = cents(parts.sumOf { it.amount })
            val name = if (pillar == 0L) parts.first().pillar.substringAfter(" - ").substringBefore(" (") else pillarName(pillar)
            if (pillar != null && sum != 0L) q.insertSnapshot(month, pillar, name, sum)
        }
    }

    val result = SheetResult(newExpenses.size, newIncomes.size, newAccounts.size, newHoldings.size, newMonths.size, known)
    if (preview) rollback(result)
    result
}

private fun BudgetRepository.matching(account: String): Long? {
    val name = account.trim().lowercase()
    val all = accounts()
    return (all.firstOrNull { it.name.lowercase() == name }
        ?: all.firstOrNull { it.name.length >= 3 && (name.startsWith(it.name.lowercase()) || it.name.lowercase().startsWith(name)) })?.id
}

private fun BudgetRepository.pillarName(id: Long?) = q.pillars().executeAsList().firstOrNull { it.id == id }?.name.orEmpty()

/** Il pilastro con lo stesso scopo, o uno nuovo con il nome del foglio. */
private fun BudgetRepository.pillarFor(purpose: Purpose?, label: String): Long {
    val all = q.pillars().executeAsList()
    val name = label.substringAfter(" - ").substringBefore(" (").trim()
    (all.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: all.firstOrNull { purpose != null && purposeOf(it.name) == purpose })
        ?.let { return it.id }
    addPillar(name)
    return q.pillars().executeAsList().maxOf { it.id }
}

/** Un periodo per ogni mese con dati prima del primo periodo. Ognuno dura fino al successivo, senza buchi. */
private fun BudgetRepository.openPastPeriods(months: List<LocalDate>) {
    val first = q.allPeriods().executeAsList().firstOrNull()?.start_date
    val starts = months.filter { first == null || it < first }.sorted()
    starts.forEachIndexed { i, start ->
        val next = starts.getOrNull(i + 1) ?: first
        q.insertPastPeriod(start, next ?: start.plus(1, DateTimeUnit.MONTH), next?.minus(1, DateTimeUnit.DAY), 0)
    }
    q.reassignExpenses()
}

fun BudgetRepository.canUndoImport(): Boolean = q.setting(UNDO).executeAsOneOrNull() != null

/** Riporta tutto a com'era prima dell'ultima importazione, comprese le modifiche fatte dopo. */
fun BudgetRepository.undoImport() = q.transaction {
    q.setting(UNDO).executeAsOneOrNull()?.let { restore(parseBackup(it)) }
}
