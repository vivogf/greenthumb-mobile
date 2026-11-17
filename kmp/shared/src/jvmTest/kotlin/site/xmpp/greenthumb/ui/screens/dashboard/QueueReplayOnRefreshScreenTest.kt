package site.xmpp.greenthumb.ui.screens.dashboard

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import site.xmpp.greenthumb.core.network.GreenThumbApi
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.platform.Connectivity
import site.xmpp.greenthumb.core.storage.LayoutMode
import site.xmpp.greenthumb.core.storage.SessionManager
import site.xmpp.greenthumb.data.JSON_HEADERS
import site.xmpp.greenthumb.data.PlantRepositoryOpener
import site.xmpp.greenthumb.data.RepoHarness
import site.xmpp.greenthumb.data.USER
import site.xmpp.greenthumb.data.ok
import site.xmpp.greenthumb.data.openHarness
import site.xmpp.greenthumb.data.plant
import site.xmpp.greenthumb.data.plantJson
import site.xmpp.greenthumb.data.plantsJson
import site.xmpp.greenthumb.data.requestBody
import site.xmpp.greenthumb.season.MemorySecureStore
import site.xmpp.greenthumb.season.MemorySettings
import site.xmpp.greenthumb.season.NoHandoffSource
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme

/**
 * VAL-CROSS-015 на экране: полив, отвалившийся по таймауту при флаге «онлайн», висит с меткой
 * «not saved yet»; pull-to-refresh досылает его одним PATCH, метка уходит, диалога ошибки нет.
 * Сервер всё ещё стоит — обычная полоска «Couldn’t refresh», метка и строка журнала на месте.
 * Флаг сети за весь тест ни разу не становится «офлайн».
 */
@OptIn(ExperimentalTestApi::class)
class QueueReplayOnRefreshScreenTest {

    private val zone = TimeZone.currentSystemDefault()
    private val today = Clock.System.todayIn(zone)

    private inner class Server {
        /** Записи (и при [down] — GET) отвечают таймаутом клиента. */
        @Volatile var stalled = false
        @Volatile var down = false
        @Volatile var plants: List<PlantDto> = listOf(
            plant("fern", today.minus(10, DateTimeUnit.DAY).toString(), frequency = 3, name = "Fern"),
            plant("calm", today.minus(1, DateTimeUnit.DAY).toString(), frequency = 7, name = "Calm"),
        )

        /** PATCH, применённые сервером. */
        val applied = CopyOnWriteArrayList<String>()

        val handler: MockRequestHandler = { request ->
            val path = request.url.encodedPath
            fun timeout(): Nothing = throw HttpRequestTimeoutException(request.url.toString(), 10_000L)
            when {
                request.method == HttpMethod.Get && path == "/api/plants" -> {
                    if (down) timeout()
                    ok(plantsJson(plants))
                }
                request.method == HttpMethod.Patch -> {
                    if (stalled || down) timeout()
                    val id = path.substringAfterLast('/')
                    val date = Json.parseToJsonElement(requestBody(request.body)!!).jsonObject
                        .getValue("last_watered_date").jsonPrimitive.content
                    applied += id
                    val updated = plants.single { it.id == id }.copy(lastWateredDate = date)
                    plants = plants.map { if (it.id == id) updated else it }
                    ok(plantJson(updated))
                }
                else -> respond("""{"error":"unexpected ${request.method.value} $path"}""", HttpStatusCode.NotFound, JSON_HEADERS)
            }
        }
    }

    private fun open(server: Server): RepoHarness =
        openHarness(nowMillis = { Clock.System.now().toEpochMilliseconds() }, zone = zone, handler = server.handler).also {
            runBlocking { it.repo.refresh() }
        }

    private fun ComposeUiTest.show(box: RepoHarness): Connectivity {
        val settings = MemorySettings()
        runBlocking { settings.setLayoutMode(LayoutMode.List) }
        val connectivity = Connectivity(Any())
        val session = SessionManager(MemorySecureStore(), settings, NoHandoffSource, GreenThumbApi(box.client))
        mainClock.autoAdvance = false
        setContent {
            AppEnvironment(customAppLocale = "en") {
                GreenThumbTheme(darkTheme = false) {
                    DashboardScreen(
                        userId = USER,
                        session = session,
                        onlineSession = true,
                        connectivity = connectivity,
                        opener = PlantRepositoryOpener { box.repo },
                        settings = settings,
                        onOpenPlant = {},
                        onAddPlant = {},
                    )
                }
            }
        }
        return connectivity
    }

    private fun ComposeUiTest.waitFor(timeout: Long = 10_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeout
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "condition not met in $timeout ms" }
            mainClock.advanceTimeByFrame()
            Thread.sleep(20)
        }
    }

    private fun ComposeUiTest.exists(matcher: SemanticsMatcher): Boolean =
        onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.settle(frames: Int = 30) {
        repeat(frames) {
            mainClock.advanceTimeByFrame()
            Thread.sleep(5)
        }
    }

    private fun ComposeUiTest.pullToRefresh() {
        onAllNodes(hasTestTag("dashboard_plants"))[0].performTouchInput { swipeDown(startY = top + 10f, endY = bottom) }
    }

    /** Полив Fern, таймаут: метка «not saved yet», строка в журнале, никакой ошибки. */
    private fun ComposeUiTest.waterWithTimeout(server: Server, box: RepoHarness, connectivity: Connectivity) {
        waitFor { exists(hasContentDescription("Open plant card Fern")) }
        server.stalled = true
        onAllNodes(hasClickAction() and hasContentDescription("Water plant Fern"))[0]
            .performSemanticsAction(SemanticsActions.OnClick)
        waitFor { exists(hasText(UNSAVED)) }
        waitFor { runBlocking { box.repo.pendingJournal() }.size == 1 }
        settle()
        assertTrue(connectivity.isOnline.value, "the network flag stays online")
        assertTrue(!exists(hasText("Error")), "no error dialog after the timeout")
        assertEquals(emptyList(), server.applied)
    }

    @Test
    fun pull_to_refresh_sends_the_timed_out_watering_once_and_clears_the_mark() {
        val server = Server()
        open(server).use { box ->
            runSkikoComposeUiTest {
                val connectivity = show(box)
                waterWithTimeout(server, box, connectivity)

                server.stalled = false
                pullToRefresh()
                waitFor { !exists(hasText(UNSAVED)) }
                settle()

                assertEquals(listOf("fern"), server.applied, "exactly one PATCH reaches the server")
                assertTrue(runBlocking { box.repo.pendingJournal() }.isEmpty())
                assertTrue(!exists(hasText("Error")), "no error dialog")
                assertTrue(!exists(hasText(REFRESH_FAILED)), "no refresh failure")
                assertTrue(connectivity.isOnline.value)
            }
        }
    }

    @Test
    fun pull_to_refresh_while_the_server_still_stalls_keeps_the_mark_and_shows_the_refresh_failure() {
        val server = Server()
        open(server).use { box ->
            runSkikoComposeUiTest {
                val connectivity = show(box)
                waterWithTimeout(server, box, connectivity)

                server.down = true
                pullToRefresh()
                waitFor { exists(hasText(REFRESH_FAILED)) }
                settle()
                assertTrue(exists(hasText(UNSAVED)), "the mark stays")
                assertEquals(1, runBlocking { box.repo.pendingJournal() }.size, "the row stays queued")
                assertEquals(emptyList(), server.applied)
                assertTrue(!exists(hasText("Error")), "no error dialog")

                server.down = false
                server.stalled = false
                pullToRefresh()
                waitFor { !exists(hasText(UNSAVED)) && !exists(hasText(REFRESH_FAILED)) }
                settle()
                assertEquals(listOf("fern"), server.applied, "sent once after the server is back")
                assertTrue(runBlocking { box.repo.pendingJournal() }.isEmpty())
                assertTrue(connectivity.isOnline.value)
            }
        }
    }

    private companion object {
        const val UNSAVED = "not saved yet"
        const val REFRESH_FAILED = "Couldn’t refresh — showing saved data"
    }
}
