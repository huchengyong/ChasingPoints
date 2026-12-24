import Foundation
import XCTest
@testable import iOS

/// 逐条对应小程序 `uniapp/tests/pool-match-format.test.mjs`（读取 `.vue` 源码的一条不搬）。
@MainActor
final class PoolMatchFormatTests: XCTestCase {
    func testPoolMatchFormatNormalizesLegacyFreeAndRaceToTargets() {
        XCTAssertEqual(
            PoolMatchFormat.normalize(),
            PoolMatchFormatState(format: PoolMatchFormat.free, targetWins: 0)
        )
        XCTAssertEqual(
            PoolMatchFormat.normalize(PoolMatchFormatInput(matchFormat: "legacy")),
            PoolMatchFormatState(format: PoolMatchFormat.legacy, targetWins: 0)
        )
        XCTAssertEqual(
            PoolMatchFormat.normalize(PoolMatchFormatInput(matchFormat: "race_to", targetWins: 65)),
            PoolMatchFormatState(format: PoolMatchFormat.raceTo, targetWins: 65)
        )
        XCTAssertEqual(
            PoolMatchFormat.normalize(PoolMatchFormatInput(matchFormat: "race_to", targetWins: 99)),
            PoolMatchFormatState(format: PoolMatchFormat.raceTo, targetWins: 65)
        )
        XCTAssertEqual(PoolMatchFormat.targetOptions.count, 65)
    }

    func testPoolMatchFormatCopyDescribesFreeDrawAndRaceToLimits() {
        XCTAssertEqual(PoolMatchFormat.label("free"), "自由局数")
        XCTAssertEqual(PoolMatchFormat.label("race_to", targetWins: 65), "抢 65")
        XCTAssertEqual(PoolMatchFormat.hint("free"), "不预设胜局，最多进行129局，允许平局")
        XCTAssertEqual(PoolMatchFormat.hint("race_to", targetWins: 65), "先达到65胜，最多可能进行129局")
    }

    func testPoolFinishAndContinuationRulesMirrorServerLimits() {
        XCTAssertFalse(PoolMatchFormat.canFinishFreePoolMatch(format: "free", myScore: 0, opponentScore: 0))
        XCTAssertTrue(PoolMatchFormat.canFinishFreePoolMatch(format: "free", myScore: 1, opponentScore: 0))
        XCTAssertTrue(PoolMatchFormat.canFinishFreePoolMatch(format: "free", myScore: 64, opponentScore: 64))
        XCTAssertTrue(PoolMatchFormat.canContinuePoolMatch(format: "free", myScore: 64, opponentScore: 64))
        XCTAssertFalse(PoolMatchFormat.canContinuePoolMatch(format: "free", myScore: 65, opponentScore: 64))
        XCTAssertTrue(PoolMatchFormat.canContinuePoolMatch(
            format: "race_to", targetWins: 65, myScore: 64, opponentScore: 64
        ))
        XCTAssertFalse(PoolMatchFormat.canContinuePoolMatch(
            format: "race_to", targetWins: 65, myScore: 65, opponentScore: 64
        ))
    }

    func testAWinSettlesTheMatchAtOnceOnlyWhenItReachesTheEndAndNobodyHasToConfirm() {
        func settles(
            format: String = "race_to",
            targetWins: Int = 7,
            my: Int = 6,
            opponent: Int = 6,
            uiActor: Int = 2,
            matchMode: String = "practice",
            viewerRole: String = "player1"
        ) -> Bool {
            PoolMatchFormat.willPoolWinSettleMatch(
                format: format,
                targetWins: targetWins,
                myScore: my,
                opponentScore: opponent,
                uiActor: uiActor,
                matchMode: matchMode,
                viewerRole: viewerRole
            )
        }
        XCTAssertTrue(settles())
        XCTAssertFalse(settles(opponent: 5))
        XCTAssertTrue(settles(opponent: 5, uiActor: 1))
        XCTAssertFalse(settles(matchMode: "ranked"), "对手还有 30 秒可以提出异议")
        XCTAssertTrue(settles(matchMode: "ranked", viewerRole: "referee"))
        XCTAssertTrue(settles(format: "free", targetWins: 0, my: 64, opponent: 64), "第 129 局是最后一局")
        XCTAssertFalse(settles(format: "free", targetWins: 0, my: 63, opponent: 64))
        XCTAssertFalse(settles(format: "legacy"))
    }

    func testGivingUpKeepsTheFramesAlreadyWonAndFillsTheOtherSideToTheTarget() {
        func score(_ target: Int, _ my: Int, _ opponent: Int, _ actor: Int) -> [Int] {
            let score = PoolMatchFormat.concededScore(targetWins: target, myScore: my, opponentScore: opponent, uiActor: actor)
            return [score.left, score.right]
        }
        XCTAssertEqual(score(7, 3, 4, 1), [3, 7])
        XCTAssertEqual(score(7, 3, 4, 2), [7, 4])
        XCTAssertEqual(score(5, 0, 0, 1), [0, 5])
    }

    func testPoolMatchFormatAppliesOnlyToChineseEightAndAmericanNineBall() {
        XCTAssertTrue(PoolMatchFormat.isPoolMatchFormatGameType(3))
        XCTAssertTrue(PoolMatchFormat.isPoolMatchFormatGameType(4))
        XCTAssertFalse(PoolMatchFormat.isPoolMatchFormatGameType(2))
    }
}
