package cn.dianzaozao.zhuifen

import androidx.compose.ui.test.junit4.createComposeRule
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.GearBrandInfo
import cn.dianzaozao.zhuifen.core.domain.GearDefaultInfo
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearMineResponse
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.achievement.AchievementDef
import cn.dianzaozao.zhuifen.features.achievement.AchievementDetailModel
import cn.dianzaozao.zhuifen.features.achievement.AchievementDetailScreen
import cn.dianzaozao.zhuifen.features.achievement.HonorItem
import cn.dianzaozao.zhuifen.features.achievement.HonorWallHistory
import cn.dianzaozao.zhuifen.features.achievement.HonorWallModel
import cn.dianzaozao.zhuifen.features.achievement.HonorWallProfile
import cn.dianzaozao.zhuifen.features.achievement.HonorWallResponse
import cn.dianzaozao.zhuifen.features.achievement.HonorWallScreen
import cn.dianzaozao.zhuifen.features.achievement.HonorWallSeasonInfo
import cn.dianzaozao.zhuifen.features.achievement.HonorWallSummary
import cn.dianzaozao.zhuifen.features.achievement.HonorWallTab
import cn.dianzaozao.zhuifen.features.achievement.SeasonChallengeInfo
import cn.dianzaozao.zhuifen.features.achievement.TitleInfo
import cn.dianzaozao.zhuifen.features.gear.GearAddModel
import cn.dianzaozao.zhuifen.features.gear.GearAddScreen
import cn.dianzaozao.zhuifen.features.gear.GearCategory
import cn.dianzaozao.zhuifen.features.gear.GearFriendModel
import cn.dianzaozao.zhuifen.features.gear.GearFriendScreen
import cn.dianzaozao.zhuifen.features.gear.GearIndexModel
import cn.dianzaozao.zhuifen.features.gear.GearIndexScreen
import cn.dianzaozao.zhuifen.features.gear.GearItemModel
import cn.dianzaozao.zhuifen.features.gear.GearItemScreen
import cn.dianzaozao.zhuifen.features.gear.GearItemStatus
import cn.dianzaozao.zhuifen.features.gear.GearSlot
import cn.dianzaozao.zhuifen.features.gear.GearStore
import cn.dianzaozao.zhuifen.features.season.SeasonHistoryItem
import cn.dianzaozao.zhuifen.features.season.SeasonHistoryModel
import cn.dianzaozao.zhuifen.features.season.SeasonHistoryRules
import cn.dianzaozao.zhuifen.features.season.SeasonHistoryScreen
import cn.dianzaozao.zhuifen.features.season.SeasonInfo
import cn.dianzaozao.zhuifen.features.season.SeasonLeaderboardItem
import cn.dianzaozao.zhuifen.features.season.SeasonModel
import cn.dianzaozao.zhuifen.features.season.SeasonRecordInfo
import cn.dianzaozao.zhuifen.features.season.SeasonReportData
import cn.dianzaozao.zhuifen.features.season.SeasonReportModel
import cn.dianzaozao.zhuifen.features.season.SeasonReportScreen
import cn.dianzaozao.zhuifen.features.season.SeasonScreen
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import java.time.Instant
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
 * Phase 2B 全部 9 个页面的亮 / 暗双主题 JVM 快照测试，生成 18 张 PNG 至 `app/build/outputs/snapshots/`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)
class Phase2BSnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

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
    fun honorWallSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val activity = ActivityStore(session = session)
            val equippedTitle = TitleInfo(
                id = 101L,
                titleName = "八球宗师",
                source = "achievement",
                sourceType = "achievement",
                sourceRefId = 1002L,
                sourceRefName = "中式八球百胜",
                equipped = true,
                grantedAt = "2026-10-18 14:20:00",
                createdAt = "2026-10-18 14:20:00",
            )
            val wall = HonorWallResponse(
                success = true,
                seasonState = "active",
                viewerScope = "self",
                profile = HonorWallProfile(
                    userId = 8801L,
                    nickname = "阿追",
                    avatar = "",
                ),
                equippedTitle = equippedTitle,
                summary = HonorWallSummary(
                    careerUnlocked = 14,
                    careerTotal = 28,
                    universalUnlocked = 9,
                    universalTotal = 18,
                    specialtyGameType = 3,
                    specialtyUnlocked = 5,
                    specialtyTotal = 10,
                    seasonHonors = 3,
                    tournamentHonors = 1,
                ),
                recentHonors = listOf(
                    HonorItem(
                        id = 201L,
                        type = "season",
                        name = "S6 赛季前十",
                        description = "2026 秋季赛中式八球最终排名第 4 名",
                        icon = null,
                        sourceType = "season",
                        sourceRefId = 6L,
                        sourceRefName = "2026 秋季赛季",
                        rewardTitleName = "秋季劲旅",
                        earnedAt = "2026-11-30 23:59:59",
                    ),
                    HonorItem(
                        id = 202L,
                        type = "achievement",
                        name = "十连胜",
                        description = "在认证对局中达成 10 连胜",
                        icon = null,
                        sourceType = "achievement",
                        sourceRefId = 1003L,
                        sourceRefName = "十连胜",
                        rewardTitleName = "势如破竹",
                        earnedAt = "2026-11-12 21:10:00",
                    ),
                ),
                careerAchievements = listOf(
                    AchievementDef(
                        id = 1001L,
                        key = "match_100",
                        name = "百场老将",
                        description = "累计完成 100 场认证对局",
                        icon = "",
                        category = "match",
                        gameType = 0,
                        rewardTitleName = "百场老将",
                        threshold = 100,
                        progress = 100,
                        unlocked = true,
                        unlockedAt = "2026-09-20 18:30:00",
                    ),
                    AchievementDef(
                        id = 1002L,
                        key = "streak_10",
                        name = "连胜新星",
                        description = "连续赢下 10 场认证对局",
                        icon = "",
                        category = "streak",
                        gameType = 0,
                        rewardTitleName = "势如破竹",
                        threshold = 10,
                        progress = 8,
                        unlocked = false,
                        unlockedAt = null,
                    ),
                    AchievementDef(
                        id = 1003L,
                        key = "c8_wins_100",
                        name = "中式八球百胜",
                        description = "在中式八球模式累计获胜 100 场",
                        icon = "",
                        category = "wins",
                        gameType = 3,
                        rewardTitleName = "八球宗师",
                        threshold = 100,
                        progress = 100,
                        unlocked = true,
                        unlockedAt = "2026-10-18 14:20:00",
                    ),
                    AchievementDef(
                        id = 1004L,
                        key = "c8_clear_20",
                        name = "清台大师",
                        description = "中式八球累计炸清或接清 20 局",
                        icon = "",
                        category = "special",
                        gameType = 3,
                        rewardTitleName = "清台大师",
                        threshold = 20,
                        progress = 17,
                        unlocked = false,
                        unlockedAt = null,
                    ),
                ),
                currentSeason = HonorWallSeasonInfo(
                    seasonId = 7L,
                    seasonName = "2026 冬季赛季",
                    startDate = "2026-11-01",
                    endDate = "2027-01-31",
                    status = 1,
                    gameType = 3,
                    challenges = listOf(
                        SeasonChallengeInfo(
                            key = "season_matches_20",
                            name = "冬季活跃选手",
                            description = "本赛季完成 20 场对局",
                            threshold = 20,
                            progress = 18,
                            completed = false,
                        ),
                    ),
                ),
                history = HonorWallHistory(total = 3L),
            )
            val model = HonorWallModel.preloaded(
                session = session,
                wall = wall,
                gameType = 3,
                userId = 0L,
                tab = HonorWallTab.CAREER,
                titleList = listOf(equippedTitle),
            )

            captureLightAndDarkSnapshots(composeRule, "HonorWall") {
                HonorWallScreen(
                    session = session,
                    gameType = 3,
                    userId = null,
                    activity = activity,
                    navigator = AppNavigator(),
                    onBack = {},
                    model = model,
                    toast = ToastCenter(scope = toastScope),
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun achievementDetailSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val achievement = AchievementDef(
                id = 1003L,
                key = "c8_wins_100",
                name = "中式八球百胜",
                description = "在中式八球认证对局中累计获胜达到 100 场，展现稳定控台与决胜能力。",
                icon = "",
                category = "wins",
                gameType = 3,
                rewardTitleName = "八球宗师",
                threshold = 100,
                progress = 100,
                unlocked = true,
                unlockedAt = "2026-10-18 14:20:00",
            )
            val model = AchievementDetailModel.preloaded(
                session = session,
                achievementId = achievement.id,
                achievement = achievement,
            )

            captureLightAndDarkSnapshots(composeRule, "AchievementDetail") {
                AchievementDetailScreen(
                    session = session,
                    achievementId = achievement.id,
                    navigator = AppNavigator(),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun seasonSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val currentSeason = SeasonInfo(
                id = 7L,
                name = "2026 冬季赛季",
                startDate = "2026-11-01",
                endDate = "2027-01-31",
                startAt = "2026-11-01T00:00:00+08:00",
                endAtExclusive = "2027-02-01T00:00:00+08:00",
                status = 1,
                rankResetRatio = 0.5,
                qualifyMinMatches = 10,
                qualifyMinOpponents = 3,
            )
            val myRecord = SeasonRecordInfo(
                seasonId = 7L,
                seasonName = "2026 冬季赛季",
                startRankScore = 1320,
                endRankScore = 1485,
                peakRankScore = 1520,
                matchesPlayed = 18,
                wins = 13,
                finalRank = 4,
                distinctOpponents = 7,
                qualified = true,
            )
            val leaderboard = listOf(
                SeasonLeaderboardItem(
                    rank = 1,
                    userId = 9001L,
                    nickname = "台球老张",
                    avatar = "",
                    rankScore = 1690,
                    peakScore = 1715,
                    matchesPlayed = 28,
                    wins = 23,
                    qualified = true,
                ),
                SeasonLeaderboardItem(
                    rank = 2,
                    userId = 9002L,
                    nickname = "林峰",
                    avatar = "",
                    rankScore = 1625,
                    peakScore = 1640,
                    matchesPlayed = 24,
                    wins = 19,
                    qualified = true,
                ),
                SeasonLeaderboardItem(
                    rank = 3,
                    userId = 9003L,
                    nickname = "斯诺克阿明",
                    avatar = "",
                    rankScore = 1550,
                    peakScore = 1580,
                    matchesPlayed = 22,
                    wins = 16,
                    qualified = true,
                ),
                SeasonLeaderboardItem(
                    rank = 4,
                    userId = 8801L,
                    nickname = "阿追",
                    avatar = "",
                    rankScore = 1485,
                    peakScore = 1520,
                    matchesPlayed = 18,
                    wins = 13,
                    qualified = true,
                ),
                SeasonLeaderboardItem(
                    rank = 0,
                    userId = 9005L,
                    nickname = "新秀小周",
                    avatar = "",
                    rankScore = 1390,
                    peakScore = 1410,
                    matchesPlayed = 6,
                    wins = 4,
                    qualified = false,
                ),
            )
            val model = SeasonModel.preloaded(
                session = session,
                gameType = 3,
                season = currentSeason,
                seasonState = "active",
                myRecord = myRecord,
                leaderboard = leaderboard,
                myRank = 4,
                myRankAvailable = true,
                now = { fixedNow },
            )

            captureLightAndDarkSnapshots(composeRule, "Season") {
                SeasonScreen(
                    session = session,
                    navigator = AppNavigator(),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun seasonHistorySnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val historyItems = listOfNotNull(
                SeasonHistoryRules.row(
                    SeasonHistoryItem(
                        season = SeasonInfo(
                            id = 6L,
                            name = "2026 秋季赛季",
                            startDate = "2026-08-01",
                            endDate = "2026-10-31",
                            status = 2,
                            qualifyMinMatches = 10,
                            qualifyMinOpponents = 3,
                        ),
                        record = SeasonRecordInfo(
                            seasonId = 6L,
                            seasonName = "2026 秋季赛季",
                            startRankScore = 1260,
                            endRankScore = 1440,
                            peakRankScore = 1490,
                            matchesPlayed = 24,
                            wins = 16,
                            finalRank = 4,
                            distinctOpponents = 9,
                            qualified = true,
                        ),
                    ),
                    gameType = 3,
                ),
                SeasonHistoryRules.row(
                    SeasonHistoryItem(
                        season = SeasonInfo(
                            id = 5L,
                            name = "2026 夏季赛季",
                            startDate = "2026-05-01",
                            endDate = "2026-07-31",
                            status = 2,
                            qualifyMinMatches = 10,
                            qualifyMinOpponents = 3,
                        ),
                        record = SeasonRecordInfo(
                            seasonId = 5L,
                            seasonName = "2026 夏季赛季",
                            startRankScore = 1200,
                            endRankScore = 1260,
                            peakRankScore = 1285,
                            matchesPlayed = 7,
                            wins = 5,
                            finalRank = 0,
                            distinctOpponents = 4,
                            qualified = false,
                        ),
                    ),
                    gameType = 3,
                ),
                SeasonHistoryRules.row(
                    SeasonHistoryItem(
                        season = SeasonInfo(
                            id = 4L,
                            name = "2026 春季赛季",
                            startDate = "2026-02-01",
                            endDate = "2026-04-30",
                            status = 2,
                            qualifyMinMatches = 10,
                            qualifyMinOpponents = 3,
                        ),
                        record = null,
                    ),
                    gameType = 3,
                ),
            )
            val model = SeasonHistoryModel.preloaded(
                session = session,
                gameType = 3,
                items = historyItems,
                hasMore = false,
            )

            captureLightAndDarkSnapshots(composeRule, "SeasonHistory") {
                SeasonHistoryScreen(
                    session = session,
                    gameType = 3,
                    navigator = AppNavigator(),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun seasonReportSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val report = SeasonReportData(
                record = SeasonRecordInfo(
                    seasonId = 6L,
                    seasonName = "2026 秋季赛季",
                    startRankScore = 1260,
                    endRankScore = 1440,
                    peakRankScore = 1490,
                    matchesPlayed = 24,
                    wins = 16,
                    finalRank = 4,
                    distinctOpponents = 9,
                    qualified = true,
                ),
                rankTrend = listOf(1260, 1310, 1355, 1410, 1490, 1440),
                // winRateByType 契约值为各球种胜场数
                winRateByType = mapOf("3" to 11, "1" to 3, "4" to 2),
                topAchievements = listOf(
                    AchievementDef(
                        id = 1003L,
                        key = "c8_wins_100",
                        name = "中式八球百胜",
                        description = "在中式八球累计获胜 100 场",
                        icon = "",
                        category = "wins",
                        gameType = 3,
                        threshold = 100,
                        progress = 100,
                        unlocked = true,
                        unlockedAt = "2026-10-18 14:20:00",
                    ),
                    AchievementDef(
                        id = 1005L,
                        key = "streak_8",
                        name = "连战连捷",
                        description = "单赛季达成 8 连胜",
                        icon = "",
                        category = "streak",
                        gameType = 0,
                        threshold = 8,
                        progress = 8,
                        unlocked = true,
                        unlockedAt = "2026-10-02 22:15:00",
                    ),
                ),
            )
            val model = SeasonReportModel.preloaded(
                session = session,
                seasonId = 6L,
                gameType = 3,
                report = report,
            )

            captureLightAndDarkSnapshots(composeRule, "SeasonReport") {
                SeasonReportScreen(
                    session = session,
                    seasonId = 6L,
                    gameType = 3,
                    navigator = AppNavigator(),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun gearIndexSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val store = GearStore(session = session)
            val data = sampleGearMineResponse()
            val model = GearIndexModel.prefilled(
                session = session,
                store = store,
                data = data,
            )

            captureLightAndDarkSnapshots(composeRule, "GearIndex") {
                GearIndexScreen(
                    session = session,
                    store = store,
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun gearAddSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val store = GearStore(session = session)
            val brands = listOf(
                GearBrandInfo(id = 11L, name = "野豹"),
                GearBrandInfo(id = 12L, name = "奥秘"),
                GearBrandInfo(id = 13L, name = "波茨"),
                GearBrandInfo(id = 14L, name = "皮尔力"),
            )
            val houseCue = GearProductInfo(
                id = 9001L,
                category = GearCategory.CUE.rawValue,
                brandId = 0L,
                brandName = "",
                name = "球房公杆",
                house = true,
                cueStyle = "snooker",
            )
            val products = listOf(
                GearProductInfo(
                    id = 301L,
                    category = GearCategory.CUE.rawValue,
                    brandId = 11L,
                    brandName = "野豹",
                    name = "毒牙黑科技",
                    cueStyle = "snooker",
                    lengthMm = 1450,
                    weightG = 538,
                    tipDiameterMm = 11.5,
                ),
                GearProductInfo(
                    id = 302L,
                    category = GearCategory.CUE.rawValue,
                    brandId = 12L,
                    brandName = "奥秘",
                    name = "青龙经典",
                    cueStyle = "snooker",
                    lengthMm = 1450,
                    weightG = 524,
                    tipDiameterMm = 9.8,
                ),
                GearProductInfo(
                    id = 303L,
                    category = GearCategory.CUE.rawValue,
                    brandId = 14L,
                    brandName = "皮尔力",
                    name = "无极三代",
                    cueStyle = "pool",
                    lengthMm = 1473,
                    weightG = 545,
                    tipDiameterMm = 12.5,
                ),
            )
            val model = GearAddModel.prefilled(
                session = session,
                store = store,
                category = GearCategory.CUE,
                brands = brands,
                brandId = 0L,
                houseProduct = houseCue,
                products = products,
                hasMore = true,
            )

            captureLightAndDarkSnapshots(composeRule, "GearAdd") {
                GearAddScreen(
                    session = session,
                    store = store,
                    category = GearCategory.CUE.rawValue,
                    pickToken = null,
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun gearItemSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val store = GearStore(session = session)
            val data = sampleGearMineResponse()
            val model = GearItemModel.prefilled(
                session = session,
                store = store,
                itemId = 501L,
                data = data,
                justAdded = true,
            )

            captureLightAndDarkSnapshots(composeRule, "GearItem") {
                GearItemScreen(
                    session = session,
                    store = store,
                    itemId = 501L,
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun gearFriendSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val data = sampleGearMineResponse()
            val friendItems = data.items.filter { it.status == GearItemStatus.ACTIVE.rawValue }
            val model = GearFriendModel.prefilled(
                session = session,
                userId = 9002L,
                ownerName = "林峰",
                items = friendItems,
                defaults = data.defaults,
            )

            captureLightAndDarkSnapshots(composeRule, "GearFriend") {
                GearFriendScreen(
                    session = session,
                    userId = 9002L,
                    name = "林峰",
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    private fun sampleGearMineResponse(): GearMineResponse {
        val kamuiTip = GearProductInfo(
            id = 401L,
            category = GearCategory.TIP.rawValue,
            brandId = 21L,
            brandName = "卡姆",
            name = "黑卡姆 M",
        )
        val taomChalk = GearProductInfo(
            id = 402L,
            category = GearCategory.CHALK.rawValue,
            brandId = 22L,
            brandName = "TAOM",
            name = "V10 巧克",
        )
        val mainCueProduct = GearProductInfo(
            id = 301L,
            category = GearCategory.CUE.rawValue,
            brandId = 11L,
            brandName = "野豹",
            name = "毒牙黑科技",
            cueStyle = "snooker",
            lengthMm = 1450,
            weightG = 538,
            tipDiameterMm = 11.5,
        )
        val snookerCueProduct = GearProductInfo(
            id = 302L,
            category = GearCategory.CUE.rawValue,
            brandId = 12L,
            brandName = "奥秘",
            name = "青龙经典",
            cueStyle = "snooker",
            lengthMm = 1450,
            weightG = 524,
            tipDiameterMm = 9.8,
        )
        val breakCueProduct = GearProductInfo(
            id = 305L,
            category = GearCategory.BREAK_JUMP.rawValue,
            brandId = 14L,
            brandName = "皮尔力",
            name = "烈焰冲跳",
            roles = listOf("break", "jump"),
            lengthMm = 1470,
            weightG = 560,
            tipDiameterMm = 13.0,
        )
        val items = listOf(
            GearItemInfo(
                id = 501L,
                category = GearCategory.CUE.rawValue,
                status = GearItemStatus.ACTIVE.rawValue,
                brandName = "野豹",
                modelName = "毒牙黑科技",
                cueStyle = "snooker",
                product = mainCueProduct,
                tipProduct = kamuiTip,
                chalkProduct = taomChalk,
                createdAt = "2026-09-01T10:00:00+08:00",
            ),
            GearItemInfo(
                id = 502L,
                category = GearCategory.CUE.rawValue,
                status = GearItemStatus.ACTIVE.rawValue,
                brandName = "奥秘",
                modelName = "青龙经典",
                cueStyle = "snooker",
                product = snookerCueProduct,
                tipProduct = kamuiTip,
                createdAt = "2026-08-12T15:30:00+08:00",
            ),
            GearItemInfo(
                id = 503L,
                category = GearCategory.BREAK_JUMP.rawValue,
                status = GearItemStatus.ACTIVE.rawValue,
                brandName = "皮尔力",
                modelName = "烈焰冲跳",
                roles = listOf("break", "jump"),
                product = breakCueProduct,
                createdAt = "2026-10-05T19:00:00+08:00",
            ),
            GearItemInfo(
                id = 504L,
                category = GearCategory.CUE.rawValue,
                status = GearItemStatus.RETIRED.rawValue,
                unlisted = true,
                brandName = "老球杆",
                modelName = "入门枫木杆",
                cueStyle = "snooker",
                createdAt = "2025-11-10T11:20:00+08:00",
            ),
        )
        val defaults = listOf(
            GearDefaultInfo(gameType = 3, slot = GearSlot.CUE.rawValue, itemId = 501L),
            GearDefaultInfo(gameType = 3, slot = GearSlot.BREAK.rawValue, itemId = 503L),
            GearDefaultInfo(gameType = 1, slot = GearSlot.CUE.rawValue, itemId = 502L),
        )
        return GearMineResponse(
            success = true,
            maxItems = 30,
            items = items,
            defaults = defaults,
        )
    }
}
