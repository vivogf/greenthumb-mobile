package site.xmpp.greenthumb.core.platform

import platform.Foundation.NSDate
import platform.Foundation.dateByAddingTimeInterval
import platform.UIKit.UIPasteboard
import platform.UIKit.UIPasteboardOptionExpirationDate
import platform.UIKit.UIPasteboardOptionLocalOnly

/** Seconds the copied recovery key stays on the pasteboard. */
internal const val KEY_PASTEBOARD_LIFETIME_SECONDS: Double = 60.0

private const val PLAIN_TEXT_TYPE = "public.utf8-plain-text"

/**
 * Every copy is the recovery key (Android marks the same clip sensitive). Local-only keeps it off
 * Universal Clipboard (other devices of the Apple ID); the expiration removes it after a minute.
 */
internal fun keyPasteboardOptions(now: NSDate): Map<Any?, Any?> = mapOf(
    UIPasteboardOptionLocalOnly to true,
    UIPasteboardOptionExpirationDate to now.dateByAddingTimeInterval(KEY_PASTEBOARD_LIFETIME_SECONDS),
)

internal fun keyPasteboardItems(value: String): List<Map<Any?, Any?>> = listOf(mapOf(PLAIN_TEXT_TYPE to value))

/** iOS clipboard: the general UIPasteboard, local-only, expiring (see [keyPasteboardOptions]). */
public actual object Clipboard {
    public actual fun copy(value: String) {
        UIPasteboard.generalPasteboard.setItems(keyPasteboardItems(value), options = keyPasteboardOptions(NSDate()))
    }
}
