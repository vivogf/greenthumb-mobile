package site.xmpp.greenthumb.ui.screens.plantdetail

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.data.JSON_HEADERS
import site.xmpp.greenthumb.data.MutationType
import site.xmpp.greenthumb.data.PlantRepositoryOpener
import site.xmpp.greenthumb.data.RepoHarness
import site.xmpp.greenthumb.data.USER
import site.xmpp.greenthumb.data.plant
import site.xmpp.greenthumb.data.ok
import site.xmpp.greenthumb.data.openHarness
import site.xmpp.greenthumb.data.plantJson
import site.xmpp.greenthumb.data.plantsJson
import site.xmpp.greenthumb.data.requestBody
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme
import java.io.IOException
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * «Отложить» на детали: кнопка только у растения, которому нужен полив; окно «Почва ещё влажная?» на en/ru;
 * «Отмена» ничего не шлёт, двойной тап по варианту шлёт один запрос; офлайн — без диалога, в очередь;
 * отказ сервера — диалог ошибки и откат.
 */
@OptIn(ExperimentalTestApi::class)
class PostponeDetailTest {

    // Экран считает «сегодня» по системным часам и поясу, поэтому даты фикстуры — от реального дня.
    private val zone = TimeZone.currentSystemDefault()
    private val today = Clock.System.todayIn(zone)
    private val todayText = today.toString()
    private fun dueToday(): PlantDto = plant("due", today.minus(7, DateTimeUnit.DAY).toString())
    private fun healthy(): PlantDto = plant("healthy", today.minus(1, DateTimeUnit.DAY).toString())
    private val moistUntil = today.plus(2, DateTimeUnit.DAY).toString()
    private val tomorrow = today.plus(1, DateTimeUnit.DAY).toString()

    private inner class Server {
        var offline = false
        var status = HttpStatusCode.OK
        val bodies = mutableListOf<String>()
        var plants: List<PlantDto> = listOf(dueToday())

        val log = java.util.concurrent.CopyOnWriteArrayList<String>()

        val handler: MockRequestHandler = { request ->
            val path = request.url.encodedPath
            log += "${request.method.value} ${request.url}"
            when {
                request.method == HttpMethod.Get && path.endsWith("/events") -> ok("""{"events":[],"nextCursor":null}""")
                request.method == HttpMethod.Get && path.endsWith("/photos") -> ok("""{"photos":[]}""")
                request.method == HttpMethod.Get && path == "/api/plants" -> ok(plantsJson(plants))
                request.method == HttpMethod.Post && path.endsWith("/postpone") -> {
                    if (offline) throw IOException("airplane mode")
                    bodies += requireNotNull(requestBody(request.body))
                    if (status != HttpStatusCode.OK) {
                        respond("""{"error":"postpone refused"}""", status, JSON_HEADERS)
                    } else {
                        val plant = plants.single().copy(snoozedUntil = moistUntil)
                        plants = listOf(plant)
                        val event = """{"id":"pp1","plant_id":"${plant.id}","user_id":"$USER","type":"postpone",""" +
                            """"occurred_on":"$todayText","note":null,"photo_id":null,"created_at":"${todayText}T09:00:00.000000Z",""" +
                            """"postpone_days":2,"soil_moist":true}"""
                        ok("""{"plant":${plantJson(plant)},"event":$event}""")
                    }
                }
                else -> respond("""{"error":"unexpected ${request.method.value} $path"}""", HttpStatusCode.BadRequest, JSON_HEADERS)
            }
        }
    }

    private fun ComposeUiTest.show(box: RepoHarness, plantId: String, locale: String) {
        val opener = PlantRepositoryOpener { box.repo }
        mainClock.autoAdvance = false
        setContent {
            AppEnvironment(customAppLocale = locale) {
                GreenThumbTheme(darkTheme = false) {
                    PlantDetailScreen(
                        userId = USER,
                        plantId = plantId,
                        opener = opener,
                        onBack = {},
                        onDeleted = {},
                        deleteErrorState = PlantDeleteErrorState(),
                        isOnline = MutableStateFlow(true),
                    )
                }
            }
        }
    }

    // У растения, которому нужен полив, экран крутит бесконечную анимацию: с autoAdvance любой поиск узла
    // ждёт простоя вечно. Поэтому часы стоят, а помощники ниже двигают их по кадру сами.
    private fun ComposeUiTest.settle() {
        repeat(10) {
            mainClock.advanceTimeByFrame()
            Thread.sleep(50)
        }
    }

    private fun ComposeUiTest.waitFor(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + TIMEOUT
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "condition not met in $TIMEOUT ms" }
            mainClock.advanceTimeByFrame()
            Thread.sleep(20)
        }
    }

    // Нажатие через семантику: performClick/performScrollTo ждут простоя, а его здесь нет.
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.tap() {
        performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun ComposeUiTest.exists(matcher: SemanticsMatcher): Boolean =
        onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    @Suppress("UNUSED_PARAMETER")
    private fun ComposeUiTest.waitUntilAtLeastOneExists(matcher: SemanticsMatcher, timeout: Long) =
        waitFor { exists(matcher) }

    @Suppress("UNUSED_PARAMETER")
    private fun ComposeUiTest.waitUntilDoesNotExist(matcher: SemanticsMatcher, timeout: Long) =
        waitFor { !exists(matcher) }

    private fun ComposeUiTest.openSheet() {
        waitUntilAtLeastOneExists(hasTestTag(PostponeTags.ACTION), TIMEOUT)
        onNodeWithTag(PostponeTags.ACTION).tap()
        waitUntilAtLeastOneExists(hasTestTag(PostponeTags.MOIST), TIMEOUT)
    }

    private fun open(server: Server) = openHarness(nowMillis = { Clock.System.now().toEpochMilliseconds() }, zone = zone, handler = server.handler).also {
        runBlocking { it.repo.refresh() }
    }

    @Test
    fun healthy_plant_has_no_postpone() {
        val server = Server().apply { plants = listOf(healthy()) }
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "healthy", "en")
                waitUntilAtLeastOneExists(hasText("Water Plant"), TIMEOUT)
                settle()
                assertTrue(onAllNodes(hasTestTag(PostponeTags.ACTION)).fetchSemanticsNodes().isEmpty())
            }
        }
    }

    @Test
    fun english_sheet_cancel_sends_nothing_and_double_tap_sends_one_request() {
        val server = Server()
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "due", "en")
                waitUntilAtLeastOneExists(hasText("Postpone") and hasContentDescription("Postpone watering"), TIMEOUT)
                openSheet()
                waitUntilAtLeastOneExists(hasText("Is the soil still moist?"), TIMEOUT)
                waitUntilAtLeastOneExists(hasText("Yes, postpone 2 days"), TIMEOUT)
                waitUntilAtLeastOneExists(hasText("No, remind me tomorrow"), TIMEOUT)
                onNodeWithTag(PostponeTags.CANCEL).tap()
                waitUntilDoesNotExist(hasTestTag(PostponeTags.MOIST), TIMEOUT)
                settle()
                assertTrue(server.bodies.isEmpty(), "Cancel sends nothing")

                openSheet()
                val moist = onNodeWithTag(PostponeTags.MOIST)
                moist.tap()
                runCatching { moist.tap() }
                waitFor { server.bodies.size == 1 }
                waitUntilDoesNotExist(hasTestTag(PostponeTags.ACTION), TIMEOUT)
                settle()
                assertEquals(1, server.bodies.size)
                assertEquals(
                    Json.parseToJsonElement("""{"days":2,"soil_moist":true,"on":"$todayText"}"""),
                    Json.parseToJsonElement(server.bodies.single()),
                )
                assertEquals(moistUntil, runBlocking { box.repo.currentPlants() }.single().snoozedUntil)
            }
        }
    }

    @Test
    fun russian_sheet_labels() {
        val server = Server()
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "due", "ru")
                waitUntilAtLeastOneExists(hasText("Отложить") and hasContentDescription("Отложить полив"), TIMEOUT)
                openSheet()
                waitUntilAtLeastOneExists(hasText("Почва ещё влажная?"), TIMEOUT)
                waitUntilAtLeastOneExists(hasText("Да, отложить на 2 дня"), TIMEOUT)
                waitUntilAtLeastOneExists(hasText("Нет, напомнить завтра"), TIMEOUT)
                waitUntilAtLeastOneExists(hasText("Отмена"), TIMEOUT)
            }
        }
    }

    @Test
    fun offline_tomorrow_is_queued_without_a_dialog() {
        val server = Server().apply { offline = true }
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "due", "en")
                openSheet()
                onNodeWithTag(PostponeTags.TOMORROW).tap()
                waitUntilDoesNotExist(hasTestTag(PostponeTags.ACTION), TIMEOUT)
                settle()
                assertTrue(onAllNodes(hasText("OK")).fetchSemanticsNodes().isEmpty(), "no error dialog offline")
                val pending = runBlocking { box.repo.pendingJournal() }.single()
                assertEquals(MutationType.POSTPONE, pending.type)
                assertEquals(tomorrow, runBlocking { box.repo.currentPlants() }.single().snoozedUntil)
            }
        }
    }

    @Test
    fun server_refusal_rolls_back_and_shows_the_error_dialog() {
        val server = Server().apply { status = HttpStatusCode.InternalServerError }
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "due", "en")
                openSheet()
                onNodeWithTag(PostponeTags.MOIST).tap()
                waitUntilAtLeastOneExists(hasText("postpone refused", substring = true), TIMEOUT)
                assertNull(runBlocking { box.repo.currentPlants() }.single().snoozedUntil)
                assertTrue(runBlocking { box.repo.pendingJournal() }.isEmpty())
                waitUntilAtLeastOneExists(hasTestTag(PostponeTags.ACTION), TIMEOUT)
                val label = onNodeWithTag(PostponeTags.ACTION).fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
                assertEquals(listOf("Postpone watering"), label)
            }
        }
    }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
