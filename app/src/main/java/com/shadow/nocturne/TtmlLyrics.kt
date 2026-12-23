package com.shadow.nocturne

import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

/** TTML (так хранит тексты Unison) → LRC по строкам или обычный текст. Без Android, есть тесты. */
internal object TtmlLyrics {
    private val spaces = Regex("\\s+")

    /** Переводы и латиница идут отдельными вставками внутри строки: в текст песни они не входят. */
    private val skipped = setOf("x-translation", "x-roman")

    class Result(val synced: String?, val plain: String?, val lastMs: Long)

    fun parse(ttml: String): Result? {
        // Объявления DTD в текстах песен не нужны, а разбирать чужие небезопасно.
        if (ttml.contains("<!DOCTYPE", ignoreCase = true)) return null

        val document = runCatching {
            DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(ByteArrayInputStream(ttml.toByteArray(Charsets.UTF_8)))
        }.getOrNull() ?: return null
        val paragraphs = document.getElementsByTagName("p")
        val lines = (0 until paragraphs.length).mapNotNull {
            val p = paragraphs.item(it) as Element
            val text = textOf(p).replace(spaces, " ").trim()

            if (text.isEmpty()) null else Triple(millis(p.getAttribute("begin")), millis(p.getAttribute("end")), text)
        }

        if (lines.isEmpty()) return null

        if (lines.any { it.first == null }) return Result(null, lines.joinToString("\n") { it.third }, 0L)

        val synced = lines.joinToString("\n") { LrcParser.formatTag(it.first!!) + it.third }

        return Result(synced, null, lines.maxOf { it.second ?: it.first!! })
    }

    private fun textOf(node: Node): String {
        if (node.nodeType == Node.TEXT_NODE) return node.nodeValue
        if (node is Element && node.getAttribute("ttm:role") in skipped) return ""

        val children = node.childNodes

        return (0 until children.length).joinToString("") { textOf(children.item(it)) }
    }

    /** «1:02.500», «01:02:03.4», «12.3s», «850ms». */
    fun millis(value: String): Long? {
        val text = value.trim()

        if (text.endsWith("ms")) return text.dropLast(2).toDoubleOrNull()?.toLong()

        val parts = text.removeSuffix("s").split(':')

        if (parts.size > 3) return null

        var seconds = 0.0

        parts.forEach { seconds = seconds * 60 + (it.toDoubleOrNull() ?: return null) }

        return Math.round(seconds * 1000)
    }
}
