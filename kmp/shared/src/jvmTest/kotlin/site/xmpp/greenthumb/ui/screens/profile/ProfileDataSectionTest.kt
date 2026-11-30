package site.xmpp.greenthumb.ui.screens.profile

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import kotlinx.coroutines.runBlocking
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.platform.PushTokens
import site.xmpp.greenthumb.core.storage.SessionManager
import site.xmpp.greenthumb.ui.screens.login.RecordedCall
import site.xmpp.greenthumb.ui.screens.login.VAULT_TEST_KEY
import site.xmpp.greenthumb.ui.screens.login.VaultFakeSettings
import site.xmpp.greenthumb.ui.screens.login.loginRecoveryResponder
import site.xmpp.greenthumb.ui.screens.login.vaultSession
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Profile «Данные» / "Data": export and import entries, and the unencrypted-file warning before any export. */
@OptIn(ExperimentalTestApi::class)
class ProfileDataSectionTest {

    private val originalLocale: Locale = Locale.getDefault()

    @AfterTest
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    private class Counter {
        var exports = 0
    }

    private fun signedIn(calls: MutableList<RecordedCall>): SessionManager {
        val session = vaultSession(calls, loginRecoveryResponder())
        runBlocking { session.signInWithRecoveryKey(VAULT_TEST_KEY) }
        calls.clear()
        return session
    }

    private fun ComposeUiTest.show(
        session: SessionManager,
        locale: String,
        onExport: (() -> Unit)?,
        onImport: (() -> Unit)? = null,
    ) {
        setContent {
            AppEnvironment(customAppLocale = locale) {
                GreenThumbTheme(darkTheme = false) {
                    ProfileScreen(
                        session = session,
                        settings = VaultFakeSettings(),
                        push = PushTokens(),
                        pushLanguage = { locale },
                        onExportData = onExport,
                        onImportData = onImport,
                    )
                }
            }
        }
    }

    private fun ComposeUiTest.click(text: String) {
        waitUntilAtLeastOneExists(hasText(text) and hasClickAction(), TIMEOUT)
        onNode(hasText(text) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun isButton() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    @Test
    fun englishSectionHasBothActionsAsButtons() = runSkikoComposeUiTest {
        val calls = CopyOnWriteArrayList<RecordedCall>()
        show(signedIn(calls), "en", onExport = {}, onImport = {})
        waitUntilAtLeastOneExists(hasText("Data"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Export data") and isButton(), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Import data") and isButton(), TIMEOUT)
        // Соседние разделы остаются на своих местах.
        waitUntilAtLeastOneExists(hasText("Sign Out"), TIMEOUT)
    }

    @Test
    fun exportWarnsFirstAndCancelStartsNothing() = runSkikoComposeUiTest {
        val calls = CopyOnWriteArrayList<RecordedCall>()
        val counter = Counter()
        show(signedIn(calls), "en", onExport = { counter.exports++ })
        click("Export data")
        waitUntilAtLeastOneExists(hasText("not encrypted", substring = true), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("plants, journal and photos", substring = true), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("does not contain your recovery key", substring = true), TIMEOUT)
        click("Cancel")
        waitUntilDoesNotExist(hasText("not encrypted", substring = true), TIMEOUT)
        waitForIdle()
        assertEquals(0, counter.exports)
        assertTrue(calls.none { it.path.startsWith("/api/plants") }, calls.toString())

        click("Export data")
        waitUntilAtLeastOneExists(hasText("Continue") and hasClickAction(), TIMEOUT)
        val confirm = onNode(hasText("Continue") and hasClickAction())
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        runOnIdle {
            confirm()
            confirm()
        }
        waitUntil(timeoutMillis = TIMEOUT) { counter.exports == 1 }
        waitUntilDoesNotExist(hasText("not encrypted", substring = true), TIMEOUT)
        assertEquals(1, counter.exports)
    }

    @Test
    fun russianSectionAndWarning() = runSkikoComposeUiTest {
        val calls = CopyOnWriteArrayList<RecordedCall>()
        show(signedIn(calls), "ru", onExport = {}, onImport = {})
        waitUntilAtLeastOneExists(hasText("Данные"), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Импорт данных") and isButton(), TIMEOUT)
        click("Экспорт данных")
        waitUntilAtLeastOneExists(hasText("не зашифрован", substring = true), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("ключа восстановления", substring = true), TIMEOUT)
        waitUntilAtLeastOneExists(hasText("Продолжить"), TIMEOUT)
    }

    @Test
    fun noEntriesWithoutPlatformSupport() = runSkikoComposeUiTest {
        val calls = CopyOnWriteArrayList<RecordedCall>()
        show(signedIn(calls), "en", onExport = null)
        waitUntilAtLeastOneExists(hasText("Sign Out"), TIMEOUT)
        assertTrue(onAllNodes(hasText("Export data")).fetchSemanticsNodes().isEmpty())
        assertTrue(onAllNodes(hasText("Import data")).fetchSemanticsNodes().isEmpty())
    }

    private companion object {
        const val TIMEOUT = 10_000L
    }
}
