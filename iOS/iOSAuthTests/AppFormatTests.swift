import XCTest
@testable import iOS

@MainActor
final class AppFormatTests: XCTestCase {
    func testDateTimeReadsISOAndSpaceSeparatedTimestamps() throws {
        let shanghai = try XCTUnwrap(TimeZone(identifier: "Asia/Shanghai"))
        let la = try XCTUnwrap(TimeZone(identifier: "America/Los_Angeles"))
        XCTAssertEqual(AppFormat.dateTime("2026-11-10T20:28:53+08:00", timeZone: shanghai), "2026年11月10日 20:28")
        XCTAssertEqual(AppFormat.dateTime("2026-11-10T20:28:53+08:00", timeZone: la), "2026年11月10日 04:28")
        XCTAssertEqual(AppFormat.dateTime("2026-11-10 20:28:53"), "2026年11月10日 20:28")
    }

    func testDateTimeReturnsEmptyForUnparseableInput() {
        XCTAssertEqual(AppFormat.dateTime("not-a-date"), "")
        XCTAssertEqual(AppFormat.dateTime(nil), "")
    }

    func testRelativeTimeReadsSpaceSeparatedAndISOTimestamps() throws {
        let shanghai = try XCTUnwrap(TimeZone(identifier: "Asia/Shanghai"))
        let now = try XCTUnwrap(AppFormat.parseDateTime("2026-11-10T22:28:53+08:00"))

        XCTAssertEqual(AppFormat.relativeTime("2026-11-10 20:28:53", now: now, timeZone: shanghai), "2小时前")
        XCTAssertEqual(
            AppFormat.relativeTime("2026-11-10T22:25:53+08:00", now: now),
            "3分钟前"
        )
    }

    func testRelativeTimeReturnsEmptyForUnparseableInput() {
        XCTAssertEqual(AppFormat.relativeTime("not-a-date"), "")
        XCTAssertEqual(AppFormat.relativeTime(""), "")
    }

    func testMonthKeyAndFormattingRespectTimeZoneParameterAcrossFourZones() throws {
        let la = try XCTUnwrap(TimeZone(identifier: "America/Los_Angeles"))
        let utc = try XCTUnwrap(TimeZone(secondsFromGMT: 0))
        let shanghai = try XCTUnwrap(TimeZone(identifier: "Asia/Shanghai"))
        let tokyo = try XCTUnwrap(TimeZone(identifier: "Asia/Tokyo"))

        // 2026-03-31 16:30:00Z = LA 09:30 (03-31) = UTC 16:30 (03-31) = Shanghai 00:30 (04-01) = Tokyo 01:30 (04-01)
        let boundary = "2026-03-31T16:30:00.123Z"
        XCTAssertEqual(AppFormat.monthKey(boundary, timeZone: la), "2026-03")
        XCTAssertEqual(AppFormat.monthKey(boundary, timeZone: utc), "2026-03")
        XCTAssertEqual(AppFormat.monthKey(boundary, timeZone: shanghai), "2026-04")
        XCTAssertEqual(AppFormat.monthKey(boundary, timeZone: tokyo), "2026-04")

        XCTAssertEqual(AppFormat.shortDateTime(boundary, timeZone: la), "2026-03-31 09:30")
        XCTAssertEqual(AppFormat.shortDateTime(boundary, timeZone: shanghai), "2026-04-01 00:30")
        XCTAssertEqual(AppFormat.shortDateTime(boundary, timeZone: tokyo), "2026-04-01 01:30")
    }

    func testDateOnlyLiteralDoesNotShiftCalendarDay() {
        XCTAssertEqual(AppFormat.dateOnlyLiteral("2026-08-01", separator: "."), "2026.08.01")
        XCTAssertEqual(AppFormat.dateOnlyLiteral("2026-8-1"), "2026-08-01")
    }

    func testDateFormatDefaultsToChineseDate() {
        XCTAssertEqual(AppFormat.date("2026-10-09T20:30:00+08:00"), "2026年10月09日")
        XCTAssertEqual(AppFormat.monthDay("2026-10-09T20:30:00+08:00"), "10月9日")
    }

    func testServerClockSyncCalibratesOffset() throws {
        ServerClock.reset()
        defer { ServerClock.reset() }
        let localNow = try XCTUnwrap(AppFormat.parseDateTime("2026-12-14T12:00:00Z"))
        ServerClock.sync(serverTime: "2026-12-14T12:00:15Z", localNow: localNow)
        let futureLocal = localNow.addingTimeInterval(5)
        XCTAssertEqual(AppFormat.formatISO8601(ServerClock.now(localNow: futureLocal), timeZone: TimeZone(secondsFromGMT: 0)!), "2026-12-14T12:00:20Z")
    }
}
