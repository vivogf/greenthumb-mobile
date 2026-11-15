package site.xmpp.greenthumb.core.platform

import androidx.compose.ui.text.intl.Locale
import platform.Foundation.NSLocale
import platform.Foundation.countryCode
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults
import platform.Foundation.languageCode
import platform.Foundation.preferredLanguages
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import site.xmpp.greenthumb.ui.components.calendarLocaleOf

class LocalAppLocaleIosTest {
    private val suite = "gt-locale-test-" + NSUUID().UUIDString
    private val defaults = NSUserDefaults(suiteName = suite)
    private val standard = NSUserDefaults.standardUserDefaults

    @AfterTest
    fun cleanUp() {
        defaults.removePersistentDomainForName(suite)
        standard.removeObjectForKey("AppleLanguages")
        standard.removeObjectForKey(WRITTEN_LANGUAGE_KEY)
    }

    @Test
    fun chosenTagIsStoredAsTheOnlyAppleLanguage() {
        applyAppLanguage(defaults, "ru")
        assertEquals(listOf<Any?>("ru"), defaults.persistentDomainForName(suite)?.get("AppleLanguages"))
        applyAppLanguage(defaults, "en")
        assertEquals(listOf<Any?>("en"), defaults.persistentDomainForName(suite)?.get("AppleLanguages"))
    }

    @Test
    fun noChoiceLeavesTheDeviceLanguage() {
        applyAppLanguage(defaults, null)
        assertNull(defaults.persistentDomainForName(suite)?.get("AppleLanguages"))
    }

    @Test
    fun localeCurrentReadsTheChosenLanguageAtOnce() {
        applyAppLanguage(standard, "ru")
        assertEquals("ru", NSLocale.preferredLanguages.firstOrNull())
        assertEquals("ru", Locale.current.language)
        applyAppLanguage(standard, "en")
        assertEquals("en", NSLocale.preferredLanguages.firstOrNull())
        assertEquals("en", Locale.current.language)
    }

    @Test
    fun calendarFollowsTheAppLanguage() {
        assertEquals("ru", calendarLocaleOf("ru").languageCode)
        assertEquals("en", calendarLocaleOf("en-US").languageCode)
    }

    @Test
    fun englishCalendarIsTheUsOneLikeAndroid() {
        assertEquals("US", calendarLocaleOf("en").countryCode)
        assertEquals("US", calendarLocaleOf("en-GB").countryCode)
        assertNull(calendarLocaleOf("ru").countryCode)
    }
}
