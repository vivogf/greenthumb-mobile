package site.xmpp.greenthumb.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import site.xmpp.greenthumb.ui.screens.plantdetail.JournalDate
import site.xmpp.greenthumb.ui.screens.plantdetail.journalDate
import site.xmpp.greenthumb.ui.screens.plantdetail.journalDateWidthSamples

/**
 * VAL-I18N-025, волна 1: дата журнала и поля пикера в es, pt-BR, de, fr, it — это вывод платформенного
 * форматтера (скелеты MMMd и yMMdd), закреплённый текстом для 2026-11-15 и 2025-05-01 (другой год → год отдельно).
 */
class Wave1DatesTest {
    private val today = LocalDate(2026, 11, 24)

    // язык → (журнал 2026-11-15, журнал 2025-05-01, пикер 2026-11-15, пикер 2025-05-01)
    private val pinned = mapOf(
        "es" to listOf("15 nov", "1 may", "15/11/2026", "01/05/2025"),
        "pt-BR" to listOf("15 de nov.", "1 de mai.", "15/11/2026", "01/05/2025"),
        "de" to listOf("15. Nov.", "1. Mai", "15.11.2026", "01.05.2025"),
        "fr" to listOf("15 nov.", "1 mai", "15/11/2026", "01/05/2025"),
        "it" to listOf("15 nov", "1 mag", "15/11/2026", "01/05/2025"),
    )

    @Test
    fun journal_and_picker_dates_are_the_platform_formatter_output() {
        val actual = pinned.keys.associateWith { language ->
            listOf(
                journalDate("2026-11-15", language, today).dayMonth,
                journalDate("2025-05-01", language, today).dayMonth,
                formatPickerDate("2026-11-15", language),
                formatPickerDate("2025-05-01", language),
            )
        }
        assertEquals(pinned, actual)
        pinned.forEach { (language, expected) ->
            val (journalNov, journalMay, pickerNov, pickerMay) = expected
            assertEquals(JournalDate(journalNov, null), journalDate("2026-11-15", language, today), language)
            assertEquals(JournalDate(journalMay, "2025"), journalDate("2025-05-01", language, today), language)
            assertEquals(pickerNov, formatPickerDate("2026-11-15", language), language)
            assertEquals(pickerMay, formatPickerDate("2025-05-01", language), language)

            val tag = dateLocaleTag(language)
            assertEquals(platformFormatDate(LocalDate(2024, 11, 15), tag, DAY_MONTH_SKELETON), journalNov, language)
            assertEquals(platformFormatDate(LocalDate(2024, 5, 1), tag, DAY_MONTH_SKELETON), journalMay, language)
            assertEquals(platformFormatDate(LocalDate(2026, 11, 15), tag, NUMERIC_DATE_SKELETON), pickerNov, language)
            assertEquals(platformFormatDate(LocalDate(2025, 5, 1), tag, NUMERIC_DATE_SKELETON), pickerMay, language)
            // Ширина колонки журнала берётся из тех же дат.
            assertEquals(true, journalDateWidthSamples(language).containsAll(listOf(journalNov, journalMay)), language)
        }
    }
}
