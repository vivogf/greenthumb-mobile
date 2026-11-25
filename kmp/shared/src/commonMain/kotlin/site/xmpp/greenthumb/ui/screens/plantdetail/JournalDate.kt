package site.xmpp.greenthumb.ui.screens.plantdetail

import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import site.xmpp.greenthumb.ui.components.DAY_MONTH_SKELETON
import site.xmpp.greenthumb.ui.components.dateLocaleTag
import site.xmpp.greenthumb.ui.components.normalizePickerDate
import site.xmpp.greenthumb.ui.components.platformFormatDate

/** Date column of a journal row: «12 окт.» / "Oct 12", and [year] only when it is not the current year. */
internal data class JournalDate(val dayMonth: String, val year: String?)

// Все языки — платформенный форматтер по скелету MMMd; год 2024 високосный, 29 февраля существует.
private fun dayMonth(day: Int, month: Int, languageTag: String): String =
    platformFormatDate(LocalDate(2024, month, day), dateLocaleTag(languageTag), DAY_MONTH_SKELETON)

internal fun journalDate(isoDate: String, languageTag: String, today: LocalDate): JournalDate {
    val normalized = normalizePickerDate(isoDate) ?: return JournalDate(isoDate, null)
    val date = LocalDate.parse(normalized)
    val year = date.year.takeIf { it != today.year }?.toString()
    return JournalDate(dayMonth(date.day, date.month.number, languageTag), year)
}

/** Every day of every month: the widest one sets the shared date column width. */
internal fun journalDateWidthSamples(languageTag: String): List<String> =
    (1..12).flatMap { month ->
        // Только существующие дни: платформенный форматтер не принимает 31 февраля.
        (1..31).filter { day -> runCatching { LocalDate(2024, month, day) }.isSuccess }
            .map { day -> dayMonth(day, month, languageTag) }
    }
