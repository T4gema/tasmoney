package app.budgetmensile

import app.budgetmensile.db.Account
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** Rendimento di un conto deposito. [rateBp] è annuo e lordo, [taxBp] la parte degli interessi trattenuta. */
data class Interest(
    val rateBp: Long,
    val taxBp: Long,
    /** Il giorno del saldo dichiarato: da lì si contano gli interessi. */
    val since: LocalDate,
    /** Netti, già compresi nel saldo. */
    val earnedCents: Long,
    /** Netti, al giorno, con il saldo di oggi. */
    val dailyCents: Long,
)

private const val DAYS_IN_YEAR = 365

/** Quota netta che il saldo guadagna in un giorno. */
private fun dailyRate(rateBp: Long, taxBp: Long) = rateBp / 10_000.0 * (1 - taxBp / 10_000.0) / DAYS_IN_YEAR

/** Gli interessi si sommano al saldo ogni giorno e ne producono altri. Un saldo negativo non rende. */
private fun Account.earned(flows: Map<LocalDate, Long>, today: LocalDate): Double {
    val rate = dailyRate(rate_bp!!, tax_bp)
    var balance = opening_cents.toDouble()
    var earned = 0.0
    var day = opened_on
    while (day < today) {
        balance += flows[day] ?: 0
        val gain = balance.coerceAtLeast(0.0) * rate
        balance += gain
        earned += gain
        day = day.plus(1, DateTimeUnit.DAY)
    }
    return earned
}

internal fun BudgetRepository.withInterest(balances: List<AccountBalance>, today: LocalDate): List<AccountBalance> {
    val earning = q.allAccounts().executeAsList().filter { it.rate_bp != null }.associateBy { it.id }
    if (earning.isEmpty()) return balances
    val movements = movements()
    val trades = trades()
    return balances.map { b ->
        val a = earning[b.id] ?: return@map b
        // Le stesse operazioni che entrano nel saldo: quelle successive alla dichiarazione.
        fun follows(date: LocalDate, created: Instant) = date > a.opened_on || date == a.opened_on && created >= a.opened_at
        val flows = movements.filter { (it.from_id == a.id || it.to_id == a.id) && follows(it.date, it.created_at) }
            .map { it.date to if (it.to_id == a.id) it.amount_cents else -it.amount_cents } +
            expensesOfAccount(a.id).filter { follows(it.date, it.created_at) }.map { it.date to -it.amount_cents } +
            trades.filter { it.account_id == a.id && follows(it.date, it.created_at) }.map { it.date to -it.amount_cents }
        val earned = a.earned(flows.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }, today).roundToLong()
        val balance = b.balanceCents + earned
        val daily = (balance.coerceAtLeast(0) * dailyRate(a.rate_bp!!, a.tax_bp)).roundToLong()
        b.copy(balanceCents = balance, interest = Interest(a.rate_bp, a.tax_bp, a.opened_on, earned, daily))
    }
}

/** Quanto vale oggi un centesimo presente dal giorno del saldo dichiarato. */
internal fun Interest?.growth(today: LocalDate): Double =
    if (this == null) 1.0 else (1 + dailyRate(rateBp, taxBp)).pow(since.daysUntil(today).coerceAtLeast(0))

internal fun BudgetRepository.currentDay(): LocalDate = clock.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
