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

    private static let idCharacters = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_")

    /// `<scheme>://plant/<id>`; IosLaunchLinks only opens a plant for ids of these characters.
    static func plant(_ plantId: String) -> URL? {
        guard let id = plantId.addingPercentEncoding(withAllowedCharacters: idCharacters), !id.isEmpty else { return nil }
        return URL(string: plantPrefix + id)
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
