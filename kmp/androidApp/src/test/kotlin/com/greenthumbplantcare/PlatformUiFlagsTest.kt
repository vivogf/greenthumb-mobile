package com.greenthumbplantcare

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import site.xmpp.greenthumb.core.platform.platformBlocksScreenshots
import site.xmpp.greenthumb.core.platform.platformHasCamera
import site.xmpp.greenthumb.core.platform.platformKeepsFormActionsAboveKeyboard
import site.xmpp.greenthumb.core.platform.platformNeedsVisibleBack
import site.xmpp.greenthumb.core.platform.platformPadsTabBarForHomeIndicator
import site.xmpp.greenthumb.core.platform.platformPushIsLocalOnly
import site.xmpp.greenthumb.core.platform.platformStoreUrl
import site.xmpp.greenthumb.core.platform.platformSupportsDataTransfer
import site.xmpp.greenthumb.core.platform.platformUpdatesInAppStore

/** Android keeps today's UI: none of the iOS-only adaptations of the shared screens is on. */
class PlatformUiFlagsTest {
    @Test
    fun androidKeepsTodaysUi() {
        assertFalse(platformNeedsVisibleBack)
        assertFalse(platformPadsTabBarForHomeIndicator)
        assertFalse(platformKeepsFormActionsAboveKeyboard)
        assertTrue(platformHasCamera)
        assertTrue(platformBlocksScreenshots)
        assertFalse(platformUpdatesInAppStore)
        assertFalse(platformPushIsLocalOnly)
        assertTrue(platformSupportsDataTransfer)
    }

    @Test
    fun androidUpdateButtonOpensGooglePlay() {
        assertEquals("https://play.google.com/store/apps/details?id=com.greenthumbplantcare", platformStoreUrl)
    }
}
