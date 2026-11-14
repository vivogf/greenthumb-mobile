package site.xmpp.greenthumb.ios

import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import site.xmpp.greenthumb.core.platform.AppNightMode
import site.xmpp.greenthumb.core.platform.applyNightMode
import site.xmpp.greenthumb.core.platform.saveWindowDark
import site.xmpp.greenthumb.core.platform.toUIColor
import site.xmpp.greenthumb.ui.theme.GreenThumbExtendedColors
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IosWindowStyleTest {
    private val suite = "gt-window-style-test-" + NSUUID().UUIDString
    private val defaults = NSUserDefaults(suiteName = suite)

    @AfterTest
    fun cleanUp() {
        defaults.removePersistentDomainForName(suite)
    }

    @Test
    fun savedDarkPaintsTheDarkPageAndLeavesTheStyleToTheMode() {
        saveWindowDark(defaults, dark = true)
        val window = UIWindow()
        IosWindowStyle.applySaved(window, defaults)
        assertTrue(window.backgroundColor!!.isEqual(GreenThumbExtendedColors.dark.page.toUIColor()))
        assertEquals(UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified, window.overrideUserInterfaceStyle)
    }

    @Test
    fun savedLightPaintsTheLightPageAndLeavesTheStyleToTheMode() {
        saveWindowDark(defaults, dark = false)
        val window = UIWindow()
        IosWindowStyle.applySaved(window, defaults)
        assertTrue(window.backgroundColor!!.isEqual(GreenThumbExtendedColors.light.page.toUIColor()))
        assertEquals(UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified, window.overrideUserInterfaceStyle)
    }

    @Test
    fun nightModeIsAppliedToAWindowThatAppearsLater() {
        val window = UIWindow()
        applyNightMode(null, AppNightMode.Light)
        applyNightMode(window, AppNightMode.Light)
        assertEquals(UIUserInterfaceStyle.UIUserInterfaceStyleLight, window.overrideUserInterfaceStyle)
        applyNightMode(window, AppNightMode.Dark)
        assertEquals(UIUserInterfaceStyle.UIUserInterfaceStyleDark, window.overrideUserInterfaceStyle)
        applyNightMode(window, AppNightMode.FollowSystem)
        assertEquals(UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified, window.overrideUserInterfaceStyle)
    }
}
