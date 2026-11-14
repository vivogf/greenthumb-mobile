package site.xmpp.greenthumb.ios

import platform.Foundation.NSUserDefaults
import platform.UIKit.UIWindow
import site.xmpp.greenthumb.core.platform.savedWindowDark
import site.xmpp.greenthumb.core.platform.systemStyleIsDark
import site.xmpp.greenthumb.core.platform.toUIColor
import site.xmpp.greenthumb.ui.theme.GreenThumbExtendedColors

/**
 * Window paint before Compose draws its first frame (mirror of Android `WindowColors.applySaved`).
 * Swift: `IosWindowStyle.shared.applySaved(window:)` in `SceneDelegate`, before the window shows.
 */
public object IosWindowStyle {
    /** Page colour of the last in-app theme; on a first start the system appearance decides. */
    public fun applySaved(window: UIWindow) {
        val dark = savedWindowDark(NSUserDefaults.standardUserDefaults) ?: systemStyleIsDark()
        val colors = if (dark) GreenThumbExtendedColors.dark else GreenThumbExtendedColors.light
        window.backgroundColor = colors.page.toUIColor()
    }
}
