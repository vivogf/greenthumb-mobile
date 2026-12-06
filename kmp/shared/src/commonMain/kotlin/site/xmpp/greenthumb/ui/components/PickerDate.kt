package site.xmpp.greenthumb.ui.components

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import site.xmpp.greenthumb.core.storage.AppLanguage

/**
 * Подпись и граница [GtDatePickerField].
 *
 * Формат — по языку UI, не по локали JVM и не хардкодом
 * `ru-RU` из `components/DatePickerInput.tsx`. Все языки — платформенный форматтер
 * по скелету `yMMdd`; пустой или неизвестный тег — en, чтобы отсутствие языка не вернуло баг.
 *
 * Миллисекунды пикера — UTC-полночь календарного дня (контракт Material3),
 * не локальный момент. Сравнивать их через локальную зону нельзя: в UTC−8
 * «сегодня» стало бы вчера.
 */
fun uiLanguage(languageTag: String): String =
    (AppLanguage.shippedFromWire(languageTag) ?: AppLanguage.En).wire.substringBefore('-')

/** `YYYY-MM-DD` или null. Время после `T` отбрасывается, как `normalizeDate` в RN. */
fun normalizePickerDate(value: String?): String? {
    val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching { LocalDate.parse(raw.substringBefore('T')).toString() }.getOrNull()
}

fun formatPickerDate(isoDate: String, languageTag: String): String {
    val normalized = normalizePickerDate(isoDate) ?: return isoDate
    val date = LocalDate.parse(normalized)
    return platformFormatDate(date, dateLocaleTag(languageTag), NUMERIC_DATE_SKELETON)
}

/**
 * Локаль форматирования дат для языка UI: BCP-47 код [AppLanguage] (неизвестный → en),
 * для арабского — латинские цифры (`ar-u-nu-latn`, architecture §9).
 */
fun dateLocaleTag(languageTag: String): String {
    val language = AppLanguage.shippedFromWire(languageTag) ?: AppLanguage.En
    return if (language == AppLanguage.Ar) "ar-u-nu-latn" else language.wire
}

/** Дата платформенным форматтером по CLDR-скелету (`yMMdd`, `MMMd`) в локали [localeTag]. */
internal expect fun platformFormatDate(date: LocalDate, localeTag: String, skeleton: String): String

internal const val NUMERIC_DATE_SKELETON = "yMMdd"
internal const val DAY_MONTH_SKELETON = "MMMd"
// Полная дата для диалогов: платформа сама ставит год в порядке локали («May 1, 2025», «2025年5月1日»).
internal const val FULL_DATE_SKELETON = "yMMMd"
fun pickerToday(
    zone: TimeZone = TimeZone.currentSystemDefault(),
    clock: Clock = Clock.System,
): LocalDate = clock.now().toLocalDateTime(zone).date

/** UTC-полночь календарного дня — то, что ждёт Material3 DatePicker. */
fun pickerMillis(date: LocalDate): Long =
    date.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()

fun dateFromPickerMillis(utcMillis: Long): LocalDate =
    Instant.fromEpochMilliseconds(utcMillis).toLocalDateTime(TimeZone.UTC).date

fun isSelectablePickerDate(utcMillis: Long, today: LocalDate, min: LocalDate? = null): Boolean {
    val date = dateFromPickerMillis(utcMillis)
    return date <= today && (min == null || date >= min)
}

fun isSelectablePickerYear(year: Int, today: LocalDate, min: LocalDate? = null): Boolean =
    year <= today.year && (min == null || year >= min.year)
