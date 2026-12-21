package com.iris.reader.engine.comic

import com.iris.reader.engine.comic.crop.NormalizedCropRect
import com.iris.reader.engine.comic.image.ExifOrientation
import com.iris.reader.engine.comic.image.ExifRenderPolicy
import com.iris.reader.engine.comic.interaction.ComicCropViewport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicCropViewportTest {

    @Test
    fun fullCropReturnsIdentityTransform() {
        val transform = ComicCropViewport.computeTransform(
            viewportWidth = 1000f,
            viewportHeight = 2000f,
            imageWidth = 1000,
            imageHeight = 1000,
            cropRect = NormalizedCropRect.FULL,
        )
        assertTrue(transform.isIdentity)
        assertEquals(1f, transform.scale, 0.0001f)
        assertEquals(0f, transform.translationX, 0.0001f)
        assertEquals(0f, transform.translationY, 0.0001f)
        assertEquals(1000f, transform.renderedWidth, 0.001f)
        assertEquals(1000f, transform.renderedHeight, 0.001f)
        assertEquals(0f, transform.renderedLeft, 0.001f)
        assertEquals(500f, transform.renderedTop, 0.001f)
    }

    @Test
    fun asymmetricCropComputesScaleTranslationAndAspectRatio() {
        // Crop right-bottom quadrant [0.2..1.0, 0.0..0.8] of 1000x1000 in 800x800 viewport.
        val crop = NormalizedCropRect(left = 0.2f, top = 0.0f, right = 1.0f, bottom = 0.8f)
        val transform = ComicCropViewport.computeTransform(
            viewportWidth = 800f,
            viewportHeight = 800f,
            imageWidth = 1000,
            imageHeight = 1000,
            cropRect = crop,
        )
        assertFalse(transform.isIdentity)
        assertEquals(1.25f, transform.scale, 0.001f)
        assertEquals(1f, transform.displayAspectRatio, 0.001f)
        assertEquals(800f, transform.renderedWidth, 0.001f)
        assertEquals(800f, transform.renderedHeight, 0.001f)
        // Crop center is (0.6, 0.4) -> dx = +0.1*800 = +80, dy = -0.1*800 = -80; scaled by -1.25 -> (-100, +100)
        assertEquals(-100f, transform.translationX, 0.001f)
        assertEquals(100f, transform.translationY, 0.001f)
    }

    @Test
    fun guardsAgainstDegenerateNanOrZeroDimensions() {
        val nanCrop = NormalizedCropRect(Float.NaN, 0f, 1f, 1f)
        assertEquals(NormalizedCropRect.FULL, ComicCropViewport.sanitizeCrop(nanCrop))

        val tinyCrop = NormalizedCropRect(0.5f, 0.5f, 0.502f, 0.502f)
        assertEquals(NormalizedCropRect.FULL, ComicCropViewport.sanitizeCrop(tinyCrop))

        val zeroViewport = ComicCropViewport.computeTransform(0f, 0f, 1000, 1000, tinyCrop)
        assertTrue(zeroViewport.scale.isFinite())
        assertTrue(zeroViewport.translationX.isFinite())
        assertTrue(zeroViewport.renderedWidth == 0f)
        assertEquals(1f, ComicCropViewport.computeCroppedAspectRatio(0, 0, tinyCrop), 0.0001f)
    }

    @Test
    fun exifRenderPolicyAvoidsDoubleRotationOnNativeFormats() {
        val rot90 = ExifOrientation(rotationDegrees = 90, flipHorizontal = false)
        assertFalse(ExifRenderPolicy.shouldApplyFallbackVisualTransform("page.jpg", rot90))
        assertFalse(ExifRenderPolicy.shouldApplyFallbackVisualTransform("page.WEBP", rot90))
        assertTrue(ExifRenderPolicy.shouldApplyFallbackVisualTransform("page.png", rot90))
        assertFalse(ExifRenderPolicy.shouldApplyFallbackVisualTransform("page.png", ExifOrientation.NORMAL))
    }
}
