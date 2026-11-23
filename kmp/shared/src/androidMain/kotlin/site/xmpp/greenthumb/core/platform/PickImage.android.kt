package site.xmpp.greenthumb.core.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Android-actual пикера (Stage 8 п.1):
 * - галерея — `PickVisualMedia` (системный photo picker); выбор переживает пересоздание Activity
 *   (поворот планшета при открытом пикере), если его корутина живёт дольше экрана;
 * - камера — `TakePicture` на файл в cacheDir через FileProvider;
 * - разрешение камеры запрашивается ДО системной камеры, отказ — `PermissionDenied(Camera)`,
 *   не отмена; photo picker разрешений не требует;
 * - отмена системного пикера — `Cancelled` (молчит).
 *
 * UI кропа здесь НЕ рисуется — после `Picked` экран показывает общий
 * Compose-кроп ([site.xmpp.greenthumb.ui.components.GtImageCropScreen]),
 * потому что Android-пикер сам не кадрирует (RN `allowsEditing` был штатным).
 */
private var gtPickRequestCounter = 0

actual suspend fun pickImage(source: PickSource): PickResult = pick(source, keepCapture = false)

actual suspend fun pickImageKeepingCapture(source: PickSource): PickResult = pick(source, keepCapture = true)

private const val KEPT_CAPTURE_PREFIX = "gt-diag-"

/** A new file in `cacheDir/gt-pick` that [deleteStaleCaptures] removes if the process dies before its owner does. */
internal fun newKeptCaptureFile(context: Context): File = captureFile(context, KEPT_CAPTURE_PREFIX)

private fun captureFile(context: Context, prefix: String): File {
    val directory = File(context.cacheDir, "gt-pick")
    directory.mkdirs()
    return File(directory, "$prefix${System.nanoTime()}.jpg")
}

actual fun deleteCaptureFile(path: String) {
    File(path).delete()
}

actual fun deleteStaleCaptures() {
    val context = AppActivityHolder.activity ?: return
    File(context.cacheDir, "gt-pick").listFiles { file -> file.name.startsWith(KEPT_CAPTURE_PREFIX) }
        ?.forEach { it.delete() }
}

private suspend fun pick(source: PickSource, keepCapture: Boolean): PickResult {
    val activity = AppActivityHolder.activity ?: return PickResult.Cancelled
    // The system photo picker grants access to the chosen photo by itself; asking for a media permission
    // first only adds a dialog whose refusal would block the gallery (the camera-denied fallback included).
    if (source == PickSource.Camera) {
        val granted = ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED ||
            requestPermission(activity, Manifest.permission.CAMERA)
        if (!granted) return PickResult.PermissionDenied(source)
    }

    val result = when (source) {
        PickSource.Gallery -> launchGallery(activity)
        PickSource.Camera -> launchCamera(activity, keepCapture)
    }
    // HEIC на API 24–25 (системного HEIF-декодера нет), мусор или обрезанный
    // файл: падаем ЗДЕСЬ обработанной ошибкой (controller → алерт
    // common.error), а не «пустым» экраном кропа. Bounds-only — без аллокации
    // пикселей. На API 26+ HEIC декодируется платформой и идёт дальше.
    if (result is PickResult.Picked) requireDecodable(result.bytes)
    return result
}

/**
 * Проверка, что байты вообще декодируются платформой (`inJustDecodeBounds`,
 * пиксели не аллоцируются). Нет — [UnsupportedImageException].
 */
private fun requireDecodable(bytes: ByteArray) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        throw UnsupportedImageException(UNSUPPORTED_IMAGE_MESSAGE)
    }
}

/**
 * Медиатип запроса к пикеру. API 24–25 (Android 7.x) — системного
 * HEIF-декодера нет, поэтому просим JPEG как ФИЛЬТР доступного входа
 * (`SingleMimeType` фильтрует выбор, но НЕ транскодирует HEIC → JPEG;
 * факты и ссылки — `research/android-heic-m8.md`). На API 26+ HEIF-декодер
 * платформы есть (supported-formats: HEIF decoder Android 8.0+), фильтр
 * не нужен — HEIC принимается и перекодируется в JPEG приложением.
 */
private fun mediaTypeForRequest(): ActivityResultContracts.PickVisualMedia.VisualMediaType =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        ActivityResultContracts.PickVisualMedia.SingleMimeType("image/jpeg")
    } else {
        ActivityResultContracts.PickVisualMedia.ImageOnly
    }

/** Запрос runtime-разрешения через registry текущей Activity. */
internal suspend fun requestPermission(activity: ComponentActivity, permission: String): Boolean =
    suspendCancellableCoroutine { continuation ->
        val key = "gt-pick-permission-${gtPickRequestCounter++}"
        lateinit var launcher: ActivityResultLauncher<String>
        launcher = activity.activityResultRegistry.register(
            key,
            ActivityResultContracts.RequestPermission(),
        ) { isGranted ->
            launcher.unregister()
            if (continuation.isActive) continuation.resume(isGranted)
        }
        continuation.invokeOnCancellation { launcher.unregister() }
        if (continuation.isActive) launcher.launch(permission)
    }

/**
 * The system photo picker. The pick follows the current Activity ([awaitActivityResult]): when the Activity is
 * recreated with the picker open (tablet rotation), the chosen photo arrives on the new one, as long as the
 * caller's coroutine outlives the recreation. A caller that is cancelled with its screen gets no photo, as before.
 */
private suspend fun launchGallery(activity: ComponentActivity): PickResult {
    // The grant of the picked Uri belongs to the app, so the resolver need not be the one of the Activity that opened the picker.
    val resolver = activity.applicationContext.contentResolver
    return withContext(Dispatchers.Main.immediate) {
        awaitPickedImage(
            registries = AppActivityHolder.activities.map { it?.activityResultRegistry },
            key = newActivityResultKey("gt-pick-gallery"),
            contract = ActivityResultContracts.PickVisualMedia(),
            input = PickVisualMediaRequest(mediaTypeForRequest()),
        ) { uri -> resolver.openInputStream(uri)?.use { stream -> stream.readBytes() } }
    }
}

/**
 * Opens the picker [contract] once and waits for its item across Activity recreations ([awaitActivityResult]).
 * No item is a cancelled pick; an item whose bytes [read] cannot deliver fails with [UnsupportedImageException]
 * in the caller's coroutine. Runs on the caller's thread, which must be the main thread.
 *
 * Public and generic only for its unit test: local Android tests live in the androidApp module, which sees no
 * internals of this one and cannot build a content Uri.
 */
public suspend fun <I, O : Any> awaitPickedImage(
    registries: Flow<ActivityResultRegistry?>,
    key: String,
    contract: ActivityResultContract<I, O?>,
    input: I,
    read: (O) -> ByteArray?,
): PickResult {
    val item = awaitActivityResult(registries, key, contract, input) ?: return PickResult.Cancelled
    return readPickedImage { read(item) }
}

private suspend fun launchCamera(activity: ComponentActivity, keepCapture: Boolean): PickResult =
    suspendCancellableCoroutine { continuation ->
        // EXTRA_OUTPUT требует grantable content:// — FileProvider (манифест
        // androidApp + res/xml/file_paths.xml: cache-path gt-pick/).
        val file = if (keepCapture) newKeptCaptureFile(activity) else captureFile(activity, "gt-pick-")
        val uri = FileProvider.getUriForFile(
            activity,
            activity.packageName + ".fileprovider",
            file,
        )
        val key = "gt-pick-camera-${gtPickRequestCounter++}"
        lateinit var launcher: ActivityResultLauncher<Uri>
        launcher = activity.activityResultRegistry.register(
            key,
            ActivityResultContracts.TakePicture(),
        ) { isSaved ->
            launcher.unregister()
            if (!continuation.isActive) {
                file.delete()
                return@register
            }
            if (!isSaved) {
                file.delete()
                continuation.resume(PickResult.Cancelled)
                return@register
            }
            val bytes = runCatching { file.readBytes() }.getOrNull()
            if (bytes == null || bytes.isEmpty()) {
                file.delete()
                continuation.resume(PickResult.Cancelled)
            } else if (keepCapture) {
                continuation.resume(PickResult.Picked(bytes, capturePath = file.absolutePath))
            } else {
                file.delete()
                continuation.resume(PickResult.Picked(bytes))
            }
        }
        continuation.invokeOnCancellation {
            launcher.unregister()
            file.delete()
        }
        if (continuation.isActive) launcher.launch(uri)
    }

/**
 * Кроп + финальный размер (контракт RN `resize 800×800 compress 0.8`):
 * 1) bounds + EXIF → дисплейные размеры, пиксельный регион [CropRect];
 * 2) даунсэмпл [BitmapFactory.Options.inSampleSize] ДО декодирования —
 *    иначе кадр с камеры (12+ мп) ест память целиком;
 * 3) поворот по EXIF ([applyOrientation]) — BitmapFactory EXIF не применяет;
 * 4) вырезание региона, масштаб до 800×800, JPEG q80.
 */
actual fun cropSquareJpeg(bytes: ByteArray, rect: CropRect): ByteArray {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        throw UnsupportedImageException(UNSUPPORTED_IMAGE_MESSAGE)
    }
    val orientation = jpegExifOrientation(bytes)
    val swaps = orientation in 5..8
    val displayWidth = if (swaps) bounds.outHeight else bounds.outWidth
    val displayHeight = if (swaps) bounds.outWidth else bounds.outHeight
    val region = rect.pixelRect(displayWidth, displayHeight)
    val sample = (min(region.width, region.height) / 800).coerceAtLeast(1)

    var decoded = BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    ) ?: throw UnsupportedImageException(UNSUPPORTED_IMAGE_MESSAGE)
    decoded = applyOrientation(decoded, orientation)

    // Регион считался в дисплейных размерах; декодированный может отличаться
    // (округление inSampleSize) — переносим регион пропорционально.
    val scaleX = decoded.width.toFloat() / displayWidth
    val scaleY = decoded.height.toFloat() / displayHeight
    val x = (region.x * scaleX).toInt().coerceIn(0, decoded.width - 1)
    val y = (region.y * scaleY).toInt().coerceIn(0, decoded.height - 1)
    val width = (region.width * scaleX).toInt().coerceAtLeast(1).coerceAtMost(decoded.width - x)
    val height = (region.height * scaleY).toInt().coerceAtLeast(1).coerceAtMost(decoded.height - y)

    var cropped = Bitmap.createBitmap(decoded, x, y, width, height)
    if (cropped !== decoded) decoded.recycle()
    val scaled = Bitmap.createScaledBitmap(cropped, 800, 800, true)
    if (scaled !== cropped) cropped.recycle()
    val output = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 80, output)
    scaled.recycle()
    return output.toByteArray()
}

/**
 * Stage 8 п.2 (VAL-PHOTO-004): уменьшение без кропа с сохранением пропорций.
 * Тот же конвейер, что и кроп, только без вырезания региона:
 * 1) bounds + EXIF → дисплейные размеры (поворот 90/270 меняет пропорции);
 * 2) даунсэмпл `BitmapFactory.Options.inSampleSize` ДО декодирования —
 *    большой исходник не аллоцируется целиком;
 * 3) поворот по EXIF ([applyOrientation]) — BitmapFactory EXIF не применяет;
 * 4) подгонка под [maxSide] (маленькие фото НЕ увеличиваются),
 * 5) JPEG-компрессия [quality] (0.8 → 80).
 */
actual fun resizeJpeg(bytes: ByteArray, maxSide: Int, quality: Double): ByteArray {
    require(maxSide >= 1) { "maxSide must be >= 1, got $maxSide" }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
        throw UnsupportedImageException(UNSUPPORTED_IMAGE_MESSAGE)
    }
    val orientation = jpegExifOrientation(bytes)
    // inSampleSize считаем по большей стороне: max(сырые) == max(дисплейные),
    // поворот размеры не меняет. Остаток масштабирования добирает createScaledBitmap.
    val sample = (maxOf(bounds.outWidth, bounds.outHeight) / maxSide).coerceAtLeast(1)
    var decoded = BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    ) ?: throw UnsupportedImageException(UNSUPPORTED_IMAGE_MESSAGE)
    decoded = applyOrientation(decoded, orientation)

    val target = fitWithin(decoded.width, decoded.height, maxSide)
    var output = decoded
    if (target.width != decoded.width || target.height != decoded.height) {
        output = Bitmap.createScaledBitmap(decoded, target.width, target.height, true)
        if (output !== decoded) decoded.recycle()
    }
    val stream = ByteArrayOutputStream()
    output.compress(
        Bitmap.CompressFormat.JPEG,
        (quality * 100).roundToInt().coerceIn(1, 100),
        stream,
    )
    output.recycle()
    return stream.toByteArray()
}

/** Android не участвует в файловом диалоге (jvm-харнесс). */
actual fun listDirectory(path: String): List<PickDirEntry> = emptyList()
/**
 * EXIF-ориентация → поворот/отражение растра. Последовательность операций
 * согласована с jvm-actual (`applyJpegOrientation`): post-вызовы применяются
 * к точкам в порядке вызовов; createBitmap нормализует отрицательные
 * координаты в новые размеры.
 */
private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    if (orientation == 1 || orientation !in 2..8) return bitmap
    val matrix = Matrix()
    when (orientation) {
        2 -> matrix.setScale(-1f, 1f)
        3 -> matrix.setRotate(180f)
        4 -> {
            matrix.setRotate(180f)
            matrix.postScale(-1f, 1f)
        }
        5 -> {
            matrix.setRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        6 -> matrix.setRotate(90f)
        7 -> {
            matrix.setRotate(-90f)
            matrix.postScale(-1f, 1f)
        }
        8 -> matrix.setRotate(-90f)
        else -> return bitmap
    }
    val result = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    if (result !== bitmap) bitmap.recycle()
    return result
}
