package site.xmpp.greenthumb.ios

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class IosBridgesTest {

    @AfterTest
    fun restoreDefaults() = IosBridges.resetForTest()

    @Test
    fun withoutInstallTheKillSwitchFetchFailsOpen() {
        var value: Long? = -1L
        var error: String? = null
        IosBridges.firebase.fetchMinSupportedBuild { v, e ->
            value = v
            error = e
        }
        assertNull(value)
        assertNotNull(error)
        assertEquals(0L, IosBridges.firebase.lastActivatedMinSupportedBuild())
    }

    @Test
    fun withoutInstallCrashAndWidgetCallsAreHarmless() {
        IosBridges.firebase.recordFatal("IllegalStateException: boom", "stack")
        IosBridges.firebase.crashlyticsLog("breadcrumb")
        IosBridges.widgets.reload()
    }

    @Test
    fun installReplacesBothBridges() {
        val firebase = FakeFirebase()
        val widgets = FakeWidgets()
        IosBridges.install(firebase, widgets)

        assertSame(firebase, IosBridges.firebase)
        assertSame(widgets, IosBridges.widgets)
        IosBridges.widgets.reload()
        assertEquals(1, widgets.reloads)
        var value: Long? = null
        IosBridges.firebase.fetchMinSupportedBuild { v, _ -> value = v }
        assertEquals(42L, value)
    }

    private class FakeFirebase : IosFirebaseBridge {
        override fun fetchMinSupportedBuild(callback: (Long?, String?) -> Unit) = callback(42L, null)

        override fun lastActivatedMinSupportedBuild(): Long = 42L

        override fun recordFatal(message: String, stack: String) = Unit

        override fun crashlyticsLog(text: String) = Unit
    }

    private class FakeWidgets : IosWidgetReloader {
        var reloads = 0

        override fun reload() {
            reloads++
        }
    }
}
