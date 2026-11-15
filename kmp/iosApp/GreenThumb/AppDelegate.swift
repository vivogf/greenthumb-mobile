import FirebaseCore
import FirebaseCrashlytics
import UIKit
import Shared

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) -> Bool {
        configureFirebase()
        // Bridges go in before the scene creates the UI (architecture §5).
        IosBridges.shared.install(firebase: FirebaseBridgeImpl(), widgets: NoWidgetReloader())
        return true
    }

    /// Debug and Release use different Firebase apps (architecture §3). A missing or broken plist
    /// leaves Firebase unconfigured: the kill-switch then fails open.
    private func configureFirebase() {
        #if DEBUG
        let name = "GoogleService-Info-Debug"
        #else
        let name = "GoogleService-Info-Release"
        #endif
        guard let path = Bundle.main.path(forResource: name, ofType: "plist"),
              let options = FirebaseOptions(contentsOfFile: path) else { return }
        FirebaseApp.configure(options: options)
        #if DEBUG
        // Android parity: Debug builds never reach the crash baseline.
        Crashlytics.crashlytics().setCrashlyticsCollectionEnabled(false)
        #endif
    }
}
