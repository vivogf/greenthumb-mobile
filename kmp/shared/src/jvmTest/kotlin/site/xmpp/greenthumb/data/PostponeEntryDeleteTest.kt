package site.xmpp.greenthumb.data

import io.ktor.http.HttpMethod
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.core.storage.CareEventEntity
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Удаление записи переноса из журнала: snooze возвращается к наибольшей цели оставшихся переносов после
 * последнего полива (двойник сервера), офлайн удаление ждёт в очереди, ответ сервера заменяет растение.
 */
class PostponeEntryDeleteTest {

    private fun entity(id: String, type: String, on: String, days: Int? = null, createdAt: String = "${on}T08:00:00.000000Z") =
        CareEventEntity(
            id = id, plantId = "p1", userId = USER, type = type, occurredOn = on, note = null, photoId = null,
            createdAt = createdAt, postponeDays = days, soilMoist = if (days == null) null else days == 2,
        )

    @Test
    fun only_the_entry_holding_the_snooze_changes_it_to_the_largest_remaining_target() {
        val w = entity("w1", "water", "2026-09-20")
        val old = entity("pp0", "postpone", "2026-09-19", 2) // до полива — не считается
        val a = entity("pp1", "postpone", "2026-09-24", 1) // → 09-25
        val b = entity("pp2", "postpone", "2026-09-25", 2) // → 09-27, текущий
        val after = snoozeAfterPostponeDelete(b, "2026-09-27", "2026-09-20", w.createdAt, listOf(old, a))
        assertEquals(SnoozeAfterDelete(changed = true, until = "2026-09-25"), after)
        val none = snoozeAfterPostponeDelete(b, "2026-09-27", "2026-09-20", w.createdAt, listOf(old))
        assertEquals(SnoozeAfterDelete(changed = true, until = null), none)
        val notCurrent = snoozeAfterPostponeDelete(a, "2026-09-27", "2026-09-20", w.createdAt, listOf(b))
        assertFalse(notCurrent.changed)
        assertEquals("2026-09-27", notCurrent.until)
        assertFalse(snoozeAfterPostponeDelete(b, null, "2026-09-20", null, listOf(a)).changed)
    }

    @Test
    fun a_postpone_on_the_watering_day_counts_only_when_recorded_after_the_watering() {
        val sameDayLater = entity("pp", "postpone", "2026-09-20", 1, createdAt = "2026-09-20T09:00:00.000000Z")
        assertTrue(postponeAfterWatering(sameDayLater, "2026-09-20", "2026-09-20T08:00:00.000000Z"))
        assertFalse(postponeAfterWatering(sameDayLater, "2026-09-20", "2026-09-20T10:00:00.000000Z"))
        assertFalse(postponeAfterWatering(sameDayLater, "2026-09-20", null))
        assertTrue(postponeAfterWatering(entity("pp", "postpone", "2026-09-21", 1), "2026-09-20", null))
        assertNull(postponeTarget(entity("x", "postpone", "2026-09-21", 0)))
        assertNull(postponeTarget(entity("x", "postpone", "bad", 1)))
    }

    private val base: PlantDto = plant("p1", "2026-09-20").copy(snoozedUntil = "2026-09-27")

    private fun ev(id: String, type: String, on: String, days: Int? = null): String {
        val extra = if (days == null) "" else ""","postpone_days":$days,"soil_moist":${days == 2}"""
        return """{"id":"$id","plant_id":"p1","user_id":"$USER","type":"$type","occurred_on":"$on",""" +
            """"note":null,"photo_id":null,"created_at":"${on}T08:00:00.000000Z"$extra}"""
    }

    private val events = listOf(
        ev("pp2", "postpone", "2026-09-25", 2),
        ev("pp1", "postpone", "2026-09-24", 1),
        ev("w1", "water", "2026-09-20"),
    )

    @Test
    fun offline_delete_of_the_current_postpone_is_queued_and_restores_the_earlier_snooze() = runBlocking<Unit> {
        var offline = false
        var serverPlant = base
        val deletes = mutableListOf<String>()
        openHarness { request ->
            val path = request.url.encodedPath
            when {
                request.method == HttpMethod.Delete -> {
                    if (offline) throw IOException("airplane mode")
                    deletes += path
                    serverPlant = base.copy(snoozedUntil = "2026-09-25", name = "server")
                    ok(plantJson(serverPlant))
                }
                path == "/api/plants" -> ok(plantsJson(listOf(serverPlant)))
                else -> ok("""{"events":[${events.joinToString(",")}],"nextCursor":null}""")
            }
        }.use { box ->
            box.repo.refresh()
            box.repo.journal.refresh("p1")
            offline = true
            assertIs<SaveOutcome.Queued>(box.repo.deleteCareEntry("p1", "pp2"))
            assertEquals("2026-09-25", box.repo.currentPlants().single().snoozedUntil)
            assertEquals(listOf("pp1", "w1"), box.repo.journal.observe("p1").first().map { it.id })
            assertEquals(MutationType.DELETE_EVENT, box.repo.pendingJournal().single().type)

            offline = false
            assertIs<ReplayResult.Converged>(box.repo.replayPending())
            assertEquals(listOf("/api/plants/p1/events/pp2"), deletes)
            assertEquals("server", box.repo.currentPlants().single().name)
            assertEquals("2026-09-25", box.repo.currentPlants().single().snoozedUntil)
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun deleting_an_older_postpone_keeps_the_snooze_and_the_server_answer_wins() = runBlocking<Unit> {
        openHarness { request ->
            when {
                request.method == HttpMethod.Delete -> ok(plantJson(base))
                request.url.encodedPath == "/api/plants" -> ok(plantsJson(listOf(base)))
                else -> ok("""{"events":[${events.joinToString(",")}],"nextCursor":null}""")
            }
        }.use { box ->
            box.repo.refresh()
            box.repo.journal.refresh("p1")
            assertIs<SaveOutcome.Saved>(box.repo.deleteCareEntry("p1", "pp1"))
            assertEquals("2026-09-27", box.repo.currentPlants().single().snoozedUntil)
            assertEquals(listOf("pp2", "w1"), box.repo.journal.observe("p1").first().map { it.id })
        }
    }
}
