package site.xmpp.greenthumb.core.platform

import platform.Foundation.NSThread
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Runs [block] now on the main thread, or posts it to the main queue from any other thread (UIKit is main-only). */
internal fun onMainThread(block: () -> Unit) {
    if (NSThread.isMainThread) block() else dispatch_async(dispatch_get_main_queue(), block)
}
