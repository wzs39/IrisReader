package com.iris.reader.core.model

/**
 * Bounded LIFO jump history stack shared across text and PDF readers.
 * Consecutive pushes representing the same logical position are deduplicated.
 */
class JumpBackStack<T>(
    private val maxCapacity: Int = DEFAULT_MAX_CAPACITY,
    private val areSamePosition: (T, T) -> Boolean = { a, b -> a == b },
) {
    init {
        require(maxCapacity > 0) { "maxCapacity must be positive" }
    }

    private val entries = ArrayDeque<T>(maxCapacity)

    val size: Int
        get() = entries.size

    val canGoBack: Boolean
        get() = entries.isNotEmpty()

    fun push(item: T) {
        val top = entries.lastOrNull()
        if (top != null && areSamePosition(top, item)) {
            return
        }
        if (entries.size >= maxCapacity) {
            entries.removeFirst()
        }
        entries.addLast(item)
    }

    fun pop(): T? = if (entries.isEmpty()) null else entries.removeLast()

    fun peek(): T? = entries.lastOrNull()

    fun clear() {
        entries.clear()
    }

    fun snapshot(): List<T> = entries.toList()

    companion object {
        const val DEFAULT_MAX_CAPACITY: Int = 20
    }
}

fun textJumpBackStack(
    maxCapacity: Int = JumpBackStack.DEFAULT_MAX_CAPACITY,
): JumpBackStack<TextLocator> = JumpBackStack(
    maxCapacity = maxCapacity,
    areSamePosition = { a, b -> a.chapterIndex == b.chapterIndex && a.charOffset == b.charOffset },
)

fun pdfJumpBackStack(
    maxCapacity: Int = JumpBackStack.DEFAULT_MAX_CAPACITY,
): JumpBackStack<PdfLocator> = JumpBackStack(
    maxCapacity = maxCapacity,
    areSamePosition = { a, b -> a.pageIndex == b.pageIndex },
)
