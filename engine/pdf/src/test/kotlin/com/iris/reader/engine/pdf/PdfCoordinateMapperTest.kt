package com.iris.reader.engine.pdf

import com.iris.reader.engine.pdf.interaction.PdfCoordinateMapper
import com.iris.reader.engine.pdf.model.PdfViewportRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfCoordinateMapperTest {

    @Test
    fun mapsOriginalModeAndRejectsLetterboxMargins() {
        // Page aspect 0.5 (e.g., 500x1000) in 1000x1000 viewport -> rendered x in [250..750], y in [0..1000]
        val full = PdfViewportRect(0f, 0f, 1f, 1f)
        assertNull(
            PdfCoordinateMapper.mapScreenTapToPageNormalized(100f, 500f, 1000f, 1000f, full, pageAspectRatio = 0.5f),
        )
        val center = PdfCoordinateMapper.mapScreenTapToPageNormalized(500f, 500f, 1000f, 1000f, full, pageAspectRatio = 0.5f)
        assertNotNull(center)
        assertEquals(0.5f, center!!.normX, 0.001f)
        assertEquals(0.5f, center.normY, 0.001f)

        val edge = PdfCoordinateMapper.mapScreenTapToPageNormalized(250f, 250f, 1000f, 1000f, full, pageAspectRatio = 0.5f)
        assertNotNull(edge)
        assertEquals(0f, edge!!.normX, 0.001f)
        assertEquals(0.25f, edge.normY, 0.001f)
    }

    @Test
    fun mapsAutoCropAndDualColumnSubViewportBackToFullPageCoords() {
        // Cropped / right-column sub-viewport [0.5..0.9, 0.4..0.9] on square page (aspect 1.0)
        // Slice aspect = 0.4 / 0.5 = 0.8 -> in 800x1000 viewport fills (0..800, 0..1000) exactly
        val sub = PdfViewportRect(left = 0.5f, top = 0.4f, right = 0.9f, bottom = 0.9f)
        val topLeft = PdfCoordinateMapper.mapScreenTapToPageNormalized(0f, 0f, 800f, 1000f, sub, pageAspectRatio = 1f)
        assertNotNull(topLeft)
        assertEquals(0.5f, topLeft!!.normX, 0.001f)
        assertEquals(0.4f, topLeft.normY, 0.001f)

        val mid = PdfCoordinateMapper.mapScreenTapToPageNormalized(400f, 500f, 800f, 1000f, sub, pageAspectRatio = 1f)
        assertNotNull(mid)
        assertEquals(0.7f, mid!!.normX, 0.001f)
        assertEquals(0.65f, mid.normY, 0.001f)
    }

    @Test
    fun invertsZoomAndPanCorrectlyAndCapsRenderTargetSize() {
        val full = PdfViewportRect(0f, 0f, 1f, 1f)
        // Square page fills 1000x1000. Zoom 2x, pan (+100, -50): orig (600, 400) -> screen (800, 250)
        val hit = PdfCoordinateMapper.mapScreenTapToPageNormalized(
            tapX = 800f,
            tapY = 250f,
            viewportWidth = 1000f,
            viewportHeight = 1000f,
            activeViewport = full,
            pageAspectRatio = 1f,
            zoomScale = 2f,
            panOffsetX = 100f,
            panOffsetY = -50f,
        )
        assertNotNull(hit)
        assertEquals(0.6f, hit!!.normX, 0.001f)
        assertEquals(0.4f, hit.normY, 0.001f)

        val (tw, th) = PdfCoordinateMapper.computeRenderTargetSize(4000f, 3000f, full, pageAspectRatio = 0.75f, maxEdgePx = 2048)
        assertTrue(maxOf(tw, th) <= 2048)
    }
}
