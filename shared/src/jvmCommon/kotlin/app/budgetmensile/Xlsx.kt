package app.budgetmensile

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Legge i valori di un file .xlsx: un archivio ZIP di file XML. */
fun readXlsx(input: InputStream): List<Sheet> {
    val files = mutableMapOf<String, ByteArray>()
    ZipInputStream(input).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            val name = entry.name.removePrefix("/")
            if (isXlsxPart(name)) files[name] = zip.readLimited()
        }
    }
    return try {
        readXlsxParts(files)
    } catch (e: UnreadableFile) {
        throw IOException(e)
    }
}

private fun InputStream.readLimited(): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) return out.toByteArray()
        out.write(buffer, 0, n)
        if (out.size() > MAX_XLSX_ENTRY) throw IOException("File troppo grande")
    }
}
