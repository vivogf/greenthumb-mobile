import FirebaseCore
import FirebaseCrashlytics
import UIKit
import UserNotifications
import Shared

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    /// The notification center keeps only a weak reference to its delegate.
    private let notificationDelegate = NotificationDelegate()

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) -> Bool {
        configureFirebase()
        // Bridges go in before the scene creates the UI (architecture §5).
        IosBridges.shared.install(firebase: FirebaseBridgeImpl(), widgets: WidgetReloaderImpl())
        IosCrashHook.shared.install()
        // Before the first scene, so a notification that arrives at launch already has it.
        UNUserNotificationCenter.current().delegate = notificationDelegate
        #if DEBUG
        DebugTestCrash.scheduleIfRequested()
        #endif
        return true
    }

    /// Debug and Release use different Firebase apps (architecture §3). A missing or broken plist
    /// leaves Firebase unconfigured: the kill-switch then fails open and nothing reaches Crashlytics.
    private func configureFirebase() {
        #if DEBUG
        let name = "GoogleService-Info-Debug"
        #else
        let name = "GoogleService-Info-Release"
        #endif
        guard let path = Bundle.main.path(forResource: name, ofType: "plist"),
              let options = FirebaseOptions(contentsOfFile: path) else { return }
        FirebaseApp.configure(options: options)
        // Set on every launch. Crashlytics stores the value and the stored one decides at the
        // next start; turning collection on here also sends the pending reports now. Info.plist
        // FirebaseCrashlyticsCollectionEnabled gives the same default to a fresh install.
        Crashlytics.crashlytics().setCrashlyticsCollectionEnabled(Self.crashlyticsCollectionEnabled)
    }

    /// Release: on. Debug: off (Android parity: Debug builds never reach the crash baseline),
    /// unless launched with `-GTCrashlyticsCollection YES`.
    private static var crashlyticsCollectionEnabled: Bool {
        #if DEBUG
        return UserDefaults.standard.bool(forKey: "GTCrashlyticsCollection")
        #else
        return true
        #endif
    }
}
