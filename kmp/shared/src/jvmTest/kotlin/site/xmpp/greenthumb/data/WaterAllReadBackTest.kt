package site.xmpp.greenthumb.data

import io.ktor.http.HttpMethod
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * VAL-APP-004: the read-back after «Water all» runs without [PlantRepository]'s lock and without the spinner.
 *
 * The read-back `GET /api/plants` is held open by the test (it stands for a GET that answers after 10 s), so every
 * «before the GET answers» check is exact, not a race against real time. The first GET (the initial refresh) answers
 * at once.
 */
class WaterAllReadBackTest {

    private class Server {
        var gets = 0
        val slowGetStarted = CompletableDeferred<Unit>()
        val releaseSlowGet = CompletableDeferred<Unit>()
        var slowGetFails = false

        /** What the read-back GET answers: the server's plants after water-all. */
        var afterWaterAll: List<site.xmpp.greenthumb.core.network.PlantDto> = emptyList()
    }

    private fun open(server: Server, initial: List<site.xmpp.greenthumb.core.network.PlantDto>) =
        openHarness { request ->
            val path = request.url.encodedPath
            when {
                request.method == HttpMethod.Get && path == "/api/plants" -> {
                    if (++server.gets == 1) {
                        ok(plantsJson(initial))
                    } else {
                        server.slowGetStarted.complete(Unit)
                        server.releaseSlowGet.await()
                        if (server.slowGetFails) serverError() else ok(plantsJson(server.afterWaterAll))
                    }
                }
                path == "/api/plants/water-all" -> ok("""{"success":true,"count":1}""")
                request.method == HttpMethod.Patch && path == "/api/plants/healthy" ->
                    ok(plantJson(healthyPlant().copy(lastWateredDate = TODAY)))
                else -> error("unexpected ${request.method.value} $path")
            }
        }

    private fun List<site.xmpp.greenthumb.core.network.PlantDto>.byId() = associateBy { it.id }

    @Test
    fun water_all_returns_and_clears_in_flight_before_the_slow_get_answers() = runBlocking<Unit> {
        val server = Server()
        server.afterWaterAll = listOf(overduePlant().copy(lastWateredDate = "2026-09-20"), healthyPlant())
        open(server, listOf(overduePlant(), healthyPlant())).use { box ->
            box.repo.refresh()

            withTimeout(5_000) { box.repo.waterAll() }
            withTimeout(5_000) { server.slowGetStarted.await() }
            assertFalse(box.repo.waterAllInFlight.value, "spinner is off while the GET is still open")
            assertFalse(server.releaseSlowGet.isCompleted)

            server.releaseSlowGet.complete(Unit)
            withTimeout(5_000) { box.repo.awaitReadBack() }
            assertEquals("2026-09-20", box.repo.currentPlants().byId().getValue("overdue").lastWateredDate,
                "the server's dates from the read-back reach the database")
        }
    }

    /** VAL-APP-103 (b): fails if the read-back skips the `gateVersion` check and applies a stale answer. */
    @Test
    fun single_watering_during_the_slow_get_finishes_first_and_is_not_overwritten() = runBlocking<Unit> {
        val server = Server()
        // The read-back answer was taken before the single watering: «healthy» still has its old date there.
        server.afterWaterAll = listOf(
            overduePlant().copy(lastWateredDate = TODAY),
            dueTodayPlant().copy(lastWateredDate = TODAY),
            healthyPlant(),
        )
        open(server, listOf(overduePlant(), dueTodayPlant(), healthyPlant())).use { box ->
            box.repo.refresh()
            withTimeout(5_000) { box.repo.waterAll() }
            withTimeout(5_000) { server.slowGetStarted.await() }

            withTimeout(5_000) { box.repo.water("healthy") }
            assertFalse(server.releaseSlowGet.isCompleted, "the single watering finished before the GET answered")
            assertTrue(box.repo.pendingJournal().isEmpty(), "the single watering is confirmed")

            server.releaseSlowGet.complete(Unit)
            withTimeout(5_000) { box.repo.awaitReadBack() }
            assertEquals(TODAY, box.repo.currentPlants().byId().getValue("healthy").lastWateredDate,
                "the stale read-back does not overwrite the newer watering")
        }
    }

    @Test
    fun failed_slow_get_keeps_the_watering() = runBlocking<Unit> {
        val server = Server()
        server.slowGetFails = true
        open(server, listOf(overduePlant())).use { box ->
            box.repo.refresh()
            withTimeout(5_000) { box.repo.waterAll() }
            server.releaseSlowGet.complete(Unit)
            withTimeout(5_000) { box.repo.awaitReadBack() }
            assertEquals(TODAY, box.repo.currentPlants().single().lastWateredDate)
            assertTrue(box.repo.pendingJournal().isEmpty())
            assertFalse(box.repo.waterAllInFlight.value)
        }
    }
}
