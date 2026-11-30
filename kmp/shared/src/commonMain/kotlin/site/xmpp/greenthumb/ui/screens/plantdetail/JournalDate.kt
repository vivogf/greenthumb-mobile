package site.xmpp.greenthumb.ui.screens.plantdetail

import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.ui.components.DAY_MONTH_SKELETON
import site.xmpp.greenthumb.ui.components.FULL_DATE_SKELETON
import site.xmpp.greenthumb.ui.components.dateLocaleTag
import site.xmpp.greenthumb.ui.components.normalizePickerDate
import site.xmpp.greenthumb.ui.components.platformFormatDate

/** Date column of a journal row: «12 окт.» / "Oct 12", and [year] only when it is not the current year. */
internal data class JournalDate(val dayMonth: String, val year: String?)

// Польский и украинский журнал держит полный месяц: короткие CLDR-формы («lis», «лист.»)
// неразличимы с номинативом, а VAL-I18N-026 требует видимый родительный падеж
// («15 listopada», «15 листопада»). Остальные языки — компактный платформенный MMMd.
internal fun journalDayMonthSkeleton(languageTag: String): String =
    when (AppLanguage.shippedFromWire(languageTag)) {
        AppLanguage.Pl, AppLanguage.Uk -> "MMMMd"
        else -> DAY_MONTH_SKELETON
    }

// Все языки — платформенный форматтер по скелету дня/месяца; год 2024 високосный, 29 февраля существует.
private fun dayMonth(day: Int, month: Int, languageTag: String): String =
    platformFormatDate(LocalDate(2024, month, day), dateLocaleTag(languageTag), journalDayMonthSkeleton(languageTag))

internal fun journalDate(isoDate: String, languageTag: String, today: LocalDate): JournalDate {
    val normalized = normalizePickerDate(isoDate) ?: return JournalDate(isoDate, null)
    val date = LocalDate.parse(normalized)
    val year = date.year.takeIf { it != today.year }?.toString()
    return JournalDate(dayMonth(date.day, date.month.number, languageTag), year)
}

/**
 * Дата записи для диалога удаления. В текущем году — как в колонке журнала, без года;
 * в прошлом — полная дата платформенным `yMMMd`. Строку журнала нельзя собирать как
 * `$dayMonth $year`: порядок года и пунктуация локальные («May 1, 2025», «2025年5月1日»).
 */
internal fun journalDialogDate(isoDate: String, languageTag: String, today: LocalDate): String {
    val normalized = normalizePickerDate(isoDate) ?: return isoDate
    val date = LocalDate.parse(normalized)
    if (date.year == today.year) return dayMonth(date.day, date.month.number, languageTag)
    return platformFormatDate(date, dateLocaleTag(languageTag), FULL_DATE_SKELETON)
}

/** Every day of every month: the widest one sets the shared date column width. */
internal fun journalDateWidthSamples(languageTag: String): List<String> =
    (1..12).flatMap { month ->
        // Только существующие дни: платформенный форматтер не принимает 31 февраля.
        (1..31).filter { day -> runCatching { LocalDate(2024, month, day) }.isSuccess }
            .map { day -> dayMonth(day, month, languageTag) }
    }
