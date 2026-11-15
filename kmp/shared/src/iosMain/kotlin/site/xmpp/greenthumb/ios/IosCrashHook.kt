package site.xmpp.greenthumb.ios

import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform
import kotlin.native.setUnhandledExceptionHook
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Uncaught Kotlin exceptions reach Crashlytics with the Kotlin message and stack
 * (architecture §4.1, §8.2). The hook records through [IosBridges.firebase]; when it returns,
 * the Kotlin runtime terminates the process, and Crashlytics also writes the fatal signal report.
 * A crash before Crashlytics has started keeps only that signal report: the SDK queues the record
 * until it is ready, and the process ends first. The runtime still prints the original exception
 * to stderr (not to the unified log or the crash report).
 *
 * Text that looks like a recovery key (32 hex digits, optional hyphens) is replaced before it
 * leaves Kotlin. Plant ids have the same shape and are replaced too.
 */
public object IosCrashHook {
    private val KEY_LIKE = Regex("[0-9a-fA-F]{4}(-?[0-9a-fA-F]{4}){7}")

    /** Called once from `AppDelegate`, after [IosBridges.install]. */
    @OptIn(ExperimentalNativeApi::class)
    public fun install() {
        setUnhandledExceptionHook { throwable -> record(throwable, IosBridges.firebase) }
    }

    internal fun record(throwable: Throwable, bridge: IosFirebaseBridge) {
        try {
            val name = throwable::class.qualifiedName ?: throwable::class.simpleName ?: "Throwable"
            val message = redact("$name: ${throwable.message}")
            bridge.crashlyticsLog("Kotlin unhandled exception: $message")
            bridge.recordFatal(message, redact(throwable.stackTraceToString()))
        } catch (_: Throwable) {
            // The process is ending anyway; a failing record must not replace the original crash.
        }
    }

    private fun redact(text: String): String = KEY_LIKE.replace(text, "<redacted>")

    /**
     * Debug test crash (launch argument `-GTTestCrash kotlin`): the main queue runs a Kotlin
     * block that throws [IllegalStateException] with [message], the way an uncaught exception in
     * a Kotlin callback ends the app. A Release framework binary does nothing.
     */
    @OptIn(ExperimentalNativeApi::class)
    public fun throwForTest(message: String) {
        val crash = testCrash(message, Platform.isDebugBinary) ?: return
        dispatch_async(dispatch_get_main_queue(), crash)
    }

    /** The throwing block of [throwForTest]; null in a Release binary. */
    internal fun testCrash(message: String, debugBinary: Boolean): (() -> Unit)? =
        if (debugBinary) ({ throw IllegalStateException(message) }) else null
}
