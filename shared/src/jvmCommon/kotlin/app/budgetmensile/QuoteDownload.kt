package app.budgetmensile

import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Il file si legge mentre arriva: sul telefono non viene scritto nulla.
 */
fun downloadQuotes(request: QuoteRequest, currency: String): QuoteFile {
    val connection = URL(request.url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.useCaches = false
        // Quello predefinito contiene il modello del telefono.
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
        request.etag?.let { connection.setRequestProperty("If-None-Match", it) }
        return when (connection.responseCode) {
            HttpURLConnection.HTTP_OK ->
                QuoteFile(connection.getHeaderField("ETag"), connection.inputStream.use { readQuotes(it, request.isins, currency) })
            HttpURLConnection.HTTP_NOT_MODIFIED -> QuoteFile(request.etag, null)
            // Nessun contratto, per esempio prima dell'apertura o in un giorno festivo.
            HttpURLConnection.HTTP_NOT_FOUND -> QuoteFile(null, emptyMap())
            else -> throw IOException("HTTP ${connection.responseCode}")
        }
    } finally {
        connection.disconnect()
    }
}

internal fun readQuotes(input: InputStream, isins: Set<String>, currency: String): Map<String, Quote> {
    val zip = ZipInputStream(input)
    zip.nextEntry ?: throw IOException("Archivio vuoto")
    val reader = QuoteReader(isins, currency)
    zip.bufferedReader().forEachLine { reader.line(it.removePrefix("\uFEFF")) }
    if (!reader.understood) throw IOException("Formato sconosciuto")
    return reader.quotes
}
