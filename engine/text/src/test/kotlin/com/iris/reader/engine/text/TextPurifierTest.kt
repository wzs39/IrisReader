package com.iris.reader.engine.text

import com.iris.reader.engine.text.purify.ReplaceRule
import com.iris.reader.engine.text.purify.TextPurifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextPurifierTest {

    @Test
    fun appliesPlainAndRegexRules() {
        val text = "正文开始（最新网址：www.example.invalid）继续阅读。错别字A。"
        val rules = listOf(
            ReplaceRule(
                id = "r1",
                name = "Remove site ad",
                pattern = "（最新网址：[^）]+）",
                replacement = "",
                isRegex = true,
            ),
            ReplaceRule(
                id = "r2",
                name = "Fix typo",
                pattern = "错别字A",
                replacement = "正确词B",
                isRegex = false,
            ),
        )
        val result = TextPurifier.purify(text, rules, bookId = "book-1")
        assertEquals("正文开始继续阅读。正确词B。", result.text)
        assertEquals(2, result.appliedRuleCount)
        assertTrue(result.errors.isEmpty())
    }

    @Test
    fun invalidRegexIsSkippedSafelyWithoutCrashing() {
        val text = "保留这段正文 [ad]"
        val rules = listOf(
            ReplaceRule(
                id = "bad",
                name = "Broken Regex",
                pattern = "([unclosed",
                replacement = "",
                isRegex = true,
            ),
            ReplaceRule(
                id = "good",
                name = "Plain Ad",
                pattern = " [ad]",
                replacement = "",
                isRegex = false,
            ),
        )
        val result = TextPurifier.purify(text, rules)
        assertEquals("保留这段正文", result.text)
        assertEquals(1, result.appliedRuleCount)
        assertEquals(1, result.errors.size)
        assertEquals("bad", result.errors.first().ruleId)
    }

    @Test
    fun bookScopedRulesTakePriorityOverGlobalRules() {
        val text = "VIP章节"
        val rules = listOf(
            ReplaceRule(
                id = "global",
                name = "Global",
                pattern = "VIP",
                replacement = "GLOBAL",
                isRegex = false,
                scopeBookId = null,
                priority = 100,
            ),
            ReplaceRule(
                id = "book",
                name = "Book",
                pattern = "VIP",
                replacement = "BOOK",
                isRegex = false,
                scopeBookId = "b-42",
                priority = 1,
            ),
        )
        val result = TextPurifier.purify(text, rules, bookId = "b-42")
        assertEquals("BOOK章节", result.text)

        val otherBook = TextPurifier.purify(text, rules, bookId = "b-99")
        assertEquals("GLOBAL章节", otherBook.text)
    }

    @Test
    fun guardsAgainstCatastrophicBacktrackingRegex() {
        val evilInput = "a".repeat(36) + "!"
        val evilRule = ReplaceRule(
            id = "redos",
            name = "Evil Backtrack",
            pattern = "(a+a+)+b",
            replacement = "",
            isRegex = true,
        )
        val result = TextPurifier.purify(
            text = evilInput,
            rules = listOf(evilRule),
            perRuleTimeoutMillis = 120L,
            maxRegexSteps = 10_000,
        )
        assertEquals(evilInput, result.text)
        assertEquals(1, result.errors.size)
        assertEquals("redos", result.errors.first().ruleId)
    }
}
