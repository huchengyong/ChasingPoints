package cn.dianzaozao.zhuifen.features.match.live

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.MatchLastAction
import cn.dianzaozao.zhuifen.core.realtime.RealtimeMessage
import cn.dianzaozao.zhuifen.core.realtime.WSMessageType
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import cn.dianzaozao.zhuifen.features.match.rules.BoardLastScore
import cn.dianzaozao.zhuifen.features.match.rules.LiveMatchSnapshot
import cn.dianzaozao.zhuifen.features.match.rules.PoolMatchFormat
import cn.dianzaozao.zhuifen.features.match.rules.SnookerDial
import cn.dianzaozao.zhuifen.features.match.rules.SnookerMatchFormat
import cn.dianzaozao.zhuifen.features.match.rules.SnookerV2
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 逐条对应 iOS `LiveMatchModelTests` 与 `LiveMatchSnapshotTests` 预置状态的 JVM 单测。 */
class LiveMatchModelTest {

    private data class OpenCall(
        val matchId: Long,
        val allowAnonymous: Boolean,
    )

    private class FakeLiveChannel(
        initialConnected: Boolean = true,
    ) : LiveMatchChannel {
        @Volatile
        override var isConnected: Boolean = initialConnected

        val openCalls = CopyOnWriteArrayList<OpenCall>()
        val activeValues = CopyOnWriteArrayList<Boolean>()
        val syncRequests = AtomicInteger(0)
        val closeCount = AtomicInteger(0)
        private val handlers = ConcurrentHashMap<UUID, (RealtimeMessage) -> Unit>()

        override suspend fun openLive(matchId: Long, allowAnonymous: Boolean) {
            openCalls.add(OpenCall(matchId = matchId, allowAnonymous = allowAnonymous))
        }

        override suspend fun requestLiveSync() {
            syncRequests.incrementAndGet()
        }

        override fun setLiveActive(active: Boolean) {
            activeValues.add(active)
        }

        override fun closeLive() {
            closeCount.incrementAndGet()
            isConnected = false
        }

        override fun observeLive(handler: (RealtimeMessage) -> Unit): UUID {
            val token = UUID.randomUUID()
            handlers[token] = handler
            return token
        }

        override fun stopObservingLive(token: UUID) {
            handlers.remove(token)
        }

        fun send(type: String, body: JSONObject) {
            val message = RealtimeMessage(
                type = type,
                payload = body.toString().encodeToByteArray(),
            )
            handlers.values.forEach { it(message) }
        }

        val observerCount: Int get() = handlers.size
    }

    // 夹具与辅助方法

    private fun withServer(block: suspend CoroutineScope.(StubHttpServer) -> Unit) = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            block(server)
        } finally {
            server.shutdown()
        }
    }

    private suspend fun makeRestoredSession(server: StubHttpServer, userId: Long = 1L): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson(AuthFixtures.userInfoJson(id = userId))))
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = server.makeSession(credentialStore = store)
        session.restore()
        return session
    }

    private suspend fun makeModel(
        server: StubHttpServer,
        entry: LiveMatchEntry = LiveMatchEntry.AUTOMATIC,
        channel: FakeLiveChannel = FakeLiveChannel(),
        now: () -> Instant = Instant::now,
        sleepMs: suspend (Long) -> Unit = { _ -> },
        onSettled: () -> Unit = {},
        onRankInvalidated: () -> Unit = {},
    ): Pair<LiveMatchModel, SessionStore> {
        val session = makeRestoredSession(server)
        val model = LiveMatchModel(
            session = session,
            matchId = 88L,
            entry = entry,
            channel = channel,
            now = now,
            sleepMs = sleepMs,
            dispatcher = Dispatchers.Default,
            onMatchSettled = onSettled,
            onRankInvalidated = onRankInvalidated,
        )
        return model to session
    }

    private fun jsonObj(vararg pairs: Pair<String, Any?>): JSONObject {
        val obj = JSONObject()
        for ((k, v) in pairs) {
            when (v) {
                null -> obj.put(k, JSONObject.NULL)
                is List<*> -> obj.put(k, JSONArray(v))
                else -> obj.put(k, v)
            }
        }
        return obj
    }

    private fun detailJson(
        id: Long = 88L,
        viewerRole: String = "player1",
        isPlayer1: Boolean = true,
        gameType: Int = 3,
        status: Int = 1,
        revision: Long = 5L,
        canScore: Boolean = true,
        canUndo: Boolean = true,
        canFinish: Boolean = true,
        canRequestFinish: Boolean = false,
        canConfirmFinish: Boolean = false,
        canDisputeFinish: Boolean = false,
        canWithdrawFinish: Boolean = false,
        finishState: String = "none",
        finishRequestedBy: Long = 0L,
        remainingSeconds: Int? = null,
        myScore: Int = 0,
        opponentScore: Int = 0,
        frameStarted: Boolean = true,
        frameMy: Int = 0,
        frameOpponent: Int = 0,
        currentRound: Int = 1,
        challengeId: Long = 0L,
        matchMode: String = "ranked",
        matchFormat: String = "legacy",
        targetWins: Int = 0,
        canChangeMatchFormat: Boolean = false,
        refereeBound: Boolean = false,
        extra: Map<String, Any?> = emptyMap(),
    ): JSONObject {
        val obj = jsonObj(
            "id" to id,
            "challenge_id" to challengeId,
            "game_type" to gameType,
            "match_mode" to matchMode,
            "status" to status,
            "server_revision" to revision,
            "is_player1" to isPlayer1,
            "viewer_role" to viewerRole,
            "referee_bound" to refereeBound,
            "can_score" to canScore,
            "can_undo" to canUndo,
            "can_finish" to canFinish,
            "can_request_finish" to canRequestFinish,
            "can_confirm_finish" to canConfirmFinish,
            "can_dispute_finish" to canDisputeFinish,
            "can_withdraw_finish" to canWithdrawFinish,
            "finish_state" to finishState,
            "finish_requested_by" to finishRequestedBy,
            "my_score" to myScore,
            "opponent_score" to opponentScore,
            "current_frame_started" to frameStarted,
            "current_frame_my_score" to frameMy,
            "current_frame_opponent_score" to frameOpponent,
            "current_round" to currentRound,
            "match_format" to matchFormat,
            "target_wins" to targetWins,
            "can_change_match_format" to canChangeMatchFormat,
            "my_name" to "我",
            "opponent_name" to "对手",
            "my_win_rate" to 55,
            "opponent_win_rate" to 45,
            "duration_seconds" to 65,
        )
        if (remainingSeconds != null) {
            obj.put("finish_request_remaining_seconds", remainingSeconds)
        }
        for ((k, v) in extra) {
            when (v) {
                null -> obj.put(k, JSONObject.NULL)
                is List<*> -> obj.put(k, JSONArray(v))
                else -> obj.put(k, v)
            }
        }
        return obj
    }

    private fun publicDetailJson(
        id: Long = 88L,
        gameType: Int = 3,
        status: Int = 1,
        revision: Long = 5L,
        player1Score: Int = 2,
        player2Score: Int = 1,
    ): JSONObject = jsonObj(
        "id" to id,
        "game_type" to gameType,
        "status" to status,
        "server_revision" to revision,
        "player1_id" to 11L,
        "player1_name" to "选手甲",
        "player1_avatar" to "",
        "player2_id" to 12L,
        "player2_name" to "选手乙",
        "player2_avatar" to "",
        "player1_score" to player1Score,
        "player2_score" to player2Score,
        "current_frame_started" to true,
        "current_round" to 2,
        "total_rounds" to 3,
        "duration_seconds" to 120L,
    )

    private fun stubDetail(server: StubHttpServer, match: JSONObject) {
        server.stub("GET", "/api/match/detail", StubHttpServer.json(jsonObj("success" to true, "match" to match).toString()))
    }

    private fun stubPublic(server: StubHttpServer, match: JSONObject) {
        server.stub("GET", "/api/public/match/detail", StubHttpServer.json(jsonObj("success" to true, "match" to match).toString()))
    }

    private fun stubJson(server: StubHttpServer, method: String, path: String, body: JSONObject, status: Int = 200) {
        server.stub(method, path, StubHttpServer.json(body.toString(), status = status))
    }

    private fun snookerV1Extra(
        redBallCount: Int = 3,
        clearanceStarted: Boolean = false,
        clearedColors: List<Int> = emptyList(),
        expectedClearanceScore: Int = 0,
        clearanceCompleted: Boolean = false,
        canChangeFormat: Boolean = false,
    ): Map<String, Any?> = mapOf(
        "snooker_rules_version" to 1,
        "snooker_format" to "free",
        "snooker_target_wins" to 0,
        "can_change_snooker_format" to canChangeFormat,
        "red_ball_count" to redBallCount,
        "snooker_clearance_started" to clearanceStarted,
        "snooker_cleared_colors" to clearedColors,
        "snooker_expected_clearance_score" to expectedClearanceScore,
        "snooker_clearance_completed" to clearanceCompleted,
    )

    private fun snookerV2Extra(
        ballOn: String = "red",
        phase: String = "reds",
        striker: Int = 1,
        redsRemaining: Int = 10,
        freeBallAvailable: Boolean = false,
        cueBallInHand: Boolean = false,
        missWarning: Boolean = false,
        respottedBlackPending: Boolean = false,
        pendingConcessionActor: Int = 0,
        pendingConcessionScope: String = "",
        canChangeFormat: Boolean = true,
    ): Map<String, Any?> = mapOf(
        "snooker_rules_version" to 2,
        "snooker_format" to "race_to",
        "snooker_target_wins" to 3,
        "best_of_frames" to 5,
        "can_change_snooker_format" to canChangeFormat,
        "starting_actor" to 1,
        "snooker_phase" to phase,
        "snooker_ball_on" to ballOn,
        "snooker_striker" to striker,
        "snooker_visit_no" to 2,
        "snooker_current_break" to 5,
        "snooker_reds_remaining" to redsRemaining,
        "snooker_free_ball_available" to freeBallAvailable,
        "snooker_cue_ball_in_hand" to cueBallInHand,
        "snooker_miss_warning_active" to missWarning,
        "snooker_respotted_black_pending" to respottedBlackPending,
        "snooker_pending_concession_actor" to pendingConcessionActor,
        "snooker_pending_concession_scope" to pendingConcessionScope,
        "red_ball_count" to 0,
        "snooker_clearance_started" to false,
        "snooker_cleared_colors" to emptyList<Int>(),
        "snooker_expected_clearance_score" to 0,
        "snooker_clearance_completed" to false,
    )

    private suspend fun makeSnookerV2Model(
        server: StubHttpServer,
        viewerRole: String = "player1",
        isPlayer1: Boolean = true,
        extra: Map<String, Any?>? = null,
    ): Pair<LiveMatchModel, SessionStore> {
        stubDetail(
            server,
            detailJson(
                viewerRole = viewerRole,
                isPlayer1 = isPlayer1,
                gameType = 1,
                extra = extra ?: snookerV2Extra(),
            ),
        )
        val (model, session) = makeModel(server)
        model.start()
        return model to session
    }

    // 1. 入口

    @Test
    fun testParticipantLoadsDetailAndConnectsChannel() = withServer { server ->
        stubDetail(server, detailJson(myScore = 2, opponentScore = 1, frameMy = 1, frameOpponent = 0))
        val channel = FakeLiveChannel()
        val (model, session) = makeModel(server, channel = channel)
        try {
            model.start()

            assertEquals(LiveMatchModel.Phase.Ready, model.phase)
            assertEquals(3, model.gameType)
            assertEquals("中式八球", model.gameTypeName)
            assertEquals(2, model.myScore)
            assertEquals(1, model.opponentScore)
            assertEquals(1, model.currentFrameMyScore)
            assertEquals(5L, model.serverRevision)
            assertEquals("1分钟", model.durationText)
            assertEquals(1, channel.openCalls.size)
            assertEquals(false, channel.openCalls.first().allowAnonymous)
            assertTrue(model.isConnected)
            assertNotNull(session.currentIdentity)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSpectatorEntryReadsPublicDetailAndIsReadOnly() = withServer { server ->
        stubPublic(server, publicDetailJson())
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, entry = LiveMatchEntry.SPECTATOR, channel = channel)
        try {
            model.start()

            assertEquals(LiveMatchModel.Phase.Ready, model.phase)
            assertEquals("spectator", model.viewerRole)
            assertTrue(model.isSpectator)
            assertEquals(2, model.myScore)
            assertEquals(1, model.opponentScore)
            assertEquals("选手甲", model.myInfo.nickname)
            assertEquals("选手乙", model.opponentInfo.nickname)
            assertFalse(model.viewerUi.showActionPanel)
            assertEquals("当前为只读观赛", model.readonlyTitle)
            assertEquals(true, channel.openCalls.first().allowAnonymous)
            assertEquals(0, server.requestCount("/api/match/current"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSignedInNonParticipantFallsBackToPublicDetail() = withServer { server ->
        stubJson(server, "GET", "/api/match/detail", jsonObj("success" to false, "match" to null))
        stubPublic(server, publicDetailJson())
        val (model, _) = makeModel(server)
        try {
            model.start()

            assertEquals(LiveMatchModel.Phase.Ready, model.phase)
            assertEquals("spectator", model.viewerRole)
            assertEquals(2, model.myScore)
            assertEquals(1, server.requestCount("/api/public/match/detail"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testCompletedMatchLeavesForHistoryWithoutConnecting() = withServer { server ->
        stubDetail(server, detailJson(status = 2))
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()

            assertEquals(LiveMatchDestination.MatchHistory, model.destination)
            assertEquals(0, channel.openCalls.size)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testCurrentMatchMismatchLeavesForHistoryAndMatchingCurrentAppliesFormat() = withServer { server ->
        stubDetail(server, detailJson(status = 1, revision = 5, currentRound = 1))
        stubJson(
            server,
            "GET",
            "/api/match/current",
            jsonObj(
                "success" to true,
                "match" to currentMatchJson(id = 999L, revision = 10L, currentRound = 3),
            ),
        )
        val channel = FakeLiveChannel()
        val (mismatchModel, _) = makeModel(server, channel = channel)
        try {
            mismatchModel.start()
            assertEquals(LiveMatchDestination.MatchHistory, mismatchModel.destination)
            assertEquals(0, channel.openCalls.size)
        } finally {
            mismatchModel.stop()
        }

        stubJson(
            server,
            "GET",
            "/api/match/current",
            jsonObj(
                "success" to true,
                "match" to currentMatchJson(
                    id = 88L,
                    revision = 12L,
                    currentRound = 4,
                    matchFormat = PoolMatchFormat.RACE_TO,
                    targetWins = 7,
                    canChangeMatchFormat = true,
                ),
            ),
        )
        val (matchingModel, _) = makeModel(server)
        try {
            matchingModel.start()
            assertEquals(LiveMatchModel.Phase.Ready, matchingModel.phase)
            assertEquals(12L, matchingModel.serverRevision)
            assertEquals(4, matchingModel.currentRound)
            assertEquals(PoolMatchFormat.RACE_TO, matchingModel.matchFormat)
            assertEquals(7, matchingModel.targetWins)
            assertTrue(matchingModel.canChangeMatchFormat)
        } finally {
            matchingModel.stop()
        }
    }

    @Test
    fun testLoadFailureShowsMessageAndRetryRecovers() = withServer { server ->
        stubJson(
            server,
            "GET",
            "/api/match/detail",
            jsonObj("success" to false, "message" to "对局不存在"),
            status = 404,
        )
        val (model, _) = makeModel(server)
        try {
            model.start()
            val failed = model.phase as? LiveMatchModel.Phase.Failed
            assertNotNull(failed)
            assertTrue(failed!!.message.isNotEmpty())

            stubDetail(server, detailJson())
            model.retry()
            assertEquals(LiveMatchModel.Phase.Ready, model.phase)
        } finally {
            model.stop()
        }
    }

    // 2. 修订号

    @Test
    fun testStalePushIsDroppedAndNewerPushApplies() = withServer { server ->
        stubDetail(server, detailJson(revision = 5, myScore = 1, opponentScore = 0))
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()

            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj("server_revision" to 3, "player1_score" to 9, "player2_score" to 9),
            )
            assertEquals(1, model.myScore)
            assertEquals(5L, model.serverRevision)

            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj("server_revision" to 6, "player1_score" to 2, "player2_score" to 1),
            )
            assertEquals(2, model.myScore)
            assertEquals(6L, model.serverRevision)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testWriteResponseAheadOfPushWinsAndPushAheadOfResponseWins() = withServer { server ->
        stubDetail(server, detailJson(revision = 5))
        stubJson(
            server,
            "POST",
            "/api/match/round/end",
            jsonObj("success" to true, "server_revision" to 6, "my_score" to 1, "opponent_score" to 0),
        )
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()

            model.addRoundWin(winType = "normal")
            assertEquals(1, model.myScore)
            assertEquals(6L, model.serverRevision)

            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj("server_revision" to 5, "player1_score" to 0, "player2_score" to 0),
            )
            assertEquals(1, model.myScore)

            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj(
                    "server_revision" to 8,
                    "player1_score" to 3,
                    "player2_score" to 0,
                    "current_frame_player1_score" to 0,
                    "current_frame_player2_score" to 0,
                ),
            )
            assertEquals(3, model.myScore)
            assertEquals(8L, model.serverRevision)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testScoreUpdateSwapsSidesForPlayerTwo() = withServer { server ->
        stubDetail(server, detailJson(viewerRole = "player2", isPlayer1 = false))
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()

            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj(
                    "server_revision" to 6,
                    "player1_score" to 3,
                    "player2_score" to 1,
                    "my_score" to 3,
                    "opponent_score" to 1,
                    "current_frame_player1_score" to 2,
                    "current_frame_player2_score" to 0,
                ),
            )

            assertEquals(1, model.myScore)
            assertEquals(3, model.opponentScore)
            assertEquals(0, model.currentFrameMyScore)
            assertEquals(2, model.currentFrameOpponentScore)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testRoundEndToastUsesViewerPerspective() = withServer { server ->
        stubDetail(server, detailJson(viewerRole = "player2", isPlayer1 = false, gameType = 1, extra = snookerV1Extra()))
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()

            channel.send(
                WSMessageType.roundEnd,
                jsonObj(
                    "server_revision" to 6,
                    "player1_score" to 3,
                    "player2_score" to 1,
                    "winner" to 1,
                    "actor" to "me",
                ),
            )

            assertEquals("对手赢得本局", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testARecordedFrameShowsOnTheBoardWithoutAPopUp() {
        for (gameType in 2..4) {
            for (viewerRole in listOf("player1", "referee")) {
                withServer { server ->
                    stubDetail(server, detailJson(viewerRole = viewerRole, gameType = gameType))
                    val channel = FakeLiveChannel()
                    val (model, _) = makeModel(server, channel = channel)
                    try {
                        model.start()

                        channel.send(
                            WSMessageType.roundEnd,
                            jsonObj(
                                "server_revision" to 6,
                                "player1_score" to 0,
                                "player2_score" to 1,
                                "winner" to 2,
                                "actor" to "opponent",
                            ),
                        )

                        assertEquals(1, model.opponentScore)
                        assertNull(model.toastMessage)
                    } finally {
                        model.stop()
                    }
                }
            }
        }
    }

    // 3. 写锁与失败提示

    @Test
    fun testDuplicateTapWhileWriteInFlightIsIgnored() = withServer { server ->
        stubDetail(server, detailJson())
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        server.stub("POST", "/api/match/round/end") {
            entered.countDown()
            release.await(3, TimeUnit.SECONDS)
            StubHttpServer.json(jsonObj("success" to true, "server_revision" to 6).toString())
        }
        val (model, _) = makeModel(server)
        try {
            model.start()

            val first = async { model.addRoundWin(winType = "normal") }
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            model.addRoundWin(winType = "normal")
            release.countDown()
            first.await()

            assertEquals(1, server.requestCount("/api/match/round/end"))
        } finally {
            release.countDown()
            model.stop()
        }
    }

    @Test
    fun testWriteWithoutScorePermissionOnlyShowsHint() = withServer { server ->
        stubDetail(server, detailJson(canScore = false))
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.addRoundWin(winType = "normal")

            assertEquals("当前只有裁判可以记分", model.toastMessage)
            assertEquals(0, server.requestCount("/api/match/round/end"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testFailedWriteShowsServerMessage() = withServer { server ->
        stubDetail(server, detailJson())
        stubJson(
            server,
            "POST",
            "/api/match/round/end",
            jsonObj("success" to false, "message" to "比分已更新，请重试"),
        )
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.addRoundWin(winType = "normal")

            assertEquals("比分已更新，请重试", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testWritePayloadCarriesIdempotencyAndRevision() = withServer { server ->
        stubDetail(server, detailJson(revision = 12))
        stubJson(server, "POST", "/api/match/round/end", jsonObj("success" to true, "server_revision" to 13))
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.addRoundWin(winType = "break_clear", score = 1, winnerActor = 2)

            val body = server.requests("/api/match/round/end").first().bodyJson
            assertEquals(88, body.getInt("match_id"))
            assertEquals(12, body.getInt("base_revision"))
            assertEquals("break_clear", body.getString("win_type"))
            assertEquals(2, body.getInt("winner"))
            assertTrue(body.getString("client_action_id").isNotEmpty())
        } finally {
            model.stop()
        }
    }

    @Test
    fun testUndoRequestsSyncAndShowsResultMessage() = withServer { server ->
        stubDetail(
            server,
            detailJson(
                extra = mapOf(
                    "last_action" to jsonObj("action_type" to "win", "description" to "我方赢下本局"),
                ),
            ),
        )
        stubJson(
            server,
            "POST",
            "/api/match/undo",
            jsonObj(
                "success" to true,
                "server_revision" to 6,
                "message" to "已撤销上一步",
                "snapshot" to jsonObj("server_revision" to 6, "last_action" to null),
            ),
        )
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()
            assertEquals("我方赢下本局", model.lastAction?.description)

            model.undo()

            waitUntil { channel.syncRequests.get() == 1 }
            assertEquals("已撤销上一步", model.toastMessage)
            assertNull(model.lastAction)
        } finally {
            model.stop()
        }
    }

    // 4. 赛制

    @Test
    fun testSavingMatchFormatSendsOnlyRevisionAndUpdatesState() = withServer { server ->
        stubDetail(server, detailJson(canChangeMatchFormat = true))
        stubJson(
            server,
            "POST",
            "/api/match/format",
            jsonObj(
                "success" to true,
                "snapshot" to jsonObj(
                    "game_type" to 3,
                    "server_revision" to 6,
                    "match_format" to "race_to",
                    "target_wins" to 7,
                    "can_change_match_format" to true,
                ),
            ),
        )
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.toggleFormatEditor()
            model.selectFormatMode(PoolMatchFormat.RACE_TO)
            model.setDraftTargetWins(7)
            model.saveMatchFormat()

            assertEquals(PoolMatchFormat.RACE_TO, model.matchFormat)
            assertEquals(7, model.targetWins)
            assertEquals("抢 7", model.matchFormatLabel)
            assertNull("记分牌上已经是新赛制", model.toastMessage)
            assertFalse(model.isFormatEditorShown)
            assertEquals(6L, model.serverRevision)

            val body = server.requests("/api/match/format").first().bodyJson
            assertFalse(body.has("client_action_id"))
            assertEquals(5, body.getInt("base_revision"))
            assertEquals(7, body.getInt("target_wins"))
            assertEquals("race_to", body.getString("match_format"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testFormatSaveFailureKeepsEditorAndShowsInlineError() = withServer { server ->
        stubDetail(server, detailJson(canChangeMatchFormat = true))
        stubJson(
            server,
            "POST",
            "/api/match/format",
            jsonObj("success" to false, "message" to "比分已变化，请重新核对"),
        )
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.toggleFormatEditor()
            model.saveMatchFormat()

            assertTrue(model.isFormatEditorShown)
            assertEquals("比分已变化，请重新核对", model.formatError)
        } finally {
            model.stop()
        }
    }

    // 5. 结束流程

    @Test
    fun testRequestFinishShowsExactCopyThenSubmits() = withServer { server ->
        stubDetail(server, detailJson(canRequestFinish = true))
        stubJson(server, "POST", "/api/match/finish/request", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.requestFinish()
            val confirm = model.confirm
            assertEquals("发起结束确认", confirm?.title)
            assertEquals("发起结束", confirm?.confirmTitle)
            assertEquals(
                "比分将冻结，对手需在30秒内确认；期间你可撤销，无人处理则按当前比分自动结束，之后不能再提出异议。",
                confirm?.message,
            )

            model.acceptConfirm()
            waitUntil { server.requestCount("/api/match/finish/request") == 1 && model.toastMessage == "已发起结束，等待对方确认" }
            assertEquals("已发起结束，等待对方确认", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testResponderSeesDialogAndSwipeConfirmSubmitsConfirm() = withServer { server ->
        stubDetail(
            server,
            detailJson(
                canConfirmFinish = true,
                canDisputeFinish = true,
                finishState = "pending_confirmation",
                finishRequestedBy = 99L,
                remainingSeconds = 30,
            ),
        )
        stubJson(
            server,
            "POST",
            "/api/match/finish/confirm",
            jsonObj(
                "success" to true,
                "server_revision" to 6,
                "snapshot" to jsonObj("status" to 2, "server_revision" to 6),
            ),
        )
        val (model, _) = makeModel(server)
        try {
            model.start()

            assertTrue(model.showFinishConfirmDialog)
            assertEquals("对手申请结束对局", model.finishConfirmView.title)
            assertEquals(30, model.finishSecondsLeft)

            model.commitSlide()

            assertEquals(1, server.requestCount("/api/match/finish/confirm"))
            assertEquals(LiveMatchDestination.Result(88L), model.destination)
            assertEquals("已确认结束并完成结算", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testFinishPushReadsNestedSnapshot() = withServer { server ->
        stubDetail(server, detailJson())
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()

            channel.send(
                WSMessageType.matchFinishRequest,
                jsonObj(
                    "server_revision" to 6,
                    "finish_state" to "pending_confirmation",
                    "finish_requested_by" to 99L,
                    "snapshot" to jsonObj(
                        "server_revision" to 6,
                        "status" to 1,
                        "finish_state" to "pending_confirmation",
                        "finish_requested_by" to 99L,
                        "finish_request_remaining_seconds" to 30,
                        "can_confirm_finish" to true,
                        "can_dispute_finish" to true,
                        "player1_score" to 3,
                        "player2_score" to 1,
                    ),
                ),
            )

            assertTrue(model.showFinishConfirmDialog)
            assertEquals(30, model.finishSecondsLeft)
            assertEquals(3, model.myScore)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testDisputeFinishOnlySubmitsDispute() = withServer { server ->
        stubDetail(
            server,
            detailJson(
                canConfirmFinish = true,
                canDisputeFinish = true,
                finishState = "pending_confirmation",
                finishRequestedBy = 99L,
                remainingSeconds = 30,
            ),
        )
        stubJson(server, "POST", "/api/match/finish/dispute", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.disputeFinish()

            assertEquals(1, server.requestCount("/api/match/finish/dispute"))
            assertEquals("已提出异议，对局继续", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testRequesterSeesPanelAndCanWithdraw() = withServer { server ->
        stubDetail(
            server,
            detailJson(
                canRequestFinish = true,
                canWithdrawFinish = true,
                finishState = "pending_confirmation",
                finishRequestedBy = 1L,
                remainingSeconds = 20,
            ),
        )
        stubJson(server, "POST", "/api/match/finish/withdraw", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeModel(server)
        try {
            model.start()

            assertFalse(model.showFinishConfirmDialog)
            assertTrue(model.showFinishConfirmPanel)
            assertTrue(model.finishConfirmView.showWithdraw)

            model.withdrawFinish()
            assertEquals(1, server.requestCount("/api/match/finish/withdraw"))
            assertEquals("已撤销结束，对局继续", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testRefereeFinishShowsFinalScoreAndSettlementCopy() = withServer { server ->
        stubDetail(
            server,
            detailJson(
                viewerRole = "referee",
                isPlayer1 = true,
                canFinish = true,
                myScore = 2,
                opponentScore = 1,
            ),
        )
        stubJson(server, "POST", "/api/match/finish", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.finishMatch()
            assertEquals("确认最终比分并完成结算", model.confirm?.title)
            assertEquals("双方最终比分：2 : 1\n\n完成后立即结算且无需选手确认", model.confirm?.message)
            assertEquals("确认完成", model.confirm?.confirmTitle)
            assertEquals("继续记分", model.confirm?.cancelTitle)

            model.acceptConfirm()
            waitUntil { model.destination == LiveMatchDestination.Result(88L) }
            assertEquals(1, server.requestCount("/api/match/finish"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testPlayerFinishAsksForConfirmationBeforeEnding() = withServer { server ->
        stubDetail(server, detailJson(canFinish = true))
        stubJson(server, "POST", "/api/match/finish", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.finishMatch()
            assertEquals("确认结束", model.confirm?.title)
            assertEquals("当前比分：0 : 0\n\n确认后将立即结算并结束本场对局，操作不可撤销。", model.confirm?.message)
            assertTrue(server.requests("/api/match/finish").isEmpty())

            model.cancelConfirm()
            assertNull(model.confirm)
            assertEquals(0, server.requestCount("/api/match/finish"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testFreePoolMatchCannotFinishBeforeFirstRound() = withServer { server ->
        stubDetail(server, detailJson(canFinish = true, matchFormat = PoolMatchFormat.FREE))
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.finishMatch()

            assertNull(model.confirm)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testCountdownSettlesWithFreshReadAfterGrace() = withServer { server ->
        var current = Instant.ofEpochSecond(1_000L)
        val recordedDelays = CopyOnWriteArrayList<Long>()
        stubDetail(
            server,
            detailJson(
                finishState = "pending_confirmation",
                finishRequestedBy = 99L,
                remainingSeconds = 1,
            ),
        )
        val (model, _) = makeModel(
            server = server,
            now = { current },
            sleepMs = { ms -> recordedDelays.add(ms) },
        )
        try {
            model.start()
            assertEquals(1, model.finishSecondsLeft)

            stubDetail(
                server,
                detailJson(
                    finishState = "pending_confirmation",
                    finishRequestedBy = 99L,
                    remainingSeconds = 0,
                ),
            )
            current = current.plusSeconds(2)
            model.tick()
            waitUntil { server.requestCount("/api/match/detail") == 2 }

            assertEquals(listOf(3_000L), recordedDelays.toList())
            assertEquals(0, model.finishSecondsLeft)
        } finally {
            model.stop()
        }
    }

    // 6. 下一局

    @Test
    fun testNextRoundSettlesCurrentFrameThenStartsNext() = withServer { server ->
        stubDetail(server, detailJson(frameStarted = true, frameMy = 3, frameOpponent = 1))
        stubJson(server, "POST", "/api/match/round/end", jsonObj("success" to true, "server_revision" to 6))
        stubJson(server, "POST", "/api/match/round/start", jsonObj("success" to true, "server_revision" to 7, "round_no" to 2))
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.requestNextRound()
            assertEquals("开始下一局", model.confirm?.title)
            assertEquals("将按当前局比分 3 : 1 自动判定我方赢下本局，并开始下一局。", model.confirm?.message)

            model.acceptConfirm()
            waitUntil { model.toastMessage == "第2局开始" }

            assertEquals(1, server.requestCount("/api/match/round/end"))
            assertEquals(1, server.requestCount("/api/match/round/start"))
        } finally {
            model.stop()
        }
    }

    // 7. 消息与结算

    @Test
    fun testMatchEndNavigatesToResultOnlyOnce() = withServer { server ->
        val settled = AtomicInteger(0)
        stubDetail(server, detailJson(status = 1, revision = 5))
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel, onSettled = { settled.incrementAndGet() })
        try {
            model.start()

            channel.send(
                WSMessageType.matchEnd,
                jsonObj(
                    "server_revision" to 6,
                    "status" to 2,
                    "match_mode" to "ranked",
                    "player1_score" to 2,
                    "player2_score" to 1,
                ),
            )
            assertEquals(LiveMatchDestination.Result(88L), model.destination)
            assertEquals(1, settled.get())
            model.consumeDestination()

            channel.send(
                WSMessageType.matchEnd,
                jsonObj(
                    "server_revision" to 7,
                    "status" to 2,
                    "player1_score" to 2,
                    "player2_score" to 1,
                ),
            )
            assertNull(model.destination)
            assertEquals(2, settled.get())
        } finally {
            model.stop()
        }
    }

    @Test
    fun testRankInvalidationOnlyForDecisiveRankedParticipant() = withServer { server ->
        stubDetail(server, detailJson())
        val invalidated = AtomicInteger(0)
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel, onRankInvalidated = { invalidated.incrementAndGet() })
        try {
            model.start()

            channel.send(
                WSMessageType.matchEnd,
                jsonObj(
                    "server_revision" to 6,
                    "status" to 2,
                    "match_mode" to "ranked",
                    "player1_score" to 2,
                    "player2_score" to 1,
                ),
            )
            assertEquals(1, invalidated.get())

            channel.send(
                WSMessageType.matchEnd,
                jsonObj(
                    "server_revision" to 7,
                    "status" to 2,
                    "match_mode" to "ranked",
                    "player1_score" to 2,
                    "player2_score" to 2,
                ),
            )
            assertEquals(1, invalidated.get())
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSyncWithCompletedStatusNavigatesToResult() = withServer { server ->
        stubDetail(server, detailJson(revision = 5))
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()

            channel.send(
                WSMessageType.sync,
                jsonObj(
                    "server_revision" to 6,
                    "status" to 2,
                    "match_mode" to "practice",
                    "player1_score" to 1,
                    "player2_score" to 0,
                ),
            )

            assertEquals(LiveMatchDestination.Result(88L), model.destination)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testRoleChangedReloadsCapabilitiesAndRequestsSync() = withServer { server ->
        stubDetail(server, detailJson(viewerRole = "player1", canScore = false))
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()
            assertFalse(model.viewerUi.showActionPanel)

            stubDetail(server, detailJson(viewerRole = "referee", canScore = true, canUndo = true))
            channel.send(WSMessageType.matchRoleChanged, JSONObject())

            waitUntil { model.viewerRole == "referee" && model.toastMessage == "你已接管本场记分" }
            assertTrue(model.viewerUi.showActionPanel)
            assertEquals("选手1", model.viewerUi.leftIdentity)
            assertEquals(1, channel.syncRequests.get())
            assertEquals("你已接管本场记分", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    // 8. 生命周期

    @Test
    fun testVisibilityTogglesChannelAndReloadsOnReturn() = withServer { server ->
        stubDetail(server, detailJson())
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()

            model.setVisible(false)
            assertEquals(listOf(false), channel.activeValues.toList())

            model.setVisible(true)
            waitUntil { server.requestCount("/api/match/detail") == 2 && channel.syncRequests.get() == 1 }
            assertEquals(listOf(false, true), channel.activeValues.toList())
            assertEquals(1, channel.syncRequests.get())
        } finally {
            model.stop()
        }
    }

    @Test
    fun testIdentityChangeStopsChannelAndDropsLateMessages() = withServer { server ->
        stubDetail(server, detailJson(myScore = 2))
        val channel = FakeLiveChannel()
        val (model, session) = makeModel(server, channel = channel)
        try {
            model.start()
            assertEquals(1, channel.observerCount)

            session.logout()
            model.handleIdentityChange()

            assertEquals(LiveMatchModel.Phase.Failed("登录状态已变更，请返回重试"), model.phase)
            assertEquals(0, channel.observerCount)
            assertTrue(channel.closeCount.get() >= 1)

            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj("server_revision" to 6, "player1_score" to 9, "player2_score" to 9),
            )
            assertEquals(2, model.myScore)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testStopClosesChannelAndStopsObserving() = withServer { server ->
        stubDetail(server, detailJson())
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        model.start()

        model.stop()

        assertEquals(1, channel.closeCount.get())
        assertEquals(0, channel.observerCount)
    }

    // 9. 裁判二维码

    @Test
    fun testRefereeQRCodeLoadsMatrixAndClosesCleanly() = withServer { server ->
        stubDetail(server, detailJson())
        stubJson(
            server,
            "GET",
            "/api/match/referee/qrcode",
            jsonObj(
                "success" to true,
                "qrcode_data" to "https://example.test/referee?token=secret",
                "expires_in_seconds" to 120,
            ),
        )
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.openRefereeQRCode()

            assertTrue(model.isRefereeQRCodePresented)
            assertEquals("https://example.test/referee?token=secret", model.refereeQRCodeContent)
            assertNotNull(model.refereeQRCodeMatrix)
            assertTrue((model.refereeQRCodeMatrix?.width ?: 0) > 0)

            model.closeRefereeQRCode()
            assertFalse(model.isRefereeQRCodePresented)
            assertTrue(model.refereeQRCodeContent.isEmpty())
            assertNull(model.refereeQRCodeMatrix)
            assertNull(model.refereeQRCodeBitmap)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testRefereeQRCodeFailureShowsRefreshHint() = withServer { server ->
        stubDetail(server, detailJson())
        stubJson(
            server,
            "GET",
            "/api/match/referee/qrcode",
            jsonObj("success" to false, "message" to "生成裁判码失败，请点击刷新"),
        )
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.openRefereeQRCode()

            assertEquals("生成裁判码失败，请点击刷新", model.refereeQRCodeError)
            assertNull(model.refereeQRCodeMatrix)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testLateRefereeQRCodeResultIsDroppedAfterClose() = withServer { server ->
        stubDetail(server, detailJson())
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        server.stub("GET", "/api/match/referee/qrcode") {
            entered.countDown()
            release.await(3, TimeUnit.SECONDS)
            StubHttpServer.json(jsonObj("success" to true, "qrcode_data" to "late-token").toString())
        }
        val (model, _) = makeModel(server)
        try {
            model.start()

            val job = async { model.openRefereeQRCode() }
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            model.closeRefereeQRCode()
            release.countDown()
            job.await()

            assertFalse(model.isRefereeQRCodePresented)
            assertTrue(model.refereeQRCodeContent.isEmpty())
            assertNull(model.refereeQRCodeMatrix)
        } finally {
            release.countDown()
            model.stop()
        }
    }

    // 10. 返回与菜单

    @Test
    fun testBackAsksForConfirmationWithExactCopy() = withServer { server ->
        stubDetail(server, detailJson())
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.requestBack()
            assertEquals("暂时离开对局", model.confirm?.title)
            assertEquals("离开页面不会结束对局或判负，可随时返回继续。", model.confirm?.message)
            assertEquals("离开", model.confirm?.confirmTitle)
            assertEquals("继续对局", model.confirm?.cancelTitle)

            model.acceptConfirm()
            assertTrue(model.shouldDismiss)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testLegacySnookerMenuEndsTheMatchUnlessChallengeSlider() = withServer { server ->
        stubDetail(server, detailJson(gameType = 1, extra = snookerV1Extra()))
        val (model, _) = makeModel(server)
        try {
            model.start()
            assertEquals(listOf("结束对局"), model.menuOptions.map { it.title })

            stubDetail(server, detailJson(gameType = 1, challengeId = 7L, extra = snookerV1Extra()))
            model.retry()
            assertTrue(model.menuOptions.isEmpty())
            assertTrue(model.isChallengeMatchFinishSlider)
        } finally {
            model.stop()
        }
    }

    // 11. 中式八球与美式九球

    /** 抢 7 局、进行中；默认排位、无裁判。 */
    private fun poolJson(
        viewerRole: String = "player1",
        isPlayer1: Boolean = true,
        gameType: Int = 3,
        my: Int = 3,
        opponent: Int = 4,
        matchMode: String = "ranked",
        matchFormat: String = PoolMatchFormat.RACE_TO,
        targetWins: Int = 7,
        canScore: Boolean = true,
        canChangeMatchFormat: Boolean = false,
        refereeBound: Boolean = viewerRole == "referee",
    ): JSONObject = detailJson(
        viewerRole = viewerRole,
        isPlayer1 = isPlayer1,
        gameType = gameType,
        canScore = canScore,
        canFinish = false,
        myScore = my,
        opponentScore = opponent,
        matchMode = matchMode,
        matchFormat = matchFormat,
        targetWins = targetWins,
        canChangeMatchFormat = canChangeMatchFormat,
        refereeBound = refereeBound,
    )

    /** 练习赛 4 : 6，对手再赢一局就结束。 */
    private fun lastFrameJson() = poolJson(my = 4, opponent = 6, matchMode = "practice")

    private fun settledResponse() = jsonObj(
        "success" to true,
        "server_revision" to 6,
        "snapshot" to jsonObj("id" to 88, "status" to 2, "server_revision" to 6, "my_score" to 4, "opponent_score" to 7),
    )

    @Test
    fun testPoolPlayerRecordsTheOpponentFromBothSidesWithoutAPopUp() {
        for (gameType in 3..4) {
            for (isPlayer1 in listOf(true, false)) {
                withServer { server ->
                    stubDetail(
                        server,
                        poolJson(viewerRole = if (isPlayer1) "player1" else "player2", isPlayer1 = isPlayer1, gameType = gameType),
                    )
                    stubJson(server, "POST", "/api/match/round/end", jsonObj("success" to true, "server_revision" to 6))
                    val (model, _) = makeModel(server)
                    try {
                        model.start()
                        assertTrue(model.isBoardLayout)
                        assertTrue(model.isWinDialVisible)

                        model.tapWin(model.winDialOptions[2], actor = 2)

                        val body = server.requests("/api/match/round/end").first().bodyJson
                        assertEquals(if (gameType == 3) "break_clear" else "big_gold", body.getString("win_type"))
                        assertEquals(1, body.getInt("score"))
                        assertEquals("服务端的 actor 1 固定是选手1", if (isPlayer1) 2 else 1, body.getInt("winner"))
                        assertNull(model.lastFrameWin)
                        assertNull(model.toastMessage)
                    } finally {
                        model.stop()
                    }
                }
            }
        }
    }

    @Test
    fun testAFrameThatWouldEndTheMatchAtOnceWaitsForTheSlide() = withServer { server ->
        stubDetail(server, lastFrameJson())
        stubJson(server, "POST", "/api/match/round/end", settledResponse())
        val settled = AtomicInteger(0)
        val (model, _) = makeModel(server, onSettled = { settled.incrementAndGet() })
        try {
            model.start()

            model.tapWin(model.winDialOptions[0], actor = 2)
            assertEquals(0, server.requestCount("/api/match/round/end"))
            assertEquals("normal", model.lastFrameWin?.option?.type)
            assertEquals("4 : 7", model.lastFrameScoreText)

            model.tapWin(model.winDialOptions[2], actor = 2)
            assertEquals("改选胜法仍然要滑动", 0, server.requestCount("/api/match/round/end"))
            assertEquals("break_clear", model.lastFrameWin?.option?.type)

            model.commitLastFrame()
            assertEquals(1, server.requestCount("/api/match/round/end"))
            val body = server.requests("/api/match/round/end").first().bodyJson
            assertEquals("break_clear", body.getString("win_type"))
            assertEquals(5, body.getInt("base_revision"))
            assertEquals(LiveMatchDestination.Result(88L), model.destination)
            assertEquals(1, settled.get())
            assertNull(model.lastFrameWin)

            model.commitLastFrame()
            assertEquals("没有待确认的一局时不提交", 1, server.requestCount("/api/match/round/end"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testCancelUndoOrAChangeFromTheOtherPhoneDropsTheWaitingLastFrame() {
        val drops: List<suspend (LiveMatchModel, FakeLiveChannel, StubHttpServer) -> Unit> = listOf(
            { model, _, _ -> model.cancelLastFrame() },
            { model, _, _ -> model.undo() },
            { _, channel, _ ->
                channel.send(
                    WSMessageType.scoreUpdate,
                    jsonObj("server_revision" to 6, "player1_score" to 4, "player2_score" to 5),
                )
            },
            // 裁判接管不改变修订号，选手随即只读。
            { model, channel, server ->
                stubDetail(server, poolJson(my = 4, opponent = 6, matchMode = "practice", canScore = false, refereeBound = true))
                channel.send(WSMessageType.matchRoleChanged, JSONObject())
                waitUntil { !model.viewerUi.showActionPanel }
            },
        )
        drops.forEach { drop ->
            withServer { server ->
                stubDetail(server, lastFrameJson())
                stubJson(server, "POST", "/api/match/undo", jsonObj("success" to false, "message" to "没有可撤销的操作"))
                val channel = FakeLiveChannel()
                val (model, _) = makeModel(server, channel = channel)
                try {
                    model.start()
                    model.tapWin(model.winDialOptions[0], actor = 2)
                    assertNotNull(model.lastFrameWin)

                    drop(model, channel, server)

                    assertNull(model.lastFrameWin)
                    assertEquals(0, server.requestCount("/api/match/round/end"))
                } finally {
                    model.stop()
                }
            }
        }
    }

    @Test
    fun testARankedMatchWithoutARefereeKeepsTheThirtySecondConfirmation() = withServer { server ->
        stubDetail(server, poolJson(my = 4, opponent = 6))
        stubJson(
            server,
            "POST",
            "/api/match/round/end",
            jsonObj(
                "success" to true,
                "server_revision" to 6,
                "snapshot" to jsonObj(
                    "id" to 88,
                    "status" to 1,
                    "server_revision" to 6,
                    "my_score" to 4,
                    "opponent_score" to 7,
                    "can_score" to false,
                    "can_undo" to false,
                    "can_withdraw_finish" to true,
                    "finish_state" to "pending_confirmation",
                    "finish_requested_by" to 1,
                    "finish_request_remaining_seconds" to 30,
                ),
            ),
        )
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.tapWin(model.winDialOptions[0], actor = 2)

            assertNull(model.lastFrameWin)
            assertEquals(1, server.requestCount("/api/match/round/end"))
            assertEquals(true, model.viewerUi.showFinishWithdrawButton)
            assertFalse(model.isWinDialVisible)
            assertNull(model.destination)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testThePoolRefereeSlidesOnlyForTheFrameThatWinsTheRace() = withServer { server ->
        stubDetail(server, poolJson(viewerRole = "referee", my = 4, opponent = 6))
        stubJson(server, "POST", "/api/match/round/end", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeModel(server)
        try {
            model.start()
            assertEquals(listOf("选手1", "选手2"), model.refereeWinGroups.map { it.label })

            model.tapWin(model.refereeWinGroups[1].options[0], actor = 2)
            assertEquals("4 : 7", model.lastFrameScoreText)
            assertEquals(0, server.requestCount("/api/match/round/end"))

            // 改记另一位选手：没到终点，直接记分。
            model.tapWin(model.refereeWinGroups[0].options[1], actor = 1)
            val body = server.requests("/api/match/round/end").first().bodyJson
            assertEquals(1, body.getInt("winner"))
            assertEquals("continue_clear", body.getString("win_type"))
            assertNull(model.lastFrameWin)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testPoolMenuGivesUpOnlyARaceAndOnlyWhoeverMayScore() {
        listOf(
            poolJson() to listOf("邀请裁判", "认输整场比赛"),
            poolJson(my = 0, opponent = 0) to listOf("邀请裁判", "认输整场比赛"),
            poolJson(matchFormat = PoolMatchFormat.FREE, targetWins = 0) to listOf("邀请裁判"),
            poolJson(viewerRole = "referee") to listOf("选手1认输整场比赛", "选手2认输整场比赛"),
            poolJson(canScore = false, refereeBound = true) to emptyList(),
        ).forEach { (json, titles) ->
            withServer { server ->
                stubDetail(server, json)
                val (model, _) = makeModel(server)
                try {
                    assertTrue("还没读到对局时不给操作", model.menuOptions.isEmpty())
                    model.start()
                    assertEquals(titles, model.menuOptions.map { it.title })
                    assertEquals(
                        titles.filter { "认输" in it },
                        model.menuOptions.filter { it.isDestructive }.map { it.title },
                    )
                } finally {
                    model.stop()
                }
            }
        }
    }

    private class GiveUpCase(
        val viewerRole: String,
        val isPlayer1: Boolean,
        val menuIndex: Int,
        val title: String,
        val message: String,
        val actor: Int,
    )

    @Test
    fun testGivingUpAPoolMatchStatesTheFinalScoreFirst() {
        listOf(
            GiveUpCase("player1", true, 1, "认输整场比赛", "最终比分记为 3 : 7，本场比赛将立即结束，按负场结算，不可撤销。", 1),
            GiveUpCase("player2", false, 1, "认输整场比赛", "最终比分记为 3 : 7，本场比赛将立即结束，按负场结算，不可撤销。", 2),
            GiveUpCase("referee", true, 0, "选手1认输整场比赛", "最终比分记为 3 : 7，本场比赛将立即结束，选手1按负场结算，不可撤销。", 1),
            GiveUpCase("referee", true, 1, "选手2认输整场比赛", "最终比分记为 7 : 4，本场比赛将立即结束，选手2按负场结算，不可撤销。", 2),
        ).forEach { case ->
            withServer { server ->
                stubDetail(server, poolJson(viewerRole = case.viewerRole, isPlayer1 = case.isPlayer1))
                stubJson(server, "POST", "/api/match/concede", settledResponse())
                val (model, _) = makeModel(server)
                try {
                    model.start()

                    model.selectMenu(model.menuOptions[case.menuIndex])
                    assertEquals(case.title, model.confirm?.title)
                    assertEquals(case.message, model.confirm?.message)
                    assertEquals("确认认输", model.confirm?.confirmTitle)
                    model.cancelConfirm()
                    assertEquals(0, server.requestCount("/api/match/concede"))

                    model.selectMenu(model.menuOptions[case.menuIndex])
                    model.acceptConfirm()
                    waitUntil { model.destination == LiveMatchDestination.Result(88L) }
                    assertEquals(LiveMatchDestination.Result(88L), model.destination)
                    val body = server.requests("/api/match/concede").single().bodyJson
                    assertEquals(case.actor, body.getInt("actor"))
                    assertEquals(5, body.getInt("base_revision"))
                    assertTrue(body.getString("client_action_id").isNotEmpty())
                } finally {
                    model.stop()
                }
            }
        }
    }

    @Test
    fun testGivingUpIsNotSentWhenTheScoreChangedBehindTheDialog() = withServer { server ->
        stubDetail(server, poolJson())
        stubJson(server, "POST", "/api/match/concede", settledResponse())
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()

            model.selectMenu(model.menuOptions[1])
            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj("server_revision" to 6, "player1_score" to 4, "player2_score" to 4),
            )
            model.acceptConfirm()

            waitUntil { model.toastMessage == "比分已更新，请重试" }
            assertEquals("比分已更新，请重试", model.toastMessage)
            assertEquals(0, server.requestCount("/api/match/concede"))
            assertNull(model.destination)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testARefusedGiveUpShowsTheServerMessage() = withServer { server ->
        stubDetail(server, poolJson())
        stubJson(server, "POST", "/api/match/concede", jsonObj("success" to false, "message" to "请先处理结束确认"))
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.selectMenu(model.menuOptions[1])
            model.acceptConfirm()

            waitUntil { model.toastMessage == "请先处理结束确认" }
            assertEquals("请先处理结束确认", model.toastMessage)
            assertNull(model.destination)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testPoolCreatorCanCancelBeforeTheFirstFrameWhileTheOtherPlayerCannot() {
        for (gameType in 3..4) {
            listOf(Triple(true, 0, true), Triple(false, 0, false), Triple(true, 1, false)).forEach { (isPlayer1, my, expected) ->
                withServer { server ->
                    stubDetail(
                        server,
                        poolJson(
                            viewerRole = if (isPlayer1) "player1" else "player2",
                            isPlayer1 = isPlayer1,
                            gameType = gameType,
                            my = my,
                            opponent = 0,
                        ),
                    )
                    val (model, _) = makeModel(server)
                    try {
                        model.start()
                        assertEquals(expected, model.showCancelUnscoredButton)
                    } finally {
                        model.stop()
                    }
                }
            }
        }
    }

    @Test
    fun testTheFormatEditorTakesThePlaceOfTheDialAndTheSameTapClosesIt() = withServer { server ->
        stubDetail(
            server,
            poolJson(my = 0, opponent = 0, matchFormat = PoolMatchFormat.FREE, targetWins = 0, canChangeMatchFormat = true),
        )
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()
            assertFalse(model.isPoolFormatEditorVisible)
            assertEquals("自由局数", model.matchFormatLabel)

            model.toggleFormatEditor()
            assertTrue(model.isPoolFormatEditorVisible)
            model.toggleFormatEditor()
            assertFalse(model.isPoolFormatEditorVisible)

            // 对手先记了一局：不能再改，编辑卡片让回拨盘。
            model.toggleFormatEditor()
            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj(
                    "server_revision" to 6,
                    "player1_score" to 1,
                    "player2_score" to 0,
                    "can_change_match_format" to false,
                ),
            )
            assertFalse(model.isPoolFormatEditorVisible)
            assertTrue(model.isWinDialVisible)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testInARaceToOneOpeningTheFormatEditorDropsTheWaitingFrame() = withServer { server ->
        stubDetail(
            server,
            poolJson(my = 0, opponent = 0, matchMode = "practice", targetWins = 1, canChangeMatchFormat = true),
        )
        val (model, _) = makeModel(server)
        try {
            model.start()
            model.tapWin(model.winDialOptions[0], actor = 2)
            assertEquals("0 : 1", model.lastFrameScoreText)

            model.toggleFormatEditor()
            assertNull(model.lastFrameWin)
            model.toggleFormatEditor()
            assertNull(model.lastFrameWin)
            assertEquals(0, server.requestCount("/api/match/round/end"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testPoolLastWinFollowsPushesAndClearsAfterUndo() = withServer { server ->
        stubDetail(server, poolJson(my = 0, opponent = 0))
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()
            assertNull(model.boardLastScore)
            assertFalse(model.hasRecordedWin)

            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj(
                    "server_revision" to 6,
                    "player1_score" to 0,
                    "player2_score" to 1,
                    "last_action" to jsonObj(
                        "action_type" to "win",
                        "actor" to 2,
                        "score_change" to 1,
                        "description" to "对手炸清，赢下本局",
                    ),
                ),
            )
            assertEquals(BoardLastScore(side = 1, text = "炸清", isFoul = false), model.boardLastScore)
            assertTrue(model.hasRecordedWin)

            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj("server_revision" to 7, "player1_score" to 0, "player2_score" to 0, "last_action" to null),
            )
            assertNull(model.boardLastScore)
            assertFalse(model.hasRecordedWin)
        } finally {
            model.stop()
        }
    }

    // 11.1 九球追分

    @Test
    fun testNineBallRefereeFoulSendsActorWithoutScore() = withServer { server ->
        stubDetail(
            server,
            detailJson(
                viewerRole = "referee",
                gameType = 2,
                extra = mapOf("can_change_match_format" to false),
            ),
        )
        stubJson(server, "POST", "/api/match/foul", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.foul(actor = 1)

            val body = server.requests("/api/match/foul").first().bodyJson
            assertEquals(1, body.getInt("actor"))
            assertFalse(body.has("score"))
            assertNull(model.toastMessage)
            assertEquals(listOf("选手1", "选手2"), model.refereeWinGroups.map { it.label })
            assertEquals(listOf("选手2", "选手1"), model.refereeWinGroups.map { it.foulScoringLabel })
        } finally {
            model.stop()
        }
    }

    @Test
    fun testNineBallPlayerRecordsTheOpponentFromBothSides() {
        listOf(true, false).forEach { isPlayer1 ->
            withServer { server ->
                stubDetail(
                    server,
                    detailJson(viewerRole = if (isPlayer1) "player1" else "player2", isPlayer1 = isPlayer1, gameType = 2),
                )
                stubJson(server, "POST", "/api/match/round/end", jsonObj("success" to true, "server_revision" to 6))
                stubJson(server, "POST", "/api/match/foul", jsonObj("success" to true, "server_revision" to 7))
                val (model, _) = makeModel(server)
                try {
                    model.start()
                    assertTrue(model.isBoardLayout)
                    assertTrue(model.isWinDialVisible)

                    // 服务端的 actor 1 固定是选手1。
                    val opponent = if (isPlayer1) 2 else 1
                    val option = model.winDialOptions[1]
                    model.addRoundWin(winType = option.type, score = option.score, winnerActor = 2)
                    val win = server.requests("/api/match/round/end").first().bodyJson
                    assertEquals("small_gold", win.getString("win_type"))
                    assertEquals(7, win.getInt("score"))
                    assertEquals(opponent, win.getInt("winner"))

                    model.foul(actor = 2)
                    val foul = server.requests("/api/match/foul").first().bodyJson
                    assertEquals("对手犯规，我方得分", opponent, foul.getInt("actor"))
                } finally {
                    model.stop()
                }
            }
        }
    }

    @Test
    fun testNineBallMenuOnlyInvitesARefereeAndIsEmptyOnceNobodyCan() = withServer { server ->
        stubDetail(server, detailJson(gameType = 2, challengeId = 7L))
        val (model, _) = makeModel(server)
        try {
            model.start()
            assertEquals(listOf("邀请裁判"), model.menuOptions.map { it.title })

            stubDetail(server, detailJson(viewerRole = "referee", gameType = 2, refereeBound = true))
            model.retry()
            assertTrue(model.menuOptions.isEmpty())
            assertTrue(model.isWinDialVisible)

            stubDetail(
                server,
                detailJson(gameType = 2, canScore = false, canUndo = false, canFinish = false, refereeBound = true),
            )
            model.retry()
            assertTrue(model.menuOptions.isEmpty())
            assertTrue(model.isBoardLayout)
            assertFalse("裁判接管后选手端只读", model.isWinDialVisible)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testNineBallLastScoreFollowsPushesAndClearsAfterUndo() = withServer { server ->
        stubDetail(server, detailJson(gameType = 2))
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()
            assertNull(model.boardLastScore)
            assertFalse(model.hasRecordedWin)

            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj(
                    "server_revision" to 6,
                    "player1_score" to 1,
                    "player2_score" to 0,
                    "last_action" to jsonObj(
                        "action_type" to "foul",
                        "actor" to 2,
                        "score_change" to 1,
                        "description" to "对手犯规，我方得1分",
                    ),
                ),
            )
            assertEquals(BoardLastScore(side = 0, text = "对手犯规 +1", isFoul = true), model.boardLastScore)
            assertTrue(model.hasRecordedWin)

            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj(
                    "server_revision" to 7,
                    "player1_score" to 0,
                    "player2_score" to 0,
                    "last_action" to null,
                ),
            )
            assertNull(model.boardLastScore)
            assertFalse(model.hasRecordedWin)
        } finally {
            model.stop()
        }
    }

    // 12. 斯诺克 V1

    @Test
    fun testSnookerV1ScoreSendsActorAndScore() = withServer { server ->
        stubDetail(server, detailJson(gameType = 1, extra = snookerV1Extra()))
        stubJson(server, "POST", "/api/match/score", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeModel(server)
        try {
            model.start()

            assertEquals("红球 3/15", model.snookerRedBallText)
            model.addSnookerScore(1)

            val body = server.requests("/api/match/score").first().bodyJson
            assertEquals(2, body.getInt("actor"))
            assertEquals(1, body.getInt("score"))
            assertNull(model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV1ClearanceBlocksOutOfOrderColors() = withServer { server ->
        stubDetail(
            server,
            detailJson(
                gameType = 1,
                extra = snookerV1Extra(
                    redBallCount = 15,
                    clearanceStarted = true,
                    clearedColors = listOf(2, 3),
                    expectedClearanceScore = 4,
                ),
            ),
        )
        val (model, _) = makeModel(server)
        try {
            model.start()

            assertTrue(model.isSnookerRedDisabled)
            assertTrue(model.isSnookerScoreDisabled(2))
            assertFalse(model.isSnookerScoreDisabled(4))
            assertTrue(model.snookerRedHintText.contains("下一颗：咖啡球"))

            model.addSnookerScore(5)
            assertEquals("请先记 咖啡球", model.toastMessage)
            assertEquals(0, server.requestCount("/api/match/score"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV1FoulByScoreSendsFoulingActorAndScore() = withServer { server ->
        stubDetail(
            server,
            detailJson(
                viewerRole = "referee",
                gameType = 1,
                extra = snookerV1Extra(),
            ),
        )
        stubJson(server, "POST", "/api/match/foul", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.selectSnookerFoulingActor(2)
            model.foulByScore(7)

            val body = server.requests("/api/match/foul").first().bodyJson
            assertEquals(2, body.getInt("actor"))
            assertEquals(7, body.getInt("score"))
            assertNull(model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV1PlayerFoulGivesPointsToOpponent() = withServer { server ->
        stubDetail(server, detailJson(gameType = 1, extra = snookerV1Extra()))
        stubJson(server, "POST", "/api/match/foul", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeModel(server)
        try {
            model.start()

            assertEquals("犯规", model.snookerFoulTitle)
            model.foulByScore(4)

            val body = server.requests("/api/match/foul").first().bodyJson
            assertEquals(1, body.getInt("actor"))
            assertNull(model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV1ScoreBeforeFrameStartsOnlyShowsHint() = withServer { server ->
        stubDetail(server, detailJson(gameType = 1, frameStarted = false, extra = snookerV1Extra()))
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.addSnookerScore(1)

            assertEquals("请先开始下一局", model.toastMessage)
            assertEquals(0, server.requestCount("/api/match/score"))
        } finally {
            model.stop()
        }
    }

    // 13. 斯诺克 V2

    @Test
    fun testSnookerV2PotSendsStrokeAndNavigatesOnFinishedMatch() = withServer { server ->
        stubJson(
            server,
            "POST",
            "/api/match/snooker/stroke",
            jsonObj(
                "success" to true,
                "snapshot" to jsonObj("status" to 2, "server_revision" to 6),
            ),
        )
        val (model, _) = makeSnookerV2Model(server, viewerRole = "player2", isPlayer1 = false)
        try {
            assertEquals(listOf("red"), model.snookerV2PotOptions.map { it.key })
            assertEquals("红球", model.snookerV2BallOnLabel)

            model.potSnookerV2Ball(SnookerV2.balls[0])

            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals("pot", body.getString("outcome"))
            assertEquals(1, body.getInt("actor"))
            assertEquals(1, body.getInt("ball_on_value"))
            assertEquals(1, body.getInt("potted_reds"))
            assertEquals(false, body.getBoolean("ball_on_potted"))
            assertNull(model.toastMessage)
            assertEquals(LiveMatchDestination.Result(88L), model.destination)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerDialHubTapRecordsOneRedForStriker() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server, extra = snookerV2Extra(striker = 2))
        try {
            assertEquals("", model.snookerDialView.status)
            model.tapSnookerDialHub()

            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals(2, body.getInt("actor"))
            assertEquals(1, body.getInt("potted_reds"))
            assertNull("轻点红球不弹出数量选择", model.choice)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testTickFollowsLiveConnectionDropAndRecovery() = withServer { server ->
        stubDetail(server, detailJson())
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()
            assertTrue(model.isConnected)

            channel.isConnected = false
            model.tick()
            assertFalse("断线后不再显示已同步", model.isConnected)

            channel.isConnected = true
            model.tick()
            assertTrue("重连后恢复", model.isConnected)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerDialClosedColoursDoNotScoreWhileRedIsOn() = withServer { server ->
        val (model, _) = makeSnookerV2Model(server, viewerRole = "player2", isPlayer1 = false)
        try {
            model.tapSnookerDialBall(5)

            assertEquals(0, server.requestCount("/api/match/snooker/stroke"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerDialOpenColourRecordsThatColour() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server, viewerRole = "player2", isPlayer1 = false, extra = snookerV2Extra(ballOn = "color_choice", phase = "color_after_red"))
        try {
            assertEquals("轻点红球 +1，按住滑选彩球", model.snookerDialView.tip)
            assertTrue(model.openSnookerDialColors())
            assertTrue(model.isSnookerDialColorsOpen)
            assertEquals("长按本身不记分", 0, server.requestCount("/api/match/snooker/stroke"))

            model.tapSnookerDialBall(5)
            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals(1, body.getInt("actor"))
            assertEquals(5, body.getInt("ball_on_value"))
            assertEquals(0, body.getInt("potted_reds"))
            assertEquals(true, body.getBoolean("ball_on_potted"))
            assertFalse("选完彩球回到红球", model.isSnookerDialColorsOpen)
            assertEquals(1, model.snookerDialView.hub.value)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerDialColourNeedsRecordedRedWhileRedsRemain() = withServer { server ->
        // 还没记红球；以及红球是上一方记的、对手刚要上手。
        listOf(
            snookerV2Extra(striker = 2),
            snookerV2Extra(ballOn = "color_choice", phase = "color_after_red", striker = 1),
        ).forEach { extra ->
            val (model, _) = makeSnookerV2Model(server, extra = extra)
            try {
                assertFalse(model.openSnookerDialColors())
                model.holdSnookerDialHub()
                model.potSnookerV2Ball(SnookerV2.balls[4])

                assertEquals("先记一颗红球，再选彩球", model.toastMessage)
                assertEquals("长按既不记彩球也不误记红球", 0, server.requestCount("/api/match/snooker/stroke"))
            } finally {
                model.stop()
            }
        }
    }

    @Test
    fun testSnookerDialSlidePicksBallUnderFingerOnRelease() = withServer { server ->
        val (model, _) = makeSnookerV2Model(server, extra = snookerV2Extra(ballOn = "color_choice", phase = "color_after_red", striker = 2))
        try {
            val (x, y) = SnookerDial.ballCenter(5)
            model.slideSnookerDial(x, y)
            assertEquals("没按住展开时滑动无效", 0, model.releaseSnookerDial())

            model.openSnookerDialColors()
            model.slideSnookerDial(x, y)
            assertEquals("蓝球", model.snookerDialView.hub.title)
            assertEquals(5, model.releaseSnookerDial())
            assertFalse("松手回到红球", model.isSnookerDialColorsOpen)
            assertEquals(1, model.snookerDialView.hub.value)

            model.openSnookerDialColors()
            model.slideSnookerDial(x, y)
            model.slideSnookerDial(SnookerDial.CENTER_X, SnookerDial.CENTER_Y)
            assertEquals("滑回中心松手不记分", 0, model.releaseSnookerDial())
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerDialHubClosesOpenColours() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server, extra = snookerV2Extra(ballOn = "color_choice", phase = "color_after_red", striker = 2))
        try {
            model.openSnookerDialColors()
            assertEquals("取消", model.snookerDialView.hub.title)
            model.tapSnookerDialHub()

            assertFalse(model.isSnookerDialColorsOpen)
            assertEquals(0, server.requestCount("/api/match/snooker/stroke"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerDialNextRedNeedsNoColourFirst() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server, viewerRole = "player2", isPlayer1 = false, extra = snookerV2Extra(ballOn = "color_choice", phase = "color_after_red"))
        try {
            model.tapSnookerDialHub()

            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals(1, body.getInt("ball_on_value"))
            assertEquals(1, body.getInt("potted_reds"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerDialMissedColourAfterLastRedAsksNothing() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server, viewerRole = "player2", isPlayer1 = false, extra = snookerV2Extra(ballOn = "color_choice", phase = "color_after_red", redsRemaining = 0))
        try {
            assertEquals("没进", model.snookerDialView.hub.title)
            model.tapSnookerDialHub()

            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals("no_score", body.getString("outcome"))
            assertNull(model.choice)
            assertEquals("已记录没进", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerDialWaitsForTheColourAfterMyLastRed() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (waiting, _) = makeSnookerV2Model(server, extra = snookerV2Extra(ballOn = "color_choice", phase = "color_after_red", striker = 1, redsRemaining = 0))
        try {
            assertEquals("等待中", waiting.snookerDialView.hub.title)
            assertEquals("等对手记完彩球", waiting.snookerDialTip)
            waiting.tapSnookerDialHub()
            waiting.holdSnookerDialHub()
            assertTrue(server.requests("/api/match/snooker/stroke").isEmpty())
        } finally {
            waiting.stop()
        }

        // 对手记了彩球（仍轮我方）或记了没进（换对手），都会进入清彩。
        listOf(1, 2).forEach { striker ->
            val (settled, _) = makeSnookerV2Model(server, extra = snookerV2Extra(ballOn = "yellow", phase = "colors", striker = striker, redsRemaining = 0))
            try {
                assertEquals("黄球", settled.snookerDialView.hub.title)
                assertFalse(settled.snookerDialView.hub.disabled)
            } finally {
                settled.stop()
            }
        }
    }

    @Test
    fun testSnookerPlayerRecordsOwnFoulOnOpponentTurn() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server, extra = snookerV2Extra(ballOn = "color_choice", phase = "color_after_red", striker = 2))
        try {
            assertEquals("我方上手从红球开始", "red", model.snookerFoulState.ballOn)
            model.slideSnookerFoul(-60.0, 20.0)
            assertEquals("没按住展开时滑动无效", 0, model.releaseSnookerFoul())

            assertTrue(model.openSnookerFoulFan())
            assertEquals("滑到罚分上松手记录", model.snookerDialTip)
            model.slideSnookerFoul(-60.0, 20.0)
            assertEquals("犯规 6 分", model.snookerDialTip)
            model.slideSnookerFoul(0.0, 0.0)
            assertEquals("滑回按钮松手不记录", 0, model.releaseSnookerFoul())
            assertFalse(model.isSnookerFoulFanOpen)

            model.openSnookerFoulFan()
            model.slideSnookerFoul(-60.0, 20.0)
            val penalty = model.releaseSnookerFoul()
            assertEquals(0, server.requestCount("/api/match/snooker/stroke"))
            model.recordSnookerFoul(penalty)

            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals("foul", body.getString("outcome"))
            assertEquals(1, body.getInt("actor"))
            assertEquals(1, body.getInt("ball_on_value"))
            assertEquals(6, body.getInt("penalty"))
            assertEquals(0, body.getInt("reds_removed"))
            assertEquals("incoming_plays", body.getString("foul_resolution"))
            assertNull(model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerPlayerFoulBelowBallOnIsNotPickable() = withServer { server ->
        val (model, _) = makeSnookerV2Model(server, extra = snookerV2Extra(ballOn = "pink", phase = "colors", redsRemaining = 0))
        try {
            assertEquals(6, model.snookerPlayerFoulMinimum)
            model.openSnookerFoulFan()
            model.slideSnookerFoul(-60.0, -20.0)
            assertEquals(0, model.releaseSnookerFoul())
            model.recordSnookerFoul(5)
            assertEquals(0, server.requestCount("/api/match/snooker/stroke"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerConcedeFrameNeedsOpponentOutOfReach() = withServer { server ->
        // 粉、黑还剩 13 分，刚好够追平不算超分。
        val (model, _) = makeSnookerV2Model(server, extra = snookerV2Extra(ballOn = "pink", phase = "colors", redsRemaining = 0) + mapOf("current_frame_my_score" to 20, "current_frame_opponent_score" to 33))
        try {
            assertEquals(13, model.snookerRemainingPoints)
            assertFalse(model.isSnookerOverScored)
            assertFalse(model.canConcedeSnookerFrame)
            model.concedeSnookerFrame()
            assertEquals(0, server.requestCount("/api/match/snooker/frame-action"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerLeaderSeesOverScoredButCannotConcede() = withServer { server ->
        val (model, _) = makeSnookerV2Model(server, extra = snookerV2Extra(ballOn = "pink", phase = "colors", redsRemaining = 0) + mapOf("current_frame_my_score" to 34, "current_frame_opponent_score" to 20))
        try {
            assertTrue(model.isSnookerOverScored)
            assertFalse(model.canConcedeSnookerFrame)
        } finally {
            model.stop()
        }
    }

    /** 我方被超分：粉、黑还剩 13 分，落后 14 分。 */
    private fun overScoredDetail(opponentScore: Int = 0, format: String = "free", revision: Long = 5L): JSONObject =
        detailJson(
            gameType = 1,
            revision = revision,
            canFinish = false,
            opponentScore = opponentScore,
            frameMy = 20,
            frameOpponent = 34,
            extra = snookerV2Extra(ballOn = "pink", phase = "colors", redsRemaining = 0) + mapOf("snooker_format" to format),
        )

    /** 认输后服务端直接开好第 2 局：不再给常规撤销，自由局数仍可结束整场。 */
    private fun nextFrameResponse(revision: Long = 7L, frameStarted: Boolean = true): JSONObject = jsonObj(
        "success" to true,
        "server_revision" to revision,
        "snapshot" to detailJson(
            gameType = 1,
            revision = revision,
            canUndo = !frameStarted,
            opponentScore = 1,
            frameStarted = frameStarted,
            currentRound = if (frameStarted) 2 else 1,
            extra = snookerV2Extra(redsRemaining = 15) + mapOf("snooker_format" to "free"),
        ),
    )

    private suspend fun concededModel(
        server: StubHttpServer,
        channel: FakeLiveChannel = FakeLiveChannel(),
        sleepMs: suspend (Long) -> Unit = { awaitCancellation() },
    ): LiveMatchModel {
        stubDetail(server, overScoredDetail())
        stubJson(server, "POST", "/api/match/snooker/frame-action", nextFrameResponse())
        val (model, _) = makeModel(server, channel = channel, sleepMs = sleepMs)
        model.start()
        assertTrue(model.canConcedeSnookerFrame)
        assertEquals("右滑认输本局", model.concedeSliderLabel)
        assertFalse(model.showConcedeUndo)
        model.concedeSnookerFrame()
        return model
    }

    @Test
    fun testSnookerConcessionGoesStraightToNextFrameAndHidesUndoAfterCountdown() = withServer { server ->
        val slept = CopyOnWriteArrayList<Long>()
        val expired = CompletableDeferred<Unit>()
        val model = concededModel(server) { ms ->
            slept.add(ms)
            expired.await()
        }
        try {
            assertNull("滑动本身就是确认，不再弹窗", model.confirm)
            val body = server.requests("/api/match/snooker/frame-action").first().bodyJson
            assertEquals("concede_frame", body.getString("action"))
            assertEquals(1, body.getInt("actor"))
            assertTrue(body.getBoolean("start_next_frame"))

            assertTrue(model.currentFrameStarted)
            assertEquals(2, model.currentRound)
            assertTrue(model.showConcedeUndo)
            assertFalse(model.canConcedeSnookerFrame)
            assertNull("倒计时条已经说明结果", model.toastMessage)
            waitUntil { slept.toList() == listOf(5_000L) }

            expired.complete(Unit)
            waitUntil { !model.showConcedeUndo }
            assertFalse("倒计时结束后不再能撤销认输", model.state.value.viewerUi.showUndoButton)
            assertTrue("新局还没记分时自由局数仍可结束整场", model.state.value.viewerUi.showFinishButton)
            model.finishMatch()
            assertEquals(LiveMatchConfirmKind.FINISH_MATCH, model.confirm?.kind)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerConcessionUndoReturnsToConcededFrame() = withServer { server ->
        val model = concededModel(server)
        try {
            // 撤销失败：仍在新局，重新给出撤销时间。
            stubJson(server, "POST", "/api/match/undo", jsonObj("success" to false, "message" to "网络繁忙"), status = 500)
            model.undoConcession()
            assertTrue(model.showConcedeUndo)
            assertEquals(false, model.state.value.concedeUndo?.isPending)

            stubJson(
                server,
                "POST",
                "/api/match/undo",
                jsonObj("success" to true, "server_revision" to 8, "snapshot" to overScoredDetail(revision = 8L)),
            )
            model.undoConcession()
            assertEquals(2, server.requestCount("/api/match/undo"))
            assertNull(model.state.value.concedeUndo)
            assertEquals(1, model.currentRound)
            assertEquals(34, model.currentFrameOpponentScore)
            assertTrue(model.canConcedeSnookerFrame)

            model.undoConcession()
            assertEquals("倒计时外不能再撤销认输", 2, server.requestCount("/api/match/undo"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerConcessionUndoDisappearsOnceNextFrameMovesOn() = withServer { server ->
        val channel = FakeLiveChannel()
        val model = concededModel(server, channel = channel)
        try {
            assertTrue(model.showConcedeUndo)
            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj("match_id" to 88, "server_revision" to 8, "player1_score" to 0, "player2_score" to 1, "can_undo" to true),
            )
            assertFalse(model.showConcedeUndo)
            assertTrue("第一杆后恢复常规撤销", model.state.value.viewerUi.showUndoButton)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerConcessionWithoutNextFrameHasNoCountdown() = withServer { server ->
        // 旧服务端忽略 start_next_frame，停在局间页面。
        stubDetail(server, overScoredDetail())
        stubJson(server, "POST", "/api/match/snooker/frame-action", nextFrameResponse(revision = 6L, frameStarted = false))
        val (model, _) = makeModel(server)
        try {
            model.start()
            model.concedeSnookerFrame()
            assertFalse(model.currentFrameStarted)
            assertNull(model.state.value.concedeUndo)
        } finally {
            model.stop()
        }

        // 抢 3 局、对方已有 2 胜：认输即结束整场。
        stubDetail(server, overScoredDetail(opponentScore = 2, format = "race_to"))
        val (deciding, _) = makeModel(server)
        try {
            deciding.start()
            assertEquals("右滑认输，结束比赛", deciding.concedeSliderLabel)
        } finally {
            deciding.stop()
        }
    }

    @Test
    fun testSnookerOpponentConcessionAnnouncesNextFrame() = withServer { server ->
        listOf(false to "对手认输，第2局开始", true to null).forEach { (isPlayer1, expected) ->
            val channel = FakeLiveChannel()
            stubDetail(
                server,
                detailJson(
                    viewerRole = if (isPlayer1) "player1" else "player2",
                    isPlayer1 = isPlayer1,
                    gameType = 1,
                    extra = snookerV2Extra(),
                ),
            )
            val (model, _) = makeModel(server, channel = channel)
            try {
                model.start()
                channel.send(
                    WSMessageType.roundEnd,
                    jsonObj(
                        "match_id" to 88,
                        "server_revision" to 7,
                        "player1_score" to 0,
                        "player2_score" to 1,
                        "winner" to 2,
                        "actor" to "opponent",
                        "round_no" to 1,
                        "current_round" to 2,
                        "current_frame_started" to true,
                        "current_frame_player1_score" to 0,
                        "current_frame_player2_score" to 0,
                    ),
                )
                assertEquals(expected, model.toastMessage)
                assertEquals(2, model.currentRound)
            } finally {
                model.stop()
            }
        }
    }

    @Test
    fun testSnookerRefereeOpenColourRecordsThatColour() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server, viewerRole = "referee", extra = snookerV2Extra(ballOn = "color_choice", phase = "color_after_red"))
        try {
            assertTrue("任选彩球时中心按钮不记分", model.snookerDialView.hub.disabled)
            model.tapSnookerDialHub()
            assertEquals(0, server.requestCount("/api/match/snooker/stroke"))

            model.tapSnookerDialBall(5)
            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals(5, body.getInt("ball_on_value"))
            assertEquals(true, body.getBoolean("ball_on_potted"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerFoulSheetLabelsNameOffenderAndScorer() = withServer { server ->
        val (model, _) = makeSnookerV2Model(
            server,
            viewerRole = "referee",
            extra = snookerV2Extra(ballOn = "blue", phase = "colors", redsRemaining = 0),
        )
        try {
            assertEquals("选手1", model.snookerFoulActorLabel)
            assertEquals("选手2", model.snookerFoulScorerLabel)
            assertEquals(
                listOf("选手2从现状击球", "由选手1从现状继续", "复原球位，由选手1重打"),
                model.snookerFoulResolutions.map { it.label },
            )
            assertEquals(5, model.snookerFoulMinimumPenalty)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerFoulColourChoiceRaisesPenaltyToMinimum() = withServer { server ->
        val (model, _) = makeSnookerV2Model(server, extra = snookerV2Extra(ballOn = "color_choice", phase = "color_after_red"))
        try {
            model.setSnookerFoulPenalty(4)
            model.selectSnookerFoulBallOnValue(6)

            assertEquals(6, model.snookerFoulMinimumPenalty)
            assertEquals("选定目标彩球后罚分抬到最低值", 6, model.snookerFoulPenalty)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2ColorPotUsesServerBallOn() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server, viewerRole = "player2", isPlayer1 = false, extra = snookerV2Extra(ballOn = "yellow", phase = "colors"))
        try {
            model.potSnookerV2Ball(SnookerV2.balls[1])

            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals(2, body.getInt("ball_on_value"))
            assertEquals(true, body.getBoolean("ball_on_potted"))
            assertNull(model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerPlayerOnMyTurnStillScoresOpponentButNotMyMissOrFreeBall() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server, extra = snookerV2Extra(freeBallAvailable = true))
        try {
            assertFalse(model.state.value.canRecordSnookerMiss)
            model.startSnookerV2FreeBall()
            model.snookerV2NoScore()
            assertNull(model.choice)
            assertEquals(0, server.requestCount("/api/match/snooker/stroke"))

            model.tapSnookerDialHub()
            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals("换手由这一杆自动推断", 2, body.getInt("actor"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2NoScoreSendsBallOnWithoutScore() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server, viewerRole = "player2", isPlayer1 = false)
        try {
            assertTrue(model.state.value.canRecordSnookerMiss)
            model.snookerV2NoScore()

            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals("no_score", body.getString("outcome"))
            assertEquals(1, body.getInt("actor"))
            assertEquals(1, body.getInt("ball_on_value"))
            assertEquals("已记录没进", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2FreeBallWalksChoiceSheetsForRed() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server, viewerRole = "player2", isPlayer1 = false, extra = snookerV2Extra(freeBallAvailable = true))
        try {
            model.startSnookerV2FreeBall()
            assertEquals("指定黄球为自由球", model.choice?.options?.first()?.title)
            assertEquals("只是指定自由球，还没记分", false, model.choice?.recordsScore)

            model.selectChoice(0)
            assertEquals(
                listOf("仅自由球入袋", "仅真实目标球入袋", "自由球与真实目标球同时入袋", "均未入袋"),
                model.choice?.options?.map { it.title },
            )
            assertEquals("选完结果就记分，页面要震动", true, model.choice?.recordsScore)

            model.selectChoice(2)
            waitUntil { server.requestCount("/api/match/snooker/stroke") == 1 && model.choice == null }

            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals("pot", body.getString("outcome"))
            assertEquals(2, body.getInt("free_ball_value"))
            assertEquals(true, body.getBoolean("free_ball_potted"))
            assertEquals(1, body.getInt("potted_reds"))
            assertEquals("红球为目标时不能上报 ball_on_potted", false, body.getBoolean("ball_on_potted"))
            assertNull(model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2FreeBallMissOnColorSendsNoScore() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(
            server,
            viewerRole = "player2", isPlayer1 = false,
            extra = snookerV2Extra(ballOn = "yellow", phase = "colors", freeBallAvailable = true),
        )
        try {
            model.startSnookerV2FreeBall()
            assertEquals("指定绿球为自由球", model.choice?.options?.first()?.title)

            model.selectChoice(0)
            assertEquals("均未入袋", model.choice?.options?.last()?.title)

            model.selectChoice(3)
            waitUntil { server.requestCount("/api/match/snooker/stroke") == 1 && model.toastMessage == "自由球击球未进，上手已结束" }

            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals("no_score", body.getString("outcome"))
            assertEquals(2, body.getInt("ball_on_value"))
            assertEquals(3, body.getInt("free_ball_value"))
            assertEquals("自由球击球未进，上手已结束", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2FoulPayloadCarriesRefereeDecisions() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server)
        try {
            model.toggleSnookerFoulEditor()
            assertTrue(model.isSnookerFoulEditorShown)
            model.setSnookerFoulPenalty(5)
            model.adjustSnookerFoulReds(2)
            model.toggleSnookerFoulAndMiss()
            model.toggleSnookerFreeBallAwarded()
            model.toggleSnookerFoulCueBallInHand()

            model.submitSnookerV2Foul()
            assertFalse(model.isSnookerFoulEditorShown)

            val body = server.requests("/api/match/snooker/stroke").first().bodyJson
            assertEquals("foul", body.getString("outcome"))
            assertEquals(5, body.getInt("penalty"))
            assertEquals(2, body.getInt("reds_removed"))
            assertEquals("incoming_plays", body.getString("foul_resolution"))
            assertEquals(true, body.getBoolean("free_ball_awarded"))
            assertEquals(true, body.getBoolean("foul_and_miss"))
            assertEquals(false, body.getBoolean("miss_sequence_eligible"))
            assertEquals(true, body.getBoolean("cue_ball_in_hand"))
            assertNull(model.toastMessage)
            assertFalse(model.snookerFoulAndMiss)
            assertFalse(model.snookerFreeBallAwarded)
            assertFalse(model.snookerFoulCueBallInHand)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2FoulBelowMinimumOnlyShowsHint() = withServer { server ->
        val (model, _) = makeSnookerV2Model(
            server,
            extra = snookerV2Extra(ballOn = "color_choice", phase = "color_after_red"),
        )
        try {
            model.toggleSnookerFoulEditor()
            model.selectSnookerFoulBallOnValue(7)
            model.setSnookerFoulPenalty(4)
            model.submitSnookerV2Foul()

            assertEquals("当前目标球至少罚7分", model.toastMessage)
            assertEquals(0, server.requestCount("/api/match/snooker/stroke"))
            assertTrue(model.isSnookerFoulEditorShown)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2RespottedBlackAndAwardFrame() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/frame-action", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(
            server,
            viewerRole = "referee",
            extra = snookerV2Extra(phase = "respotted_black_pending", respottedBlackPending = true),
        )
        try {
            assertTrue(model.canStartRespottedBlack(2))
            model.startRespottedBlack(2)

            val black = server.requests("/api/match/snooker/frame-action").first().bodyJson
            assertEquals("start_respotted_black", black.getString("action"))
            assertEquals(2, black.getInt("actor"))

            model.awardSnookerFrame(winner = 2)
            assertEquals(LiveMatchConfirmKind.AWARD_SNOOKER_FRAME, model.confirm?.kind)
            assertEquals("判给选手2本局", model.confirm?.title)

            model.acceptConfirm()
            waitUntil { server.requestCount("/api/match/snooker/frame-action") == 2 }

            val awarded = server.requests("/api/match/snooker/frame-action").last().bodyJson
            assertEquals("award_frame", awarded.getString("action"))
            assertEquals(2, awarded.getInt("winner"))
            assertEquals("裁判判局", awarded.getString("reason"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2ConcessionOfferRequiresConfirmationAndScopesMatch() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/frame-action", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server)
        try {
            model.offerSnookerMatchConcession()
            assertEquals("认输整场比赛", model.confirm?.title)
            assertEquals("对方接受后，本场比赛将立即结束，按负场结算，不可撤销。", model.confirm?.message)

            model.cancelConfirm()
            assertEquals(0, server.requestCount("/api/match/snooker/frame-action"))

            model.offerSnookerMatchConcession()
            model.acceptConfirm()
            waitUntil { server.requestCount("/api/match/snooker/frame-action") == 1 && model.toastMessage == "认输提议已发送" }

            val body = server.requests("/api/match/snooker/frame-action").first().bodyJson
            assertEquals("offer_concession", body.getString("action"))
            assertEquals("match", body.getString("scope"))
            assertEquals(1, body.getInt("actor"))
            assertEquals("认输提议已发送", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2PendingConcessionOnlyOpponentCanRespond() = withServer { server ->
        stubDetail(
            server,
            detailJson(
                viewerRole = "player2",
                isPlayer1 = false,
                gameType = 1,
                extra = snookerV2Extra(pendingConcessionActor = 1, pendingConcessionScope = "frame"),
            ),
        )
        stubJson(server, "POST", "/api/match/snooker/frame-action", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeModel(server)
        try {
            model.start()

            assertTrue(model.canRespondToSnookerConcession)
            assertFalse(model.isSnookerV2ScorePanelVisible)

            model.respondToSnookerConcession(accept = true)

            val body = server.requests("/api/match/snooker/frame-action").first().bodyJson
            assertEquals("accept_concession", body.getString("action"))
            assertEquals(2, body.getInt("actor"))
            assertEquals("已接受认输", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2RefereeAcceptedConcessionRecordsBothSides() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/frame-action", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server, viewerRole = "referee")
        try {
            model.recordRefereeAcceptedConcession()
            assertEquals(listOf("选手1认输", "选手2认输"), model.choice?.options?.map { it.title })

            model.selectChoice(1)
            assertEquals(listOf("认输本局", "认输整场比赛"), model.choice?.options?.map { it.title })

            model.selectChoice(1)
            waitUntil { server.requestCount("/api/match/snooker/frame-action") == 2 }

            val requests = server.requests("/api/match/snooker/frame-action")
            assertEquals("offer_concession", requests.first().bodyJson.getString("action"))
            assertEquals(2, requests.first().bodyJson.getInt("actor"))
            assertEquals("match", requests.first().bodyJson.getString("scope"))
            assertEquals("accept_concession", requests.last().bodyJson.getString("action"))
            assertEquals(1, requests.last().bodyJson.getInt("actor"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2WriteLockDropsDuplicateTap() = withServer { server ->
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        server.stub("POST", "/api/match/snooker/stroke") {
            entered.countDown()
            release.await(3, TimeUnit.SECONDS)
            StubHttpServer.json(jsonObj("success" to true, "server_revision" to 6).toString())
        }
        val (model, _) = makeSnookerV2Model(server, viewerRole = "player2", isPlayer1 = false)
        try {
            val first = async { model.potSnookerV2Ball(SnookerV2.balls[0]) }
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            model.potSnookerV2Ball(SnookerV2.balls[0])
            release.countDown()
            first.await()

            assertEquals(1, server.requestCount("/api/match/snooker/stroke"))
        } finally {
            release.countDown()
            model.stop()
        }
    }

    @Test
    fun testSnookerV2BusinessFailureUsesUpdatedHint() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/stroke", jsonObj("success" to false))
        val (model, _) = makeSnookerV2Model(server, viewerRole = "player2", isPlayer1 = false)
        try {
            model.potSnookerV2Ball(SnookerV2.balls[0])

            assertEquals("局面已更新，请重试", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2ScoreActionRequiresScoringPermission() = withServer { server ->
        val (model, _) = makeSnookerV2Model(server)
        try {
            stubDetail(
                server,
                detailJson(
                    viewerRole = "spectator",
                    gameType = 1,
                    canScore = false,
                    extra = snookerV2Extra(),
                ),
            )
            model.retry()
            assertFalse(model.viewerUi.showActionPanel)

            model.potSnookerV2Ball(SnookerV2.balls[0])
            assertEquals(0, server.requestCount("/api/match/snooker/stroke"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerFormatSaveSendsFormatFieldsWithoutActionId() = withServer { server ->
        stubJson(
            server,
            "POST",
            "/api/match/snooker/format",
            jsonObj(
                "success" to true,
                "snapshot" to jsonObj(
                    "game_type" to 1,
                    "server_revision" to 6,
                    "snooker_rules_version" to 2,
                    "snooker_format" to "race_to",
                    "snooker_target_wins" to 4,
                    "can_change_snooker_format" to true,
                    "best_of_frames" to 7,
                ),
            ),
        )
        val (model, _) = makeSnookerV2Model(server)
        try {
            assertTrue(model.canChangeSnookerFormat)
            model.toggleSnookerFormatEditor()
            assertTrue(model.isSnookerFormatEditorShown)
            model.selectSnookerFormatMode(SnookerMatchFormat.RACE_TO)
            model.setDraftSnookerTargetWins(4)
            model.saveSnookerFormat()

            assertEquals(SnookerMatchFormat.RACE_TO, model.snookerFormat)
            assertEquals(4, model.snookerTargetWins)
            assertEquals("抢4局制", model.snookerFormatLabel)
            assertFalse(model.isSnookerFormatEditorShown)
            assertEquals(6L, model.serverRevision)

            val body = server.requests("/api/match/snooker/format").first().bodyJson
            assertFalse(body.has("client_action_id"))
            assertEquals(5, body.getInt("base_revision"))
            assertEquals("race_to", body.getString("snooker_format"))
            assertEquals(4, body.getInt("snooker_target_wins"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerFormatSaveFailureKeepsEditorAndShowsInlineError() = withServer { server ->
        stubJson(
            server,
            "POST",
            "/api/match/snooker/format",
            jsonObj("success" to false, "message" to "局面已变化，请重新核对"),
        )
        val (model, _) = makeSnookerV2Model(server)
        try {
            model.toggleSnookerFormatEditor()
            model.saveSnookerFormat()

            assertTrue(model.isSnookerFormatEditorShown)
            assertEquals("局面已变化，请重新核对", model.snookerFormatError)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerNextRoundHiddenUntilFrameEndsAndTargetNotReached() = withServer { server ->
        val (model, _) = makeSnookerV2Model(server)
        try {
            assertTrue(model.canStartNextSnookerFrameValue)
            assertTrue(model.currentFrameStarted)

            stubDetail(
                server,
                detailJson(
                    gameType = 1,
                    myScore = 4,
                    opponentScore = 1,
                    frameStarted = false,
                    extra = snookerV2Extra(),
                ),
            )
            model.retry()

            assertFalse(model.canStartNextSnookerFrameValue)
            assertEquals("结束本场对局", model.finishButtonLabel)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2PlayerMenuHoldsInviteFormatAndConcessions() = withServer { server ->
        val (model, _) = makeSnookerV2Model(server)
        try {
            assertTrue(model.isSnookerV2Layout)
            assertEquals(
                listOf("邀请裁判", "对局赛制", "认输整场比赛"),
                model.menuOptions.map { it.title },
            )
            assertEquals(
                listOf(false, false, true),
                model.menuOptions.map { it.isDestructive },
            )

            model.selectMenu(model.menuOptions.first { it.kind == LiveMatchMenuOption.Kind.SNOOKER_FORMAT })
            assertTrue(model.isSnookerFormatEditorShown)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2MenuAndDialWhileConcessionPending() = withServer { server ->
        val (model, _) = makeSnookerV2Model(
            server,
            extra = snookerV2Extra(pendingConcessionActor = 2, pendingConcessionScope = "frame", canChangeFormat = false),
        )
        try {
            assertEquals(listOf("邀请裁判", "认输整场比赛"), model.menuOptions.map { it.title })
            assertFalse(model.isSnookerDialVisible)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerV2RefereeMenuAwardsFrames() = withServer { server ->
        val (referee, _) = makeSnookerV2Model(server, viewerRole = "referee", extra = snookerV2Extra(canChangeFormat = false))
        try {
            assertEquals(
                listOf("本局判给选手1", "本局判给选手2", "记录双方已接受的认输"),
                referee.menuOptions.map { it.title },
            )
            referee.selectMenu(referee.menuOptions.first { it.kind == LiveMatchMenuOption.Kind.AWARD_FRAME_PLAYER2 })
            assertEquals("判给选手2本局", referee.confirm?.title)
        } finally {
            referee.stop()
        }
    }

    @Test
    fun testSnookerV2StrikerSideFollowsViewerSeat() = withServer { server ->
        val (asPlayer1, _) = makeSnookerV2Model(server, extra = snookerV2Extra(striker = 2))
        try {
            assertEquals(1, asPlayer1.snookerV2StrikerSide)
            assertTrue(asPlayer1.isSnookerDialVisible)
        } finally {
            asPlayer1.stop()
        }
        val (asPlayer2, _) = makeSnookerV2Model(
            server,
            viewerRole = "player2",
            isPlayer1 = false,
            extra = snookerV2Extra(striker = 2),
        )
        try {
            assertEquals(0, asPlayer2.snookerV2StrikerSide)
        } finally {
            asPlayer2.stop()
        }
    }

    @Test
    fun testSnookerV2MenuConcedeUsesConcessionFlowInsteadOfFinish() = withServer { server ->
        stubJson(server, "POST", "/api/match/snooker/frame-action", jsonObj("success" to true, "server_revision" to 6))
        val (model, _) = makeSnookerV2Model(server)
        try {
            val concedeOption = model.menuOptions.first { it.kind == LiveMatchMenuOption.Kind.CONCEDE_MATCH }
            assertEquals("认输整场比赛", concedeOption.title)

            model.selectMenu(concedeOption)
            assertEquals("认输整场比赛", model.confirm?.title)
            model.acceptConfirm()
            waitUntil { server.requestCount("/api/match/snooker/frame-action") == 1 }
            assertEquals(0, server.requestCount("/api/match/finish"))
        } finally {
            model.stop()
        }
    }

    // 14. 增量回归：版本冲突快照回写、显式 null 与并发结算

    @Test
    fun testRevisionConflictErrorBodyAppliesSnapshotAndUnblocksNextWrite() = withServer { server ->
        stubDetail(server, detailJson(status = 1, revision = 5, myScore = 0, opponentScore = 0, currentRound = 1))
        stubJson(
            server,
            "POST",
            "/api/match/round/end",
            jsonObj(
                "success" to false,
                "message" to "比分已更新，请重试",
                "server_revision" to 9,
                "snapshot" to jsonObj(
                    "id" to 88,
                    "status" to 1,
                    "server_revision" to 9,
                    "my_score" to 2,
                    "opponent_score" to 1,
                    "current_round" to 4,
                ),
            ),
        )
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.addRoundWin(winType = "normal")

            assertEquals(9L, model.serverRevision)
            assertEquals(2, model.myScore)
            assertEquals(1, model.opponentScore)
            assertEquals(4, model.currentRound)
            assertEquals("比分已更新，请重试", model.toastMessage)

            stubJson(
                server,
                "POST",
                "/api/match/round/end",
                jsonObj(
                    "success" to true,
                    "server_revision" to 10,
                    "snapshot" to jsonObj(
                        "id" to 88,
                        "status" to 1,
                        "server_revision" to 10,
                        "my_score" to 2,
                        "opponent_score" to 2,
                        "current_round" to 5,
                    ),
                ),
            )
            model.addRoundWin(winType = "normal")

            val secondRequest = server.requests("/api/match/round/end").last()
            assertEquals(9L, secondRequest.bodyJson.getLong("base_revision"))
            assertEquals(10L, model.serverRevision)
            assertEquals(2, model.opponentScore)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testRevisionConflictWithSettledSnapshotTriggersResultAndInvalidation() = withServer { server ->
        val settled = AtomicInteger(0)
        val invalidated = AtomicInteger(0)
        stubDetail(server, detailJson(status = 1, revision = 5, myScore = 2, opponentScore = 2, currentRound = 5, matchMode = "ranked"))
        stubJson(
            server,
            "POST",
            "/api/match/round/end",
            jsonObj(
                "success" to false,
                "message" to "对局已结束",
                "server_revision" to 8,
                "snapshot" to jsonObj(
                    "id" to 88,
                    "status" to 2,
                    "match_mode" to "ranked",
                    "server_revision" to 8,
                    "my_score" to 3,
                    "opponent_score" to 2,
                    "current_round" to 6,
                ),
            ),
        )
        val (model, _) = makeModel(
            server,
            onSettled = { settled.incrementAndGet() },
            onRankInvalidated = { invalidated.incrementAndGet() },
        )
        try {
            model.start()

            model.addRoundWin(winType = "normal")

            assertEquals(8L, model.serverRevision)
            assertEquals(LiveMatchDestination.Result(88L), model.destination)
            assertEquals(1, settled.get())
            assertEquals(1, invalidated.get())
        } finally {
            model.stop()
        }
    }

    @Test
    fun testFinishSubmissionConflictRecoversPendingAndSettledSnapshots() = withServer { server ->
        stubDetail(server, detailJson(status = 1, revision = 5, canRequestFinish = true))
        stubJson(
            server,
            "POST",
            "/api/match/finish/request",
            jsonObj(
                "success" to false,
                "message" to "对方已发起结束确认",
                "server_revision" to 7,
                "snapshot" to jsonObj(
                    "id" to 88,
                    "status" to 1,
                    "server_revision" to 7,
                    "finish_state" to "pending_confirmation",
                    "finish_requested_by" to 99L,
                    "finish_request_remaining_seconds" to 25,
                    "can_confirm_finish" to true,
                    "can_dispute_finish" to true,
                ),
            ),
        )
        val (model, _) = makeModel(server)
        try {
            model.start()

            model.requestFinish()
            model.acceptConfirm()
            waitUntil { server.requestCount("/api/match/finish/request") == 1 && model.serverRevision == 7L }

            assertEquals("pending_confirmation", model.finishState)
            assertTrue(model.showFinishConfirmDialog)
            assertEquals("对方已发起结束确认", model.toastMessage)

            stubJson(
                server,
                "POST",
                "/api/match/finish/dispute",
                jsonObj(
                    "success" to false,
                    "message" to "确认已超时，对局自动结束",
                    "server_revision" to 8,
                    "snapshot" to jsonObj(
                        "id" to 88,
                        "status" to 2,
                        "server_revision" to 8,
                    ),
                ),
            )
            model.disputeFinish()

            assertEquals(8L, model.serverRevision)
            assertEquals(LiveMatchDestination.Result(88L), model.destination)
            assertEquals("确认已超时，对局自动结束", model.toastMessage)
        } finally {
            model.stop()
        }
    }

    @Test
    fun testLastActionUpdatesFromPeerPushClearsOnExplicitNullAndNavigatesOnSettledFinishEvent() = withServer { server ->
        val settled = AtomicInteger(0)
        stubDetail(
            server,
            detailJson(
                status = 1,
                revision = 5,
                extra = mapOf(
                    "last_action" to jsonObj("action_type" to "win", "description" to "对手赢下本局"),
                ),
            ),
        )
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel, onSettled = { settled.incrementAndGet() })
        try {
            model.start()
            assertEquals("对手赢下本局", model.lastAction?.description)

            // 1. 服务端推送带视角 last_action 时，应即时更新最近操作。
            channel.send(
                WSMessageType.roundEnd,
                jsonObj(
                    "server_revision" to 6,
                    "player1_score" to 1,
                    "player2_score" to 0,
                    "winner" to 1,
                    "actor" to "me",
                    "last_action" to jsonObj("action_type" to "win", "description" to "我方赢下本局"),
                ),
            )
            assertEquals("我方赢下本局", model.lastAction?.description)

            // 2. 撤销回空时服务端显式返回 "last_action": null，必须清空而非保留旧值。
            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj(
                    "server_revision" to 7,
                    "player1_score" to 0,
                    "player2_score" to 0,
                    "action_type" to "undo",
                    "last_action" to null,
                ),
            )
            assertNull(model.lastAction)

            // 3. 兼容旧服务端未携带 last_action 的推送：不得继续展示过期文案。
            channel.send(
                WSMessageType.roundEnd,
                jsonObj(
                    "server_revision" to 8,
                    "player1_score" to 1,
                    "player2_score" to 0,
                    "winner" to 1,
                    "actor" to "me",
                    "last_action" to jsonObj("action_type" to "win", "description" to "我方赢下本局"),
                ),
            )
            assertEquals("我方赢下本局", model.lastAction?.description)
            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj(
                    "server_revision" to 9,
                    "player1_score" to 0,
                    "player2_score" to 0,
                    "action_type" to "undo",
                ),
            )
            assertNull(model.lastAction)

            // 4. 收到 match_finish_confirm 终态快照时，即使漏掉 match_end 也应直接跳转战报。
            channel.send(
                WSMessageType.matchFinishConfirm,
                jsonObj(
                    "server_revision" to 10,
                    "snapshot" to jsonObj(
                        "id" to 88,
                        "status" to 2,
                        "server_revision" to 10,
                        "match_mode" to "ranked",
                        "my_score" to 2,
                        "opponent_score" to 1,
                    ),
                ),
            )
            assertEquals(LiveMatchDestination.Result(88L), model.destination)
            assertEquals(1, settled.get())
        } finally {
            model.stop()
        }
    }

    @Test
    fun testPeerScorePushSyncsFinishAndFormatCapabilitiesAndCancelSyncLeavesPage() = withServer { server ->
        val settled = AtomicInteger(0)
        stubDetail(
            server,
            detailJson(
                status = 1,
                revision = 1,
                extra = mapOf(
                    "game_type" to 3,
                    "match_mode" to "practice",
                    "match_format" to "free",
                    "my_score" to 0,
                    "opponent_score" to 0,
                    "can_finish" to false,
                    "can_request_finish" to false,
                    "can_change_match_format" to true,
                ),
            ),
        )
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel, onSettled = { settled.incrementAndGet() })
        try {
            model.start()
            assertFalse(model.canFinish)
            assertTrue(model.canChangeMatchFormat)

            channel.send(
                WSMessageType.roundEnd,
                jsonObj(
                    "server_revision" to 2,
                    "player1_score" to 1,
                    "player2_score" to 0,
                    "winner" to 1,
                    "actor" to "me",
                    "can_finish" to true,
                    "can_request_finish" to false,
                    "can_change_match_format" to false,
                    "status" to 1,
                ),
            )
            assertTrue(model.canFinish)
            assertFalse(model.canChangeMatchFormat)

            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj(
                    "server_revision" to 3,
                    "player1_score" to 0,
                    "player2_score" to 0,
                    "action_type" to "undo",
                    "can_finish" to false,
                    "can_request_finish" to false,
                    "can_change_match_format" to true,
                    "last_action" to null,
                    "status" to 1,
                ),
            )
            assertFalse(model.canFinish)
            assertTrue(model.canChangeMatchFormat)

            channel.send(
                WSMessageType.sync,
                jsonObj(
                    "match_id" to 88,
                    "server_revision" to 4,
                    "status" to 3,
                    "player1_score" to 0,
                    "player2_score" to 0,
                ),
            )
            assertEquals(LiveMatchDestination.MatchHistory, model.destination)
            assertEquals("该对局已取消", model.toastMessage)
            assertEquals(1, settled.get())
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSpectatorFinishCountdownRoutesToPublicDetailAndCancelDismisses() = withServer { server ->
        stubPublic(server, publicDetailJson())
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, entry = LiveMatchEntry.SPECTATOR, channel = channel)
        try {
            model.start()

            assertEquals("当前为只读观赛", model.readonlyTitle)
            assertEquals("比分将随现场实时同步", model.readonlyDescription)
            assertTrue(model.menuOptions.isEmpty())
            assertFalse(model.isWinDialVisible)

            channel.send(
                WSMessageType.matchFinishRequest,
                jsonObj(
                    "server_revision" to 6,
                    "snapshot" to jsonObj(
                        "id" to 88,
                        "status" to 1,
                        "server_revision" to 6,
                        "player1_score" to 2,
                        "player2_score" to 1,
                        "finish_state" to "pending_confirmation",
                        "finish_requested_by" to 100L,
                        "finish_request_remaining_seconds" to 25,
                        "can_withdraw_finish" to false,
                        "can_confirm_finish" to false,
                        "can_dispute_finish" to false,
                    ),
                ),
            )
            assertTrue(model.finishConfirmView.visible)
            assertEquals("observer", model.finishConfirmView.role)
            assertFalse(model.finishConfirmView.finishing)
            assertEquals("选手申请结束对局", model.finishConfirmView.title)
            assertEquals("25 秒内未处理，将按 2 : 1 自动结束。", model.finishConfirmView.desc)
            assertFalse(model.showFinishConfirmDialog)
            assertTrue(model.showFinishConfirmPanel)
            assertEquals("选手正在确认结束对局", model.readonlyDescription)

            channel.send(
                WSMessageType.matchEnd,
                jsonObj("server_revision" to 7, "status" to 2, "player1_score" to 2, "player2_score" to 1),
            )
            assertEquals(LiveMatchDestination.PublicDetail(88L), model.destination)
        } finally {
            model.stop()
        }

        val cancelChannel = FakeLiveChannel()
        val (cancelModel, _) = makeModel(server, entry = LiveMatchEntry.SPECTATOR, channel = cancelChannel)
        try {
            cancelModel.start()
            cancelChannel.send(
                WSMessageType.sync,
                jsonObj("match_id" to 88, "server_revision" to 8, "status" to 3, "player1_score" to 2, "player2_score" to 1),
            )
            assertTrue(cancelModel.shouldDismiss)
            assertNull(cancelModel.destination)
        } finally {
            cancelModel.stop()
        }
    }

    // 15. 同步快照工厂 preloaded(...)（供 Compose 预览与亮/暗快照测试）

    @Test
    fun testPreloadedFactorySupportsPlayerSnookerRefereeSpectatorAndErrorWithoutNetworkOrWs() = withServer { server ->
        val session = server.makeSession()
        val fixedNow = Instant.ofEpochSecond(1_700_000_000L)
        val trackingChannel = FakeLiveChannel(initialConnected = true)

        // 选手视角（中式八球 + 结束确认倒计时）
        val playerModel = LiveMatchModel.preloaded(
            session = session,
            matchId = 88L,
            snapshot = LiveMatchSnapshot(
                id = 88L,
                gameType = 3,
                matchMode = "ranked",
                status = 1,
                serverRevision = 7L,
                isPlayer1 = true,
                viewerRole = "player1",
                canScore = true,
                canUndo = true,
                canFinish = false,
                canRequestFinish = true,
                canWithdrawFinish = true,
                finishState = "pending_confirmation",
                finishRequestedBy = 1L,
                finishRequestRemainingSeconds = 20,
                myScore = 3,
                opponentScore = 1,
                myName = "我方球手",
                opponentName = "对手球手",
                matchFormat = PoolMatchFormat.RACE_TO,
                targetWins = 7,
                canChangeMatchFormat = true,
                lastAction = MatchLastAction(actionType = "win", description = "我方赢下本局"),
            ),
            now = { fixedNow },
            pageUserId = 1L,
            channel = trackingChannel,
        )
        playerModel.start()
        playerModel.setVisible(false)
        playerModel.setVisible(true)
        playerModel.tick()

        assertEquals(LiveMatchModel.Phase.Ready, playerModel.phase)
        assertEquals(3, playerModel.myScore)
        assertEquals("抢 7", playerModel.matchFormatLabel)
        assertEquals(20, playerModel.finishSecondsLeft)
        assertTrue(playerModel.showFinishConfirmPanel)
        assertFalse(playerModel.showFinishConfirmDialog)
        assertEquals("等待对手球手确认", playerModel.finishConfirmView.title)
        assertEquals(0, trackingChannel.openCalls.size)
        assertEquals(0, server.requests.size)

        // 斯诺克 V2 裁判视角 + 犯规编辑器展开 + 裁判码弹层
        val snookerRefereeModel = LiveMatchModel.preloaded(
            session = session,
            matchId = 88L,
            snapshot = LiveMatchSnapshot(
                id = 88L,
                gameType = 1,
                status = 1,
                viewerRole = "referee",
                refereeBound = true,
                refereeName = "裁判小李",
                canScore = true,
                canUndo = true,
                canFinish = true,
                snookerRulesVersion = 2,
                snookerFormat = SnookerMatchFormat.RACE_TO,
                snookerTargetWins = 3,
                canChangeSnookerFormat = true,
                snookerPhase = "reds",
                snookerBallOn = "red",
                snookerStriker = 1,
                snookerRedsRemaining = 10,
                currentFrameStarted = true,
            ),
            now = { fixedNow },
            isSnookerFoulEditorShown = true,
            isSnookerFormatEditorShown = true,
            isRefereeQRCodePresented = true,
            refereeQRCodeContent = "https://chasingpoints.example.com/referee/scan?token=fixture",
        )
        assertTrue(snookerRefereeModel.isReferee)
        assertTrue(snookerRefereeModel.isSnookerV2)
        assertTrue(snookerRefereeModel.isSnookerFoulEditorShown)
        assertTrue(snookerRefereeModel.isSnookerFormatEditorShown)
        assertTrue(snookerRefereeModel.isRefereeQRCodePresented)
        assertNotNull(snookerRefereeModel.refereeQRCodeMatrix)

        // 观赛视角
        val spectatorModel = LiveMatchModel.preloaded(
            session = session,
            matchId = 88L,
            entry = LiveMatchEntry.SPECTATOR,
            snapshot = LiveMatchSnapshot(
                id = 88L,
                gameType = 3,
                status = 1,
                player1Name = "选手甲",
                player2Name = "选手乙",
                player1Score = 4,
                player2Score = 2,
            ),
            now = { fixedNow },
        )
        assertTrue(spectatorModel.isSpectator)
        assertEquals("选手甲", spectatorModel.myInfo.nickname)
        assertEquals("选手乙", spectatorModel.opponentInfo.nickname)
        assertEquals(4, spectatorModel.myScore)
        assertEquals(2, spectatorModel.opponentScore)
        assertFalse(spectatorModel.viewerUi.showActionPanel)

        // 加载失败状态
        val errorModel = LiveMatchModel.preloaded(
            session = session,
            matchId = 88L,
            snapshot = null,
            phase = LiveMatchModel.Phase.Failed("对局不存在"),
            isConnected = false,
            now = { fixedNow },
        )
        assertEquals(LiveMatchModel.Phase.Failed("对局不存在"), errorModel.phase)
        assertFalse(errorModel.isConnected)
        assertEquals(0, server.requests.size)
    }

    // 16. 增量回归：九球追分 0:0 空撤销零值快照防护、取消对局、对手等待提示与斯诺克 3 次 Miss 文案透传

    @Test
    fun testNineBallZeroZeroEmptyUndoZeroSnapshotDoesNotLockReadonlyAndAllowsInitiatorCancel() = withServer { server ->
        val settled = AtomicInteger(0)
        stubDetail(
            server,
            detailJson(
                gameType = 2,
                revision = 0L,
                canScore = true,
                canUndo = true,
                canFinish = false,
                canRequestFinish = false,
                myScore = 0,
                opponentScore = 0,
            ),
        )
        stubJson(
            server,
            "POST",
            "/api/match/undo",
            jsonObj(
                "success" to false,
                "accepted" to false,
                "message" to "没有可撤销的操作",
                "snapshot" to jsonObj(
                    "match_id" to 0,
                    "status" to 0,
                    "server_revision" to 0,
                    "viewer_role" to "",
                    "can_score" to false,
                    "can_undo" to false,
                    "can_finish" to false,
                ),
            ),
        )
        stubJson(
            server,
            "POST",
            "/api/match/cancel",
            jsonObj("success" to true, "message" to "对局已取消"),
        )
        val (model, _) = makeModel(server, onSettled = { settled.incrementAndGet() })
        try {
            model.start()

            assertTrue(model.canScore)
            assertTrue(model.showCancelUnscoredButton)
            assertFalse(model.showUnscoredNineBallWaitHint)

            // 点撤销收到 Go 零值 snapshot 时不得覆盖本地权限锁死成只读。
            model.undo()
            assertTrue(model.canScore)
            assertTrue(model.canUndo)
            assertTrue(model.showCancelUnscoredButton)
            assertEquals("没有可撤销的操作", model.toastMessage)

            // 发起方确认取消 0:0 对局后调用 /api/match/cancel，回调结算并退出到对局历史页。
            model.cancelUnscoredMatch()
            assertEquals(LiveMatchConfirmKind.CANCEL_UNSCORED_MATCH, model.confirm?.kind)
            assertEquals("确认取消对局", model.confirm?.title)
            assertEquals("当前尚未记分，取消后不会计入战绩或排位分。", model.confirm?.message)
            model.acceptConfirm()

            waitUntil { server.requestCount("/api/match/cancel") == 1 && model.destination == LiveMatchDestination.MatchHistory }
            assertEquals(3, model.status)
            assertEquals(1, settled.get())
            assertEquals("对局已取消", model.toastMessage)
            val cancelBody = server.requests("/api/match/cancel").first().bodyJson
            assertEquals(88L, cancelBody.getLong("match_id"))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testCrossMatchSnapshotIsIgnoredAndPlayerTwoSeesUnscoredNineBallWaitHint() = withServer { server ->
        stubDetail(
            server,
            detailJson(
                viewerRole = "player2",
                isPlayer1 = false,
                gameType = 2,
                revision = 1L,
                canScore = true,
                canUndo = true,
                canFinish = false,
                canRequestFinish = false,
                myScore = 0,
                opponentScore = 0,
            ),
        )
        val channel = FakeLiveChannel()
        val (model, _) = makeModel(server, channel = channel)
        try {
            model.start()

            assertFalse(model.showCancelUnscoredButton)
            assertTrue(model.showUnscoredNineBallWaitHint)

            // 错场快照（match_id != 88）与零值快照一律拦截。
            channel.send(
                WSMessageType.scoreUpdate,
                jsonObj(
                    "match_id" to 999,
                    "server_revision" to 10,
                    "player1_score" to 10,
                    "player2_score" to 10,
                    "can_score" to false,
                ),
            )
            assertEquals(0, model.myScore)
            assertEquals(0, model.opponentScore)
            assertEquals(1L, model.serverRevision)
            assertTrue(model.canScore)
            assertTrue(model.showUnscoredNineBallWaitHint)

            assertFalse(LiveMatchSnapshot(matchId = 0L, status = 0).isUsable(88L))
            assertFalse(LiveMatchSnapshot(matchId = 999L, status = 1).isUsable(88L))
            assertFalse(LiveMatchSnapshot().isUsable(88L))
            assertTrue(LiveMatchSnapshot(matchId = 88L).isUsable(88L))
            assertTrue(LiveMatchSnapshot(id = 88L).isUsable(88L))
            assertTrue(LiveMatchSnapshot(serverRevision = 2L).isUsable(88L))
        } finally {
            model.stop()
        }
    }

    @Test
    fun testSnookerThreeConsecutiveMissForfeitDescriptionPassesThroughVerbatim() = withServer { server ->
        val missDescription = "对手连续3次Miss判负，我方得4分并赢下本局"
        stubJson(
            server,
            "POST",
            "/api/match/snooker/stroke",
            jsonObj(
                "success" to true,
                "server_revision" to 6,
                "snapshot" to jsonObj(
                    "id" to 88,
                    "status" to 1,
                    "server_revision" to 6,
                    "snooker_rules_version" to 2,
                    "snooker_phase" to "ended",
                    "snooker_frame_end_reason" to "repeated_miss",
                    "current_frame_started" to false,
                    "last_action" to jsonObj(
                        "action_type" to "foul",
                        "description" to missDescription,
                    ),
                ),
            ),
        )
        val (model, _) = makeSnookerV2Model(server)
        try {
            model.toggleSnookerFoulEditor()
            model.setSnookerFoulPenalty(4)
            model.selectSnookerFoulResolution("offender_replays_original")
            model.toggleSnookerFoulAndMiss()
            model.toggleSnookerMissSequenceEligible()

            model.submitSnookerV2Foul()

            assertEquals(missDescription, model.lastAction?.description)
            assertEquals("repeated_miss", model.snookerV2State.frameEndReason)
            assertFalse(model.currentFrameStarted)
        } finally {
            model.stop()
        }
    }

    private fun currentMatchJson(
        id: Long,
        revision: Long,
        currentRound: Int,
        matchFormat: String? = null,
        targetWins: Int? = null,
        canChangeMatchFormat: Boolean? = null,
    ): JSONObject {
        val obj = jsonObj(
            "id" to id,
            "game_type" to 3,
            "game_type_name" to "中式八球",
            "game_mode" to "1v1",
            "player1_id" to 1L,
            "player1_name" to "我",
            "player1_avatar" to "",
            "player2_id" to 2L,
            "player2_name" to "对手",
            "player2_avatar" to "",
            "opponent_name" to "对手",
            "my_score" to 1,
            "opponent_score" to 0,
            "current_round" to currentRound,
            "server_revision" to revision,
            "match_time" to "2026-01-01T12:00:00Z",
            "duration_seconds" to 65L,
        )
        if (matchFormat != null) obj.put("match_format", matchFormat)
        if (targetWins != null) obj.put("target_wins", targetWins)
        if (canChangeMatchFormat != null) obj.put("can_change_match_format", canChangeMatchFormat)
        return obj
    }
}
