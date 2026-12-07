package site.xmpp.greenthumb.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import site.xmpp.greenthumb.core.log.GtLog
import site.xmpp.greenthumb.core.network.PlantDto

internal data class DashboardPlantSnapshot(
    val plants: List<PlantDto> = emptyList(),
    val waterWrites: List<DashboardWaterWrite> = emptyList(),
)

internal data class DashboardWaterWrite(
    val sequence: Long,
    val plantId: String,
    val before: List<PlantDto>,
    val after: List<PlantDto>,
)

/**
 * Снимки записей от одиночных поливов этого экрана. Граница — транзакция Room, а не тап или
 * сетевой запрос. Чтение не обгоняет запись снимка; если Room пропустит промежуточное
 * уведомление, экран всё равно получит снимки по порядку. Сеть под этим mutex не ждёт.
 */
internal class DashboardPlantObservation {
    private val gate = Mutex()
    private var sequence = 0L
    private val writes = MutableStateFlow<List<DashboardWaterWrite>?>(emptyList())

    suspend fun readPlants(read: suspend () -> List<PlantDto>): DashboardPlantSnapshot =
        gate.withLock { DashboardPlantSnapshot(read(), writes.value.orEmpty()) }

    suspend fun waterWrite(plantId: String, read: suspend () -> List<PlantDto>, write: suspend () -> Unit) =
        gate.withLock {
            if (writes.value == null) return@withLock write()
            val before = readForScroll(read)
            write()
            val after = if (before != null) readForScroll(read) else null
            if (before != null && after != null && before != after) {
                val change = DashboardWaterWrite(++sequence, plantId, before, after)
                writes.update { it?.plus(change) }
            }
        }

    /** Не теряем записи, пришедшие между чтением данных и применением кадра. */
    fun acknowledge(through: Long) {
        writes.update { it?.dropWhile { write -> write.sequence <= through } }
    }

    /** Закрытый экран не собирает снимки при будущей досылке его журнала. */
    fun close() {
        writes.value = null
    }

    private suspend fun readForScroll(read: suspend () -> List<PlantDto>): List<PlantDto>? =
        try {
            read()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // Ошибка чтения для прокрутки не должна отменять уже принятую сервером запись.
            // Без снимка эта запись не держит экран, поэтому сбой пишем в лог, а не глотаем молча.
            GtLog.warn("dashboard scroll read failed: ${GtLog.describe(error)}")
            null
        }
}
