package site.xmpp.greenthumb.ui.screens.dashboard

import kotlinx.datetime.LocalDate
import site.xmpp.greenthumb.data.DashboardWaterWrite
import site.xmpp.greenthumb.data.plant
import site.xmpp.greenthumb.season.SeasonContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WateringSlotOrderTest {
    private val today = LocalDate.parse("2026-09-30")
    private val order = WateringSlotOrder("", today, SeasonContext.Off)
    private val first = plant("a", "2026-09-01")
    private val second = plant("b", "2026-09-02")
    private val third = plant("c", "2026-09-03")
    private val fourth = plant("d", "2026-09-04")
    private val fifth = plant("e", "2026-09-05")
    private val sixth = plant("f", "2026-09-06")
    private val watered = first.copy(lastWateredDate = today.toString())
    private val initial = listOf(first, second, third, fourth, fifth, sixth)
    private val afterWater = listOf(second, third, fourth, fifth, sixth, watered)

    @Test
    fun coalesced_water_and_refresh_follow_the_new_key_after_the_held_slot() {
        val movedBeforeSecond = third.copy(lastWateredDate = first.lastWateredDate)
        val refreshed = listOf(movedBeforeSecond, second, fourth, fifth, sixth, watered)

        // Hold slot 0 for water (now B), then follow B to slot 1 for the external refresh.
        assertEquals(1, order.targetIndex(0, 1, initial, refreshed, listOf(DashboardWaterWrite(1, initial, afterWater))))
    }

    @Test
    fun coalesced_refresh_and_water_that_only_changes_the_name_follow_the_original_key() {
        val renamed = afterWater.dropLast(1) + watered.copy(name = "New name")

        // The GET moved A; the write after it did not change order. Leave Compose to follow A.
        assertNull(order.targetIndex(0, 1, initial, renamed, listOf(DashboardWaterWrite(1, afterWater, renamed))))
    }

    @Test
    fun a_write_can_keep_the_grid_row_when_the_old_key_moves_to_the_row_above() {
        // D moves from slot 3 to 2. Request slot 3 so the grid doesn't follow D into row 0.
        assertEquals(3, order.targetIndex(3, 3, initial, afterWater, listOf(DashboardWaterWrite(1, initial, afterWater))))
    }

    @Test
    fun a_local_write_can_reorder_equal_watering_dates() {
        val tie = second.copy(lastWateredDate = first.lastWateredDate)
        val before = listOf(first, tie, third)
        val after = listOf(tie, first, third)
        assertEquals(0, order.targetIndex(0, 1, before, after, listOf(DashboardWaterWrite(1, before, after))))
    }
}
