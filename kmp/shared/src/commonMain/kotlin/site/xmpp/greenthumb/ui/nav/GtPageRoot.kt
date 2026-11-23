package site.xmpp.greenthumb.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import site.xmpp.greenthumb.ui.theme.greenThumbExtendedColors

/**
 * Full-size page-coloured container behind the navigation host. During a fade both screens are
 * partly transparent, and a route that is still loading draws nothing: both show this colour.
 * It also measures the window and hands its [GtWidthClass] to the screens through [LocalGtWidthClass].
 */
@Composable
public fun GtPageRoot(content: @Composable () -> Unit) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(greenThumbExtendedColors().page),
    ) {
        CompositionLocalProvider(LocalGtWidthClass provides GtWidthClass.of(maxWidth)) {
            content()
        }
    }
}
