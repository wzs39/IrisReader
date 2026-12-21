package com.iris.reader.engine.pdf.text

import android.graphics.pdf.PdfRenderer
import android.os.Build
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlin.math.max
import kotlin.math.min

data class PdfWordBox(
    val pageIndex: Int,
    val text: String,
    val normX: Float,
    val normY: Float,
    val normW: Float,
    val normH: Float,
    val lineIndex: Int,
    val wordIndexInLine: Int,
) {
    val normRight: Float get() = (normX + normW).coerceAtMost(1f)
    val normBottom: Float get() = (normY + normH).coerceAtMost(1f)
}

interface PdfPageTextLayerProvider {
    fun extractWords(document: PDDocument, pageIndex: Int): List<PdfWordBox>
}

/**
 * Optional Android 15 (API 35+) native PdfRenderer text-layer capability probe.
 * Uses reflection behind an SDK_INT gate so API 26–34 never crash on missing symbols.
 */
object Android35NativeTextProbe {
    const val MIN_NATIVE_TEXT_API: Int = 35

    fun isNativeTextApiAvailable(sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        if (sdkInt < MIN_NATIVE_TEXT_API) return false
        return runCatching {
            PdfRenderer.Page::class.java.getMethod("getTextContents")
            true
        }.getOrDefault(false)
    }
}

/**
 * Extracts normalized top-left-origin word bounding boxes [0..1] from PDFBox-Android
 * across API 26–35, preserving line/word indices for sentence context reconstruction.
 */
object PdfTextWordExtractor : PdfPageTextLayerProvider {

    override fun extractWords(document: PDDocument, pageIndex: Int): List<PdfWordBox> {
        if (pageIndex < 0 || pageIndex >= document.numberOfPages) return emptyList()
        val page = document.getPage(pageIndex)
        val box = page.cropBox ?: page.mediaBox ?: return emptyList()
        val rotation = ((page.rotation % 360) + 360) % 360
        val swaps = rotation == 90 || rotation == 270
        val effectiveW = (if (swaps) box.height else box.width).takeIf { it > 0f } ?: return emptyList()
        val effectiveH = (if (swaps) box.width else box.height).takeIf { it > 0f } ?: return emptyList()

        val words = mutableListOf<PdfWordBox>()
        val stripper = object : PDFTextStripper() {
            private var currentLine = 0
            private var currentWordInLine = 0
            private var lastBaselineY: Float? = null

            override fun writeLineSeparator() {
                super.writeLineSeparator()
                currentLine++
                currentWordInLine = 0
                lastBaselineY = null
            }

            override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                if (textPositions.isNullOrEmpty()) return

                // Track line breaks even when PDFTextStripper groups spans with differing Y baselines.
                val firstY = textPositions.first().yDirAdj
                val firstH = textPositions.first().heightDir.coerceAtLeast(1f)
                val prevY = lastBaselineY
                if (prevY != null && kotlin.math.abs(firstY - prevY) > firstH * 0.65f) {
                    currentLine++
                    currentWordInLine = 0
                }
                lastBaselineY = firstY

                val tokenBuffer = StringBuilder()
                var minX = Float.POSITIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var maxY = Float.NEGATIVE_INFINITY

                fun flushToken() {
                    if (tokenBuffer.isEmpty() || !minX.isFinite() || !minY.isFinite()) {
                        tokenBuffer.setLength(0)
                        minX = Float.POSITIVE_INFINITY
                        minY = Float.POSITIVE_INFINITY
                        maxX = Float.NEGATIVE_INFINITY
                        maxY = Float.NEGATIVE_INFINITY
                        return
                    }
                    val normX = (minX / effectiveW).coerceIn(0f, 1f)
                    val normY = (minY / effectiveH).coerceIn(0f, 1f)
                    val normRight = (maxX / effectiveW).coerceIn(normX, 1f)
                    val normBottom = (maxY / effectiveH).coerceIn(normY, 1f)
                    val normW = (normRight - normX).coerceAtLeast(0.002f)
                    val normH = (normBottom - normY).coerceAtLeast(0.002f)

                    words.add(
                        PdfWordBox(
                            pageIndex = pageIndex,
                            text = tokenBuffer.toString(),
                            normX = normX,
                            normY = normY,
                            normW = normW.coerceAtMost(1f - normX),
                            normH = normH.coerceAtMost(1f - normY),
                            lineIndex = currentLine,
                            wordIndexInLine = currentWordInLine++,
                        ),
                    )
                    tokenBuffer.setLength(0)
                    minX = Float.POSITIVE_INFINITY
                    minY = Float.POSITIVE_INFINITY
                    maxX = Float.NEGATIVE_INFINITY
                    maxY = Float.NEGATIVE_INFINITY
                }

                for (tp in textPositions) {
                    val unicode = tp.unicode ?: continue
                    if (unicode.isBlank()) {
                        flushToken()
                        continue
                    }

                    val isCjk = unicode.any { it.isCjkChar() }
                    if (isCjk) {
                        flushToken()
                    }

                    val x0 = tp.xDirAdj
                    val h = tp.heightDir.coerceAtLeast(1f)
                    val y0 = tp.yDirAdj - h
                    val x1 = x0 + tp.widthDirAdj.coerceAtLeast(0.5f)
                    val y1 = tp.yDirAdj

                    tokenBuffer.append(unicode)
                    minX = min(minX, x0)
                    minY = min(minY, y0)
                    maxX = max(maxX, x1)
                    maxY = max(maxY, y1)

                    if (isCjk) {
                        flushToken()
                    }
                }
                flushToken()
            }
        }

        stripper.sortByPosition = true
        stripper.startPage = pageIndex + 1
        stripper.endPage = pageIndex + 1
        stripper.getText(document)

        return words
    }

    private fun Char.isCjkChar(): Boolean {
        val code = code
        return code in 0x4E00..0x9FFF ||
            code in 0x3400..0x4DBF ||
            code in 0x3040..0x30FF ||
            code in 0xAC00..0xD7AF
    }
}
