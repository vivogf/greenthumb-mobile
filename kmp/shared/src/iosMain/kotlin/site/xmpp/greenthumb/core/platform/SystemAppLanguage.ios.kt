package site.xmpp.greenthumb.core.platform

import kotlinx.coroutines.flow.first
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.AppPreferencesStore

// Язык приложения на iOS задаёт сессия владельца (Info.plist + AppleLanguages), системного выбора здесь нет.
internal actual fun systemAppLanguageOverride(): String? = null
internal actual val canChooseSystemAppLanguage: Boolean = false

internal actual suspend fun chooseAppLanguage(settings: AppPreferencesStore, language: AppLanguage?) {
    if (language != null) settings.setLanguage(language)
}

internal actual suspend fun settlePlatformAppLanguage(settings: AppPreferencesStore): AppLanguage? =
    settings.language.first()
