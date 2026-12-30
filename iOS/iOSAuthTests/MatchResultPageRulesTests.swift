import Foundation
import XCTest
@testable import iOS

/// 逐条对应小程序 `uniapp/tests/match-result-page.test.mjs` 的行为断言；
/// 其中两条是 Vue / JS 源码正则检查，原生端没有对应实现，未迁移。
final class MatchResultPageRulesTests: XCTestCase {
    func testRankingRightsMarksHighlightsAsRecordedOnlyWhenNoRankDetailWasCounted() {
        let summary = MemberRankingRights.summary(MatchRankingRightsInput(
            achievements: ["break_clear": 1, "break_100": 1],
            myRankDetails: [MatchRankDetail(label: "基础分", value: 20)]
        ))

        XCTAssertFalse(summary.countedInRanking)
        XCTAssertEqual(summary.badgeText, "高光仅记录")
        XCTAssertTrue(summary.description.contains("普通用户高光会保留记录，VIP用户才会按等级倍率计入"))
    }

    func testRankingRightsExplainsCountedMemberHighlightsAndDailyCapClipping() {
        let summary = MemberRankingRights.summary(MatchRankingRightsInput(
            achievements: ["break_147": 1],
            myRankDetails: [
                MatchRankDetail(label: "基础分", value: 20),
                MatchRankDetail(label: "VIP特殊战绩分", value: 30),
                MatchRankDetail(label: "每日封顶", value: -6),
            ]
        ))

        XCTAssertTrue(summary.countedInRanking)
        XCTAssertTrue(summary.capped)
        XCTAssertEqual(summary.badgeText, "已计入并触发封顶")
        XCTAssertTrue(summary.description.contains("30 分特殊战绩已计入排位"))
        XCTAssertTrue(summary.description.contains("6 分受到VIP特殊战绩单日上限影响"))
    }

    func testRankingRightsFallsBackToBaseRankExplanationWithoutAchievements() {
        let summary = MemberRankingRights.summary(MatchRankingRightsInput(
            achievements: [:],
            myRankDetails: [MatchRankDetail(label: "基础分", value: 20)]
        ))

        XCTAssertFalse(summary.countedInRanking)
        XCTAssertEqual(summary.recordedAchievementsText, "")
        XCTAssertEqual(summary.title, "本场没有可计入排位的特殊战绩")
    }

    func testReadyRewardsMapIntoRewardItems() throws {
        let summary = try decodeRewardSummary([
            "success": true,
            "status": "ready",
            "list": [[
                "achievement_id": 12,
                "achievement_key": "first_win",
                "achievement_name": "首胜",
                "description": "赢得第一场有效排位",
                "icon": "/static/achievement/first-win.png",
                "reward_title_id": 7,
                "reward_title_name": "初露锋芒",
                "unlocked_at": "2026-07-23 20:00:00",
            ]],
        ])
        let view = MatchResultPage.resolveRewardSummary(summary)

        XCTAssertEqual(view.state, .ready(summary.list))
        XCTAssertTrue(view.visible)
        XCTAssertEqual(view.rewards.count, 1)
        XCTAssertEqual(view.rewards[0].achievementName, "首胜")
        XCTAssertEqual(view.rewards[0].rewardTitleName, "初露锋芒")
        XCTAssertFalse(view.shouldRetry)
    }

    func testReadyEmptySummaryIsHidden() throws {
        let summary = try decodeRewardSummary(["success": true, "status": "ready", "list": []])

        let view = MatchResultPage.resolveRewardSummary(summary)

        XCTAssertEqual(view.state, .hidden)
        XCTAssertFalse(view.visible)
        XCTAssertTrue(view.rewards.isEmpty)
    }

    func testPendingStaysDistinctFromEmptyAndLimitsRetries() throws {
        let pending = try decodeRewardSummary([
            "success": true,
            "status": "pending",
            "message": "正在结算",
            "list": [],
        ])
        let retrying = MatchResultPage.resolveRewardSummary(pending, attempt: 1, maxAttempts: 3)
        let exhausted = MatchResultPage.resolveRewardSummary(pending, attempt: 3, maxAttempts: 3)

        XCTAssertEqual(retrying.state, .pending)
        XCTAssertTrue(retrying.visible)
        XCTAssertEqual(retrying.message, "正在结算")
        XCTAssertTrue(retrying.shouldRetry)
        XCTAssertEqual(exhausted.state, .pending)
        XCTAssertFalse(exhausted.shouldRetry)
    }

    /// 原生端把 `success=false` 视为解码失败，由战报模型隐藏奖励块；这里覆盖同类的未知状态。
    func testUnknownRewardStatusHidesTheModule() throws {
        let summary = try decodeRewardSummary([
            "status": "error",
            "message": "奖励数据暂不可用",
            "list": [],
        ])

        let view = MatchResultPage.resolveRewardSummary(summary)

        XCTAssertEqual(view.state, .hidden)
        XCTAssertFalse(view.visible)
        XCTAssertEqual(view.message, "奖励数据暂不可用")
        XCTAssertFalse(view.shouldRetry)
    }

    func testHonorWallFallsBackToChineseEightForUnsupportedGameTypes() {
        XCTAssertEqual(MatchResultPage.honorWallGameType(4), 4)
        XCTAssertEqual(MatchResultPage.honorWallGameType(99), 3)
        XCTAssertEqual(MatchResultPage.honorWallGameType(nil), 3)
    }

    func testOutcomePrefersSettledResultOverFrameScores() {
        // 自由局数整场认输：认输方局分领先但结果为负，胜方局分落后但结果为胜。
        XCTAssertEqual(MatchResultPage.outcome(result: 2, myScore: 2, opponentScore: 1), .loss)
        XCTAssertEqual(MatchResultPage.outcome(result: 1, myScore: 1, opponentScore: 2), .win)
        // 已结算平局不按局分判胜负。
        XCTAssertEqual(MatchResultPage.outcome(result: 3, myScore: 2, opponentScore: 1), .draw)
        // 旧响应缺少 result 或对局未结算时按比分判断，比分相等为平局。
        XCTAssertEqual(MatchResultPage.outcome(result: nil, myScore: 3, opponentScore: 1), .win)
        XCTAssertEqual(MatchResultPage.outcome(result: nil, myScore: 1, opponentScore: 3), .loss)
        XCTAssertEqual(MatchResultPage.outcome(result: nil, myScore: 2, opponentScore: 2), .draw)
        XCTAssertEqual(MatchResultPage.outcome(result: 0, myScore: 1, opponentScore: 3), .loss)
    }

    func testScoreSummaryTextHandlesMatchConcessionWithoutInvertedLeadCopy() {
        // 自由局数斯诺克领先方整场认输（2:1 判负）与落后方获胜（1:2 判胜）不得展示相反的“领先/落后 N 局”。
        XCTAssertEqual(
            MatchResultPage.scoreSummaryText(
                isReferee: false, outcome: .loss, gameType: 1, myScore: 2, opponentScore: 1, isMatchConcession: true
            ),
            "整场认输，本场告负"
        )
        XCTAssertEqual(
            MatchResultPage.scoreSummaryText(
                isReferee: false, outcome: .win, gameType: 1, myScore: 1, opponentScore: 2, isMatchConcession: true
            ),
            "对手整场认输，本场获胜"
        )
        // 常规胜负、平局与裁判视角保持原有语义。
        XCTAssertEqual(
            MatchResultPage.scoreSummaryText(
                isReferee: false, outcome: .win, gameType: 3, myScore: 5, opponentScore: 2, isMatchConcession: false
            ),
            "领先 3 局收下对局"
        )
        XCTAssertEqual(
            MatchResultPage.scoreSummaryText(
                isReferee: false, outcome: .loss, gameType: 2, myScore: 10, opponentScore: 16, isMatchConcession: false
            ),
            "落后 6 分结束对局"
        )
        XCTAssertEqual(
            MatchResultPage.scoreSummaryText(
                isReferee: false, outcome: .draw, gameType: 3, myScore: 2, opponentScore: 2, isMatchConcession: false
            ),
            "双方局数持平"
        )
        XCTAssertEqual(
            MatchResultPage.scoreSummaryText(
                isReferee: true, outcome: .win, gameType: 2, myScore: 16, opponentScore: 13, isMatchConcession: false
            ),
            "本场最终比分"
        )
    }

    func testRefereeNineBallReportResolvesNeutralChasingScoreView() throws {
        var response = MatchHistoryFixtures.refereeDetail()
        var match = try XCTUnwrap(response["match"] as? [String: Any])
        match["game_type"] = 2
        match["score_breakdown"] = [
            "available": true,
            "player1": [
                "score": 16, "normal_wins": 2, "small_golds": 1, "big_golds": 0,
                "foul_count": 1, "foul_points_given": 1, "other_points": 0,
            ],
            "player2": [
                "score": 13, "normal_wins": 0, "small_golds": 0, "big_golds": 1,
                "foul_count": 0, "foul_points_given": 0, "other_points": 0,
            ],
            "events": [],
            "events_truncated": false,
        ]
        let data = try JSONSerialization.data(withJSONObject: match)
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        let report = try decoder.decode(MatchReport.self, from: data)

        let view = MatchResultPage.chasingScoreView(for: report)
        XCTAssertNotNil(view, "裁判视角九球追分赛果页应保留得分构成")
        XCTAssertEqual(view?.leftLabel, "选手1")
        XCTAssertEqual(view?.rightLabel, "选手2")
    }

    func testRewardIconsStoredAsStaticPathsResolveToTheCDN() throws {
        let summary = try decodeRewardSummary([
            "success": true,
            "status": "ready",
            "list": [[
                "achievement_id": 1,
                "achievement_key": "wins_1",
                "icon": "/static/images/achievements/wins_1.png",
            ]],
        ])
        let view = MatchResultPage.resolveRewardSummary(summary)

        XCTAssertEqual(
            view.rewards[0].iconURL?.absoluteString,
            "https://cdn.zhuifen.cn/static/images/achievements/wins_1.png"
        )
    }

    func testStatRowsDropHeroDataAndKeepOnlyUsefulDescriptions() {
        let eightBall = MatchResultPage.statRows(
            stats: [
                stat("我的胜率", "55.0%", "当前历史胜率表现"),
                stat("对手胜率", "48.0%", "用于感知本场对手强度"),
                stat("总局数", "10 局", "本场已完成局数"),
                stat("本场分差", "4 局", "以当前视角统计的领先/落后局差"),
                stat("我的普胜局", "5 局", "常规胜局数量"),
                stat("我的特殊胜局", "2 局", "炸清与接清合计"),
                stat("结束时间", "2026-12-20T08:20:49Z", "本场对局结束时间"),
            ],
            highlights: [stat("炸清次数", "2 次", "直接清台收下胜局")]
        )
        XCTAssertEqual(eightBall, [
            stat("总局数", "10 局", nil),
            stat("我的普胜局", "5 局", nil),
            stat("我的特殊胜局", "2 局", "炸清与接清合计"),
        ])

        let snooker = MatchResultPage.statRows(
            stats: [
                stat("我的最高单杆", "62 分", "当前个人单杆得分上限"),
                stat("对手最高单杆", "31 分", "当前对手单杆得分上限"),
                stat("我的50+次数", "1 次", "本场个人打出 50+ 的杆数"),
            ],
            highlights: []
        )
        XCTAssertEqual(snooker.map(\.desc), ["当前个人单杆得分上限", "当前对手单杆得分上限", nil])
    }

    func testStatRowsSkipLabelsAlreadyShownAsHighlights() {
        let stats = [
            stat("总得分", "12 分", "双方本场合计得分"),
            stat("最高连续得分", "5 分", "不被对手打断的连续得分峰值"),
            stat("记录时间", "2026-12-20T08:20:49Z", "本场总结生成时间"),
        ]

        XCTAssertEqual(
            MatchResultPage.statRows(stats: stats, highlights: [stat("最高连续得分", "5 分", nil)]).map(\.label),
            ["总得分"]
        )
        XCTAssertEqual(MatchResultPage.statRows(stats: stats, highlights: nil).map(\.label), ["总得分", "最高连续得分"])
        XCTAssertEqual(MatchResultPage.statRows(stats: [stats[2]], highlights: nil), [], "没有剩余数据时整块隐藏")
        XCTAssertEqual(MatchResultPage.statRows(stats: nil, highlights: nil), [])
    }

    private func stat(_ label: String, _ value: String, _ desc: String?) -> MatchSummaryItem {
        MatchSummaryItem(label: label, value: value, desc: desc, tone: "blue")
    }
}

private func decodeRewardSummary(_ json: [String: Any]) throws -> MatchRewardSummary {
    let data = try JSONSerialization.data(withJSONObject: json)
    let decoder = JSONDecoder()
    decoder.keyDecodingStrategy = .convertFromSnakeCase
    return try decoder.decode(MatchRewardSummary.self, from: data)
}
