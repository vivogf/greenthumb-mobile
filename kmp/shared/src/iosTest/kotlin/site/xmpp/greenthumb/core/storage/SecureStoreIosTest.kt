@file:OptIn(ExperimentalForeignApi::class)

package site.xmpp.greenthumb.core.storage

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.runBlocking
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRetain
import platform.Security.SecItemCopyMatching
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnAttributes
import platform.Security.kSecValueData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Keychain SecureStore (architecture §11). The query dictionaries are always checked as data.
 * The round trip runs for real when the test process can reach the Keychain; the unsigned
 * Gradle test runner gets -34018 / -25291 instead, and then the test checks the failure
 * contract (set = false, get = null) and the in-app Maestro checks prove the round trip.
 */
class SecureStoreIosTest {
    private val service = "site.xmpp.greenthumb.iostest"

    @Test
    fun itemQueryIsGenericPasswordOfServiceAndAccount() {
        withRefs { s, a, _ ->
            withCfDictionary(keychainItemQuery(s, a)) { dict ->
                assertCfEquals(kSecClassGenericPassword, dict, kSecClass)
                assertCfEquals(s, dict, kSecAttrService)
                assertCfEquals(a, dict, kSecAttrAccount)
            }
        }
    }

    @Test
    fun newValueAttributesAreThisDeviceOnlyAfterFirstUnlock() {
        withRefs { _, _, d ->
            withCfDictionary(keychainNewValueAttributes(d)) { dict ->
                assertCfEquals(kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly, dict, kSecAttrAccessible)
                assertCfEquals(d, dict, kSecValueData)
            }
        }
    }

    @Test
    fun serviceIsTheBundleIdentifier() {
        val bundleId = platform.Foundation.NSBundle.mainBundle.bundleIdentifier
        assertEquals(bundleId ?: FALLBACK_KEYCHAIN_SERVICE, keychainService())
        assertTrue(keychainService().isNotEmpty())
    }

    @Test
    fun roundTripWhenKeychainIsReachableElseFailureContract() = runBlocking {
        val store = IosSecureStoreStorage(service)
        val account = "roundtrip"
        val probe = KeychainGenericPasswords(service).read(account).status
        if (probe in RUNNER_WITHOUT_KEYCHAIN) {
            println("SecureStoreIosTest: path (b) query dictionaries; Keychain unreachable in runner, OSStatus $probe")
            assertFalse(store.set(account, "v1"), "set must report failure")
            assertNull(store.get(account))
            return@runBlocking
        }
        println("SecureStoreIosTest: path (a) real Keychain round trip")
        store.remove(account)
        assertNull(store.get(account))
        assertTrue(store.set(account, "v1"))
        assertEquals("v1", store.get(account))
        assertTrue(store.set(account, "v2"))
        assertEquals("v2", store.get(account))
        assertStoredThisDeviceOnly(account)
        store.remove(account)
        assertNull(store.get(account))
        store.remove(account) // idempotent
    }

    @Test
    fun setOfValueThatIsNotValidUtf16ReturnsFalse() = runBlocking {
        assertFalse(IosSecureStoreStorage(service).set("bad", "a\uD800b"))
    }

    private fun assertStoredThisDeviceOnly(account: String) {
        withRefs(account) { s, a, _ ->
            val query = keychainItemQuery(s, a) +
                listOf(kSecReturnAttributes to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne)
            withCfDictionary(query) { dict ->
                memScoped {
                    val out = alloc<CFTypeRefVar>()
                    assertEquals(errSecSuccess, SecItemCopyMatching(dict, out.ptr))
                    @Suppress("UNCHECKED_CAST")
                    val attrs = out.value as CFDictionaryRef?
                    assertCfEquals(kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly, attrs, kSecAttrAccessible)
                    attrs?.let { CFRelease(it) }
                }
            }
        }
    }

    private fun withRefs(
        account: String = "acct",
        block: (kotlinx.cinterop.CPointer<out kotlinx.cinterop.CPointed>?, kotlinx.cinterop.CPointer<out kotlinx.cinterop.CPointed>?, kotlinx.cinterop.CPointer<out kotlinx.cinterop.CPointed>?) -> Unit,
    ) {
        val s = CFBridgingRetain(service)
        val a = CFBridgingRetain(account)
        val d = CFBridgingRetain(utf8Data("secret-value"))
        try {
            block(s, a, d)
        } finally {
            listOfNotNull(s, a, d).forEach { CFRelease(it) }
        }
    }

    private fun assertCfEquals(
        expected: kotlinx.cinterop.CPointer<out kotlinx.cinterop.CPointed>?,
        dict: CFDictionaryRef?,
        key: kotlinx.cinterop.CPointer<out kotlinx.cinterop.CPointed>?,
    ) {
        val actual = CFDictionaryGetValue(dict, key) ?: fail("no value for key")
        // Retaining dictionary callbacks keep the same object, so pointer identity is enough.
        assertEquals(expected?.rawValue, actual.rawValue, "unexpected value for key")
    }

    private companion object {
        /** errSecMissingEntitlement, errSecNotAvailable: unsigned console test runner. */
        val RUNNER_WITHOUT_KEYCHAIN = setOf(-34018, -25291)
    }
}
