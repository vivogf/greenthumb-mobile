package site.xmpp.greenthumb.ui.screens.smartcam

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import site.xmpp.greenthumb.catalog.CatalogRepository
import site.xmpp.greenthumb.core.platform.CameraShutter
import site.xmpp.greenthumb.core.platform.KeepAcrossRecreation

/**
 * What one camera screen is built from, compared by value. A recreated Activity passes new objects for the same
 * requests, so the objects themselves cannot tell whether the kept camera still fits the screen.
 */
internal data class SmartCameraSeams(
    val plantId: String?,
    val identify: Boolean,
    val diagnose: Boolean,
    val plantDiagnose: Boolean,
    val journal: Boolean,
    val presetPhoto: Boolean,
)

/**
 * The camera state of one camera screen: the controller with its shot, note and result, and the scope its
 * requests run in. It is kept in the ViewModel store of the navigation entry, so an Activity recreation (tablet
 * rotation) composes a new screen over the same state: the shot stays on screen, a request that is on its way is
 * not sent again, and its answer reaches the new screen. [end] closes the controller, which deletes the shot
 * file and stops the request; the next screen over this holder starts with a new camera. A new process has no
 * holder, so it starts on the viewfinder.
 */
internal class SmartCameraHolder : ViewModel() {
    val shutter = CameraShutter()

    /** Read by the controller when a request answers; the screen on top keeps it current. */
    var catalog: CatalogRepository? = null
    var onModeChange: (SmartCameraMode) -> Unit = {}

    var controller: SmartCameraController? = null
        private set
    private var seams: SmartCameraSeams? = null
    private var scope: CoroutineScope? = null

    /** The last frame shape the camera reported, and whether the window was wider than tall then. */
    private var frame: Pair<Boolean, Float>? by mutableStateOf(null)

    /** The camera is ready in a window that is [wide] or not and delivers an upright frame of [aspect] (width to height). */
    fun frameReported(wide: Boolean, aspect: Float) {
        if (aspect > 0f && aspect.isFinite()) frame = wide to aspect
    }

    /**
     * The frame shape for a window that is [wide] or not, while the camera has not said it yet: after a rotation,
     * after «Переснять». The sensor does not turn with the window, so a window of the other shape shows the last
     * frame turned by a quarter. Null before the first report; the screen then takes the shape of its window.
     * It outlives [end]: the next camera of this screen is the same device.
     */
    fun frameAspect(wide: Boolean): Float? = frame?.let { (reportedWide, aspect) -> if (reportedWide == wide) aspect else 1f / aspect }

    /**
     * The controller for [seams]: the kept one, or a new one from [create] after the kept one is closed.
     * [dispatcher] is the UI dispatcher of the composition; the controller is not thread-safe, so its requests
     * continue on the thread that draws it.
     */
    fun controller(
        seams: SmartCameraSeams,
        dispatcher: CoroutineContext,
        create: (CoroutineScope) -> SmartCameraController,
    ): SmartCameraController {
        controller?.takeIf { this.seams == seams }?.let { return it }
        end()
        val made = CoroutineScope(SupervisorJob() + dispatcher)
        scope = made
        this.seams = seams
        return create(made).also { controller = it }
    }

    /** The scope of the current controller's requests. */
    fun requestScope(): CoroutineScope = checkNotNull(scope) { "no camera controller" }

    fun end() {
        controller?.close()
        controller = null
        seams = null
        scope?.cancel()
        scope = null
    }

    override fun onCleared() {
        end()
    }
}

private val cameraHolderFactory = viewModelFactory { initializer { SmartCameraHolder() } }

/**
 * The camera holder of the entry [owner]; without an owner it lives as long as the composition.
 * When the camera state stays and when it ends: [KeepAcrossRecreation].
 */
@Composable
internal fun rememberSmartCameraHolder(owner: ViewModelStoreOwner?, stillOnTop: () -> Boolean): SmartCameraHolder {
    val holder = remember(owner) {
        if (owner == null) SmartCameraHolder() else ViewModelProvider.create(owner.viewModelStore, cameraHolderFactory)[SmartCameraHolder::class]
    }
    KeepAcrossRecreation(holder, ownedByEntry = owner != null, stillOnTop = stillOnTop, end = holder::end)
    return holder
}
