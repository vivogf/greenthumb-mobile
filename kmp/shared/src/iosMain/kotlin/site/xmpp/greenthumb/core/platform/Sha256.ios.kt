package site.xmpp.greenthumb.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH

/** iosMain: CommonCrypto `CC_SHA256` (Kotlin package `platform.CoreCrypto`) over UTF-8 bytes. */
@OptIn(ExperimentalForeignApi::class)
actual fun sha256Hex(input: String): String {
    val bytes = input.encodeToByteArray()
    return memScoped {
        val digest = allocArray<UByteVar>(CC_SHA256_DIGEST_LENGTH)
        if (bytes.isEmpty()) {
            CC_SHA256(null, 0u, digest)
        } else {
            bytes.usePinned { pinned -> CC_SHA256(pinned.addressOf(0), bytes.size.toUInt(), digest) }
        }
        buildString(CC_SHA256_DIGEST_LENGTH * 2) {
            for (i in 0 until CC_SHA256_DIGEST_LENGTH) {
                val v = digest[i].toInt()
                append(HEX_CHARS[v shr 4])
                append(HEX_CHARS[v and 0xF])
            }
        }
    }
}

private const val HEX_CHARS = "0123456789abcdef"
