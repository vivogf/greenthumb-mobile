package site.xmpp.greenthumb.ui.screens.plantdetail

import kotlin.test.Test
import kotlin.test.assertFalse

class PhotoViewerDialogPropertiesIosTest {
    @Test
    fun viewerWindowSpansTheHomeIndicatorStrip() {
        val properties = photoViewerDialogProperties()
        assertFalse(properties.usePlatformInsets, "the viewer window must reach the bottom screen edge")
        assertFalse(properties.usePlatformDefaultWidth)
    }
}
