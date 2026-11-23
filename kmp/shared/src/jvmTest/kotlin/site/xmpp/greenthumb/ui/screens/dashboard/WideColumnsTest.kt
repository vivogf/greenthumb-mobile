package site.xmpp.greenthumb.ui.screens.dashboard

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import site.xmpp.greenthumb.ui.nav.GtWidthClass
import site.xmpp.greenthumb.ui.screens.plantdetail.timelineColumns

/** Column counts of the plant grid and the photo timeline (VAL-TAB-016). */
class WideColumnsTest {
    private val gap = 12f

    @Test
    fun compact_grid_always_has_three_columns() {
        for (width in listOf(0f, 100f, 288f, 352f, 482f, 567f)) {
            assertEquals(3, plantGridColumns(GtWidthClass.Compact, width.dp), "compact, $width dp")
        }
    }

    @Test
    fun list_pane_grid_has_two_columns() {
        // List pane 360 dp (Medium) and 400 dp (Expanded) minus the 16 dp side paddings.
        assertEquals(2, plantGridColumns(GtWidthClass.Medium, 328.dp))
        assertEquals(2, plantGridColumns(GtWidthClass.Expanded, 368.dp))
    }

    @Test
    fun wide_grid_cells_are_at_least_140_and_under_280() {
        for (widthClass in listOf(GtWidthClass.Medium, GtWidthClass.Expanded)) {
            var width = 292f
            while (width <= 1280f) {
                val columns = plantGridColumns(widthClass, width.dp)
                val cell = (width - gap * (columns - 1)) / columns
                assertTrue(cell >= 140f && cell < 280f, "$widthClass, $width dp: $columns columns of $cell dp")
                width += 1f
            }
        }
    }

    @Test
    fun wide_grid_never_has_zero_columns() {
        assertEquals(1, plantGridColumns(GtWidthClass.Medium, 0.dp))
        assertEquals(1, plantGridColumns(GtWidthClass.Expanded, 139.dp))
        assertEquals(1, plantGridColumns(GtWidthClass.Expanded, 291.dp))
        assertEquals(2, plantGridColumns(GtWidthClass.Expanded, 292.dp))
    }

    @Test
    fun timeline_keeps_three_columns_on_phones() {
        // Card content width: window minus 2 × 20 dp screen padding and 2 × 16 dp card padding.
        for (window in listOf(320f, 360f, 384f, 412f, 514f, 552f, 553f, 599f)) {
            assertEquals(3, timelineColumns(GtWidthClass.Compact, (window - 72f).dp), "window $window dp")
        }
    }

    @Test
    fun timeline_adds_columns_so_tiles_stay_phone_sized() {
        // Readable column 600 dp → 528 dp inside the card.
        assertEquals(4, timelineColumns(GtWidthClass.Medium, 528.dp))
        var width = 481f
        while (width <= 1400f) {
            val columns = timelineColumns(GtWidthClass.Expanded, width.dp)
            val tile = (width - gap * (columns - 1)) / columns
            assertTrue(tile <= 152f, "$width dp: $columns columns of $tile dp")
            assertTrue(tile > 110f, "$width dp: $columns columns of $tile dp")
            width += 1f
        }
    }

    @Test
    fun timeline_never_has_fewer_than_three_columns() {
        assertEquals(3, timelineColumns(GtWidthClass.Medium, 0.dp))
        assertEquals(3, timelineColumns(GtWidthClass.Medium, 480.dp))
        assertEquals(4, timelineColumns(GtWidthClass.Medium, 481.dp))
    }
}
