import FirebaseCore
import FirebaseRemoteConfig
import Foundation
import Shared

/// Firebase work for Kotlin (architecture §4.1, §8). The kill-switch decision stays in Kotlin;
/// this class only reads Remote Config.
final class FirebaseBridgeImpl: NSObject, IosFirebaseBridge {
    private static let minSupportedBuildKey = "min_supported_build"

    /// Settings and defaults are set once per process. Same fetch policy as Android: 5 s fetch
    /// timeout; Debug fetches on every launch, Release at most once an hour.
    private lazy var remoteConfig: RemoteConfig = {
        let config = RemoteConfig.remoteConfig()
        let settings = RemoteConfigSettings()
        settings.fetchTimeout = 5
        #if DEBUG
        settings.minimumFetchInterval = 0
        #else
        settings.minimumFetchInterval = 3600
        #endif
        config.configSettings = settings
        config.setDefaults([Self.minSupportedBuildKey: NSNumber(value: 0)])
        return config
    }()

    func fetchMinSupportedBuild(callback: @escaping (KotlinLong?, String?) -> Void) {
        guard FirebaseApp.app() != nil else {
            callback(nil, "Firebase is not configured")
            return
        }
        let config = remoteConfig
        config.fetchAndActivate { _, error in
            // Also after a failed fetch, like Android: the last activated value keeps a blocked
            // build blocked offline; with nothing activated yet it is the default 0 (fail-open).
            let value = config.configValue(forKey: Self.minSupportedBuildKey).numberValue.int64Value
            DispatchQueue.main.async { callback(KotlinLong(longLong: value), error?.localizedDescription) }
        }
    }

    func recordFatal(message: String, stack: String) {}

    func crashlyticsLog(text: String) {}
}
