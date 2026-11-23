package site.xmpp.greenthumb.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import site.xmpp.greenthumb.App
import site.xmpp.greenthumb.KillSwitchGate
import site.xmpp.greenthumb.core.network.ApiClient
import site.xmpp.greenthumb.core.network.GreenThumbApi
import site.xmpp.greenthumb.core.network.SessionRecoveryProvider
import site.xmpp.greenthumb.core.platform.Connectivity
import site.xmpp.greenthumb.core.platform.KillSwitchVerdict
import site.xmpp.greenthumb.core.platform.LocalRecoveryKeyVault
import site.xmpp.greenthumb.core.platform.LocalRecreationKeep
import site.xmpp.greenthumb.core.platform.PushTokens
import site.xmpp.greenthumb.core.platform.RecoveryKeyVault
import site.xmpp.greenthumb.core.platform.RecreationKeep
import site.xmpp.greenthumb.core.platform.RemoteKillSwitch
import site.xmpp.greenthumb.core.platform.VaultGetResult
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.SecureStoreKeys
import site.xmpp.greenthumb.core.storage.SessionManager
import site.xmpp.greenthumb.core.storage.SessionState
import site.xmpp.greenthumb.data.PlantRepositoryOpener
import site.xmpp.greenthumb.ui.screens.login.FakeVault
import site.xmpp.greenthumb.ui.screens.login.VAULT_TEST_KEY
import site.xmpp.greenthumb.ui.screens.login.VAULT_TEST_NEW_KEY
import site.xmpp.greenthumb.ui.screens.login.VaultFakeSecureStore
import site.xmpp.greenthumb.ui.screens.login.VaultFakeSettings
import site.xmpp.greenthumb.ui.screens.login.VaultNoHandoff
import site.xmpp.greenthumb.ui.screens.login.loginRecoveryResponder
import site.xmpp.greenthumb.ui.screens.login.userJson

/**
 * VAL-TAB-020 on the whole [App]: a rotation recreates the Activity while the session (one per process) still
 * says «Key not found» or «retry». The choice the user made on that screen is kept by App itself, so the
 * sign-in form stays instead of the start screen coming back.
 */
@OptIn(ExperimentalTestApi::class)
class AppRecreationTest {

    private var originalLocale: Locale? = null
    private val closers = mutableListOf<() -> Unit>()

    @BeforeTest
    fun rememberLocale() {
        originalLocale = Locale.getDefault()
    }

    @AfterTest
    fun cleanup() {
        closers.forEach { runCatching(it) }
        closers.clear()
        originalLocale?.let { Locale.setDefault(it) }
    }

    private class Device(val session: SessionManager, val settings: VaultFakeSettings, val connectivity: Connectivity)

    private fun device(
        storedKey: String? = null,
        isUpdateInstall: Boolean = false,
        respond: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): Device {
        val secure = VaultFakeSecureStore()
        storedKey?.let { secure.map[SecureStoreKeys.RECOVERY_KEY] = it }
        val settings = VaultFakeSettings().also { it.language.value = AppLanguage.En }
        val client = ApiClient(
            MockEngine { request -> respond(request) },
            object : SessionRecoveryProvider {
                override suspend fun getRecoveryKey(): String? = secure.get(SecureStoreKeys.RECOVERY_KEY)
                override suspend fun onSessionReset() = secure.remove(SecureStoreKeys.RECOVERY_KEY)
            },
        )
        val connectivity = Connectivity(Any())
        closers += { client.close() }
        closers += { connectivity.close() }
        val session = SessionManager(secure, settings, VaultNoHandoff(), GreenThumbApi(client), isUpdateInstall)
        return Device(session, settings, connectivity)
    }

    /** An update install with no key anywhere starts on «Key not found»; the saved key in the vault is stale. */
    private fun keyNotFoundDevice(): Device =
        device(isUpdateInstall = true, respond = loginRecoveryResponder(acceptedKey = VAULT_TEST_NEW_KEY))

    private fun Recreation.showApp(device: Device, vault: RecoveryKeyVault = FakeVault()) {
        setContent {
            CompositionLocalProvider(LocalRecoveryKeyVault provides vault) {
                App(
                    session = device.session,
                    connectivity = device.connectivity,
                    plants = PlantRepositoryOpener { error("no account is signed in") },
                    settings = device.settings,
                    push = object : PushTokens() {},
                )
            }
        }
    }

    private fun ComposeUiTest.tap(text: String) {
        waitUntilAtLeastOneExists(hasText(text) and hasClickAction(), TIMEOUT)
        onNode(hasText(text) and hasClickAction()).performClick()
    }

    private fun ComposeUiTest.count(text: String): Int = onAllNodes(hasText(text)).fetchSemanticsNodes().size

    @Test
    fun enter_key_choice_on_key_not_found_survives_recreation() = runDesktopComposeUiTest {
        val device = keyNotFoundDevice()
        val recreation = Recreation(this)
        recreation.showApp(device)
        waitUntilAtLeastOneExists(hasText(KEY_NOT_FOUND), TIMEOUT)
        tap("Enter recovery key")
        waitUntilAtLeastOneExists(hasText(KEY_FORM), TIMEOUT)

        recreation.recreate()

        waitUntilAtLeastOneExists(hasText(KEY_FORM), TIMEOUT)
        assertEquals(0, count(KEY_NOT_FOUND), "the start screen does not come back")
        assertEquals(SessionState.KeyNotFound, device.session.state.value, "the session itself did not change")
    }

    @Test
    fun create_account_choice_on_key_not_found_survives_recreation() = runDesktopComposeUiTest {
        val device = keyNotFoundDevice()
        val recreation = Recreation(this)
        recreation.showApp(device)
        waitUntilAtLeastOneExists(hasText(KEY_NOT_FOUND), TIMEOUT)
        tap("Create new account")
        waitUntilAtLeastOneExists(hasText(CREATE_FORM), TIMEOUT)

        recreation.recreate()

        waitUntilAtLeastOneExists(hasText(CREATE_FORM), TIMEOUT)
        assertEquals(0, count(KEY_NOT_FOUND), "the start screen does not come back")
        assertEquals(0, count(KEY_FORM), "the other choice is not taken instead")
    }

    @Test
    fun stale_saved_key_notice_from_key_not_found_survives_recreation() = runDesktopComposeUiTest {
        val device = keyNotFoundDevice()
        val recreation = Recreation(this)
        recreation.showApp(device, FakeVault(getResult = VaultGetResult.Found(VAULT_TEST_KEY)))
        waitUntilAtLeastOneExists(hasText(KEY_NOT_FOUND), TIMEOUT)
        tap("Sign in with saved key")
        waitUntilAtLeastOneExists(hasText(KEY_FORM), TIMEOUT)
        waitUntilAtLeastOneExists(hasText(STALE_KEY), TIMEOUT)

        recreation.recreate()

        waitUntilAtLeastOneExists(hasText(KEY_FORM), TIMEOUT)
        waitUntilAtLeastOneExists(hasText(STALE_KEY), TIMEOUT)
        assertEquals(0, count(KEY_NOT_FOUND), "the start screen does not come back")
    }

    @Test
    fun other_key_choice_on_the_retry_screen_survives_recreation() = runDesktopComposeUiTest {
        val json = headersOf("Content-Type", "application/json")
        val device = device(storedKey = VAULT_TEST_KEY) { respond("{}", HttpStatusCode.ServiceUnavailable, json) }
        val recreation = Recreation(this)
        recreation.showApp(device)
        waitUntilAtLeastOneExists(hasText(RETRY), TIMEOUT)
        tap("Use a different key")
        waitUntilAtLeastOneExists(hasText(KEY_FORM), TIMEOUT)

        recreation.recreate()

        waitUntilAtLeastOneExists(hasText(KEY_FORM), TIMEOUT)
        assertEquals(0, count(RETRY), "the retry screen does not come back")
        assertEquals(SessionState.RetryNeeded, device.session.state.value, "the session itself did not change")
    }

    @Test
    fun a_run_kept_for_a_recreation_ends_when_the_app_shows_a_screen_without_the_graph() = runDesktopComposeUiTest {
        val device = keyNotFoundDevice()
        var ended = 0
        // What a screen of the old Activity left behind for the new one.
        val keep = RecreationKeep().apply { keep(Any()) { ended++ } }
        setContent {
            CompositionLocalProvider(LocalRecoveryKeyVault provides FakeVault(), LocalRecreationKeep provides keep) {
                App(
                    session = device.session,
                    connectivity = device.connectivity,
                    plants = PlantRepositoryOpener { error("no account is signed in") },
                    settings = device.settings,
                    push = object : PushTokens() {},
                )
            }
        }

        waitUntilAtLeastOneExists(hasText(KEY_NOT_FOUND), TIMEOUT)
        waitForIdle()
        assertEquals(1, ended)
    }

    @Test
    fun a_run_kept_for_a_recreation_stays_while_the_app_has_not_decided_its_first_screen() = runDesktopComposeUiTest {
        val never = CompletableDeferred<Unit>()
        val device = device(storedKey = VAULT_TEST_KEY) {
            never.await()
            error("unreachable")
        }
        closers += { never.cancel() }
        var ended = 0
        // What a screen of the old Activity left behind for the new one.
        val keep = RecreationKeep().apply { keep(Any()) { ended++ } }
        setContent {
            CompositionLocalProvider(LocalRecoveryKeyVault provides FakeVault(), LocalRecreationKeep provides keep) {
                App(
                    session = device.session,
                    connectivity = device.connectivity,
                    plants = PlantRepositoryOpener { error("no account is signed in") },
                    settings = device.settings,
                    push = object : PushTokens() {},
                )
            }
        }

        waitForIdle()
        assertEquals(null, device.session.state.value, "the session start is still running")
        assertEquals(0, ended)
    }

    /** Only the kill-switch route can end the run here: the session start never answers, so no other screen is decided. */
    @Test
    fun a_run_kept_for_a_recreation_ends_when_the_kill_switch_blocks_the_app() = runDesktopComposeUiTest {
        val never = CompletableDeferred<Unit>()
        val device = device(storedKey = VAULT_TEST_KEY) {
            never.await()
            error("unreachable")
        }
        closers += { never.cancel() }
        var ended = 0
        val keep = RecreationKeep().apply { keep(Any()) { ended++ } }
        val revoked = KillSwitchGate(
            object : RemoteKillSwitch() {
                override suspend fun fetchMinimumSupportedBuild(): Long = 99
            },
            currentBuild = 6,
        )
        setContent {
            CompositionLocalProvider(LocalRecoveryKeyVault provides FakeVault(), LocalRecreationKeep provides keep) {
                App(
                    session = device.session,
                    connectivity = device.connectivity,
                    plants = PlantRepositoryOpener { error("no account is signed in") },
                    settings = device.settings,
                    push = object : PushTokens() {},
                    killSwitch = revoked,
                )
            }
        }

        waitUntilAtLeastOneExists(hasText(UPDATE_REQUIRED), TIMEOUT)
        waitForIdle()
        assertEquals(null, device.session.state.value, "the session start is still running")
        assertEquals(1, ended)
    }

    @Test
    fun a_run_stays_kept_while_the_kill_switch_allows_the_app_and_no_screen_is_decided() = runDesktopComposeUiTest {
        val never = CompletableDeferred<Unit>()
        val device = device(storedKey = VAULT_TEST_KEY) {
            never.await()
            error("unreachable")
        }
        closers += { never.cancel() }
        var ended = 0
        val keep = RecreationKeep().apply { keep(Any()) { ended++ } }
        val allowed = KillSwitchGate(
            object : RemoteKillSwitch() {
                override suspend fun fetchMinimumSupportedBuild(): Long = 6
            },
            currentBuild = 6,
        )
        setContent {
            CompositionLocalProvider(LocalRecoveryKeyVault provides FakeVault(), LocalRecreationKeep provides keep) {
                App(
                    session = device.session,
                    connectivity = device.connectivity,
                    plants = PlantRepositoryOpener { error("no account is signed in") },
                    settings = device.settings,
                    push = object : PushTokens() {},
                    killSwitch = allowed,
                )
            }
        }

        waitUntil(timeoutMillis = TIMEOUT) { allowed.verdict.value == KillSwitchVerdict.Allowed }
        waitForIdle()
        assertEquals(0, count(UPDATE_REQUIRED))
        assertEquals(0, ended)
    }

    /**
     * The key screen after «Create account» is shown instead of the signed-in graph. A run kept while it is on
     * screen has no screen to take it back; the next composition of that route ends it (here: a language change).
     */
    @Test
    fun a_run_kept_for_a_recreation_ends_on_the_screens_after_sign_in() = runDesktopComposeUiTest {
        val json = headersOf("Content-Type", "application/json")
        val device = device(isUpdateInstall = true) { request ->
            when (request.url.encodedPath) {
                "/api/auth/create-anonymous" -> respond(userJson(), HttpStatusCode.OK, json)
                else -> respond("{}", HttpStatusCode.NotFound, json)
            }
        }
        var ended = 0
        val keep = RecreationKeep()
        setContent {
            CompositionLocalProvider(LocalRecoveryKeyVault provides FakeVault(), LocalRecreationKeep provides keep) {
                App(
                    session = device.session,
                    connectivity = device.connectivity,
                    plants = PlantRepositoryOpener { error("the dashboard is not shown before the key is confirmed") },
                    settings = device.settings,
                    push = object : PushTokens() {},
                )
            }
        }
        waitUntilAtLeastOneExists(hasText(KEY_NOT_FOUND), TIMEOUT)
        tap("Create new account")
        waitUntilAtLeastOneExists(hasText(CREATE_FORM), TIMEOUT)
        tap(CREATE_FORM)
        waitUntilAtLeastOneExists(hasText(ACCOUNT_CREATED), TIMEOUT)
        waitForIdle()
        runOnIdle { keep.keep(Any()) { ended++ } }
        assertEquals(0, ended)

        runOnIdle { device.settings.language.value = AppLanguage.Ru }

        waitUntil(timeoutMillis = TIMEOUT) { ended == 1 }
        waitForIdle()
        assertEquals(0, count(ACCOUNT_CREATED), "the key screen is drawn again in Russian")
        assertTrue(device.session.state.value is SessionState.SignedIn)
        assertEquals(1, ended)
    }

    private companion object {
        const val TIMEOUT: Long = 10_000L
        const val UPDATE_REQUIRED: String = "Update required"
        const val ACCOUNT_CREATED: String = "Account Created!"
        const val KEY_NOT_FOUND: String = "Key not found"
        const val KEY_FORM: String = "Welcome Back"
        const val CREATE_FORM: String = "Create Account"
        const val RETRY: String = "Try again"
        const val STALE_KEY: String = "This saved key is out of date. Enter your current recovery key manually."
    }
}
