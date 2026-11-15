#if DEBUG
import FirebaseCrashlytics
import Foundation
import Shared

/// Debug-only test crash for the Crashlytics checks: launch argument `-GTTestCrash swift` or
/// `-GTTestCrash kotlin`. The whole file is compiled out of Release (scripts/check-ios.sh
/// checks that the Release binary has no `GTTestCrash` text).
enum DebugTestCrash {
    /// Crashes 3 s after launch, when Crashlytics has finished starting.
    static func scheduleIfRequested() {
        guard let kind = UserDefaults.standard.string(forKey: "GTTestCrash") else { return }
        DispatchQueue.main.asyncAfter(deadline: .now() + 3) {
            Crashlytics.crashlytics().log("GT test crash requested: \(kind)")
            switch kind {
            case "swift":
                fatalError("GT test crash (swift)")
            case "kotlin":
                IosCrashHook.shared.throwForTest(message: "GT test crash (kotlin)")
            default:
                break
            }
        }
    }
}
#endif
