@file:OptIn(ExperimentalForeignApi::class)

package app.budgetmensile

import app.budgetmensile.ui.CURRENCIES
import app.budgetmensile.ui.CurrencyOption
import app.budgetmensile.ui.Platform
import app.budgetmensile.ui.QuotesUnavailable
import app.budgetmensile.ui.Strings
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSLocale
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterCurrencyStyle
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.currencyCode
import platform.Foundation.currentLocale
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.localizedStringForCurrencyCode
import platform.Foundation.setValue
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.posix.memcpy

internal fun NSData.toByteArray(): ByteArray {
    val bytes = ByteArray(length.toInt())
    if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
    return bytes
}

class IosPlatform : Platform {
    private val locale get() = NSLocale.currentLocale

    /** La lingua scelta per l'app tra quelle dichiarate in Info.plist. */
    override val strings get() = Strings.of(NSBundle.mainBundle.preferredLocalizations.firstOrNull().toString().take(2))

    override val defaultCurrency: String get() = locale.currencyCode ?: "EUR"

    override val currencies: List<CurrencyOption>
        get() = (listOf(defaultCurrency) + CURRENCIES).distinct().map { CurrencyOption(it, locale.localizedStringForCurrencyCode(it) ?: it) }

    override val canAddWidget = false
    override val canLock get() = LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, null)
    override val canReadNotifications = false
    override val readsNotifications = false

    override fun money(currency: String): MoneyFormat {
        val format = NSNumberFormatter()
        format.locale = locale
        format.numberStyle = NSNumberFormatterCurrencyStyle
        format.currencyCode = currency
        return MoneyFormat(
            symbol = format.currencySymbol,
            decimals = format.maximumFractionDigits.toInt(),
            decimal = format.currencyDecimalSeparator.firstOrNull()?.takeIf { it == ',' || it == '.' } ?: '.',
            group = format.currencyGroupingSeparator.firstOrNull() ?: ' ',
            symbolFirst = format.positiveFormat.startsWith("¤"),
        )
    }

    override val instruments by lazy {
        val data = NSBundle.mainBundle.pathForResource("instruments", "tsv")?.let { NSData.dataWithContentsOfFile(it) }
        parseInstruments(data?.toByteArray()?.decodeToString().orEmpty())
    }

    private var wifiOnly = false

    /** La rete la sceglie iOS, che ha già un interruttore per il roaming: qui si ricorda solo se è ammessa quella mobile. */
    override fun canDownload(wifiOnly: Boolean, now: Boolean): Boolean {
        this.wifiOnly = wifiOnly
        return true
    }

    override suspend fun download(request: QuoteRequest, currency: String): QuoteFile {
        val query = NSMutableURLRequest(NSURL(string = request.url), NSURLRequestReloadIgnoringLocalCacheData, 60.0)
        query.setAllowsCellularAccess(!wifiOnly)
        query.setValue("Mozilla/5.0 (iPhone)", forHTTPHeaderField = "User-Agent")
        request.etag?.let { query.setValue(it, forHTTPHeaderField = "If-None-Match") }
        val (data, response) = send(query)
        return when (response.statusCode.toInt()) {
            200 -> withContext(Dispatchers.Default) {
                try {
                    QuoteFile(response.valueForHTTPHeaderField("ETag"), readQuotes(data.toByteArray(), request, currency))
                } catch (e: UnreadableFile) {
                    throw QuotesUnavailable(e)
                } catch (e: IllegalArgumentException) { // una data o un numero scritti in modo imprevisto
                    throw QuotesUnavailable(e)
                }
            }
            304 -> QuoteFile(request.etag, null)
            // Nessun contratto, per esempio prima dell'apertura o in un giorno festivo.
            404 -> QuoteFile(null, emptyMap())
            else -> throw QuotesUnavailable()
        }
    }

    /** Una sessione effimera non scrive nulla sul telefono. */
    private suspend fun send(query: NSMutableURLRequest): Pair<NSData, NSHTTPURLResponse> = suspendCancellableCoroutine { result ->
        val session = NSURLSession.sessionWithConfiguration(NSURLSessionConfiguration.ephemeralSessionConfiguration)
        val task = session.dataTaskWithRequest(query) { data, response, _ ->
            if (response is NSHTTPURLResponse) result.resume((data ?: NSData()) to response)
            else result.resumeWithException(QuotesUnavailable())
        }
        result.invokeOnCancellation { task.cancel() }
        task.resume()
        session.finishTasksAndInvalidate()
    }

    override fun onDataChanged() = Unit
}
