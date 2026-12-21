package app.budgetmensile

import app.budgetmensile.db.Movement
import kotlin.math.roundToInt

data class AccountBalance(
    val id: Long, val name: String, val balanceCents: Long, val pillarId: Long? = null,
    /** Null se il conto non rende. */
    val interest: Interest? = null,
)

/** Un giroconto sposta soldi tra due conti, un'entrata arriva da fuori. */
val Movement.isTransfer: Boolean get() = from_id != null

/** Entrate e spese di un mese di calendario. I giroconti non contano. */
data class MonthFlow(val year: Int, val month: Int, val incomeCents: Long, val spentCents: Long) {
    val savedCents: Long get() = incomeCents - spentCents

    /** Quota delle entrate messa da parte; null se nel mese non ce ne sono. */
    val savingPercent: Int?
        get() = if (incomeCents > 0) (savedCents * 100.0 / incomeCents).roundToInt() else null
}
