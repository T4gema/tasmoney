package app.budgetmensile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.budgetmensile.Mood
import app.budgetmensile.Plan
import app.budgetmensile.Summary

const val GUIDE_PAGES = 7

/** La guida: al primo avvio e dalle impostazioni. Gli esempi non toccano i dati; gli interruttori sono quelli veri. */
@Composable
internal fun Guide(state: BudgetState, files: FileActions) = Surface(Modifier.fillMaxSize()) {
    val page = state.guidePage ?: return@Surface
    val pager = rememberPagerState(page) { GUIDE_PAGES }
    LaunchedEffect(page) { if (pager.currentPage != page || pager.isScrollInProgress) pager.animateScrollToPage(page) }
    // Sfogliata con il dito.
    LaunchedEffect(pager.settledPage) { if (state.guidePage != null) state.guidePage = pager.settledPage }
    val last = page == GUIDE_PAGES - 1
    // Gli importi di esempio si leggono anche con l'occhio chiuso.
    CompositionLocalProvider(LocalMoney provides state.money) {
        Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.End) {
                TextButton(onClick = state::skipGuide) { Text(if (state.guideDone) t.close else t.skip) }
            }
            HorizontalPager(pager, Modifier.weight(1f).widthIn(max = 640.dp)) { index ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    when (index) {
                        0 -> HelloPage(state)
                        1 -> BudgetPage(state)
                        2 -> PlanPage(state)
                        3 -> PaymentsPage(state)
                        4 -> AccountsPage()
                        5 -> MissingPage()
                        6 -> PrivacyPage(state, files)
                    }
                }
            }
            Dots(page)
            Row(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (page > 0) OutlinedButton(onClick = state::back, Modifier.weight(1f)) { Text(t.back) }
                Button(onClick = { if (last) state.endGuide() else state.guidePage = page + 1 }, Modifier.weight(1f)) {
                    Text(if (!last) t.next else if (state.guideDone || state.open != null) t.done else t.letsGo)
                }
            }
        }
    }
}

@Composable
private fun Dots(page: Int) {
    val step = t.guideStep(page + 1, GUIDE_PAGES)
    Row(Modifier.padding(top = 8.dp).clearAndSetSemantics { contentDescription = step }, Arrangement.spacedBy(8.dp)) {
        repeat(GUIDE_PAGES) {
            val color = if (it == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Box(Modifier.size(8.dp).background(color, CircleShape))
        }
    }
}

@Composable
private fun Heading(title: String, text: String) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Il riquadro da toccare. */
@Composable
private fun Example(content: @Composable ColumnScope.() -> Unit) = Column {
    Text(t.example, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.labelMedium)
    Column(Modifier.fillMaxWidth().panel().padding(16.dp), Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun AmountRow(name: String, cents: Long, bold: Boolean = false) = Row {
    val weight = if (bold) FontWeight.Black else null
    Text(name, Modifier.weight(1f), fontWeight = weight)
    Text(money(cents), fontWeight = weight)
}

@Composable
private fun HelloPage(state: BudgetState) = Column(
    Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally,
) {
    var pokes by rememberSaveable { mutableStateOf(0) }
    if (state.mascot) {
        Mascot(Mood.Calm, Modifier.size(200.dp), onPoke = { pokes++ })
        val lines = t.lines(Mood.Calm)
        Text(if (pokes == 0) t.guidePoke else lines[(pokes - 1) % lines.size], fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
    Text(
        if (state.mascot) t.guideHello else t.guideHelloPlain, Modifier.semantics { heading() },
        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
    )
    Text(t.guideHelloText, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

private const val BUDGET = 120_000L
private const val DAYS = 24

@Composable
private fun BudgetPage(state: BudgetState) {
    var spent by rememberSaveable { mutableStateOf(0L) }
    val s = Summary(BUDGET, spent, DAYS)
    Heading(t.guideBudget, t.guideBudgetText)
    Example {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t.left, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BigAmount(s.availableCents)
                Text(t.perDayUntilPay(money(s.dailyCents ?: 0), DAYS), style = MaterialTheme.typography.bodyMedium)
            }
            if (state.mascot) {
                Spacer(Modifier.width(12.dp))
                val mood = if (s.remainingCents < 0) Mood.Worried else if (s.remainingCents * 4 < BUDGET * 3) Mood.Alert else Mood.Calm
                Mascot(mood, Modifier.size(96.dp))
            }
        }
        BudgetBar(s)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(t.guideCoffee to 150L, t.guideGroceries to 6_000L, t.guidePhone to 70_000L).forEach { (name, cents) ->
                OutlinedButton(onClick = { spent += cents }) { Text("$name ${money(cents)}") }
            }
            if (spent > 0) TextButton(onClick = { spent = 0 }) { Text(t.startAgain) }
        }
    }
}

@Composable
private fun PlanPage(state: BudgetState) {
    var pay by rememberSaveable { mutableStateOf(150_000L) }
    val plan = Plan()
    Heading(t.guidePlan, t.guidePlanText)
    Example {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(100_000L, 150_000L, 250_000L).forEach {
                FilterChip(pay == it, onClick = { pay = it }, label = { Text(money(it)) })
            }
        }
        SplitBar(listOf(plan.needs to Tone.Full, plan.wants to Tone.Dots, plan.savings to Tone.Stripes))
        Share(t.needs, plan.needs, t.needsHint, plan.needsOf(pay), Tone.Full)
        Share(t.wants, plan.wants, t.wantsHint, plan.wantsOf(pay), Tone.Dots)
        Share(t.savings, plan.savings, t.guideSavingsHint, plan.savingsOf(pay), Tone.Stripes)
    }
    Text(t.guidePlanWhy, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Box(Modifier.panel()) { SwitchItem(t.planTips, null, state.planTips, transparent = true, onChange = state::enablePlanTips) }
}

@Composable
private fun Share(name: String, percent: Int, hint: String, cents: Long, tone: Tone) = Row(verticalAlignment = Alignment.CenterVertically) {
    Swatch(tone)
    Spacer(Modifier.width(8.dp))
    Column(Modifier.weight(1f)) {
        Text("$name $percent%", fontWeight = FontWeight.Bold)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(money(cents), Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold)
}

@Composable
private fun PaymentsPage(state: BudgetState) {
    // 0 da decidere, 1 registrata, 2 scartata.
    var choice by rememberSaveable { mutableStateOf(0) }
    Heading(t.guidePayments, if (state.canReadNotifications) t.guidePaymentsText else t.guideScreenshotsText)
    Example {
        Row {
            Text(t.guideShop, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(money(-1_250), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Black)
        }
        if (choice == 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { choice = 1 }) { Text(t.register) }
            TextButton(onClick = { choice = 2 }) { Text(t.discard) }
        } else {
            Text(if (choice == 1) t.guideLogged else t.guideDiscarded)
            TextButton(onClick = { choice = 0 }) { Text(t.startAgain) }
        }
    }
    if (state.canReadNotifications) {
        Text(t.guideNoNotice, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.readsNotifications) Text(t.guideReading, fontWeight = FontWeight.Bold)
        else Button(onClick = { state.enableNotifications(true) }, Modifier.fillMaxWidth()) { Text(t.readNotifications, textAlign = TextAlign.Center) }
    }
}

private const val MOVED = 10_000L

@Composable
private fun AccountsPage() {
    var current by rememberSaveable { mutableStateOf(100_000L) }
    val total = 150_000L
    Heading(t.guideAccounts, t.guideAccountsText)
    Example {
        AmountRow(t.guideCurrent, current)
        AmountRow(t.guideSavings, total - current)
        AmountRow(t.guideTotal, total, bold = true)
        Spacer(Modifier.height(4.dp))
        if (current > 0) OutlinedButton(onClick = { current -= MOVED }) { Text(t.guideMove(money(MOVED))) }
        else TextButton(onClick = { current = 100_000 }) { Text(t.startAgain) }
    }
}

/** Prima si scopre quanto manca, poi che cosa. */
@Composable
private fun MissingPage() {
    var step by rememberSaveable { mutableStateOf(0) }
    val inApp = 85_000L
    val inBank = 81_200L
    Heading(t.guideMissing, t.guideMissingText)
    Example {
        AmountRow(t.guideInApp, inApp)
        AmountRow(t.balanceInBank, inBank)
        when (step) {
            0 -> OutlinedButton(onClick = { step = 1 }) { Text(t.checkBalance) }
            1 -> {
                Text(t.missingSpent(money(inApp - inBank)), fontWeight = FontWeight.Black)
                OutlinedButton(onClick = { step = 2 }) { Text(t.importStatement) }
            }
            else -> {
                Text(t.statementKnown(24), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row {
                    Text(t.guideGym, Modifier.weight(1f), fontWeight = FontWeight.Black)
                    Text(money(inBank - inApp), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Black)
                }
                Text(t.guideFound)
                TextButton(onClick = { step = 0 }) { Text(t.startAgain) }
            }
        }
    }
    Text(t.guideStatementHow, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PrivacyPage(state: BudgetState, files: FileActions) {
    var hidden by rememberSaveable { mutableStateOf(false) }
    Heading(t.guidePrivacy, t.guidePrivacyText)
    Example {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CompositionLocalProvider(LocalMoney provides state.money.copy(hidden = hidden)) {
                Box(Modifier.weight(1f)) { BigAmount(BUDGET) }
                if (state.mascot) Mascot(Mood.Calm, Modifier.padding(start = 12.dp).size(88.dp))
            }
            EyeButton(hidden) { hidden = !hidden }
        }
    }
    Box(Modifier.panel()) { LockSwitch(state, files, transparent = true) }
    Text(t.guideEnd, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
