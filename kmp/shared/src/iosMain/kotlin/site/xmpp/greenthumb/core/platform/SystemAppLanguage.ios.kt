package site.xmpp.greenthumb.core.platform

// Язык приложения на iOS задаёт сессия владельца (Info.plist + AppleLanguages), системного выбора здесь нет.
internal actual fun systemAppLanguageOverride(): String? = null

internal actual fun appLanguageMirroredToSystem(): Boolean = false
