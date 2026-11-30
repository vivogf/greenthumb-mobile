package site.xmpp.greenthumb.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import site.xmpp.greenthumb.core.network.CareEventDto
import site.xmpp.greenthumb.core.network.CareEventType
import site.xmpp.greenthumb.season.SeasonContext
import kotlin.time.Instant

/**
 * Отметка решения по подсказке: новейшее событие, которое подсказка учла, когда пользователь нажал
 * «Изменить» или «Не сейчас» (architecture §9). Следующая подсказка строится только из событий,
 * созданных позже [createdAt]: сравнение по `created_at`, поэтому отметка работает и после удаления
 * самой записи.
 */
public data class SuggestionMark(val eventId: String, val createdAt: String) {
    /** Строка для хранения в настройках: `created_at` пробелов не содержит. */
    public fun encode(): String = "$createdAt $eventId"

    public companion object {
        public fun decode(value: String?): SuggestionMark? {
            val text = value?.trim().orEmpty()
            // id события — UUID без пробелов, поэтому делим по последнему пробелу.
            val space = text.lastIndexOf(' ')
            if (space <= 0 || space == text.lastIndex) return null
            return SuggestionMark(eventId = text.substring(space + 1), createdAt = text.substring(0, space))
        }
    }
}

public data class WateringSuggestion(
    /** Текущая базовая частота полива растения, дней. */
    val currentDays: Int,
    /** Предлагаемая базовая частота, 1..[MAX_WATER_FREQUENCY_DAYS], не равна [currentDays]. */
    val suggestedDays: Int,
    val direction: Direction,
    /** Что сохранить после «Изменить» / «Не сейчас». */
    val newestEvent: SuggestionMark,
) {
    public enum class Direction { LessOften, MoreOften }
}

/** Максимум `water_frequency_days`, который принимает сервер. */
public const val MAX_WATER_FREQUENCY_DAYS: Int = 365

/**
 * Подсказка «поливать реже/чаще» (architecture §3.4, §9). Чистая функция: часов и ввода-вывода нет,
 * «сегодня» и сезон приходят параметрами.
 *
 * Цикл — промежуток между двумя соседними событиями `water` (по `occurred_on`, при равной дате — по
 * `created_at`); текущий цикл открыт. Записи до первого полива ни в один цикл не входят.
 *
 * Реже: два последних цикла содержат хотя бы по одной отсрочке с `soil_moist = true`. Текущий цикл
 * считается, если в нём уже есть отсрочка; если он пуст (только что полили), берутся два последних
 * закрытых. Лишние дни — медиана суммы влажных дней по циклу, половина округляется вверх. Ответ —
 * наименьшая база, чей сезонный интервал не меньше текущего плюс лишние дни.
 *
 * Чаще: два последних полива (они закрывают два последних закрытых цикла) пришли хотя бы на 2 дня
 * раньше сезонного срока без отсрочки, и в этих циклах нет ни одной отсрочки. Ответ — наибольшая база,
 * чей сезонный интервал не больше медианы фактических промежутков, но не меньше 1 и меньше текущей.
 * Несколько поливов в один день считаются одним.
 *
 * Сезон берётся по началу последнего цикла, на котором стоит правило.
 *
 * Оба правила сразу сработать не могут: в обоих случаях правило «реже» опирается на последний закрытый
 * цикл (в паре с текущим или с предыдущим закрытым) и требует в нём влажную отсрочку, а правило «чаще»
 * требует, чтобы в нём не было отсрочек вовсе. Проверка «оба → нет подсказки» оставлена как страховка.
 *
 * [after] — отметка прошлого решения: учитываются только события, созданные позже неё. Записи с датой
 * позже [today] и типы, кроме `water` и `postpone`, не учитываются. Результат равный текущей базе,
 * база вне 1..[MAX_WATER_FREQUENCY_DAYS] — подсказки нет.
 */
public fun suggestWatering(
    frequencyDays: Int,
    events: List<CareEventDto>,
    season: SeasonContext,
    today: LocalDate,
    after: SuggestionMark? = null,
): WateringSuggestion? {
    if (frequencyDays !in 1..MAX_WATER_FREQUENCY_DAYS) return null
    val used = evidence(events, today, after)
    val less = lessOften(frequencyDays, used, season)
    val more = moreOften(frequencyDays, used, season)
    if (less != null && more != null) return null
    val days = less ?: more ?: return null
    if (days == frequencyDays) return null
    val newest = used.map { it.event }.maxWith(CREATED_ORDER)
    return WateringSuggestion(
        currentDays = frequencyDays,
        suggestedDays = days,
        direction = if (less != null) WateringSuggestion.Direction.LessOften else WateringSuggestion.Direction.MoreOften,
        newestEvent = SuggestionMark(newest.id, newest.createdAt),
    )
}

/** Только правило «реже», без проверки на совпадение с базой (для тестов). */
internal fun lessOftenSuggestion(
    frequencyDays: Int,
    events: List<CareEventDto>,
    season: SeasonContext,
    today: LocalDate,
    after: SuggestionMark? = null,
): Int? = lessOften(frequencyDays, evidence(events, today, after), season)

/** Только правило «чаще», без проверки на совпадение с базой (для тестов). */
internal fun moreOftenSuggestion(
    frequencyDays: Int,
    events: List<CareEventDto>,
    season: SeasonContext,
    today: LocalDate,
    after: SuggestionMark? = null,
): Int? = moreOften(frequencyDays, evidence(events, today, after), season)

private class Dated(val event: CareEventDto, val on: LocalDate)

private class Cycle(val start: Dated) {
    val postpones = mutableListOf<CareEventDto>()
    var end: LocalDate? = null
}

private fun evidence(events: List<CareEventDto>, today: LocalDate, after: SuggestionMark?): List<Dated> =
    events
        .asSequence()
        .filter { it.type == CareEventType.WATER || it.type == CareEventType.POSTPONE }
        .filter { after == null || (it.id != after.eventId && compareCreated(it.createdAt, after.createdAt) > 0) }
        .mapNotNull { event -> parseDate(event.occurredOn)?.takeIf { it <= today }?.let { Dated(event, it) } }
        .sortedWith(compareBy<Dated> { it.on }.thenComparator { a, b -> CREATED_ORDER.compare(a.event, b.event) })
        .toList()

private fun cycles(sorted: List<Dated>): List<Cycle> {
    val result = mutableListOf<Cycle>()
    for (item in sorted) {
        if (item.event.type == CareEventType.WATER) {
            // Второй полив в тот же день (двойное нажатие, повтор из очереди) — тот же полив, не цикл в 0 дней.
            if (result.lastOrNull()?.start?.on == item.on) continue
            result.lastOrNull()?.end = item.on
            result += Cycle(item)
        } else {
            result.lastOrNull()?.postpones?.add(item.event)
        }
    }
    return result
}

private fun lessOften(base: Int, used: List<Dated>, season: SeasonContext): Int? {
    val all = cycles(used)
    val pair = if (all.lastOrNull()?.postpones?.isNotEmpty() == true) {
        all.takeLast(2)
    } else {
        all.dropLast(1).takeLast(2)
    }
    if (pair.size < 2) return null
    val moistDays = pair.map { cycle -> cycle.postpones.filter { it.soilMoist == true }.sumOf { it.postponeDays ?: 0 } }
    if (moistDays.any { it <= 0 }) return null
    val extra = (moistDays[0] + moistDays[1] + 1) / 2
    val latest = pair.last().start.event.occurredOn
    val target = season.effectiveWaterIntervalDays(base, latest) + extra
    return (1..MAX_WATER_FREQUENCY_DAYS).firstOrNull { season.effectiveWaterIntervalDays(it, latest) >= target }
}

private fun moreOften(base: Int, used: List<Dated>, season: SeasonContext): Int? {
    val closed = cycles(used).filter { it.end != null }.takeLast(2)
    if (closed.size < 2) return null
    var gapSum = 0
    for (cycle in closed) {
        if (cycle.postpones.isNotEmpty()) return null
        val end = cycle.end ?: return null
        val startText = cycle.start.event.occurredOn
        val due = cycle.start.on.plus(season.effectiveWaterIntervalDays(base, startText), DateTimeUnit.DAY)
        if (end.toEpochDays() > due.toEpochDays() - EARLY_DAYS) return null
        gapSum += (end.toEpochDays() - cycle.start.on.toEpochDays()).toInt()
    }
    val latest = closed.last().start.event.occurredOn
    // Медиана двух промежутков — gapSum / 2; сравнение удвоенным интервалом обходится без дробей.
    val days = (MAX_WATER_FREQUENCY_DAYS downTo 1).firstOrNull { 2 * season.effectiveWaterIntervalDays(it, latest) <= gapSum } ?: 1
    // Ранний срок меряется сезоном каждого цикла, ответ — сезоном последнего: после смены сезона
    // медиана может оказаться длиннее текущей базы, и «чаще» превратилось бы в «реже».
    return days.takeIf { it < base }
}

/** На сколько дней раньше сезонного срока полив считается ранним. */
private const val EARLY_DAYS = 2

private fun parseDate(text: String): LocalDate? = try {
    LocalDate.parse(text.take(10))
} catch (_: IllegalArgumentException) {
    null
}

private fun parseInstant(text: String): Instant? = try {
    Instant.parse(text)
} catch (_: IllegalArgumentException) {
    null
}

/** `created_at` как момент времени; строку, которая не разбирается, сравниваем как текст. */
private fun compareCreated(a: String, b: String): Int {
    val x = parseInstant(a)
    val y = parseInstant(b)
    return if (x != null && y != null) x.compareTo(y) else a.compareTo(b)
}

private val CREATED_ORDER: Comparator<CareEventDto> =
    Comparator<CareEventDto> { a, b -> compareCreated(a.createdAt, b.createdAt) }.thenBy { it.id }
