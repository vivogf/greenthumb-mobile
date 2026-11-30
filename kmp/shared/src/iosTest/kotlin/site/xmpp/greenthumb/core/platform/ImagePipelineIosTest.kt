package site.xmpp.greenthumb.core.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The iOS image pipeline (VAL-PHOTO-007): HEIC and JPEG input, EXIF orientation applied, long side ≤ 800,
 * JPEG output without APP1 (no EXIF, no GPS). Fixtures: F-HEIC = HEIC 1200×900 with GPS; F-JPEG-P = JPEG
 * stored 1200×900 with orientation 6 (shown 900×1200) and GPS.
 */
class ImagePipelineIosTest {
    private val heic = markedFixture(1200, 900, "public.heic", orientation = 1, withGps = true)
    private val jpegRotated = markedFixture(1200, 900, "public.jpeg", orientation = 6, withGps = true)

    @Test
    fun fixturesCarryGpsAndOrientation() {
        assertTrue("{GPS}" in imagePropertyKeys(heic), "F-HEIC has a GPS dictionary")
        assertTrue("{GPS}" in imagePropertyKeys(jpegRotated), "F-JPEG-P has a GPS dictionary")
        assertEquals(6, imageOrientation(jpegRotated))
        assertTrue(JpegSegments.hasExifApp1(jpegRotated), "F-JPEG-P has an EXIF APP1 segment")
    }

    @Test
    fun resizeHeicGivesLandscapeJpeg800x600WithoutMetadata() {
        val out = resizeJpeg(heic)
        assertCleanJpeg(out)
        val pixels = decodePixels(out)
        assertEquals(800 to 600, pixels.width to pixels.height)
        assertTrue(pixels.isRedAt(0.25, 0.25), "top-left stays red")
        assertTrue(pixels.isGreenAt(0.75, 0.75), "bottom-right stays green")
    }

    @Test
    fun resizeRotatedJpegAppliesOrientation() {
        val out = resizeJpeg(jpegRotated)
        assertCleanJpeg(out)
        val pixels = decodePixels(out)
        // Orientation 6 = rotate 90° clockwise: the stored 1200×900 shows 900×1200, the stored
        // top-left corner moves to the top-right.
        assertEquals(600 to 800, pixels.width to pixels.height)
        assertTrue(pixels.isRedAt(0.75, 0.25), "stored top-left is now top-right")
        assertTrue(pixels.isGreenAt(0.25, 0.25), "top-left is green after rotation")
    }

    @Test
    fun resizeKeepsSmallPhotosAndHonoursMaxSide() {
        val small = markedFixture(400, 300, "public.jpeg", orientation = 1, withGps = true)
        assertEquals(400 to 300, decodePixels(resizeJpeg(small)).let { it.width to it.height })
        assertEquals(200 to 150, decodePixels(resizeJpeg(heic, maxSide = 200)).let { it.width to it.height })
    }

    @Test
    fun cropHeicGives800SquareWithoutMetadata() {
        val out = cropSquareJpeg(heic, CropRect(0f, 0f, 0.5f, 0.5f * 1200f / 900f))
        assertCleanJpeg(out)
        val pixels = decodePixels(out)
        assertEquals(800 to 800, pixels.width to pixels.height)
        // The left-top square of 600×600 px: the red quadrant fills its top-left 600×450.
        assertTrue(pixels.isRedAt(0.5, 0.25))
        assertTrue(pixels.isGreenAt(0.5, 0.95))
    }

    @Test
    fun cropRotatedJpegMeasuresTheRectOnTheUprightImage() {
        // Upright image is 900×1200; the top 900×900 square.
        val out = cropSquareJpeg(jpegRotated, CropRect(0f, 0f, 1f, 0.75f))
        assertCleanJpeg(out)
        val pixels = decodePixels(out)
        assertEquals(800 to 800, pixels.width to pixels.height)
        // Upright red block = x in [450, 900], y in [0, 600] → in the 900 square: right half, top 2/3.
        assertTrue(pixels.isRedAt(0.75, 0.3), "red block is top-right")
        assertTrue(pixels.isGreenAt(0.25, 0.3), "left half is green")
        assertTrue(pixels.isGreenAt(0.75, 0.9), "bottom is green")
    }

    @Test
    fun cropOfALargeHeicTakesTheCentreSquare() {
        // iPhone-sized HEIC: the crop decodes a downsampled thumbnail, which once cut the wrong region.
        val upright = markedFixture(4032, 3024, "public.heic", orientation = 1, withGps = true)
        val pixels = decodePixels(cropSquareJpeg(upright, CropRect.centerSquare(4032, 3024)))
        assertEquals(800 to 800, pixels.width to pixels.height)
        assertTrue(pixels.isRedAt(0.25, 0.25), "red block is top-left")
        assertTrue(pixels.isGreenAt(0.75, 0.25), "top-right is green")
        assertTrue(pixels.isGreenAt(0.25, 0.75), "bottom-left is green")
        assertTrue(pixels.isGreenAt(0.75, 0.75), "bottom-right is green")

        val rotated = markedFixture(4032, 3024, "public.heic", orientation = 6, withGps = true)
        val turned = decodePixels(cropSquareJpeg(rotated, CropRect.centerSquare(3024, 4032)))
        assertEquals(800 to 800, turned.width to turned.height)
        assertTrue(turned.isRedAt(0.75, 0.25), "stored top-left is now top-right")
        assertTrue(turned.isGreenAt(0.25, 0.25), "top-left is green")
        assertTrue(turned.isGreenAt(0.25, 0.75), "bottom-left is green")
        assertTrue(turned.isGreenAt(0.75, 0.75), "bottom-right is green")
    }

    @Test
    fun cropQuartersOfARotatedHeic() {
        // Upright 900×1200, red block x in [450, 900], y in [0, 600].
        val rotated = markedFixture(1200, 900, "public.heic", orientation = 6, withGps = true)
        val topRight = decodePixels(cropSquareJpeg(rotated, CropRect(0.5f, 0f, 1f, 0.375f)))
        assertTrue(topRight.isRedAt(0.25, 0.25) && topRight.isRedAt(0.75, 0.75), "top-right quarter is red")
        val bottomLeft = decodePixels(cropSquareJpeg(rotated, CropRect(0f, 0.625f, 0.5f, 1f)))
        assertTrue(bottomLeft.isGreenAt(0.25, 0.25) && bottomLeft.isGreenAt(0.75, 0.75), "bottom-left quarter is green")
    }

    @Test
    fun undecodableBytesThrowUnsupportedImageException() {
        assertFailsWith<UnsupportedImageException> { resizeJpeg(byteArrayOf(1, 2, 3, 4)) }
        assertFailsWith<UnsupportedImageException> { cropSquareJpeg(byteArrayOf(1, 2, 3, 4), CropRect(0f, 0f, 1f, 1f)) }
        assertFailsWith<UnsupportedImageException> { resizeJpeg(ByteArray(0)) }
    }

    private fun assertCleanJpeg(out: ByteArray) {
        assertTrue(out.size > 2 && out[0] == 0xFF.toByte() && out[1] == 0xD8.toByte(), "output starts FF D8")
        assertSame(out, JpegSegments.stripExifApp1(out), "output has no APP1 segment (EXIF/XMP)")
        val keys = imagePropertyKeys(out)
        assertTrue("{GPS}" !in keys, "no GPS dictionary: $keys")
        assertTrue("{Exif}" !in keys, "no EXIF dictionary: $keys")
        assertEquals(null, imageOrientation(out)?.takeIf { it != 1 }, "orientation is upright")
    }
}
