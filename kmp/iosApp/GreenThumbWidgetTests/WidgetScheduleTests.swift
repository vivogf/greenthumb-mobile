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

    func testEightDaySnapshotGivesEightDayEntriesThenANeutralOneAtTheNextLocalMidnight() {
        // 2027-03-14 is the New York switch to summer time inside the snapshot; in the 2026-10-25 and
        // 2027-03-07 snapshots the switch back and forward is the last day, so the neutral entry follows a
        // 25-hour or 23-hour day; 2026-12-28 runs over the year end.
        for first in ["2026-11-14", "2027-03-10", "2026-12-28", "2026-10-25", "2027-03-07"] {
            let snapshot = eightDays(from: first)
            for zone in zones {
                let calendar = Fixtures.calendar(zone)
                let now = Fixtures.date(first, 10, 30, in: calendar)
                let plan = WidgetSchedule.plan(snapshot: snapshot, now: now, timeZone: calendar.timeZone, deviceLanguage: "en")
                XCTAssertEqual(plan.entries.count, 9, "\(first) \(zone)")
                let next = Fixtures.dates(from: first, count: 9)[8]
                for (i, entry) in plan.entries.enumerated() {
                    let date = i < 8 ? snapshot.days[i].date : next
                    XCTAssertEqual(entry.date, Fixtures.date(date, 0, 0, in: calendar), "\(zone) entry \(i)")
                    let c = calendar.dateComponents([.hour, .minute, .second], from: entry.date)
                    XCTAssertEqual([c.hour, c.minute, c.second], [0, 0, 0], "\(zone) entry \(i)")
                    XCTAssertEqual(WidgetSchedule.localDate(entry.date, timeZone: calendar.timeZone), date)
                    XCTAssertEqual(entry.content, i < 8 ? .day(snapshot.days[i], language: "en") : .openApp(language: "en"),
                                   "\(first) \(zone) entry \(i)")
                }
                let reload = try! XCTUnwrap(plan.reloadAfter)
                XCTAssertGreaterThanOrEqual(reload, plan.entries[7].date)
                XCTAssertEqual(reload, Fixtures.date(next, 0, 0, in: calendar))
            }
        }
    }

    func testOneDaySnapshotGivesTheDayAndThenTheNeutralEntry() {
        for zone in zones {
            let calendar = Fixtures.calendar(zone)
            let day = Fixtures.rowsDay(date: "2026-12-31", language: "ru", count: 2)
            let snapshot = Fixtures.snapshot(language: "ru", days: [day])
            let now = Fixtures.date("2026-12-31", 18, 0, in: calendar)
            let plan = WidgetSchedule.plan(snapshot: snapshot, now: now, timeZone: calendar.timeZone, deviceLanguage: "en")
            XCTAssertEqual(plan, WidgetPlan(entries: [
                .init(date: Fixtures.date("2026-12-31", 0, 0, in: calendar), content: .day(day, language: "ru")),
                .init(date: Fixtures.date("2027-01-01", 0, 0, in: calendar), content: .openApp(language: "ru")),
            ], reloadAfter: Fixtures.date("2027-01-01", 0, 0, in: calendar)), zone)
        }
    }

    /// In Santiago 2026-09-06 has no 00:00 (the day starts at 01:00), so adding a day to its start
    /// keeps 01:00; the neutral entry must still come at 00:00 of 2026-09-07.
    func testNeutralEntryComesAtMidnightAfterALastDayThatStartsInADstGap() {
        let calendar = Fixtures.calendar("America/Santiago")
        let snapshot = Fixtures.snapshot(days: ["2026-09-05", "2026-09-06"].map { Fixtures.rowsDay(date: $0, language: "en", count: 1) })
        let plan = WidgetSchedule.plan(snapshot: snapshot, now: Fixtures.date("2026-09-05", 10, 0, in: calendar),
                                       timeZone: calendar.timeZone, deviceLanguage: "en")
        let next = Fixtures.date("2026-09-07", 0, 0, in: calendar)
        XCTAssertEqual(calendar.dateComponents([.hour, .minute], from: next), DateComponents(hour: 0, minute: 0))
        XCTAssertEqual(plan.entries.count, 3)
        XCTAssertEqual(plan.entries[2], .init(date: next, content: .openApp(language: "en")))
        XCTAssertEqual(plan.reloadAfter, next)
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
            XCTAssertEqual(WidgetSchedule.content(snapshot: snapshot, at: before, timeZone: calendar.timeZone, deviceLanguage: "en"),
                           .day(today, language: "en"), zone)
            XCTAssertEqual(WidgetSchedule.content(snapshot: snapshot, at: after, timeZone: calendar.timeZone, deviceLanguage: "en"),
                           .day(tomorrow, language: "en"), zone)
            XCTAssertFalse(today.rows.contains { $0.name == "Calathea" })
            XCTAssertTrue(tomorrow.rows.contains { $0.name == "Calathea" })
            // The timeline WidgetKit gets says the same: the newest entry not after the moment.
            let plan = WidgetSchedule.plan(snapshot: snapshot, now: Fixtures.date(dates[0], 8, 0, in: calendar),
                                           timeZone: calendar.timeZone, deviceLanguage: "en")
            XCTAssertEqual(plan.entries.last { $0.date <= before }?.content, .day(today, language: "en"), zone)
            XCTAssertEqual(plan.entries.last { $0.date <= after }?.content, .day(tomorrow, language: "en"), zone)
        }
    }

    func testPastTheSnapshotShowsOpenTheApp() {
        let snapshot = eightDays(from: "2026-11-14")
        let calendar = Fixtures.calendar("Europe/Moscow")
        let end = Fixtures.date("2026-11-22", 0, 0, in: calendar)
        for now in [end, end.addingTimeInterval(1), end.addingTimeInterval(86_400 * 30)] {
            let plan = WidgetSchedule.plan(snapshot: snapshot, now: now, timeZone: calendar.timeZone, deviceLanguage: "ru")
            XCTAssertEqual(plan, WidgetPlan(entries: [.init(date: now, content: .openApp(language: "en"))], reloadAfter: nil))
            XCTAssertEqual(WidgetSchedule.content(snapshot: snapshot, at: now, timeZone: calendar.timeZone, deviceLanguage: "ru"),
                           .openApp(language: "en"), "snapshot language wins over the device")
        }
        // The last second of the snapshot still shows its last day.
        XCTAssertEqual(WidgetSchedule.content(snapshot: snapshot, at: end.addingTimeInterval(-1), timeZone: calendar.timeZone,
                                              deviceLanguage: "en"), .day(snapshot.days[7], language: "en"))
    }

    func testWithoutASnapshotShowsOpenTheAppInTheDeviceLanguage() {
        let calendar = Fixtures.calendar("Europe/Moscow")
        let now = Fixtures.date("2026-11-14", 12, 0, in: calendar)
        XCTAssertEqual(WidgetSchedule.plan(snapshot: nil, now: now, timeZone: calendar.timeZone, deviceLanguage: "ru-RU"),
                       WidgetPlan(entries: [.init(date: now, content: .openApp(language: "ru"))], reloadAfter: nil))
        XCTAssertEqual(WidgetSchedule.content(snapshot: nil, at: now, timeZone: calendar.timeZone, deviceLanguage: "de"),
                       .openApp(language: "de"))
        XCTAssertEqual(WidgetSchedule.content(snapshot: nil, at: now, timeZone: calendar.timeZone, deviceLanguage: "zh-Hans-CN"),
                       .openApp(language: "zh-hans"))
        // An unreadable file decodes to nil and takes the same path.
        XCTAssertNil(WidgetSnapshot.decode(Data("not json".utf8)))
        XCTAssertEqual(WidgetSchedule.content(snapshot: WidgetSnapshot.decode(Data("not json".utf8)), at: now,
                                              timeZone: calendar.timeZone, deviceLanguage: "en"), .openApp(language: "en"))
    }

    func testBeforeTheSnapshotShowsOpenTheAppUntilItsFirstDay() {
        let snapshot = eightDays(from: "2026-11-14")
        let calendar = Fixtures.calendar("UTC")
        let now = Fixtures.date("2026-11-13", 22, 0, in: calendar)
        let plan = WidgetSchedule.plan(snapshot: snapshot, now: now, timeZone: calendar.timeZone, deviceLanguage: "en")
        XCTAssertEqual(plan.entries.count, 10)
        XCTAssertEqual(plan.entries[0], .init(date: now, content: .openApp(language: "en")))
        XCTAssertEqual(plan.entries[1].date, Fixtures.date("2026-11-14", 0, 0, in: calendar))
        XCTAssertEqual(plan.entries[9], .init(date: Fixtures.date("2026-11-22", 0, 0, in: calendar), content: .openApp(language: "en")))
    }

    func testInvalidDatesAreSkipped() {
        let calendar = Fixtures.calendar("UTC")
        XCTAssertNil(WidgetSchedule.startOfDay("2026-02-30", timeZone: calendar.timeZone))
        XCTAssertNil(WidgetSchedule.startOfDay("2026-11", timeZone: calendar.timeZone))
        XCTAssertNil(WidgetSchedule.startOfDay("", timeZone: calendar.timeZone))
        XCTAssertEqual(WidgetSchedule.startOfDay("2026-11-14", timeZone: calendar.timeZone), Fixtures.date("2026-11-14", 0, 0, in: calendar))
    }

    /// The schedule takes only the time zone, so a Buddhist or Japanese device calendar cannot turn
    /// 2026-11-16 into Buddhist year 2026 (= 1483). Bangkok is where the Buddhist calendar is the default.
    func testDatesAreReadAsIsoDatesWhateverTheDeviceCalendar() {
        let snapshot = eightDays(from: "2026-11-16")
        let gregorian = Fixtures.calendar("Asia/Bangkok")
        let now = Fixtures.date("2026-11-16", 10, 0, in: gregorian)
        let plan = WidgetSchedule.plan(snapshot: snapshot, now: now, timeZone: gregorian.timeZone, deviceLanguage: "en")
        XCTAssertEqual(plan.entries.count, 9)
        XCTAssertEqual(plan.entries[0].date, Fixtures.date("2026-11-16", 0, 0, in: gregorian))
        XCTAssertEqual(WidgetSchedule.content(snapshot: snapshot, at: now, timeZone: gregorian.timeZone, deviceLanguage: "en"),
                       .day(snapshot.days[0], language: "en"))
        // The Buddhist reading of the same day, which the old calendar-based API produced.
        var buddhist = Calendar(identifier: .buddhist)
        buddhist.timeZone = gregorian.timeZone
        XCTAssertNotEqual(buddhist.component(.year, from: now), 2026)
    }

    func testDaysOutOfOrderOrRepeatedKeepOneEntryPerDateInOrder() {
        let ordered = eightDays(from: "2026-11-16")
        let shuffled = Fixtures.snapshot(days: ordered.days.reversed() + [ordered.days[3]])
        let calendar = Fixtures.calendar("UTC")
        let now = Fixtures.date("2026-11-16", 10, 0, in: calendar)
        XCTAssertEqual(WidgetSchedule.plan(snapshot: shuffled, now: now, timeZone: calendar.timeZone, deviceLanguage: "en"),
                       WidgetSchedule.plan(snapshot: ordered, now: now, timeZone: calendar.timeZone, deviceLanguage: "en"))
    }
}
