package site.xmpp.greenthumb.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager

/**
 * iOS picks from the gallery only ([IosGalleryPicker]); no screen offers [PickSource.Camera] on iOS
 * ([platformHasCamera] is false), and if one asked anyway it would get the gallery too.
 */
actual suspend fun pickImage(source: PickSource): PickResult = IosGalleryPicker.pick()

/** Gallery picks never carry a capture path, so this is [pickImage]. */
actual suspend fun pickImageKeepingCapture(source: PickSource): PickResult = IosGalleryPicker.pick()

/** iOS never keeps camera shots (no camera); the call only removes the given file if it exists. */
@OptIn(ExperimentalForeignApi::class)
actual fun deleteCaptureFile(path: String) {
    NSFileManager.defaultManager.removeItemAtPath(path, error = null)
}

/** iOS has no camera, so no kept shots can be left behind. */
actual fun deleteStaleCaptures() = Unit

/** ImageIO crop: see [IosJpegPipeline.cropSquare]. */
actual fun cropSquareJpeg(bytes: ByteArray, rect: CropRect): ByteArray = IosJpegPipeline.cropSquare(bytes, rect)

/** ImageIO resize: see [IosJpegPipeline.resize]. */
actual fun resizeJpeg(bytes: ByteArray, maxSide: Int, quality: Double): ByteArray =
    IosJpegPipeline.resize(bytes, maxSide, quality)

/** The file dialog that lists directories is desktop-only; iOS picks photos with PHPicker. */
actual fun listDirectory(path: String): List<PickDirEntry> = emptyList()
