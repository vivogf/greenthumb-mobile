package site.xmpp.greenthumb.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import site.xmpp.greenthumb.ui.theme.greenThumbExtendedColors

/**
 * Greatest height of the plant-detail photo header. Unspecified (no limit) on phones and outside a
 * [GtPageRoot]; in a Medium or Expanded window it is [PHOTO_HEADER_WINDOW_SHARE] of the window height.
 */
public val LocalGtPhotoHeaderMaxHeight = compositionLocalOf { Dp.Unspecified }

/**
 * Full-size page-coloured container behind the navigation host. During a fade both screens are
 * partly transparent, and a route that is still loading draws nothing: both show this colour.
 * It also measures the window and hands its [GtWidthClass] to the screens through [LocalGtWidthClass],
 * and keeps the screens out from under a side cutout or a side system bar (landscape): the page colour
 * runs to the window edges, the content does not. Screens pad for the top and bottom bars themselves.
 */
@Composable
public fun GtPageRoot(content: @Composable () -> Unit) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(greenThumbExtendedColors().page)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        val widthClass = GtWidthClass.of(maxWidth)
        val headerCap = if (widthClass == GtWidthClass.Compact) Dp.Unspecified else maxHeight * PHOTO_HEADER_WINDOW_SHARE
        CompositionLocalProvider(
            LocalGtWidthClass provides widthClass,
            LocalGtPhotoHeaderMaxHeight provides headerCap,
        ) {
            content()
        }
    }
}

private const val PHOTO_HEADER_WINDOW_SHARE = 0.4f
