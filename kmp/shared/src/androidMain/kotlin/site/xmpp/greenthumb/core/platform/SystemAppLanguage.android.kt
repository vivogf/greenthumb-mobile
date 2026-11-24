package site.xmpp.greenthumb.core.platform

import android.os.Build
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.AppPreferencesStore

internal actual val canChooseSystemAppLanguage: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

internal actual fun systemAppLanguageOverride(): String? = AppLocale.systemAppLocale()?.toLanguageTag()

internal actual suspend fun chooseAppLanguage(settings: AppPreferencesStore, language: AppLanguage?) {
    if (canChooseSystemAppLanguage) AppLocale.choose(settings, language)
    else if (language != null) settings.setLanguage(language)
}

internal actual suspend fun syncSystemAppLanguage(settings: AppPreferencesStore, tag: String?) {
    if (canChooseSystemAppLanguage) AppLocale.remember(tag, settings)
}
