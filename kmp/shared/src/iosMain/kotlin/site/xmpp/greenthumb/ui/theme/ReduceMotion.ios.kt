package site.xmpp.greenthumb.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIAccessibilityReduceMotionStatusDidChangeNotification

internal fun readSystemReduceMotion(): Boolean = UIAccessibilityIsReduceMotionEnabled()

/** iOS-actual: Settings › Accessibility › Motion › Reduce Motion, followed while the app runs. */
@Composable
actual fun systemReduceMotion(): Boolean {
    var reduce by remember { mutableStateOf(readSystemReduceMotion()) }
    DisposableEffect(Unit) {
        val center = NSNotificationCenter.defaultCenter
        val observer = center.addObserverForName(
            UIAccessibilityReduceMotionStatusDidChangeNotification,
            null,
            NSOperationQueue.mainQueue,
        ) { _ -> reduce = readSystemReduceMotion() }
        reduce = readSystemReduceMotion()
        onDispose { center.removeObserver(observer) }
    }
    return reduce
}
