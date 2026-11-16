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
}
