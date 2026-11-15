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

/// Timeline of the widget (architecture §7): one entry per snapshot day starting at its local midnight,
/// then an "open the app" entry at the midnight after the last day. WidgetKit may honour the reload late,
/// and without that entry the widget would keep showing the last day's plants.
enum WidgetSchedule {
    static func plan(snapshot: WidgetSnapshot?, now: Date, timeZone: TimeZone, deviceLanguage: String) -> WidgetPlan {
        let language = WidgetTexts.language(snapshot?.language ?? deviceLanguage)
        let neutral = WidgetPlan(entries: [.init(date: now, content: .openApp(language: language))], reloadAfter: nil)
        guard let snapshot else { return neutral }
        let calendar = isoCalendar(timeZone)
        var seen = Set<String>()
        let days: [(start: Date, day: WidgetSnapshot.Day)] = snapshot.days
            .compactMap { day in startOfDay(day.date, timeZone: timeZone).map { ($0, day) } }
            .sorted { $0.start < $1.start }
            .filter { seen.insert($0.day.date).inserted }
        // startOfDay again: a last day that begins in a DST gap starts at 01:00, and adding a day keeps 01:00.
        guard let first = days.first, let last = days.last,
              let next = calendar.date(byAdding: .day, value: 1, to: last.start) else { return neutral }
        let end = calendar.startOfDay(for: next)
        guard now < end else { return neutral }
        var entries = days.map { Entry(date: $0.start, content: .day($0.day, language: language)) }
        entries.append(.init(date: end, content: .openApp(language: language)))
        if now < first.start {
            entries.insert(.init(date: now, content: .openApp(language: language)), at: 0)
        }
        return WidgetPlan(entries: entries, reloadAfter: end)
    }

    /// What the widget shows at [date]: the snapshot day with that local date, otherwise "open the app".
    static func content(snapshot: WidgetSnapshot?, at date: Date, timeZone: TimeZone, deviceLanguage: String) -> WidgetContent {
        let language = WidgetTexts.language(snapshot?.language ?? deviceLanguage)
        let today = localDate(date, timeZone: timeZone)
        guard let day = snapshot?.days.first(where: { $0.date == today }) else { return .openApp(language: language) }
        return .day(day, language: language)
    }

    /// Local 00:00 of `YYYY-MM-DD` in [timeZone].
    static func startOfDay(_ date: String, timeZone: TimeZone) -> Date? {
        let calendar = isoCalendar(timeZone)
        let parts = date.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3 else { return nil }
        let components = DateComponents(year: parts[0], month: parts[1], day: parts[2])
        guard let noon = calendar.date(from: DateComponents(year: parts[0], month: parts[1], day: parts[2], hour: 12)),
              calendar.dateComponents([.year, .month, .day], from: noon) == components else { return nil }
        return calendar.startOfDay(for: noon)
    }

    /// `YYYY-MM-DD` of [date] in [timeZone].
    static func localDate(_ date: Date, timeZone: TimeZone) -> String {
        let c = isoCalendar(timeZone).dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", c.year ?? 0, c.month ?? 0, c.day ?? 0)
    }

    /// The snapshot's dates are ISO (Gregorian) dates. The user's calendar may be Buddhist, Japanese and so on,
    /// so only its time zone is taken from the device.
    private static func isoCalendar(_ timeZone: TimeZone) -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = timeZone
        return calendar
    }

    private typealias Entry = WidgetPlan.Entry
}
