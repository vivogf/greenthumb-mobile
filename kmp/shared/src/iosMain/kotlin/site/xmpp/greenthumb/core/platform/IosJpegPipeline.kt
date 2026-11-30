@file:OptIn(ExperimentalForeignApi::class)

package site.xmpp.greenthumb.core.platform

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreateMutable
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFNumberDoubleType
import platform.CoreFoundation.kCFNumberIntType
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetInterpolationQuality
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.CoreGraphics.kCGInterpolationHigh
import platform.Foundation.CFBridgingRetain
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageDestinationFinalize
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceGetCount
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImageDestinationLossyCompressionQuality
import platform.ImageIO.kCGImagePropertyOrientation
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceShouldCacheImmediately
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize
import site.xmpp.greenthumb.core.storage.CfRef
import site.xmpp.greenthumb.core.storage.withCfDictionary

/**
 * The iOS photo pipeline behind [resizeJpeg] and [cropSquareJpeg], ImageIO + CoreGraphics only:
 * decode (HEIC, JPEG, PNG, … — whatever ImageIO reads) already downsampled and with the EXIF
 * orientation applied, crop/scale into a bitmap context (1 px = 1 px, no screen scale), encode JPEG.
 *
 * The encoder gets a bare CGImage and no properties, and the APP1 that ImageIO writes anyway is cut,
 * so the output has no EXIF, GPS or XMP: nothing of the source metadata reaches the server. Anything ImageIO cannot decode is [UnsupportedImageException].
 */
internal object IosJpegPipeline {

    /** Output side of [cropSquare], like Android and desktop. */
    const val SQUARE_SIDE: Int = 800

    fun resize(bytes: ByteArray, maxSide: Int, quality: Double): ByteArray {
        require(maxSide >= 1) { "maxSide must be >= 1, got $maxSide" }
        return withSource(bytes) { source, upright ->
            val target = fitWithin(upright.width, upright.height, maxSide)
            // Decode at up to twice the target so the final scale-down is smooth, never above the original.
            val decodeLong = min(max(upright.width, upright.height), 2 * max(target.width, target.height))
            withUprightImage(source, decodeLong) { image ->
                val whole = PixelRect(0, 0, CGImageGetWidth(image).toInt(), CGImageGetHeight(image).toInt())
                render(image, whole, target.width, target.height, quality)
            }
        }
    }

    fun cropSquare(bytes: ByteArray, rect: CropRect): ByteArray = withSource(bytes) { source, upright ->
        val full = rect.pixelRect(upright.width, upright.height)
        val longest = max(upright.width, upright.height)
        // Downsample only as far as the cropped part still has at least SQUARE_SIDE pixels.
        val cropSide = max(1, min(full.width, full.height))
        val decodeLong = min(longest, ceil(longest.toDouble() * SQUARE_SIDE / cropSide).toInt())
        withUprightImage(source, decodeLong) { image ->
            val region = rect.pixelRect(CGImageGetWidth(image).toInt(), CGImageGetHeight(image).toInt())
            render(image, region, SQUARE_SIDE, SQUARE_SIDE, 0.8)
        }
    }

    private fun <T> withSource(bytes: ByteArray, block: (CGImageSourceRef, ImageSize) -> T): T {
        val data = cfDataOf(bytes) ?: throw unsupported()
        val source = CGImageSourceCreateWithData(data, null)
        CFRelease(data)
        if (source == null) throw unsupported()
        try {
            if (CGImageSourceGetCount(source) < 1u) throw unsupported()
            return block(source, uprightSize(source) ?: throw unsupported())
        } finally {
            CFRelease(source)
        }
    }

    /** Pixel size as shown: width and height swap for the EXIF orientations 5–8 (90° turns). */
    private fun uprightSize(source: CGImageSourceRef): ImageSize? {
        val props = CGImageSourceCopyPropertiesAtIndex(source, 0u, null) ?: return null
        try {
            val width = cfNumberInt(CFDictionaryGetValue(props, kCGImagePropertyPixelWidth)) ?: return null
            val height = cfNumberInt(CFDictionaryGetValue(props, kCGImagePropertyPixelHeight)) ?: return null
            if (width <= 0 || height <= 0) return null
            val orientation = cfNumberInt(CFDictionaryGetValue(props, kCGImagePropertyOrientation)) ?: 1
            return if (orientation in 5..8) ImageSize(height, width) else ImageSize(width, height)
        } finally {
            CFRelease(props)
        }
    }

    /** Decodes the first image with its long side ≤ [maxPixels] and the orientation applied. */
    private fun <T> withUprightImage(source: CGImageSourceRef, maxPixels: Int, block: (CGImageRef) -> T): T {
        val size = cfNumber(maxPixels)
        val image = withCfDictionary(
            listOf(
                kCGImageSourceCreateThumbnailFromImageAlways to kCFBooleanTrue,
                kCGImageSourceCreateThumbnailWithTransform to kCFBooleanTrue,
                kCGImageSourceShouldCacheImmediately to kCFBooleanTrue,
                kCGImageSourceThumbnailMaxPixelSize to size,
            ),
        ) { options -> CGImageSourceCreateThumbnailAtIndex(source, 0u, options) }
        size?.let(::CFRelease)
        if (image == null) throw unsupported()
        try {
            return block(image)
        } finally {
            CGImageRelease(image)
        }
    }

    /**
     * Draws [region] of [image] into a [width]×[height] sRGB bitmap and encodes it as JPEG.
     * The whole image is drawn scaled and shifted so that only [region] lands in the bitmap:
     * CGImageCreateWithImageInRect on a downsampled HEIC thumbnail returns the wrong part on the simulator.
     */
    private fun render(image: CGImageRef, region: PixelRect, width: Int, height: Int, quality: Double): ByteArray {
        val imageWidth = CGImageGetWidth(image).toDouble()
        val imageHeight = CGImageGetHeight(image).toDouble()
        val scaleX = width.toDouble() / max(1, region.width)
        val scaleY = height.toDouble() / max(1, region.height)
        // CoreGraphics puts y = 0 at the bottom; the region's y counts from the top.
        val drawRect = CGRectMake(
            -region.x * scaleX,
            -(imageHeight - region.y - region.height) * scaleY,
            imageWidth * scaleX,
            imageHeight * scaleY,
        )
        val space = CGColorSpaceCreateWithName(kCGColorSpaceSRGB)
        val context = CGBitmapContextCreate(
            null, width.toULong(), height.toULong(), 8u, 0u, space,
            CGImageAlphaInfo.kCGImageAlphaNoneSkipLast.value,
        )
        CGColorSpaceRelease(space)
        if (context == null) throw unsupported()
        CGContextSetInterpolationQuality(context, kCGInterpolationHigh)
        CGContextDrawImage(context, drawRect, image)
        val output = CGBitmapContextCreateImage(context)
        CGContextRelease(context)
        if (output == null) throw unsupported()
        try {
            return encodeJpeg(output, quality.coerceIn(0.0, 1.0))
        } finally {
            CGImageRelease(output)
        }
    }

    private fun encodeJpeg(image: CGImageRef, quality: Double): ByteArray {
        val out = CFDataCreateMutable(null, 0) ?: throw unsupported()
        val type = CFBridgingRetain(JPEG_TYPE)
        val destination = CGImageDestinationCreateWithData(out, type?.reinterpret(), 1u, null)
        type?.let(::CFRelease)
        if (destination == null) {
            CFRelease(out)
            throw unsupported()
        }
        val q = cfNumber(quality)
        withCfDictionary(listOf(kCGImageDestinationLossyCompressionQuality to q)) { options ->
            CGImageDestinationAddImage(destination, image, options)
        }
        q?.let(::CFRelease)
        val ok = CGImageDestinationFinalize(destination)
        CFRelease(destination)
        try {
            if (!ok) throw unsupported()
            // ImageIO adds its own small EXIF APP1 (colour space, pixel size) even without properties.
            return JpegSegments.stripExifApp1(out.toByteArray())
        } finally {
            CFRelease(out)
        }
    }

    private fun cfNumber(value: Int): CfRef? = memScoped {
        val v = alloc<IntVar>()
        v.value = value
        CFNumberCreate(null, kCFNumberIntType, v.ptr)
    }

    private fun cfNumber(value: Double): CfRef? = memScoped {
        val v = alloc<DoubleVar>()
        v.value = value
        CFNumberCreate(null, kCFNumberDoubleType, v.ptr)
    }

    private fun unsupported() = UnsupportedImageException(UNSUPPORTED_IMAGE_MESSAGE)

    private const val JPEG_TYPE = "public.jpeg"
}
