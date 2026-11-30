package site.xmpp.greenthumb.ui.screens.dashboard

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.data.DashboardPlantObservation
import site.xmpp.greenthumb.data.DashboardWaterWrite
import site.xmpp.greenthumb.data.plant
import site.xmpp.greenthumb.season.SeasonContext

/**
 * Each account's dashboard numbers its watering writes from 1. The list must not carry the last handled
 * number from one account into the next, or the first waterings there would not hold the scroll position.
 */
@OptIn(ExperimentalTestApi::class)
class DashboardWaterOrderKeyTest {
    private val today = LocalDate(2026, 9, 25)
    private val before = listOf(plant("a", "2026-09-01"), plant("b", "2026-09-02"), plant("c", "2026-09-03"))
    private val after = listOf(plant("b", "2026-09-02"), plant("c", "2026-09-03"), plant("a", "2026-09-25"))
    private val order = WateringSlotOrder("", today, SeasonContext.Off)

    private fun write(sequence: Long) = DashboardWaterWrite(sequence, "a", before, after)

    @Test
    fun a_new_observation_starts_its_write_numbers_again() = runSkikoComposeUiTest {
        var source by mutableStateOf(DashboardPlantObservation())
        var plants by mutableStateOf<List<PlantDto>>(before)
        var writes by mutableStateOf(emptyList<DashboardWaterWrite>())
        val requests = mutableListOf<Int>()
        setContent {
            HoldWateringSlot(plants, order, writes, columns = 1, source = source, firstVisibleIndex = { 0 }) { requests += it }
        }
        waitForIdle()
        assertEquals(emptyList(), requests)

        // First account: writes 1 and 2 are handled.
        plants = after
        writes = listOf(write(1))
        waitForIdle()
        assertEquals(listOf(0), requests)
        plants = before
        writes = emptyList()
        waitForIdle()
        plants = after
        writes = listOf(write(2))
        waitForIdle()
        assertEquals(listOf(0, 0), requests)

        // Second account: its first write has number 1 again and must still hold the slot.
        source = DashboardPlantObservation()
        plants = before
        writes = emptyList()
        waitForIdle()
        plants = after
        writes = listOf(write(1))
        waitForIdle()
        assertEquals(listOf(0, 0, 0), requests)
    }

    @Test
    fun the_same_observation_handles_each_write_once() = runSkikoComposeUiTest {
        val source = DashboardPlantObservation()
        var plants by mutableStateOf<List<PlantDto>>(before)
        var writes by mutableStateOf(emptyList<DashboardWaterWrite>())
        var tick by mutableStateOf(0)
        val requests = mutableListOf<Int>()
        setContent {
            tick
            HoldWateringSlot(plants, order, writes, columns = 1, source = source, firstVisibleIndex = { 0 }) { requests += it }
        }
        waitForIdle()
        plants = after
        writes = listOf(write(1))
        waitForIdle()
        tick++
        waitForIdle()
        assertEquals(listOf(0), requests)
    }
}
