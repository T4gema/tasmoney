package app.budgetmensile

import app.budgetmensile.db.Pending
import app.budgetmensile.db.Source
import kotlin.math.absoluteValue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

const val SCREENSHOT = "screenshot"

/** Banca e wallet avvisano dello stesso pagamento a pochi istanti di distanza. */
private val SAME_PAYMENT = 3.minutes
private val SAME_NOTIFICATION = 10.minutes
private val MEMORY = 60.days

fun BudgetRepository.pending(): List<Pending> = q.pending().executeAsList()

/** Scartati negli ultimi 60 giorni. */
fun BudgetRepository.discarded(): List<Pending> = q.discarded(::Pending).executeAsList()

fun BudgetRepository.sources(): List<Source> = q.sources().executeAsList().filter { it.id != SCREENSHOT }

fun BudgetRepository.blockSource(id: String, blocked: Boolean) {
    q.blockSource(blocked, id)
}

/**
 * Mette il pagamento tra quelli da confermare. False se è un doppione o se l'app è esclusa.
 * [raw] serve solo a riconoscere la stessa notifica aggiornata o riletta: non viene salvato.
 */
fun BudgetRepository.detect(
    sourceId: String, sourceName: String, payment: Payment, raw: String, postedAt: Instant, date: LocalDate,
): Boolean = q.transactionWithResult {
    q.forgetOldDetected(clock.now() - MEMORY)
    q.addSource(sourceId, sourceName)
    if (q.sources().executeAsList().single { it.id == sourceId }.blocked) return@transactionWithResult false
    val fingerprint = raw.hashCode().toLong()
    val near = q.detectedLike(postedAt - SAME_NOTIFICATION, postedAt + SAME_NOTIFICATION, payment.amountCents).executeAsList()
    if (near.any { it.source_id == sourceId && it.fingerprint == fingerprint }) return@transactionWithResult false
    val twin = near.firstOrNull { it.amount_cents == payment.amountCents && it.source_id != sourceId && (it.posted_at - postedAt).absoluteValue <= SAME_PAYMENT }
    if (twin != null) {
        if (twin.merchant.isEmpty() && payment.merchant.isNotEmpty()) q.nameDetected(payment.merchant, twin.id)
        return@transactionWithResult false
    }
    q.insertDetected(sourceId, payment.amountCents, payment.merchant, date, postedAt, fingerprint)
    true
}

/** Esito di uno screenshot: [old] sono i movimenti precedenti al primo periodo. */
data class ImportResult(val added: Int, val known: Int, val old: Int)

/** Salta ciò che è già registrato o già in attesa: stesso importo, al massimo un giorno di differenza. */
fun BudgetRepository.importScreenshot(payments: List<Payment>, name: String, today: LocalDate): ImportResult =
    q.transactionWithResult {
        q.addSource(SCREENSHOT, name)
        val first = q.allPeriods().executeAsList().firstOrNull()?.start_date
        // Due caffè uguali nello stesso screenshot sono due spese: si confronta solo con ciò che c'era prima.
        val waiting = pending()
        val movements = movements()
        var known = 0
        var old = 0
        val fresh = payments.filter { p ->
            val date = p.date ?: today
            when {
                date > today || p.amountCents > 0 && (first == null || date < first) -> { old++; false }
                alreadyRecorded(p.amountCents, date) ||
                    waiting.any { it.amount_cents == p.amountCents && near(it.date, date) } ||
                    movements.any { it.amount_cents == -p.amountCents && near(it.date, date) } -> { known++; false }
                else -> true
            }
        }
        fresh.forEachIndexed { i, p ->
            q.insertDetected(SCREENSHOT, p.amountCents, p.merchant, p.date ?: today, clock.now(), i.toLong())
        }
        ImportResult(fresh.size, known, old)
    }

private fun near(a: LocalDate, b: LocalDate) = (a.toEpochDays() - b.toEpochDays()).absoluteValue <= 1

fun BudgetRepository.alreadyRecorded(amountCents: Long, date: LocalDate): Boolean =
    q.sameAmountBetween(amountCents, date.minus(1, DateTimeUnit.DAY), date.plus(1, DateTimeUnit.DAY)).executeAsOne() > 0

fun BudgetRepository.discard(p: Pending) = q.dismissDetected(p.id)

fun BudgetRepository.resume(p: Pending) = q.resumeDetected(p.id)

/** Letto come entrata, ma era un'uscita; o il contrario. */
fun BudgetRepository.flip(p: Pending) = q.flipDetected(p.id)

/** Confermato: non si ripropone più, e ricorda il conto per le prossime volte. */
fun BudgetRepository.finish(p: Pending, accountId: Long? = null) {
    q.finishDetected(p.id)
    if (accountId != null) q.setSourceAccount(accountId, p.source_id)
}

/** Sceglie il conto per tutto ciò che arriva da questa app. */
fun BudgetRepository.setSourceAccount(sourceId: String, accountId: Long?) {
    q.setSourceAccount(accountId, sourceId)
}
