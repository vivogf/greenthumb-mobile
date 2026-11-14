package site.xmpp.greenthumb.core.platform

import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIUserInterfaceStyle
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WindowColorsIosTest {
    private val suite = "gt-window-test-" + NSUUID().UUIDString
    private val defaults = NSUserDefaults(suiteName = suite)

    @AfterTest
    fun cleanUp() {
        defaults.removePersistentDomainForName(suite)
    }

    @Test
    fun noFlagBeforeTheFirstSave() {
        assertNull(savedWindowDark(defaults))
    }

    @Test
    fun savedFlagIsReadBack() {
        saveWindowDark(defaults, dark = false)
        assertEquals(false, savedWindowDark(defaults))
        saveWindowDark(defaults, dark = true)
        assertEquals(true, savedWindowDark(defaults))
    }

    @Test
    fun flagIsStoredUnderGtWindowDark() {
        saveWindowDark(defaults, dark = true)
        assertEquals(true, defaults.boolForKey("gt_window_dark"))
    }

    @Test
    fun nightModeMapsToTheWindowOverride() {
        assertEquals(UIUserInterfaceStyle.UIUserInterfaceStyleLight, interfaceStyleOf(AppNightMode.Light))
        assertEquals(UIUserInterfaceStyle.UIUserInterfaceStyleDark, interfaceStyleOf(AppNightMode.Dark))
        assertEquals(UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified, interfaceStyleOf(AppNightMode.FollowSystem))
    }
}
