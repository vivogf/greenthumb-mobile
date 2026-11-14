package site.xmpp.greenthumb.core.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** iOS placeholder until m1-platform-actuals-offline: always online, like the JVM harness. */
public actual class Connectivity actual constructor(appContext: Any) {
    public actual val isOnline: StateFlow<Boolean> = MutableStateFlow(true)

    public actual fun close(): Unit = Unit
}
