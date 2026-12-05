package site.xmpp.greenthumb.data

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.first
import site.xmpp.greenthumb.core.network.Patch
import site.xmpp.greenthumb.core.network.PatchPlantDto
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** «First steps» card: ticks come from real data, the user's choices from [FirstStepsFlags]. */
class FirstStepsTest {

    private fun facts(plant: Boolean? = false, water: Boolean? = false, reminders: Boolean? = false, widget: Boolean? = false) =
        FirstStepsFacts(hasPlants = plant, watered = water, remindersOn = reminders, widgetPlaced = widget)

    @Test
    fun new_user_sees_step_1_of_4() {
        val view = assertIs<FirstStepsView.Open>(firstStepsView(facts(), FirstStepsFlags()))
        assertEquals(FirstStep.Plant, view.step)
        assertEquals(1, view.number)
        assertEquals(4, view.steps.size)
        assertTrue(view.done.isEmpty())
    }

    @Test
    fun steps_done_earlier_tick_themselves_and_the_card_opens_on_the_first_open_one() {
        val view = assertIs<FirstStepsView.Open>(firstStepsView(facts(plant = true, water = true), FirstStepsFlags()))
        assertEquals(FirstStep.Reminders, view.step)
        assertEquals(3, view.number)
        assertEquals(setOf(FirstStep.Plant, FirstStep.Water), view.done)
    }

    @Test
    fun an_open_step_after_a_done_one_keeps_its_number() {
        val view = assertIs<FirstStepsView.Open>(firstStepsView(facts(water = true), FirstStepsFlags()))
        assertEquals(FirstStep.Plant, view.step)
        assertEquals(setOf(FirstStep.Water), view.done)
    }

    @Test
    fun existing_user_with_everything_done_never_sees_the_card() {
        assertEquals(FirstStepsView.Hidden, firstStepsView(facts(true, true, true, true), FirstStepsFlags()))
        assertEquals(FirstStepsView.Hidden, firstStepsView(facts(true, true, true, null), FirstStepsFlags()))
    }

    // ── Profile row «Show first steps» (0.9.1) ──────────────────────────
    // No widget on this platform: `widgetPlaced = null` means «no such step» (see [FirstStepsFacts.steps]).

    @Test
    fun the_row_stays_while_any_step_is_known_to_be_open() {
        assertTrue(firstStepsRowShown(facts(false, false, false, false)))
        assertTrue(firstStepsRowShown(facts(true, true, false, null)), "only the reminders step is open")
        assertTrue(firstStepsRowShown(facts(true, false, true, null)), "only the watering step is open")
    }

    @Test
    fun the_row_stays_when_a_step_is_not_known_yet() {
        // First load, offline without a cached answer: a hidden row could trap an open step.
        assertTrue(firstStepsRowShown(facts(null, null, null, null)))
        assertTrue(firstStepsRowShown(facts(null, true, true, null)), "plant fact unknown")
        assertTrue(firstStepsRowShown(facts(true, null, true, null)), "watering fact unknown")
        assertTrue(firstStepsRowShown(facts(true, true, null, null)), "reminder fact unknown")
    }

    @Test
    fun the_row_goes_away_only_when_every_step_is_known_to_be_done() {
        assertFalse(firstStepsRowShown(facts(true, true, true, null)))
        assertFalse(firstStepsRowShown(facts(true, true, true, true)), "a widget platform with the widget placed")
    }

    @Test
    fun the_row_follows_the_facts_not_the_hidden_or_skipped_flags() {
        // Hidden with «×» or skipped: the row is the way back, so it follows the facts only.
        assertTrue(firstStepsRowShown(facts(false, false, false, false)))
        assertTrue(firstStepsRowShown(facts(true, true, false, null)))
    }

    @Test
    fun a_user_who_saw_an_open_step_gets_all_set_once() {
        var flags = FirstStepsFlags()
        val open = firstStepsView(facts(true, true, true, false), flags)
        flags = flags.afterShowing(open, facts(true, true, true, false))
        assertTrue(flags.shownOpen)
        assertIs<FirstStepsView.AllSet>(firstStepsView(facts(true, true, true, true), flags))
        flags = flags.closeAllSet()
        assertEquals(FirstStepsView.Hidden, firstStepsView(facts(true, true, true, true), flags))
    }

    @Test
    fun header_cross_hides_the_whole_card_and_all_set_too() {
        val flags = FirstStepsFlags(shownOpen = true).hide()
        assertEquals(FirstStepsView.Hidden, firstStepsView(facts(), flags))
        assertEquals(FirstStepsView.Hidden, firstStepsView(facts(true, true, true, true), flags))
    }

    @Test
    fun hide_this_step_moves_to_the_next_open_step_without_ticking_it() {
        val flags = FirstStepsFlags().skip(FirstStep.Plant)
        val view = assertIs<FirstStepsView.Open>(firstStepsView(facts(), flags))
        assertEquals(FirstStep.Water, view.step)
        assertEquals(2, view.number)
        assertFalse(FirstStep.Plant in view.done)
    }

    @Test
    fun skipping_every_open_step_hides_the_card_but_not_all_set() {
        val flags = FirstStepsFlags(shownOpen = true).skip(FirstStep.Reminders).skip(FirstStep.Widget)
        assertEquals(FirstStepsView.Hidden, firstStepsView(facts(true, true), flags))
        // Doing the skipped steps later still ends with «All set».
        assertIs<FirstStepsView.AllSet>(firstStepsView(facts(true, true, true, true), flags))
    }

    @Test
    fun show_again_brings_back_skipped_and_hidden_steps() {
        val flags = FirstStepsFlags().skip(FirstStep.Plant).hide().showAgain()
        assertEquals(FirstStep.Plant, assertIs<FirstStepsView.Open>(firstStepsView(facts(), flags)).step)
    }

    @Test
    fun show_again_with_everything_done_shows_all_set() {
        val flags = FirstStepsFlags().showAgain()
        assertIs<FirstStepsView.AllSet>(firstStepsView(facts(true, true, true, true), flags))
    }

    @Test
    fun without_a_widget_platform_there_are_three_steps() {
        val view = assertIs<FirstStepsView.Open>(firstStepsView(facts(true, widget = null), FirstStepsFlags()))
        assertEquals(listOf(FirstStep.Plant, FirstStep.Water, FirstStep.Reminders), view.steps)
        assertEquals(2, view.number)
    }

    @Test
    fun after_showing_keeps_sticky_facts_and_returns_the_same_instance_when_nothing_changed() {
        val flags = FirstStepsFlags(shownOpen = true, watered = true, reminders = false)
        val view = firstStepsView(facts(plant = true, water = true), flags)
        assertSame(flags, flags.afterShowing(view, facts(plant = true, water = true)))
        // Reminder status unknown (offline): the last known value stays.
        assertSame(flags, flags.afterShowing(view, facts(plant = true, water = true, reminders = null)))
        val on = flags.afterShowing(view, facts(plant = true, water = true, reminders = true))
        assertEquals(true, on.reminders)
    }

    @Test
    fun offline_start_never_asks_for_an_unknown_step() {
        // Existing user, offline, nothing cached about watering or reminders: no card, and nothing remembered.
        val unknown = facts(plant = true, water = null, reminders = null, widget = true)
        val view = firstStepsView(unknown, FirstStepsFlags())
        assertEquals(FirstStepsView.Hidden, view)
        assertEquals(FirstStepsFlags(), FirstStepsFlags().afterShowing(view, unknown))
    }

    @Test
    fun offline_new_user_still_sees_the_known_open_step() {
        val view = assertIs<FirstStepsView.Open>(firstStepsView(facts(plant = false, water = null, reminders = null), FirstStepsFlags()))
        assertEquals(FirstStep.Plant, view.step)
        assertTrue(view.done.isEmpty())
    }

    @Test
    fun an_unknown_step_is_passed_over_not_ticked() {
        val view = assertIs<FirstStepsView.Open>(firstStepsView(facts(plant = true, water = null, reminders = false), FirstStepsFlags()))
        assertEquals(FirstStep.Reminders, view.step)
        assertEquals(setOf(FirstStep.Plant), view.done)
    }

    @Test
    fun last_known_reminder_status_keeps_an_offline_start_honest() {
        // The stored status stands in for the server answer; the caller passes it as the fact.
        val flags = FirstStepsFlags(reminders = true, watered = true)
        val view = firstStepsView(facts(plant = true, water = flags.watered, reminders = flags.reminders, widget = true), flags)
        assertEquals(FirstStepsView.Hidden, view)
    }

    @Test
    fun flags_round_trip_and_a_broken_record_reads_as_defaults() {
        val flags = FirstStepsFlags(hidden = true, skipped = setOf("water"), watered = true, reminders = true, shownOpen = true)
        assertEquals(flags, FirstStepsFlags.decode(flags.encode()))
        assertEquals(FirstStepsFlags(), FirstStepsFlags.decode("{not json"))
        assertEquals(FirstStepsFlags(), FirstStepsFlags.decode(null))
        assertEquals(FirstStepsFlags(watered = true), FirstStepsFlags.decode("""{"watered":true,"future":1}"""))
    }

    @Test
    fun watering_trace_is_unknown_before_progress_is_cached_and_false_after() = runBlocking<Unit> {
        val body = """{"streak":{"current":0,"best":0},"achievements":[
            {"id":"first_water","unlocked":false,"unlocked_at":null}]}"""
        openHarness { _ -> ok(body) }.use { box ->
            assertNull(box.repo.observeWateringTrace().first())
            box.repo.progress.refresh()
            assertEquals(false, box.repo.observeWateringTrace().first())
        }
    }

    @Test
    fun watering_trace_comes_from_the_first_water_achievement() = runBlocking<Unit> {
        val body = """{"streak":{"current":1,"best":1},"achievements":[
            {"id":"first_water","unlocked":true,"unlocked_at":"2026-10-21T10:00:00.000Z"}]}"""
        openHarness { _ -> ok(body) }.use { box ->
            box.repo.progress.refresh()
            assertEquals(true, box.repo.observeWateringTrace().first())
        }
    }

    @Test
    fun a_store_that_cannot_keep_flags_keeps_the_card_hidden() = runBlocking<Unit> {
        val store = site.xmpp.greenthumb.season.MemorySettings()
        val flags = FirstStepsFlags.decode(store.observeFirstSteps("u1").first())
        assertTrue(flags.hidden)
        assertEquals(FirstStepsView.Hidden, firstStepsView(facts(), flags))
    }

    @Test
    fun an_offline_watering_counts_while_it_waits_in_the_queue() = runBlocking<Unit> {
        openHarness { request ->
            if (request.method == HttpMethod.Get) ok(plantsJson(listOf(overduePlant()))) else throw IOException("offline")
        }.use { box ->
            box.repo.refresh()
            runCatching { box.repo.water("overdue") }
            assertEquals(true, box.repo.observeWateringTrace().first())
        }
    }

    @Test
    fun a_same_day_watering_the_server_confirmed_counts_while_first_water_stays_locked() = runBlocking<Unit> {
        // Production records no care event when a new plant (already dated today) is watered the same day.
        val locked = """{"streak":{"current":0,"best":0},"achievements":[
            {"id":"first_water","unlocked":false,"unlocked_at":null}]}"""
        val today = plant("new", TODAY)
        openHarness { request ->
            when {
                request.url.encodedPath.contains("progress") -> ok(locked)
                request.method == HttpMethod.Get -> ok(plantsJson(listOf(today)))
                else -> ok(plantJson(today))
            }
        }.use { box ->
            box.repo.refresh()
            box.repo.progress.refresh()
            assertEquals(false, box.repo.observeWateringTrace().first())
            box.repo.water("new")
            assertFalse(box.repo.hasPendingWrites())
            box.repo.progress.refresh()
            assertEquals(true, box.repo.observeWateringTrace().first())
        }
    }

    private val lockedProgress = """{"streak":{"current":0,"best":0},"achievements":[
        {"id":"first_water","unlocked":false,"unlocked_at":null}]}"""

    private fun waterOnly(date: String) = PatchPlantDto(lastWateredDate = Patch.Value(date))

    @Test
    fun the_plant_screen_water_button_counts_on_the_same_day() = runBlocking<Unit> {
        val today = plant("new", TODAY)
        openHarness { request ->
            when {
                request.url.encodedPath.contains("progress") -> ok(lockedProgress)
                request.method == HttpMethod.Get -> ok(plantsJson(listOf(today)))
                else -> ok(plantJson(today))
            }
        }.use { box ->
            box.repo.refresh()
            box.repo.progress.refresh()
            assertIs<SaveOutcome.Saved>(box.repo.updateOrQueue("new", waterOnly(TODAY)))
            assertEquals(true, box.repo.observeWateringTrace().first())
        }
    }

    @Test
    fun moving_the_watered_date_back_or_saving_other_fields_is_not_a_watering() = runBlocking<Unit> {
        val p = healthyPlant()
        openHarness { request ->
            when {
                request.url.encodedPath.contains("progress") -> ok(lockedProgress)
                request.method == HttpMethod.Get -> ok(plantsJson(listOf(p)))
                else -> ok(plantJson(p))
            }
        }.use { box ->
            box.repo.refresh()
            box.repo.progress.refresh()
            box.repo.updateOrQueue(p.id, waterOnly("2026-09-20"))
            box.repo.updateOrQueue(p.id, PatchPlantDto(name = Patch.Value("Fern"), lastWateredDate = Patch.Value(TODAY)))
            assertEquals(false, box.repo.observeWateringTrace().first())
        }
    }

    @Test
    fun a_plant_screen_watering_waiting_offline_counts() = runBlocking<Unit> {
        openHarness { request ->
            when {
                request.url.encodedPath.contains("progress") -> ok(lockedProgress)
                request.method == HttpMethod.Get -> ok(plantsJson(listOf(overduePlant())))
                else -> throw IOException("offline")
            }
        }.use { box ->
            box.repo.refresh()
            box.repo.progress.refresh()
            assertIs<SaveOutcome.Queued>(box.repo.updateOrQueue("overdue", waterOnly(TODAY)))
            assertEquals(true, box.repo.observeWateringTrace().first())
        }
    }

    @Test
    fun a_watering_the_server_rejected_does_not_count() = runBlocking<Unit> {
        val locked = """{"streak":{"current":0,"best":0},"achievements":[
            {"id":"first_water","unlocked":false,"unlocked_at":null}]}"""
        openHarness { request ->
            when {
                request.url.encodedPath.contains("progress") -> ok(locked)
                request.method == HttpMethod.Get -> ok(plantsJson(listOf(overduePlant())))
                else -> respond("""{"error":"no"}""", HttpStatusCode.BadRequest, JSON_HEADERS)
            }
        }.use { box ->
            box.repo.refresh()
            box.repo.progress.refresh()
            runCatching { box.repo.water("overdue") }
            assertEquals(false, box.repo.observeWateringTrace().first())
        }
    }
}
