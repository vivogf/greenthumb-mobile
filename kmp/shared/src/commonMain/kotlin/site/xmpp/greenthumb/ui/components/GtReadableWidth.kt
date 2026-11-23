package site.xmpp.greenthumb.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified
import kotlin.math.min
import kotlin.math.roundToInt
import site.xmpp.greenthumb.ui.theme.Sizes

/**
 * Column of a form, sign-in or settings page: as wide as the parent up to [Sizes.readableWidth], centred
 * beyond that. On a phone it equals `fillMaxWidth()`. Put it after the page background and the scroll
 * modifier (both stay full-width) and before the page padding.
 */
fun Modifier.gtReadableWidth(): Modifier = centredUpTo(Sizes.readableWidth)

/** A dashboard card with a square photo: as wide as the parent up to [Sizes.cardMaxWidth], centred beyond that. */
fun Modifier.gtCardWidth(): Modifier = centredUpTo(Sizes.cardMaxWidth)

private fun Modifier.centredUpTo(max: Dp): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max).fillMaxWidth()

/**
 * Photo header of plant detail: full width, height 3/4 of the width (the phone shape), but not above
 * [maxHeight]. Without the limit a header across a tablet in landscape is taller than the window.
 * A limited header also takes at most half of the height it is offered: with the keyboard open in landscape
 * the rest would be too low for a text field and its save button.
 */
fun Modifier.gtPhotoHeader(maxHeight: Dp): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val shaped = (width * PHOTO_HEADER_HEIGHT_TO_WIDTH).roundToInt()
    val limited = when {
        !maxHeight.isSpecified -> shaped
        constraints.hasBoundedHeight -> minOf(shaped, maxHeight.roundToPx(), constraints.maxHeight / 2)
        else -> min(shaped, maxHeight.roundToPx())
    }
    val height = limited.coerceAtMost(constraints.maxHeight)
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placeable.place(0, 0) }
}

private const val PHOTO_HEADER_HEIGHT_TO_WIDTH = 0.75f
