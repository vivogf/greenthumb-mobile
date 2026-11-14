import UIKit
import Shared

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) -> Bool {
        // Bridges go in before the scene creates the UI (architecture §5).
        IosBridges.shared.install(firebase: NoFirebaseBridge(), widgets: NoWidgetReloader())
        return true
    }
}
