package site.xmpp.greenthumb.core.platform

import kotlin.test.Test
import kotlin.test.assertEquals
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
        assertFalse(platformUpdatesInAppStore)
        assertFalse(platformPushIsLocalOnly)
        assertFalse(platformSupportsDataTransfer)
    }

    @Test
    fun desktopUpdateButtonOpensGooglePlay() {
        assertEquals("https://play.google.com/store/apps/details?id=com.greenthumbplantcare", platformStoreUrl)
    }
}
