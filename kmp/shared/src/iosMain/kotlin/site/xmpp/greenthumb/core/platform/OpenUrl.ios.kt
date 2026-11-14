package site.xmpp.greenthumb.core.platform

import platform.Foundation.NSURL
import platform.UIKit.UIApplication

/**
 * iOS-actual: `UIApplication.openURL(_:options:completionHandler:)`. https links open in Safari,
 * `mailto:` in the mail handler. A malformed URL or a scheme without a handler is ignored
 * (best-effort, like Android).
 */
public actual object OpenUrl {
    public actual fun open(url: String) {
        val target = NSURL.URLWithString(url) ?: return
        onMainThread { openSystemUrl(target) }
    }
}

internal fun openSystemUrl(url: NSURL) {
    UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>(), completionHandler = null)
}
