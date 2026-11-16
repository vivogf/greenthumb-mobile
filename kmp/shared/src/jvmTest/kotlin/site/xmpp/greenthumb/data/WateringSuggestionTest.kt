package site.xmpp.greenthumb.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import site.xmpp.greenthumb.core.network.CareEventDto
import site.xmpp.greenthumb.core.network.CareEventType
import site.xmpp.greenthumb.season.SeasonContext
import site.xmpp.greenthumb.season.SeasonMode
import site.xmpp.greenthumb.season.TzLatitudes
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Движок подсказки «поливать реже/чаще» (architecture §3.4, §9): правила, сезонный пересчёт,
 * окно свидетельств после «Изменить» / «Не сейчас», границы 1..365.
 */
class WateringSuggestionTest {

    private val off = SeasonContext.Off
    private val north = SeasonContext(SeasonMode.North, null, TzLatitudes.Empty)

    /** Собирает историю: события получают возрастающий created_at в порядке добавления. */
    private class History(start: String) {
        var day: LocalDate = LocalDate.parse(start)
        val events = mutableListOf<CareEventDto>()
        private var seq = 0

        private fun add(type: String, on: LocalDate, days: Int? = null, moist: Boolean? = null): CareEventDto {
            seq++
            val e = CareEventDto(
                id = "e$seq",
                plantId = "p1",
                userId = "24",
                type = type,
                occurredOn = on.toString(),
                // Секунды 01..59: в одной истории событий меньше 60.
                createdAt = "2026-01-01T00:00:${seq.toString().padStart(2, '0')}.000Z",
                postponeDays = days,
                soilMoist = moist,
            )
            events += e
            return e
        }

        fun water(): History { add(CareEventType.WATER, day); return this }
        fun wait(days: Int): History { day = day.plus(days, DateTimeUnit.DAY); return this }
        fun postpone(days: Int, moist: Boolean?): History { add(CareEventType.POSTPONE, day, days, moist); return this }
        fun note(): History { add(CareEventType.NOTE, day); return this }
        val newest: CareEventDto get() = events.last()
    }

    private fun suggest(base: Int, h: History, season: SeasonContext = off, after: SuggestionMark? = null) =
        suggestWatering(base, h.events, season, h.day, after)

    // ── Реже (VAL-WATER-027) ──

    @Test
    fun less_often_two_cycles_with_two_moist_days_each_suggests_9() {
        val h = History("2026-06-01").water().wait(5).postpone(2, true).wait(4).water().wait(5).postpone(2, true)
        val s = assertNotNull(suggest(7, h))
        assertEquals(9, s.suggestedDays)
        assertEquals(7, s.currentDays)
        assertEquals(WateringSuggestion.Direction.LessOften, s.direction)
        assertEquals(SuggestionMark(h.newest.id, h.newest.createdAt), s.newestEvent)
    }

    @Test
    fun less_often_two_closed_cycles_count_when_the_current_one_is_empty() {
        val h = History("2026-06-01").water().wait(5).postpone(2, true).wait(4)
            .water().wait(5).postpone(2, true).wait(4).water().wait(1)
        assertEquals(9, suggest(7, h)?.suggestedDays)
    }

    @Test
    fun less_often_days_2_and_4_median_3_suggests_10() {
        val h = History("2026-06-01").water().wait(5).postpone(2, true).wait(4)
            .water().wait(5).postpone(2, true).wait(2).postpone(2, true)
        assertEquals(10, suggest(7, h)?.suggestedDays)
    }

    @Test
    fun less_often_half_median_rounds_up() {
        val h = History("2026-06-01").water().wait(5).postpone(1, true).wait(4).water().wait(5).postpone(2, true)
        assertEquals(9, suggest(7, h)?.suggestedDays)
    }

    @Test
    fun less_often_needs_both_cycles() {
        val one = History("2026-06-01").water().wait(9).water().wait(5).postpone(2, true)
        assertNull(suggest(7, one))
        val previousOnly = History("2026-06-01").water().wait(5).postpone(2, true).wait(4).water().wait(5).postpone(1, false)
        assertNull(suggest(7, previousOnly))
        val noPreviousCycle = History("2026-06-01").postpone(2, true).wait(4).water().wait(5).postpone(2, true)
        assertNull(suggest(7, noPreviousCycle))
    }

    @Test
    fun postpones_without_a_moist_answer_never_count() {
        val falses = History("2026-06-01").water().wait(5).postpone(2, false).wait(4).water().wait(5).postpone(2, false)
        assertNull(suggest(7, falses))
        val nulls = History("2026-06-01").water().wait(5).postpone(1, null).wait(4).water().wait(5).postpone(1, null)
        assertNull(suggest(7, nulls))
        // false/null рядом с влажным не прибавляют дней к циклу
        val mixed = History("2026-06-01").water().wait(5).postpone(2, true).postpone(3, false).wait(4)
            .water().wait(5).postpone(2, true).postpone(1, null)
        assertEquals(9, suggest(7, mixed)?.suggestedDays)
    }

    @Test
    fun notes_and_other_types_are_ignored() {
        val h = History("2026-06-01").water().note().wait(5).postpone(2, true).note().wait(4).water().wait(5).postpone(2, true).note()
        assertEquals(9, suggest(7, h)?.suggestedDays)
    }

    // ── Чаще (VAL-WATER-028) ──

    @Test
    fun more_often_gaps_4_and_5_suggests_4() {
        val h = History("2026-06-01").water().wait(4).water().wait(5).water().wait(1)
        val s = assertNotNull(suggest(7, h))
        assertEquals(4, s.suggestedDays)
        assertEquals(WateringSuggestion.Direction.MoreOften, s.direction)
    }

    @Test
    fun more_often_needs_two_early_waterings_at_least_two_days_early() {
        // только последний полив ранний
        assertNull(suggest(7, History("2026-06-01").water().wait(7).water().wait(4).water()))
        // только один полив вообще
        assertNull(suggest(7, History("2026-06-01").water().wait(4).water()))
        // ранний на 1 день
        assertNull(suggest(7, History("2026-06-01").water().wait(6).water().wait(4).water()))
        assertNull(suggest(7, History("2026-06-01").water().wait(4).water().wait(6).water()))
        // ровно на 2 дня раньше — считается
        assertEquals(5, suggest(7, History("2026-06-01").water().wait(5).water().wait(5).water())?.suggestedDays)
    }

    @Test
    fun more_often_any_postpone_in_those_cycles_blocks_it() {
        assertNull(suggest(7, History("2026-06-01").water().wait(2).postpone(1, false).wait(2).water().wait(5).water()))
        assertNull(suggest(7, History("2026-06-01").water().wait(4).water().wait(2).postpone(1, null).wait(3).water()))
        assertNull(suggest(7, History("2026-06-01").water().wait(4).water().wait(2).postpone(2, true).wait(3).water()))
    }

    @Test
    fun more_often_never_goes_below_1() {
        assertEquals(1, suggest(3, History("2026-06-01").water().wait(1).water().wait(1).water())?.suggestedDays)
    }

    // ── Сезон (VAL-WATER-029) ──

    @Test
    fun winter_less_often_base_7_extra_3_suggests_9_but_10_with_season_off() {
        val h = History("2026-12-01").water().wait(5).postpone(3, true).wait(6).water().wait(5).postpone(3, true)
        assertEquals(9, suggest(7, h, north)?.suggestedDays)
        assertEquals(10, suggest(7, h, off)?.suggestedDays)
    }

    @Test
    fun winter_more_often_base_10_gaps_9_and_10_suggests_6() {
        val h = History("2026-11-20").water().wait(9).water().wait(10).water()
        assertEquals(6, suggest(10, h, north)?.suggestedDays)
    }

    @Test
    fun the_season_of_the_latest_cycle_is_used() {
        // Первый цикл начат в феврале (спячка), последний — в марте: интервал без поправки, как при Off.
        val less = History("2026-02-20").water().wait(5).postpone(3, true).wait(4).water().wait(3).postpone(3, true)
        assertEquals("2026-03-01", less.events.filter { it.type == CareEventType.WATER }.last().occurredOn)
        assertEquals(10, suggest(7, less, north)?.suggestedDays)
        // Наоборот: первый цикл в октябре, последний начат в ноябре (спячка) → 9.
        val lessWinter = History("2026-10-25").water().wait(5).postpone(3, true).wait(4).water().wait(3).postpone(3, true)
        assertEquals(9, suggest(7, lessWinter, north)?.suggestedDays)
        // Чаще: оба цикла в спячке → 6 (эфф. 9 ≤ 9.5).
        val more = History("2026-02-18").water().wait(9).water().wait(10).water()
        assertEquals("2026-02-27", more.events[1].occurredOn)
        assertEquals(6, suggest(10, more, north)?.suggestedDays)
        // Первый цикл в феврале (спячка), последний начат в марте: медиана 8.5 без поправки → 8, а не 5.
        val moreSpring = History("2026-02-22").water().wait(9).water().wait(8).water()
        assertEquals("2026-03-03", moreSpring.events[1].occurredOn)
        assertEquals(8, suggest(10, moreSpring, north)?.suggestedDays)
    }

    // ── Нет подсказки (VAL-WATER-030) ──

    @Test
    fun no_suggestion_when_the_result_equals_the_current_base() {
        val h = History("2026-06-01").water().wait(300).postpone(2, true).wait(80).water().wait(300).postpone(2, true)
        assertNull(suggest(365, h))
        // чаще: медиана ровно равна базе невозможна при раннем поливе, но база 1 не уходит ниже 1
        assertNull(suggest(1, History("2026-06-01").water().wait(1).water().wait(1).water()))
    }

    @Test
    fun the_two_rules_never_fire_together_on_random_histories() {
        val random = Random(20261116)
        var less = 0
        var more = 0
        repeat(5000) {
            val h = History("2026-06-01")
            repeat(random.nextInt(2, 9)) {
                when (random.nextInt(4)) {
                    0 -> h.water()
                    1 -> h.postpone(random.nextInt(1, 3), listOf(true, false, null)[random.nextInt(3)])
                    else -> h.wait(random.nextInt(1, 6))
                }
            }
            val base = random.nextInt(1, 12)
            val l = lessOftenSuggestion(base, h.events, off, h.day)
            val m = moreOftenSuggestion(base, h.events, off, h.day)
            assertFalse(l != null && m != null, "both fired: ${h.events}")
            if (l != null) less++
            if (m != null) more++
        }
        assertTrue(less > 0 && more > 0, "the generator must reach both rules (less=$less more=$more)")
    }

    @Test
    fun evidence_window_after_a_decision() {
        val h = History("2026-06-01").water().wait(5).postpone(2, true).wait(4).water().wait(5).postpone(2, true)
        val mark = assertNotNull(suggest(7, h)).newestEvent
        assertNull(suggest(7, h, after = mark), "same history after «Не сейчас»")
        // один новый цикл после отметки — мало
        h.wait(2).water().wait(5).postpone(2, true)
        assertNull(suggest(7, h, after = mark))
        // второй новый цикл, построенный только из новых событий — подсказка снова есть
        h.wait(3).water().wait(5).postpone(2, true)
        assertEquals(9, suggest(7, h, after = mark)?.suggestedDays)
    }

    @Test
    fun evidence_window_uses_created_at_not_the_event_date() {
        val h = History("2026-06-01").water().wait(5).postpone(2, true).wait(4).water().wait(5).postpone(2, true)
        val mark = SuggestionMark("gone", h.newest.createdAt)
        // запись с отметки удалена — сравнение идёт по сохранённому created_at
        assertNull(suggest(7, h, after = mark))
        // поздно внесённые события со старыми датами всё равно «новые»
        val late = History("2026-05-01").water().wait(5).postpone(2, true).wait(4).water().wait(5).postpone(2, true)
        val shifted = late.events.map { it.copy(createdAt = it.createdAt.replace("2026-01-01", "2026-02-01")) }
        assertEquals(9, suggestWatering(7, shifted, off, h.day, mark)?.suggestedDays)
    }

    @Test
    fun results_stay_in_1_to_365_and_bad_bases_give_nothing() {
        val random = Random(7)
        repeat(3000) {
            val h = History("2026-06-01")
            repeat(random.nextInt(2, 10)) {
                when (random.nextInt(3)) {
                    0 -> h.water()
                    1 -> h.postpone(random.nextInt(1, 15), random.nextBoolean())
                    else -> h.wait(random.nextInt(1, 40))
                }
            }
            val base = random.nextInt(1, 366)
            suggest(base, h, north)?.let {
                assertTrue(it.suggestedDays in 1..365 && it.suggestedDays != base)
                // «Реже» всегда длиннее базы, «чаще» — короче.
                when (it.direction) {
                    WateringSuggestion.Direction.LessOften -> assertTrue(it.suggestedDays > base, "$it")
                    WateringSuggestion.Direction.MoreOften -> assertTrue(it.suggestedDays < base, "$it")
                }
            }
        }
        val h = History("2026-06-01").water().wait(5).postpone(2, true).wait(4).water().wait(5).postpone(2, true)
        assertNull(suggest(0, h))
        assertNull(suggest(400, h))
    }

    @Test
    fun mark_round_trips_and_rejects_garbage() {
        val mark = SuggestionMark("4f1c-uuid", "2026-11-16T09:00:00.123456Z")
        assertEquals(mark, SuggestionMark.decode(mark.encode()))
        assertNull(SuggestionMark.decode(null))
        assertNull(SuggestionMark.decode(""))
        assertNull(SuggestionMark.decode("no-space"))
        assertNull(SuggestionMark.decode(" e5"))
        // Postgres-текст времени с пробелом: id — последнее слово.
        assertEquals(
            SuggestionMark("e5", "2026-11-16 09:00:00+00"),
            SuggestionMark.decode(SuggestionMark("e5", "2026-11-16 09:00:00+00").encode()),
        )
    }

    @Test
    fun more_often_never_suggests_a_longer_interval_after_a_season_change() {
        // Зимний цикл 28 дней (срок 30) и весенний 18 (срок 20): оба ранние, но медиана 23 > базы 20.
        val h = History("2026-02-01").water().wait(28).water().wait(18).water().wait(1)
        assertNull(suggest(20, h, north))
    }

    @Test
    fun two_waterings_on_one_day_are_one_watering() {
        val h = History("2026-06-01").water().wait(3).water().water().wait(1)
        assertNull(suggest(7, h))
        // Дубль в середине не ломает и честную пару ранних поливов: промежутки 4 и 5 → 4.
        val pair = History("2026-06-01").water().wait(4).water().water().wait(5).water().wait(1)
        assertEquals(4, suggest(7, pair)?.suggestedDays)
    }

    @Test
    fun events_after_today_are_ignored() {
        val h = History("2026-06-01").water().wait(5).postpone(2, true).wait(4).water().wait(5).postpone(2, true)
        assertNull(suggestWatering(7, h.events, off, LocalDate.parse("2026-06-12"), null))
    }
}
