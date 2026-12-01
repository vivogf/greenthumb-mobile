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
import site.xmpp.greenthumb.data.FirstStepsFlags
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
        val handler: MockRequestHandler = { request ->
            val path = request.url.encodedPath
            when {
                request.method == HttpMethod.Get && path == "/api/plants" -> ok(plantsJson(plants))
                request.method == HttpMethod.Get && path == "/api/progress" -> ok(
                    if (watered) {
                        """{"streak":{"current":1,"best":1},"achievements":[{"id":"first_water","unlocked":true,"unlocked_at":"2026-12-01T10:00:00.000Z"}]}"""
                    } else {
                        """{"streak":{"current":0,"best":0},"achievements":[]}"""
                    },
                )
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

    private fun ComposeUiTest.show(box: RepoHarness, settings: StoringSettings, push: PushTokens, onAddPlant: () -> Unit = {}) {
        runBlocking { settings.setLayoutMode(LayoutMode.List) }
        val session = SessionManager(MemorySecureStore(), settings, NoHandoffSource, GreenThumbApi(box.client))
        setContent {
            AppEnvironment(customAppLocale = "en") {
                GreenThumbTheme(darkTheme = false) {
                    DashboardScreen(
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
                show(box, settings, Push(subscribed = false)) { addPlant++ }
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
    fun watering_from_the_list_ticks_the_watering_step_without_leaving_the_screen() {
        val settings = StoringSettings()
        val server = Server(listOf(plant("fern", today.minus(10, DateTimeUnit.DAY).toString(), frequency = 3, name = "Fern")))
        open(server).use { box ->
            runSkikoComposeUiTest {
                show(box, settings, Push(subscribed = false))
                waitUntil(timeoutMillis = 10_000) { exists(hasText("Mark a watering")) }
                assertTrue(exists(hasText("Step 2 of 3")))
                onAllNodes(hasClickAction() and hasContentDescription("Water plant Fern"))[0]
                    .performSemanticsAction(SemanticsActions.OnClick)
                waitUntil(timeoutMillis = 15_000) { exists(hasText("Turn on reminders")) }
                assertTrue(server.watered)
                assertTrue(FirstStepsFlags.decode(settings.firstSteps.value[USER]).watered, "the watering stays ticked offline")
            }
        }
    }
}
