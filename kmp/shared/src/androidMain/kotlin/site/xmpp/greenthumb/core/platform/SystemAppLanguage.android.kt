package site.xmpp.greenthumb.core.platform

internal actual fun systemAppLanguageOverride(): String? = AppLocale.systemAppLocale()?.toLanguageTag()
