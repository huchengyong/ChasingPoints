package cn.dianzaozao.zhuifen.features.home

import cn.dianzaozao.zhuifen.app.ChallengeInfo
import cn.dianzaozao.zhuifen.app.CurrentMatchInfo
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.session.UserInfo
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueRewardStatus
import cn.dianzaozao.zhuifen.features.ranking.LeaderboardItem
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首页纯规则测试，1:1 对齐 iOS `HomeRulesTests.swift` 与小程序 `home-index.test.mjs`。
 */
class HomeRulesTest {

    private val shanghai: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun localIso(y: Int, m: Int, d: Int, h: Int, min: Int = 0): String {
        val instant = LocalDateTime.of(y, m, d, h, min, 0).atZone(shanghai).toInstant()
        return AppFormat.formatIso8601(instant, zoneId = shanghai)
    }

    private fun sampleUser(id: Long = 1L, nickname: String = "测试用户", avatar: String = ""): UserInfo =
        UserInfo(
            id = id,
            phone = "13800138000",
            nickname = nickname,
            avatar = avatar,
            status = 1,
            createdAt = "2026-01-01T00:00:00+08:00",
        )

    private fun sampleMatch(
        id: Long = 1L,
        viewerRole: String? = "player1",
        matchMode: String? = "ranked",
        finishState: String? = null,
        durationSeconds: Long = 600L,
        myScore: Int = 3,
        opponentScore: Int = 1,
        player1Id: Long = 11L,
        player1Name: String = "我",
        player2Id: Long = 22L,
        player2Name: String = "对手",
        opponentId: Long? = 22L,
        opponentName: String = "对手",
        gameTypeName: String = "中式八球",
    ): CurrentMatchInfo = CurrentMatchInfo(
        id = id,
        gameType = 3,
        gameTypeName = gameTypeName,
        gameMode = "standard",
        matchMode = matchMode,
        finishState = finishState,
        viewerRole = viewerRole,
        player1Id = player1Id,
        player1Name = player1Name,
        player1Avatar = "",
        player2Id = player2Id,
        player2Name = player2Name,
        player2Avatar = "",
        opponentId = opponentId,
        opponentName = opponentName,
        opponentAvatar = "",
        myScore = myScore,
        opponentScore = opponentScore,
        currentRound = 1,
        serverRevision = 1L,
        matchTime = "2026-08-25T12:00:00+08:00",
        durationSeconds = durationSeconds,
    )

    private fun sampleChallenge(
        id: Long = 3L,
        fromUserId: Long = 2L,
        fromNickname: String = "甲",
        toUserId: Long = 1L,
        toNickname: String = "我",
        status: Int = 0,
        matchId: Long? = null,
        waitingUserId: Long? = null,
        scheduledStartAt: String? = localIso(2026, 8, 25, 16),
        scheduledEndAt: String? = localIso(2026, 8, 25, 17),
        matchMode: String? = "ranked",
        gameType: Int = 3,
    ): ChallengeInfo = ChallengeInfo(
        id = id,
        matchId = matchId,
        fromUserId = fromUserId,
        fromNickname = fromNickname,
        fromAvatar = "",
        toUserId = toUserId,
        toNickname = toNickname,
        toAvatar = "",
        gameType = gameType,
        matchMode = matchMode,
        message = "",
        status = status,
        waitingUserId = waitingUserId,
        scheduledStartAt = scheduledStartAt,
        scheduledEndAt = scheduledEndAt,
        createdAt = "2026-08-25T10:00:00+08:00",
    )

    @Test
    fun greetingFollowsLocalTimeOfDay() {
        assertEquals("夜深了", HomeRules.greeting(hour = 0))
        assertEquals("夜深了", HomeRules.greeting(hour = 2))
        assertEquals("夜深了", HomeRules.greeting(hour = 4))
        assertEquals("早上好", HomeRules.greeting(hour = 5))
        assertEquals("早上好", HomeRules.greeting(hour = 7))
        assertEquals("中午好", HomeRules.greeting(hour = 12))
        assertEquals("下午好", HomeRules.greeting(hour = 15))
        assertEquals("晚上好", HomeRules.greeting(hour = 21))
        assertEquals("晚上好", HomeRules.greeting(hour = 23))
    }

    @Test
    fun formatDurationCoversSecondsMinutesHoursAndDays() {
        assertEquals("0分", HomeRules.formatDuration(0L))
        assertEquals("45秒", HomeRules.formatDuration(45L))
        assertEquals("12分", HomeRules.formatDuration(720L))
        assertEquals("1小时1分", HomeRules.formatDuration(3660L))
        assertEquals("2小时", HomeRules.formatDuration(7200L))
        assertEquals("1天1小时", HomeRules.formatDuration(90_000L))
        assertEquals("2天", HomeRules.formatDuration(172_800L))
    }

    @Test
    fun ongoingMatchCardKeepsFixedPlayerOrderAndMarksViewer() {
        val card = HomeRules.ongoingMatchCard(
            match = sampleMatch(
                id = 31L,
                viewerRole = "player2",
                durationSeconds = 720L,
                myScore = 3,
                opponentScore = 5,
                player1Name = "选手甲",
                player2Name = "选手乙",
            ),
            currentUser = sampleUser(id = 22L, nickname = "选手乙"),
        )

        assertEquals(31L, card?.id)
        assertEquals("进行中", card?.statusText)
        assertEquals("中式八球 · 排位", card?.metaText)
        assertEquals("12分", card?.durationText)
        assertEquals("继续对局", card?.actionLabel)
        assertEquals(
            listOf(
                listOf("选手甲", "5", "false"),
                listOf("选手乙", "3", "true"),
            ),
            card?.players?.map { listOf(it.name, it.score.toString(), it.isMe.toString()) },
        )
    }

    @Test
    fun ongoingMatchCardCoversRefereeAndPendingConfirmation() {
        val referee = HomeRules.ongoingMatchCard(
            match = sampleMatch(id = 7L, viewerRole = "referee", myScore = 2, opponentScore = 1),
            currentUser = sampleUser(id = 99L, nickname = "裁判"),
        )
        assertEquals("执裁中", referee?.statusText)
        assertEquals("进入裁判记分", referee?.actionLabel)
        assertEquals(listOf(false, false), referee?.players?.map { it.isMe })

        val pending = HomeRules.ongoingMatchCard(
            match = sampleMatch(
                id = 8L,
                matchMode = "practice",
                finishState = "pending_confirmation",
                player1Name = "",
                player2Name = "",
                opponentName = "",
                gameTypeName = "",
            ),
            currentUser = null,
        )
        assertEquals(true, pending?.isPending)
        assertEquals("待确认结束", pending?.statusText)
        assertEquals("处理结束确认", pending?.actionLabel)
        assertEquals("台球 · 练习", pending?.metaText)

        assertNull(HomeRules.ongoingMatchCard(null, currentUser = null))
    }

    @Test
    fun ongoingMatchCardFillsMissingNamesByViewerRole() {
        val player2 = HomeRules.ongoingMatchCard(
            match = sampleMatch(
                viewerRole = "player2",
                player1Name = "",
                player2Name = "",
                opponentName = "",
            ),
            currentUser = sampleUser(id = 22L, nickname = "我"),
        )
        assertEquals(listOf("玩家1", "我"), player2?.players?.map { it.name })

        val player1 = HomeRules.ongoingMatchCard(
            match = sampleMatch(
                viewerRole = "player1",
                player1Name = "",
                player2Name = "",
                opponentName = "老王",
            ),
            currentUser = sampleUser(id = 1L, nickname = "甲"),
        )
        assertEquals(listOf("甲", "老王"), player1?.players?.map { it.name })
    }

    @Test
    fun challengeQuickCardFlagsChallengesThatWaitOnMe() {
        val card = HomeRules.challengeQuickCard(
            challenge = sampleChallenge(
                id = 5L,
                fromUserId = 7L,
                fromNickname = "阿杰",
                toUserId = 18L,
                status = 1,
                waitingUserId = 7L,
                scheduledStartAt = localIso(2026, 8, 25, 16),
                scheduledEndAt = localIso(2026, 8, 25, 17),
            ),
            userId = 18L,
            serverTime = localIso(2026, 8, 25, 12),
            zoneId = shanghai,
        )

        assertEquals("对方已进入，等你开始", card?.title)
        assertEquals(true, card?.needsAction)
        assertEquals("阿杰 · 中式八球 · 排位 · 今天 16:00—17:00", card?.subText)
        assertEquals("查看", card?.actionLabel)
        assertEquals(0L, card?.matchId)
        assertEquals(5L, card?.challengeId)
    }

    @Test
    fun challengeQuickCardCoversSentReceivedAndStarted() {
        val serverTime = localIso(2026, 8, 25, 12)
        val sent = HomeRules.challengeQuickCard(
            challenge = sampleChallenge(
                id = 6L,
                fromUserId = 18L,
                toNickname = "球友 B",
                status = 0,
                scheduledStartAt = null,
                scheduledEndAt = null,
                matchMode = "practice",
                gameType = 2,
            ),
            userId = 18L,
            serverTime = serverTime,
            zoneId = shanghai,
        )
        assertEquals("等待对方回应", sent?.title)
        assertEquals(false, sent?.needsAction)
        assertEquals("球友 B · 九球追分 · 练习", sent?.subText)

        val received = HomeRules.challengeQuickCard(
            challenge = sampleChallenge(
                id = 7L,
                fromUserId = 9L,
                fromNickname = "老王",
                status = 0,
                scheduledStartAt = null,
                scheduledEndAt = null,
            ),
            userId = 18L,
            serverTime = serverTime,
            zoneId = shanghai,
        )
        assertEquals("收到约球邀请", received?.title)
        assertEquals(true, received?.needsAction)

        val started = HomeRules.challengeQuickCard(
            challenge = sampleChallenge(
                id = 8L,
                fromUserId = 18L,
                status = 6,
                matchId = 42L,
                scheduledStartAt = null,
                scheduledEndAt = null,
            ),
            userId = 18L,
            serverTime = serverTime,
            zoneId = shanghai,
        )
        assertEquals(42L, started?.matchId)
        assertEquals(8L, started?.challengeId)
        assertEquals("继续对局", started?.actionLabel)

        assertNull(HomeRules.challengeQuickCard(null, userId = 18L, serverTime = "", zoneId = shanghai))
        assertNull(
            HomeRules.challengeQuickCard(
                sampleChallenge(id = 9L, status = 4),
                userId = 18L,
                serverTime = "",
                zoneId = shanghai,
            ),
        )
    }

    @Test
    fun challengeDayLabelFollowsServerDateAcrossMidnightAndYears() {
        assertEquals("今天", HomeRules.challengeDayLabel(localIso(2026, 8, 25, 16), localIso(2026, 8, 25, 21), shanghai))
        assertEquals("昨天", HomeRules.challengeDayLabel(localIso(2026, 8, 25, 23), localIso(2026, 8, 26, 0, 30), shanghai))
        assertEquals("明天", HomeRules.challengeDayLabel(localIso(2026, 8, 26, 10), localIso(2026, 8, 25, 12), shanghai))
        assertEquals("8月27日", HomeRules.challengeDayLabel(localIso(2026, 8, 27, 10), localIso(2026, 8, 25, 12), shanghai))
        assertEquals("8月25日", HomeRules.challengeDayLabel(localIso(2026, 8, 25, 10), localIso(2026, 8, 27, 12), shanghai))
        assertEquals("2025年12月31日", HomeRules.challengeDayLabel(localIso(2025, 12, 31, 10), localIso(2027, 1, 2, 12), shanghai))
    }

    @Test
    fun challengeScheduleComposesDayAndHourRange() {
        val today = sampleChallenge(
            scheduledStartAt = localIso(2026, 8, 25, 16),
            scheduledEndAt = localIso(2026, 8, 25, 17),
        )
        assertEquals(
            "今天 16:00—17:00",
            HomeRules.challengeSchedule(today, serverTime = localIso(2026, 8, 25, 12), zoneId = shanghai),
        )

        val yesterday = sampleChallenge(
            scheduledStartAt = localIso(2026, 8, 25, 23),
            scheduledEndAt = localIso(2026, 8, 26, 1),
        )
        assertEquals(
            "昨天 23:00—次日 01:00",
            HomeRules.challengeSchedule(yesterday, serverTime = localIso(2026, 8, 26, 0, 30), zoneId = shanghai),
        )
    }

    @Test
    fun myRankingLineCoversRankedAndUnrankedViewers() {
        val ranked = LeaderboardItem(
            rank = 128,
            userId = 1L,
            nickname = "球手",
            avatar = "",
            rankLevel = 3,
            rankName = "黄金",
            rankScore = 1320,
            winRate = 50,
            vipLevel = 0,
        )
        assertEquals("第 128 名 · 黄金 · 1320 分", HomeRules.myRankingText(ranked))
        assertEquals(
            "暂未上榜，打一场排位赛开始积分",
            HomeRules.myRankingText(LeaderboardItem(rank = 0, userId = 1L)),
        )
        assertEquals("暂未上榜，打一场排位赛开始积分", HomeRules.myRankingText(null))
    }

    @Test
    fun nearbyVenueParamsUseFiveKmAndThreeCardLimit() {
        assertEquals(5000, HomeRules.NEARBY_RADIUS_METERS)
        assertEquals(3, HomeRules.NEARBY_LIMIT)
        assertEquals(
            HomeNearbyVenueParams(latitude = 22.5431, longitude = 114.0579, radius = 5000, limit = 3),
            HomeRules.nearbyVenueParams(Coordinate(latitude = 22.5431, longitude = 114.0579)),
        )
    }

    @Test
    fun nearbyVenueParamsRejectMissingCoordinates() {
        assertNull(HomeRules.nearbyVenueParams(Coordinate(latitude = 0.0, longitude = 114.0579)))
        assertNull(HomeRules.nearbyVenueParams(Coordinate(latitude = 22.5431, longitude = 0.0)))
        assertNull(HomeRules.nearbyVenueParams(null))
    }

    @Test
    fun venueDistanceKeepsHomeCardsCompact() {
        assertEquals("860m", HomeRules.venueDistance(860.0))
        assertEquals("1.3km", HomeRules.venueDistance(1260.0))
        assertEquals("", HomeRules.venueDistance(0.0))
        assertEquals("", HomeRules.venueDistance(null))
    }

    @Test
    fun venueEmptyActionMentionsMemberRewardOnlyWhenClaimable() {
        val claimable = FavoriteVenueRewardStatus(
            success = true,
            enabled = true,
            popupEnabled = true,
            rewardDays = 30,
            newUserWindowDays = 7,
            status = "not_started",
        )
        val disabled = FavoriteVenueRewardStatus(
            success = true,
            enabled = false,
            popupEnabled = true,
            rewardDays = 30,
            newUserWindowDays = 7,
            status = "not_started",
        )
        val granted = FavoriteVenueRewardStatus(
            success = true,
            enabled = true,
            popupEnabled = true,
            rewardDays = 30,
            newUserWindowDays = 7,
            status = "reward_granted",
        )
        val claimableAction = HomeVenueEmptyAction(
            text = "添加球馆领取VIP",
            desc = "审核通过后 VIP 自动到账",
        )
        val defaultAction = HomeVenueEmptyAction(
            text = "添加球馆",
            desc = "审核通过后会展示给附近球友",
        )

        assertEquals(claimableAction, HomeRules.venueEmptyAction(claimable))
        assertEquals(defaultAction, HomeRules.venueEmptyAction(disabled))
        assertEquals(defaultAction, HomeRules.venueEmptyAction(granted))
        assertEquals(defaultAction, HomeRules.venueEmptyAction(null))
    }

    @Test
    fun nearbyRelocatesOnlyFirstTimeAfterIntervalOrForced() {
        val now = Instant.ofEpochSecond(1_000_000L)
        assertTrue(HomeRules.shouldReloadNearby(force = false, lastAttemptAt = null, now = now))
        assertFalse(
            HomeRules.shouldReloadNearby(
                force = false,
                lastAttemptAt = now.minusSeconds(1L),
                now = now,
            ),
        )
        assertTrue(
            HomeRules.shouldReloadNearby(
                force = false,
                lastAttemptAt = now.minusMillis(HomeRules.NEARBY_REFRESH_INTERVAL_MS),
                now = now,
            ),
        )
        assertTrue(HomeRules.shouldReloadNearby(force = true, lastAttemptAt = now, now = now))
    }
}
