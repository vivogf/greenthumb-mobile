import SwiftUI
import Vision
import XCTest

/// VAL-WIDGET-020/021: ImageRenderer renders of every state for both sizes, in ru and en, light and dark.
/// The renders use the same view and background as the widget; text is read back with Vision.
@MainActor
final class WidgetRenderTests: XCTestCase {
    private enum State: String, CaseIterable {
        case rows, emptyNoPlants, emptyAllWatered, signedOut, pastSnapshot
    }

    private static let sizes: [(WidgetSize, String, CGSize)] = [
        (.small, "small", CGSize(width: 170, height: 170)),
        (.medium, "medium", CGSize(width: 364, height: 170)),
    ]

    private func content(_ state: State, _ language: String) -> WidgetContent {
        let date = "2026-11-14"
        switch state {
        case .rows: return .day(Fixtures.rowsDay(date: date, language: language, count: 7), language: language)
        case .emptyNoPlants: return .day(Fixtures.emptyDay(date: date, message: Fixtures.noPlants(language), language: language), language: language)
        case .emptyAllWatered: return .day(Fixtures.emptyDay(date: date, message: Fixtures.allWatered(language), language: language), language: language)
        case .signedOut:
            return .day(Fixtures.emptyDay(date: date, message: Fixtures.signedOut(language), language: language, state: .signedOut),
                        language: language)
        case .pastSnapshot:
            // The last timeline entry, which WidgetKit shows from the midnight after the last snapshot day.
            let snapshot = Fixtures.snapshot(language: language, days: Fixtures.dates(from: date).map {
                Fixtures.rowsDay(date: $0, language: language, count: 7)
            })
            let calendar = Fixtures.calendar("Europe/Moscow")
            let plan = WidgetSchedule.plan(snapshot: snapshot, now: Fixtures.date(date, 10, 0, in: calendar),
                                           timeZone: calendar.timeZone, deviceLanguage: "en")
            return plan.entries.last!.content
        }
    }

    private func render(_ content: WidgetContent, _ size: WidgetSize, _ frame: CGSize, _ scheme: ColorScheme) throws -> CGImage {
        let view = GreenThumbWidgetView(content: content, size: size)
            .padding(16)
            .frame(width: frame.width, height: frame.height)
            .background(WidgetBackgroundView())
            .environment(\.colorScheme, scheme)
        let renderer = ImageRenderer(content: view)
        renderer.scale = 3
        return try XCTUnwrap(renderer.cgImage)
    }

    func testEveryStateRendersForBothSizesLanguagesAndAppearances() throws {
        var count = 0
        for state in State.allCases {
            for language in ["en", "ru"] {
                let content = content(state, language)
                for (size, sizeName, frame) in Self.sizes {
                    var backgrounds: [ColorScheme: Double] = [:]
                    for scheme in [ColorScheme.light, .dark] {
                        let name = "\(state.rawValue)-\(sizeName)-\(language)-\(scheme == .dark ? "dark" : "light")"
                        let image = try render(content, size, frame, scheme)
                        XCTAssertEqual(image.width, Int(frame.width * 3), name)
                        let pixels = Pixels(image)
                        let background = pixels.luminance(x: 8, y: 8)
                        backgrounds[scheme] = background
                        XCTAssertGreaterThan(pixels.countDiffering(from: 8, 8), 500, "\(name): render is empty")
                        let text = try recognize(image, language)
                        check(state, size, language, text, name)
                        attach(image, name)
                        count += 1
                    }
                    XCTAssertGreaterThan(backgrounds[.light]!, 0.75, "\(state) \(sizeName) \(language) light background")
                    XCTAssertLessThan(backgrounds[.dark]!, 0.25, "\(state) \(sizeName) \(language) dark background")
                }
            }
        }
        XCTAssertEqual(count, 5 * 2 * 2 * 2)
    }

    private func check(_ state: State, _ size: WidgetSize, _ language: String, _ text: String, _ name: String) {
        let names = Fixtures.names[language]!
        let shown = names.filter { contains(text, $0) }
        switch state {
        case .rows:
            XCTAssertTrue(contains(text, Fixtures.title(language)), "\(name): title in \(text)")
            if size == .small {
                XCTAssertTrue(text.contains("7"), "\(name): dueCount 7 in \(text)")
                XCTAssertEqual(shown, [names[0]], "\(name): only the most urgent plant in \(text)")
            } else {
                XCTAssertEqual(shown, Array(names.prefix(5)), "\(name): 5 of 7 rows in \(text)")
            }
        case .emptyNoPlants:
            XCTAssertTrue(contains(text, Fixtures.noPlants(language)), "\(name): \(text)")
            XCTAssertEqual(shown, [], name)
        case .emptyAllWatered:
            XCTAssertTrue(contains(text, Fixtures.allWatered(language)), "\(name): \(text)")
            XCTAssertEqual(shown, [], name)
        case .signedOut, .pastSnapshot:
            XCTAssertTrue(contains(text, Fixtures.signedOut(language)), "\(name): open-the-app text in \(text)")
            XCTAssertTrue(contains(text, "GreenThumb"), "\(name): app name as the title in \(text)")
            XCTAssertFalse(contains(text, Fixtures.title(language)), "\(name): no watering title without an account in \(text)")
            XCTAssertEqual(shown, [], "\(name): no plant row")
        }
    }

    /// Case and space insensitive; Vision may split or join words.
    private func contains(_ text: String, _ phrase: String) -> Bool {
        let squash = { (s: String) in s.lowercased().filter { !$0.isWhitespace } }
        return squash(text).contains(squash(phrase))
    }

    private func recognize(_ image: CGImage, _ language: String) throws -> String {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.usesLanguageCorrection = false
        request.recognitionLanguages = language == "ru" ? ["ru-RU", "en-US"] : ["en-US"]
        try VNImageRequestHandler(cgImage: image).perform([request])
        return (request.results ?? []).compactMap { $0.topCandidates(1).first?.string }.joined(separator: "\n")
    }

    private func attach(_ image: CGImage, _ name: String) {
        let attachment = XCTAttachment(image: UIImage(cgImage: image))
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}

/// RGBA8 copy of a render.
private struct Pixels {
    let width: Int
    let height: Int
    private var data: [UInt8]

    init(_ image: CGImage) {
        width = image.width
        height = image.height
        data = [UInt8](repeating: 0, count: width * height * 4)
        let context = CGContext(data: &data, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
                                space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        context.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
    }

    private func rgb(_ x: Int, _ y: Int) -> (Double, Double, Double) {
        let i = (y * width + x) * 4
        return (Double(data[i]) / 255, Double(data[i + 1]) / 255, Double(data[i + 2]) / 255)
    }

    /// Relative luminance (sRGB) like kmp/maestro/ios/pixel.sh.
    func luminance(x: Int, y: Int) -> Double {
        func linear(_ c: Double) -> Double { c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4) }
        let (r, g, b) = rgb(x, y)
        return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)
    }

    func countDiffering(from x: Int, _ y: Int) -> Int {
        let base = rgb(x, y)
        var n = 0
        for py in 0..<height {
            for px in 0..<width {
                let c = rgb(px, py)
                if abs(c.0 - base.0) + abs(c.1 - base.1) + abs(c.2 - base.2) > 0.15 { n += 1 }
            }
        }
        return n
    }
}
