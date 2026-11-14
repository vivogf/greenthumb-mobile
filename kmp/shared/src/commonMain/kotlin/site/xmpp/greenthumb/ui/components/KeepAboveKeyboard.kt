package site.xmpp.greenthumb.ui.components

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
 * Pads by the keyboard height, so content centred in this area moves above the keyboard instead of
 * under it. No-op unless [platformKeepsFormActionsAboveKeyboard] (Android resizes the window itself).
 */
internal fun Modifier.padAboveKeyboard(): Modifier =
    if (platformKeepsFormActionsAboveKeyboard) imePadding() else this
