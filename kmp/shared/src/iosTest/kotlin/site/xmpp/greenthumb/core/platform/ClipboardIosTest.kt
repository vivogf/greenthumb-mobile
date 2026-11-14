package site.xmpp.greenthumb.core.platform

import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSinceDate
import platform.UIKit.UIPasteboardOptionExpirationDate
import platform.UIKit.UIPasteboardOptionLocalOnly
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pure checks of what the iOS Clipboard writes. The Gradle test runner has no pasteboard server
 * ("Cannot connect to pasteboard server"), so the real copy is checked in the app on the simulator.
 */
class ClipboardIosTest {
    @Test
    fun keyStaysOnThisDevice() {
        assertEquals(true, keyPasteboardOptions(NSDate())[UIPasteboardOptionLocalOnly])
    }

    @Test
    fun keyExpiresSixtySecondsAfterCopy() {
        val now = NSDate()
        val expiry = keyPasteboardOptions(now)[UIPasteboardOptionExpirationDate] as NSDate
        assertTrue(abs(expiry.timeIntervalSinceDate(now) - 60.0) < 0.001)
    }

    @Test
    fun keyIsWrittenAsOnePlainTextItem() {
        assertEquals<List<Map<Any?, Any?>>>(listOf(mapOf("public.utf8-plain-text" to "abc")), keyPasteboardItems("abc"))
    }
}
