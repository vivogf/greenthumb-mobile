package site.xmpp.greenthumb.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import site.xmpp.greenthumb.core.network.ApiClient
import site.xmpp.greenthumb.core.network.ApiError
import site.xmpp.greenthumb.core.network.CareEventDto
import site.xmpp.greenthumb.core.network.CareEventType
import site.xmpp.greenthumb.core.storage.CareEventEntity
import site.xmpp.greenthumb.core.storage.PlantEntity

/** Journal entry types the user can delete through [PlantRepository.deleteCareEntry]. */
public val DELETABLE_CARE_ENTRY_TYPES: Set<String> = setOf(
    CareEventType.WATER,
    CareEventType.FERTILIZE,
    CareEventType.REPOT,
    CareEventType.PRUNE,
    CareEventType.POSTPONE,
)

/**
 * Body of a queued `delete_event`: the whole entry, so a refused delete can put it back.
 * The plant snapshot of the same row restores the card date.
 */
@Serializable
public data class DeleteEventPayload(val event: CareEventDto)

/** Event id of a `delete_event` payload; null for a broken one. */
public fun deletedEventIdOf(payload: String): String? =
    runCatching { ApiClient.json.decodeFromString<DeleteEventPayload>(payload).event.id }.getOrNull()

/**
 * A server older than 0.8.2 deletes only notes and answers 409 for a care entry. The same status comes
 * for a photo entry, but the app never sends those.
 */
public fun isOldServerRefusal(error: Throwable): Boolean = error is ApiError.Client && error.status == 409

/**
 * Растение после удаления [entry] по правилу сервера (`lastDateAfterDelete`): дату карточки двигает только
 * запись подкормки, пересадки или обрезки, которая её держит, — на самую новую оставшуюся запись того же типа
 * или null. Полив свою дату не меняет: она обязательна. Запись переноса меняет только snooze
 * ([snoozeAfterPostponeDelete]).
 */
internal fun PlantEntity.afterEntryDelete(entry: CareEventEntity, remaining: List<CareEventEntity>): PlantEntity {
    if (entry.type == CareEventType.POSTPONE) {
        val others = remaining.filter { it.id != entry.id }
        val newestWater = others.filter { it.type == CareEventType.WATER }.maxOfOrNull { it.createdAt }
        val change = snoozeAfterPostponeDelete(
            deleted = entry,
            currentSnooze = snoozedUntil,
            lastWatered = lastWateredDate,
            newestWaterCreatedAt = newestWater,
            remaining = others.filter { it.type == CareEventType.POSTPONE },
        )
        return if (change.changed) copy(snoozedUntil = change.until) else this
    }
    val current = when (entry.type) {
        CareEventType.FERTILIZE -> lastFertilizedDate
        CareEventType.REPOT -> lastRepottedDate
        CareEventType.PRUNE -> lastPrunedDate
        else -> return this
    }
    if (current == null || current.take(10) != entry.occurredOn) return this
    val next = remaining.filter { it.type == entry.type && it.id != entry.id }.maxOfOrNull { it.occurredOn }
    return when (entry.type) {
        CareEventType.FERTILIZE -> copy(lastFertilizedDate = next)
        CareEventType.REPOT -> copy(lastRepottedDate = next)
        else -> copy(lastPrunedDate = next)
    }
}

/** Итог [snoozeAfterPostponeDelete]: [changed] false — snooze остаётся как есть. */
internal data class SnoozeAfterDelete(val changed: Boolean, val until: String?)

/** До какой даты запись переноса отложила полив: occurred_on + postpone_days. */
internal fun postponeTarget(entry: CareEventEntity): String? {
    val days = entry.postponeDays ?: return null
    if (days <= 0) return null
    val on = runCatching { LocalDate.parse(entry.occurredOn.take(10)) }.getOrNull() ?: return null
    return on.plus(days, DateTimeUnit.DAY).toString()
}

/**
 * Двойник серверного `postponeAfterWatering`: запись считается, только если она не раньше последнего полива
 * и, когда момент записи полива известен, создана после него; без момента нажатие в сам день полива
 * не считается. Моменты — ISO-строки с микросекундами, поэтому порядок строк совпадает с порядком времени.
 */
internal fun postponeAfterWatering(entry: CareEventEntity, watered: String, wateringRecordedAt: String?): Boolean {
    val on = entry.occurredOn.take(10)
    val day = watered.take(10)
    if (on < day) return false
    return if (wateringRecordedAt == null) on != day else entry.createdAt > wateringRecordedAt
}

/**
 * Двойник серверного `snoozeAfterPostponeDelete` (architecture §9): snooze меняет только запись, чья цель
 * равна текущему snooze, — на наибольшую цель среди оставшихся переносов после последнего полива или на null.
 */
internal fun snoozeAfterPostponeDelete(
    deleted: CareEventEntity,
    currentSnooze: String?,
    lastWatered: String,
    newestWaterCreatedAt: String?,
    remaining: List<CareEventEntity>,
): SnoozeAfterDelete {
    val target = postponeTarget(deleted)
    if (currentSnooze == null || target == null || currentSnooze.take(10) != target) {
        return SnoozeAfterDelete(changed = false, until = currentSnooze)
    }
    val best = remaining
        .filter { postponeAfterWatering(it, lastWatered, newestWaterCreatedAt) }
        .mapNotNull { postponeTarget(it) }
        .maxOrNull()
    return SnoozeAfterDelete(changed = true, until = best)
}
