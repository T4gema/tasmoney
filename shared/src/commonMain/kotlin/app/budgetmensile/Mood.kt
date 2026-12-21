package app.budgetmensile

import app.budgetmensile.db.Period
import kotlinx.datetime.daysUntil

enum class Mood { Calm, Alert, Worried, Asleep }

/**
 * Attenta se la media al giorno scende sotto i tre quarti di quella prevista a inizio periodo,
 * tolte le spese fisse: pagare l'affitto non deve allarmare.
 */
fun moodOf(period: Period, summary: Summary): Mood {
    val totalDays = period.start_date.daysUntil(period.next_payday)
    val daily = summary.dailyCents
    val planned = summary.budgetCents - summary.reservedCents - summary.billsPaidCents
    return when {
        summary.remainingCents < 0 -> Mood.Worried
        daily == null -> Mood.Asleep
        summary.availableCents < 0 || daily * totalDays * 4 < planned * 3 -> Mood.Alert
        else -> Mood.Calm
    }
}
