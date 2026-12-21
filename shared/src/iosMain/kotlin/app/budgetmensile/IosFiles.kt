@file:OptIn(ExperimentalForeignApi::class)

package app.budgetmensile

import app.budgetmensile.db.BudgetDatabase
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import co.touchlab.sqliter.DatabaseConfiguration
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2
import platform.zlib.z_stream

fun createIosDriver(name: String = "budget.db", inMemory: Boolean = false): SqlDriver = NativeSqliteDriver(
    schema = BudgetDatabase.Schema,
    name = name,
    onConfiguration = {
        it.copy(inMemory = inMemory, extendedConfig = DatabaseConfiguration.Extended(foreignKeyConstraints = true))
    },
)

/** Espande [part] a pezzi: [onChunk] riceve un'area riusata e quanti byte sono validi. */
internal fun unzip(data: ByteArray, part: ZipPart, onChunk: (ByteArray, Int) -> Unit) {
    if (part.size == 0) return
    if (!part.deflated) return onChunk(data.copyOfRange(part.start, part.start + part.size), part.size)
    val out = ByteArray(64 * 1024)
    memScoped {
        val stream = alloc<z_stream>()
        // Negativo: dentro uno ZIP i dati non hanno l'intestazione di zlib.
        if (inflateInit2(stream.ptr, -15) != Z_OK) throw UnreadableFile("zlib")
        try {
            data.usePinned { source ->
                out.usePinned { target ->
                    stream.next_in = source.addressOf(part.start).reinterpret()
                    stream.avail_in = part.size.convert()
                    do {
                        stream.next_out = target.addressOf(0).reinterpret()
                        stream.avail_out = out.size.convert()
                        val result = inflate(stream.ptr, Z_NO_FLUSH)
                        if (result != Z_OK && result != Z_STREAM_END) throw UnreadableFile("Archivio rovinato")
                        onChunk(out, out.size - stream.avail_out.toInt())
                    } while (result != Z_STREAM_END)
                }
            }
        } finally {
            inflateEnd(stream.ptr)
        }
    }
}

/** Legge i valori di un file .xlsx. */
fun readXlsx(data: ByteArray): List<Sheet> =
    readXlsxParts(zipParts(data).filter { isXlsxPart(it.name.removePrefix("/")) }.associate { part ->
        val pieces = mutableListOf<ByteArray>()
        var total = 0
        unzip(data, part) { chunk, size ->
            total += size
            if (total > MAX_XLSX_ENTRY) throw UnreadableFile("File troppo grande")
            pieces += chunk.copyOf(size)
        }
        val whole = ByteArray(total)
        pieces.fold(0) { at, piece -> piece.copyInto(whole, at); at + piece.size }
        part.name.removePrefix("/") to whole
    })

/** Prezzi dentro un file di Euronext appena arrivato, letti senza espanderlo tutto in memoria. */
fun readQuotes(data: ByteArray, request: QuoteRequest, currency: String): Map<String, Quote> {
    val reader = QuoteReader(request.isins, currency)
    val lines = LineSplitter { reader.line(it.removePrefix("\uFEFF")) }
    unzip(data, zipParts(data).firstOrNull() ?: throw UnreadableFile("Archivio vuoto"), lines::add)
    lines.end()
    if (!reader.understood) throw UnreadableFile("Formato sconosciuto")
    return reader.quotes
}
