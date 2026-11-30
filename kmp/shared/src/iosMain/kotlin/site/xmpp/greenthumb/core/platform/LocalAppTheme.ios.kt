package site.xmpp.greenthumb.core.platform

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import platform.UIKit.UIScreen
import platform.UIKit.UIUserInterfaceStyle

/**
 * iOS-actual: the system appearance read from the screen's trait collection.
 *
 * The app window carries the in-app choice as `overrideUserInterfaceStyle` ([SyncAppNightMode]),
 * and Compose reads its traits from that window, so Compose's own `isSystemInDarkTheme()` reports
 * the forced style, not the system's. The screen's traits are not affected by the override. The
 * Compose call stays as the recomposition trigger: it changes whenever the system appearance
 * reaches the window.
 */
@Composable
public actual fun isSystemDarkTheme(): Boolean {
    isSystemInDarkTheme()
    return systemStyleIsDark()
}

internal fun systemStyleIsDark(): Boolean =
    UIScreen.mainScreen.traitCollection.userInterfaceStyle == UIUserInterfaceStyle.UIUserInterfaceStyleDark
