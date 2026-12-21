package cn.dianzaozao.zhuifen.features.pkreport

import cn.dianzaozao.zhuifen.features.h2h.H2HStats
import cn.dianzaozao.zhuifen.features.match.history.MatchListItem
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PK 报表纯规则测试，1:1 迁移自 `uniapp/tests/pk-report-view-model.test.mjs` 与 iOS `PKReportRulesTests.swift`。
 */
class PKReportRulesTest {

    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val fixedNow = Instant.parse("2026-10-10T12:00:00Z")

    private val stats = H2HStats(
        totalMatches = 12,
        myWins = 7,
        opponentWins = 5,
        winRate = 58.33,
        avgScoreDiff = 1.8,
        maxWinStreak = 3,
    )

    private val history = listOf(1, 1, 2, 1, 1).mapIndexed { index, result ->
        MatchListItem(
            id = (index + 1).toLong(),
            opponentId = 20L,
            gameType = 3,
            gameTypeName = "中式八球",
            opponentName = "阿杰",
            opponentAvatar = "",
            myScore = 7,
            opponentScore = 5,
            result = result,
            matchTime = "2026-10-09T20:30:00+08:00",
        )
    }

    @Test
    fun heroKeepsSocialCopyShortAndScreenshotFriendly() {
        val hero = PKReportRules.hero(stats = stats, opponentName = "阿杰", history = history)

        assertEquals("你对阿杰略占上风", hero.title)
        assertEquals("7 : 5", hero.scoreText)
        assertEquals("胜率 58%", hero.metaText)
    }

    @Test
    fun evidenceReturnsExactlyTwoRowsForMvp() {
        val evidence = PKReportRules.evidence(stats = stats, history = history)

        assertEquals(2, evidence.size)
        assertEquals("近 5 场 4 胜 1 负", evidence.first())
        assertEquals("当前最长连胜 3 场", evidence.last())
    }

    @Test
    fun evidenceFallsBackToAverageDiffWithoutStreak() {
        val noStreak = H2HStats(
            totalMatches = 2,
            myWins = 1,
            opponentWins = 1,
            winRate = 50.0,
            avgScoreDiff = -0.4,
            maxWinStreak = 0,
        )

        val evidence = PKReportRules.evidence(stats = noStreak, history = emptyList())

        assertEquals(listOf("平均分差 -0.4"), evidence)
    }

    @Test
    fun evidenceReturnsEmptyWhenNoMatchesPlayed() {
        val empty = H2HStats(
            totalMatches = 0,
            myWins = 0,
            opponentWins = 0,
            winRate = 0.0,
            avgScoreDiff = 0.0,
            maxWinStreak = 0,
        )

        assertEquals(emptyList<String>(), PKReportRules.evidence(stats = empty, history = emptyList()))
    }

    @Test
    fun posterPayloadKeepsSummaryAndWinRateHumanized() {
        val hero = PKReportRules.hero(stats = stats, opponentName = "阿杰", history = history)
        val payload = PKReportRules.posterPayload(
            hero = hero,
            evidence = PKReportRules.evidence(stats = stats, history = history),
            stats = stats,
            userName = "我",
            opponentName = "阿杰",
            gameTypeLabel = "中八",
        )

        assertEquals("58%", payload.winRateLabel)
        assertEquals("+1.8", payload.avgScoreDiffLabel)
        assertEquals(12, payload.totalMatches)
        assertEquals("你对阿杰略占上风 · 近 5 场 4 胜 1 负 · 当前最长连胜 3 场", payload.summaryText)
        assertEquals("中八", payload.gameTypeLabel)
    }

    @Test
    fun statusSeparatesPosterFailureFromDataReadiness() {
        val hero = PKReportRules.hero(stats = stats, opponentName = "阿杰", history = history)
        assertEquals("海报暂未生成", PKReportRules.posterEmptyText(totalMatches = 6))
        assertEquals("至少完成一场真实交锋后再生成海报", PKReportRules.posterEmptyText(totalMatches = 0))
        assertEquals(
            "你对阿杰略占上风，历史交锋 7 : 5。近 5 场 4 胜 1 负。",
            PKReportRules.shareSummary(hero = hero, evidence = listOf("近 5 场 4 胜 1 负"), totalMatches = 6),
        )
        assertEquals("", PKReportRules.shareSummary(hero = hero, evidence = emptyList(), totalMatches = 0))
    }

    @Test
    fun latestMatchSummaryUsesRelativeDateAndResult() {
        val summary = PKReportRules.latestMatchSummary(
            item = history.first(),
            now = fixedNow,
            zoneId = shanghai,
        )

        assertNotNull(summary)
        assertTrue(summary!!.contains("中式八球"))
        assertTrue(summary.contains("你赢了 7 : 5"))
        assertNull(PKReportRules.latestMatchSummary(null, now = fixedNow, zoneId = shanghai))
    }
}
