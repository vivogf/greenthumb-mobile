package site.xmpp.greenthumb.ui.screens.plantdetail

import androidx.compose.ui.window.DialogProperties

// With platform insets the dialog window stops above the home indicator, and the dimmed screen
// behind it shows through that strip.
internal actual fun photoViewerDialogProperties(): DialogProperties =
    DialogProperties(usePlatformDefaultWidth = false, usePlatformInsets = false)
