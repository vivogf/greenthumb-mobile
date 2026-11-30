package site.xmpp.greenthumb.core.platform

import platform.Foundation.NSNotificationCenter
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import kotlin.test.Test
import kotlin.test.assertEquals

class AppForegroundIosTest {
    private fun post(name: String?) = NSNotificationCenter.defaultCenter.postNotificationName(name!!, null)

    @Test
    fun resignActiveAndBecomeActiveFlipTheState() {
        val foreground = AppForeground()
        try {
            assertEquals(true, foreground.isResumed.value)
            post(UIApplicationWillResignActiveNotification)
            assertEquals(false, foreground.isResumed.value)
            post(UIApplicationDidBecomeActiveNotification)
            assertEquals(true, foreground.isResumed.value)
        } finally {
            foreground.close()
        }
    }

    @Test
    fun closedInstanceIgnoresTransitions() {
        val foreground = AppForeground()
        foreground.close()
        post(UIApplicationWillResignActiveNotification)
        assertEquals(true, foreground.isResumed.value)
        foreground.close()
    }
}
