package app.budgetmensile

import app.budgetmensile.db.Account
import app.budgetmensile.db.Bill
import app.budgetmensile.db.BudgetDatabase
import app.budgetmensile.db.Detected
import app.budgetmensile.db.Expense
import app.budgetmensile.db.Holding
import app.budgetmensile.db.Movement
import app.budgetmensile.db.Period
import app.budgetmensile.db.Quote as QuoteRow
import app.budgetmensile.db.Trade
import app.budgetmensile.db.Worth_day
import app.cash.sqldelight.ColumnAdapter
import app.cash.sqldelight.db.SqlDriver
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

private val dateAdapter = object : ColumnAdapter<LocalDate, String> {
    override fun decode(databaseValue: String) = LocalDate.parse(databaseValue)
    override fun encode(value: LocalDate) = value.toString()
}

private val instantAdapter = object : ColumnAdapter<Instant, Long> {
    override fun decode(databaseValue: Long) = Instant.fromEpochMilliseconds(databaseValue)
    override fun encode(value: Instant) = value.toEpochMilliseconds()
}

fun createDatabase(driver: SqlDriver) = BudgetDatabase(
    driver,
    accountAdapter = Account.Adapter(dateAdapter, instantAdapter),
    detectedAdapter = Detected.Adapter(dateAdapter, instantAdapter),
    expenseAdapter = Expense.Adapter(dateAdapter, instantAdapter),
    holdingAdapter = Holding.Adapter(dateAdapter, instantAdapter, dateAdapter, instantAdapter),
    movementAdapter = Movement.Adapter(dateAdapter, instantAdapter),
    periodAdapter = Period.Adapter(dateAdapter, dateAdapter, dateAdapter),
    quoteAdapter = QuoteRow.Adapter(dateAdapter),
    tradeAdapter = Trade.Adapter(dateAdapter, instantAdapter),
    worth_dayAdapter = Worth_day.Adapter(dateAdapter),
)

/** Le regole violate sollevano [BudgetException] e non modificano nulla. */
class BudgetRepository(database: BudgetDatabase, internal val clock: Clock = Clock.System) {
    internal val q = database.budgetQueries

    /** Più modifiche insieme: se una viene rifiutata non ne resta nessuna. */
    fun atomically(changes: BudgetRepository.() -> Unit) = q.transaction { changes() }

    fun openPeriod(): Period? = q.openPeriod().executeAsOneOrNull()

    fun closedPeriods(): List<Period> = q.closedPeriods(::Period).executeAsList()

    fun expensesOf(periodId: Long): List<Expense> = q.expensesOf(periodId).executeAsList()

    fun summary(period: Period, today: LocalDate): Summary =
        summarize(
            budgetOf(period), q.spentIn(period.id).executeAsOne(), period.start_date, period.next_payday, today,
            reservedCents = if (period.end_date == null) q.unpaidBillsTotal(period.id).executeAsOne() else 0,
            billsPaidCents = q.paidBillsTotal(period.id).executeAsOne(),
        )

    /**
     * Le entrate del periodo meno ciò che è già stato messo da parte; finché non ce ne sono, il budget scritto a mano.
     * La regola 50/30/20 non c'entra: consiglia soltanto.
     */
    private fun budgetOf(period: Period): Long {
        val income = incomeOf(period)
        return if (income > 0) (income - savedIn(period)).coerceAtLeast(0) else period.budget_cents
    }

    /** Lo stipendio apre un periodo e diventa un'entrata sul conto scelto. */
    fun startWithSalary(
        start: LocalDate, salaryCents: Long, today: LocalDate, nextPayday: LocalDate, note: String, accountId: Long?,
    ): Period = q.transactionWithResult {
        check(salaryCents > 0, Problem.AmountNotPositive)
        val period = startPeriod(start, salaryCents, today, nextPayday)
        addIncome(salaryCents, start, note, accountId)
        period
    }

    /** Apre un periodo e chiude quello aperto al giorno prima di [start]. */
    fun startPeriod(
        start: LocalDate,
        budgetCents: Long,
        today: LocalDate,
        nextPayday: LocalDate = defaultNextPayday(start),
    ): Period = q.transactionWithResult {
        checkDates(start, nextPayday, today)
        checkBudget(budgetCents)
        val previous = openPeriod()
        val plan = previous?.plan ?: Plan()
        previous?.let {
            check(start > it.start_date, Problem.StartNotAfterPrevious)
            q.closePeriod(dayBefore(start), it.id)
        }
        q.insertPeriod(start, nextPayday, budgetCents, plan.needs.toLong(), plan.wants.toLong())
        val id = q.lastInsertId().executeAsOne()
        q.reassignExpenses()
        q.periodById(id).executeAsOne()
    }

    fun updateBudget(periodId: Long, budgetCents: Long) {
        checkBudget(budgetCents)
        q.updateBudget(budgetCents, periodId)
    }

    /** Corregge le date del periodo aperto, per esempio se lo stipendio arriva in un altro giorno. */
    fun updateOpenPeriodDates(start: LocalDate, nextPayday: LocalDate, today: LocalDate) = q.transaction {
        checkDates(start, nextPayday, today)
        val open = openPeriod() ?: throw BudgetException(Problem.NoOpenPeriod)
        val previous = q.previousPeriod(open.start_date).executeAsOneOrNull()
        if (previous != null) {
            check(start > previous.start_date, Problem.StartNotAfterPrevious)
            q.closePeriod(dayBefore(start), previous.id)
        } else {
            check(q.countExpensesBefore(start).executeAsOne() == 0L, Problem.ExpensesBeforeStart)
        }
        q.updateDates(start, nextPayday, open.id)
        q.reassignExpenses()
    }

    /** La spesa va nel periodo che contiene [date], anche se è già chiuso. */
    fun addExpense(
        amountCents: Long,
        date: LocalDate,
        note: String = "",
        category: String? = null,
        accountId: Long? = null,
        need: Boolean? = null,
    ): Expense = insert(amountCents, date, note, category, billId = null, accountId, need)

    private fun insert(
        amountCents: Long, date: LocalDate, note: String, category: String?, billId: Long?, accountId: Long?,
        need: Boolean?,
    ): Expense =
        q.transactionWithResult {
            checkAmount(amountCents)
            q.insertExpense(periodIdFor(date), amountCents, note.trim(), cleanCategory(category), date, clock.now(), billId, accountId, need)
            q.expenseById(q.lastInsertId().executeAsOne()).executeAsOne()
        }

    fun updateExpense(
        id: Long, amountCents: Long, date: LocalDate, note: String, category: String?, accountId: Long?,
        need: Boolean?,
    ) = q.transaction {
        checkAmount(amountCents)
        q.updateExpense(periodIdFor(date), amountCents, note.trim(), cleanCategory(category), date, accountId, need, id)
    }

    fun deleteExpense(id: Long) {
        q.deleteExpense(id)
    }

    var mascotEnabled: Boolean
        get() = q.setting("mascot").executeAsOneOrNull() != "off"
        set(value) {
            q.setSetting("mascot", if (value) "on" else "off")
        }

    /** Attiva finché l'utente non la spegne; serve comunque il permesso di Android. */
    var readNotifications: Boolean
        get() = q.setting("read_notifications").executeAsOneOrNull() != "off"
        set(value) {
            q.setSetting("read_notifications", if (value) "on" else "off")
        }

    /** Scelte di aspetto, come le scrive l'interfaccia. */
    fun appearance(key: String): String? = q.setting(key).executeAsOneOrNull()
    fun setAppearance(key: String, value: String) {
        q.setSetting(key, value)
    }

    /**
     * Alla prima apertura di questa versione. In un'app nuova parte tutto acceso, tranne "Solo con il Wi-Fi";
     * chi la usava già tiene ciò che vedeva, senza la guida e senza un blocco comparso da solo.
     */
    fun prepareDefaults() {
        if (appearance("defaults") != null) return
        val sources = sources()
        q.transaction {
            if (currency != null || sources.isNotEmpty() || q.allPeriods().executeAsList().isNotEmpty()) {
                if (appearance("app_lock") == null) setAppearance("app_lock", "off")
                setAppearance("guide", "done")
                seenSources = sources.map { it.id }.toSet()
            }
            setAppearance("defaults", "1")
        }
    }

    /** Le app dei pagamenti già viste nelle impostazioni. */
    var seenSources: Set<String>
        get() = appearance("seen_sources").orEmpty().split("\n").filter { it.isNotEmpty() }.toSet()
        set(value) = setAppearance("seen_sources", value.joinToString("\n"))

    /** Codice ISO della valuta; null finché non è stata scelta. Cambiarla non converte gli importi. */
    var currency: String?
        get() = q.setting("currency").executeAsOneOrNull()
        set(value) {
            if (value != null) q.setSetting("currency", value)
        }

    fun bills(): List<Bill> = q.bills().executeAsList()

    fun addBill(name: String, amountCents: Long, category: String? = null, accountId: Long? = null, need: Boolean? = true) {
        checkBill(name, amountCents)
        q.insertBill(name.trim(), amountCents, cleanCategory(category), accountId, need)
    }

    fun updateBill(id: Long, name: String, amountCents: Long, category: String?, accountId: Long?, need: Boolean?) {
        checkBill(name, amountCents)
        q.updateBill(name.trim(), amountCents, cleanCategory(category), accountId, need, id)
    }

    /** Le spese già registrate restano. */
    fun deleteBill(id: Long) = q.transaction {
        q.unlinkBill(id)
        q.deleteBill(id)
    }

    /** Registra il pagamento di oggi nel periodo aperto. Per annullarlo basta eliminare la spesa. */
    fun payBill(id: Long, today: LocalDate) = q.transaction {
        val open = openPeriod() ?: throw BudgetException(Problem.NoOpenPeriod)
        check(q.countPayments(open.id, id).executeAsOne() == 0L, Problem.BillAlreadyPaid)
        val bill = q.billById(id).executeAsOne()
        insert(bill.amount_cents, today, bill.name, bill.category, bill.id, bill.account_id, bill.need)
    }

    /** Le categorie più usate, per proporle mentre si scrive una spesa. */
    fun frequentCategories(): List<String> = q.frequentCategories().executeAsList()

    /** La categoria usata l'ultima volta per una spesa con la stessa nota. */
    fun categoryFor(note: String): String? = q.categoryForNote(note.trim()).executeAsOneOrNull()

    private fun checkBill(name: String, cents: Long) {
        check(name.isNotBlank(), Problem.NameMissing)
        check(cents > 0, Problem.AmountNotPositive)
    }

    /** I saldi di [today], con gli interessi maturati fino a ieri. */
    fun accounts(today: LocalDate = currentDay()): List<AccountBalance> =
        withInterest(q.accountBalances { id, name, cents, pillar -> AccountBalance(id, name, cents, pillar) }.executeAsList(), today)

    /** [balanceCents] è il saldo di adesso: le spese già registrate vi sono comprese. */
    fun addAccount(name: String, balanceCents: Long, today: LocalDate, pillarId: Long? = null, rateBp: Long? = null, taxBp: Long = 0) {
        check(name.isNotBlank(), Problem.NameMissing)
        checkRate(rateBp, taxBp)
        q.insertAccount(name.trim(), balanceCents, today, clock.now(), pillarId, rateBp, taxBp)
    }

    /**
     * Un saldo diverso da quello calcolato diventa il nuovo punto di partenza.
     * Anche un nuovo rendimento: vale da oggi, gli interessi già maturati restano.
     */
    fun updateAccount(
        id: Long, name: String, balanceCents: Long, today: LocalDate, pillarId: Long?, rateBp: Long? = null, taxBp: Long = 0,
    ) = q.transaction {
        check(name.isNotBlank(), Problem.NameMissing)
        checkRate(rateBp, taxBp)
        val now = accounts(today).single { it.id == id }
        q.updateAccount(name.trim(), pillarId, rateBp, taxBp, id)
        val sameRate = rateBp == now.interest?.rateBp && (rateBp == null || taxBp == now.interest?.taxBp)
        if (now.balanceCents != balanceCents || !sameRate) {
            q.setBalance(balanceCents, today, clock.now(), id)
        }
    }

    /** Spese ed entrate restano, senza conto. I giroconti spariscono, ma gli altri saldi non cambiano. */
    fun deleteAccount(id: Long) = q.transaction {
        keepingBalances { q.deleteTransfersOf(id) }
        q.unlinkExpenses(id)
        q.unlinkBills(id)
        q.unlinkIncome(id)
        q.unlinkTrades(id)
        q.unlinkSources(id)
        q.deleteAccount(id)
    }

    fun expensesOfAccount(id: Long): List<Expense> = q.expensesOfAccount(id).executeAsList()

    /** Il conto usato per l'ultima spesa, da proporre per la prossima. */
    fun lastExpenseAccount(): Long? = q.lastExpenseAccount().executeAsOneOrNull()

    /** Entrate e giroconti, dal più recente. */
    fun movements(): List<Movement> = q.movements().executeAsList()

    fun addIncome(amountCents: Long, date: LocalDate, note: String = "", accountId: Long? = null) {
        check(amountCents > 0, Problem.AmountNotPositive)
        q.insertMovement(amountCents, null, accountId, note.trim(), date, clock.now())
    }

    fun updateIncome(id: Long, amountCents: Long, date: LocalDate, note: String, accountId: Long?) {
        check(amountCents > 0, Problem.AmountNotPositive)
        q.updateMovement(amountCents, null, accountId, note.trim(), date, id)
    }

    fun addTransfer(amountCents: Long, date: LocalDate, fromId: Long?, toId: Long?, note: String = "") {
        checkTransfer(amountCents, fromId, toId)
        q.insertMovement(amountCents, fromId, toId, note.trim(), date, clock.now())
    }

    fun updateTransfer(id: Long, amountCents: Long, date: LocalDate, fromId: Long?, toId: Long?, note: String) {
        checkTransfer(amountCents, fromId, toId)
        q.updateMovement(amountCents, fromId, toId, note.trim(), date, id)
    }

    fun deleteMovement(id: Long) {
        q.deleteMovement(id)
    }

    private fun checkTransfer(cents: Long, fromId: Long?, toId: Long?) {
        check(cents > 0, Problem.AmountNotPositive)
        check(fromId != null && toId != null, Problem.AccountMissing)
        check(fromId != toId, Problem.SameAccount)
    }

    /** I mesi con entrate o spese, dal più recente. */
    fun months(): List<MonthFlow> {
        val income = q.incomeByMonth().executeAsList().associate { it.month to it.cents }
        val spent = q.spentByMonth().executeAsList().associate { it.month to it.cents }
        return (income.keys + spent.keys).sortedDescending().map {
            val (year, month) = it.split("-")
            MonthFlow(year.toInt(), month.toInt(), income[it] ?: 0, spent[it] ?: 0)
        }
    }

    fun exportCsv(header: List<String>, money: MoneyFormat): String {
        val starts = q.allPeriods().executeAsList().associate { it.id to it.start_date }
        val accounts = accounts().associate { it.id to it.name }
        return toCsv(header, money, q.allExpenses().executeAsList().map {
            CsvRow(it, starts.getValue(it.period_id), accounts[it.account_id].orEmpty())
        })
    }

    fun exportBackup(): Backup = Backup(
        periods = q.allPeriods().executeAsList().map {
            BackupPeriod(it.id, it.start_date, it.next_payday, it.end_date, it.budget_cents, it.needs_pct.toInt(), it.wants_pct.toInt())
        },
        expenses = q.allExpenses().executeAsList().map {
            BackupExpense(
                it.id, it.period_id, it.amount_cents, it.note, it.category, it.date, it.created_at, it.bill_id, it.account_id, it.need,
            )
        },
        bills = bills().map { BackupBill(it.id, it.name, it.amount_cents, it.category, it.account_id, it.need) },
        accounts = q.allAccounts().executeAsList().map {
            BackupAccount(it.id, it.name, it.opening_cents, it.opened_on, it.opened_at, it.pillar_id, it.rate_bp, it.tax_bp)
        },
        movements = movements().map {
            BackupMovement(it.id, it.amount_cents, it.from_id, it.to_id, it.note, it.date, it.created_at)
        },
        pillars = q.pillars().executeAsList().map { BackupPillar(it.id, it.name, it.goal_cents) },
        holdings = q.holdings().executeAsList().map {
            BackupHolding(
                it.id, it.pillar_id, it.name, it.quantity, it.cost, it.price, it.target_bp,
                it.opened_on, it.opened_at, it.priced_on, it.isin, it.kind,
            )
        },
        quotes = q.allQuotes().executeAsList().map { BackupQuote(it.isin, it.day, it.price) },
        trades = q.trades().executeAsList().map {
            BackupTrade(it.id, it.holding_id, it.account_id, it.amount_cents, it.quantity, it.date, it.created_at)
        },
        snapshots = q.snapshots().executeAsList().map { BackupSnapshot(it.month, it.pillar_id, it.name, it.cents) },
        worthDays = q.worthDays().executeAsList().map { BackupWorthDay(it.day, it.cents) },
        currency = currency,
    )

    /** Sostituisce tutti i dati con quelli di [backup]. */
    fun restore(backup: Backup) = q.transaction {
        backup.validate()
        q.deleteAllExpenses()
        // Dopo un ripristino non c'è più un'importazione da annullare.
        q.deleteSetting("before_import")
        q.deleteAllDetected()
        q.deleteAllSources()
        q.deleteAllSnapshots()
        q.deleteAllWorthDays()
        q.deleteAllTrades()
        q.deleteAllHoldings()
        q.deleteAllQuotes()
        resetQuoteFiles()
        q.deleteAllMovements()
        q.deleteAllBills()
        q.deleteAllAccounts()
        q.deleteAllPillars()
        q.deleteAllPeriods()
        backup.pillars.forEach { q.restorePillar(it.id, it.name, it.goalCents) }
        backup.accounts.forEach {
            q.restoreAccount(it.id, it.name, it.openingCents, it.openedOn, it.openedAt, it.pillarId, it.rateBp, it.taxBp)
        }
        backup.holdings.forEach {
            q.restoreHolding(
                it.id, it.pillarId, it.name, it.quantity, it.cost, it.price, it.targetBp,
                it.openedOn, it.openedAt, it.pricedOn, it.isin, it.kind,
            )
        }
        backup.quotes.forEach { q.saveQuote(it.isin, it.day, it.price) }
        backup.trades.forEach {
            q.restoreTrade(it.id, it.holdingId, it.accountId, it.amountCents, it.quantity, it.date, it.createdAt)
        }
        backup.worthDays.forEach { q.saveWorthDay(it.day, it.cents) }
        backup.snapshots.forEach { q.insertSnapshot(it.month, it.pillarId, it.name, it.cents) }
        backup.movements.forEach {
            q.restoreMovement(it.id, it.amountCents, it.fromId, it.toId, it.note, it.date, it.createdAt)
        }
        backup.periods.forEach {
            q.restorePeriod(
                it.id, it.startDate, it.nextPayday, it.endDate, it.budgetCents, it.needsPct.toLong(), it.wantsPct.toLong(),
            )
        }
        backup.bills.forEach { q.restoreBill(it.id, it.name, it.amountCents, it.category, it.accountId, it.need) }
        backup.expenses.forEach {
            q.restoreExpense(
                it.id, it.periodId, it.amountCents, it.note, it.category, it.date, it.createdAt, it.billId, it.accountId, it.need,
            )
        }
        q.reassignExpenses()
        currency = backup.currency
    }

    private fun periodIdFor(date: LocalDate): Long =
        (q.periodForDate(date).executeAsOneOrNull() ?: throw BudgetException(Problem.NoPeriodForDate)).id

    private fun checkRate(rateBp: Long?, taxBp: Long) =
        check((rateBp == null || rateBp in 1..10_000) && taxBp in 0..10_000, Problem.RateInvalid)

    private fun checkDates(start: LocalDate, nextPayday: LocalDate, today: LocalDate) {
        check(start <= today, Problem.StartInFuture)
        check(nextPayday > start, Problem.PaydayBeforeStart)
    }

    private fun checkBudget(cents: Long) = check(cents >= 0, Problem.BudgetNegative)

    private fun checkAmount(cents: Long) = check(cents != 0L, Problem.AmountZero)

    private fun cleanCategory(category: String?) = category?.trim()?.ifEmpty { null }

    private fun dayBefore(date: LocalDate) = date.minus(1, DateTimeUnit.DAY)
}
