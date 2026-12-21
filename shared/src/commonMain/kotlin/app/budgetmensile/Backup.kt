package app.budgetmensile

import app.budgetmensile.db.Expense
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 2: spese fisse e valuta. 3: conti e movimenti. 4: patrimonio. 5: regola 50/30/20. 6: interessi e prezzi di borsa. 7: patrimonio giorno per giorno. I file precedenti si leggono ancora. */
const val BACKUP_VERSION = 7

@Serializable
data class Backup(
    @SerialName("schema_version") val version: Int = BACKUP_VERSION,
    val periods: List<BackupPeriod>,
    val expenses: List<BackupExpense>,
    val bills: List<BackupBill> = emptyList(),
    val accounts: List<BackupAccount> = emptyList(),
    val movements: List<BackupMovement> = emptyList(),
    val pillars: List<BackupPillar> = emptyList(),
    val holdings: List<BackupHolding> = emptyList(),
    val trades: List<BackupTrade> = emptyList(),
    val snapshots: List<BackupSnapshot> = emptyList(),
    @SerialName("worth_days") val worthDays: List<BackupWorthDay> = emptyList(),
    val quotes: List<BackupQuote> = emptyList(),
    val currency: String? = null,
)

@Serializable
data class BackupPeriod(
    val id: Long,
    @SerialName("start_date") val startDate: LocalDate,
    @SerialName("next_payday") val nextPayday: LocalDate,
    @SerialName("end_date") val endDate: LocalDate?,
    @SerialName("budget_cents") val budgetCents: Long,
    @SerialName("needs_pct") val needsPct: Int = 50,
    @SerialName("wants_pct") val wantsPct: Int = 30,
)

@Serializable
data class BackupExpense(
    val id: Long,
    @SerialName("period_id") val periodId: Long,
    @SerialName("amount_cents") val amountCents: Long,
    val note: String,
    val category: String?,
    val date: LocalDate,
    @SerialName("created_at") val createdAt: Instant,
    @SerialName("bill_id") val billId: Long? = null,
    @SerialName("account_id") val accountId: Long? = null,
    val need: Boolean? = null,
)

@Serializable
data class BackupBill(
    val id: Long,
    val name: String,
    @SerialName("amount_cents") val amountCents: Long,
    val category: String?,
    @SerialName("account_id") val accountId: Long? = null,
    val need: Boolean? = null,
)

@Serializable
data class BackupAccount(
    val id: Long,
    val name: String,
    @SerialName("opening_cents") val openingCents: Long,
    @SerialName("opened_on") val openedOn: LocalDate,
    @SerialName("opened_at") val openedAt: Instant,
    @SerialName("pillar_id") val pillarId: Long? = null,
    @SerialName("rate_bp") val rateBp: Long? = null,
    @SerialName("tax_bp") val taxBp: Long = 0,
)

@Serializable
data class BackupPillar(val id: Long, val name: String, @SerialName("goal_cents") val goalCents: Long?)

@Serializable
data class BackupHolding(
    val id: Long,
    @SerialName("pillar_id") val pillarId: Long,
    val name: String,
    val quantity: Long?,
    val cost: Long?,
    val price: Long,
    @SerialName("target_bp") val targetBp: Long?,
    @SerialName("opened_on") val openedOn: LocalDate,
    @SerialName("opened_at") val openedAt: Instant,
    @SerialName("priced_on") val pricedOn: LocalDate,
    val isin: String? = null,
    val kind: String? = null,
)

@Serializable
data class BackupQuote(val isin: String, val day: LocalDate, val price: Long)

@Serializable
data class BackupTrade(
    val id: Long,
    @SerialName("holding_id") val holdingId: Long,
    @SerialName("account_id") val accountId: Long?,
    @SerialName("amount_cents") val amountCents: Long,
    val quantity: Long?,
    val date: LocalDate,
    @SerialName("created_at") val createdAt: Instant,
)

@Serializable
data class BackupWorthDay(val day: LocalDate, val cents: Long)

@Serializable
data class BackupSnapshot(
    val month: String,
    @SerialName("pillar_id") val pillarId: Long,
    val name: String,
    val cents: Long,
)

@Serializable
data class BackupMovement(
    val id: Long,
    @SerialName("amount_cents") val amountCents: Long,
    @SerialName("from_id") val fromId: Long?,
    @SerialName("to_id") val toId: Long?,
    val note: String,
    val date: LocalDate,
    @SerialName("created_at") val createdAt: Instant,
)

private val json = Json {
    prettyPrint = true
    encodeDefaults = true
    ignoreUnknownKeys = true
}

fun Backup.toJson(): String = json.encodeToString(Backup.serializer(), this)

/** Solleva [BudgetException] se il file non è un backup valido. */
fun parseBackup(text: String): Backup {
    val backup = try {
        json.decodeFromString(Backup.serializer(), text.removePrefix("\uFEFF"))
    } catch (_: IllegalArgumentException) { // comprende SerializationException e le date non valide
        throw BudgetException(Problem.BackupUnreadable)
    }
    backup.validate()
    return backup
}

internal fun Backup.validate() {
    check(version in 1..BACKUP_VERSION, Problem.BackupVersion)
    fun check(ok: Boolean) = check(ok, Problem.BackupInconsistent)
    val sorted = periods.sortedBy { it.startDate }
    check(sorted.distinctBy { it.id }.size == sorted.size)
    check(expenses.distinctBy { it.id }.size == expenses.size)
    check(sorted.all { it.nextPayday > it.startDate && it.budgetCents >= 0 })
    check(sorted.all { it.needsPct >= 0 && it.wantsPct >= 0 && it.needsPct + it.wantsPct <= 100 })
    sorted.zipWithNext().forEach { (a, b) ->
        check(a.startDate < b.startDate && a.endDate?.plus(1, DateTimeUnit.DAY) == b.startDate)
    }
    check(sorted.lastOrNull()?.endDate == null)
    val ids = sorted.map { it.id }.toSet()
    check(expenses.all { it.amountCents != 0L && it.periodId in ids && it.date >= sorted.first().startDate })
    val billIds = bills.map { it.id }.toSet()
    check(billIds.size == bills.size && bills.all { it.amountCents > 0 && it.name.isNotBlank() })
    check(expenses.all { it.billId == null || it.billId in billIds })
    val accountIds = accounts.map { it.id }.toSet()
    check(accountIds.size == accounts.size && accounts.all { it.name.isNotBlank() && (it.rateBp ?: 1) in 1..10_000 && it.taxBp in 0..10_000 })
    check((expenses.map { it.accountId } + bills.map { it.accountId }).all { it == null || it in accountIds })
    check(movements.distinctBy { it.id }.size == movements.size)
    check(movements.all { m ->
        m.amountCents > 0 && (m.toId == null || m.toId in accountIds) &&
            (m.fromId == null || m.fromId in accountIds && m.toId != null && m.toId != m.fromId)
    })
    val pillarIds = pillars.map { it.id }.toSet()
    check(pillarIds.size == pillars.size && pillars.all { it.name.isNotBlank() && (it.goalCents ?: 1) > 0 })
    check(accounts.all { it.pillarId == null || it.pillarId in pillarIds })
    val byId = holdings.associateBy { it.id }
    check(byId.size == holdings.size)
    check(holdings.all {
        it.name.isNotBlank() && it.pillarId in pillarIds && it.price >= 0 && (it.quantity ?: 0) >= 0 &&
            (it.cost ?: 0) >= 0 && (it.targetBp ?: 0) in 0..10_000 &&
            (it.isin == null || isIsin(it.isin) && InstrumentKind.of(it.kind) != null)
    })
    check(quotes.all { isIsin(it.isin) && it.price > 0 })
    check(trades.distinctBy { it.id }.size == trades.size)
    check(trades.all { t ->
        val h = byId[t.holdingId]
        h != null && t.amountCents != 0L && (t.accountId == null || t.accountId in accountIds) &&
            if (h.quantity == null) t.quantity == null
            else t.quantity != null && t.quantity != 0L && (t.quantity > 0) == (t.amountCents > 0)
    })
    check(snapshots.distinctBy { it.month to it.pillarId }.size == snapshots.size)
    check(snapshots.all { Regex("\\d{4}-(0[1-9]|1[0-2])").matches(it.month) })
    check(currency == null || Regex("[A-Z]{3}").matches(currency))
}

internal class CsvRow(val expense: Expense, val periodStart: LocalDate, val account: String)

/** Separatore ";" dove i decimali usano la virgola, altrimenti ",". Con BOM, per Excel. */
internal fun toCsv(header: List<String>, money: MoneyFormat, rows: List<CsvRow>): String = buildString {
    val separator = if (money.decimal == ',') ";" else ","
    fun line(fields: List<Any>) {
        append(fields.joinToString(separator) { csvField(it.toString(), separator) }).append("\r\n")
    }
    append("\uFEFF")
    line(header)
    rows.forEach {
        val e = it.expense
        line(listOf(e.date, money.plain(e.amount_cents), e.note, e.category.orEmpty(), it.periodStart, it.account))
    }
}

private fun csvField(s: String, separator: String) =
    if (s.any { it in "$separator\"\r\n" }) "\"" + s.replace("\"", "\"\"") + "\"" else s
