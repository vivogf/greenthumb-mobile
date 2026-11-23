package site.xmpp.greenthumb.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import site.xmpp.greenthumb.ui.nav.GtPageRoot
import site.xmpp.greenthumb.ui.nav.LocalGtPhotoHeaderMaxHeight
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme

/** Width and height caps for wide windows (VAL-TAB-015, VAL-TAB-016). One test pixel is one dp unless stated. */
@OptIn(ExperimentalTestApi::class)
class GtReadableWidthTest {

    private fun bounds(window: Size, density: Float = 1f, modifier: Modifier): Rect {
        var result = Rect.Zero
        runSkikoComposeUiTest(size = window) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(density)) {
                    Column(Modifier.fillMaxSize()) {
                        Box(modifier.height(10.dp).testTag("box"))
                    }
                }
            }
            result = onNodeWithTag("box").fetchSemanticsNode().boundsInRoot
        }
        return result
    }

    @Test
    fun readable_width_fills_a_phone_window() {
        for (width in listOf(320f, 384f, 514f, 599f, 600f)) {
            val box = bounds(Size(width, 400f), modifier = Modifier.gtReadableWidth())
            assertEquals(0f, box.left, "left at $width")
            assertEquals(width, box.width, "width at $width")
        }
    }

    @Test
    fun readable_width_is_600_and_centred_in_a_wide_window() {
        for (width in listOf(601f, 800f, 880f, 1280f)) {
            val box = bounds(Size(width, 400f), modifier = Modifier.gtReadableWidth())
            assertEquals(600f, box.width, "width at $width")
            assertTrue(abs(box.left - (width - box.right)) <= 1f, "centred at $width: left ${box.left}, right gap ${width - box.right}")
        }
    }

    @Test
    fun readable_width_counts_dp_not_pixels() {
        val box = bounds(Size(2560f, 400f), density = 2f, modifier = Modifier.gtReadableWidth())
        assertEquals(1200f, box.width)
        assertEquals(680f, box.left)
    }

    @Test
    fun padding_after_the_cap_stays_inside_600() {
        val box = bounds(Size(1280f, 400f), modifier = Modifier.gtReadableWidth().padding(20.dp))
        assertEquals(560f, box.width)
        assertEquals(360f, box.left)
    }

    @Test
    fun card_width_fills_a_narrow_pane_and_stops_at_420() {
        assertEquals(320f, bounds(Size(320f, 400f), modifier = Modifier.gtCardWidth()).width)
        assertEquals(420f, bounds(Size(420f, 400f), modifier = Modifier.gtCardWidth()).width)
        val wide = bounds(Size(800f, 400f), modifier = Modifier.gtCardWidth())
        assertEquals(420f, wide.width)
        assertEquals(190f, wide.left)
    }

    private fun headerHeight(window: Size, cap: Dp): Float {
        var result = 0f
        runSkikoComposeUiTest(size = window) {
            setContent { Column(Modifier.fillMaxSize()) { Box(Modifier.gtPhotoHeader(cap).testTag("box")) } }
            val box = onNodeWithTag("box").fetchSemanticsNode().boundsInRoot
            assertEquals(window.width, box.width, "header is as wide as its parent")
            result = box.height
        }
        return result
    }

    @Test
    fun photo_header_is_4_to_3_without_a_cap() {
        assertEquals(288f, headerHeight(Size(384f, 800f), Dp.Unspecified))
        assertEquals(660f, headerHeight(Size(880f, 800f), Dp.Unspecified))
    }

    @Test
    fun photo_header_stops_at_the_cap() {
        assertEquals(320f, headerHeight(Size(880f, 800f), 320.dp))
        // Tablet portrait: the 4:3 header of a 439 dp pane is lower than 40% of 1280 dp.
        assertEquals(329f, headerHeight(Size(439f, 1280f), 512.dp))
    }

    @Test
    fun capped_photo_header_leaves_half_of_a_short_parent_to_the_page() {
        // Tablet landscape with the keyboard open: 800 dp window, about 430 dp left above the keyboard.
        assertEquals(215f, headerHeight(Size(880f, 430f), 320.dp))
        assertEquals(320f, headerHeight(Size(880f, 640f), 320.dp))
    }

    @Test
    fun phone_photo_header_keeps_its_shape_in_a_short_parent() {
        assertEquals(288f, headerHeight(Size(384f, 500f), Dp.Unspecified))
    }

    private fun capFromPageRoot(window: Size): Dp {
        var seen = 0.dp
        runSkikoComposeUiTest(size = window) {
            setContent { GreenThumbTheme(darkTheme = false) { GtPageRoot { seen = LocalGtPhotoHeaderMaxHeight.current } } }
            waitForIdle()
        }
        return seen
    }

    @Test
    fun page_root_caps_the_photo_header_at_40_percent_of_a_wide_window() {
        assertEquals(320.dp, capFromPageRoot(Size(1280f, 800f)))
        assertEquals(512.dp, capFromPageRoot(Size(800f, 1280f)))
        assertEquals(360.dp, capFromPageRoot(Size(600f, 900f)))
    }

    @Test
    fun page_root_leaves_the_phone_header_alone() {
        assertEquals(Dp.Unspecified, capFromPageRoot(Size(384f, 800f)))
        assertEquals(Dp.Unspecified, capFromPageRoot(Size(599f, 640f)))
    }

    @Test
    fun outside_a_page_root_the_header_has_no_cap() = runSkikoComposeUiTest(size = Size(1280f, 800f)) {
        var seen = 0.dp
        setContent { seen = LocalGtPhotoHeaderMaxHeight.current }
        waitForIdle()
        assertEquals(Dp.Unspecified, seen)
    }
}
