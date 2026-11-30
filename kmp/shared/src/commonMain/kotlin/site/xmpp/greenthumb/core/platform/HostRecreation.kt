package site.xmpp.greenthumb.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel

/**
 * Говорит в момент ухода контента из композиции, что хост лишь пересоздаётся из-за
 * изменения конфигурации (Android: `Activity.isChangingConfigurations`, поворот
 * планшета) и соберёт тот же контент снова. В остальных случаях false: контент ушёл
 * навсегда (выход из аккаунта, другой экран), и работа, оставленная для него, должна
 * остановиться. Хост, который никогда не пересоздаётся, сохраняет значение по умолчанию.
 */
public val LocalHostRecreating: ProvidableCompositionLocal<() -> Boolean> = staticCompositionLocalOf { { false } }

/**
 * Запуски, оставленные для пересоздания хоста и ещё не забранные ни одним экраном.
 * Живёт в ViewModel-store хоста (Activity, см. [LocalRecreationKeep]), поэтому новый
 * хост видит то, что оставил старый. Повторно собранный экран забирает свой запуск
 * через [claim]; когда пересозданный хост показывает не граф вошедшего пользователя,
 * а что-то другое (сессия кончилась или приложение за это время заблокировали),
 * [endAll] останавливает остальное. Только главный поток.
 */
public class RecreationKeep : ViewModel() {
    private val ends = LinkedHashMap<Any, () -> Unit>()

    public fun keep(run: Any, end: () -> Unit) {
        ends[run] = end
    }

    public fun claim(run: Any) {
        ends.remove(run)
    }

    public fun endAll() {
        val kept = ends.values.toList()
        ends.clear()
        kept.forEach { it() }
    }

    override fun onCleared() {
        endAll()
    }
}

/**
 * Хранилище хоста; null там, где хост никогда не пересоздаётся, и тогда оставленные
 * запуски кончаются только вместе с владельцем. Хост, который даёт [LocalHostRecreating],
 * предоставляет это из store, переживающего пересоздание.
 */
public val LocalRecreationKeep: ProvidableCompositionLocal<RecreationKeep?> = staticCompositionLocalOf { null }

/** Ставится там, где хост показывает решённый экран без графа вошедшего пользователя: оставленные запуски уже никто не заберёт. */
@Composable
public fun EndKeptRuns() {
    val keep = LocalRecreationKeep.current
    SideEffect { keep?.endAll() }
}

/**
 * Жизнь [run], который может пережить свой экран. Он продолжается только когда экран
 * уходит из композиции из-за пересоздания хоста ([LocalHostRecreating]), принадлежит
 * записи ([ownedByEntry]) и запись всё ещё наверху ([stillOnTop]); тогда он передаётся
 * в [LocalRecreationKeep], пока над ним снова не соберут экран. В любом другом случае
 * вызывается [end]: другой экран закрыл этот, либо весь граф вошедшего пользователя
 * удалён (выход, потеря сессии), хотя запись остаётся в back stack контроллера
 * навигации, который никто не показывает.
 */
@Composable
internal fun KeepAcrossRecreation(run: Any, ownedByEntry: Boolean, stillOnTop: () -> Boolean, end: () -> Unit) {
    val onTop by rememberUpdatedState(stillOnTop)
    val recreating = LocalHostRecreating.current
    val keep = LocalRecreationKeep.current
    DisposableEffect(run) {
        keep?.claim(run)
        onDispose {
            if (ownedByEntry && onTop() && recreating()) keep?.keep(run, end) else end()
        }
    }
}
