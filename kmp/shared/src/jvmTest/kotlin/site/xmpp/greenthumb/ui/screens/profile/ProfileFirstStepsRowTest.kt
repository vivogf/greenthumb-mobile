package site.xmpp.greenthumb.ui.screens.profile

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.performSemanticsAction
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import site.xmpp.greenthumb.core.network.ApiClient
import site.xmpp.greenthumb.core.network.GreenThumbApi
import site.xmpp.greenthumb.core.network.NoSessionRecoveryProvider
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.platform.PushOutcome
import site.xmpp.greenthumb.core.platform.PushTokens
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.SessionManager
import site.xmpp.greenthumb.data.FirstStepsFacts
import site.xmpp.greenthumb.season.MemorySecureStore
import site.xmpp.greenthumb.season.MemorySettings
import site.xmpp.greenthumb.season.NoHandoffSource
import site.xmpp.greenthumb.ui.screens.profile.ProfileHelpTags
import site.xmpp.greenthumb.ui.screens.profile.ProfileScreen
import site.xmpp.greenthumb.ui.screens.profile.feedbackMailto
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The Profile row «Show first steps» (0.9.1): it stays while any step is open, also when the card was hidden
 * with «×», and goes away once every step is known to be done. The screen alone, with the facts fixed by the
 * test: what the row reads is exactly what the dashboard card reads ([firstStepsRowShown]).
 */
@OptIn(ExperimentalTestApi::class)
class ProfileFirstStepsRowTest {

    private class Push(private val subscribed: Boolean = false) : PushTokens() {
        override suspend fun subscriptionStatus(): Boolean = subscribed

        override suspend fun requestSubscribe(language: String): PushOutcome = PushOutcome.Subscribed("test-token")
    }

    /** A live session: `/api/auth/me` answers the user, nothing else is asked. */
    private class Server {
        val handler: MockRequestHandler = { request ->
            when (request.url.encodedPath) {
                "/api/auth/me" -> respond(
                    """{"user":{"id":81,"name":"kmp-row","notification_time":"09:00","created_at":"2026-09-26T10:00:00.000Z"}}""",
                    HttpStatusCode.OK,
                    headersOf("Content-Type", "application/json"),
                )
                else -> respond("""{"error":"not here"}""", HttpStatusCode.NotFound, headersOf("Content-Type", "application/json"))
            }
        }
    }

    private class SignedIn(val session: SessionManager, val settings: MemorySettings)

    private fun signedIn(): SignedIn {
        val settings = MemorySettings()
        val session = SessionManager(
            MemorySecureStore(),
            settings,
            NoHandoffSource,
            GreenThumbApi(ApiClient(MockEngine(Server().handler), NoSessionRecoveryProvider)),
        )
        runBlocking<Unit> {
            settings.setLanguage(AppLanguage.En)
            session.startup()
        }
        return SignedIn(session, settings)
    }

    private fun ComposeUiTest.show(facts: FirstStepsFacts?, push: PushTokens = Push()) {
        val signed = signedIn()
        setContent {
            AppEnvironment(customAppLocale = "en") {
                GreenThumbTheme(darkTheme = false) {
                    ProfileScreen(
                        session = signed.session,
                        settings = signed.settings,
                        push = push,
                        pushLanguage = { "en" },
                        firstSteps = facts,
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.exists(matcher: SemanticsMatcher): Boolean =
        onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** Gives the rows that come after the first frame time to appear. */
    private fun ComposeUiTest.settle() {
        repeat(40) {
            mainClock.advanceTimeByFrame()
            Thread.sleep(5)
        }
    }

    @Test
    fun finished_user_has_no_row() {
        // No widget on this platform: three steps, all known to be done.
        runSkikoComposeUiTest {
            show(FirstStepsFacts(hasPlants = true, watered = true, remindersOn = true, widgetPlaced = null), Push(subscribed = true))
            waitUntil(timeoutMillis = 10_000) { exists(hasText("My Profile")) }
            // Let the rows that appear after the first frame settle, then the row must still be absent.
            settle()
            assertFalse(exists(hasTestTag(ProfileHelpTags.SHOW_FIRST_STEPS)), "no row once every step is done")
            assertTrue(exists(hasTestTag(ProfileHelpTags.SEND_FEEDBACK)), "the rest of the Help card stays")
        }
    }

    @Test
    fun a_user_with_an_open_step_sees_the_row() {
        runSkikoComposeUiTest {
            show(FirstStepsFacts(hasPlants = true, watered = true, remindersOn = false, widgetPlaced = null))
            waitUntil(timeoutMillis = 10_000) { exists(hasTestTag(ProfileHelpTags.SHOW_FIRST_STEPS)) }
            assertTrue(exists(hasText("Show first steps")))
        }
    }

    @Test
    fun unknown_facts_keep_the_row() {
        // First load, offline without a cached answer.
        runSkikoComposeUiTest {
            show(FirstStepsFacts(hasPlants = null, watered = null, remindersOn = null, widgetPlaced = null))
            waitUntil(timeoutMillis = 10_000) { exists(hasTestTag(ProfileHelpTags.SHOW_FIRST_STEPS)) }
        }
    }

    @Test
    fun without_facts_the_row_stays_as_before() {
        // A host that passes nothing (older call sites) keeps the row.
        runSkikoComposeUiTest {
            show(null)
            waitUntil(timeoutMillis = 10_000) { exists(hasTestTag(ProfileHelpTags.SHOW_FIRST_STEPS)) }
        }
    }

    @Test
    fun reminders_off_on_this_screen_keep_the_row_even_when_the_card_thought_they_were_on() {
        runSkikoComposeUiTest {
            show(FirstStepsFacts(hasPlants = true, watered = true, remindersOn = true, widgetPlaced = null), Push(subscribed = false))
            waitUntil(timeoutMillis = 10_000) { exists(hasTestTag(ProfileHelpTags.SHOW_FIRST_STEPS)) }
        }
    }

    @Test
    fun turning_reminders_on_here_removes_the_row_when_it_was_the_last_open_step() {
        runSkikoComposeUiTest {
            show(FirstStepsFacts(hasPlants = true, watered = true, remindersOn = false, widgetPlaced = null), Push(subscribed = false))
            // The switch row merges its label, so it is found in the merged tree.
            val toggle = hasClickAction() and hasText("Watering Reminders", substring = true)
            waitUntil(timeoutMillis = 10_000) {
                exists(hasTestTag(ProfileHelpTags.SHOW_FIRST_STEPS)) && onAllNodes(toggle).fetchSemanticsNodes().isNotEmpty()
            }
            onAllNodes(toggle)[0].performSemanticsAction(SemanticsActions.OnClick)
            waitUntil(timeoutMillis = 10_000) { !exists(hasTestTag(ProfileHelpTags.SHOW_FIRST_STEPS)) }
        }
    }

    @Test
    fun an_unanswered_status_question_leaves_the_card_fact_in_place() {
        // Offline: Profile cannot ask the server, so «off» is not known and the card's «on» stands.
        val offline = object : PushTokens() {
            override suspend fun subscriptionStatus(): Boolean = error("offline")
        }
        runSkikoComposeUiTest {
            show(FirstStepsFacts(hasPlants = true, watered = true, remindersOn = true, widgetPlaced = null), offline)
            waitUntil(timeoutMillis = 10_000) { exists(hasTestTag(ProfileHelpTags.SEND_FEEDBACK)) }
            settle()
            assertFalse(exists(hasTestTag(ProfileHelpTags.SHOW_FIRST_STEPS)), "no row: every step is done by the card's facts")
        }
    }

    @Test
    fun feedback_mail_subject_names_the_version_and_feedback() {
        assertEquals(
            "mailto:greenthumbapp@proton.me?subject=GreenThumb%200.9.1%20feedback",
            feedbackMailto("0.9.1"),
        )
    }
}
