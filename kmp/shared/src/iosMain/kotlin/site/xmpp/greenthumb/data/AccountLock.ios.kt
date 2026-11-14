package site.xmpp.greenthumb.data

import platform.Foundation.NSRecursiveLock

// kotlin.synchronized is JVM-only. The only caller (AccountPlantGate) guards one map with one
// lock object and short non-suspending sections, so one process-wide lock is equivalent.
private val accountLock = NSRecursiveLock()

internal actual fun <T> withAccountLock(lock: Any, block: () -> T): T {
    accountLock.lock()
    try {
        return block()
    } finally {
        accountLock.unlock()
    }
}
