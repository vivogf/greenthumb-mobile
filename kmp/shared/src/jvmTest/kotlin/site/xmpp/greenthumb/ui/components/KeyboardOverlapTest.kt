package site.xmpp.greenthumb.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals

/** The keyboard overlap that [padAboveKeyboard] pads by. */
class KeyboardOverlapTest {

    @Test
    fun beforeTheFirstMeasurementNothingIsPadded() {
        assertEquals(0, keyboardOverlapPx(keyboardPx = 1000, belowPx = KeyboardOverlapArea.UNMEASURED))
    }

    @Test
    fun onlyThePartAboveWhatSitsBelowTheSlotCounts() {
        assertEquals(700, keyboardOverlapPx(keyboardPx = 1000, belowPx = 300))
        assertEquals(1000, keyboardOverlapPx(keyboardPx = 1000, belowPx = 0))
    }

    @Test
    fun aKeyboardLowerThanTheTabBarPadsNothing() {
        assertEquals(0, keyboardOverlapPx(keyboardPx = 0, belowPx = 300))
        assertEquals(0, keyboardOverlapPx(keyboardPx = 200, belowPx = 300))
    }

    @Test
    fun aNewAreaStartsUnmeasured() {
        assertEquals(KeyboardOverlapArea.UNMEASURED, KeyboardOverlapArea().belowPx)
    }
}
