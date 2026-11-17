package site.xmpp.greenthumb.core.platform

/**
 * iOS-only UI adaptations (architecture §6). Android and desktop keep today's layout: the adaptation
 * flags are false there and [platformHasCamera] is true, and jvmTest / androidApp tests pin those values.
 */

/**
 * iOS has no system Back and no edge-swipe pop at these pins, so a sheet that today closes only by a
 * scrim tap or system Back adds a visible Close/Cancel row.
 */
public expect val platformNeedsVisibleBack: Boolean

/** The bottom tab bar sits above the home indicator instead of under it. */
public expect val platformPadsTabBarForHomeIndicator: Boolean

/**
 * Focusing a field scrolls only the field into view; with this flag the Save control right below it
 * scrolls into view too, so it is not left under the keyboard. The Dashboard "no plants found"
 * message also moves above the search keyboard.
 */
public expect val platformKeepsFormActionsAboveKeyboard: Boolean

/**
 * The photo sheets (Add Plant photo, plant cover, photo diary) offer a camera row, and the smart camera opens
 * on a live viewfinder. False on iOS: photos come from the gallery only there, and the smart camera starts on a
 * gallery screen with the same modes. Desktop keeps its row (it opens the file dialog) and its viewfinder.
 */
public expect val platformHasCamera: Boolean

/**
 * The recovery-key QR screen says screenshots are blocked there. False on iOS: no API blocks them, so the note
 * advises not to take any instead.
 */
public expect val platformBlocksScreenshots: Boolean

/**
 * The kill-switch update button says "Update in the App Store" instead of "Update in Google Play". True on iOS; the
 * link itself is [platformStoreUrl].
 */
public expect val platformUpdatesInAppStore: Boolean

/**
 * Notifications are local only: the app can ask the permission and show a test notification, but the server sends
 * no watering reminders to this platform yet. True on iOS (no APNs without the paid Apple account), where the
 * enable-notifications text, the hints after turning the switch on or off, and a Profile note say so.
 */
public expect val platformPushIsLocalOnly: Boolean

/**
 * Profile «Данные» / "Data" with export and import (architecture §5, §9 Q7). True on Android only: the zip is written
 * with java.util.zip and moved through the system share sheet and file dialogs, which iOS and desktop do not have here.
 */
public expect val platformSupportsDataTransfer: Boolean
