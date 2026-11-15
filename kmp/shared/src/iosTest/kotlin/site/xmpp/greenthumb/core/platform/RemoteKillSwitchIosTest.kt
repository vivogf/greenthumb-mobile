package site.xmpp.greenthumb.core.platform

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.writeToFile
import site.xmpp.greenthumb.ios.IosBridges
import site.xmpp.greenthumb.ios.IosFirebaseBridge

/** iOS kill-switch source: the Firebase bridge with a deadline, fail-open, and the Debug override file. */
class RemoteKillSwitchIosTest {

    @AfterTest
    fun restoreBridges() = IosBridges.resetForTest()

    /** [lastActivated] null makes the last-activated getter throw. */
    private class FakeBridge(
        private val lastActivated: Long? = 0L,
        private val answer: ((Long?, String?) -> Unit) -> Unit,
    ) : IosFirebaseBridge {
        var fetches = 0

        override fun fetchMinSupportedBuild(callback: (Long?, String?) -> Unit) {
            fetches++
            answer(callback)
        }

        override fun lastActivatedMinSupportedBuild(): Long = lastActivated ?: error("Firebase is not configured")

        override fun recordFatal(message: String, stack: String) = Unit

        override fun crashlyticsLog(text: String) = Unit
    }

    private fun switchWith(bridge: IosFirebaseBridge, override: Long? = null) =
        RemoteKillSwitch(bridge = { bridge }, debugOverride = { override })

    @Test
    fun bridgeErrorFailsOpen() = runTest {
        val minimum = switchWith(FakeBridge { it(null, "The Internet connection appears to be offline.") })
            .fetchMinimumSupportedBuild()
        assertEquals(DEFAULT_MIN_SUPPORTED_BUILD, minimum)
        assertEquals(KillSwitchVerdict.Allowed, evaluateKillSwitch(CURRENT_BUILD, minimum))
    }

    @Test
    fun missingBridgeFailsOpen() = runTest {
        IosBridges.resetForTest()
        val minimum = RemoteKillSwitch(bridge = { IosBridges.firebase }, debugOverride = { null })
            .fetchMinimumSupportedBuild()
        assertEquals(DEFAULT_MIN_SUPPORTED_BUILD, minimum)
        assertEquals(KillSwitchVerdict.Allowed, evaluateKillSwitch(CURRENT_BUILD, minimum))
    }

    @Test
    fun bridgeAnswerAboveTheBuildBlocks() = runTest {
        val minimum = switchWith(FakeBridge { it(11L, null) }).fetchMinimumSupportedBuild()
        assertEquals(11L, minimum)
        assertEquals(KillSwitchVerdict.Blocked(11L), evaluateKillSwitch(CURRENT_BUILD, minimum))
    }

    @Test
    fun installedBridgeIsReadAtFetchTime() = runTest {
        val switch = RemoteKillSwitch(bridge = { IosBridges.firebase }, debugOverride = { null })
        IosBridges.install(FakeBridge { it(11L, null) }, NoReload)
        assertEquals(11L, switch.fetchMinimumSupportedBuild())
    }

    @Test
    fun throwingBridgeFailsOpen() = runTest {
        val minimum = switchWith(FakeBridge { error("Firebase is not configured") }).fetchMinimumSupportedBuild()
        assertEquals(DEFAULT_MIN_SUPPORTED_BUILD, minimum)
    }

    @Test
    fun neverAnsweringFetchFailsOpenAtTheDeadline() = runTest {
        val start = currentTime
        val minimum = switchWith(FakeBridge { /* never calls back */ }).fetchMinimumSupportedBuild()
        assertEquals(DEFAULT_MIN_SUPPORTED_BUILD, minimum)
        assertEquals(8_000L, currentTime - start)
        assertEquals(KillSwitchVerdict.Allowed, evaluateKillSwitch(CURRENT_BUILD, minimum))
    }

    @Test
    fun answerAfterTheDeadlineIsIgnored() = runTest {
        var late: ((Long?, String?) -> Unit)? = null
        val minimum = switchWith(FakeBridge { late = it }).fetchMinimumSupportedBuild()
        late?.invoke(11L, null)
        assertEquals(DEFAULT_MIN_SUPPORTED_BUILD, minimum)
    }

    @Test
    fun neverAnsweringFetchUsesTheLastActivatedValueAtTheDeadline() = runTest {
        val start = currentTime
        val minimum = switchWith(FakeBridge(lastActivated = 11L) { /* never calls back */ }).fetchMinimumSupportedBuild()
        assertEquals(11L, minimum)
        assertEquals(8_000L, currentTime - start)
        assertEquals(KillSwitchVerdict.Blocked(11L), evaluateKillSwitch(CURRENT_BUILD, minimum))
    }

    @Test
    fun missingBridgeGivesTheDefaultAsLastActivatedValue() = runTest {
        IosBridges.resetForTest()
        assertEquals(DEFAULT_MIN_SUPPORTED_BUILD, IosBridges.firebase.lastActivatedMinSupportedBuild())
        val minimum = RemoteKillSwitch(bridge = { IosBridges.firebase }, debugOverride = { null })
            .fetchMinimumSupportedBuild()
        assertEquals(DEFAULT_MIN_SUPPORTED_BUILD, minimum)
    }

    @Test
    fun answerWithoutAValueUsesTheLastActivatedValue() = runTest {
        val minimum = switchWith(FakeBridge(lastActivated = 11L) { it(null, "fetch failed") }).fetchMinimumSupportedBuild()
        assertEquals(11L, minimum)
    }

    @Test
    fun throwingLastActivatedGetterFailsOpen() = runTest {
        val bridge = FakeBridge(lastActivated = null) { /* never calls back */ }
        assertEquals(DEFAULT_MIN_SUPPORTED_BUILD, switchWith(bridge).fetchMinimumSupportedBuild())
    }

    @Test
    fun debugOverrideWinsWithoutAskingFirebase() = runTest {
        val bridge = FakeBridge { it(0L, null) }
        assertEquals(11L, switchWith(bridge, override = 11L).fetchMinimumSupportedBuild())
        assertEquals(0, bridge.fetches)
    }

    @Test
    fun overrideFileIsReadInADebugBinary() {
        val dir = tempDir()
        write(dir, " 11\n")
        assertEquals(11L, readDebugMinSupportedBuild(debugBinary = true, documentsDirectory = dir))
    }

    @Test
    fun overrideFileIsIgnoredInAReleaseBinary() {
        val dir = tempDir()
        write(dir, "99")
        assertNull(readDebugMinSupportedBuild(debugBinary = false, documentsDirectory = dir))
    }

    @Test
    fun missingOrGarbageOverrideFileMeansNoOverride() {
        val dir = tempDir()
        assertNull(readDebugMinSupportedBuild(debugBinary = true, documentsDirectory = dir))
        write(dir, "eleven")
        assertNull(readDebugMinSupportedBuild(debugBinary = true, documentsDirectory = dir))
        assertNull(readDebugMinSupportedBuild(debugBinary = true, documentsDirectory = null))
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun tempDir(): String {
        val dir = NSTemporaryDirectory() + "gt-killswitch-" + NSUUID().UUIDString
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        return dir
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun write(dir: String, text: String) {
        NSString.create(string = text)
            .writeToFile("$dir/debug_min_supported_build", atomically = true, encoding = NSUTF8StringEncoding, error = null)
    }

    private object NoReload : site.xmpp.greenthumb.ios.IosWidgetReloader {
        override fun reload() = Unit
    }

    private companion object {
        /** CFBundleVersion of the app (equal to Android versionCode). */
        const val CURRENT_BUILD = 10L
    }
}
