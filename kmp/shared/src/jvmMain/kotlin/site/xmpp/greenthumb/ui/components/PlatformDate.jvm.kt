package site.xmpp.greenthumb.ui.components

import java.time.DateTimeException
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

/**
 * JDK принимает шаблон только при точном совпадении с CLDR availableFormats (для fr нет `yMMdd`):
 * тогда — короткий стиль локали с четырёхзначным годом (desktop и тесты; Android и iOS подбирают шаблон сами).
 */
internal actual fun platformFormatDate(date: LocalDate, localeTag: String, skeleton: String): String {
    val locale = Locale.forLanguageTag(localeTag)
    val value = java.time.LocalDate.of(date.year, date.month.number, date.day)
    return try {
        DateTimeFormatter.ofLocalizedPattern(skeleton).withLocale(locale).format(value)
    } catch (_: DateTimeException) {
        val short = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null, IsoChronology.INSTANCE, locale)
        DateTimeFormatter.ofPattern(short.replace(Regex("(?<!y)y{1,2}(?!y)"), "y"), locale).format(value)
    }
}
