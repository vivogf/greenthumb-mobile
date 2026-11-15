import XCTest

/// VAL-WIDGET-018..020: one entry per snapshot day at local midnight, the midnight switch, and the
/// neutral state past the snapshot or without one.
final class WidgetScheduleTests: XCTestCase {
    private let zones = ["Europe/Moscow", "America/New_York", "Asia/Kolkata", "Pacific/Kiritimati", "UTC"]

    private func eightDays(from first: String) -> WidgetSnapshot {
        Fixtures.snapshot(days: Fixtures.dates(from: first).enumerated().map { i, date in
            Fixtures.rowsDay(date: date, language: "en", count: i + 1)
        })
    }

    func testEightDaySnapshotGivesEightEntriesAtLocalMidnight() {
        // 2027-03-14 is the New York switch to summer time inside the snapshot.
        for first in ["2026-11-14", "2027-03-10", "2026-12-28"] {
            let snapshot = eightDays(from: first)
            for zone in zones {
                let calendar = Fixtures.calendar(zone)
                let now = Fixtures.date(first, 10, 30, in: calendar)
                let plan = WidgetSchedule.plan(snapshot: snapshot, now: now, calendar: calendar, deviceLanguage: "en")
                XCTAssertEqual(plan.entries.count, 8, "\(first) \(zone)")
                for (i, entry) in plan.entries.enumerated() {
                    let day = snapshot.days[i]
                    XCTAssertEqual(entry.date, Fixtures.date(day.date, 0, 0, in: calendar), "\(zone) entry \(i)")
                    let c = calendar.dateComponents([.hour, .minute, .second], from: entry.date)
                    XCTAssertEqual([c.hour, c.minute, c.second], [0, 0, 0], "\(zone) entry \(i)")
                    XCTAssertEqual(WidgetSchedule.localDate(entry.date, calendar: calendar), day.date)
                    XCTAssertEqual(entry.content, .day(day, language: "en"))
                }
                let reload = try! XCTUnwrap(plan.reloadAfter)
                XCTAssertGreaterThanOrEqual(reload, plan.entries.last!.date)
                XCTAssertEqual(reload, Fixtures.date(Fixtures.dates(from: first, count: 9)[8], 0, 0, in: calendar))
            }
        }
    }

    func testMidnightSwitchesToTheNextDay() {
        let dates = Fixtures.dates(from: "2026-11-14")
        let today = Fixtures.rowsDay(date: dates[0], language: "en", count: 1)
        // Calathea is due only from the next day.
        let tomorrow = Fixtures.rowsDay(date: dates[1], language: "en", count: 3)
        let snapshot = Fixtures.snapshot(days: [today, tomorrow] + dates.dropFirst(2).map {
            Fixtures.rowsDay(date: $0, language: "en", count: 3)
        })
        for zone in zones {
            let calendar = Fixtures.calendar(zone)
            let before = Fixtures.date(dates[0], 23, 59, in: calendar)
            let after = Fixtures.date(dates[1], 0, 0, 1, in: calendar)
            XCTAssertEqual(WidgetSchedule.content(snapshot: snapshot, at: before, calendar: calendar, deviceLanguage: "en"),
                           .day(today, language: "en"), zone)
            XCTAssertEqual(WidgetSchedule.content(snapshot: snapshot, at: after, calendar: calendar, deviceLanguage: "en"),
                           .day(tomorrow, language: "en"), zone)
            XCTAssertFalse(today.rows.contains { $0.name == "Calathea" })
            XCTAssertTrue(tomorrow.rows.contains { $0.name == "Calathea" })
            // The timeline WidgetKit gets says the same: the newest entry not after the moment.
            let plan = WidgetSchedule.plan(snapshot: snapshot, now: Fixtures.date(dates[0], 8, 0, in: calendar),
                                           calendar: calendar, deviceLanguage: "en")
            XCTAssertEqual(plan.entries.last { $0.date <= before }?.content, .day(today, language: "en"), zone)
            XCTAssertEqual(plan.entries.last { $0.date <= after }?.content, .day(tomorrow, language: "en"), zone)
        }
    }

    func testPastTheSnapshotShowsOpenTheApp() {
        let snapshot = eightDays(from: "2026-11-14")
        let calendar = Fixtures.calendar("Europe/Moscow")
        let end = Fixtures.date("2026-11-22", 0, 0, in: calendar)
        for now in [end, end.addingTimeInterval(1), end.addingTimeInterval(86_400 * 30)] {
            let plan = WidgetSchedule.plan(snapshot: snapshot, now: now, calendar: calendar, deviceLanguage: "ru")
            XCTAssertEqual(plan, WidgetPlan(entries: [.init(date: now, content: .openApp(language: "en"))], reloadAfter: nil))
            XCTAssertEqual(WidgetSchedule.content(snapshot: snapshot, at: now, calendar: calendar, deviceLanguage: "ru"),
                           .openApp(language: "en"), "snapshot language wins over the device")
        }
        // The last second of the snapshot still shows its last day.
        XCTAssertEqual(WidgetSchedule.content(snapshot: snapshot, at: end.addingTimeInterval(-1), calendar: calendar,
                                              deviceLanguage: "en"), .day(snapshot.days[7], language: "en"))
    }

    func testWithoutASnapshotShowsOpenTheAppInTheDeviceLanguage() {
        let calendar = Fixtures.calendar("Europe/Moscow")
        let now = Fixtures.date("2026-11-14", 12, 0, in: calendar)
        XCTAssertEqual(WidgetSchedule.plan(snapshot: nil, now: now, calendar: calendar, deviceLanguage: "ru-RU"),
                       WidgetPlan(entries: [.init(date: now, content: .openApp(language: "ru"))], reloadAfter: nil))
        XCTAssertEqual(WidgetSchedule.content(snapshot: nil, at: now, calendar: calendar, deviceLanguage: "de"),
                       .openApp(language: "en"))
        // An unreadable file decodes to nil and takes the same path.
        XCTAssertNil(WidgetSnapshot.decode(Data("not json".utf8)))
        XCTAssertEqual(WidgetSchedule.content(snapshot: WidgetSnapshot.decode(Data("not json".utf8)), at: now,
                                              calendar: calendar, deviceLanguage: "en"), .openApp(language: "en"))
    }

    func testBeforeTheSnapshotShowsOpenTheAppUntilItsFirstDay() {
        let snapshot = eightDays(from: "2026-11-14")
        let calendar = Fixtures.calendar("UTC")
        let now = Fixtures.date("2026-11-13", 22, 0, in: calendar)
        let plan = WidgetSchedule.plan(snapshot: snapshot, now: now, calendar: calendar, deviceLanguage: "en")
        XCTAssertEqual(plan.entries.count, 9)
        XCTAssertEqual(plan.entries[0], .init(date: now, content: .openApp(language: "en")))
        XCTAssertEqual(plan.entries[1].date, Fixtures.date("2026-11-14", 0, 0, in: calendar))
    }

    func testInvalidDatesAreSkipped() {
        let calendar = Fixtures.calendar("UTC")
        XCTAssertNil(WidgetSchedule.startOfDay("2026-02-30", calendar: calendar))
        XCTAssertNil(WidgetSchedule.startOfDay("2026-11", calendar: calendar))
        XCTAssertNil(WidgetSchedule.startOfDay("", calendar: calendar))
        XCTAssertEqual(WidgetSchedule.startOfDay("2026-11-14", calendar: calendar), Fixtures.date("2026-11-14", 0, 0, in: calendar))
    }
}
