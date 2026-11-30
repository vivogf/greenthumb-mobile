package site.xmpp.greenthumb.ui.screens.dashboard

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlinx.datetime.LocalDate
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.data.WateringStatus
import site.xmpp.greenthumb.data.wateringStatus
import site.xmpp.greenthumb.season.SeasonContext
import site.xmpp.greenthumb.ui.theme.Motion

/** Глубина провала прозрачности пилюль в конце хореографии (1 → 0.35 → 1). */
private const val PillDipDepth: Float = 0.65f

/**
 * Конец хореографии «Полить все» (вариант C) от первого кадра после нажатия: 60·(N−1)+400 мс,
 * при уменьшении движения — один переход [Motion.WaterAllReduceMotionMs].
 */
internal fun waterAllEndMs(dueCount: Int, reduceMotion: Boolean): Long =
    if (reduceMotion) {
        Motion.WaterAllReduceMotionMs.toLong()
    } else {
        Motion.WaterAllCheckStaggerMs.toLong() * (dueCount.coerceAtLeast(1) - 1) + Motion.WaterAllCheckDrawMs
    }

/** Прогресс галочки строки с порядковым номером [index] (0..1); без лесенки при уменьшении движения. */
internal fun waterAllCheckProgress(elapsedMs: Long, index: Int, reduceMotion: Boolean): Float {
    if (elapsedMs < 0) return 0f
    val start = if (reduceMotion) 0L else Motion.WaterAllCheckStaggerMs.toLong() * index
    val length = if (reduceMotion) Motion.WaterAllReduceMotionMs else Motion.WaterAllCheckDrawMs
    return ((elapsedMs - start).toFloat() / length).coerceIn(0f, 1f)
}

/**
 * Прозрачность пилюль: в момент конца текст меняется, затем общий провал за [Motion.WaterAllPillDipMs].
 * При уменьшении движения провала нет — смена в один кадр вместе с галочками.
 */
internal fun waterAllPillAlpha(elapsedMs: Long, endMs: Long, reduceMotion: Boolean): Float {
    if (reduceMotion) return 1f
    val local = elapsedMs - endMs
    if (local < 0 || local >= Motion.WaterAllPillDipMs) return 1f
    val p = local.toFloat() / Motion.WaterAllPillDipMs
    return 1f - PillDipDepth * (1f - abs(2f * p - 1f))
}

/**
 * Откат после отказа сервера уже дошёл до списка [plants]: ни одно растение запуска не выглядит
 * политым. Растение, которого в списке нет (удалено), не держит ожидание.
 */
internal fun waterAllRollbackVisible(
    plants: List<PlantDto>,
    dueIds: Set<String>,
    today: LocalDate,
    season: SeasonContext,
): Boolean {
    val byId = plants.associateBy { it.id }
    return dueIds.all { id ->
        val plant = byId[id] ?: return@all true
        wateringStatus(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil) !=
            WateringStatus.Healthy
    }
}

/**
 * Досылка офлайн-полива получила отказ сервера: журнал пуст ([unsavedIds] без растений запуска), а
 * хоть одно растение запуска снова требует полива. Тогда запуск больше ничего не утверждает.
 */
internal fun waterAllReplayRefused(
    run: WaterAllRun,
    plants: List<PlantDto>,
    unsavedIds: Set<String>,
    today: LocalDate,
    season: SeasonContext,
): Boolean {
    if (!run.offline || !run.finished || run.allDueIds.any { it in unsavedIds }) return false
    return plants.any { plant ->
        plant.id in run.allDueIds &&
            wateringStatus(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil) !=
            WateringStatus.Healthy
    }
}

/** Что показывает слот кнопок массовых действий. */
internal enum class BulkSlotContent { Buttons, Pending, Success, Offline, Empty }

/**
 * Один запуск «Полить все» на экране.
 *
 * Репозиторий пишет полив в Room сразу (журнал нужен для честного офлайна и досылки), а экран до
 * [endMs] показывает [snapshot] — данные на момент нажатия. Поэтому строки, чип и счётчики меняются
 * один раз, в конце хореографии. После конца запуск ещё держит строки на «Нужен полив» ([visibleOrder])
 * — пока пользователь не сменит фильтр, не уйдёт с экрана/из приложения или не потянет обновление.
 *
 * @property visibleDueIds должные строки в порядке рендера на момент нажатия — порядок лесенки.
 * @property allDueIds все должные растения, включая скрытые поиском (их поливает сервер).
 * @property visibleOrder все видимые строки на момент нажатия; скрытые поиском сюда не попадают.
 */
@Stable
internal class WaterAllRun(
    val visibleDueIds: List<String>,
    val allDueIds: Set<String>,
    val visibleOrder: List<String>,
    val snapshot: List<PlantDto>,
    val unsavedSnapshot: Set<String>,
    val reduceMotion: Boolean,
    startsOffline: Boolean,
) {
    val dueCount: Int = allDueIds.size
    val endMs: Long = waterAllEndMs(dueCount, reduceMotion)

    /** Время от первого кадра после нажатия; −1 до него. Читать только в фазе рисования. */
    var elapsedMs: Long by mutableLongStateOf(-1L)

    /** Полив остался в журнале телефона (нет сети) — часы вместо галочек, без «полито». */
    var offline: Boolean by mutableStateOf(startsOffline)

    /** Запрос завершился (успех или журнал); ошибка сервера запуск отменяет. */
    var requestDone: Boolean by mutableStateOf(false)

    /** «N полито» уже показано и погашено. */
    var successOver: Boolean by mutableStateOf(false)

    /**
     * Репозиторий записал полив в Room. Пока запись стоит за другой операцией репозитория,
     * экран держит снимок и после [endMs] — иначе он показал бы Room без полива.
     */
    var written: Boolean by mutableStateOf(false)

    /** Сервер отказал: смены в конце уже не будет, экран держит снимок до видимого отката. */
    var failed: Boolean by mutableStateOf(false)

    /** Кадр, в котором данные, чип и пилюли сменились вместе; −1 до него. */
    var switchAtMs: Long by mutableLongStateOf(-1L)
        private set

    /** Хореография дошла до конца: данные и счётчики берутся из Room. */
    val finished: Boolean by derivedStateOf { switchAtMs >= 0 }

    /**
     * Шаг кадра: смена — в первом кадре, где прошёл [endMs] и запись уже в Room.
     * Возвращает true, пока нужны кадры (до конца провала пилюль).
     */
    fun onFrame(elapsed: Long): Boolean {
        elapsedMs = elapsed
        if (switchAtMs < 0 && !failed && written && elapsed >= endMs) switchAtMs = elapsed
        return switchAtMs < 0 || elapsed < switchAtMs + if (reduceMotion) 0 else Motion.WaterAllPillDipMs
    }

    private val staggerIndex: Map<String, Int> = visibleDueIds.withIndex().associate { it.value to it.index }

    fun checkProgress(plantId: String): Float =
        if (failed) 0f else waterAllCheckProgress(elapsedMs, staggerIndex[plantId] ?: 0, reduceMotion)

    /**
     * Часы вместо галочки: полив строки лежит в журнале телефона. До конца хореографии — по
     * признаку запуска; после — по живой метке «не сохранено» ([unsaved]), так что после досылки
     * часы сменяются галочкой.
     */
    fun queued(unsaved: Boolean): Boolean = offline && (!finished || unsaved)

    fun pillAlpha(): Float =
        if (switchAtMs < 0) 1f else waterAllPillAlpha(elapsedMs, switchAtMs, reduceMotion)

    /**
     * Содержимое слота. Офлайн-сообщение держится, пока журнал хранит этот полив ([unsavedIds] — живые
     * метки «не сохранено»); после досылки слот пустеет. «N полито» — только после конца и ответа сервера.
     */
    fun slotContent(unsavedIds: Set<String>): BulkSlotContent = when {
        failed -> BulkSlotContent.Buttons
        offline -> if (!finished || allDueIds.any { it in unsavedIds }) BulkSlotContent.Offline else BulkSlotContent.Empty
        !finished || !requestDone -> BulkSlotContent.Pending
        !successOver -> BulkSlotContent.Success
        else -> BulkSlotContent.Empty
    }
}
