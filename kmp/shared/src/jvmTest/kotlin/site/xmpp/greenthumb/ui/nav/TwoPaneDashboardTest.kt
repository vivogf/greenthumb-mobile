package site.xmpp.greenthumb.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.unit.dp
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
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import site.xmpp.greenthumb.core.network.GreenThumbApi
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.platform.Connectivity
import site.xmpp.greenthumb.core.storage.LayoutMode
import site.xmpp.greenthumb.core.storage.SessionManager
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
import site.xmpp.greenthumb.ui.Recreation
import site.xmpp.greenthumb.ui.components.pickerToday
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme

/**
 * Two-pane dashboard on Medium and Expanded windows (VAL-TAB-006, 007, 010, 011, 012, 014), driven through
 * the real navigation graph. One test pixel is one dp.
 */
@OptIn(ExperimentalTestApi::class)
class TwoPaneDashboardTest {
    private val today = pickerToday()

    private val fern = plant("fern", today.minus(30, DateTimeUnit.DAY).toString(), name = "Fern")
    private val cactus = plant("cactus", today.toString(), frequency = 30, name = "Cactus")

    private class Server(@Volatile var plants: List<PlantDto>) {
        val deletes = CopyOnWriteArrayList<String>()
        val patches = CopyOnWriteArrayList<String>()
        @Volatile var deleteStatus: HttpStatusCode = HttpStatusCode.OK
        @Volatile var deleteThrows: Throwable? = null
        val handler: MockRequestHandler = { request ->
            val path = request.url.encodedPath
            when {
                request.method == HttpMethod.Get && path == "/api/plants" -> ok(plantsJson(plants))
                request.method == HttpMethod.Delete && path.startsWith("/api/plants/") -> {
                    val id = path.substringAfterLast('/')
                    deletes += id
                    deleteThrows?.let { throw it }
                    if (deleteStatus == HttpStatusCode.OK) {
                        plants = plants.filterNot { it.id == id }
                        ok("""{"success":true}""")
                    } else {
                        respond("""{"error":"boom"}""", deleteStatus)
                    }
                }
                request.method == HttpMethod.Patch && path.startsWith("/api/plants/") -> {
                    val id = path.substringAfterLast('/')
                    val date = Json.parseToJsonElement(requestBody(request.body)!!).jsonObject
                        .getValue("last_watered_date").jsonPrimitive.content
                    patches += id
                    val updated = plants.single { it.id == id }.copy(lastWateredDate = date)
                    plants = plants.map { if (it.id == id) updated else it }
                    ok(plantJson(updated))
                }
                else -> respond("{}", HttpStatusCode.NotFound)
            }
        }
    }

    private class Fixture(
        val box: RepoHarness,
        val server: Server,
        val other: RepoHarness?,
    ) {
        /** Width of the graph in dp; null fills the window. */
        var width by mutableStateOf<Float?>(null)
        var userId by mutableStateOf<String?>(USER)
        var pendingPlantId by mutableStateOf<String?>(null)
        var recreation: Recreation? = null
        var consumed by mutableIntStateOf(0)
    }

    private fun withGraph(
        size: Size,
        plants: List<PlantDto> = listOf(fern, cactus),
        otherPlants: List<PlantDto>? = null,
        locale: String = "en",
        mode: LayoutMode = LayoutMode.List,
        prepare: Fixture.() -> Unit = {},
        block: ComposeUiTest.(Fixture) -> Unit,
    ) {
        val server = Server(plants)
        fun open(handler: MockRequestHandler) = openHarness(
            nowMillis = { Clock.System.now().toEpochMilliseconds() },
            zone = TimeZone.currentSystemDefault(),
            handler = handler,
        )
        val other = otherPlants?.let { open(Server(it).handler) }
        try {
            open(server.handler).use { box ->
                runBlocking {
                    box.repo.refresh()
                    other?.repo?.refresh()
                }
                val settings = MemorySettings()
                runBlocking { settings.setLayoutMode(mode) }
                val connectivity = Connectivity(Any())
                val session = SessionManager(MemorySecureStore(), settings, NoHandoffSource, GreenThumbApi(box.client))
                val fixture = Fixture(box, server, other).apply(prepare)
                val opener = PlantRepositoryOpener { id -> if (id == USER || other == null) box.repo else other.repo }
                try {
                    runSkikoComposeUiTest(size = size) {
                        val recreation = Recreation(this)
                        fixture.recreation = recreation
                        recreation.setContent {
                            AppEnvironment(customAppLocale = locale) {
                                GreenThumbTheme(darkTheme = false) {
                                    val width = fixture.width
                                    Box(if (width == null) Modifier else Modifier.width(width.dp).fillMaxHeight()) {
                                        GtAppNavGraph(
                                            startDestination = NavRoutes.TABS_DASHBOARD,
                                            sessionUserId = fixture.userId,
                                            onlineSession = true,
                                            session = session,
                                            connectivity = connectivity,
                                            plants = opener,
                                            settings = settings,
                                            pendingPlantId = fixture.pendingPlantId,
                                            onPendingPlantIdConsumed = {
                                                fixture.consumed++
                                                fixture.pendingPlantId = null
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        block(fixture)
                    }
                } finally {
                    connectivity.close()
                }
            }
        } finally {
            other?.close()
        }
    }

    // ── Layout (VAL-TAB-006, VAL-TAB-007) ──

    @Test
    fun tablet_portrait_shows_the_list_pane_a_divider_and_the_placeholder() = withGraph(PORTRAIT) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        assertTwoPanes(windowWidth = 800f)
        assertExists(hasText("Select a plant"))
        assertMissing(DETAIL)
    }

    @Test
    fun tablet_landscape_shows_the_list_pane_a_divider_and_the_placeholder() = withGraph(LANDSCAPE) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        assertTwoPanes(windowWidth = 1280f)
        assertExists(hasText("Select a plant"))
    }

    @Test
    fun narrowest_medium_window_still_has_two_panes() = withGraph(Size(600f, 900f)) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        assertTwoPanes(windowWidth = 600f)
    }

    @Test
    fun phone_width_has_one_pane_and_no_placeholder() = withGraph(PHONE) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        assertMissing(hasText("Select a plant"))
        assertMissing(hasTestTag(DIVIDER_TAG))
        assertEquals(384f, node(hasTestTag(LIST_PANE_TAG)).boundsInRoot.width)
    }

    @Test
    fun widest_compact_window_has_one_pane() = withGraph(Size(599f, 900f)) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        assertMissing(hasText("Select a plant"))
        assertEquals(599f, node(hasTestTag(LIST_PANE_TAG)).boundsInRoot.width)
    }

    @Test
    fun placeholder_is_russian_in_russian() = withGraph(PORTRAIT, locale = "ru") {
        waitUntilAtLeastOneExists(hasText("Выберите растение"), TIMEOUT)
        assertMissing(hasText("Select a plant"))
    }

    @Test
    fun account_without_plants_shows_the_empty_state_and_the_placeholder() = withGraph(PORTRAIT, plants = emptyList()) {
        waitUntilAtLeastOneExists(hasText("No plants yet", substring = true), TIMEOUT)
        assertExists(hasText("Select a plant"))
        assertTwoPanes(windowWidth = 800f)
    }

    @Test
    fun add_and_tab_buttons_stay_reachable_in_two_panes() = withGraph(PORTRAIT) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        val list = node(hasTestTag(LIST_PANE_TAG)).boundsInRoot
        val add = node(hasContentDescription("Add a new plant")).boundsInRoot
        assertTrue(add.left >= list.left && add.right <= list.right, "add button $add inside the list pane $list")
        assertExists(hasText("Profile"))
        assertTrue(node(hasText("Profile")).boundsInRoot.top >= list.bottom - 1f, "tabs sit under the panes")
    }

    // ── Selection (VAL-TAB-006, VAL-TAB-010) ──

    @Test
    fun tap_opens_the_plant_in_the_detail_pane_and_marks_its_row() = withGraph(PORTRAIT) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        assertMissing(isSelected() and card("Fern"))
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        assertMissing(hasText("Select a plant"))
        assertExists(card("Fern") and isSelected())
        assertMissing(card("Cactus") and isSelected())
        // The detail is in its own pane: it starts after the divider.
        val divider = node(hasTestTag(DIVIDER_TAG)).boundsInRoot
        assertTrue(node(DETAIL).boundsInRoot.left >= divider.right, "detail starts after the divider")
        assertTwoPanes(windowWidth = 800f)
    }

    @Test
    fun tapping_another_row_replaces_the_detail() = withGraph(PORTRAIT) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(card("Fern") and isSelected(), TIMEOUT)
        click(card("Cactus"))
        waitUntilAtLeastOneExists(card("Cactus") and isSelected(), TIMEOUT)
        assertMissing(card("Fern") and isSelected())
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        assertEquals(1, onAllNodes(DETAIL).fetchSemanticsNodes().size, "one detail at a time")
    }

    @Test
    fun selection_marks_the_plant_in_card_and_grid_view_too() {
        for (mode in listOf(LayoutMode.Card, LayoutMode.Grid)) {
            withGraph(PORTRAIT, mode = mode) {
                waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
                click(card("Fern"))
                waitUntilAtLeastOneExists(card("Fern") and isSelected(), TIMEOUT)
                assertMissing(card("Cactus") and isSelected())
            }
        }
    }

    @Test
    fun detail_back_button_returns_to_the_placeholder() = withGraph(PORTRAIT) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        clickDescribed("Back")
        waitUntilAtLeastOneExists(hasText("Select a plant"), TIMEOUT)
        assertMissing(DETAIL)
        assertMissing(card("Fern") and isSelected())
        assertExists(card("Fern"))
    }

    @Test
    fun delete_returns_to_the_placeholder_and_keeps_the_dashboard() = withGraph(PORTRAIT) { fixture ->
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        clickDescribed("Delete plant")
        waitUntilAtLeastOneExists(hasText("Delete this plant?"), TIMEOUT)
        clickLast(hasClickAction() and hasText("Delete"))
        waitUntilAtLeastOneExists(hasText("Select a plant"), TIMEOUT)
        waitUntilDoesNotExist(card("Fern"), TIMEOUT)
        waitUntil(timeoutMillis = TIMEOUT) { fixture.server.deletes.toList() == listOf("fern") }
        assertExists(card("Cactus"))
        assertMissing(DETAIL)
        assertTwoPanes(windowWidth = 800f)
    }

    @Test
    fun rejected_delete_shows_the_error_alert_over_two_panes_and_restores_the_row() = withGraph(PORTRAIT) { fixture ->
        fixture.server.deleteStatus = HttpStatusCode.InternalServerError
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        clickDescribed("Delete plant")
        waitUntilAtLeastOneExists(hasText("Delete this plant?"), TIMEOUT)
        clickLast(hasClickAction() and hasText("Delete"))
        waitUntilAtLeastOneExists(hasText("Error"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Select a plant"), TIMEOUT)
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        assertEquals(listOf("fern"), fixture.server.deletes.toList())
        assertMissing(DETAIL)
        assertMissing(card("Fern") and isSelected())
    }

    @Test
    fun delete_without_network_shows_the_postponed_notice_over_two_panes() = withGraph(PORTRAIT) { fixture ->
        fixture.server.deleteThrows = IllegalStateException("Connection reset")
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        clickDescribed("Delete plant")
        waitUntilAtLeastOneExists(hasText("Delete this plant?"), TIMEOUT)
        clickLast(hasClickAction() and hasText("Delete"))
        waitUntilAtLeastOneExists(hasText("Delete postponed"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Select a plant"), TIMEOUT)
        waitUntilDoesNotExist(card("Fern"), TIMEOUT)
        assertMissing(hasText("Error"))
        assertMissing(DETAIL)
        assertExists(card("Cactus"))
    }

    @Test
    fun plant_deleted_elsewhere_returns_to_the_placeholder() = withGraph(PORTRAIT) { fixture ->
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        fixture.server.plants = listOf(cactus)
        runBlocking { fixture.box.repo.refresh() }
        waitUntilAtLeastOneExists(hasText("Select a plant"), TIMEOUT)
        assertMissing(DETAIL)
        assertMissing(hasText("Plant not found"))
    }

    @Test
    fun search_hides_rows_but_keeps_the_open_plant() = withGraph(PORTRAIT) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        onAllNodes(hasSetTextAction())[0].performTextReplacement("Cac")
        waitUntilDoesNotExist(card("Fern"), TIMEOUT)
        assertExists(card("Cactus"))
        assertExists(DETAIL)
        assertMissing(hasText("Select a plant"))
    }

    @Test
    fun watering_in_the_list_updates_the_open_detail() = withGraph(PORTRAIT) { fixture ->
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        val before = detailTexts()
        node(hasContentDescription("Water plant Fern") and inPane(LIST_PANE_TAG)).let { button ->
            onNode(SemanticsMatcher("water button") { it.id == button.id }).performTouchInput { click(center) }
        }
        waitUntil(timeoutMillis = TIMEOUT) { fixture.server.patches.toList() == listOf("fern") }
        waitUntil(timeoutMillis = TIMEOUT) { detailTexts() != before }
        assertExists(card("Fern") and isSelected())
    }

    // ── Single watering keeps the scroll position in the list pane (VAL-CROSS-017) ──

    @Test
    fun list_pane_keeps_its_first_slot_after_a_single_watering() = wateringKeepsTheFirstSlot(LayoutMode.List)

    @Test
    fun card_pane_keeps_its_first_slot_after_a_single_watering() = wateringKeepsTheFirstSlot(LayoutMode.Card)

    @Test
    fun grid_pane_keeps_its_first_slot_after_a_single_watering() = wateringKeepsTheFirstSlot(LayoutMode.Grid)

    private fun wateringKeepsTheFirstSlot(mode: LayoutMode) {
        val many = List(MANY) { index ->
            plant("p$index", today.minus(MANY + 6 - index, DateTimeUnit.DAY).toString(), name = many(index))
        }
        withGraph(PORTRAIT, plants = many, mode = mode) { fixture ->
            waitUntilAtLeastOneExists(card(many(0)), TIMEOUT)
            click(card(many(1)))
            waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
            val first = firstCard()
            assertEquals("Open plant card ${many(0)}", first.description())
            // Read now: a semantics node reports its current position, and this plant is about to move away.
            val before = first.positionInRoot
            onNode(hasContentDescription("Water plant ${many(0)}") and inPane(LIST_PANE_TAG)).performTouchInput { click(center) }
            waitUntil(timeoutMillis = TIMEOUT) { fixture.server.patches.toList() == listOf("p0") }
            waitUntil(timeoutMillis = TIMEOUT) { firstCard().description() == "Open plant card ${many(1)}" }
            waitForIdle()
            val after = firstCard().positionInRoot
            assertTrue(
                abs(after.x - before.x) <= 1f && abs(after.y - before.y) <= 1f,
                "$mode: first slot moved from $before to $after",
            )
            assertExists(card(many(1)) and isSelected())
        }
    }

    // ── Window class change (VAL-TAB-011) ──

    @Test
    fun widening_the_window_moves_the_open_plant_into_the_detail_pane() = withGraph(LANDSCAPE, prepare = { width = 384f }) { fixture ->
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        waitUntilDoesNotExist(card("Fern"), TIMEOUT)

        fixture.width = 800f
        waitUntilAtLeastOneExists(card("Fern") and isSelected(), TIMEOUT)
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        assertTwoPanes(windowWidth = 800f)
        // No plant route is left on top: the detail's back button ends on the placeholder.
        clickDescribed("Back")
        waitUntilAtLeastOneExists(hasText("Select a plant"), TIMEOUT)
        assertExists(card("Fern"))
    }

    @Test
    fun narrowing_the_window_opens_the_selected_plant_full_screen() = withGraph(LANDSCAPE, prepare = { width = 800f }) { fixture ->
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(card("Fern") and isSelected(), TIMEOUT)

        fixture.width = 384f
        waitUntilDoesNotExist(card("Fern"), TIMEOUT)
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        assertMissing(hasText("Select a plant"))
        // Back leaves the detail for the dashboard, and the plant is not reopened.
        clickDescribed("Back")
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        waitForIdle()
        assertMissing(DETAIL)
    }

    @Test
    fun narrowing_without_a_selection_stays_on_the_dashboard() = withGraph(LANDSCAPE, prepare = { width = 800f }) { fixture ->
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        fixture.width = 384f
        waitUntilDoesNotExist(hasText("Select a plant"), TIMEOUT)
        waitForIdle()
        assertExists(card("Fern"))
        assertMissing(DETAIL)
    }

    @Test
    fun widening_and_narrowing_again_keeps_one_detail_on_the_stack() = withGraph(LANDSCAPE, prepare = { width = 384f }) { fixture ->
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        for (width in listOf(800f, 384f, 1280f, 384f)) {
            fixture.width = width
            waitForIdle()
            waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        }
        waitUntilDoesNotExist(card("Fern"), TIMEOUT)
        clickDescribed("Back")
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        waitForIdle()
        assertMissing(DETAIL)
    }

    // ── Deep links (VAL-TAB-012) ──

    @Test
    fun deep_link_on_a_tablet_selects_the_plant_in_the_detail_pane() = withGraph(PORTRAIT) { fixture ->
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        fixture.pendingPlantId = "cactus"
        waitUntilAtLeastOneExists(card("Cactus") and isSelected(), TIMEOUT)
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        assertEquals(1, fixture.consumed)
        assertTwoPanes(windowWidth = 800f)
        clickDescribed("Back")
        waitUntilAtLeastOneExists(hasText("Select a plant"), TIMEOUT)
        assertExists(card("Cactus"))
    }

    @Test
    fun cold_start_deep_link_on_a_tablet_selects_the_plant() = withGraph(PORTRAIT, prepare = { pendingPlantId = "fern" }) { fixture ->
        waitUntilAtLeastOneExists(card("Fern") and isSelected(), TIMEOUT)
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        assertEquals(1, fixture.consumed)
    }

    @Test
    fun deep_link_replaces_the_plant_open_in_the_detail_pane() = withGraph(PORTRAIT) { fixture ->
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(card("Fern") and isSelected(), TIMEOUT)
        fixture.pendingPlantId = "cactus"
        waitUntilAtLeastOneExists(card("Cactus") and isSelected(), TIMEOUT)
        assertMissing(card("Fern") and isSelected())
    }

    @Test
    fun deep_link_to_an_unknown_plant_on_a_tablet_shows_not_found_in_the_pane() = withGraph(PORTRAIT) { fixture ->
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        fixture.pendingPlantId = "gone"
        waitUntilAtLeastOneExists(hasText("Plant not found"), TIMEOUT)
        assertEquals(1, fixture.consumed)
        assertExists(card("Fern"))
        assertTwoPanes(windowWidth = 800f)
    }

    @Test
    fun deep_link_on_a_phone_opens_the_plant_full_screen() = withGraph(PHONE) { fixture ->
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        fixture.pendingPlantId = "cactus"
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        waitUntilDoesNotExist(card("Fern"), TIMEOUT)
        assertEquals(1, fixture.consumed)
        clickDescribed("Back")
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        waitForIdle()
        assertMissing(DETAIL)
    }

    // ── Account switch (VAL-TAB-014) ──

    @Test
    fun another_account_starts_without_a_selection() = withGraph(
        PORTRAIT,
        otherPlants = listOf(plant("aloe", today.toString(), name = "Aloe")),
    ) { fixture ->
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)

        fixture.userId = "25"
        waitUntilAtLeastOneExists(card("Aloe"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Select a plant"), TIMEOUT)
        assertMissing(DETAIL)
        assertMissing(card("Fern"))
        assertMissing(hasText("Plant not found"))

        // Back in the first account the old selection is not restored either.
        fixture.userId = USER
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        waitForIdle()
        assertExists(hasText("Select a plant"))
        assertMissing(DETAIL)
    }

    // ── Wide-window sizes (VAL-TAB-016) ──

    private fun gridPlants() = (1..5).map { plant("p$it", today.toString(), frequency = 30, name = many(it)) }

    private fun ComposeUiTest.gridCells(): List<SemanticsNode> =
        onAllNodes(hasContentDescription("Open plant card ", substring = true)).fetchSemanticsNodes()

    @Test
    fun search_text_survives_recreation() = withGraph(LANDSCAPE, plants = listOf(fern, cactus)) { fixture ->
        waitUntilAtLeastOneExists(card("Cactus"), TIMEOUT)
        onNode(hasSetTextAction()).performTextInput("fer")
        waitUntil(timeoutMillis = TIMEOUT) { onAllNodes(card("Cactus")).fetchSemanticsNodes().isEmpty() }

        fixture.recreation!!.recreate()

        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        waitUntilAtLeastOneExists(hasSetTextAction() and hasText("fer"), TIMEOUT)
        assertMissing(card("Cactus"))
    }

    @Test
    fun phone_grid_keeps_three_columns() = withGraph(PHONE, plants = gridPlants(), mode = LayoutMode.Grid) {
        waitUntilAtLeastOneExists(card(many(5)), TIMEOUT)
        val cells = gridCells()
        val firstRow = cells.filter { it.boundsInRoot.top == cells.minOf { cell -> cell.boundsInRoot.top } }
        assertEquals(3, firstRow.size, "cells in the first row")
        // 384 dp minus 2 × 16 dp padding and 2 × 12 dp gaps, in three.
        for (cell in cells) assertTrue(abs(cell.boundsInRoot.width - 109.33f) < 1f, "cell ${cell.boundsInRoot.width} dp")
    }

    @Test
    fun tablet_grid_cells_are_between_140_and_280_dp() {
        for (size in listOf(PORTRAIT, LANDSCAPE)) {
            withGraph(size, plants = gridPlants(), mode = LayoutMode.Grid) {
                waitUntilAtLeastOneExists(card(many(5)), TIMEOUT)
                val pane = node(hasTestTag(LIST_PANE_TAG)).boundsInRoot
                val cells = gridCells()
                assertEquals(5, cells.size)
                for (cell in cells) {
                    val bounds = cell.boundsInRoot
                    assertTrue(bounds.width >= 140f && bounds.width < 280f, "$size: cell ${bounds.width} dp")
                    assertTrue(bounds.left >= pane.left && bounds.right <= pane.right, "$size: cell inside the list pane")
                }
                val firstRow = cells.filter { it.boundsInRoot.top == cells.minOf { cell -> cell.boundsInRoot.top } }
                assertEquals(2, firstRow.size, "$size: cells in the first row")
            }
        }
    }

    @Test
    fun tablet_card_fits_the_list_pane() {
        for (size in listOf(PORTRAIT, LANDSCAPE)) {
            withGraph(size, mode = LayoutMode.Card) {
                waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
                val pane = node(hasTestTag(LIST_PANE_TAG)).boundsInRoot
                val fern = node(card("Fern")).boundsInRoot
                assertTrue(fern.width <= 420f, "$size: card ${fern.width} dp wide")
                assertTrue(fern.height <= pane.height, "$size: card ${fern.height} dp tall in a ${pane.height} dp pane")
                assertTrue(fern.top >= pane.top && fern.bottom <= pane.bottom, "$size: first card fully on screen")
            }
        }
    }

    @Test
    fun landscape_detail_header_takes_at_most_40_percent_of_the_window() = withGraph(LANDSCAPE) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        val header = node(hasTestTag("plantDetail_headerPhoto")).boundsInRoot
        val pane = node(hasTestTag(DETAIL_PANE_TAG)).boundsInRoot
        assertEquals(pane.width, header.width, "header spans the detail pane")
        assertTrue(header.height <= 320f, "header ${header.height} dp tall in an 800 dp window")
        assertTrue(header.height >= 288f, "header ${header.height} dp tall: capped, not collapsed")
        // Name and the water button are on screen without scrolling.
        val name = node(hasTestTag("plantDetail_name")).boundsInRoot
        assertTrue(name.top >= header.top && name.bottom <= header.bottom, "name inside the header")
        val water = onAllNodes(hasContentDescription("Water plant Fern"), useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.boundsInRoot }
            .filter { it.left >= pane.left }
        assertEquals(1, water.size, "water action in the detail pane")
        assertTrue(water[0].height > 0f && water[0].bottom <= pane.bottom, "water action on screen: ${water[0]}")
    }

    @Test
    fun portrait_detail_header_keeps_its_4_to_3_shape() = withGraph(PORTRAIT) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        val header = node(hasTestTag("plantDetail_headerPhoto")).boundsInRoot
        assertTrue(abs(header.height - header.width * 0.75f) <= 1f, "header ${header.width} × ${header.height}")
    }

    @Test
    fun phone_detail_header_keeps_its_4_to_3_shape() = withGraph(PHONE) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        val header = node(hasTestTag("plantDetail_headerPhoto")).boundsInRoot
        assertEquals(384f, header.width)
        assertEquals(288f, header.height)
        assertEquals(344, node(hasTestTag("timeline_section")).size.width, "body keeps the phone width")
    }

    @Test
    fun landscape_detail_body_is_a_centred_readable_column() = withGraph(LANDSCAPE) {
        waitUntilAtLeastOneExists(card("Fern"), TIMEOUT)
        click(card("Fern"))
        waitUntilAtLeastOneExists(DETAIL, TIMEOUT)
        val pane = node(hasTestTag(DETAIL_PANE_TAG)).boundsInRoot
        // Position and size, not boundsInRoot: the section sits below the fold, where the bounds are clipped to nothing.
        val section = node(hasTestTag("timeline_section"))
        val left = section.positionInRoot.x
        val width = section.size.width.toFloat()
        assertEquals(560f, width, "600 dp column minus 2 × 20 dp padding")
        assertTrue(abs((left - pane.left) - (pane.right - left - width)) <= 2f, "centred in the detail pane")
    }

    // ── Helpers ──

    private fun ComposeUiTest.assertTwoPanes(windowWidth: Float) {
        val list = node(hasTestTag(LIST_PANE_TAG)).boundsInRoot
        val divider = node(hasTestTag(DIVIDER_TAG)).boundsInRoot
        val detail = node(hasTestTag(DETAIL_PANE_TAG)).boundsInRoot
        assertEquals(0f, list.left, "list pane starts at the window edge")
        assertTrue(list.width in 360f..400f, "list pane ${list.width} dp wide")
        assertEquals(list.right, divider.left, "divider follows the list pane")
        assertTrue(divider.width in 0.5f..2f, "divider ${divider.width} dp wide")
        assertEquals(divider.right, detail.left, "detail pane follows the divider")
        assertEquals(windowWidth, detail.right, "detail pane ends at the window edge")
        assertEquals(list.height, detail.height, "panes are equally tall")
    }

    private fun ComposeUiTest.node(matcher: SemanticsMatcher): SemanticsNode {
        val nodes = onAllNodes(matcher).fetchSemanticsNodes()
        assertEquals(1, nodes.size, "nodes for ${matcher.description}")
        return nodes.single()
    }

    private fun ComposeUiTest.assertExists(matcher: SemanticsMatcher) =
        assertTrue(onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty(), "expected ${matcher.description}")

    private fun ComposeUiTest.assertMissing(matcher: SemanticsMatcher) =
        assertTrue(onAllNodes(matcher).fetchSemanticsNodes().isEmpty(), "unexpected ${matcher.description}")

    private fun ComposeUiTest.click(matcher: SemanticsMatcher) {
        onAllNodes(matcher and hasClickAction())[0].performSemanticsAction(SemanticsActions.OnClick)
    }

    /** Icon buttons carry their label as an unmerged contentDescription. */
    private fun ComposeUiTest.clickDescribed(label: String) {
        val matcher = hasClickAction() and hasContentDescription(label)
        waitUntil(timeoutMillis = TIMEOUT) { onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(matcher, useUnmergedTree = true)[0].performSemanticsAction(SemanticsActions.OnClick)
    }

    /** Dialog nodes come later in the tree than the screen behind them. */
    private fun ComposeUiTest.clickLast(matcher: SemanticsMatcher) {
        val count = onAllNodes(matcher).fetchSemanticsNodes().size
        check(count > 0) { "no nodes for ${matcher.description}" }
        onAllNodes(matcher)[count - 1].performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun ComposeUiTest.firstCard(): SemanticsNode =
        onAllNodes(hasContentDescription("Open plant card ", substring = true))
            .fetchSemanticsNodes()
            .filter { it.boundsInRoot.height > 0f }
            .minWith(compareBy({ it.positionInRoot.y }, { it.positionInRoot.x }))

    private fun ComposeUiTest.detailTexts(): List<String> =
        onAllNodes(inPane(DETAIL_PANE_TAG)).fetchSemanticsNodes()
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
            .map { it.text }

    private fun SemanticsNode.description(): String? =
        config.getOrNull(SemanticsProperties.ContentDescription)?.singleOrNull()

    private fun inPane(tag: String) = SemanticsMatcher("inside $tag") { node ->
        generateSequence(node.parent) { it.parent }.any { it.config.getOrNull(SemanticsProperties.TestTag) == tag }
    }

    private fun card(name: String) = hasContentDescription("Open plant card $name")

    private fun many(index: Int) = "Fern ${index.toString().padStart(2, '0')}"

    private companion object {
        const val TIMEOUT = 10_000L
        const val MANY = 24
        const val LIST_PANE_TAG = "dashboard_list_pane"
        const val DETAIL_PANE_TAG = "dashboard_detail_pane"
        const val DIVIDER_TAG = "dashboard_pane_divider"
        val PORTRAIT = Size(800f, 1280f)
        val LANDSCAPE = Size(1280f, 800f)
        val PHONE = Size(384f, 800f)

        /** A label only the plant detail shows. */
        val DETAIL = hasText("Last watered:", substring = true)
    }
}
