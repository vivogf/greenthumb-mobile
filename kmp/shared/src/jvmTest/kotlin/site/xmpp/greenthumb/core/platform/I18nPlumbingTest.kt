package site.xmpp.greenthumb.core.platform

import androidx.compose.ui.unit.LayoutDirection
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.w3c.dom.Element
import site.xmpp.greenthumb.core.network.ApiClient
import site.xmpp.greenthumb.core.network.FcmPushSubscriptions
import site.xmpp.greenthumb.core.network.GreenThumbApi
import site.xmpp.greenthumb.core.network.NoSessionRecoveryProvider
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.season.MemorySettings
import site.xmpp.greenthumb.ui.components.formatPickerDate
import site.xmpp.greenthumb.ui.screens.diagnosis.DiagnosisLogic
import site.xmpp.greenthumb.ui.screens.plantdetail.PlacePresets
import site.xmpp.greenthumb.ui.screens.species.IdentifyLogic

/** Языковая проводка M8: 16 языков, поставляемый список, системный выбор, провод запросов, направление, даты. */
class I18nPlumbingTest {

    // VAL-I18N-001

    @Test
    fun enumListsExactlyTheSixteenWireCodes() {
        assertEquals(
            listOf("en", "ru", "es", "pt-BR", "de", "fr", "it", "tr", "pl", "uk", "id", "ja", "ko", "zh-Hans", "hi", "ar"),
            AppLanguage.entries.map { it.wire },
        )
        AppLanguage.entries.forEach { assertEquals(it, AppLanguage.fromWire(it.wire)) }
        assertEquals(16, AppLanguage.entries.map { it.nativeName }.toSet().size)
    }

    @Test
    fun fromWireIsTolerant() {
        listOf("pt-BR", "pt_BR", "pt-br", "pt").forEach { assertEquals(AppLanguage.PtBr, AppLanguage.fromWire(it), it) }
        listOf("zh-Hans", "zh-CN", "zh_Hans_CN", "zh").forEach { assertEquals(AppLanguage.ZhHans, AppLanguage.fromWire(it), it) }
        listOf("in", "id", "id-ID", "in_ID").forEach { assertEquals(AppLanguage.Id, AppLanguage.fromWire(it), it) }
        assertEquals(AppLanguage.En, AppLanguage.fromWire("en-US"))
        assertEquals(AppLanguage.Ru, AppLanguage.fromWire("ru-RU"))
        listOf("sv", "xx", "", "  ", null).forEach { assertNull(AppLanguage.fromWire(it), "$it") }
        // 0.8.2 сохранял «en»/«ru».
        assertEquals(AppLanguage.En, AppLanguage.fromWire("en"))
        assertEquals(AppLanguage.Ru, AppLanguage.fromWire("ru"))
    }

    @Test
    fun effectiveLanguageFollowsTheSystemForEachOfSixteenCodes() {
        val system = mapOf(
            "en" to AppLanguage.En, "ru" to AppLanguage.Ru, "es" to AppLanguage.Es, "pt-BR" to AppLanguage.PtBr,
            "pt_BR" to AppLanguage.PtBr, "de" to AppLanguage.De, "fr" to AppLanguage.Fr, "it" to AppLanguage.It,
            "tr" to AppLanguage.Tr, "pl" to AppLanguage.Pl, "uk" to AppLanguage.Uk, "in" to AppLanguage.Id,
            "id-ID" to AppLanguage.Id, "ja" to AppLanguage.Ja, "ko" to AppLanguage.Ko, "zh-CN" to AppLanguage.ZhHans,
            "zh_Hans_CN" to AppLanguage.ZhHans, "hi" to AppLanguage.Hi, "ar" to AppLanguage.Ar,
            "sv" to AppLanguage.En, "nl" to AppLanguage.En, "" to AppLanguage.En,
        )
        system.forEach { (tag, expected) -> assertEquals(expected, effectiveAppLanguage(null, tag), tag) }
        assertEquals(AppLanguage.Ru, effectiveAppLanguage(AppLanguage.Ru, "de"))
    }

    // Поставляемые языки: пикер и locales_config.xml — один список.

    @Test
    fun localesConfigListsExactlyTheShippedLanguages() {
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
            .parse(File("../androidApp/src/main/res/xml/locales_config.xml"))
        val nodes = doc.getElementsByTagName("locale")
        val tags = (0 until nodes.length).map {
            (nodes.item(it) as Element).getAttributeNS("http://schemas.android.com/apk/res/android", "name")
        }
        assertEquals(AppLanguage.shipped.map { it.wire }, tags)
        val manifest = File("../androidApp/src/main/AndroidManifest.xml").readText()
        assertTrue("android:localeConfig=\"@xml/locales_config\"" in manifest, "localeConfig на <application>")
    }

    @Test
    fun shippedLanguagesHaveTheirResourceFolders() {
        assertEquals(AppLanguage.En, AppLanguage.shipped.first())
        AppLanguage.shipped.flatMap { it.resourceFolders }.forEach { folder ->
            assertTrue(File("src/commonMain/composeResources/values-$folder/strings.xml").isFile, folder)
            assertTrue(File("../androidApp/src/main/res/values-$folder/strings.xml").isFile, folder)
        }
        assertEquals(listOf("pt"), AppLanguage.PtBr.resourceFolders)
        assertEquals(listOf("zh"), AppLanguage.ZhHans.resourceFolders)
        assertEquals(listOf("in", "id"), AppLanguage.Id.resourceFolders)
    }

    // Системный выбор языка приложения (Android 13+) побеждает на старте.

    @Test
    fun differingShippedSystemChoiceIsWrittenBeforeTheFirstValue() = runBlocking {
        val settings = MemorySettings().apply { setLanguage(AppLanguage.Ru) }
        val first = settledAppLanguage(settings, "en-US").first()
        assertEquals(SettledLanguage(AppLanguage.En, AppLanguage.Ru), first)
        assertEquals(AppLanguage.En, settings.getLanguage())
    }

    @Test
    fun missingSameOrUnshippedSystemChoiceKeepsTheSavedLanguage() = runBlocking {
        for (system in listOf(null, "ru", "sv")) {
            val settings = MemorySettings().apply { setLanguage(AppLanguage.Ru) }
            assertEquals(SettledLanguage(AppLanguage.Ru, AppLanguage.Ru), settledAppLanguage(settings, system).first())
        }
        val fresh = MemorySettings()
        assertEquals(SettledLanguage(null, null), settledAppLanguage(fresh, null).first())
        // Непоставляемый язык (de до волны 1) не записывается.
        assertEquals(SettledLanguage(null, null), settledAppLanguage(fresh, "de").first())
    }

    // Смена языка при включённых пушах переподписывает (architecture §9 Q3).

    private class RecordingPush(var enabled: Boolean) : PushTokens() {
        val resubscribed = mutableListOf<String>()
        override suspend fun subscriptionStatus(): Boolean = enabled
        override suspend fun resubscribe(language: String): PushOutcome {
            resubscribed += language
            return PushOutcome.Subscribed("t")
        }
    }

    @Test
    fun followerResubscribesOnlyOnARealChangeWithPushOn() = runBlocking {
        val push = RecordingPush(enabled = true)
        val follower = PushLanguageFollower(push, scope = this)
        follower.onLanguage("ru", primeWith = "ru").join()
        follower.onLanguage("ru", primeWith = "en").join()
        assertEquals(emptyList(), push.resubscribed, "первый вызов только запоминает язык")
        follower.onLanguage("de", primeWith = "ru").join()
        follower.onLanguage("de", primeWith = "ru").join()
        assertEquals(listOf("de"), push.resubscribed)
        push.enabled = false
        follower.onLanguage("fr", primeWith = "ru").join()
        assertEquals(listOf("de"), push.resubscribed, "выключенные пуши не включаются сами")
    }

    @Test
    fun followerResubscribesWhenTheStartChoiceDiffersFromTheSavedOne() = runBlocking {
        // Системный выбор (en) заменил сохранённый ru до первого кадра: подписка всё ещё на ru.
        val push = RecordingPush(enabled = true)
        PushLanguageFollower(push, scope = this).onLanguage("en", primeWith = "ru").join()
        assertEquals(listOf("en"), push.resubscribed)
    }

    @Test
    fun legacyRuSubscriptionWithoutSavedLanguageMovesOnceAcrossRestarts() = runBlocking {
        // Подписка прежней версии без выбора языка ушла с "ru"; устройство английское.
        val settings = MemorySettings()
        val push = RecordingPush(enabled = true)
        PushLanguageFollower(push, settings, this)
            .onLanguage("en", primeWith = PushLanguageFollower.LEGACY_PUSH_LANGUAGE).join()
        assertEquals(listOf("en"), push.resubscribed)
        assertEquals("en", settings.pushLanguageSent)
        // Холодный старт: новый follower на процесс, сверка уже записана — повторной подписки нет.
        PushLanguageFollower(push, settings, this)
            .onLanguage("en", primeWith = PushLanguageFollower.LEGACY_PUSH_LANGUAGE).join()
        assertEquals(listOf("en"), push.resubscribed)
    }

    @Test
    fun failedOrUnavailableResubscribeIsRetriedOnTheNextStart() = runBlocking {
        val settings = MemorySettings()
        val failing = object : PushTokens() {
            var calls = 0
            override suspend fun subscriptionStatus(): Boolean = true
            override suspend fun resubscribe(language: String): PushOutcome {
                calls++
                return PushOutcome.Error("offline")
            }
        }
        PushLanguageFollower(failing, settings, this).onLanguage("en", primeWith = "ru").join()
        assertEquals(null, settings.pushLanguageSent, "неудача не записывается")
        PushLanguageFollower(failing, settings, this).onLanguage("en", primeWith = "ru").join()
        assertEquals(2, failing.calls)
        assertEquals(null, settings.pushLanguageSent)
        // Неудача, затем повтор в том же процессе (пересоздание Activity) уже онлайн: запрос уходит.
        var online = false
        val flaky = object : PushTokens() {
            val sent = mutableListOf<String>()
            override suspend fun subscriptionStatus(): Boolean = true
            override suspend fun resubscribe(language: String): PushOutcome {
                if (!online) return PushOutcome.Error("offline")
                sent += language
                return PushOutcome.Subscribed("t")
            }
        }
        val flakySettings = MemorySettings()
        val sameProcess = PushLanguageFollower(flaky, flakySettings, this)
        sameProcess.onLanguage("en", primeWith = "ru").join()
        online = true
        sameProcess.onLanguage("en", primeWith = "ru").join()
        assertEquals(listOf("en"), flaky.sent)
        assertEquals("en", flakySettings.pushLanguageSent)
        // Пуши выключены: сверять нечего, язык записан без запроса.
        val off = RecordingPush(enabled = false)
        val offSettings = MemorySettings()
        PushLanguageFollower(off, offSettings, this).onLanguage("de", primeWith = "ru").join()
        assertEquals(emptyList(), off.resubscribed)
        assertEquals("de", offSettings.pushLanguageSent)
    }

    // VAL-I18N-010: язык запросов — код языка UI для каждого из 16.

    @Test
    fun requestsCarryTheEffectiveLanguageForEachOfSixteen() = runBlocking {
        val bodies = mutableListOf<Pair<String, String>>()
        val engine = MockEngine { request ->
            bodies += request.url.encodedPath to ((request.body as? TextContent)?.text ?: "")
            respond("{}", HttpStatusCode.OK, headersOf("Content-Type", "application/json"))
        }
        val api = GreenThumbApi(ApiClient(engine, NoSessionRecoveryProvider))
        val cases = AppLanguage.entries.map { Triple(it, null, it.wire) } +
            listOf(Triple(null, "sv", "en"), Triple(null, "in", "id"), Triple(null, "in-ID", "id"))
        for ((saved, system, expected) in cases) {
            bodies.clear()
            val language = effectiveAppLanguage(saved as AppLanguage?, system ?: "en").wire
            runCatching { FcmPushSubscriptions(api).subscribe("tok", "android", language) }
            runCatching { api.diagnosePlant("p1", "data:image/jpeg;base64,AA==", null, DiagnosisLogic.wireLanguage(language)) }
            runCatching { api.diagnoseWithoutPlant("data:image/jpeg;base64,AA==", null, DiagnosisLogic.wireLanguage(language)) }
            runCatching { api.identifySpecies("data:image/jpeg;base64,AA==", IdentifyLogic.wireLanguage(language)) }
            val byPath = bodies.toMap()
            assertTrue("\"language\":\"$expected\"" in byPath.getValue("/api/push/subscribe-fcm"), "$saved/$system push")
            assertTrue("\"language\":\"$expected\"" in byPath.getValue("/api/plants/p1/diagnose"), "$saved/$system diagnose")
            assertTrue("\"language\":\"$expected\"" in byPath.getValue("/api/diagnose"), "$saved/$system diagnose")
            assertTrue("\"lang\":\"$expected\"" in byPath.getValue("/api/species/identify"), "$saved/$system identify")
        }
    }

    @Test
    fun noHardCodedRussianPushFallback() {
        listOf(
            "src/commonMain/kotlin/site/xmpp/greenthumb/App.kt",
            "src/commonMain/kotlin/site/xmpp/greenthumb/ui/nav/GtAppNavGraph.kt",
            "src/commonMain/kotlin/site/xmpp/greenthumb/core/platform/FcmTokenRotationColdStart.kt",
        ).forEach { path -> assertFalse("?: \"ru\"" in File(path).readText(), path) }
    }

    // Направление и даты.

    @Test
    fun layoutDirectionIsRtlOnlyForArabic() {
        assertEquals(LayoutDirection.Rtl, layoutDirectionOf("ar"))
        assertEquals(LayoutDirection.Rtl, layoutDirectionOf("ar-EG"))
        AppLanguage.entries.filter { it != AppLanguage.Ar }.forEach {
            assertEquals(LayoutDirection.Ltr, layoutDirectionOf(it.wire), it.wire)
        }
        assertEquals(LayoutDirection.Ltr, layoutDirectionOf(""))
    }

    @Test
    fun datesUsePlatformFormattersBeyondEnRu() {
        assertEquals("09/25/2026", formatPickerDate("2026-09-25", "en"))
        assertEquals("25.09.2026", formatPickerDate("2026-09-25", "ru"))
        assertEquals("25.09.2026", formatPickerDate("2026-09-25", "de"))
        assertEquals("25/09/2026", formatPickerDate("2026-09-25", "fr"))
        assertEquals("2026/09/25", formatPickerDate("2026-09-25", "ja"))
        assertEquals("09/25/2026", formatPickerDate("2026-09-25", "sv"), "чужой язык — en")
        val arabic = formatPickerDate("2026-09-25", "ar")
        assertTrue("2026" in arabic && "25" in arabic, arabic)
        assertTrue(arabic.none { it in '\u0660'..'\u0669' || it in '\u06F0'..'\u06F9' }, "латинские цифры: $arabic")
        AppLanguage.entries.forEach { language ->
            val shown = formatPickerDate(LocalDate(2026, 1, 9).toString(), language.wire)
            assertTrue("2026" in shown, "${language.wire}: $shown")
        }
    }

    @Test
    fun unshippedLanguagesFallBackToEnglishPlaceLabels() {
        assertEquals(PlacePresets.en, PlacePresets.labelsFor("de"))
        assertEquals(PlacePresets.ru, PlacePresets.labelsFor("ru-RU"))
        assertNotEquals(PlacePresets.en, PlacePresets.labelsFor("ru"))
    }
}
