import Foundation

/// `widget-snapshot.json`, schema v1, written by the Kotlin `WidgetSnapshotWriter` into the App Group
/// (architecture §7, §11). The field names are the contract with Kotlin. The widget only displays the
/// file: every watering decision is made in Kotlin.
struct WidgetSnapshot: Codable, Equatable {
    static let supportedVersion = 1
    static let fileName = "widget-snapshot.json"

    let version: Int
    let generatedAt: String
    let language: String
    let days: [Day]

    struct Day: Codable, Equatable {
        /// Local date `YYYY-MM-DD`; the widget shows this day from its local midnight.
        let date: String
        let state: State
        /// Plants due that day; can exceed the rows.
        let dueCount: Int
        let title: String
        /// The empty or signed-out text; for `rows` the "+N more" line or "".
        let message: String
        let rows: [Row]
    }

    enum State: String, Codable {
        case rows
        case empty
        case signedOut
    }

    struct Row: Codable, Equatable {
        let plantId: String
        let name: String
        let dueText: String
        let overdue: Bool
    }

    /// nil when the data is not a schema v1 snapshot; the widget then shows "open the app".
    static func decode(_ data: Data) -> WidgetSnapshot? {
        guard let snapshot = try? JSONDecoder().decode(WidgetSnapshot.self, from: data),
              snapshot.version == supportedVersion else { return nil }
        return snapshot
    }

    /// The snapshot in the App Group folder [directory]; nil without a folder, a file or a readable file.
    static func load(fromDirectory directory: URL?) -> WidgetSnapshot? {
        guard let url = directory?.appendingPathComponent(fileName),
              let data = try? Data(contentsOf: url) else { return nil }
        return decode(data)
    }
}
