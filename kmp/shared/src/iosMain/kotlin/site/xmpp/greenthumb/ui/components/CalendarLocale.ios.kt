package site.xmpp.greenthumb.ui.components

import androidx.compose.material3.CalendarLocale
import platform.Foundation.NSLocale

/**
 * CalendarLocale is NSLocale on iOS. English is the US locale, as Android's `en` resolves to.
 * The picker's first weekday does not come from here: Material3 reads it from
 * `NSCalendar.currentCalendar` (the device region and its "First Day of Week" setting).
 */
internal actual fun calendarLocaleOf(languageTag: String): CalendarLocale =
    when (val language = uiLanguage(languageTag)) {
        "en" -> NSLocale(localeIdentifier = "en_US")
        else -> NSLocale(localeIdentifier = language)
    }
