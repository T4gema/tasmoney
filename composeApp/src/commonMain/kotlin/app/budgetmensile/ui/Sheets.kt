package app.budgetmensile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.budgetmensile.AccountBalance
import app.budgetmensile.Instrument
import app.budgetmensile.InstrumentKind
import app.budgetmensile.MoneyFormat
import app.budgetmensile.Mood
import app.budgetmensile.PRICE_EXTRA_DIGITS
import app.budgetmensile.PillarView
import app.budgetmensile.Plan
import app.budgetmensile.Position
import app.budgetmensile.Problem
import app.budgetmensile.Statement
import app.budgetmensile.QUANTITY_DIGITS
import app.budgetmensile.addHolding
import app.budgetmensile.addPillar
import app.budgetmensile.addTrade
import app.budgetmensile.buyHolding
import app.budgetmensile.db.Bill
import app.budgetmensile.db.Expense
import app.budgetmensile.db.Movement
import app.budgetmensile.db.Pending
import app.budgetmensile.db.Trade
import app.budgetmensile.defaultNextPayday
import app.budgetmensile.deleteHolding
import app.budgetmensile.deletePillar
import app.budgetmensile.deleteTrade
import app.budgetmensile.finish
import app.budgetmensile.isIsin
import app.budgetmensile.isTransfer
import app.budgetmensile.plan
import app.budgetmensile.search
import app.budgetmensile.setPlan
import app.budgetmensile.updateHolding
import app.budgetmensile.updatePillar
import app.budgetmensile.updatePrice
import app.budgetmensile.updateTrade
import kotlin.math.absoluteValue
import kotlinx.datetime.LocalDate

private const val DAY_MS = 86_400_000L
private val dateSaver = Saver<LocalDate, String>({ it.toString() }, { LocalDate.parse(it) })
private val optionalDateSaver = Saver<LocalDate?, String>({ it?.toString().orEmpty() }, { s -> s.ifEmpty { null }?.let(LocalDate::parse) })

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetSheet(sheet: Sheet, state: BudgetState, files: FileActions) {
    // Il foglio è una finestra a sé: così ciò che si stava scrivendo si ritrova dopo lo sblocco.
    val saved = LocalSaveableStateRegistry.current
    SheetWindow(state) { CompositionLocalProvider(LocalSaveableStateRegistry provides saved) { SheetContent(sheet, state, files) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetWindow(state: BudgetState, content: @Composable () -> Unit) = ModalBottomSheet(
    onDismissRequest = { state.sheet = null },
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    dragHandle = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalDivider(thickness = 1.5.dp, color = MaterialTheme.colorScheme.onSurface)
            Box(Modifier.fillMaxWidth(), Alignment.Center) {
                BottomSheetDefaults.DragHandle()
                EyeButton(state, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp))
            }
        }
    },
) { content() }

@Composable
private fun SheetContent(sheet: Sheet, state: BudgetState, files: FileActions) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when (sheet) {
            Sheet.NewPeriod -> PeriodForm(state, editing = null)
            Sheet.EditPeriod -> PeriodForm(state, editing = state.open)
            is Sheet.NewExpense -> ExpenseForm(state, editing = null, sheet.amount, sheet.from, sheet.account)
            is Sheet.EditExpense -> ExpenseForm(state, editing = sheet.expense)
            Sheet.NewBill -> BillForm(state, editing = null)
            is Sheet.EditBill -> BillForm(state, editing = sheet.bill)
            Sheet.Afford -> AffordForm(state)
            is Sheet.NewAccount -> AccountForm(state, editing = null, sheet.pillarId)
            is Sheet.EditAccount -> AccountForm(state, editing = sheet.account)
            is Sheet.NewIncome -> IncomeForm(state, editing = null, sheet)
            Sheet.EditPlan -> PlanForm(state)
            Sheet.SortExpenses -> SortForm(state)
            is Sheet.NewTransfer -> TransferForm(state, editing = null, sheet.from)
            Sheet.NewPillar -> PillarForm(state, editing = null)
            is Sheet.EditPillar -> PillarForm(state, editing = sheet.pillar)
            is Sheet.NewHolding -> HoldingForm(state, editing = null, sheet.pillarId)
            is Sheet.EditHolding -> HoldingForm(state, sheet.position, sheet.position.pillarId)
            is Sheet.NewTrade -> TradeForm(state, sheet.position, sheet.sell, editing = null)
            is Sheet.EditTrade -> state.positions.find { it.id == sheet.trade.holding_id }
                ?.let { TradeForm(state, it, sheet.trade.amount_cents < 0, sheet.trade) }
            Sheet.Prices -> PricesForm(state)
            is Sheet.ReadStatement -> StatementForm(state, sheet.statement)
            is Sheet.CheckBalance -> state.accounts.find { it.id == sheet.accountId }?.let { BalanceForm(state, it, files) }
            is Sheet.EditMovement ->
                if (sheet.movement.isTransfer) TransferForm(state, sheet.movement, null) else IncomeForm(state, sheet.movement)
        }
    }
}

/** Nuovo: lo stipendio, già diviso dalla mascotte. In modifica: le date e, se non c'è ancora uno stipendio, il budget a mano. */
@Composable
private fun PeriodForm(state: BudgetState, editing: PeriodView?) {
    val period = editing?.period
    val byHand = editing != null && editing.plan == null
    var amount by rememberSaveable { mutableStateOf(if (byHand) state.money.plain(period!!.budget_cents) else "") }
    var start by rememberSaveable(stateSaver = dateSaver) { mutableStateOf(period?.start_date ?: state.today) }
    // Finché l'utente non la sceglie, la data del prossimo stipendio segue quella di inizio.
    var chosenNext by rememberSaveable(stateSaver = optionalDateSaver) { mutableStateOf(period?.next_payday) }
    var account by rememberSaveable { mutableStateOf(state.incomeAccount()) }
    var error by rememberSaveable { mutableStateOf<Problem?>(null) }
    val next = chosenNext ?: defaultNextPayday(start)
    val cents = state.money.parse(amount)

    Title(if (period == null) t.newPeriod else t.editPeriod)
    if (period == null) {
        AmountField(amount, t.salary) { amount = it; error = null }
        if (state.planTips && cents != null && cents > 0) SplitPreview(state.open?.period?.plan ?: Plan(), cents, state)
    } else if (byHand) {
        AmountField(amount, t.budget) { amount = it; error = null }
    }
    DateField(t.payReceived, start, { it <= state.today }) { start = it; error = null }
    DateField(t.nextPay, next, { it > start }) { chosenNext = it; error = null }
    if (period == null && state.accounts.isNotEmpty()) Column {
        AccountPicker(t.account, account, state) { account = it }
        Hint(t.salaryAccountHint)
    }
    if (period == null && state.open != null) Hint(t.closesCurrent)
    ErrorLine(error)
    SaveButton {
        val note = state.strings.salaryNote
        error = if (cents == null && (period == null || byHand)) Problem.AmountInvalid else state.save {
            if (period == null) startWithSalary(start, cents!!, state.today, next, note, account)
            else {
                updateOpenPeriodDates(start, next, state.today)
                if (byHand) updateBudget(period.id, cents!!)
            }
        }
    }
}

@Composable
private fun SplitPreview(plan: Plan, cents: Long, state: BudgetState) = Row(verticalAlignment = Alignment.CenterVertically) {
    if (state.mascot) {
        Mascot(Mood.Calm, Modifier.size(88.dp))
        Spacer(Modifier.width(16.dp))
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SplitBar(listOf(plan.needs to Tone.Full, plan.wants to Tone.Dots, plan.savings to Tone.Stripes))
        listOf(
            Triple(Tone.Full, t.needs, plan.needsOf(cents)),
            Triple(Tone.Dots, t.wants, plan.wantsOf(cents)),
            Triple(Tone.Stripes, t.savings, plan.savingsOf(cents)),
        ).forEach { (fill, name, part) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Swatch(fill)
                Spacer(Modifier.width(8.dp))
                Text(name, Modifier.weight(1f))
                Text(money(part), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PlanForm(state: BudgetState) {
    val view = state.open?.plan ?: return
    var needs by rememberSaveable { mutableStateOf(view.plan.needs.toString()) }
    var wants by rememberSaveable { mutableStateOf(view.plan.wants.toString()) }
    var error by rememberSaveable { mutableStateOf<Problem?>(null) }
    val plan = needs.toIntOrNull()?.let { n -> wants.toIntOrNull()?.let { w -> Plan(n, w) } }
        ?.takeIf { it.needs in 0..100 && it.wants in 0..100 && it.savings >= 0 }

    Title(t.editPlan)
    Hint(t.planHint)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Plan(50, 30), Plan(60, 20), Plan(70, 20)).forEach { p ->
            FilterChip(
                selected = p == plan,
                onClick = { needs = p.needs.toString(); wants = p.wants.toString(); error = null },
                label = { Text("${p.needs}/${p.wants}/${p.savings}") },
            )
        }
    }
    Column {
        NumberField(needs, t.needs, "%") { needs = it; error = null }
        Hint(t.needsHint)
    }
    Column {
        NumberField(wants, t.wants, "%") { wants = it; error = null }
        Hint(t.wantsHint)
    }
    Column {
        Text(plan?.let { t.planRest(it.savings) } ?: t.planRest(0), fontWeight = FontWeight.Bold)
        Hint(t.savingsHint)
    }
    if (plan != null) SplitPreview(plan, view.incomeCents, state)
    ErrorLine(error)
    SaveButton { error = if (plan == null) Problem.PlanInvalid else state.save { setPlan(plan) } }
    TextButton(onClick = { state.enablePlanTips(false) }, Modifier.fillMaxWidth()) { Text(t.hidePlan) }
}

@Composable
private fun SortForm(state: BudgetState) {
    // L'elenco resta fermo mentre si sceglie, così le righe non scappano da sotto il dito.
    val ids = rememberSaveable { state.open?.expenses.orEmpty().filter { it.need == null }.map { it.id }.toLongArray() }
    val expenses = state.open?.expenses.orEmpty().filter { it.id in ids }
    Title(t.sortTitle)
    Hint(if (expenses.all { it.need != null }) t.sorted else t.sortHint)
    expenses.forEach { e ->
        Column {
            Row {
                Text(e.note.ifEmpty { e.category ?: t.expense }, Modifier.weight(1f))
                Text(money(e.amount_cents), fontWeight = FontWeight.Bold)
            }
            NeedChips(e.need) { it?.let { need -> state.sort(e, need) } }
        }
    }
    Button(onClick = { state.sheet = null }, Modifier.fillMaxWidth()) { Text("OK") }
}

@Composable
private fun NeedChips(need: Boolean?, onPick: (Boolean?) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf(true to t.need, false to t.want).forEach { (value, label) ->
        FilterChip(need == value, onClick = { onPick(if (need == value) null else value) }, label = { Text(label) })
    }
}

@Composable
private fun NeedPicker(need: Boolean?, onPick: (Boolean?) -> Unit) = Column {
    Text(t.needOrWant, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    NeedChips(need, onPick)
}

@Composable
private fun ExpenseForm(state: BudgetState, editing: Expense?, initialAmount: String = "", from: Pending? = null, on: Long? = null) {
    var amount by rememberSaveable { mutableStateOf((editing?.amount_cents ?: from?.amount_cents)?.let { state.money.plain(it.absoluteValue) } ?: initialAmount) }
    var refund by rememberSaveable { mutableStateOf(editing != null && editing.amount_cents < 0) }
    var note by rememberSaveable { mutableStateOf(editing?.note ?: from?.merchant.orEmpty()) }
    var category by rememberSaveable {
        mutableStateOf(if (editing != null) editing.category.orEmpty() else from?.let { state.categoryFor(it.merchant) }.orEmpty())
    }
    var need by rememberSaveable {
        mutableStateOf(if (editing != null) editing.need else from?.let { state.needFor(it.merchant, category) })
    }
    var needChosen by rememberSaveable { mutableStateOf(editing?.need != null) }
    var categoryChosen by rememberSaveable { mutableStateOf(editing != null) }
    var account by rememberSaveable { mutableStateOf(if (editing != null) editing.account_id else from?.account_id ?: on ?: state.expenseAccount()) }
    var date by rememberSaveable(stateSaver = dateSaver) { mutableStateOf(editing?.date ?: from?.date ?: state.today) }
    var error by rememberSaveable { mutableStateOf<Problem?>(null) }

    Title(if (editing == null) t.newExpense else t.editExpense)
    // Da "Posso permettermelo?" arriva una cifra appena scritta, non una già registrata.
    AmountField(amount, t.amount, secret = editing != null || from != null) { amount = it; error = null }
    TextField(note, t.note) {
        note = it
        // Propone la categoria dell'ultima volta, senza toccare quella scelta a mano.
        if (!categoryChosen) category = state.categoryFor(it).orEmpty()
        if (!needChosen) need = state.needFor(it, category)
    }
    fun pickCategory(name: String) {
        category = name
        categoryChosen = true
        if (!needChosen) need = state.needFor(note, name)
    }
    TextField(category, t.category) { pickCategory(it) }
    CategoryChips(category, state) { pickCategory(it) }
    NeedPicker(need) { need = it; needChosen = true }
    AccountPicker(t.account, account, state) { account = it }
    DateField(t.date, date, { true }) { date = it; error = null }
    Toggle(t.refund, refund) { refund = it }
    ErrorLine(error)
    SaveButton {
        val cents = state.money.parse(amount)?.let { if (refund) -it else it }
        error = if (cents == null) Problem.AmountInvalid else state.save {
            if (editing == null) addExpense(cents, date, note, category, account, need)
            else updateExpense(editing.id, cents, date, note, category, account, need)
            if (from != null) finish(from, account)
        }
    }
    if (editing != null) DeleteButton { error = state.save { deleteExpense(editing.id) } }
}

/** Scelta rapida: quelle usate di più, poi quelle pronte. Una nuova si scrive nel campo e la volta dopo è qui. */
@Composable
private fun CategoryChips(selected: String, state: BudgetState, onPick: (String) -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    val shown = if (all) state.categories else state.categories.filterIndexed { i, c -> i < CATEGORIES_SHOWN || c == selected }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        shown.forEach { c -> FilterChip(c == selected, onClick = { onPick(if (c == selected) "" else c) }, label = { Text(c) }) }
        val hidden = state.categories.size - shown.size
        if (all || hidden > 0) TextButton(onClick = { all = !all }) { Text(if (all) t.fewerCategories else t.moreCategories(hidden)) }
    }
}

private const val CATEGORIES_SHOWN = 6

@Composable
private fun BillForm(state: BudgetState, editing: Bill?) {
    var name by rememberSaveable { mutableStateOf(editing?.name.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(editing?.let { state.money.plain(it.amount_cents) }.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(editing?.category.orEmpty()) }
    var account by rememberSaveable { mutableStateOf(if (editing == null) state.expenseAccount() else editing.account_id) }
    var need by rememberSaveable { mutableStateOf(if (editing == null) true else editing.need) }
    var error by rememberSaveable { mutableStateOf<Problem?>(null) }

    Title(if (editing == null) t.newBill else t.editBill)
    TextField(name, t.billName) { name = it; error = null }
    AmountField(amount, t.amount) { amount = it; error = null }
    TextField(category, t.category) { category = it }
    CategoryChips(category, state) { category = it }
    NeedPicker(need) { need = it }
    AccountPicker(t.account, account, state) { account = it }
    ErrorLine(error)
    SaveButton {
        val cents = state.money.parse(amount)
        error = if (cents == null) Problem.AmountInvalid else state.save {
            if (editing == null) addBill(name, cents, category, account, need)
            else updateBill(editing.id, name, cents, category, account, need)
        }
    }
    if (editing != null) DeleteButton { error = state.save { deleteBill(editing.id) } }
}

@Composable
private fun AffordForm(state: BudgetState) {
    val now = state.open ?: return
    var amount by rememberSaveable { mutableStateOf("") }
    val cents = state.money.parse(amount)?.takeIf { it > 0 }
    val after = now.after(cents ?: 0)
    // La mascotte mostra l'umore che avrebbe dopo la spesa.
    val mood = if (after.summary.availableCents < 0) Mood.Worried else after.mood

    Title(t.canIAfford)
    AmountField(amount, t.price) { amount = it }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (state.mascot) {
            Mascot(mood, Modifier.size(104.dp))
            Spacer(Modifier.width(16.dp))
        }
        if (cents != null) Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(
                when (mood) {
                    Mood.Worried -> t.affordNo
                    Mood.Alert -> t.affordTight
                    else -> t.affordYes
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                if (mood == Mood.Worried) t.shortBy(money(-after.summary.availableCents))
                else t.dailyChange(money(now.summary.dailyCents ?: 0), money(after.summary.dailyCents ?: 0)),
                color = if (mood == Mood.Worried) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Button(
        onClick = { state.sheet = Sheet.NewExpense(amount) },
        modifier = Modifier.fillMaxWidth(),
        enabled = cents != null,
    ) { Text(t.logIt) }
}

@Composable
private fun AccountForm(state: BudgetState, editing: AccountBalance?, inPillar: Long? = null) {
    var name by rememberSaveable { mutableStateOf(editing?.name.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(editing?.let { state.money.plain(it.balanceCents.absoluteValue) }.orEmpty()) }
    var negative by rememberSaveable { mutableStateOf(editing != null && editing.balanceCents < 0) }
    var pillar by rememberSaveable { mutableStateOf(if (editing == null) inPillar else editing.pillarId) }
    var rate by rememberSaveable { mutableStateOf(editing?.interest?.let { state.money.decimal(it.rateBp, 2) }.orEmpty()) }
    val usualTax = t.usualInterestTax
    var tax by rememberSaveable { mutableStateOf(editing?.interest?.let { state.money.decimal(it.taxBp, 2) } ?: usualTax) }
    var error by rememberSaveable { mutableStateOf<Problem?>(null) }

    Title(if (editing == null) t.newAccount else t.editAccount)
    TextField(name, t.billName) { name = it; error = null }
    AmountField(amount, t.balance) { amount = it; error = null }
    Toggle(t.negativeBalance, negative) { negative = it }
    if (state.pillars.size > 1) Picker(t.pillar, state.pillars.map { it.id to it.name }, pillar) { pillar = it }
    Hint(t.balanceHint)
    // Solo per i soldi messi da parte, o se il conto rende già: un conto corrente non ne ha bisogno.
    val canEarn = pillar != null || editing?.interest != null
    if (canEarn) {
        NumberField(rate, t.yearlyRate, "%") { rate = it; error = null }
        if (rate.isNotBlank()) NumberField(tax, t.interestTax, "%") { tax = it; error = null }
        Hint(t.yearlyRateHint)
    }
    ErrorLine(error)
    SaveButton {
        val cents = state.money.parse(amount)?.let { if (negative) -it else it }
        val rateBp = if (canEarn) state.money.parse(rate, 2) else null
        val taxBp = if (tax.isBlank()) 0 else state.money.parse(tax, 2)
        error = when {
            cents == null -> Problem.AmountInvalid
            canEarn && rate.isNotBlank() && (rateBp == null || taxBp == null) -> Problem.RateInvalid
            else -> state.save {
                // Zero vuol dire che non rende.
                val earning = rateBp?.takeIf { it > 0 }
                val kept = if (earning == null) 0 else taxBp!!
                if (editing == null) addAccount(name, cents, state.today, pillar, earning, kept)
                else updateAccount(editing.id, name, cents, state.today, pillar, earning, kept)
            }
        }
    }
    if (editing != null) {
        Hint(t.deleteAccountHint)
        DeleteButton { error = state.save { deleteAccount(editing.id) } }
    }
}

@Composable
private fun IncomeForm(state: BudgetState, editing: Movement?, new: Sheet.NewIncome = Sheet.NewIncome()) {
    val from = new.from
    val salaryNote = t.salaryNote
    var amount by rememberSaveable { mutableStateOf((editing?.amount_cents ?: from?.amount_cents)?.let { state.money.plain(it.absoluteValue) } ?: new.amount) }
    var note by rememberSaveable { mutableStateOf(editing?.note ?: from?.merchant ?: if (new.salary) salaryNote else "") }
    var account by rememberSaveable { mutableStateOf(if (editing != null) editing.to_id else from?.account_id ?: new.account ?: state.incomeAccount()) }
    var date by rememberSaveable(stateSaver = dateSaver) { mutableStateOf(editing?.date ?: from?.date ?: new.date ?: state.today) }
    var error by rememberSaveable { mutableStateOf<Problem?>(null) }

    Title(if (editing == null) t.newIncome else t.editIncome)
    AmountField(amount, t.amount, secret = editing != null || from != null) { amount = it; error = null }
    TextField(note, t.note, t.incomeHint) { note = it }
    Column {
        AccountPicker(t.account, account, state) { account = it }
        if (new.salary && state.accounts.isNotEmpty()) Hint(t.salaryAccountHint)
    }
    DateField(t.date, date, { true }) { date = it; error = null }
    ErrorLine(error)
    SaveButton {
        val cents = state.money.parse(amount)
        error = if (cents == null) Problem.AmountInvalid else state.save {
            if (editing == null) addIncome(cents, date, note, account)
            else updateIncome(editing.id, cents, date, note, account)
            if (from != null) finish(from, account)
        }
    }
    if (editing != null) DeleteButton { error = state.save { deleteMovement(editing.id) } }
}

@Composable
private fun TransferForm(state: BudgetState, editing: Movement?, start: Long?) {
    val model = editing ?: state.lastTransfer()
    var amount by rememberSaveable { mutableStateOf(editing?.let { state.money.plain(it.amount_cents) }.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(editing?.note.orEmpty()) }
    var from by rememberSaveable { mutableStateOf(start ?: model?.from_id ?: state.accounts.getOrNull(0)?.id) }
    var to by rememberSaveable {
        mutableStateOf(model?.to_id?.takeIf { it != from } ?: state.accounts.firstOrNull { it.id != from }?.id)
    }
    var date by rememberSaveable(stateSaver = dateSaver) { mutableStateOf(editing?.date ?: state.today) }
    var error by rememberSaveable { mutableStateOf<Problem?>(null) }

    Title(if (editing == null) t.newTransfer else t.editTransfer)
    Hint(t.transferHint)
    AmountField(amount, t.amount) { amount = it; error = null }
    // Scegliere lo stesso conto da entrambe le parti li scambia.
    AccountPicker(t.from, from, state) { if (it != null && it == to) to = from; from = it; error = null }
    AccountPicker(t.to, to, state) { if (it != null && it == from) from = to; to = it; error = null }
    TextField(note, t.note) { note = it }
    DateField(t.date, date, { true }) { date = it; error = null }
    ErrorLine(error)
    SaveButton {
        val cents = state.money.parse(amount)
        error = if (cents == null) Problem.AmountInvalid else state.save {
            if (editing == null) addTransfer(cents, date, from, to, note)
            else updateTransfer(editing.id, cents, date, from, to, note)
        }
    }
    if (editing != null) DeleteButton { error = state.save { deleteMovement(editing.id) } }
}

@Composable
private fun PillarForm(state: BudgetState, editing: PillarView?) {
    var name by rememberSaveable { mutableStateOf(editing?.name.orEmpty()) }
    var goal by rememberSaveable { mutableStateOf(editing?.goalCents?.let { state.money.plain(it) }.orEmpty()) }
    var error by rememberSaveable { mutableStateOf<Problem?>(null) }

    Title(if (editing == null) t.newPillar else t.editPillar)
    TextField(name, t.billName) { name = it; error = null }
    AmountField(goal, t.goal) { goal = it; error = null }
    ErrorLine(error)
    SaveButton {
        val cents = if (goal.isBlank()) null else state.money.parse(goal)
        error = if (cents == null && goal.isNotBlank()) Problem.AmountInvalid else state.save {
            if (editing == null) addPillar(name, cents) else updatePillar(editing.id!!, name, cents)
        }
    }
    if (editing != null) DeleteButton { error = state.save { deletePillar(editing.id!!) } }
}

private fun MoneyFormat.parsePrice(text: String) = parse(text, decimals + PRICE_EXTRA_DIGITS)

/** I prezzi calcolati, come il costo medio, si mostrano con quattro decimali al massimo. */
private fun MoneyFormat.priceText(price: Long, shown: Int = PRICE_EXTRA_DIGITS): String {
    var unit = 1L
    repeat(PRICE_EXTRA_DIGITS - shown) { unit *= 10 }
    return decimal((price + unit / 2) / unit * unit, decimals + PRICE_EXTRA_DIGITS, decimals)
}

@Composable
private fun HoldingForm(state: BudgetState, editing: Position?, inPillar: Long?) {
    val m = state.money
    val initialQuantity = editing?.quantity?.let { m.decimal(it, QUANTITY_DIGITS) }.orEmpty()
    // Il prezzo di un'obbligazione si scrive in percentuale del valore nominale, come in banca.
    val wasBond = editing?.bond == true
    val initialCost = editing?.averageCost?.let { m.priceText(if (wasBond) it * 100 else it, shown = 2) }.orEmpty()
    val initialPrice = editing?.let { m.priceText(if (wasBond) it.price * 100 else it.price) }.orEmpty()
    var isin by rememberSaveable { mutableStateOf(editing?.isin) }
    var kind by rememberSaveable { mutableStateOf(editing?.kind) }
    val bond = kind == InstrumentKind.Bond
    var name by rememberSaveable { mutableStateOf(editing?.name.orEmpty()) }
    var pillar by rememberSaveable { mutableStateOf(inPillar) }
    var valueOnly by rememberSaveable { mutableStateOf(editing != null && editing.quantity == null) }
    var quantity by rememberSaveable { mutableStateOf(initialQuantity) }
    var cost by rememberSaveable { mutableStateOf(initialCost) }
    var price by rememberSaveable { mutableStateOf(initialPrice) }
    var target by rememberSaveable { mutableStateOf(editing?.targetBp?.let { m.decimal(it, 2) }.orEmpty()) }
    var bought by rememberSaveable { mutableStateOf(false) }
    var paidTotal by rememberSaveable { mutableStateOf("") }
    var account by rememberSaveable { mutableStateOf(state.tradeAccount()) }
    var date by rememberSaveable(stateSaver = dateSaver) { mutableStateOf(state.today) }
    var error by rememberSaveable { mutableStateOf<Problem?>(null) }

    Title(if (editing == null) t.newHolding else t.editHolding)
    if (editing == null) Hint(t.holdingNowHint)
    if (!valueOnly && (state.canQuote || isin != null)) InstrumentPicker(state, isin, kind) { picked ->
        isin = picked?.isin
        kind = picked?.kind
        if (picked != null && name.isBlank()) name = picked.name
        error = null
    }
    TextField(name, t.billName, t.holdingHint) { name = it; error = null }
    Picker(t.pillar, state.pillars.filter { it.id != null }.map { it.id to it.name }, pillar) { pillar = it; error = null }
    if (editing == null) {
        Column {
            Toggle(t.valueOnly, valueOnly) { valueOnly = it }
            Hint(t.valueOnlyHint)
        }
        if (state.accounts.isNotEmpty()) Column {
            Toggle(t.boughtNow, bought) { bought = it; error = null }
            Hint(t.boughtNowHint)
        }
    }
    if (!valueOnly) NumberField(quantity, if (bond) t.nominal else if (bought) t.tradeUnits else t.quantity, secret = true) { quantity = it; error = null }
    val automatic = isin != null && !valueOnly && state.canQuote
    if (bought) {
        AmountField(paidTotal, t.paidTotal) { paidTotal = it; error = null }
        AccountPicker(t.from, account, state) { account = it; error = null }
        DateField(t.date, date, { true }) { date = it; error = null }
    } else if (bond) {
        NumberField(cost, t.averageCost, "%") { cost = it; error = null }
        if (!automatic) NumberField(price, t.unitPrice, "%") { price = it; error = null }
    } else {
        AmountField(cost, if (valueOnly) t.totalPaid else t.averageCost) { cost = it; error = null }
        if (!automatic) AmountField(price, if (valueOnly) t.totalValue else t.unitPrice) { price = it; error = null }
    }
    if (automatic) Hint(t.priceFromExchange)
    NumberField(target, t.target, "%") { target = it; error = null }
    ErrorLine(error)
    SaveButton {
        // Un campo non toccato conserva il valore esatto, non quello arrotondato mostrato qui.
        val units = if (valueOnly) null else if (editing != null && quantity == initialQuantity) editing.quantity
        else m.parse(quantity, QUANTITY_DIGITS)
        fun read(text: String) = m.parsePrice(text)?.let { if (bond) it / 100 else it }
        val paid = if (editing != null && cost == initialCost && bond == wasBond) editing.averageCost else read(cost)
        // In attesa del prezzo di borsa vale quello scritto, o quello pagato.
        val now = if (editing != null && price == initialPrice && bond == wasBond) editing.price
        else read(price) ?: if (automatic) paid ?: 0 else null
        val share = m.parse(target, 2)
        val code = isin.takeIf { !valueOnly }
        val type = kind.takeIf { !valueOnly }
        val total = m.parse(paidTotal)
        error = when {
            !valueOnly && units == null -> Problem.QuantityInvalid
            share == null && target.isNotBlank() -> Problem.TargetInvalid
            bought -> if (total == null) Problem.AmountInvalid
            else state.save { buyHolding(pillar, name, units, total, share, date, account, state.today, code, type) }
            now == null || paid == null && cost.isNotBlank() -> Problem.AmountInvalid
            else -> state.save {
                if (editing == null) addHolding(pillar, name, units, paid, now, share, state.today, code, type)
                else updateHolding(editing.id, pillar, name, units, paid, now, share, state.today, code, type)
            }
        }
    }
    if (editing != null) {
        Hint(t.noHistoryHint)
        DeleteButton { error = state.save { deleteHolding(editing.id) } }
    }
}

/** Collega uno strumento quotato: si cerca per nome o ISIN nell'elenco incluso nell'app, senza usare la rete. */
@Composable
private fun InstrumentPicker(state: BudgetState, isin: String?, kind: InstrumentKind?, onPick: (Instrument?) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    if (isin != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(isin, fontWeight = FontWeight.Bold)
                if (kind != null) Hint(t.instrumentKind(kind))
            }
            TextButton(onClick = { query = ""; onPick(null) }) { Text(t.unlink) }
        }
        return
    }
    val found = remember(query) { state.instruments.search(query) }
    val code = query.trim().uppercase()
    Column {
        TextField(query, t.searchInstrument) { query = it }
        found.forEach { i ->
            Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(i) }.padding(vertical = 10.dp)) {
                Text(i.name)
                Hint(t.instrumentKind(i.kind) + " · " + i.isin)
            }
            HorizontalDivider()
        }
        // Più recente dell'elenco: basta dire di che tipo è.
        if (found.isEmpty() && isIsin(code)) {
            Hint(t.unknownIsin)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InstrumentKind.entries.forEach { k ->
                    FilterChip(false, onClick = { onPick(Instrument(code, "", k)) }, label = { Text(t.instrumentKind(k)) })
                }
            }
        } else {
            Hint(if (found.isEmpty() && query.trim().length >= 3) t.noInstrument else t.searchInstrumentHint)
        }
    }
}

@Composable
private fun TradeForm(state: BudgetState, position: Position, sell: Boolean, editing: Trade?) {
    val m = state.money
    var quantity by rememberSaveable { mutableStateOf(editing?.quantity?.let { m.decimal(it.absoluteValue, QUANTITY_DIGITS) }.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(editing?.let { m.plain(it.amount_cents.absoluteValue) }.orEmpty()) }
    var account by rememberSaveable {
        mutableStateOf(if (editing != null) editing.account_id else state.tradeAccount())
    }
    var date by rememberSaveable(stateSaver = dateSaver) { mutableStateOf(editing?.date ?: state.today) }
    var error by rememberSaveable { mutableStateOf<Problem?>(null) }

    Title((if (editing != null) t.editTrade else if (sell) t.sell else t.buy) + ": " + position.name)
    Hint(t.tradeHint)
    if (position.quantity != null) NumberField(quantity, if (position.bond) t.nominal else t.tradeUnits, secret = true) { quantity = it; error = null }
    AmountField(amount, if (sell) t.receivedTotal else t.paidTotal) { amount = it; error = null }
    AccountPicker(t.account, account, state) { account = it }
    DateField(t.date, date, { true }) { date = it; error = null }
    ErrorLine(error)
    SaveButton {
        val sign = if (sell) -1 else 1
        val cents = m.parse(amount)?.let { it * sign }
        val units = m.parse(quantity, QUANTITY_DIGITS)?.let { it * sign }
        error = when {
            position.quantity != null && units == null -> Problem.QuantityInvalid
            cents == null -> Problem.AmountInvalid
            else -> state.save {
                if (editing == null) addTrade(position.id, cents, units, date, account)
                else updateTrade(editing.id, position.id, cents, units, date, account)
            }
        }
    }
    if (editing != null) DeleteButton { error = state.save { deleteTrade(editing) } }
}

/** Tutti i prezzi in un colpo solo: il gesto di fine mese. */
@Composable
private fun PricesForm(state: BudgetState) {
    val m = state.money
    // Quelli che si aggiornano da soli non vanno scritti.
    val fields = state.positions.filter { !(state.canQuote && it.automatic) }.map { p ->
        p to rememberSaveable(p.id) { mutableStateOf(m.priceText(if (p.bond) p.price * 100 else p.price)) }
    }
    var error by rememberSaveable { mutableStateOf<Problem?>(null) }

    Title(t.updatePrices)
    Hint(t.pricesHint)
    fields.forEach { (p, text) ->
        Column {
            if (p.bond) NumberField(text.value, p.name, "%") { text.value = it; error = null }
            else AmountField(text.value, p.name) { text.value = it; error = null }
            Hint((if (p.quantity == null) t.totalValue else t.unitPrice) + " · " + t.pricedOn(p.pricedOn))
        }
    }
    ErrorLine(error)
    SaveButton {
        val prices = fields.map { (p, text) -> p.id to m.parsePrice(text.value)?.let { if (p.bond) it / 100 else it } }
        error = if (prices.any { it.second == null }) Problem.AmountInvalid else state.save {
            prices.forEach { (id, price) -> updatePrice(id, price!!, state.today) }
        }
    }
}

/** Quanto dell'estratto conto manca nell'app, prima di aggiungerlo ai pagamenti da confermare. */
@Composable
private fun StatementForm(state: BudgetState, statement: Statement) {
    var account by rememberSaveable { mutableStateOf(state.statementAccount ?: state.expenseAccount()) }
    var inverted by rememberSaveable { mutableStateOf(false) }
    val read = remember(statement, inverted) { if (inverted) statement.inverted() else statement }
    val check = remember(read, account, state.pending) { state.check(read, account) }
    val (spent, received) = check.fresh.partition { it.cents < 0 }

    Title(t.statement)
    Hint(t.statementRead(read.rows.size, read.rows.minOf { it.date }, read.rows.maxOf { it.date }))
    AccountPicker(t.account, account, state) { account = it }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(t.statementMissing(check.fresh.size), style = MaterialTheme.typography.titleMedium)
        if (spent.isNotEmpty()) Text(t.statementSpent(spent.size, money(-spent.sumOf { it.cents })))
        if (received.isNotEmpty()) Text(t.statementReceived(received.size, money(received.sumOf { it.cents })))
        if (check.known > 0) Hint(t.statementKnown(check.known))
        if (check.old > 0) Hint(t.statementOld(check.old))
        if (read.skipped > 0) Hint(t.statementSkipped(read.skipped))
    }
    check.fresh.take(PREVIEW).forEach { row ->
        Row {
            Text(row.text.ifEmpty { t.unknownShop } + " · " + t.short(row.date), Modifier.weight(1f))
            Text(money(row.cents), color = signed(row.cents), fontWeight = FontWeight.Bold)
        }
    }
    if (check.fresh.size > PREVIEW) Hint(t.andMore(check.fresh.size - PREVIEW))
    Toggle(t.swapSigns, inverted) { inverted = it }
    if (check.fresh.isEmpty()) Button(onClick = { state.sheet = null }, Modifier.fillMaxWidth()) { Text("OK") }
    else {
        Hint(t.statementNext)
        Button(onClick = { state.importStatement(read, account) }, Modifier.fillMaxWidth()) { Text(t.toEnvelope(check.fresh.size)) }
    }
}

private const val PREVIEW = 4

/** Il saldo della banca contro quello dell'app: la differenza è ciò che è sfuggito. */
@Composable
private fun BalanceForm(state: BudgetState, account: AccountBalance, files: FileActions) {
    var amount by rememberSaveable { mutableStateOf("") }
    var negative by rememberSaveable { mutableStateOf(account.balanceCents < 0) }
    var error by rememberSaveable { mutableStateOf<Problem?>(null) }
    val real = state.money.parse(amount)?.let { if (negative) -it else it }

    Title(t.checkBalance + ": " + account.name)
    Text(t.balanceInApp(money(account.balanceCents)))
    AmountField(amount, t.balanceInBank, secret = false) { amount = it; error = null }
    Toggle(t.negativeBalance, negative) { negative = it; error = null }
    val waiting = state.pending.count { it.account_id == null || it.account_id == account.id }
    if (waiting > 0) Hint(t.balanceWaiting(waiting))
    ErrorLine(error)
    if (real == null) {
        Hint(t.checkBalanceHint)
        return
    }
    val missing = account.balanceCents - real
    if (missing == 0L) {
        Text(t.balanceRight, style = MaterialTheme.typography.titleMedium)
        Button(onClick = { state.sheet = null }, Modifier.fillMaxWidth()) { Text("OK") }
        return
    }
    val gap = state.money.plain(missing.absoluteValue)
    Text(
        if (missing > 0) t.missingSpent(money(missing)) else t.missingReceived(money(-missing)),
        style = MaterialTheme.typography.titleMedium,
    )
    Button(
        onClick = {
            state.sheet = null
            state.statementAccount = account.id
            files.openStatement()
        },
        Modifier.fillMaxWidth(),
    ) { Text(t.findInStatement) }
    OutlinedButton(
        onClick = {
            state.sheet = if (missing > 0) Sheet.NewExpense(gap, account = account.id) else Sheet.NewIncome(amount = gap, account = account.id)
        },
        Modifier.fillMaxWidth(),
    ) { Text(if (missing > 0) t.logAsExpense else t.logAsIncome) }
    TextButton(onClick = { error = state.correctBalance(account, real) }, Modifier.fillMaxWidth()) { Text(t.onlyCorrect) }
}

/** Non compare finché non ci sono conti. Toccare il conto scelto lo toglie. */
@Composable
internal fun AccountPicker(label: String, selected: Long?, state: BudgetState, onPick: (Long?) -> Unit) {
    if (state.accounts.isEmpty()) return
    Picker(label, state.accounts.map { it.id to it.name }, selected) { onPick(if (it == selected) null else it) }
}

@Composable
private fun Picker(label: String, options: List<Pair<Long?, String>>, selected: Long?, onPick: (Long?) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (id, name) ->
                FilterChip(selected = id == selected, onClick = { onPick(id) }, label = { Text(name) })
            }
        }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(label, Modifier.weight(1f))
    Switch(on, onCheckedChange = null)
}

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun DeleteButton(onDelete: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { if (confirm) onDelete() else confirm = true }, modifier = Modifier.fillMaxWidth()) {
        Text(if (confirm) t.confirmDelete else t.delete)
    }
}

@Composable
private fun Title(text: String) =
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)

@Composable
private fun AmountField(value: String, label: String, secret: Boolean = true, onChange: (String) -> Unit) = SecretField(value, secret) { modifier, dots -> OutlinedTextField(
    value, onChange,
    modifier = modifier,
    visualTransformation = dots,
    label = { Text(label) },
    suffix = { Text(LocalMoney.current.symbol) },
    textStyle = MaterialTheme.typography.headlineSmall,
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
) }

/** Con gli importi nascosti si copre ciò che era già registrato, finché non lo si tocca. Quello che si scrive ora resta visibile. */
@Composable
private fun SecretField(value: String, secret: Boolean, field: @Composable (Modifier, VisualTransformation) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val saved = rememberSaveable { value }
    val dots = secret && LocalMoney.current.hidden && !focused && value == saved && value.isNotEmpty()
    field(Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }, if (dots) Dots else VisualTransformation.None)
}

private val Dots = VisualTransformation { text ->
    TransformedText(AnnotatedString(MoneyFormat.DOTS), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = if (offset == 0) 0 else MoneyFormat.DOTS.length
        override fun transformedToOriginal(offset: Int) = if (offset == 0) 0 else text.length
    })
}

@Composable
private fun NumberField(
    value: String, label: String, suffix: String? = null, secret: Boolean = false, onChange: (String) -> Unit,
) = SecretField(value, secret) { modifier, dots -> OutlinedTextField(
    value, onChange,
    modifier = modifier,
    visualTransformation = dots,
    label = { Text(label) },
    suffix = suffix?.let { { Text(it) } },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
) }

@Composable
private fun TextField(value: String, label: String, hint: String? = null, onChange: (String) -> Unit) = OutlinedTextField(
    value, onChange,
    modifier = Modifier.fillMaxWidth(),
    label = { Text(label) },
    placeholder = hint?.let { { Text(it) } },
    singleLine = true,
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
)

@Composable
private fun ErrorLine(error: Problem?) {
    if (error != null) Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Warning, t.error, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.width(8.dp))
        Text(t.problem(error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun SaveButton(onClick: () -> Unit) = Button(onClick, Modifier.fillMaxWidth()) { Text(t.save) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(label: String, date: LocalDate, allowed: (LocalDate) -> Boolean, onPick: (LocalDate) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small) {
        Icon(Icons.Default.DateRange, null, Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, Modifier.weight(1f))
        Text(t.full(date))
    }
    if (!picking) return
    // Il selettore Material lavora in millisecondi UTC a mezzanotte.
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = date.toEpochDays() * DAY_MS,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = allowed(toDate(utcTimeMillis))
        },
    )
    DatePickerDialog(
        onDismissRequest = { picking = false },
        confirmButton = {
            TextButton(onClick = {
                picker.selectedDateMillis?.let { onPick(toDate(it)) }
                picking = false
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { picking = false }) { Text(t.cancel) } },
    ) { DatePicker(picker) }
}

private fun toDate(utcMillis: Long) = LocalDate.fromEpochDays(utcMillis.floorDiv(DAY_MS))
