package site.xmpp.greenthumb.core.platform

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable

/** iOS placeholder until m1-platform-actuals-offline: Compose's own system-theme reading. */
@Composable
public actual fun isSystemDarkTheme(): Boolean = isSystemInDarkTheme()
