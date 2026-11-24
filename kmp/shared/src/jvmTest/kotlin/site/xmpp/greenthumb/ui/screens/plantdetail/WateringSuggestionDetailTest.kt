package site.xmpp.greenthumb.ui.screens.plantdetail

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.material3.Text
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import kotlinx.serialization.json.Json
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.storage.AppPreferencesStore
import site.xmpp.greenthumb.core.storage.JvmAppSettingsStorage
import site.xmpp.greenthumb.data.JSON_HEADERS
import site.xmpp.greenthumb.data.PlantRepositoryOpener
import site.xmpp.greenthumb.data.RepoHarness
import site.xmpp.greenthumb.data.SuggestionMark
import site.xmpp.greenthumb.data.USER
import site.xmpp.greenthumb.data.WateringSuggestion
import site.xmpp.greenthumb.data.ok
import site.xmpp.greenthumb.data.openHarness
import site.xmpp.greenthumb.data.plant
import site.xmpp.greenthumb.data.plantJson
import site.xmpp.greenthumb.data.plantsJson
import site.xmpp.greenthumb.data.requestBody
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * Карточка подсказки частоты полива на детали (VAL-WATER-031..033): текст en/ru с плюралами, карточки нет
 * без подсказки, «Изменить» шлёт один PATCH частоты и прячет карточку, офлайн — «Сохранено на телефоне»,
 * «Не сейчас» без запроса и помнится по user + plant после перезапуска хранилища настроек.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalPathApi::class)
class WateringSuggestionDetailTest {

    private val zone = TimeZone.currentSystemDefault()
    private val today = Clock.System.todayIn(zone)
    private fun ago(days: Int): String = today.minus(days, DateTimeUnit.DAY).toString()

    private val settingsDir = createTempDirectory(prefix = "gt-suggestion-settings")
    private val stores = mutableListOf<JvmAppSettingsStorage>()

    @AfterTest
    fun cleanup() {
        stores.forEach { it.close() }
        settingsDir.deleteRecursively()
    }

    private fun newStore(): JvmAppSettingsStorage = JvmAppSettingsStorage(settingsDir.toFile()).also { stores += it }

    private fun closeStore(store: JvmAppSettingsStorage) {
        store.close()
        stores.remove(store)
    }

    private inner class Server {
        var offline = false
        /** PATCH ждёт, пока тест не завершит этот сигнал (медленная сеть). */
        var patchGate: CompletableDeferred<Unit>? = null
        /** Сервер отклоняет PATCH (400). */
        var refuse = false
        val patches = CopyOnWriteArrayList<String>()
        val log = CopyOnWriteArrayList<String>()
        // Полит 5 дней назад при базе 7: растение не просрочено, дашборд и деталь спокойны.
        var plants: List<PlantDto> = listOf(
            plant("p1", ago(5), name = "Monstera"),
            plant("p2", ago(5), name = "Ficus"),
            plant("p3", ago(5), name = "Cactus"),
        )

        /** Две влажные отсрочки по 2 дня в двух последних циклах → «раз в 9 дн. вместо 7». */
        fun lessOftenEvents(plantId: String): String {
            fun e(id: String, type: String, on: String, sec: Int, extra: String = "") =
                """{"id":"$plantId-$id","plant_id":"$plantId","user_id":"$USER","type":"$type","occurred_on":"$on",""" +
                    """"note":null,"photo_id":null,"created_at":"2026-01-01T00:00:${sec.toString().padStart(2, '0')}.000Z"$extra}"""
            val moist = ""","postpone_days":2,"soil_moist":true"""
            // Сервер отдаёт новые записи первыми.
            return listOf(
                e("pp2", "postpone", ago(1), 4, moist),
                e("w2", "water", ago(5), 3),
                e("pp1", "postpone", ago(10), 2, moist),
                e("w1", "water", ago(14), 1),
            ).joinToString(",", "[", "]")
        }

        val handler: MockRequestHandler = { request ->
            val path = request.url.encodedPath
            log += "${request.method.value} $path"
            when {
                request.method == HttpMethod.Get && path == "/api/plants" -> ok(plantsJson(plants))
                request.method == HttpMethod.Get && path.endsWith("/photos") -> ok("""{"photos":[]}""")
                request.method == HttpMethod.Get && path.endsWith("/events") -> {
                    val id = path.removePrefix("/api/plants/").removeSuffix("/events")
                    ok("""{"events":${if (id == "p3") "[]" else lessOftenEvents(id)},"nextCursor":null}""")
                }
                request.method == HttpMethod.Patch && path.startsWith("/api/plants/") -> {
                    if (offline) throw IOException("airplane mode")
                    log += "PATCH arrived"
                    patchGate?.await()
                    if (refuse) {
                        respond("""{"error":"water_frequency_days: bad"}""", HttpStatusCode.BadRequest, JSON_HEADERS)
                    } else {
                        val body = requireNotNull(requestBody(request.body))
                        patches += body
                        val id = path.removePrefix("/api/plants/")
                        val days = Json.parseToJsonElement(body).let { it as kotlinx.serialization.json.JsonObject }["water_frequency_days"]
                            .toString().toInt()
                        plants = plants.map { if (it.id == id) it.copy(waterFrequencyDays = days) else it }
                        ok(plantJson(plants.single { it.id == id }))
                    }
                }
                else -> respond("""{"error":"unexpected ${request.method.value} $path"}""", HttpStatusCode.BadRequest, JSON_HEADERS)
            }
        }
    }

    private fun open(server: Server) = openHarness(
        nowMillis = { Clock.System.now().toEpochMilliseconds() },
        zone = zone,
        handler = server.handler,
    ).also { box ->
        runBlocking {
            box.repo.refresh()
            for (p in server.plants) box.repo.journal.refresh(p.id)
        }
    }

    private fun ComposeUiTest.show(
        box: RepoHarness,
        plantId: String,
        locale: String,
        settings: AppPreferencesStore?,
        userId: String = USER,
        online: MutableStateFlow<Boolean> = MutableStateFlow(true),
    ) {
        mainClock.autoAdvance = false
        setContent {
            AppEnvironment(customAppLocale = locale) {
                GreenThumbTheme(darkTheme = false) {
                    PlantDetailScreen(
                        userId = userId,
                        plantId = plantId,
                        opener = PlantRepositoryOpener { box.repo },
                        onBack = {},
                        onDeleted = {},
                        deleteErrorState = PlantDeleteErrorState(),
                        isOnline = online,
                        settings = settings,
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.waitFor(timeout: Long = TIMEOUT, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeout
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "condition not met in $timeout ms" }
            mainClock.advanceTimeByFrame()
            Thread.sleep(20)
        }
    }

    private fun ComposeUiTest.settle() {
        repeat(10) {
            mainClock.advanceTimeByFrame()
            Thread.sleep(50)
        }
    }

    private fun ComposeUiTest.exists(matcher: SemanticsMatcher): Boolean =
        onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.tap(tag: String) {
        onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun ComposeUiTest.waitForScreen() = waitFor { exists(hasText("Water Plant")) || exists(hasText("Полить")) }

    @Test
    fun english_card_text_and_change_sends_one_frequency_patch() {
        val server = Server()
        val store = newStore()
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "p1", "en", store)
                waitFor { exists(hasText("Looks like Monstera can be watered every 9 days instead of 7.")) }
                assertTrue(exists(hasText("Change")) && exists(hasText("Not now")))
                tap(SuggestionTags.CHANGE)
                runCatching { tap(SuggestionTags.CHANGE) }
                waitFor { !exists(hasTestTag(SuggestionTags.CARD)) }
                settle()
                assertEquals(1, server.patches.size)
                assertEquals(Json.parseToJsonElement("""{"water_frequency_days":9}"""), Json.parseToJsonElement(server.patches.single()))
                assertEquals(9, runBlocking { box.repo.currentPlants() }.single { it.id == "p1" }.waterFrequencyDays)
                waitFor { runBlocking { store.getWateringSuggestionMark(USER, "p1") } != null }
                assertEquals(
                    SuggestionMark("p1-pp2", "2026-01-01T00:00:04.000Z"),
                    SuggestionMark.decode(runBlocking { store.getWateringSuggestionMark(USER, "p1") }),
                )
            }
        }
    }

    /**
     * Второе нажатие по той же карточке после того, как первое сохранение уже закончилось, но кадр
     * ещё не перерисовал экран: запрос идёт в deleteScope на Dispatchers.Default, его finally снимает
     * suggestionBusy без кадра, и устаревшая лямбда «Изменить» могла отправить второй PATCH.
     */
    @Test
    fun second_tap_on_the_stale_card_after_the_save_finished_sends_no_second_patch() {
        val server = Server()
        val store = newStore()
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "p1", "en", store)
                waitFor { exists(hasTestTag(SuggestionTags.CHANGE)) }
                tap(SuggestionTags.CHANGE)
                // Без кадров: ждём реальное время, пока сохранение не дойдёт до конца на своём потоке.
                val deadline = System.currentTimeMillis() + TIMEOUT
                while (server.patches.isEmpty()) {
                    check(System.currentTimeMillis() < deadline) { "first PATCH not sent" }
                    Thread.sleep(20)
                }
                Thread.sleep(500)
                runCatching { tap(SuggestionTags.CHANGE) }
                Thread.sleep(500)
                waitFor { !exists(hasTestTag(SuggestionTags.CARD)) }
                settle()
                assertEquals(1, server.patches.size)
            }
        }
    }

    @Test
    fun russian_card_text() {
        val server = Server()
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "p1", "ru", null)
                waitFor { exists(hasText("Похоже, Monstera можно поливать раз в 9 дн. вместо 7.")) }
                assertTrue(exists(hasText("Изменить")) && exists(hasText("Не сейчас")))
            }
        }
    }

    @Test
    fun no_card_without_a_suggestion() {
        val server = Server()
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "p3", "en", null)
                waitForScreen()
                settle()
                assertTrue(!exists(hasTestTag(SuggestionTags.CARD)))
            }
        }
    }

    @Test
    fun offline_change_is_queued_like_the_care_settings() {
        val server = Server().apply { offline = true }
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "p1", "en", null, online = MutableStateFlow(false))
                waitFor { exists(hasTestTag(SuggestionTags.CHANGE)) }
                tap(SuggestionTags.CHANGE)
                waitFor { exists(hasText("Saved on this phone")) }
                assertTrue(!exists(hasTestTag(SuggestionTags.CARD)))
                assertTrue(server.patches.isEmpty())
                assertEquals(9, runBlocking { box.repo.currentPlants() }.single { it.id == "p1" }.waterFrequencyDays)
            }
        }
    }

    @Test
    fun change_hides_the_card_at_once_and_holds_when_the_screen_closes_mid_request() {
        val server = Server().apply { patchGate = CompletableDeferred() }
        val store = newStore()
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "p1", "en", store)
                waitFor { exists(hasTestTag(SuggestionTags.CHANGE)) }
                tap(SuggestionTags.CHANGE)
                waitFor { "PATCH arrived" in server.log }
                settle()
                // Запрос ещё идёт, частота в кэше уже 9: подсказки от новой базы («11 вместо 9») быть не должно.
                assertTrue(!exists(hasTestTag(SuggestionTags.CARD)), "card hides at once")
            }
            // Экран закрыт посреди запроса; ответ приходит позже.
            server.patchGate?.complete(Unit)
            val deadline = System.currentTimeMillis() + TIMEOUT
            while (server.patches.isEmpty() || runBlocking { store.getWateringSuggestionMark(USER, "p1") }.isNullOrEmpty()) {
                check(System.currentTimeMillis() < deadline) { "save or mark not finished" }
                Thread.sleep(20)
            }
            assertEquals(9, runBlocking { box.repo.currentPlants() }.single { it.id == "p1" }.waterFrequencyDays)
            runSkikoComposeUiTest {
                show(box, "p1", "en", store)
                waitForScreen()
                settle()
                settle()
                assertTrue(!exists(hasTestTag(SuggestionTags.CARD)), "no new card for the same history")
            }
        }
    }

    @Test
    fun refused_change_brings_the_card_back_without_a_mark() {
        val server = Server().apply { refuse = true }
        val store = newStore()
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "p1", "en", store)
                waitFor { exists(hasTestTag(SuggestionTags.CHANGE)) }
                tap(SuggestionTags.CHANGE)
                waitFor { "PATCH arrived" in server.log }
                waitFor { exists(hasText("Looks like Monstera can be watered every 9 days instead of 7.")) }
                settle()
                assertEquals(7, runBlocking { box.repo.currentPlants() }.single { it.id == "p1" }.waterFrequencyDays)
                assertEquals(null, SuggestionMark.decode(runBlocking { store.getWateringSuggestionMark(USER, "p1") }))
            }
        }
    }

    @Test
    fun not_now_sends_nothing_and_is_remembered_per_user_and_plant_after_a_restart() {
        val server = Server()
        var store = newStore()
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "p1", "en", store)
                waitFor { exists(hasTestTag(SuggestionTags.NOT_NOW)) }
                val before = server.log.size
                tap(SuggestionTags.NOT_NOW)
                waitFor { !exists(hasTestTag(SuggestionTags.CARD)) }
                waitFor { runBlocking { store.getWateringSuggestionMark(USER, "p1") } != null }
                settle()
                val after = server.log.drop(before)
                assertTrue(after.none { it.startsWith("PATCH") || it.startsWith("POST") }, "no request on «Не сейчас»: $after")
                assertTrue(server.patches.isEmpty())
            }
            // «Перезапуск»: новое хранилище на том же файле.
            closeStore(store)
            store = newStore()
            runSkikoComposeUiTest {
                show(box, "p1", "en", store)
                waitForScreen()
                settle()
                settle()
                assertTrue(!exists(hasTestTag(SuggestionTags.CARD)), "declined card stays hidden after a restart")
            }
            runSkikoComposeUiTest {
                show(box, "p2", "en", store)
                waitFor { exists(hasText("Looks like Ficus can be watered every 9 days instead of 7.")) }
            }
            runSkikoComposeUiTest {
                show(box, "p1", "en", store, userId = "25")
                waitFor { exists(hasTestTag(SuggestionTags.CARD)) }
            }
        }
    }

    @Composable
    private fun SuggestionTextProbe(n: Int, m: Int) {
        val s = WateringSuggestion(m, n, WateringSuggestion.Direction.LessOften, SuggestionMark("e", "t"))
        Text(suggestionText("Basil", s))
    }

    @Test
    fun plurals_for_1_2_5_21_in_both_languages() {
        val cases = listOf(1 to 2, 2 to 1, 5 to 21, 21 to 5)
        val en = mapOf(
            (1 to 2) to "Looks like Basil can be watered every 1 day instead of 2.",
            (2 to 1) to "Looks like Basil can be watered every 2 days instead of 1.",
            (5 to 21) to "Looks like Basil can be watered every 5 days instead of 21.",
            (21 to 5) to "Looks like Basil can be watered every 21 days instead of 5.",
        )
        val ru = mapOf(
            (1 to 2) to "Похоже, Basil можно поливать раз в 1 дн. вместо 2.",
            (2 to 1) to "Похоже, Basil можно поливать раз в 2 дн. вместо 1.",
            (5 to 21) to "Похоже, Basil можно поливать раз в 5 дн. вместо 21.",
            (21 to 5) to "Похоже, Basil можно поливать раз в 21 дн. вместо 5.",
        )
        for ((locale, expected) in listOf("en" to en, "ru" to ru)) {
            runSkikoComposeUiTest {
                setContent {
                    AppEnvironment(customAppLocale = locale) {
                        GreenThumbTheme(darkTheme = false) {
                            androidx.compose.foundation.layout.Column {
                                for ((n, m) in cases) SuggestionTextProbe(n, m)
                            }
                        }
                    }
                }
                for (case in cases) waitUntil(timeoutMillis = TIMEOUT) { exists(hasText(expected.getValue(case))) }
            }
        }
    }

    @Test
    fun long_name_keeps_both_buttons() {
        val server = Server().apply {
            plants = plants.map { if (it.id == "p1") it.copy(name = "Monstera deliciosa variegata Thai Conste") else it }
        }
        assertEquals(40, server.plants.first().name.length)
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, "p1", "ru", null)
                waitFor { exists(hasTestTag(SuggestionTags.CHANGE)) }
                settle()
                val change = assertNotNull(onNodeWithTag(SuggestionTags.CHANGE).fetchSemanticsNode())
                val notNow = onNodeWithTag(SuggestionTags.NOT_NOW).fetchSemanticsNode()
                val card = onNodeWithTag(SuggestionTags.CARD).fetchSemanticsNode()
                assertTrue(change.boundsInRoot.right <= card.boundsInRoot.right + 0.5f, "Изменить inside the card")
                assertTrue(notNow.boundsInRoot.left >= card.boundsInRoot.left - 0.5f, "Не сейчас inside the card")
                assertTrue(exists(hasText("Изменить")) && exists(hasText("Не сейчас")))
            }
        }
    }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
