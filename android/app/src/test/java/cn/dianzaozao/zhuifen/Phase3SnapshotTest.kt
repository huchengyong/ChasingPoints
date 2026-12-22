package cn.dianzaozao.zhuifen

import androidx.compose.ui.test.junit4.createComposeRule
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.home.HomeModel
import cn.dianzaozao.zhuifen.features.home.HomeScreen
import cn.dianzaozao.zhuifen.features.home.HomeSectionPhase
import cn.dianzaozao.zhuifen.features.news.EventNewsFilter
import cn.dianzaozao.zhuifen.features.news.EventNewsItem
import cn.dianzaozao.zhuifen.features.news.EventNewsMatchInfo
import cn.dianzaozao.zhuifen.features.news.EventNewsView
import cn.dianzaozao.zhuifen.features.news.NewsDetailScreen
import cn.dianzaozao.zhuifen.features.news.NewsHomeScreen
import cn.dianzaozao.zhuifen.features.news.SaiXunCalendar
import cn.dianzaozao.zhuifen.features.news.SaiXunDetailModel
import cn.dianzaozao.zhuifen.features.news.SaiXunListModel
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueRewardStatus
import cn.dianzaozao.zhuifen.features.ranking.LeaderboardItem
import cn.dianzaozao.zhuifen.features.ranking.RankingModel
import cn.dianzaozao.zhuifen.features.ranking.RankingScreen
import cn.dianzaozao.zhuifen.features.rules.GlossaryItem
import cn.dianzaozao.zhuifen.features.rules.GlossaryModel
import cn.dianzaozao.zhuifen.features.rules.GlossaryScreen
import cn.dianzaozao.zhuifen.features.rules.RuleContentItem
import cn.dianzaozao.zhuifen.features.rules.RuleContentType
import cn.dianzaozao.zhuifen.features.rules.RuleDetailModel
import cn.dianzaozao.zhuifen.features.rules.RuleDetailScreen
import cn.dianzaozao.zhuifen.features.rules.RulesIndexScreen
import cn.dianzaozao.zhuifen.features.rules.RulesSearchModel
import cn.dianzaozao.zhuifen.features.spectate.SpectatorLobbyModel
import cn.dianzaozao.zhuifen.features.spectate.SpectatorLobbyScreen
import cn.dianzaozao.zhuifen.features.spectate.SpectatorLobbyTab
import cn.dianzaozao.zhuifen.features.spectate.SpectatorMatch
import cn.dianzaozao.zhuifen.features.venue.PickedLocation
import cn.dianzaozao.zhuifen.features.venue.VenueDetailModel
import cn.dianzaozao.zhuifen.features.venue.VenueDetailPayload
import cn.dianzaozao.zhuifen.features.venue.VenueDetailScreen
import cn.dianzaozao.zhuifen.features.venue.VenueInfo
import cn.dianzaozao.zhuifen.features.venue.VenueListModel
import cn.dianzaozao.zhuifen.features.venue.VenueListScreen
import cn.dianzaozao.zhuifen.features.venue.VenueRecentCheckin
import cn.dianzaozao.zhuifen.features.venue.VenueSubmitForm
import cn.dianzaozao.zhuifen.features.venue.VenueSubmitModel
import cn.dianzaozao.zhuifen.features.venue.VenueSubmitScreen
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
 * Phase 3 全部 11 个页面的亮 / 暗双主题 JVM 快照测试，生成 22 张 PNG 至 `app/build/outputs/snapshots/`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)
class Phase3SnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val fixedNow: Instant = Instant.parse("2026-12-10T10:00:00Z")
    private val fixedCoord = Coordinate(latitude = 22.5431, longitude = 114.0579)

    private val staticLocation = object : LocationProviding {
        override suspend fun currentLocation(): Coordinate = fixedCoord
    }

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
    fun homeSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/user/bootstrap",
                StubHttpServer.json(
                    """
                    {
                      "success": true,
                      "current_match": null,
                      "current_challenge": {
                        "id": 501,
                        "from_user_id": 9002,
                        "from_nickname": "林峰",
                        "from_avatar": "",
                        "to_user_id": 8801,
                        "to_nickname": "阿追",
                        "to_avatar": "",
                        "game_type": 3,
                        "match_mode": "ranked",
                        "message": "今晚来两局中式八球",
                        "status": 0,
                        "scheduled_start_at": "2026-12-10T20:00:00+08:00",
                        "scheduled_end_at": "2026-12-10T22:00:00+08:00",
                        "created_at": "2026-12-10T15:00:00+08:00"
                      },
                      "received_pending_challenge_count": 1,
                      "server_time": "2026-12-10T18:00:00+08:00",
                      "unread_count": 2,
                      "pending_friend_request_count": 0,
                      "latest_season_rollover": null,
                      "availability": {
                        "current_match": true,
                        "current_challenge": true,
                        "challenge_received_count": true,
                        "unread_count": true,
                        "pending_friend_request_count": true,
                        "latest_season_rollover": true
                      }
                    }
                    """.trimIndent(),
                ),
            )
            val activity = ActivityStore(session = session)
            runBlocking { activity.refresh() }

            val model = HomeModel.preloaded(
                session = session,
                location = staticLocation,
                leaderboardPhase = HomeSectionPhase.Loaded,
                leaderboardTopThree = sampleLeaderboardTopThree(),
                myRanking = LeaderboardItem(
                    rank = 18,
                    userId = 8801L,
                    nickname = "阿追",
                    avatar = "",
                    rankLevel = 4,
                    rankName = "铂金",
                    rankScore = 1525,
                    winRate = 68,
                    vipLevel = 1,
                ),
                eventPhase = HomeSectionPhase.Loaded,
                topEventNewsInfo = sampleEventNewsItems().first(),
                livePhase = HomeSectionPhase.Loaded,
                liveMatches = sampleSpectatorMatches().take(2),
                nearbyPhase = HomeSectionPhase.Loaded,
                nearbyVenues = sampleVenues().take(2),
                nearbyCoordinate = fixedCoord,
                isNearbyActivated = true,
                now = { fixedNow },
            )

            captureLightAndDarkSnapshots(composeRule, "Home") {
                HomeScreen(
                    session = session,
                    activity = activity,
                    location = staticLocation,
                    navigator = AppNavigator(),
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun newsHomeSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val items = sampleEventNewsItems()
            val model = SaiXunListModel.preloaded(
                session = session,
                items = items,
                total = items.size,
                filter = EventNewsFilter(year = 2026),
                now = fixedNow,
                zoneId = SaiXunCalendar.shanghaiZoneId,
            )

            captureLightAndDarkSnapshots(composeRule, "NewsHome") {
                NewsHomeScreen(
                    session = session,
                    navigator = AppNavigator(),
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun newsDetailSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val event = sampleEventNewsItems().first()
            val matches = listOf(
                EventNewsMatchInfo(
                    id = 7001L,
                    eventId = event.id,
                    sourceType = "official",
                    roundName = "Quarter Finals",
                    roundOrder = 5,
                    matchOrder = 1,
                    startTime = "2026-12-10T19:00:00+08:00",
                    status = 1,
                    bestOf = 11,
                    homePlayerId = 101L,
                    homePlayerName = "Judd Trump",
                    homePlayerNameZh = "贾德·特鲁姆普",
                    homePlayerCountryCode = "ENG",
                    awayPlayerId = 102L,
                    awayPlayerName = "John Higgins",
                    awayPlayerNameZh = "约翰·希金斯",
                    awayPlayerCountryCode = "SCT",
                    homeScore = 4,
                    awayScore = 3,
                ),
                EventNewsMatchInfo(
                    id = 7002L,
                    eventId = event.id,
                    sourceType = "official",
                    roundName = "Quarter Finals",
                    roundOrder = 5,
                    matchOrder = 2,
                    startTime = "2026-12-10T22:00:00+08:00",
                    status = 0,
                    bestOf = 11,
                    homePlayerId = 103L,
                    homePlayerName = "Mark Williams",
                    homePlayerNameZh = "马克·威廉姆斯",
                    homePlayerCountryCode = "WLS",
                    awayPlayerId = 104L,
                    awayPlayerName = "Mark Allen",
                    awayPlayerNameZh = "马克·艾伦",
                    awayPlayerCountryCode = "NIR",
                    homeScore = 0,
                    awayScore = 0,
                ),
                EventNewsMatchInfo(
                    id = 7003L,
                    eventId = event.id,
                    sourceType = "official",
                    roundName = "Last 16",
                    roundOrder = 4,
                    matchOrder = 1,
                    startTime = "2026-12-09T20:00:00+08:00",
                    status = 2,
                    bestOf = 9,
                    homePlayerId = 105L,
                    homePlayerName = "Ding Junhui",
                    homePlayerNameZh = "丁俊晖",
                    homePlayerCountryCode = "CHN",
                    awayPlayerId = 106L,
                    awayPlayerName = "Kyren Wilson",
                    awayPlayerNameZh = "凯伦·威尔逊",
                    awayPlayerCountryCode = "ENG",
                    homeScore = 5,
                    awayScore = 2,
                    winnerSide = 1,
                ),
            )
            val model = SaiXunDetailModel.preloaded(
                session = session,
                eventId = event.id,
                view = EventNewsView(
                    eventNews = event,
                    tournament = null,
                    matches = matches,
                ),
                now = fixedNow,
                zoneId = SaiXunCalendar.shanghaiZoneId,
            )

            captureLightAndDarkSnapshots(composeRule, "NewsDetail") {
                NewsDetailScreen(
                    session = session,
                    eventId = event.id,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rankingSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val topThree = sampleLeaderboardTopThree()
            val rest = listOf(
                LeaderboardItem(
                    rank = 4,
                    userId = 9004L,
                    nickname = "白球老周",
                    avatar = "",
                    rankLevel = 5,
                    rankName = "钻石",
                    rankScore = 1865,
                    winRate = 69,
                    vipLevel = 1,
                ),
                LeaderboardItem(
                    rank = 5,
                    userId = 9005L,
                    nickname = "中八阿凯",
                    avatar = "",
                    rankLevel = 4,
                    rankName = "铂金",
                    rankScore = 1740,
                    winRate = 64,
                    vipLevel = 0,
                ),
                LeaderboardItem(
                    rank = 6,
                    userId = 9006L,
                    nickname = "清台小陈",
                    avatar = "",
                    rankLevel = 4,
                    rankName = "铂金",
                    rankScore = 1680,
                    winRate = 61,
                    vipLevel = 2,
                ),
            )
            val myRanking = LeaderboardItem(
                rank = 18,
                userId = 8801L,
                nickname = "阿追",
                avatar = "",
                rankLevel = 4,
                rankName = "铂金",
                rankScore = 1525,
                winRate = 68,
                vipLevel = 1,
            )
            val model = RankingModel.preloaded(
                session = session,
                gameType = 3,
                topThree = topThree,
                list = rest,
                myRanking = myRanking,
                total = 6,
            )

            captureLightAndDarkSnapshots(composeRule, "Ranking") {
                RankingScreen(
                    session = session,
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
    fun spectatorLobbySnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val matches = sampleSpectatorMatches()
            val model = SpectatorLobbyModel.preloaded(
                session = session,
                tab = SpectatorLobbyTab.FRIENDS,
                gameType = 0,
                matches = matches,
                total = matches.size,
                now = { fixedNow },
            )

            captureLightAndDarkSnapshots(composeRule, "SpectatorLobby") {
                SpectatorLobbyScreen(
                    session = session,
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
    fun venueListSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val model = VenueListModel.preloaded(
                session = session,
                location = staticLocation,
                mode = VenueListModel.Mode.NEARBY,
                items = sampleVenues(),
                locationStatus = VenueListModel.LocationStatus.LOCATED,
                coordinate = fixedCoord,
                hasMore = false,
            )

            captureLightAndDarkSnapshots(composeRule, "VenueList") {
                VenueListScreen(
                    session = session,
                    location = staticLocation,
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
    fun venueDetailSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val venue = sampleVenues().first()
            val payload = VenueDetailPayload(
                venue = venue,
                hasCheckedIn = false,
                recentCheckins = listOf(
                    VenueRecentCheckin(
                        userId = 9002L,
                        nickname = "林峰",
                        avatar = "",
                        vipLevel = 2,
                        checkedInAt = "2026-12-10T16:40:00+08:00",
                    ),
                    VenueRecentCheckin(
                        userId = 9003L,
                        nickname = "斯诺克阿明",
                        avatar = "",
                        vipLevel = 1,
                        checkedInAt = "2026-12-10T15:10:00+08:00",
                    ),
                ),
            )
            val model = VenueDetailModel.preloaded(
                session = session,
                payload = payload,
                coordinate = fixedCoord,
            )

            captureLightAndDarkSnapshots(composeRule, "VenueDetail") {
                VenueDetailScreen(
                    session = session,
                    venueId = venue.id,
                    coordinate = fixedCoord,
                    toast = ToastCenter(scope = toastScope),
                    navigator = AppNavigator(),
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
    fun venueSubmitSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val rewardStatus = FavoriteVenueRewardStatus(
                success = true,
                enabled = true,
                popupEnabled = true,
                rewardDays = 30,
                newUserWindowDays = 7,
                status = "not_started",
            )
            val model = VenueSubmitModel.preloaded(
                session = session,
                form = VenueSubmitForm(
                    name = "星轨台球俱乐部（科兴店）",
                    regionText = "广东省 深圳市 南山区",
                    areaIds = listOf(440000L, 440300L, 440305L),
                    city = "深圳市",
                    district = "南山区",
                    address = "科苑北路 15 号科兴科学园 B 栋 3 楼",
                    location = PickedLocation(
                        latitude = 22.5489,
                        longitude = 113.9462,
                        name = "科兴科学园 B 栋",
                        address = "广东省深圳市南山区科苑北路 15 号",
                    ),
                ),
                rewardStatus = rewardStatus,
                isAreaReady = true,
            )

            captureLightAndDarkSnapshots(composeRule, "VenueSubmit") {
                VenueSubmitScreen(
                    session = session,
                    location = staticLocation,
                    toast = ToastCenter(scope = toastScope),
                    navigator = AppNavigator(),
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
    fun rulesIndexSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val searchModel = RulesSearchModel.preloaded(
                session = session,
                keyword = "",
                phase = RulesSearchModel.Phase.Idle,
            )

            captureLightAndDarkSnapshots(composeRule, "RulesIndex") {
                RulesIndexScreen(
                    session = session,
                    navigator = AppNavigator(),
                    onBack = {},
                    searchModel = searchModel,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun ruleDetailSnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val items = listOf(
                RuleContentItem(
                    id = 301L,
                    title = "开球有效条件与炸清认定",
                    content = "中式八球开球时需保证母球击中三角堆后，至少有四颗目标球碰库或有目标球落袋，否则判为开球失机。开球进袋且连续清空己方花色及黑八即为炸清。",
                    sortOrder = 1,
                ),
                RuleContentItem(
                    id = 302L,
                    title = "确定花色（全色球与花色球）",
                    content = "开球后球台处于开放状态，选手合法击进单色或花色目标球后确定己方花色，后续必须先击打本方目标球。",
                    sortOrder = 2,
                ),
                RuleContentItem(
                    id = 303L,
                    title = "击打黑八与报袋要求",
                    content = "清空己方全部 7 颗目标球后方可击打黑八，若黑八与母球同时落袋或打进非指定袋口均判本局负。",
                    sortOrder = 3,
                ),
            )
            val model = RuleDetailModel.preloaded(
                session = session,
                category = "chinese_eight",
                type = RuleContentType.RULE,
                items = items,
                expandedId = 301L,
            )

            captureLightAndDarkSnapshots(composeRule, "RuleDetail") {
                RuleDetailScreen(
                    session = session,
                    category = "chinese_eight",
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun glossarySnapshots() {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val items = listOf(
                GlossaryItem(
                    id = 401L,
                    title = "炸清",
                    content = "开球直接有目标球进袋，并且由开球方一杆连续打完己方所有目标球与制胜球，对手全程未获出杆机会。",
                    category = "chinese_eight",
                ),
                GlossaryItem(
                    id = 402L,
                    title = "接清",
                    content = "对手开球未进或失误后，己方第一次上台即一杆清空全部本方目标球与黑八获胜。",
                    category = "chinese_eight",
                ),
                GlossaryItem(
                    id = 403L,
                    title = "单杆破百（Century Break）",
                    content = "斯诺克比赛中选手在一次连续出杆周期内累计得分达到 100 分及以上，是衡量高水平进攻火力的重要指标。",
                    category = "snooker",
                ),
                GlossaryItem(
                    id = 404L,
                    title = "黄金九 / 小金",
                    content = "美式九球中开球直接将 9 号球击进袋称为大金；开球进其他球后一杆清台称为小金。",
                    category = "american_nine",
                ),
            )
            val model = GlossaryModel.preloaded(
                session = session,
                items = items,
            )

            captureLightAndDarkSnapshots(composeRule, "Glossary") {
                GlossaryScreen(
                    session = session,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            server.shutdown()
        }
    }

    // MARK: - 夹具

    private fun sampleLeaderboardTopThree(): List<LeaderboardItem> = listOf(
        LeaderboardItem(
            rank = 1,
            userId = 9001L,
            nickname = "台球老张",
            avatar = "",
            rankLevel = 6,
            rankName = "王者",
            rankScore = 2180,
            winRate = 81,
            vipLevel = 3,
        ),
        LeaderboardItem(
            rank = 2,
            userId = 9002L,
            nickname = "林峰",
            avatar = "",
            rankLevel = 6,
            rankName = "王者",
            rankScore = 2045,
            winRate = 76,
            vipLevel = 2,
        ),
        LeaderboardItem(
            rank = 3,
            userId = 9003L,
            nickname = "斯诺克阿明",
            avatar = "",
            rankLevel = 5,
            rankName = "钻石",
            rankScore = 1930,
            winRate = 72,
            vipLevel = 1,
        ),
    )

    private fun sampleEventNewsItems(): List<EventNewsItem> = listOf(
        EventNewsItem(
            id = 6001L,
            title = "2026 Scottish Open",
            sourceType = "official",
            sourceName = "WST",
            coverImage = "",
            summary = "世界斯诺克巡回赛苏格兰公开赛正赛火热进行中，顶尖球手角逐亨德利杯。",
            tournamentName = "Scottish Open",
            gameType = 1,
            country = "Scotland",
            city = "Edinburgh",
            venue = "Meadowbank Sports Centre",
            startDate = "2026-12-08",
            endDate = "2026-12-14",
            status = 1,
            currentRoundText = "Quarter Finals",
            matchCount = 63,
        ),
        EventNewsItem(
            id = 6002L,
            title = "2026 追分城市中式八球大师赛·深圳站",
            sourceType = "official",
            sourceName = "追分赛事",
            coverImage = "",
            summary = "深圳赛区 64 强齐聚南山，双败淘汰与决赛抢 13 局直播。",
            tournamentName = "追分城市中式八球大师赛·深圳站",
            gameType = 3,
            country = "中国",
            city = "深圳",
            venue = "星轨台球旗舰馆",
            startDate = "2026-12-18",
            endDate = "2026-12-20",
            status = 0,
            currentRoundText = "小组赛即将打响",
            matchCount = 48,
        ),
        EventNewsItem(
            id = 6003L,
            title = "2026 UK Championship",
            sourceType = "official",
            sourceName = "WST",
            coverImage = "",
            summary = "三大赛之一的英锦赛圆满收官。",
            tournamentName = "UK Championship",
            gameType = 1,
            country = "England",
            city = "York",
            venue = "York Barbican",
            startDate = "2026-11-22",
            endDate = "2026-12-01",
            status = 2,
            latestResultText = "冠军：贾德·特鲁姆普",
            matchCount = 31,
        ),
    )

    private fun sampleSpectatorMatches(): List<SpectatorMatch> = listOf(
        SpectatorMatch(
            id = 8101L,
            gameType = 3,
            gameTypeName = "中式八球",
            matchMode = "ranked",
            status = 1,
            player1Id = 9002L,
            player1Name = "林峰",
            player1Avatar = "",
            player2Id = 9003L,
            player2Name = "斯诺克阿明",
            player2Avatar = "",
            player1Score = 5,
            player2Score = 4,
            durationSeconds = 1860L,
        ),
        SpectatorMatch(
            id = 8102L,
            gameType = 1,
            gameTypeName = "斯诺克",
            matchMode = "ranked",
            status = 1,
            player1Id = 9001L,
            player1Name = "台球老张",
            player1Avatar = "",
            player2Id = 9005L,
            player2Name = "中八阿凯",
            player2Avatar = "",
            player1Score = 2,
            player2Score = 1,
            durationSeconds = 2400L,
        ),
        SpectatorMatch(
            id = 8103L,
            gameType = 3,
            gameTypeName = "中式八球",
            matchMode = "ranked",
            status = 2,
            player1Id = 8801L,
            player1Name = "阿追",
            player1Avatar = "",
            player2Id = 9004L,
            player2Name = "白球老周",
            player2Avatar = "",
            player1Score = 7,
            player2Score = 4,
            durationSeconds = 2700L,
            endTime = "2026-12-10T09:15:00Z",
        ),
    )

    private fun sampleVenues(): List<VenueInfo> = listOf(
        VenueInfo(
            id = 5001L,
            name = "星轨台球俱乐部（南山旗舰店）",
            address = "科苑路 8 号讯美科技广场 2 楼",
            city = "深圳市",
            district = "南山区",
            latitude = 22.5431,
            longitude = 114.0579,
            phone = "0755-86661234",
            images = emptyList(),
            businessHours = "10:00 - 03:00",
            tableCount = 24,
            priceRange = "48-68元/时",
            description = "配备乔氏金腿与星牌钢库斯诺克赛台，恒温除湿球布。",
            distance = 620.0,
            checkinCount = 186,
            status = 1,
        ),
        VenueInfo(
            id = 5002L,
            name = "海德桌球空间",
            address = "海德三道 2 号海岸大厦东座 4 楼",
            city = "深圳市",
            district = "南山区",
            latitude = 22.5176,
            longitude = 113.9368,
            phone = "0755-86665678",
            images = emptyList(),
            businessHours = "11:00 - 02:00",
            tableCount = 16,
            priceRange = "38-58元/时",
            distance = 1350.0,
            checkinCount = 94,
            status = 1,
        ),
        VenueInfo(
            id = 5003L,
            name = "福田绅士斯诺克俱乐部",
            address = "福华一路 88 号中心商务大厦 B1",
            city = "深圳市",
            district = "福田区",
            latitude = 22.5364,
            longitude = 114.0597,
            businessHours = "12:00 - 04:00",
            tableCount = 12,
            priceRange = "68-98元/时",
            distance = 2480.0,
            checkinCount = 67,
            status = 1,
        ),
    )
}
