package site.xmpp.greenthumb.core.platform

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import platform.Foundation.NSURL
import platform.UIKit.UIApplicationOpenSettingsURLString

/** iOS uses no camera (gallery only): the camera is always Unavailable. */
@Composable
actual fun CameraCapture(shutter: CameraShutter, onStatus: (CameraStatus) -> Unit, modifier: Modifier) {
    LaunchedEffect(Unit) { onStatus(CameraStatus.Unavailable) }
    Box(modifier)
}

/** Opens this app's page in the Settings app. */
actual fun openAppSettings() {
    val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
    onMainThread { openSystemUrl(url) }
}
