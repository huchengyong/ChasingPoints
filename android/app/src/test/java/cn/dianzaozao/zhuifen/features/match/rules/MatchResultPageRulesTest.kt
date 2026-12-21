package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.features.match.history.MatchOutcome
import cn.dianzaozao.zhuifen.features.member.MatchRankingRightsInput
import cn.dianzaozao.zhuifen.features.member.MemberRankingRights
import cn.dianzaozao.zhuifen.features.member.RankingRightsDetail
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应小程序 `uniapp/tests/match-result-page.test.mjs` 与 iOS `MatchResultPageRulesTests.swift`。 */
class MatchResultPageRulesTest {
    private val json = ApiClient.defaultJson()

    @Test
    fun rankingRightsMarksHighlightsAsRecordedOnlyWhenNoRankDetailWasCounted() {
        val summary = MemberRankingRights.summary(
            MatchRankingRightsInput(
                achievements = mapOf("break_clear" to 1, "break_100" to 1),
                myRankDetails = listOf(RankingRightsDetail(label = "基础分", value = 20)),
            ),
        )

        assertFalse(summary.countedInRanking)
        assertEquals("高光仅记录", summary.badgeText)
        assertTrue(summary.description.contains("普通用户高光会保留记录，VIP用户才会按等级倍率计入"))
    }

    @Test
    fun rankingRightsExplainsCountedMemberHighlightsAndDailyCapClipping() {
        val summary = MemberRankingRights.summary(
            MatchRankingRightsInput(
                achievements = mapOf("break_147" to 1),
                myRankDetails = listOf(
                    RankingRightsDetail(label = "基础分", value = 20),
                    RankingRightsDetail(label = "VIP特殊战绩分", value = 30),
                    RankingRightsDetail(label = "每日封顶", value = -6),
                ),
            ),
        )

        assertTrue(summary.countedInRanking)
        assertTrue(summary.capped)
        assertEquals("已计入并触发封顶", summary.badgeText)
        assertTrue(summary.description.contains("30 分特殊战绩已计入排位"))
        assertTrue(summary.description.contains("6 分受到VIP特殊战绩单日上限影响"))
    }

    @Test
    fun rankingRightsFallsBackToBaseRankExplanationWithoutAchievements() {
        val summary = MemberRankingRights.summary(
            MatchRankingRightsInput(
                achievements = emptyMap(),
                myRankDetails = listOf(RankingRightsDetail(label = "基础分", value = 20)),
            ),
        )

        assertFalse(summary.countedInRanking)
        assertEquals("", summary.recordedAchievementsText)
        assertEquals("本场没有可计入排位的特殊战绩", summary.title)
    }

    @Test
    fun readyRewardsMapIntoRewardItems() {
        val summary = json.decodeFromString<MatchRewardSummary>(
            """
            {
              "success": true,
              "status": "ready",
              "list": [{
                "achievement_id": 12,
                "achievement_key": "first_win",
                "achievement_name": "首胜",
                "description": "赢得第一场有效排位",
                "icon": "/static/achievement/first-win.png",
                "reward_title_id": 7,
                "reward_title_name": "初露锋芒",
                "unlocked_at": "2026-07-23 20:00:00"
              }]
            }
            """.trimIndent(),
        )
        val view = MatchResultPage.resolveRewardSummary(summary)

        assertEquals(MatchRewardState.Ready(summary.list), view.state)
        assertTrue(view.visible)
        assertEquals(1, view.rewards.size)
        assertEquals("首胜", view.rewards[0].achievementName)
        assertEquals("初露锋芒", view.rewards[0].rewardTitleName)
        assertFalse(view.shouldRetry)
    }

    @Test
    fun readyEmptySummaryIsHidden() {
        val summary = json.decodeFromString<MatchRewardSummary>("""{"success":true,"status":"ready","list":[]}""")

        val view = MatchResultPage.resolveRewardSummary(summary)

        assertEquals(MatchRewardState.Hidden, view.state)
        assertFalse(view.visible)
        assertTrue(view.rewards.isEmpty())
    }

    @Test
    fun pendingStaysDistinctFromEmptyAndLimitsRetries() {
        val pending = json.decodeFromString<MatchRewardSummary>(
            """{"success":true,"status":"pending","message":"正在结算","list":[]}""",
        )
        val retrying = MatchResultPage.resolveRewardSummary(pending, attempt = 1, maxAttempts = 3)
        val exhausted = MatchResultPage.resolveRewardSummary(pending, attempt = 3, maxAttempts = 3)

        assertEquals(MatchRewardState.Pending, retrying.state)
        assertTrue(retrying.visible)
        assertEquals("正在结算", retrying.message)
        assertTrue(retrying.shouldRetry)
        assertEquals(MatchRewardState.Pending, exhausted.state)
        assertFalse(exhausted.shouldRetry)
    }

    @Test
    fun unknownRewardStatusHidesModule() {
        val summary = json.decodeFromString<MatchRewardSummary>(
            """{"status":"error","message":"奖励数据暂不可用","list":[]}""",
        )

        val view = MatchResultPage.resolveRewardSummary(summary)

        assertEquals(MatchRewardState.Hidden, view.state)
        assertFalse(view.visible)
        assertEquals("奖励数据暂不可用", view.message)
        assertFalse(view.shouldRetry)
    }

    @Test
    fun honorWallFallsBackToChineseEightForUnsupportedGameTypes() {
        assertEquals(4, MatchResultPage.honorWallGameType(4))
        assertEquals(3, MatchResultPage.honorWallGameType(99))
        assertEquals(3, MatchResultPage.honorWallGameType(null))
    }

    @Test
    fun outcomePrefersSettledResultOverFrameScores() {
        assertEquals(MatchOutcome.LOSS, MatchResultPage.outcome(result = 2, myScore = 2, opponentScore = 1))
        assertEquals(MatchOutcome.WIN, MatchResultPage.outcome(result = 1, myScore = 1, opponentScore = 2))
        assertEquals(MatchOutcome.DRAW, MatchResultPage.outcome(result = 3, myScore = 2, opponentScore = 1))
        assertEquals(MatchOutcome.WIN, MatchResultPage.outcome(result = null, myScore = 3, opponentScore = 1))
        assertEquals(MatchOutcome.LOSS, MatchResultPage.outcome(result = null, myScore = 1, opponentScore = 3))
        assertEquals(MatchOutcome.DRAW, MatchResultPage.outcome(result = null, myScore = 2, opponentScore = 2))
        assertEquals(MatchOutcome.LOSS, MatchResultPage.outcome(result = 0, myScore = 1, opponentScore = 3))
    }

    @Test
    fun scoreSummaryTextHandlesMatchConcessionWithoutInvertedLeadCopy() {
        assertEquals(
            "整场认输，本场告负",
            MatchResultPage.scoreSummaryText(
                isReferee = false,
                outcome = MatchOutcome.LOSS,
                gameType = 1,
                myScore = 2,
                opponentScore = 1,
                isMatchConcession = true,
            ),
        )
        assertEquals(
            "对手整场认输，本场获胜",
            MatchResultPage.scoreSummaryText(
                isReferee = false,
                outcome = MatchOutcome.WIN,
                gameType = 1,
                myScore = 1,
                opponentScore = 2,
                isMatchConcession = true,
            ),
        )
        assertEquals(
            "领先 3 局收下对局",
            MatchResultPage.scoreSummaryText(
                isReferee = false,
                outcome = MatchOutcome.WIN,
                gameType = 3,
                myScore = 5,
                opponentScore = 2,
                isMatchConcession = false,
            ),
        )
        assertEquals(
            "落后 6 分结束对局",
            MatchResultPage.scoreSummaryText(
                isReferee = false,
                outcome = MatchOutcome.LOSS,
                gameType = 2,
                myScore = 10,
                opponentScore = 16,
                isMatchConcession = false,
            ),
        )
        assertEquals(
            "双方局数持平",
            MatchResultPage.scoreSummaryText(
                isReferee = false,
                outcome = MatchOutcome.DRAW,
                gameType = 3,
                myScore = 2,
                opponentScore = 2,
                isMatchConcession = false,
            ),
        )
        assertEquals(
            "本场最终比分",
            MatchResultPage.scoreSummaryText(
                isReferee = true,
                outcome = MatchOutcome.WIN,
                gameType = 2,
                myScore = 16,
                opponentScore = 13,
                isMatchConcession = false,
            ),
        )
    }

    @Test
    fun refereeNineBallReportResolvesNeutralChasingScoreView() {
        val report = json.decodeFromString<MatchReport>(
            """
            {
              "id": 99,
              "game_type": 2,
              "status": 2,
              "viewer_role": "referee",
              "my_name": "选手A",
              "my_avatar": "",
              "my_score": 16,
              "my_win_rate": 50,
              "my_rank_change": 0,
              "opponent_name": "选手B",
              "opponent_avatar": "",
              "opponent_score": 13,
              "opponent_win_rate": 50,
              "opponent_rank_change": 0,
              "created_at": "2026-10-09T20:30:00+08:00",
              "score_breakdown": {
                "available": true,
                "player1": {
                  "score": 16, "normal_wins": 2, "small_golds": 1, "big_golds": 0,
                  "foul_count": 1, "foul_points_given": 1, "other_points": 0
                },
                "player2": {
                  "score": 13, "normal_wins": 0, "small_golds": 0, "big_golds": 1,
                  "foul_count": 0, "foul_points_given": 0, "other_points": 0
                },
                "events": [],
                "events_truncated": false
              }
            }
            """.trimIndent(),
        )

        val view = MatchResultPage.chasingScoreView(report)
        assertNotNull("裁判视角九球追分赛果页应保留得分构成", view)
        assertEquals("选手1", view!!.leftLabel)
        assertEquals("选手2", view.rightLabel)
    }

    @Test
    fun rewardIconsStoredAsStaticPathsResolveToCdn() {
        val summary = json.decodeFromString<MatchRewardSummary>(
            """
            {
              "success": true,
              "status": "ready",
              "list": [{
                "achievement_id": 1,
                "achievement_key": "wins_1",
                "icon": "/static/images/achievements/wins_1.png"
              }]
            }
            """.trimIndent(),
        )
        val view = MatchResultPage.resolveRewardSummary(summary)

        assertEquals(
            "https://cdn.zhuifen.cn/static/images/achievements/wins_1.png",
            view.rewards[0].iconUrl,
        )
    }

    @Test
    fun formatSummaryStatValueFormatsRfc3339TimestampsInLocalTimeZone() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val utc = ZoneId.of("UTC")
        assertEquals(
            "2026年12月20日 16:20",
            MatchResultPage.formatSummaryStatValue("2026-12-20T08:20:49Z", zoneId = shanghai),
        )
        assertEquals(
            "2026年12月20日 08:20",
            MatchResultPage.formatSummaryStatValue("2026-12-20T16:20:49+08:00", zoneId = utc),
        )
        assertEquals(
            "2026年12月20日 16:20",
            MatchResultPage.formatSummaryStatValue("2026-12-20 08:20:49.123Z", zoneId = shanghai),
        )
        assertEquals("232 分", MatchResultPage.formatSummaryStatValue("232 分", zoneId = shanghai))
        assertEquals("100%", MatchResultPage.formatSummaryStatValue("100%", zoneId = shanghai))
        assertEquals("", MatchResultPage.formatSummaryStatValue("", zoneId = shanghai))
    }
}
