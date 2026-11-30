package site.xmpp.greenthumb.core.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlatformUiFlagsIosTest {
    @Test
    fun iosTurnsOnTheAdaptations() {
        assertTrue(platformNeedsVisibleBack)
        assertTrue(platformPadsTabBarForHomeIndicator)
        assertTrue(platformKeepsFormActionsAboveKeyboard)
    }

    @Test
    fun iosPhotoSheetsHaveNoCamera() {
        assertFalse(platformHasCamera)
    }

    @Test
    fun iosQrNoteAdvisesInsteadOfClaimingScreenshotsAreBlocked() {
        assertFalse(platformBlocksScreenshots)
    }

    @Test
    fun iosUpdateButtonOpensTheAppStoreSearchInSafari() {
        assertTrue(platformUpdatesInAppStore)
        assertEquals("https://apps.apple.com/us/iphone/search?term=GreenThumb", platformStoreUrl)
    }

    @Test
    fun iosNotificationTextsSayRemindersComeLater() {
        assertTrue(platformPushIsLocalOnly)
    }

    @Test
    fun iosHidesDataExportAndImport() {
        assertFalse(platformSupportsDataTransfer)
    }
}
