import XCTest

/// The widget's own fallback and gallery texts cover every language the app ships, with the same
/// tolerant BCP-47 mapping as Kotlin `AppLanguage.fromWire`.
final class WidgetTextsTests: XCTestCase {
    func testEveryShippedLanguageHasItsOwnFallbackAndGalleryTexts() {
        let cases: [(language: String, openApp: String, galleryName: String, galleryDescription: String)] = [
            ("en", "Open the app", "GreenThumb: watering", "Plants that need water today"),
            ("ru", "Откройте приложение", "GreenThumb: полив", "Растения, которые пора полить"),
            ("es", "Abre la app", "GreenThumb: riego", "Plantas que hay que regar hoy"),
            ("pt-br", "Abra o app", "GreenThumb: rega", "Plantas que precisam de rega hoje"),
            ("de", "App öffnen", "GreenThumb: Gießen", "Pflanzen, die heute Wasser brauchen"),
            ("fr", "Ouvrez l’application", "GreenThumb : arrosage", "Plantes à arroser aujourd’hui"),
            ("it", "Apri l’app", "GreenThumb: annaffiatura", "Piante da annaffiare oggi"),
            ("tr", "Uygulamayı aç", "GreenThumb: sulama", "Bugün su isteyen bitkiler"),
            ("pl", "Otwórz aplikację", "GreenThumb: podlewanie", "Rośliny, które trzeba dziś podlać"),
            ("uk", "Відкрити застосунок", "GreenThumb: полив", "Рослини, які потрібно полити сьогодні"),
            ("id", "Buka aplikasi", "GreenThumb: penyiraman", "Tanaman yang perlu disiram hari ini"),
            ("ja", "アプリを開く", "GreenThumb：水やり", "今日水やりが必要な植物"),
            ("ko", "앱 열기", "GreenThumb: 물 주기", "오늘 물이 필요한 식물"),
            ("zh-hans", "打开应用", "GreenThumb：浇水", "今天需要浇水的植物"),
            ("hi", "ऐप खोलें", "GreenThumb: पानी देना", "जिन पौधों को आज पानी चाहिए"),
        ]
        XCTAssertEqual(cases.count, 15)
        for row in cases {
            XCTAssertEqual(WidgetTexts.openApp(row.language), row.openApp, row.language)
            XCTAssertEqual(WidgetTexts.galleryName(row.language), row.galleryName, row.language)
            XCTAssertEqual(WidgetTexts.galleryDescription(row.language), row.galleryDescription, row.language)
        }
    }

    func testBcp47NormalizationMatchesTheShippedLanguageMapping() {
        let cases: [(tag: String, language: String)] = [
            ("EN_us", "en"),
            ("ru-RU", "ru"),
            ("es-419", "es"),
            ("pt", "pt-br"),
            ("pt-PT", "pt-br"),
            ("de-DE", "de"),
            ("fr-CA", "fr"),
            ("it_IT", "it"),
            ("tr-TR", "tr"),
            ("pl-PL", "pl"),
            ("uk-UA", "uk"),
            ("in", "id"),
            ("in-ID", "id"),
            ("id-ID", "id"),
            ("ja-JP", "ja"),
            ("ko_KR", "ko"),
            ("zh", "zh-hans"),
            ("zh-Hans-CN", "zh-hans"),
            ("zh-Hant-TW", "zh-hans"),
            ("hi-IN", "hi"),
        ]
        for row in cases {
            XCTAssertEqual(WidgetTexts.language(row.tag), row.language, row.tag)
        }
        XCTAssertEqual(WidgetTexts.openApp("zh-Hans-CN"), "打开应用")
        XCTAssertEqual(WidgetTexts.openApp("hi_IN"), "ऐप खोलें")
    }

    func testUnsupportedAndEmptyTagsFallBackToEnglish() {
        for tag in ["", "ar", "nl-NL", "not-a-language"] {
            XCTAssertEqual(WidgetTexts.language(tag), "en", tag)
            XCTAssertEqual(WidgetTexts.openApp(tag), "Open the app", tag)
        }
    }
}
