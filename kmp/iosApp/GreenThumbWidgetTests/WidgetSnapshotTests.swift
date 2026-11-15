import XCTest

/// VAL-WIDGET-017: the widget decodes schema v1 exactly as Kotlin writes it.
final class WidgetSnapshotTests: XCTestCase {
    private func fixtureData() throws -> Data {
        let url = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "snapshot-v1", withExtension: "json"))
        return try Data(contentsOf: url)
    }

    func testDecodesSchemaV1Fixture() throws {
        let data = try fixtureData()
        // Every schema v1 field name is in the fixture.
        let text = try XCTUnwrap(String(data: data, encoding: .utf8))
        for field in ["version", "generatedAt", "language", "days", "date", "state", "dueCount", "title", "message",
                      "rows", "plantId", "name", "dueText", "overdue"] {
            XCTAssertTrue(text.contains("\"\(field)\":"), field)
        }
        let snapshot = try XCTUnwrap(WidgetSnapshot.decode(data))
        XCTAssertEqual(snapshot.version, 1)
        XCTAssertEqual(snapshot.generatedAt, "2026-11-14T09:00:00Z")
        XCTAssertEqual(snapshot.language, "ru")
        XCTAssertEqual(snapshot.days.map(\.date), ["2026-11-14", "2026-11-15", "2026-11-16"])
        XCTAssertEqual(snapshot.days.map(\.state), [.rows, .empty, .signedOut])
        let day = snapshot.days[0]
        XCTAssertEqual(day.dueCount, 7)
        XCTAssertEqual(day.title, "Полить сегодня")
        XCTAssertEqual(day.message, "ещё 2")
        XCTAssertEqual(day.rows, [
            .init(plantId: "00000000-0000-4000-8000-000000000001", name: "Монстера", dueText: "Просрочено: 2 дн.", overdue: true),
            .init(plantId: "123", name: "Фикус", dueText: "Сегодня", overdue: false),
        ])
        XCTAssertEqual(snapshot.days[1].message, "Все растения политы")
        XCTAssertEqual(snapshot.days[2].rows, [])
    }

    func testOtherVersionsAndBrokenFilesAreUnreadable() throws {
        let text = try XCTUnwrap(String(data: try fixtureData(), encoding: .utf8))
        XCTAssertNil(WidgetSnapshot.decode(Data(text.replacingOccurrences(of: "\"version\":1", with: "\"version\":2").utf8)))
        XCTAssertNil(WidgetSnapshot.decode(Data(text.replacingOccurrences(of: "\"signedOut\"", with: "\"later\"").utf8)))
        XCTAssertNil(WidgetSnapshot.decode(Data(text.prefix(40).utf8)))
        XCTAssertNil(WidgetSnapshot.decode(Data()))
        XCTAssertNil(WidgetSnapshot.decode(Data("[]".utf8)))
    }

    func testLoadsFromTheGroupFolderOnly() throws {
        XCTAssertNil(WidgetSnapshot.load(fromDirectory: nil))
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }
        XCTAssertNil(WidgetSnapshot.load(fromDirectory: dir), "missing file")
        try Data("{".utf8).write(to: dir.appendingPathComponent("widget-snapshot.json"))
        XCTAssertNil(WidgetSnapshot.load(fromDirectory: dir), "unreadable file")
        try fixtureData().write(to: dir.appendingPathComponent("widget-snapshot.json"))
        XCTAssertEqual(WidgetSnapshot.load(fromDirectory: dir)?.days.count, 3)
    }

    func testPlantLinkUsesTheDebugScheme() {
        // The test bundle builds in Debug: the Debug app's scheme.
        XCTAssertEqual(WidgetLinks.plant("abc-1_2")?.absoluteString, "greenthumbdebug://plant/abc-1_2")
        XCTAssertEqual(WidgetLinks.plant("00000000-0000-4000-8000-000000000000")?.absoluteString,
                       "greenthumbdebug://plant/00000000-0000-4000-8000-000000000000")
        XCTAssertNil(WidgetLinks.plant(""))
        // Ids IosLaunchLinks would not open get no link: the row then opens the app.
        XCTAssertNil(WidgetLinks.plant("a b"))
        XCTAssertNil(WidgetLinks.plant("é"))
        XCTAssertNil(WidgetLinks.plant("a/b"))
        XCTAssertNil(WidgetLinks.plant(String(repeating: "a", count: 129)))
        XCTAssertNotNil(WidgetLinks.plant(String(repeating: "a", count: 128)))
        XCTAssertEqual(WidgetLinks.app.absoluteString, "greenthumbdebug://")
    }
}
