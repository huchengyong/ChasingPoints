package cn.dianzaozao.zhuifen

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.MainTab
import cn.dianzaozao.zhuifen.app.MainTabScaffold
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.domain.InMemoryGameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.features.entry.InMemoryEntryFunnelAgreementStore
import cn.dianzaozao.zhuifen.features.entry.WelcomeScreen
import cn.dianzaozao.zhuifen.features.gear.GearStore
import cn.dianzaozao.zhuifen.features.match.live.LiveMatchEntry
import cn.dianzaozao.zhuifen.features.match.live.LiveMatchModel
import cn.dianzaozao.zhuifen.features.match.live.LiveMatchScreen
import cn.dianzaozao.zhuifen.features.match.rules.LiveMatchSnapshot
import cn.dianzaozao.zhuifen.features.match.rules.SnookerMatchFormat
import cn.dianzaozao.zhuifen.features.match.start.QuickScanFlow
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import cn.dianzaozao.zhuifen.features.news.EventNewsItem
import cn.dianzaozao.zhuifen.features.news.EventNewsMatchInfo
import cn.dianzaozao.zhuifen.features.news.EventNewsView
import cn.dianzaozao.zhuifen.features.news.NewsDetailScreen
import cn.dianzaozao.zhuifen.features.news.SaiXunCalendar
import cn.dianzaozao.zhuifen.features.news.SaiXunDetailModel
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.ChasingPointsTheme
import cn.dianzaozao.zhuifen.ui.theme.ThemeMode
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 针对双端对照验收中发现的布局与状态驻留缺陷的回归测试：
 * 1. 赛事详情实时对阵卡片「进行中」徽标右对齐；
 * 2. 欢迎页「示例数据」角标紧凑高度；
 * 3. MainTabScaffold 切 Tab / 子页进出期间常驻主 Tab Model，避免重建闪烁与重复首屏请求。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)
class ParityPolishRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val fixedNow: Instant = Instant.parse("2026-12-20T13:00:00Z")

    private val noopLocation = object : LocationProviding {
        override suspend fun currentLocation(): Coordinate = Coordinate(22.5431, 114.0579)
    }

    private val noopUploader = object : QiniuUploading {
        override suspend fun upload(
            data: ByteArray,
            uploadUrl: String,
            token: String,
            key: String,
        ): String = key
    }

    @Test
    fun newsDetailLiveBadgePinsToTrailingEdge() {
        val server = StubHttpServer()
        try {
            val session = server.makeSession(InMemoryCredentialStore())
            val event = EventNewsItem(
                id = 9001L,
                sourceType = "official",
                title = "苏格兰公开赛 2026",
                gameType = 2,
                status = 1,
                startDate = "2026-12-14",
                endDate = "2026-12-20",
                city = "Edinburgh",
                country = "苏格兰",
                matchCount = 63,
            )
            val liveMatch = EventNewsMatchInfo(
                id = 9101L,
                eventId = event.id,
                sourceType = "official",
                roundName = "Final",
                roundOrder = 7,
                matchOrder = 1,
                startTime = "2026-12-20T21:00:00+08:00",
                status = 1,
                bestOf = 17,
                homePlayerId = 1L,
                homePlayerName = "Zhou Yuelong",
                homePlayerNameZh = "周跃龙",
                homePlayerCountryCode = "CHN",
                awayPlayerId = 2L,
                awayPlayerName = "Wu Yize",
                awayPlayerNameZh = "吴宜泽",
                awayPlayerCountryCode = "CHN",
                homeScore = 1,
                awayScore = 4,
            )
            val model = SaiXunDetailModel.preloaded(
                session = session,
                eventId = event.id,
                view = EventNewsView(
                    eventNews = event,
                    tournament = null,
                    matches = listOf(liveMatch),
                ),
                now = fixedNow,
                zoneId = SaiXunCalendar.shanghaiZoneId,
            )

            composeRule.setContent {
                ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                    NewsDetailScreen(
                        session = session,
                        eventId = event.id,
                        onBack = {},
                        model = model,
                    )
                }
            }
            composeRule.waitForIdle()

            // 存在头部状态徽标与对阵卡内状态徽标两个「进行中」，最后一个为对阵卡内的徽标。
            val badges = composeRule.onAllNodesWithText("进行中").fetchSemanticsNodes()
            assertTrue("应渲染头部与对阵卡两个「进行中」徽标", badges.size >= 2)
            val cardBadgeBounds = composeRule.onAllNodesWithText("进行中")[badges.lastIndex].getBoundsInRoot()
            // 393dp 视口下，卡片左右各 12dp + 内边距 10dp → 卡片内容右缘约为 371dp；
            // 修复前因双 weight(1f) 徽标会停在 ~250dp，修复后应贴近右缘（>= 330dp）。
            assertTrue(
                "对阵卡「进行中」徽标应贴近右缘，实际 right=${cardBadgeBounds.right}",
                cardBadgeBounds.right >= 330.dp,
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun welcomePreviewSampleBadgeUsesCompactHeight() {
        composeRule.setContent {
            ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                WelcomeScreen(
                    agreementStore = InMemoryEntryFunnelAgreementStore(),
                    onOpenLogin = {},
                    onBrowse = {},
                    onOpenUserAgreement = {},
                    onOpenPrivacyPolicy = {},
                )
            }
        }
        composeRule.waitForIdle()

        val bounds = composeRule.onNodeWithText("示例数据", useUnmergedTree = true).getBoundsInRoot()
        assertTrue(
            "「示例数据」角标高度应紧凑（<= 22dp），实际 height=${bounds.height}",
            bounds.height <= 22.dp,
        )
    }

    @Test
    fun mainTabScaffoldRetainsHomeModelAcrossTabSwitchAndSubpagePop() {
        val server = StubHttpServer()
        val toastScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val leaderboardRequests = AtomicInteger(0)
        try {
            server.stub("GET", "/api/public/rank/leaderboard-summary") {
                leaderboardRequests.incrementAndGet()
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """
                        {
                          "success": true,
                          "top_three": [
                            {
                              "rank": 1,
                              "user_id": 4,
                              "nickname": "TimesNewRoma",
                              "avatar": "",
                              "rank_level": 3,
                              "rank_name": "黄金球手",
                              "rank_score": 1306,
                              "win_rate": 100,
                              "vip_level": 0
                            }
                          ]
                        }
                        """.trimIndent(),
                    )
            }
            server.stub("GET", "/api/public/event-news") {
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"success":true,"data":{"list":[],"total":0}}""")
            }
            server.stub("GET", "/api/public/matches") {
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"success":true,"data":{"list":[]}}""")
            }

            val session = server.makeSession(InMemoryCredentialStore())
            val activity = ActivityStore(session = session)
            val gearStore = GearStore(session = session)
            val navigator = AppNavigator()
            val toastCenter = ToastCenter(scope = toastScope)
            val gamePref = InMemoryGameTypePreferenceStore()
            val agreementStore = InMemoryEntryFunnelAgreementStore()
            val quickScanFlow = QuickScanFlow(session = session)

            composeRule.setContent {
                ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                    MainTabScaffold(
                        session = session,
                        activity = activity,
                        gearStore = gearStore,
                        locationProvider = noopLocation,
                        navigator = navigator,
                        toastCenter = toastCenter,
                        themeMode = ThemeMode.LIGHT,
                        onSelectThemeMode = {},
                        qiniuUploader = noopUploader,
                        gameTypePreference = gamePref,
                        entryAgreementStore = agreementStore,
                        quickScanFlow = quickScanFlow,
                    )
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodesWithText("TimesNewRoma").fetchSemanticsNodes().isNotEmpty()
            }
            val initialRequests = leaderboardRequests.get()
            assertEquals("首页首次加载只应请求一次排行榜摘要", 1, initialRequests)

            // 切到「我的」再切回「首页」
            composeRule.runOnIdle {
                navigator.select(MainTab.ME, isSignedIn = false)
            }
            composeRule.waitForIdle()
            composeRule.runOnIdle {
                navigator.select(MainTab.HOME, isSignedIn = false)
            }
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText("TimesNewRoma").onFirst().assertExists()

            // 推入子页再退栈回到「首页」
            composeRule.runOnIdle {
                navigator.open(AppRoute.RulesIndex)
            }
            composeRule.waitForIdle()
            composeRule.runOnIdle {
                navigator.pop()
            }
            composeRule.waitForIdle()
            composeRule.onAllNodesWithText("TimesNewRoma").onFirst().assertExists()

            assertEquals(
                "在缓存新鲜度内切 Tab 与子页进出不应销毁 HomeModel 触发重复拉取",
                initialRequests,
                leaderboardRequests.get(),
            )
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun liveMatchSnookerScoreboardCentersScoreAndAvoidsNicknameTruncation() {
        val server = StubHttpServer()
        val toastScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            server.stub(
                "GET",
                "/api/user/info",
                StubHttpServer.json(
                    AuthFixtures.userInfoResponseJson(
                        AuthFixtures.userInfoJson(id = 2L, nickname = "PerfectIsShi"),
                    ),
                ),
            )
            val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
            runBlocking { session.restore() }
            val activity = ActivityStore(session = session)
            val navigator = AppNavigator()
            val toast = ToastCenter(scope = toastScope)
            val snapshot = LiveMatchSnapshot(
                id = 7001L,
                gameType = 1,
                gameTypeName = "斯诺克",
                matchMode = "practice",
                visibility = "private",
                status = 1,
                serverRevision = 1L,
                isPlayer1 = true,
                viewerRole = "player1",
                refereeBound = false,
                canScore = true,
                canUndo = true,
                canFinish = false,
                finishState = "none",
                myScore = 2,
                opponentScore = 1,
                currentFrameMyScore = 0,
                currentFrameOpponentScore = 0,
                currentFrameStarted = true,
                player1Id = 2L,
                player2Id = 4L,
                myName = "PerfectIsShi",
                opponentName = "TimesNewRoma",
                myWinRate = 40.0,
                opponentWinRate = 67.0,
                myMaxScore = 8,
                opponentMaxScore = 0,
                currentRound = 1,
                snookerRulesVersion = 2,
                snookerFormat = SnookerMatchFormat.FREE,
                snookerTargetWins = 0,
                canChangeSnookerFormat = true,
                snookerPhase = "reds",
                snookerBallOn = "red",
                snookerStriker = 1,
                snookerVisitNo = 1,
                snookerCurrentBreak = 0,
                snookerRedsRemaining = 15,
            )
            val model = LiveMatchModel.preloaded(
                session = session,
                matchId = 7001L,
                snapshot = snapshot,
                entry = LiveMatchEntry.PARTICIPANT,
                now = { fixedNow },
            )

            composeRule.setContent {
                ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                    LiveMatchScreen(
                        session = session,
                        activity = activity,
                        navigator = navigator,
                        toast = toast,
                        matchId = 7001L,
                        onBack = {},
                        model = model,
                    )
                }
            }
            composeRule.waitForIdle()

            val leftScore = composeRule.onNodeWithText("2", useUnmergedTree = true).getBoundsInRoot()
            val colon = composeRule.onNodeWithText(":", useUnmergedTree = true).getBoundsInRoot()
            val rightScore = composeRule.onNodeWithText("1", useUnmergedTree = true).getBoundsInRoot()

            val leftCenterY = (leftScore.top.value + leftScore.bottom.value) / 2f
            val colonCenterY = (colon.top.value + colon.bottom.value) / 2f
            val rightCenterY = (rightScore.top.value + rightScore.bottom.value) / 2f
            assertTrue("左比分与冒号应水平对齐", abs(leftCenterY - colonCenterY) <= 6f)
            assertTrue("右比分与冒号应水平对齐", abs(rightCenterY - colonCenterY) <= 6f)
            assertTrue("比分应按 左 : 右 顺序紧凑排列", leftScore.right <= colon.left && colon.right <= rightScore.left)
            assertTrue(
                "左右比分应紧贴冒号，实际间距=${(rightScore.left - leftScore.right).value}dp",
                (rightScore.left - leftScore.right) <= 40.dp,
            )

            listOf("PerfectIsShi", "TimesNewRoma").forEach { nickname ->
                val node = composeRule.onNodeWithText(nickname, useUnmergedTree = true).fetchSemanticsNode()
                val layouts = mutableListOf<TextLayoutResult>()
                val fetched = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true
                assertTrue("应能读取昵称 $nickname 的文本布局", fetched && layouts.isNotEmpty())
                val layout = layouts.first()
                assertTrue(
                    "昵称 $nickname 不应发生省略截断 (size=${layout.size}, maxWidth=${layout.layoutInput.constraints.maxWidth}, ellipsized=${layout.isLineEllipsized(0)}, multiWidth=${layout.multiParagraph.width}, maxIntrinsic=${layout.multiParagraph.maxIntrinsicWidth})",
                    !layout.isLineEllipsized(0) && layout.multiParagraph.width <= layout.layoutInput.constraints.maxWidth,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun liveMatchSnookerRedPhaseButtonsAlignCompactlyAboveFooter() {
        val server = StubHttpServer()
        val toastScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            server.stub(
                "GET",
                "/api/user/info",
                StubHttpServer.json(
                    AuthFixtures.userInfoResponseJson(
                        AuthFixtures.userInfoJson(id = 2L, nickname = "PerfectIsShi"),
                    ),
                ),
            )
            val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
            runBlocking { session.restore() }
            val activity = ActivityStore(session = session)
            val navigator = AppNavigator()
            val toast = ToastCenter(scope = toastScope)
            val snapshot = LiveMatchSnapshot(
                id = 7002L,
                gameType = 1,
                gameTypeName = "斯诺克",
                matchMode = "practice",
                visibility = "private",
                status = 1,
                serverRevision = 1L,
                isPlayer1 = true,
                viewerRole = "player1",
                refereeBound = false,
                canScore = true,
                canUndo = true,
                canFinish = false,
                finishState = "none",
                myScore = 0,
                opponentScore = 0,
                currentFrameMyScore = 0,
                currentFrameOpponentScore = 0,
                currentFrameStarted = true,
                player1Id = 2L,
                player2Id = 4L,
                myName = "PerfectIsShi",
                opponentName = "TimesNewRoma",
                myWinRate = 40.0,
                opponentWinRate = 67.0,
                myMaxScore = 8,
                opponentMaxScore = 0,
                currentRound = 1,
                snookerRulesVersion = 2,
                snookerFormat = SnookerMatchFormat.FREE,
                snookerTargetWins = 0,
                canChangeSnookerFormat = true,
                snookerPhase = "reds",
                snookerBallOn = "red",
                snookerStriker = 1,
                snookerVisitNo = 1,
                snookerCurrentBreak = 0,
                snookerRedsRemaining = 15,
            )
            val model = LiveMatchModel.preloaded(
                session = session,
                matchId = 7002L,
                snapshot = snapshot,
                entry = LiveMatchEntry.PARTICIPANT,
                now = { fixedNow },
            )

            composeRule.setContent {
                ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                    LiveMatchScreen(
                        session = session,
                        activity = activity,
                        navigator = navigator,
                        toast = toast,
                        matchId = 7002L,
                        onBack = {},
                        model = model,
                    )
                }
            }
            composeRule.waitForIdle()

            val redBounds = composeRule.onNodeWithText("红球", useUnmergedTree = true).getBoundsInRoot()
            val multiRedBounds = composeRule.onNodeWithText("一杆多颗红球", useUnmergedTree = true).getBoundsInRoot()
            val noScoreBounds = composeRule.onNodeWithText("合法未进球 / 上手结束", useUnmergedTree = true).getBoundsInRoot()
            val foulBounds = composeRule.onNodeWithText("记录犯规", useUnmergedTree = true).getBoundsInRoot()
            val undoBounds = composeRule.onNodeWithText("撤销", useUnmergedTree = true).getBoundsInRoot()

            val redCenterY = (redBounds.top.value + redBounds.bottom.value) / 2f
            val multiRedCenterY = (multiRedBounds.top.value + multiRedBounds.bottom.value) / 2f
            assertTrue(
                "红球与一杆多颗红球应同行并排 (red=$redBounds, multiRed=$multiRedBounds, diff=${abs(redCenterY - multiRedCenterY)})",
                abs(redCenterY - multiRedCenterY) <= 12f,
            )
            assertTrue("红球应在左侧、一杆多颗红球在右侧", redBounds.right <= multiRedBounds.left)

            val noScoreCenterY = (noScoreBounds.top.value + noScoreBounds.bottom.value) / 2f
            val foulCenterY = (foulBounds.top.value + foulBounds.bottom.value) / 2f
            assertTrue(
                "合法未进球与记录犯规应同行并排 (noScore=$noScoreBounds, foul=$foulBounds, diff=${abs(noScoreCenterY - foulCenterY)})",
                abs(noScoreCenterY - foulCenterY) <= 8f,
            )
            assertTrue("合法未进球应在左侧、记录犯规在右侧", noScoreBounds.right <= foulBounds.left)

            assertTrue(
                "记录犯规应完整显示在底部撤销栏上方，foul.bottom=${foulBounds.bottom}, undo.top=${undoBounds.top}",
                foulBounds.bottom <= undoBounds.top,
            )
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }
}
