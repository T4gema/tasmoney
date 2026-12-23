package app.budgetmensile

import app.budgetmensile.db.Holding
import app.budgetmensile.db.Pillar
import app.budgetmensile.db.Trade
import kotlin.math.absoluteValue
import kotlin.math.roundToLong
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Cifre decimali delle quote e, oltre ai centesimi, dei prezzi. */
const val QUANTITY_DIGITS = 8
const val PRICE_EXTRA_DIGITS = 6

private const val QUANTITY_SCALE = 1e8
private const val PRICE_SCALE = 1e6

/** Oltre questa distanza dall'obiettivo, in centesimi di punto, uno strumento è sopra o sotto. */
private const val TOLERANCE_BP = 300

/** Uno strumento com'è adesso: quello dichiarato dall'utente più le operazioni successive. */
data class Position(
    val id: Long,
    val pillarId: Long,
    val name: String,
    /** Null se l'utente indica solo il valore totale. */
    val quantity: Long?,
    val investedCents: Long?,
    val valueCents: Long,
    /** Prezzo di una quota; per chi indica solo il valore, il valore stesso. */
    val price: Long,
    val targetBp: Long?,
    val pricedOn: LocalDate,
    /** Da dove viene il prezzo; null se lo scrive l'utente. */
    val isin: String? = null,
    val kind: InstrumentKind? = null,
    /** Ora del contratto di borsa da cui viene [price]; null se il prezzo l'ha scritto l'utente. */
    val quotedAt: Instant? = null,
    /** L'ultimo prezzo salvato prima di [pricedOn]. */
    val previous: Pair<LocalDate, Long>? = null,
) {
    /** Il prezzo di borsa riguarda una quota: serve sapere quante sono. */
    val automatic: Boolean get() = isin != null && quantity != null
    val quoted: Boolean get() = quotedAt != null
    val bond: Boolean get() = kind == InstrumentKind.Bond
    /** Quanto è cambiato il valore da [previous], con le quote di adesso. */
    val changeCents: Long?
        get() = if (!quoted || quantity == null) null
        else previous?.let { ((price - it.second) / PRICE_SCALE * (quantity / QUANTITY_SCALE)).roundToLong() }
    val changePercent: Double? get() = if (quoted) previous?.let { (price - it.second) * 100.0 / it.second } else null

    val gainCents: Long? get() = investedCents?.let { valueCents - it }
    val gainPercent: Double? get() = investedCents?.takeIf { it > 0 }?.let { (valueCents - it) * 100.0 / it }

    /** Prezzo medio di carico di una quota, o totale versato se si indica solo il valore. */
    val averageCost: Long?
        get() = when {
            investedCents == null -> null
            quantity == null -> investedCents * PRICE_SCALE.toLong()
            quantity == 0L -> 0
            else -> (investedCents * PRICE_SCALE * QUANTITY_SCALE / quantity).roundToLong()
        }
}

/** Guadagno complessivo. Conta solo ciò di cui si conosce il costo: [without] sono gli strumenti esclusi. */
data class Gain(val investedCents: Long, val gainCents: Long, val without: Int) {
    val percent: Double? get() = if (investedCents > 0) gainCents * 100.0 / investedCents else null
}

fun List<Position>.gain(): Gain? {
    val known = filter { it.investedCents != null }
    if (known.isEmpty()) return null
    return Gain(known.sumOf { it.investedCents!! }, known.sumOf { it.gainCents!! }, size - known.size)
}

/** Peso reale e voluto di uno strumento nel suo pilastro. */
data class Weight(val actualBp: Long, val targetBp: Long, val moveCents: Long) {
    enum class Status { Above, Below, OnTarget }

    val status: Status
        get() = when {
            actualBp - targetBp > TOLERANCE_BP -> Status.Above
            targetBp - actualBp > TOLERANCE_BP -> Status.Below
            else -> Status.OnTarget
        }
}

/** [id] null è la liquidità: i conti non assegnati ad altri pilastri. */
data class PillarView(
    val id: Long?,
    val name: String,
    val goalCents: Long?,
    val accounts: List<AccountBalance>,
    val positions: List<Position>,
) {
    val totalCents: Long get() = accounts.sumOf { it.balanceCents } + positions.sumOf { it.valueCents }
    private val balanced = positions.filter { it.targetBp != null }
    val targetSumBp: Long get() = balanced.sumOf { it.targetBp!! }

    /** Solo tra gli strumenti con un obiettivo: gli altri, come un fondo pensione, restano fuori dal conto. */
    fun weight(p: Position): Weight? {
        val target = p.targetBp ?: return null
        val total = balanced.sumOf { it.valueCents }
        if (total <= 0) return null
        return Weight(
            (p.valueCents * 10_000.0 / total).roundToLong(), target,
            (total * (target / 10_000.0)).roundToLong() - p.valueCents,
        )
    }
}

/** Patrimonio alla fine di un mese; per il mese in corso, all'ultima apertura dell'app. */
data class MonthWorth(val year: Int, val month: Int, val parts: List<Part>) {
    data class Part(val pillarId: Long, val name: String, val cents: Long)

    val totalCents: Long get() = parts.sumOf { it.cents }
}

private fun Trade.follows(h: Holding) = date > h.opened_on || date == h.opened_on && created_at >= h.opened_at

/** Applica le operazioni a costo medio: un acquisto lo aggiorna, una vendita lo lascia com'è. */
private fun position(h: Holding, trades: List<Trade>): Position {
    var quantity = h.quantity
    val units = (quantity ?: 0) / QUANTITY_SCALE
    var invested = h.cost?.let { it / PRICE_SCALE * (if (quantity == null) 1.0 else units) }
    var value = h.price / PRICE_SCALE
    trades.filter { it.follows(h) }.forEach { trade ->
        val amount = trade.amount_cents
        val owned = quantity
        val moved = trade.quantity ?: 0
        val soldShare = when {
            amount > 0 -> null
            owned == null -> if (value > 0) -amount / value else 1.0
            else -> if (owned > 0) -moved.toDouble() / owned else 1.0
        }
        invested = invested?.let { if (soldShare == null) it + amount else it * (1 - soldShare) }
        if (owned == null) value += amount else quantity = owned + moved
    }
    val now = quantity
    return Position(
        h.id, h.pillar_id, h.name, now, invested?.roundToLong(),
        valueCents = (if (now == null) value else now / QUANTITY_SCALE * (h.price / PRICE_SCALE)).roundToLong(),
        price = if (now == null) (value * PRICE_SCALE).roundToLong() else h.price,
        targetBp = h.target_bp, pricedOn = h.priced_on, isin = h.isin, kind = InstrumentKind.of(h.kind), quotedAt = h.quoted_at,
    )
}

fun BudgetRepository.positions(): List<Position> {
    val trades = q.trades().executeAsList().groupBy { it.holding_id }
    return q.holdings().executeAsList().map { h ->
        val previous = h.isin?.takeIf { h.quoted_at != null }?.let { q.previousQuote(it, h.priced_on).executeAsOneOrNull() }
        position(h, trades[h.id].orEmpty()).copy(previous = previous?.let { it.day to it.price })
    }
}

/** La liquidità per prima, poi i pilastri dell'utente. */
fun BudgetRepository.pillars(liquidity: String, today: LocalDate = currentDay()): List<PillarView> {
    val accounts = accounts(today).groupBy { it.pillarId }
    val positions = positions().groupBy { it.pillarId }
    return listOf(PillarView(null, liquidity, null, accounts[null].orEmpty(), emptyList())) +
        q.pillars().executeAsList().map { p: Pillar ->
            PillarView(p.id, p.name, p.goal_cents, accounts[p.id].orEmpty(), positions[p.id].orEmpty())
        }
}

fun BudgetRepository.addPillar(name: String, goalCents: Long? = null) {
    checkPillar(name, goalCents)
    q.insertPillar(name.trim(), goalCents)
}

fun BudgetRepository.updatePillar(id: Long, name: String, goalCents: Long?) {
    checkPillar(name, goalCents)
    q.updatePillar(name.trim(), goalCents, id)
}

/** I suoi conti tornano nella liquidità; gli strumenti vanno prima spostati o eliminati. */
fun BudgetRepository.deletePillar(id: Long) = q.transaction {
    check(q.countHoldings(id).executeAsOne() == 0L, Problem.PillarNotEmpty)
    q.freeAccountsOf(id)
    q.deletePillar(id)
}

/** [cost] e [price] sono per quota, o totali se [quantity] è null. */
fun BudgetRepository.addHolding(
    pillarId: Long?, name: String, quantity: Long?, cost: Long?, price: Long, targetBp: Long?, today: LocalDate,
    isin: String? = null, kind: InstrumentKind? = null,
) {
    checkHolding(pillarId, name, targetBp)
    checkIsin(isin, kind)
    q.insertHolding(pillarId!!, name.trim(), quantity, cost, price, targetBp, today, clock.now(), today, isin, kind?.code)
}

/** Prima di qualunque operazione: uno strumento appena comprato parte da zero, e conta tutto ciò che segue. */
private val EVER = LocalDate(2000, 1, 1)

/** Uno strumento nuovo pagato da un conto: nasce vuoto, con un acquisto che si può correggere come gli altri. */
fun BudgetRepository.buyHolding(
    pillarId: Long?, name: String, quantity: Long?, paidCents: Long, targetBp: Long?, date: LocalDate, accountId: Long?,
    today: LocalDate, isin: String? = null, kind: InstrumentKind? = null,
) = q.transaction {
    checkHolding(pillarId, name, targetBp)
    checkIsin(isin, kind)
    check(quantity == null || quantity > 0, Problem.QuantityInvalid)
    check(paidCents > 0, Problem.AmountNotPositive)
    check(accountId != null, Problem.AccountMissing)
    // Finché non ne arriva uno nuovo, il prezzo è quello pagato.
    val price = if (quantity == null) 0 else (paidCents * PRICE_SCALE * QUANTITY_SCALE / quantity).roundToLong()
    q.insertHolding(pillarId!!, name.trim(), quantity?.let { 0 }, 0, price, targetBp, EVER, clock.now(), today, isin, kind?.code)
    addTrade(q.holdings().executeAsList().maxOf { it.id }, paidCents, quantity, date, accountId)
}

/** Quote o costo diversi da quelli calcolati diventano il nuovo punto di partenza. */
fun BudgetRepository.updateHolding(
    id: Long, pillarId: Long?, name: String, quantity: Long?, cost: Long?, price: Long, targetBp: Long?, today: LocalDate,
    isin: String? = null, kind: InstrumentKind? = null,
) = q.transaction {
    checkHolding(pillarId, name, targetBp)
    checkIsin(isin, kind)
    q.describeHolding(pillarId!!, name.trim(), targetBp, isin, kind?.code, id)
    val now = positions().single { it.id == id }
    if (quantity != now.quantity || cost != now.averageCost) q.declareHolding(quantity, cost, price, today, clock.now(), id)
    else if (price != now.price) updatePrice(id, price, today)
}

/** Il nuovo prezzo di una quota, o il nuovo valore totale. */
fun BudgetRepository.updatePrice(id: Long, price: Long, today: LocalDate) = q.transaction {
    val now = positions().single { it.id == id }
    if (price == now.price) q.confirmPrice(today, id)
    else if (now.quantity != null) q.setPrice(price, today, id)
    else q.declareHolding(null, now.averageCost, price, today, clock.now(), id)
}

/** I saldi dei conti non cambiano. */
fun BudgetRepository.deleteHolding(id: Long) = q.transaction {
    keepingBalances { q.deleteTradesOf(id) }
    q.deleteHolding(id)
    forgetOldQuotes(currentDay())
}

/** Le operazioni di uno strumento o di un conto, dalla più recente. */
fun BudgetRepository.trades(): List<Trade> = q.trades().executeAsList().asReversed()

/** Importi e quote positivi per un acquisto, negativi per una vendita. Non è mai una spesa né un'entrata. */
fun BudgetRepository.addTrade(
    holdingId: Long, amountCents: Long, quantity: Long?, date: LocalDate, accountId: Long?,
) = q.transaction {
    checkTrade(holdingId, amountCents, quantity)
    q.insertTrade(holdingId, accountId, amountCents, quantity, date, clock.now())
    checkEnough(holdingId)
}

fun BudgetRepository.updateTrade(
    id: Long, holdingId: Long, amountCents: Long, quantity: Long?, date: LocalDate, accountId: Long?,
) = q.transaction {
    checkTrade(holdingId, amountCents, quantity)
    q.updateTrade(accountId, amountCents, quantity, date, id)
    checkEnough(holdingId)
}

fun BudgetRepository.deleteTrade(trade: Trade) = q.transaction {
    q.deleteTrade(trade.id)
    checkEnough(trade.holding_id)
}

/**
 * Aggiorna la fotografia del giorno e del mese in corso. A mese finito resta l'ultima, senza bisogno di lavorare in background.
 * I mesi passati non cambiano più.
 */
fun BudgetRepository.recordMonth(liquidity: String, today: LocalDate) = q.transaction {
    val pillars = pillars(liquidity, today).filter { it.accounts.isNotEmpty() || it.positions.isNotEmpty() }
    if (pillars.isNotEmpty()) q.saveWorthDay(today, pillars.sumOf { it.totalCents })
    val month = today.toString().take(7)
    val parts = pillars.map { MonthWorth.Part(it.id ?: 0, it.name, it.totalCents) }
    val saved = q.snapshots().executeAsList().filter { it.month == month }
        .map { MonthWorth.Part(it.pillar_id, it.name, it.cents) }
    if (parts != saved) {
        q.deleteSnapshot(month)
        parts.forEach { q.insertSnapshot(month, it.pillarId, it.name, it.cents) }
    }
}

/** Un punto per giorno di apertura, dal più vecchio; prima dei giorni registrati, uno a fine mese. */
fun BudgetRepository.worthPoints(): List<Pair<LocalDate, Long>> {
    val days = q.worthDays().executeAsList().map { it.day to it.cents }
    val start = days.firstOrNull()?.first ?: return emptyList()
    val months = worthHistory().map { m ->
        LocalDate(m.year, m.month, 1).plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY) to m.totalCents
    }
    return months.filter { it.first < start }.sortedBy { it.first } + days
}

/** Dal mese più recente. */
fun BudgetRepository.worthHistory(): List<MonthWorth> =
    q.snapshots().executeAsList().groupBy { it.month }.map { (month, rows) ->
        val (y, m) = month.split("-")
        MonthWorth(y.toInt(), m.toInt(), rows.map { MonthWorth.Part(it.pillar_id, it.name, it.cents) })
    }

/** Quanto è cambiato il patrimonio in un mese, e quanta parte viene da ciò che si è messo da parte. */
data class WorthChange(val year: Int, val month: Int, val cents: Long, val savedCents: Long) {
    /** Prezzi, interessi, saldi corretti a mano. */
    val otherCents: Long get() = cents - savedCents
}

/** Dal mese più recente. Se l'app è rimasta chiusa per mesi, il risparmio di quei mesi si somma. */
fun worthChanges(history: List<MonthWorth>, flows: List<MonthFlow>): List<WorthChange> = history.zipWithNext { now, before ->
    fun order(year: Int, month: Int) = year * 12 + month
    val between = order(before.year, before.month) + 1..order(now.year, now.month)
    WorthChange(
        now.year, now.month, now.totalCents - before.totalCents,
        flows.filter { order(it.year, it.month) in between }.sumOf { it.savedCents },
    )
}

/** Esegue [change] senza che i saldi dei conti ne risentano. */
internal fun BudgetRepository.keepingBalances(change: () -> Unit) {
    val before = accounts()
    change()
    val after = accounts().associate { it.id to it.balanceCents }
    // Ciò che si aggiunge al saldo iniziale rende interessi: si aggiunge quel che basta per arrivare alla cifra giusta.
    val today = currentDay()
    before.forEach { q.adjustOpening(((it.balanceCents - after.getValue(it.id)) / it.interest.growth(today)).roundToLong(), it.id) }
}

private fun checkPillar(name: String, goalCents: Long?) {
    check(name.isNotBlank(), Problem.NameMissing)
    check(goalCents == null || goalCents > 0, Problem.AmountNotPositive)
}

private fun checkIsin(isin: String?, kind: InstrumentKind?) =
    check(if (isin == null) kind == null else kind != null && isIsin(isin), Problem.IsinInvalid)

private fun checkHolding(pillarId: Long?, name: String, targetBp: Long?) {
    check(name.isNotBlank(), Problem.NameMissing)
    check(pillarId != null, Problem.PillarMissing)
    check(targetBp == null || targetBp in 0..10_000, Problem.TargetInvalid)
}

private fun BudgetRepository.checkTrade(holdingId: Long, amountCents: Long, quantity: Long?) {
    check(amountCents != 0L, Problem.AmountZero)
    val byUnits = positions().single { it.id == holdingId }.quantity != null
    check(if (byUnits) quantity != null && quantity != 0L && (quantity > 0) == (amountCents > 0) else quantity == null, Problem.QuantityInvalid)
}

private fun BudgetRepository.checkEnough(holdingId: Long) {
    val p = positions().single { it.id == holdingId }
    check((p.quantity ?: p.valueCents) >= 0, Problem.NotEnoughOwned)
}
