package com.iris.reader.feature.notes.export

import com.iris.reader.core.model.Book
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.Locator
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.VocabularyEntry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object MarkdownExporter {

    private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)

    fun semanticTag(highlightColorKey: String): String = when (highlightColorKey.trim().lowercase(Locale.ROOT)) {
        "lemon" -> "[重点]"
        "mint" -> "[定义]"
        "soda_blue" -> "[摘录]"
        "peach" -> "[疑问]"
        "lilac" -> "[AI锚点]"
        else -> "[批注]"
    }

    fun formatLocator(locator: Locator): String = when (locator) {
        is TextLocator -> "第 ${locator.chapterIndex + 1} 章 · 字符偏移 ${locator.charOffset}"
        is PdfLocator -> {
            if (locator.normW > 0f && locator.normH > 0f) {
                "第 ${locator.pageIndex + 1} 页 · 区域便签"
            } else {
                "第 ${locator.pageIndex + 1} 页"
            }
        }
        is ComicLocator -> {
            val x = "%.2f".format(Locale.US, locator.pinX)
            val y = "%.2f".format(Locale.US, locator.pinY)
            "第 ${locator.pageIndex + 1} 页 · 图钉 ($x, $y)"
        }
    }

    fun exportBookNotes(
        book: Book,
        notes: List<NoteAnnotation>,
        vocabulary: List<VocabularyEntry> = emptyList(),
        exportedAtMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val activeNotes = notes.filter { !it.isDeleted && it.bookId == book.id }
            .sortedBy { it.updatedAt }
        val activeVocab = vocabulary.filter { !it.isDeleted && it.bookId == book.id }
            .sortedBy { it.word.lowercase(Locale.ROOT) }
        val timestamp = DATE_FORMATTER.format(Instant.ofEpochMilli(exportedAtMillis).atZone(zoneId))

        return buildString {
            appendLine("# ${book.title}")
            appendLine()
            if (book.author.isNotBlank()) {
                appendLine("- **作者**：${book.author}")
            }
            appendLine("- **格式**：${book.format.name}")
            appendLine("- **导出时间**：$timestamp")
            appendLine("- **统计**：${activeNotes.size} 条笔记 · ${activeVocab.size} 个生词")
            appendLine()

            appendLine("## 读书笔记")
            appendLine()
            if (activeNotes.isEmpty()) {
                appendLine("_暂无笔记_")
                appendLine()
            } else {
                for (note in activeNotes) {
                    appendNoteBlock(note)
                }
            }

            if (activeVocab.isNotEmpty()) {
                appendLine("## 生词本")
                appendLine()
                appendVocabularyTable(activeVocab)
            }
        }.trimEnd() + "\n"
    }

    fun exportGlobalSummary(
        books: List<Book>,
        notes: List<NoteAnnotation>,
        vocabulary: List<VocabularyEntry> = emptyList(),
        exportedAtMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val booksById = books.associateBy { it.id }
        val activeNotes = notes.filter { !it.isDeleted }
        val activeVocab = vocabulary.filter { !it.isDeleted }
        val timestamp = DATE_FORMATTER.format(Instant.ofEpochMilli(exportedAtMillis).atZone(zoneId))

        val notesByBook = activeNotes.groupBy { it.bookId }
        val vocabByBook = activeVocab.groupBy { it.bookId }
        val bookIds = (notesByBook.keys + vocabByBook.keys).sortedBy { id ->
            booksById[id]?.title?.lowercase(Locale.ROOT) ?: id
        }

        return buildString {
            appendLine("# IrisReader 读书笔记汇总")
            appendLine()
            appendLine("- **导出时间**：$timestamp")
            appendLine("- **涉及书籍**：${bookIds.size} 本")
            appendLine("- **统计**：${activeNotes.size} 条笔记 · ${activeVocab.size} 个生词")
            appendLine()

            if (bookIds.isEmpty()) {
                appendLine("_暂无笔记与生词记录_")
            } else {
                for (bookId in bookIds) {
                    val book = booksById[bookId]
                    val title = book?.title ?: "未知书籍 ($bookId)"
                    appendLine("## $title")
                    appendLine()
                    if (book != null) {
                        val meta = buildList {
                            if (book.author.isNotBlank()) add("作者：${book.author}")
                            add("格式：${book.format.name}")
                        }.joinToString(" · ")
                        appendLine("_${meta}_")
                        appendLine()
                    }
                    notesByBook[bookId].orEmpty().sortedBy { it.updatedAt }.forEach { note ->
                        appendNoteBlock(note)
                    }
                    val bookVocab = vocabByBook[bookId].orEmpty().sortedBy { it.word.lowercase(Locale.ROOT) }
                    if (bookVocab.isNotEmpty()) {
                        appendLine("### 生词本")
                        appendLine()
                        appendVocabularyTable(bookVocab)
                        appendLine()
                    }
                }
            }
        }.trimEnd() + "\n"
    }

    private fun StringBuilder.appendNoteBlock(note: NoteAnnotation) {
        appendLine("### ${semanticTag(note.highlightColorKey)} ${formatLocator(note.locator)}")
        appendLine()
        if (note.quoteText.isNotBlank()) {
            note.quoteText.replace("\r\n", "\n").replace('\r', '\n').split('\n').forEach { line ->
                appendLine("> $line")
            }
            appendLine()
        }
        if (note.comment.isNotBlank()) {
            appendLine(note.comment.trim())
            appendLine()
        }
    }

    private fun StringBuilder.appendVocabularyTable(entries: List<VocabularyEntry>) {
        appendLine("| 单词 | 音标 | 释义 | 原句出处 |")
        appendLine("| --- | --- | --- | --- |")
        for (entry in entries) {
            val word = escapeTableCell(entry.word)
            val phonetic = escapeTableCell(entry.phonetic)
            val definition = escapeTableCell(entry.briefDefinition)
            val context = escapeTableCell(
                buildString {
                    if (entry.contextSentence.isNotBlank()) {
                        append(entry.contextSentence)
                        append("（")
                        append(formatLocator(entry.locator))
                        append("）")
                    } else {
                        append(formatLocator(entry.locator))
                    }
                },
            )
            appendLine("| $word | $phonetic | $definition | $context |")
        }
    }

    private fun escapeTableCell(raw: String): String = raw
        .replace("\\", "\\\\")
        .replace("|", "\\|")
        .replace("\r\n", "<br>")
        .replace("\r", "<br>")
        .replace("\n", "<br>")
        .trim()
}
