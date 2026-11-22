package com.greenthumbplantcare

import android.content.pm.ActivityInfo
import kotlin.test.Test
import kotlin.test.assertEquals

/** VAL-TAB-004: ориентацию решает узкая сторона ДИСПЛЕЯ, а не окна. */
class OrientationPolicyTest {

    @Test
    fun below600dpIsPortrait() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, orientationForDisplay(360f))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, orientationForDisplay(599f))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, orientationForDisplay(599.9f))
    }

    @Test
    fun from600dpRotatesFreely() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_USER, orientationForDisplay(600f))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_USER, orientationForDisplay(800f))
    }

    @Test
    fun api30UsesTheDisplayBoundsInEitherRotation() {
        // Pixel Tablet: 2560x1600 px при плотности 2.0 → узкая сторона 800dp.
        assertEquals(800f, displaySmallestWidthDp(36, 2560, 1600, 2f, windowSmallestWidthDp = 800))
        assertEquals(800f, displaySmallestWidthDp(36, 1600, 2560, 2f, windowSmallestWidthDp = 800))
        // Телефон elt_test: 1440x3120 px при 560dpi → 411dp.
        assertEquals(1440 / 3.5f, displaySmallestWidthDp(34, 1440, 3120, 3.5f, windowSmallestWidthDp = 411))
    }

    @Test
    fun splitScreenOnATabletStillRotatesFreely() {
        // Окно в разделённом экране узкое (400dp), дисплей — 800dp.
        val sw = displaySmallestWidthDp(34, 1600, 2560, 2f, windowSmallestWidthDp = 400)
        assertEquals(800f, sw)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_USER, orientationForDisplay(sw))
    }

    @Test
    fun densityOverrideMovesAPhonePanelAcrossTheThreshold() {
        // `wm density 320` на elt_test: 1440 px / 2.0 = 720dp.
        val wide = displaySmallestWidthDp(34, 1440, 3120, 2f, windowSmallestWidthDp = 720)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_FULL_USER, orientationForDisplay(wide))
        val normal = displaySmallestWidthDp(34, 1440, 3120, 3.5f, windowSmallestWidthDp = 411)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, orientationForDisplay(normal))
    }

    @Test
    fun belowApi30UsesTheConfigurationValue() {
        assertEquals(600f, displaySmallestWidthDp(29, 0, 0, 2f, windowSmallestWidthDp = 600))
        assertEquals(411f, displaySmallestWidthDp(24, 0, 0, 3.5f, windowSmallestWidthDp = 411))
        // Границы ниже API 30 не читаются, даже если их передали.
        assertEquals(411f, displaySmallestWidthDp(29, 1600, 2560, 2f, windowSmallestWidthDp = 411))
    }

    @Test
    fun unusableBoundsFallBackToTheConfigurationValue() {
        assertEquals(800f, displaySmallestWidthDp(34, 0, 0, 2f, windowSmallestWidthDp = 800))
        assertEquals(411f, displaySmallestWidthDp(34, 1440, 3120, 0f, windowSmallestWidthDp = 411))
    }
}
