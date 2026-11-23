package site.xmpp.greenthumb.core.platform

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Tells, at the moment content leaves the composition, whether the host is only being recreated for a
 * configuration change (Android: `Activity.isChangingConfigurations`, tablet rotation) and will compose
 * the same content again. False everywhere else: the content left for good (sign-out, another screen),
 * and work kept for it must stop. A host that never recreates keeps the default.
 */
public val LocalHostRecreating: ProvidableCompositionLocal<() -> Boolean> = staticCompositionLocalOf { { false } }
