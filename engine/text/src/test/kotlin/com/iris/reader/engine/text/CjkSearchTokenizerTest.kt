package com.iris.reader.engine.text

import com.iris.reader.engine.text.search.CjkSearchTokenizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CjkSearchTokenizerTest {

    @Test
    fun indexesChineseBigramsSoSubstringMatches() {
        val indexed = CjkSearchTokenizer.tokenizeForIndex("深度学习与机器学习导论")
        val tokens = indexed.split(" ").toSet()
        assertTrue(tokens.contains("机器"))
        assertTrue(tokens.contains("器学"))
        assertTrue(tokens.contains("学习"))
        assertTrue(tokens.contains("论"))

        val query = CjkSearchTokenizer.buildFtsQuery("机器学习")
        assertNotNull(query)
        val queryTokens = query!!.split(" ").map { it.trim('"') }
        assertTrue(tokens.containsAll(queryTokens))
    }

    @Test
    fun handlesMixedChineseEnglishAndSingleCharQueries() {
        val indexed = CjkSearchTokenizer.tokenizeForIndex("Kotlin 协程入门")
        assertTrue(indexed.contains("kotlin"))
        assertTrue(indexed.contains("协程"))

        val singleQuery = CjkSearchTokenizer.buildFtsQuery("书")
        assertEquals("\"书\"*", singleQuery)
    }

    @Test
    fun sanitizesMaliciousFtsOperatorsSafely() {
        val query = CjkSearchTokenizer.buildFtsQuery(""""hello" * - : ( ) OR NEAR AND world""")
        assertNotNull(query)
        assertTrue(!query!!.contains("*"))
        assertTrue(!query.contains("("))
        assertTrue(!query.contains(")"))
        assertTrue(!query.contains(":"))
        assertTrue(query.contains("\"hello\""))
        assertTrue(query.contains("\"world\""))

        assertNull(CjkSearchTokenizer.buildFtsQuery(""" * - : ( ) """))
    }

    @Test
    fun extractsAccurateSnippetAndCharOffset() {
        val text = "在古老的图书馆里，关于机器学习的经典教材静静地躺在木架上。"
        val hit = CjkSearchTokenizer.extractSnippet(text, "机器学习", radiusChars = 8)
        assertNotNull(hit)
        assertEquals(text.indexOf("机器学习"), hit!!.charOffset)
        val highlighted = hit.snippet.substring(hit.matchStartInSnippet, hit.matchEndInSnippet)
        assertEquals("机器学习", highlighted)
    }
}
