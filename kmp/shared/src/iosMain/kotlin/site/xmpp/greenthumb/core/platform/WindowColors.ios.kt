package site.xmpp.greenthumb.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** iOS placeholder until m1-platform-actuals-offline: the window keeps its own style. */
@Composable
public actual fun SyncWindowColors(page: Color, dark: Boolean) = Unit

/** iOS placeholder until m1-platform-actuals-offline: no stored window flag yet. */
@Composable
public actual fun lastWindowDark(): Boolean? = null

/** iOS placeholder until m1-platform-actuals-offline: no-op. */
@Composable
public actual fun SyncAppNightMode(mode: AppNightMode) = Unit
