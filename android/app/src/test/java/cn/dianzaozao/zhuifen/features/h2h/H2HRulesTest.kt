package cn.dianzaozao.zhuifen.features.h2h

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.features.match.history.MatchListItem
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class H2HRulesTest {

    @Test
    fun advantageLevelDowngradesTinySamplesAndUpgradesLargeLeads() {
        assertEquals(AdvantageLevel.SLIGHT_LEAD, H2HRules.advantageLevel(totalMatches = 1, myWins = 1, opponentWins = 0))
        assertEquals(AdvantageLevel.CLEAR_LEAD, H2HRules.advantageLevel(totalMatches = 12, myWins = 9, opponentWins = 3))
        assertEquals(AdvantageLevel.CLEAR_TRAIL, H2HRules.advantageLevel(totalMatches = 12, myWins = 3, opponentWins = 9))
        assertEquals(AdvantageLevel.BALANCED, H2HRules.advantageLevel(totalMatches = 6, myWins = 3, opponentWins = 3))
        assertEquals(AdvantageLevel.NO_SAMPLE, H2HRules.advantageLevel(totalMatches = 0, myWins = 0, opponentWins = 0))
    }

    @Test
    fun titleUsesRelationshipCopyInsteadOfRawPercentages() {
        assertEquals(
            "你对阿杰略占上风",
            H2HRules.title(totalMatches = 8, myWins = 5, opponentWins = 3, opponentName = "阿杰"),
        )
        assertEquals(
            "你和阿杰还没形成交锋样本",
            H2HRules.title(totalMatches = 0, myWins = 0, opponentWins = 0, opponentName = "阿杰"),
        )
    }

    @Test
    fun subtitleShowsRecentFormWithoutRepeatingTotalRecord() {
        val history = listOf(
            matchItem(id = 1L, result = 1),
            matchItem(id = 2L, result = 1),
            matchItem(id = 3L, result = 2),
            matchItem(id = 4L, result = 1),
            matchItem(id = 5L, result = 1),
        )

        assertEquals("近 5 场 4 胜 1 负", H2HRules.subtitle(myWins = 5, opponentWins = 3, recentHistory = history))
        assertEquals("", H2HRules.subtitle(myWins = 0, opponentWins = 0, recentHistory = emptyList()))

        val withDraw = listOf(matchItem(id = 1L, result = 1), matchItem(id = 2L, result = 3))
        assertEquals("近 2 场 1 胜 0 负 1 平", H2HRules.subtitle(recentHistory = withDraw))
    }

    @Test
    fun primaryActionTextMapsLevelsCorrectly() {
        assertEquals("约一场决胜局", H2HRules.primaryActionText(AdvantageLevel.BALANCED))
        assertEquals("再约一场，扩大优势", H2HRules.primaryActionText(AdvantageLevel.CLEAR_LEAD))
        assertEquals("发起复仇局", H2HRules.primaryActionText(AdvantageLevel.SLIGHT_TRAIL))
        assertEquals("约一场见真章", H2HRules.primaryActionText(AdvantageLevel.NO_SAMPLE))
    }

    @Test
    fun heroExposesTitleSubtitleScoreAndBadges() {
        val hero = H2HRules.hero(
            stats = H2HStats(
                totalMatches = 8,
                myWins = 5,
                opponentWins = 3,
                winRate = 62.5,
                avgScoreDiff = 1.8,
                maxWinStreak = 3,
            ),
            opponent = H2HOpponent(id = 18L, name = "阿杰", avatar = "https://img.example/a.png"),
            history = listOf(
                matchItem(id = 1L, result = 1),
                matchItem(id = 2L, result = 1),
                matchItem(id = 3L, result = 2),
                matchItem(id = 4L, result = 1),
                matchItem(id = 5L, result = 1),
            ),
            subjectName = "你",
            subjectAvatar = "https://img.example/me.png",
        )

        assertEquals("你对阿杰略占上风", hero.title)
        assertEquals("近 5 场 4 胜 1 负", hero.subtitle)
        assertEquals("5 : 3", hero.scoreText)
        assertEquals("你", hero.leftName)
        assertEquals("阿杰", hero.rightName)
        assertEquals(listOf("近期强势"), hero.badges)

        val zeroHero = H2HRules.hero(
            stats = H2HStats(),
            opponent = H2HOpponent(id = 18L, name = "阿杰"),
            history = emptyList(),
            subjectName = "你",
            subjectAvatar = "",
        )
        assertEquals(listOf("等待首场交锋"), zeroHero.badges)

        val wonFirstHero = H2HRules.hero(
            stats = H2HStats(totalMatches = 1, myWins = 1, opponentWins = 0, winRate = 100.0, avgScoreDiff = 44.0, maxWinStreak = 1),
            opponent = H2HOpponent(id = 39L, name = "代勇"),
            history = listOf(matchItem(id = 93L, result = 1)),
            subjectName = "你",
            subjectAvatar = "",
        )
        assertEquals("你对代勇略占上风", wonFirstHero.title)
        assertEquals(listOf("先下一城"), wonFirstHero.badges)

        val lostFirstHero = H2HRules.hero(
            stats = H2HStats(totalMatches = 1, myWins = 0, opponentWins = 1, winRate = 0.0, avgScoreDiff = -44.0, maxWinStreak = 0),
            opponent = H2HOpponent(id = 38L, name = "柯秉中"),
            history = listOf(matchItem(id = 93L, result = 2)),
            subjectName = "你",
            subjectAvatar = "",
        )
        assertEquals(listOf("首战惜败"), lostFirstHero.badges)

        val drawFirstHero = H2HRules.hero(
            stats = H2HStats(totalMatches = 1, myWins = 0, opponentWins = 0, winRate = 0.0, avgScoreDiff = 0.0, maxWinStreak = 0),
            opponent = H2HOpponent(id = 40L, name = "球友丁"),
            history = listOf(matchItem(id = 94L, result = 3)),
            subjectName = "你",
            subjectAvatar = "",
        )
        assertEquals(listOf("五五开"), drawFirstHero.badges)
    }

    @Test
    fun calendarAggregatesSameDayWinsAndLossesAcrossTimeZones() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        val la = ZoneId.of("America/Los_Angeles")
        val history = listOf(
            matchItem(id = 1L, result = 1, time = "2026-04-15T10:00:00+08:00"),
            matchItem(id = 2L, result = 1, time = "2026-04-15T12:00:00+08:00"),
            matchItem(id = 3L, result = 2, time = "2026-04-15T14:00:00+08:00"),
            matchItem(id = 4L, result = 2, time = "2026-04-17T18:00:00+08:00"),
        )

        val calendar = H2HRules.calendar(history = history, monthKey = "2026-04", zoneId = shanghai)
        assertEquals("2026年4月", calendar.title)
        assertEquals(42, calendar.cells.size)

        val day15 = calendar.cells.first { it.dateKey == "2026-04-15" }
        assertEquals(15, day15.day)
        assertTrue(day15.isCurrentMonth)
        assertEquals(2, day15.winCount)
        assertEquals(1, day15.lossCount)
        assertEquals(3, day15.matchCount)
        assertEquals(listOf(1L, 2L, 3L), day15.matchIds)

        assertEquals("2026-03-29", calendar.cells.first().dateKey)
        assertFalse(calendar.cells.first().isCurrentMonth)

        val laCalendar = H2HRules.calendar(history = history, monthKey = "2026-04", zoneId = la)
        assertEquals(listOf(1L, 2L, 3L), laCalendar.cells.first { it.dateKey == "2026-04-14" }.matchIds)
    }

    @Test
    fun matchCardsProduceScoreDiffAndTags() {
        val cards = H2HRules.matchCards(
            listOf(
                matchItem(id = 10L, result = 1, myScore = 7, opponentScore = 5, time = "2026-03-28T10:00:00Z"),
                matchItem(id = 11L, result = 1, myScore = 7, opponentScore = 1),
                matchItem(id = 12L, result = 2, myScore = 1, opponentScore = 7),
                matchItem(id = 13L, result = 3, myScore = 4, opponentScore = 4),
            ),
        )

        assertEquals("7 : 5", cards[0].scoreText)
        assertEquals("+2", cards[0].diffText)
        assertEquals(emptyList<String>(), cards[0].tags)
        assertEquals(listOf("大胜"), cards[1].tags)
        assertEquals(listOf("被压制"), cards[2].tags)
        assertEquals(emptyList<String>(), cards[3].tags)
        assertEquals("平", cards[3].resultText)
    }

    @Test
    fun pageStatusAndSummaryCardVisibilityRules() {
        assertEquals(
            H2HPageStatus.PARTIAL,
            H2HRules.pageStatus(statsLoaded = true, historyLoaded = false, totalMatches = 6, historyLength = 0, hasError = true),
        )
        assertEquals(
            H2HPageStatus.EMPTY,
            H2HRules.pageStatus(statsLoaded = true, historyLoaded = true, totalMatches = 0, historyLength = 0, hasError = false),
        )
        assertEquals(
            H2HPageStatus.PARTIAL,
            H2HRules.pageStatus(statsLoaded = true, historyLoaded = true, totalMatches = 6, historyLength = 6, hasError = true),
        )
        assertEquals(
            H2HPageStatus.ERROR,
            H2HRules.pageStatus(statsLoaded = false, historyLoaded = false, totalMatches = 0, historyLength = 0, hasError = true),
        )

        assertFalse(H2HRules.shouldShowSummaryCard(pageStatus = H2HPageStatus.PARTIAL, statsLoaded = false))
        assertTrue(H2HRules.shouldShowSummaryCard(pageStatus = H2HPageStatus.PARTIAL, statsLoaded = true))
        assertFalse(H2HRules.shouldShowSummaryCard(pageStatus = H2HPageStatus.LOADING, statsLoaded = true))
    }

    @Test
    fun historyParamsPreferOpponentIdAndFallBackToName() {
        assertParams(
            H2HRules.historyParams(opponentId = 18L, opponentName = "球友 A", page = 2, result = 1),
            mapOf("opponent_id" to "18", "page" to "2", "page_size" to "20", "result" to "1"),
        )
        assertParams(
            H2HRules.historyParams(opponentName = "线下朋友"),
            mapOf("opponent_name" to "线下朋友", "page" to "1", "page_size" to "20"),
        )
        assertParams(
            H2HRules.historyParams(targetUserId = 52L, opponentId = 18L, page = 1, result = 2),
            mapOf("target_user_id" to "52", "opponent_id" to "18", "page" to "1", "page_size" to "20", "result" to "2"),
        )
        assertParams(
            H2HRules.historyParams(
                opponentId = 18L,
                pageSize = 100,
                startAt = "2026-04-01T00:00:00Z",
                endAt = "2026-05-01T00:00:00Z",
            ),
            mapOf(
                "opponent_id" to "18",
                "page" to "1",
                "page_size" to "100",
                "start_at" to "2026-04-01T00:00:00Z",
                "end_at" to "2026-05-01T00:00:00Z",
            ),
        )
    }

    @Test
    fun monthRangeCurrentMonthAndYearBoundaryShiftAcrossTimeZones() {
        val la = ZoneId.of("America/Los_Angeles")
        val shanghai = ZoneId.of("Asia/Shanghai")
        val laRange = H2HRules.monthDateRange("2026-04", zoneId = la)
        val shanghaiRange = H2HRules.monthDateRange("2026-04", zoneId = shanghai)

        assertEquals("2026-04-01T00:00:00-07:00", laRange?.startAt)
        assertEquals("2026-05-01T00:00:00-07:00", laRange?.endAt)
        assertEquals("2026-04-01T00:00:00+08:00", shanghaiRange?.startAt)
        assertEquals("2026-05-01T00:00:00+08:00", shanghaiRange?.endAt)
        assertNull(H2HRules.monthDateRange("2026-13"))

        val april30 = AppFormat.parseDateTime("2026-04-30T10:00:00+08:00")!!
        assertEquals("2026-04", H2HRules.currentMonthKey(april30, zoneId = shanghai))
        assertEquals("2025-12", H2HRules.shiftMonthKey("2026-01", offset = -1))
        assertEquals("2027-01", H2HRules.shiftMonthKey("2026-12", offset = 1))
    }

    @Test
    fun viewModelLoadFailureActionAndAccessibilityLabel() {
        assertEquals(
            H2HViewModel(
                isTargetMode = false,
                navigationTitle = "交锋记录 - 阿杰",
                subjectName = "你",
                winRateLabel = "你对阿杰的胜率是",
                isOpponentMe = false,
            ),
            H2HRules.viewModel(targetUserId = 0L, targetName = "", opponentId = 18L, opponentName = "阿杰"),
        )
        assertEquals(
            H2HViewModel(
                isTargetMode = true,
                navigationTitle = "球友 B的交锋记录",
                subjectName = "球友 B",
                winRateLabel = "球友 B 对阿杰的胜率是",
                isOpponentMe = false,
            ),
            H2HRules.viewModel(targetUserId = 52L, targetName = "球友 B", opponentId = 18L, opponentName = "阿杰"),
        )
        assertTrue(
            H2HRules.viewModel(
                targetUserId = 52L,
                targetName = "球友 B",
                opponentId = 18L,
                currentUserId = 18L,
                opponentName = "我自己",
            ).isOpponentMe,
        )

        assertEquals(
            H2HLoadFailureAction("仅可查看好友的对方战绩"),
            H2HRules.loadFailureAction(targetUserId = 52L, message = "仅可查看好友的对方战绩"),
        )
        assertNull(H2HRules.loadFailureAction(targetUserId = 0L, message = "网络请求失败"))
        assertNull(H2HRules.loadFailureAction(targetUserId = 52L, message = "网络请求失败"))
        assertEquals("对方已隐藏战绩", H2HRules.HIDDEN_TITLE)

        assertEquals("+1.8", H2HRules.formatAvgScoreDiff(1.8))
        assertEquals("0.0", H2HRules.formatAvgScoreDiff(0.0))
        assertEquals("-2.5", H2HRules.formatAvgScoreDiff(-2.5))

        val shanghai = ZoneId.of("Asia/Shanghai")
        val cal = H2HRules.calendar(
            history = listOf(matchItem(id = 1L, result = 3, myScore = 5, opponentScore = 5, time = "2026-04-12T10:00:00+08:00")),
            monthKey = "2026-04",
            zoneId = shanghai,
        )
        val drawDay = cal.cells.first { it.dateKey == "2026-04-12" }
        assertTrue(drawDay.hasMatches)
        assertEquals(1, drawDay.drawCount)
        assertEquals("12日，0胜0负1平", H2HRules.calendarCellAccessibilityLabel(drawDay))

        val winOnlyCell = H2HCalendarCell("2026-04-10", 10, true, 2, 1, 0, 3, listOf(1L, 2L, 3L))
        assertEquals("10日，2胜1负", H2HRules.calendarCellAccessibilityLabel(winOnlyCell))

        val outsideCell = H2HCalendarCell("2026-03-31", 31, false, 0, 0, 1, 1, listOf(9L))
        assertEquals("31日，无对局", H2HRules.calendarCellAccessibilityLabel(outsideCell))
    }

    private fun matchItem(
        id: Long,
        result: Int = 1,
        myScore: Int = 7,
        opponentScore: Int = 5,
        time: String = "2026-10-09T20:30:00+08:00",
    ): MatchListItem = MatchListItem(
        id = id,
        opponentId = 2L,
        gameType = 3,
        gameTypeName = "中八",
        opponentName = "阿杰",
        opponentAvatar = "",
        myScore = myScore,
        opponentScore = opponentScore,
        result = result,
        matchTime = time,
    )

    private fun assertParams(actual: Map<String, Any?>, expected: Map<String, String>) {
        val normalized = actual.mapNotNull { (k, v) -> v?.let { k to it.toString() } }.toMap()
        assertEquals(expected, normalized)
    }
}
