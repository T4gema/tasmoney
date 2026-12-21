package app.budgetmensile

/** Motivi per cui un'operazione viene rifiutata. L'interfaccia li traduce. */
enum class Problem {
    AmountInvalid, AmountZero, BudgetNegative,
    StartInFuture, PaydayBeforeStart, StartNotAfterPrevious, NoOpenPeriod, ExpensesBeforeStart, NoPeriodForDate,
    NameMissing, AmountNotPositive, BillAlreadyPaid,
    AccountMissing, SameAccount,
    PillarMissing, PillarNotEmpty, TargetInvalid, RateInvalid, IsinInvalid, QuantityInvalid, NotEnoughOwned, PlanInvalid,
    BackupUnreadable, BackupVersion, BackupInconsistent,
}

class BudgetException(val problem: Problem) : IllegalArgumentException(problem.name)

internal fun check(ok: Boolean, problem: Problem) {
    if (!ok) throw BudgetException(problem)
}
