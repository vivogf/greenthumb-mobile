package site.xmpp.greenthumb.ui.components

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeZoneWithName

internal actual fun platformFormatDate(date: LocalDate, localeTag: String, skeleton: String): String {
    val formatter = NSDateFormatter()
    formatter.locale = NSLocale(localeIdentifier = localeTag)
    formatter.timeZone = NSTimeZone.timeZoneWithName("UTC")!!
    formatter.setLocalizedDateFormatFromTemplate(skeleton)
    val seconds = date.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() / 1000.0
    return formatter.stringFromDate(NSDate.dateWithTimeIntervalSince1970(seconds))
}
