package site.xmpp.greenthumb.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIColor
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow
import site.xmpp.greenthumb.ios.IosViewControllerHolder

/** NSUserDefaults key of the dark flag last applied to the window (Android: SharedPreferences `gt_window`). */
private const val WINDOW_DARK_KEY = "gt_window_dark"

/** NSUserDefaults, unlike DataStore, reads synchronously before the first frame. */
@Composable
public actual fun lastWindowDark(): Boolean? = remember { savedWindowDark(NSUserDefaults.standardUserDefaults) }

/** Paints the window behind Compose in the page colour and remembers the dark flag for the next start. */
@Composable
public actual fun SyncWindowColors(page: Color, dark: Boolean) {
    SideEffect {
        appWindow()?.backgroundColor = page.toUIColor()
        saveWindowDark(NSUserDefaults.standardUserDefaults, dark)
    }
}

/**
 * The in-app Light/Dark choice becomes the window's `overrideUserInterfaceStyle`, so UIKit parts
 * (status bar, keyboard, system sheets) follow it; FollowSystem clears the override. The launch
 * screen cannot follow it: iOS draws it from the system appearance.
 */
@Composable
public actual fun SyncAppNightMode(mode: AppNightMode) {
    // The window may still be null on the first pass: wait for it frame by frame, and re-check on
    // every recomposition in case the scene attaches a new window.
    LaunchedEffect(mode) {
        while (appWindow() == null) withFrameNanos { }
        applyNightMode(appWindow(), mode)
    }
    SideEffect { applyNightMode(appWindow(), mode) }
}

internal fun applyNightMode(window: UIWindow?, mode: AppNightMode) {
    val style = interfaceStyleOf(mode)
    if (window != null && window.overrideUserInterfaceStyle != style) window.overrideUserInterfaceStyle = style
}

internal fun savedWindowDark(defaults: NSUserDefaults): Boolean? =
    if (defaults.objectForKey(WINDOW_DARK_KEY) == null) null else defaults.boolForKey(WINDOW_DARK_KEY)

internal fun saveWindowDark(defaults: NSUserDefaults, dark: Boolean) {
    if (savedWindowDark(defaults) != dark) defaults.setBool(dark, forKey = WINDOW_DARK_KEY)
}

internal fun interfaceStyleOf(mode: AppNightMode): UIUserInterfaceStyle = when (mode) {
    AppNightMode.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
    AppNightMode.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
    AppNightMode.FollowSystem -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
}

internal fun Color.toUIColor(): UIColor =
    UIColor.colorWithRed(red.toDouble(), green = green.toDouble(), blue = blue.toDouble(), alpha = alpha.toDouble())

/** The window that hosts the Compose root; null before the scene shows it. */
private fun appWindow(): UIWindow? = IosViewControllerHolder.root?.viewIfLoaded?.window
