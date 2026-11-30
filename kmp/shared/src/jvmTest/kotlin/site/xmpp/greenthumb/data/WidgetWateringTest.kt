package site.xmpp.greenthumb.data

import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import site.xmpp.greenthumb.core.network.AccountSession
import site.xmpp.greenthumb.core.network.UserDto
import site.xmpp.greenthumb.core.storage.SessionState
import site.xmpp.greenthumb.season.TzLatitudes

/**
 * Кнопка «Полил» виджета (VAL-WIDGET-002..006): поливает через [PlantRepository.water] только для аккаунта, для
 * которого нарисована, только растения к поливу, один раз на двойной тап, по правилам офлайна и отката приложения.
 */
class WidgetWateringTest {

    private fun user(id: String = USER) = UserDto(id = id, seasonMode = "off", createdAt = "2026-01-01T00:00:00.000Z")

    private val emptyJournal = """{"events":[],"nextCursor":null}"""

    private class Server {
        val patches = mutableListOf<String>()
        val journalReads = mutableListOf<String>()
    }

    private fun handler(server: Server, plants: List<site.xmpp.greenthumb.core.network.PlantDto>, patch: MockRequestHandler): MockRequestHandler = { request ->
        when {
            request.method == HttpMethod.Get && request.url.encodedPath == "/api/plants" -> ok(plantsJson(plants))
            request.method == HttpMethod.Get && request.url.encodedPath.endsWith("/events") -> {
                server.journalReads += request.url.encodedPath
                ok(emptyJournal)
            }
            request.method == HttpMethod.Patch -> {
                server.patches += "${request.url.encodedPath} ${requestBody(request.body)}"
                patch(this, request)
            }
            else -> respond("{}", HttpStatusCode.NotFound, JSON_HEADERS)
        }
    }

    private fun watering(
        harness: RepoHarness,
        state: () -> SessionState,
        startups: MutableList<Unit> = mutableListOf(),
    ) = WidgetWatering(
        startSession = { startups += Unit; state() },
        repositoryOf = { id -> if (id == USER) harness.repo else null },
        latitudes = { TzLatitudes.Empty },
        clocks = PlantClocks(nowMillis = { SYNCED_AT }, zone = TEST_ZONE),
    )

    private val wateredOverdue = overduePlant().copy(lastWateredDate = TODAY)

    @Test
    fun signedIn_dueTap_sendsOnePatchWithToday_andRefreshesTheJournal() = runBlocking<Unit> {
        val server = Server()
        openHarness(handler = handler(server, listOf(overduePlant())) { ok(plantJson(wateredOverdue)) }).use { h ->
            h.repo.refresh()
            val startups = mutableListOf<Unit>()
            val result = watering(h, { SessionState.SignedIn(user()) }, startups).water(USER, "overdue")

            assertEquals(WidgetWaterResult.Watered, result)
            assertEquals(1, startups.size, "старт сессии идёт до запроса (холодный процесс)")
            assertEquals(listOf("""/api/plants/overdue {"last_watered_date":"$TODAY"}"""), server.patches)
            assertEquals(TODAY, h.repo.currentPlants().single().lastWateredDate)
            assertTrue(h.repo.pendingJournal().isEmpty())
            assertEquals(listOf("/api/plants/overdue/events"), server.journalReads)
        }
    }

    @Test
    fun doubleTap_concurrent_sendsOneRequest() = runBlocking<Unit> {
        val server = Server()
        val release = CompletableDeferred<Unit>()
        val inside = CompletableDeferred<Unit>()
        openHarness(handler = handler(server, listOf(overduePlant())) {
            inside.complete(Unit)
            release.await()
            ok(plantJson(wateredOverdue))
        }).use { h ->
            h.repo.refresh()
            val widget = watering(h, { SessionState.SignedIn(user()) })
            val first = async(Dispatchers.Default) { widget.water(USER, "overdue") }
            withTimeout(5_000) { inside.await() }
            val second = widget.water(USER, "overdue")
            release.complete(Unit)

            assertEquals(WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.InProgress), second)
            assertEquals(WidgetWaterResult.Watered, withTimeout(5_000) { first.await() })
            assertEquals(1, server.patches.size)
        }
    }

    @Test
    fun secondTap_afterTheFirstFinished_isNotDue_andSendsNothing() = runBlocking<Unit> {
        val server = Server()
        openHarness(handler = handler(server, listOf(overduePlant())) { ok(plantJson(wateredOverdue)) }).use { h ->
            h.repo.refresh()
            val widget = watering(h, { SessionState.SignedIn(user()) })
            assertEquals(WidgetWaterResult.Watered, widget.water(USER, "overdue"))
            assertEquals(WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.NotDue), widget.water(USER, "overdue"))
            assertEquals(1, server.patches.size)
        }
    }

    @Test
    fun offline_keepsTheLocalWatering_andTheJournalRow() = runBlocking<Unit> {
        val server = Server()
        openHarness(handler = handler(server, listOf(overduePlant())) { throw IOException("airplane mode") }).use { h ->
            h.repo.refresh()
            val result = watering(h, { SessionState.SignedIn(user()) }).water(USER, "overdue")

            assertEquals(WidgetWaterResult.Queued, result)
            assertEquals(TODAY, h.repo.currentPlants().single().lastWateredDate)
            val pending = h.repo.pendingJournal().single()
            assertEquals(MutationType.WATER, pending.type)
            assertEquals("overdue", pending.plantId)
            assertTrue(pending.payload.contains(TODAY))
        }
    }

    @Test
    fun coldOfflineStart_offlineSession_stillQueues() = runBlocking<Unit> {
        val server = Server()
        openHarness(handler = handler(server, listOf(overduePlant())) { throw IOException("no network") }).use { h ->
            h.repo.refresh()
            val result = watering(h, { SessionState.Offline(user()) }).water(USER, "overdue")

            assertEquals(WidgetWaterResult.Queued, result)
            assertEquals(1, h.repo.pendingJournal().size)
        }
    }

    @Test
    fun refused_404_rollsBack_andDropsThePendingRow() = runBlocking<Unit> {
        val server = Server()
        openHarness(handler = handler(server, listOf(overduePlant())) {
            respond("""{"error":"Plant not found"}""", HttpStatusCode.NotFound, JSON_HEADERS)
        }).use { h ->
            h.repo.refresh()
            val result = watering(h, { SessionState.SignedIn(user()) }).water(USER, "overdue")

            assertEquals(WidgetWaterResult.Refused, result)
            assertEquals(overduePlant().lastWateredDate, h.repo.currentPlants().single().lastWateredDate)
            assertTrue(h.repo.pendingJournal().isEmpty())
            assertEquals(1, server.patches.size)
        }
    }

    @Test
    fun sessionChangedDuringTheRequest_keepsTheJournalRow_andReportsQueued() = runBlocking<Unit> {
        val server = Server()
        val session = AccountSession()
        openHarness(session = session, handler = handler(server, listOf(overduePlant())) {
            session.advance()
            ok(plantJson(wateredOverdue))
        }).use { h ->
            h.repo.refresh()
            val result = watering(h, { SessionState.SignedIn(user()) }).water(USER, "overdue")

            assertEquals(WidgetWaterResult.Queued, result)
            assertEquals(1, h.repo.pendingJournal().size, "строка журнала остаётся до replay")
            assertEquals(1, server.patches.size)
        }
    }

    @Test
    fun signedOut_sendsNothing() = runBlocking<Unit> {
        val server = Server()
        openHarness(handler = handler(server, listOf(overduePlant())) { ok(plantJson(wateredOverdue)) }).use { h ->
            h.repo.refresh()
            for (state in listOf(SessionState.SignedOut, SessionState.RetryNeeded, SessionState.KeyNotFound)) {
                val result = watering(h, { state }).water(USER, "overdue")
                assertEquals(WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.NoSession), result)
            }
            assertTrue(server.patches.isEmpty())
            assertEquals(overduePlant().lastWateredDate, h.repo.currentPlants().single().lastWateredDate)
        }
    }

    @Test
    fun staleButtonOfAnotherAccount_watersNothing() = runBlocking<Unit> {
        val server = Server()
        openHarness(handler = handler(server, listOf(overduePlant())) { ok(plantJson(wateredOverdue)) }).use { h ->
            h.repo.refresh()
            // Кнопка нарисована для аккаунта 24, а сессия теперь у аккаунта 25.
            val asB = watering(h, { SessionState.SignedIn(user("25")) })
            assertEquals(WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.OtherAccount), asB.water(USER, "overdue"))
            val offlineB = watering(h, { SessionState.Offline(user("25")) })
            assertEquals(WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.OtherAccount), offlineB.water(USER, "overdue"))
            assertTrue(server.patches.isEmpty())
            assertTrue(h.repo.pendingJournal().isEmpty())
        }
    }

    @Test
    fun accountWithoutDatabase_orUnknownPlant_orHealthyPlant_sendsNothing() = runBlocking<Unit> {
        val server = Server()
        openHarness(handler = handler(server, listOf(overduePlant(), healthyPlant())) { ok(plantJson(wateredOverdue)) }).use { h ->
            h.repo.refresh()
            val noDb = WidgetWatering(
                startSession = { SessionState.SignedIn(user("25")) },
                repositoryOf = { null },
                latitudes = { TzLatitudes.Empty },
                clocks = PlantClocks(nowMillis = { SYNCED_AT }, zone = TEST_ZONE),
            )
            assertEquals(WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.NoDatabase), noDb.water("25", "overdue"))
            val widget = watering(h, { SessionState.SignedIn(user()) })
            assertEquals(WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.UnknownPlant), widget.water(USER, "gone"))
            assertEquals(WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.NotDue), widget.water(USER, "healthy"))
            assertTrue(server.patches.isEmpty())
        }
    }

    @Test
    fun snoozedPlant_isNotDue_andSendsNothing() = runBlocking<Unit> {
        val server = Server()
        val snoozed = overduePlant().copy(snoozedUntil = "2026-09-26")
        openHarness(handler = handler(server, listOf(snoozed)) { ok(plantJson(wateredOverdue)) }).use { h ->
            h.repo.refresh()
            val result = watering(h, { SessionState.SignedIn(user()) }).water(USER, "overdue")
            assertEquals(WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.NotDue), result)
            assertTrue(server.patches.isEmpty())
        }
    }
}
