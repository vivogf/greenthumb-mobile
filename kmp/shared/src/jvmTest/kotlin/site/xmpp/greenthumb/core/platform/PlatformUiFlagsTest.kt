package site.xmpp.greenthumb.core.platform

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Desktop keeps today's UI: none of the iOS-only adaptations is on. */
class PlatformUiFlagsTest {
    @Test
    fun desktopKeepsTodaysUi() {
        assertFalse(platformNeedsVisibleBack)
        assertFalse(platformPadsTabBarForHomeIndicator)
        assertFalse(platformKeepsFormActionsAboveKeyboard)
        assertTrue(platformHasCamera)
        assertTrue(platformBlocksScreenshots)
    }
}
