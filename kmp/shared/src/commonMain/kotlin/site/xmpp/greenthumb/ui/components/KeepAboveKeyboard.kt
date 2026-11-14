package site.xmpp.greenthumb.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import site.xmpp.greenthumb.core.platform.platformKeepsFormActionsAboveKeyboard

/** About 0.8 s: longer than the iOS keyboard slide-in. */
private const val KEYBOARD_SETTLE_STEPS = 16
private const val KEYBOARD_SETTLE_STEP_MS = 50L

/**
 * When [active] turns on (the field right above this control gains focus), scrolls this control into
 * view. At focus time the keyboard has not slid in yet, so one request would measure against the old
 * viewport: the request repeats while the keyboard animates in, then stops, so it does not fight the
 * user's own scrolling. Time-based on purpose: inside a dialog the keyboard inset reads 0 (the dialog
 * window shrinks instead).
 * No-op unless [platformKeepsFormActionsAboveKeyboard].
 */
@Composable
internal fun Modifier.keepAboveKeyboard(active: Boolean): Modifier {
    if (!platformKeepsFormActionsAboveKeyboard) return this
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        repeat(KEYBOARD_SETTLE_STEPS) {
            requester.bringIntoView()
            delay(KEYBOARD_SETTLE_STEP_MS)
        }
    }
    return bringIntoViewRequester(requester)
}

/**
 * Pads the bottom of this area by the part of the keyboard that overlaps it, so content centred here
 * moves above the keyboard. Only the overlap counts: whatever already sits below this area (a tab
 * bar, the home indicator) is subtracted, because plain imePadding() would count it twice.
 * Put it after the size modifiers. No-op unless [platformKeepsFormActionsAboveKeyboard].
 */
@Composable
internal fun Modifier.padAboveKeyboard(): Modifier {
    if (!platformKeepsFormActionsAboveKeyboard) return this
    val density = LocalDensity.current
    val keyboardPx = WindowInsets.ime.getBottom(density)
    var belowPx by remember { mutableIntStateOf(0) }
    val overlapPx = (keyboardPx - belowPx).coerceAtLeast(0)
    return this
        .onGloballyPositioned { coordinates ->
            val rootHeight = coordinates.findRootCoordinates().size.height
            val bottom = coordinates.positionInRoot().y + coordinates.size.height
            belowPx = (rootHeight - bottom).toInt().coerceAtLeast(0)
        }
        .padding(bottom = with(density) { overlapPx.toDp() })
}
