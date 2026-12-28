package app.budgetmensile.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.budgetmensile.MonthFlow
import app.budgetmensile.Mood
import app.budgetmensile.Summary
import app.budgetmensile.db.Period

@Composable
fun HomeScreen(state: BudgetState) {
    val view = state.open ?: return Welcome(state)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
    ) {
        if (view.summary.expired) item { ExpiredCard(view.period, state) }
        if (state.pending.isNotEmpty()) item { InboxCard(state) }
        if (state.canOfferNotifications) item { NotificationsCard(state) }
        item { SummaryCard(view, state) }
        item { BillsRow(view, state) }
        if (state.planTips) item { PlanCard(view, state) }
        val categories = view.expenses.groupBy { it.category }.mapValues { (_, l) -> l.sumOf { it.amount_cents } }
            .filterValues { it > 0 }.entries.sortedByDescending { it.value }
        if (categories.isNotEmpty()) item { CategoryCard(categories.map { it.key to it.value }) }
        if (view.expenses.isNotEmpty()) item {
            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t.recent, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { state.screen = Screen.Expenses }) { Text(t.seeAll(view.expenses.size)) }
            }
        }
        entryItems(view.expenses.take(RECENT).map(state::entry), state) { t.emptyPeriod }
    }
}

private const val RECENT = 5
private const val TOP_CATEGORIES = 5

@Composable
fun ExpensesScreen(state: BudgetState) = LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
) {
    entryItems(state.open?.expenses.orEmpty().map(state::entry), state) { t.emptyPeriod }
}

@Composable
private fun InboxCard(state: BudgetState) = Row(
    Modifier.fillMaxWidth().padding(bottom = 12.dp).panel()
        .clickable(role = Role.Button) { state.visit(Screen.Inbox) }.padding(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(Icons.Default.Notifications, null)
    Spacer(Modifier.width(12.dp))
    Text(t.inboxCount(state.pending.size), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
}

/** La lettura è attiva da subito, ma Android vuole che sia l'utente a concederla, una volta sola. */
@Composable
private fun NotificationsCard(state: BudgetState) = Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).panel().padding(16.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Notifications, null)
        Spacer(Modifier.width(12.dp))
        Text(t.offerNotifications, style = MaterialTheme.typography.titleMedium)
    }
    Text(t.readNotificationsHint, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { state.explainNotifications = true }) { Text(t.allow) }
        TextButton(onClick = { state.enableNotifications(false) }) { Text(t.noThanks) }
    }
}

@Composable
private fun CategoryCard(all: List<Pair<String?, Long>>) =
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).panel().padding(20.dp)) {
        Text(t.whereItGoes, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        val top = all.take(if (all.size == TOP_CATEGORIES + 1) all.size else TOP_CATEGORIES)
        val rest = all.drop(top.size).sumOf { it.second }
        BarList(top.map { (it.first ?: t.noCategory) to it.second } + if (rest > 0) listOf(t.otherCategories to rest) else emptyList())
    }

/** Un'idea per dividere lo stipendio in tre, accanto a com'è andata davvero. Non cambia quanto resta da spendere. */
@Composable
private fun PlanCard(view: PeriodView, state: BudgetState) =
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).panel().padding(20.dp)) {
        val p = view.plan
        if (p == null) {
            Text(t.splitTitle, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            SplitBar(listOf(50 to Tone.Full, 30 to Tone.Dots, 20 to Tone.Stripes))
            Spacer(Modifier.height(8.dp))
            Text(t.splitMissing, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { state.sheet = Sheet.NewIncome(view.period.start_date, salary = true) }, Modifier.fillMaxWidth()) {
                Text(t.addSalary)
            }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                t.split(money(p.incomeCents)),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            IconButton(onClick = { state.sheet = Sheet.EditPlan }) { Icon(Icons.Default.Edit, t.editPlan) }
        }
        SplitBar(listOf(p.plan.needs to Tone.Full, p.plan.wants to Tone.Dots, p.plan.savings to Tone.Stripes))
        PlanRow(t.needs, p.plan.needs, p.needsCents, p.needsTarget, Tone.Full)
        PlanRow(t.wants, p.plan.wants, p.wantsCents, p.wantsTarget, Tone.Dots)
        PlanRow(t.savings, p.plan.savings, p.savedCents, p.savingsTarget, Tone.Stripes)
        Text(
            t.splitHint,
            Modifier.padding(top = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (p.unsortedCount > 0) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { state.sheet = Sheet.SortExpenses }, Modifier.fillMaxWidth()) {
                Text(t.toSort(p.unsortedCount, money(p.unsortedCents)))
            }
        }
    }

/** Solo un confronto: superare la quota proposta non è un errore, quindi niente rosso. */
@Composable
private fun PlanRow(name: String, percent: Int, cents: Long, target: Long, fill: Tone) {
    Spacer(Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Swatch(fill)
        Spacer(Modifier.width(8.dp))
        Text("$name $percent%", Modifier.weight(1f), fontWeight = FontWeight.Bold)
        Text(t.ofTarget(money(cents), money(target)), style = MaterialTheme.typography.bodyMedium)
    }
    Spacer(Modifier.height(6.dp))
    FillBar(if (target > 0) cents.toFloat() / target else if (cents > 0) 1f else 0f, fill)
}

@Composable
private fun Welcome(state: BudgetState) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
) {
    if (state.mascot) Mascot(Mood.Calm, Modifier.size(180.dp))
    Spacer(Modifier.height(24.dp))
    Text(t.welcomeTitle, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    Text(
        t.welcomeText,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(24.dp))
    Button(onClick = { state.sheet = Sheet.NewPeriod }) { Text(t.firstPeriod) }
}

@Composable
private fun ExpiredCard(period: Period, state: BudgetState) = Box(Modifier.fillMaxWidth().padding(bottom = 12.dp).panel()) {
    Column(Modifier.padding(16.dp)) {
        Text(t.didPayArrive, style = MaterialTheme.typography.titleMedium)
        Text(
            t.expectedOn(period.next_payday),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { state.sheet = Sheet.NewPeriod }) { Text(t.newPeriod) }
            TextButton(onClick = { state.sheet = Sheet.EditPeriod }) { Text(t.changeDate) }
        }
    }
}

@Composable
private fun SummaryCard(view: PeriodView, state: BudgetState) {
    val s = view.summary
    var line by rememberSaveable { mutableStateOf(0) }
    HeroPanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (s.reservedCents > 0) t.free else t.left, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BigAmount(s.availableCents)
                s.dailyCents?.let { Text(t.perDayUntilPay(money(it), s.daysLeft), style = MaterialTheme.typography.bodyMedium) }
            }
            if (state.mascot) {
                Spacer(Modifier.width(12.dp))
                Mascot(view.mood, Modifier.size(120.dp), onPoke = { line++ })
            }
        }
        if (state.mascot) {
            // Prima un consiglio sui tuoi numeri, se c'è; poi una battuta diversa ogni giorno e a ogni tocco.
            val hidden = state.hideAmounts
            val jokes = if (hidden) t.hidingLines else t.lines(view.mood)
            val lines = listOfNotNull(if (state.planTips && !hidden) advice(view) else null) + List(jokes.size) { jokes[(it + state.today.day) % jokes.size] }
            Text(
                lines[line % lines.size],
                Modifier.padding(top = 4.dp).fillMaxWidth()
                    .border(1.5.dp, MaterialTheme.colorScheme.onSurface, SpeechBubble)
                    .padding(start = 16.dp, end = 16.dp, top = SpeechBubble.Tail + 8.dp, bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(16.dp))
        BudgetBar(s)
        Text(
            t.spentOf(money(s.spentCents), money(s.budgetCents)),
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        MoodLine(view.mood)
        Spacer(Modifier.height(12.dp))
        if (!s.expired) {
            OutlinedButton(onClick = { state.sheet = Sheet.Afford }, modifier = Modifier.fillMaxWidth()) { Text(t.canIAfford) }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { state.sheet = Sheet.NewPeriod }) { Text(t.newPeriod) }
                TextButton(onClick = { state.sheet = Sheet.EditPeriod }) { Text(t.edit) }
            }
        }
    }
}

@Composable
private fun advice(view: PeriodView): String? {
    val p = view.plan ?: return null
    if (view.mood == Mood.Worried || view.mood == Mood.Asleep) return null
    return when {
        p.wantsCents > p.wantsTarget -> t.adviceWants(money(p.wantsCents - p.wantsTarget))
        p.savedCents >= p.savingsTarget && p.savingsTarget > 0 -> t.adviceSaved
        p.needsCents + p.wantsCents + p.savedCents == 0L ->
            t.adviceSplit(money(p.needsTarget), money(p.wantsTarget), money(p.savingsTarget))
        p.savingsTarget > 0 -> t.adviceSave(money(p.savingsTarget - p.savedCents))
        else -> null
    }
}

/** Sempre visibile: è ciò che rende vera la cifra al giorno. */
@Composable
private fun BillsRow(view: PeriodView, state: BudgetState) = Box(
    Modifier.fillMaxWidth().padding(top = 12.dp).panel()
        .clickable(role = Role.Button) { state.screen = Screen.Bills },
) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t.bills, style = MaterialTheme.typography.titleMedium)
            Text(
                when {
                    state.bills.isEmpty() -> t.billsHint
                    view.summary.reservedCents == 0L -> t.billsAllPaid
                    else -> t.billsDue(money(view.summary.reservedCents))
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

@Composable
fun BillsScreen(state: BudgetState) = LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = 96.dp),
) {
    if (state.bills.isEmpty()) item {
        Text(
            t.billsEmpty,
            Modifier.fillMaxWidth().padding(32.dp),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    items(state.bills, key = { it.id }) { bill ->
        ListItem(
            supportingContent = { Text(money(bill.amount_cents)) },
            trailingContent = {
                val open = state.open
                when {
                    open == null -> Unit
                    bill.id in open.paidBills -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t.paid)
                    }
                    else -> OutlinedButton(
                        onClick = {
                            state.save { payBill(bill.id, state.today) }?.let { state.message = state.strings.problem(it) }
                        },
                    ) { Text(t.pay) }
                }
            },
            modifier = Modifier.clickable(onClickLabel = t.edit, role = Role.Button) {
                state.sheet = Sheet.EditBill(bill)
            },
        ) { Text(bill.name) }
    }
}

/** Rosso solo se negativo, altrimenti neutro. Neutro anche quando gli importi sono nascosti. */
@Composable
internal fun signed(cents: Long) =
    if (cents < 0 && !LocalMoney.current.hidden) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface

@Composable
internal fun BigAmount(cents: Long) = Text(
    money(cents),
    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black),
    color = signed(cents),
    maxLines = 1,
    autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = 40.sp),
)

@Composable
internal fun BudgetBar(s: Summary) = LinearProgressIndicator(
    progress = {
        if (s.budgetCents == 0L) (if (s.spentCents > 0) 1f else 0f)
        else (s.spentCents.toFloat() / s.budgetCents).coerceIn(0f, 1f)
    },
    modifier = Modifier.fillMaxWidth().height(14.dp).border(1.5.dp, MaterialTheme.colorScheme.onSurface),
    color = LocalAccents.current.disc?.takeIf { s.remainingCents >= 0 } ?: signed(s.remainingCents),
    trackColor = Color.Transparent,
    strokeCap = StrokeCap.Butt,
    gapSize = 0.dp,
    drawStopIndicator = {},
)

@Composable
private fun MoodLine(mood: Mood) {
    val icon = when (mood) {
        Mood.Calm -> Icons.Default.CheckCircle
        Mood.Alert -> Icons.Default.Info
        Mood.Worried -> Icons.Default.Warning
        Mood.Asleep -> Icons.Default.DateRange
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(t.mood(mood), fontWeight = if (mood == Mood.Worried) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
internal fun Stat(
    label: String,
    value: String,
    modifier: Modifier,
    detail: String? = null,
    color: Color = MaterialTheme.colorScheme.onSurface,
) = Column(modifier) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        value,
        color = color,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 16.sp),
    )
    if (detail != null) {
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun LazyListScope.entryItems(entries: List<Entry>, state: BudgetState, empty: @Composable () -> String) {
    if (entries.isEmpty()) item {
        Text(
            empty(),
            Modifier.fillMaxWidth().padding(32.dp),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    entries.groupBy { it.date }.forEach { (date, sameDay) ->
        item(key = date.toString()) {
            Text(
                t.relative(date, state.today),
                Modifier.padding(start = 4.dp, top = 20.dp, bottom = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(sameDay, key = { it.key }) { e ->
            ListItem(
                supportingContent = e.detail?.let { { Text(it) } },
                trailingContent = {
                    Text(
                        (if (e.plus) "+" else "") + money(if (e.loss) -e.cents else e.cents),
                        color = when {
                            e.gain -> MaterialTheme.colorScheme.tertiary
                            e.loss -> MaterialTheme.colorScheme.error
                            else -> Color.Unspecified
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                modifier = Modifier.clickable(onClickLabel = t.edit, role = Role.Button) { state.sheet = e.sheet },
            ) { Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
fun HistoryScreen(state: BudgetState) {
    var periods by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!periods, onClick = { periods = false }, label = { Text(t.months) })
                FilterChip(periods, onClick = { periods = true }, label = { Text(t.periods) })
            }
        }
        if (if (periods) state.closed.isEmpty() else state.months.isEmpty()) item {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 64.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (state.mascot) Mascot(Mood.Asleep, Modifier.size(140.dp))
                Spacer(Modifier.height(16.dp))
                Text(if (periods) t.emptyHistory else t.emptyMonths, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!periods && state.months.isNotEmpty()) item {
            Column(Modifier.fillMaxWidth().panel().padding(16.dp)) {
                Text(t.incomeVsSpent, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                MonthColumns(state.months)
            }
        }
        if (periods) items(state.closed, key = { it.period.id }) { view ->
            Box(
                Modifier.fillMaxWidth().panel()
                    .clickable(role = Role.Button) { state.screen = Screen.Detail(view.period.id) },
            ) {
                ClosedSummary(view, showDates = true)
            }
        } else items(state.months, key = { "${it.year}-${it.month}" }) {
            Column(Modifier.fillMaxWidth().panel().padding(16.dp)) { MonthSummary(it) }
        }
    }
}

/** Entrate, spese e risparmio di un mese di calendario. */
@Composable
internal fun MonthSummary(m: MonthFlow) {
    Text(t.month(m.year, m.month), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Stat(
            t.monthIncome, money(m.incomeCents), Modifier.weight(1f),
            color = if (m.incomeCents > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
        )
        Stat(t.monthSpent, money(m.spentCents), Modifier.weight(1f), color = signed(-m.spentCents))
        // Senza entrate registrate il risparmio non direbbe nulla.
        Stat(
            t.monthSaved,
            if (m.savingPercent == null) "—" else money(m.savedCents),
            Modifier.weight(1f),
            detail = m.savingPercent?.let { t.savingRate(it) },
            color = if (m.savingPercent == null) MaterialTheme.colorScheme.onSurface else signed(m.savedCents),
        )
    }
}

@Composable
fun DetailScreen(view: PeriodView, state: BudgetState) = LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
) {
    item { Box(Modifier.fillMaxWidth().panel()) { ClosedSummary(view, showDates = false) } }
    entryItems(view.expenses.map(state::entry), state) { t.emptyPeriod }
}

@Composable
private fun ClosedSummary(view: PeriodView, showDates: Boolean) = Column(Modifier.padding(16.dp)) {
    val s = view.summary
    if (showDates) {
        Text(t.period(view.period), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
    }
    BudgetBar(s)
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Stat(t.budget, money(s.budgetCents), Modifier.weight(1f))
        Stat(t.spent, money(s.spentCents), Modifier.weight(1f), color = signed(-s.spentCents))
        Stat(if (s.remainingCents < 0) t.over else t.leftover, money(s.remainingCents), Modifier.weight(1f), color = signed(s.remainingCents))
    }
}
