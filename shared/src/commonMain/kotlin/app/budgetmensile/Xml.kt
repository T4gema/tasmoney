package app.budgetmensile

/** Il file scelto non è quello atteso o è rovinato. */
class UnreadableFile(message: String) : Exception(message)

/** I nomi dei tag arrivano senza prefisso, quelli degli attributi come sono scritti. */
internal abstract class XmlHandler {
    val text = StringBuilder()
    open fun start(name: String, attributes: Map<String, String>) = Unit
    open fun end(name: String) = Unit
}

private val ENTITY = Regex("&(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|[a-z]+);")
private val ATTRIBUTE = Regex("([^\\s=/]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')")

private fun unescape(text: String) = if ('&' !in text) text else ENTITY.replace(text) { m ->
    when (val name = m.groupValues[1]) {
        "amp" -> "&"
        "lt" -> "<"
        "gt" -> ">"
        "quot" -> "\""
        "apos" -> "'"
        else -> {
            val code = (if (name.startsWith("#x")) name.drop(2).toIntOrNull(16) else name.removePrefix("#").toIntOrNull()) ?: 0xFFFD
            when {
                code < 0x10000 -> code.toChar().toString()
                code > 0x10FFFF -> "\uFFFD"
                else -> charArrayOf((0xD800 + ((code - 0x10000) shr 10)).toChar(), (0xDC00 + (code and 0x3FF)).toChar()).concatToString()
            }
        }
    }
}

/** Quanto basta per i file dentro un .xlsx, uguale su ogni telefono. Non apre mai file esterni e rifiuta i DOCTYPE. */
internal fun parseXml(xml: String, handler: XmlHandler) {
    fun broken(): Nothing = throw UnreadableFile("XML non valido")
    var at = 0
    fun until(mark: String, from: Int) = xml.indexOf(mark, from).also { if (it < 0) broken() }
    while (true) {
        val open = xml.indexOf('<', at)
        if (open < 0) break
        handler.text.append(unescape(xml.substring(at, open)))
        at = when {
            xml.startsWith("<!--", open) -> until("-->", open + 4) + 3
            xml.startsWith("<![CDATA[", open) -> {
                val end = until("]]>", open)
                handler.text.append(xml, open + 9, end)
                end + 3
            }
            xml.startsWith("<?", open) -> until("?>", open) + 2
            xml.startsWith("<!", open) -> broken()
            xml.startsWith("</", open) -> {
                val end = until(">", open)
                handler.end(xml.substring(open + 2, end).trim().substringAfter(':'))
                end + 1
            }
            else -> {
                // Un valore tra virgolette può contenere ">".
                var end = open + 1
                var quote: Char? = null
                while (true) {
                    val c = xml.getOrNull(end) ?: broken()
                    if (quote != null) { if (c == quote) quote = null } else if (c == '"' || c == '\'') quote = c else if (c == '>') break
                    end++
                }
                val closed = xml[end - 1] == '/'
                val tag = xml.substring(open + 1, if (closed) end - 1 else end)
                val name = tag.takeWhile { !it.isWhitespace() }
                if (name.isEmpty()) broken()
                val attributes = ATTRIBUTE.findAll(tag, name.length).associate { m ->
                    m.groupValues[1] to unescape(m.groupValues[2] + m.groupValues[3])
                }
                handler.start(name.substringAfter(':'), attributes)
                if (closed) handler.end(name.substringAfter(':'))
                end + 1
            }
        }
    }
}
