package site.xmpp.greenthumb.ui.screens.plantdetail

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.core.network.UserDto
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.storage.SessionState
import site.xmpp.greenthumb.data.JSON_HEADERS
import site.xmpp.greenthumb.data.PlantClocks
import site.xmpp.greenthumb.data.PlantRepositoryOpener
import site.xmpp.greenthumb.data.RepoHarness
import site.xmpp.greenthumb.data.USER
import site.xmpp.greenthumb.data.WidgetWaterResult
import site.xmpp.greenthumb.data.WidgetWatering
import site.xmpp.greenthumb.data.ok
import site.xmpp.greenthumb.data.openHarness
import site.xmpp.greenthumb.data.plant
import site.xmpp.greenthumb.data.plantJson
import site.xmpp.greenthumb.data.plantsJson
import site.xmpp.greenthumb.season.TzLatitudes
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme

/**
 * Открытая карточка растения, пока данные меняются снаружи (VAL-CROSS-008, вариант с живым процессом): полив
 * кнопкой виджета ([WidgetWatering] на том же репозитории) и запись журнала, пришедшая обновлением, не убирают
 * карточку статуса полива; она показывает «полито сегодня», журнал — новую строку. Если страница прокручена к
 * журналу, карточка остаётся над ним и видна после прокрутки вверх.
 */
@OptIn(ExperimentalTestApi::class)
class PlantDetailLiveUpdateTest {

    // Экран считает «сегодня» по системным часам и поясу, поэтому даты фикстуры — от реального дня.
    private val zone = TimeZone.currentSystemDefault()
    private val today = Clock.System.todayIn(zone)
    private val todayText = today.toString()

    private inner class Server {
        var plants: List<PlantDto> = listOf(plant("live", today.minus(10, DateTimeUnit.DAY).toString(), name = "Live"))
        val events = CopyOnWriteArrayList<String>()
        val patches = CopyOnWriteArrayList<String>()

        fun event(id: String, type: String, note: String? = null): String =
            """{"id":"$id","plant_id":"live","user_id":"$USER","type":"$type","occurred_on":"$todayText",""" +
                """"note":${note?.let { "\"$it\"" } ?: "null"},"photo_id":null,"created_at":"${todayText}T09:00:00.000000Z"}"""

        val handler: MockRequestHandler = { request ->
            val path = request.url.encodedPath
            when {
                request.method == HttpMethod.Get && path.endsWith("/events") ->
                    ok("""{"events":[${events.reversed().joinToString(",")}],"nextCursor":null}""")
                request.method == HttpMethod.Get && path.endsWith("/photos") -> ok("""{"photos":[]}""")
                request.method == HttpMethod.Get && path == "/api/plants" -> ok(plantsJson(plants))
                request.method == HttpMethod.Patch && path == "/api/plants/live" -> {
                    patches += path
                    val watered = plants.single().copy(lastWateredDate = todayText)
                    plants = listOf(watered)
                    events += event("w${events.size + 1}", "water")
                    ok(plantJson(watered))
                }
                else -> respond("""{"error":"unexpected ${request.method.value} $path"}""", HttpStatusCode.BadRequest, JSON_HEADERS)
            }
        }
    }

    private fun open(server: Server) =
        openHarness(nowMillis = { Clock.System.now().toEpochMilliseconds() }, zone = zone, handler = server.handler).also {
            runBlocking { it.repo.refresh() }
        }

    /** Кнопка «Полил» виджета на репозитории приложения — тот же путь, что у WidgetWaterCallback. */
    private fun widget(box: RepoHarness) = WidgetWatering(
        startSession = { SessionState.SignedIn(UserDto(id = USER, seasonMode = "off", createdAt = "2026-01-01T00:00:00.000Z")) },
        repositoryOf = { id -> if (id == USER) box.repo else null },
        latitudes = { TzLatitudes.Empty },
        clocks = PlantClocks(nowMillis = { Clock.System.now().toEpochMilliseconds() }, zone = zone),
    )

    private fun ComposeUiTest.show(box: RepoHarness) {
        mainClock.autoAdvance = false
        setContent {
            AppEnvironment(customAppLocale = "en") {
                GreenThumbTheme(darkTheme = false) {
                    PlantDetailScreen(
                        userId = USER,
                        plantId = "live",
                        opener = PlantRepositoryOpener { box.repo },
                        onBack = {},
                        onDeleted = {},
                        deleteErrorState = PlantDeleteErrorState(),
                        isOnline = MutableStateFlow(true),
                    )
                }
            }
        }
    }

    // У просроченного растения экран крутит бесконечную анимацию: часы стоят, помощники двигают их по кадру.
    private fun ComposeUiTest.waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + TIMEOUT
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "not met in $TIMEOUT ms: $what" }
            mainClock.advanceTimeByFrame()
            Thread.sleep(20)
        }
    }

    /**
     * Вызов «снаружи экрана» (виджет, обновление журнала) в своём потоке: репозиторий ждёт кадров главного потока,
     * поэтому runBlocking на потоке теста повис бы. Пока вызов идёт, часы двигаются по кадру.
     */
    private fun <T> ComposeUiTest.outside(what: String, block: suspend () -> T): T {
        val result = java.util.concurrent.CompletableFuture.supplyAsync { runBlocking { block() } }
        waitFor(what) { result.isDone }
        return result.get()
    }

    private fun ComposeUiTest.exists(matcher: SemanticsMatcher): Boolean =
        onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private val dueLine = hasText("Overdue by", substring = true)
    private val wateredLine = hasText("Water in 7 days")
    private val wateredToday = hasText("Last watered: Today", substring = true)
    private val waterButton = hasContentDescription("Water plant Live")
    private val careSettings = hasText("Care Settings")
    private val scrollPage = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private fun inJournal(text: String) = hasText(text) and hasAnyAncestor(hasTestTag("journal_section"))

    private fun ComposeUiTest.assertWaterCard(what: String) {
        for ((name, matcher) in listOf("watered line" to wateredLine, "watered today" to wateredToday, "Water button" to waterButton, "Care Settings" to careSettings)) {
            assertTrue(exists(matcher), "$what: $name is missing")
        }
    }

    /** Верх узла внутри видимой области прокручиваемой страницы. */
    private fun ComposeUiTest.onScreen(matcher: SemanticsMatcher): Boolean {
        val page = onNode(scrollPage).fetchSemanticsNode().boundsInRoot
        val node = onAllNodes(matcher).fetchSemanticsNodes().firstOrNull()?.boundsInRoot ?: return false
        check(page.height > 0f) { "the page has no size" }
        return node.height > 0f && node.top >= page.top && node.bottom <= page.bottom
    }

    private fun ComposeUiTest.scrollPageBy(pixels: Float) {
        onNode(scrollPage).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, pixels) }
        repeat(5) { mainClock.advanceTimeByFrame() }
    }

    @Test
    fun widget_watering_while_the_detail_is_open_keeps_the_water_card_and_shows_watered_today() {
        val server = Server()
        open(server).use { box ->
            runSkikoComposeUiTest(size = Size(420f, 900f)) {
                show(box)
                waitFor("overdue card") { exists(dueLine) && exists(hasTestTag(PostponeTags.ACTION)) }

                assertEquals(WidgetWaterResult.Watered, outside("widget watering") { widget(box).water(USER, "live") })

                waitFor("watered today on the open card") { exists(wateredLine) && exists(wateredToday) }
                waitFor("journal water row") { exists(inJournal("Watered")) }
                repeat(30) { mainClock.advanceTimeByFrame() }
                assertWaterCard("after the widget watering")
                assertTrue(!exists(dueLine), "the overdue line is gone")
                assertTrue(!exists(hasTestTag(PostponeTags.ACTION)), "a watered plant has no postpone")
                assertTrue(onScreen(wateredLine), "the card stays at the top of an unscrolled page")
                assertEquals(1, server.patches.size)
            }
        }
    }

    @Test
    fun journal_only_update_keeps_the_water_card() {
        val server = Server()
        open(server).use { box ->
            runSkikoComposeUiTest(size = Size(420f, 900f)) {
                show(box)
                waitFor("overdue card") { exists(dueLine) && exists(waterButton) && exists(careSettings) }

                server.events += server.event("n1", "note", "repotted soon")
                outside("journal refresh") { box.repo.journal.refresh("live") }

                waitFor("note row") { exists(inJournal("repotted soon")) }
                repeat(30) { mainClock.advanceTimeByFrame() }
                for ((name, matcher) in listOf("due line" to dueLine, "Water button" to waterButton, "Care Settings" to careSettings)) {
                    assertTrue(exists(matcher), "after a journal-only update: $name is missing")
                }
                assertTrue(exists(hasTestTag(PostponeTags.ACTION)), "the postpone action stays for an overdue plant")
            }
        }
    }

    @Test
    fun page_scrolled_to_the_journal_keeps_the_card_above_and_shows_it_after_scrolling_up() {
        val server = Server()
        open(server).use { box ->
            runSkikoComposeUiTest(size = Size(420f, 900f)) {
                show(box)
                waitFor("overdue card") { exists(dueLine) }
                waitFor("journal in view, card above it") {
                    scrollPageBy(100_000f)
                    onScreen(hasTestTag("journal_noteInput")) && !onScreen(dueLine)
                }

                assertEquals(WidgetWaterResult.Watered, outside("widget watering") { widget(box).water(USER, "live") })
                waitFor("journal water row") { exists(inJournal("Watered")) }
                waitFor("watered today in the tree") { exists(wateredLine) }
                repeat(30) { mainClock.advanceTimeByFrame() }
                assertWaterCard("scrolled page after the widget watering")

                scrollPageBy(-100_000f)
                waitFor("card back in view") { onScreen(wateredLine) && onScreen(waterButton) }
                assertTrue(onScreen(wateredToday), "watered today in view after scrolling up")
            }
        }
    }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
