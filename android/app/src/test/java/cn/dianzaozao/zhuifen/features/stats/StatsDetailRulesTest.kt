package cn.dianzaozao.zhuifen.features.stats

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsDetailRulesTest {
    private val april: Instant = AppFormat.parseDateTime("2026-04-15 12:00:00")!!

    @Test
    fun loadingModeUsesFullPageOnlyBeforeFirstRender() {
        assertEquals(StatsLoadingMode.INITIAL, StatsDetailRules.loadingMode(hasLoadedOnce = false, isFetching = true))
        assertEquals(StatsLoadingMode.REFRESHING, StatsDetailRules.loadingMode(hasLoadedOnce = true, isFetching = true))
        assertEquals(StatsLoadingMode.IDLE, StatsDetailRules.loadingMode(hasLoadedOnce = true, isFetching = false))
    }

    @Test
    fun staleGameSwitchResponseIsIgnored() {
        assertFalse(StatsDetailRules.shouldApplyResponse(requestId = 6, latestRequestId = 7))
        assertTrue(StatsDetailRules.shouldApplyResponse(requestId = 7, latestRequestId = 7))
    }

    @Test
    fun trendCalendarGroupsWinsAndLossesByDayInSelectedMonth() {
        val matches = listOf(
            point(id = 1L, date = "2026-04-03", result = 1),
            point(id = 2L, date = "2026-04-03", result = 1),
            point(id = 3L, date = "2026-04-03", result = 2),
            point(id = 4L, date = "2026-05-01", result = 1),
        )

        val calendar = StatsDetailRules.trendCalendar(matches = matches, monthKey = "2026-04", now = april)

        val day = calendar.cells.firstOrNull { it.dateKey == "2026-04-03" }
        assertEquals("2026年4月", calendar.title)
        assertEquals(3, calendar.summary.matchCount)
        assertEquals(2, calendar.summary.winCount)
        assertEquals(1, calendar.summary.lossCount)
        assertEquals(67, calendar.summary.winRate)
        assertEquals(2, day?.winCount)
        assertEquals(1, day?.lossCount)
        assertEquals(true, day?.hasMatches)
        assertEquals(42, calendar.cells.size)
        assertEquals(listOf("日", "一", "二", "三", "四", "五", "六"), calendar.weekdays)
    }

    @Test
    fun rankChartAggregatesDailyRankScoreDeltasForSelectedMonth() {
        val chart = StatsDetailRules.rankDeltaChart(
            points = listOf(
                point(id = 1L, date = "2026-04-03", rankScore = 1030),
                point(id = 2L, date = "2026-04-03", rankScore = 1010),
                point(id = 3L, date = "2026-04-02", rankScore = 1020),
                point(id = 4L, date = "2026-03-31", rankScore = 1000),
            ),
            monthKey = "2026-04",
            now = april,
        )

        val aprilSecond = chart.days.firstOrNull { it.dateKey == "2026-04-02" }
        val aprilThird = chart.days.firstOrNull { it.dateKey == "2026-04-03" }

        assertEquals(30, chart.summary.netDelta)
        assertEquals(2, chart.summary.upDays)
        assertEquals(0, chart.summary.downDays)
        assertEquals(20, aprilSecond?.delta)
        assertEquals(10, aprilThird?.delta)
        assertEquals("3日", aprilThird?.label)
        assertEquals(false, aprilThird?.showTick)
        assertEquals(30, chart.days.size)
    }

    @Test
    fun rankTrendUsesNewestScoreAndPeak() {
        val trend = StatsDetailRules.rankTrend(
            points = listOf(
                point(id = 1L, date = "2026-04-11", rankScore = 1040),
                point(id = 2L, date = "2026-04-03", rankScore = 1055),
                point(id = 3L, date = "2026-04-02"),
            ),
        )

        assertEquals(1040, trend.currentScore)
        assertEquals(1055, trend.peakScore)
        assertNull(StatsDetailRules.rankTrend(emptyList()).currentScore)
        assertNull(StatsDetailRules.rankTrend(emptyList()).peakScore)
    }

    @Test
    fun durationStatsNormalizeBackendFields() {
        val values = StatsDetailRules.normalizeDurationStats(
            StatsDurationStats(averageSeconds = 125, fastestSeconds = 40, longestSeconds = 360, totalMatches = 3),
        )

        assertEquals(StatsDurationValues(average = 125, fastest = 40, longest = 360, total = 3), values)
        assertEquals(
            StatsDurationValues(average = 0, fastest = 0, longest = 0, total = 0),
            StatsDetailRules.normalizeDurationStats(null),
        )
    }

    @Test
    fun opponentStrengthNormalizesRankRangesForDisplay() {
        val rows = StatsDetailRules.normalizeOpponentStrengthStats(
            listOf(
                StatsOpponentStrengthItem(rankRange = "中级(1001-2000)", matches = 25, wins = 22, winRate = 88.0),
                StatsOpponentStrengthItem(rankRange = "", matches = 1, wins = 0, winRate = 0.0),
            ),
        )

        assertEquals("中级(1001-2000)", rows.first().tierName)
        assertEquals(25, rows.first().matches)
        assertEquals(22, rows.first().wins)
        assertEquals(88.0, rows.first().winRate, 0.0001)
        assertEquals("段位2", rows.last().tierName)
    }

    @Test
    fun highScoreUsesFirstRecordAsPersonalBestAndFiltersMonthByLocalTimeZone() {
        val la = ZoneId.of("America/Los_Angeles")
        val tokyo = ZoneId.of("Asia/Tokyo")
        // 2026-04-01T01:00:00Z = 2026-03-31 18:00 PDT (03月 in LA) = 2026-04-01 10:00 JST (04月 in Tokyo)
        val boundary = "2026-04-01T01:00:00Z"
        val records = listOf(
            StatsHighScoreRecord(
                matchId = 1L,
                score = 87,
                gameType = 3,
                gameTypeName = "中式八球",
                opponentName = "阿杰",
                matchTime = "2026-04-08T12:00:00Z",
            ),
            StatsHighScoreRecord(
                matchId = 2L,
                score = 72,
                gameType = 3,
                gameTypeName = "中式八球",
                opponentName = "阿杰",
                matchTime = "2026-03-30T12:00:00Z",
            ),
            StatsHighScoreRecord(
                matchId = 3L,
                score = 90,
                gameType = 3,
                gameTypeName = "中式八球",
                opponentName = "阿杰",
                matchTime = boundary,
            ),
        )

        val laSummary = StatsDetailRules.normalizeHighScoreStats(records, now = april, zoneId = la)
        assertEquals(87, laSummary.personalBest)
        assertEquals(87, laSummary.monthBest)

        val tokyoSummary = StatsDetailRules.normalizeHighScoreStats(records, now = april, zoneId = tokyo)
        assertEquals(87, tokyoSummary.personalBest)
        assertEquals(90, tokyoSummary.monthBest)

        val emptySummary = StatsDetailRules.normalizeHighScoreStats(emptyList(), now = april, zoneId = tokyo)
        assertNull(emptySummary.personalBest)
        assertNull(emptySummary.monthBest)

        val previousMonthOnly = StatsDetailRules.normalizeHighScoreStats(
            listOf(
                StatsHighScoreRecord(
                    matchId = 4L,
                    score = 66,
                    gameType = 3,
                    gameTypeName = "中式八球",
                    opponentName = "阿杰",
                    matchTime = "2026-03-10T12:00:00Z",
                ),
            ),
            now = april,
            zoneId = tokyo,
        )
        assertEquals(66, previousMonthOnly.personalBest)
        assertNull(previousMonthOnly.monthBest)
    }

    @Test
    fun percentFormattingDropsTrailingZeros() {
        assertEquals("61.9", StatsDetailRules.formatPercent(61.9))
        assertEquals("58.33", StatsDetailRules.formatPercent(58.33))
        assertEquals("58.3", StatsDetailRules.formatPercent(58.3))
        assertEquals("100", StatsDetailRules.formatPercent(100.0))
        assertEquals("0", StatsDetailRules.formatPercent(0.0))
        assertEquals("0", StatsDetailRules.formatPercent(Double.NaN))
    }

    @Test
    fun durationFormattingMatchesMiniProgram() {
        assertEquals("—", StatsDetailRules.formatDuration(0))
        assertEquals("—", StatsDetailRules.formatDuration(-5))
        assertEquals("40秒", StatsDetailRules.formatDuration(40))
        assertEquals("2分", StatsDetailRules.formatDuration(125))
        assertEquals("1小时", StatsDetailRules.formatDuration(3600))
        assertEquals("1小时2分", StatsDetailRules.formatDuration(3720))
        assertEquals("1天", StatsDetailRules.formatDuration(86400))
        assertEquals("1天1小时", StatsDetailRules.formatDuration(90000))
    }

    @Test
    fun shiftMonthKeyCrossesYearBoundary() {
        assertEquals("2026-05", StatsDetailRules.shiftMonthKey("2026-04", offset = 1, now = april))
        assertEquals("2026-03", StatsDetailRules.shiftMonthKey("2026-04", offset = -1, now = april))
        assertEquals("2025-12", StatsDetailRules.shiftMonthKey("2026-01", offset = -1, now = april))
    }

    private fun point(
        id: Long,
        date: String,
        winRate: Double = 50.0,
        rankScore: Int? = null,
        result: Int = 1,
    ): StatsTrendPoint = StatsTrendPoint(
        matchId = id,
        matchTime = date,
        winRate = winRate,
        rankScore = rankScore,
        result = result,
    )
}
