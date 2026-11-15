package site.xmpp.greenthumb.ios

import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSUserDefaults
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusDenied
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter

/** Notification permission as the iOS `PushTokens` sees it. */
internal enum class NotificationAuthorization { NotDetermined, Denied, Granted }

/** `UNAuthorizationStatus` → [NotificationAuthorization]; provisional and ephemeral also deliver notifications. */
internal fun notificationAuthorizationOf(status: Long): NotificationAuthorization = when (status) {
    UNAuthorizationStatusNotDetermined -> NotificationAuthorization.NotDetermined
    UNAuthorizationStatusAuthorized, UNAuthorizationStatusProvisional, UNAuthorizationStatusEphemeral ->
        NotificationAuthorization.Granted
    UNAuthorizationStatusDenied -> NotificationAuthorization.Denied
    else -> NotificationAuthorization.Denied
}

/** A local notification: no APNs, delivered by iOS after [afterSeconds]. */
internal data class LocalNotification(
    val id: String,
    val title: String,
    val body: String,
    val afterSeconds: Double,
    val userInfo: Map<String, String> = emptyMap(),
)

/** The part of `UNUserNotificationCenter` the app uses. Tests replace it: the test runner has no app bundle. */
internal interface IosNotificationCenter {
    suspend fun authorization(): NotificationAuthorization

    /** Shows the system prompt while the permission is not determined; otherwise answers at once. */
    suspend fun requestAuthorization(): Boolean

    suspend fun schedule(notification: LocalNotification)
}

/**
 * "The user turned notifications off in Profile" while iOS still allows them. There is no server
 * subscription to delete on iOS, so this flag is what keeps the switch off after a relaunch.
 */
internal interface IosPushOffFlag {
    var turnedOff: Boolean
}

internal object SystemNotificationCenter : IosNotificationCenter {
    private val center: UNUserNotificationCenter get() = UNUserNotificationCenter.currentNotificationCenter()

    override suspend fun authorization(): NotificationAuthorization = suspendCancellableCoroutine { continuation ->
        center.getNotificationSettingsWithCompletionHandler { settings ->
            val status = settings?.authorizationStatus ?: UNAuthorizationStatusNotDetermined
            continuation.resume(notificationAuthorizationOf(status))
        }
    }

    override suspend fun requestAuthorization(): Boolean = suspendCancellableCoroutine { continuation ->
        center.requestAuthorizationWithOptions(
            UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge,
        ) { granted, error ->
            if (error != null) {
                continuation.resumeWithException(IllegalStateException(error.localizedDescription))
            } else {
                continuation.resume(granted)
            }
        }
    }

    override suspend fun schedule(notification: LocalNotification) {
        val content = UNMutableNotificationContent().apply {
            setTitle(notification.title)
            setBody(notification.body)
            setSound(UNNotificationSound.defaultSound)
            setUserInfo(notification.userInfo.toMap<Any?, Any?>())
        }
        val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(notification.afterSeconds, repeats = false)
        val request = UNNotificationRequest.requestWithIdentifier(notification.id, content, trigger)
        suspendCancellableCoroutine { continuation ->
            center.addNotificationRequest(request) { error ->
                if (error != null) {
                    continuation.resumeWithException(IllegalStateException(error.localizedDescription))
                } else {
                    continuation.resume(Unit)
                }
            }
        }
    }
}

internal object UserDefaultsPushOffFlag : IosPushOffFlag {
    private const val KEY = "gt_push_turned_off"

    override var turnedOff: Boolean
        get() = NSUserDefaults.standardUserDefaults.boolForKey(KEY)
        set(value) = NSUserDefaults.standardUserDefaults.setBool(value, KEY)
}
