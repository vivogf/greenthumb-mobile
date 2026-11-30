import FirebaseCore
import FirebaseCrashlytics
import FirebaseRemoteConfig
import Foundation
import Shared

/// Firebase work for Kotlin (architecture §4.1, §8). The kill-switch decision and the crash text
/// stay in Kotlin; this class only reads Remote Config and writes to Crashlytics.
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
        remoteConfig.fetchAndActivate { [self] _, error in
            // Also after a failed fetch, like Android: the last activated value keeps a blocked
            // build blocked offline; with nothing activated yet it is the default 0 (fail-open).
            let value = lastActivatedMinSupportedBuild()
            DispatchQueue.main.async { callback(KotlinLong(longLong: value), error?.localizedDescription) }
        }
    }

    func lastActivatedMinSupportedBuild() -> Int64 {
        guard FirebaseApp.app() != nil else { return 0 }
        return remoteConfig.configValue(forKey: Self.minSupportedBuildKey).numberValue.int64Value
    }

    /// The Kotlin stack becomes the frames of a Crashlytics exception, so the report shows the
    /// Kotlin functions. The process ends right after this call.
    func recordFatal(message: String, stack: String) {
        guard FirebaseApp.app() != nil else { return }
        let model = ExceptionModel(name: "KotlinUncaughtException", reason: message)
        model.stackTrace = stack
            .split(whereSeparator: \.isNewline)
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }
            .map { StackFrame(symbol: $0, file: "", line: 0) }
        Crashlytics.crashlytics().record(exceptionModel: model)
    }

    func crashlyticsLog(text: String) {
        guard FirebaseApp.app() != nil else { return }
        Crashlytics.crashlytics().log(text)
    }
}
