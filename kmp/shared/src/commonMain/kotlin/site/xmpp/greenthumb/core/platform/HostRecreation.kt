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
 * Tells, at the moment content leaves the composition, whether the host is only being recreated for a
 * configuration change (Android: `Activity.isChangingConfigurations`, tablet rotation) and will compose
 * the same content again. False everywhere else: the content left for good (sign-out, another screen),
 * and work kept for it must stop. A host that never recreates keeps the default.
 */
public val LocalHostRecreating: ProvidableCompositionLocal<() -> Boolean> = staticCompositionLocalOf { { false } }

/**
 * The runs that were kept for a host recreation and that no screen has taken back yet. It lives in the
 * ViewModel store of the host (the Activity, see [LocalRecreationKeep]), so the recreated host sees what the old one kept. A screen
 * composed again takes its run back with [claim]; when the recreated host shows something else instead
 * of the signed-in graph (the session ended or the app was blocked in between), [endAll] stops the rest.
 * Main thread only.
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
 * The keep of the host; null where the host is never recreated, and kept runs then end only with their owner.
 * A host that provides [LocalHostRecreating] provides this from a store that outlives its recreation.
 */
public val LocalRecreationKeep: ProvidableCompositionLocal<RecreationKeep?> = staticCompositionLocalOf { null }

/** Put where the host shows a decided screen without the signed-in graph: nobody will take the kept runs back. */
@Composable
public fun EndKeptRuns() {
    val keep = LocalRecreationKeep.current
    SideEffect { keep?.endAll() }
}

/**
 * The life of a [run] that may outlive its screen. It goes on only when the screen leaves the
 * composition for a host recreation ([LocalHostRecreating]) with [ownedByEntry] and the entry still on
 * top ([stillOnTop]); it is then handed to [LocalRecreationKeep] until a screen is composed over it
 * again. In every other case [end] runs: another screen covers it, or the whole signed-in graph is
 * removed (sign-out, lost session) while the entry stays in the back stack of a navigation controller
 * nobody shows.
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
