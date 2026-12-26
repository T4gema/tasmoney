package app.budgetmensile.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.budgetmensile.Mood
import app.budgetmensile.PRICE_EXTRA_DIGITS
import app.budgetmensile.PillarView
import app.budgetmensile.Position
import app.budgetmensile.QUANTITY_DIGITS
import app.budgetmensile.Weight
import app.budgetmensile.gain
import app.budgetmensile.worthChanges
import kotlin.math.absoluteValue
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number

@Composable
fun WorthScreen(state: BudgetState, files: FileActions) = LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
    val noPillars = state.pillars.size < 2
    if (!noPillars || state.accounts.isNotEmpty()) item { WorthCard(state) }
    if (state.positions.isNotEmpty()) item { InvestCard(state, files) }
    if (!noPillars || state.accounts.isNotEmpty()) item { SavingCard(state) }
    if (noPillars) item {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (state.mascot) Mascot(Mood.Calm, Modifier.size(140.dp))
            Spacer(Modifier.height(16.dp))
            Text(t.worthEmpty, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Button(onClick = state::addSuggestedPillars) { Text(t.useSuggested) }
        }
    }
    else items(state.pillars, key = { it.id ?: 0 }) { PillarCard(it, state) }
    item { AddButton(t.newPillar) { state.sheet = Sheet.NewPillar } }
    if (state.worth.isNotEmpty()) {
        item {
            Text(
                t.worthHistory,
                Modifier.padding(top = 16.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                t.worthHistoryHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        itemsIndexed(state.worth, key = { _, m -> "${m.year}-${m.month}" }) { i, m ->
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t.month(m.year, m.month), Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        money(m.totalCents),
                        color = signed(m.totalCents),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    state.worth.getOrNull(i + 1)?.let { Change(m.totalCents - it.totalCents) }
                }
            }
            HorizontalDivider()
        }
    }
}

private val RANGES = listOf(30, 90, 365, null)

@Composable
private fun WorthCard(state: BudgetState) = Column(Modifier.fillMaxWidth().panel().padding(20.dp)) {
    val total = state.pillars.sumOf { it.totalCents }
    Text(t.worthTotal, color = MaterialTheme.colorScheme.onSurfaceVariant)
    BigAmount(total)
    state.worth.getOrNull(1)?.let {
        val change = total - it.totalCents
        Text(t.sinceLastMonth(withSign(change)), color = changeColor(change))
    }
    Spacer(Modifier.height(16.dp))
    Text(t.worthOverTime, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    val all = state.worthPoints
    if (all.size < 2) {
        Text(t.chartStarts, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MoreCharts(state)
        return@Column
    }
    var range by rememberSaveable { mutableStateOf<Int?>(null) }
    val days = all.first().first.daysUntil(all.last().first)
    // Solo i periodi più corti di ciò che si ha: gli altri mostrerebbero lo stesso grafico.
    val ranges = RANGES.filter { it == null || it < days }
    if (ranges.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ranges.forEach { FilterChip(range == it, onClick = { range = it }, label = { Text(t.range(it)) }) }
    }
    val points = all.filter { p -> range?.let { p.first.daysUntil(all.last().first) <= it } ?: true }.takeIf { it.size > 1 } ?: all.takeLast(2)
    val change = points.last().second - points.first().second
    val part = points.first().second.takeIf { it > 0 }?.let { " (" + signedPercent(change * 100.0 / it) + ")" }.orEmpty()
    Text(t.changeIn(withSign(change) + part), color = changeColor(change), style = MaterialTheme.typography.bodyMedium)
    DateLine(points) { money(it) }
    MoreCharts(state)
}

@Composable
private fun MoreCharts(state: BudgetState) =
    OutlinedButton(onClick = { state.screen = Screen.Charts }, Modifier.fillMaxWidth().padding(top = 16.dp)) { Text(t.moreCharts) }

/** Perché il patrimonio cambia: ogni mese a confronto col precedente, quanto si riesce a tenere, entrate e spese. */
@Composable
fun ChartsScreen(state: BudgetState) = LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
    item { ChartCard(t.changeByMonth) { ChangeChart(state) } }
    item { ChartCard(t.savingPower, t.savingPowerHint) { RateChart(state) } }
    if (state.months.isNotEmpty()) item { ChartCard(t.incomeAndSpending) { MonthColumns(state.months) } }
}

@Composable
private fun ChartCard(title: String, hint: String? = null, content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).panel().padding(20.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (hint != null) Small(hint)
        Spacer(Modifier.height(8.dp))
        content()
    }

@Composable
private fun Small(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

private const val MONTHS_SHOWN = 12

/** Il mese scelto a sinistra, il suo valore a destra. */
@Composable
private fun Picked(state: BudgetState, year: Int, month: Int, value: String, cents: Long, detail: String? = null) =
    Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.Bottom) {
        val running = year == state.today.year && month == state.today.month.number
        Text(t.month(year, month) + if (running) ", " + t.monthRunning else "", Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(value, color = changeColor(cents), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }

@Composable
private fun ChangeChart(state: BudgetState) {
    val shown = worthChanges(state.worth, state.months).take(MONTHS_SHOWN).reversed()
    if (shown.isEmpty()) return Small(t.changeNeedsMonths)
    var picked by remember(shown) { mutableStateOf(shown.lastIndex) }
    val m = shown[picked]
    Picked(state, m.year, m.month, withSign(m.cents), m.cents)
    SignedColumns(shown.map { MonthValue(it.year, it.month, it.cents) }, picked) { picked = it }
    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Stat(t.fromSaving, withSign(m.savedCents), Modifier.weight(1f), color = changeColor(m.savedCents))
        Stat(t.fromTheRest, withSign(m.otherCents), Modifier.weight(1f), color = changeColor(m.otherCents))
    }
    Small(t.fromTheRestHint, Modifier.padding(top = 8.dp))
    if (shown.size > 1) Small(t.averageChange(withSign(shown.sumOf { it.cents } / shown.size)), Modifier.padding(top = 4.dp))
}

@Composable
private fun RateChart(state: BudgetState) {
    val shown = state.months.filter { it.savingPercent != null }.take(MONTHS_SHOWN).reversed()
    if (shown.isEmpty()) return Small(t.savingNeedsIncome)
    var picked by remember(shown) { mutableStateOf(shown.lastIndex) }
    val m = shown[picked]
    Picked(state, m.year, m.month, "${m.savingPercent}%", m.savedCents, t.savedOf(money(m.savedCents), money(m.incomeCents)))
    // Un mese con poche entrate può dare -900%: oltre il -100% la colonna si ferma, la cifra no.
    SignedColumns(shown.map { MonthValue(it.year, it.month, it.savingPercent!!.toLong().coerceAtLeast(-100)) }, picked) { picked = it }
    // Sul totale, non sulla media delle percentuali: un mese con poche entrate peserebbe quanto gli altri.
    val done = shown.filter { it.year != state.today.year || it.month != state.today.month.number }
    if (done.isNotEmpty()) {
        val rate = (done.sumOf { it.savedCents } * 100.0 / done.sumOf { it.incomeCents }).roundToInt()
        Small(t.averageRate("$rate%"), Modifier.padding(top = 8.dp))
    }
}

/** Tutti gli strumenti insieme: quanto valgono, quanto hanno reso, e la giornata di borsa. */
@Composable
private fun InvestCard(state: BudgetState, files: FileActions) = Column(Modifier.fillMaxWidth().padding(top = 12.dp).panel().padding(20.dp)) {
    Text(t.investments, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    Text(money(state.positions.sumOf { it.valueCents }), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
    val (automatic, byHand) = state.positions.partition { state.canQuote && it.automatic }
    automatic.filter { it.quoted }.maxByOrNull { it.quotedAt!! }?.let { newest ->
        val changes = automatic.filter { it.pricedOn == newest.pricedOn }.mapNotNull { it.changeCents }
        val label = if (newest.pricedOn == state.today) t.marketAt(t.clock(newest.quotedAt!!)) else t.exchangePrices(newest.pricedOn)
        Text(
            label + if (changes.isEmpty()) "" else ": " + withSign(changes.sum()),
            color = if (changes.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else changeColor(changes.sum()),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    val gain = state.positions.gain()
    if (gain != null) {
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(t.invested, money(gain.investedCents), Modifier.weight(1f))
            Stat(
                if (gain.gainCents < 0) t.loss else t.gain, withSign(gain.gainCents), Modifier.weight(1f),
                detail = gain.percent?.let { signedPercent(it) }, color = changeColor(gain.gainCents),
            )
        }
    }
    if (gain == null || gain.without > 0) Text(
        if (gain == null) t.noCost else t.withoutCost(gain.without), Modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(16.dp))
    if (automatic.isNotEmpty()) {
        OutlinedButton(files.updateQuotes, Modifier.fillMaxWidth(), enabled = !state.updatingQuotes) {
            Text(if (state.updatingQuotes) t.updatingQuotes else t.updateNow)
        }
    }
    if (byHand.isNotEmpty()) {
        OutlinedButton(onClick = { state.sheet = Sheet.Prices }, Modifier.fillMaxWidth()) {
            Text(if (automatic.isEmpty()) t.updatePrices else t.typePrices)
        }
    }
}

@Composable
private fun SavingCard(state: BudgetState) = Column(Modifier.fillMaxWidth().padding(top = 12.dp).panel().padding(20.dp)) {
    Text(t.savingByMonth, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    if (state.months.any { it.savingPercent != null }) SavingColumns(state.months)
    else Text(t.savingNeedsIncome, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PillarCard(pillar: PillarView, state: BudgetState) =
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).panel().padding(bottom = 8.dp)) {
        val total = state.pillars.sumOf { it.totalCents }
        Row(Modifier.padding(start = 16.dp, top = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(pillar.name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                Text(
                    money(pillar.totalCents),
                    color = signed(pillar.totalCents),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                )
            }
            if (total > 0 && pillar.totalCents >= 0) {
                Text(percent(pillar.totalCents * 10_000.0 / total), Modifier.padding(end = 12.dp))
            }
            if (pillar.id != null) {
                IconButton(onClick = { state.sheet = Sheet.EditPillar(pillar) }) {
                    Icon(Icons.Default.Edit, "${t.editPillar}: ${pillar.name}")
                }
            }
        }
        pillar.goalCents?.let { Goal(pillar.totalCents, it) }
        if (pillar.id == null && pillar.accounts.isEmpty()) Note(t.liquidityHint)
        if (pillar.id != null && pillar.accounts.isEmpty() && pillar.positions.isEmpty()) Note(t.emptyPillar)
        // Il peso di ogni voce sul totale del pilastro; con una voce sola sarebbe sempre il 100%.
        val several = pillar.accounts.size + pillar.positions.size > 1
        fun share(cents: Long) = if (several && pillar.totalCents > 0 && cents >= 0) cents.toDouble() / pillar.totalCents else null
        pillar.accounts.forEach { a ->
            val interest = a.interest?.let {
                t.yearly(LocalMoney.current.decimal(it.rateBp, 2) + "%") + " · " + t.perDayNet(money(it.dailyCents))
            }
            Line(a.name, interest, money(a.balanceCents), signed(a.balanceCents), emptyList(), share(a.balanceCents)) { state.screen = Screen.Account(a.id) }
        }
        pillar.positions.forEach { p ->
            val weight = pillar.weight(p)
            Line(
                p.name,
                listOfNotNull(weight?.let { t.weightStatus(it.status) }, if (p.gainCents == null) t.noCost else null)
                    .joinToString(" · ").ifEmpty { null },
                money(p.valueCents),
                MaterialTheme.colorScheme.onSurface,
                listOfNotNull(
                    p.gainCents?.let { it to withPercent(it, p.gainPercent) },
                    p.changeCents?.let { c ->
                        c to (if (p.pricedOn == state.today) t.today else t.short(p.pricedOn)) + " " + withPercent(c, p.changePercent)
                    },
                ),
                share(p.valueCents),
            ) { state.screen = Screen.Holding(p.id) }
        }
        if (pillar.positions.any { it.targetBp != null } && pillar.targetSumBp != 10_000L) {
            Note(t.targetsSum(percent(pillar.targetSumBp.toDouble())))
        }
        if (pillar.id != null) {
            FlowRow(Modifier.padding(start = 4.dp)) {
                AddButton(t.holding, t.newHolding + ": " + pillar.name) { state.sheet = Sheet.NewHolding(pillar.id) }
                AddButton(t.deposit, t.deposit + ": " + pillar.name) { state.sheet = Sheet.NewAccount(pillar.id) }
            }
        }
    }

@Composable
private fun Line(
    name: String, detail: String?, value: String, color: Color, changes: List<Pair<Long, String>>, share: Double?, onClick: () -> Unit,
) = Column(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
) {
    LineText(name, listOfNotNull(share?.let { t.ofPillar(percent(it * 10_000)) }, detail).joinToString(" · ").ifEmpty { null }, value, color, changes)
    if (share != null) {
        Spacer(Modifier.height(6.dp))
        FillBar(share.toFloat(), height = 8)
    }
}

@Composable
private fun LineText(name: String, detail: String?, value: String, color: Color, changes: List<Pair<Long, String>>) = Row(
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(name)
        if (detail != null) {
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Spacer(Modifier.width(12.dp))
    Column(horizontalAlignment = Alignment.End) {
        Text(value, color = color, fontWeight = FontWeight.Bold)
        changes.forEach { (cents, text) -> Text(text, color = changeColor(cents), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun Goal(cents: Long, goal: Long) = Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
    LinearProgressIndicator(
        progress = { (cents.toFloat() / goal).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(12.dp).border(1.5.dp, MaterialTheme.colorScheme.onSurface),
        color = MaterialTheme.colorScheme.onSurface,
        trackColor = Color.Transparent,
        strokeCap = StrokeCap.Butt,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
    Spacer(Modifier.height(4.dp))
    Text(
        if (cents >= goal) t.goalReached + ": " + money(goal) else t.goalProgress(percent(cents * 10_000.0 / goal), money(goal)),
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
fun HoldingScreen(p: Position, state: BudgetState) {
    val pillar = state.pillars.find { it.id == p.pillarId }
    val weight = pillar?.weight(p)
    val entries = state.trades.filter { it.holding_id == p.id }.map { state.entry(it, inAccount = false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Column(Modifier.fillMaxWidth().panel().padding(20.dp)) {
                Text(t.value, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BigAmount(p.valueCents)
                p.quantity?.let {
                    val units = LocalMoney.current.run { secret(decimal(it, QUANTITY_DIGITS)) }
                    Text(
                        if (p.bond) t.ofNominal(units) + " × " + LocalMoney.current.decimal(p.price, PRICE_EXTRA_DIGITS, 2) + "%"
                        else t.units(units) + " × " + price(p.price),
                    )
                }
                Text(
                    when {
                        p.quoted -> t.exchangePrice(p.pricedOn) + if (p.pricedOn == state.today) ", " + t.clock(p.quotedAt!!) else ""
                        state.canQuote && p.automatic -> t.waitingQuote
                        else -> t.pricedOn(p.pricedOn)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val change = p.changeCents
                val changePercent = p.changePercent
                if (change != null && changePercent != null) {
                    Text(
                        t.changeSince(withPercent(change, changePercent), p.previous!!.first),
                        color = changeColor(change),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (pillar != null && pillar.totalCents > 0) {
                    Spacer(Modifier.height(12.dp))
                    val share = p.valueCents.toDouble() / pillar.totalCents
                    Text(pillar.name + ": " + t.ofPillar(percent(share * 10_000)), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(4.dp))
                    FillBar(share.toFloat(), height = 8)
                }
                val gain = p.gainCents
                if (gain != null) {
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Stat(t.invested, money(p.investedCents!!), Modifier.weight(1f))
                        Stat(
                            if (gain < 0) t.loss else t.gain, withSign(gain), Modifier.weight(1f),
                            detail = p.gainPercent?.let { plus(gain) + percent(it * 100) }, color = changeColor(gain),
                        )
                    }
                }
                else Text(
                    t.noCost, Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (weight != null) {
                    HorizontalDivider(Modifier.padding(vertical = 16.dp), thickness = 1.dp)
                    Text(t.amongTargets, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(t.weightOf(percent(weight.actualBp.toDouble()), percent(weight.targetBp.toDouble())))
                    Text(
                        if (weight.status == Weight.Status.OnTarget) t.weightStatus(weight.status)
                        else t.toTarget(money(weight.moveCents.absoluteValue), below = weight.moveCents > 0),
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { state.sheet = Sheet.NewTrade(p, sell = false) }, Modifier.weight(1f)) { Text(t.buy) }
                    OutlinedButton(onClick = { state.sheet = Sheet.NewTrade(p, sell = true) }, Modifier.weight(1f)) {
                        Text(t.sell)
                    }
                }
            }
        }
        val history = p.isin?.let(state::quoteHistory).orEmpty()
        if (history.size > 1) item {
            Column(Modifier.fillMaxWidth().padding(top = 12.dp).panel().padding(16.dp)) {
                Text(t.priceOverTime, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                DateLine(history) {
                    if (p.bond) LocalMoney.current.decimal(it, PRICE_EXTRA_DIGITS, 2) + "%" else price(it)
                }
            }
        }
        if (entries.isNotEmpty()) {
            item { Text(t.trades, Modifier.padding(top = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium) }
            entryItems(entries, state) { "" }
        }
    }
}

@Composable
private fun AddButton(text: String, description: String? = null, onClick: () -> Unit) =
    TextButton(onClick, Modifier.padding(top = 4.dp)) {
        Icon(Icons.Default.Add, description, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text)
    }

@Composable
private fun Note(text: String) = Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Default.Info, null, Modifier.size(16.dp))
    Spacer(Modifier.width(8.dp))
    Text(text, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Change(cents: Long) =
    Text(withSign(cents), color = changeColor(cents), style = MaterialTheme.typography.bodySmall)

@Composable
private fun signedPercent(value: Double) = (value * 100).roundToLong().let { plus(it) + percent(it.toDouble()) }

@Composable
private fun withPercent(cents: Long, value: Double?) = withSign(cents) + value?.let { " (" + signedPercent(it) + ")" }.orEmpty()

/** Verde se cresce, rosso se cala, neutro se è fermo. */
@Composable
private fun changeColor(amount: Long) = when {
    LocalMoney.current.hidden -> MaterialTheme.colorScheme.onSurface
    amount > 0 -> MaterialTheme.colorScheme.tertiary
    amount < 0 -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurface
}

private fun plus(amount: Long) = if (amount > 0) "+" else ""

@Composable
private fun withSign(cents: Long) = (if (LocalMoney.current.hidden) "" else plus(cents)) + money(cents)

@Composable
private fun percent(bp: Double) = LocalMoney.current.percent(bp.roundToLong())

@Composable
private fun price(price: Long): String {
    val m = LocalMoney.current
    val number = m.secret(m.decimal(price, m.decimals + PRICE_EXTRA_DIGITS, m.decimals))
    return if (m.symbolFirst) "${m.symbol}$number" else "$number\u00A0${m.symbol}"
}
