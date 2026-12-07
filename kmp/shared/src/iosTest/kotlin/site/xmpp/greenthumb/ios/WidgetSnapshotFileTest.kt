package site.xmpp.greenthumb.ios

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.data.PlantClocks
import site.xmpp.greenthumb.data.WidgetAccount
import site.xmpp.greenthumb.data.WidgetPlant
import site.xmpp.greenthumb.data.WidgetSnapshot
import site.xmpp.greenthumb.data.WidgetUi
import site.xmpp.greenthumb.data.buildWidgetUi
import site.xmpp.greenthumb.season.SeasonMode
import site.xmpp.greenthumb.season.TzLatitudes

/** widget-snapshot.json (schema v1, architecture §7, §11) built from the common widget rule. */
class WidgetSnapshotFileTest {

    private val zone = TimeZone.of("Europe/Moscow")
    private val today = LocalDate.parse("2026-11-14")

    /** 12:00:00.789 local on [today]: generatedAt keeps whole seconds in UTC. */
    private val clocks = PlantClocks(
        nowMillis = { today.atStartOfDayIn(zone).toEpochMilliseconds() + 12 * 3_600_000L + 789 },
        zone = zone,
    )

    private fun plant(id: String, name: String, daysUntil: Int, frequency: Int = 7) = WidgetPlant(
        id = id,
        name = name,
        lastWateredDate = today.minus(frequency - daysUntil, DateTimeUnit.DAY).toString(),
        waterFrequencyDays = frequency,
    )

    private fun signedIn(plants: List<WidgetPlant>, language: AppLanguage? = AppLanguage.En) =
        WidgetSnapshot(language, WidgetAccount("24", SeasonMode.Off, plants))

    private fun build(snapshot: WidgetSnapshot, device: String = "en") =
        buildWidgetSnapshotFile(snapshot, clocks, TzLatitudes.Empty, device)

    /** 7 overdue plants (1..7 days, distinct) and one due in 3 days. */
    private val sevenOverdueOneSoon = (1..7).map { plant("o$it", "Overdue $it", -it) } + plant("soon", "Soon", 3)

    @Test
    fun coversTodayAndTheNextSevenLocalDays() {
        val file = build(signedIn(sevenOverdueOneSoon))
        assertEquals(8, file.days.size)
        assertEquals((0..7).map { today.plus(it, DateTimeUnit.DAY).toString() }, file.days.map { it.date })
    }

    @Test
    fun todayListsFiveMostOverdueAndCountsAllDue() {
        val day0 = build(signedIn(sevenOverdueOneSoon)).days[0]
        assertEquals("rows", day0.state)
        assertEquals(listOf("o7", "o6", "o5", "o4", "o3"), day0.rows.map { it.plantId })
        assertEquals(7, day0.dueCount)
        assertTrue(day0.rows.all { it.overdue })
        assertEquals(listOf("7 d overdue", "6 d overdue", "5 d overdue", "4 d overdue", "3 d overdue"), day0.rows.map { it.dueText })
        assertEquals("+2 more", day0.message)
        assertEquals("Water today", day0.title)
    }

    @Test
    fun plantDueInThreeDaysIsCountedFromTheThirdDayOn() {
        val days = build(signedIn(sevenOverdueOneSoon)).days
        (0..2).forEach { i ->
            assertEquals(7, days[i].dueCount, "day $i")
            assertFalse(days[i].rows.any { it.plantId == "soon" }, "day $i")
        }
        assertEquals(8, days[3].dueCount)
        assertEquals("+3 more", days[3].message)
    }

    @Test
    fun dueTodayRowIsNotOverdueAndSaysToday() {
        val days = build(signedIn(listOf(plant("o1", "Aloe", -2), plant("soon", "Soon", 3)))).days
        assertFalse(days[0].rows.any { it.plantId == "soon" })
        val row = days[3].rows.single { it.plantId == "soon" }
        assertFalse(row.overdue)
        assertEquals("Today", row.dueText)
        assertEquals(2, days[3].dueCount)
        assertEquals("", days[3].message)
    }

    @Test
    fun everyDayEqualsTheCommonWidgetRule() {
        val snapshot = signedIn(sevenOverdueOneSoon + plant("fresh", "Fresh", 6) + plant("t", "Tie", -3))
        val days = build(snapshot).days
        days.forEachIndexed { i, day ->
            val ui = buildWidgetUi(snapshot, today.plus(i, DateTimeUnit.DAY)) { mode -> clocks.season(mode, TzLatitudes.Empty) }
            val due = ui as WidgetUi.Due
            assertEquals(due.rows.map { it.plantId }, day.rows.map { it.plantId }, "day $i")
            assertEquals(due.rows.map { it.daysUntil < 0 }, day.rows.map { it.overdue }, "day $i")
            assertEquals(due.rows.size + due.moreCount, day.dueCount, "day $i")
        }
    }

    @Test
    fun noPlantsAndAllWateredAreEmptyWithTheirMessages() {
        val none = build(signedIn(emptyList())).days[0]
        assertEquals("empty", none.state)
        assertEquals(0, none.dueCount)
        assertEquals("Add your first plant", none.message)
        assertTrue(none.rows.isEmpty())

        val watered = build(signedIn(listOf(plant("w", "Watered", 7)))).days[0]
        assertEquals("empty", watered.state)
        assertEquals(0, watered.dueCount)
        assertEquals("All plants are watered", watered.message)
        assertTrue(watered.rows.isEmpty())
    }

    @Test
    fun signedOutCoversEveryDay() {
        val file = build(WidgetSnapshot(language = null, account = null))
        assertEquals(8, file.days.size)
        file.days.forEach { day ->
            assertEquals("signedOut", day.state)
            assertEquals(0, day.dueCount)
            assertTrue(day.rows.isEmpty())
            assertEquals("Water today", day.title)
            assertEquals("Open the app", day.message)
        }
    }

    @Test
    fun languageFollowsTheAppLanguageThenTheDevice() {
        val plants = listOf(plant("o", "Монстера", -2), plant("t", "Фикус", 0))
        val ru = build(signedIn(plants, AppLanguage.Ru), device = "en")
        assertEquals("ru", ru.language)
        assertEquals("Полить сегодня", ru.days[0].title)
        assertEquals(listOf("Просрочено: 2 дн.", "Сегодня"), ru.days[0].rows.map { it.dueText })

        val en = build(signedIn(plants, AppLanguage.En), device = "ru-RU")
        assertEquals("en", en.language)
        assertEquals("Water today", en.days[0].title)
        assertEquals(listOf("2 d overdue", "Today"), en.days[0].rows.map { it.dueText })

        assertEquals("ru", build(signedIn(plants, language = null), device = "ru-RU").language)
        assertEquals("en", build(signedIn(plants, language = null), device = "nl").language)
        val signedOutRu = build(WidgetSnapshot(AppLanguage.Ru, null), device = "en").days[0]
        assertEquals("Откройте приложение", signedOutRu.message)
        assertEquals("ещё 2", build(signedIn(sevenOverdueOneSoon, AppLanguage.Ru)).days[0].message)
    }

    @Test
    fun jsonHasExactlyTheSchemaV1Fields() {
        val signedIn = Json.parseToJsonElement(build(signedIn(sevenOverdueOneSoon)).toJson()).jsonObject
        val signedOut = Json.parseToJsonElement(build(WidgetSnapshot(null, null)).toJson()).jsonObject
        for (root in listOf(signedIn, signedOut)) {
            assertEquals(setOf("version", "generatedAt", "language", "days"), root.keys)
            assertEquals(1, root.getValue("version").jsonPrimitive.intOrNull)
            assertTrue(root.getValue("version").jsonPrimitive.let { !it.isString })
            assertEquals("2026-11-14T09:00:00Z", root.getValue("generatedAt").jsonPrimitive.content)
            val days = root.getValue("days").jsonArray
            assertEquals(8, days.size)
            days.forEach { day ->
                val d = day.jsonObject
                assertEquals(setOf("date", "state", "dueCount", "title", "message", "rows"), d.keys)
                assertTrue(d.getValue("title").jsonPrimitive.isString)
                assertTrue(d.getValue("message").jsonPrimitive.isString)
                assertTrue(d.getValue("dueCount").jsonPrimitive.intOrNull != null)
                (d.getValue("rows") as JsonArray).forEach { row ->
                    val r = row as JsonObject
                    assertEquals(setOf("plantId", "name", "dueText", "overdue"), r.keys)
                    listOf("plantId", "name", "dueText").forEach { assertTrue((r.getValue(it) as JsonPrimitive).isString) }
                    assertTrue(r.getValue("overdue").jsonPrimitive.let { !it.isString && it.booleanOrNull != null })
                }
            }
        }
        assertEquals("rows", signedIn.getValue("days").jsonArray[0].jsonObject.getValue("state").jsonPrimitive.content)
        assertEquals("[]", signedOut.getValue("days").jsonArray[0].jsonObject.getValue("rows").toString())
    }
}
