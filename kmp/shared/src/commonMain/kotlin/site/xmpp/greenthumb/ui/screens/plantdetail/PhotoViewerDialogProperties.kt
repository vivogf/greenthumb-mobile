package site.xmpp.greenthumb.ui.screens.plantdetail

import androidx.compose.ui.window.DialogProperties

/**
 * Window of the full-screen photo diary viewer. Its content pads the status and navigation bars itself;
 * on iOS the window also spans the home-indicator strip, so the black backdrop reaches the bottom edge.
 */
internal expect fun photoViewerDialogProperties(): DialogProperties
