package site.xmpp.greenthumb.core.platform

import kotlin.test.Test
import kotlin.test.assertFalse

/** Desktop keeps today's UI: none of the iOS-only adaptations is on. */
class PlatformUiFlagsTest {
    @Test
    fun desktopKeepsTodaysUi() {
        assertFalse(platformNeedsVisibleBack)
        assertFalse(platformPadsTabBarForHomeIndicator)
        assertFalse(platformKeepsFormActionsAboveKeyboard)
    }
}
