package site.xmpp.greenthumb.core.platform

import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.getString
import platform.Foundation.NSUUID
import site.xmpp.greenthumb.ios.IosNotificationCenter
import site.xmpp.greenthumb.ios.IosPushOffFlag
import site.xmpp.greenthumb.ios.LocalNotification
import site.xmpp.greenthumb.ios.NotificationAuthorization
import site.xmpp.greenthumb.ios.SystemNotificationCenter
import site.xmpp.greenthumb.ios.UserDefaultsPushOffFlag
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.profile_pushPermissionDeniedIOS

/**
 * iOS notifications without APNs/FCM (architecture §8.3, §11): no paid Apple account means no device
 * token, so this class never talks to the server. The constructor's network seam is accepted for the
 * common signature and ignored.
 *
 * - [requestSubscribe] asks iOS for the permission (alert, sound, badge) and clears the local "turned off"
 *   flag when it is granted. [PushOutcome.Subscribed] here means "local notifications are on".
 * - [subscriptionStatus] is "permission granted and not turned off in Profile", so the Profile switch
 *   follows the system setting and survives a relaunch.
 * - [unsubscribe] only sets the "turned off" flag: iOS keeps the permission, and the app cannot revoke it.
 * - [sendLocalTestNotification] schedules a local notification 5 s ahead, the same texts as Android and no
 *   `plant_id`, so a tap just opens the app. Without the permission it throws, with the localized
 *   "enable notifications in Settings" text, so Profile shows its error dialog.
 */
public actual open class PushTokens {
    private val center: IosNotificationCenter
    private val offFlag: IosPushOffFlag

    public actual constructor() : this(null)

    public actual constructor(@Suppress("UNUSED_PARAMETER") subscriptions: PushSubscriptions?) :
        this(SystemNotificationCenter, UserDefaultsPushOffFlag)

    private val deniedMessage: suspend () -> String

    internal constructor(
        center: IosNotificationCenter,
        offFlag: IosPushOffFlag,
        deniedMessage: suspend () -> String = { getString(Res.string.profile_pushPermissionDeniedIOS) },
    ) {
        this.center = center
        this.offFlag = offFlag
        this.deniedMessage = deniedMessage
    }

    public actual open suspend fun requestSubscribe(language: String): PushOutcome = try {
        val granted = center.authorization() == NotificationAuthorization.Granted || center.requestAuthorization()
        if (granted) {
            offFlag.turnedOff = false
            PushOutcome.Subscribed(LOCAL_ONLY_TOKEN)
        } else {
            PushOutcome.Denied
        }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Throwable) {
        PushOutcome.Error(error.message ?: error.toString())
    }

    public actual open suspend fun subscriptionStatus(): Boolean =
        !offFlag.turnedOff && center.authorization() == NotificationAuthorization.Granted

    public actual open suspend fun unsubscribe() {
        offFlag.turnedOff = true
    }

    /** Уведомления iOS локальные, языка подписки на сервере нет: только состояние разрешения, без запроса. */
    public actual open suspend fun resubscribe(language: String): PushOutcome =
        if (subscriptionStatus()) PushOutcome.Subscribed(LOCAL_ONLY_TOKEN) else PushOutcome.Denied

    public actual open suspend fun sendLocalTestNotification() {
        // The permission can be revoked in iOS Settings while Profile is open; iOS would then accept the
        // request and drop it silently, and Profile would say "Test sent".
        if (center.authorization() != NotificationAuthorization.Granted) throw IllegalStateException(deniedMessage())
        center.schedule(
            // A new id each time: iOS updates an already delivered notification with the same id without a banner.
            LocalNotification(id = "$TEST_ID_PREFIX${NSUUID().UUIDString}", title = TEST_TITLE, body = TEST_BODY, afterSeconds = TEST_DELAY_SECONDS),
        )
    }

    private companion object {
        /** There is no APNs/FCM token on iOS in this version. */
        const val LOCAL_ONLY_TOKEN = ""
        const val TEST_ID_PREFIX = "gt-test-"

        // Same texts as the Android test notification (RN parity, not localized).
        const val TEST_TITLE = "GreenThumb 💚"
        const val TEST_BODY = "Уведомления работают! 🌿"

        /** Leaves time to press Home and see the banner outside the app. */
        const val TEST_DELAY_SECONDS = 5.0
    }
}
