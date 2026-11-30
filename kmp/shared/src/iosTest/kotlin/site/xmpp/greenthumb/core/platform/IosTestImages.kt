@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package site.xmpp.greenthumb.core.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFMutableDataRef
import platform.CoreFoundation.CFDataCreateMutable
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.kCFNumberDoubleType
import platform.CoreFoundation.kCFNumberIntType
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGBitmapContextGetData
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.Foundation.CFBridgingRetain
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageDestinationFinalize
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.kCGImageDestinationLossyCompressionQuality
import platform.ImageIO.kCGImagePropertyExifDateTimeOriginal
import platform.ImageIO.kCGImagePropertyExifDictionary
import platform.ImageIO.kCGImagePropertyGPSDictionary
import platform.ImageIO.kCGImagePropertyGPSLatitude
import platform.ImageIO.kCGImagePropertyGPSLatitudeRef
import platform.ImageIO.kCGImagePropertyGPSLongitude
import platform.ImageIO.kCGImagePropertyGPSLongitudeRef
import platform.ImageIO.kCGImagePropertyOrientation
import site.xmpp.greenthumb.core.storage.CfRef
import site.xmpp.greenthumb.core.storage.withCfDictionary

/**
 * Test images made with ImageIO, the same way `kmp/maestro/ios/fixtures/make-fixtures.swift` makes the
 * simulator fixtures: stored [width]×[height] pixels, the top-left quadrant red and the rest green, so a
 * test can see where the stored top-left corner ends up after the EXIF orientation is applied.
 */
internal fun markedFixture(width: Int, height: Int, uti: String, orientation: Int, withGps: Boolean): ByteArray {
    val space = CGColorSpaceCreateDeviceRGB()
    val ctx = CGBitmapContextCreate(
        null, width.toULong(), height.toULong(), 8u, 0u, space, CGImageAlphaInfo.kCGImageAlphaNoneSkipLast.value,
    ) ?: error("no bitmap context")
    CGContextSetRGBFillColor(ctx, 0.0, 0.8, 0.0, 1.0)
    CGContextFillRect(ctx, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()))
    CGContextSetRGBFillColor(ctx, 0.9, 0.0, 0.0, 1.0)
    // Bitmap contexts have a bottom-left origin: the top half is y in [height/2, height].
    CGContextFillRect(ctx, CGRectMake(0.0, height / 2.0, width / 2.0, height / 2.0))
    val image = CGBitmapContextCreateImage(ctx) ?: error("no image")
    CGContextRelease(ctx)
    CGColorSpaceRelease(space)
    try {
        return encodeWithMetadata(image, uti, orientation, withGps)
    } finally {
        CGImageRelease(image)
    }
}

private fun cfDouble(value: Double): CfRef? = memScoped {
    val v = alloc<DoubleVar>()
    v.value = value
    CFNumberCreate(null, kCFNumberDoubleType, v.ptr)
}

private fun cfInt(value: Int): CfRef? = memScoped {
    val v = alloc<IntVar>()
    v.value = value
    CFNumberCreate(null, kCFNumberIntType, v.ptr)
}

private fun encodeWithMetadata(image: CGImageRef?, uti: String, orientation: Int, withGps: Boolean): ByteArray {
    val out: CFMutableDataRef = CFDataCreateMutable(null, 0) ?: error("no data")
    val type = CFBridgingRetain(uti)
    val dest = CGImageDestinationCreateWithData(out, type?.reinterpret(), 1u, null) ?: error("no destination for $uti")
    val orientationRef = cfInt(orientation)
    val quality = cfDouble(0.9)
    val lat = cfDouble(55.7558)
    val lon = cfDouble(37.6173)
    val n = CFBridgingRetain("N")
    val e = CFBridgingRetain("E")
    val date = CFBridgingRetain("2026:11:15 10:00:00")
    val owned = listOf(type, orientationRef, quality, lat, lon, n, e, date)
    withCfDictionary(
        listOf(
            kCGImagePropertyGPSLatitude to lat, kCGImagePropertyGPSLatitudeRef to n,
            kCGImagePropertyGPSLongitude to lon, kCGImagePropertyGPSLongitudeRef to e,
        ),
    ) { gps ->
        withCfDictionary(listOf(kCGImagePropertyExifDateTimeOriginal to date)) { exif ->
            val entries = mutableListOf<Pair<CFStringRef?, CfRef?>>(
                kCGImagePropertyOrientation to orientationRef,
                kCGImageDestinationLossyCompressionQuality to quality,
                kCGImagePropertyExifDictionary to exif,
            )
            if (withGps) entries += kCGImagePropertyGPSDictionary to gps
            withCfDictionary(entries) { props -> CGImageDestinationAddImage(dest, image, props) }
        }
    }
    val ok = CGImageDestinationFinalize(dest)
    CFRelease(dest)
    owned.forEach { it?.let(::CFRelease) }
    try {
        check(ok) { "could not encode $uti" }
        return out.toByteArray()
    } finally {
        CFRelease(out)
    }
}

/** Keys of the ImageIO property dictionary of the first image, e.g. `{GPS}`, `{Exif}`, `Orientation`. */
internal fun imagePropertyKeys(bytes: ByteArray): Set<String> = withImageProperties(bytes) { props ->
    PROPERTY_KEYS.filter { (_, key) -> CFDictionaryGetValue(props, key) != null }.map { it.first }.toSet()
}

/** The `Orientation` property of the first image, or null when absent. */
internal fun imageOrientation(bytes: ByteArray): Int? = withImageProperties(bytes) { props ->
    readCfInt(CFDictionaryGetValue(props, kCGImagePropertyOrientation))
}

private val PROPERTY_KEYS = listOf(
    "{GPS}" to kCGImagePropertyGPSDictionary,
    "{Exif}" to kCGImagePropertyExifDictionary,
    "Orientation" to kCGImagePropertyOrientation,
)

private fun <T> withImageProperties(bytes: ByteArray, block: (CFDictionaryRef?) -> T): T {
    val data = cfDataOf(bytes) ?: error("empty")
    val src = CGImageSourceCreateWithData(data, null) ?: error("not an image")
    val props = CGImageSourceCopyPropertiesAtIndex(src, 0u, null)
    try {
        return block(props)
    } finally {
        props?.let(::CFRelease)
        CFRelease(src)
        CFRelease(data)
    }
}

/** Decoded stored pixels of [bytes]: width, height and RGBA rows (orientation NOT applied). */
internal class DecodedPixels(val width: Int, val height: Int, private val rgba: ByteArray) {
    /** Red, green, blue (0..255) at the fractional point ([fx], [fy]) from the top-left corner. */
    fun rgbAt(fx: Double, fy: Double): Triple<Int, Int, Int> {
        val x = (fx * width).toInt().coerceIn(0, width - 1)
        val y = (fy * height).toInt().coerceIn(0, height - 1)
        val i = (y * width + x) * 4
        return Triple(rgba[i].toInt() and 0xFF, rgba[i + 1].toInt() and 0xFF, rgba[i + 2].toInt() and 0xFF)
    }

    fun isRedAt(fx: Double, fy: Double): Boolean = rgbAt(fx, fy).let { (r, g, _) -> r > 150 && g < 100 }

    fun isGreenAt(fx: Double, fy: Double): Boolean = rgbAt(fx, fy).let { (r, g, _) -> g > 120 && r < 100 }
}

internal fun decodePixels(bytes: ByteArray): DecodedPixels {
    val data = cfDataOf(bytes) ?: error("empty")
    val src = CGImageSourceCreateWithData(data, null) ?: error("not an image")
    val image = CGImageSourceCreateImageAtIndex(src, 0u, null) ?: error("no image")
    val w = CGImageGetWidth(image).toInt()
    val h = CGImageGetHeight(image).toInt()
    val space = CGColorSpaceCreateDeviceRGB()
    val ctx = CGBitmapContextCreate(null, w.toULong(), h.toULong(), 8u, (w * 4).toULong(), space, CGImageAlphaInfo.kCGImageAlphaNoneSkipLast.value)
        ?: error("no context")
    CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, w.toDouble(), h.toDouble()), image)
    val raw = CGBitmapContextGetData(ctx)!!.reinterpret<UByteVar>()
    val rgba = ByteArray(w * h * 4) { raw[it].toByte() }
    CGContextRelease(ctx)
    CGColorSpaceRelease(space)
    CGImageRelease(image)
    CFRelease(src)
    CFRelease(data)
    return DecodedPixels(w, h, rgba)
}

private fun readCfInt(value: CPointer<*>?): Int? = cfNumberInt(value)
