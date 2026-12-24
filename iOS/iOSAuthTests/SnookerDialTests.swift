import XCTest
@testable import iOS

/// 迁移自小程序 `tests/snooker-dial.test.mjs`。
final class SnookerDialTests: XCTestCase {
    private func state(
        phase: String = "reds",
        ballOn: String = "red",
        striker: Int = 1,
        redsRemaining: Int = 6
    ) -> SnookerV2State {
        SnookerV2State(
            rulesVersion: 2,
            phase: phase,
            ballOn: ballOn,
            striker: striker,
            redsRemaining: redsRemaining,
            currentFrameStarted: true,
            status: 1
        )
    }

    func testRedBallOnShowsRedHubForStrikerWithClosedColours() {
        let view = SnookerDial.view(state: state(), strikerLabel: "我方")
        XCTAssertEqual(view.status, "我方击球")
        XCTAssertEqual(view.hub.value, 1)
        XCTAssertEqual(view.hub.title, "红球")
        XCTAssertEqual(view.hub.sub, "+1")
        XCTAssertEqual(view.hub.paint, 0xD7263D)
        XCTAssertFalse(view.hub.disabled)
        XCTAssertEqual(view.tip, "轻点红球 +1")
        XCTAssertEqual(view.balls.count, 6)
        XCTAssertTrue(view.balls.allSatisfy { !$0.open && $0.disabled && $0.hidden })
        XCTAssertEqual(view.glow, 0xD7263D)
    }

    func testRedHubLabelNamesTheScorer() {
        let view = SnookerDial.view(state: state(redsRemaining: 1), strikerLabel: "对手")
        XCTAssertTrue(view.hub.accessibilityLabel.hasSuffix("对手加 1 分"))
    }

    func testColourChoiceOpensEveryColourAndNeutralisesHub() {
        let view = SnookerDial.view(state: state(phase: "color_after_red", ballOn: "color_choice"), strikerLabel: "我方")
        XCTAssertEqual(view.hub.title, "任选彩球")
        XCTAssertTrue(view.hub.neutral)
        XCTAssertTrue(view.hub.disabled)
        XCTAssertEqual(view.tip, "轻点进袋的彩球")
        XCTAssertEqual(view.balls.map(\.value), [2, 3, 4, 5, 6, 7])
        XCTAssertTrue(view.balls.allSatisfy { $0.open && !$0.disabled })
        XCTAssertEqual(view.balls[3].accessibilityLabel, "蓝球入袋，我方加 5 分")
        XCTAssertNil(view.glow)
        XCTAssertEqual(view.dot, 0xE0AE12)
    }

    func testClearanceHubTakesColourOnWithReadableInk() {
        let yellow = SnookerDial.view(state: state(phase: "colors", ballOn: "yellow", redsRemaining: 0), strikerLabel: "我方")
        XCTAssertEqual(yellow.hub.value, 2)
        XCTAssertEqual(yellow.hub.sub, "+2")
        XCTAssertEqual(yellow.hub.ink, 0x231C0B)
        XCTAssertEqual(yellow.tip, "轻点记分")
        let green = SnookerDial.view(state: state(phase: "colors", ballOn: "green", redsRemaining: 0), strikerLabel: "我方")
        XCTAssertEqual(green.hub.paint, 0x1A7F45, "中心按钮绿色加深以保证白字对比度")
        XCTAssertEqual(green.balls[1].paint, 0x1E8E4E)
    }

    func testFinishedFrameHidesColoursAndDisablesHub() {
        let view = SnookerDial.view(state: state(phase: "ended", ballOn: ""), strikerLabel: "我方")
        XCTAssertEqual(view.hub.title, "本局结束")
        XCTAssertTrue(view.hub.disabled)
        XCTAssertEqual(view.status, "本局结束")
        XCTAssertNil(view.dot)
        XCTAssertTrue(view.balls.allSatisfy(\.hidden))
    }

    func testColoursSplitTheHubBorderEvenlyClockwiseFromTheTop() {
        let points = (2...7).map(SnookerDial.ballCenter)
        XCTAssertEqual(points[0].x + points[5].x, SnookerDial.stageSize, accuracy: 0.001)
        XCTAssertEqual(points[0].y + points[2].y, SnookerDial.stageSize, accuracy: 0.001)
        XCTAssertGreaterThan(points[0].x, SnookerDial.center.x, "黄色在右上")

        let idle = SnookerDial.ringThickness(open: false, active: false, pressed: false)
        let pressed = SnookerDial.ringThickness(open: false, active: false, pressed: true)
        let open = SnookerDial.ringThickness(open: true, active: false, pressed: false)
        let active = SnookerDial.ringThickness(open: true, active: true, pressed: false)
        XCTAssertTrue(idle < pressed && pressed < open && open < active)
        XCTAssertLessThanOrEqual(SnookerDial.hubSize / 2 + active, SnookerDial.stageSize / 2, "最宽时不超出舞台")
    }

    func testColourRingShowsOnlyWhileAColourCanBeChosen() {
        let cases: [(String, SnookerV2State, Bool, Bool)] = [
            ("还没记红球", state(), false, true),
            ("还没记红球就长按", state(), true, true),
            ("记过红球", state(phase: "color_after_red", ballOn: "color_choice"), false, false),
            ("彩边展开", state(phase: "color_after_red", ballOn: "color_choice"), true, false),
            ("最后一颗红球之后", state(phase: "color_after_red", ballOn: "color_choice", redsRemaining: 0), false, false),
            ("清彩", state(phase: "colors", ballOn: "yellow", redsRemaining: 0), false, true),
        ]
        for (name, state, open, hidden) in cases {
            let view = SnookerDial.view(state: state, strikerLabel: "对手", oneWay: true, colorsOpen: open)
            XCTAssertTrue(view.balls.allSatisfy { $0.hidden == hidden }, name)
        }
        XCTAssertEqual(SnookerDial.ringThickness(hidden: true, open: false, active: false, pressed: true), 0, "隐藏时按下也不露出")
    }

    func testOneWayColoursNeedARecordedRedFirst() {
        let view = SnookerDial.view(state: state(), strikerLabel: "对手", oneWay: true, colorsOpen: true, activeBall: 5)
        XCTAssertEqual(view.hub.value, 1)
        XCTAssertTrue(view.needsRed)
        XCTAssertFalse(view.canOpenColors)
        XCTAssertEqual(view.tip, "轻点红球 +1")
        XCTAssertTrue(view.balls.allSatisfy { !$0.open && !$0.active && $0.disabled })
    }

    func testOneWayAlwaysShowsRedAndOpensColoursOnRequest() {
        let state = self.state(phase: "color_after_red", ballOn: "color_choice")
        let closed = SnookerDial.view(state: state, strikerLabel: "对手", oneWay: true)
        XCTAssertEqual(closed.status, "")
        XCTAssertEqual(closed.hub.value, 1)
        XCTAssertTrue(closed.canOpenColors)
        XCTAssertEqual(closed.tip, "轻点红球 +1，按住滑选彩球")
        XCTAssertTrue(closed.balls.allSatisfy(\.disabled))

        let open = SnookerDial.view(state: state, strikerLabel: "对手", oneWay: true, colorsOpen: true)
        XCTAssertEqual(open.hub.action, .close)
        XCTAssertFalse(open.canOpenColors)
        XCTAssertTrue(open.balls.allSatisfy(\.open))
    }

    func testOneWayAfterLastRedOffersMissedColour() {
        let view = SnookerDial.view(
            state: state(phase: "color_after_red", ballOn: "color_choice", redsRemaining: 0),
            strikerLabel: "对手",
            oneWay: true
        )
        XCTAssertEqual(view.hub.action, .miss)
        XCTAssertTrue(view.balls.allSatisfy(\.open))
    }

    func testWaitingForLastColourShowsDisabledHubWithoutYellow() {
        let view = SnookerDial.view(
            state: state(phase: "colors", ballOn: "yellow", redsRemaining: 0),
            strikerLabel: "对手",
            oneWay: true,
            waiting: true
        )
        XCTAssertEqual(view.hub.title, "等待中")
        XCTAssertTrue(view.hub.disabled)
        XCTAssertTrue(view.hub.neutral)
        XCTAssertEqual(view.tip, "等对手记完彩球")
        XCTAssertEqual(view.status, "")
        XCTAssertNil(view.glow)
        XCTAssertTrue(view.balls.allSatisfy { $0.hidden && $0.disabled })
    }

    func testOnlyTheStrikerWaitsForTheColourAfterTheLastRed() {
        let pending = state(phase: "color_after_red", ballOn: "color_choice", redsRemaining: 0)
        XCTAssertTrue(SnookerV2.isLastColorPending(pending, actor: 1))
        XCTAssertFalse(SnookerV2.isLastColorPending(pending, actor: 2), "对手的手机负责记这颗彩球")
        XCTAssertFalse(SnookerV2.isLastColorPending(pending, actor: 0), "裁判不等待")
        XCTAssertFalse(SnookerV2.isLastColorPending(state(phase: "color_after_red", ballOn: "color_choice", redsRemaining: 1), actor: 1))
        XCTAssertFalse(SnookerV2.isLastColorPending(state(phase: "colors", ballOn: "yellow", redsRemaining: 0), actor: 1))
    }

    func testSettleTurnStartsAFreshVisitForTheOtherSide() {
        var before = state(phase: "color_after_red", ballOn: "color_choice", redsRemaining: 3)
        before.freeBallAvailable = true
        XCTAssertEqual(SnookerV2.settleTurn(before, actor: 1), before)
        let after = SnookerV2.settleTurn(before, actor: 2)
        XCTAssertEqual(after.striker, 2)
        XCTAssertEqual(after.ballOn, "red")
        XCTAssertFalse(after.freeBallAvailable)
        before.redsRemaining = 0
        XCTAssertEqual(SnookerV2.settleTurn(before, actor: 2).ballOn, "yellow")
    }

    func testSlidePicksNearestColourPastTheHub() {
        let center = SnookerDial.center
        for value in 2...7 {
            let point = SnookerDial.ballCenter(value)
            XCTAssertEqual(SnookerDial.pickBall(x: point.x, y: point.y), value)
            XCTAssertEqual(SnookerDial.pickBall(x: center.x + (point.x - center.x) * 6, y: center.y + (point.y - center.y) * 6), value, "只看方向，拖远了仍是这颗球")
        }
        XCTAssertEqual(SnookerDial.pickBall(x: center.x - 1, y: center.y - 70), 7, "正上方偏左是黑球")
        XCTAssertEqual(SnookerDial.pickBall(x: center.x, y: center.y), 0, "中心按钮上")
        XCTAssertEqual(SnookerDial.pickBall(x: center.x, y: center.y - 55), 0, "仍在中心按钮边缘内")

        let view = SnookerDial.view(state: state(phase: "color_after_red", ballOn: "color_choice"), strikerLabel: "对手", oneWay: true, colorsOpen: true, activeBall: 5)
        XCTAssertEqual(view.hub.sub, "+5")
        XCTAssertEqual(view.tip, "滑到彩边上松手记分")
        XCTAssertEqual(view.balls.filter(\.active).map(\.value), [5])
    }

    func testFoulFanPicksFourToSevenFromTopToBottom() {
        for value in SnookerDial.foulPenalties {
            let label = SnookerDial.foulLabelOffset(value)
            XCTAssertLessThan(label.x, 0, "扇面在按钮左侧")
            XCTAssertEqual(SnookerDial.pickFoulPenalty(dx: label.x, dy: label.y), value)
            XCTAssertEqual(SnookerDial.pickFoulPenalty(dx: label.x * 6, dy: label.y * 6), value, "只看方向，拖远了仍是这档罚分")
        }
        XCTAssertEqual(SnookerDial.pickFoulPenalty(dx: 0, dy: 0), 0, "按钮上")
        XCTAssertEqual(SnookerDial.pickFoulPenalty(dx: 40, dy: 0), 0, "按钮右侧")
        XCTAssertEqual(SnookerDial.pickFoulPenalty(dx: -60, dy: -20, minimum: 6), 0, "低于最低罚分")
    }

    func testRemainingPointsAndOverScored() {
        func points(_ phase: String, _ ballOn: String, reds: Int, free: Bool = false) -> Int {
            var value = state(phase: phase, ballOn: ballOn, redsRemaining: reds)
            value.freeBallAvailable = free
            return SnookerV2.remainingPoints(value)
        }
        XCTAssertEqual(points("reds", "red", reds: 15), 147)
        XCTAssertEqual(points("reds", "red", reds: 1, free: true), 43)
        XCTAssertEqual(points("color_after_red", "color_choice", reds: 0), 34)
        XCTAssertEqual(points("colors", "yellow", reds: 0), 27)
        XCTAssertEqual(points("colors", "pink", reds: 0), 13)
        XCTAssertEqual(points("respotted_black", "black", reds: 0), 7)

        var pink = state(phase: "colors", ballOn: "pink", redsRemaining: 0)
        pink.currentFrameStarted = true
        XCTAssertFalse(SnookerV2.isOverScored(pink, score: 20, opponentScore: 33), "刚好够追平不算超分")
        XCTAssertTrue(SnookerV2.isOverScored(pink, score: 20, opponentScore: 34))
        pink.currentFrameStarted = false
        XCTAssertFalse(SnookerV2.isOverScored(pink, score: 20, opponentScore: 34))
    }

    func testBreakRowsKeepClearanceOnItsOwnRow() {
        let rows = SnookerDial.breakRows([
            SnookerBreakBall(value: 1, count: 15),
            SnookerBreakBall(value: 7, count: 15),
            SnookerBreakBall(value: 2, count: 1, clearance: true),
            SnookerBreakBall(value: 7, count: 1, clearance: true),
        ])
        XCTAssertEqual(rows.map { $0.map(\.count) }, [[15, 15], [1, 1]])
        XCTAssertEqual(rows[0].map(\.paint), [SnookerDial.paint[1], SnookerDial.paint[7]])
        XCTAssertEqual(rows[1][0].ink, SnookerDial.ink[2])
        XCTAssertEqual(Set(rows.flatMap { $0.map(\.id) }).count, 4)
    }

    func testBreakRowsAreEmptyWithoutBallsAndSkipUnknownValues() {
        XCTAssertTrue(SnookerDial.breakRows([]).isEmpty)
        XCTAssertTrue(SnookerDial.breakRows([
            SnookerBreakBall(value: 8, count: 1),
            SnookerBreakBall(value: 1, count: 0),
        ]).isEmpty)
        XCTAssertEqual(SnookerDial.breakRows([SnookerBreakBall(value: 2, count: 1, clearance: true)]).count, 1)
    }

    func testSideButtonsShareTheHubBottomEdge() {
        XCTAssertEqual(SnookerDial.sideButtonOffset + SnookerDial.foulButtonSize / 2, SnookerDial.hubSize / 2)
    }
}
