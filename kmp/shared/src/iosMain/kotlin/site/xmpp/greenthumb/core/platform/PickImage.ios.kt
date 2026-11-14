package site.xmpp.greenthumb.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager

/** iOS placeholder until m2-gallery-photos: no picker yet, every pick reads as Cancelled. */
actual suspend fun pickImage(source: PickSource): PickResult = PickResult.Cancelled

/** iOS placeholder until m2-gallery-photos: same as [pickImage]. */
actual suspend fun pickImageKeepingCapture(source: PickSource): PickResult = PickResult.Cancelled

/** iOS never keeps camera shots (no camera); the call only removes the given file if it exists. */
@OptIn(ExperimentalForeignApi::class)
actual fun deleteCaptureFile(path: String) {
    NSFileManager.defaultManager.removeItemAtPath(path, error = null)
}

/** iOS has no camera, so no kept shots can be left behind. */
actual fun deleteStaleCaptures() = Unit

/**
 * iOS placeholder until m2-gallery-photos: no image pipeline yet; the handled
 * [UnsupportedImageException] path shows the photo error instead of crashing.
 */
actual fun cropSquareJpeg(bytes: ByteArray, rect: CropRect): ByteArray =
    throw UnsupportedImageException(UNSUPPORTED_IMAGE_MESSAGE)

/** iOS placeholder until m2-gallery-photos: see [cropSquareJpeg]. */
actual fun resizeJpeg(bytes: ByteArray, maxSide: Int, quality: Double): ByteArray =
    throw UnsupportedImageException(UNSUPPORTED_IMAGE_MESSAGE)

/** The file dialog that lists directories is desktop-only; iOS picks photos with PHPicker. */
actual fun listDirectory(path: String): List<PickDirEntry> = emptyList()
