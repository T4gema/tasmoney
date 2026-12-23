package app.budgetmensile

import android.app.KeyguardManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Resources
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import app.budgetmensile.ui.CURRENCIES
import app.budgetmensile.ui.CurrencyOption
import app.budgetmensile.ui.Platform
import app.budgetmensile.ui.QuotesUnavailable
import app.budgetmensile.ui.Strings
import java.io.IOException
import java.text.DecimalFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidPlatform(private val context: Context) : Platform {
    private val locale: Locale get() = context.resources.configuration.locales[0]

    override val strings get() = Strings.of(locale.language)

    override val defaultCurrency: String
        get() = listOf(locale, Resources.getSystem().configuration.locales[0]).firstNotNullOfOrNull { l ->
            try {
                l.takeIf { it.country.isNotEmpty() }?.let { Currency.getInstance(it) }?.currencyCode
            } catch (_: IllegalArgumentException) {
                null
            }
        } ?: "EUR"

    override val currencies: List<CurrencyOption>
        get() = (listOf(defaultCurrency) + CURRENCIES).distinct()
            .map { CurrencyOption(it, Currency.getInstance(it).getDisplayName(locale)) }

    override val canAddWidget get() = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

    override val canLock get() = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    override val readsNotifications
        get() = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            .split(":").any { ComponentName.unflattenFromString(it)?.packageName == context.packageName }

    override fun money(currency: String): MoneyFormat {
        val known = try {
            Currency.getInstance(currency)
        } catch (_: IllegalArgumentException) {
            null // codice arrivato da un backup e sconosciuto a questo telefono
        }
        val format = NumberFormat.getCurrencyInstance(locale) as DecimalFormat
        val symbols = format.decimalFormatSymbols
        return MoneyFormat(
            symbol = known?.getSymbol(locale) ?: currency,
            decimals = known?.defaultFractionDigits?.coerceAtLeast(0) ?: 2,
            decimal = symbols.monetaryDecimalSeparator.takeIf { it == ',' || it == '.' } ?: '.',
            group = symbols.groupingSeparator,
            symbolFirst = format.toPattern().startsWith("¤"),
        )
    }

    override val instruments by lazy {
        parseInstruments(context.assets.open("instruments.tsv").use { it.readBytes().decodeToString() })
    }

    override fun canDownload(wifiOnly: Boolean, now: Boolean): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val network = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return network.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (!wifiOnly || network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || network.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) &&
            (now || !manager.isActiveNetworkMetered || Build.VERSION.SDK_INT < 28 || network.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING))
    }

    override suspend fun download(request: QuoteRequest, currency: String): QuoteFile = withContext(Dispatchers.IO) {
        try {
            downloadQuotes(request, currency)
        } catch (e: IOException) {
            throw QuotesUnavailable(e)
        } catch (e: IllegalArgumentException) { // una data o un numero scritti in modo imprevisto
            throw QuotesUnavailable(e)
        }
    }

    override fun onDataChanged() = BudgetWidget.refresh(context)
}
