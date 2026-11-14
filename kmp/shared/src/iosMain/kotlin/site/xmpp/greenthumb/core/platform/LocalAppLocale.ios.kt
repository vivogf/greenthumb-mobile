package site.xmpp.greenthumb.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.staticCompositionLocalOf
import platform.Foundation.NSLocale
import platform.Foundation.preferredLanguages

/**
 * iOS placeholder until m2-theme-locale: publishes the chosen tag (or the device language) to
 * Compose readers but does not switch the resource language. It never writes `AppleLanguages`.
 */
public actual object LocalAppLocale {
    private val LocalAppLocale = staticCompositionLocalOf { deviceLanguageTag() }

    public actual val current: String
        @Composable get() = LocalAppLocale.current

    @Composable
    public actual infix fun provides(value: String?): ProvidedValue<*> =
        LocalAppLocale.provides(value ?: deviceLanguageTag())
}

private fun deviceLanguageTag(): String = NSLocale.preferredLanguages.firstOrNull() as? String ?: "en"
