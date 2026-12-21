package cn.dianzaozao.zhuifen.features.season

import java.time.Instant
import java.time.OffsetDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 迁移自 `uniapp/tests/season-{lifecycle,qualification,history}.test.mjs` 与 iOS `SeasonRulesTests.swift` 的纯规则用例。 */
class SeasonRulesTest {
    // MARK: - 赛季剩余天数与进度

    @Test
    fun timelineKeepsTheFullEndDateInTheHalfOpenWindow() {
        val season = makeSeason(startDate = "2026-07-01", endDate = "2026-07-31")
        val timeline = SeasonLifecycleRules.resolveTimeline(
            season = season,
            now = instant("2026-07-31T12:00:00+08:00"),
        )

        assertEquals(1, timeline.remainDays)
        assertTrue(timeline.progressPercent > 98)
        assertTrue(timeline.progressPercent < 100)
    }

    @Test
    fun timelineReachesZeroAtTheNextBusinessDayBoundary() {
        val season = makeSeason(startDate = "2026-07-01", endDate = "2026-07-31")
        val timeline = SeasonLifecycleRules.resolveTimeline(
            season = season,
            now = instant("2026-08-01T00:00:00+08:00"),
        )

        assertEquals(0, timeline.remainDays)
        assertEquals(100.0, timeline.progressPercent, 0.0001)
    }

    @Test
    fun timelineHonorsAuthoritativeTimestampsFromTheConfiguredTimezone() {
        val season = makeSeason(
            startDate = "2026-07-01",
            endDate = "2026-07-31",
            startAt = "2026-07-01T00:00:00-04:00",
            endAtExclusive = "2026-08-01T00:00:00-04:00",
        )
        val timeline = SeasonLifecycleRules.resolveTimeline(
            season = season,
            now = instant("2026-08-01T03:00:00Z"),
        )

        assertEquals(1, timeline.remainDays)
        assertTrue(timeline.progressPercent < 100)
    }

    @Test
    fun timelineRejectsInvalidDateOnlyValues() {
        val season = makeSeason(
            startDate = "2026-07-01",
            endDate = "invalid",
            startAt = "",
            endAtExclusive = "",
        )
        val timeline = SeasonLifecycleRules.resolveTimeline(season)

        assertEquals(0, timeline.remainDays)
        assertEquals(0.0, timeline.progressPercent, 0.0001)
    }

    // MARK: - 达标进度、净变化与榜单

    @Test
    fun legacySeasonWithoutThresholdTreatsEveryRecordAsQualified() {
        val view = SeasonQualificationRules.qualification(
            season = makeSeason(),
            record = makeRecord(matchesPlayed = 1),
        )

        assertFalse(view.hasThreshold)
        assertTrue(view.qualified)
        assertEquals("", view.progressText)
        assertEquals("", view.thresholdText)
    }

    @Test
    fun v2SeasonReportsCappedProgressUntilServerMarksRecordQualified() {
        val season = makeSeason(qualifyMinMatches = 5, qualifyMinOpponents = 3)
        val pending = SeasonQualificationRules.qualification(
            season = season,
            record = makeRecord(matchesPlayed = 7, distinctOpponents = 1, qualified = false),
        )

        assertFalse(pending.qualified)
        assertEquals("场次 5/5 · 不同对手 1/3", pending.progressText)
        assertEquals("本季打满 5 场、遇到 3 位不同对手即参与赛季排名", pending.thresholdText)
        assertTrue(
            SeasonQualificationRules.qualification(
                season = season,
                record = makeRecord(qualified = true),
            ).qualified,
        )
        assertFalse(SeasonQualificationRules.qualification(season = season, record = null).qualified)
    }

    @Test
    fun netChangeSignsTheSeasonDelta() {
        assertEquals("+60", SeasonQualificationRules.netChange(makeRecord(start = 1250, end = 1310)))
        assertEquals("-50", SeasonQualificationRules.netChange(makeRecord(start = 1250, end = 1200)))
        assertEquals("0", SeasonQualificationRules.netChange(makeRecord(start = 1250, end = 1250)))
        assertEquals("", SeasonQualificationRules.netChange(null))
    }

    @Test
    fun mergeLeaderboardKeepsTheFirstOccurrenceWhenRanksShift() {
        val merged = SeasonQualificationRules.mergeLeaderboard(
            listOf(makeLeaderboardItem(rank = 1, userId = 1L), makeLeaderboardItem(rank = 2, userId = 2L)),
            listOf(makeLeaderboardItem(rank = 3, userId = 2L), makeLeaderboardItem(rank = 4, userId = 3L)),
        )

        assertEquals(listOf(1L, 2L, 3L), merged.map { it.userId })
    }

    @Test
    fun leaderboardRankHidesUnqualifiedRowsAndKeepsOldResponsesWorking() {
        assertEquals(
            SeasonLeaderboardRank(rank = 2, text = "2", unqualified = false),
            SeasonQualificationRules.leaderboardRank(makeLeaderboardItem(rank = 2, userId = 1L, qualified = true)),
        )
        assertEquals(
            SeasonLeaderboardRank(rank = 0, text = "—", unqualified = true),
            SeasonQualificationRules.leaderboardRank(makeLeaderboardItem(rank = 0, userId = 2L, qualified = false)),
        )
        assertEquals(
            SeasonLeaderboardRank(rank = 5, text = "5", unqualified = false),
            SeasonQualificationRules.leaderboardRank(makeLeaderboardItem(rank = 5, userId = 3L, qualified = null)),
        )
    }

    // MARK: - 历届赛季

    @Test
    fun historyRowExposesRankStatsAndReportOnlyWithRecord() {
        val ranked = SeasonHistoryRules.row(
            SeasonHistoryItem(
                season = makeSeason(id = 2L, name = "S2", startDate = "2026-08-01", endDate = "2026-08-31", status = 2),
                record = makeRecord(seasonId = 2L, matchesPlayed = 8, wins = 6, finalRank = 3, qualified = true),
            ),
            gameType = 1,
        )
        assertEquals("S2", ranked?.name)
        assertEquals("2026-08-01 ~ 2026-08-31", ranked?.dateRange)
        assertEquals(true, ranked?.hasRecord)
        assertEquals("第 3 名", ranked?.rankText)
        assertEquals(8, ranked?.matches)
        assertEquals(6, ranked?.wins)
        assertEquals(75, ranked?.winRate)
        assertEquals("/subPages/season/report?id=2&game_type=1", ranked?.reportUrl)

        val absent = SeasonHistoryRules.row(
            SeasonHistoryItem(season = makeSeason(id = 1L, status = 2), record = null),
            gameType = 3,
        )
        assertEquals(false, absent?.hasRecord)
        assertEquals("", absent?.reportUrl)
        assertEquals(0, absent?.matches)

        val unranked = SeasonHistoryRules.row(
            SeasonHistoryItem(
                season = makeSeason(id = 4L, status = 2),
                record = makeRecord(seasonId = 4L, matchesPlayed = 0, wins = 0, finalRank = 0),
            ),
            gameType = 3,
        )
        assertEquals("未排名", unranked?.rankText)

        val unqualified = SeasonHistoryRules.row(
            SeasonHistoryItem(
                season = makeSeason(id = 5L, status = 2, qualifyMinMatches = 5, qualifyMinOpponents = 3),
                record = makeRecord(seasonId = 5L, matchesPlayed = 3, wins = 3, finalRank = 0, qualified = false),
            ),
            gameType = 3,
        )
        assertEquals("未达标", unqualified?.rankText)
        assertEquals("/subPages/season/report?id=5&game_type=3", unqualified?.reportUrl)

        assertNull(SeasonHistoryRules.row(SeasonHistoryItem(season = null, record = null), gameType = 3))
        assertEquals("/subPages/season/report?id=9&game_type=4", SeasonHistoryRules.reportUrl(seasonId = 9L, gameType = 4))
    }

    @Test
    fun historyHasMoreStopsAtTotalOrAfterAnEmptyPage() {
        assertTrue(SeasonHistoryRules.hasMore(loaded = 10, total = 25L, lastPageCount = 10))
        assertFalse(SeasonHistoryRules.hasMore(loaded = 25, total = 25L, lastPageCount = 5))
        assertFalse(SeasonHistoryRules.hasMore(loaded = 10, total = 25L, lastPageCount = 0))
        assertFalse(SeasonHistoryRules.hasMore())
    }

    // MARK: - 辅助

    private fun instant(value: String): Instant =
        OffsetDateTime.parse(value).toInstant()

    private fun makeSeason(
        id: Long = 1L,
        name: String = "S1",
        startDate: String = "2026-07-01",
        endDate: String = "2026-07-31",
        startAt: String = "",
        endAtExclusive: String = "",
        status: Int = 1,
        qualifyMinMatches: Int = 0,
        qualifyMinOpponents: Int = 0,
    ): SeasonInfo = SeasonInfo(
        id = id,
        name = name,
        startDate = startDate,
        endDate = endDate,
        startAt = startAt,
        endAtExclusive = endAtExclusive,
        status = status,
        rankResetRatio = 1.0,
        qualifyMinMatches = qualifyMinMatches,
        qualifyMinOpponents = qualifyMinOpponents,
    )

    private fun makeRecord(
        seasonId: Long = 1L,
        start: Int = 1250,
        end: Int = 1310,
        matchesPlayed: Int = 1,
        wins: Int = 1,
        finalRank: Int = 0,
        distinctOpponents: Int = 0,
        qualified: Boolean = true,
    ): SeasonRecordInfo = SeasonRecordInfo(
        seasonId = seasonId,
        seasonName = "S1",
        startRankScore = start,
        endRankScore = end,
        peakRankScore = maxOf(start, end),
        matchesPlayed = matchesPlayed,
        wins = wins,
        finalRank = finalRank,
        distinctOpponents = distinctOpponents,
        qualified = qualified,
    )

    private fun makeLeaderboardItem(
        rank: Int,
        userId: Long,
        qualified: Boolean? = true,
    ): SeasonLeaderboardItem = SeasonLeaderboardItem(
        rank = rank,
        userId = userId,
        nickname = "球友",
        avatar = "",
        rankScore = 1400,
        peakScore = 1450,
        matchesPlayed = 10,
        wins = 7,
        qualified = qualified,
    )
}
