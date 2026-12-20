package com.iris.reader.engine.text

import com.iris.reader.core.model.TextLocator
import com.iris.reader.engine.text.interaction.JumpBackStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JumpBackStackTest {

    @Test
    fun pushPopFollowsLifoAndDeduplicatesConsecutiveSamePosition() {
        val stack = JumpBackStack(maxCapacity = 5)
        assertFalse(stack.canGoBack)
        assertNull(stack.pop())

        val p1 = TextLocator(chapterIndex = 1, charOffset = 100)
        val p1Dup = TextLocator(chapterIndex = 1, charOffset = 100, quoteSnippet = "same")
        val p2 = TextLocator(chapterIndex = 3, charOffset = 250)

        stack.push(p1)
        stack.push(p1Dup)
        assertEquals(1, stack.size)

        stack.push(p2)
        assertEquals(2, stack.size)
        assertTrue(stack.canGoBack)
        assertEquals(p2, stack.pop())
        assertEquals(p1, stack.pop())
        assertFalse(stack.canGoBack)
    }

    @Test
    fun evictsOldestEntryWhenCapacityExceeded() {
        val stack = JumpBackStack(maxCapacity = 3)
        for (i in 0 until 5) {
            stack.push(TextLocator(chapterIndex = i, charOffset = i * 10))
        }
        assertEquals(3, stack.size)
        assertEquals(listOf(2, 3, 4), stack.snapshot().map { it.chapterIndex })

        stack.clear()
        assertEquals(0, stack.size)
        assertFalse(stack.canGoBack)
    }
}
