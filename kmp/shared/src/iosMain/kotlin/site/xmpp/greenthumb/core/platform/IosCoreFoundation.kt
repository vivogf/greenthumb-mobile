@file:OptIn(ExperimentalForeignApi::class)

package site.xmpp.greenthumb.core.platform

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFNumberGetValue
import platform.CoreFoundation.CFNumberRef
import platform.CoreFoundation.kCFNumberDoubleType
import platform.Foundation.NSData
import platform.posix.memcpy

/** A CFData copy of [bytes]; the caller releases it. */
internal fun cfDataOf(bytes: ByteArray): CFDataRef? =
    if (bytes.isEmpty()) null
    else bytes.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret(), bytes.size.toLong()) }

internal fun CFDataRef.toByteArray(): ByteArray {
    val length = CFDataGetLength(this).toInt()
    val source = CFDataGetBytePtr(this) ?: return ByteArray(0)
    val out = ByteArray(length)
    if (length > 0) out.usePinned { memcpy(it.addressOf(0), source, length.toULong()) }
    return out
}

internal fun NSData.toByteArray(): ByteArray {
    val length = length.toInt()
    val source = bytes ?: return ByteArray(0)
    val out = ByteArray(length)
    if (length > 0) out.usePinned { memcpy(it.addressOf(0), source, length.toULong()) }
    return out
}

/** The integer in a CFNumber value of a CF dictionary, or null when [value] is absent. */
internal fun cfNumberInt(value: CPointer<*>?): Int? {
    val number: CFNumberRef = value?.reinterpret() ?: return null
    return memScoped {
        // Read as a double: CFNumberGetValue reports false for any lossy conversion, and ImageIO
        // stores some integer properties as floating-point numbers.
        val out = alloc<DoubleVar>()
        if (CFNumberGetValue(number, kCFNumberDoubleType, out.ptr)) out.value.toInt() else null
    }
}
