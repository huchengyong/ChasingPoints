package cn.dianzaozao.zhuifen

import androidx.compose.ui.test.junit4.createComposeRule
import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppNavigator
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.MatchLastAction
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.gear.GearStore
import cn.dianzaozao.zhuifen.features.match.detail.MatchDetailModel
import cn.dianzaozao.zhuifen.features.match.detail.MatchDetailScreen
import cn.dianzaozao.zhuifen.features.match.gear.MatchGearCardModel
import cn.dianzaozao.zhuifen.features.match.live.ConcedeUndo
import cn.dianzaozao.zhuifen.features.match.live.LiveMatchEntry
import cn.dianzaozao.zhuifen.features.match.live.LiveMatchModel
import cn.dianzaozao.zhuifen.features.match.live.LiveMatchScreen
import cn.dianzaozao.zhuifen.features.match.replay.MatchReplayModel
import cn.dianzaozao.zhuifen.features.match.replay.MatchReplayScreen
import cn.dianzaozao.zhuifen.features.match.report.MatchReportModel
import cn.dianzaozao.zhuifen.features.match.report.MatchReportScreen
import cn.dianzaozao.zhuifen.features.match.rules.ChasingScoreBreakdown
import cn.dianzaozao.zhuifen.features.match.rules.ChasingScoreSide
import cn.dianzaozao.zhuifen.features.match.rules.LiveMatchSnapshot
import cn.dianzaozao.zhuifen.features.match.rules.MatchRankDetail
import cn.dianzaozao.zhuifen.features.match.rules.MatchReplayResponse
import cn.dianzaozao.zhuifen.features.match.rules.MatchReport
import cn.dianzaozao.zhuifen.features.match.rules.MatchRewardItem
import cn.dianzaozao.zhuifen.features.match.rules.MatchRewardState
import cn.dianzaozao.zhuifen.features.match.rules.MatchRoundRecord
import cn.dianzaozao.zhuifen.features.match.rules.MatchSummaryItem
import cn.dianzaozao.zhuifen.features.match.rules.MemberReplayView
import cn.dianzaozao.zhuifen.features.match.rules.PoolMatchFormat
import cn.dianzaozao.zhuifen.features.match.rules.ReplayFrame
import cn.dianzaozao.zhuifen.features.match.rules.ReplaySummary
import cn.dianzaozao.zhuifen.features.match.rules.ReplayTrendPoint
import cn.dianzaozao.zhuifen.features.match.rules.SnookerBreakBall
import cn.dianzaozao.zhuifen.features.match.rules.SnookerMatchFormat
import cn.dianzaozao.zhuifen.features.vitalitychase.MatchChasePointsInfo
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Phase 5B 全部 7 组核心页面与视角的亮 / 暗双主题 JVM 快照测试，生成 14 张 PNG 至 `app/build/outputs/snapshots/`。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)
class Phase5BSnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val fixedNow: Instant = Instant.parse("2026-12-10T12:00:00Z")

    private val noopUploader = object : QiniuUploading {
        override suspend fun upload(
            data: ByteArray,
            uploadUrl: String,
            token: String,
            key: String,
        ): String = ""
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
    fun liveMatchPlayerSnapshots() = capturePool("LiveMatch_Player")

    /** 首局前：赛制胶囊可点，发起方可以取消对局。 */
    @Test
    fun liveMatchEightBallUnscoredSnapshots() = capturePool("LiveMatch_EightBallUnscored", score = 0 to 0)

    @Test
    fun liveMatchEightBallFormatFreeSnapshots() = capturePool("LiveMatch_EightBallFormatFree", score = 0 to 0) {
        it.toggleFormatEditor()
        it.selectFormatMode(PoolMatchFormat.FREE)
    }

    @Test
    fun liveMatchEightBallFormatRaceSnapshots() = capturePool("LiveMatch_EightBallFormatRace", score = 0 to 0) {
        it.toggleFormatEditor()
    }

    @Test
    fun liveMatchEightBallFreeSnapshots() = capturePool("LiveMatch_EightBallFree", format = PoolMatchFormat.FREE)

    @Test
    fun liveMatchEightBallLegacySnapshots() = capturePool("LiveMatch_EightBallLegacy", format = PoolMatchFormat.LEGACY)

    @Test
    fun liveMatchEightBallLastFrameSnapshots() =
        capturePool("LiveMatch_EightBallLastFrame", score = 4 to 6, matchMode = "practice") {
            it.tapWin(it.winDialOptions[2], actor = 2)
            assertNotNull(it.lastFrameWin)
        }

    @Test
    fun liveMatchEightBallLastFrameRefereeSnapshots() =
        capturePool("LiveMatch_EightBallLastFrameReferee", viewerRole = "referee", score = 4 to 6) {
            it.tapWin(it.refereeWinGroups[1].options[0], actor = 2)
            assertNotNull(it.lastFrameWin)
        }

    /** 裁判接管后选手端只读。 */
    @Test
    fun liveMatchEightBallReadonlySnapshots() =
        capturePool("LiveMatch_EightBallReadonly", refereeBound = true)

    /** 排位没有裁判：打满后对手有 30 秒确认，拨盘让位给说明。 */
    @Test
    fun liveMatchEightBallFinishPendingSnapshots() =
        capturePool("LiveMatch_EightBallFinishPending", score = 4 to 7, finishRequested = true)

    @Test
    fun liveMatchAmericanNineSnapshots() = capturePool("LiveMatch_AmericanNine", gameType = 4)

    @Test
    fun liveMatchAmericanNineRefereeSnapshots() =
        capturePool("LiveMatch_AmericanNineReferee", gameType = 4, viewerRole = "referee")

    @Test
    fun liveMatchRefereeSnapshots() = capturePool("LiveMatch_Referee", viewerRole = "referee")

    private fun capturePool(
        name: String,
        gameType: Int = 3,
        viewerRole: String = "player1",
        score: Pair<Int, Int> = 3 to 4,
        format: String = PoolMatchFormat.RACE_TO,
        matchMode: String = "ranked",
        refereeBound: Boolean = viewerRole == "referee",
        finishRequested: Boolean = false,
        prepare: suspend (LiveMatchModel) -> Unit = {},
    ) {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val unscored = score == 0 to 0
            val canScore = refereeBound == (viewerRole == "referee") && !finishRequested
            val special = if (gameType == 3) "炸清" else "大金"
            val model = LiveMatchModel.preloaded(
                session = session,
                matchId = 6001L,
                snapshot = LiveMatchSnapshot(
                    id = 6001L,
                    gameType = gameType,
                    gameTypeName = if (gameType == 3) "中式八球" else "美式九球",
                    matchMode = matchMode,
                    visibility = "public",
                    status = 1,
                    serverRevision = 12L,
                    isPlayer1 = true,
                    viewerRole = viewerRole,
                    refereeBound = refereeBound,
                    refereeUserId = if (refereeBound) 8899L else 0L,
                    refereeName = if (refereeBound) "王裁判" else "",
                    canScore = canScore,
                    canUndo = canScore,
                    canFinish = canScore && !unscored && format != PoolMatchFormat.RACE_TO,
                    canWithdrawFinish = finishRequested,
                    finishState = if (finishRequested) "pending_confirmation" else "none",
                    finishRequestedBy = if (finishRequested) 8801L else 0L,
                    finishRequestRemainingSeconds = if (finishRequested) 26 else null,
                    lastAction = if (unscored) {
                        null
                    } else {
                        MatchLastAction(actionType = "win", actor = 2, scoreChange = 1, description = "对手$special，赢下本局")
                    },
                    myScore = score.first,
                    opponentScore = score.second,
                    player1Score = score.first,
                    player2Score = score.second,
                    player1Id = 8801L,
                    player2Id = 8802L,
                    myName = "阿追",
                    opponentName = "林教练",
                    player1Name = "阿追",
                    player2Name = "林教练",
                    myVipLevel = 3,
                    opponentVipLevel = 1,
                    myRankLevel = 5,
                    opponentRankLevel = 4,
                    currentRound = score.first + score.second + 1,
                    matchFormat = format,
                    targetWins = if (format == PoolMatchFormat.RACE_TO) 7 else 0,
                    canChangeMatchFormat = unscored,
                    durationSeconds = 1_620L,
                ),
                entry = LiveMatchEntry.PARTICIPANT,
                now = { fixedNow },
                pageUserId = 8801L,
            )
            runBlocking { prepare(model) }

            captureLightAndDarkSnapshots(composeRule, name) {
                LiveMatchScreen(
                    session = session,
                    activity = ActivityStore(session = session),
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    matchId = 6001L,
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
    fun liveMatchSnookerSnapshots() = captureSnooker("LiveMatch_Snooker", foulFan = false)

    /** 对方已超分：左侧出现认输；按住犯规展开罚分扇面。 */
    @Test
    fun liveMatchSnookerFoulFanSnapshots() = captureSnooker("LiveMatch_SnookerFoulFan", foulFan = true)

    @Test
    fun liveMatchSnookerConcedeUndoSnapshots() = captureSnooker("LiveMatch_SnookerConcedeUndo", foulFan = false, conceded = true)

    private fun captureSnooker(name: String, foulFan: Boolean, conceded: Boolean = false) {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val activity = ActivityStore(session = session)
            val navigator = AppNavigator()
            val toast = ToastCenter(scope = toastScope)
            val snapshot = LiveMatchSnapshot(
                id = 6002L,
                gameType = 1,
                gameTypeName = "斯诺克",
                matchMode = "ranked",
                visibility = "public",
                status = 1,
                serverRevision = 28L,
                isPlayer1 = true,
                viewerRole = "player1",
                refereeBound = false,
                canScore = true,
                canUndo = true,
                canFinish = true,
                finishState = "none",
                lastAction = MatchLastAction(description = "我方打进红球 (+1)，当前单杆 48"),
                myScore = 2,
                opponentScore = 1,
                currentFrameMyScore = 48,
                currentFrameOpponentScore = if (foulFan) 148 else 24,
                currentFrameStarted = true,
                player1Id = 8801L,
                player2Id = 8804L,
                myName = "阿追",
                opponentName = "周斯诺",
                myVipLevel = 2,
                opponentVipLevel = 1,
                myRankLevel = 5,
                opponentRankLevel = 4,
                myWinRate = 62.0,
                opponentWinRate = 58.0,
                myMaxScore = 76,
                opponentMaxScore = 51,
                currentRound = 4,
                snookerRulesVersion = 2,
                snookerFormat = SnookerMatchFormat.RACE_TO,
                snookerTargetWins = 3,
                canChangeSnookerFormat = true,
                snookerPhase = "reds",
                snookerBallOn = "color_choice",
                snookerStriker = 1,
                snookerVisitNo = 7,
                snookerCurrentBreak = 48,
                // 罚分扇面场景带清彩一行，检查两行单杆的排版。
                snookerBreakBalls = listOf(
                    SnookerBreakBall(value = 1, count = 15),
                    SnookerBreakBall(value = 5, count = 2),
                    SnookerBreakBall(value = 7, count = 13),
                ) + if (foulFan) (2..6).map { SnookerBreakBall(value = it, count = 1, clearance = true) } else emptyList(),
                snookerRedsRemaining = 8,
                snookerFreeBallAvailable = false,
                snookerCueBallInHand = false,
                snookerMissWarningActive = false,
                snookerRespottedBlackPending = false,
                snookerPendingConcessionActor = 0,
            )
            val model = LiveMatchModel.preloaded(
                session = session,
                matchId = 6002L,
                snapshot = if (conceded) {
                    snapshot.copy(
                        opponentScore = 2,
                        currentFrameMyScore = 0,
                        currentFrameOpponentScore = 0,
                        currentRound = 5,
                        canUndo = false,
                        snookerBallOn = "red",
                        snookerBreakBalls = emptyList(),
                        snookerRedsRemaining = 15,
                    )
                } else {
                    snapshot
                },
                entry = LiveMatchEntry.PARTICIPANT,
                now = { fixedNow },
                // 提交中的倒计时停在原处，截图才能看到进度底色。
                concedeUndo = if (conceded) ConcedeUndo(revision = 28L, isPending = true) else null,
            )

            if (foulFan) {
                assertTrue(model.canConcedeSnookerFrame)
                model.openSnookerFoulFan()
                model.slideSnookerFoul(-60.0, 20.0)
            }

            captureLightAndDarkSnapshots(composeRule, name) {
                LiveMatchScreen(
                    session = session,
                    activity = activity,
                    navigator = navigator,
                    toast = toast,
                    matchId = 6002L,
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
    fun liveMatchNineBallSnapshots() = captureNineBall(
        "LiveMatch_NineBall",
        lastAction = MatchLastAction(actionType = "win", actor = 2, scoreChange = 7, description = "对手小金，得7分"),
    )

    /** 0:0 时不显示分差以外的得分信息，撤销只占位。 */
    @Test
    fun liveMatchNineBallUnscoredSnapshots() = captureNineBall("LiveMatch_NineBallUnscored", lastAction = null)

    @Test
    fun liveMatchNineBallRefereeSnapshots() = captureNineBall(
        "LiveMatch_NineBallReferee",
        lastAction = MatchLastAction(actionType = "foul", actor = 2, scoreChange = 1, description = "选手2犯规，选手1得1分"),
        isReferee = true,
    )

    private fun captureNineBall(name: String, lastAction: MatchLastAction?, isReferee: Boolean = false) {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val scores = if (lastAction == null) 0 to 0 else 23 to 18
            val model = LiveMatchModel.preloaded(
                session = session,
                matchId = 6004L,
                snapshot = LiveMatchSnapshot(
                    id = 6004L,
                    gameType = 2,
                    gameTypeName = "九球追分",
                    matchMode = "ranked",
                    visibility = "public",
                    status = 1,
                    serverRevision = 9L,
                    isPlayer1 = true,
                    viewerRole = if (isReferee) "referee" else "player1",
                    refereeBound = isReferee,
                    refereeUserId = if (isReferee) 8801L else 0L,
                    refereeName = if (isReferee) "王裁判" else "",
                    canScore = true,
                    canUndo = true,
                    canFinish = lastAction != null,
                    finishState = "none",
                    lastAction = lastAction,
                    myScore = scores.first,
                    opponentScore = scores.second,
                    player1Score = scores.first,
                    player2Score = scores.second,
                    player1Id = 8801L,
                    player2Id = 8802L,
                    myName = "阿追",
                    opponentName = "林教练",
                    player1Name = "阿追",
                    player2Name = "林教练",
                    myVipLevel = 3,
                    opponentVipLevel = 1,
                    myRankLevel = 5,
                    opponentRankLevel = 4,
                ),
                entry = LiveMatchEntry.PARTICIPANT,
                now = { fixedNow },
            )

            captureLightAndDarkSnapshots(composeRule, name) {
                LiveMatchScreen(
                    session = session,
                    activity = ActivityStore(session = session),
                    navigator = AppNavigator(),
                    toast = ToastCenter(scope = toastScope),
                    matchId = 6004L,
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
    fun matchReportSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val activity = ActivityStore(session = session)
            val gearStore = GearStore(session = session)
            val navigator = AppNavigator()
            val toast = ToastCenter(scope = toastScope)
            val report = MatchReport(
                id = 6004L,
                gameType = 3,
                status = 2,
                viewerRole = "player1",
                matchMode = "ranked",
                rankRulesVersion = 2,
                visibility = "public",
                myName = "阿追",
                myAvatar = "",
                myScore = 7,
                myWinRate = 66.7,
                myRankChange = 26,
                myRankDetails = listOf(
                    MatchRankDetail(label = "基础胜负分", value = 20),
                    MatchRankDetail(label = "清台表现加成", value = 6),
                ),
                opponentName = "林教练",
                opponentAvatar = "",
                opponentScore = 4,
                result = 1,
                opponentWinRate = 58.3,
                opponentRankChange = -18,
                summaryHighlights = listOf(
                    MatchSummaryItem(label = "炸清", value = "2 局", desc = "开球后一杆清台", tone = "gold"),
                    MatchSummaryItem(label = "最长连胜", value = "4 局", desc = "中盘连续取胜拉开差距", tone = "green"),
                ),
                summaryStats = listOf(
                    MatchSummaryItem(label = "总胜率", value = "63.6%", desc = "11 局赢下 7 局"),
                    MatchSummaryItem(label = "清台率", value = "27.3%", desc = "炸清 2 / 接清 1"),
                    MatchSummaryItem(label = "单局均时", value = "3 分 50 秒", desc = "总时长 42 分钟"),
                ),
                completionSource = "player_confirm",
                rankSettlementStatus = "counted",
                createdAt = "2026-12-10 19:20:00",
                durationSeconds = 2_520L,
                isPlayer1 = true,
                player1Id = 8801L,
                player2Id = 8802L,
                opponentId = 8802L,
                myVipLevel = 3,
                opponentVipLevel = 1,
                myRankLevel = 5,
                opponentRankLevel = 4,
                vitalityChange = 0,
                chasePoints = MatchChasePointsInfo(
                    status = "granted",
                    points = 12,
                ),
            )
            val model = MatchReportModel.preloaded(
                session = session,
                matchId = 6004L,
                report = report,
                reward = MatchRewardState.Ready(
                    items = listOf(
                        MatchRewardItem(
                            achievementId = 1003L,
                            achievementName = "炸清先锋",
                            description = "单场排位赛打出 2 次以上炸清",
                            rewardTitleName = "清台机器",
                        ),
                    ),
                ),
            )

            captureLightAndDarkSnapshots(composeRule, "MatchReport") {
                MatchReportScreen(
                    session = session,
                    gearStore = gearStore,
                    activity = activity,
                    qiniuUploader = noopUploader,
                    matchId = 6004L,
                    navigator = navigator,
                    toast = toast,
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
    fun matchDetailSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val gearStore = GearStore(session = session)
            val navigator = AppNavigator()
            val toast = ToastCenter(scope = toastScope)
            val snapshot = LiveMatchSnapshot(
                id = 6005L,
                gameType = 3,
                gameTypeName = "中式八球",
                matchMode = "ranked",
                visibility = "public",
                status = 2,
                isPlayer1 = true,
                viewerRole = "player1",
                myScore = 7,
                opponentScore = 4,
                player1Score = 7,
                player2Score = 4,
                player1Id = 8801L,
                player2Id = 8802L,
                myName = "阿追",
                opponentName = "林教练",
                opponentId = 8802L,
                myVipLevel = 3,
                opponentVipLevel = 1,
                myRankLevel = 5,
                opponentRankLevel = 4,
                myWinRate = 66.7,
                opponentWinRate = 58.3,
                totalRounds = 11,
                durationSeconds = 2_460L,
                createdAt = "2026-12-10 19:20:00",
                result = 1,
                rounds = listOf(
                    MatchRoundRecord(roundNumber = 1, player1Score = 1, player2Score = 0, winner = 1, winType = "break_clear"),
                    MatchRoundRecord(roundNumber = 2, player1Score = 1, player2Score = 1, winner = 2, winType = "normal"),
                    MatchRoundRecord(roundNumber = 3, player1Score = 2, player2Score = 1, winner = 1, winType = "continue_clear"),
                    MatchRoundRecord(roundNumber = 4, player1Score = 3, player2Score = 1, winner = 1, winType = "normal"),
                    MatchRoundRecord(roundNumber = 5, player1Score = 3, player2Score = 2, winner = 2, winType = "normal"),
                ),
            )
            val hiddenGear = MatchGearCardModel.preloaded(
                session = session,
                matchId = 6005L,
                phase = MatchGearCardModel.Phase.Hidden,
                enabled = false,
            )
            val model = MatchDetailModel.preloadedSnapshot(
                session = session,
                matchId = 6005L,
                snapshot = snapshot,
                gearModel = hiddenGear,
            )

            captureLightAndDarkSnapshots(composeRule, "MatchDetail") {
                MatchDetailScreen(
                    session = session,
                    gearStore = gearStore,
                    qiniuUploader = noopUploader,
                    matchId = 6005L,
                    navigator = navigator,
                    toast = toast,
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
    fun matchDetailSpectateSnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = server.makeSession(InMemoryCredentialStore())
            val gearStore = GearStore(session = session)
            val navigator = AppNavigator()
            val toast = ToastCenter(scope = toastScope)
            val snapshot = LiveMatchSnapshot(
                id = 6006L,
                gameType = 3,
                gameTypeName = "中式八球",
                matchMode = "ranked",
                visibility = "public",
                status = 1,
                viewerRole = "spectator",
                refereeBound = true,
                refereeUserId = 8899L,
                refereeName = "王裁判",
                refereeAvatar = "",
                player1Score = 4,
                player2Score = 3,
                player1Id = 8801L,
                player2Id = 8803L,
                player1Name = "阿追",
                player2Name = "陈清台",
                player1VipLevel = 3,
                player2VipLevel = 2,
                player1RankLevel = 6,
                player2RankLevel = 5,
                currentRound = 8,
                totalRounds = 7,
                durationSeconds = 1_380L,
                createdAt = "2026-12-10 20:10:00",
                rounds = listOf(
                    MatchRoundRecord(roundNumber = 1, player1Score = 1, player2Score = 0, winner = 1, winType = "break_clear"),
                    MatchRoundRecord(roundNumber = 2, player1Score = 1, player2Score = 1, winner = 2, winType = "continue_clear"),
                    MatchRoundRecord(roundNumber = 3, player1Score = 2, player2Score = 1, winner = 1, winType = "normal"),
                    MatchRoundRecord(roundNumber = 4, player1Score = 2, player2Score = 2, winner = 2, winType = "normal"),
                    MatchRoundRecord(roundNumber = 5, player1Score = 3, player2Score = 2, winner = 1, winType = "break_clear"),
                ),
            )
            val hiddenGear = MatchGearCardModel.preloaded(
                session = session,
                matchId = 6006L,
                phase = MatchGearCardModel.Phase.Hidden,
                enabled = false,
            )
            val model = MatchDetailModel.preloadedSnapshot(
                session = session,
                matchId = 6006L,
                snapshot = snapshot,
                mode = "spectate",
                gearModel = hiddenGear,
            )

            captureLightAndDarkSnapshots(composeRule, "MatchDetail_Spectate") {
                MatchDetailScreen(
                    session = session,
                    gearStore = gearStore,
                    qiniuUploader = noopUploader,
                    matchId = 6006L,
                    mode = "spectate",
                    navigator = navigator,
                    toast = toast,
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
    fun matchReplaySnapshots() {
        val server = StubHttpServer()
        val toastScope = newToastScope()
        try {
            val session = restoredSession(server)
            val navigator = AppNavigator()
            val response = MatchReplayResponse(
                success = true,
                gameType = MemberReplayView.GAME_TYPE_NINE_BALL,
                locked = false,
                viewerActor = 1,
                frameCount = 1,
                frameOnly = false,
                detailTruncated = false,
                summary = ReplaySummary(
                    myFrameWins = 14,
                    opponentFrameWins = 9,
                    myMaxRun = 6,
                    opponentMaxRun = 4,
                    scoreBreakdown = ChasingScoreBreakdown(
                        available = true,
                        player1 = ChasingScoreSide(
                            score = 14,
                            normalWins = 4,
                            smallGolds = 2,
                            bigGolds = 1,
                            foulCount = 2,
                            foulPointsGiven = 2,
                            otherPoints = 0,
                        ),
                        player2 = ChasingScoreSide(
                            score = 9,
                            normalWins = 5,
                            smallGolds = 1,
                            bigGolds = 0,
                            foulCount = 2,
                            foulPointsGiven = 2,
                            otherPoints = 0,
                        ),
                    ),
                ),
                frames = listOf(
                    ReplayFrame(
                        frameNo = 1,
                        winner = 1,
                        myScore = 14,
                        opponentScore = 9,
                        durationSeconds = 2_180,
                        maxDeficit = 3,
                        keyTags = listOf("comeback"),
                        myMaxRun = 6,
                        opponentMaxRun = 4,
                        myFoulCount = 2,
                        opponentFoulCount = 2,
                        trend = listOf(
                            ReplayTrendPoint(step = 1, diff = -1),
                            ReplayTrendPoint(step = 2, diff = -3),
                            ReplayTrendPoint(step = 3, diff = -1),
                            ReplayTrendPoint(step = 4, diff = 1),
                            ReplayTrendPoint(step = 5, diff = 4),
                            ReplayTrendPoint(step = 6, diff = 3),
                            ReplayTrendPoint(step = 7, diff = 6),
                            ReplayTrendPoint(step = 8, diff = 4),
                            ReplayTrendPoint(step = 9, diff = 5),
                        ),
                    ),
                ),
            )
            val replayView = MemberReplayView.resolveReplayView(
                response = response,
                canShowPurchase = false,
            )
            val model = MatchReplayModel.preloaded(
                session = session,
                matchId = 6007L,
                view = replayView,
            )

            captureLightAndDarkSnapshots(composeRule, "MatchReplay") {
                MatchReplayScreen(
                    session = session,
                    matchId = 6007L,
                    navigator = navigator,
                    onBack = {},
                    model = model,
                )
            }
        } finally {
            toastScope.cancel()
            server.shutdown()
        }
    }
}
