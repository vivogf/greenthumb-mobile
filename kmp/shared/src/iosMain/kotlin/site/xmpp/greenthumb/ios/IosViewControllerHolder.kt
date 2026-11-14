package site.xmpp.greenthumb.ios

import platform.UIKit.UIViewController

/**
 * The app's root view controller, for presenting system pickers and sheets from Kotlin
 * (iOS mirror of Android `AppActivityHolder`). [MainViewController] registers it.
 */
public object IosViewControllerHolder {
    public var root: UIViewController? = null
        internal set

    /** The view controller currently on top: walks the chain of presented controllers. */
    public fun topViewController(): UIViewController? {
        var top = root ?: return null
        while (true) {
            val presented = top.presentedViewController ?: return top
            if (presented.isBeingDismissed()) return top
            top = presented
        }
    }
}
