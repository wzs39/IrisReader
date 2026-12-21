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

    @Test
    fun forwardMapsPointAndRectRoundTripAcrossModesAndZoom() {
        val modes = listOf(
            Triple(PdfViewportRect(0f, 0f, 1f, 1f), 1f, 0f), // ORIGINAL
            Triple(PdfViewportRect(0.1f, 0.1f, 0.9f, 0.9f), 1.5f, 40f), // AUTO_CROP zoomed
            Triple(PdfViewportRect(0.5f, 0.05f, 0.95f, 0.55f), 1.2f, -30f), // DUAL_COLUMN
        )

        for ((vp, zoom, panX) in modes) {
            val targetX = (vp.left + vp.right) * 0.5f
            val targetY = (vp.top + vp.bottom) * 0.5f
            val pt = PdfCoordinateMapper.mapPagePointToScreen(
                normX = targetX,
                normY = targetY,
                viewportWidth = 1000f,
                viewportHeight = 1400f,
                activeViewport = vp,
                pageAspectRatio = 0.75f,
                zoomScale = zoom,
                panOffsetX = panX,
                panOffsetY = 15f,
            )
            assertNotNull(pt)
            val inv = PdfCoordinateMapper.mapScreenTapToPageNormalized(
                tapX = pt!!.x,
                tapY = pt.y,
                viewportWidth = 1000f,
                viewportHeight = 1400f,
                activeViewport = vp,
                pageAspectRatio = 0.75f,
                zoomScale = zoom,
                panOffsetX = panX,
                panOffsetY = 15f,
            )
            assertNotNull(inv)
            assertEquals(targetX, inv!!.normX, 0.002f)
            assertEquals(targetY, inv.normY, 0.002f)
        }

        // Rect completely outside active dual-column viewport returns null
        val dualRight = PdfViewportRect(0.5f, 0f, 1f, 1f)
        assertNull(
            PdfCoordinateMapper.mapPageRectToScreen(
                pageRect = PdfViewportRect(0.1f, 0.1f, 0.3f, 0.2f),
                viewportWidth = 800f,
                viewportHeight = 1200f,
                activeViewport = dualRight,
                pageAspectRatio = 0.75f,
            ),
        )
        // Partially overlapping rect clips cleanly into viewport
        val clipped = PdfCoordinateMapper.mapPageRectToScreen(
            pageRect = PdfViewportRect(0.3f, 0.2f, 0.7f, 0.4f),
            viewportWidth = 800f,
            viewportHeight = 1200f,
            activeViewport = dualRight,
            pageAspectRatio = 0.75f,
        )
        assertNotNull(clipped)
        assertTrue(clipped!!.right > clipped.left && clipped.bottom > clipped.top)
    }
}
