package app.budgetmensile

/** Un file dentro un archivio ZIP. I dati compressi vanno da [start] per [size] byte. */
class ZipPart(val name: String, val deflated: Boolean, val start: Int, val size: Int)

private fun ByteArray.number(at: Int, bytes: Int): Int {
    if (at < 0 || at + bytes > size) throw UnreadableFile("Archivio troncato")
    return (0 until bytes).fold(0) { n, i -> n or ((this[at + i].toInt() and 0xFF) shl (8 * i)) }
}

/** L'indice di un archivio ZIP, per i telefoni che non hanno un lettore pronto. */
fun zipParts(data: ByteArray): List<ZipPart> {
    // L'indice finale è seguito al massimo da un commento di 64 KB.
    val end = (data.size - 22 downTo maxOf(0, data.size - 22 - 0xFFFF)).firstOrNull { data.number(it, 4) == 0x06054B50 }
        ?: throw UnreadableFile("Non è un archivio ZIP")
    var at = data.number(end + 16, 4)
    return List(data.number(end + 10, 2)) {
        if (data.number(at, 4) != 0x02014B50) throw UnreadableFile("Indice rovinato")
        val method = data.number(at + 10, 2)
        val size = data.number(at + 20, 4)
        val nameSize = data.number(at + 28, 2)
        val header = data.number(at + 42, 4)
        val name = data.decodeToString(at + 46, minOf(data.size, at + 46 + nameSize))
        val start = header + 30 + data.number(header + 26, 2) + data.number(header + 28, 2)
        if (method != 0 && method != 8 || size < 0 || start < 0 || start > data.size - size) throw UnreadableFile("Archivio non supportato")
        at += 46 + nameSize + data.number(at + 30, 2) + data.number(at + 32, 2)
        ZipPart(name, method == 8, start, size)
    }
}

/** Divide in righe un testo che arriva a pezzi, senza tenerlo tutto in memoria. */
class LineSplitter(private val onLine: (String) -> Unit) {
    private var rest = ByteArray(0)

    fun add(chunk: ByteArray, size: Int) {
        var from = 0
        for (i in 0 until size) if (chunk[i] == '\n'.code.toByte()) {
            onLine((rest + chunk.copyOfRange(from, i)).decodeToString().removeSuffix("\r"))
            rest = ByteArray(0)
            from = i + 1
        }
        rest += chunk.copyOfRange(from, size)
    }

    fun end() {
        if (rest.isNotEmpty()) onLine(rest.decodeToString())
    }
}
