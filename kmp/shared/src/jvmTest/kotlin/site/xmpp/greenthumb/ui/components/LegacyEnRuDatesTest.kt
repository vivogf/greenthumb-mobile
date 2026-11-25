package site.xmpp.greenthumb.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import site.xmpp.greenthumb.ui.screens.plantdetail.journalDate

/**
 * VAL-I18N-025: база 0.8.2 для en и ru на каждый день 2026 года.
 * Списки месяцев здесь — эталон старого вывода; продуктовый код обязан идти через платформенный форматтер.
 */
class LegacyEnRuDatesTest {
    private val today = LocalDate(2026, 11, 24)

    private val ruMonths = listOf("янв.", "февр.", "мар.", "апр.", "мая", "июн.", "июл.", "авг.", "сент.", "окт.", "нояб.", "дек.")
    private val enMonths = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val monthLengths = listOf(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)

    @Test
    fun every_day_of_2026_keeps_the_0_8_2_en_and_ru_date_text() {
        var checkedDays = 0
        monthLengths.forEachIndexed { monthIndex, monthLength ->
            val month = monthIndex + 1
            (1..monthLength).forEach { day ->
                val iso = "2026-%02d-%02d".format(month, day)
                val paddedDay = day.toString().padStart(2, '0')
                val paddedMonth = month.toString().padStart(2, '0')

                assertEquals("$day ${ruMonths[monthIndex]}", journalDate(iso, "ru", today).dayMonth, "ru journal $iso")
                assertEquals("${enMonths[monthIndex]} $day", journalDate(iso, "en", today).dayMonth, "en journal $iso")
                assertEquals("$paddedDay.$paddedMonth.2026", formatPickerDate(iso, "ru"), "ru picker $iso")
                assertEquals("$paddedMonth/$paddedDay/2026", formatPickerDate(iso, "en"), "en picker $iso")
                checkedDays += 1
            }
        }
        assertEquals(365, checkedDays)
    }
}
