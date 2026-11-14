package site.xmpp.greenthumb.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import site.xmpp.greenthumb.core.platform.platformKeepsFormActionsAboveKeyboard

/** About 0.8 s: longer than the iOS keyboard slide-in. */
private const val KEYBOARD_SETTLE_STEPS = 16
private const val KEYBOARD_SETTLE_STEP_MS = 50L

/**
 * While [active] (the field right above this control has focus), scrolls this control into view.
 * At focus time the keyboard has not slid in yet, so one request would measure against the old
 * viewport: the request repeats while the keyboard animates in, and again on every keyboard height
 * change. Inside a dialog the keyboard inset reads 0 (the dialog window shrinks instead), so the
 * repeat is what covers sheets.
 * No-op unless [platformKeepsFormActionsAboveKeyboard].
 */
@Composable
internal fun Modifier.keepAboveKeyboard(active: Boolean): Modifier {
    if (!platformKeepsFormActionsAboveKeyboard) return this
    val requester = remember { BringIntoViewRequester() }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(active, imeBottom) {
        if (!active) return@LaunchedEffect
        repeat(KEYBOARD_SETTLE_STEPS) {
            requester.bringIntoView()
            delay(KEYBOARD_SETTLE_STEP_MS)
        }
    }
    return bringIntoViewRequester(requester)
}
