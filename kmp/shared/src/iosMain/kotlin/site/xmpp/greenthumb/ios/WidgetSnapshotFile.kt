package site.xmpp.greenthumb.ios

import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import site.xmpp.greenthumb.data.PlantClocks
import site.xmpp.greenthumb.data.WidgetSnapshot
import site.xmpp.greenthumb.data.WidgetStrings
import site.xmpp.greenthumb.data.WidgetUi
import site.xmpp.greenthumb.data.buildWidgetUi
import site.xmpp.greenthumb.data.widgetLanguage
import site.xmpp.greenthumb.data.widgetStrings
import site.xmpp.greenthumb.season.TzLatitudes

/**
 * `widget-snapshot.json`, schema v1 (architecture §7, §11). The field names are the contract with the
 * Swift widget extension, which only displays them: every watering decision is made here.
 */
@Serializable
internal data class WidgetSnapshotFile(
    val version: Int,
    /** UTC, whole seconds, e.g. `2026-11-14T09:00:00Z`. */
    val generatedAt: String,
    val language: String,
    val days: List<WidgetSnapshotDay>,
)

@Serializable
internal data class WidgetSnapshotDay(
    /** Local date `YYYY-MM-DD`; the widget shows this day from its local midnight. */
    val date: String,
    /** `rows`, `empty` (no plants yet or all watered) or `signedOut`. */
    val state: String,
    /** Plants due or overdue that day; can exceed the rows shown. */
    val dueCount: Int,
    val title: String,
    /** The empty or signed-out text; for `rows` the "+N more" line, or empty when every due plant is listed. */
    val message: String,
    val rows: List<WidgetSnapshotRow>,
)

@Serializable
internal data class WidgetSnapshotRow(
    val plantId: String,
    val name: String,
    val dueText: String,
    val overdue: Boolean,
)

internal const val WIDGET_SNAPSHOT_VERSION = 1

/** Today and the next 7 local days. */
internal const val WIDGET_SNAPSHOT_DAYS = 8

private val snapshotJson = Json { encodeDefaults = true }

internal fun WidgetSnapshotFile.toJson(): String = snapshotJson.encodeToString(WidgetSnapshotFile.serializer(), this)

/**
 * [buildWidgetUi] for each of [WIDGET_SNAPSHOT_DAYS] local days starting today in the zone of [clocks],
 * with texts in the app language (the device language while none is saved).
 */
internal fun buildWidgetSnapshotFile(
    snapshot: WidgetSnapshot,
    clocks: PlantClocks,
    latitudes: TzLatitudes,
    deviceLanguage: String,
): WidgetSnapshotFile {
    val language = widgetLanguage(snapshot.language, deviceLanguage)
    val strings = widgetStrings(language)
    val today = clocks.today()
    val days = (0 until WIDGET_SNAPSHOT_DAYS).map { offset ->
        val date = today.plus(offset, DateTimeUnit.DAY)
        val ui = buildWidgetUi(snapshot, date) { mode -> clocks.season(mode, latitudes) }
        ui.toDay(date.toString(), strings)
    }
    val generatedAt = Instant.fromEpochSeconds(clocks.nowMillis().floorDiv(1000L))
    return WidgetSnapshotFile(
        version = WIDGET_SNAPSHOT_VERSION,
        generatedAt = generatedAt.toString(),
        language = language.wire,
        days = days,
    )
}

private fun WidgetUi.toDay(date: String, strings: WidgetStrings): WidgetSnapshotDay = when (this) {
    WidgetUi.SignedOut -> emptyDay(date, STATE_SIGNED_OUT, strings.title, strings.signedOut)
    WidgetUi.NoPlants -> emptyDay(date, STATE_EMPTY, strings.title, strings.noPlants)
    WidgetUi.AllWatered -> emptyDay(date, STATE_EMPTY, strings.title, strings.allWatered)
    is WidgetUi.Due -> WidgetSnapshotDay(
        date = date,
        state = STATE_ROWS,
        dueCount = rows.size + moreCount,
        title = strings.title,
        message = if (moreCount > 0) strings.more(moreCount) else "",
        rows = rows.map { row ->
            val overdue = row.daysUntil < 0
            WidgetSnapshotRow(
                plantId = row.plantId,
                name = row.name,
                dueText = if (overdue) strings.overdue(-row.daysUntil) else strings.dueToday,
                overdue = overdue,
            )
        },
    )
}

private fun emptyDay(date: String, state: String, title: String, message: String) =
    WidgetSnapshotDay(date = date, state = state, dueCount = 0, title = title, message = message, rows = emptyList())

private const val STATE_ROWS = "rows"
private const val STATE_EMPTY = "empty"
private const val STATE_SIGNED_OUT = "signedOut"
