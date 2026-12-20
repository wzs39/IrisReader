package com.iris.reader.engine.text.interaction

import com.iris.reader.core.model.TextLocator

class JumpBackStack(
    private val maxCapacity: Int = DEFAULT_MAX_CAPACITY,
) {
    init {
        require(maxCapacity > 0) { "maxCapacity must be positive" }
    }

    private val entries = ArrayDeque<TextLocator>(maxCapacity)

    val size: Int
        get() = entries.size

    val canGoBack: Boolean
        get() = entries.isNotEmpty()

    fun push(locator: TextLocator) {
        val top = entries.lastOrNull()
        if (top != null && top.chapterIndex == locator.chapterIndex && top.charOffset == locator.charOffset) {
            return
        }
        if (entries.size >= maxCapacity) {
            entries.removeFirst()
        }
        entries.addLast(locator)
    }

    fun pop(): TextLocator? = if (entries.isEmpty()) null else entries.removeLast()

    fun peek(): TextLocator? = entries.lastOrNull()

    fun clear() {
        entries.clear()
    }

    fun snapshot(): List<TextLocator> = entries.toList()

    companion object {
        const val DEFAULT_MAX_CAPACITY: Int = 20
    }
}
