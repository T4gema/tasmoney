package app.budgetmensile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.budgetmensile.AccountBalance
import app.budgetmensile.Mood
import kotlinx.datetime.number

@Composable
fun AccountsScreen(state: BudgetState) = LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
) {
    if (state.accounts.isEmpty()) item {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (state.mascot) Mascot(Mood.Calm, Modifier.size(140.dp))
            Spacer(Modifier.height(16.dp))
            Text(t.accountsEmpty, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { state.sheet = Sheet.NewAccount() }) { Text(t.newAccount) }
        }
    } else {
        item { TotalCard(state) }
        items(state.accounts, key = { "a${it.id}" }) { AccountRow(it, state) }
        item {
            TextButton(onClick = { state.sheet = Sheet.NewAccount() }, Modifier.padding(top = 4.dp)) {
                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(t.newAccount)
            }
        }
    }
    if (state.movements.isNotEmpty()) {
        item {
            Text(
                t.incomeAndTransfers,
                Modifier.padding(top = 16.dp).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
        }
        entryItems(state.movements.map { state.entry(it) }, state) { "" }
    }
}

@Composable
private fun TotalCard(state: BudgetState) = Column(Modifier.fillMaxWidth().panel().padding(20.dp)) {
    Text(t.accountsTotal, color = MaterialTheme.colorScheme.onSurfaceVariant)
    BigAmount(state.accounts.sumOf { it.balanceCents })
    state.months.find { it.year == state.today.year && it.month == state.today.month.number }?.let {
        HorizontalDivider(Modifier.padding(vertical = 16.dp), thickness = 1.dp)
        MonthSummary(it)
    }
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { state.sheet = Sheet.NewIncome() }, Modifier.weight(1f)) { Text(t.income) }
        if (state.accounts.size > 1) {
            OutlinedButton(onClick = { state.sheet = Sheet.NewTransfer() }, Modifier.weight(1f)) { Text(t.transfer) }
        }
    }
}

@Composable
private fun AccountRow(account: AccountBalance, state: BudgetState) = Row(
    Modifier.fillMaxWidth().padding(top = 12.dp).panel()
        .clickable(role = Role.Button) { state.screen = Screen.Account(account.id) }
        .padding(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(account.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    Text(
        money(account.balanceCents),
        color = signed(account.balanceCents),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
    )
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
}

@Composable
fun AccountScreen(account: AccountBalance, state: BudgetState, files: FileActions) {
    val entries = state.entriesOf(account.id)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Column(Modifier.fillMaxWidth().panel().padding(20.dp)) {
                Text(t.balance, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BigAmount(account.balanceCents)
                account.interest?.let { i ->
                    val rate = LocalMoney.current.decimal(i.rateBp, 2) + "%"
                    Text(t.yearly(rate) + " · " + t.perDayNet(money(i.dailyCents)), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        t.earnedSince(money(i.earnedCents), i.since),
                        color = if (i.earnedCents > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (state.accounts.size > 1) {
                    Spacer(Modifier.height(16.dp))
                    OutlinedButton(onClick = { state.sheet = Sheet.NewTransfer(account.id) }, Modifier.fillMaxWidth()) {
                        Text(t.transferFromHere)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(t.missingExpenses, style = MaterialTheme.typography.titleSmall)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { state.sheet = Sheet.CheckBalance(account.id) }, Modifier.weight(1f)) {
                        Text(t.checkBalance, textAlign = TextAlign.Center)
                    }
                    OutlinedButton(
                        onClick = {
                            state.statementAccount = account.id
                            files.openStatement()
                        },
                        Modifier.weight(1f),
                    ) { Text(t.importStatement, textAlign = TextAlign.Center) }
                }
            }
        }
        entryItems(entries, state) { t.emptyAccount }
    }
}
