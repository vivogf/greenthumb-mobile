package site.xmpp.greenthumb.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.staticCompositionLocalOf
import platform.Foundation.NSLocale
import platform.Foundation.NSUserDefaults
import platform.Foundation.preferredLanguages

internal const val APPLE_LANGUAGES = "AppleLanguages"

/** The tag the app itself last wrote to [APPLE_LANGUAGES] (see `ios/SettingsPaneLanguage.kt`). */
internal const val WRITTEN_LANGUAGE_KEY = "gt_app_language_written"

/**
 * iOS-actual: the chosen language becomes the app's own `AppleLanguages` default (`[tag]`).
 * `NSLocale.preferredLanguages` reads it live, and Compose's `Locale.current` and the string
 * resources read `preferredLanguages`, so the next composition of [AppLocalizedContent] (its key is
 * the provided tag) resolves the chosen language without a relaunch. The default persists, so the
 * first frame of the next launch is already in that language, before the settings store loads.
 *
 * `null` means "nothing chosen yet" (there is no "system" choice in the picker): the app default is
 * left alone, so before the first choice the app follows the device language, and the first
 * frames of a relaunch (settings not read yet) keep the saved choice.
 *
 * iOS Settings → GreenThumb → Preferred Language writes the same default. A choice made there is
 * saved as the in-app language at launch, before this object sees the settings value
 * (`ios/SettingsPaneLanguage.kt`), so the saved choice does not overwrite it.
 */
public actual object LocalAppLocale {
    private var applied: String? = null

    private val LocalAppLocale = staticCompositionLocalOf { preferredLanguageTag() }

    public actual val current: String
        @Composable get() = LocalAppLocale.current

    @Composable
    public actual infix fun provides(value: String?): ProvidedValue<*> {
        // Written during composition: harmless if the composition is discarded, the value is the
        // saved choice and writing it again changes nothing.
        if (value != null && value != applied) {
            applyAppLanguage(NSUserDefaults.standardUserDefaults, value)
            applied = value
        }
        return LocalAppLocale.provides(value ?: preferredLanguageTag())
    }
}

internal fun applyAppLanguage(defaults: NSUserDefaults, tag: String?) {
    if (tag == null) return
    defaults.setObject(listOf(tag), forKey = APPLE_LANGUAGES)
    defaults.setObject(tag, forKey = WRITTEN_LANGUAGE_KEY)
}

/** The device language before any choice, the chosen tag after one (the app default overrides). */
private fun preferredLanguageTag(): String = NSLocale.preferredLanguages.firstOrNull() as? String ?: "en"
