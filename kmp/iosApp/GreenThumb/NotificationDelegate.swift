import Shared
import UserNotifications

/// Shows notifications as banners while the app is in the foreground (iOS hides them by default) and
/// hands a tapped notification's payload to `IosLaunchLinks`, warm or cold start.
final class NotificationDelegate: NSObject, UNUserNotificationCenterDelegate {
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .list, .sound])
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        Self.open(response, coldStart: false)
        completionHandler()
    }

    /// Only a tap opens a plant; a dismissed notification does not. `coldStart` marks the response from the
    /// scene's connection options: iOS may deliver the same tap to `didReceive` too, and Kotlin skips that copy.
    static func open(_ response: UNNotificationResponse, coldStart: Bool) {
        guard response.actionIdentifier == UNNotificationDefaultActionIdentifier else { return }
        let request = response.notification.request
        onMain {
            IosLaunchLinks.shared.handleNotificationTap(
                requestId: request.identifier,
                userInfo: request.content.userInfo,
                coldStart: coldStart
            )
        }
    }
}

/// Kotlin Compose state is written on the main thread only.
func onMain(_ work: @escaping () -> Void) {
    if Thread.isMainThread { work() } else { DispatchQueue.main.async(execute: work) }
}
