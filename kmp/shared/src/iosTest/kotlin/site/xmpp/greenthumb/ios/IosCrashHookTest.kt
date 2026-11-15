package site.xmpp.greenthumb.ios

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Kotlin uncaught exceptions reach Crashlytics through the Firebase bridge (architecture §4.1, §8.2). */
class IosCrashHookTest {

    private class RecordingBridge(private val failing: Boolean = false) : IosFirebaseBridge {
        val fatals = mutableListOf<Pair<String, String>>()
        val logs = mutableListOf<String>()

        override fun fetchMinSupportedBuild(callback: (Long?, String?) -> Unit) = callback(null, "unused")

        override fun lastActivatedMinSupportedBuild(): Long = 0L

        override fun recordFatal(message: String, stack: String) {
            if (failing) error("Crashlytics is not configured")
            fatals += message to stack
        }

        override fun crashlyticsLog(text: String) {
            if (failing) error("Crashlytics is not configured")
            logs += text
        }
    }

    private fun thrown(message: String): Throwable =
        try {
            throw IllegalStateException(message)
        } catch (e: IllegalStateException) {
            e
        }

    @Test
    fun recordsTheKotlinClassMessageAndStack() {
        val bridge = RecordingBridge()
        IosCrashHook.record(thrown("GT test crash (kotlin)"), bridge)

        assertEquals(1, bridge.fatals.size)
        val (message, stack) = bridge.fatals.single()
        assertEquals("kotlin.IllegalStateException: GT test crash (kotlin)", message)
        assertTrue(stack.contains("IllegalStateException: GT test crash (kotlin)"), stack)
        assertTrue(stack.contains("kfun:"), "Kotlin frames expected in:\n$stack")
        assertTrue(stack.lines().size > 2, stack)
    }

    @Test
    fun leavesABreadcrumbWithTheMessage() {
        val bridge = RecordingBridge()
        IosCrashHook.record(thrown("boom"), bridge)
        assertEquals(listOf("Kotlin unhandled exception: kotlin.IllegalStateException: boom"), bridge.logs)
    }

    @Test
    fun keyLikeTextNeverReachesCrashlytics() {
        val bridge = RecordingBridge()
        val sample = "00000000-0000-4000-8000-000000000000"
        val compact = "0000000000004000800000000000000a"
        IosCrashHook.record(thrown("bad key $sample and $compact"), bridge)

        val (message, stack) = bridge.fatals.single()
        for (text in listOf(message, stack) + bridge.logs) {
            assertFalse(text.contains(sample), text)
            assertFalse(text.contains(compact), text)
        }
        assertEquals("kotlin.IllegalStateException: bad key <redacted> and <redacted>", message)
    }

    @Test
    fun aFailingBridgeDoesNotThrowFromTheHook() {
        IosCrashHook.record(thrown("boom"), RecordingBridge(failing = true))
    }

    @Test
    fun testCrashThrowsOnlyInADebugBinary() {
        val crash = assertNotNull(IosCrashHook.testCrash("GT test crash (kotlin)", debugBinary = true))
        val error = assertFailsWith<IllegalStateException> { crash() }
        assertEquals("GT test crash (kotlin)", error.message)
        assertNull(IosCrashHook.testCrash("GT test crash (kotlin)", debugBinary = false))
    }
}
