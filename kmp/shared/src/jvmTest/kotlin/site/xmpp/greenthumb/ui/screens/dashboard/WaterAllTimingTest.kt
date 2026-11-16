package site.xmpp.greenthumb.ui.screens.dashboard

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Числа варианта C из library/water-all-animation.md: конец 60·(N−1)+400, последняя строка +200. */
class WaterAllTimingTest {

    @Test
    fun end_of_choreography_matches_the_chosen_variant() {
        assertEquals(400L, waterAllEndMs(1, reduceMotion = false))
        assertEquals(520L, waterAllEndMs(3, reduceMotion = false))
        assertEquals(1060L, waterAllEndMs(12, reduceMotion = false))
        assertEquals(200L, waterAllEndMs(12, reduceMotion = true))
    }

    @Test
    fun checks_follow_a_60_ms_stagger_and_take_400_ms() {
        assertEquals(0f, waterAllCheckProgress(-1, 0, reduceMotion = false))
        assertEquals(0f, waterAllCheckProgress(60, 1, reduceMotion = false))
        assertEquals(0.5f, waterAllCheckProgress(260, 1, reduceMotion = false))
        assertEquals(1f, waterAllCheckProgress(1060, 11, reduceMotion = false))
        assertTrue(waterAllCheckProgress(1059, 11, reduceMotion = false) < 1f)
    }

    @Test
    fun reduce_motion_draws_every_check_together_in_200_ms() {
        assertEquals(waterAllCheckProgress(100, 0, true), waterAllCheckProgress(100, 11, true))
        assertEquals(0.5f, waterAllCheckProgress(100, 11, true))
        assertEquals(1f, waterAllCheckProgress(200, 11, true))
        assertEquals(1f, waterAllPillAlpha(200, 200, reduceMotion = true))
    }

    @Test
    fun pills_dip_for_200_ms_after_the_end_then_are_opaque() {
        val end = waterAllEndMs(12, reduceMotion = false)
        assertEquals(1f, waterAllPillAlpha(end - 16, end, false))
        assertEquals(1f, waterAllPillAlpha(end, end, false))
        assertTrue(waterAllPillAlpha(end + 100, end, false) < 0.5f)
        assertEquals(1f, waterAllPillAlpha(end + 200, end, false))
        // Последняя строка закончена в 60·(N−1)+600.
        assertEquals(1260L, end + 200)
    }

    private fun run(n: Int) = WaterAllRun(
        visibleDueIds = (0 until n).map { "d$it" },
        allDueIds = (0 until n).map { "d$it" }.toSet(),
        visibleOrder = (0 until n).map { "d$it" },
        snapshot = emptyList(),
        unsavedSnapshot = emptySet(),
        reduceMotion = false,
        startsOffline = false,
    )

    @Test
    fun the_switch_and_the_pill_dip_wait_for_the_repository_write() {
        val r = run(3)
        assertTrue(r.onFrame(0))
        assertTrue(r.onFrame(r.endMs + 300), "frames go on while the write waits")
        assertTrue(!r.finished, "no switch before the write lands")
        assertEquals(1f, r.pillAlpha(), "no dip on unchanged data")
        r.written = true
        assertTrue(r.onFrame(r.endMs + 316))
        assertTrue(r.finished)
        assertEquals(r.endMs + 316, r.switchAtMs)
        assertTrue(r.onFrame(r.endMs + 416))
        assertTrue(r.pillAlpha() < 0.5f, "the dip starts at the real switch")
        assertTrue(!r.onFrame(r.endMs + 516), "frames stop after the dip")
        assertEquals(1f, r.pillAlpha())
    }

    @Test
    fun offline_clocks_turn_into_checks_once_the_replay_saved_the_plant() {
        val r = WaterAllRun(
            visibleDueIds = listOf("d0"),
            allDueIds = setOf("d0"),
            visibleOrder = listOf("d0"),
            snapshot = emptyList(),
            unsavedSnapshot = emptySet(),
            reduceMotion = false,
            startsOffline = true,
        )
        r.written = true
        r.onFrame(0)
        assertTrue(r.queued(unsaved = false), "clocks during the choreography offline")
        r.onFrame(r.endMs)
        assertTrue(r.queued(unsaved = true), "clocks while the journal holds the plant")
        assertTrue(!r.queued(unsaved = false), "a check once the replay saved it")
        assertTrue(!run(1).queued(unsaved = true), "online runs never draw clocks")
    }

    @Test
    fun a_write_before_the_end_switches_exactly_at_the_end() {
        val r = run(12)
        r.written = true
        r.onFrame(0)
        r.onFrame(r.endMs - 16)
        assertTrue(!r.finished)
        r.onFrame(r.endMs)
        assertEquals(1060L, r.switchAtMs)
    }
}
