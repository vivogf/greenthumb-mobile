package site.xmpp.greenthumb.ui.components

import androidx.compose.material3.CalendarLocale
import platform.Foundation.NSLocale

/** CalendarLocale is NSLocale on iOS. */
internal actual fun calendarLocaleOf(languageTag: String): CalendarLocale =
    NSLocale(localeIdentifier = uiLanguage(languageTag))
