package site.xmpp.greenthumb.core.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import platform.Foundation.NSNotificationCenter
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.darwin.NSObjectProtocol

/**
 * iOS-actual [AppForeground]: `UIApplicationWillResignActive` sets `false`,
 * `UIApplicationDidBecomeActive` sets `true`.
 *
 * The start value is `true` for the same reason as on Android: the instance is created in a
 * composition, which runs only while the app is on screen, so "background → back" is always seen
 * as `false → true`. The observers run on the posting thread (UIKit posts both on the main
 * thread). [close] is idempotent.
 */
public actual class AppForeground actual constructor() {

    private val state = MutableStateFlow(true)

    public actual val isResumed: StateFlow<Boolean> = state

    private var observers: List<NSObjectProtocol>? = listOf(
        observe(UIApplicationWillResignActiveNotification, resumed = false),
        observe(UIApplicationDidBecomeActiveNotification, resumed = true),
    )

    private fun observe(name: String?, resumed: Boolean): NSObjectProtocol =
        NSNotificationCenter.defaultCenter.addObserverForName(name, null, null) { _ -> state.value = resumed }

    public actual fun close() {
        val registered = observers ?: return
        observers = null
        registered.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }
    }
}
