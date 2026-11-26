@file:OptIn(kotlin.io.path.ExperimentalPathApi::class)

package site.xmpp.greenthumb.ui.screens.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilDoesNotExist
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.toPath
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import site.xmpp.greenthumb.App
import site.xmpp.greenthumb.core.network.AccountSession
import site.xmpp.greenthumb.core.network.ApiClient
import site.xmpp.greenthumb.core.network.GreenThumbApi
import site.xmpp.greenthumb.core.network.SessionRecoveryProvider
import site.xmpp.greenthumb.core.network.UserDto
import site.xmpp.greenthumb.core.platform.Connectivity
import site.xmpp.greenthumb.core.platform.PushTokens
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.AppPreferencesStore
import site.xmpp.greenthumb.core.storage.AppSettingsKeys
import site.xmpp.greenthumb.core.storage.HandoffSource
import site.xmpp.greenthumb.core.storage.JvmPlantDatabases
import site.xmpp.greenthumb.core.storage.LayoutMode
import site.xmpp.greenthumb.core.storage.SecureKeyValueStore
import site.xmpp.greenthumb.core.storage.SecureStoreKeys
import site.xmpp.greenthumb.core.storage.SessionManager
import site.xmpp.greenthumb.core.storage.ThemePreference
import site.xmpp.greenthumb.data.AccountPlantGate
import site.xmpp.greenthumb.data.PlantRepository
import site.xmpp.greenthumb.data.PlantRepositoryOpener

/**
 * Recovery-key QR export (architecture §5.3, VAL-CROSS-013 desktop branch):
 * Profile → "Show key as QR code" → QR screen → Back returns to Profile with
 * the session intact. The key itself is never rendered as text on the QR screen.
 * Doubles follow DeleteAccountScreenTest (private there).
 */
@OptIn(ExperimentalTestApi::class)
class RecoveryKeyQrScreenTest {

    private var originalLocale: java.util.Locale? = null

    private var harness: Harness? = null

    @AfterTest
    fun cleanup() {
        harness?.close()
        harness = null
        originalLocale?.let { java.util.Locale.setDefault(it) }
        originalLocale = null
    }

    // ------------------------------------------------------------------
    // Двойники (механика ProfileScreenTest)
    // ------------------------------------------------------------------

    private class FakeSecureStore : SecureKeyValueStore {
        val map = linkedMapOf<String, String>()

        override suspend fun get(key: String): String? = map[key]

        override suspend fun set(key: String, value: String): Boolean {
            map[key] = value
            return true
        }

        override suspend fun remove(key: String) {
            map.remove(key)
        }
    }

    private class FakeSettings : AppPreferencesStore {
        val map = mutableMapOf<String, String>()
        private val languageState = MutableStateFlow<AppLanguage?>(null)
        private val themeState = MutableStateFlow<ThemePreference?>(null)
        private val layoutState = MutableStateFlow<LayoutMode?>(null)
        private val introState = MutableStateFlow(false)
        private val cachedUserState = MutableStateFlow<UserDto?>(null)

        override suspend fun getLanguage(): AppLanguage? =
            map[AppSettingsKeys.LANGUAGE]?.let { AppLanguage.fromWire(it) }

        override suspend fun setLanguage(language: AppLanguage) {
            map[AppSettingsKeys.LANGUAGE] = language.wire
            languageState.value = language
        }

        override suspend fun getLayoutMode(): LayoutMode? =
            map[AppSettingsKeys.LAYOUT_MODE]?.let { LayoutMode.fromWire(it) }

        override suspend fun setLayoutMode(mode: LayoutMode) {
            map[AppSettingsKeys.LAYOUT_MODE] = mode.wire
            layoutState.value = mode
        }

        override suspend fun getTheme(): ThemePreference? =
            map[AppSettingsKeys.THEME]?.let { ThemePreference.fromWire(it) }

        override suspend fun setTheme(theme: ThemePreference) {
            map[AppSettingsKeys.THEME] = theme.wire
            themeState.value = theme
        }

        override suspend fun isIntroSeen(): Boolean =
            map[AppSettingsKeys.INTRO_SEEN] == "1"

        override suspend fun setIntroSeen() {
            map[AppSettingsKeys.INTRO_SEEN] = "1"
            introState.value = true
        }

        override suspend fun getCachedUser(): UserDto? = cachedUserState.value

        override suspend fun setCachedUser(user: UserDto) {
            cachedUserState.value = user
        }

        override suspend fun clearCachedUser() {
            cachedUserState.value = null
        }

        override val language: Flow<AppLanguage?> = languageState
        override val layoutMode: Flow<LayoutMode?> = layoutState
        override val theme: Flow<ThemePreference?> = themeState
        override val introSeen: Flow<Boolean> = introState
        override val cachedUser: Flow<UserDto?> = cachedUserState

        override suspend fun applyLegacyHandoffValues(
            language: AppLanguage?,
            theme: ThemePreference?,
            layoutMode: LayoutMode?,
            introSeen: Boolean?,
        ) {
            language?.let { setLanguage(it) }
            theme?.let { setTheme(it) }
            layoutMode?.let { setLayoutMode(it) }
            if (introSeen == true) setIntroSeen()
        }
    }

    private class NoHandoff : HandoffSource {
        override fun readHandoff(): site.xmpp.greenthumb.core.storage.HandoffPayload? = null

        override fun clearHandoff() {}
    }

    private class FakeServer {
        var meCount = 0
        var plantsCount = 0
        var createCount = 0
        var deleteAccountCount = 0
        var deleteAccountStatus: HttpStatusCode = HttpStatusCode.OK

        private val JSON_HEADERS = headersOf("Content-Type", "application/json")

        /** Live cookie session whose `/api/auth/me` carries no `recovery_key`. */
        var meSignedInWithoutKey = false

        private fun userJson(): String =
            """{"user":{"id":83,"name":"kmp-val-delacc","recovery_key":"key-delacc-83",""" +
                """"notification_time":"09:00","created_at":"2026-10-01T10:00:00.000Z"}}"""

        private fun userJsonWithoutKey(): String =
            """{"user":{"id":83,"name":"kmp-val-delacc",""" +
                """"notification_time":"09:00","created_at":"2026-10-01T10:00:00.000Z"}}"""

        val handler: MockRequestHandler = { request ->
            when (request.url.encodedPath) {
                "/api/auth/me" -> {
                    meCount++
                    if (meSignedInWithoutKey) {
                        respond(userJsonWithoutKey(), HttpStatusCode.OK, JSON_HEADERS)
                    } else {
                        respond(userJson(), HttpStatusCode.Unauthorized, JSON_HEADERS)
                    }
                }
                "/api/plants" -> {
                    plantsCount++
                    respond("[]", HttpStatusCode.OK, JSON_HEADERS)
                }
                "/api/auth/create-anonymous" -> {
                    createCount++
                    respond(userJson(), HttpStatusCode.OK, JSON_HEADERS)
                }
                "/api/auth/account" -> {
                    deleteAccountCount++
                    respond("""{"success":true}""", deleteAccountStatus, JSON_HEADERS)
                }
                else -> respond("{}", HttpStatusCode.NotFound, JSON_HEADERS)
            }
        }
    }

    private class Harness(
        val server: FakeServer,
        val settings: FakeSettings,
        val secure: FakeSecureStore,
        val session: SessionManager,
        val opener: PlantRepositoryOpener,
        val connectivity: Connectivity,
        private val client: ApiClient,
        private val repos: MutableList<PlantRepository>,
        private val dir: File,
    ) : AutoCloseable {
        override fun close() {
            repos.forEach { repo -> runCatching { repo.close() } }
            runCatching { client.close() }
            runCatching { connectivity.close() }
            runCatching { dir.toPath().deleteRecursively() }
        }
    }

    private class InMemoryRecoveryProvider(
        private val secure: FakeSecureStore,
        private val settings: FakeSettings,
    ) : SessionRecoveryProvider {
        override suspend fun getRecoveryKey(): String? =
            secure.get(SecureStoreKeys.RECOVERY_KEY)

        override suspend fun onSessionReset() {
            secure.remove(SecureStoreKeys.RECOVERY_KEY)
            settings.clearCachedUser()
        }
    }

    private fun newHarness(): Harness {
        if (originalLocale == null) originalLocale = java.util.Locale.getDefault()
        val dir: File = File.createTempFile("gt-keyqr-screen", "").let { f ->
            f.delete()
            f
        }
        assertTrue(dir.mkdirs() || dir.isDirectory, "temp dir created")
        val databases = JvmPlantDatabases(dir)
        val server = FakeServer()
        val settings = FakeSettings()
        val secure = FakeSecureStore()
        val client = ApiClient(MockEngine(server.handler), InMemoryRecoveryProvider(secure, settings))
        val api = GreenThumbApi(client)
        val session = SessionManager(secure, settings, NoHandoff(), api)
        val gate = AccountPlantGate(
            openDatabase = { userId -> databases.open(userId) },
            deleteDatabase = { userId -> databases.delete(userId) },
            api = api,
            session = AccountSession(),
        )
        val repos = mutableListOf<PlantRepository>()
        val opener = PlantRepositoryOpener { userId ->
            gate.open(userId).also { repo ->
                synchronized(repos) { if (repos.none { it === repo }) repos.add(repo) }
            }
        }
        val connectivity = Connectivity(Any())
        return Harness(server, settings, secure, session, opener, connectivity, client, repos, dir)
            .also { harness = it }
    }

    private fun FakeSettings.presetEnglish(): Unit = runBlocking {
        setLanguage(AppLanguage.En)
    }

    // ------------------------------------------------------------------
    // Пролог: welcome → login → create → вкладки → Profile
    // (без push-параметра: дефолтная заглушка, кейсы пушей не трогают)
    // ------------------------------------------------------------------

    private fun androidx.compose.ui.test.ComposeUiTest.openProfileTab() {
        waitUntilAtLeastOneExists(hasText("Skip"), TIMEOUT)
        onNodeWithText("Skip").performClick()
        waitUntilAtLeastOneExists(hasText("Create New Account"), TIMEOUT)
        onNodeWithText("Create New Account").performClick()
        waitUntilAtLeastOneExists(hasText("Create Account"), TIMEOUT)
        onNode(hasClickAction() and hasText("Create Account")).performClick()
        waitUntil(timeoutMillis = TIMEOUT) { harness!!.server.createCount >= 1 }
        onNodeWithText("I've Saved My Key", substring = true).performClick()
        waitUntilAtLeastOneExists(hasText("Maybe later"), TIMEOUT)
        onNodeWithText("Maybe later").performClick()
        waitUntil(timeoutMillis = TIMEOUT) { harness!!.server.plantsCount >= 1 }
        waitUntilAtLeastOneExists(hasText("Plants"), TIMEOUT)
        onNodeWithText("Profile").performClick()
        waitUntilAtLeastOneExists(hasText("My Profile"), TIMEOUT)
    }

    private fun hasSubText(value: String) = hasText(value, substring = true)

    private fun androidx.compose.ui.test.ComposeUiTest.clickAt(
        matcher: androidx.compose.ui.test.SemanticsMatcher,
        index: Int = 0,
    ) {
        onAllNodes(matcher)[index].performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.OnClick,
        )
    }

    private fun androidx.compose.ui.test.ComposeUiTest.clickByLabel(text: String) {
        clickAt(hasClickAction() and hasText(text))
    }

    // ------------------------------------------------------------------
    // Cases
    // ------------------------------------------------------------------

    @Test
    fun keyQr_opensFromProfile_backReturnsToProfile() {
        val graph = newHarness()
        graph.settings.presetEnglish()
        runDesktopComposeUiTest {
            setContent { App(graph.session, graph.connectivity, graph.opener, graph.settings, PushTokens()) }
            openProfileTab()

            clickByLabel("Show key as QR code")
            waitUntilAtLeastOneExists(hasText("Recovery key QR code"), TIMEOUT)
            waitUntilAtLeastOneExists(hasContentDescription("QR code with your recovery key"), TIMEOUT)
            waitUntilAtLeastOneExists(hasSubText("Screenshots are blocked"), TIMEOUT)
            assertEquals(0, onAllNodes(hasSubText("key-delacc-83")).fetchSemanticsNodes().size, "key is not shown as text")

            onNode(hasContentDescription("Back") and hasClickAction()).performClick()
            waitUntilAtLeastOneExists(hasText("My Profile"), TIMEOUT)
            waitUntilDoesNotExist(hasText("Recovery key QR code"), TIMEOUT)
            assertEquals("key-delacc-83", secureKey(graph), "session key untouched")

            runOnIdle { graph.close() }
        }
    }

    @Test
    fun keyQr_backChevronPointsLeftLikeOtherScreens() {
        val graph = newHarness()
        graph.settings.presetEnglish()
        runDesktopComposeUiTest {
            setContent { App(graph.session, graph.connectivity, graph.opener, graph.settings, PushTokens()) }
            openProfileTab()

            clickByLabel("Show key as QR code")
            waitUntilAtLeastOneExists(hasText("Recovery key QR code"), TIMEOUT)

            // Direction is visual, not semantic: a left chevron is taller than wide and its point
            // is in the middle of the left edge; a down chevron is wider than tall.
            val pixels = onNode(hasContentDescription("Back") and hasClickAction()).captureToImage().toPixelMap()
            val bounds = pixels.paintedBounds()
            assertTrue(
                bounds.heightPx > bounds.widthPx,
                "back chevron is vertical, not down: silhouette ${bounds.widthPx}×${bounds.heightPx} px",
            )
            assertTrue(
                bounds.leftCenterPx > 0 && bounds.rightCenterPx == 0,
                "back chevron points left, not right: " +
                    "left center ${bounds.leftCenterPx}px, right center ${bounds.rightCenterPx}px",
            )

            runOnIdle { graph.close() }
        }
    }

    @Test
    fun keyQr_russianLabels() {
        val graph = newHarness()
        graph.settings.presetEnglish()
        runDesktopComposeUiTest {
            setContent { App(graph.session, graph.connectivity, graph.opener, graph.settings, PushTokens()) }
            openProfileTab()
            runBlocking { graph.settings.setLanguage(AppLanguage.Ru) }
            waitUntilAtLeastOneExists(hasText("Показать ключ QR-кодом"), TIMEOUT)
            clickByLabel("Показать ключ QR-кодом")
            waitUntilAtLeastOneExists(hasText("QR-код ключа восстановления"), TIMEOUT)
            waitUntilAtLeastOneExists(hasContentDescription("QR-код с вашим ключом восстановления"), TIMEOUT)

            runOnIdle { graph.close() }
        }
    }

    @Test
    fun keyQr_serverOmitsKey_rendersFromStoredKey() {
        val graph = newHarness()
        graph.settings.presetEnglish()
        graph.server.meSignedInWithoutKey = true
        runBlocking { graph.secure.set(SecureStoreKeys.RECOVERY_KEY, "stored-qr-key-83") }
        runDesktopComposeUiTest {
            setContent { App(graph.session, graph.connectivity, graph.opener, graph.settings, PushTokens()) }
            waitUntilAtLeastOneExists(hasText("Plants"), TIMEOUT)
            onNodeWithText("Profile").performClick()
            waitUntilAtLeastOneExists(hasText("My Profile"), TIMEOUT)

            clickByLabel("Show key as QR code")
            waitUntilAtLeastOneExists(hasText("Recovery key QR code"), TIMEOUT)
            waitUntilAtLeastOneExists(hasTestTag("keyQr_code"), TIMEOUT)
            assertEquals(0, onAllNodes(hasText("Key not found")).fetchSemanticsNodes().size)
            assertEquals(0, onAllNodes(hasSubText("stored-qr-key-83")).fetchSemanticsNodes().size, "key is not shown as text")
            val image = onNode(hasTestTag("keyQr_code")).captureToImage()
            val pixels = IntArray(image.width * image.height)
            image.readPixels(pixels)
            val bitmap = com.google.zxing.BinaryBitmap(
                com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(image.width, image.height, pixels)),
            )
            val decoded = com.google.zxing.qrcode.QRCodeReader()
                .decode(bitmap, mapOf(com.google.zxing.DecodeHintType.TRY_HARDER to true)).text
            assertEquals("stored-qr-key-83", decoded, "the QR encodes the stored key")

            runOnIdle { graph.close() }
        }
    }

    @Test
    fun keyQr_unfinishedKeyChange_showsBothKeysWithNote() {
        val graph = newHarness()
        graph.settings.presetEnglish()
        graph.server.meSignedInWithoutKey = true
        runBlocking {
            graph.secure.set(SecureStoreKeys.RECOVERY_KEY, "stored-qr-key-83")
            // A change whose confirm never finished (this fake answers confirm with 404).
            graph.secure.set(SecureStoreKeys.RECOVERY_KEY_PENDING, "pending-qr-key-84")
        }
        runDesktopComposeUiTest {
            setContent { App(graph.session, graph.connectivity, graph.opener, graph.settings, PushTokens()) }
            waitUntilAtLeastOneExists(hasText("Plants"), TIMEOUT)
            onNodeWithText("Profile").performClick()
            waitUntilAtLeastOneExists(hasText("My Profile"), TIMEOUT)

            clickByLabel("Show key as QR code")
            waitUntilAtLeastOneExists(hasText("Recovery key QR code"), TIMEOUT)
            waitUntilAtLeastOneExists(hasSubText("key change is not finished"), TIMEOUT)
            waitUntilAtLeastOneExists(hasTestTag("keyQr_code"), TIMEOUT)
            waitUntilAtLeastOneExists(hasTestTag("keyQr_newCode"), TIMEOUT)
            fun decode(tag: String): String {
                // With the M10 type scale the second code sits below the fold of the test window.
                onNode(hasTestTag(tag)).performScrollTo()
                val image = onNode(hasTestTag(tag)).captureToImage()
                val pixels = IntArray(image.width * image.height)
                image.readPixels(pixels)
                val bitmap = com.google.zxing.BinaryBitmap(
                    com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(image.width, image.height, pixels)),
                )
                return com.google.zxing.qrcode.QRCodeReader()
                    .decode(bitmap, mapOf(com.google.zxing.DecodeHintType.TRY_HARDER to true)).text
            }
            // The server has not proven the new key: both are shown, the current one first.
            assertEquals("stored-qr-key-83", decode("keyQr_code"), "the current key")
            assertEquals("pending-qr-key-84", decode("keyQr_newCode"), "the new key")
            assertEquals("stored-qr-key-83", secureKey(graph), "the old key stays")

            runOnIdle { graph.close() }
        }
    }

    @Test
    fun keyQr_keyMissingFromStorage_showsKeyNotFound() {
        val graph = newHarness()
        graph.settings.presetEnglish()
        graph.server.meSignedInWithoutKey = true
        runDesktopComposeUiTest {
            setContent { App(graph.session, graph.connectivity, graph.opener, graph.settings, PushTokens()) }
            waitUntilAtLeastOneExists(hasText("Plants"), TIMEOUT)
            onNodeWithText("Profile").performClick()
            waitUntilAtLeastOneExists(hasText("My Profile"), TIMEOUT)

            clickByLabel("Show key as QR code")
            waitUntilAtLeastOneExists(hasText("Recovery key QR code"), TIMEOUT)
            waitUntilAtLeastOneExists(hasText("Key not found"), TIMEOUT)
            assertEquals(0, onAllNodes(hasTestTag("keyQr_code")).fetchSemanticsNodes().size, "no QR without a key")

            runOnIdle { graph.close() }
        }
    }

    private data class PaintedBounds(
        val widthPx: Int,
        val heightPx: Int,
        val leftCenterPx: Int,
        val rightCenterPx: Int,
    )

    private fun PixelMap.paintedBounds(): PaintedBounds {
        val background = dominantColor()
        val painted = Array(height) { BooleanArray(width) }
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (colorDistance(this[x, y], background) > 0.18f) {
                    painted[y][x] = true
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        assertTrue(maxX >= minX && maxY >= minY, "the Back button capture has a painted chevron")

        // A left chevron has its point in the middle of the left edge; the right middle is empty
        // except for the upper and lower ends. A right chevron is the mirror image.
        var leftCenter = 0
        var rightCenter = 0
        val widthSpan = (maxX - minX).coerceAtLeast(1).toFloat()
        val heightSpan = (maxY - minY).coerceAtLeast(1).toFloat()
        for (y in minY..maxY) {
            for (x in minX..maxX) {
                if (!painted[y][x]) continue
                val nx = (x - minX) / widthSpan
                val ny = (y - minY) / heightSpan
                if (ny in 0.35f..0.65f) {
                    if (nx <= 0.25f) leftCenter++
                    if (nx >= 0.75f) rightCenter++
                }
            }
        }
        return PaintedBounds(
            widthPx = maxX - minX + 1,
            heightPx = maxY - minY + 1,
            leftCenterPx = leftCenter,
            rightCenterPx = rightCenter,
        )
    }

    private fun PixelMap.dominantColor(): Color {
        val counts = mutableMapOf<Color, Int>()
        for (y in 0 until height) {
            for (x in 0 until width) {
                val color = this[x, y]
                counts[color] = (counts[color] ?: 0) + 1
            }
        }
        return counts.maxByOrNull { it.value }?.key ?: Color.Transparent
    }

    private fun colorDistance(first: Color, second: Color): Float =
        abs(first.red - second.red) +
            abs(first.green - second.green) +
            abs(first.blue - second.blue) +
            abs(first.alpha - second.alpha)

    private fun secureKey(graph: Harness): String? = runBlocking {
        graph.secure.get(SecureStoreKeys.RECOVERY_KEY)
    }

    private companion object {
        const val TIMEOUT: Long = 10_000L
    }
}
