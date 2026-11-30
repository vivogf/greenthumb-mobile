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

    private struct Texts {
        let openApp: String
        let galleryName: String
        let galleryDescription: String
    }

    // Same 15 languages as AppLanguage.shipped and the Android widget resources; keep the three texts
    // in each row equal to `widget_signed_out`, `widget_name` and `widget_description`.
    private static let table: [String: Texts] = [
        "en": Texts(
            openApp: "Open the app",
            galleryName: "GreenThumb: watering",
            galleryDescription: "Plants that need water today",
        ),
        "ru": Texts(
            openApp: "Откройте приложение",
            galleryName: "GreenThumb: полив",
            galleryDescription: "Растения, которые пора полить",
        ),
        "es": Texts(
            openApp: "Abre la app",
            galleryName: "GreenThumb: riego",
            galleryDescription: "Plantas que hay que regar hoy",
        ),
        "pt-br": Texts(
            openApp: "Abra o app",
            galleryName: "GreenThumb: rega",
            galleryDescription: "Plantas que precisam de rega hoje",
        ),
        "de": Texts(
            openApp: "App öffnen",
            galleryName: "GreenThumb: Gießen",
            galleryDescription: "Pflanzen, die heute Wasser brauchen",
        ),
        "fr": Texts(
            openApp: "Ouvrez l’application",
            galleryName: "GreenThumb : arrosage",
            galleryDescription: "Plantes à arroser aujourd’hui",
        ),
        "it": Texts(
            openApp: "Apri l’app",
            galleryName: "GreenThumb: annaffiatura",
            galleryDescription: "Piante da annaffiare oggi",
        ),
        "tr": Texts(
            openApp: "Uygulamayı aç",
            galleryName: "GreenThumb: sulama",
            galleryDescription: "Bugün su isteyen bitkiler",
        ),
        "pl": Texts(
            openApp: "Otwórz aplikację",
            galleryName: "GreenThumb: podlewanie",
            galleryDescription: "Rośliny, które trzeba dziś podlać",
        ),
        "uk": Texts(
            openApp: "Відкрити застосунок",
            galleryName: "GreenThumb: полив",
            galleryDescription: "Рослини, які потрібно полити сьогодні",
        ),
        "id": Texts(
            openApp: "Buka aplikasi",
            galleryName: "GreenThumb: penyiraman",
            galleryDescription: "Tanaman yang perlu disiram hari ini",
        ),
        "ja": Texts(
            openApp: "アプリを開く",
            galleryName: "GreenThumb：水やり",
            galleryDescription: "今日水やりが必要な植物",
        ),
        "ko": Texts(
            openApp: "앱 열기",
            galleryName: "GreenThumb: 물 주기",
            galleryDescription: "오늘 물이 필요한 식물",
        ),
        "zh-hans": Texts(
            openApp: "打开应用",
            galleryName: "GreenThumb：浇水",
            galleryDescription: "今天需要浇水的植物",
        ),
        "hi": Texts(
            openApp: "ऐप खोलें",
            galleryName: "GreenThumb: पानी देना",
            galleryDescription: "जिन पौधों को आज पानी चाहिए",
        ),
    ]

    /// Canonical table key for a BCP-47 tag. Case and `_` do not matter; region and script fall back the
    /// same way as Kotlin `AppLanguage.fromWire` (`pt*` → pt-BR, `zh*` → zh-Hans, Android `in` → id).
    /// A language the app does not ship uses English.
    static func language(_ tag: String) -> String {
        let tag = tag.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "_", with: "-")
            .lowercased()
        guard !tag.isEmpty else { return "en" }
        if table[tag] != nil { return tag }
        let primary = tag.split(separator: "-", maxSplits: 1).first.map(String.init) ?? tag
        if primary == "in" { return "id" }
        if primary == "pt" { return "pt-br" }
        if primary == "zh" { return "zh-hans" }
        return table[primary] == nil ? "en" : primary
    }

    private static func texts(_ language: String) -> Texts {
        table[language] ?? table[Self.language(language)] ?? table["en"]!
    }

    static func openApp(_ language: String) -> String {
        texts(language).openApp
    }

    static func galleryName(_ language: String) -> String {
        texts(language).galleryName
    }

    static func galleryDescription(_ language: String) -> String {
        texts(language).galleryDescription
    }
}
