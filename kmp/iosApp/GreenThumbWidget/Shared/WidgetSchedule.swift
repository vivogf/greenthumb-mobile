import Foundation

/// What one timeline entry shows.
enum WidgetContent: Equatable {
    case day(WidgetSnapshot.Day, language: String)
    /// No snapshot, an unreadable one, or a date it does not cover.
    case openApp(language: String)
}

struct WidgetPlan: Equatable {
    struct Entry: Equatable {
        let date: Date
        let content: WidgetContent
    }

    let entries: [Entry]
    /// When WidgetKit should ask for a new timeline; nil = only when the app reloads the widget.
    let reloadAfter: Date?
}

/// Timeline of the widget (architecture §7): one entry per snapshot day starting at its local midnight;
/// from the midnight after the last day the widget shows "open the app".
enum WidgetSchedule {
    static func plan(snapshot: WidgetSnapshot?, now: Date, calendar: Calendar, deviceLanguage: String) -> WidgetPlan {
        let language = WidgetTexts.language(snapshot?.language ?? deviceLanguage)
        let neutral = WidgetPlan(entries: [.init(date: now, content: .openApp(language: language))], reloadAfter: nil)
        guard let snapshot else { return neutral }
        let days: [(start: Date, day: WidgetSnapshot.Day)] = snapshot.days.compactMap { day in
            startOfDay(day.date, calendar: calendar).map { ($0, day) }
        }
        guard let first = days.first, let last = days.last,
              let end = calendar.date(byAdding: .day, value: 1, to: last.start),
              now < end else { return neutral }
        var entries = days.map { Entry(date: $0.start, content: .day($0.day, language: language)) }
        if now < first.start {
            entries.insert(.init(date: now, content: .openApp(language: language)), at: 0)
        }
        return WidgetPlan(entries: entries, reloadAfter: end)
    }

    /// What the widget shows at [date]: the snapshot day with that local date, otherwise "open the app".
    static func content(snapshot: WidgetSnapshot?, at date: Date, calendar: Calendar, deviceLanguage: String) -> WidgetContent {
        let language = WidgetTexts.language(snapshot?.language ?? deviceLanguage)
        let today = localDate(date, calendar: calendar)
        guard let day = snapshot?.days.first(where: { $0.date == today }) else { return .openApp(language: language) }
        return .day(day, language: language)
    }

    /// Local 00:00 of `YYYY-MM-DD` in the calendar's time zone.
    static func startOfDay(_ date: String, calendar: Calendar) -> Date? {
        let parts = date.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3 else { return nil }
        let components = DateComponents(year: parts[0], month: parts[1], day: parts[2])
        guard let noon = calendar.date(from: DateComponents(year: parts[0], month: parts[1], day: parts[2], hour: 12)),
              calendar.dateComponents([.year, .month, .day], from: noon) == components else { return nil }
        return calendar.startOfDay(for: noon)
    }

    static func localDate(_ date: Date, calendar: Calendar) -> String {
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", c.year ?? 0, c.month ?? 0, c.day ?? 0)
    }

    private typealias Entry = WidgetPlan.Entry
}
