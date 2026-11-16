package site.xmpp.greenthumb.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import site.xmpp.greenthumb.ui.screens.dashboard.DashboardFilter
import site.xmpp.greenthumb.ui.screens.dashboard.filterAndSortPlants
import site.xmpp.greenthumb.ui.screens.dashboard.needsWaterCount
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Каждый потребитель срока полива берёт max(сезонная дата, snoozed_until): статус, дни, доля прогресса,
 * фильтр и счётчик дашборда, список виджета. Кончился snooze — растение снова ждёт полива без правки данных.
 */
class SnoozeConsumersTest {

    private val today = LocalDate.parse("2026-09-25")

    // Полито 09-18 при частоте 7: срок сегодня; snooze до 09-27 переносит его на 2 дня.
    private val snoozed = plant("s", "2026-09-18").copy(snoozedUntil = "2026-09-27")
    private val due = plant("d", "2026-09-17")

    @Test
    fun status_days_and_due_state_follow_the_later_date() {
        assertEquals(2, daysUntilWatering("2026-09-18", 7, today, snoozedUntil = "2026-09-27"))
        assertEquals(WateringStatus.Healthy, wateringStatus("2026-09-18", 7, today, snoozedUntil = "2026-09-27"))
        // Snooze раньше сезонной даты ничего не меняет.
        assertEquals(5, daysUntilWatering("2026-09-23", 7, today, snoozedUntil = "2026-09-26"))
        // Кривой snooze не учитывается.
        assertEquals(WateringStatus.Today, wateringStatus("2026-09-18", 7, today, snoozedUntil = "2026-02-30"))
        assertEquals(WateringStatus.Today, wateringStatus("2026-09-18", 7, today, snoozedUntil = "soon"))
        val state = waterDue("2026-09-18", 7, today, snoozedUntil = "2026-09-27")
        assertEquals(WaterDue.InDays(2), state.due)
        // Интервал до фактического срока — 9 дней, прошло 7.
        assertEquals(7f / 9f, state.progress, 0.0001f)
    }

    /** VAL-WATER-016: зимний интервал и snooze вместе; при сезоне Off — обычный интервал со snooze. */
    @Test
    fun winter_interval_and_snooze_take_the_later_date() {
        val north = site.xmpp.greenthumb.season.SeasonContext(
            site.xmpp.greenthumb.season.SeasonMode.North,
            null,
            site.xmpp.greenthumb.season.TzLatitudes.Empty,
        )
        val off = site.xmpp.greenthumb.season.SeasonContext.Off
        val day = LocalDate.parse("2026-12-05")
        // Полито 1 декабря, база 10 дней: зимой срок 16.12, без сезона 11.12.
        assertEquals(WaterDue.InDays(11), waterDue("2026-12-01", 10, day, north, "2026-12-13").due)
        assertEquals(WaterDue.InDays(15), waterDue("2026-12-01", 10, day, north, "2026-12-20").due)
        assertEquals(WaterDue.InDays(8), waterDue("2026-12-01", 10, day, off, "2026-12-13").due)
        assertEquals(WaterDue.InDays(6), waterDue("2026-12-01", 10, day, off).due)
        // Подсказка зимнего режима зависит только от даты полива, snooze её не убирает.
        kotlin.test.assertTrue(north.isAdjusted("2026-12-01"))
    }

    @Test
    fun snooze_end_makes_the_plant_due_again_without_a_data_change() {
        assertEquals(WateringStatus.Today, wateringStatus("2026-09-18", 7, LocalDate.parse("2026-09-27"), snoozedUntil = "2026-09-27"))
        assertEquals(WateringStatus.Overdue, wateringStatus("2026-09-18", 7, LocalDate.parse("2026-09-28"), snoozedUntil = "2026-09-27"))
        assertEquals(1f, waterDue("2026-09-18", 7, LocalDate.parse("2026-09-27"), snoozedUntil = "2026-09-27").progress)
    }

    @Test
    fun dashboard_filter_count_and_order_use_the_snooze() {
        val plants = listOf(snoozed, due)
        assertEquals(1, needsWaterCount(plants, today))
        assertEquals(listOf("d"), filterAndSortPlants(plants, "", DashboardFilter.NeedsWater, today).map { it.id })
        assertEquals(listOf("s"), filterAndSortPlants(plants, "", DashboardFilter.Healthy, today).map { it.id })
        assertEquals(listOf("d", "s"), filterAndSortPlants(plants, "", DashboardFilter.All, today).map { it.id })
    }

    @Test
    fun widget_hides_a_snoozed_plant_until_the_snooze_ends() {
        val plants = listOf(snoozed.toWidgetPlant(), due.toWidgetPlant())
        val snapshot = WidgetSnapshot(language = null, account = WidgetAccount("24", site.xmpp.greenthumb.season.SeasonMode.Off, plants))
        val off: (site.xmpp.greenthumb.season.SeasonMode) -> site.xmpp.greenthumb.season.SeasonContext =
            { site.xmpp.greenthumb.season.SeasonContext.Off }
        val now = assertIs<WidgetUi.Due>(buildWidgetUi(snapshot, today, off))
        assertEquals(listOf("d"), now.rows.map { it.plantId })
        val later = assertIs<WidgetUi.Due>(buildWidgetUi(snapshot, LocalDate.parse("2026-09-27"), off))
        assertEquals(listOf("d", "s"), later.rows.map { it.plantId })
    }
    /**
     * Путь iOS-снимка виджета (`WidgetSnapshotFile`): PlantDto → toWidgetPlant → buildWidgetUi на сегодня и
     * следующие 7 дат. Отложенного растения нет в датах до snoozed_until, с этой даты оно в списке.
     */
    @Test
    fun widget_snapshot_dates_hide_a_snoozed_plant_until_the_snooze_ends() {
        val snapshot = WidgetSnapshot(
            language = null,
            account = WidgetAccount("24", site.xmpp.greenthumb.season.SeasonMode.Off, listOf(snoozed.toWidgetPlant())),
        )
        val off: (site.xmpp.greenthumb.season.SeasonMode) -> site.xmpp.greenthumb.season.SeasonContext =
            { site.xmpp.greenthumb.season.SeasonContext.Off }
        val end = LocalDate.parse("2026-09-27")
        for (offset in 0..7) {
            val date = today.plus(offset, kotlinx.datetime.DateTimeUnit.DAY)
            val ui = buildWidgetUi(snapshot, date, off)
            if (date < end) {
                assertEquals(WidgetUi.AllWatered, ui, "$date is inside the snooze")
            } else {
                val rows = assertIs<WidgetUi.Due>(ui, "$date is after the snooze").rows
                assertEquals(listOf("s" to (end.toEpochDays() - date.toEpochDays()).toInt()), rows.map { it.plantId to it.daysUntil })
            }
        }
    }
}
