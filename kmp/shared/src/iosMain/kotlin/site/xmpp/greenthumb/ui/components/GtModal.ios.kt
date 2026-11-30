package site.xmpp.greenthumb.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties

internal actual fun gtModalDialogProperties(): DialogProperties =
    DialogProperties(usePlatformDefaultWidth = false)

/** iOS dialogs add no window dim of their own: GtModal's scrim is the only dim layer. */
@Composable
internal actual fun GtModalClearWindowDim() = Unit
