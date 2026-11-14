package site.xmpp.greenthumb.core.storage

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * iOS placeholder until m1-ios-storage: values live in process memory only and are gone after a
 * relaunch. Never used for a real account before the Keychain actual replaces it.
 */
public actual class SecureStore actual constructor(appContext: Any) : SecureKeyValueStore {
    private val mutex = Mutex()
    private val values = mutableMapOf<String, String>()

    actual override suspend fun get(key: String): String? = mutex.withLock { values[key] }

    actual override suspend fun set(key: String, value: String): Boolean = mutex.withLock {
        values[key] = value
        true
    }

    actual override suspend fun remove(key: String) {
        mutex.withLock { values.remove(key) }
    }
}
