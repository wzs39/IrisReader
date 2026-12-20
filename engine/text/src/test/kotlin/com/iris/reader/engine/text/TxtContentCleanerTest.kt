package com.iris.reader.engine.text

import com.iris.reader.engine.text.txt.TxtCleanOptions
import com.iris.reader.engine.text.txt.TxtContentCleaner
import org.junit.Assert.assertEquals
import org.junit.Test

class TxtContentCleanerTest {

    @Test
    fun stripsMixedLeadingSpacesAndCollapsesBlankLines() {
        val raw = "  \u3000\u3000第一段开头。\n\n\n\t  第二段开头。  "
        val paragraphs = TxtContentCleaner.cleanToParagraphs(raw, TxtCleanOptions(mergeHardLineWraps = false))
        assertEquals(listOf("第一段开头。", "第二段开头。"), paragraphs)
    }

    @Test
    fun mergesAbnormalHardLineWrapsWhilePreservingSentencesAndDialogue() {
        val raw = buildString {
            appendLine("  \u3000\u3000他沿着石板路向前走去，四周的灯火")
            appendLine("在夜风中轻轻摇曳，仿佛在诉说")
            appendLine("一段被遗忘的旧事。")
            appendLine("“你终于来了！”")
            appendLine("她轻声说道。")
        }

        val paragraphs = TxtContentCleaner.cleanToParagraphs(raw, TxtCleanOptions(mergeHardLineWraps = true))
        assertEquals(3, paragraphs.size)
        assertEquals("他沿着石板路向前走去，四周的灯火在夜风中轻轻摇曳，仿佛在诉说一段被遗忘的旧事。", paragraphs[0])
        assertEquals("“你终于来了！”", paragraphs[1])
        assertEquals("她轻声说道。", paragraphs[2])
    }

    @Test
    fun preservesShortPoetryLinesAndJoinsWrappedAsciiWordsWithSpace() {
        val poem = "床前明月光\n疑是地上霜\n举头望明月\n低头思故乡"
        val poemParas = TxtContentCleaner.cleanToParagraphs(poem, TxtCleanOptions(mergeHardLineWraps = true))
        assertEquals(4, poemParas.size)

        val wrappedEn = "This is a very long English sentence that gets wrapped\nmidway across two lines."
        val enParas = TxtContentCleaner.cleanToParagraphs(wrappedEn, TxtCleanOptions(mergeHardLineWraps = true))
        assertEquals(listOf("This is a very long English sentence that gets wrapped midway across two lines."), enParas)
    }
}
