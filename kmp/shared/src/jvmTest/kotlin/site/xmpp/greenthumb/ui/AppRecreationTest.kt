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
import site.xmpp.greenthumb.App
import site.xmpp.greenthumb.core.network.ApiClient
import site.xmpp.greenthumb.core.network.GreenThumbApi
import site.xmpp.greenthumb.core.network.SessionRecoveryProvider
import site.xmpp.greenthumb.core.platform.Connectivity
import site.xmpp.greenthumb.core.platform.LocalRecoveryKeyVault
import site.xmpp.greenthumb.core.platform.PushTokens
import site.xmpp.greenthumb.core.platform.RecoveryKeyVault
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

    private companion object {
        const val TIMEOUT: Long = 10_000L
        const val KEY_NOT_FOUND: String = "Key not found"
        const val KEY_FORM: String = "Welcome Back"
        const val CREATE_FORM: String = "Create Account"
        const val RETRY: String = "Try again"
        const val STALE_KEY: String = "This saved key is out of date. Enter your current recovery key manually."
    }
}
