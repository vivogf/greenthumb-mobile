@file:OptIn(ExperimentalForeignApi::class)

package site.xmpp.greenthumb.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceGray
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetGrayFillColor
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreImage.CIDetector
import platform.CoreImage.CIDetectorAccuracy
import platform.CoreImage.CIDetectorAccuracyHigh
import platform.CoreImage.CIDetectorTypeQRCode
import platform.CoreImage.CIImage
import platform.CoreImage.CIQRCodeFeature
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

/**
 * VAL-QR-003: the iOS encoder output, drawn as an image, is read back by Apple's own QR detector to exactly the
 * input. The payloads are made-up UUID-shaped strings, never a real key.
 */
class QrCodeIosTest {

    // Lowercase letters, like a real key, so the encoder must use byte mode (digits and dashes alone fit the
    // smaller alphanumeric mode).
    private val sampleUuid = "ffffffff-ffff-4fff-bfff-ffffffffffff"

    @Test
    fun sampleUuidRoundTripsThroughCiDetector() {
        for (text in listOf(sampleUuid, "00000000-0000-4000-8000-000000000000", "plant-qr-sample")) {
            assertEquals(text, detect(encodeQr(text)), "decoded payload equals the input")
        }
    }

    @Test
    fun uuidPayloadIsVersion3WithQuietZone() {
        val matrix = encodeQr(sampleUuid)
        // 36 bytes at level M need version 3 (29 modules); plus 4 light modules on each side.
        assertEquals(37, matrix.size)
        for (i in 0 until matrix.size) {
            for (q in 0 until QR_QUIET_ZONE_MODULES) {
                val far = matrix.size - 1 - q
                assertFalse(matrix[i, q] || matrix[q, i] || matrix[i, far] || matrix[far, i], "quiet zone stays light")
            }
        }
        // Top-left finder pattern starts right after the quiet zone: dark corner, light separator.
        val o = QR_QUIET_ZONE_MODULES
        assertEquals(true, matrix[o, o])
        assertEquals(false, matrix[o + 7, o])
    }

    @Test
    fun correctionLevelIsM() {
        val matrix = encodeQr(sampleUuid)
        val o = QR_QUIET_ZONE_MODULES
        fun dark(x: Int, y: Int) = matrix[o + x, o + y]
        // Format information next to the top-left finder, read in ZXing's order (first bit = most significant).
        var bits = 0
        val cells = (0..5).map { it to 8 } + listOf(7 to 8, 8 to 8, 8 to 7) + (5 downTo 0).map { 8 to it }
        for ((x, y) in cells) bits = (bits shl 1) or (if (dark(x, y)) 1 else 0)
        val unmasked = bits xor 0x5412
        val data = unmasked shr 10
        assertEquals(bchFormat(data), unmasked, "format bits are a valid BCH(15,5) code word")
        assertEquals(0b00, data shr 3, "error correction level bits 00 = M")
    }

    private fun bchFormat(data: Int): Int {
        var rem = data shl 10
        for (bit in 14 downTo 10) if (rem and (1 shl bit) != 0) rem = rem xor (0x537 shl (bit - 10))
        return (data shl 10) or rem
    }

    /** Draws [matrix] at 8 px per module, black on white, and returns what `CIDetector` reads. */
    private fun detect(matrix: QrMatrix): String? {
        val scale = 8
        val side = matrix.size * scale
        val space = CGColorSpaceCreateDeviceGray()
        val ctx = CGBitmapContextCreate(null, side.toULong(), side.toULong(), 8u, 0u, space, CGImageAlphaInfo.kCGImageAlphaNone.value)
            ?: error("no bitmap context")
        CGContextSetGrayFillColor(ctx, 1.0, 1.0)
        CGContextFillRect(ctx, CGRectMake(0.0, 0.0, side.toDouble(), side.toDouble()))
        CGContextSetGrayFillColor(ctx, 0.0, 1.0)
        for (y in 0 until matrix.size) for (x in 0 until matrix.size) {
            if (!matrix[x, y]) continue
            // Bitmap contexts have a bottom-left origin.
            val top = (matrix.size - 1 - y) * scale
            CGContextFillRect(ctx, CGRectMake((x * scale).toDouble(), top.toDouble(), scale.toDouble(), scale.toDouble()))
        }
        val image = CGBitmapContextCreateImage(ctx) ?: error("no image")
        CGContextRelease(ctx)
        CGColorSpaceRelease(space)
        try {
            val detector = assertNotNull(
                CIDetector.detectorOfType(CIDetectorTypeQRCode, null, mapOf(CIDetectorAccuracy to CIDetectorAccuracyHigh)),
            )
            val features = detector.featuresInImage(CIImage.imageWithCGImage(image))
            return features.filterIsInstance<CIQRCodeFeature>().singleOrNull()?.messageString
        } finally {
            CGImageRelease(image)
        }
    }
}
