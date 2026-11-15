import Foundation

/// Links and the few texts the widget makes itself. Everything else comes from the snapshot, which Kotlin
/// writes with the shared widget strings.
enum WidgetLinks {
    // A compile-time constant per configuration, so each binary holds only its own scheme
    // (Debug greenthumbdebug, Release greenthumb, architecture §3).
    #if DEBUG
    static let plantPrefix = "greenthumbdebug://plant/"
    static let app = URL(string: "greenthumbdebug://")!
    #else
    static let plantPrefix = "greenthumb://plant/"
    static let app = URL(string: "greenthumb://")!
    #endif

    /// `<scheme>://plant/<id>`, only for ids IosLaunchLinks opens (`[A-Za-z0-9_-]{1,128}`, Kotlin `PLANT_ID`).
    /// Any other id gets no link, and a tap on its row opens the app (the widget URL).
    static func plant(_ plantId: String) -> URL? {
        guard plantId.range(of: "^[A-Za-z0-9_-]{1,128}$", options: .regularExpression) != nil else { return nil }
        return URL(string: plantPrefix + plantId)
    }
}

/// Same wording as the shared widget strings (`widget_signed_out`) and the Android widget gallery texts.
enum WidgetTexts {
    static let appName = "GreenThumb"

    /// `ru` or `en`: the app's two languages.
    static func language(_ tag: String) -> String {
        tag.lowercased().hasPrefix("ru") ? "ru" : "en"
    }

    static func openApp(_ language: String) -> String {
        language == "ru" ? "Откройте приложение" : "Open the app"
    }

    static func galleryName(_ language: String) -> String {
        language == "ru" ? "GreenThumb: полив" : "GreenThumb: watering"
    }

    static func galleryDescription(_ language: String) -> String {
        language == "ru" ? "Растения, которые пора полить" : "Plants that need water today"
    }
}
