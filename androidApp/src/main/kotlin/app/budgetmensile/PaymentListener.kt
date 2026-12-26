package app.budgetmensile

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.budgetmensile.db.Pending
import kotlin.math.absoluteValue
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Cerca i pagamenti nelle notifiche delle altre app. Si attiva solo se l'utente lo permette nelle impostazioni di Android.
 * Il testo si legge, si usa e si dimentica: restano importo, negozio e data, da confermare.
 */
class PaymentListener : NotificationListenerService() {
    /** Recupera i pagamenti arrivati mentre il servizio era fermo e ancora visibili. */
    override fun onListenerConnected() {
        val active = try {
            activeNotifications
        } catch (_: SecurityException) {
            null // permesso tolto proprio adesso
        }
        active?.forEach { read(it) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        read(sbn)?.let { PaymentAlert.show(this, it) }
    }

    private fun read(sbn: StatusBarNotification): Pending? {
        val n = sbn.notification
        if (sbn.packageName == packageName || n.category in IGNORED || n.flags and IGNORED_FLAGS != 0) return null
        if (n.extras.getString(Notification.EXTRA_TEMPLATE).orEmpty().endsWith("MessagingStyle")) return null
        fun text(key: String) = n.extras.getCharSequence(key)?.toString()?.take(MAX_TEXT).orEmpty()
        val postedAt = Instant.fromEpochMilliseconds(sbn.postTime)
        return (application as BudgetApp).state.detected(
            sbn.packageName, label(sbn.packageName), text(Notification.EXTRA_TITLE),
            text(Notification.EXTRA_BIG_TEXT).ifEmpty { text(Notification.EXTRA_TEXT) },
            postedAt, postedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date, sbn.key,
        )
    }

    private fun label(app: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(app, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        app
    }

    private companion object {
        const val MAX_TEXT = 1_000
        const val IGNORED_FLAGS = Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT
        val IGNORED = setOf(
            Notification.CATEGORY_MESSAGE, Notification.CATEGORY_EMAIL, Notification.CATEGORY_SOCIAL, Notification.CATEGORY_CALL,
            Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_NAVIGATION, Notification.CATEGORY_PROGRESS,
        )
    }
}

/** L'avviso "Pagamento rilevato", con un pulsante per registrarlo senza aprire l'app. */
object PaymentAlert {
    private const val CHANNEL = "payments"

    fun show(context: Context, p: Pending) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val state = (context.applicationContext as BudgetApp).state
        val strings = state.strings
        val income = p.amount_cents < 0
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, strings.inbox, NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) },
        )
        val id = p.id.toInt()
        val open = PendingIntent.getActivity(
            context, 3, MainActivity.inbox(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val register = PendingIntent.getBroadcast(
            context, id, Intent(context, RegisterPayment::class.java).putExtra(RegisterPayment.ID, p.id), PendingIntent.FLAG_IMMUTABLE,
        )
        val amount = state.shownMoney.format(p.amount_cents.absoluteValue)
        val shop = p.merchant.ifEmpty { p.source_name }
        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(if (income) strings.incomeFound else strings.paymentFound)
            .setContentText("$amount · $shop")
            .setContentIntent(open)
            .setAutoCancel(true)
        // Un possibile doppione si guarda nell'app, dove c'è l'avviso.
        if (!state.maybeDuplicate(p)) {
            val icon = Icon.createWithResource(context, R.drawable.ic_add)
            builder.addAction(Notification.Action.Builder(icon, if (income) strings.asIncome else strings.register, register).build())
        }
        manager.notify(CHANNEL, id, builder.build())
    }

    fun clear(context: Context) = context.getSystemService(NotificationManager::class.java).cancelAll()
}

class RegisterPayment : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val state = (context.applicationContext as BudgetApp).state
        val id = intent.getLongExtra(ID, -1)
        state.refresh()
        state.pending.find { it.id == id }?.let { state.register(it) }
        // Se non è riuscito, per esempio perché manca un periodo, resta da sistemare nell'app.
        if (state.pending.none { it.id == id }) {
            context.getSystemService(NotificationManager::class.java).cancel("payments", id.toInt())
        } else {
            PaymentAlert.clear(context)
        }
    }

    companion object {
        const val ID = "id"
    }
}
