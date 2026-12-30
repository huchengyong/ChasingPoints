package cn.dianzaozao.zhuifen.features.achievement

import cn.dianzaozao.zhuifen.app.NotificationInfo
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HonorWallRulesTest {
    @Test
    fun optionsAndTabsKeepSelfProgressPrivateFromFriendViews() {
        val options = HonorWallRules.normalizeOptions(userId = 18L, gameType = 4, tab = "season")
        assertEquals(18L, options.userId)
        assertEquals(4, options.gameType)
        assertEquals(HonorWallTab.SEASON, options.tab)
        assertEquals(0L, options.historySeasonId)
        assertEquals(
            listOf(HonorWallTab.CAREER, HonorWallTab.SEASON, HonorWallTab.HISTORY),
            HonorWallRules.tabs(viewerScope = "self"),
        )
        assertEquals(
            listOf(HonorWallTab.CAREER, HonorWallTab.HISTORY),
            HonorWallRules.tabs(viewerScope = "friend"),
        )
    }

    @Test
    fun careerSummarySeparatesUniversalAndSelectedSpecialtyProgressWithoutCommas() {
        val summary = HonorWallSummary(
            careerUnlocked = 1000,
            careerTotal = 1800,
            universalUnlocked = 8,
            universalTotal = 15,
            specialtyGameType = 3,
            specialtyUnlocked = 2,
            specialtyTotal = 3,
            seasonHonors = 1004,
            tournamentHonors = 5,
        )

        assertEquals(
            listOf(
                HonorWallSummaryItem(key = "universal", label = "通用成就", value = "8/15"),
                HonorWallSummaryItem(key = "specialty", label = "中式八球绝技", value = "2/3"),
                HonorWallSummaryItem(key = "season", label = "赛季荣誉", value = "1004"),
                HonorWallSummaryItem(key = "tournament", label = "赛事荣誉", value = "5"),
            ),
            HonorWallRules.careerSummaryItems(summary, gameType = 3, gameTypeLabel = "中式八球"),
        )
    }

    @Test
    fun upcomingAchievementsUseUniversalPlusSelectedGameTypeWithStableRanking() {
        val achievements = listOf(
            def(id = 1L, gameType = 0, progress = 8, threshold = 10),
            def(id = 2L, gameType = 3, progress = 4, threshold = 5),
            def(id = 3L, gameType = 3, progress = 0, threshold = 1),
            def(id = 4L, gameType = 1, progress = 99, threshold = 100),
            def(id = 5L, gameType = 0, progress = 1, threshold = 1, unlocked = true),
            def(id = 6L, gameType = 0, progress = 2, threshold = 10),
        )

        val section = HonorWallRules.upcomingSection(achievements, gameType = 3, viewerScope = "self")
        assertFalse(section.hidden)
        assertFalse(section.completed)
        assertEquals(listOf(1L, 2L, 6L), section.items.map { it.achievement.id })
        assertEquals(80, section.items[0].progressPercent)
        assertEquals("还差 8 达成", section.items[2].remainingText)

        val zeroFallback = HonorWallRules.upcomingSection(
            listOf(
                def(id = 10L, gameType = 3, progress = 0, threshold = 1),
                def(id = 11L, gameType = 0, progress = 0, threshold = 10),
            ),
            gameType = 3,
            viewerScope = "self",
        )
        assertEquals(listOf(10L, 11L), zeroFallback.items.map { it.achievement.id })

        val complete = HonorWallRules.upcomingSection(
            listOf(
                def(id = 20L, gameType = 0, progress = 1, threshold = 1, unlocked = true),
                def(id = 21L, gameType = 3, progress = 1, threshold = 1, unlocked = true),
                def(id = 22L, gameType = 4, progress = 0, threshold = 1),
            ),
            gameType = 3,
            viewerScope = "self",
        )
        assertTrue(complete.completed)
        assertTrue(complete.items.isEmpty())
        assertEquals("通用成就与中式八球绝技已全部达成", HonorWallRules.upcomingEmptyText(complete, "中式八球"))

        val invalid = HonorWallRules.upcomingSection(
            listOf(
                def(id = 30L, gameType = 3, progress = -5, threshold = 1),
                def(id = 31L, gameType = 3, progress = 1, threshold = 0),
                def(id = 32L, gameType = 4, progress = 1, threshold = 1),
            ),
            gameType = 99,
            viewerScope = "self",
        )
        assertEquals(listOf(30L), invalid.items.map { it.achievement.id })
        assertEquals(0, invalid.items[0].progress)

        val friend = HonorWallRules.upcomingSection(achievements, gameType = 3, viewerScope = "friend")
        assertTrue(friend.hidden)
        assertTrue(friend.items.isEmpty())
    }

    @Test
    fun latestRequestGuardKeepsOnlyTheNewestResponse() {
        val guardValue = LatestRequestGuard()
        val first = guardValue.next()
        val second = guardValue.next()

        assertFalse(guardValue.isLatest(first))
        assertTrue(guardValue.isLatest(second))
    }

    @Test
    fun challengeViewModelExposesReadableProgressAndCompletionCopy() {
        val item = HonorWallRules.challengeItem(
            SeasonChallengeInfo(
                key = "season_matches_20",
                name = "赛季对局",
                description = "本赛季完成有效对局",
                threshold = 20,
                progress = 12,
                completed = false,
            ),
        )
        assertEquals(
            HonorWallChallengeItem(
                key = "season_matches_20",
                name = "赛季对局",
                description = "本赛季完成有效对局",
                progress = 12,
                threshold = 20,
                completed = false,
                iconPath = "/static/images/achievements/season_matches_20.png",
                progressPercent = 60,
                progressText = "12/20",
                remainingText = "还差 8 完成",
            ),
            item,
        )

        assertEquals(
            "/static/images/achievements/season_wins_10.png",
            HonorWallRules.challengeItem(challenge(key = "season_wins_10")).iconPath,
        )
        assertEquals(
            "/static/images/achievements/season_tournament_finish_1.png",
            HonorWallRules.challengeItem(challenge(key = "season_tournament_finish_1")).iconPath,
        )
        assertEquals("", HonorWallRules.challengeItem(challenge(key = "unknown")).iconPath)

        val overflow = HonorWallRules.challengeItem(
            SeasonChallengeInfo(key = "k", name = "n", description = "d", threshold = 20, progress = 23, completed = false),
        )
        assertEquals(100, overflow.progressPercent)
        assertEquals("已完成", overflow.progressText)

        val exact = HonorWallRules.challengeItem(
            SeasonChallengeInfo(key = "k", name = "n", description = "d", threshold = 20, progress = 20, completed = false),
        )
        assertEquals("已完成", exact.progressText)
    }

    @Test
    fun recentHonorsNormalizeAchievementTitlePairingWithoutDuplicateRows() {
        val item = HonorWallRules.recentHonor(
            honorItem(
                id = 1L,
                name = "十胜起步",
                icon = "/static/images/achievements/wins_10.png",
                sourceType = "achievement",
                rewardTitleName = "胜场新星",
            ),
        )

        assertEquals(1L, item.id)
        assertEquals("十胜起步", item.name)
        assertEquals("生涯成就", item.sourceLabel)
        assertEquals("同时获得称号「胜场新星」", item.detailText)
        assertEquals("最近荣誉优先显示成就图片", "/static/images/achievements/wins_10.png", item.icon)

        val fallback = HonorWallRules.recentHonor(honorItem(id = 2L, description = "", sourceRefName = ""))
        assertEquals("已永久记录", fallback.detailText)
    }

    @Test
    fun currentSeasonStateDistinguishesActiveNotStartedAndUnavailable() {
        assertEquals(
            HonorWallSeasonState(
                mode = HonorWallSeasonMode.NOT_STARTED,
                title = "赛季尚未开启",
                description = "首个赛季开启后，这里会展示赛季挑战与当前进度。",
            ),
            HonorWallRules.currentSeasonState(null, seasonState = ""),
        )
        val unavailable = HonorWallRules.currentSeasonState(null, seasonState = "unavailable")
        assertEquals(HonorWallSeasonMode.UNAVAILABLE, unavailable.mode)
        assertEquals("赛季数据更新中", unavailable.title)

        val active = HonorWallRules.currentSeasonState(season(seasonId = 3L, seasonName = "S3"), seasonState = "active")
        assertEquals(HonorWallSeasonMode.ACTIVE, active.mode)
        assertEquals("S3", active.title)
    }

    @Test
    fun historySeasonOptionsDedupePermanentSeasonHonors() {
        val options = HonorWallRules.historySeasonOptions(
            listOf(
                honorItem(id = 1L, sourceType = "season", sourceRefId = 3L, sourceRefName = "S3"),
                honorItem(id = 2L, sourceType = "season", sourceRefId = 3L, sourceRefName = "S3"),
                honorItem(id = 3L, sourceType = "tournament", sourceRefId = 9L, sourceRefName = "城市杯"),
            ),
        )

        assertEquals(listOf(HonorWallSeasonOption(id = 3L, label = "S3")), options)
    }

    @Test
    fun rolloverModalExplainsAutomaticSeasonTransition() {
        val rollover = notification(
            id = 9L,
            data = """{"from_season_id":3,"from_season_name":"S3","to_season_id":4,"to_season_name":"S4","challenge_archived_count":3,"challenge_completed_count":2,"season_title_count":1,"intermission":false}""",
        )
        val modal = HonorWallRules.seasonRollover(rollover)
        assertEquals("S4 已开启", modal.title)
        assertTrue(modal.content.contains("S3 已归档"))
        assertTrue(modal.content.contains("S4 已自动开启"))
        assertTrue(modal.content.contains("生涯成就保持不变"))

        val intermission = HonorWallRules.seasonRollover(
            notification(id = 10L, data = """{"from_season_name":"S3","to_season_id":0,"intermission":true}"""),
        )
        assertEquals("S3 已结算", intermission.title)
        assertTrue(intermission.content.contains("赛季间歇期"))
        assertFalse(intermission.content.contains("S4"))
    }

    @Test
    fun rolloverOffersReviewOnlyForReportTargets() {
        val report = notification(
            id = 21L,
            data = """{"from_season_id":3,"from_season_name":"S3","to_season_id":4,"to_season_name":"S4","url":"/subPages/season/report?id=3&game_type=1"}""",
        )
        val review = HonorWallRules.seasonRollover(report)
        assertEquals("查看回顾", review.confirmText)
        assertEquals("知道了", review.cancelText)
        assertTrue(review.showCancel)
        assertEquals("/subPages/season/report?id=3&game_type=1", review.reportUrl)

        val withoutNavigation = HonorWallRules.seasonRollover(report, allowReport = false)
        assertFalse(withoutNavigation.showCancel)
        assertEquals("知道了", withoutNavigation.confirmText)
        assertEquals("", withoutNavigation.reportUrl)

        val legacy = HonorWallRules.seasonRollover(
            notification(id = 22L, data = """{"from_season_name":"S2","to_season_id":3,"url":"/subPages/achievement/index?tab=season"}"""),
        )
        assertFalse(legacy.showCancel)
        assertEquals("", legacy.reportUrl)
    }

    @Test
    fun latestUnreadRolloverSelectionIgnoresReadAndUnrelatedNotifications() {
        val latest = HonorWallRules.latestUnreadSeasonRollover(
            listOf(
                notification(id = 1L, isRead = true, createdAt = "2026-07-01"),
                notification(id = 2L, type = "match_result", createdAt = "2026-08-01"),
                notification(id = 3L, createdAt = "2026-07-02"),
                notification(id = 4L, createdAt = "2026-07-03"),
            ),
        )
        assertEquals(4L, latest?.id)
    }

    @Test
    fun routeQueryPreservesFriendAndGameTypeContext() {
        assertEquals(
            mapOf(
                "game_type" to "4",
                "tab" to "history",
                "user_id" to "18",
                "history_season_id" to "3",
            ),
            HonorWallRules.routeQuery(userId = 18L, gameType = 4, tab = HonorWallTab.HISTORY, historySeasonId = 3L),
        )
        assertEquals(mapOf("game_type" to "3", "tab" to "career"), HonorWallRules.routeQuery())
    }

    @Test
    fun loadErrorsAreClassifiedByRequestCategory() {
        val network = HonorWallRules.loadError(category = LoadFailure.Category.NETWORK)
        assertEquals(HonorWallLoadErrorKind.NETWORK, network.kind)
        assertEquals("荣誉墙暂时没加载出来", network.title)
        assertTrue(network.description.contains("请检查网络"))
        assertTrue(network.showRetry)

        val permission = HonorWallRules.loadError(category = LoadFailure.Category.PERMISSION)
        assertEquals(HonorWallLoadErrorKind.PERMISSION, permission.kind)
        assertFalse(permission.showRetry)
        assertFalse(permission.description.contains("网络"))

        val server = HonorWallRules.loadError(category = LoadFailure.Category.SERVER)
        assertEquals(HonorWallLoadErrorKind.SERVER, server.kind)
        assertFalse(server.description.contains("网络"))
        assertTrue(server.showRetry)

        val business = HonorWallRules.loadError(category = LoadFailure.Category.BUSINESS)
        assertEquals(HonorWallLoadErrorKind.SERVER, business.kind)
        assertFalse(business.description.contains("网络"))

        val session = HonorWallRules.loadError(category = LoadFailure.Category.SESSION)
        assertEquals(HonorWallLoadErrorKind.SESSION, session.kind)
        assertFalse(session.showRetry)
        assertFalse(session.description.contains("网络"))
    }

    private fun def(
        id: Long,
        gameType: Int,
        progress: Int,
        threshold: Int,
        unlocked: Boolean = false,
    ): AchievementDef = AchievementDef(
        id = id,
        key = "k$id",
        name = "成就 $id",
        description = "",
        icon = "",
        category = "wins",
        gameType = gameType,
        rewardTitleName = null,
        threshold = threshold,
        progress = progress,
        unlocked = unlocked,
        unlockedAt = null,
    )

    private fun challenge(key: String): SeasonChallengeInfo =
        SeasonChallengeInfo(key = key, name = "挑战", description = "描述", threshold = 0, progress = 0, completed = false)

    private fun season(seasonId: Long, seasonName: String): HonorWallSeasonInfo = HonorWallSeasonInfo(
        seasonId = seasonId,
        seasonName = seasonName,
        startDate = "2026-07-01 00:00:00",
        endDate = "2026-09-30 23:59:59",
        status = 1,
        gameType = 3,
        challenges = emptyList(),
    )

    private fun honorItem(
        id: Long,
        name: String = "荣誉",
        description: String = "描述",
        icon: String = "",
        sourceType: String = "achievement",
        sourceRefId: Long? = null,
        sourceRefName: String? = null,
        rewardTitleName: String? = null,
    ): HonorItem = HonorItem(
        id = id,
        type = "achievement",
        name = name,
        description = description,
        icon = icon,
        sourceType = sourceType,
        sourceRefId = sourceRefId,
        sourceRefName = sourceRefName,
        rewardTitleName = rewardTitleName,
        earnedAt = "2026-09-01 12:00:00",
    )

    private fun notification(
        id: Long,
        type: String = "season_rollover",
        isRead: Boolean = false,
        createdAt: String = "2026-07-03 10:00:00",
        data: String = "{}",
    ): NotificationInfo = NotificationInfo(
        id = id,
        type = type,
        title = "赛季结算",
        content = "S3 已结算",
        data = data,
        isRead = isRead,
        createdAt = createdAt,
    )
}
