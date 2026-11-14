package site.xmpp.greenthumb.core.platform

import androidx.compose.runtime.Composable

/**
 * iOS: no configuration deliveries reset the language, so there is nothing to resync here. The
 * language itself is applied by [LocalAppLocale].
 */
@Composable
public actual fun AppLocaleSyncRoot() {
}
