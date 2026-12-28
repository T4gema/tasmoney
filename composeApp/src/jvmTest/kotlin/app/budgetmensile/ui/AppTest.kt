package app.budgetmensile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import app.budgetmensile.BackupSnapshot
import app.budgetmensile.BackupWorthDay
import app.budgetmensile.BudgetRepository
import app.budgetmensile.Cell
import app.budgetmensile.Instrument
import app.budgetmensile.InstrumentKind
import app.budgetmensile.MoneyFormat
import app.budgetmensile.Mood
import app.budgetmensile.Quote
import app.budgetmensile.QuoteFile
import app.budgetmensile.QuoteRequest
import app.budgetmensile.QuoteWindow
import app.budgetmensile.Sheet as Table
import app.budgetmensile.addHolding
import app.budgetmensile.addPillar
import app.budgetmensile.addTrade
import app.budgetmensile.applyQuotes
import app.budgetmensile.createDatabase
import app.budgetmensile.db.BudgetDatabase
import app.budgetmensile.deleteTrade
import app.budgetmensile.detect
import app.budgetmensile.pillars
import app.budgetmensile.positions
import app.budgetmensile.quoteRequests
import app.budgetmensile.toJson
import app.budgetmensile.updatePillar
import app.budgetmensile.updatePrice
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

@OptIn(ExperimentalTestApi::class)
class AppTest {
    private val repo = BudgetRepository(
        createDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { BudgetDatabase.Schema.create(it) }),
    ).apply {
        // Come chi l'ha già in uso. L'app appena installata ha i suoi test.
        listOf("defaults" to "1", "guide" to "done", "app_lock" to "off", "quotes_wifi" to "off").forEach { (k, v) -> setAppearance(k, v) }
    }
    private var today = LocalDate(2026, 12, 16)
    private var language = "it"
    // Prima dell'apertura della borsa: nessun aggiornamento da solo.
    private var now = Instant.parse("2026-12-16T06:00:00Z")
    private var allowed = true
    private val downloads = mutableListOf<QuoteRequest>()
    private var quotes = emptyMap<String, Quote>()
    private var secure = true
    private val platform = object : Platform {
        override val strings get() = Strings.of(language)
        override val defaultCurrency = "EUR"
        override val currencies = listOf(
            CurrencyOption("EUR", "Euro"), CurrencyOption("USD", "US Dollar"), CurrencyOption("JPY", "Yen"),
        )
        override val canAddWidget = true
        override val canLock get() = secure
        override val readsNotifications get() = allowed
        override val instruments = listOf(
            Instrument("IE00B4L5Y983", "iShares Core MSCI World", InstrumentKind.Etf),
            Instrument("IT0005398406", "BTP TF 2,45% ST50 EUR", InstrumentKind.Bond),
        )
        override fun canDownload(wifiOnly: Boolean, now: Boolean) = !wifiOnly
        override suspend fun download(request: QuoteRequest, currency: String): QuoteFile {
            downloads += request
            return QuoteFile("x", quotes.filterKeys { it in request.isins })
        }
        override fun money(currency: String) = when (currency) {
            "USD" -> MoneyFormat("$", 2, '.', ',', symbolFirst = true)
            "JPY" -> MoneyFormat("¥", 0, '.', ',', symbolFirst = true)
            else -> MoneyFormat("€")
        }
        override fun onDataChanged() = Unit
    }
    private val state = BudgetState(repo, platform, { now }) { today }

    private fun fill() {
        repo.currency = "EUR"
        repo.startPeriod(LocalDate(2026, 10, 27), 120_000, today)
        repo.addExpense(125_000, LocalDate(2026, 11, 2), "Affitto e bollette", "Casa")
        repo.startPeriod(LocalDate(2026, 11, 27), 120_000, today)
        repo.addExpense(4_530, LocalDate(2026, 12, 14), "Spesa settimanale", "Cibo")
        repo.addExpense(-1_500, LocalDate(2026, 12, 15), "Reso scarpe")
        repo.addExpense(60_000, LocalDate(2026, 12, 1), "Affitto", "Casa")
        state.refresh()
    }

    private fun screen(dark: Boolean = false, block: ComposeUiTest.() -> Unit) = runDesktopComposeUiTest(412, 892) {
        setContent { BudgetTheme(dark) { App(state, FileActions()) } }
        block()
    }

    private fun ComposeUiTest.reach(text: String): androidx.compose.ui.test.SemanticsNodeInteraction {
        onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
        return onNodeWithText(text)
    }

    private fun ComposeUiTest.shot(name: String) {
        waitForIdle()
        val png = Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!
        File("build/screenshots/$name.png").apply { parentFile.mkdirs() }.writeBytes(png.bytes)
    }

    @Test fun firstPeriodAndExpense() = screen {
        onNodeWithText("Inserisci lo stipendio").performClick()
        onNodeWithText("Salva").performClick()
        onNodeWithText("Scrivi un importo valido", substring = true).assertIsDisplayed()
        onNode(hasSetTextAction() and hasText("Quanto hai ricevuto?")).performTextInput("1.250")
        onNodeWithText("625,00\u00A0€").assertIsDisplayed()
        onNodeWithText("16 gen 2027").performScrollTo().assertIsDisplayed()
        onNodeWithText("Salva").performScrollTo().performClick()
        assertNull(state.sheet)
        assertEquals(125_000, state.open?.summary?.budgetCents)

        onNodeWithContentDescription("Aggiungi spesa").performClick()
        onNodeWithText("Aggiungi spesa").performClick()
        onNode(hasSetTextAction() and hasText("Importo")).performTextInput("12,50")
        onNode(hasSetTextAction() and hasText("Nota")).performTextInput("Pane")
        onNodeWithText("Salva").performScrollTo().performClick()
        onNodeWithText("1.237,50\u00A0€").assertIsDisplayed()
        reach("Pane").assertIsDisplayed()
    }

    @Test fun editAndDeleteExpense() {
        fill()
        screen {
            reach("Reso scarpe").performClick()
            onNodeWithText("Elimina").performScrollTo().performClick()
            assertEquals(3, state.open?.expenses?.size)
            onNodeWithText("Tocca ancora per eliminare").performClick()
            assertEquals(2, state.open?.expenses?.size)
        }
    }

    @Test fun paydayCanBeChosen() {
        fill()
        screen {
            onNodeWithText("Modifica").performClick()
            onNodeWithText("Prossimo stipendio").performClick()
            onNodeWithText("23", substring = true).performClick()
            onNodeWithText("OK").performClick()
            onNodeWithText("Salva").performClick()
            assertEquals(LocalDate(2026, 12, 23), state.open?.period?.next_payday)
        }
    }

    @Test fun restoreAsksBeforeReplacing() {
        fill()
        val backup = repo.exportBackup()
        repo.deleteExpense(backup.expenses.first().id)
        state.refresh()
        screen {
            state.readBackup("non valido")
            assertNull(state.pendingRestore)
            assertNotNull(state.message)
            state.readBackup(backup.toJson())
            onNodeWithText("Sostituisci").performClick()
            assertEquals(backup, repo.exportBackup())
        }
    }

    @Test fun mascotCanBeHidden() {
        fill()
        screen {
            onNodeWithContentDescription("Diavolo della Tasmania", substring = true).assertIsDisplayed()
            onNodeWithContentDescription("Impostazioni").performClick()
            onNodeWithText("Mascotte").performClick()
            onNodeWithContentDescription("Indietro").performClick()
            onNodeWithContentDescription("Diavolo della Tasmania", substring = true).assertDoesNotExist()
        }
    }

    @Test fun billIsSetAsideThenPaid() {
        fill()
        screen {
            onNodeWithText("Spese fisse").performScrollTo().performClick()
            onNodeWithContentDescription("Nuova spesa fissa").performClick()
            onNode(hasSetTextAction() and hasText("Nome")).performTextInput("Luce")
            onNode(hasSetTextAction() and hasText("Importo")).performTextInput("69,70")
            onNodeWithText("Salva").performClick()
            assertEquals(50_000, state.open?.summary?.availableCents)
            onNodeWithText("Segna pagata").performClick()
            onNodeWithText("Pagata").assertIsDisplayed()
            assertEquals(50_000, state.open?.summary?.remainingCents)
        }
    }

    @Test fun affordAnswersAndBecomesAnExpense() {
        fill()
        screen {
            onNodeWithText("Posso permettermelo?").performClick()
            onNode(hasSetTextAction() and hasText("Prezzo")).performTextInput("600")
            onNodeWithText("Ti mancherebbero 30,30\u00A0€.").assertIsDisplayed()
            onNodeWithText("Registra come spesa").performClick()
            assertEquals(Sheet.NewExpense("600"), state.sheet)
            onNodeWithText("600").assertIsDisplayed()
        }
    }

    @Test fun categoryIsSuggestedFromTheNote() {
        fill()
        screen {
            state.sheet = Sheet.NewExpense()
            onNode(hasSetTextAction() and hasText("Importo")).performTextInput("10")
            onNode(hasSetTextAction() and hasText("Nota")).performTextInput("affitto")
            onNodeWithText("Salva").performScrollTo().performClick()
            assertEquals("Casa", state.open?.expenses?.first()?.category)
        }
    }

    @Test fun currencyWithOtherDecimalsIsNotOfferedOnceThereIsData() {
        assertEquals(3, state.selectableCurrencies().size)
        fill()
        assertEquals(listOf("EUR", "USD"), state.selectableCurrencies().map { it.code })
        state.chooseCurrency("USD")
        assertEquals("$569.70", state.money.format(state.open!!.summary.remainingCents))
    }

    @Test fun accountsFollowExpensesIncomeAndTransfers() {
        fill()
        screen {
            onNodeWithText("Conti").performClick()
            onNodeWithText("Nuovo conto").performClick()
            onNode(hasSetTextAction() and hasText("Nome")).performTextInput("Corrente")
            onNode(hasSetTextAction() and hasText("Saldo di adesso")).performTextInput("1000")
            onNodeWithText("Salva").performScrollTo().performClick()
            onNodeWithText("Nuovo conto").performClick()
            onNode(hasSetTextAction() and hasText("Nome")).performTextInput("Carta")
            onNode(hasSetTextAction() and hasText("Saldo di adesso")).performTextInput("0")
            onNodeWithText("Salva").performScrollTo().performClick()
            onNodeWithText("Entrata").performClick()
            onNode(hasSetTextAction() and hasText("Importo")).performTextInput("2000")
            onNodeWithText("Salva").performScrollTo().performClick()
            onNodeWithText("Giroconto").performClick()
            onNode(hasSetTextAction() and hasText("Importo")).performTextInput("500")
            onNodeWithText("Salva").performScrollTo().performClick()
            assertEquals(listOf(250_000L, 50_000L), state.accounts.map { it.balanceCents })
            assertEquals(1, state.movements.count { it.from_id != null })
            onAllNodesWithText("Corrente")[0].performClick()
            onNodeWithText("Corrente → Carta").assertIsDisplayed()
            onNodeWithContentDescription("Modifica conto").performClick()
            onNodeWithText("Elimina").performScrollTo().performClick()
            onNodeWithText("Tocca ancora per eliminare").performClick()
            waitForIdle()
            assertEquals(Screen.Accounts, state.screen)
            assertEquals(listOf(50_000L), state.accounts.map { it.balanceCents })
        }
    }

    @Test fun readyCategoriesComeAfterTheOnesInUse() {
        fill()
        repo.addExpense(500, today, "Vet", "animali")
        repo.addExpense(500, today, "Corda", "Arrampicata")
        state.refresh()
        assertTrue(state.categories.indexOf("Arrampicata") < state.categories.indexOf("Viaggi"))
        assertEquals(1, state.categories.count { it.equals("Animali", ignoreCase = true) })
        screen {
            state.sheet = Sheet.NewExpense()
            onNode(hasSetTextAction() and hasText("Importo")).performTextInput("90")
            onNodeWithText("Altre (", substring = true).performScrollTo().performClick()
            onNodeWithText("Viaggi").performScrollTo().performClick()
            onNodeWithText("Salva").performScrollTo().performClick()
            assertNull(state.sheet)
            assertEquals("Viaggi", state.open!!.expenses.single { it.amount_cents == 9_000L }.category)
            state.sheet = Sheet.NewBill
            onNodeWithText("Arrampicata").performScrollTo().performClick()
            onNode(hasSetTextAction() and hasText("Arrampicata")).assertExists()
        }
    }

    @Test fun lockHidesEverythingAndKeepsWhatWasBeingTyped() {
        fill()
        var asked = 0
        var succeed = false
        val files = FileActions(authenticate = { _, done -> asked++; if (succeed) done() })
        runDesktopComposeUiTest(412, 892) {
            setContent { BudgetTheme(false) { App(state, files) } }
            onNodeWithContentDescription("Impostazioni").performClick()
            onNodeWithText("Blocca l'app").performScrollTo().performClick()
            assertEquals(false, state.appLock)
            succeed = true
            onNodeWithText("Blocca l'app").performClick()
            assertTrue(state.appLock && !state.locked)
            state.back()
            state.sheet = Sheet.NewExpense()
            onNode(hasSetTextAction() and hasText("Nota")).performTextInput("Meccanico")
            state.left()
            now += 30.seconds
            state.returned()
            assertEquals(false, state.locked)
            succeed = false
            asked = 0
            state.left()
            now += 2.minutes
            state.returned()
            onNodeWithText("Tasmoney è bloccata").assertIsDisplayed()
            onNodeWithText("Home").assertDoesNotExist()
            onNodeWithText("Meccanico").assertDoesNotExist()
            assertEquals(1, asked)
            shot("56-bloccata")
            // Uscendo la richiesta si chiude: al ritorno riparte da sola.
            state.left()
            state.returned()
            waitForIdle()
            assertEquals(2, asked)
            succeed = true
            onNodeWithText("Sblocca").performClick()
            onNodeWithText("Meccanico").assertExists()
        }
        // Riaperta da capo chiede di nuovo; senza più un blocco schermo non deve chiudere fuori.
        assertEquals(true, BudgetState(repo, platform, { now }) { today }.locked)
        secure = false
        assertEquals(false, BudgetState(repo, platform, { now }) { today }.locked)
    }

    /** Tutto ciò che è scritto a schermo, campi compresi. */
    private fun ComposeUiTest.texts(): List<String> {
        waitForIdle()
        return onAllNodes(SemanticsMatcher("tutti") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { n ->
            n.config.getOrElseNullable(SemanticsProperties.Text) { null }.orEmpty().map { it.text } +
                listOfNotNull(n.config.getOrElseNullable(SemanticsProperties.EditableText) { null }?.text)
        }
    }

    @Test fun theEyeHidesEveryAmount() {
        fill()
        state.save {
            addAccount("Corrente", 777_777, today)
            addPillar("Lungo termine")
        }
        val account = state.accounts.single()
        val pillar = state.pillars.first { it.id != null }.id!!
        state.save {
            addHolding(pillar, "Fondo", 1_234_000_000, 7_770_000_000, 7_000_000_000, null, today)
            addBill("Luce", 7_777, "Casa", account.id, true)
            addIncome(277_777, today, "Bonus", account.id)
            addExpense(7_770, today, "Cena", "Cibo", account.id, false)
        }
        val money = Regex("""\d[\d.,]*\u00A0€|\d+[.,]\d\d(?!\d|%)""")
        // Alta abbastanza da comporre anche ciò che di solito si raggiunge scorrendo.
        runDesktopComposeUiTest(412, 4_000) {
            setContent { BudgetTheme(false) { App(state, FileActions()) } }
            val screens = listOf(
                Screen.Home, Screen.Accounts, Screen.Account(account.id), Screen.Worth, Screen.Holding(state.positions.single().id),
                Screen.Charts, Screen.History, Screen.Detail(state.closed.first().period.id), Screen.Bills, Screen.Expenses, Screen.Inbox,
            )
            // Prima la prova del contrario: con l'occhio aperto gli importi si vedono, quindi il controllo li trova.
            assertTrue(texts().any { money.containsMatchIn(it) })
            onNodeWithContentDescription("Nascondi gli importi").performClick()
            assertTrue(state.hideAmounts)
            onNodeWithContentDescription("zampe sugli occhi", substring = true).assertIsDisplayed()
            screens.forEach {
                state.screen = it
                assertEquals(emptyList(), texts().filter(money::containsMatchIn), "$it")
                onNodeWithContentDescription("Mostra gli importi").assertExists()
            }
            state.screen = Screen.Home
            val sheets = listOf(
                Sheet.EditPeriod, Sheet.EditBill(state.bills.single()), Sheet.EditAccount(state.accounts.single()), Sheet.Prices, Sheet.SortExpenses,
                Sheet.EditHolding(state.positions.single()), Sheet.EditExpense(state.open!!.expenses.first()), Sheet.EditMovement(state.movements.first()),
                Sheet.CheckBalance(account.id), Sheet.ReadStatement(app.budgetmensile.Statement(listOf(app.budgetmensile.Statement.Row(today, -7_770, "Cinema")))),
            )
            sheets.forEach {
                state.sheet = it
                assertEquals(emptyList(), texts().filter(money::containsMatchIn), "$it")
                state.sheet = null
                waitForIdle()
            }
        }
        // Resta così alla prossima apertura, e i dati sono sempre quelli veri.
        assertTrue(BudgetState(repo, platform, { now }) { today }.hideAmounts)
        assertEquals("1,00\u00A0€", state.money.format(100))
    }

    @Test fun typingAndSavingWorkWithHiddenAmounts() {
        fill()
        state.toggleAmounts()
        screen {
            state.sheet = Sheet.NewExpense()
            onNode(hasSetTextAction() and hasText("Importo")).performTextInput("12,50")
            assertTrue("12,50" in texts())
            onNode(hasSetTextAction() and hasText("Nota")).performTextInput("Pane")
            // La cifra nuova resta visibile anche passando a un altro campo; il resto della schermata no.
            assertTrue("12,50" in texts() && texts().any { "••••" in it })
            onAllNodesWithContentDescription("Mostra gli importi").onLast().performClick()
            assertTrue("12,50" in texts())
            onAllNodesWithContentDescription("Nascondi gli importi").onLast().performClick()
            shotSheet("occhio-foglio", "Nuova spesa")
            onNodeWithText("Salva").performScrollTo().performClick()
            val saved = state.open!!.expenses.single { it.note == "Pane" }
            assertEquals(1_250, saved.amount_cents)
            // Modificare la nota non tocca l'importo nascosto.
            state.sheet = Sheet.EditExpense(saved)
            assertTrue("12,50" !in texts() && "••••" in texts())
            onNode(hasSetTextAction() and hasText("Nota")).performTextInput("!")
            onNodeWithText("Salva").performScrollTo().performClick()
            assertEquals(1_250, state.open!!.expenses.single { it.id == saved.id }.amount_cents)
            // Toccata per correggerla, si legge e resta leggibile.
            state.sheet = Sheet.EditExpense(state.open!!.expenses.single { it.id == saved.id })
            onNode(hasSetTextAction() and hasText("Importo")).performTextReplacement("13")
            onNode(hasSetTextAction() and hasText("Nota")).performClick()
            assertTrue("13" in texts())
            state.sheet = null
            state.sheet = Sheet.NewExpense("600")
            assertTrue("600" in texts())
            state.sheet = null
            shot("occhio-home")
            state.screen = Screen.Worth
            shot("occhio-patrimonio")
        }
        screen(dark = true) { state.screen = Screen.Home; shot("occhio-scuro") }
    }

    /** I fotogrammi in cui Tas alza le zampe e, toccato, sbircia. */
    @Test fun pawsRiseAndPeek() = runDesktopComposeUiTest(300, 300) {
        var hiding by mutableStateOf(false)
        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalStrings provides Strings.of("it"), LocalMoney provides MoneyFormat("€")) {
                BudgetTheme { Mascot(Mood.Calm, Modifier.size(300.dp), hiding) }
            }
        }
        val frames = mutableListOf<Int>()
        fun frame(name: String) {
            val pixels = onRoot().captureToImage().asSkiaBitmap()
            frames += pixels.readPixels()!!.contentHashCode()
            File("build/screenshots/tas-$name.png").apply { parentFile.mkdirs() }
                .writeBytes(Image.makeFromBitmap(pixels).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        frame("0")
        hiding = true
        listOf(120L, 100L, 150L, 1_000L).forEachIndexed { i, ms -> mainClock.advanceTimeBy(ms); frame("${i + 1}") }
        // Senza il puntatore, che lascerebbe la sua ombra sull'immagine.
        onNodeWithContentDescription("zampe sugli occhi", substring = true).performSemanticsAction(SemanticsActions.OnClick)
        mainClock.advanceTimeBy(500)
        frame("5")
        mainClock.advanceTimeBy(2_000)
        frame("6")
        assertEquals(frames[4], frames[6])
        assertTrue(frames[5] != frames[4])
        hiding = false
        mainClock.advanceTimeBy(600)
        frame("7")
        assertEquals(frames[0], frames[7])
    }

    @Test fun addButtonOffersTypingOrAScreenshot() {
        fill()
        var picked = 0
        runDesktopComposeUiTest(412, 892) {
            setContent { BudgetTheme(false) { App(state, FileActions(pickScreenshot = { picked++ })) } }
            onNodeWithContentDescription("Aggiungi spesa").performClick()
            shot("57-menu-spesa")
            onNodeWithText("Importa da uno screenshot").performClick()
            assertEquals(1, picked)
            assertTrue(!state.adding && state.sheet == null)
            onNodeWithContentDescription("Aggiungi spesa").performClick()
            assertTrue(state.canGoBack)
            state.back()
            assertTrue(!state.adding && !state.canGoBack)
            onNodeWithText("Importa da uno screenshot").assertDoesNotExist()
            state.visit(Screen.Inbox)
            onNodeWithText("Importa da uno screenshot").assertDoesNotExist()
        }
    }

    @Test fun envelopeAndSettingsOpenFromEveryTabAndGoBackThere() {
        fill()
        notify("Pagamento", "Hai pagato 12,50 € presso Bar Sport")
        screen {
            state.screen = Screen.Worth
            onNodeWithContentDescription("1 pagamento da confermare").performClick()
            assertEquals(Screen.Inbox, state.screen)
            onNodeWithContentDescription("Impostazioni").performClick()
            assertEquals(Screen.Settings, state.screen)
            onNodeWithContentDescription("Indietro").performClick()
            assertEquals(Screen.Worth, state.screen)
        }
    }

    @Test fun chartsExplainWhyTheWorthChanges() {
        screen {
            state.screen = Screen.Charts
            onNodeWithText("Parte dal mese prossimo", substring = true).assertIsDisplayed()
            state.back()
            assertEquals(Screen.Worth, state.screen)
        }
    }

    @Test fun transferStartsFromAnyAccount() {
        fill()
        listOf("Uno" to 100_000L, "Due" to 50_000L, "Tre" to 0L).forEach { (name, cents) -> repo.addAccount(name, cents, today) }
        state.refresh()
        val spent = state.open!!.summary.spentCents
        state.screen = Screen.Account(state.accounts[1].id)
        screen {
            onNodeWithText("Giroconto su un altro conto").performClick()
            onAllNodesWithText("Tre")[1].performClick()
            onNode(hasSetTextAction() and hasText("Importo")).performTextInput("200")
            onNodeWithText("Salva").performScrollTo().performClick()
            assertNull(state.sheet)
        }
        assertEquals(listOf(100_000L, 30_000L, 20_000L), state.accounts.map { it.balanceCents })
        assertEquals(spent, state.open!!.summary.spentCents)
    }

    @Test fun aNewInvestmentCanBePaidFromAnAccount() {
        fill()
        listOf("Corrente", "Broker").forEach { repo.addAccount(it, 100_000, today) }
        repo.addPillar("Lungo")
        state.refresh()
        val spent = state.open!!.summary.spentCents
        screen {
            state.sheet = Sheet.NewHolding(state.pillars.last().id)
            onNode(hasSetTextAction() and hasText("Nome")).performTextInput("ETF mondo")
            onNodeWithText("L'ho pagato da un conto").performScrollTo().performClick()
            onNode(hasSetTextAction() and hasText("Quote")).performScrollTo().performTextInput("4")
            onNode(hasSetTextAction() and hasText("Totale pagato, commissioni comprese")).performScrollTo().performTextInput("402")
            onNodeWithText("Broker").performScrollTo().performClick()
            onNodeWithText("Salva").performScrollTo().performClick()
            assertNull(state.sheet)
        }
        assertEquals(listOf(100_000L, 59_800L), state.accounts.map { it.balanceCents })
        assertEquals(40_200L to 40_200L, state.positions.single().run { valueCents to investedCents })
        assertEquals(spent, state.open!!.summary.spentCents)
    }

    @Test fun worthFollowsHoldingsTradesAndPrices() {
        repo.addAccount("Corrente", 100_000, today)
        state.refresh()
        screen {
            onNodeWithText("Patrimonio").performClick()
            onNodeWithText("Parti da 3 pilastri suggeriti").performScrollTo().performClick()
            assertEquals(4, state.pillars.size)
            state.sheet = Sheet.NewHolding(state.pillars.last().id)
            onNode(hasSetTextAction() and hasText("Nome")).performTextInput("ETF mondo")
            onNode(hasSetTextAction() and hasText("Quote possedute")).performTextInput("3")
            onNode(hasSetTextAction() and hasText("Prezzo medio di carico (facoltativo)")).performTextInput("100,5")
            onNode(hasSetTextAction() and hasText("Prezzo attuale di una quota")).performScrollTo().performTextInput("120,1234")
            onNodeWithText("Salva").performScrollTo().performClick()
            assertNull(state.sheet)
            assertEquals(36_037, state.positions.single().valueCents)
            state.screen = Screen.Holding(state.positions.single().id)
            onNodeWithText("Compra").performClick()
            onNode(hasSetTextAction() and hasText("Quote")).performTextInput("1")
            onNode(hasSetTextAction() and hasText("Totale pagato, commissioni comprese")).performTextInput("121")
            onNodeWithText("Salva").performScrollTo().performClick()
            assertEquals(87_900, state.accounts.single().balanceCents)
            // Cambiare solo il nome non tocca quote e costo, anche se il costo mostrato è arrotondato.
            val before = state.positions.single()
            onNodeWithContentDescription("Modifica strumento").performClick()
            onNodeWithText("Salva").performScrollTo().performClick()
            assertEquals(before, state.positions.single())
            state.deleteFirstTrade()
            assertEquals(30_150, state.positions.single().investedCents)
            state.sheet = Sheet.Prices
            onNode(hasSetTextAction() and hasText("120,1234")).performTextReplacement("130")
            onNodeWithText("Salva").performScrollTo().performClick()
            assertEquals(39_000, state.positions.single().valueCents)
            assertEquals(139_000, state.worth.single().totalCents)
        }
    }

    private fun BudgetState.deleteFirstTrade() = assertNull(save { deleteTrade(state.trades.first()) })

    @Test fun newPeriodCanRecordTheSalary() {
        repo.addAccount("Corrente", 0, today)
        state.refresh()
        screen {
            state.sheet = Sheet.NewPeriod
            onNode(hasSetTextAction() and hasText("Quanto hai ricevuto?")).performTextInput("2000")
            onNodeWithText("Salva").performScrollTo().performClick()
            assertEquals(200_000, state.open?.summary?.budgetCents)
            assertEquals(200_000, state.accounts.single().balanceCents)
            assertEquals("Stipendio", state.movements.single().note)
        }
    }

    @Test fun aSavingsAccountInAPillarGrows() {
        state.addSuggestedPillars()
        val pillar = state.pillars[1]
        screen {
            state.screen = Screen.Worth
            onNodeWithContentDescription("Conto deposito: ${pillar.name}").performScrollTo().performClick()
            onNode(hasSetTextAction() and hasText("Nome")).performTextInput("Deposito")
            onNode(hasSetTextAction() and hasText("Saldo di adesso")).performTextInput("10000")
            onNode(hasSetTextAction() and hasText("Rendimento annuo lordo (facoltativo)")).performScrollTo().performTextInput("2,5")
            onNodeWithText("Salva").performScrollTo().performClick()
        }
        assertEquals(250L to 2_600L, state.pillars[1].accounts.single().interest?.run { rateBp to taxBp })
        today = LocalDate(2027, 12, 16)
        state.refresh()
        // 10.000 € al 2,5% lordo, cioè 1,85% netto, con gli interessi giornalieri.
        assertEquals(1_018_672, state.pillars[1].totalCents)
    }

    private fun quote(price: Long, day: Int) = Quote(price, Instant.parse("2026-12-${day}T16:35:00Z"))

    @Test fun aListedInstrumentIsFoundAndPriced() {
        repo.currency = "EUR"
        quotes = mapOf("IE00B4L5Y983" to quote(12_770_000_000, 15), "IT0005398406" to quote(68_080_000, 15))
        state.addSuggestedPillars()
        val pillar = state.pillars.last().id
        screen {
            state.sheet = Sheet.NewHolding(pillar)
            onNode(hasSetTextAction() and hasText("Cerca per nome o ISIN (facoltativo)")).performTextInput("msci wor")
            onNodeWithText("iShares Core MSCI World").performClick()
            onNodeWithText("IE00B4L5Y983").assertIsDisplayed()
            onNode(hasSetTextAction() and hasText("Quote possedute")).performScrollTo().performTextInput("10")
            onNode(hasSetTextAction() and hasText("Prezzo medio di carico (facoltativo)")).performScrollTo().performTextInput("100")
            onNodeWithText("Salva").performScrollTo().performClick()
            waitForIdle()
            assertEquals(127_700, state.positions.single().valueCents)
            // Obbligazione: nominale e prezzo in percentuale.
            state.sheet = Sheet.NewHolding(pillar)
            onNode(hasSetTextAction() and hasText("Cerca per nome o ISIN (facoltativo)")).performTextInput("IT0005398406")
            onNodeWithText("BTP TF 2,45% ST50 EUR").performClick()
            onNode(hasSetTextAction() and hasText("Valore nominale posseduto")).performScrollTo().performTextInput("10000")
            onNode(hasSetTextAction() and hasText("Prezzo medio di carico (facoltativo)")).performScrollTo().performTextInput("70")
            onNodeWithText("Salva").performScrollTo().performClick()
            waitForIdle()
            assertEquals(680_800L to 700_000L, state.positions.last().run { valueCents to investedCents })
            val before = downloads.size
            runBlocking { state.updateQuotes(now = false) }
            assertEquals(before, downloads.size)
            quotes = mapOf("IE00B4L5Y983" to quote(12_970_000_000, 16))
            runBlocking { state.updateQuotes(now = true) }
            assertEquals(2_000, state.positions.first().changeCents)
        }
        screen { state.screen = Screen.Worth; shot("44-borsa") }
        screen { state.screen = Screen.Holding(state.positions.first().id); shot("45-prezzo") }
        screen { state.screen = Screen.Holding(state.positions.last().id); shot("46-btp") }
        state.screen = Screen.Worth
        screen {
            state.sheet = Sheet.NewHolding(pillar)
            onNode(hasSetTextAction() and hasText("Cerca per nome o ISIN (facoltativo)")).performTextInput("core")
            shotSheet("47-cerca", "Nuovo strumento")
        }
        state.sheet = null
        // Solo Wi-Fi, e il Wi-Fi non c'è.
        state.enableOnlyWifi(true)
        val before = downloads.size
        runBlocking { state.updateQuotes(now = true) }
        assertEquals(before, downloads.size)
        assertEquals(state.strings.quotesNeedWifi, state.message)
    }

    @Test fun pricesAreFollowedWhileTheMarketIsOpen() {
        repo.currency = "EUR"
        repo.addPillar("Lungo termine")
        val pillar = repo.pillars("").last().id
        repo.addHolding(pillar, "ETF Mondo", 1_000_000_000, 10_000_000_000, 10_000_000_000, null, today, "IE00B4L5Y983", InstrumentKind.Etf)
        state.refresh()
        fun live(at: String): List<QuoteWindow> {
            now = Instant.parse(at)
            downloads.clear()
            runBlocking { state.updateLive() }
            return downloads.map { it.window }
        }
        assertEquals(emptyList(), live("2026-12-16T08:00:00Z")) // le 9 a Milano: nessun prezzo ancora pubblicato
        // Non scambiato di recente: si cerca nel file del giorno, ma non a ogni giro.
        assertEquals(listOf(QuoteWindow.Latest, QuoteWindow.Today), live("2026-12-16T10:00:00Z"))
        assertEquals(listOf(QuoteWindow.Latest), live("2026-12-16T10:05:00Z"))
        quotes = mapOf("IE00B4L5Y983" to Quote(12_770_000_000, Instant.parse("2026-12-16T10:00:00Z")))
        assertEquals(listOf(QuoteWindow.Latest), live("2026-12-16T10:10:00Z"))
        assertEquals(27_700L, state.positions.single().gainCents)
        assertEquals(emptyList(), live("2026-12-16T19:00:00Z")) // chiusa, e il prezzo di oggi c'è già
        assertEquals(emptyList(), live("2026-12-19T10:00:00Z")) // sabato
    }

    @Test fun worthCharts() {
        repo.currency = "EUR"
        repo.addPillar("Lungo termine")
        repo.addAccount("Conto", 1_000_000, LocalDate(2026, 1, 1))
        val account = repo.accounts().single().id
        listOf(200_000 to 150_000, 200_000 to 215_000, 210_000 to 140_000, 200_000 to 120_000).forEachIndexed { i, (income, spent) ->
            val day = LocalDate(2026, 9 + i, 10)
            repo.addIncome(income.toLong(), day, "Stipendio", account)
            repo.startPeriod(day, 100_000, today)
            repo.addExpense(spent.toLong(), day, "Spese", null, account)
        }
        val pillar = repo.pillars("").last().id
        repo.addHolding(pillar, "ETF Mondo", 1_000_000_000, 10_000_000_000, 12_600_000_000, null, today, "IE00B4L5Y983", InstrumentKind.Etf)
        repo.addHolding(pillar, "Azione", 5_000_000_000, 1_500_000_000, 1_400_000_000, null, today)
        val b = repo.exportBackup()
        repo.restore(b.copy(worthDays = (0..70).map { BackupWorthDay(LocalDate(2026, 10, 6).plus(it, DateTimeUnit.DAY), 1_000_000L + it * 3_500 + it * it % 7 * 9_000) }))
        // Il ripristino dimentica da quale contratto viene il prezzo.
        listOf(14 to 12_600_000_000, 16 to 12_770_000_000).forEach { (day, price) ->
            repo.applyQuotes(repo.quoteRequests().single(), QuoteFile("x", mapOf("IE00B4L5Y983" to quote(price, day))), today)
        }
        state.refresh()
        state.screen = Screen.Worth
        screen { shot("50-andamento") }
        screen { reach("Risparmio mensile"); shot("51-risparmio") }
        screen { reach("ETF Mondo"); onNodeWithText("+277,00\u00A0€ (+27,7%)").assertExists(); onNodeWithText("Oggi +17,00\u00A0€ (+1,4%)").assertExists(); shot("52-strumenti") }
        state.chooseLook(Look.Color)
        screen(dark = true) { onNodeWithText("1 mese").performClick(); shot("53-colori") }
    }

    /** Le immagini del README: inglese, dati inventati. */
    @Test fun showcase() {
        language = "en"
        repo.currency = "EUR"
        repo.addPillar("Long term")
        repo.addAccount("Checking", 620_000, LocalDate(2026, 1, 1))
        val account = repo.accounts().single().id
        listOf(210_000 to 162_000, 210_000 to 151_000, 210_000 to 223_000, 235_000 to 158_000, 210_000 to 141_000, 210_000 to 64_000)
            .forEachIndexed { i, (income, spent) ->
                val day = LocalDate(2026, 7 + i, 1)
                repo.addIncome(income.toLong(), day, "Salary", account)
                repo.startPeriod(day, 150_000, today)
                if (i < 5) repo.addExpense(spent.toLong(), day, "Expenses", null, account)
            }
        listOf(Triple(3_890, "Groceries", "Food"), Triple(1_250, "Cinema", "Fun"), Triple(4_700, "Train tickets", "Travel"), Triple(54_160, "Rent", "Home"))
            .forEachIndexed { i, (cents, note, category) -> repo.addExpense(cents.toLong(), LocalDate(2026, 12, 15 - i * 3), note, category, account) }
        val pillar = repo.pillars("").last().id
        repo.addHolding(pillar, "World ETF", 4_000_000_000, 10_400_000_000, 12_600_000_000, null, today, "IE00B4L5Y983", InstrumentKind.Etf)
        repo.addHolding(pillar, "Government bond", 100_000_000_000, 101_000_000, 98_500_000, null, today, "IT0005398406", InstrumentKind.Bond)
        state.refresh()
        val total = state.pillars.sumOf { it.totalCents }
        val b = repo.exportBackup()
        repo.restore(b.copy(worthDays = (0..150).map {
            BackupWorthDay(LocalDate(2026, 7, 19).plus(it, DateTimeUnit.DAY), total - 350_000 + it * 2_300 + ((it * 37) % 11 - 5) * 2_500)
        }))
        listOf(15 to 12_600_000_000, 16 to 12_770_000_000).forEach { (day, price) ->
            repo.quoteRequests().filter { it.kind == InstrumentKind.Etf }.forEach {
                repo.applyQuotes(it, QuoteFile("x", mapOf("IE00B4L5Y983" to quote(price, day))), today)
            }
        }
        state.refresh()
        screen { shot("en-home") }
        state.toggleAmounts()
        screen { shot("en-hidden") }
        state.toggleAmounts()
        state.screen = Screen.Worth
        screen { shot("en-net-worth") }
        screen { reach("World ETF"); shot("en-investments") }
        val saved = repo.exportBackup()
        repo.restore(saved.copy(snapshots = listOf(1_246_000L, 1_310_000, 1_352_000, 1_330_000, 1_441_000)
            .mapIndexed { i, cents -> BackupSnapshot("2026-${(7 + i).toString().padStart(2, '0')}", 0, "Cash", cents) } +
            saved.snapshots.filter { it.month == "2026-12" }))
        state.refresh()
        state.screen = Screen.Charts
        tall("en-charts", 1250)
        repo.restore(saved)
        state.refresh()
        // Per la GIF del README: schermate intere, poi scorse come su un telefono.
        notify("Payment", "You spent €12.40 at Corner Bakery", "Bank")
        notify("Bank", "You received €150.00 from Anna Smith", "Bank")
        state.screen = Screen.Home
        tall("gif-home", 1900)
        state.screen = Screen.Worth
        tall("gif-worth", 2200)
        state.screen = Screen.Inbox
        tall("gif-inbox", 892)
        state.screen = Screen.Settings
        screen { onNodeWithText("Source code and credits").performScrollTo().assertIsDisplayed(); shot("en-settings") }
    }

    @Test fun theSuggestionCanBeHidden() {
        fill()
        repo.addIncome(200_000, today)
        state.refresh()
        screen {
            onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Cambia la divisione"))
            onNodeWithContentDescription("Cambia la divisione").performClick()
            onNodeWithText("Nascondi il suggerimento").performScrollTo().performClick()
            onNodeWithText("È solo un suggerimento", substring = true).assertDoesNotExist()
            state.screen = Screen.Settings
            onNodeWithText("Suggerimento 50/30/20").performScrollTo().performClick()
        }
        assertEquals(true, state.planTips)
    }

    private fun notify(title: String, text: String, app: String = "Banca") =
        state.detected(app, app, title, text, kotlin.time.Clock.System.now(), today)

    @Test fun detectedPaymentsWaitForATap() {
        fill()
        repo.addAccount("Corrente", 100_000, today)
        state.refresh()
        screen {
            assertNull(notify("Marta", "Portami 20 €"))
            assertNotNull(notify("Pagamento", "Hai speso 18,32 € presso ESSELUNGA"))
            assertNotNull(notify("Bar Sport", "2,50 € con Visa ••1234", "Wallet"))
            assertNotNull(notify("Banca", "Pagamento di 45,30 € presso Conad"))
            assertNotNull(notify("Banca", "Rimborso di 15,00 € da Zalando"))
            assertEquals(3, state.open?.expenses?.size)
            onNodeWithText("4 pagamenti da confermare").performClick()
            // 45,30 € c'è già due giorni prima: non è un doppione. Le entrate si guardano una per una.
            onNodeWithText("Registra tutte (3)").performClick()
            assertEquals(6, state.open?.expenses?.size)
            onNodeWithText("Rimborso").performClick()
            onNodeWithText("Niente da confermare").assertIsDisplayed()
            val shop = state.open!!.expenses.first { it.note == "Esselunga" }
            assertEquals("Alimentari" to true, shop.category to shop.need)
            assertEquals(-1_500, state.open!!.expenses.first { it.note == "Zalando" }.amount_cents)
            assertEquals(100_000L - 1_832 - 250 - 4_530 + 1_500, state.accounts.single().balanceCents)
        }
    }

    @Test fun discardedPaymentsAndExcludedAppsComeBack() {
        fill()
        notify("Pagamento", "Hai speso 18,32 € presso ESSELUNGA")
        state.screen = Screen.Inbox
        screen {
            onNodeWithText("Scarta").performClick()
            assertEquals(0, state.pending.size)
            onNodeWithText("Riprendi").performClick()
            assertEquals(1, state.pending.size)
            onNodeWithText("È un'entrata").performClick()
            assertEquals(-1_832, state.pending.single().amount_cents)
            onNodeWithText("È una spesa").performClick()
            // Una notifica corretta e poi riletta non si ripropone.
            assertNull(notify("Pagamento", "Hai speso 18,32 € presso ESSELUNGA"))
            onNodeWithText("Non leggere più Banca").performClick()
            assertEquals(1, state.pending.size)
            onNodeWithText("Annulla").performClick()
            onNodeWithText("Non leggere più Banca").performClick()
            onAllNodesWithText("Non leggere più Banca")[1].performClick()
            assertEquals(0, state.pending.size)
            onNodeWithText("Riattiva").performClick()
            assertEquals(1_832, state.pending.single().amount_cents)
        }
    }

    @Test fun detectedPaymentCanBeCorrectedBeforeSaving() {
        fill()
        notify("Pagamento", "Hai speso 18,32 € presso ESSELUNGA")
        state.screen = Screen.Inbox
        screen {
            onNodeWithText("Modifica").performClick()
            onNode(hasSetTextAction() and hasText("18,32")).performTextReplacement("20")
            onNodeWithText("Salva").performScrollTo().performClick()
            assertEquals(0, state.pending.size)
            assertEquals(2_000, state.open!!.expenses.first().amount_cents)
        }
    }

    @Test fun splitCanBeChangedAndExpensesSorted() {
        repo.startWithSalary(today, 200_000, today, LocalDate(2027, 1, 16), "Stipendio", null)
        repo.addExpense(3_000, today, "Regalo Marta")
        state.refresh()
        screen {
            onNodeWithText("1 spesa da smistare: 30,00\u00A0€").performScrollTo().performClick()
            onNodeWithText("Sfizio").performClick()
            onNodeWithText("OK").performClick()
            assertEquals(3_000, state.open?.plan?.wantsCents)
            onNodeWithContentDescription("Cambia la divisione").performClick()
            onNodeWithText("60/20/20").performClick()
            onNodeWithText("Salva").performScrollTo().performClick()
            assertEquals(120_000, state.open?.plan?.needsTarget)
        }
    }

    @Test fun sheetIsImportedAfterAPreviewAndCanBeUndone() {
        fill()
        val before = repo.exportBackup()
        fun row(vararg v: Any) = v.map { if (it is Number) Cell("$it", it.toDouble()) else Cell("$it") }
        val sheet = Table("Spese", listOf(row("Data", "Descrizione", "Importo"), row(46_290, "Conad", 12.5), row(46_291, "Cinema", 9)))
        screen {
            state.readSheet(listOf(Table("Vuoto", emptyList())))
            assertNull(state.pendingSheet)
            state.readSheet(listOf(sheet))
            onNodeWithText("Spese: 2", substring = true).assertIsDisplayed()
            assertEquals(before, repo.exportBackup())
            onNodeWithText("Importa").performClick()
            assertEquals(before.expenses.size + 2, repo.exportBackup().expenses.size)
            state.screen = Screen.Settings
            // Non un tocco: il messaggio di conferma in basso può coprire la voce per qualche secondo.
            onNodeWithText("Annulla l'importazione").performSemanticsAction(SemanticsActions.OnClick)
            onNodeWithText("I dati importati verranno tolti", substring = true).assertIsDisplayed()
            onAllNodesWithText("Annulla l'importazione")[1].performClick()
            assertEquals(before, repo.exportBackup())
        }
    }

    @Test fun notificationsAreOnUntilTurnedOff() {
        allowed = false
        fill()
        screen {
            onNodeWithText("Consenti").performClick()
            onNodeWithText("Android chiederà", substring = true).assertIsDisplayed()
            onNodeWithText("Annulla").performClick()
            allowed = true
            state.refresh()
            onNodeWithText("Consenti").assertDoesNotExist()
            state.screen = Screen.Settings
            onNodeWithText("Leggi le notifiche di pagamento").performScrollTo().performClick()
            assertNull(notify("Pagamento", "Hai speso 18,32 € presso ESSELUNGA"))
            onNodeWithText("Leggi le notifiche di pagamento").performClick()
            assertNotNull(notify("Pagamento", "Hai speso 18,32 € presso ESSELUNGA"))
        }
    }

    private fun emptyRepo() =
        BudgetRepository(createDatabase(JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { BudgetDatabase.Schema.create(it) }))

    private fun guided(state: BudgetState, files: FileActions = FileActions(), block: ComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest(412, 892) {
            setContent { BudgetTheme(false) { App(state, files) } }
            block()
        }

    @Test fun aNewAppStartsWithTheGuideAndEverythingOn() {
        val fresh = emptyRepo()
        allowed = false
        fun open() = BudgetState(fresh, platform, { now }) { today }
        val state = open()
        assertEquals(0, state.guidePage)
        // Il blocco è acceso, ma la prima volta non chiede nulla: prima la guida lo spiega.
        assertTrue(state.appLock && !state.locked && !state.quotesOnlyOnWifi && state.autoQuotes && state.planTips && state.mascot)
        assertEquals(false, state.canGoBack)
        var asked = 0
        guided(state, FileActions(openNotificationAccess = { asked++; allowed = true }, authenticate = { _, done -> done() })) {
            shot("60-guida-ciao")
            onNodeWithContentDescription("Diavolo della Tasmania", substring = true).performClick()
            onNodeWithText("Toccami!").assertDoesNotExist()
            onNodeWithText("Avanti").performClick()
            onNodeWithText("1.200,00\u00A0€").assertIsDisplayed()
            onNodeWithText("Telefono 700,00\u00A0€").performClick()
            onNodeWithText("500,00\u00A0€").assertIsDisplayed()
            shot("61-guida-budget")
            onNodeWithText("Avanti").performClick()
            onNodeWithText("2.500,00\u00A0€").performClick()
            onNodeWithText("1.250,00\u00A0€").assertExists()
            shot("62-guida-50-30-20")
            onNodeWithText("Suggerimento 50/30/20").performScrollTo().performClick()
            assertEquals(false, state.planTips)
            shot("63-guida-50-30-20-fine")
            onNodeWithText("Avanti").performClick()
            onNodeWithText("Registra").performClick()
            onNodeWithText("Registrata tra le spese").assertIsDisplayed()
            onNodeWithText("Leggi le notifiche di pagamento").performScrollTo().performClick()
            onNodeWithText("Continua").performClick()
            assertEquals(1, asked)
            state.refresh()
            onNodeWithText("La lettura è attiva").performScrollTo().assertIsDisplayed()
            shot("64-guida-pagamenti")
            onNodeWithText("Avanti").performClick()
            onNodeWithText("Sposta 100,00\u00A0€ nei risparmi").performClick()
            onNodeWithText("900,00\u00A0€").assertIsDisplayed()
            onNodeWithText("1.500,00\u00A0€").assertIsDisplayed()
            shot("65-guida-conti")
            onNodeWithText("Indietro").performClick()
            onNodeWithText("Avanti").performClick()
            onNodeWithText("Avanti").performClick()
            onNodeWithText("Controlla il saldo").performClick()
            onNodeWithText("Mancano 38,00\u00A0€ di spese").assertIsDisplayed()
            onNodeWithText("Leggi l'estratto conto").performClick()
            onNodeWithText("Palestra").assertIsDisplayed()
            shot("69-guida-sfugge")
            onNodeWithText("Avanti").performClick()
            onNodeWithContentDescription("Nascondi gli importi").performClick()
            onNodeWithText("1.200,00\u00A0€").assertDoesNotExist()
            assertEquals(false, state.hideAmounts)
            shot("66-guida-privacy")
            onNodeWithText("Blocca l'app").performScrollTo().performClick()
            assertEquals(false, state.appLock)
            onNodeWithText("Blocca l'app").performClick()
            onNodeWithText("Iniziamo").performClick()
            assertNull(state.guidePage)
            assertEquals(Sheet.NewPeriod, state.sheet)
        }
        // Gli esempi non lasciano nulla; la guida non torna e da qui il blocco vale.
        assertNull(state.open)
        assertTrue(state.accounts.isEmpty() && state.pending.isEmpty())
        val again = open()
        assertNull(again.guidePage)
        assertTrue(again.locked)
    }

    @Test fun theGuideCanBeSkippedSwipedAndSeenAgain() {
        fill()
        screen {
            onNodeWithContentDescription("Impostazioni").performClick()
            onNodeWithText("Guida").performClick()
            assertEquals(0, state.guidePage)
            onRoot().performTouchInput { swipeLeft() }
            waitForIdle()
            assertEquals(1, state.guidePage)
            state.back()
            waitForIdle()
            assertEquals(0, state.guidePage)
            // Tornando indietro dalla prima pagina si è di nuovo nelle impostazioni.
            state.back()
            onNodeWithText("Guida").performClick()
            onNodeWithText("Chiudi").performClick()
            assertEquals(Screen.Settings, state.screen)
        }
        val fresh = BudgetState(emptyRepo(), platform, { now }) { today }
        guided(fresh) {
            onNodeWithText("Salta").performClick()
            onNodeWithText("Partiamo dallo stipendio").assertIsDisplayed()
        }
        assertNull(fresh.sheet)
    }

    @Test fun whoAlreadyUsesTheAppKeepsTheirChoices() {
        val old = emptyRepo()
        old.currency = "EUR"
        old.setAppearance("quotes_wifi", "on")
        old.detect("banca", "Banca", app.budgetmensile.Payment(100, "Bar"), "x", now, today)
        val state = BudgetState(old, platform, { now }) { today }
        assertNull(state.guidePage)
        assertEquals(listOf(false, false, true), listOf(state.appLock, state.locked, state.quotesOnlyOnWifi))
        assertEquals(emptySet(), state.newSources)
    }

    private fun csv(text: String) = listOf(app.budgetmensile.readCsv(text.encodeToByteArray()))

    @Test fun theBankStatementFindsWhatIsMissing() {
        fill()
        repo.addAccount("Corrente", 100_000, LocalDate(2026, 12, 1))
        val id = repo.accounts().single().id
        repo.addExpense(1_250, LocalDate(2026, 12, 9), "Pizza", accountId = id)
        state.refresh()
        var opened = 0
        guided(state, FileActions(openStatement = { opened++ })) {
            state.screen = Screen.Account(id)
            shot("70-conto-manca-qualcosa")
            onNodeWithText("Controlla il saldo").performClick()
            onNodeWithText("Nell'app: 987,50\u00A0€").assertIsDisplayed()
            onNode(hasSetTextAction() and hasText("Saldo in banca")).performTextInput("949,50")
            onNodeWithText("Mancano 38,00\u00A0€ di spese").assertIsDisplayed()
            shotSheet("71-controlla-saldo", "Saldo in banca")
            onNodeWithText("Cercale nell'estratto conto").performScrollTo().performClick()
            assertEquals(1, opened)
            assertEquals(id, state.statementAccount)
            state.readStatement(csv("Data;Descrizione;Importo\n10/12/2026;PIZZERIA;-12,50\n11/12/2026;PALESTRA;-38,00\n01/03/2026;VECCHIA;-5,00"))
            waitForIdle()
            onNodeWithText("Ne manca 1").assertIsDisplayed()
            onNodeWithText("Già nell'app: 1").assertExists()
            shotSheet("72-estratto-conto", "Ne manca 1")
            onNodeWithText("Metti nella busta (1)").performScrollTo().performClick()
            assertEquals(Screen.Inbox, state.screen)
            onNodeWithText("Registra").performClick()
            assertEquals(94_950, state.accounts.single().balanceCents)
            state.back()
            state.sheet = Sheet.CheckBalance(id)
            onNode(hasSetTextAction() and hasText("Saldo in banca")).performTextInput("949,50")
            onNodeWithText("Torna tutto!").assertIsDisplayed()
        }
    }

    @Test fun theBalanceCanBeLoggedOrCorrected() {
        fill()
        repo.addAccount("Corrente", 100_000, today)
        repo.addAccount("Carta", 5_000, today)
        val (main, card) = repo.accounts().map { it.id }
        state.refresh()
        screen {
            state.sheet = Sheet.CheckBalance(card)
            onNode(hasSetTextAction() and hasText("Saldo in banca")).performTextInput("40")
            onNodeWithText("Registra come spesa").performScrollTo().performClick()
            onNodeWithText("Salva").performScrollTo().performClick()
            assertEquals(listOf(100_000L, 4_000L), state.accounts.map { it.balanceCents })
            state.sheet = Sheet.CheckBalance(card)
            onNode(hasSetTextAction() and hasText("Saldo in banca")).performTextInput("60")
            onNodeWithText("Registra come entrata").performScrollTo().performClick()
            onNodeWithText("Salva").performScrollTo().performClick()
            assertEquals(listOf(100_000L, 6_000L), state.accounts.map { it.balanceCents })
            val expenses = state.open!!.expenses.size
            state.sheet = Sheet.CheckBalance(main)
            onNode(hasSetTextAction() and hasText("Saldo in banca")).performTextInput("900")
            onNodeWithText("Correggi solo il saldo").performScrollTo().performClick()
            assertEquals(listOf(90_000L, 6_000L), state.accounts.map { it.balanceCents })
            assertEquals(expenses, state.open!!.expenses.size)
        }
    }

    @Test fun unreadableStatementsSayWhatToDo() {
        fill()
        state.readStatement(null)
        assertTrue(".xlsx" in state.message!!)
        state.readStatement(csv("a;b\nc;d"))
        assertTrue("data" in state.message!!)
        assertNull(state.sheet)
    }

    @Test fun newPaymentAppsAreMarkedUntilSeen() {
        fill()
        screen {
            state.screen = Screen.Settings
            onNodeWithText("Ancora nessuna").performScrollTo().assertIsDisplayed()
            notify("Pagamento", "Hai speso 18,32 € presso ESSELUNGA")
            notify("Bar Sport", "2,50 € con Visa ••1234", "Wallet")
            onNodeWithText("2 nuove app").performScrollTo().assertIsDisplayed()
            onNodeWithText("Wallet").assertDoesNotExist()
            shot("67-impostazioni-app")
            onNodeWithText("App che hanno inviato pagamenti").performClick()
            onNodeWithText("Wallet").performClick()
            assertEquals(true, state.sources.single { it.id == "Wallet" }.blocked)
            shot("68-app-dei-pagamenti")
            onNodeWithContentDescription("Indietro").performClick()
            onNodeWithText("Attive: 1 su 2").assertIsDisplayed()
            onNodeWithContentDescription("Indietro").performClick()
            assertEquals(Screen.Home, state.screen)
        }
    }

    @Test fun themeAndStyleAreRemembered() = screen {
        state.screen = Screen.Settings
        onNodeWithText("Scuro").performClick()
        onNodeWithText("A colori").performClick()
        val again = BudgetState(repo, platform, { now }) { today }
        assertEquals(ThemeMode.Dark to Look.Color, again.themeMode to again.look)
    }

    @Test fun newScreens() {
        repo.currency = "EUR"
        repo.addAccount("Conto corrente", 50_000, today)
        val main = repo.accounts().single().id
        repo.startPeriod(LocalDate(2026, 10, 10), 100_000, today)
        repo.addIncome(185_000, LocalDate(2026, 10, 10), "Stipendio", main)
        repo.addExpense(142_000, LocalDate(2026, 10, 20), "Varie")
        repo.startWithSalary(LocalDate(2026, 11, 10), 190_000, today, LocalDate(2026, 12, 10), "Stipendio", main)
        repo.addExpense(161_000, LocalDate(2026, 11, 20), "Varie")
        state.refresh()
        screen {
            state.sheet = Sheet.NewPeriod
            onNode(hasSetTextAction() and hasText("Quanto hai ricevuto?")).performTextInput("2000")
            shotSheet("31-stipendio", "È arrivato lo stipendio")
        }
        state.sheet = null
        repo.startWithSalary(LocalDate(2026, 12, 10), 200_000, today, LocalDate(2027, 1, 10), "Stipendio", main)
        state.refresh()
        tall("32-home-nuovo", 1500)
        repo.addBill("Affitto", 60_000, "Casa", main)
        repo.payBill(repo.bills().single().id, today)
        repo.addBill("Netflix", 1_399, "Abbonamenti", main, need = false)
        listOf(
            Triple(8_240L, "Esselunga", true), Triple(4_500L, "Benzina", true), Triple(3_800L, "Pizzeria", false),
            Triple(5_200L, "Cinema", false), Triple(2_990L, "Regalo", null),
        ).forEach { (cents, note, need) -> repo.addExpense(cents, today, note, state.categoryFor(note), main, need) }
        state.addSuggestedPillars()
        val (emergency, _, long) = state.pillars.drop(1).map { it.id!! }
        repo.addAccount("Deposito", 100_000, today, emergency)
        repo.addTransfer(15_000, today, main, repo.accounts().last().id)
        fun price(s: String) = state.money.parse(s, 8)!!
        repo.addHolding(long, "ETF mondo", 400_000_000, price("100,1234"), price("105,5"), 9_000, today)
        repo.addHolding(long, "ETF emergenti", 200_000_000, price("40,5"), price("38,25"), 1_000, today)
        notify("Pagamento", "Hai speso 18,32 € presso ESSELUNGA")
        notify("Bar Sport", "2,50 € con Visa ••1234", "Wallet")
        notify("Banca", "Pagamento di 45,00 € presso Q8")
        notify("Banca", "Hai ricevuto 25,00 € da Mario Rossi")
        tall("33-home", 2000)
        tall("34-home-scuro", 2000, dark = true)
        tall("c1-home", 1500, look = Look.Color)
        tall("c2-home-scuro", 1500, dark = true, look = Look.Color)
        screen { state.sheet = Sheet.EditPlan; shotSheet("35-divisione", "Cambia la divisione") }
        screen { state.sheet = Sheet.SortExpenses; shotSheet("36-smista", "Necessità o sfizio?") }
        state.sheet = null
        notify("Banca", "Pagamento di 7,00 € presso Edicola")
        state.dismiss(state.pending.first { it.merchant == "Edicola" })
        notify("Bar Roma", "3,00 € con Visa ••1234", "Altra banca")
        state.block("Altra banca", true)
        state.screen = Screen.Inbox
        tall("37-da-confermare", 1300)
        state.screen = Screen.History
        tall("38-storico", 1100)
        tall("c3-storico", 1500, look = Look.Color)
        listOf(LocalDate(2027, 1, 4) to "108", LocalDate(2027, 2, 4) to "104", LocalDate(2027, 3, 4) to "115").forEach { (day, value) ->
            today = day
            repo.updatePrice(repo.positions().first().id, price(value), day)
            state.refresh()
        }
        state.screen = Screen.Worth
        tall("39-patrimonio", 1900)
        tall("c4-patrimonio", 1500, look = Look.Color)
        state.screen = Screen.Holding(state.positions.first().id)
        tall("40-strumento", 800)
        state.screen = Screen.Settings
        tall("41-impostazioni", 1300)
    }

    private fun tall(name: String, height: Int, dark: Boolean = false, look: Look = Look.Paper) = runDesktopComposeUiTest(412, height) {
        setContent { BudgetTheme(dark, look) { App(state, FileActions()) } }
        shot(name)
    }

    @Test fun screenshots() {
        screen { shot("1-benvenuto") }
        fill()
        screen { shot("2-home-chiaro") }
        screen(dark = true) { shot("3-home-scuro") }
        screen { state.screen = Screen.History; shot("4-storico") }
        screen { state.screen = Screen.Settings; shot("5-impostazioni") }
        state.screen = Screen.Home
        screen { state.sheet = Sheet.NewExpense(); shotSheet("6-spesa", "Nuova spesa") }
        state.sheet = null
        repo.addBill("Netflix", 1_399)
        repo.addBill("Palestra", 4_000)
        repo.payBill(repo.bills().last().id, today)
        state.refresh()
        screen { shot("9-home-spese-fisse") }
        screen { state.screen = Screen.Bills; shot("10-spese-fisse") }
        state.screen = Screen.Home
        screen {
            state.sheet = Sheet.Afford
            onNode(hasSetTextAction() and hasText("Prezzo")).performTextInput("250")
            shotSheet("11-posso", "Sì, ma poi starai stretto.")
        }
        state.sheet = null
        repo.addExpense(60_000, today, "Computer")
        state.refresh()
        screen { shot("13-oltre-chiaro") }
        screen(dark = true) { shot("14-oltre-scuro") }
        language = "en"
        repo.currency = "USD"
        state.refresh()
        screen { shot("12-inglese") }
        language = "it"
        repo.currency = "EUR"
        screen { state.refresh(); state.screen = Screen.Accounts; shot("15-conti-vuoto") }
        repo.addAccount("Conto corrente", 250_000, today)
        repo.addAccount("Carta", -2_000, today)
        val (main, card) = repo.accounts().map { it.id }
        repo.addIncome(200_000, today, "Stipendio", main)
        repo.addTransfer(80_000, today, main, card)
        repo.addExpense(1_250, today, "Pizza", "Cibo", card)
        repo.addAccount("Vecchia carta", -1_530, today)
        state.refresh()
        screen { shot("16-conti") }
        screen(dark = true) { shot("17-conti-scuro") }
        screen { state.screen = Screen.Account(card); shot("18-conto") }
        screen { state.screen = Screen.History; shot("19-mesi") }
        state.screen = Screen.Home
        screen { state.sheet = Sheet.NewExpense(); shotSheet("20-spesa-conto", "Nuova spesa") }
        screen { state.sheet = Sheet.NewExpense(); shotSheet("55-categorie", "Nuova spesa") }
        screen { state.sheet = Sheet.NewTransfer(); shotSheet("21-giroconto", "Nuovo giroconto") }
        screen { state.sheet = Sheet.EditAccount(state.accounts.last()); shotSheet("22-modifica-conto", "Modifica conto") }
        state.sheet = null
        screen { state.screen = Screen.Worth; shot("23-patrimonio-vuoto") }
        state.addSuggestedPillars()
        val (emergency, medium, long) = state.pillars.drop(1).map { it.id!! }
        repo.updatePillar(medium, "Auto nuova", 200_000)
        repo.updatePillar(emergency, "Fondo emergenza", 500_000)
        repo.addAccount("Deposito", 300_000, today, emergency, 250, 2_600)
        fun price(s: String) = state.money.parse(s, 8)!!
        repo.addHolding(long, "ETF mondo", 400_000_000, price("100,1234"), price("105,5"), 9_000, today)
        repo.addHolding(long, "ETF emergenti", 200_000_000, price("40,5"), price("38,25"), 1_000, today)
        repo.addHolding(long, "Fondo pensione", null, price("1000"), price("1042,5"), null, today)
        repo.addTrade(repo.positions().first().id, 13_850, 100_000_000, today, main)
        today = LocalDate(2027, 1, 4)
        repo.updatePrice(repo.positions().first().id, price("108"), today)
        state.refresh()
        screen { shot("24-patrimonio") }
        screen(dark = true) { shot("25-patrimonio-scuro") }
        runDesktopComposeUiTest(412, 1900) {
            setContent { BudgetTheme(false) { App(state, FileActions()) } }
            shot("26-patrimonio-intero")
        }
        screen { state.screen = Screen.Holding(state.positions.first().id); shot("27-strumento") }
        screen { state.screen = Screen.Account(state.accounts.last().id); shot("42-deposito") }
        screen { state.sheet = Sheet.NewAccount(emergency); shotSheet("43-nuovo-deposito", "Nuovo conto") }
        state.sheet = null
        state.screen = Screen.Worth
        screen { state.sheet = Sheet.NewHolding(long); shotSheet("28-nuovo-strumento", "Nuovo strumento") }
        screen {
            state.sheet = Sheet.NewHolding(long)
            onNodeWithText("L'ho pagato da un conto").performScrollTo().performClick()
            onNodeWithText("Salva").performScrollTo()
            shotSheet("54-acquisto", "Nuovo strumento")
        }
        screen { state.sheet = Sheet.Prices; shotSheet("29-prezzi", "Per gli strumenti che non si aggiornano da soli. Basta una volta al mese.") }
        screen { state.sheet = Sheet.NewTrade(state.positions.first(), sell = false); shotSheet("30-compra", "Compra: ETF mondo") }
        state.sheet = null
        state.screen = Screen.Home
        today = LocalDate(2026, 12, 28)
        state.refresh()
        screen { shot("7-scaduto") }
        runDesktopComposeUiTest(1200, 300) {
            setContent {
                CompositionLocalProvider(LocalStrings provides Strings.of("it"), LocalMoney provides MoneyFormat("€")) { BudgetTheme {
                    Row(Modifier.background(MaterialTheme.colorScheme.surface)) {
                        Mood.entries.forEach { Mascot(it, Modifier.size(300.dp)) }
                    }
                } }
            }
            shot("8-mascotte")
        }
    }

    /** Il foglio è in una finestra a parte: si cattura la superficie intera. */
    private fun ComposeUiTest.shotSheet(name: String, title: String) {
        waitForIdle()
        assertNotNull(onAllNodesWithText(title).fetchSemanticsNodes().firstOrNull(), title)
        val image = (this as androidx.compose.ui.test.DesktopComposeUiTest).captureToImage()
        val png = Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!
        File("build/screenshots/$name.png").apply { parentFile.mkdirs() }.writeBytes(png.bytes)
    }
}
