package site.xmpp.greenthumb.ui.screens.plantdetail

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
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
 * Позиция чтения журнала при живой вставке строк (VAL-WIDGET-011): страница прокручена в середину журнала, новые
 * строки приходят обновлением или поливом с виджета. Строка, которую читает пользователь, остаётся на месте (не
 * дальше высоты одной строки). Если страница не прокручена, карточка полива остаётся на экране, а новая строка
 * просто появляется в журнале.
 */
@OptIn(ExperimentalTestApi::class)
class PlantDetailReadingPositionTest {

    private val zone = TimeZone.currentSystemDefault()
    private val today = Clock.System.todayIn(zone)
    private val todayText = today.toString()

    private inner class Server(notes: Int = 8) {
        var plants: List<PlantDto> = listOf(plant("live", today.minus(10, DateTimeUnit.DAY).toString(), name = "Live"))
        val events = CopyOnWriteArrayList<String>()
        val patches = CopyOnWriteArrayList<String>()

        // Час задаёт порядок: журнал показывает новые записи сверху.
        fun event(id: String, type: String, hour: Int, note: String? = null): String =
            """{"id":"$id","plant_id":"live","user_id":"$USER","type":"$type","occurred_on":"$todayText",""" +
                """"note":${note?.let { "\"$it\"" } ?: "null"},"photo_id":null,""" +
                """"created_at":"${todayText}T${hour.toString().padStart(2, '0')}:00:00.000000Z"}"""

        init {
            for (n in 1..notes) events += event("n$n", "note", hour = n, note = "Journal note number $n")
        }

        val handler: MockRequestHandler = { request ->
            val path = request.url.encodedPath
            when {
                request.method == HttpMethod.Get && path.endsWith("/events") ->
                    ok("""{"events":[${events.reversed().joinToString(",")}],"nextCursor":null}""")
                request.method == HttpMethod.Post && path.endsWith("/events") -> {
                    val created = event("own", "note", hour = 23, note = "Fresh note")
                    events += created
                    respond(created, HttpStatusCode.Created, JSON_HEADERS)
                }
                request.method == HttpMethod.Get && path.endsWith("/photos") -> ok("""{"photos":[]}""")
                request.method == HttpMethod.Get && path == "/api/plants" -> ok(plantsJson(plants))
                request.method == HttpMethod.Patch && path == "/api/plants/live" -> {
                    patches += path
                    val watered = plants.single().copy(lastWateredDate = todayText)
                    plants = listOf(watered)
                    events += event("w1", "water", hour = 20)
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

    private fun ComposeUiTest.waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + TIMEOUT
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "not met in $TIMEOUT ms: $what" }
            mainClock.advanceTimeByFrame()
            Thread.sleep(20)
        }
    }

    private fun <T> ComposeUiTest.outside(what: String, block: suspend () -> T): T {
        val result = java.util.concurrent.CompletableFuture.supplyAsync { runBlocking { block() } }
        waitFor(what) { result.isDone }
        return result.get()
    }

    private fun ComposeUiTest.exists(matcher: SemanticsMatcher): Boolean =
        onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private val scrollPage = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    private val dueLine = hasText("Overdue by", substring = true)
    private val waterButton = hasContentDescription("Water plant Live")
    private fun row(id: String) = hasTestTag("journal_entry_$id")

    private fun ComposeUiTest.top(matcher: SemanticsMatcher): Float = onNode(matcher).fetchSemanticsNode().boundsInRoot.top

    private fun ComposeUiTest.onScreen(matcher: SemanticsMatcher): Boolean {
        val page = onNode(scrollPage).fetchSemanticsNode().boundsInRoot
        val node = onAllNodes(matcher).fetchSemanticsNodes().firstOrNull()?.boundsInRoot ?: return false
        return node.height > 0f && node.top >= page.top && node.bottom <= page.bottom
    }

    private fun ComposeUiTest.scrollPageBy(pixels: Float) {
        onNode(scrollPage).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, pixels) }
        repeat(5) { mainClock.advanceTimeByFrame() }
    }

    private fun ComposeUiTest.settle() = repeat(40) { mainClock.advanceTimeByFrame() }

    /** Прокрутить страницу так, чтобы строка [id] стояла в середине журнала на экране; вернуть шаг строк. */
    private fun ComposeUiTest.readRow(id: String, below: String): Float {
        waitFor("journal rows") { exists(row(id)) && exists(row(below)) }
        // Строка за краем экрана не имеет границ: страница идёт вниз шагами, пока строка не покажется.
        waitFor("row $id on screen") {
            onScreen(row(id)) || false.also { scrollPageBy(150f) }
        }
        val pageTop = onNode(scrollPage).fetchSemanticsNode().boundsInRoot.top
        scrollPageBy(top(row(id)) - pageTop - 200f)
        settle()
        val page = onNode(scrollPage).fetchSemanticsNode().boundsInRoot
        assertTrue(
            onScreen(row(id)) && onScreen(row(below)),
            "row $id is on screen in the middle of the journal: page $page, $id ${onNode(row(id)).fetchSemanticsNode().boundsInRoot}, " +
                "$below ${onNode(row(below)).fetchSemanticsNode().boundsInRoot}",
        )
        assertTrue(!onScreen(hasTestTag("journal_noteInput")), "the page is scrolled past the journal top")
        return top(row(below)) - top(row(id))
    }

    @Test
    fun two_rows_arriving_while_reading_the_middle_of_the_journal_keep_the_read_row_in_place() {
        val server = Server()
        open(server).use { box ->
            runSkikoComposeUiTest(size = Size(420f, 900f)) {
                show(box)
                waitFor("overdue card") { exists(dueLine) }
                val pitch = readRow("n5", below = "n4")
                val before = top(row("n5"))

                server.events += server.event("n9", "note", hour = 9, note = "Journal note number 9")
                server.events += server.event("n10", "note", hour = 10, note = "Journal note number 10")
                outside("journal refresh") { box.repo.journal.refresh("live") }
                waitFor("new rows") { exists(row("n9")) && exists(row("n10")) }
                settle()

                val shift = top(row("n5")) - before
                assertTrue(abs(shift) <= pitch, "the read row moved by $shift px, one row is $pitch px")
                assertTrue(onScreen(row("n5")), "the read row stays on screen")
                assertTrue(!onScreen(hasTestTag("journal_noteInput")), "no jump to the journal top")

                scrollPageBy(-100_000f)
                waitFor("new row reachable at the journal top") { exists(row("n10")) && onScreen(waterButton) }
            }
        }
    }

    @Test
    fun widget_watering_while_reading_the_middle_of_the_journal_keeps_the_read_row_in_place() {
        val server = Server()
        open(server).use { box ->
            runSkikoComposeUiTest(size = Size(420f, 900f)) {
                show(box)
                waitFor("overdue card") { exists(dueLine) && exists(hasTestTag(PostponeTags.ACTION)) }
                val pitch = readRow("n5", below = "n4")
                val before = top(row("n5"))

                assertEquals(WidgetWaterResult.Watered, outside("widget watering") { widget(box).water(USER, "live") })
                waitFor("journal water row") { exists(row("w1")) }
                waitFor("watered card") { !exists(dueLine) }
                settle()

                val shift = top(row("n5")) - before
                assertTrue(abs(shift) <= pitch, "the read row moved by $shift px, one row is $pitch px")
                assertTrue(onScreen(row("n5")), "the read row stays on screen")
                assertEquals(1, server.patches.size)
            }
        }
    }

    @Test
    fun rows_arriving_at_the_page_top_keep_the_water_card_on_screen() {
        val server = Server()
        open(server).use { box ->
            runSkikoComposeUiTest(size = Size(420f, 900f)) {
                show(box)
                waitFor("overdue card and rows") { exists(dueLine) && exists(row("n8")) }
                settle()
                val cardTop = top(waterButton)

                server.events += server.event("n9", "note", hour = 9, note = "Journal note number 9")
                server.events += server.event("n10", "note", hour = 10, note = "Journal note number 10")
                outside("journal refresh") { box.repo.journal.refresh("live") }
                waitFor("new rows") { exists(row("n10")) }
                settle()

                assertTrue(onScreen(waterButton) && onScreen(dueLine), "the water card stays on screen")
                assertEquals(cardTop, top(waterButton), "the page stays at its top")
            }
        }
    }

    @Test
    fun a_saved_note_in_a_long_journal_appears_under_the_field_on_screen() {
        val server = Server(notes = 20)
        open(server).use { box ->
            runSkikoComposeUiTest(size = Size(420f, 900f)) {
                show(box)
                waitFor("journal rows") { exists(row("n20")) && exists(row("n1")) }
                val input = hasTestTag("journal_noteInput")
                onNode(input).performSemanticsAction(SemanticsActions.RequestFocus)
                settle()
                onNode(input).performTextInput("Fresh note")
                settle()
                onNode(hasTestTag("journal_addNote")).performSemanticsAction(SemanticsActions.OnClick)
                waitFor("saved note row") { exists(row("own")) }
                settle()

                val page = onNode(scrollPage).fetchSemanticsNode().boundsInRoot
                assertTrue(onScreen(row("own")), "the saved note is on screen: page $page, row ${onNode(row("own")).fetchSemanticsNode().boundsInRoot}")
                assertTrue(top(row("own")) - page.top < page.height / 2, "the saved note stays near the top where the field was")
            }
        }
    }

    @Test
    fun a_row_removed_above_the_screen_at_the_page_end_does_not_move_the_rows_on_screen() {
        val server = Server(notes = 20)
        open(server).use { box ->
            runSkikoComposeUiTest(size = Size(420f, 900f)) {
                show(box)
                waitFor("journal rows") { exists(row("n20")) && exists(row("n1")) }
                waitFor("page end") { onScreen(row("n1")) || false.also { scrollPageBy(100_000f) } }
                settle()
                assertTrue(!onScreen(row("n19")), "the removed row is above the screen")
                val before = top(row("n1"))

                server.events.removeIf { it.contains("\"id\":\"n19\"") }
                outside("journal refresh") { box.repo.journal.refresh("live") }
                waitFor("row removed") { !exists(row("n19")) }
                settle()

                val shift = top(row("n1")) - before
                assertTrue(abs(shift) <= 1f, "the last row moved by $shift px")
            }
        }
    }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
