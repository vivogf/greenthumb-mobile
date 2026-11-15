package site.xmpp.greenthumb.ui.screens.plantdetail

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Desktop keeps the viewer window it had before the iOS full-screen change. */
class PhotoViewerDialogPropertiesTest {
    @Test
    fun desktopViewerKeepsPlatformInsets() {
        val properties = photoViewerDialogProperties()
        assertTrue(properties.usePlatformInsets)
        assertFalse(properties.usePlatformDefaultWidth)
    }
}
