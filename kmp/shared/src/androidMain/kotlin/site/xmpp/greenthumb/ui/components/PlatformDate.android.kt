package site.xmpp.greenthumb.ui.components

import android.text.format.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone as JavaTimeZone
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn

internal actual fun platformFormatDate(date: LocalDate, localeTag: String, skeleton: String): String {
    val locale = Locale.forLanguageTag(localeTag)
    return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
        .apply { timeZone = JavaTimeZone.getTimeZone("UTC") }
        .format(Date(date.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()))
}
