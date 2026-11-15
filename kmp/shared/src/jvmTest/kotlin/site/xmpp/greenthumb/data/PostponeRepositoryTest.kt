package site.xmpp.greenthumb.data

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import site.xmpp.greenthumb.core.network.ApiError
import site.xmpp.greenthumb.core.network.PlantDto
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Перенос полива одного растения (POST /postpone): оптимистичный snoozed_until, очередь офлайн с той же
 * датой нажатия, откат при HTTP-отказе; массовый перенос шлёт mode snooze и без сети ничего не меняет.
 */
class PostponeRepositoryTest {

    private val due: PlantDto = dueTodayPlant()

    private class Server {
        var offline = false
        var status: HttpStatusCode = HttpStatusCode.OK
        val posts = mutableListOf<Pair<String, String?>>()
        var plants: List<PlantDto> = emptyList()
    }

    private fun postponeAnswer(plant: PlantDto, body: JsonObject): String {
        val on = body.getValue("on").toString().trim('"')
        val days = body.getValue("days").toString().toInt()
        val moist = body["soil_moist"]?.toString()
        val until = LocalDate.parse(on).plus(days, DateTimeUnit.DAY).toString()
        val serverPlant = plantJson(plant.copy(snoozedUntil = until))
        val event = """{"id":"pp1","plant_id":"${plant.id}","user_id":"$USER","type":"postpone","occurred_on":"$on",""" +
            """"note":null,"photo_id":null,"created_at":"${on}T09:00:00.000000Z","postpone_days":$days,"soil_moist":$moist}"""
        return """{"plant":$serverPlant,"event":$event}"""
    }

    private fun open(server: Server, now: () -> Long = { SYNCED_AT }) = openHarness(nowMillis = now) { request ->
        val path = request.url.encodedPath
        when {
            request.method == HttpMethod.Get && path == "/api/plants" -> ok(plantsJson(server.plants))
            request.method == HttpMethod.Get -> ok("""{"events":[],"nextCursor":null}""")
            server.offline -> throw IOException("airplane mode")
            else -> {
                val body = requestBody(request.body)
                server.posts += path to body
                when {
                    server.status != HttpStatusCode.OK ->
                        respond("""{"error":"no"}""", server.status, JSON_HEADERS)
                    path.endsWith("/postpone") ->
                        ok(postponeAnswer(server.plants.single { it.id == path.split('/')[3] }, Json.parseToJsonElement(body!!).jsonObject))
                    else -> ok("""{"success":true,"count":1}""")
                }
            }
        }
    }

    private suspend fun RepoHarness.local(): PlantDto = repo.currentPlants().single { it.id == "due" }

    @Test
    fun online_postpone_sends_days_soil_and_tap_date_and_takes_the_server_answer() = runBlocking<Unit> {
        val server = Server().apply { plants = listOf(due) }
        open(server).use { box ->
            box.repo.refresh()
            val saved = assertIs<SaveOutcome.Saved>(box.repo.postpone("due", 2, true))
            assertEquals("2026-09-27", saved.plant.snoozedUntil)
            val (path, body) = server.posts.single()
            assertEquals("/api/plants/due/postpone", path)
            assertEquals(Json.parseToJsonElement("""{"days":2,"soil_moist":true,"on":"$TODAY"}"""), Json.parseToJsonElement(body!!))
            assertEquals("2026-09-27", box.local().snoozedUntil)
            assertEquals("2026-09-18", box.local().lastWateredDate)
            assertTrue(box.repo.pendingJournal().isEmpty())
            val entry = box.repo.journal.observe("due").first().single()
            assertEquals("postpone", entry.type)
            assertEquals(2, entry.postponeDays)
            assertEquals(true, entry.soilMoist)
        }
    }

    @Test
    fun tomorrow_choice_sends_soil_false_and_one_day() = runBlocking<Unit> {
        val server = Server().apply { plants = listOf(due) }
        open(server).use { box ->
            box.repo.refresh()
            box.repo.postpone("due", 1, false)
            assertEquals(
                Json.parseToJsonElement("""{"days":1,"soil_moist":false,"on":"$TODAY"}"""),
                Json.parseToJsonElement(server.posts.single().second!!),
            )
            assertEquals("2026-09-26", box.local().snoozedUntil)
        }
    }

    @Test
    fun offline_postpone_is_queued_optimistic_and_replays_once_with_the_tap_date_next_day() = runBlocking<Unit> {
        val server = Server().apply { plants = listOf(due); offline = true }
        var now = SYNCED_AT
        open(server, now = { now }).use { box ->
            box.repo.refresh()
            val queued = assertIs<SaveOutcome.Queued>(box.repo.postpone("due", 2, true))
            assertEquals("due", queued.plantId)
            assertEquals("2026-09-27", box.local().snoozedUntil)
            val pending = box.repo.pendingJournal().single()
            assertEquals(MutationType.POSTPONE, pending.type)
            assertEquals(setOf("due"), unsavedPlantIds(box.repo.pendingJournal()))
            assertTrue(box.repo.journal.observe("due").first().isEmpty())

            now = SYNCED_AT + 24 * 3_600_000L
            server.offline = false
            server.plants = listOf(due.copy(snoozedUntil = "2026-09-27"))
            assertIs<ReplayResult.Converged>(box.repo.replayPending())
            assertEquals(1, server.posts.size)
            assertEquals(
                Json.parseToJsonElement("""{"days":2,"soil_moist":true,"on":"$TODAY"}"""),
                Json.parseToJsonElement(server.posts.single().second!!),
            )
            assertTrue(box.repo.pendingJournal().isEmpty())
            assertIs<ReplayResult.Idle>(box.repo.replayPending())
            assertEquals(1, server.posts.size)
            assertEquals("2026-09-27", box.local().snoozedUntil)
        }
    }

    @Test
    fun queued_postpone_survives_a_restart() = runBlocking<Unit> {
        val server = Server().apply { plants = listOf(due); offline = true }
        val box = open(server)
        box.repo.refresh()
        box.repo.postpone("due", 1, false)
        box.repo.close()
        box.client.close()
        val (client, repo) = reopenRepository(box.databases, handler = { request ->
            if (request.method == HttpMethod.Get) ok(plantsJson(listOf(due))) else throw IOException("still offline")
        })
        try {
            assertEquals(MutationType.POSTPONE, repo.pendingJournal().single().type)
            assertEquals("2026-09-26", repo.currentPlants().single().snoozedUntil)
        } finally {
            repo.close()
            client.close()
            box.close()
        }
    }

    @Test
    fun http_refusals_roll_back_and_throw() = runBlocking<Unit> {
        for (status in listOf(HttpStatusCode.BadRequest, HttpStatusCode.NotFound, HttpStatusCode.InternalServerError)) {
            val server = Server().apply { plants = listOf(due); this.status = status }
            open(server).use { box ->
                box.repo.refresh()
                val error = assertFailsWith<ApiError> { box.repo.postpone("due", 2, true) }
                assertTrue(error is ApiError.Client || error is ApiError.Server, "$status -> $error")
                assertNull(box.local().snoozedUntil, "$status")
                assertTrue(box.repo.pendingJournal().isEmpty(), "$status")
                assertEquals(1, server.posts.size)
            }
        }
    }

    @Test
    fun watering_forward_clears_snooze_locally() {
        assertEquals(null, snoozeAfterWatering("2026-09-18", TODAY, "2026-09-27"))
        assertEquals("2026-09-27", snoozeAfterWatering(TODAY, TODAY, "2026-09-27"))
        assertEquals("2026-09-27", snoozeAfterWatering(TODAY, "2026-09-20", "2026-09-27"))
    }

    @Test
    fun postpone_all_sends_mode_snooze_and_refreshes() = runBlocking<Unit> {
        val server = Server().apply { plants = listOf(due) }
        open(server).use { box ->
            box.repo.refresh()
            server.plants = listOf(due.copy(snoozedUntil = "2026-09-26"))
            box.repo.postponeAll()
            val (path, body) = server.posts.single()
            assertEquals("/api/plants/postpone-all", path)
            assertEquals(Json.parseToJsonElement("""{"mode":"snooze"}"""), Json.parseToJsonElement(body!!))
            assertEquals("2026-09-26", box.local().snoozedUntil)
        }
    }

    @Test
    fun postpone_all_failure_changes_nothing_and_queues_nothing() = runBlocking<Unit> {
        val server = Server().apply { plants = listOf(due) }
        open(server).use { box ->
            box.repo.refresh()
            server.offline = true
            assertFailsWith<ApiError.Network> { box.repo.postponeAll() }
            server.offline = false
            server.status = HttpStatusCode.InternalServerError
            assertFailsWith<ApiError.Server> { box.repo.postponeAll() }
            assertNull(box.local().snoozedUntil)
            assertEquals("2026-09-18", box.local().lastWateredDate)
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun water_all_skips_a_snoozed_plant() = runBlocking<Unit> {
        val snoozed = overduePlant().copy(snoozedUntil = "2026-09-26")
        val server = Server().apply { plants = listOf(due, snoozed); offline = true }
        open(server).use { box ->
            box.repo.refresh()
            assertFailsWith<ApiError.Network> { box.repo.waterAll() }
            val byId = box.repo.currentPlants().associateBy { it.id }
            assertEquals(TODAY, byId.getValue("due").lastWateredDate)
            assertEquals("2026-09-01", byId.getValue("overdue").lastWateredDate)
            assertEquals("2026-09-26", byId.getValue("overdue").snoozedUntil)
        }
    }
    @Test
    fun offline_water_and_postpone_end_the_same_way() = runBlocking<Unit> {
        val server = Server().apply { plants = listOf(due, overduePlant()); offline = true }
        open(server).use { box ->
            box.repo.refresh()
            val water = box.repo.updateOrQueue(
                "overdue",
                site.xmpp.greenthumb.core.network.PatchPlantDto(lastWateredDate = site.xmpp.greenthumb.core.network.Patch.Value(TODAY)),
            )
            val postpone = box.repo.postpone("due", 2, true)
            assertIs<SaveOutcome.Queued>(water)
            assertIs<SaveOutcome.Queued>(postpone)
            assertEquals(setOf("overdue", "due"), unsavedPlantIds(box.repo.pendingJournal()))
            assertEquals(listOf(MutationType.UPDATE, MutationType.POSTPONE), box.repo.pendingJournal().map { it.type })
            server.offline = false
            server.plants = listOf(due.copy(snoozedUntil = "2026-09-27"), overduePlant().copy(lastWateredDate = TODAY))
            assertIs<ReplayResult.Converged>(box.repo.replayPending())
            assertEquals(1, server.posts.count { it.first.endsWith("/postpone") })
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun unauthorized_postpone_rolls_back_and_is_not_a_success() = runBlocking<Unit> {
        val server = Server().apply { plants = listOf(due); status = HttpStatusCode.Unauthorized }
        open(server).use { box ->
            box.repo.refresh()
            val error = assertFailsWith<ApiError> { box.repo.postpone("due", 1, false) }
            assertIs<ApiError.Unauthorized>(error)
            assertNull(box.local().snoozedUntil)
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }
}
