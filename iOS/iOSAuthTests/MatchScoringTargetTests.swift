import Foundation
import XCTest
@testable import iOS

/// 逐条对应小程序 `uniapp/tests/match-scoring-target.test.mjs`（读取 `.vue` 源码的两条不搬）。
@MainActor
final class MatchScoringTargetTests: XCTestCase {
    func testMatchScoringActorKeepsRefereeFixedAndConvertsBothPlayerPerspectives() {
        XCTAssertEqual(MatchScoringTarget.resolveMatchApiActor(viewerRole: "referee", isPlayer1: true, uiActor: 1), 1)
        XCTAssertEqual(MatchScoringTarget.resolveMatchApiActor(viewerRole: "referee", isPlayer1: true, uiActor: 2), 2)
        XCTAssertEqual(MatchScoringTarget.resolveMatchApiActor(viewerRole: "player1", isPlayer1: true, uiActor: 1), 1)
        XCTAssertEqual(MatchScoringTarget.resolveMatchApiActor(viewerRole: "player1", isPlayer1: true, uiActor: 2), 2)
        XCTAssertEqual(MatchScoringTarget.resolveMatchApiActor(viewerRole: "player2", isPlayer1: false, uiActor: 1), 2)
        XCTAssertEqual(MatchScoringTarget.resolveMatchApiActor(viewerRole: "player2", isPlayer1: false, uiActor: 2), 1)
    }

    func testPoolOptionsNameOnlyTheWayOfWinningAndTellScreenReadersWhoWinsTheFrame() {
        let eightBall = MatchScoringTarget.buildPoolWinOptions(gameType: 3, viewerRole: "referee", uiActor: 1)
        XCTAssertEqual(eightBall.map(\.type), ["normal", "continue_clear", "break_clear"])
        XCTAssertEqual(eightBall.map(\.score), [1, 1, 1])
        XCTAssertEqual(eightBall.map(\.title), ["普胜", "接清", "炸清"])
        XCTAssertEqual(eightBall.map(\.desc), ["", "", ""])
        XCTAssertEqual(
            eightBall.map(\.accessibilityLabel),
            ["选手1普胜，赢下本局", "选手1接清，赢下本局", "选手1炸清，赢下本局"]
        )

        let nineBall = MatchScoringTarget.buildPoolWinOptions(gameType: 4)
        XCTAssertEqual(nineBall.map(\.type), ["normal", "small_gold", "big_gold"])
        XCTAssertEqual(nineBall.map(\.title), ["普胜", "小金", "大金"])
        XCTAssertEqual(nineBall[1].accessibilityLabel, "对手小金，赢下本局")
    }

    func testJiuqiuOptionsKeepTheButtonsShortAndNameTheScorerForScreenReaders() {
        let options = MatchScoringTarget.buildJiuqiuWinOptions(viewerRole: "referee", uiActor: 1)
        XCTAssertEqual(options.map(\.type), ["normal", "small_gold", "big_gold"])
        XCTAssertEqual(options.map(\.score), [4, 7, 10])
        XCTAssertEqual(options.map(\.title), ["普胜", "小金", "大金"])
        XCTAssertEqual(options.map(\.desc), ["+4", "+7", "+10"])
        XCTAssertEqual(options.map(\.accessibilityLabel), ["选手1普胜，加 4 分", "选手1小金，加 7 分", "选手1大金，加 10 分"])
        XCTAssertEqual(MatchScoringTarget.buildJiuqiuWinOptions()[0].accessibilityLabel, "对手普胜，加 4 分")
        XCTAssertEqual(MatchScoringTarget.resolveScoringParticipantLabel(viewerRole: "player1", uiActor: 1), "我方")
    }

    private func action(_ type: String, actor: Int, score: Int, description: String? = nil) -> MatchLastAction {
        MatchLastAction(actionType: type, actor: actor, scoreChange: score, serverRevision: nil, description: description)
    }

    func testLastJiuqiuScoreSitsUnderWhoeverGotThePointsForBothPlayers() {
        let win = action("win", actor: 1, score: 7)
        XCTAssertEqual(MatchScoringTarget.resolveJiuqiuLastScore(lastAction: win), BoardLastScore(side: 0, text: "小金 +7", isFoul: false))
        XCTAssertEqual(
            MatchScoringTarget.resolveJiuqiuLastScore(lastAction: win, isPlayer1: false),
            BoardLastScore(side: 1, text: "小金 +7", isFoul: false)
        )

        // foul 的 actor 是犯规方，得分归另一方。
        let foul = action("foul", actor: 2, score: 1)
        XCTAssertEqual(MatchScoringTarget.resolveJiuqiuLastScore(lastAction: foul), BoardLastScore(side: 0, text: "对手犯规 +1", isFoul: true))
        XCTAssertEqual(
            MatchScoringTarget.resolveJiuqiuLastScore(lastAction: foul, isPlayer1: false),
            BoardLastScore(side: 1, text: "我方犯规 +1", isFoul: true)
        )
        XCTAssertEqual(
            MatchScoringTarget.resolveJiuqiuLastScore(lastAction: foul, labels: ["选手1", "选手2"]),
            BoardLastScore(side: 0, text: "选手2犯规 +1", isFoul: true)
        )
    }

    func testLastJiuqiuScoreExplainsARefusedFinishAndIgnoresEverythingElse() {
        XCTAssertEqual(
            MatchScoringTarget.resolveJiuqiuLastScore(lastAction: action("finish_dispute", actor: 2, score: 0, description: "对手提出异议")),
            BoardLastScore(side: -1, text: "对手提出异议", isFoul: false)
        )
        // 未知分值仍显示加了多少分。
        XCTAssertEqual(
            MatchScoringTarget.resolveJiuqiuLastScore(lastAction: action("win", actor: 2, score: 5)),
            BoardLastScore(side: 1, text: "+5", isFoul: false)
        )
        XCTAssertNil(MatchScoringTarget.resolveJiuqiuLastScore(lastAction: nil))
        XCTAssertNil(MatchScoringTarget.resolveJiuqiuLastScore(lastAction: action("round_start", actor: 1, score: 0, description: "开始第1局")))
        XCTAssertNil(MatchScoringTarget.resolveJiuqiuLastScore(lastAction: action("finish_request", actor: 1, score: 0, description: "我方发起结束确认")))
        XCTAssertNil(MatchScoringTarget.resolveJiuqiuLastScore(lastAction: action("win", actor: 0, score: 4)))
    }

    func testTheLastPoolFrameSaysHowItWasWonUnderWhoeverWonIt() {
        let special = action("win", actor: 1, score: 1, description: "我方接清，赢下本局")
        XCTAssertEqual(
            MatchScoringTarget.resolvePoolLastWin(gameType: 3, lastAction: special),
            BoardLastScore(side: 0, text: "接清", isFoul: false)
        )
        XCTAssertEqual(
            MatchScoringTarget.resolvePoolLastWin(gameType: 3, lastAction: special, isPlayer1: false),
            BoardLastScore(side: 1, text: "接清", isFoul: false)
        )
        XCTAssertEqual(
            MatchScoringTarget.resolvePoolLastWin(gameType: 4, lastAction: action("win", actor: 2, score: 1, description: "对手赢下本局")),
            BoardLastScore(side: 1, text: "普胜", isFoul: false)
        )
        XCTAssertEqual(
            MatchScoringTarget.resolvePoolLastWin(gameType: 4, lastAction: action("finish_withdraw", actor: 1, score: 0, description: "我方撤回结束请求")),
            BoardLastScore(side: -1, text: "我方撤回结束请求", isFoul: false)
        )
        for ignored in [nil, action("round_start", actor: 1, score: 0, description: "开始第1局"), action("win", actor: 0, score: 1)] {
            XCTAssertNil(MatchScoringTarget.resolvePoolLastWin(gameType: 3, lastAction: ignored))
        }
    }
}
