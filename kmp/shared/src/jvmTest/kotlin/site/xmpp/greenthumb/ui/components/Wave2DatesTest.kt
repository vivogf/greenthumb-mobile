package site.xmpp.greenthumb.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import site.xmpp.greenthumb.ui.screens.plantdetail.JournalDate
import site.xmpp.greenthumb.ui.screens.plantdetail.journalDate
import site.xmpp.greenthumb.ui.screens.plantdetail.journalDateWidthSamples
import site.xmpp.greenthumb.ui.screens.plantdetail.journalDialogDate
import site.xmpp.greenthumb.ui.screens.plantdetail.journalDayMonthSkeleton

/**
 * VAL-I18N-026, волны 2–3: дата журнала и поля пикера в tr, pl, uk, id, ja, ko, zh-Hans и hi —
 * вывод платформенного форматтера (скелеты MMMd и yMMdd), закреплённый для 2026-11-15 и 2025-05-01.
 * Другой год выводится отдельно, как и в волне 1.
 */
class Wave2DatesTest {
    private val today = LocalDate(2026, 11, 24)

    // язык → (журнал 2026-11-15, журнал 2025-05-01, пикер 2026-11-15, пикер 2025-05-01, полная дата 2025-05-01)
    private val pinned = mapOf(
        "tr" to listOf("15 Kas", "1 May", "15.11.2026", "01.05.2025", "1 May 2025"),
        "pl" to listOf("15 listopada", "1 maja", "15.11.2026", "01.05.2025", "1 maj 2025"),
        "uk" to listOf("15 листопада", "1 травня", "15.11.2026", "01.05.2025", "1 трав. 2025\u202Fр."),
        "id" to listOf("15 Nov", "1 Mei", "15/11/2026", "01/05/2025", "1 Mei 2025"),
        "ja" to listOf("11月15日", "5月1日", "2026/11/15", "2025/05/01", "2025年5月1日"),
        "ko" to listOf("11월 15일", "5월 1일", "2026. 11. 15.", "2025. 05. 01.", "2025년 5월 1일"),
        "zh-Hans" to listOf("11月15日", "5月1日", "2026/11/15", "2025/05/01", "2025年5月1日"),
        "hi" to listOf("15 नव॰", "1 मई", "15/11/2026", "01/05/2025", "1 मई 2025"),
    )

    @Test
    fun journal_and_picker_dates_are_the_platform_formatter_output() {
        val actual = pinned.keys.associateWith { language ->
            listOf(
                journalDate("2026-11-15", language, today).dayMonth,
                journalDate("2025-05-01", language, today).dayMonth,
                formatPickerDate("2026-11-15", language),
                formatPickerDate("2025-05-01", language),
                journalDialogDate("2025-05-01", language, today),
            )
        }
        assertEquals(pinned, actual)
        pinned.forEach { (language, expected) ->
            val (journalNov, journalMay, pickerNov, pickerMay, dialogMay) = expected
            assertEquals(JournalDate(journalNov, null), journalDate("2026-11-15", language, today), language)
            assertEquals(JournalDate(journalMay, "2025"), journalDate("2025-05-01", language, today), language)
            assertEquals(pickerNov, formatPickerDate("2026-11-15", language), language)
            assertEquals(pickerMay, formatPickerDate("2025-05-01", language), language)
            // Диалог удаления держит прежнегоднюю дату в порядке локали; для ja/ko/zh-Hans год идёт первым.
            assertEquals(dialogMay, journalDialogDate("2025-05-01", language, today), language)
            assertEquals(journalNov, journalDialogDate("2026-11-15", language, today), language)

            val tag = dateLocaleTag(language)
            assertEquals(platformFormatDate(LocalDate(2024, 11, 15), tag, journalDayMonthSkeleton(language)), journalNov, language)
            assertEquals(platformFormatDate(LocalDate(2024, 5, 1), tag, journalDayMonthSkeleton(language)), journalMay, language)
            assertEquals(platformFormatDate(LocalDate(2026, 11, 15), tag, NUMERIC_DATE_SKELETON), pickerNov, language)
            assertEquals(platformFormatDate(LocalDate(2025, 5, 1), tag, NUMERIC_DATE_SKELETON), pickerMay, language)
            assertEquals(platformFormatDate(LocalDate(2025, 5, 1), tag, FULL_DATE_SKELETON), dialogMay, language)
            // Ширина колонки журнала берётся из того же платформенного форматтера.
            assertEquals(true, journalDateWidthSamples(language).containsAll(listOf(journalNov, journalMay)), language)
        }
    }
}
