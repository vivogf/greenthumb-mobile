package site.xmpp.greenthumb.core.platform

import platform.Foundation.NSNotificationCenter
import platform.UIKit.UIScreenCapturedDidChangeNotification
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * VAL-QR-005/006: the hide/show decision of the QR screen. `true` = the codes are replaced by the notice. The
 * capture flag is injected, so the test does not depend on whether the simulator reports a recording.
 */
class ScreenCaptureIosTest {
    private fun post() = NSNotificationCenter.defaultCenter.postNotificationName(UIScreenCapturedDidChangeNotification!!, null)

    @Test
    fun captureHidesTheQrAndStoppedCaptureShowsItAgain() {
        var recording = false
        val monitor = ScreenCaptureMonitor(isCapturedNow = { recording })
        try {
            assertFalse(monitor.isCaptured.value, "not captured: QR shown")
            recording = true
            post()
            assertTrue(monitor.isCaptured.value, "captured: QR hidden")
            recording = false
            post()
            assertFalse(monitor.isCaptured.value, "capture stopped: QR shown again")
        } finally {
            monitor.close()
        }
    }

    @Test
    fun captureRunningWhenTheScreenOpensHidesTheQrAtOnce() {
        val monitor = ScreenCaptureMonitor(isCapturedNow = { true })
        try {
            assertTrue(monitor.isCaptured.value)
        } finally {
            monitor.close()
        }
    }

    @Test
    fun closedMonitorIgnoresChanges() {
        var recording = false
        val monitor = ScreenCaptureMonitor(isCapturedNow = { recording })
        monitor.close()
        recording = true
        post()
        assertFalse(monitor.isCaptured.value)
        monitor.close()
    }

    @Test
    fun defaultSourceReadsUiScreen() {
        val monitor = ScreenCaptureMonitor()
        try {
            assertFalse(monitor.isCaptured.value, "nothing records the test simulator")
        } finally {
            monitor.close()
        }
    }
}
