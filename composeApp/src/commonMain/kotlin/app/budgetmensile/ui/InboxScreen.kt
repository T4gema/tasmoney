package app.budgetmensile.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.budgetmensile.Mood
import app.budgetmensile.SCREENSHOT
import app.budgetmensile.db.Pending

/** Pagamenti letti da notifiche e screenshot. Nulla si registra senza un tocco. */
@Composable
fun InboxScreen(state: BudgetState) = LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    if (state.pending.isEmpty()) item {
        Column(Modifier.fillMaxWidth().padding(vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (state.mascot) Mascot(Mood.Calm, Modifier.size(140.dp))
            Spacer(Modifier.height(16.dp))
            Text(t.inboxEmpty, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val screenshots = state.pending.filter { it.source_id == SCREENSHOT }
    if (screenshots.isNotEmpty() && state.accounts.isNotEmpty()) item {
        AccountPicker(t.screenshotAccount, state.accountOf(screenshots.first()), state) { state.accountForSource(SCREENSHOT, it) }
    }
    val certain = state.certain().size
    if (certain > 1) item {
        Button(onClick = state::registerAll, Modifier.fillMaxWidth()) { Text(t.registerAll(certain)) }
    }
    items(state.pending, key = { it.id }) { PendingCard(it, state) }
}

@Composable
private fun PendingCard(p: Pending, state: BudgetState) = Column(Modifier.fillMaxWidth().panel().padding(16.dp)) {
    val income = p.amount_cents < 0
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(p.merchant.ifEmpty { if (income) t.income else t.unknownShop }, style = MaterialTheme.typography.titleMedium)
            Text(
                listOfNotNull(
                    t.relative(p.date, state.today),
                    p.source_name.takeIf { p.source_id != SCREENSHOT },
                    state.accountName(state.accountOf(p)),
                    if (income) null else state.categoryFor(p.merchant),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            (if (income) "+" else "") + money(if (income) -p.amount_cents else p.amount_cents),
            color = if (income) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
        )
    }
    if (state.maybeDuplicate(p)) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Warning, null, Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(t.maybeDuplicate, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(12.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { state.register(p) }) { Text(if (income) t.asIncome else t.register) }
        if (income) OutlinedButton(onClick = { state.register(p, refund = true) }) { Text(t.asRefund) }
        OutlinedButton(
            onClick = { state.sheet = if (income) Sheet.NewIncome(from = p) else Sheet.NewExpense(from = p) },
        ) { Text(t.edit) }
        TextButton(onClick = { state.dismiss(p) }) { Text(t.discard) }
        if (p.source_id != SCREENSHOT) {
            TextButton(onClick = { state.block(p.source_id, true) }) { Text(t.exclude(p.source_name)) }
        }
    }
}
