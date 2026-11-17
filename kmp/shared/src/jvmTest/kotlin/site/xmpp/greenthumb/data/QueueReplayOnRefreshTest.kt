package site.xmpp.greenthumb.data

import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import site.xmpp.greenthumb.core.network.ApiError
import site.xmpp.greenthumb.core.network.PlantDto
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * VAL-CROSS-015: запись, отвалившаяся по таймауту, пока флаг сети «онлайн» (зависает только наш сервер),
 * уходит при pull-to-refresh ([PlantRepository.replayThenRefresh]) и при возврате в приложение
 * ([dashboardRefreshCoordinator] + [RefreshCoordinator.attachForeground]) — ровно один раз, до GET.
 *
 * Сервер-двойник ведёт журнал как настоящий: `water` пишется только при движении даты вперёд
 * (`inferCareEvents`), water-all поливает только должные растения, postpone пишет запись на каждый запрос.
 * Таймаут — [HttpRequestTimeoutException], тот же тип, что бросает HttpTimeout клиента
 * (механизм — `TimeoutMechanismTest`).
 */
class QueueReplayOnRefreshTest {

    private enum class Stall {
        /** Сервер отвечает. */
        None,

        /** Запрос записи не дошёл до сервера, клиент получил таймаут; GET отвечает. */
        Lost,

        /** Сервер применил запись, ответ потерян — клиент получил таймаут; GET отвечает. */
        ReplyLost,

        /** Сервер стоит целиком: таймаут и у записей, и у GET. */
        Down,
    }

    private class Server(initial: List<PlantDto>) {
        @Volatile var stall = Stall.None
        @Volatile var plants: List<PlantDto> = initial

        /** GET /api/plants отвечает 500 (запись при этом ведёт себя по [stall]). */
        @Volatile var readsFail = false

        /** Пока не null, PATCH этого растения ждёт его (запись «в полёте» держит замок репозитория). */
        @Volatile var holdPatchOf: Pair<String, CompletableDeferred<Unit>>? = null
        val patchStarted = CompletableDeferred<Unit>()

        /** Каждый запрос записи, дошедший до «сети» клиента: «METHOD path». */
        val attempts = CopyOnWriteArrayList<String>()

        /** Порядок «записи и GET» — для проверки «журнал раньше GET». */
        val order = CopyOnWriteArrayList<String>()

        /** Журнал сервера: (plantId, type). */
        val events = CopyOnWriteArrayList<Pair<String, String>>()

        fun eventsOf(plantId: String, type: String): Int = events.count { it == plantId to type }

        private fun isDue(p: PlantDto): Boolean =
            LocalDate.parse(p.lastWateredDate).plus(p.waterFrequencyDays, DateTimeUnit.DAY) <= LocalDate.parse(TODAY)

        val handler: MockRequestHandler = { request ->
            val path = request.url.encodedPath
            val method = request.method
            fun timeout(): Nothing = throw HttpRequestTimeoutException(request.url.toString(), 10_000L)
            when {
                method == HttpMethod.Get && path == "/api/plants" -> {
                    if (stall == Stall.Down) timeout()
                    if (readsFail) {
                        order += "GET!500"
                        respondError(HttpStatusCode.InternalServerError)
                    } else {
                        order += "GET"
                        ok(plantsJson(plants))
                    }
                }
                method == HttpMethod.Get -> ok("""{"events":[],"nextCursor":null}""")
                else -> {
                    attempts += "${method.value} $path"
                    if (stall == Stall.Lost || stall == Stall.Down) timeout()
                    val body = requestBody(request.body)
                    val answer = when {
                        method == HttpMethod.Patch -> {
                            val id = path.substringAfterLast('/')
                            holdPatchOf?.let { (held, gate) ->
                                if (held == id) {
                                    patchStarted.complete(Unit)
                                    gate.await()
                                }
                            }
                            val date = Json.parseToJsonElement(body!!).jsonObject.getValue("last_watered_date").jsonPrimitive.content
                            val old = plants.single { it.id == id }
                            if (date > old.lastWateredDate) events += id to "water"
                            val updated = old.copy(lastWateredDate = maxOf(date, old.lastWateredDate))
                            plants = plants.map { if (it.id == id) updated else it }
                            plantJson(updated)
                        }
                        path == "/api/plants/water-all" -> {
                            val due = plants.filter(::isDue)
                            due.forEach { events += it.id to "water" }
                            plants = plants.map { if (isDue(it)) it.copy(lastWateredDate = TODAY) else it }
                            """{"success":true,"count":${due.size}}"""
                        }
                        path.endsWith("/postpone") -> {
                            val id = path.split('/')[3]
                            val input = Json.parseToJsonElement(body!!).jsonObject
                            val on = input.getValue("on").jsonPrimitive.content
                            val days = input.getValue("days").jsonPrimitive.content.toInt()
                            val until = LocalDate.parse(on).plus(days, DateTimeUnit.DAY).toString()
                            events += id to "postpone"
                            val updated = plants.single { it.id == id }.copy(snoozedUntil = until)
                            plants = plants.map { if (it.id == id) updated else it }
                            val event = """{"id":"pp${events.size}","plant_id":"$id","user_id":"$USER","type":"postpone",""" +
                                """"occurred_on":"$on","note":null,"photo_id":null,"created_at":"${on}T09:00:00.000000Z",""" +
                                """"postpone_days":$days,"soil_moist":null}"""
                            """{"plant":${plantJson(updated)},"event":$event}"""
                        }
                        else -> error("unexpected ${method.value} $path")
                    }
                    order += "${method.value} $path"
                    if (stall == Stall.ReplyLost) timeout()
                    ok(answer)
                }
            }
        }
    }

    private fun open(server: Server, now: () -> Long = { SYNCED_AT }): RepoHarness =
        openHarness(nowMillis = now, handler = server.handler)

    private suspend fun RepoHarness.local(id: String): PlantDto = repo.currentPlants().single { it.id == id }

    /**
     * Возврат в приложение тем же путём, что у дашборда: поток «на переднем плане» `true → false → true`
     * в подписке [RefreshCoordinator.attachForeground] координатора [dashboardRefreshCoordinator].
     */
    private suspend fun returnToApp(box: RepoHarness, now: () -> Long): RefreshOutcome = coroutineScope {
        val resumed = MutableStateFlow(true)
        val outcome = CompletableDeferred<RefreshOutcome>()
        val job = dashboardRefreshCoordinator(box.repo, now).attachForeground(this, resumed) { outcome.complete(it) }
        yield()
        resumed.value = false
        yield()
        resumed.value = true
        val result = withTimeout(10_000) { outcome.await() }
        job.cancel()
        result
    }

    @Test
    fun timed_out_water_is_sent_once_by_pull_to_refresh_while_online() = runBlocking<Unit> {
        val server = Server(listOf(overduePlant()))
        open(server).use { box ->
            box.repo.refresh()
            server.stall = Stall.Lost
            assertFailsWith<ApiError.Timeout> { box.repo.water("overdue") }
            assertEquals(MutationType.WATER, box.repo.pendingJournal().single().type)
            assertEquals(TODAY, box.local("overdue").lastWateredDate)

            server.stall = Stall.None
            server.order.clear()
            box.repo.replayThenRefresh()

            assertEquals(listOf("PATCH /api/plants/overdue", "PATCH /api/plants/overdue"), server.attempts)
            assertEquals(listOf("PATCH /api/plants/overdue", "GET"), server.order, "the queue goes before the GET")
            assertTrue(box.repo.pendingJournal().isEmpty())
            assertEquals(1, server.eventsOf("overdue", "water"))
            assertEquals(TODAY, box.local("overdue").lastWateredDate)
        }
    }

    @Test
    fun water_that_reached_the_server_before_the_timeout_writes_one_event_after_the_replay() = runBlocking<Unit> {
        val server = Server(listOf(overduePlant()))
        open(server).use { box ->
            box.repo.refresh()
            server.stall = Stall.ReplyLost
            assertFailsWith<ApiError.Timeout> { box.repo.water("overdue") }
            assertEquals(1, server.eventsOf("overdue", "water"))

            server.stall = Stall.None
            box.repo.replayThenRefresh()

            assertEquals(2, server.attempts.size)
            assertEquals(1, server.eventsOf("overdue", "water"), "same date again is not a new watering")
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun timed_out_water_is_sent_once_on_return_to_the_app_after_the_fresh_window() = runBlocking<Unit> {
        var now = SYNCED_AT
        val server = Server(listOf(overduePlant()))
        open(server, now = { now }).use { box ->
            box.repo.refresh()
            server.stall = Stall.Lost
            assertFailsWith<ApiError.Timeout> { box.repo.water("overdue") }

            server.stall = Stall.None
            now = SYNCED_AT + 5 * 60_000L
            server.order.clear()
            assertIs<RefreshOutcome.Refreshed>(returnToApp(box) { now })

            assertEquals(listOf("PATCH /api/plants/overdue", "GET"), server.order)
            assertTrue(box.repo.pendingJournal().isEmpty())
            assertEquals(1, server.eventsOf("overdue", "water"))
        }
    }

    @Test
    fun timed_out_water_is_sent_on_return_to_the_app_even_inside_the_fresh_window() = runBlocking<Unit> {
        var now = SYNCED_AT
        val server = Server(listOf(overduePlant()))
        open(server, now = { now }).use { box ->
            box.repo.refresh()
            server.stall = Stall.Lost
            assertFailsWith<ApiError.Timeout> { box.repo.water("overdue") }

            server.stall = Stall.None
            // 20 s after the last sync: the data counts as fresh, but the queue is not on the server yet.
            now = SYNCED_AT + 20_000L
            server.order.clear()
            assertIs<RefreshOutcome.Refreshed>(returnToApp(box) { now })

            assertEquals(listOf("PATCH /api/plants/overdue", "GET"), server.order)
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun return_inside_the_fresh_window_with_an_empty_queue_stays_off_the_network() = runBlocking<Unit> {
        var now = SYNCED_AT
        val server = Server(listOf(overduePlant()))
        open(server, now = { now }).use { box ->
            box.repo.refresh()
            now = SYNCED_AT + 20_000L
            server.order.clear()
            assertIs<RefreshOutcome.SkippedFresh>(returnToApp(box) { now })
            assertTrue(server.order.isEmpty())
        }
    }

    @Test
    fun server_still_down_keeps_the_row_and_a_later_refresh_sends_it_once() = runBlocking<Unit> {
        var now = SYNCED_AT
        val server = Server(listOf(overduePlant()))
        open(server, now = { now }).use { box ->
            box.repo.refresh()
            server.stall = Stall.Down
            assertFailsWith<ApiError.Timeout> { box.repo.water("overdue") }

            // Pull-to-refresh while the server still stalls: the refresh fails, the row and the local watering stay.
            val failed = assertFailsWith<ApiError.Timeout> { box.repo.replayThenRefresh() }
            assertTrue(isHeldForReplay(failed))
            // Return to the app while it still stalls: the coordinator reports a failure, nothing is lost.
            now = SYNCED_AT + 5 * 60_000L
            val outcome = assertIs<RefreshOutcome.Failed>(returnToApp(box) { now })
            assertIs<ApiError.Timeout>(outcome.cause)
            assertEquals(MutationType.WATER, box.repo.pendingJournal().single().type)
            assertEquals(TODAY, box.local("overdue").lastWateredDate)
            assertEquals(setOf("overdue"), unsavedPlantIds(box.repo.pendingJournal()))
            assertEquals(0, server.eventsOf("overdue", "water"))

            server.stall = Stall.None
            server.attempts.clear()
            box.repo.replayThenRefresh()

            assertEquals(listOf("PATCH /api/plants/overdue"), server.attempts)
            assertEquals(1, server.eventsOf("overdue", "water"))
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun held_water_all_is_replayed_once_by_pull_to_refresh() = runBlocking<Unit> {
        val server = Server(listOf(overduePlant(), dueTodayPlant(), healthyPlant()))
        open(server).use { box ->
            box.repo.refresh()
            server.stall = Stall.Lost
            assertFailsWith<ApiError.Timeout> { box.repo.waterAll() }
            assertEquals(MutationType.WATER_ALL, box.repo.pendingJournal().single().type)

            server.stall = Stall.None
            server.order.clear()
            box.repo.replayThenRefresh()

            assertEquals(listOf("POST /api/plants/water-all", "GET"), server.order)
            assertEquals(1, server.eventsOf("overdue", "water"))
            assertEquals(1, server.eventsOf("due", "water"))
            assertEquals(0, server.eventsOf("healthy", "water"))
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun held_water_all_that_reached_the_server_is_replayed_once_on_return_without_new_events() = runBlocking<Unit> {
        var now = SYNCED_AT
        val server = Server(listOf(overduePlant(), dueTodayPlant(), healthyPlant()))
        open(server, now = { now }).use { box ->
            box.repo.refresh()
            server.stall = Stall.ReplyLost
            assertFailsWith<ApiError.Timeout> { box.repo.waterAll() }

            server.stall = Stall.None
            now = SYNCED_AT + 5 * 60_000L
            assertIs<RefreshOutcome.Refreshed>(returnToApp(box) { now })

            assertEquals(2, server.attempts.count { it == "POST /api/plants/water-all" })
            assertEquals(1, server.eventsOf("overdue", "water"))
            assertEquals(1, server.eventsOf("due", "water"))
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun held_postpone_is_replayed_once_by_pull_to_refresh() = runBlocking<Unit> {
        val server = Server(listOf(dueTodayPlant()))
        open(server).use { box ->
            box.repo.refresh()
            server.stall = Stall.Lost
            assertIs<SaveOutcome.Queued>(box.repo.postpone("due", 2, null))
            assertEquals(MutationType.POSTPONE, box.repo.pendingJournal().single().type)

            server.stall = Stall.None
            server.order.clear()
            box.repo.replayThenRefresh()

            assertEquals(listOf("POST /api/plants/due/postpone", "GET"), server.order)
            assertEquals(1, server.eventsOf("due", "postpone"))
            assertEquals("2026-09-27", box.local("due").snoozedUntil)
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun held_postpone_is_replayed_once_on_return_to_the_app() = runBlocking<Unit> {
        var now = SYNCED_AT
        val server = Server(listOf(dueTodayPlant()))
        open(server, now = { now }).use { box ->
            box.repo.refresh()
            server.stall = Stall.Lost
            assertIs<SaveOutcome.Queued>(box.repo.postpone("due", 1, null))

            server.stall = Stall.None
            now = SYNCED_AT + 30_000L
            assertIs<RefreshOutcome.Refreshed>(returnToApp(box) { now })

            assertEquals(1, server.eventsOf("due", "postpone"))
            assertEquals(2, server.attempts.size)
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun refresh_during_a_write_in_flight_waits_and_sends_nothing_twice() = runBlocking<Unit> {
        val server = Server(listOf(overduePlant(), dueTodayPlant()))
        open(server).use { box ->
            box.repo.refresh()
            server.stall = Stall.ReplyLost
            assertFailsWith<ApiError.Timeout> { box.repo.water("overdue") }
            server.stall = Stall.None

            val release = CompletableDeferred<Unit>()
            server.holdPatchOf = "due" to release
            val write = async(Dispatchers.IO) { box.repo.water("due") }
            withTimeout(10_000) { server.patchStarted.await() }
            // The write drained the held row first and now holds the repository gate.
            val refresh = async(Dispatchers.IO) { box.repo.replayThenRefresh() }
            delay(300)
            assertEquals(2, server.attempts.count { it == "PATCH /api/plants/overdue" })
            assertTrue(refresh.isActive, "the refresh waits for the write in flight")

            release.complete(Unit)
            withTimeout(10_000) { write.await() }
            withTimeout(10_000) { refresh.await() }

            assertEquals(2, server.attempts.count { it == "PATCH /api/plants/overdue" })
            assertEquals(1, server.attempts.count { it == "PATCH /api/plants/due" })
            assertEquals(1, server.eventsOf("overdue", "water"))
            assertEquals(1, server.eventsOf("due", "water"))
            assertTrue(box.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun held_row_does_not_block_the_server_data_on_pull_to_refresh() = runBlocking<Unit> {
        val server = Server(listOf(overduePlant()))
        open(server).use { box ->
            box.repo.refresh()
            server.stall = Stall.Lost
            assertFailsWith<ApiError.Timeout> { box.repo.water("overdue") }
            // Записи всё ещё зависают, GET отвечает; на сервере появилось растение с другого устройства.
            server.plants = server.plants + healthyPlant()

            assertFailsWith<ApiError.Timeout> { box.repo.replayThenRefresh() }

            assertEquals(setOf("overdue", "healthy"), box.repo.currentPlants().map { it.id }.toSet())
            assertEquals(MutationType.WATER, box.repo.pendingJournal().single().type)
            assertEquals(TODAY, box.local("overdue").lastWateredDate, "the queued watering stays on the phone")
            assertEquals(2, server.attempts.size)
        }
    }

    @Test
    fun held_row_does_not_block_the_server_data_on_return_to_the_app() = runBlocking<Unit> {
        var now = SYNCED_AT
        val server = Server(listOf(overduePlant()))
        open(server, now = { now }).use { box ->
            box.repo.refresh()
            server.stall = Stall.Lost
            assertFailsWith<ApiError.Timeout> { box.repo.water("overdue") }
            server.plants = server.plants + healthyPlant()

            now = SYNCED_AT + 5 * 60_000L
            val outcome = assertIs<RefreshOutcome.Failed>(returnToApp(box) { now })
            assertIs<ApiError.Timeout>(outcome.cause)

            assertEquals(setOf("overdue", "healthy"), box.repo.currentPlants().map { it.id }.toSet())
            assertEquals(MutationType.WATER, box.repo.pendingJournal().single().type)
        }
    }

    @Test
    fun app_start_with_a_held_row_sends_it_once_then_reads_the_server() = runBlocking<Unit> {
        var now = SYNCED_AT
        val server = Server(listOf(overduePlant()))
        open(server, now = { now }).use { box ->
            box.repo.refresh()
            server.stall = Stall.Lost
            assertFailsWith<ApiError.Timeout> { box.repo.water("overdue") }
            server.attempts.clear()
            server.order.clear()

            // Порядок дашборда при первом показе: replayPending, затем координатор.
            now = SYNCED_AT + 5 * 60_000L
            assertIs<ReplayResult.Held>(box.repo.replayPending())
            assertIs<RefreshOutcome.Refreshed>(dashboardRefreshCoordinator(box.repo, { now }).onFirstShow())

            assertEquals(listOf("PATCH /api/plants/overdue"), server.attempts, "one send at start, not two")
            assertEquals(listOf("GET"), server.order)
            assertEquals(MutationType.WATER, box.repo.pendingJournal().single().type)
        }
    }

    @Test
    fun network_restore_with_a_held_row_sends_it_once_then_reads_the_server() = runBlocking<Unit> {
        var now = SYNCED_AT
        val server = Server(listOf(overduePlant()))
        open(server, now = { now }).use { box ->
            box.repo.refresh()
            server.stall = Stall.Lost
            assertFailsWith<ApiError.Timeout> { box.repo.water("overdue") }
            server.attempts.clear()
            server.order.clear()

            // LaunchedEffect(online) досылает журнал, координатор на восстановление сети только читает.
            now = SYNCED_AT + 5 * 60_000L
            assertIs<ReplayResult.Held>(box.repo.replayPending())
            assertIs<RefreshOutcome.Refreshed>(dashboardRefreshCoordinator(box.repo, { now }).onNetworkRestored())

            assertEquals(listOf("PATCH /api/plants/overdue"), server.attempts)
            assertEquals(listOf("GET"), server.order)
        }
    }

    @Test
    fun held_row_with_a_failing_read_reports_the_write_timeout_and_leaves_shared_errors_clean() = runBlocking<Unit> {
        val before = ApiError.Timeout.suppressed.size
        val server = Server(listOf(overduePlant()))
        open(server).use { box ->
            box.repo.refresh()
            server.stall = Stall.Lost
            assertFailsWith<ApiError.Timeout> { box.repo.water("overdue") }
            server.readsFail = true

            repeat(2) { assertFailsWith<ApiError.Timeout> { box.repo.replayThenRefresh() } }

            assertEquals(2, server.order.count { it == "GET!500" }, "the GET still runs after the held write")
            assertEquals(before, ApiError.Timeout.suppressed.size, "ApiError.Timeout is shared app-wide")
            assertEquals(MutationType.WATER, box.repo.pendingJournal().single().type)
            assertEquals(TODAY, box.local("overdue").lastWateredDate)
        }
    }
}
