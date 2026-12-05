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
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.todayIn
import site.xmpp.greenthumb.core.network.GreenThumbApi
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.platform.Connectivity
import site.xmpp.greenthumb.core.platform.PushTokens
import site.xmpp.greenthumb.core.storage.AppPreferencesStore
import site.xmpp.greenthumb.core.storage.LayoutMode
import site.xmpp.greenthumb.core.storage.SessionManager
import site.xmpp.greenthumb.data.FirstStepsFacts
import site.xmpp.greenthumb.data.FirstStepsFlags
import site.xmpp.greenthumb.data.FirstStepsView
import site.xmpp.greenthumb.data.JSON_HEADERS
import site.xmpp.greenthumb.data.PlantRepositoryOpener
import site.xmpp.greenthumb.data.RepoHarness
import site.xmpp.greenthumb.data.USER
import site.xmpp.greenthumb.data.ok
import site.xmpp.greenthumb.data.openHarness
import site.xmpp.greenthumb.data.plant
import site.xmpp.greenthumb.data.plantJson
import site.xmpp.greenthumb.data.plantsJson
import site.xmpp.greenthumb.season.MemorySecureStore
import site.xmpp.greenthumb.season.MemorySettings
import site.xmpp.greenthumb.season.NoHandoffSource
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme
import site.xmpp.greenthumb.ui.theme.Motion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * «First steps» card on the dashboard: a new user sees step 1 with its action, «×» hides the card for good
 * (stored per user, still hidden on the next start), an existing user with every step done never sees it.
 * No widget on this platform, so the card has 3 steps.
 */
@OptIn(ExperimentalTestApi::class)
class FirstStepsCardScreenTest {

    private val zone = TimeZone.currentSystemDefault()
    private val today = Clock.System.todayIn(zone)

    /** Settings that keep the per-user flags, like the real stores. */
    private class StoringSettings(private val base: MemorySettings = MemorySettings()) : AppPreferencesStore by base {
        val firstSteps = MutableStateFlow<Map<String, String>>(emptyMap())

        override fun observeFirstSteps(userId: String): Flow<String?> = firstSteps.map { it[userId] }

        override suspend fun setFirstSteps(userId: String, value: String) {
            firstSteps.value = firstSteps.value + (userId to value)
        }
    }

    private class Push(private val subscribed: Boolean) : PushTokens() {
        override suspend fun subscriptionStatus(): Boolean = subscribed
    }

    /** Plants and progress; a PATCH (a watering) unlocks `first_water` like the real server. */
    private inner class Server(var plants: List<PlantDto>) {
        @Volatile var watered = false
        /** The progress answer waits for this; completed by default. */
        var progressGate: CompletableDeferred<Unit> = CompletableDeferred(Unit)
        val handler: MockRequestHandler = { request ->
            val path = request.url.encodedPath
            when {
                request.method == HttpMethod.Get && path == "/api/plants" -> ok(plantsJson(plants))
                request.method == HttpMethod.Get && path == "/api/progress" -> progressGate.await().let { _ -> ok(
                    if (watered) {
                        """{"streak":{"current":1,"best":1},"achievements":[{"id":"first_water","unlocked":true,"unlocked_at":"2026-12-01T10:00:00.000Z"}]}"""
                    } else {
                        """{"streak":{"current":0,"best":0},"achievements":[]}"""
                    },
                ) }
                request.method == HttpMethod.Patch -> {
                    val id = path.substringAfterLast('/')
                    val updated = plants.single { it.id == id }.copy(lastWateredDate = today.toString())
                    plants = plants.map { if (it.id == id) updated else it }
                    watered = true
                    ok(plantJson(updated))
                }
                else -> respond("""{"error":"not here"}""", HttpStatusCode.NotFound, JSON_HEADERS)
            }
        }
    }

    private fun open(plants: List<PlantDto>): RepoHarness = open(Server(plants))

    private fun open(server: Server): RepoHarness =
        openHarness(nowMillis = { Clock.System.now().toEpochMilliseconds() }, zone = zone, handler = server.handler).also {
            runBlocking { it.repo.refresh() }
        }

    private fun ComposeUiTest.show(
        box: RepoHarness,
        settings: StoringSettings,
        push: PushTokens,
        visible: androidx.compose.runtime.State<Boolean> = androidx.compose.runtime.mutableStateOf(true),
        onAddPlant: () -> Unit = {},
    ) {
        runBlocking { settings.setLayoutMode(LayoutMode.List) }
        val session = SessionManager(MemorySecureStore(), settings, NoHandoffSource, GreenThumbApi(box.client))
        setContent {
            AppEnvironment(customAppLocale = "en") {
                GreenThumbTheme(darkTheme = false) {
                    if (visible.value) DashboardScreen(
                        userId = USER,
                        session = session,
                        onlineSession = true,
                        connectivity = Connectivity(Any()),
                        opener = PlantRepositoryOpener { box.repo },
                        settings = settings,
                        onOpenPlant = {},
                        onAddPlant = onAddPlant,
                        push = push,
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.exists(matcher: SemanticsMatcher): Boolean =
        onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun ComposeUiTest.settle() {
        repeat(40) {
            mainClock.advanceTimeByFrame()
            Thread.sleep(5)
        }
    }

    @Test
    fun new_user_sees_step_1_and_its_action_opens_add_plant() {
        val settings = StoringSettings()
        var addPlant = 0
        open(emptyList()).use { box ->
            runSkikoComposeUiTest {
                show(box, settings, Push(subscribed = false), onAddPlant = { addPlant++ })
                waitUntil(timeoutMillis = 10_000) { exists(hasTestTag(FirstStepsTags.CARD)) }
                assertTrue(exists(hasText("First steps")))
                assertTrue(exists(hasText("Step 1 of 3")))
                assertTrue(exists(hasText("Add your first plant")))
                onAllNodes(hasTestTag(FirstStepsTags.ACTION), useUnmergedTree = true)[0]
                    .performSemanticsAction(SemanticsActions.OnClick)
                waitUntil(timeoutMillis = 5_000) { addPlant == 1 }
                val stored = FirstStepsFlags.decode(settings.firstSteps.value[USER])
                assertTrue(stored.shownOpen, "the card remembers it was shown, so «All set» can come later")
            }
        }
    }

    @Test
    fun hide_all_hides_the_card_and_it_stays_hidden_on_the_next_start() {
        val settings = StoringSettings()
        open(emptyList()).use { box ->
            runSkikoComposeUiTest {
                show(box, settings, Push(subscribed = false))
                waitUntil(timeoutMillis = 10_000) { exists(hasTestTag(FirstStepsTags.HIDE_ALL)) }
                onAllNodes(hasTestTag(FirstStepsTags.HIDE_ALL), useUnmergedTree = true)[0]
                    .performSemanticsAction(SemanticsActions.OnClick)
                waitUntil(timeoutMillis = 5_000) { !exists(hasTestTag(FirstStepsTags.CARD)) }
                assertTrue(FirstStepsFlags.decode(settings.firstSteps.value[USER]).hidden)
            }
            runSkikoComposeUiTest {
                show(box, settings, Push(subscribed = false))
                settle()
                assertFalse(exists(hasTestTag(FirstStepsTags.CARD)), "hidden survives a new start")
            }
        }
    }

    @Test
    fun existing_user_with_every_step_done_never_sees_the_card() {
        val settings = StoringSettings()
        runBlocking { settings.setFirstSteps(USER, FirstStepsFlags(watered = true).encode()) }
        val plants = listOf(plant("fern", today.minus(1, DateTimeUnit.DAY).toString(), frequency = 7, name = "Fern"))
        open(plants).use { box ->
            runSkikoComposeUiTest {
                show(box, settings, Push(subscribed = true))
                waitUntil(timeoutMillis = 10_000) { exists(hasText("Fern")) }
                settle()
                assertFalse(exists(hasTestTag(FirstStepsTags.CARD)))
                assertEquals(false, FirstStepsFlags.decode(settings.firstSteps.value[USER]).shownOpen)
            }
        }
    }

    @Test
    fun a_slow_watering_answer_does_not_flash_the_next_step() {
        val settings = StoringSettings()
        val server = Server(listOf(plant("fern", today.toString(), frequency = 7, name = "Fern")))
        server.progressGate = CompletableDeferred()
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, settings, Push(subscribed = false))
                waitUntil(timeoutMillis = 10_000) { exists(hasText("Fern")) }
                repeat(5) {
                    settle()
                    assertFalse(exists(hasText("Turn on reminders")), "no step 3 while the watering answer is on its way")
                }
                server.progressGate.complete(Unit)
                waitUntil(timeoutMillis = 10_000) { exists(hasText("Log a watering")) }
                assertTrue(exists(hasText("Step 2 of 3")))
            }
        }
    }

    @Test
    fun the_first_plant_moves_the_card_to_step_2_without_showing_step_3_first() {
        val settings = StoringSettings()
        val server = Server(emptyList())
        open(server).use { box ->
            runSkikoComposeUiTest {
                val visible = androidx.compose.runtime.mutableStateOf(true)
                show(box, settings, Push(subscribed = false), visible)
                waitUntil(timeoutMillis = 10_000) { exists(hasText("Add your first plant")) }
                // The add screen covers the dashboard; it comes back as a new composition.
                visible.value = false
                settle()
                server.progressGate = CompletableDeferred()
                server.plants = listOf(plant("fern", today.toString(), frequency = 7, name = "Fern"))
                runBlocking { box.repo.refresh() }
                visible.value = true
                var sawStep3 = false
                repeat(200) {
                    mainClock.advanceTimeByFrame()
                    Thread.sleep(5)
                    if (exists(hasText("Turn on reminders"))) sawStep3 = true
                    if (it == 100) server.progressGate.complete(Unit)
                }
                waitUntil(timeoutMillis = 10_000) { exists(hasText("Log a watering")) }
                assertFalse(sawStep3, "step 3 flashed before step 2")
            }
        }
    }

    @Test
    fun watering_from_the_list_ticks_the_watering_step_without_leaving_the_screen() {
        val settings = StoringSettings()
        val server = Server(listOf(plant("fern", today.minus(10, DateTimeUnit.DAY).toString(), frequency = 3, name = "Fern")))
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, settings, Push(subscribed = false))
                waitUntil(timeoutMillis = 10_000) { exists(hasText("Log a watering")) }
                assertTrue(exists(hasText("Step 2 of 3")))
                onAllNodes(hasClickAction() and hasContentDescription("Water plant Fern"))[0]
                    .performSemanticsAction(SemanticsActions.OnClick)
                waitUntil(timeoutMillis = 15_000) { exists(hasText("Turn on reminders")) }
                assertTrue(server.watered)
                assertTrue(FirstStepsFlags.decode(settings.firstSteps.value[USER]).watered, "the watering stays ticked offline")
            }
        }
    }

    @Test
    fun all_set_holds_only_while_the_app_is_in_front_and_in_full_after_each_return() {
        // The widget pin check can finish while the user is on the home screen: «All set» must wait for them.
        val settings = StoringSettings()
        val state = FirstStepsState(USER, settings).apply {
            flags = FirstStepsFlags(shownOpen = true)
            facts = FirstStepsFacts(hasPlants = true, watered = true, remindersOn = true, widgetPlaced = true)
            resumed = false
        }
        val hold = Motion.FirstStepsAllSetHoldMs.toLong()
        runSkikoComposeUiTest {
            mainClock.autoAdvance = false
            setContent {
                AppEnvironment(customAppLocale = "en") {
                    GreenThumbTheme(darkTheme = false) { FirstStepsCard(state = state, onAction = {}) }
                }
            }
            mainClock.advanceTimeBy(1_000)
            assertTrue(exists(hasText("All set!")))
            mainClock.advanceTimeBy(4 * hold)
            assertTrue(exists(hasText("All set!")), "no hold while the app is away")
            state.resumed = true
            mainClock.advanceTimeBy(hold - 2_000)
            assertTrue(exists(hasText("All set!")))
            state.resumed = false
            mainClock.advanceTimeBy(4 * hold)
            state.resumed = true
            mainClock.advanceTimeBy(hold - 2_000)
            assertTrue(exists(hasText("All set!")), "the hold starts again in full on return")
            assertEquals(null, settings.firstSteps.value[USER])
            mainClock.advanceTimeBy(3_000)
            repeat(20) { mainClock.advanceTimeByFrame() }
            assertTrue(FirstStepsFlags.decode(settings.firstSteps.value[USER]).allSetClosed, "closed after a full hold in front")
        }
    }

    @Test
    fun a_read_only_host_never_stores_the_flags() {
        // Profile reads the card state with persist = false; the dashboard (persist = true) is the only writer.
        for (persist in listOf(false, true)) {
            val settings = StoringSettings()
            open(emptyList()).use { box ->
                runSkikoComposeUiTest {
                    var host: FirstStepsState? = null
                    setContent {
                        host = rememberFirstStepsState(
                            careWrites = 0,
                            userId = USER,
                            settings = settings,
                            repo = box.repo,
                            hasPlants = false,
                            online = true,
                            resumed = true,
                            push = Push(subscribed = false),
                            homeWidgets = null,
                            persist = persist,
                        )
                    }
                    waitUntil(timeoutMillis = 10_000) { host?.view is FirstStepsView.Open }
                    settle()
                    val stored = settings.firstSteps.value[USER]
                    if (persist) {
                        assertTrue(FirstStepsFlags.decode(stored).shownOpen, "the writing host stores shownOpen")
                    } else {
                        assertEquals(null, stored, "the read-only host stores nothing")
                    }
                }
            }
        }
    }
}
