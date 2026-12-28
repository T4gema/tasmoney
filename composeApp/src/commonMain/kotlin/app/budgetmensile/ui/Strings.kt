package app.budgetmensile.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import app.budgetmensile.ImportResult
import app.budgetmensile.InstrumentKind
import app.budgetmensile.Kind
import app.budgetmensile.MoneyFormat
import app.budgetmensile.Mood
import app.budgetmensile.Problem
import app.budgetmensile.SheetResult
import app.budgetmensile.Weight
import app.budgetmensile.db.Period
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

enum class Language { English, Italian }

/** Tutti i testi dell'app, widget compreso. Le lingue non tradotte usano l'inglese. */
class Strings(private val language: Language) {
    private fun s(en: String, it: String) = if (language == Language.Italian) it else en

    val back = s("Back", "Indietro")
    val cancel = s("Cancel", "Annulla")
    val save = s("Save", "Salva")
    val delete = s("Delete", "Elimina")
    val confirmDelete = s("Tap again to delete", "Tocca ancora per eliminare")
    val edit = s("Edit", "Modifica")
    val error = s("Error", "Errore")

    val home = "Home"
    val history = s("History", "Storico")
    val settings = s("Settings", "Impostazioni")
    val welcomeTitle = s("Start with your payday", "Partiamo dallo stipendio")
    val welcomeText = s(
        "Tell me how much you got and when the next one arrives. I'll help you split it.",
        "Dimmi quanto hai ricevuto e quando arriva il prossimo. Ti aiuto io a dividerlo.",
    )
    val firstPeriod = s("Enter my salary", "Inserisci lo stipendio")
    val didPayArrive = s("Has your pay arrived?", "È arrivato lo stipendio?")
    val changeDate = s("Change date", "Cambia data")
    fun expectedOn(date: LocalDate) = s("It was expected on ${short(date)}.", "Era previsto per il ${short(date)}.")

    val left = s("You have left", "Ti restano")
    val free = s("Free to spend", "Liberi da spendere")
    fun outOf(budget: String) = s("of $budget", "su $budget")
    fun setAside(amount: String) = s("$amount set aside for bills", "$amount da parte per le spese fisse")
    val spent = s("Spent", "Speso")
    val perDay = s("Per day", "Al giorno")
    val payday = s("Payday", "Stipendio")
    val emptyPeriod = s("No expenses in this period", "Nessuna spesa in questo periodo")
    val emptyHistory = s("Closed periods will show up here", "Qui troverai i periodi chiusi")
    val over = s("Over", "Oltre")
    val leftover = s("Left over", "Avanzato")
    fun daysLeft(days: Int) = when (days) {
        0 -> s("overdue", "scaduto")
        1 -> s("tomorrow", "domani")
        else -> s("in $days days", "tra $days giorni")
    }

    fun mood(mood: Mood) = when (mood) {
        Mood.Calm -> s("On track", "Tutto in linea")
        Mood.Alert -> s("Less per day than planned", "Meno al giorno del previsto")
        Mood.Worried -> s("Over budget", "Budget superato")
        Mood.Asleep -> s("Period ended", "Periodo scaduto")
    }

    /** Battute della mascotte: mai un rimprovero. */
    fun lines(mood: Mood) = when (mood) {
        Mood.Calm -> listOf(
            s("Nice and easy. I like it.", "Con calma. Mi piace."),
            s("All good in the burrow.", "Nella tana tutto bene."),
            s("Keep it up, I'll guard the pouch.", "Continua così, al marsupio ci penso io."),
        )
        Mood.Alert -> listOf(
            s("Ears up: a couple of light days will do.", "Orecchie dritte: bastano un paio di giorni leggeri."),
            s("Nothing dramatic. Let's go slow.", "Niente drammi. Andiamo piano."),
            s("I smell payday, but it's not here yet.", "Sento odore di stipendio, ma non è ancora qui."),
        )
        Mood.Worried -> listOf(
            s("It happens. Next period we start fresh.", "Capita. Il prossimo periodo si riparte."),
            s("I screamed a little. I'm better now.", "Ho urlato un po'. Ora sto meglio."),
            s("Deep breath. Payday will come.", "Respira. Lo stipendio arriva."),
        )
        Mood.Asleep -> listOf(
            s("Zzz… wake me on payday.", "Zzz… svegliami allo stipendio."),
            s("Zzz… five more minutes.", "Zzz… altri cinque minuti."),
        )
    }

    /** Con gli importi nascosti: Tas si copre gli occhi. */
    val hidingLines = listOf(
        s("Paws over my eyes. Your secret is safe.", "Zampe sugli occhi: il tuo segreto è al sicuro."),
        s("I'm not looking either. Well, almost.", "Non guardo nemmeno io. Be', quasi."),
        s("Nosy people around? Nothing to see here.", "Curiosi in giro? Qui non si vede niente."),
    )
    val hideAmounts = s("Hide amounts", "Nascondi gli importi")
    val showAmounts = s("Show amounts", "Mostra gli importi")
    val coveringEyes = s(", paws over the eyes", ", con le zampe sugli occhi")

    fun mascotDescription(mood: Mood) = s("Tasmanian devil, ", "Diavolo della Tasmania, ") + when (mood) {
        Mood.Calm -> s("calm", "tranquillo")
        Mood.Alert -> s("alert", "attento")
        Mood.Worried -> s("worried", "preoccupato")
        Mood.Asleep -> s("asleep", "addormentato")
    }
    val pokeMascot = s("Say hi", "Saluta")

    val newPeriod = s("My pay arrived", "È arrivato lo stipendio")
    val editPeriod = s("Edit period", "Modifica periodo")
    val budget = "Budget"
    val payReceived = s("Pay received", "Stipendio ricevuto")
    val nextPay = s("Next payday", "Prossimo stipendio")
    val closesCurrent = s(
        "The current period will close the day before and move to your history.",
        "Il periodo attuale si chiuderà il giorno prima e finirà nello storico.",
    )

    val salaryAccountHint = s(
        "If it's already included in the balance you entered, tap the account to deselect it.",
        "Se è già compreso nel saldo che hai inserito, tocca il conto per deselezionarlo.",
    )
    val needs = s("Needs", "Necessità")
    val wants = s("Wants", "Sfizi")
    val savings = s("Savings", "Risparmio")
    val need = s("Need", "Necessità")
    val want = s("Want", "Sfizio")
    val needOrWant = s("Need or want?", "Necessità o sfizio?")
    val needsHint = s("Rent, groceries, bills, transport", "Affitto, spesa, bollette, trasporti")
    val wantsHint = s("Eating out, hobbies, subscriptions", "Cene fuori, hobby, abbonamenti")
    val savingsHint = s("What you move to your pillars", "Quello che sposti nei pilastri")
    fun split(income: String) = s("An idea for your $income", "Un'idea per i tuoi $income")
    val splitHint = s(
        "Just a suggestion: it doesn't change how much you have left.",
        "È solo un suggerimento: non cambia quanto ti resta.",
    )
    val planTips = s("50/30/20 suggestion", "Suggerimento 50/30/20")
    val planTipsHint = s("An idea for splitting your pay. Limits nothing.", "Un'idea per dividere lo stipendio. Non limita nulla.")
    val hidePlan = s("Hide this suggestion", "Nascondi il suggerimento")
    val splitTitle = s("An idea for your pay", "Un'idea per lo stipendio")
    val splitMissing = s(
        "Enter the pay for this period and I'll suggest how to split it between needs, wants and savings.",
        "Inserisci lo stipendio di questo periodo e ti propongo come dividerlo tra necessità, sfizi e risparmio.",
    )
    val addSalary = s("Enter the pay", "Inserisci lo stipendio")
    fun ofTarget(amount: String, target: String) = s("$amount of about $target", "$amount su circa $target")
    val editPlan = s("Change the split", "Cambia la divisione")
    val planHint = s(
        "50/30/20 is a rule of thumb. If rent weighs a lot, 60/20/20 may suit you better.",
        "50/30/20 è una regola di massima. Se l'affitto pesa molto, forse ti sta meglio 60/20/20.",
    )
    fun planRest(percent: Int) = s("Savings: $percent%", "Risparmio: $percent%")
    fun toSort(count: Int, amount: String) =
        if (count == 1) s("1 expense to sort: $amount", "1 spesa da smistare: $amount")
        else s("$count expenses to sort: $amount", "$count spese da smistare: $amount")
    val sortTitle = s("Need or want?", "Necessità o sfizio?")
    val sortHint = s("I'll remember it for next time.", "Me lo ricordo per la prossima volta.")
    val sorted = s("All sorted!", "Tutto smistato!")
    fun adviceSplit(needs: String, wants: String, savings: String) = s(
        "An idea: $needs to live, $wants for you, $savings for later. Up to you!",
        "Un'idea: $needs per vivere, $wants per te, $savings per domani. Decidi tu!",
    )
    fun adviceSave(amount: String) = s("If you feel like it, you could set $amount aside.", "Se ti va, potresti mettere da parte $amount.")
    val adviceSaved = s("Savings done! High five.", "Risparmio fatto! Batti il cinque.")
    fun adviceWants(amount: String) =
        s("A few more treats than my idea: $amount. Fine, if you're happy!", "Qualche sfizio più della mia idea: $amount. Se sei felice, va bene!")
    fun perDayUntilPay(daily: String, days: Int) = when (days) {
        1 -> s("$daily today, payday is tomorrow", "$daily oggi, domani lo stipendio")
        else -> s("$daily a day, payday in $days days", "$daily al giorno, stipendio tra $days giorni")
    }
    fun spentOf(spent: String, budget: String) = s("Spent $spent of $budget", "Spesi $spent di $budget")
    val whereItGoes = s("Where it goes", "Dove vanno i soldi")
    val noCategory = s("No category", "Senza categoria")
    val otherCategories = s("Others", "Altre")
    val recent = s("Latest expenses", "Ultime spese")
    fun seeAll(count: Int) = s("See all ($count)", "Vedi tutte ($count)")
    val expenses = s("Expenses", "Spese")
    val incomeVsSpent = s("Income and expenses", "Entrate e spese")
    val worthOverTime = s("Net worth over time", "Andamento del patrimonio")
    val chartStarts = s("The chart starts today and grows every day you open the app.", "Il grafico parte da oggi e cresce ogni giorno in cui apri l'app.")
    val touchChart = s("Touch the chart to read a day", "Tocca il grafico per leggere un giorno")
    fun range(days: Int?) = when (days) {
        30 -> s("1 month", "1 mese")
        90 -> s("3 months", "3 mesi")
        365 -> s("1 year", "1 anno")
        else -> s("All", "Tutto")
    }
    fun changeIn(change: String) = s("$change in this period", "$change nel periodo")
    val charts = s("Charts", "Grafici")
    val moreCharts = s("More charts", "Altri grafici")
    val changeByMonth = s("Change month by month", "Variazione mese per mese")
    val changeNeedsMonths = s(
        "It starts next month: the app compares each month with the one before.",
        "Parte dal mese prossimo: l'app confronta ogni mese con quello prima.",
    )
    val fromSaving = s("From saving", "Dal risparmio")
    val fromTheRest = s("Investments and other", "Investimenti e altro")
    val fromTheRestHint = s(
        "Other means prices, interest and balances corrected by hand.",
        "Altro sono prezzi, interessi e saldi corretti a mano.",
    )
    fun averageChange(amount: String) = s("Average: $amount a month", "Media: $amount al mese")
    val savingPower = s("Savings rate", "Capacità di risparmio")
    val savingPowerHint = s("The part of your income you kept", "Quanta parte delle entrate hai tenuto")
    fun savedOf(saved: String, income: String) = s("$saved of $income", "$saved su $income")
    fun averageRate(percent: String) = s("Average of finished months: $percent", "Media dei mesi conclusi: $percent")
    val monthRunning = s("in progress", "in corso")
    val incomeAndSpending = s("Income and spending", "Entrate e spese")
    val savingByMonth = s("Monthly savings", "Risparmio mensile")
    fun averageSaving(amount: String) = s("Average: $amount a month", "In media $amount al mese")
    val savingNeedsIncome = s("Record your income to see how much you save each month.", "Registra le entrate per vedere quanto risparmi ogni mese.")
    fun partOfIncome(percent: Int) = s("$percent% of income", "$percent% delle entrate")
    val investments = s("Investments", "Investimenti")
    val noCost = s("Add the average cost to see the gain", "Aggiungi il prezzo di carico per vedere il guadagno")
    fun withoutCost(n: Int) = s("Not counting $n without an average cost", if (n == 1) "Escluso 1 strumento senza prezzo di carico" else "Esclusi $n strumenti senza prezzo di carico")
    fun marketAt(time: String) = s("Today's market, $time", "Borsa di oggi, ore $time")
    fun clock(at: Instant) = at.toLocalDateTime(TimeZone.currentSystemDefault()).time.let {
        "${it.hour.toString().padStart(2, '0')}:${it.minute.toString().padStart(2, '0')}"
    }
    val today = s("Today", "Oggi")
    fun ofPillar(percent: String) = s("$percent of the pillar", "$percent del pilastro")
    val amongTargets = s("Weight among investments with a target", "Peso tra gli strumenti con un obiettivo")

    val inbox = s("To confirm", "Da confermare")
    fun inboxCount(count: Int) =
        if (count == 1) s("1 payment to confirm", "1 pagamento da confermare")
        else s("$count payments to confirm", "$count pagamenti da confermare")
    val inboxEmpty = s("Nothing to confirm", "Niente da confermare")
    val register = s("Log it", "Registra")
    val asIncome = s("Income", "Entrata")
    val asRefund = s("Refund", "Rimborso")
    val discard = s("Discard", "Scarta")
    fun registerAll(count: Int) = s("Log all ($count)", "Registra tutte ($count)")
    fun exclude(app: String) = s("Stop reading $app", "Non leggere più $app")
    fun excludeText(app: String) = s(
        "New payments from $app won't be detected, and those waiting here will be hidden. You can turn it back on from this screen.",
        "I nuovi pagamenti di $app non verranno rilevati e quelli in attesa qui saranno nascosti. Puoi riattivarla da questa schermata.",
    )
    val excluded = s("Apps not read", "App non lette")
    val excludedHint = s("Turn it back on to see its waiting payments", "Riattivala per rivedere i suoi pagamenti in attesa")
    val readAgain = s("Turn on", "Riattiva")
    val discarded = s("Discarded", "Scartati")
    val resume = s("Put back", "Riprendi")
    val isExpense = s("It's an expense", "È una spesa")
    val isIncome = s("It's income", "È un'entrata")
    val inboxAbout = s(
        "Payments read from your notifications and screenshots. Nothing is logged until you confirm it.",
        "Pagamenti letti dalle notifiche e dagli screenshot. Nulla si registra finché non confermi.",
    )
    val inboxAboutScreenshots = s(
        "Payments read from your screenshots. Nothing is logged until you confirm it.",
        "Pagamenti letti dagli screenshot. Nulla si registra finché non confermi.",
    )
    val appLock = s("Lock the app", "Blocca l'app")
    val appLockHint = s(
        "Asks for your fingerprint, face or phone code on opening and after a minute away",
        "Chiede impronta, volto o codice del telefono all'apertura e dopo un minuto di assenza",
    )
    val appLockMissing = s("First set a screen lock in your phone's settings", "Prima imposta un blocco schermo nelle impostazioni del telefono")
    val appLocked = s("Tasmoney is locked", "Tasmoney è bloccata")
    val unlock = s("Unlock", "Sblocca")
    val maybeDuplicate = s("You may have logged this already", "Forse l'hai già registrata")
    val unknownShop = s("Payment", "Pagamento")
    val paymentFound = s("Payment detected", "Pagamento rilevato")
    val incomeFound = s("Income detected", "Entrata rilevata")
    val screenshot = "Screenshot"
    val screenshotAccount = s("Account in the screenshot", "Conto dello screenshot")
    val importScreenshot = s("Import from a screenshot", "Importa da uno screenshot")
    val readingScreenshot = s("Reading the screenshot…", "Leggo lo screenshot…")
    val closeMenu = s("Close menu", "Chiudi menu")
    val nothingFound = s("I couldn't find any amount in this image", "Non ho trovato importi in questa immagine")
    fun imported(r: ImportResult) = listOfNotNull(
        s("New: ${r.added}", "Nuove: ${r.added}"),
        if (r.known > 0) s("already there: ${r.known}", "già presenti: ${r.known}") else null,
        if (r.old > 0) s("before your first period: ${r.old}", "prima del tuo primo periodo: ${r.old}") else null,
    ).joinToString(", ")
    val readNotifications = s("Read payment notifications", "Leggi le notifiche di pagamento")
    val readNotificationsHint = s(
        "When your bank notifies you of a payment, it's ready to confirm",
        "Quando la banca ti avvisa di un pagamento, lo trovi pronto da confermare",
    )
    val offerNotifications = s("Let me log your payments", "I pagamenti li segno io")
    val allow = s("Allow", "Consenti")
    val noThanks = s("No, thanks", "No, grazie")
    val theme = s("Theme", "Tema")
    fun theme(mode: ThemeMode) = when (mode) {
        ThemeMode.System -> s("Automatic", "Automatico")
        ThemeMode.Light -> s("Light", "Chiaro")
        ThemeMode.Dark -> s("Dark", "Scuro")
    }
    val look = s("Style", "Stile")
    fun look(look: Look) = when (look) {
        Look.Paper -> s("Sepia", "Seppia")
        Look.Color -> s("Colors", "A colori")
    }
    val readNotificationsText = s(
        "Android will ask for access to all notifications, because there is no narrower permission. " +
            "The app looks for an amount and a shop, ignores chats and emails, and doesn't keep the text. " +
            "Your payments stay on this phone.\n\nYou can turn it off at any time from the same screen.",
        "Android chiederà l'accesso a tutte le notifiche, perché non esiste un permesso più ristretto. " +
            "L'app cerca un importo e un negozio, ignora chat ed email e non conserva il testo. " +
            "I tuoi pagamenti restano su questo telefono.\n\nPuoi disattivarlo quando vuoi dalla stessa schermata.",
    )
    val goOn = s("Continue", "Continua")
    val knownApps = s("Apps that sent payments", "App che hanno inviato pagamenti")
    val paymentApps = s("Payment apps", "App dei pagamenti")
    fun newApps(count: Int) = if (count == 1) s("1 new app", "1 nuova app") else s("$count new apps", "$count nuove app")
    fun appsRead(on: Int, all: Int) = s("$on of $all on", "Attive: $on su $all")
    val noApps = s("None yet", "Ancora nessuna")
    val appsHint = s("Turn an app off to stop reading its payments.", "Spegni un'app per non leggere più i suoi pagamenti.")
    val noAppsHint = s(
        "When a bank or a wallet notifies you of a payment, it shows up here.",
        "Quando una banca o un wallet ti avvisa di un pagamento, lo trovi qui.",
    )

    val statement = s("Bank statement", "Estratto conto")
    val importStatement = s("Read a bank statement", "Leggi l'estratto conto")
    val importStatementHint = s(
        "The CSV or .xlsx list of payments from your bank: I'll find the ones missing here",
        "I movimenti della banca in CSV o .xlsx: trovo quelli che qui mancano",
    )
    val missingExpenses = s("Something missing?", "Manca qualcosa?")
    val statementUnreadable = s(
        "I can't read this file. Download it from your bank as CSV or Excel (.xlsx). Open an old .xls and save it as .xlsx.",
        "Non so leggere questo file. Scaricalo dalla banca in CSV o Excel (.xlsx). Un vecchio .xls va aperto e salvato come .xlsx.",
    )
    val statementEmpty = s(
        "I found no payments in this file: it needs a column with the date and one with the amount",
        "Non ho trovato movimenti in questo file: servono una colonna con la data e una con l'importo",
    )
    fun statementRead(count: Int, from: LocalDate, to: LocalDate) =
        s("Read: $count, from ${full(from)} to ${full(to)}. The file is not kept.", "Letti: $count, dal ${full(from)} al ${full(to)}. Il file non viene conservato.")
    fun statementMissing(count: Int) = when (count) {
        0 -> s("Nothing is missing", "Non manca niente")
        1 -> s("1 is missing", "Ne manca 1")
        else -> s("$count are missing", "Ne mancano $count")
    }
    fun statementSpent(count: Int, amount: String) = s("Expenses: $count, $amount", "Spese: $count, $amount")
    fun statementReceived(count: Int, amount: String) = s("Income: $count, $amount", "Entrate: $count, $amount")
    fun statementKnown(count: Int) = s("Already in the app: $count", "Già nell'app: $count")
    fun statementOld(count: Int) = s("Outside your periods, skipped: $count", "Fuori dai tuoi periodi, saltati: $count")
    fun statementSkipped(count: Int) = s("Cancelled or in another currency, skipped: $count", "Annullati o in un'altra valuta, saltati: $count")
    fun andMore(count: Int) = s("And $count more", "E altri $count")
    val swapSigns = s("Swap income and expenses", "Scambia entrate e spese")
    val statementNext = s(
        "They go in the envelope with the payments to confirm: nothing is logged on its own.",
        "Finiscono nella busta dei pagamenti da confermare: nulla si registra da solo.",
    )
    fun toEnvelope(count: Int) = s("Put in the envelope ($count)", "Metti nella busta ($count)")
    fun statementDone(count: Int) = if (count == 1) s("1 payment to confirm", "1 pagamento da confermare") else s("$count payments to confirm", "$count pagamenti da confermare")
    val checkBalance = s("Check the balance", "Controlla il saldo")
    val checkBalanceHint = s(
        "Write the balance you see in your bank's app: I'll tell you if something is missing.",
        "Scrivi il saldo che vedi nell'app della banca: ti dico se manca qualcosa.",
    )
    val balanceInBank = s("Balance at the bank", "Saldo in banca")
    fun balanceInApp(amount: String) = s("In the app: $amount", "Nell'app: $amount")
    fun balanceWaiting(count: Int) = if (count == 1) s(
        "There is 1 payment to confirm: look at it first.", "C'è 1 pagamento da confermare: guardalo prima.",
    ) else s("There are $count payments to confirm: look at them first.", "Ci sono $count pagamenti da confermare: guardali prima.")
    val balanceRight = s("It all adds up!", "Torna tutto!")
    fun missingSpent(amount: String) = s("$amount of expenses are missing", "Mancano $amount di spese")
    fun missingReceived(amount: String) = s("There is $amount more than expected", "Ci sono $amount in più del previsto")
    val findInStatement = s("Find it in a bank statement", "Cercale nell'estratto conto")
    val logAsExpense = s("Log it as an expense", "Registra come spesa")
    val logAsIncome = s("Log it as income", "Registra come entrata")
    val onlyCorrect = s("Just correct the balance", "Correggi solo il saldo")

    val guide = s("Guide", "Guida")
    val guideHint = s("How Tasmoney works, step by step", "Come funziona Tasmoney, passo passo")
    val skip = s("Skip", "Salta")
    val close = s("Close", "Chiudi")
    val next = s("Next", "Avanti")
    val done = s("Done", "Fatto")
    fun guideStep(page: Int, of: Int) = s("Step $page of $of", "Passo $page di $of")
    val example = s("Try it: these amounts are made up", "Prova: questi importi sono inventati")
    val startAgain = s("Start again", "Ricomincia")
    val guideHello = s("Hi, I'm Tas!", "Ciao, sono Tas!")
    val guideHelloPlain = s("Welcome to Tasmoney", "Benvenuto in Tasmoney")
    val guideHelloText = s(
        "I'll show you Tasmoney in a minute. You can touch everything: nothing you do here is saved, except the switches.",
        "Ti mostro Tasmoney in un minuto. Puoi toccare tutto: qui non si salva niente, tranne gli interruttori.",
    )
    val guidePoke = s("Tap me!", "Toccami!")
    val guideBudget = s("How much is left until payday", "Quanto ti resta fino allo stipendio")
    val guideBudgetText = s(
        "Tell me your budget and when you get paid. For every expense I work out what is left and how much you can spend a day.",
        "Dimmi il budget e quando arriva lo stipendio. A ogni spesa calcolo quanto resta e quanto puoi spendere al giorno.",
    )
    val guideCoffee = s("Coffee", "Caffè")
    val guideGroceries = s("Groceries", "Spesa")
    val guidePhone = s("Phone", "Telefono")
    val guidePlan = s("What is 50/30/20 for?", "50/30/20: a cosa serve?")
    val guidePlanText = s(
        "It's a simple way to split your pay: half for needs, 30% for wants, 20% to set aside. Pick a salary:",
        "È un modo semplice per dividere lo stipendio: metà per le necessità, il 30% per gli sfizi, il 20% da mettere da parte. Scegli uno stipendio:",
    )
    val guideSavingsHint = s("Emergency fund, investments", "Fondo emergenze, investimenti")
    val letsGo = s("Let's go", "Iniziamo")
    val guidePlanWhy = s(
        "It shows whether rent and bills weigh too much, and how much you could save. It's only an idea: it blocks no expense and " +
            "doesn't change what you have left. You can change the percentages, or turn it off now or later in Settings.",
        "Ti fa capire se affitto e bollette pesano troppo e quanto potresti risparmiare. È solo un'idea: non blocca le spese e non " +
            "cambia quanto ti resta. Puoi cambiare le percentuali, o spegnerlo adesso o più avanti nelle Impostazioni.",
    )
    val guidePayments = s("Payments almost log themselves", "I pagamenti quasi si segnano da soli")
    val guidePaymentsText = s(
        "When your bank or wallet notifies you of a payment, I put it in the envelope at the top left. You decide: nothing is logged until you confirm.",
        "Quando la banca o il wallet ti avvisa di un pagamento, lo metto nella busta in alto a sinistra. Decidi tu: nulla si registra finché non confermi.",
    )
    val guideScreenshotsText = s(
        "Take a screenshot of your bank's list of payments and open it from the + Expense button: I put them in the envelope at the top left. " +
            "Nothing is logged until you confirm.",
        "Fai uno screenshot dei movimenti della banca e aprilo dal pulsante + Spesa: li metto nella busta in alto a sinistra. " +
            "Nulla si registra finché non confermi.",
    )
    val guideNoNotice = s(
        "No notification? Use + Expense: type it in, or open a screenshot of your bank's list of payments.",
        "Non è arrivata la notifica? Usa + Spesa: scrivila tu, o apri uno screenshot dei movimenti della banca.",
    )
    val guideShop = s("Corner Café", "Bar all'angolo")
    val guideLogged = s("Logged among your expenses", "Registrata tra le spese")
    val guideDiscarded = s("Discarded. You can always get it back", "Scartata. Puoi sempre riprenderla")
    val guideReading = s("Reading is on", "La lettura è attiva")
    val guideAccounts = s("Accounts and net worth", "Conti e patrimonio")
    val guideAccountsText = s(
        "Add your accounts, savings and investments. Moving money between them is a transfer, not an expense: the total stays the same.",
        "Aggiungi conti, risparmi e investimenti. Spostare soldi dall'uno all'altro è un giroconto, non una spesa: il totale non cambia.",
    )
    val guideCurrent = s("Current account", "Conto corrente")
    val guideSavings = s("Savings", "Risparmi")
    val guideTotal = s("Net worth", "Patrimonio")
    fun guideMove(amount: String) = s("Move $amount to savings", "Sposta $amount nei risparmi")
    val guideMissing = s("And if something slips through?", "E se qualcosa sfugge?")
    val guideMissingText = s(
        "Banks don't always notify you. Every now and then, open an account: with the balance I know if something is missing, with the bank statement I find out what.",
        "Non sempre la banca avvisa. Ogni tanto apri un conto: con il saldo capisco se manca qualcosa, con l'estratto conto trovo che cosa.",
    )
    val guideInApp = s("Balance in the app", "Saldo nell'app")
    val guideFound = s("Found: it goes in the envelope", "Trovata: finisce nella busta")
    val guideGym = s("Gym", "Palestra")
    val guideStatementHow = s(
        "Download the bank statement from your bank as CSV or Excel (.xlsx). It's read on the phone and not kept.",
        "L'estratto conto si scarica dalla banca in CSV o Excel (.xlsx). Si legge sul telefono e non si conserva.",
    )
    val guidePrivacy = s("Yours alone", "Solo per i tuoi occhi")
    val guidePrivacyText = s(
        "Your data stays on this phone. The eye at the top hides the amounts when someone is close by: try it.",
        "I tuoi dati restano su questo telefono. L'occhio in alto nasconde gli importi quando hai qualcuno vicino: provalo.",
    )
    val guideEnd = s(
        "No one keeps a copy for you: save a backup now and then from Settings. You'll find this guide there too.",
        "Nessuno ne tiene una copia al posto tuo: ogni tanto salva un backup dalle Impostazioni. Lì ritrovi anche questa guida.",
    )

    fun kind(kind: Kind) = when (kind) {
        Kind.Groceries -> s("Groceries", "Alimentari")
        Kind.Home -> s("Home", "Casa")
        Kind.Phone -> s("Phone and internet", "Telefono e internet")
        Kind.Transport -> s("Transport", "Trasporti")
        Kind.Health -> s("Health", "Salute")
        Kind.EatingOut -> s("Eating out", "Bar e ristoranti")
        Kind.Subscriptions -> s("Subscriptions", "Abbonamenti")
        Kind.Fun -> s("Free time", "Tempo libero")
        Kind.Shopping -> "Shopping"
    }

    /** Proposte da subito, anche senza averle mai usate. */
    val readyCategories = Kind.entries.map(::kind) + listOf(
        s("Travel", "Viaggi"), s("Gifts", "Regali"), s("Personal care", "Cura personale"),
        s("Education", "Istruzione"), s("Pets", "Animali"), s("Taxes", "Tasse"),
    )
    fun moreCategories(count: Int) = s("More ($count)", "Altre ($count)")
    val fewerCategories = s("Show fewer", "Mostra meno")

    val expense = s("Expense", "Spesa")
    val addExpense = s("Add expense", "Aggiungi spesa")
    val newExpense = s("New expense", "Nuova spesa")
    val editExpense = s("Edit expense", "Modifica spesa")
    val amount = s("Amount", "Importo")
    val note = s("Note", "Nota")
    val category = s("Category (optional)", "Categoria (facoltativa)")
    val date = s("Date", "Data")
    val refund = s("It's a refund", "È un rimborso")

    val accounts = s("Accounts", "Conti")
    val account = s("Account", "Conto")
    val accountsTotal = s("Total in your accounts", "Totale nei conti")
    val accountsEmpty = s(
        "Add the accounts you use and their balance right now. Expenses, income and transfers will keep them up to date.",
        "Aggiungi i conti che usi con il saldo di adesso. Spese, entrate e giroconti li terranno aggiornati.",
    )
    val newAccount = s("New account", "Nuovo conto")
    val editAccount = s("Edit account", "Modifica conto")
    val balance = s("Balance right now", "Saldo di adesso")
    val deposit = s("Savings account", "Conto deposito")
    val yearlyRate = s("Gross yearly rate (optional)", "Rendimento annuo lordo (facoltativo)")
    val interestTax = s("Tax on interest", "Tasse sugli interessi")
    /** In Italia gli interessi dei conti deposito sono tassati al 26%. */
    val usualInterestTax = s("", "26")
    val yearlyRateHint = s(
        "Interest is added every day, after tax. It's an estimate: your bank may round differently.",
        "Gli interessi si aggiungono ogni giorno, tolte le tasse. È una stima: la banca può arrotondare in modo diverso.",
    )
    fun yearly(rate: String) = s("$rate a year", "$rate annuo")
    fun perDayNet(amount: String) = s("about $amount a day", "circa $amount al giorno")
    fun earnedSince(amount: String, date: LocalDate) = s("Interest since ${full(date)}: $amount", "Interessi dal ${full(date)}: $amount")
    val balanceHint = s(
        "Expenses you already logged are included in this balance and won't be subtracted again.",
        "Le spese già registrate sono comprese in questo saldo: non verranno sottratte di nuovo.",
    )
    val negativeBalance = s("The balance is negative", "Il saldo è negativo")
    val deleteAccountHint = s(
        "Deleting an account keeps its expenses and income, but removes its transfers.",
        "Se elimini il conto, spese ed entrate restano; i suoi giroconti spariscono.",
    )
    val emptyAccount = s("Nothing here yet", "Ancora nessun movimento")
    val income = s("Income", "Entrata")
    val newIncome = s("New income", "Nuova entrata")
    val editIncome = s("Edit income", "Modifica entrata")
    val incomeHint = s("Salary, for example", "Per esempio lo stipendio")
    val transfer = s("Transfer", "Giroconto")
    val transferFromHere = s("Transfer to another account", "Giroconto su un altro conto")
    val newTransfer = s("New transfer", "Nuovo giroconto")
    val editTransfer = s("Edit transfer", "Modifica giroconto")
    val transferHint = s(
        "Moves money between your accounts. It never counts as an expense.",
        "Sposta soldi tra i tuoi conti. Non conta mai come spesa.",
    )
    val from = s("From", "Da")
    val to = s("To", "A")
    val incomeAndTransfers = s("Income and transfers", "Entrate e giroconti")
    val salary = s("How much did you get?", "Quanto hai ricevuto?")
    val salaryNote = s("Salary", "Stipendio")
    val months = s("Months", "Mesi")
    val periods = s("Periods", "Periodi")
    val monthIncome = s("Income", "Entrate")
    val monthSpent = s("Expenses", "Spese")
    val monthSaved = s("Saved", "Risparmio")
    fun savingRate(percent: Int) = s("$percent% of income", "$percent% delle entrate")
    val emptyMonths = s("Your months will show up here", "Qui troverai i tuoi mesi")

    val worth = s("Net worth", "Patrimonio")
    val worthTotal = s("Your net worth", "Il tuo patrimonio")
    val liquidity = s("Cash", "Liquidità")
    val liquidityHint = s("The accounts not assigned to a pillar", "I conti non assegnati a un pilastro")
    val suggestedPillars = listOf(
        s("Emergency fund", "Fondo emergenza"), s("Medium term", "Medio termine"), s("Long term", "Lungo termine"),
    )
    val worthEmpty = s(
        "Pillars split your savings by purpose. Cash comes from your accounts; the others are up to you.",
        "I pilastri dividono i risparmi per scopo. La liquidità viene dai tuoi conti, gli altri li scegli tu.",
    )
    val useSuggested = s("Start with 3 suggested pillars", "Parti da 3 pilastri suggeriti")
    val pillar = s("Pillar", "Pilastro")
    val newPillar = s("New pillar", "Nuovo pilastro")
    val editPillar = s("Edit pillar", "Modifica pilastro")
    val goal = s("Goal (optional)", "Traguardo (facoltativo)")
    fun goalProgress(percent: String, goal: String) = s("$percent of $goal", "$percent di $goal")
    val goalReached = s("Goal reached", "Traguardo raggiunto")
    val emptyPillar = s("No investments or accounts", "Nessuno strumento o conto")
    val holding = s("Investment", "Strumento")
    val newHolding = s("New investment", "Nuovo strumento")
    val editHolding = s("Edit investment", "Modifica strumento")
    val holdingHint = s("ETF, stock, bond, fund…", "ETF, azione, obbligazione, fondo…")
    val valueOnly = s("I only know the total value", "Conosco solo il valore totale")
    val valueOnlyHint = s("For a pension fund, for example", "Per esempio per fondi pensione")
    val quantity = s("Units owned", "Quote possedute")
    val averageCost = s("Average cost per unit (optional)", "Prezzo medio di carico (facoltativo)")
    val unitPrice = s("Price per unit now", "Prezzo attuale di una quota")
    val totalPaid = s("Total paid in (optional)", "Totale versato (facoltativo)")
    val totalValue = s("Total value now", "Valore totale di adesso")
    val target = s("Target weight in the pillar, % (optional)", "Peso voluto nel pilastro, % (facoltativo)")
    val holdingNowHint = s(
        "Enter what you own now. Use Buy and Sell for what comes next: accounts will follow.",
        "Indica quello che possiedi adesso. Per ciò che viene dopo usa Compra e Vendi: i conti si aggiornano da soli.",
    )
    val boughtNow = s("I paid for it from an account", "L'ho pagato da un conto")
    val boughtNowHint = s(
        "The total paid leaves that account. It never counts as an expense.",
        "Il totale pagato viene tolto da quel conto. Non conta mai come spesa.",
    )
    val noHistoryHint = s(
        "Deleting it also removes its trades. Account balances don't change.",
        "Se lo elimini spariscono anche le sue operazioni. I saldi dei conti non cambiano.",
    )
    val buy = s("Buy", "Compra")
    val sell = s("Sell", "Vendi")
    val editTrade = s("Edit trade", "Modifica operazione")
    val tradeUnits = s("Units", "Quote")
    val paidTotal = s("Total paid, fees included", "Totale pagato, commissioni comprese")
    val receivedTotal = s("Total received, net of fees", "Totale ricevuto, tolte le commissioni")
    val tradeHint = s(
        "It moves money between an account and an investment: it's not an expense or income.",
        "Sposta soldi tra un conto e uno strumento: non conta come spesa né come entrata.",
    )
    fun units(quantity: String) = if (quantity == "1") s("1 unit", "1 quota") else s("$quantity units", "$quantity quote")
    val updatePrices = s("Update prices", "Aggiorna prezzi")
    val pricesHint = s(
        "For investments that don't update by themselves. Once a month is enough.",
        "Per gli strumenti che non si aggiornano da soli. Basta una volta al mese.",
    )
    val searchInstrument = s("Search by name or ISIN (optional)", "Cerca per nome o ISIN (facoltativo)")
    val searchInstrumentHint = s("Listed in Milan? The price will update by itself.", "È quotato a Milano? Il prezzo si aggiornerà da solo.")
    val noInstrument = s("Not found. Try the ISIN, or enter the price yourself.", "Non trovato. Prova con l'ISIN, o scrivi tu il prezzo.")
    val unknownIsin = s("Not in my list. What is it?", "Non è nel mio elenco. Che cos'è?")
    fun instrumentKind(kind: InstrumentKind) = when (kind) {
        InstrumentKind.Etf -> s("ETF or fund", "ETF o fondo")
        InstrumentKind.Stock -> s("Stock", "Azione")
        InstrumentKind.Bond -> s("Bond", "Obbligazione")
    }
    val unlink = s("Unlink", "Scollega")
    val nominal = s("Nominal value owned", "Valore nominale posseduto")
    fun ofNominal(amount: String) = s("$amount nominal", "$amount nominali")
    val priceFromExchange = s("The price comes from the Milan exchange.", "Il prezzo arriva dalla Borsa di Milano.")
    fun exchangePrice(date: LocalDate) = s("Milan exchange price, ${full(date)}", "Prezzo della Borsa di Milano, ${full(date)}")
    fun exchangePrices(date: LocalDate) = s("Market on ${short(date)}", "Borsa del ${short(date)}")
    val waitingQuote = s("Waiting for the market price", "In attesa del prezzo di borsa")
    fun changeSince(change: String, date: LocalDate) = s("$change since ${short(date)}", "$change dal ${short(date)}")
    val priceOverTime = s("Price", "Prezzo nel tempo")
    val typePrices = s("Enter the other prices", "Scrivi gli altri prezzi")
    val updateNow = s("Update prices now", "Aggiorna ora i prezzi")
    val updatingQuotes = s("Updating…", "Aggiornamento…")
    val quotesDone = s("Prices updated.", "Prezzi aggiornati.")
    val quotesFailed = s("Prices not available. Try again later.", "Prezzi non disponibili. Riprova più tardi.")
    val quotesNeedWifi = s("No Wi-Fi. You can allow mobile data in Settings.", "Wi-Fi assente. Puoi permettere la rete mobile dalle Impostazioni.")
    val autoQuotes = s("Automatic market prices", "Prezzi di borsa automatici")
    val autoQuotesHint = s(
        "ETFs, stocks and bonds listed in Milan. Files are read on the fly and never stored.",
        "ETF, azioni e obbligazioni quotati a Milano. I file si leggono al volo e non occupano memoria.",
    )
    val onlyWifi = s("Only on Wi-Fi", "Solo con il Wi-Fi")
    val onlyWifiHint = s(
        "Off: also on mobile data. Up to about 14 MB a day, plus 4 MB for each hour spent on Net worth. With ETFs only, about a quarter.",
        "Se è spento usa anche la rete mobile. Al massimo circa 14 MB al giorno, più 4 MB per ogni ora passata in Patrimonio. Con i soli ETF, circa un quarto.",
    )
    fun pricedOn(date: LocalDate) = s("Updated ${full(date)}", "Aggiornato il ${full(date)}")
    val value = s("Value", "Valore")
    val invested = s("Paid in", "Versato")
    val gain = s("Gain", "Guadagno")
    val loss = s("Loss", "Perdita")
    val weight = s("Weight", "Peso")
    val trades = s("Trades", "Operazioni")
    fun weightOf(actual: String, target: String) = s("$actual, target $target", "$actual, obiettivo $target")
    fun weightStatus(status: Weight.Status) = when (status) {
        Weight.Status.Above -> s("Above target", "Sopra l'obiettivo")
        Weight.Status.Below -> s("Below target", "Sotto l'obiettivo")
        Weight.Status.OnTarget -> s("On target", "In linea con l'obiettivo")
    }
    fun toTarget(amount: String, below: Boolean) =
        if (below) s("$amount short of the target", "Mancano $amount all'obiettivo")
        else s("$amount above the target", "$amount oltre l'obiettivo")
    fun targetsSum(percent: String) = s("Targets add up to $percent, not 100%", "Gli obiettivi sommano $percent, non 100%")
    val worthHistory = s("Month by month", "Mese per mese")
    val worthHistoryHint = s(
        "Each month keeps its value from the last time you opened the app.",
        "Ogni mese conserva il valore dell'ultima volta che hai aperto l'app.",
    )
    fun sinceLastMonth(amount: String) = s("$amount since last month", "$amount dal mese scorso")

    val bills = s("Bills", "Spese fisse")
    val billsHint = s("Rent, subscriptions… set aside right away", "Affitto, abbonamenti… messi subito da parte")
    val billsAllPaid = s("All paid", "Tutte pagate")
    fun billsDue(amount: String) = s("$amount still to pay", "$amount ancora da pagare")
    val billsEmpty = s(
        "Add what you pay every period. It is set aside until you mark it as paid, so the daily amount is real.",
        "Aggiungi quello che paghi in ogni periodo. Resta da parte finché non lo segni come pagato, così la cifra al giorno è vera.",
    )
    val newBill = s("New bill", "Nuova spesa fissa")
    val editBill = s("Edit bill", "Modifica spesa fissa")
    val billName = s("Name", "Nome")
    val pay = s("Mark paid", "Segna pagata")
    val paid = s("Paid", "Pagata")

    val canIAfford = s("Can I afford it?", "Posso permettermelo?")
    val price = s("Price", "Prezzo")
    fun dailyChange(before: String, after: String) =
        s("Per day: from $before to $after", "Al giorno: da $before a $after")
    val affordYes = s("Yes, comfortably.", "Sì, senza problemi.")
    val affordTight = s("Yes, but the days after will be tight.", "Sì, ma poi starai stretto.")
    val affordNo = s("Not before payday.", "Non prima dello stipendio.")
    fun shortBy(amount: String) = s("You'd be $amount short.", "Ti mancherebbero $amount.")
    val logIt = s("Add as expense", "Registra come spesa")

    val mascot = s("Mascot", "Mascotte")
    val mascotHint = s("The Tasmanian devil who follows your budget", "Il diavolo della Tasmania che segue il tuo budget")
    val currency = s("Currency", "Valuta")
    val currencyNote = s("Existing amounts are not converted.", "Gli importi già inseriti non vengono convertiti.")
    val addWidget = s("Add the widget", "Aggiungi il widget")
    val addWidgetHint = s("What's left, on your home screen", "Quanto resta, sulla schermata Home")
    val exportCsv = s("Export to CSV", "Esporta in CSV")
    val exportCsvHint = s("Your expenses, for any spreadsheet", "Le spese, per LibreOffice o Excel")
    val saveBackup = s("Save a backup", "Salva un backup")
    val saveBackupHint = s("All your data in a JSON file", "Tutti i dati in un file JSON")
    val restoreBackup = s("Restore a backup", "Ripristina un backup")
    val restoreBackupHint = s("Replaces the data in the app", "Sostituisce i dati presenti nell'app")
    val importSheet = s("Import a spreadsheet", "Importa un foglio di calcolo")
    val importSheetHint = s(
        "An .xlsx file with expenses, accounts or investments", "Un file .xlsx con spese, conti o investimenti",
    )
    val sheetTitle = s("Import this spreadsheet?", "Importare questo foglio?")
    fun sheetText(r: SheetResult) = listOfNotNull(
        if (r.expenses > 0) s("Expenses: ${r.expenses}", "Spese: ${r.expenses}") else null,
        if (r.incomes > 0) s("Income: ${r.incomes}", "Entrate: ${r.incomes}") else null,
        if (r.accounts > 0) s("Accounts: ${r.accounts}", "Conti: ${r.accounts}") else null,
        if (r.holdings > 0) s("Investments: ${r.holdings}", "Strumenti: ${r.holdings}") else null,
        if (r.months > 0) s("Months of net worth: ${r.months}", "Mesi di patrimonio: ${r.months}") else null,
        if (r.known > 0) s("Already in the app, skipped: ${r.known}", "Già presenti, saltati: ${r.known}") else null,
    ).joinToString("\n") + s(
        "\n\nThey will be added to your data, which stays as it is. You can undo the import from the settings.",
        "\n\nSi aggiungono ai tuoi dati, che restano come sono. Puoi annullare l'importazione dalle impostazioni.",
    )
    val importAction = s("Import", "Importa")
    val sheetEmpty = s("I found no tables I can read in this file", "Non ho trovato tabelle che so leggere in questo file")
    val sheetKnown = s("Everything in this file is already in the app", "Tutto ciò che c'è in questo file è già nell'app")
    fun sheetDone(expenses: Int) = s("Import done: $expenses expenses", "Importazione fatta: $expenses spese")
    val undoImport = s("Undo the import", "Annulla l'importazione")
    val undoImportHint = s("Back to how things were before", "Torna a com'era prima")
    val undoImportText = s(
        "Imported data will be removed, and so will anything you added or changed after the import.",
        "I dati importati verranno tolti, e con loro tutto ciò che hai aggiunto o cambiato dopo l'importazione.",
    )
    val undone = s("Import undone", "Importazione annullata")
    val privacy = s(
        "Your data stays on this phone. The internet is only used to download market prices, the same file for everyone.\n\nPrices: © Euronext N.V., delayed. Names: ESMA, FIRDS register.",
        "I tuoi dati restano su questo telefono. Internet serve solo a scaricare i prezzi di borsa, con un file uguale per tutti.\n\nPrezzi: © Euronext N.V., ritardati. Nomi: ESMA, registro FIRDS.",
    )
    val credits = s(
        "Tasmoney © 2026 T4gema. Free software under the GPL-3.0 license, without any warranty.",
        "Tasmoney © 2026 T4gema. Software libero con licenza GPL-3.0, senza alcuna garanzia.",
    )
    val sourceCode = s("Source code and credits", "Codice sorgente e crediti")
    val restoreTitle = s("Restore this backup?", "Ripristinare il backup?")
    fun restoreText(periods: Int, expenses: Int) = s(
        "Periods: $periods. Expenses: $expenses. It will replace everything in the app now.",
        "Periodi: $periods. Spese: $expenses. Sostituirà tutti i dati presenti ora nell'app.",
    )
    val replace = s("Replace", "Sostituisci")
    val restored = s("Backup restored", "Backup ripristinato")
    val csvDone = s("CSV exported", "CSV esportato")
    val backupDone = s("Backup saved", "Backup salvato")
    val writeFailed = s("Couldn't write the file", "Non riesco a scrivere il file")
    val readFailed = s("Couldn't read the file", "Non riesco a leggere il file")
    val csvHeader = listOf(
        s("date", "data"), s("amount", "importo"), s("note", "nota"), s("category", "categoria"),
        s("period_start", "inizio_periodo"), s("account", "conto"),
    )

    fun problem(p: Problem) = when (p) {
        Problem.AmountInvalid -> s("Enter a valid amount", "Scrivi un importo valido")
        Problem.AmountZero -> s("The amount can't be zero", "L'importo non può essere zero")
        Problem.BudgetNegative -> s("The budget can't be negative", "Il budget non può essere negativo")
        Problem.StartInFuture -> s("A period can't start in the future", "Il periodo non può iniziare nel futuro")
        Problem.PaydayBeforeStart ->
            s("The next payday must be after the start", "Il prossimo stipendio deve essere dopo l'inizio del periodo")
        Problem.StartNotAfterPrevious ->
            s("It must start after the previous period", "Deve iniziare dopo il periodo precedente")
        Problem.NoOpenPeriod -> s("Create a period first", "Prima crea un periodo")
        Problem.ExpensesBeforeStart ->
            s("There are expenses before the new start date", "Ci sono spese prima della nuova data di inizio")
        Problem.NoPeriodForDate -> s("No period includes this date", "Nessun periodo contiene questa data")
        Problem.NameMissing -> s("Give it a name", "Scrivi un nome")
        Problem.AmountNotPositive -> s("The amount must be above zero", "L'importo deve essere maggiore di zero")
        Problem.BillAlreadyPaid -> s("Already paid in this period", "Già pagata in questo periodo")
        Problem.AccountMissing -> s("Choose both accounts", "Scegli entrambi i conti")
        Problem.SameAccount -> s("Choose two different accounts", "Scegli due conti diversi")
        Problem.PillarMissing -> s("Choose a pillar", "Scegli un pilastro")
        Problem.PillarNotEmpty ->
            s("Move or delete its investments first", "Prima sposta o elimina i suoi strumenti")
        Problem.IsinInvalid -> s("That ISIN is not valid", "Questo ISIN non è valido")
        Problem.RateInvalid -> s("Rate and tax must be between 0 and 100", "Rendimento e tasse devono essere tra 0 e 100")
        Problem.TargetInvalid -> s("The target must be between 0 and 100", "L'obiettivo deve essere tra 0 e 100")
        Problem.QuantityInvalid -> s("Enter a valid number of units", "Scrivi un numero di quote valido")
        Problem.NotEnoughOwned -> s("You would sell more than you own", "Venderesti più di quanto possiedi")
        Problem.PlanInvalid -> s("Needs and wants can't exceed 100%", "Necessità e sfizi non possono superare il 100%")
        Problem.BackupUnreadable -> s("This file is not a backup of this app", "Il file non è un backup di questa app")
        Problem.BackupVersion ->
            s("This backup comes from a newer version of the app", "Il backup viene da una versione più recente dell'app")
        Problem.BackupInconsistent -> s("The backup contains inconsistent data", "Il backup contiene dati non coerenti")
    }

    private val monthNames = s(
        "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec", "gen feb mar apr mag giu lug ago set ott nov dic",
    ).split(" ")

    // Giorno, mese in lettere: leggibile ovunque, senza l'ambiguità di 03/04.
    fun short(d: LocalDate) = "${d.day} ${monthNames[d.month.number - 1]}"
    fun monthShort(month: Int) = monthNames[month - 1]
    fun month(year: Int, month: Int) = "${monthNames[month - 1]} $year"
    fun full(d: LocalDate) = "${short(d)} ${d.year}"
    fun relative(d: LocalDate, today: LocalDate) = when (d.daysUntil(today)) {
        0 -> s("Today", "Oggi")
        1 -> s("Yesterday", "Ieri")
        else -> if (d.year == today.year) short(d) else full(d)
    }
    fun period(p: Period) =
        p.end_date?.let { "${short(p.start_date)} – ${full(it)}" } ?: s("From ", "Dal ") + full(p.start_date)

    companion object {
        fun of(languageCode: String) = Strings(if (languageCode == "it") Language.Italian else Language.English)
    }
}

val LocalStrings = staticCompositionLocalOf<Strings> { error("Strings mancanti") }
val LocalMoney = staticCompositionLocalOf<MoneyFormat> { error("MoneyFormat mancante") }

internal val t: Strings @Composable @ReadOnlyComposable get() = LocalStrings.current

@Composable
@ReadOnlyComposable
internal fun money(cents: Long) = LocalMoney.current.format(cents)
