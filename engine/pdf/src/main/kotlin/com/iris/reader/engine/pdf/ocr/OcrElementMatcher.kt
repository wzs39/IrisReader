package com.iris.reader.engine.pdf.ocr

import com.iris.reader.core.model.OcrRecognizedElement
import com.iris.reader.core.model.PdfLocator
import kotlin.math.abs
import kotlin.math.hypot

object OcrElementMatcher {

    const val MAX_SNAP_DISTANCE: Float = 0.28f
    private const val MAX_CONTEXT_LENGTH: Int = 240
    private const val LINE_BUCKET_THRESHOLD: Float = 0.14f

    fun matchElement(
        elements: List<OcrRecognizedElement>,
        localTapX: Float,
        localTapY: Float,
        maxSnapDistance: Float = MAX_SNAP_DISTANCE,
    ): OcrWordHit? {
        val valid = elements.filter { it.text.isNotBlank() }
        if (valid.isEmpty()) return null

        val tx = if (localTapX.isFinite()) localTapX.coerceIn(0f, 1f) else 0.5f
        val ty = if (localTapY.isFinite()) localTapY.coerceIn(0f, 1f) else 0.5f

        // Priority 1: direct hit inside bounding box (prefer smallest area when overlapping)
        val containing = valid.filter { el ->
            tx >= el.normLeft && tx <= el.normRight && ty >= el.normTop && ty <= el.normBottom
        }
        val matched = if (containing.isNotEmpty()) {
            containing.minByOrNull { el ->
                val area = (el.normRight - el.normLeft).coerceAtLeast(0f) *
                    (el.normBottom - el.normTop).coerceAtLeast(0f)
                area
            }
        } else {
            // Priority 2: nearest box within maxSnapDistance
            valid.map { el -> el to distanceToBox(tx, ty, el) }
                .minByOrNull { it.second }
                ?.takeIf { it.second <= maxSnapDistance }
                ?.first
        } ?: return null

        val context = buildSentenceContext(valid)
        val left = matched.normLeft.coerceIn(0f, 1f)
        val top = matched.normTop.coerceIn(0f, 1f)
        val width = (matched.normRight.coerceIn(left, 1f) - left).coerceAtLeast(0.01f).coerceAtMost(1f - left)
        val height = (matched.normBottom.coerceIn(top, 1f) - top).coerceAtLeast(0.01f).coerceAtMost(1f - top)

        return OcrWordHit(
            word = matched.text.trim(),
            sentenceContext = context,
            localNormX = left,
            localNormY = top,
            localNormW = width,
            localNormH = height,
        )
    }

    fun mapHitToPageLocator(
        pageIndex: Int,
        cropWindow: OcrCropWindow,
        hit: OcrWordHit,
    ): PdfLocator = OcrCropWindowPlanner.mapLocalBoxToPageLocator(
        pageIndex = pageIndex,
        window = cropWindow,
        localNormX = hit.localNormX,
        localNormY = hit.localNormY,
        localNormW = hit.localNormW,
        localNormH = hit.localNormH,
        quoteSnippet = hit.sentenceContext,
    )

    private fun distanceToBox(x: Float, y: Float, el: OcrRecognizedElement): Float {
        val closestX = x.coerceIn(el.normLeft, el.normRight.coerceAtLeast(el.normLeft))
        val closestY = y.coerceIn(el.normTop, el.normBottom.coerceAtLeast(el.normTop))
        return hypot(x - closestX, y - closestY)
    }

    private fun buildSentenceContext(elements: List<OcrRecognizedElement>): String {
        // Group elements into visual reading lines, then sort left-to-right within each line.
        val sortedByY = elements.sortedBy { (it.normTop + it.normBottom) * 0.5f }
        val lines = ArrayList<MutableList<OcrRecognizedElement>>()
        val lineCenters = ArrayList<Float>()

        for (el in sortedByY) {
            val cy = (el.normTop + el.normBottom) * 0.5f
            val matchIdx = lineCenters.indexOfFirst { center -> abs(center - cy) <= LINE_BUCKET_THRESHOLD }
            if (matchIdx >= 0) {
                lines[matchIdx].add(el)
            } else {
                lines.add(mutableListOf(el))
                lineCenters.add(cy)
            }
        }

        val sb = StringBuilder()
        var prevChar: Char? = null
        for (line in lines) {
            line.sortBy { it.normLeft }
            for (el in line) {
                val token = el.text.trim()
                if (token.isEmpty()) continue
                val first = token.first()
                if (prevChar != null && !isCjkOrKana(prevChar) && !isCjkOrKana(first)) {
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
