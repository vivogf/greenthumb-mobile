@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package site.xmpp.greenthumb.core.storage

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CPointed
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryCreate
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecParam
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Keychain generic-password items of one service (one item per SecureStore key = account).
 * Methods return the raw OSStatus; [IosSecureStoreStorage] maps it to the common contract.
 *
 * kSec* keys are raw CFStringRef pointers, not ObjC objects, so a Kotlin Map / NSDictionary
 * cannot hold them: queries are CFDictionaries built with CFDictionaryCreate.
 */
internal class KeychainGenericPasswords(private val service: String) {

    fun read(account: String): KeychainRead = withRefs(account, null) { s, a, _ ->
        val query = keychainItemQuery(s, a) +
            listOf(kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne)
        withCfDictionary(query) { dict ->
            memScoped {
                val out = alloc<CFTypeRefVar>()
                val status = SecItemCopyMatching(dict, out.ptr)
                val data = if (status == errSecSuccess) CFBridgingRelease(out.value) as? NSData else null
                KeychainRead(status, data?.let(::utf8String))
            }
        }
    }

    fun add(account: String, value: String): Int {
        val data = utf8Data(value) ?: return errSecParam
        return withRefs(account, data) { s, a, d ->
            withCfDictionary(keychainItemQuery(s, a) + keychainNewValueAttributes(d)) { SecItemAdd(it, null) }
        }
    }

    fun update(account: String, value: String): Int {
        val data = utf8Data(value) ?: return errSecParam
        return withRefs(account, data) { s, a, d ->
            withCfDictionary(keychainItemQuery(s, a)) { query ->
                withCfDictionary(keychainNewValueAttributes(d)) { attributes -> SecItemUpdate(query, attributes) }
            }
        }
    }

    fun delete(account: String): Int = withRefs(account, null) { s, a, _ ->
        withCfDictionary(keychainItemQuery(s, a)) { SecItemDelete(it) }
    }

    private inline fun <T> withRefs(
        account: String,
        data: NSData?,
        block: (CfRef?, CfRef?, CfRef?) -> T,
    ): T {
        val s = CFBridgingRetain(service)
        val a = CFBridgingRetain(account)
        val d = data?.let { CFBridgingRetain(it) }
        try {
            return block(s, a, d)
        } finally {
            listOfNotNull(s, a, d).forEach { CFRelease(it) }
        }
    }
}

internal class KeychainRead(val status: Int, val value: String?)

internal typealias CfRef = CPointer<out CPointed>

/** Item identity: generic password, service = bundle id, account = SecureStore key. */
internal fun keychainItemQuery(service: CfRef?, account: CfRef?): List<Pair<CFStringRef?, CfRef?>> = listOf(
    kSecClass to kSecClassGenericPassword,
    kSecAttrService to service,
    kSecAttrAccount to account,
)

/**
 * Value attributes for add and update. ThisDeviceOnly: the item never leaves the device in a
 * backup or a device transfer. AfterFirstUnlock: auto-login also works when the app starts
 * in the background before the user unlocks again.
 */
internal fun keychainNewValueAttributes(data: CfRef?): List<Pair<CFStringRef?, CfRef?>> = listOf(
    kSecValueData to data,
    kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
)

/** Keychain service = bundle id, so Debug and Release builds keep separate items. */
internal fun keychainService(): String = NSBundle.mainBundle.bundleIdentifier ?: FALLBACK_KEYCHAIN_SERVICE

/** Only for a process without a bundle id (the console test runner). */
internal const val FALLBACK_KEYCHAIN_SERVICE: String = "site.xmpp.greenthumb"

/** Null when [value] is not valid UTF-16 (a lone surrogate). */
internal fun utf8Data(value: String): NSData? = NSString.create(string = value).dataUsingEncoding(NSUTF8StringEncoding)

internal fun utf8String(data: NSData): String =
    data.bytes?.readBytes(data.length.toInt())?.decodeToString() ?: ""

/** Builds a CF dictionary with retaining callbacks, passes it to [block], then releases it. */
internal inline fun <T> withCfDictionary(entries: List<Pair<CFStringRef?, CfRef?>>, block: (CFDictionaryRef?) -> T): T {
    val dict = memScoped {
        val keys = allocArray<CPointerVar<out CPointed>>(entries.size)
        val values = allocArray<CPointerVar<out CPointed>>(entries.size)
        entries.forEachIndexed { i, (key, value) ->
            keys[i] = key?.reinterpret()
            values[i] = value
        }
        CFDictionaryCreate(
            null, keys, values, entries.size.toLong(),
            kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr,
        )
    }
    try {
        return block(dict)
    } finally {
        dict?.let { CFRelease(it) }
    }
}
