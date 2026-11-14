package site.xmpp.greenthumb.core.platform

import kotlin.test.Test

/** The simulator has no haptic engine: the check is that every event runs without a crash. */
class HapticsIosTest {
    @Test
    fun everyEventPlaysWithoutACrash() {
        val sink = platformHapticSink()
        HapticEvent.entries.forEach { sink.perform(it) }
    }
}
