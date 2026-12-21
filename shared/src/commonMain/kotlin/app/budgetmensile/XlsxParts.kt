package app.budgetmensile

/** Oltre questa misura un file dentro il foglio non è quello di una persona. */
const val MAX_XLSX_ENTRY = 30 * 1024 * 1024
private const val MAX_ROWS = 50_000
private const val MAX_COLUMNS = 200

/** I soli file utili dentro un .xlsx. */
fun isXlsxPart(name: String) = name.startsWith("xl/worksheets/sheet") ||
    name in setOf("xl/workbook.xml", "xl/sharedStrings.xml", "xl/_rels/workbook.xml.rels")

/** Valori di un foglio di calcolo. Le formule contano per l'ultimo risultato salvato. */
fun readXlsxParts(files: Map<String, ByteArray>): List<Sheet> {
    fun parse(name: String, handler: XmlHandler) =
        parseXml((files[name] ?: throw UnreadableFile(name)).decodeToString().removePrefix("\uFEFF"), handler)

    val strings = if ("xl/sharedStrings.xml" in files) Strings().also { parse("xl/sharedStrings.xml", it) }.all else emptyList()
    val targets = Relations().also { parse("xl/_rels/workbook.xml.rels", it) }.targets
    val book = Workbook().also { parse("xl/workbook.xml", it) }
    return book.sheets.mapNotNull { (name, id) ->
        val path = targets[id]?.let { if (it.startsWith("/")) it.drop(1) else "xl/$it" }
        if (path == null || path !in files) null
        else Sheet(name, Cells(strings).also { parse(path, it) }.rows, book.from1904)
    }
}

private class Strings : XmlHandler() {
    val all = mutableListOf<String>()
    private val item = StringBuilder()
    private var phonetic = false

    override fun start(name: String, a: Map<String, String>) {
        text.clear()
        if (name == "si") item.clear()
        if (name == "rPh") phonetic = true
    }

    override fun end(name: String) {
        if (name == "t" && !phonetic) item.append(text)
        if (name == "rPh") phonetic = false
        if (name == "si") all += item.toString()
    }
}

private class Relations : XmlHandler() {
    val targets = mutableMapOf<String, String>()
    override fun start(name: String, a: Map<String, String>) {
        if (name == "Relationship") targets[a["Id"].orEmpty()] = a["Target"].orEmpty()
    }
}

private class Workbook : XmlHandler() {
    val sheets = mutableListOf<Pair<String, String>>()
    var from1904 = false
    override fun start(name: String, a: Map<String, String>) {
        if (name == "workbookPr") from1904 = a["date1904"] in setOf("1", "true")
        if (name == "sheet") {
            // "r:id", con il prefisso scelto da chi ha scritto il file.
            sheets += a["name"].orEmpty() to a.entries.firstOrNull { it.key.endsWith(":id") }?.value.orEmpty()
        }
    }
}

private class Cells(private val strings: List<String>) : XmlHandler() {
    val rows = mutableListOf<List<Cell?>>()
    private var row = mutableListOf<Cell?>()
    private var column = 0
    private var type = ""
    private var value = ""

    override fun start(name: String, a: Map<String, String>) {
        text.clear()
        when (name) {
            "row" -> {
                // Le righe vuote possono mancare dal file.
                val number = a["r"]?.toIntOrNull() ?: (rows.size + 1)
                while (rows.size < number - 1 && rows.size < MAX_ROWS) rows += emptyList<Cell?>()
                row = mutableListOf()
            }
            "c" -> {
                column = a["r"]?.takeWhile { it.isLetter() }?.fold(0) { n, c -> n * 26 + (c - 'A' + 1) }?.minus(1) ?: row.size
                type = a["t"].orEmpty()
                value = ""
            }
        }
    }

    override fun end(name: String) {
        when (name) {
            "v" -> value = text.toString()
            "t" -> value += text
            "c" -> if (column in 0 until MAX_COLUMNS) {
                while (row.size <= column) row += null
                row[column] = when (type) {
                    "s" -> strings.getOrNull(value.toIntOrNull() ?: -1)?.let { Cell(it) }
                    "str", "inlineStr" -> Cell(value)
                    "e", "b" -> null
                    else -> value.toDoubleOrNull()?.let { Cell(value, it) }
                }?.takeIf { it.text.isNotBlank() }
            }
            "row" -> if (rows.size < MAX_ROWS) rows += row
        }
    }
}
