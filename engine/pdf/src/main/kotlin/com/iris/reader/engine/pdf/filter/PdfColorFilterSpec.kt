package com.iris.reader.engine.pdf.filter

import com.iris.reader.engine.pdf.model.PdfColorFilterMode
import kotlin.math.roundToInt

/**
 * Pure Kotlin 4x5 ColorMatrix generator (20 elements matching Android's android.graphics.ColorMatrix)
 * so eye-care filter math is 100% unit-testable on the JVM.
 */
object PdfColorFilterSpec {

    fun matrixFor(mode: PdfColorFilterMode): FloatArray = when (mode) {
        PdfColorFilterMode.ORIGINAL -> floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )

        // Maps pure white (255,255,255) -> soft ink-night gray (29,29,29 = #1D1D1D)
        // and pure black (0,0,0) -> soft light gray (191,191,191 = #BFBFBF).
        PdfColorFilterMode.NIGHT_SOFT_INVERT -> floatArrayOf(
            -0.635f, 0f, 0f, 0f, 191f,
            0f, -0.635f, 0f, 0f, 191f,
            0f, 0f, -0.635f, 0f, 191f,
            0f, 0f, 0f, 1f, 0f,
        )

        // Warm parchment paper tone: subtly attenuates blue channel while keeping ink crisp.
        PdfColorFilterMode.PARCHMENT_WARM -> floatArrayOf(
            0.96f, 0f, 0f, 0f, 0f,
            0f, 0.91f, 0f, 0f, 0f,
            0f, 0f, 0.80f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )

        // Grayscale + contrast stretch to sharpen faint scanned textbook prints.
        PdfColorFilterMode.HIGH_CONTRAST_EINK -> floatArrayOf(
            0.43355f, 0.85115f, 0.16530f, 0f, -57.6f,
            0.43355f, 0.85115f, 0.16530f, 0f, -57.6f,
            0.43355f, 0.85115f, 0.16530f, 0f, -57.6f,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    fun applyMatrixToRgb(
        matrix: FloatArray,
        r: Int,
        g: Int,
        b: Int,
        a: Int = 255,
    ): Triple<Int, Int, Int> {
        require(matrix.size == 20) { "ColorMatrix must have exactly 20 elements" }
        val outR = (matrix[0] * r + matrix[1] * g + matrix[2] * b + matrix[3] * a + matrix[4])
            .roundToInt().coerceIn(0, 255)
        val outG = (matrix[5] * r + matrix[6] * g + matrix[7] * b + matrix[8] * a + matrix[9])
            .roundToInt().coerceIn(0, 255)
        val outB = (matrix[10] * r + matrix[11] * g + matrix[12] * b + matrix[13] * a + matrix[14])
            .roundToInt().coerceIn(0, 255)
        return Triple(outR, outG, outB)
    }
}
