package site.xmpp.greenthumb.ui.screens.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import kotlinx.datetime.LocalDate
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.data.DashboardWaterWrite
import site.xmpp.greenthumb.season.SeasonContext

/**
 * Строка, которая окажется первой видимой после одиночного полива на фильтре «Все».
 *
 * Compose ведёт первый видимый слот по ключу растения. Политое растение уходит вниз по сортировке,
 * и экран поехал бы за ним. Здесь строка остаётся на том же номере. Ключ нужен только для того,
 * чтобы пройти внешние изменения между поливами. [targetIndex] возвращает null, если полив
 * строку не сдвинул: тогда работает обычное поведение Compose.
 */
internal class WateringSlotOrder(
    private val query: String,
    private val today: LocalDate,
    private val season: SeasonContext,
) {
    private fun visible(plants: List<PlantDto>): List<PlantDto> =
        filterAndSortPlants(plants, query, DashboardFilter.All, today, season)

    fun targetIndex(
        index: Int,
        columns: Int,
        previous: List<PlantDto>,
        current: List<PlantDto>,
        writes: List<DashboardWaterWrite>,
    ): Int? {
        val originalKey = previous.getOrNull(index)?.id ?: return null
        var row = index
        var key: String? = originalKey
        var held = false
        for (write in writes) {
            // Между локальными записями могли прийти внешние. За ними идём по ключу, как Compose.
            val before = visible(write.before)
            row = before.rowFor(key, row, columns)
            val beforeKey = before.getOrNull(row)?.id
            val after = visible(write.after)
            // Только на границе записи полива оставляем номер строки вместо ключа.
            if (after.rowFor(beforeKey, row, columns) != row) held = true
            key = after.getOrNull(row)?.id
        }
        if (!held) return null
        val target = current.rowFor(key, row, columns)
        return target.takeIf { it != current.rowFor(originalKey, index, columns) }
    }

    private fun List<PlantDto>.rowFor(key: String?, fallback: Int, columns: Int): Int {
        val index = indexOfFirst { it.id == key }.takeIf { it >= 0 }
            ?: fallback.coerceAtMost(lastIndex.coerceAtLeast(0))
        return index - index % columns
    }
}

private class RenderedWateringOrder {
    var plants: List<PlantDto> = emptyList()
    var lastWrite: Long = 0
}

/**
 * Просит список держать строку и смещение, которые были до полива. Вызывается после нового содержимого.
 * Каждая запись полива этого экрана обрабатывается один раз: номер последовательности должен быть больше
 * уже обработанного. Запрос того же слота не сбрасывает animateItem().
 */
@Composable
internal fun HoldWateringSlot(
    plants: List<PlantDto>,
    order: WateringSlotOrder,
    writes: List<DashboardWaterWrite>,
    columns: Int,
    firstVisibleIndex: () -> Int,
    requestPosition: (Int) -> Unit,
) {
    val rendered = remember(order) { RenderedWateringOrder() }
    SideEffect {
        val previous = rendered.plants
        rendered.plants = plants
        val fresh = writes.filter { it.sequence > rendered.lastWrite }
        rendered.lastWrite = fresh.lastOrNull()?.sequence ?: rendered.lastWrite
        if (fresh.isNotEmpty()) {
            order.targetIndex(firstVisibleIndex(), columns, previous, plants, fresh)?.let(requestPosition)
        }
    }
}
