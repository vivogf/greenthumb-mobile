package site.xmpp.greenthumb.core.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Security.errSecDuplicateItem
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess

/**
 * iOS-actual SecureStore (architecture §4.2): Keychain generic passwords, service = bundle id,
 * kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly ([KeychainGenericPasswords]).
 *
 * Keychain items survive an app uninstall on iOS: after a reinstall the app signs in with the
 * stored key (approved decision).
 */
public actual class SecureStore actual constructor(appContext: Any) : SecureKeyValueStore {
    private val delegate = IosSecureStoreStorage(keychainService())

    actual override suspend fun get(key: String): String? = delegate.get(key)

    actual override suspend fun set(key: String, value: String): Boolean = delegate.set(key, value)

    actual override suspend fun remove(key: String) = delegate.remove(key)
}

/**
 * Keychain store of one service (tests pass their own service).
 *
 * - get: any Keychain error reads as null;
 * - set: add, or update an existing item in place (the old value stays if the update fails),
 *   then read back; false on any failure;
 * - remove: deleting a missing item is fine; any other error is thrown.
 */
public class IosSecureStoreStorage(service: String) : SecureKeyValueStore {
    private val keychain = KeychainGenericPasswords(service)
    private val mutex = Mutex()

    override suspend fun get(key: String): String? = withContext(Dispatchers.IO) {
        keychain.read(key).value
    }

    override suspend fun set(key: String, value: String): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            var status = keychain.add(key, value)
            if (status == errSecDuplicateItem) status = keychain.update(key, value)
            status == errSecSuccess && keychain.read(key).value == value
        }
    }

    override suspend fun remove(key: String) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val status = keychain.delete(key)
                check(status == errSecSuccess || status == errSecItemNotFound) {
                    "Keychain delete failed, OSStatus $status"
                }
            }
        }
    }
}
