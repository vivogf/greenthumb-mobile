package site.xmpp.greenthumb.core.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** iOS placeholder until m1-platform-actuals-offline: always in the foreground, no transitions. */
public actual class AppForeground actual constructor() {
    public actual val isResumed: StateFlow<Boolean> = MutableStateFlow(true)

    public actual fun close(): Unit = Unit
}
