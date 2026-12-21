package com.iris.reader.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JumpBackStackTest {

    @Test
    fun genericStackFollowsLifoAndEvictsOldest() {
        val stack = JumpBackStack<Int>(maxCapacity = 3)
        assertFalse(stack.canGoBack)
        assertNull(stack.pop())

        stack.push(1)
        stack.push(1) // consecutive duplicate skipped
        stack.push(2)
        stack.push(3)
        stack.push(4) // evicts 1

        assertEquals(3, stack.size)
        assertEquals(listOf(2, 3, 4), stack.snapshot())
        assertEquals(4, stack.peek())
        assertEquals(4, stack.pop())
        assertEquals(3, stack.pop())
        assertEquals(2, stack.pop())
        assertFalse(stack.canGoBack)
    }

    @Test
    fun textAndPdfFactoriesDeduplicateByLogicalPosition() {
        val textStack = textJumpBackStack()
        textStack.push(TextLocator(chapterIndex = 2, charOffset = 50, quoteSnippet = "a"))
        textStack.push(TextLocator(chapterIndex = 2, charOffset = 50, quoteSnippet = "b"))
        assertEquals(1, textStack.size)

        val pdfStack = pdfJumpBackStack()
        pdfStack.push(PdfLocator(pageIndex = 10, normX = 0.1f, normY = 0.2f))
        pdfStack.push(PdfLocator(pageIndex = 10, normX = 0.5f, normY = 0.6f))
        assertEquals(1, pdfStack.size)
        pdfStack.push(PdfLocator(pageIndex = 25))
        assertEquals(2, pdfStack.size)
        assertEquals(25, pdfStack.pop()?.pageIndex)
        pdfStack.clear()
        assertFalse(pdfStack.canGoBack)
    }
}
