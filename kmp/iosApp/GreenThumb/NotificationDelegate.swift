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
        Self.open(response)
        completionHandler()
    }

    /// Only a tap opens a plant; a dismissed notification does not.
    static func open(_ response: UNNotificationResponse) {
        guard response.actionIdentifier == UNNotificationDefaultActionIdentifier else { return }
        let userInfo = response.notification.request.content.userInfo
        onMain { IosLaunchLinks.shared.handleNotification(userInfo: userInfo) }
    }
}

/// Kotlin Compose state is written on the main thread only.
func onMain(_ work: @escaping () -> Void) {
    if Thread.isMainThread { work() } else { DispatchQueue.main.async(execute: work) }
}
