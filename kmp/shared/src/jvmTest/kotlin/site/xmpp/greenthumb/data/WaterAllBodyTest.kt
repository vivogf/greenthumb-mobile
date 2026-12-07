package site.xmpp.greenthumb.data

import io.ktor.http.HttpMethod
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import site.xmpp.greenthumb.core.network.ApiError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * VAL-APP-001..003: water-all шлёт набор и дату телефона (`{"plant_ids":[...],"date":"YYYY-MM-DD"}`),
 * повтор строки очереди — сохранённые набор и дату нажатия, пустой набор — ни одного POST water-all.
 */
class WaterAllBodyTest {

    private class Server {
        var online = true
        val waterAllBodies = mutableListOf<String?>()
        val calls = mutableListOf<String>()
    }

    private fun openWith(server: Server, plants: () -> String, nowMillis: () -> Long = { SYNCED_AT }) =
        openHarness(nowMillis = nowMillis) { request ->
            server.calls += "${request.method.value} ${request.url.encodedPath}"
            when {
                request.method == HttpMethod.Get && request.url.encodedPath == "/api/plants" -> ok(plants())
                request.method == HttpMethod.Patch && request.url.encodedPath == "/api/plants/healthy" -> {
                    if (!server.online) throw IOException("airplane mode")
                    ok(plantJson(healthyPlant().copy(lastWateredDate = TODAY)))
                }
                request.url.encodedPath == "/api/plants/water-all" -> {
                    if (!server.online) throw IOException("airplane mode")
                    server.waterAllBodies += requestBody(request.body)
                    ok("""{"success":true,"count":2}""")
                }
                else -> error("unexpected ${request.method.value} ${request.url.encodedPath}")
            }
        }

    private fun parse(body: String?): JsonObject = Json.parseToJsonElement(requireNotNull(body)).jsonObject

    private fun JsonObject.ids(): Set<String> =
        getValue("plant_ids").jsonArray.map { it.jsonPrimitive.content }.toSet()

    private fun JsonObject.date(): String = getValue("date").jsonPrimitive.content

    @Test
    fun online_tap_sends_due_ids_and_phone_date() = runBlocking<Unit> {
        val server = Server()
        openWith(server, { plantsJson(listOf(overduePlant(), dueTodayPlant(), healthyPlant())) }).use { box ->
            box.repo.refresh()
            box.repo.waterAll()

            val body = parse(server.waterAllBodies.single())
            assertEquals(setOf("overdue", "due"), body.ids())
            assertEquals(TODAY, body.date())
        }
    }

    @Test
    fun replay_of_yesterdays_queue_row_sends_its_ids_and_date() = runBlocking<Unit> {
        val server = Server()
        val day = 24L * 60 * 60 * 1000
        var now = SYNCED_AT - day
        openWith(server, { plantsJson(listOf(overduePlant(), healthyPlant())) }, nowMillis = { now }).use { box ->
            box.repo.refresh()
            server.online = false
            assertFailsWith<ApiError.Network> { box.repo.waterAll() }
            assertEquals(MutationType.WATER_ALL, box.repo.pendingJournal().single().type)

            now = SYNCED_AT
            server.online = true
            assertIs<ReplayResult.Converged>(box.repo.replayPending())

            val body = parse(server.waterAllBodies.single())
            assertEquals(setOf("overdue"), body.ids())
            assertEquals("2026-09-24", body.date(), "the tap date, not the replay date")
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun nothing_due_sends_no_water_all_and_still_reads_back() = runBlocking<Unit> {
        val server = Server()
        openWith(server, { plantsJson(listOf(healthyPlant())) }).use { box ->
            box.repo.refresh()
            server.calls.clear()
            box.repo.waterAll()
            box.repo.awaitReadBack()

            assertEquals(0, server.calls.count { it.endsWith("/water-all") }, "water-all calls")
            assertEquals(listOf("GET /api/plants"), server.calls)
        }
    }

    /** VAL-APP-103 (а): пустой набор — без POST water-all, но очередь (офлайн-полив другого растения) досылается. */
    @Test
    fun nothing_due_still_drains_the_queue() = runBlocking<Unit> {
        val server = Server()
        openWith(server, { plantsJson(listOf(healthyPlant())) }).use { box ->
            box.repo.refresh()
            server.online = false
            assertFailsWith<ApiError.Network> { box.repo.water("healthy") }
            assertEquals(MutationType.WATER, box.repo.pendingJournal().single().type)

            server.online = true
            server.calls.clear()
            box.repo.waterAll()
            box.repo.awaitReadBack()

            assertEquals(0, server.calls.count { it.endsWith("/water-all") }, "water-all calls")
            assertTrue("PATCH /api/plants/healthy" in server.calls, "the queued watering reached the server: ${server.calls}")
            assertTrue(box.repo.pendingJournal().isEmpty(), "the queue is empty")
        }
    }
}
