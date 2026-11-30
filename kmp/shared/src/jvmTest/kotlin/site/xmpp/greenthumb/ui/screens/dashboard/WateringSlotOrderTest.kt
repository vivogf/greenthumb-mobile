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
        assertEquals(1, order.targetIndex(0, 1, initial, refreshed, listOf(DashboardWaterWrite(1, "a", initial, afterWater))))
    }

    @Test
    fun coalesced_refresh_and_water_that_only_changes_the_name_follow_the_original_key() {
        val renamed = afterWater.dropLast(1) + watered.copy(name = "New name")

        // The GET moved A; the write after it did not change order. Leave Compose to follow A.
        assertNull(order.targetIndex(0, 1, initial, renamed, listOf(DashboardWaterWrite(1, "a", afterWater, renamed))))
    }

    @Test
    fun a_grid_write_above_the_top_row_leaves_the_row_to_compose() {
        // D is the first cell of the top row (slot 3). A, above it, is the watered plant, so D is not the
        // tapped plant: Compose keeps its key, as it does for every other tap.
        assertNull(order.targetIndex(3, 3, initial, afterWater, listOf(DashboardWaterWrite(1, "a", initial, afterWater))))
    }

    @Test
    fun a_list_write_above_the_top_plant_leaves_the_top_plant_to_compose() {
        // B is on top after one row of scrolling. A, above it, is watered: B moves to slot 0 and stays on top.
        assertNull(order.targetIndex(1, 1, initial, afterWater, listOf(DashboardWaterWrite(1, "a", initial, afterWater))))
    }

    @Test
    fun the_grid_top_left_plant_holds_its_row_when_it_is_watered() {
        assertEquals(0, order.targetIndex(0, 3, initial, afterWater, listOf(DashboardWaterWrite(1, "a", initial, afterWater))))
    }

    @Test
    fun a_restored_plant_takes_the_first_slot_again() {
        // Rollback after a refused PATCH: A returns above B, which was on top after the watering.
        val afterWatering = afterWater
        val restored = initial
        assertEquals(0, order.targetIndex(0, 1, afterWatering, restored, listOf(DashboardWaterWrite(1, "a", afterWatering, restored))))
    }

    @Test
    fun a_refused_watering_after_a_two_row_scroll_leaves_the_plant_on_top_to_compose() {
        // The list is scrolled so that D (slot 2) is on top. The rollback puts A back above it, so D moves to
        // slot 3. Without the guard the hold would show C (slot 2 of the restored list) on top instead of D.
        assertNull(order.targetIndex(2, 1, afterWater, initial, listOf(DashboardWaterWrite(2, "a", afterWater, initial))))
    }

    @Test
    fun a_local_write_can_reorder_equal_watering_dates() {
        val tie = second.copy(lastWateredDate = first.lastWateredDate)
        val before = listOf(first, tie, third)
        val after = listOf(tie, first, third)
        assertEquals(0, order.targetIndex(0, 1, before, after, listOf(DashboardWaterWrite(1, "a", before, after))))
    }
}
