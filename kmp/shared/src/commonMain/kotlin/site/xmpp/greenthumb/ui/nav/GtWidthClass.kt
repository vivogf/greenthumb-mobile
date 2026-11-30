package site.xmpp.greenthumb.ui.nav

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Width of the app window, in three steps. Layout decisions use the window width and not the display
 * size, so a tablet in split screen gets the phone layout.
 */
public enum class GtWidthClass {
    /** Below 600 dp: phones, and narrow windows on a tablet. */
    Compact,

    /** 600–839 dp: a tablet in portrait. */
    Medium,

    /** 840 dp and wider: a tablet in landscape. */
    Expanded;

    /** The dashboard shows the plant list and the plant detail side by side. */
    public val twoPane: Boolean get() = this != Compact

    public companion object {
        private val MediumFrom = 600.dp
        private val ExpandedFrom = 840.dp

        public fun of(width: Dp): GtWidthClass = when {
            width < MediumFrom -> Compact
            width < ExpandedFrom -> Medium
            else -> Expanded
        }
    }
}

/** Width class of the page root ([GtPageRoot]). Compact outside a page root. */
public val LocalGtWidthClass: ProvidableCompositionLocal<GtWidthClass> =
    compositionLocalOf { GtWidthClass.Compact }
