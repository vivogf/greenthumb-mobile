package site.xmpp.greenthumb.core.platform

import androidx.compose.runtime.Composable

/** iOS has no system Back; every iOS route and sheet shows a visible Back/Close control instead. */
@Composable
public actual fun SystemBackHandler(enabled: Boolean, onBack: () -> Unit) {
}
