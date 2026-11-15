package com.greenthumbplantcare

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import site.xmpp.greenthumb.core.platform.platformBlocksScreenshots
import site.xmpp.greenthumb.core.platform.platformHasCamera
import site.xmpp.greenthumb.core.platform.platformKeepsFormActionsAboveKeyboard
import site.xmpp.greenthumb.core.platform.platformNeedsVisibleBack
import site.xmpp.greenthumb.core.platform.platformPadsTabBarForHomeIndicator

/** Android keeps today's UI: none of the iOS-only adaptations of the shared screens is on. */
class PlatformUiFlagsTest {
    @Test
    fun androidKeepsTodaysUi() {
        assertFalse(platformNeedsVisibleBack)
        assertFalse(platformPadsTabBarForHomeIndicator)
        assertFalse(platformKeepsFormActionsAboveKeyboard)
        assertTrue(platformHasCamera)
        assertTrue(platformBlocksScreenshots)
    }
}
