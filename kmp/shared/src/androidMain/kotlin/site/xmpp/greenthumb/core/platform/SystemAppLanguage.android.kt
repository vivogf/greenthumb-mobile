package site.xmpp.greenthumb.core.platform

import android.os.Build

internal actual fun systemAppLanguageOverride(): String? = AppLocale.systemAppLocale()?.toLanguageTag()

internal actual fun appLanguageMirroredToSystem(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
