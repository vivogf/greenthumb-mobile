@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package site.xmpp.greenthumb.core.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.get
import kotlinx.cinterop.reinterpret
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextGetData
import platform.CoreGraphics.CGColorSpaceCreateDeviceGray
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetInterpolationQuality
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.kCGInterpolationNone
import platform.CoreImage.CIContext
import platform.CoreImage.CIFilter
import platform.CoreImage.createCGImage
import platform.CoreImage.filterWithName
import platform.CoreImage.kCIContextUseSoftwareRenderer
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.setValue

/**
 * CoreImage `CIQRCodeGenerator` at correction level M. The filter draws one pixel per module with a thin light
 * border of its own, so the pixels are read back through a grey bitmap, cut to the symbol (the dark bounding box,
 * fixed by the three finder patterns) and [QR_QUIET_ZONE_MODULES] light modules are added here.
 */
public actual fun encodeQr(text: String): QrMatrix {
    val filter = checkNotNull(CIFilter.filterWithName("CIQRCodeGenerator")) { "CIQRCodeGenerator missing" }
    val data = checkNotNull(NSString.create(string = text).dataUsingEncoding(NSUTF8StringEncoding))
    filter.setValue(data, forKey = "inputMessage")
    filter.setValue("M", forKey = "inputCorrectionLevel")
    val output = checkNotNull(filter.outputImage) { "QR filter gave no image" }
    // A software context: `CIContext()` is nil without a GPU (the Gradle iOS test runner), and the image is tiny.
    val context = CIContext(options = mapOf<Any?, Any?>(kCIContextUseSoftwareRenderer to true))
    val image = checkNotNull(context.createCGImage(output, output.extent)) { "QR image not rendered" }
    try {
        val side = CGImageGetWidth(image).toInt()
        check(side > 0 && CGImageGetHeight(image).toInt() == side) { "QR image is not square" }
        return withQuietZone(readDarkPixels(image, side), side)
    } finally {
        CGImageRelease(image)
    }
}

private fun withQuietZone(dark: BooleanArray, side: Int): QrMatrix {
    var left = side
    var top = side
    var right = -1
    var bottom = -1
    for (y in 0 until side) for (x in 0 until side) {
        if (!dark[y * side + x]) continue
        if (x < left) left = x
        if (x > right) right = x
        if (y < top) top = y
        if (y > bottom) bottom = y
    }
    val modules = right - left + 1
    check(modules >= 21 && bottom - top + 1 == modules && (modules - 17) % 4 == 0) { "not a QR symbol: $modules modules" }
    val size = modules + 2 * QR_QUIET_ZONE_MODULES
    return QrMatrix(size, BooleanArray(size * size) { i ->
        val x = i % size - QR_QUIET_ZONE_MODULES
        val y = i / size - QR_QUIET_ZONE_MODULES
        x in 0 until modules && y in 0 until modules && dark[(top + y) * side + left + x]
    })
}

/** Row-major from the top-left pixel; `true` where the grey value is below the midpoint. */
private fun readDarkPixels(image: CGImageRef?, side: Int): BooleanArray {
    val space = CGColorSpaceCreateDeviceGray()
    val ctx = CGBitmapContextCreate(
        null, side.toULong(), side.toULong(), 8u, side.toULong(), space, CGImageAlphaInfo.kCGImageAlphaNone.value,
    )
    CGColorSpaceRelease(space)
    checkNotNull(ctx) { "no bitmap context" }
    try {
        CGContextSetInterpolationQuality(ctx, kCGInterpolationNone)
        CGContextDrawImage(ctx, CGRectMake(0.0, 0.0, side.toDouble(), side.toDouble()), image)
        // Bitmap memory starts with the top row, whatever the drawing origin.
        val pixels = checkNotNull(CGBitmapContextGetData(ctx)).reinterpret<UByteVar>()
        return BooleanArray(side * side) { i -> pixels[i].toInt() < 128 }
    } finally {
        CGContextRelease(ctx)
    }
}
