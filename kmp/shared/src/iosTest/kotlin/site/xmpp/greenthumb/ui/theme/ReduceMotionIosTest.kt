package site.xmpp.greenthumb.ui.theme

import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** VAL-PLAT-008: the Reduce Motion reading behind [systemReduceMotion] (off on a default simulator). */
class ReduceMotionIosTest {
    @Test
    fun followsTheReduceMotionFlag() {
        assertEquals(UIAccessibilityIsReduceMotionEnabled(), readSystemReduceMotion())
    }

    @Test
    fun isOffOnADefaultSimulator() {
        assertFalse(readSystemReduceMotion())
    }
}
