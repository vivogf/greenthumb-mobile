@file:OptIn(ExperimentalForeignApi::class)

package site.xmpp.greenthumb.core.platform

import kotlin.concurrent.Volatile
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import platform.Network.nw_path_get_status
import platform.Network.nw_path_monitor_cancel
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.darwin.dispatch_queue_create

/**
 * iOS-actual [Connectivity]: the Network framework's `nw_path_monitor` (the C API; Kotlin/Native
 * does not expose the Swift `NWPathMonitor` class). Online = the current path is `satisfied`.
 *
 * The value is `true` until the first update arrives (a few milliseconds after start), like the
 * Android rule "no information reads as online": a false offline bar hurts more than a missing
 * one, and a real failure still arrives as `ApiError.Network`. The Debug `-GTBaseURL` offline
 * simulation leaves the path satisfied; the app then sees offline through network errors.
 *
 * Updates arrive on a private serial queue; [StateFlow] tolerates any thread.
 */
public actual class Connectivity actual constructor(appContext: Any) {

    private val state = MutableStateFlow(true)

    public actual val isOnline: StateFlow<Boolean> = state

    private val satisfied = MutableStateFlow<Boolean?>(null)

    /** Raw result of the last path update; null before the first one. */
    internal val lastPathSatisfied: StateFlow<Boolean?> = satisfied

    @Volatile
    private var closed: Boolean = false

    private val monitor = nw_path_monitor_create()

    init {
        nw_path_monitor_set_update_handler(monitor) { path ->
            if (!closed) {
                val usable = nw_path_get_status(path) == nw_path_status_satisfied
                satisfied.value = usable
                state.value = usable
            }
        }
        nw_path_monitor_set_queue(monitor, dispatch_queue_create("site.xmpp.greenthumb.connectivity", null))
        nw_path_monitor_start(monitor)
    }

    public actual fun close() {
        if (closed) return
        closed = true
        nw_path_monitor_cancel(monitor)
    }
}
