import Foundation
import Shared

/// Placeholder until the Firebase SDK is wired: the kill-switch fetch fails open,
/// crash records and logs go nowhere.
final class NoFirebaseBridge: NSObject, IosFirebaseBridge {
    func fetchMinSupportedBuild(callback: @escaping (KotlinLong?, String?) -> Void) {
        callback(nil, "Firebase is not configured")
    }

    func recordFatal(message: String, stack: String) {}

    func crashlyticsLog(text: String) {}
}

/// Placeholder until the widget extension exists.
final class NoWidgetReloader: NSObject, IosWidgetReloader {
    func reload() {}
}
