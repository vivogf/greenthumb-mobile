package site.xmpp.greenthumb.ui.screens.dashboard

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import site.xmpp.greenthumb.core.network.GreenThumbApi
import site.xmpp.greenthumb.core.network.InsertPlantDto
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
import site.xmpp.greenthumb.ui.components.pickerToday
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme
import site.xmpp.greenthumb.ui.theme.Motion

/**
 * VAL-CROSS-017: при одиночном поливе первый слот не уезжает вслед за ключом растения.
 * VAL-CROSS-018: здоровая карточка не держит место под кнопку полива.
 */
@OptIn(ExperimentalTestApi::class)
class DashboardWaterScrollTest {
    private val today = pickerToday()

    private inner class Server(
        dueCount: Int = PLANT_COUNT,
        replyFrequency: Int = 7,
        val reject: Boolean = false,
    ) {
        // Даты и частоты разные, поэтому порядок не зависит от порядка строк в Room.
        @Volatile var plants = List(PLANT_COUNT) { index ->
            if (index < dueCount) {
                val lastWatered = today.minus(dueCount + 6 - index, DateTimeUnit.DAY)
                plant("p$index", lastWatered.toString(), name = name(index))
            } else {
                plant("p$index", today.toString(), frequency = index + 10, name = name(index))
            }
        }
        val patches = CopyOnWriteArrayList<String>()
        val failedPatches = CopyOnWriteArrayList<String>()
        val releaseReply = CompletableDeferred<Unit>()
        val getStarted = CompletableDeferred<Unit>()
        @Volatile var releaseGet: CompletableDeferred<Unit>? = null
        @Volatile var patchOffline = false
        @Volatile var addOffline = false
        var addedPlant = plants.first()
        val handler: MockRequestHandler = { request ->
            val path = request.url.encodedPath
            when {
                request.method == HttpMethod.Get && path == "/api/plants" -> {
                    releaseGet?.let {
                        getStarted.complete(Unit)
                        it.await()
                    }
                    ok(plantsJson(plants))
                }
                request.method == HttpMethod.Post && path == "/api/plants" -> {
                    if (addOffline) throw IOException("fixture offline")
                    plants = plants + addedPlant
                    ok(plantJson(addedPlant))
                }
                request.method == HttpMethod.Patch -> {
                    val id = path.substringAfterLast('/')
                    if (patchOffline) {
                        failedPatches += id
                        throw IOException("fixture offline")
                    }
                    val date = Json.parseToJsonElement(requestBody(request.body)!!).jsonObject
                        .getValue("last_watered_date").jsonPrimitive.content
                    patches += id
                    releaseReply.await()
                    if (reject) {
                        respond("{}", HttpStatusCode.BadRequest)
                    } else {
                        val updated = plants.single { it.id == id }
                            .copy(lastWateredDate = date, waterFrequencyDays = replyFrequency)
                        plants = plants.map { if (it.id == id) updated else it }
                        ok(plantJson(updated))
                    }
                }
                else -> respond("{}", HttpStatusCode.NotFound)
            }
        }
    }

    @Test
    fun list_at_top_keeps_its_slot() = waterFirst(LayoutMode.List, scrolled = false)

    @Test
    fun list_partly_scrolled_keeps_its_slot() = waterFirst(LayoutMode.List, scrolled = true)

    @Test
    fun card_at_top_keeps_its_slot() = waterFirst(LayoutMode.Card, scrolled = false)

    @Test
    fun card_partly_scrolled_keeps_its_slot() = waterFirst(LayoutMode.Card, scrolled = true)

    @Test
    fun grid_at_top_keeps_its_slot() = waterFirst(LayoutMode.Grid, scrolled = false)

    @Test
    fun grid_partly_scrolled_keeps_its_slot() = waterFirst(LayoutMode.Grid, scrolled = true)

    @Test
    fun list_dragged_one_row_before_the_write_lands_keeps_the_next_plant_on_top() = dragOneRowBeforeTheWriteLands(LayoutMode.List)

    @Test
    fun card_dragged_one_row_before_the_write_lands_keeps_the_next_plant_on_top() = dragOneRowBeforeTheWriteLands(LayoutMode.Card)

    @Test
    fun grid_dragged_one_row_before_the_write_lands_keeps_the_next_plant_on_top() = dragOneRowBeforeTheWriteLands(LayoutMode.Grid)

    @Test
    fun list_refusal_after_scrolling_two_rows_keeps_the_plant_on_top() = refusalAfterScrollKeepsTheTopPlant(LayoutMode.List)

    @Test
    fun card_refusal_after_scrolling_two_rows_keeps_the_plant_on_top() = refusalAfterScrollKeepsTheTopPlant(LayoutMode.Card)

    @Test
    fun grid_refusal_after_scrolling_two_rows_keeps_the_top_row() = refusalAfterScrollKeepsTheTopPlant(LayoutMode.Grid)

    @Test
    fun list_tap_still_sends_its_patch_when_the_row_leaves_during_the_press_lead() = pressLeadSurvivesRowRemoval(LayoutMode.List)

    @Test
    fun card_tap_still_sends_its_patch_when_the_row_leaves_during_the_press_lead() = pressLeadSurvivesRowRemoval(LayoutMode.Card)

    @Test
    fun grid_tap_still_sends_its_patch_when_the_row_leaves_during_the_press_lead() = pressLeadSurvivesRowRemoval(LayoutMode.Grid)

    @Test
    fun list_clipped_top_button_does_not_scroll_on_tap() = clippedTopButtonHoldsStillOnTap(LayoutMode.List)

    @Test
    fun card_clipped_top_button_does_not_scroll_on_tap() = clippedTopButtonHoldsStillOnTap(LayoutMode.Card)

    @Test
    fun grid_clipped_top_button_does_not_scroll_on_tap() = clippedTopButtonHoldsStillOnTap(LayoutMode.Grid)

    @Test
    fun late_server_reorder_keeps_the_position_the_user_scrolled_to() {
        val server = Server(dueCount = 8, replyFrequency = 60)
        withDashboard(LayoutMode.List, server) { box ->
            val before = firstSlot(0).positionInRoot
            tapWater(0)
            assertSlot(1, before.x, before.y, "optimistic write")

            // Пока PATCH ждёт ответа, прокручиваем к уже политому растению.
            scrollPartlyPast(7, 0)
            val scrolled = firstSlot(0).positionInRoot
            waitUntilAtLeastOneExists(hasText("7 days left"), TIMEOUT)
            server.releaseReply.complete(Unit)
            waitUntilDoesNotExist(hasText("7 days left"), TIMEOUT)
            assertSlot(8, scrolled.x, scrolled.y, "server changed the watering interval")
            assertEquals(60, runBlocking { box.repo.currentPlants().single { it.id == "p0" }.waterFrequencyDays })
        }
    }

    @Test
    fun a_refusal_restores_the_plant_to_the_first_slot_without_scrolling() {
        val server = Server(reject = true)
        withDashboard(LayoutMode.List, server) {
            val before = firstSlot(0).positionInRoot
            tapWater(0)
            assertSlot(1, before.x, before.y, "optimistic write")
            server.releaseReply.complete(Unit)
            waitUntilAtLeastOneExists(waterButton(0), TIMEOUT)
            assertSlot(0, before.x, before.y, "rolled back")
            assertEquals(listOf("p0"), server.patches)
        }
    }

    @Test
    fun external_refresh_still_follows_the_first_plant_by_key() {
        val server = Server()
        withDashboard(LayoutMode.List, server) { box ->
            val before = firstSlot(0).positionInRoot
            server.plants = server.plants.map {
                if (it.id == "p0") it.copy(lastWateredDate = today.minus(14, DateTimeUnit.DAY).toString()) else it
            }
            runBlocking { box.repo.refresh() }
            waitUntilAtLeastOneExists(hasText("7 days overdue"), TIMEOUT)
            assertSlot(0, before.x, before.y, "external reorder follows the existing key")
            assertTrue(server.patches.isEmpty())
        }
    }

    @Test
    fun a_refresh_that_wins_the_queue_still_follows_the_key() {
        val server = Server(dueCount = 8)
        withDashboard(LayoutMode.List, server) { box ->
            val before = firstSlot(0).positionInRoot
            val unblock = CompletableDeferred<Unit>()
            server.releaseGet = unblock
            val refresh = CompletableFuture.runAsync { runBlocking { box.repo.refresh() } }
            try {
                waitUntil(timeoutMillis = TIMEOUT) { server.getStarted.isCompleted }
                onNode(waterButton(0)).performTouchInput { click(center) }
                mainClock.advanceTimeBy(Motion.WaterPressLeadMs.toLong() + 32)
                server.plants = server.plants.map { if (it.id == "p0") it.copy(lastWateredDate = today.toString()) else it }
                unblock.complete(Unit)
                waitUntil(timeoutMillis = TIMEOUT) { refresh.isDone && server.patches == listOf("p0") }
                refresh.get()
                waitUntilAtLeastOneExists(hasText("7 days left"), TIMEOUT)
                assertSlot(0, before.x, before.y, "GET, not the queued tap, moved this plant")
            } finally {
                unblock.complete(Unit)
            }
        }
    }

    @Test
    fun replaying_the_dashboard_tap_keeps_the_partly_clipped_slot() {
        val server = Server(dueCount = 8, replyFrequency = 60).apply { patchOffline = true }
        withDashboard(LayoutMode.List, server) { box ->
            tapWater(0)
            waitUntil(timeoutMillis = TIMEOUT) { server.failedPatches == listOf("p0") }
            scrollPartlyPast(7, 0)
            val before = firstSlot(0).positionInRoot
            waitUntilAtLeastOneExists(hasText("7 days left"), TIMEOUT)
            server.patchOffline = false
            server.releaseReply.complete(Unit)
            runBlocking { box.repo.replayPending() }
            waitUntilDoesNotExist(hasText("7 days left"), TIMEOUT)
            assertSlot(8, before.x, before.y, "acknowledged replay")
            assertEquals(listOf("p0"), server.patches)
        }
    }

    @Test
    fun replay_refusal_does_not_scroll_past_the_restored_first_plant() {
        val server = Server(reject = true).apply { patchOffline = true }
        withDashboard(LayoutMode.List, server) { box ->
            val before = firstSlot(0).positionInRoot
            tapWater(0)
            waitUntil(timeoutMillis = TIMEOUT) { server.failedPatches == listOf("p0") }
            assertSlot(1, before.x, before.y, "queued watering")
            server.patchOffline = false
            server.releaseReply.complete(Unit)
            runBlocking { box.repo.replayPending() }
            assertEquals(server.plants.first().lastWateredDate, runBlocking {
                box.repo.currentPlants().single { it.id == "p0" }.lastWateredDate
            }, "the row was restored in Room")
            waitUntilAtLeastOneExists(waterButton(0), TIMEOUT)
            assertSlot(0, before.x, before.y, "replay rollback")
            assertEquals(listOf("p0"), server.patches)
        }
    }

    @Test
    fun the_patch_of_a_newly_synced_plant_uses_its_server_key_for_the_hold() {
        val server = Server(dueCount = 8, replyFrequency = 60).apply {
            addOffline = true
            plants = plants.drop(1)
        }
        val original = server.addedPlant
        withDashboard(LayoutMode.List, server, seed = { box ->
            box.repo.addOrQueue(InsertPlantDto(
                name = original.name,
                location = original.location,
                waterFrequencyDays = original.waterFrequencyDays,
                lastWateredDate = original.lastWateredDate,
            ))
        }) {
            server.addOffline = false
            onNode(waterButton(0)).performTouchInput { click(center) }
            waitUntil(timeoutMillis = TIMEOUT) { server.patches == listOf("p0") }
            onNodeWithTag("dashboard_plants").performScrollToIndex(0)
            waitUntilAtLeastOneExists(waterButton(0), TIMEOUT)
            val before = firstSlot(0).positionInRoot
            server.releaseReply.complete(Unit)
            waitUntilDoesNotExist(waterButton(0), TIMEOUT)
            assertSlot(1, before.x, before.y, "acknowledged server id")
        }
    }

    @Test
    fun healthy_card_in_all_is_as_tall_as_under_the_healthy_filter() {
        withDashboard(LayoutMode.Card, Server(dueCount = 2)) {
            val dueHeight = firstSlot(0).size.height
            onNodeWithTag("dashboard_plants").performScrollToIndex(2)
            val inAll = firstSlot(2).size.height
            assertTrue(onAllNodes(waterButton(2)).fetchSemanticsNodes().isEmpty(), "no action on healthy card")
            onNode(hasClickAction() and hasText("Healthy")).performTouchInput { click(center) }
            waitForIdle()
            assertTrue(onAllNodes(card(0)).fetchSemanticsNodes().isEmpty(), "the Healthy filter hides due plants")
            assertEquals(firstSlot(2).size.height, inAll, "healthy card height in All")
            assertTrue(inAll < dueHeight, "healthy card $inAll is shorter than due card $dueHeight")
        }
    }

    @Test
    fun card_at_top_hands_its_slot_to_a_shorter_healthy_card() = lastDueCardHandsItsSlotOver(scrollPx = 0f)

    @Test
    fun card_partly_scrolled_hands_its_slot_to_a_shorter_healthy_card() = lastDueCardHandsItsSlotOver(scrollPx = 12f)

    @Test
    fun card_refusal_returns_the_plant_to_the_top_slot_without_scrolling() {
        val server = lastDueServer(dueCount = 1, reject = true)
        withDashboard(LayoutMode.Card, server) {
            val before = firstSlot(0).positionInRoot
            val dueHeight = firstSlot(0).size.height
            tapWater(0)
            assertSlot(1, before.x, before.y, "optimistic write")
            assertTrue(firstSlot(1).size.height < dueHeight, "healthy successor is shorter than the due card")
            server.releaseReply.complete(Unit)
            waitUntilAtLeastOneExists(waterButton(0), TIMEOUT)
            assertSlot(0, before.x, before.y, "rolled back")
            assertEquals(dueHeight, firstSlot(0).size.height, "the button space is back")
            assertEquals(listOf("p0"), server.patches)
        }
    }

    /**
     * Глубоко обрезанная карточка последнего растения к поливу: от неё виден край в 30 px, а здоровая
     * карточка, которая встаёт на её место, ниже на место кнопки и целиком уходит за верх. Строки в окне
     * поднимаются не больше, чем на высоту убранного места кнопки, и ответ сервера их больше не двигает.
     */
    @Test
    fun a_deeply_clipped_card_shifts_the_view_by_no_more_than_the_button_space() {
        val server = lastDueServer()
        withDashboard(LayoutMode.Card, server) { box ->
            val list = onNodeWithTag("dashboard_plants")
            list.performScrollToIndex(6)
            val offset = firstSlot(6).size.height - 30f
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, offset) }
            assertTrue(firstSlot(6).boundsInRoot.height <= 31f)
            mainClock.autoAdvance = false
            onNode(waterButton(6)).performTouchInput { click(center) }
            // Skiko может доскроллить обрезанную кнопку при фокусе ещё до полива.
            mainClock.advanceTimeBy(Motion.WaterPressLeadMs.toLong() / 2)
            val buttonSpace = firstSlot(6).size.height - onNode(card(7)).fetchSemanticsNode().size.height
            assertTrue(buttonSpace > 30, "the 30 px sliver is less than the button space, so the successor leaves the window")
            val before = onNode(card(7)).fetchSemanticsNode().positionInRoot.y
            assertTrue(server.patches.isEmpty())
            mainClock.autoAdvance = true
            waitUntilDoesNotExist(waterButton(6), TIMEOUT)
            waitForIdle()
            // Второй ряд окна до полива — Fern 07, после полива на его месте Fern 08.
            val after = onNode(card(8)).fetchSemanticsNode().positionInRoot.y
            assertTrue(before - after in -1f..buttonSpace + 1f, "moved ${before - after} px, button space $buttonSpace px")
            assertTrue(onAllNodes(waterButton(7)).fetchSemanticsNodes().isEmpty(), "no action on healthy card")

            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            waitForIdle()
            val replied = onNode(card(8)).fetchSemanticsNode().positionInRoot.y
            assertTrue(abs(replied - after) <= 1f, "server reply moved the view by ${replied - after} px")
            assertEquals(listOf("p6"), server.patches, "one PATCH for one tap")
        }
    }

    /**
     * Список докручен до конца. Политая карточка теряет место кнопки, список становится короче, и окно
     * прижимается к новому концу: строки опускаются не больше, чем на убранное место кнопки, и ответ
     * сервера их больше не двигает. Без запаса высоты этот сдвиг не убрать.
     */
    @Test
    fun at_the_list_end_a_watered_card_shifts_the_view_by_no_more_than_the_button_space() {
        val server = Server()
        withDashboard(LayoutMode.Card, server) { box ->
            val last = PLANT_COUNT - 1
            val list = onNodeWithTag("dashboard_plants")
            list.performScrollToIndex(last)
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5_000f) }
            waitForIdle()
            val dueHeight = onNode(card(last)).fetchSemanticsNode().size.height
            val before = onNode(card(last - 1)).fetchSemanticsNode().positionInRoot.y
            onNode(waterButton(last)).performTouchInput { click(center) }
            waitUntilDoesNotExist(waterButton(last), TIMEOUT)
            waitForIdle()
            val buttonSpace = dueHeight - onNode(card(last)).fetchSemanticsNode().size.height
            assertTrue(buttonSpace > 0, "watered card lost its button space")
            val after = onNode(card(last - 1)).fetchSemanticsNode().positionInRoot.y
            assertTrue(after - before in -1f..buttonSpace + 1f, "moved ${after - before} px, button space $buttonSpace px")

            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            waitForIdle()
            val replied = onNode(card(last - 1)).fetchSemanticsNode().positionInRoot.y
            assertTrue(abs(replied - after) <= 1f, "server reply moved the view by ${replied - after} px")
            assertEquals(listOf("p$last"), server.patches, "one PATCH for one tap")
        }
    }

    @Test
    fun list_at_the_list_end_watering_the_last_row_keeps_the_view_still() = listEndStaysStill(LayoutMode.List, tapLast = true)

    @Test
    fun list_at_the_list_end_watering_an_upper_row_keeps_the_view_still() = listEndStaysStill(LayoutMode.List, tapLast = false)

    @Test
    fun grid_at_the_list_end_watering_the_last_cell_keeps_the_view_still() = listEndStaysStill(LayoutMode.Grid, tapLast = true)

    @Test
    fun grid_at_the_list_end_watering_an_upper_cell_keeps_the_view_still() = listEndStaysStill(LayoutMode.Grid, tapLast = false)

    @Test
    fun watering_the_second_grid_cell_leaves_the_first_cell_still() {
        val server = Server()
        withDashboard(LayoutMode.Grid, server) { box ->
            val before = firstSlot(0).positionInRoot
            tapWater(1)
            assertSlot(0, before.x, before.y, "non-anchor tap")
            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            assertSlot(0, before.x, before.y, "server reply")
        }
    }

    @Test
    fun list_watering_the_second_row_leaves_the_first_row_still() {
        val server = Server()
        withDashboard(LayoutMode.List, server) { box ->
            val before = firstSlot(0).positionInRoot
            tapWater(1)
            assertSlot(0, before.x, before.y, "non-anchor tap")
            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            assertSlot(0, before.x, before.y, "server reply")
            assertEquals(listOf("p1"), server.patches, "one PATCH for one tap")
        }
    }

    @Test
    fun card_watering_a_later_card_leaves_the_partly_scrolled_first_card_still() {
        val server = Server()
        withDashboard(LayoutMode.Card, server) { box ->
            // Вторая карточка при нуле прокрутки ниже видимой области. Сдвигаем список: первая карточка
            // остаётся первым видимым слотом и частично уходит за верхний край.
            val fullTop = firstSlot(0).positionInRoot.y
            onNodeWithTag("dashboard_plants").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, CARD_SCROLL_PX) }
            assertTrue(firstSlot(0).positionInRoot.y < fullTop, "first card partly scrolled off")
            // Кнопка второй карточки целиком в окне: иначе фокус при нажатии доскроллит список.
            val window = onNodeWithTag("dashboard_plants").fetchSemanticsNode().boundsInRoot
            assertTrue(onNode(waterButton(1)).fetchSemanticsNode().boundsInRoot.bottom <= window.bottom, "second button inside the window")
            val before = firstSlot(0).positionInRoot
            tapWater(1)
            assertSlot(0, before.x, before.y, "non-anchor tap")
            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            assertSlot(0, before.x, before.y, "server reply")
            assertEquals(listOf("p1"), server.patches, "one PATCH for one tap")
        }
    }

    @Test
    fun needs_water_filter_still_removes_the_watered_row_without_jumping() = needsWaterRemovesFirst(LayoutMode.List)

    // Сдвиг списка на 24 px перед тапом: удаление первой карточки проверяем в смещённом положении.
    @Test
    fun needs_water_filter_still_removes_the_watered_card_without_jumping() = needsWaterRemovesFirst(LayoutMode.Card, scrollPx = 24f)

    @Test
    fun needs_water_filter_still_removes_the_watered_grid_cell_without_jumping() = needsWaterRemovesFirst(LayoutMode.Grid)

    @Test
    fun a_second_tap_while_the_first_patch_waits_keeps_both_reorders_in_place() {
        val server = Server()
        withDashboard(LayoutMode.List, server) { box ->
            val before = firstSlot(0).positionInRoot
            tapWater(0)
            waitUntil(timeoutMillis = TIMEOUT) { server.patches == listOf("p0") }
            assertSlot(1, before.x, before.y, "first tap")

            onNode(waterButton(1)).performTouchInput { click(center) }
            mainClock.advanceTimeBy(300)
            assertEquals(listOf("p0"), server.patches, "second write waits for the first PATCH")
            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { server.patches.size == 2 }
            waitUntilDoesNotExist(waterButton(1), TIMEOUT)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            assertSlot(2, before.x, before.y, "both replies")
            assertEquals(listOf("p0", "p1"), server.patches)
        }
    }

    private fun needsWaterRemovesFirst(mode: LayoutMode, scrollPx: Float = 0f) {
        val server = Server()
        withDashboard(mode, server) { box ->
            onNode(hasText("Water ($PLANT_COUNT)")).performTouchInput { click(center) }
            // Фильтр меняет список: снимаем позицию после того, как раскладка и анимации закончились.
            waitForIdle()
            val rowAtRest = firstSlot(0).positionInRoot.y
            if (scrollPx > 0f) {
                onNodeWithTag("dashboard_plants").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, scrollPx) }
                waitForIdle()
            }
            val before = firstSlot(0).positionInRoot
            assertTrue((rowAtRest - before.y) in (scrollPx - 1f)..(scrollPx + 1f), "the list moved by scrollPx before the tap")
            tapWater(0)
            waitUntilSlotSettles(1, before.x, before.y)
            assertSlot(1, before.x, before.y, "removed from Needs water")
            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            assertSlot(1, before.x, before.y, "server reply")
            assertTrue(onAllNodes(card(0)).fetchSemanticsNodes().isEmpty())
        }
    }

    /**
     * Тап по верхнему растению, затем прокрутка на строку до того, как полив лёг в Room. Политое растение уже
     * выше верха, поэтому экран не держит номер строки: верх ведёт Compose по ключу, как при любом другом поливе.
     * Проверка: после записи в левой верхней позиции растение 01.
     */
    private fun dragOneRowBeforeTheWriteLands(mode: LayoutMode) {
        val server = Server()
        withDashboard(mode, server) { box ->
            val topLeft = firstSlot(0).positionInRoot
            val rowStart = if (mode == LayoutMode.Grid) 3 else 1
            val pitch = onNode(card(rowStart)).fetchSemanticsNode().positionInRoot.y - topLeft.y
            // Запись ложится только после задержки нажатия, поэтому прокрутка успевает раньше полива.
            mainClock.autoAdvance = false
            onNode(waterButton(0)).performTouchInput { click(center) }
            onNodeWithTag("dashboard_plants").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, pitch) }
            mainClock.advanceTimeBy(Motion.WaterPressLeadMs.toLong() + 32)
            mainClock.autoAdvance = true
            // Ждём PATCH, а не исчезновения кнопки: кнопка пропадает и тогда, когда строка ушла из окна.
            waitUntil(timeoutMillis = TIMEOUT) { server.patches == listOf("p0") }
            waitUntilSlotSettles(1, topLeft.x, topLeft.y)
            assertSlot(1, topLeft.x, topLeft.y, "write landed after a one-row drag")
            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            assertSlot(1, topLeft.x, topLeft.y, "server reply")
            assertEquals(listOf("p0"), server.patches, "one PATCH for one tap")
        }
    }

    /**
     * Тап по первому растению, затем прокрутка на два ряда, пока PATCH ждёт ответа. Сервер отказывает: откат
     * ставит растение обратно над экраном, и строка, которую видел пользователь, не должна сдвинуться.
     */
    private fun refusalAfterScrollKeepsTheTopPlant(mode: LayoutMode) {
        val server = Server(reject = true)
        withDashboard(mode, server) { box ->
            tapWater(0)
            waitUntilAtLeastOneExists(hasText("Water (${PLANT_COUNT - 1})"), TIMEOUT)
            // В списке и карточках после двух рядов наверху Fern 03; в сетке — строка с Fern 07.
            val grid = mode == LayoutMode.Grid
            onNodeWithTag("dashboard_plants").performScrollToIndex(if (grid) 6 else 2)
            val edge = topEdge()
            val before = firstSlot(if (grid) 7 else 3).positionInRoot
            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            // Откат виден в UI, когда счётчик «Нужен полив» снова показывает все растения.
            waitUntilAtLeastOneExists(hasText("Water ($PLANT_COUNT)"), TIMEOUT)
            waitForIdle()
            if (grid) {
                assertTrue(abs(topEdge() - edge) <= 1f, "refused watering keeps the top row")
            } else {
                assertSlot(3, before.x, before.y, "refused watering keeps Fern 03 on top")
            }
            assertEquals(listOf("p0"), server.patches, "one PATCH for one tap")
        }
    }

    /**
     * Тап по строке, а до конца паузы нажатия поиск убирает её из списка. Кнопка уходит из композиции,
     * но полив всё равно должен уйти на сервер один раз.
     */
    private fun pressLeadSurvivesRowRemoval(mode: LayoutMode) {
        val server = Server()
        withDashboard(mode, server) { box ->
            mainClock.autoAdvance = false
            onNode(waterButton(0)).performTouchInput { click(center) }
            onNode(hasSetTextAction()).performTextReplacement("Fern 23")
            mainClock.advanceTimeBy(Motion.WaterPressLeadMs.toLong() + 32)
            mainClock.autoAdvance = true
            waitUntil(timeoutMillis = TIMEOUT) { server.patches == listOf("p0") }
            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            assertEquals(listOf("p0"), server.patches, "one PATCH for one tap")
        }
    }

    /**
     * Кнопка полива первого растения обрезана верхним краем окна на 4 px. Тап по ней не сдвигает первый
     * слот до записи: регрессионная проверка, кнопка не должна доскроллить список.
     */
    private fun clippedTopButtonHoldsStillOnTap(mode: LayoutMode) {
        val server = Server()
        withDashboard(mode, server) { box ->
            clipTopButton(4f)
            val before = firstSlot(0).positionInRoot
            mainClock.autoAdvance = false
            onNode(waterButton(0)).performTouchInput { click(center) }
            // Пауза нажатия: запись ещё не ушла, первый слот стоит на месте.
            mainClock.advanceTimeBy(Motion.WaterPressLeadMs.toLong() - 50)
            assertSlot(0, before.x, before.y, "the first slot holds before the write")
            mainClock.autoAdvance = true
            waitUntil(timeoutMillis = TIMEOUT) { server.patches == listOf("p0") }
            waitUntilSlotSettles(1, before.x, before.y)
            assertSlot(1, before.x, before.y, "the next plant takes the clipped slot")
            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            assertSlot(1, before.x, before.y, "server reply")
        }
    }

    /**
     * Прокручивает список, пока кнопка полива первого растения не обрежется верхним краем окна примерно на [clip] px.
     * Прокрутка анимируется: позиции читаем после простоя, иначе попадём на промежуточный кадр.
     */
    private fun ComposeUiTest.clipTopButton(clip: Float) {
        waitForIdle()
        val list = onNodeWithTag("dashboard_plants")
        val window = list.fetchSemanticsNode().boundsInRoot
        val button = onNode(waterButton(0)).fetchSemanticsNode()
        // Прокрутка анимируется кадрами: ведём часы сами и даём анимации дойти до конца.
        mainClock.autoAdvance = false
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, button.positionInRoot.y - window.top + clip) }
        mainClock.advanceTimeBy(2_000)
        mainClock.autoAdvance = true
        waitForIdle()
        // boundsInRoot обрезан окном списка, поэтому верх кнопки берём из позиции (она не обрезается).
        val top = onNode(waterButton(0)).fetchSemanticsNode().positionInRoot.y
        assertTrue(window.top - top >= 1f, "button top $top is not clipped by window top ${window.top}")
    }

    /** Верхний край самой верхней видимой карточки. */
    private fun ComposeUiTest.topEdge(): Float =
        onAllNodes(hasContentDescription("Open plant card ", substring = true))
            .fetchSemanticsNodes()
            .filter { it.boundsInRoot.height > 0f }
            .minOf { it.positionInRoot.y }

    /**
     * Список или сетка докручены до конца. Строки и ячейки при поливе не меняют высоту, поэтому длина
     * списка та же и окно не прижимается к новому концу: верх первого видимого слота и низ последнего
     * стоят на месте после записи и после ответа сервера. [tapLast] — поливаем последнее растение
     * (оно остаётся последним), иначе растение из второго видимого ряда (оно уходит в конец).
     */
    private fun listEndStaysStill(mode: LayoutMode, tapLast: Boolean) {
        val server = Server()
        withDashboard(mode, server) { box ->
            val last = PLANT_COUNT - 1
            val list = onNodeWithTag("dashboard_plants")
            list.performScrollToIndex(last)
            list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5_000f) }
            waitForIdle()
            val window = list.fetchSemanticsNode().boundsInRoot
            val top = visibleCards().first()
            val topIndex = plantIndex(top)
            val target = if (tapLast) last else topIndex + if (mode == LayoutMode.Grid) 3 else 1
            assertTrue(target in (topIndex + 1)..last, "target $target is below the first visible slot $topIndex")
            // Кнопка целиком в окне: иначе фокус при нажатии доскроллит список.
            val button = onNode(waterButton(target)).fetchSemanticsNode()
            assertTrue(button.positionInRoot.y >= window.top && button.positionInRoot.y + button.size.height <= window.bottom, "button inside the window")
            val before = top.positionInRoot
            val bottom = bottomEdge()
            val lastCard = onNode(card(last)).fetchSemanticsNode()
            assertTrue(lastCard.positionInRoot.y + lastCard.size.height <= window.bottom, "the whole last plant is in view: the list is at its end")

            tapWater(target)
            waitForIdle()
            assertSlot(topIndex, before.x, before.y, "optimistic write")
            assertTrue(abs(bottomEdge() - bottom) <= 1f, "optimistic write moved the list end by ${bottomEdge() - bottom} px")
            assertEquals(target, plantIndex(visibleCards().last()), "the watered plant is the last one")

            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            waitForIdle()
            assertSlot(topIndex, before.x, before.y, "server reply")
            assertTrue(abs(bottomEdge() - bottom) <= 1f, "server reply moved the list end by ${bottomEdge() - bottom} px")
            assertEquals(listOf("p$target"), server.patches, "one PATCH for one tap")
        }
    }

    /** Видимые карточки в порядке чтения: сверху вниз, слева направо. */
    private fun ComposeUiTest.visibleCards(): List<SemanticsNode> =
        onAllNodes(hasContentDescription("Open plant card ", substring = true))
            .fetchSemanticsNodes()
            .filter { it.boundsInRoot.height > 0f }
            .sortedWith(compareBy({ it.positionInRoot.y }, { it.positionInRoot.x }))

    private fun ComposeUiTest.bottomEdge(): Float = visibleCards().maxOf { it.positionInRoot.y + it.size.height }

    private fun plantIndex(card: SemanticsNode): Int =
        card.config[SemanticsProperties.ContentDescription].single().substringAfterLast(' ').toInt()

    /** Последнее из [dueCount] растений к поливу после полива уходит в конец списка, за все здоровые. */
    private fun lastDueServer(dueCount: Int = 7, reject: Boolean = false) =
        Server(dueCount = dueCount, replyFrequency = 60, reject = reject).apply {
            plants = plants.map {
                if (it.id == "p${dueCount - 1}") it.copy(
                    lastWateredDate = today.minus(60, DateTimeUnit.DAY).toString(),
                    waterFrequencyDays = 60,
                ) else it
            }
        }

    /**
     * Поливаем последнее растение к поливу в первом видимом слоте. На его место встаёт здоровая карточка
     * без места под кнопку: верх слота не двигается ни после записи, ни после ответа сервера.
     * Следующий ряд поднимается не больше, чем на убранное место кнопки.
     */
    private fun lastDueCardHandsItsSlotOver(scrollPx: Float) {
        val server = lastDueServer()
        withDashboard(LayoutMode.Card, server) { box ->
            val list = onNodeWithTag("dashboard_plants")
            list.performScrollToIndex(6)
            if (scrollPx > 0f) list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, scrollPx) }
            waitForIdle()
            val due = firstSlot(6)
            val before = due.positionInRoot
            val dueHeight = due.size.height
            // Второй ряд до полива — Fern 07, после полива на его месте Fern 08.
            val nextRow = onNode(card(7)).fetchSemanticsNode().positionInRoot.y
            tapWater(6)
            assertSlot(7, before.x, before.y, "optimistic write")
            val buttonSpace = dueHeight - firstSlot(7).size.height
            assertTrue(buttonSpace > 0, "healthy successor is shorter than the due card")
            val movedUp = nextRow - onNode(card(8)).fetchSemanticsNode().positionInRoot.y
            assertTrue(movedUp in 0f..buttonSpace + 1f, "next row moved up $movedUp px, button space $buttonSpace px")

            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            assertSlot(7, before.x, before.y, "server reply")
            assertEquals(listOf("p6"), server.patches, "one PATCH for one tap")

            list.performScrollToIndex(PLANT_COUNT - 1)
            val watered = onNode(card(6)).fetchSemanticsNode()
            assertTrue(watered.boundsInRoot.height > 0f, "watered plant is visible at the end")
            assertTrue(watered.size.height < dueHeight, "watered card lost its button space")
            assertTrue(onAllNodes(waterButton(6)).fetchSemanticsNodes().isEmpty(), "now healthy")
        }
    }

    private fun waterFirst(mode: LayoutMode, scrolled: Boolean) {
        val server = Server()
        withDashboard(mode, server) { box ->
            val anchor = if (!scrolled) 0 else if (mode == LayoutMode.Grid) 3 else 1
            if (scrolled) scrollPartlyPast(anchor, anchor)
            val dueHeight = firstSlot(anchor).size.height
            val before = firstSlot(anchor).positionInRoot
            tapWater(anchor)
            assertSlot(anchor + 1, before.x, before.y, "optimistic write")

            server.releaseReply.complete(Unit)
            waitUntil(timeoutMillis = TIMEOUT) { runBlocking { box.repo.pendingJournal() }.isEmpty() }
            assertSlot(anchor + 1, before.x, before.y, "server reply")
            assertEquals(listOf("p$anchor"), server.patches, "one PATCH for one tap")

            onNodeWithTag("dashboard_plants").performScrollToIndex(PLANT_COUNT - 1)
            val watered = onNode(card(anchor)).fetchSemanticsNode()
            assertTrue(watered.boundsInRoot.height > 0f, "watered plant is visible at the end")
            assertTrue(onAllNodes(waterButton(anchor)).fetchSemanticsNodes().isEmpty(), "now healthy")
            if (mode == LayoutMode.Card) {
                assertTrue(watered.size.height < dueHeight, "watered card lost its button space")
            }
        }
    }

    private fun withDashboard(
        mode: LayoutMode,
        server: Server,
        seed: suspend (RepoHarness) -> Unit = {},
        block: ComposeUiTest.(RepoHarness) -> Unit,
    ) {
        openHarness(
            nowMillis = { Clock.System.now().toEpochMilliseconds() },
            zone = TimeZone.currentSystemDefault(),
            handler = server.handler,
        ).use { box ->
            runBlocking {
                box.repo.refresh()
                seed(box)
            }
            val settings = MemorySettings()
            runBlocking { settings.setLayoutMode(mode) }
            val connectivity = Connectivity(Any())
            val session = SessionManager(MemorySecureStore(), settings, NoHandoffSource, GreenThumbApi(box.client))
            try {
                runSkikoComposeUiTest(size = Size(384f, 800f)) {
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
                    waitUntilAtLeastOneExists(card(0), TIMEOUT)
                    block(box)
                }
            } finally {
                server.releaseReply.complete(Unit)
                connectivity.close()
            }
        }
    }

    private fun ComposeUiTest.tapWater(index: Int) {
        onNode(waterButton(index)).performTouchInput { click(center) }
        waitUntilDoesNotExist(waterButton(index), TIMEOUT)
    }

    private fun ComposeUiTest.scrollPartlyPast(index: Int, plant: Int) {
        val list = onNodeWithTag("dashboard_plants")
        list.performScrollToIndex(index)
        val fullTop = firstSlot(plant).positionInRoot.y
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 12f) }
        assertTrue(firstSlot(plant).positionInRoot.y < fullTop, "start partly clipped")
    }

    private fun ComposeUiTest.firstSlot(index: Int): SemanticsNode {
        val first = onAllNodes(hasContentDescription("Open plant card ", substring = true))
            .fetchSemanticsNodes()
            .filter { it.boundsInRoot.height > 0f }
            .minWithOrNull(compareBy({ it.positionInRoot.y }, { it.positionInRoot.x }))
        assertEquals(listOf("Open plant card ${name(index)}"), first?.config?.get(SemanticsProperties.ContentDescription))
        return checkNotNull(first)
    }

    /** Ждёт, пока перенос карточки [index] дойдёт до [x], [y] с допуском 1 px (анимация размещения). */
    private fun ComposeUiTest.waitUntilSlotSettles(index: Int, x: Float, y: Float) {
        waitUntil(timeoutMillis = TIMEOUT) {
            onAllNodes(card(index)).fetchSemanticsNodes().singleOrNull()?.positionInRoot
                ?.let { abs(it.x - x) <= 1f && abs(it.y - y) <= 1f } == true
        }
    }

    private fun ComposeUiTest.assertSlot(index: Int, x: Float, y: Float, phase: String) {
        val slot = firstSlot(index).positionInRoot
        assertTrue(abs(slot.x - x) <= 1f && abs(slot.y - y) <= 1f, "$phase: expected ($x, $y), got $slot")
    }

    private fun name(index: Int) = "Fern ${index.toString().padStart(2, '0')}"
    private fun card(index: Int) = hasContentDescription("Open plant card ${name(index)}")
    private fun waterButton(index: Int) = hasContentDescription("Water plant ${name(index)}")

    private companion object {
        const val PLANT_COUNT = 24
        const val TIMEOUT = 10_000L

        // Сдвиг: первая карточка частично видна, кнопка второй целиком в окне.
        const val CARD_SCROLL_PX = 360f
    }
}
