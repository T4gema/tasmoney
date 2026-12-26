package app.budgetmensile

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.asAndroidBitmap
import app.budgetmensile.ui.mascotBitmap

/** Quanto resta, la media al giorno e un pulsante per aggiungere una spesa. */
class BudgetWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        manager.updateAppWidget(ids, render(context))

    companion object {
        private const val MASCOT_PX = 224

        /** Da Android 12 il colore segue il tema chiaro o scuro anche senza ridisegnare il widget. */
        private fun RemoteViews.setTextColorRes(context: Context, id: Int, color: Int) {
            if (Build.VERSION.SDK_INT >= 31) setColor(id, "setTextColor", color)
            else setTextColor(id, context.getColor(color))
        }

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, BudgetWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, render(context))
        }

        private fun render(context: Context): RemoteViews {
            // Rilegge tutto: giorno, lingua e dati possono essere cambiati dall'ultima volta.
            val state = (context.applicationContext as BudgetApp).state.apply { refresh() }
            val t = state.strings
            val view = state.open
            return RemoteViews(context.packageName, R.layout.widget).apply {
                setOnClickPendingIntent(R.id.root, open(context, add = false))
                setOnClickPendingIntent(R.id.add, open(context, add = true))
                setContentDescription(R.id.add, t.addExpense)
                setViewVisibility(R.id.mascot, if (state.mascot) View.VISIBLE else View.GONE)
                val period = if (view == null) View.GONE else View.VISIBLE
                listOf(R.id.amount, R.id.bar, R.id.add).forEach { setViewVisibility(it, period) }
                if (view == null) {
                    setTextViewText(R.id.label, t.home)
                    setTextViewText(R.id.detail, t.firstPeriod)
                    setImageViewBitmap(R.id.mascot, mascotBitmap(Mood.Calm, MASCOT_PX).asAndroidBitmap())
                    return@apply
                }
                val s = view.summary
                setTextViewText(R.id.label, if (s.reservedCents > 0) t.free else t.left)
                setTextViewText(R.id.amount, state.shownMoney.format(s.availableCents))
                setTextViewText(
                    R.id.detail,
                    s.dailyCents?.let { "${t.perDay}: ${state.shownMoney.format(it)}" } ?: t.mood(view.mood),
                )
                val used = if (s.budgetCents == 0L) 0 else (s.spentCents * 100 / s.budgetCents).coerceIn(0, 100).toInt()
                setProgressBar(R.id.bar, 100, used, false)
                setContentDescription(R.id.mascot, t.mascotDescription(view.mood))
                setImageViewBitmap(R.id.mascot, mascotBitmap(view.mood, MASCOT_PX).asAndroidBitmap())
                setTextColorRes(context, R.id.amount, if (s.availableCents < 0 && !state.hideAmounts) R.color.widget_negative else R.color.widget_text)
            }
        }

        private fun open(context: Context, add: Boolean): PendingIntent = PendingIntent.getActivity(
            context, if (add) 1 else 0, MainActivity.intent(context, add),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
