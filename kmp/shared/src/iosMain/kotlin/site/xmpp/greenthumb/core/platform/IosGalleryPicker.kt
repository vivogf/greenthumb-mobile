package site.xmpp.greenthumb.core.platform

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIAdaptivePresentationControllerDelegateProtocol
import platform.UIKit.UIPresentationController
import platform.UIKit.presentationController
import platform.Foundation.NSLog
import platform.darwin.NSObject
import site.xmpp.greenthumb.ios.IosViewControllerHolder

/**
 * The system photo picker (PHPickerViewController). It runs out of process, so it needs no photo-library
 * permission and no usage string. One pick at a time; a second call while a picker is open is a cancel.
 */
internal object IosGalleryPicker {
    /** UIKit holds delegates weakly: the open session lives here until it finishes. */
    private var active: PickerSession? = null

    suspend fun pick(): PickResult = withContext(Dispatchers.Main) {
        val top = IosViewControllerHolder.topViewController()
        if (refusePickerPresent(pickerOpen = active != null, hasTopViewController = top != null) || top == null) {
            return@withContext PickResult.Cancelled
        }
        suspendCancellableCoroutine<PickResult> { continuation ->
            val picker = PHPickerViewController(
                configuration = PHPickerConfiguration().apply {
                    selectionLimit = 1
                    filter = PHPickerFilter.imagesFilter
                },
            )
            val session = PickerSession { outcome ->
                active = null
                outcome.fold(
                    onSuccess = { continuation.resume(it) },
                    onFailure = { continuation.resumeWithException(it) },
                )
            }
            active = session
            picker.delegate = session
            picker.presentationController?.delegate = session
            continuation.invokeOnCancellation {
                onMainThread {
                    session.finish(Result.success(PickResult.Cancelled))
                    picker.dismissViewControllerAnimated(true, null)
                }
            }
            top.presentViewController(picker, animated = true, completion = null)
        }
    }
}

/**
 * True when the picker cannot be presented now; the pick then returns Cancelled, like a user cancel. The debug line
 * tells a present failure apart from a real cancel in the device log. The lines are constant text: NSLog reads its
 * first argument as a format string.
 */
internal fun refusePickerPresent(
    pickerOpen: Boolean,
    hasTopViewController: Boolean,
    log: (String) -> Unit = { NSLog(it) },
): Boolean {
    val line = when {
        pickerOpen -> "IosGalleryPicker: a picker is already open, the pick returns Cancelled"
        !hasTopViewController -> "IosGalleryPicker: no view controller to present the picker on, the pick returns Cancelled"
        else -> return false
    }
    log(line)
    return true
}

private class PickerSession(
    private val onDone: (Result<PickResult>) -> Unit,
) : NSObject(), PHPickerViewControllerDelegateProtocol, UIAdaptivePresentationControllerDelegateProtocol {
    private var finished = false

    fun finish(outcome: Result<PickResult>) {
        if (finished) return
        finished = true
        onDone(outcome)
    }

    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, null)
        val provider = didFinishPicking.filterIsInstance<PHPickerResult>().firstOrNull()?.itemProvider
        if (provider == null) {
            finish(Result.success(PickResult.Cancelled))
            return
        }
        if (!provider.hasItemConformingToTypeIdentifier(IMAGE_TYPE)) {
            finish(Result.failure(UnsupportedImageException(UNSUPPORTED_IMAGE_MESSAGE)))
            return
        }
        // Raw data, never loadObjectOfClass(UIImage): Kotlin/Native casts that class object to
        // NSItemProviderReadingProtocol and the cast fails at runtime (crash in this delegate).
        provider.loadDataRepresentationForTypeIdentifier(IMAGE_TYPE) { data, _ ->
            val outcome = runCatching { readPickedImage { data?.toByteArray() } }
            onMainThread { finish(outcome) }
        }
    }

    /** A swipe down closes the picker without calling the picker delegate. */
    override fun presentationControllerDidDismiss(presentationController: UIPresentationController) {
        finish(Result.success(PickResult.Cancelled))
    }
}

private const val IMAGE_TYPE = "public.image"
