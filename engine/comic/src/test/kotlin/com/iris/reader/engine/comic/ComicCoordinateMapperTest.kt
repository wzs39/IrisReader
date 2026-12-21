package com.iris.reader.engine.comic

import com.iris.reader.engine.comic.crop.NormalizedCropRect
import com.iris.reader.engine.comic.interaction.ComicCoordinateMapper
import com.iris.reader.engine.comic.interaction.DualPageSlotBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ComicCoordinateMapperTest {

    @Test
    fun mapsPortraitImageWithHorizontalLetterboxAndRejectsMargins() {
        // 1000x2000 image in 1000x1000 viewport -> fitted size 500x1000, renderedLeft=250, renderedRight=750
        assertNull(
            ComicCoordinateMapper.mapTapToLocator(0, 100f, 500f, 1000f, 1000f, 1000, 2000),
        )
        assertNull(
            ComicCoordinateMapper.mapTapToLocator(0, 900f, 500f, 1000f, 1000f, 1000, 2000),
        )

        val center = ComicCoordinateMapper.mapTapToLocator(2, 500f, 500f, 1000f, 1000f, 1000, 2000)
        assertNotNull(center)
        assertEquals(2, center!!.pageIndex)
        assertEquals(0.5f, center.pinX, 0.001f)
        assertEquals(0.5f, center.pinY, 0.001f)

        val leftEdge = ComicCoordinateMapper.mapTapToLocator(2, 250f, 250f, 1000f, 1000f, 1000, 2000)
        assertNotNull(leftEdge)
        assertEquals(0f, leftEdge!!.pinX, 0.001f)
        assertEquals(0.25f, leftEdge.pinY, 0.001f)
    }

    @Test
    fun mapsLandscapeImageWithVerticalLetterboxAndRejectsTopBottomBars() {
        // 2000x1000 image in 1000x1000 viewport -> fitted size 1000x500, renderedTop=250, renderedBottom=750
        assertNull(
            ComicCoordinateMapper.mapTapToLocator(0, 500f, 100f, 1000f, 1000f, 2000, 1000),
        )
        assertNull(
            ComicCoordinateMapper.mapTapToLocator(0, 500f, 900f, 1000f, 1000f, 2000, 1000),
        )

        val hit = ComicCoordinateMapper.mapTapToLocator(0, 250f, 500f, 1000f, 1000f, 2000, 1000)
        assertNotNull(hit)
        assertEquals(0.25f, hit!!.pinX, 0.001f)
        assertEquals(0.5f, hit.pinY, 0.001f)
    }

    @Test
    fun mapsCroppedImageBackToOriginalNormalizedCoordinates() {
        val crop = NormalizedCropRect(left = 0.1f, top = 0.2f, right = 0.9f, bottom = 0.8f)
        // Image 1000x1000 cropped to 800x600 (4:3) fitted into 800x600 viewport -> fills exactly (0..800, 0..600)
        val topLeft = ComicCoordinateMapper.mapTapToLocator(
            pageIndex = 5,
            tapX = 0f,
            tapY = 0f,
            viewportWidth = 800f,
            viewportHeight = 600f,
            imageWidth = 1000,
            imageHeight = 1000,
            cropRect = crop,
        )
        assertNotNull(topLeft)
        assertEquals(0.1f, topLeft!!.pinX, 0.001f)
        assertEquals(0.2f, topLeft.pinY, 0.001f)

        val center = ComicCoordinateMapper.mapTapToLocator(5, 400f, 300f, 800f, 600f, 1000, 1000, crop)
        assertNotNull(center)
        assertEquals(0.5f, center!!.pinX, 0.001f)
        assertEquals(0.5f, center.pinY, 0.001f)

        val bottomRight = ComicCoordinateMapper.mapTapToLocator(5, 800f, 600f, 800f, 600f, 1000, 1000, crop)
        assertNotNull(bottomRight)
        assertEquals(0.9f, bottomRight!!.pinX, 0.001f)
        assertEquals(0.8f, bottomRight.pinY, 0.001f)
    }

    @Test
    fun mapsDualPageSlotsAndRejectsLetterboxInsideSlot() {
        val slots = listOf(
            DualPageSlotBounds(
                pageIndex = 4, // RTL left page
                slotLeft = 0f,
                slotTop = 0f,
                slotWidth = 1000f,
                slotHeight = 1000f,
                imageWidth = 500,
                imageHeight = 1000,
            ),
            DualPageSlotBounds(
                pageIndex = 3, // RTL right page
                slotLeft = 1000f,
                slotTop = 0f,
                slotWidth = 1000f,
                slotHeight = 1000f,
                imageWidth = 500,
                imageHeight = 1000,
            ),
        )

        val leftHit = ComicCoordinateMapper.mapDualPageTapToLocator(500f, 500f, slots)
        assertNotNull(leftHit)
        assertEquals(4, leftHit!!.pageIndex)
        assertEquals(0.5f, leftHit.pinX, 0.001f)

        val rightHit = ComicCoordinateMapper.mapDualPageTapToLocator(1500f, 250f, slots)
        assertNotNull(rightHit)
        assertEquals(3, rightHit!!.pageIndex)
        assertEquals(0.5f, rightHit.pinX, 0.001f)
        assertEquals(0.25f, rightHit.pinY, 0.001f)

        // Left slot horizontal letterbox bar (x=50 is outside fitted 250..750)
        assertNull(ComicCoordinateMapper.mapDualPageTapToLocator(50f, 500f, slots))
    }

    @Test
    fun unzoomsViewportPointAccurately() {
        // Center (500, 500), scale 2x, pan (+100, -50). Original point (600, 400) -> screen (800, 250).
        val (origX, origY) = ComicCoordinateMapper.unzoomViewportPoint(
            tapX = 800f,
            tapY = 250f,
            viewportWidth = 1000f,
            viewportHeight = 1000f,
            zoomScaleX = 2f,
            zoomScaleY = 2f,
            panOffsetX = 100f,
            panOffsetY = -50f,
        )
        assertEquals(600f, origX, 0.001f)
        assertEquals(400f, origY, 0.001f)
    }

    @Test
    fun forwardMapsPinToScreenRoundTripWithCropAndZoom() {
        val crop = NormalizedCropRect(left = 0.1f, top = 0.15f, right = 0.9f, bottom = 0.85f)
        val screenPt = ComicCoordinateMapper.mapPinToScreen(
            pinX = 0.42f,
            pinY = 0.58f,
            viewportWidth = 1000f,
            viewportHeight = 1400f,
            imageWidth = 1000,
            imageHeight = 1500,
            cropRect = crop,
            zoomScaleX = 2.0f,
            zoomScaleY = 2.0f,
            panOffsetX = 60f,
            panOffsetY = -40f,
        )
        assertNotNull(screenPt)
        val (unzoomX, unzoomY) = ComicCoordinateMapper.unzoomViewportPoint(
            tapX = screenPt!!.x,
            tapY = screenPt.y,
            viewportWidth = 1000f,
            viewportHeight = 1400f,
            zoomScaleX = 2.0f,
            zoomScaleY = 2.0f,
            panOffsetX = 60f,
            panOffsetY = -40f,
        )
        val inv = ComicCoordinateMapper.mapTapToLocator(
            pageIndex = 3,
            tapX = unzoomX,
            tapY = unzoomY,
            viewportWidth = 1000f,
            viewportHeight = 1400f,
            imageWidth = 1000,
            imageHeight = 1500,
            cropRect = crop,
        )
        assertNotNull(inv)
        assertEquals(0.42f, inv!!.pinX, 0.002f)
        assertEquals(0.58f, inv.pinY, 0.002f)

        // Pin hidden outside crop rect returns null
        assertNull(
            ComicCoordinateMapper.mapPinToScreen(
                pinX = 0.02f,
                pinY = 0.5f,
                viewportWidth = 1000f,
                viewportHeight = 1400f,
                imageWidth = 1000,
                imageHeight = 1500,
                cropRect = crop,
            ),
        )
    }
}
