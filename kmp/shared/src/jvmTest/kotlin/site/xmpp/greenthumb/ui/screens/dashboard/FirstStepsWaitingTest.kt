package site.xmpp.greenthumb.ui.screens.dashboard

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** When the «First steps» card holds still instead of passing over a step whose answer comes in a moment. */
class FirstStepsWaitingTest {

    private fun waiting(
        active: Boolean = true,
        hasPlants: Boolean? = true,
        askWatered: Boolean = true,
        wateredKnown: Boolean = false,
        online: Boolean = true,
        wateringAsked: Boolean = false,
    ) = firstStepsWaiting(active, hasPlants, askWatered, wateredKnown, online, wateringAsked)

    @Test
    fun waits_while_the_plant_list_is_loading() {
        // Device log: hasPlants=null with reminders known opened step 3 for a frame, then step 1.
        assertTrue(waiting(hasPlants = null, askWatered = false))
        assertTrue(waiting(hasPlants = null, online = false))
    }

    @Test
    fun waits_for_the_first_watering_answer_online() {
        assertTrue(waiting())
    }

    @Test
    fun does_not_wait_once_the_answer_is_known_or_failed_or_offline() {
        assertFalse(waiting(wateredKnown = true))
        assertFalse(waiting(wateringAsked = true))
        assertFalse(waiting(online = false))
        assertFalse(waiting(hasPlants = false, askWatered = false))
    }

    @Test
    fun a_hidden_or_finished_card_never_waits() {
        assertFalse(waiting(active = false, hasPlants = null))
    }
}
