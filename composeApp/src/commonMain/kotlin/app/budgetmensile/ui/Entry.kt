package app.budgetmensile.ui

import app.budgetmensile.db.Expense
import app.budgetmensile.db.Movement
import app.budgetmensile.db.Trade
import app.budgetmensile.QUANTITY_DIGITS
import app.budgetmensile.isTransfer
import kotlin.math.absoluteValue
import kotlin.time.Instant
import kotlinx.datetime.LocalDate

/** Una riga in un elenco di spese e movimenti. */
data class Entry(
    val key: String,
    val date: LocalDate,
    val createdAt: Instant,
    val title: String,
    val detail: String?,
    val cents: Long,
    val plus: Boolean,
    /** Soldi arrivati da fuori, in verde: entrate e rimborsi, non i giroconti. */
    val gain: Boolean,
    /** Soldi spesi, in rosso. Giroconti e acquisti di strumenti restano neutri: il patrimonio non cala. */
    val loss: Boolean,
    val sheet: Sheet,
)

fun BudgetState.entry(e: Expense) = Entry(
    "e${e.id}", e.date, e.created_at,
    title = e.note.ifEmpty { strings.expense },
    detail = listOfNotNull(e.category, accountName(e.account_id)).joinToString(" · ").ifEmpty { null },
    cents = e.amount_cents.absoluteValue,
    plus = e.amount_cents < 0,
    gain = e.amount_cents < 0,
    loss = e.amount_cents > 0,
    sheet = Sheet.EditExpense(e),
)

/** Visto da [accountId], un giroconto in arrivo ha il segno più. */
fun BudgetState.entry(m: Movement, accountId: Long? = null) = Entry(
    "m${m.id}", m.date, m.created_at,
    title = m.note.ifEmpty { if (m.isTransfer) strings.transfer else strings.income },
    detail = if (m.isTransfer) "${accountName(m.from_id)} → ${accountName(m.to_id)}" else accountName(m.to_id),
    cents = m.amount_cents,
    plus = !m.isTransfer || m.to_id == accountId,
    gain = !m.isTransfer,
    loss = false,
    sheet = Sheet.EditMovement(m),
)

/** Nel conto conta lo strumento, nello strumento contano quote e conto. */
fun BudgetState.entry(x: Trade, inAccount: Boolean): Entry {
    val kind = if (x.amount_cents > 0) strings.buy else strings.sell
    val quantity = x.quantity?.let { strings.units(shownMoney.secret(money.decimal(it.absoluteValue, QUANTITY_DIGITS))) }
    return Entry(
        "t${x.id}", x.date, x.created_at,
        title = if (inAccount) positions.find { it.id == x.holding_id }?.name.orEmpty() else kind,
        detail = listOfNotNull(if (inAccount) kind else null, quantity, if (inAccount) null else accountName(x.account_id))
            .joinToString(" · ").ifEmpty { null },
        cents = x.amount_cents.absoluteValue,
        plus = inAccount && x.amount_cents < 0,
        gain = false,
        loss = false,
        sheet = Sheet.EditTrade(x),
    )
}
