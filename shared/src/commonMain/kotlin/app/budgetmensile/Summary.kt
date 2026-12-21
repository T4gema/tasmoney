package app.budgetmensile

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/**
 * Riepilogo di un periodo. Importi in centesimi.
 *
 * [reservedCents] sono le spese fisse ancora da pagare, [billsPaidCents] quelle già pagate (comprese in [spentCents]).
 * [daysLeft] conta oggi ed esclude il giorno del prossimo stipendio.
 * [dailyCents] è null se lo stipendio previsto è già passato ([expired]).
 */
data class Summary(
    val budgetCents: Long,
    val spentCents: Long,
    val daysLeft: Int,
    val reservedCents: Long = 0,
    val billsPaidCents: Long = 0,
) {
    val remainingCents: Long get() = budgetCents - spentCents

    /** Quanto si può spendere davvero, tolte le spese fisse ancora da pagare. */
    val availableCents: Long get() = remainingCents - reservedCents
    val expired: Boolean get() = daysLeft == 0

    /** Arrotondata per difetto; zero se non resta nulla da spendere. */
    val dailyCents: Long? get() = if (expired) null else availableCents.coerceAtLeast(0) / daysLeft
}

fun summarize(
    budgetCents: Long,
    spentCents: Long,
    start: LocalDate,
    nextPayday: LocalDate,
    today: LocalDate,
    reservedCents: Long = 0,
    billsPaidCents: Long = 0,
) = Summary(
    budgetCents, spentCents, maxOf(today, start).daysUntil(nextPayday).coerceAtLeast(0), reservedCents, billsPaidCents,
)

/** Proposta iniziale: stesso giorno del mese dopo, o l'ultimo del mese se quel giorno non esiste. */
fun defaultNextPayday(start: LocalDate): LocalDate = start.plus(1, DateTimeUnit.MONTH)
