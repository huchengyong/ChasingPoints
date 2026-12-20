package cn.dianzaozao.zhuifen

import androidx.compose.ui.test.junit4.createComposeRule
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.InMemoryGameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.h2h.H2HHistoryViewMode
import cn.dianzaozao.zhuifen.features.h2h.H2HOpponent
import cn.dianzaozao.zhuifen.features.h2h.H2HRecordModel
import cn.dianzaozao.zhuifen.features.h2h.H2HRecordScreen
import cn.dianzaozao.zhuifen.features.h2h.H2HStats
import cn.dianzaozao.zhuifen.features.match.history.HistorySection
import cn.dianzaozao.zhuifen.features.match.history.MatchHistoryModel
import cn.dianzaozao.zhuifen.features.match.history.MatchHistoryScreen
import cn.dianzaozao.zhuifen.features.match.history.MatchListItem
import cn.dianzaozao.zhuifen.features.member.MemberCenterModel
import cn.dianzaozao.zhuifen.features.member.MemberCenterScreen
import cn.dianzaozao.zhuifen.features.opponents.OpponentRecord
import cn.dianzaozao.zhuifen.features.opponents.OpponentRecordModel
import cn.dianzaozao.zhuifen.features.opponents.OpponentRecordScreen
import cn.dianzaozao.zhuifen.features.performance.PerformanceMatchItem
import cn.dianzaozao.zhuifen.features.performance.PerformanceModel
import cn.dianzaozao.zhuifen.features.performance.PerformanceMonthItem
import cn.dianzaozao.zhuifen.features.performance.PerformanceRating
import cn.dianzaozao.zhuifen.features.performance.PerformanceResponse
import cn.dianzaozao.zhuifen.features.performance.PerformanceScreen
import cn.dianzaozao.zhuifen.features.performance.PerformanceSummary
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueRewardStatus
import cn.dianzaozao.zhuifen.features.profile.MemberStatus
import cn.dianzaozao.zhuifen.features.profile.RankInfo
import cn.dianzaozao.zhuifen.features.profile.ReputationStatus
import cn.dianzaozao.zhuifen.features.profile.UserOverview
import cn.dianzaozao.zhuifen.features.rank.RankExplainModel
import cn.dianzaozao.zhuifen.features.rank.RankExplainScreen
import cn.dianzaozao.zhuifen.features.rank.RankItem
import cn.dianzaozao.zhuifen.features.rank.RankRulesMeta
import cn.dianzaozao.zhuifen.features.reputation.ReputationLog
import cn.dianzaozao.zhuifen.features.reputation.ReputationModel
import cn.dianzaozao.zhuifen.features.reputation.ReputationScreen
import cn.dianzaozao.zhuifen.features.stats.StatsDetailModel
import cn.dianzaozao.zhuifen.features.stats.StatsDetailScreen
import cn.dianzaozao.zhuifen.features.stats.StatsDurationStats
import cn.dianzaozao.zhuifen.features.stats.StatsGameTypeStats
import cn.dianzaozao.zhuifen.features.stats.StatsHighScoreRecord
import cn.dianzaozao.zhuifen.features.stats.StatsOpponentStrengthItem
import cn.dianzaozao.zhuifen.features.stats.StatsOverviewResponse
import cn.dianzaozao.zhuifen.features.stats.StatsTrendPoint
import cn.dianzaozao.zhuifen.features.vitalitychase.ChasePointLogItem
import cn.dianzaozao.zhuifen.features.vitalitychase.ChasePointWatermarkItem
import cn.dianzaozao.zhuifen.features.vitalitychase.ChasePointsAccountResponse
import cn.dianzaozao.zhuifen.features.vitalitychase.ChasePointsModel
import cn.dianzaozao.zhuifen.features.vitalitychase.ChasePointsScreen
import cn.dianzaozao.zhuifen.features.vitalitychase.ChaseRedeemTierItem
import cn.dianzaozao.zhuifen.features.vitalitychase.ReviveCardItem
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityCenterModel
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityCenterScreen
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityChaseRulesScreen
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityLogItem
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityStatusResponse
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 2A 全部 11 个页面的亮 / 暗双主题 JVM 快照测试，生成 22 张 PNG 至 `app/build/outputs/snapshots/`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)
class Phase2ASnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val shanghaiZone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val fixedNow: Instant = Instant.parse("2026-12-10T10:00:00Z")

    private fun newToastScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    private fun restoredSession(
        server: StubHttpServer,
        userId: Long = 8801L,
        nickname: String = "阿追",
    ): SessionStore {
        server.stub(
            "GET",
            "/api/user/info",
            StubHttpServer.json(
                AuthFixtures.userInfoResponseJson(
                    AuthFixtures.userInfoJson(id = userId, nickname = nickname),
                ),
            ),
        )
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        runBlocking { session.restore() }
        assertNotNull(session.currentIdentity)
        return session
    }

    @Test
    fun rankExplainSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val model = RankExplainModel.preloaded(
                session = session,
                gameType = 3,
                rankInfo = RankInfo(
                    level = 3,
                    name = "黄金",
                    icon = "",
                    rankScore = 1320,
                    totalWins = 30,
                    totalLosses = 10,
                    maxStreak = 6,
                    nextLevel = 4,
                    nextName = "铂金",
                    nextScore = 1500,
                    progress = 64,
                    placementRemaining = 0,
                    chaseLine = 1380,
                    chaseGap = 60,
                    chasePointsEnabled = true,
                ),
                rankList = listOf(
                    RankItem(level = 1, name = "青铜", icon = "", minScore = 0),
                    RankItem(level = 2, name = "白银", icon = "", minScore = 900),
                    RankItem(level = 3, name = "黄金", icon = "", minScore = 1200),
                    RankItem(level = 4, name = "铂金", icon = "", minScore = 1500),
                    RankItem(level = 5, name = "钻石", icon = "", minScore = 1800),
                    RankItem(level = 6, name = "王者", icon = "", minScore = 2100),
                ),
                rulesMeta = RankRulesMeta(rulesVersion = 2, rulesEffectiveAt = "2026-01-01T00:00:00Z"),
                nowMs = { fixedNow.toEpochMilli() },
            )
            captureLightAndDarkSnapshots(composeRule, "RankExplain") {
                RankExplainScreen(
                    session = session,
                    gameType = 3,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun reputationSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val model = ReputationModel.preloaded(
                session = session,
                status = ReputationStatus(
                    success = true,
                    score = 98,
                    status = "good",
                    statusText = "信誉良好",
                ),
                logs = listOf(
                    ReputationLog(
                        id = 1L,
                        matchId = 101L,
                        changeType = "reward",
                        changeTypeText = "完成对局",
                        reasonCode = "clean_match",
                        reasonText = "完整完赛无争议",
                        changeScore = 2,
                        beforeScore = 96,
                        afterScore = 98,
                        createdAt = "2026-12-09T20:15:00+08:00",
                    ),
                    ReputationLog(
                        id = 2L,
                        matchId = 99L,
                        changeType = "penalty",
                        changeTypeText = "超时扣分",
                        reasonCode = "finish_timeout",
                        reasonText = "确认赛果超时",
                        changeScore = -4,
                        beforeScore = 100,
                        afterScore = 96,
                        createdAt = "2026-12-07T18:30:00+08:00",
                    ),
                ),
            )
            captureLightAndDarkSnapshots(composeRule, "Reputation") {
                ReputationScreen(
                    session = session,
                    onOpenLogin = {},
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun memberCenterSnapshots() {
        val server = StubHttpServer()
        val scope = newToastScope()
        try {
            val session = restoredSession(server)
            val pref = InMemoryGameTypePreferenceStore(mapOf(8801L to 3))
            val model = MemberCenterModel.preloaded(
                session = session,
                gameTypePreference = pref,
                overview = UserOverview(
                    memberStatus = MemberStatus(
                        success = true,
                        isActive = true,
                        currentTime = "2026-12-10 18:00:00",
                        planCode = "monthly",
                        planName = "月卡",
                        memberExpiresAt = "2027-06-01 12:00:00",
                        growthLevel = 3,
                        growthPoints = 240,
                        todayGrowthCount = 2,
                        growthDailyCap = 5,
                        growthFrozen = false,
                        nextGrowthLevel = 4,
                        nextGrowthLevelPoints = 500,
                        remainingGrowthPoints = 260,
                    ),
                    favoriteVenueReward = FavoriteVenueRewardStatus(
                        success = true,
                        enabled = true,
                        popupEnabled = true,
                        rewardDays = 30,
                        newUserWindowDays = 7,
                        status = "not_started",
                    ),
                ),
                ranks = mapOf(
                    3 to RankInfo(level = 3, name = "黄金", rankScore = 1320),
                ),
                nowMs = { fixedNow.toEpochMilli() },
            )
            val navigator = AppNavigator()
            val toast = ToastCenter(scope)
            captureLightAndDarkSnapshots(composeRule, "MemberCenter") {
                MemberCenterScreen(
                    session = session,
                    gameTypePreference = pref,
                    navigator = navigator,
                    toast = toast,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun statsDetailSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val overview = StatsOverviewResponse(
                success = true,
                byGameType = listOf(
                    StatsGameTypeStats(
                        gameType = 3,
                        gameTypeName = "中式八球",
                        totalMatches = 86,
                        wins = 51,
                        losses = 35,
                        winRate = 59.3,
                        highestScore = 1480,
                    ),
                ),
                recentTrend = listOf(
                    StatsTrendPoint(matchId = 1L, matchTime = "2026-12-01T19:00:00+08:00", winRate = 52.0, result = 1),
                    StatsTrendPoint(matchId = 2L, matchTime = "2026-12-04T20:00:00+08:00", winRate = 56.0, result = 1),
                    StatsTrendPoint(matchId = 3L, matchTime = "2026-12-06T21:00:00+08:00", winRate = 54.0, result = 2),
                    StatsTrendPoint(matchId = 4L, matchTime = "2026-12-08T20:30:00+08:00", winRate = 58.0, result = 1),
                    StatsTrendPoint(matchId = 5L, matchTime = "2026-12-09T21:15:00+08:00", winRate = 59.3, result = 1),
                ),
                rankScoreTrend = listOf(
                    StatsTrendPoint(matchId = 1L, matchTime = "2026-12-01T19:00:00+08:00", winRate = 52.0, rankScore = 1240, result = 1),
                    StatsTrendPoint(matchId = 2L, matchTime = "2026-12-04T20:00:00+08:00", winRate = 56.0, rankScore = 1275, result = 1),
                    StatsTrendPoint(matchId = 3L, matchTime = "2026-12-06T21:00:00+08:00", winRate = 54.0, rankScore = 1260, result = 2),
                    StatsTrendPoint(matchId = 4L, matchTime = "2026-12-08T20:30:00+08:00", winRate = 58.0, rankScore = 1295, result = 1),
                    StatsTrendPoint(matchId = 5L, matchTime = "2026-12-09T21:15:00+08:00", winRate = 59.3, rankScore = 1320, result = 1),
                ),
                singleHighScores = listOf(
                    StatsHighScoreRecord(
                        matchId = 5L,
                        score = 11,
                        gameType = 3,
                        gameTypeName = "中式八球",
                        opponentName = "球友老周",
                        matchTime = "2026-12-09T21:15:00+08:00",
                    ),
                ),
                duration = StatsDurationStats(
                    averageSeconds = 2160,
                    fastestSeconds = 840,
                    longestSeconds = 4200,
                    totalMatches = 86,
                ),
                opponentStrength = listOf(
                    StatsOpponentStrengthItem(rankRange = "青铜-白银", matches = 20, wins = 15, winRate = 75.0),
                    StatsOpponentStrengthItem(rankRange = "黄金", matches = 46, wins = 27, winRate = 58.7),
                    StatsOpponentStrengthItem(rankRange = "铂金+", matches = 20, wins = 9, winRate = 45.0),
                ),
            )
            val model = StatsDetailModel(
                session = session,
                gameType = 3,
                now = { fixedNow },
                zoneId = shanghaiZone,
                initialOverview = overview,
                initialMonthKey = "2026-12",
            )
            val navigator = AppNavigator()
            captureLightAndDarkSnapshots(composeRule, "StatsDetail") {
                StatsDetailScreen(
                    session = session,
                    gameType = 3,
                    navigator = navigator,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun performanceSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val model = PerformanceModel(
                session = session,
                gameType = 3,
                initialData = PerformanceResponse(
                    success = true,
                    gameType = 3,
                    locked = false,
                    sampleCount = 24,
                    summary = PerformanceSummary(
                        wins = 16,
                        expectedWins = 13.2,
                        winsDiff = 2.8,
                        rating = PerformanceRating(rating = 1435),
                    ),
                    bestWin = PerformanceMatchItem(
                        matchId = 301L,
                        opponentName = "高手林峰",
                        opponentAvatar = "",
                        opponentBeforeScore = 1520,
                        expectedWinRate = 28.0,
                        playedAt = "2026-12-08T21:00:00+08:00",
                    ),
                    worstLoss = PerformanceMatchItem(
                        matchId = 289L,
                        opponentName = "球友小陈",
                        opponentAvatar = "",
                        opponentBeforeScore = 1180,
                        expectedWinRate = 68.0,
                        playedAt = "2026-12-03T19:30:00+08:00",
                    ),
                    months = listOf(
                        PerformanceMonthItem(month = "2026-07", sampleCount = 6, rating = PerformanceRating(1260), endRankScore = 1230),
                        PerformanceMonthItem(month = "2026-08", sampleCount = 8, rating = PerformanceRating(1310), endRankScore = 1265),
                        PerformanceMonthItem(month = "2026-09", sampleCount = 5, rating = PerformanceRating(1290), endRankScore = 1280),
                        PerformanceMonthItem(month = "2026-10", sampleCount = 9, rating = PerformanceRating(1365), endRankScore = 1310),
                        PerformanceMonthItem(month = "2026-11", sampleCount = 7, rating = PerformanceRating(1390), endRankScore = 1335),
                        PerformanceMonthItem(month = "2026-12", sampleCount = 6, rating = PerformanceRating(1435), endRankScore = 1380),
                    ),
                ),
            )
            val navigator = AppNavigator()
            captureLightAndDarkSnapshots(composeRule, "Performance") {
                PerformanceScreen(
                    session = session,
                    gameType = 3,
                    navigator = navigator,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun matchHistorySnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val model = runBlocking {
                MatchHistoryModel.prefilled(
                    session = session,
                    section = HistorySection.PARTICIPANT,
                    participantItems = listOf(
                        MatchListItem(
                            id = 501L,
                            opponentId = 102L,
                            gameType = 3,
                            gameTypeName = "中式八球",
                            opponentName = "球友老周",
                            opponentAvatar = "",
                            myScore = 7,
                            opponentScore = 4,
                            result = 1,
                            matchTime = "2026-12-09T20:30:00+08:00",
                        ),
                        MatchListItem(
                            id = 502L,
                            opponentId = 105L,
                            gameType = 2,
                            gameTypeName = "九球追分",
                            opponentName = "球友小陈",
                            opponentAvatar = "",
                            myScore = 42,
                            opponentScore = 50,
                            result = 2,
                            matchTime = "2026-12-08T19:15:00+08:00",
                        ),
                    ),
                )
            }
            val navigator = AppNavigator()
            captureLightAndDarkSnapshots(composeRule, "MatchHistory") {
                MatchHistoryScreen(
                    session = session,
                    navigator = navigator,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun opponentRecordSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val model = runBlocking {
                OpponentRecordModel.prefilled(
                    session = session,
                    items = listOf(
                        OpponentRecord(
                            id = 102L,
                            name = "球友老周",
                            avatar = "",
                            totalMatches = 18,
                            wins = 11,
                            losses = 7,
                            winRate = 61.1,
                            lastMatchAt = "2026-12-09T20:30:00+08:00",
                        ),
                        OpponentRecord(
                            id = 105L,
                            name = "球友小陈",
                            avatar = "",
                            totalMatches = 12,
                            wins = 5,
                            losses = 7,
                            winRate = 41.7,
                            lastMatchAt = "2026-12-08T19:15:00+08:00",
                        ),
                    ),
                    totalOpponents = 14,
                    totalWins = 51,
                )
            }
            val navigator = AppNavigator()
            captureLightAndDarkSnapshots(composeRule, "OpponentRecord") {
                OpponentRecordScreen(
                    session = session,
                    target = null,
                    navigator = navigator,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun h2hRecordSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val model = H2HRecordModel.prefilled(
                session = session,
                opponentId = 102L,
                opponentName = "球友老周",
                monthKey = "2026-12",
                opponent = H2HOpponent(id = 102L, name = "球友老周", avatar = ""),
                stats = H2HStats(
                    totalMatches = 18,
                    myWins = 11,
                    opponentWins = 7,
                    winRate = 61.1,
                    avgScoreDiff = 1.8,
                    maxWinStreak = 4,
                ),
                history = listOf(
                    MatchListItem(
                        id = 501L,
                        opponentId = 102L,
                        gameType = 3,
                        gameTypeName = "中式八球",
                        opponentName = "球友老周",
                        myScore = 7,
                        opponentScore = 4,
                        result = 1,
                        matchTime = "2026-12-09T20:30:00+08:00",
                    ),
                    MatchListItem(
                        id = 498L,
                        opponentId = 102L,
                        gameType = 3,
                        gameTypeName = "中式八球",
                        opponentName = "球友老周",
                        myScore = 5,
                        opponentScore = 7,
                        result = 2,
                        matchTime = "2026-12-05T21:10:00+08:00",
                    ),
                ),
                historyViewMode = H2HHistoryViewMode.CALENDAR,
                zoneId = shanghaiZone,
            )
            val navigator = AppNavigator()
            captureLightAndDarkSnapshots(composeRule, "H2HRecord") {
                H2HRecordScreen(
                    session = session,
                    targetUserId = 0L,
                    targetName = "",
                    targetAvatar = "",
                    opponentId = 102L,
                    opponentName = "球友老周",
                    navigator = navigator,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun vitalityCenterSnapshots() {
        val server = StubHttpServer()
        val scope = newToastScope()
        try {
            val session = restoredSession(server)
            val model = VitalityCenterModel(
                session = session,
                initialState = VitalityCenterModel.State(
                    status = VitalityStatusResponse(
                        success = true,
                        gateEnabled = true,
                        currentVitality = 2,
                        maxVitality = 3,
                        nextRefillAt = "2026-12-11T00:00:00+08:00",
                        isMember = true,
                        memberDailyCardEnabled = true,
                        memberDailyCardClaimed = false,
                        hasAvailableReviveCard = true,
                        availableReviveCards = 1,
                        cards = listOf(
                            ReviveCardItem(
                                id = 10L,
                                cardType = "member_daily",
                                sourceKey = "2026-12-10",
                                status = "available",
                                expiresAt = "2026-12-10T23:59:59+08:00",
                            ),
                        ),
                        checkinTodayDone = false,
                        checkinStreakDays = 2,
                        checkinTargetDays = 3,
                        checkinCardValidDays = 7,
                    ),
                    logs = listOf(
                        VitalityLogItem(
                            id = 1L,
                            bizType = "match_loss",
                            changeAmount = -1,
                            balanceAfter = 2,
                            remark = "中式八球排位负场",
                            bizDate = "2026-12-10",
                            createdAt = "2026-12-10T15:20:00+08:00",
                        ),
                    ),
                    logsTotal = 1L,
                ),
            )
            val navigator = AppNavigator()
            val toast = ToastCenter(scope)
            captureLightAndDarkSnapshots(composeRule, "VitalityCenter") {
                VitalityCenterScreen(
                    session = session,
                    navigator = navigator,
                    toast = toast,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun chasePointsSnapshots() {
        val server = StubHttpServer()
        val scope = newToastScope()
        try {
            val session = restoredSession(server)
            val model = ChasePointsModel(
                session = session,
                initialState = ChasePointsModel.State(
                    account = ChasePointsAccountResponse(
                        success = true,
                        enabled = true,
                        availablePoints = 520,
                        pendingPoints = 45,
                        frozen = false,
                        currentSeasonId = 12L,
                        currentSeasonName = "S12 冬季赛",
                        watermarks = listOf(
                            ChasePointWatermarkItem(
                                gameType = 3,
                                gameTypeName = "中式八球",
                                baselineScore = 1200,
                                watermarkScore = 1450,
                                currentScore = 1410,
                                gap = 40,
                            ),
                            ChasePointWatermarkItem(
                                gameType = 2,
                                gameTypeName = "九球追分",
                                baselineScore = 1000,
                                watermarkScore = 1120,
                                currentScore = 1120,
                                gap = 0,
                            ),
                        ),
                    ),
                    tiers = listOf(
                        ChaseRedeemTierItem(
                            code = "vip_7d",
                            name = "7天会员",
                            pointsCost = 300,
                            memberDays = 7,
                            enabled = true,
                        ),
                        ChaseRedeemTierItem(
                            code = "vip_30d",
                            name = "30天会员",
                            pointsCost = 1000,
                            memberDays = 30,
                            enabled = true,
                        ),
                    ),
                    logs = listOf(
                        ChasePointLogItem(
                            id = 1L,
                            bizType = "voucher_approve",
                            availableChange = 40,
                            pendingChange = -40,
                            availableAfter = 520,
                            pendingAfter = 45,
                            remark = "中式八球新高核验通过",
                            bizDate = "2026-12-09",
                            createdAt = "2026-12-09T22:00:00+08:00",
                        ),
                    ),
                    logsTotal = 1L,
                ),
            )
            val navigator = AppNavigator()
            val toast = ToastCenter(scope)
            captureLightAndDarkSnapshots(composeRule, "ChasePoints") {
                ChasePointsScreen(
                    session = session,
                    navigator = navigator,
                    toast = toast,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            scope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun vitalityChaseRulesSnapshots() {
        captureLightAndDarkSnapshots(composeRule, "VitalityChaseRules") {
            VitalityChaseRulesScreen(onBack = {})
        }
    }
}
