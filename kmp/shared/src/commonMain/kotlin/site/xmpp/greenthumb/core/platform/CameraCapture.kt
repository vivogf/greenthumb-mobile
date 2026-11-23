package site.xmpp.greenthumb.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** State of the in-app camera as the platform reports it to the smart camera. */
sealed interface CameraStatus {
    /** Waiting for the permission answer or for the camera to bind. */
    data object Starting : CameraStatus

    /**
     * The preview runs and the shutter works; [hasFlash] is false on devices without a flash unit. [maxZoom] is the
     * largest zoom ratio the bound camera reports (1 when it cannot zoom). [frameAspect] is the width to height of
     * the upright frame the camera delivers; null when the platform does not know it, and the screen then takes
     * the shape of its window.
     */
    data class Ready(val hasFlash: Boolean, val maxZoom: Float = 1f, val frameAspect: Float? = null) : CameraStatus

    /** The camera permission was refused; [permanent] when the system no longer shows its dialog. */
    data class Denied(val permanent: Boolean) : CameraStatus

    /** No camera, or the camera could not start: the screen falls back to the gallery and the system camera. */
    data object Unavailable : CameraStatus
}

/**
 * Width to height of the camera frame as it stands on the screen. The buffer of [bufferWidth] × [bufferHeight]
 * lies along the long side of the sensor. [sensorDegrees] is the clockwise angle of the sensor against the
 * natural orientation of the device (0, 90, 180 or 270; Android: `CameraInfo.sensorRotationDegrees`), and
 * [displayRotation] counts the quarter turns of the display from that orientation (Android: `Display.rotation`,
 * 0..3). The sensor of a tablet is not always mounted along the long side of its screen, so the window alone
 * does not tell the shape. A buffer of unknown size counts as the sensor's usual 4:3.
 */
internal fun uprightFrameAspect(bufferWidth: Int, bufferHeight: Int, sensorDegrees: Int, displayRotation: Int): Float {
    val known = bufferWidth > 0 && bufferHeight > 0
    val long = if (known) bufferWidth.toFloat() else 4f
    val short = if (known) bufferHeight.toFloat() else 3f
    val turned = (sensorDegrees - displayRotation * 90).mod(180) != 0
    return if (turned) short / long else long / short
}

/**
 * The shutter of a running [CameraCapture]. The platform attaches the function that takes a photo while
 * the camera is bound and detaches it when the camera is released; without a camera [take] returns
 * [PickResult.Cancelled].
 */
class CameraShutter {
    private var taker: (suspend (flash: Boolean) -> PickResult)? = null

    /**
     * Zoom ratio of the preview and the shot. The platform applies it to the bound camera, again after every bind,
     * so a ratio set while the camera is released (after-shot screen) is in place when the viewfinder returns.
     */
    var zoomRatio: Float by mutableStateOf(1f)

    fun attach(take: suspend (flash: Boolean) -> PickResult) {
        taker = take
    }

    fun detach(take: suspend (flash: Boolean) -> PickResult) {
        if (taker === take) taker = null
    }

    /**
     * One photo with the flash on or off. A camera result carries [PickResult.Picked.capturePath] like
     * [pickImageKeepingCapture]: the caller owns the file and deletes it with [deleteCaptureFile].
     */
    suspend fun take(flash: Boolean): PickResult = taker?.invoke(flash) ?: PickResult.Cancelled
}

/**
 * Live camera preview filling [modifier]. It asks for the camera permission when it appears, binds the
 * back camera while it is in composition and its lifecycle is started, attaches the shot to [shutter],
 * and reports every state change through [onStatus]. Leaving composition releases the camera.
 *
 * androidMain — CameraX (`Preview` + `ImageCapture`); jvmMain — no camera, always [CameraStatus.Unavailable].
 */
@Composable
expect fun CameraCapture(shutter: CameraShutter, onStatus: (CameraStatus) -> Unit, modifier: Modifier)

/** Opens the system settings page of this app (camera permission after a permanent denial). */
expect fun openAppSettings()
