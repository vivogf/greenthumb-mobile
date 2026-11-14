package site.xmpp.greenthumb.core.platform

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier

/** iOS uses no camera (gallery only): the camera is always Unavailable. */
@Composable
actual fun CameraCapture(shutter: CameraShutter, onStatus: (CameraStatus) -> Unit, modifier: Modifier) {
    LaunchedEffect(Unit) { onStatus(CameraStatus.Unavailable) }
    Box(modifier)
}

/** iOS placeholder until m1-platform-actuals-offline: no-op. */
actual fun openAppSettings() = Unit
