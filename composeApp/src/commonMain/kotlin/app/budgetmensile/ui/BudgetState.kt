package app.budgetmensile.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.budgetmensile.AccountBalance
import app.budgetmensile.Backup
import app.budgetmensile.BudgetException
import app.budgetmensile.BudgetRepository
import app.budgetmensile.ImportResult
import app.budgetmensile.Instrument
import app.budgetmensile.MoneyFormat
import app.budgetmensile.MonthFlow
import app.budgetmensile.MonthWorth
import app.budgetmensile.Mood
import app.budgetmensile.Payment
import app.budgetmensile.PaymentParser
import app.budgetmensile.PillarView
import app.budgetmensile.PlanView
import app.budgetmensile.Position
import app.budgetmensile.Problem
import app.budgetmensile.QuoteFile
import app.budgetmensile.QuoteRequest
import app.budgetmensile.QuoteWindow
import app.budgetmensile.Sheet as Table
import app.budgetmensile.SheetData
import app.budgetmensile.SheetResult
import app.budgetmensile.Summary
import app.budgetmensile.TextBox
import app.budgetmensile.Statement
import app.budgetmensile.StatementCheck
import app.budgetmensile.addPillar
import app.budgetmensile.alreadyRecorded
import app.budgetmensile.applyQuotes
import app.budgetmensile.autoQuotes
import app.budgetmensile.blockSource
import app.budgetmensile.canUndoImport
import app.budgetmensile.discard
import app.budgetmensile.discarded
import app.budgetmensile.flip
import app.budgetmensile.resume
import app.budgetmensile.db.Bill
import app.budgetmensile.db.Expense
import app.budgetmensile.db.Movement
import app.budgetmensile.db.Pending
import app.budgetmensile.db.Period
import app.budgetmensile.db.Source
import app.budgetmensile.db.Trade
import app.budgetmensile.compare
import app.budgetmensile.detect
import app.budgetmensile.finish
import app.budgetmensile.guessKind
import app.budgetmensile.importScreenshot
import app.budgetmensile.importSheet
import app.budgetmensile.importStatement
import app.budgetmensile.isTransfer
import app.budgetmensile.liveRequests
import app.budgetmensile.moodOf
import app.budgetmensile.parseBackup
import app.budgetmensile.pending
import app.budgetmensile.pillars
import app.budgetmensile.planView
import app.budgetmensile.quoteHistory
import app.budgetmensile.quoteRequests
import app.budgetmensile.quotesOnlyOnWifi
import app.budgetmensile.readSheets
import app.budgetmensile.readStatement
import app.budgetmensile.recordMonth
import app.budgetmensile.setNeed
import app.budgetmensile.setSourceAccount
import app.budgetmensile.sources
import app.budgetmensile.suggestNeed
import app.budgetmensile.trades
import app.budgetmensile.undoImport
import app.budgetmensile.worthHistory
import app.budgetmensile.worthPoints
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

data class PeriodView(val period: Period, val summary: Summary, val expenses: List<Expense>, val plan: PlanView? = null) {
    val mood: Mood get() = moodOf(period, summary)
    val paidBills: Set<Long> = expenses.mapNotNull { it.bill_id }.toSet()

    /** Come cambierebbe il periodo spendendo altri [cents]. */
    fun after(cents: Long) = copy(summary = summary.copy(spentCents = summary.spentCents + cents))
}

/** Rete assente, sito fermo o formato cambiato: si riprova più tardi. */
class QuotesUnavailable(cause: Throwable? = null) : Exception(cause)

/** Le più usate. La prima proposta è quella del telefono. */
val CURRENCIES = (
    "EUR USD GBP CHF JPY AUD CAD NZD SEK NOK DKK PLN CZK HUF RON BGN TRY UAH INR CNY HKD SGD KRW " +
    "IDR MYR THB PHP VND BRL MXN ARS CLP COP PEN ZAR EGP NGN KES MAD ILS AED SAR"
    ).split(" ")

data class CurrencyOption(val code: String, val name: String)

private val LOCK_AFTER = 1.minutes

/** Ciò che dipende dal telefono: lingua, paese, valute. */
interface Platform {
    val strings: Strings
    val defaultCurrency: String
    val currencies: List<CurrencyOption>
    val canAddWidget: Boolean
    /** Il telefono ha un blocco schermo: senza, non ci sarebbe modo di riaprire l'app. */
    val canLock: Boolean
    /** Su iPhone nessuna app può leggere le notifiche delle altre. */
    val canReadNotifications: Boolean get() = true
    /** L'utente ha permesso di leggere le notifiche. */
    val readsNotifications: Boolean
    fun money(currency: String): MoneyFormat
    /** Strumenti quotati, per i suggerimenti. */
    val instruments: List<Instrument>
    /** C'è una rete adatta: solo Wi-Fi se l'utente lo chiede, mai in roaming senza che lo chieda lui con [now]. */
    fun canDownload(wifiOnly: Boolean, now: Boolean): Boolean
    /** Solleva un'eccezione se non riesce. Non blocca l'interfaccia. */
    suspend fun download(request: QuoteRequest, currency: String): QuoteFile
    /** Chiamata dopo ogni modifica dei dati, per aggiornare il widget. */
    fun onDataChanged()
}

sealed interface Screen {
    data object Home : Screen
    data object Accounts : Screen
    data class Account(val id: Long) : Screen
    data object Worth : Screen
    data class Holding(val id: Long) : Screen
    data object Charts : Screen
    data object History : Screen
    data class Detail(val periodId: Long) : Screen
    data object Bills : Screen
    data object Expenses : Screen
    data object Inbox : Screen
    data object Settings : Screen
    data object PaymentApps : Screen
}

sealed interface Sheet {
    data object NewPeriod : Sheet
    data object EditPeriod : Sheet
    /** [from] è il pagamento rilevato da confermare, se c'è. */
    data class NewExpense(val amount: String = "", val from: Pending? = null, val account: Long? = null) : Sheet
    data object EditPlan : Sheet
    data object SortExpenses : Sheet
    data class EditExpense(val expense: Expense) : Sheet
    data object NewBill : Sheet
    data class EditBill(val bill: Bill) : Sheet
    data object Afford : Sheet
    data class NewAccount(val pillarId: Long? = null) : Sheet
    data class EditAccount(val account: AccountBalance) : Sheet
    data class NewIncome(val date: LocalDate? = null, val salary: Boolean = false, val from: Pending? = null, val amount: String = "", val account: Long? = null) : Sheet
    /** [from] è il conto di partenza, se si sa già. */
    data class NewTransfer(val from: Long? = null) : Sheet
    /** Entrata o giroconto, secondo il movimento. */
    data class EditMovement(val movement: Movement) : Sheet
    data object NewPillar : Sheet
    data class EditPillar(val pillar: PillarView) : Sheet
    data class NewHolding(val pillarId: Long?) : Sheet
    data class EditHolding(val position: Position) : Sheet
    data class NewTrade(val position: Position, val sell: Boolean) : Sheet
    data class EditTrade(val trade: Trade) : Sheet
    data object Prices : Sheet
    /** I movimenti letti dal file della banca, prima di confrontarli. */
    data class ReadStatement(val statement: Statement) : Sheet
    data class CheckBalance(val accountId: Long) : Sheet
}

/** Stato dell'interfaccia. Vive quanto il processo, quindi sopravvive alla rotazione dello schermo. */
class BudgetState(
    private val repo: BudgetRepository,
    private val platform: Platform,
    private val clock: () -> Instant = Clock.System::now,
    private val todayProvider: () -> LocalDate = { Clock.System.todayIn(TimeZone.currentSystemDefault()) },
) {
    var strings by mutableStateOf(platform.strings)
        private set
    var currency by mutableStateOf(platform.defaultCurrency)
        private set
    var money by mutableStateOf(platform.money(currency))
        private set
    /** L'occhio chiuso: gli importi già inseriti diventano puntini, anche nel widget e alla prossima apertura. */
    var hideAmounts by mutableStateOf(false)
        private set
    /** Per mostrare gli importi. [money] resta quello vero, per leggerli e scriverli nei campi. */
    val shownMoney: MoneyFormat get() = if (hideAmounts) money.copy(hidden = true) else money
    var today by mutableStateOf(todayProvider())
        private set
    var open by mutableStateOf<PeriodView?>(null)
        private set
    var closed by mutableStateOf<List<PeriodView>>(emptyList())
        private set
    var bills by mutableStateOf<List<Bill>>(emptyList())
        private set
    var accounts by mutableStateOf<List<AccountBalance>>(emptyList())
        private set
    var movements by mutableStateOf<List<Movement>>(emptyList())
        private set
    var worthPoints by mutableStateOf<List<Pair<LocalDate, Long>>>(emptyList())
        private set
    var months by mutableStateOf<List<MonthFlow>>(emptyList())
        private set
    /** La liquidità, poi i pilastri dell'utente. */
    var pillars by mutableStateOf<List<PillarView>>(emptyList())
        private set
    var trades by mutableStateOf<List<Trade>>(emptyList())
        private set
    var worth by mutableStateOf<List<MonthWorth>>(emptyList())
        private set
    val positions: List<Position> get() = pillars.flatMap { it.positions }
    var pending by mutableStateOf<List<Pending>>(emptyList())
        private set
    /** Scartati di recente, da riprendere se è stato un errore. */
    var discarded by mutableStateOf(emptyList<Pending>())
        private set
    var sources by mutableStateOf<List<Source>>(emptyList())
        private set
    /** Rilevate da quando si è guardato l'elenco l'ultima volta. */
    var newSources by mutableStateOf<Set<String>>(emptySet())
        private set
    var readsNotifications by mutableStateOf(false)
        private set
    /** Attiva nell'app, ma manca ancora il permesso di Android. */
    val canReadNotifications get() = platform.canReadNotifications
    var canOfferNotifications by mutableStateOf(false)
        private set
    var explainNotifications by mutableStateOf(false)
    var look by mutableStateOf(Look.Paper)
        private set
    var themeMode by mutableStateOf(ThemeMode.System)
        private set
    /** Prima quelle usate di più, poi quelle pronte. */
    var categories by mutableStateOf<List<String>>(emptyList())
        private set
    var mascot by mutableStateOf(true)
        private set
    var autoQuotes by mutableStateOf(true)
        private set
    var quotesOnlyOnWifi by mutableStateOf(false)
        private set
    var updatingQuotes by mutableStateOf(false)
        private set
    private var quotesChecked: Pair<Instant, Set<String>>? = null
    val instruments get() = platform.instruments
    /** I file di Milano sono in euro. */
    val canQuote get() = autoQuotes && currency == "EUR"
    /** Gli strumenti da aggiornare da soli: se cambiano, si controlla di nuovo. */
    val quotedIsins: Set<String>
        get() = if (canQuote) positions.filter { it.automatic }.mapNotNull { it.isin }.toSet() else emptySet()
    /** Se mostrare il suggerimento 50/30/20. */
    var planTips by mutableStateOf(true)
        private set
    var screen by mutableStateOf<Screen>(Screen.Home)
    /** Da dove si sono aperte le impostazioni o i pagamenti da confermare. */
    private var before: Screen = Screen.Home
    var sheet by mutableStateOf<Sheet?>(null)
    /** Il menu del pulsante "Spesa" è aperto. */
    var adding by mutableStateOf(false)
    /** La pagina della guida, o null se è chiusa. */
    var guidePage by mutableStateOf<Int?>(null)
    /** Falso solo in un'app appena installata. */
    var guideDone by mutableStateOf(true)
        private set
    val canGoBack: Boolean
        get() = !locked && (guidePage?.let { it > 0 || guideDone } ?: (adding || screen != Screen.Home))
    /** Chiede impronta, volto o codice del telefono all'apertura. */
    var appLock by mutableStateOf(false)
        private set
    /** Scelto e possibile: senza un blocco schermo del telefono non c'è nulla da chiedere. */
    val lockActive get() = appLock && canLock
    var locked by mutableStateOf(false)
        private set
    val canLock get() = platform.canLock
    private var leftAt: Instant? = null
    /** Cresce a ogni ritorno: uscendo, il telefono chiude la richiesta di sblocco e va rifatta. */
    var returns by mutableStateOf(0)
        private set
    var message by mutableStateOf<String?>(null)
    var pendingRestore by mutableStateOf<Backup?>(null)
    /** Un foglio letto, con ciò che l'importazione aggiungerebbe. */
    var pendingSheet by mutableStateOf<Pair<SheetData, SheetResult>?>(null)
    var canUndoImport by mutableStateOf(false)
        private set
    val canAddWidget get() = platform.canAddWidget

    init {
        repo.prepareDefaults()
        refresh()
        if (!guideDone) guidePage = 0
        // La prima volta non c'è ancora nulla da proteggere, e la guida deve prima spiegarlo.
        locked = lockActive && guideDone
    }

    fun endGuide() {
        val first = !guideDone
        repo.setAppearance("guide", "done")
        guidePage = null
        refresh()
        if (first && open == null) sheet = Sheet.NewPeriod
    }

    fun skipGuide() {
        repo.setAppearance("guide", "done")
        guidePage = null
        refresh()
    }

    /** Apre l'elenco delle app: da qui in poi non sono più nuove. */
    fun openPaymentApps() {
        repo.seenSources += sources.map { it.id }
        screen = Screen.PaymentApps
        newSources = emptySet()
    }

    fun enableLock(on: Boolean) {
        repo.setAppearance("app_lock", if (on) "on" else "off")
        refresh()
    }

    /** Non passa da [save], che chiuderebbe il foglio in cui si sta scrivendo. */
    fun toggleAmounts() {
        repo.setAppearance("hide_amounts", if (hideAmounts) "off" else "on")
        refresh()
        platform.onDataChanged()
    }

    fun unlock() {
        locked = false
    }

    /** L'app non è più davanti agli occhi. */
    fun left() {
        leftAt = clock()
    }

    /** Un salto breve, per copiare un importo o scegliere un file, non richiede di sbloccare di nuovo. */
    fun returned() {
        val away = leftAt?.let { clock() - it } ?: return
        leftAt = null
        returns++
        // Un tempo negativo è l'orologio spostato indietro.
        if (lockActive && guideDone && (away >= LOCK_AFTER || away.isNegative())) locked = true
    }

    /** Impostazioni e pagamenti si aprono da ovunque, e tornando indietro si è dove si era. */
    fun visit(target: Screen) {
        if (guideDone) guidePage = null
        if (screen != Screen.Settings && screen != Screen.Inbox && screen != Screen.PaymentApps) before = screen
        screen = target
    }

    /** Da richiamare anche quando l'app torna in primo piano: giorno e lingua possono essere cambiati. */
    fun refresh() {
        strings = platform.strings
        currency = repo.currency ?: platform.defaultCurrency
        money = platform.money(currency)
        today = todayProvider()
        open = repo.openPeriod()?.let(::view)
        closed = repo.closedPeriods().map(::view)
        bills = repo.bills()
        accounts = repo.accounts(today)
        movements = repo.movements()
        months = repo.months()
        repo.recordMonth(strings.liquidity, today)
        pillars = repo.pillars(strings.liquidity, today)
        trades = repo.trades()
        worth = repo.worthHistory()
        worthPoints = repo.worthPoints()
        pending = repo.pending()
        discarded = repo.discarded()
        sources = repo.sources()
        newSources = sources.map { it.id }.toSet() - repo.seenSources
        guideDone = repo.appearance("guide") == "done"
        readsNotifications = repo.readNotifications && platform.readsNotifications
        canOfferNotifications = canReadNotifications && repo.readNotifications && !platform.readsNotifications
        look = Look.entries.find { it.name == repo.appearance("look") } ?: Look.Paper
        themeMode = ThemeMode.entries.find { it.name == repo.appearance("theme") } ?: ThemeMode.System
        canUndoImport = repo.canUndoImport()
        val used = repo.frequentCategories()
        categories = used + strings.readyCategories.filter { ready -> used.none { it.equals(ready, ignoreCase = true) } }
        mascot = repo.mascotEnabled
        autoQuotes = repo.autoQuotes
        quotesOnlyOnWifi = repo.quotesOnlyOnWifi
        planTips = repo.appearance("plan_tips") != "off"
        hideAmounts = repo.appearance("hide_amounts") == "on"
        appLock = repo.appearance("app_lock") != "off"
        // Tolto il blocco schermo dal telefono, non resterebbe modo di entrare.
        if (!canLock) locked = false
    }

    fun back() {
        guidePage?.let {
            guidePage = if (it > 0) it - 1 else null
            return
        }
        if (adding) {
            adding = false
            return
        }
        screen = when (screen) {
            is Screen.Detail -> Screen.History
            is Screen.Account -> Screen.Accounts
            is Screen.Holding, Screen.Charts -> Screen.Worth
            Screen.PaymentApps -> Screen.Settings
            Screen.Settings, Screen.Inbox -> before
            else -> Screen.Home
        }
    }

    /** Dal widget o dal pulsante rapido. Senza un periodo aperto mostra la schermata iniziale. */
    fun startExpense() {
        adding = false
        if (guideDone) guidePage = null
        screen = Screen.Home
        sheet = if (open != null) Sheet.NewExpense() else null
    }

    /** Esegue una modifica. Se riesce chiude il foglio, altrimenti restituisce il motivo. */
    fun save(change: BudgetRepository.() -> Unit): Problem? = try {
        repo.atomically(change)
        // Fissa la valuta al primo dato: un viaggio o un cambio di lingua non deve cambiarla.
        if (repo.currency == null) repo.currency = currency
        sheet = null
        refresh()
        platform.onDataChanged()
        null
    } catch (e: BudgetException) {
        e.problem
    }

    /** La categoria dell'ultima volta o, per un nome nuovo, quella che sembra giusta. */
    fun categoryFor(note: String): String? = repo.categoryFor(note) ?: guessKind(note)?.let(strings::kind)

    fun needFor(note: String, category: String?): Boolean? = repo.suggestNeed(note, category)

    /** Smista una spesa senza chiudere il foglio aperto. */
    fun sort(expense: Expense, need: Boolean) {
        repo.setNeed(expense.id, need)
        refresh()
    }

    private val parser get() = PaymentParser(money, currency)

    /**
     * Da una notifica: il pagamento da confermare, o null se non lo è o si conosce già.
     * [key] distingue due notifiche uguali, come due caffè di fila, dalla stessa ripubblicata.
     */
    fun detected(
        source: String, app: String, title: String, text: String, postedAt: Instant, date: LocalDate, key: String = "",
    ): Pending? {
        if (!repo.readNotifications) return null
        val payment = parser.notification(title, text, app) ?: return null
        if (!repo.detect(source, app, payment, "$key\n$title\n$text", postedAt, date)) return null
        refresh()
        return pending.maxByOrNull { it.id }
    }

    fun readScreenshot(boxes: List<TextBox>) {
        val found: List<Payment> = parser.screenshot(boxes, today)
        val result = if (found.isEmpty()) ImportResult(0, 0, 0) else repo.importScreenshot(found, strings.screenshot, today)
        refresh()
        message = if (found.isEmpty()) strings.nothingFound else strings.imported(result)
        sheet = null
        if (result.added > 0) visit(Screen.Inbox)
    }

    fun accountOf(p: Pending): Long? = p.account_id ?: if (p.amount_cents < 0) incomeAccount() else expenseAccount()

    fun maybeDuplicate(p: Pending): Boolean = repo.alreadyRecorded(p.amount_cents, p.date)

    /** Registra con ciò che l'app propone. Un importo negativo è un'entrata, o un rimborso se [refund]. */
    fun register(p: Pending, refund: Boolean = false) {
        val account = accountOf(p)
        val category = categoryFor(p.merchant)
        save {
            if (p.amount_cents < 0 && !refund) addIncome(-p.amount_cents, p.date, p.merchant, account)
            else addExpense(p.amount_cents, p.date, p.merchant, category, account, suggestNeed(p.merchant, category))
            finish(p, account)
        }?.let { message = strings.problem(it) }
    }

    /** Solo le spese senza dubbi: entrate e possibili doppioni si guardano uno per uno. */
    fun certain(): List<Pending> = pending.filter { it.amount_cents > 0 && !maybeDuplicate(it) }

    fun registerAll() {
        val all = certain()
        // In un colpo solo: un estratto conto può averne centinaia. Se una viene rifiutata, si va una per una.
        val refused = save {
            all.forEach { p ->
                val account = accountOf(p)
                // Quella dell'app, che sa anche indovinare: il repository ricorda soltanto.
                val category = this@BudgetState.categoryFor(p.merchant)
                addExpense(p.amount_cents, p.date, p.merchant, category, account, suggestNeed(p.merchant, category))
                finish(p, account)
            }
        }
        if (refused != null) all.forEach { register(it) }
    }

    fun dismiss(p: Pending) {
        save { this.discard(p) }
    }

    fun resume(p: Pending) {
        save { this.resume(p) }
    }

    /** Corregge un'uscita letta come entrata, o il contrario. */
    fun flip(p: Pending) {
        save { this.flip(p) }
    }

    fun block(source: String, blocked: Boolean) {
        save { blockSource(source, blocked) }
    }

    fun accountForSource(source: String, account: Long?) {
        save { setSourceAccount(source, account) }
    }

    fun accountName(id: Long?): String? = accounts.find { it.id == id }?.name

    /** Conto da proporre per una nuova spesa: l'ultimo usato, altrimenti il primo. */
    fun expenseAccount(): Long? = repo.lastExpenseAccount() ?: accounts.firstOrNull()?.id

    fun incomeAccount(): Long? =
        movements.firstOrNull { !it.isTransfer && it.to_id != null }?.to_id ?: accounts.firstOrNull()?.id

    /** Conto da proporre per un acquisto: l'ultimo usato, altrimenti il primo. */
    fun tradeAccount(): Long? = trades.firstOrNull { it.account_id != null }?.account_id ?: accounts.firstOrNull()?.id

    fun lastTransfer(): Movement? = movements.firstOrNull { it.isTransfer }

    /** Tutto ciò che riguarda un conto, dal più recente. */
    fun entriesOf(accountId: Long): List<Entry> =
        (repo.expensesOfAccount(accountId).map(::entry) +
            movements.filter { it.from_id == accountId || it.to_id == accountId }.map { entry(it, accountId) } +
            trades.filter { it.account_id == accountId }.map { entry(it, inAccount = true) })
            .sortedWith(compareByDescending<Entry> { it.date }.thenByDescending { it.createdAt })

    /** Proposta di partenza, tutta modificabile. */
    fun addSuggestedPillars() {
        save { strings.suggestedPillars.forEach { addPillar(it) } }
    }

    fun enableNotifications(enabled: Boolean) {
        save { readNotifications = enabled }
        if (enabled && !platform.readsNotifications) explainNotifications = true
    }

    fun chooseLook(look: Look) {
        save { setAppearance("look", look.name) }
    }

    fun chooseTheme(mode: ThemeMode) {
        save { setAppearance("theme", mode.name) }
    }

    fun enableAutoQuotes(enabled: Boolean) {
        save { this.autoQuotes = enabled }
    }

    fun enableOnlyWifi(enabled: Boolean) {
        save { this.quotesOnlyOnWifi = enabled }
    }

    /**
     * Aggiorna i prezzi di borsa. Da sola, all'apertura, controlla al massimo ogni mezz'ora e tace se non riesce;
     * con [now] lo ha chiesto l'utente, che vuole anche i prezzi di oggi e una risposta.
     */
    suspend fun updateQuotes(now: Boolean) {
        val isins = quotedIsins
        if (updatingQuotes || isins.isEmpty()) return
        val time = clock()
        if (!now && quotesChecked?.let { (at, seen) -> time - at < 30.minutes && seen.containsAll(isins) } == true) return
        if (!platform.canDownload(quotesOnlyOnWifi, now)) {
            if (now) message = if (quotesOnlyOnWifi) strings.quotesNeedWifi else strings.quotesFailed
            return
        }
        updatingQuotes = true
        try {
            repo.quoteRequests(now).forEach { request ->
                val file = platform.download(request, currency)
                repo.applyQuotes(request, file, today)
            }
            quotesChecked = time to isins
            refresh()
            platform.onDataChanged()
            if (now) message = strings.quotesDone
        } catch (_: QuotesUnavailable) {
            refresh()
            if (now) message = strings.quotesFailed
        } finally {
            updatingQuotes = false
        }
    }

    private var liveBusy = false
    private var dayTried: Instant? = null

    /** Mentre si guarda il patrimonio aggiorna i prezzi ogni 5 minuti. Va annullata quando non lo si guarda più. */
    suspend fun followPrices() {
        while (true) {
            while (updatingQuotes) delay(1.seconds)
            updateLive()
            delay(5.minutes)
        }
    }

    /** I prezzi di oggi, senza avvisi: se non riesce restano quelli di prima. */
    internal suspend fun updateLive() {
        if (liveBusy || quotedIsins.isEmpty()) return
        val now = clock()
        val milan = now.toLocalDateTime(TimeZone.of("Europe/Rome"))
        // La borsa apre alle 9, ma i prezzi escono dopo un quarto d'ora.
        if (milan.date.dayOfWeek >= DayOfWeek.SATURDAY || milan.time < LocalTime(9, 16)) return
        if (!platform.canDownload(quotesOnlyOnWifi, now = false)) return
        fun followed() = positions.filter { it.isin in quotedIsins }
        liveBusy = true
        try {
            if (milan.time < LocalTime(18, 0)) load(liveRequests(followed(), QuoteWindow.Latest))
            // Chi non è stato scambiato da poco si cerca nel file di tutta la giornata, più grande: di rado.
            val missing = followed().filter { !it.quoted || it.pricedOn < milan.date }
            if (missing.isNotEmpty() && dayTried?.let { now - it < 2.hours } != true) {
                dayTried = now
                load(liveRequests(missing, QuoteWindow.Today))
            }
        } catch (_: QuotesUnavailable) {
            // Si riprova tra poco.
        } finally {
            liveBusy = false
        }
    }

    private suspend fun load(requests: List<QuoteRequest>) {
        requests.forEach { repo.applyQuotes(it, platform.download(it, currency), today) }
        refresh()
        platform.onDataChanged()
    }

    fun quoteHistory(isin: String) = repo.quoteHistory(isin)

    fun enablePlanTips(enabled: Boolean) {
        save { setAppearance("plan_tips", if (enabled) "on" else "off") }
    }

    fun enableMascot(enabled: Boolean) {
        save { mascotEnabled = enabled }
    }

    /** Con dati già inseriti si può passare solo a valute con lo stesso numero di decimali. */
    fun selectableCurrencies(): List<CurrencyOption> =
        if (open == null && bills.isEmpty() && accounts.isEmpty() && movements.isEmpty() && positions.isEmpty()) platform.currencies
        else platform.currencies.filter { platform.money(it.code).decimals == money.decimals }

    fun chooseCurrency(code: String) {
        save { currency = code }
    }

    fun readBackup(text: String) {
        try {
            pendingRestore = parseBackup(text)
        } catch (e: BudgetException) {
            message = strings.problem(e.problem)
        }
    }

    fun confirmRestore() {
        val backup = pendingRestore ?: return
        pendingRestore = null
        message = save { restore(backup) }?.let(strings::problem) ?: strings.restored
        screen = Screen.Home
    }

    private fun importSheet(data: SheetData, preview: Boolean) =
        repo.importSheet(data, today, money.decimals, preview) { categoryFor(it) }

    fun readSheet(tables: List<Table>) {
        val data = readSheets(tables)
        val result = if (data.isEmpty) SheetResult() else importSheet(data, preview = true)
        if (result.isEmpty) message = if (result.known > 0) strings.sheetKnown else strings.sheetEmpty
        else pendingSheet = data to result
    }

    fun confirmSheet() {
        val (data, result) = pendingSheet ?: return
        pendingSheet = null
        message = save { this@BudgetState.importSheet(data, preview = false) }?.let(strings::problem) ?: strings.sheetDone(result.expenses)
        screen = Screen.Home
    }

    /** Il conto da cui si è scelto di leggere l'estratto conto. */
    var statementAccount: Long? = null

    /** [tables] è null se il file non è né un CSV né un foglio .xlsx. */
    fun readStatement(tables: List<Table>?) {
        val statement = tables?.let { readStatement(it, money, currency, today) }
        when {
            statement == null -> message = strings.statementUnreadable
            statement.rows.isEmpty() -> message = strings.statementEmpty
            else -> sheet = Sheet.ReadStatement(statement)
        }
    }

    fun check(statement: Statement, account: Long?): StatementCheck = repo.compare(statement, account, today)

    fun importStatement(statement: Statement, account: Long?) {
        var found = 0
        save { found = importStatement(statement, account, strings.statement, today).fresh.size }?.let {
            message = strings.problem(it)
            return
        }
        message = strings.statementDone(found)
        if (found > 0) visit(Screen.Inbox)
    }

    /** Il saldo vero diventa il nuovo punto di partenza, senza registrare spese. */
    fun correctBalance(account: AccountBalance, cents: Long): Problem? = save {
        updateAccount(account.id, account.name, cents, today, account.pillarId, account.interest?.rateBp, account.interest?.taxBp ?: 0)
    }

    fun undoImport() {
        message = save { undoImport() }?.let(strings::problem) ?: strings.undone
        screen = Screen.Home
    }

    private fun view(p: Period) = PeriodView(p, repo.summary(p, today), repo.expensesOf(p.id), repo.planView(p))
}
