package site.xmpp.greenthumb.core.platform

import kotlin.coroutines.resume
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfFile
import site.xmpp.greenthumb.ios.IosBridges
import site.xmpp.greenthumb.ios.IosFirebaseBridge

/**
 * iOS kill-switch source: Remote Config `min_supported_build` through the Swift
 * [IosFirebaseBridge] (the Firebase SDK is Swift-only). Swift applies the 5 s fetch timeout;
 * this side adds the 8 s deadline in case the SDK never calls back. Without a fresh value (an
 * error, a throw or the deadline) the last activated value applies, like Android: a blocked build
 * stays blocked offline. Fail-open: a missing bridge or nothing activated yet give
 * [DEFAULT_MIN_SUPPORTED_BUILD].
 *
 * Debug framework binary only: `Documents/debug_min_supported_build` (a decimal number) wins
 * over Firebase, like the Android `files/debug_min_supported_build`. A Release binary never
 * reads the file.
 */
public actual open class RemoteKillSwitch internal constructor(
    private val bridge: () -> IosFirebaseBridge,
    private val debugOverride: () -> Long?,
    private val deadlineMillis: Long = FETCH_DEADLINE_MILLIS,
) {
    public actual constructor() : this(
        bridge = { IosBridges.firebase },
        debugOverride = { readDebugMinSupportedBuild(isDebugBinary(), documentsDirectory()) },
    )

    public actual open suspend fun fetchMinimumSupportedBuild(): Long {
        debugOverride()?.let { return it }
        return withTimeoutOrNull(deadlineMillis) { fetchFromBridge() } ?: lastActivated()
    }

    private fun lastActivated(): Long =
        try {
            bridge().lastActivatedMinSupportedBuild()
        } catch (_: Throwable) {
            DEFAULT_MIN_SUPPORTED_BUILD
        }

    private suspend fun fetchFromBridge(): Long? = suspendCancellableCoroutine { continuation ->
        try {
            bridge().fetchMinSupportedBuild { value, _ ->
                if (continuation.isActive) continuation.resume(value)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Throwable) {
            if (continuation.isActive) continuation.resume(null)
        }
    }

    private companion object {
        /** Whole fetch step: the Swift 5 s fetch timeout plus a margin. Same as Android. */
        const val FETCH_DEADLINE_MILLIS = 8_000L
    }
}

private const val DEBUG_OVERRIDE_FILE = "debug_min_supported_build"

/** The Debug override from `<documentsDirectory>/debug_min_supported_build`; null in a Release binary. */
@OptIn(ExperimentalForeignApi::class)
internal fun readDebugMinSupportedBuild(debugBinary: Boolean, documentsDirectory: String?): Long? {
    if (!debugBinary || documentsDirectory == null) return null
    val text = NSString.stringWithContentsOfFile(
        "$documentsDirectory/$DEBUG_OVERRIDE_FILE",
        encoding = NSUTF8StringEncoding,
        error = null,
    ) ?: return null
    return text.trim().toLongOrNull()
}

@OptIn(ExperimentalNativeApi::class)
private fun isDebugBinary(): Boolean = Platform.isDebugBinary

private fun documentsDirectory(): String? =
    NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).firstOrNull() as? String
