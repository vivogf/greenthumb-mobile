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
 * тогда — короткий стиль локали, приведённый к ширине полей скелета. Это повторяет нужную здесь часть
 * ICU `getBestDateTimePattern` на Android: `yMMdd` держит месяц и день двузначными (`MM`, `dd`),
 * а одиночный `y` в java.time печатает год без усечения до двух цифр.
 */
internal actual fun platformFormatDate(date: LocalDate, localeTag: String, skeleton: String): String {
    val locale = Locale.forLanguageTag(localeTag)
    val value = java.time.LocalDate.of(date.year, date.month.number, date.day)
    return try {
        DateTimeFormatter.ofLocalizedPattern(skeleton).withLocale(locale).format(value)
    } catch (_: DateTimeException) {
        val short = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null, IsoChronology.INSTANCE, locale)
        DateTimeFormatter.ofPattern(withSkeletonFieldWidths(short, skeleton), locale).format(value)
    }
}

/** Переносит повторы полей из CLDR-скелета в resolved pattern, не трогая литералы в одинарных кавычках. */
private fun withSkeletonFieldWidths(pattern: String, skeleton: String): String {
    val widths = mutableMapOf<Char, Int>()
    skeleton.forEach { symbol ->
        if (symbol in 'A'..'Z' || symbol in 'a'..'z') widths[symbol] = (widths[symbol] ?: 0) + 1
    }

    val result = StringBuilder(pattern.length + 8)
    var quoted = false
    var index = 0
    while (index < pattern.length) {
        val symbol = pattern[index]
        if (symbol == '\'') {
            if (index + 1 < pattern.length && pattern[index + 1] == '\'') {
                result.append("''")
                index += 2
            } else {
                quoted = !quoted
                result.append(symbol)
                index += 1
            }
            continue
        }
        if (!quoted && (symbol in 'A'..'Z' || symbol in 'a'..'z')) {
            var end = index + 1
            while (end < pattern.length && pattern[end] == symbol) end += 1
            val width = widths[symbol] ?: (end - index)
            result.append(symbol.toString().repeat(width))
            index = end
        } else {
            result.append(symbol)
            index += 1
        }
    }
    return result.toString()
}
