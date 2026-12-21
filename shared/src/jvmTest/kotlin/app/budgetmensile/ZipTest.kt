package app.budgetmensile

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Il lettore usato su iPhone, confrontato con quello di Java. */
class ZipTest {
    @Test fun readsTheIndex() {
        val long = "riga;1\n".repeat(5_000).toByteArray()
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.setComment("un commento")
                z.putNextEntry(ZipEntry("cartella/è.csv")); z.write(long)
                z.putNextEntry(ZipEntry("b").apply { method = ZipEntry.STORED; size = 3; crc = CRC32().also { it.update(byteArrayOf(1, 2, 3)) }.value })
                z.write(byteArrayOf(1, 2, 3))
            }
        }.toByteArray()
        val (a, b) = zipParts(zip)
        assertEquals(listOf("cartella/è.csv" to true, "b" to false), listOf(a, b).map { it.name to it.deflated })
        val out = ByteArray(long.size + 10)
        assertEquals(long.size, Inflater(true).apply { setInput(zip, a.start, a.size) }.inflate(out))
        assertEquals(listOf<Byte>(1, 2, 3), zip.slice(b.start until b.start + b.size))
        listOf(ByteArray(0), "<html>".repeat(20).toByteArray(), zip.copyOf(zip.size - 40)).forEach {
            assertFailsWith<UnreadableFile> { zipParts(it) }
        }
    }

    @Test fun linesArriveInPieces() {
        for (piece in 1..9) {
            val lines = mutableListOf<String>()
            val splitter = LineSplitter { lines += it }
            "uno\r\nperché\n\nfine".toByteArray().toList().chunked(piece).forEach { splitter.add(it.toByteArray() + 99, it.size) }
            splitter.end()
            assertEquals(listOf("uno", "perché", "", "fine"), lines)
        }
    }

    @Test fun xmlText() {
        val seen = mutableListOf<String>()
        val handler = object : XmlHandler() {
            override fun start(name: String, attributes: Map<String, String>) { seen += "$name$attributes"; text.clear() }
            override fun end(name: String) { seen += "/$name:$text" }
        }
        parseXml("<?xml version='1.0'?><!-- <no> --><x:a b = \"1>2\" r:id='&quot;'>&#232;&#x1F600;&amp;lt;<![CDATA[<&]]></x:a><v/>", handler)
        assertEquals(listOf("a{b=1>2, r:id=\"}", "/a:è\uD83D\uDE00&lt;<&", "v{}", "/v:"), seen)
        listOf("<a", "<!DOCTYPE a><a/>", "<a b='></a>", "<!-- ").forEach { assertFailsWith<UnreadableFile> { parseXml(it, handler) } }
    }
}
