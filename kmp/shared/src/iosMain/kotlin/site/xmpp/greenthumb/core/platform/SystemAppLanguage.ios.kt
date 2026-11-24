package site.xmpp.greenthumb.core.platform

import site.xmpp.greenthumb.core.storage.AppPreferencesStore

// Язык приложения на iOS задаёт сессия владельца (Info.plist + AppleLanguages), системного выбора здесь нет.
internal actual fun systemAppLanguageOverride(): String? = null
internal actual val canChooseSystemAppLanguage: Boolean = false

internal actual suspend fun syncSystemAppLanguage(settings: AppPreferencesStore, tag: String?) {}
