package app.budgetmensile

import app.budgetmensile.db.Period

/** Come dividere le entrate, in percentuale. La regola 50/30/20 è il punto di partenza, non un obbligo. */
data class Plan(val needs: Int = 50, val wants: Int = 30) {
    val savings: Int get() = 100 - needs - wants

    fun needsOf(cents: Long) = cents * needs / 100
    fun wantsOf(cents: Long) = cents * wants / 100
    /** Il resto, così le tre parti sommano sempre all'entrata. */
    fun savingsOf(cents: Long) = cents - needsOf(cents) - wantsOf(cents)
}

val Period.plan: Plan get() = Plan(needs_pct.toInt(), wants_pct.toInt())

/** La regola applicata a un periodo. Le spese fisse non ancora pagate sono già impegnate. */
data class PlanView(
    val plan: Plan,
    val incomeCents: Long,
    val needsCents: Long,
    val wantsCents: Long,
    /** Spostati verso i pilastri nel periodo. */
    val savedCents: Long,
    /** Spese né necessità né sfizi: da smistare. */
    val unsortedCents: Long,
    val unsortedCount: Int,
) {
    val needsTarget: Long get() = plan.needsOf(incomeCents)
    val wantsTarget: Long get() = plan.wantsOf(incomeCents)
    val savingsTarget: Long get() = plan.savingsOf(incomeCents)
}

/** Null finché nel periodo non c'è un'entrata: senza stipendio non c'è nulla da dividere. */
fun BudgetRepository.planView(period: Period): PlanView? {
    val income = incomeOf(period)
    if (income <= 0) return null
    val expenses = expensesOf(period.id)
    val paid = expenses.mapNotNull { it.bill_id }.toSet()
    val due = if (period.end_date == null) bills().filter { it.id !in paid } else emptyList()
    fun of(need: Boolean?) =
        expenses.filter { it.need == need }.sumOf { it.amount_cents } + due.filter { it.need == need }.sumOf { it.amount_cents }
    return PlanView(
        period.plan, income, of(true), of(false),
        savedCents = savedIn(period),
        unsortedCents = of(null), unsortedCount = expenses.count { it.need == null },
    )
}

/** Soldi passati dalla liquidità ai pilastri nel periodo, meno quelli tornati indietro. */
internal fun BudgetRepository.savedIn(period: Period): Long =
    q.movedToPillars(period.start_date, period.end_date).executeAsOne() +
        q.investedFromCash(period.start_date, period.end_date).executeAsOne()

internal fun BudgetRepository.incomeOf(period: Period): Long =
    q.incomeBetween(period.start_date, period.end_date).executeAsOne()

/** Cambia la divisione del periodo aperto; i successivi la ereditano. */
fun BudgetRepository.setPlan(plan: Plan) {
    check(plan.needs >= 0 && plan.wants >= 0 && plan.savings >= 0, Problem.PlanInvalid)
    val open = openPeriod() ?: throw BudgetException(Problem.NoOpenPeriod)
    q.setPlan(plan.needs.toLong(), plan.wants.toLong(), open.id)
}

fun BudgetRepository.setNeed(expenseId: Long, need: Boolean) {
    q.setNeed(need, expenseId)
}

/** Necessità o sfizio? Come l'ultima volta con la stessa nota o categoria, altrimenti dal nome. */
fun BudgetRepository.suggestNeed(note: String, category: String?): Boolean? =
    note.trim().takeIf { it.isNotEmpty() }?.let { q.needForNote(it).executeAsOneOrNull() }
        ?: category?.trim()?.takeIf { it.isNotEmpty() }?.let { q.needForCategory(it).executeAsOneOrNull() }
        ?: guessKind(note)?.need
        ?: category?.let { guessKind(it)?.need }
