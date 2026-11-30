package site.xmpp.greenthumb.ui.screens.plantdetail

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.abs

/**
 * Держит на месте экрана строку журнала, которую читает пользователь, когда над ней меняется высота страницы:
 * живая вставка строк, карточка полива после полива с виджета. Колонка с verticalScroll хранит прокрутку в пикселях,
 * поэтому без поправки строки уезжают на всю высоту вставки (две новые строки — на две строки вниз).
 *
 * Якорь — первая строка, верх которой на экране; он выбирается заново после каждой прокрутки ([pick]). Верх строк
 * считается в координатах содержимого страницы, они не зависят от прокрутки: сдвиг якоря значит, что изменилось
 * содержимое над ним, и страница прокручивается на тот же сдвиг.
 *
 * Поправка работает, только когда страница прокручена внутрь журнала (верх карточки журнала выше верха экрана)
 * и поле заметки не в фокусе ([enabled]). У страницы, не дошедшей до журнала, карточка полива остаётся на виду,
 * а новая строка просто появляется; поле заметки в фокусе само ставит страницу (onComposerLift). Заметку, которую
 * пользователь только что сохранил, якорь не компенсирует ([awaitOwn]): фокус с поля снимается раньше, чем строка
 * приходит из базы, и иначе новая заметка ушла бы за верх экрана вместе с полем.
 */
internal class JournalReadingAnchor(private val scroll: ScrollState) {
    var enabled: Boolean = true

    private var page: LayoutCoordinates? = null
    private var card: LayoutCoordinates? = null
    private val tops = HashMap<String, Float>()
    private var anchorId: String? = null
    private var anchorTop = 0f
    private var anchorScroll = 0
    private var ownId: String? = null

    /** Ставится сразу после verticalScroll: содержимое страницы, от которого меряются строки. */
    val content: Modifier = Modifier.onGloballyPositioned { page = it }

    /** Карточка журнала. */
    val section: Modifier = Modifier.onGloballyPositioned { card = it }

    fun row(id: String): Modifier = Modifier.onGloballyPositioned { placed(id, it) }

    /** Оставляет только строки, которые сейчас в журнале; пропавший якорь заменяется соседом по старым позициям. */
    fun keep(ids: Collection<String>) {
        tops.keys.retainAll(ids.toSet())
        if (anchorId != null && anchorId !in tops) pick()
    }

    fun pick() {
        val visibleTop = scroll.value.toFloat()
        val first = tops.entries.filter { it.value >= visibleTop }.minByOrNull { it.value }
        anchorId = first?.key
        anchorTop = first?.value ?: 0f
        anchorScroll = scroll.value
    }

    /** Сохранённая пользователем заметка [id] становится якорем, как только появится; до этого поправки нет. */
    fun awaitOwn(id: String) {
        val top = tops[id]
        if (top == null) {
            ownId = id
        } else {
            anchorOn(id, top)
        }
    }

    private fun anchorOn(id: String, top: Float) {
        anchorId = id
        anchorTop = top
        anchorScroll = scroll.value
    }

    private fun topOf(coordinates: LayoutCoordinates): Float? {
        val origin = page?.takeIf { it.isAttached } ?: return null
        if (!coordinates.isAttached) return null
        return origin.localPositionOf(coordinates, Offset.Zero).y
    }

    private fun placed(id: String, coordinates: LayoutCoordinates) {
        val top = topOf(coordinates) ?: return
        tops[id] = top
        if (id == ownId) {
            ownId = null
            anchorOn(id, top)
            return
        }
        if (anchorId == null) pick()
        if (id != anchorId) return
        val moved = top - anchorTop
        anchorTop = top
        // Часть сдвига уже могла сделать сама раскладка: у конца страницы укоротившееся содержимое прижимает прокрутку.
        val delta = if (abs(moved) < 0.5f) 0f else moved - (scroll.value - anchorScroll)
        if (abs(delta) >= 0.5f && reading()) scroll.dispatchRawDelta(delta)
        anchorScroll = scroll.value
    }

    private fun reading(): Boolean {
        if (!enabled || ownId != null) return false
        val sectionTop = card?.let(::topOf) ?: return false
        return sectionTop < scroll.value
    }
}
