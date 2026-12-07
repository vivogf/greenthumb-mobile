package site.xmpp.greenthumb.data

import kotlinx.coroutines.CancellationException
import site.xmpp.greenthumb.core.log.GtLog
import site.xmpp.greenthumb.core.network.SessionSuperseded
import site.xmpp.greenthumb.core.storage.SessionState
import site.xmpp.greenthumb.season.SeasonContext
import site.xmpp.greenthumb.season.TzLatitudes
import site.xmpp.greenthumb.season.seasonModeOf

/** Итог одного нажатия «Полил» в виджете ([WidgetWatering.water]). */
public sealed interface WidgetWaterResult {
    /** Сервер записал полив. */
    public data object Watered : WidgetWaterResult

    /**
     * Полив сохранён на устройстве и лежит в офлайн-журнале: нет сети, или сессия сменилась во время запроса
     * (ответ в базу не пишем, строку журнала не снимаем — так же, как в приложении).
     */
    public data object Queued : WidgetWaterResult

    /** Сервер отказал; локальное изменение откачено, строка журнала снята. */
    public data object Refused : WidgetWaterResult

    /** Ничего не записано и не отправлено; причина — [reason]. */
    public data class Skipped(val reason: SkipReason) : WidgetWaterResult

    public enum class SkipReason {
        /** Нет сессии SignedIn/Offline (вышли, ключ не найден, нужен повтор). */
        NoSession,

        /** Кнопка нарисована для другого аккаунта, чем текущий. */
        OtherAccount,

        /** У аккаунта нет локальной базы (удалена или не создавалась). */
        NoDatabase,

        /** Растения нет в локальных данных аккаунта. */
        UnknownPlant,

        /** По правилу виджета растение уже не к поливу (например, первое нажатие двойного тапа его полило). */
        NotDue,

        /** Это же растение уже поливается из виджета прямо сейчас. */
        InProgress,
    }
}

/**
 * Кнопка «Полил» виджета (architecture §3.4): поливает тем же [PlantRepository.water], что и дашборд, поэтому
 * оптимистичная запись, офлайн-журнал и откат при отказе — те же, что в приложении.
 *
 * Нажатие может поднять холодный процесс: [startSession] — это
 * [site.xmpp.greenthumb.core.storage.SessionManager.startupIfNeeded], он один раз за процесс восстанавливает сессию
 * по сохранённому ключу (как `rotateFcmTokenAfterColdStart`). Поливают только [SessionState.SignedIn] и
 * [SessionState.Offline] и только для аккаунта, для которого кнопка нарисована: устаревшая кнопка аккаунта A под
 * аккаунтом B ничего не поливает.
 *
 * Растение должно быть к поливу по правилу виджета (как в [buildWidgetUi]); вместе с защитой от параллельного
 * нажатия это даёт один запрос на двойной тап.
 */
public class WidgetWatering(
    private val startSession: suspend () -> SessionState,
    private val repositoryOf: (userId: String) -> PlantRepository?,
    private val latitudes: suspend () -> TzLatitudes,
    private val clocks: PlantClocks = PlantClocks(),
) {
    private val lock = Any()
    private val inFlight = mutableSetOf<String>()

    public suspend fun water(userId: String, plantId: String): WidgetWaterResult {
        val key = "$userId\u0000$plantId"
        val started = withAccountLock(lock) { inFlight.add(key) }
        if (!started) return WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.InProgress)
        try {
            return waterOnce(userId, plantId)
        } finally {
            withAccountLock(lock) { inFlight.remove(key) }
        }
    }

    private suspend fun waterOnce(userId: String, plantId: String): WidgetWaterResult {
        val user = when (val state = startSession()) {
            is SessionState.SignedIn -> state.user
            is SessionState.Offline -> state.user
            else -> return WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.NoSession)
        }
        if (user.id != userId) return WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.OtherAccount)
        val repo = repositoryOf(userId)
            ?: return WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.NoDatabase)
        val plant = repo.currentPlants().firstOrNull { it.id == plantId }
            ?: return WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.UnknownPlant)
        val season: SeasonContext = clocks.season(seasonModeOf(user.seasonMode), latitudes())
        val daysUntil = daysUntilWatering(
            plant.lastWateredDate,
            plant.waterFrequencyDays,
            clocks.today(),
            season,
            plant.snoozedUntil,
        )
        if (daysUntil > 0) return WidgetWaterResult.Skipped(WidgetWaterResult.SkipReason.NotDue)
        try {
            repo.water(plantId)
        } catch (_: SessionSuperseded) {
            // SessionSuperseded — подкласс CancellationException, но корутину никто не отменял: сессия сменилась,
            // строка журнала осталась. Ловим до общей ветки отмены, иначе callback оборвётся без перерисовки.
            return WidgetWaterResult.Queued
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            if (isHeldForReplay(error)) return WidgetWaterResult.Queued
            GtLog.warn("widget watering refused: plant=$plantId ${GtLog.describe(error)}")
            return WidgetWaterResult.Refused
        }
        // Сервер записал событие полива: кладём его в кэш журнала, чтобы открытая карточка растения показала строку.
        try {
            repo.journal.refresh(plantId)
        } catch (_: SessionSuperseded) {
            // Журнал чужой сессии не пишем; полив уже записан.
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (journalError: Throwable) {
            GtLog.warn("widget watering: journal refresh failed: plant=$plantId ${GtLog.describe(journalError)}")
            // Карточка растения сама обновляет журнал при открытии.
        }
        return WidgetWaterResult.Watered
    }
}
