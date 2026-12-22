import XCTest
@testable import iOS

/// 迁移自 `uniapp/tests/challenge-time.test.mjs`、`challenge-view.test.mjs`、`challenge-entry.test.mjs`。
@MainActor
final class ChallengeRulesTests: XCTestCase {
    // MARK: - 时间

    private func tzIso(_ y: Int, _ m: Int, _ d: Int, _ h: Int, _ min: Int = 0, tz: TimeZone) -> String {
        let cal = AppFormat.calendar(in: tz)
        let date = cal.date(from: DateComponents(year: y, month: m, day: d, hour: h, minute: min, second: 0))!
        return AppFormat.formatISO8601(date, timeZone: tz)
    }

    func testComputeScheduledDateShiftsByDayOffsetAcrossTimeZones() throws {
        let la = try XCTUnwrap(TimeZone(identifier: "America/Los_Angeles"))
        let base = tzIso(2026, 8, 25, 15, 20, tz: la)
        XCTAssertEqual(ChallengeRules.computeScheduledDate(serverTime: base, dayOffset: 0, timeZone: la), "2026-08-25")
        XCTAssertEqual(ChallengeRules.computeScheduledDate(serverTime: base, dayOffset: 1, timeZone: la), "2026-08-26")
        XCTAssertEqual(ChallengeRules.computeScheduledDate(serverTime: tzIso(2026, 8, 31, 23, 0, tz: la), dayOffset: 2, timeZone: la), "2026-09-02")
    }

    func testAvailableStartHoursEnforces72hWindowAcrossTimeZones() throws {
        let tokyo = try XCTUnwrap(TimeZone(identifier: "Asia/Tokyo"))
        let base = tzIso(2026, 8, 25, 15, 20, tz: tokyo)
        XCTAssertEqual(ChallengeRules.availableStartHours(serverTime: base, dayOffset: 0, timeZone: tokyo).first, 15)
        XCTAssertEqual(ChallengeRules.availableStartHours(serverTime: base, dayOffset: 1, timeZone: tokyo).count, 24)
        XCTAssertEqual(ChallengeRules.availableStartHours(serverTime: base, dayOffset: 3, timeZone: tokyo).last, 15)
        XCTAssertEqual(ChallengeRules.dayOptions(serverTime: base, timeZone: tokyo).count, 4)
    }

    func testDefaultSlotPicksNextFullHourAndRollsToTomorrow() throws {
        let shanghai = try XCTUnwrap(TimeZone(identifier: "Asia/Shanghai"))
        let s1 = ChallengeRules.defaultSlot(serverTime: tzIso(2026, 8, 25, 15, 20, tz: shanghai), timeZone: shanghai)
        XCTAssertEqual(s1.dayOffset, 0)
        XCTAssertEqual(s1.startHour, 16)
        XCTAssertEqual(s1.scheduledDate, "2026-08-25")

        let s2 = ChallengeRules.defaultSlot(serverTime: tzIso(2026, 8, 25, 16, 0, tz: shanghai), timeZone: shanghai)
        XCTAssertEqual(s2.dayOffset, 0)
        XCTAssertEqual(s2.startHour, 16)

        let s3 = ChallengeRules.defaultSlot(serverTime: tzIso(2026, 8, 25, 23, 20, tz: shanghai), timeZone: shanghai)
        XCTAssertEqual(s3.dayOffset, 1)
        XCTAssertEqual(s3.startHour, 0)
        XCTAssertEqual(s3.scheduledDate, "2026-08-26")
    }

    func testEndDurationOptionsCovers24HoursWithMidnightLabel() throws {
        let utc = try XCTUnwrap(TimeZone(secondsFromGMT: 0))
        let options = ChallengeRules.endDurationOptions(startAt: tzIso(2026, 8, 25, 23, 0, tz: utc), timeZone: utc)
        XCTAssertEqual(options.count, 24)
        XCTAssertEqual(options.first?.durationHours, 1)
        XCTAssertEqual(options.first?.label, "次日 00:00")
        XCTAssertEqual(ChallengeRules.hourLabel(9), "09:00")
    }

    // MARK: - 展示

    func testDayLabelFollowsLocalDateAcrossMidnightAndYears() throws {
        let la = try XCTUnwrap(TimeZone(identifier: "America/Los_Angeles"))
        XCTAssertEqual(ChallengeRules.dayLabel(tzIso(2026, 8, 25, 16, tz: la), serverTime: tzIso(2026, 8, 25, 21, tz: la), timeZone: la), "今天")
        XCTAssertEqual(ChallengeRules.dayLabel(tzIso(2026, 8, 25, 23, tz: la), serverTime: tzIso(2026, 8, 26, 0, 30, tz: la), timeZone: la), "昨天")
        XCTAssertEqual(ChallengeRules.dayLabel(tzIso(2026, 8, 26, 10, tz: la), serverTime: tzIso(2026, 8, 25, 12, tz: la), timeZone: la), "明天")
        XCTAssertEqual(ChallengeRules.dayLabel(tzIso(2026, 8, 27, 10, tz: la), serverTime: tzIso(2026, 8, 25, 12, tz: la), timeZone: la), "8月27日")
        XCTAssertEqual(ChallengeRules.dayLabel(tzIso(2026, 8, 25, 10, tz: la), serverTime: tzIso(2026, 8, 27, 12, tz: la), timeZone: la), "8月25日")
        XCTAssertEqual(ChallengeRules.dayLabel(tzIso(2025, 12, 31, 10, tz: la), serverTime: tzIso(2027, 1, 2, 12, tz: la), timeZone: la), "2025年12月31日")
    }

    func testScheduleLineComposesLocalDayAndTimeRange() throws {
        let shanghai = try XCTUnwrap(TimeZone(identifier: "Asia/Shanghai"))
        let la = try XCTUnwrap(TimeZone(identifier: "America/Los_Angeles"))
        // 上海 2026-08-25 16:00~17:00 = LA 08-25 01:00~02:00
        let today = try XCTUnwrap(ChallengeInfo.fixture(
            scheduledStartAt: "2026-08-25T16:00:00+08:00",
            scheduledEndAt: "2026-08-25T17:00:00+08:00"
        ))
        XCTAssertEqual(ChallengeRules.schedule(today, serverTime: tzIso(2026, 8, 25, 12, tz: shanghai), timeZone: shanghai), "今天 16:00—17:00")
        XCTAssertEqual(ChallengeRules.schedule(today, serverTime: tzIso(2026, 8, 25, 12, tz: la), timeZone: la), "今天 01:00—02:00")

        let overnight = try XCTUnwrap(ChallengeInfo.fixture(
            scheduledStartAt: tzIso(2026, 8, 25, 23, tz: shanghai),
            scheduledEndAt: tzIso(2026, 8, 26, 1, tz: shanghai)
        ))
        XCTAssertEqual(ChallengeRules.schedule(overnight, serverTime: tzIso(2026, 8, 26, 0, 30, tz: shanghai), timeZone: shanghai), "昨天 23:00—次日 01:00")
    }

    func testExpiryCopyFormatsLocalExpiryAndExpiredAfter() throws {
        let shanghai = try XCTUnwrap(TimeZone(identifier: "Asia/Shanghai"))
        let tomorrow = try XCTUnwrap(ChallengeInfo.fixture(expiresAt: tzIso(2026, 8, 26, 5, tz: shanghai)))
        XCTAssertEqual(ChallengeRules.expiry(tomorrow, serverTime: tzIso(2026, 8, 25, 21, tz: shanghai), timeZone: shanghai), "明天 05:00 失效")
        XCTAssertEqual(ChallengeRules.expiry(tomorrow, serverTime: tzIso(2026, 8, 26, 0, 30, tz: shanghai), timeZone: shanghai), "今天 05:00 失效")
        XCTAssertEqual(ChallengeRules.expiry(tomorrow, serverTime: tzIso(2026, 8, 26, 5, tz: shanghai), timeZone: shanghai), "已失效")
        XCTAssertTrue(ChallengeRules.isExpired(status: 0, expiresAt: "2026-08-26T05:00:00+08:00", serverTime: "2026-08-25T21:00:00Z"))
        XCTAssertFalse(ChallengeRules.isExpired(status: 0, expiresAt: "2026-08-26T05:00:00+08:00", serverTime: "2026-08-25T20:59:59Z"))
    }

    func testQuickCardFlagsChallengesWaitingOnMe() throws {
        let tz = AppFormat.currentTimeZone
        let serverTime = tzIso(2026, 8, 25, 12, tz: tz)
        let opponentEntered = try XCTUnwrap(ChallengeInfo.fixture(
            id: 5,
            status: 1,
            fromUserId: 7,
            fromNickname: "阿杰",
            toUserId: 18,
            waitingUserId: 7,
            gameType: 3,
            matchMode: "ranked",
            scheduledStartAt: tzIso(2026, 8, 25, 16, tz: tz),
            scheduledEndAt: tzIso(2026, 8, 25, 17, tz: tz)
        ))
        let opponentCard = try XCTUnwrap(ChallengeRules.quickCard(opponentEntered, userId: 18, serverTime: serverTime))
        XCTAssertEqual(opponentCard.title, "对方已进入，等你开始")
        XCTAssertTrue(opponentCard.needsAction)
        XCTAssertEqual(opponentCard.subText, "阿杰 · 中式八球 · 排位 · 今天 16:00—17:00")
        XCTAssertEqual(opponentCard.actionLabel, "查看")

        let sent = try XCTUnwrap(ChallengeInfo.fixture(
            id: 6, status: 0, fromUserId: 18, toNickname: "球友 B", gameType: 2, matchMode: "practice", scheduledStartAt: nil, scheduledEndAt: nil
        ))
        let sentCard = try XCTUnwrap(ChallengeRules.quickCard(sent, userId: 18, serverTime: serverTime))
        XCTAssertEqual(sentCard.title, "等待对方回应")
        XCTAssertFalse(sentCard.needsAction)
        XCTAssertEqual(sentCard.subText, "球友 B · 九球追分 · 练习")

        let received = try XCTUnwrap(ChallengeInfo.fixture(
            id: 7, status: 0, fromUserId: 9, fromNickname: "老王", scheduledStartAt: nil, scheduledEndAt: nil
        ))
        let receivedCard = try XCTUnwrap(ChallengeRules.quickCard(received, userId: 18, serverTime: serverTime))
        XCTAssertEqual(receivedCard.title, "收到约球邀请")
        XCTAssertTrue(receivedCard.needsAction)

        let started = try XCTUnwrap(ChallengeInfo.fixture(
            id: 8, status: 6, matchId: 42, fromUserId: 18, scheduledStartAt: nil, scheduledEndAt: nil
        ))
        let startedCard = try XCTUnwrap(ChallengeRules.quickCard(started, userId: 18, serverTime: serverTime))
        XCTAssertEqual(startedCard.matchId, 42)
        XCTAssertEqual(startedCard.challengeId, 8)
        XCTAssertEqual(startedCard.actionLabel, "继续对局")

        XCTAssertNil(ChallengeRules.quickCard(nil, userId: 18, serverTime: serverTime))
        let cancelled = try XCTUnwrap(ChallengeInfo.fixture(id: 9, status: 4))
        XCTAssertNil(ChallengeRules.quickCard(cancelled, userId: 18, serverTime: serverTime))
    }

    // MARK: - 入口

    func testBuildPayloadUsesCanonicalTargetUserId() {
        XCTAssertEqual(
            ChallengeRules.buildPayload(targetUserId: 88, gameType: 2, message: "今晚来一局"),
            ChallengeEntryPayload(toUserId: 88, gameType: 2, message: "今晚来一局")
        )
        XCTAssertEqual(
            ChallengeRules.buildPayload(targetUserId: 0, gameType: 1, message: ""),
            ChallengeEntryPayload(toUserId: 0, gameType: 1, message: "")
        )
    }

    func testOpponentMapsSentAndReceivedDirections() throws {
        let sent = try XCTUnwrap(ChallengeInfo.fixture(
            id: 1,
            fromUserId: 18,
            fromNickname: "我",
            toUserId: 29,
            toNickname: "球友A",
            toAvatar: "a.png"
        ))
        XCTAssertEqual(
            ChallengeRules.opponent(sent, userId: 18),
            ChallengeListItemView(direction: .sent, opponentId: 29, nickname: "球友A", avatar: "a.png")
        )

        let received = try XCTUnwrap(ChallengeInfo.fixture(
            id: 2,
            fromUserId: 41,
            fromNickname: "球友B",
            fromAvatar: "b.png",
            toUserId: 18,
            toNickname: "我"
        ))
        XCTAssertEqual(
            ChallengeRules.opponent(received, userId: 18),
            ChallengeListItemView(direction: .received, opponentId: 41, nickname: "球友B", avatar: "b.png")
        )
    }

    func testEntryActionsMatchUniAppRules() throws {
        let linked = try XCTUnwrap(ChallengeInfo.fixture(
            id: 77, status: 1, matchId: 9001, toUserId: 29, gameType: 2
        ))
        XCTAssertEqual(ChallengeRules.resolveAction(linked), ChallengeEntryAction(kind: .viewMatch, label: "查看对局", matchId: 9001))
        let offline = try XCTUnwrap(ChallengeInfo.fixture(id: 77, status: 1, matchId: 0, toUserId: 29, gameType: 2))
        let opponent = ChallengeListItemView(direction: .sent, opponentId: 29, nickname: "球友A", avatar: "a.png")
        XCTAssertNil(ChallengeRules.buildStartContext(linked, opponent: opponent))
        XCTAssertEqual(ChallengeRules.resolveAction(offline), ChallengeEntryAction(kind: .offlineStart, label: "线下扫码开局", matchId: 0))
        XCTAssertEqual(
            ChallengeRules.buildStartContext(offline, opponent: opponent),
            ChallengeStartContext(challengeId: 77, opponentId: 29, opponentName: "球友A", opponentAvatar: "a.png", gameType: 2)
        )
    }

    func testStatusLabelsAndTerminalStates() throws {
        let pending = try XCTUnwrap(ChallengeInfo.fixture(id: 1, status: 0, fromUserId: 29, toUserId: 18))
        XCTAssertEqual(ChallengeRules.statusLabel(pending, userId: 18), "待你回应")
        XCTAssertEqual(ChallengeRules.statusLabel(pending, userId: 29), "等待回应")

        let waiting = try XCTUnwrap(ChallengeInfo.fixture(id: 2, status: 1, waitingUserId: 18))
        XCTAssertEqual(ChallengeRules.statusLabel(waiting, userId: 18), "等待对方进入")
        let opponentWaiting = try XCTUnwrap(ChallengeInfo.fixture(id: 3, status: 1, waitingUserId: 29))
        XCTAssertEqual(ChallengeRules.statusLabel(opponentWaiting, userId: 18), "对方已进入")

        let terminal = try XCTUnwrap(ChallengeInfo.fixture(id: 4, status: 7))
        XCTAssertTrue(ChallengeRules.isTerminal(terminal))
        XCTAssertFalse(ChallengeRules.isTerminal(pending))
    }

    func testEmptyCopyCoversAllChallengeTabs() {
        XCTAssertEqual(ChallengeRules.emptyText(tab: .received), "还没有人约你")
        XCTAssertEqual(ChallengeRules.emptyText(tab: .sent), "暂无进行中的约球")
        XCTAssertEqual(ChallengeRules.emptyText(tab: .history), "暂无约球记录")
        XCTAssertTrue(ChallengeRules.matchModeHint("practice").contains("双方进入后即可开局"))
        XCTAssertEqual(ChallengeRules.matchModeHint("ranked"), "排位赛公开展示并计入段位，双方进入后单方滑动即可结束")
        XCTAssertEqual(
            ChallengeRules.matchModeHint("ranked", vitalityGateEnabled: true),
            "排位赛公开展示并计入段位，负场扣 1 点活力（定级赛前 10 场不扣），双方进入后单方滑动即可结束"
        )
        XCTAssertEqual(ChallengeRules.matchModeHint("practice", vitalityGateEnabled: true), "练习赛不计段位，仅记录战绩，双方进入后即可开局")
    }
}

private extension ChallengeInfo {
    /// 用夹具响应解码出模型，避免手写长初始化列表。
    static func fixture(
        id: Int64 = 1,
        status: Int = 0,
        matchId: Int64 = 0,
        fromUserId: Int64 = 18,
        fromNickname: String = "我",
        fromAvatar: String = "",
        toUserId: Int64 = 29,
        toNickname: String = "球友A",
        toAvatar: String = "",
        waitingUserId: Int64? = nil,
        gameType: Int = 3,
        matchMode: String = "ranked",
        message: String = "",
        scheduledStartAt: String? = "2026-08-25T16:00:00+08:00",
        scheduledEndAt: String? = "2026-08-25T17:00:00+08:00",
        expiresAt: String = "2026-08-26T05:00:00+08:00"
    ) -> ChallengeInfo? {
        let object = ChallengeFixtures.challenge(
            id: id,
            status: status,
            matchId: matchId,
            fromUserId: fromUserId,
            fromNickname: fromNickname,
            fromAvatar: fromAvatar,
            toUserId: toUserId,
            toNickname: toNickname,
            toAvatar: toAvatar,
            gameType: gameType,
            matchMode: matchMode,
            message: message,
            waitingUserId: waitingUserId,
            scheduledStartAt: scheduledStartAt,
            scheduledEndAt: scheduledEndAt,
            expiresAt: expiresAt
        )
        guard let data = try? JSONSerialization.data(withJSONObject: object) else { return nil }
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        return try? decoder.decode(ChallengeInfo.self, from: data)
    }
}
