import Foundation

/// Snapshot fixtures in the shape Kotlin writes (`WidgetSnapshotFile.kt`) and the shared widget wording.
enum Fixtures {
    static let names = [
        "en": ["Monstera", "Ficus", "Calathea", "Pothos", "Begonia", "Orchid", "Fern"],
        "ru": ["Монстера", "Фикус", "Калатея", "Потос", "Бегония", "Орхидея", "Папоротник"],
    ]

    static func title(_ language: String) -> String { language == "ru" ? "Полить сегодня" : "Water today" }
    static func allWatered(_ language: String) -> String { language == "ru" ? "Все растения политы" : "All plants are watered" }
    static func noPlants(_ language: String) -> String { language == "ru" ? "Добавьте первое растение" : "Add your first plant" }
    static func signedOut(_ language: String) -> String { language == "ru" ? "Откройте приложение" : "Open the app" }

    static func overdue(_ days: Int, _ language: String) -> String {
        language == "ru" ? "Просрочено: \(days) дн." : "\(days) d overdue"
    }

    /// [count] due plants, most overdue first, at most 5 rows like Kotlin `WIDGET_MAX_ROWS`.
    static func rowsDay(date: String, language: String, count: Int) -> WidgetSnapshot.Day {
        let all = names[language]!
        let rows = (0..<min(count, 5)).map { i in
            WidgetSnapshot.Row(plantId: "p-\(i + 1)", name: all[i], dueText: overdue(count * 3 - i, language), overdue: true)
        }
        let more = count - rows.count
        let message = more > 0 ? (language == "ru" ? "ещё \(more)" : "+\(more) more") : ""
        return .init(date: date, state: .rows, dueCount: count, title: title(language), message: message, rows: rows)
    }

    static func emptyDay(date: String, message: String, language: String, state: WidgetSnapshot.State = .empty) -> WidgetSnapshot.Day {
        .init(date: date, state: state, dueCount: 0, title: title(language), message: message, rows: [])
    }

    /// 8 consecutive local dates starting at [first] (`YYYY-MM-DD`).
    static func dates(from first: String, count: Int = 8) -> [String] {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        let start = WidgetSchedule.startOfDay(first, timeZone: calendar.timeZone)!
        return (0..<count).map { WidgetSchedule.localDate(calendar.date(byAdding: .day, value: $0, to: start)!, timeZone: calendar.timeZone) }
    }

    static func snapshot(language: String = "en", days: [WidgetSnapshot.Day]) -> WidgetSnapshot {
        WidgetSnapshot(version: 1, generatedAt: "2026-11-14T09:00:00Z", language: language, days: days)
    }

    static func calendar(_ zone: String) -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: zone)!
        return calendar
    }

    static func date(_ ymd: String, _ hour: Int, _ minute: Int, _ second: Int = 0, in calendar: Calendar) -> Date {
        let p = ymd.split(separator: "-").map { Int($0)! }
        return calendar.date(from: DateComponents(year: p[0], month: p[1], day: p[2], hour: hour, minute: minute, second: second))!
    }
}
