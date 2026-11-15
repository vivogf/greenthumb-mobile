package site.xmpp.greenthumb.ios

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import platform.Foundation.NSUserDefaults
import site.xmpp.greenthumb.core.platform.APPLE_LANGUAGES
import site.xmpp.greenthumb.core.platform.WRITTEN_LANGUAGE_KEY
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.AppPreferencesStore
import site.xmpp.greenthumb.ui.components.uiLanguage

/*
 * iOS Settings → GreenThumb → Preferred Language writes the app's own `AppleLanguages`
 * (for example `["ru-US", "en-US"]`); its "Default" row removes the key. The in-app picker writes
 * the same key ([site.xmpp.greenthumb.core.platform.applyAppLanguage]) and records the tag it wrote.
 * At launch a different value means the user chose in Settings after the app's last write, so the
 * most recent choice is the Settings one: it is saved as the in-app language before the first frame.
 * Without this, the saved in-app choice would overwrite it.
 */

private const val SAVE_TIMEOUT_MS = 2_000L

/** The en/ru language chosen in iOS Settings since the app last wrote `AppleLanguages`, or null. */
internal fun settingsPaneChoice(appLanguage: String?, deviceLanguage: String?, lastWritten: String?): String? {
    // Without the app's key iOS shows the device language. That is a Settings choice only when the
    // app had written a key before (the pane removed it); on a fresh install it is just the device.
    val shown = appLanguage ?: deviceLanguage?.takeIf { lastWritten != null } ?: return null
    val tag = uiLanguage(shown).takeIf { AppLanguage.fromWire(it) != null } ?: return null
    return tag.takeIf { lastWritten == null || it != uiLanguage(lastWritten) }
}

/** The language to save as the in-app choice at launch, or null to keep [saved]. */
internal fun languageToAdopt(saved: String?, appLanguage: String?, deviceLanguage: String?, lastWritten: String?): String? =
    settingsPaneChoice(appLanguage, deviceLanguage, lastWritten)?.takeIf { it != saved }

/**
 * Saves a language chosen in iOS Settings as the in-app language. [domain] is the app's own
 * defaults domain (the bundle id), where the Settings pane writes.
 */
internal fun adoptSettingsPaneLanguage(defaults: NSUserDefaults, domain: String, settings: AppPreferencesStore) {
    val appLanguage = (defaults.persistentDomainForName(domain)?.get(APPLE_LANGUAGES) as? List<*>)
        ?.firstOrNull() as? String
    val deviceLanguage = defaults.stringArrayForKey(APPLE_LANGUAGES)?.firstOrNull() as? String
    val lastWritten = defaults.stringForKey(WRITTEN_LANGUAGE_KEY)
    // Most launches stop here without touching the settings store.
    settingsPaneChoice(appLanguage, deviceLanguage, lastWritten) ?: return
    // Blocking on purpose and only on the launch after a Settings change: the store already holds
    // the new language when the first frame reads it, so the old language never shows. On a
    // failure the saved in-app choice stays, as before.
    runCatching {
        runBlocking {
            withTimeout(SAVE_TIMEOUT_MS) {
                val saved = settings.getLanguage()?.wire
                val adopt = languageToAdopt(saved, appLanguage, deviceLanguage, lastWritten)
                AppLanguage.fromWire(adopt)?.let { settings.setLanguage(it) }
            }
        }
    }
}
