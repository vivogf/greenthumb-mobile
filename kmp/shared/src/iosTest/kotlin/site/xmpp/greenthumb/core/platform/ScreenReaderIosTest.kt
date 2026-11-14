package site.xmpp.greenthumb.core.platform

import platform.UIKit.UIAccessibilityIsVoiceOverRunning
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** VAL-PLAT-008: ScreenReader reads the VoiceOver flag (off on a default simulator). */
class ScreenReaderIosTest {
    @Test
    fun followsTheVoiceOverFlag() {
        assertEquals(UIAccessibilityIsVoiceOverRunning(), ScreenReader.isOn())
    }

    @Test
    fun isOffOnADefaultSimulator() {
        assertFalse(ScreenReader.isOn())
    }
}
