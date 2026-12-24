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

    func testRefereeOptionsUseFixedParticipantLabelsForBothRoundWinGameTypes() {
        let chineseEightBall = MatchScoringTarget.buildRoundWinActionOptions(gameType: 3, viewerRole: "referee", uiActor: 1)
        let americanNineBall = MatchScoringTarget.buildRoundWinActionOptions(gameType: 4, viewerRole: "referee", uiActor: 2)

        XCTAssertEqual(chineseEightBall.map(\.title), ["选手1普胜", "选手1炸清", "选手1接清"])
        XCTAssertEqual(americanNineBall.map(\.title), ["选手2普胜", "选手2小金", "选手2大金"])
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
        XCTAssertEqual(MatchScoringTarget.resolveJiuqiuLastScore(lastAction: win), JiuqiuLastScore(side: 0, text: "小金 +7", isFoul: false))
        XCTAssertEqual(
            MatchScoringTarget.resolveJiuqiuLastScore(lastAction: win, isPlayer1: false),
            JiuqiuLastScore(side: 1, text: "小金 +7", isFoul: false)
        )

        // foul 的 actor 是犯规方，得分归另一方。
        let foul = action("foul", actor: 2, score: 1)
        XCTAssertEqual(MatchScoringTarget.resolveJiuqiuLastScore(lastAction: foul), JiuqiuLastScore(side: 0, text: "对手犯规 +1", isFoul: true))
        XCTAssertEqual(
            MatchScoringTarget.resolveJiuqiuLastScore(lastAction: foul, isPlayer1: false),
            JiuqiuLastScore(side: 1, text: "我方犯规 +1", isFoul: true)
        )
        XCTAssertEqual(
            MatchScoringTarget.resolveJiuqiuLastScore(lastAction: foul, labels: ["选手1", "选手2"]),
            JiuqiuLastScore(side: 0, text: "选手2犯规 +1", isFoul: true)
        )
    }

    func testLastJiuqiuScoreExplainsARefusedFinishAndIgnoresEverythingElse() {
        XCTAssertEqual(
            MatchScoringTarget.resolveJiuqiuLastScore(lastAction: action("finish_dispute", actor: 2, score: 0, description: "对手提出异议")),
            JiuqiuLastScore(side: -1, text: "对手提出异议", isFoul: false)
        )
        // 未知分值仍显示加了多少分。
        XCTAssertEqual(
            MatchScoringTarget.resolveJiuqiuLastScore(lastAction: action("win", actor: 2, score: 5)),
            JiuqiuLastScore(side: 1, text: "+5", isFoul: false)
        )
        XCTAssertNil(MatchScoringTarget.resolveJiuqiuLastScore(lastAction: nil))
        XCTAssertNil(MatchScoringTarget.resolveJiuqiuLastScore(lastAction: action("round_start", actor: 1, score: 0, description: "开始第1局")))
        XCTAssertNil(MatchScoringTarget.resolveJiuqiuLastScore(lastAction: action("finish_request", actor: 1, score: 0, description: "我方发起结束确认")))
        XCTAssertNil(MatchScoringTarget.resolveJiuqiuLastScore(lastAction: action("win", actor: 0, score: 4)))
    }
}
