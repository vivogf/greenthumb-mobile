package site.xmpp.greenthumb.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import platform.Foundation.NSNotificationCenter
import platform.UIKit.UIScreen
import platform.UIKit.UIScreenCapturedDidChangeNotification
import platform.darwin.NSObjectProtocol

/** iOS has no API that blocks screenshots, so nothing is set here; the QR screen hides its codes instead. */
@Composable
public actual fun SecureWindow() {
}

/** True while iOS reports the screen as recorded, mirrored or shared (`UIScreen.isCaptured`). */
@Composable
public actual fun rememberScreenCaptured(): Boolean {
    val monitor = remember { ScreenCaptureMonitor() }
    DisposableEffect(monitor) { onDispose { monitor.close() } }
    val captured by monitor.isCaptured.collectAsState()
    return captured
}

/**
 * Follows [isCapturedNow] on every `UIScreenCapturedDidChangeNotification`, which UIKit posts on the main thread
 * when a recording or mirroring starts or stops. The start value is read at once, so a recording that is already
 * running when the screen opens hides the code from the first frame. [close] is idempotent.
 */
internal class ScreenCaptureMonitor(
    private val isCapturedNow: () -> Boolean = { UIScreen.mainScreen.isCaptured() },
) {
    private val state = MutableStateFlow(isCapturedNow())

    val isCaptured: StateFlow<Boolean> = state

    private var observer: NSObjectProtocol? =
        NSNotificationCenter.defaultCenter.addObserverForName(UIScreenCapturedDidChangeNotification, null, null) { _ ->
            state.value = isCapturedNow()
        }

    fun close() {
        val registered = observer ?: return
        observer = null
        NSNotificationCenter.defaultCenter.removeObserver(registered)
    }
}
