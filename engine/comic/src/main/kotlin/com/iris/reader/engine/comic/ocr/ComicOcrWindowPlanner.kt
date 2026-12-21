package com.iris.reader.engine.comic.ocr

import com.iris.reader.core.model.OcrRecognizedElement
import kotlin.math.abs
import kotlin.math.hypot

data class ComicOcrWindow(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val tapNormX: Float,
    val tapNormY: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val localTapX: Float
        get() = if (width > 0f) ((tapNormX - left) / width).coerceIn(0f, 1f) else 0.5f
    val localTapY: Float
        get() = if (height > 0f) ((tapNormY - top) / height).coerceIn(0f, 1f) else 0.5f
}

data class PixelCropRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

object ComicOcrWindowPlanner {
    const val DEFAULT_WINDOW_WIDTH: Float = 0.36f
    const val DEFAULT_WINDOW_HEIGHT: Float = 0.18f
    private const val MAX_CONTEXT_LENGTH: Int = 200
    private const val LINE_BUCKET_THRESHOLD: Float = 0.14f

    fun planWindow(
        pinX: Float,
        pinY: Float,
        windowWidth: Float = DEFAULT_WINDOW_WIDTH,
        windowHeight: Float = DEFAULT_WINDOW_HEIGHT,
    ): ComicOcrWindow {
        val safeW = windowWidth.coerceIn(0.08f, 1f)
        val safeH = windowHeight.coerceIn(0.06f, 1f)
        val cx = if (pinX.isFinite()) pinX.coerceIn(0f, 1f) else 0.5f
        val cy = if (pinY.isFinite()) pinY.coerceIn(0f, 1f) else 0.5f

        val left = (cx - safeW * 0.5f).coerceIn(0f, 1f - safeW)
        val top = (cy - safeH * 0.5f).coerceIn(0f, 1f - safeH)
        return ComicOcrWindow(
            left = left,
            top = top,
            right = (left + safeW).coerceAtMost(1f),
            bottom = (top + safeH).coerceAtMost(1f),
            tapNormX = cx,
            tapNormY = cy,
        )
    }

    fun toPixelRect(
        window: ComicOcrWindow,
        imageWidth: Int,
        imageHeight: Int,
    ): PixelCropRect {
        val safeW = imageWidth.coerceAtLeast(1)
        val safeH = imageHeight.coerceAtLeast(1)
        val left = (window.left * safeW).toInt().coerceIn(0, safeW - 1)
        val top = (window.top * safeH).toInt().coerceIn(0, safeH - 1)
        val right = (window.right * safeW).toInt().coerceIn(left + 1, safeW)
        val bottom = (window.bottom * safeH).toInt().coerceIn(top + 1, safeH)
        return PixelCropRect(left = left, top = top, right = right, bottom = bottom)
    }

    fun pickClosestRecognizedText(
        elements: List<OcrRecognizedElement>,
        localTapX: Float,
        localTapY: Float,
    ): Pair<String, String>? {
        val valid = elements.filter { it.text.isNotBlank() }
        if (valid.isEmpty()) return null

        val tx = if (localTapX.isFinite()) localTapX.coerceIn(0f, 1f) else 0.5f
        val ty = if (localTapY.isFinite()) localTapY.coerceIn(0f, 1f) else 0.5f

        val containing = valid.filter { el ->
            tx >= el.normLeft && tx <= el.normRight && ty >= el.normTop && ty <= el.normBottom
        }
        val matched = if (containing.isNotEmpty()) {
            containing.minByOrNull { el ->
                (el.normRight - el.normLeft).coerceAtLeast(0f) *
                    (el.normBottom - el.normTop).coerceAtLeast(0f)
            }
        } else {
            valid.minByOrNull { el ->
                val cx = tx.coerceIn(el.normLeft, el.normRight.coerceAtLeast(el.normLeft))
                val cy = ty.coerceIn(el.normTop, el.normBottom.coerceAtLeast(el.normTop))
                hypot(tx - cx, ty - cy)
            }
        } ?: return null

        val context = buildReadingContext(valid)
        return matched.text.trim() to context
    }

    private fun buildReadingContext(elements: List<OcrRecognizedElement>): String {
        val sortedByY = elements.sortedBy { (it.normTop + it.normBottom) * 0.5f }
        val lines = ArrayList<MutableList<OcrRecognizedElement>>()
        val centers = ArrayList<Float>()
        for (el in sortedByY) {
            val cy = (el.normTop + el.normBottom) * 0.5f
            val idx = centers.indexOfFirst { abs(it - cy) <= LINE_BUCKET_THRESHOLD }
            if (idx >= 0) {
                lines[idx].add(el)
            } else {
                lines.add(mutableListOf(el))
                centers.add(cy)
            }
        }

        val sb = StringBuilder()
        var prevChar: Char? = null
        for (line in lines) {
            line.sortBy { it.normLeft }
            for (el in line) {
                val token = el.text.trim()
                if (token.isEmpty()) continue
                if (prevChar != null && !isCjkOrKana(prevChar) && !isCjkOrKana(token.first())) {
                    sb.append(' ')
                }
                sb.append(token)
                prevChar = token.last()
                if (sb.length >= MAX_CONTEXT_LENGTH) {
                    return sb.substring(0, MAX_CONTEXT_LENGTH).trim()
                }
            }
        }
        return sb.toString().trim()
    }

    private fun isCjkOrKana(c: Char): Boolean {
        val code = c.code
        return code in 0x3040..0x30FF ||
            code in 0x3400..0x9FFF ||
            code in 0xAC00..0xD7AF
    }
}
