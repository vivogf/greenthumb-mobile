@file:OptIn(ExperimentalForeignApi::class)

package site.xmpp.greenthumb.ios

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSArgumentDomain
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults
import site.xmpp.greenthumb.core.platform.WRITTEN_LANGUAGE_KEY
import site.xmpp.greenthumb.core.platform.applyAppLanguage
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.IosAppSettingsStorage
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsPaneLanguageIosTest {
    private val suite = "gt-pane-language-test-" + NSUUID().UUIDString
    private val defaults = NSUserDefaults(suiteName = suite)
    private val dir = NSTemporaryDirectory() + "gt-pane-settings-" + NSUUID().UUIDString
    private val settings = IosAppSettingsStorage(dir)
    private val appLocalizations = listOf("en", "ru")
    private val englishDevice = listOf("en-US", "ru-US")

    @AfterTest
    fun cleanUp() {
        settings.close()
        defaults.removePersistentDomainForName(suite)
        NSFileManager.defaultManager.removeItemAtPath(dir, null)
    }

    // --- the decision ---

    @Test
    fun nothingChosenAnywhereFollowsTheDevice() {
        assertNull(settingsPaneChoice(appLanguage = null, deviceLanguage = "ru-RU", lastWritten = null))
        assertNull(languageToAdopt(saved = null, appLanguage = null, deviceLanguage = "ru-RU", lastWritten = null))
    }

    @Test
    fun aSettingsChoiceAfterAnInAppChoiceIsAdopted() {
        // In-app English, then Русский in Settings (the pane writes language-region tags).
        assertEquals("ru", languageToAdopt(saved = "en", appLanguage = "ru-US", deviceLanguage = "en-US", lastWritten = "en"))
    }

    @Test
    fun theAppsOwnWriteIsNotASettingsChoice() {
        assertNull(languageToAdopt(saved = "en", appLanguage = "en", deviceLanguage = "ru-RU", lastWritten = "en"))
        assertNull(languageToAdopt(saved = "ru", appLanguage = "ru", deviceLanguage = "en-US", lastWritten = "ru"))
        // The pane may write a region the app did not: same language, no change.
        assertNull(languageToAdopt(saved = "en", appLanguage = "en-GB", deviceLanguage = "ru-RU", lastWritten = "en"))
    }

    @Test
    fun aSettingsChoiceBeforeAnyInAppChoiceIsAdopted() {
        assertEquals("ru", languageToAdopt(saved = null, appLanguage = "ru-US", deviceLanguage = "en-US", lastWritten = null))
    }

    @Test
    fun aSettingsChoiceInAnInstallFromBeforeTheMarkerIsAdopted() {
        assertEquals("ru", languageToAdopt(saved = "en", appLanguage = "ru-US", deviceLanguage = "en-US", lastWritten = null))
    }

    @Test
    fun aSettingsChoiceThatMatchesTheSavedOneNeedsNoWrite() {
        assertEquals("ru", settingsPaneChoice(appLanguage = "ru", deviceLanguage = "en-US", lastWritten = null))
        assertNull(languageToAdopt(saved = "ru", appLanguage = "ru", deviceLanguage = "en-US", lastWritten = null))
    }

    @Test
    fun choosingTheDefaultInSettingsAdoptsTheDeviceLanguage() {
        // "Default" in the pane removes the app's AppleLanguages; the device language shows.
        assertEquals("en", languageToAdopt(saved = "ru", appLanguage = null, deviceLanguage = "en-US", lastWritten = "ru"))
        assertNull(languageToAdopt(saved = "en", appLanguage = null, deviceLanguage = "en-US", lastWritten = "en"))
    }

    @Test
    fun aLanguageTheAppDoesNotHaveIsIgnored() {
        assertNull(languageToAdopt(saved = "en", appLanguage = "de-DE", deviceLanguage = "en", lastWritten = "en"))
    }

    // --- the language iOS shows without the app's key ---

    @Test
    fun deviceLanguageIsTheFirstOneTheAppHas() {
        assertEquals("ru", deviceAppLanguage(listOf("de-DE", "ru-RU"), appLocalizations))
        assertEquals("en", deviceAppLanguage(listOf("en-US", "ru-US"), appLocalizations))
        assertNull(deviceAppLanguage(null, appLocalizations))
    }

    @Test
    fun aDeviceWithoutEnglishOrRussianShowsEnglish() {
        assertEquals("en", deviceAppLanguage(listOf("de-DE"), appLocalizations))
    }

    @Test
    fun choosingTheDefaultOnAGermanAndRussianDeviceAdoptsRussian() {
        val shown = deviceAppLanguage(listOf("de-DE", "ru-RU"), appLocalizations)
        assertEquals("ru", languageToAdopt(saved = "en", appLanguage = null, deviceLanguage = shown, lastWritten = "en"))
    }

    // --- the launch step over real defaults and the real settings store ---

    @Test
    fun appWriteRecordsTheWrittenLanguage() {
        applyAppLanguage(defaults, "ru")
        assertEquals("ru", defaults.stringForKey(WRITTEN_LANGUAGE_KEY))
        applyAppLanguage(defaults, "en")
        assertEquals("en", defaults.stringForKey(WRITTEN_LANGUAGE_KEY))
    }

    @Test
    fun launchSavesTheSettingsChoiceAsTheInAppLanguage() = runBlocking {
        settings.setLanguage(AppLanguage.En)
        applyAppLanguage(defaults, "en")
        defaults.setObject(listOf("ru-US", "en-US"), forKey = "AppleLanguages")

        adoptSettingsPaneLanguage(defaults, suite, englishDevice, appLocalizations, settings)

        assertEquals(AppLanguage.Ru, settings.language.first())
        assertEquals(listOf<Any?>("ru-US", "en-US"), defaults.persistentDomainForName(suite)?.get("AppleLanguages"))
    }

    @Test
    fun launchKeepsTheInAppChoiceWhenSettingsDidNotChange() = runBlocking {
        settings.setLanguage(AppLanguage.Ru)
        applyAppLanguage(defaults, "ru")

        adoptSettingsPaneLanguage(defaults, suite, englishDevice, appLocalizations, settings)

        assertEquals(AppLanguage.Ru, settings.language.first())
    }

    @Test
    fun deviceLanguagesIgnoreALaunchArgument() {
        // -AppleLanguages (xx) lands in the argument domain, which NSUserDefaults reads first.
        val standard = NSUserDefaults.standardUserDefaults
        val argument = standard.volatileDomainForName(NSArgumentDomain)
        standard.setVolatileDomain(argument + ("AppleLanguages" to listOf("xx")), NSArgumentDomain)
        try {
            assertEquals("xx", standard.stringArrayForKey("AppleLanguages")?.firstOrNull())
            assertNull(deviceAppleLanguages(standard))
        } finally {
            standard.setVolatileDomain(argument, NSArgumentDomain)
        }
        assertTrue(deviceAppleLanguages(standard).orEmpty().isNotEmpty())
    }

    @Test
    fun launchAfterTheDefaultRowSavesTheDeviceLanguage() = runBlocking {
        settings.setLanguage(AppLanguage.Ru)
        applyAppLanguage(defaults, "ru")
        defaults.removeObjectForKey("AppleLanguages")

        adoptSettingsPaneLanguage(defaults, suite, englishDevice, appLocalizations, settings)

        assertEquals(AppLanguage.En, settings.language.first())
    }

    @Test
    fun launchWithNoChoiceWritesNothing() = runBlocking {
        adoptSettingsPaneLanguage(defaults, suite, englishDevice, appLocalizations, settings)

        assertNull(settings.language.first())
        assertNull(defaults.persistentDomainForName(suite)?.get("AppleLanguages"))
    }
}
