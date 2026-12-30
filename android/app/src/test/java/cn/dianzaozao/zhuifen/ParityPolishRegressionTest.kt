package cn.dianzaozao.zhuifen

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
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
import cn.dianzaozao.zhuifen.features.entry.AgreementConsentSheet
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
    fun liveMatchSnookerV2ScoreboardPutsNamesAboveFrameScores() {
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
                currentFrameMyScore = 18,
                currentFrameOpponentScore = 33,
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

            // V2 选手视角：昵称在上，本局分数为大字，局分在顶部一行。
            val leftScore = composeRule.onNodeWithContentDescription("我方 本局 18 分").getBoundsInRoot()
            val rightScore = composeRule.onNodeWithContentDescription("对手 本局 33 分").getBoundsInRoot()
            val leftName = composeRule.onNodeWithText("PerfectIsShi", useUnmergedTree = true).getBoundsInRoot()

            val leftCenterY = (leftScore.top.value + leftScore.bottom.value) / 2f
            val rightCenterY = (rightScore.top.value + rightScore.bottom.value) / 2f
            assertTrue("左右比分应水平对齐", abs(leftCenterY - rightCenterY) <= 2f)
            assertTrue("比分应按 左 : 右 顺序排列", leftScore.right <= rightScore.left)
            assertTrue("昵称应在比分上方", leftName.bottom <= leftScore.top)
            composeRule.onNodeWithText("局分 2 : 1").assertExists()
            composeRule.onNodeWithText("犯规").assertExists()
            composeRule.onAllNodesWithText("上手结束").assertCountEquals(0)
            // 轮到自己时也能直接给对手记分，换手由下一杆推断。
            composeRule.onNodeWithContentDescription("红球入袋，对手加 1 分").assertExists()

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
    fun liveMatchSnookerDialFitsFirstScreenWithoutLegacyCards() {
        assertSnookerDialLayout(isReferee = false)
    }

    @Test
    fun liveMatchSnookerRefereeKeepsBothVisitActions() {
        assertSnookerDialLayout(isReferee = true)
    }

    @Test
    fun liveMatchSnookerOpenRingTapRecordsThatColour() {
        assertSnookerDialLayout(isReferee = false, afterLastRed = true)
    }

    @Test
    fun liveMatchSnookerHoldBeforeARecordedRedScoresNothing() {
        assertSnookerDialLayout(isReferee = false, beforeRed = true)
    }

    private fun assertSnookerDialLayout(isReferee: Boolean, afterLastRed: Boolean = false, beforeRed: Boolean = false) {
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
            // 选手记过红球后才能选彩球。
            val colourOn = !isReferee && !beforeRed
            val snapshot = LiveMatchSnapshot(
                id = 7002L,
                gameType = 1,
                gameTypeName = "斯诺克",
                matchMode = "practice",
                visibility = "private",
                status = 1,
                serverRevision = 1L,
                isPlayer1 = true,
                viewerRole = if (isReferee) "referee" else "player1",
                refereeBound = isReferee,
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
                snookerPhase = if (colourOn) "color_after_red" else "reds",
                snookerBallOn = if (colourOn) "color_choice" else "red",
                snookerStriker = 2,
                snookerVisitNo = 1,
                snookerCurrentBreak = 0,
                snookerRedsRemaining = if (afterLastRed) 0 else 15,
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

            if (beforeRed) {
                // 还没记红球：按住滑到蓝色彩边上松手，既不记彩球也不误记红球，只提示。
                composeRule.onNodeWithText("轻点红球 +1").assertExists()
                composeRule.onNodeWithContentDescription("红球入袋", substring = true).performTouchInput {
                    down(center)
                    advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
                    moveBy(Offset(-36.dp.toPx(), 63.dp.toPx()))
                }
                composeRule.waitForIdle()
                composeRule.onRoot().performTouchInput { up() }
                composeRule.waitForIdle()
                assertTrue("没记红球时长按不应记分", server.requests("/api/match/snooker/stroke").isEmpty())
                assertTrue("应提示先记红球", toast.message.value == "先记一颗红球，再选彩球" || model.toastMessage == "先记一颗红球，再选彩球")
                return
            }

            if (afterLastRed) {
                // 红球打完后彩边保持展开，直接轻点蓝色彩边记蓝球；彩边外的空白不记分。
                val hub = composeRule.onNodeWithContentDescription("彩球没进", substring = true)
                hub.performTouchInput {
                    down(center + Offset(95.dp.toPx(), 95.dp.toPx()))
                    up()
                }
                composeRule.waitForIdle()
                assertTrue("彩边外不应记分", server.requests("/api/match/snooker/stroke").isEmpty())
                hub.performTouchInput {
                    down(center + Offset(-45.dp.toPx(), 70.dp.toPx()))
                    up()
                }
                composeRule.waitUntil(5_000) { server.requests("/api/match/snooker/stroke").isNotEmpty() }
                val stroke = server.requests("/api/match/snooker/stroke").single().bodyJson
                assertTrue("应记蓝球", stroke.getInt("ball_on_value") == 5 && stroke.getBoolean("ball_on_potted"))
                return
            }

            val rootBounds = composeRule.onRoot().getBoundsInRoot()
            val hubBounds = composeRule.onNodeWithContentDescription("红球入袋", substring = true).getBoundsInRoot()
            val undoBounds = composeRule.onNodeWithText("撤销上一杆", useUnmergedTree = true).getBoundsInRoot()
            if (isReferee) {
                val noScoreBounds = composeRule.onNodeWithText("上手结束", useUnmergedTree = true).getBoundsInRoot()
                val foulBounds = composeRule.onNodeWithText("记录犯规", useUnmergedTree = true).getBoundsInRoot()
                assertTrue("上手结束与记录犯规应同行并排", abs(noScoreBounds.top.value - foulBounds.top.value) <= 8f)
                assertTrue("上手结束应在左侧、记录犯规在右侧", noScoreBounds.right <= foulBounds.left)
                assertTrue("操作应在拨盘与撤销之间", hubBounds.bottom <= noScoreBounds.top && foulBounds.bottom <= undoBounds.top)
            } else {
                composeRule.onAllNodesWithText("上手结束").assertCountEquals(0)
                composeRule.onAllNodesWithText("记录犯规").assertCountEquals(0)
                // 两位选手的界面相同，不出现轮到谁的文字。
                listOf("换我打", "我方犯规", "给对手记分").forEach { composeRule.onAllNodesWithText(it).assertCountEquals(0) }
                val foulBounds = composeRule.onNodeWithText("犯规", useUnmergedTree = true).getBoundsInRoot()
                assertTrue("犯规应在红球右侧、撤销上方", hubBounds.right <= foulBounds.left && foulBounds.bottom <= undoBounds.top)
                composeRule.onAllNodesWithText("认输").assertCountEquals(0)

                // 按住犯规向左滑：在按钮上松手不记录，滑到 6 分上松手直接记录，不弹窗。
                val foul = composeRule.onNodeWithText("犯规")
                listOf(Offset.Zero, Offset(-60f, 20f)).forEach { slide ->
                    foul.performTouchInput {
                        down(center)
                        advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
                        moveBy(Offset(slide.x.dp.toPx(), slide.y.dp.toPx()))
                    }
                    composeRule.waitForIdle()
                    composeRule.onNodeWithText(if (slide == Offset.Zero) "滑到罚分上松手记录" else "犯规 6 分").assertExists()
                    assertTrue("松手前不应提交", server.requests("/api/match/snooker/stroke").isEmpty())
                    composeRule.onRoot().performTouchInput { up() }
                    composeRule.waitForIdle()
                }
                composeRule.waitUntil(5_000) { server.requests("/api/match/snooker/stroke").isNotEmpty() }
                val foulStroke = server.requests("/api/match/snooker/stroke").single().bodyJson
                assertTrue("应记我方犯规 6 分", foulStroke.getString("outcome") == "foul" && foulStroke.getInt("actor") == 1 && foulStroke.getInt("penalty") == 6)
                composeRule.waitUntil(5_000) { !model.isSyncing }

                // 不等长按，按住一拖就展开；轻点或轻微抖动只提示，不记录。
                foul.performTouchInput {
                    down(center)
                    moveBy(Offset(-3.dp.toPx(), 2.dp.toPx()))
                    up()
                }
                composeRule.waitForIdle()
                assertTrue("轻点犯规应提示用法", toast.message.value == "按住犯规，滑选罚分" || model.toastMessage == "按住犯规，滑选罚分")
                assertTrue("轻点犯规不应记录", server.requests("/api/match/snooker/stroke").size == 1)
                foul.performTouchInput {
                    down(center)
                    moveBy(Offset(-20.dp.toPx(), 6.dp.toPx()))
                }
                composeRule.waitForIdle()
                composeRule.onNodeWithText("滑到罚分上松手记录").assertExists()
                composeRule.onRoot().performTouchInput { moveBy(Offset(-40.dp.toPx(), 14.dp.toPx())) }
                composeRule.waitForIdle()
                composeRule.onNodeWithText("犯规 6 分").assertExists()
                composeRule.onRoot().performTouchInput { up() }
                composeRule.waitUntil(5_000) { server.requests("/api/match/snooker/stroke").size == 2 }
                val draggedFoul = server.requests("/api/match/snooker/stroke").last().bodyJson
                assertTrue("拖到 6 分上松手应记犯规 6 分", draggedFoul.getString("outcome") == "foul" && draggedFoul.getInt("penalty") == 6)
                composeRule.waitUntil(5_000) { !model.isSyncing }
                val afterFoul = server.requests("/api/match/snooker/stroke").size

                // 按住红球展开彩边，原地松手回到红球且不记分；滑到蓝色彩边上松手记蓝球。
                composeRule.onNodeWithText("轻点红球 +1，按住滑选彩球").assertExists()
                val redHub = composeRule.onNodeWithContentDescription("红球入袋", substring = true)
                redHub.performTouchInput {
                    down(center)
                    advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
                    move()
                }
                composeRule.waitForIdle()
                composeRule.onNodeWithText("滑到彩边上松手记分").assertExists()
                composeRule.onRoot().performTouchInput { up() }
                composeRule.waitForIdle()
                composeRule.onNodeWithText("轻点红球 +1，按住滑选彩球").assertExists()
                assertTrue("原地松手不应提交记分", server.requests("/api/match/snooker/stroke").size == afterFoul)

                redHub.performTouchInput {
                    down(center)
                    advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
                    moveBy(Offset(-36.dp.toPx(), 63.dp.toPx()))
                }
                composeRule.waitForIdle()
                composeRule.onNodeWithText("蓝球", useUnmergedTree = true).assertExists()
                composeRule.onRoot().performTouchInput { up() }
                composeRule.waitUntil(5_000) { server.requests("/api/match/snooker/stroke").size > afterFoul }
                val stroke = server.requests("/api/match/snooker/stroke").last().bodyJson
                assertTrue("滑到蓝球上松手应记蓝球", stroke.getInt("ball_on_value") == 5 && stroke.getBoolean("ball_on_potted"))
                composeRule.waitUntil(5_000) { !model.isSyncing }

                // 不等长按，按住一拖就展开；手指的轻微抖动仍算轻点。
                val afterHold = server.requests("/api/match/snooker/stroke").size
                redHub.performTouchInput {
                    down(center)
                    moveBy(Offset(-2.dp.toPx(), 3.dp.toPx()))
                }
                composeRule.waitForIdle()
                composeRule.onNodeWithText("滑到彩边上松手记分").assertDoesNotExist()
                redHub.performTouchInput { moveBy(Offset(-6.dp.toPx(), 12.dp.toPx())) }
                composeRule.waitForIdle()
                composeRule.onNodeWithText("滑到彩边上松手记分").assertExists()
                composeRule.onRoot().performTouchInput { moveBy(Offset(-28.dp.toPx(), 48.dp.toPx())) }
                composeRule.waitForIdle()
                composeRule.onNodeWithText("蓝球", useUnmergedTree = true).assertExists()
                composeRule.onRoot().performTouchInput { up() }
                composeRule.waitUntil(5_000) { server.requests("/api/match/snooker/stroke").size > afterHold }
                assertTrue("拖到蓝球上松手应记蓝球", server.requests("/api/match/snooker/stroke").last().bodyJson.getInt("ball_on_value") == 5)
                composeRule.waitUntil(5_000) { !model.isSyncing }

                val afterDrag = server.requests("/api/match/snooker/stroke").size
                redHub.performTouchInput {
                    down(center)
                    moveBy(Offset(-2.dp.toPx(), 3.dp.toPx()))
                    up()
                }
                composeRule.waitUntil(5_000) { server.requests("/api/match/snooker/stroke").size > afterDrag }
                assertTrue("手抖的轻点应记红球", server.requests("/api/match/snooker/stroke").last().bodyJson.getInt("ball_on_value") == 1)
                composeRule.onNodeWithText("轻点红球 +1，按住滑选彩球").assertExists()
            }
            assertTrue("撤销上一杆应在拨盘下方", hubBounds.bottom <= undoBounds.top)
            assertTrue(
                "撤销上一杆应在首屏内，undo.bottom=${undoBounds.bottom}, root.bottom=${rootBounds.bottom}",
                undoBounds.bottom <= rootBounds.bottom,
            )

            // 旧的记分说明、状态卡、底部撤销栏与赛制卡都不再出现。
            composeRule.onAllNodesWithText("记分操作").assertCountEquals(0)
            composeRule.onAllNodesWithText("当前击球：", substring = true).assertCountEquals(0)
            composeRule.onAllNodesWithText("撤销").assertCountEquals(0)
            composeRule.onAllNodesWithText("对局赛制").assertCountEquals(0)
            composeRule.onAllNodesWithText("邀请裁判扫码").assertCountEquals(0)
            composeRule.onNodeWithText("局分 0 : 0").assertExists()
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }

    @Test
    fun welcomeBrowseWithoutConsentShowsAgreementSheetBeforeContinuing() {
        var browseCalls = 0
        var loginCalls = 0
        composeRule.setContent {
            ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                WelcomeScreen(
                    agreementStore = InMemoryEntryFunnelAgreementStore(),
                    onOpenLogin = { loginCalls++ },
                    onBrowse = { browseCalls++ },
                    onOpenUserAgreement = {},
                    onOpenPrivacyPolicy = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("暂不同意").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("先逛逛").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("请阅读并同意以下条款").assertExists()
        assertTrue("未同意前不应进入首页", browseCalls == 0)
        assertTrue("未同意前不应打开登录页", loginCalls == 0)

        composeRule.onNodeWithText("同意并继续").performClick()
        composeRule.waitForIdle()

        assertTrue("同意后应回调 onBrowse", browseCalls == 1)
        assertTrue("点先逛逛后同意不应跳转登录页", loginCalls == 0)
    }

    @Test
    fun welcomePopsAgreementOnFirstLaunchAndAgreeingStaysOnWelcome() {
        val store = InMemoryEntryFunnelAgreementStore()
        var navigations = 0
        composeRule.setContent {
            ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                WelcomeScreen(
                    agreementStore = store,
                    onOpenLogin = { navigations++ },
                    onBrowse = { navigations++ },
                    onOpenUserAgreement = {},
                    onOpenPrivacyPolicy = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("请阅读并同意以下条款").assertExists()
        composeRule.onNodeWithText("同意并继续").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("请阅读并同意以下条款").assertDoesNotExist()
        composeRule.onNodeWithText("先逛逛").assertExists()
        assertTrue("首次弹窗同意后应停在欢迎页", navigations == 0)
        assertTrue("同意应被记录", store.hasConsentedAgreement())
        assertTrue("尚未离开欢迎页", !store.hasViewedWelcome())
    }

    @Test
    fun welcomeDoesNotPopAgreementWhenAlreadyAgreed() {
        composeRule.setContent {
            ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                WelcomeScreen(
                    agreementStore = InMemoryEntryFunnelAgreementStore(initialAgreed = true),
                    onOpenLogin = {},
                    onBrowse = {},
                    onOpenUserAgreement = {},
                    onOpenPrivacyPolicy = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("请阅读并同意以下条款").assertDoesNotExist()
    }

    @Test
    fun agreementSheetSummarisesCollectedDataAndPermissions() {
        composeRule.setContent {
            ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                AgreementConsentSheet(
                    onAgree = {},
                    onDecline = {},
                    onOpenUserAgreement = {},
                    onOpenPrivacyPolicy = {},
                )
            }
        }

        listOf(
            "收集的信息",
            "手机号、昵称、头像：登录和展示账号",
            "权限（用到时才申请，可拒绝）",
            "相机：扫描匹配码和裁判码",
            "位置：查找附近球馆、到店签到核对与添加球馆时定位",
            "相册：不申请权限，只读取你选中的图片",
        ).forEach { composeRule.onNodeWithText(it).assertExists() }
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp")
    fun agreementSheetKeepsButtonsReachableOnSmallScreenWithLargeFont() {
        var agreed = 0
        var declined = 0
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                ChasingPointsTheme(themeMode = ThemeMode.LIGHT) {
                    AgreementConsentSheet(
                        onAgree = { agreed++ },
                        onDecline = { declined++ },
                        onOpenUserAgreement = {},
                        onOpenPrivacyPolicy = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("隐私政策").assertIsDisplayed()
        composeRule.onNodeWithText("同意并继续").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("暂不同意").assertIsDisplayed().performClick()
        composeRule.runOnIdle {
            assertTrue("同意与暂不同意都应点得到", agreed == 1 && declined == 1)
        }
    }
}
