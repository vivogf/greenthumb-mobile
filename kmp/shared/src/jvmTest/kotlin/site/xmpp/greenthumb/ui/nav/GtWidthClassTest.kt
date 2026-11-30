package site.xmpp.greenthumb.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme

/** VAL-TAB-005: width class thresholds, and the class reaches screens from the page root. */
@OptIn(ExperimentalTestApi::class)
class GtWidthClassTest {

    @Test
    fun thresholds() {
        val expected = listOf(
            0f to GtWidthClass.Compact,
            599f to GtWidthClass.Compact,
            599.9f to GtWidthClass.Compact,
            600f to GtWidthClass.Medium,
            839f to GtWidthClass.Medium,
            839.9f to GtWidthClass.Medium,
            840f to GtWidthClass.Expanded,
            1280f to GtWidthClass.Expanded,
        )
        for ((width, widthClass) in expected) {
            assertEquals(widthClass, GtWidthClass.of(width.dp), "width $width dp")
        }
    }

    @Test
    fun only_compact_is_single_pane() {
        assertFalse(GtWidthClass.Compact.twoPane)
        assertTrue(GtWidthClass.Medium.twoPane)
        assertTrue(GtWidthClass.Expanded.twoPane)
    }

    @Test
    fun screens_outside_a_page_root_are_compact() = runSkikoComposeUiTest(size = Size(1400f, 200f)) {
        var seen: GtWidthClass? = null
        setContent { seen = LocalGtWidthClass.current }
        waitForIdle()
        assertEquals(GtWidthClass.Compact, seen)
    }

    @Test
    fun page_root_provides_the_class_of_its_own_width() = runSkikoComposeUiTest(size = Size(1400f, 200f)) {
        var width by mutableStateOf(0f)
        var seen: GtWidthClass? = null
        setContent {
            GreenThumbTheme(darkTheme = false) {
                Box(Modifier.requiredWidth(width.dp).height(100.dp)) {
                    GtPageRoot { seen = LocalGtWidthClass.current }
                }
            }
        }
        val expected = listOf(
            0f to GtWidthClass.Compact,
            599f to GtWidthClass.Compact,
            600f to GtWidthClass.Medium,
            839f to GtWidthClass.Medium,
            840f to GtWidthClass.Expanded,
            1280f to GtWidthClass.Expanded,
        )
        for ((next, widthClass) in expected) {
            width = next
            waitForIdle()
            assertEquals(widthClass, seen, "page root $next dp wide")
        }
    }

    @Test
    fun page_root_uses_dp_not_pixels() = runSkikoComposeUiTest(size = Size(1700f, 200f)) {
        var width by mutableStateOf(599.5f)
        var seen: GtWidthClass? = null
        setContent {
            // Density 2: half-dp widths exist, and a pixel count must not be read as dp.
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                GreenThumbTheme(darkTheme = false) {
                    Box(Modifier.requiredWidth(width.dp).height(50.dp)) {
                        GtPageRoot { seen = LocalGtWidthClass.current }
                    }
                }
            }
        }
        val expected = listOf(
            599.5f to GtWidthClass.Compact,
            600f to GtWidthClass.Medium,
            839.5f to GtWidthClass.Medium,
            840f to GtWidthClass.Expanded,
        )
        for ((next, widthClass) in expected) {
            width = next
            waitForIdle()
            assertEquals(widthClass, seen, "page root $next dp wide at density 2")
        }
    }
}
