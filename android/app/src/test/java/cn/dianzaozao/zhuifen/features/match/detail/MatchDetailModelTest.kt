package cn.dianzaozao.zhuifen.features.match.detail

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.realtime.RealtimeMessage
import cn.dianzaozao.zhuifen.core.realtime.WSMessageType
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.waitUntil
import cn.dianzaozao.zhuifen.features.match.live.LiveMatchChannel
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 对局详情三种入口、换边视角、实时推送、九球追分静默补读与身份隔离测试，
 * 1:1 复刻 iOS `MatchDetailModelTests.swift`。
 */
class MatchDetailModelTest {

    private data class OpenCall(
        val matchId: Long,
        val allowAnonymous: Boolean,
    )

    private class FakeLiveChannel : LiveMatchChannel {
        @Volatile
        override var isConnected: Boolean = false

        val openCalls = Collections.synchronizedList(mutableListOf<OpenCall>())
        val syncRequests = AtomicInteger(0)
        val closeCount = AtomicInteger(0)
        private val handlers = ConcurrentHashMap<UUID, (RealtimeMessage) -> Unit>()

        override suspend fun openLive(matchId: Long, allowAnonymous: Boolean) {
            openCalls.add(OpenCall(matchId = matchId, allowAnonymous = allowAnonymous))
            isConnected = true
        }

        override suspend fun requestLiveSync() {
            syncRequests.incrementAndGet()
        }

        override fun setLiveActive(active: Boolean) = Unit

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

        fun send(type: String, payloadJson: JSONObject) {
            val message = RealtimeMessage(
                type = type,
                payload = payloadJson.toString().encodeToByteArray(),
            )
            handlers.values.forEach { it(message) }
        }

        val observerCount: Int get() = handlers.size
    }

    private suspend fun restoredSession(server: StubHttpServer): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun publicResponse(
        status: Int,
        gameType: Int = 3,
        player1Score: Int = 3,
        player2Score: Int = 1,
    ): String = JSONObject().apply {
        put("success", true)
        put(
            "match",
            JSONObject().apply {
                put("id", 88L)
                put("game_type", gameType)
                put("status", status)
                put("server_revision", 7L)
                put("player1_id", 11L)
                put("player1_name", "选手甲")
                put("player2_id", 12L)
                put("player2_name", "选手乙")
                put("player1_score", player1Score)
                put("player2_score", player2Score)
                put("current_round", 2)
                put("total_rounds", 7)
                put("duration_seconds", 1280L)
                put(
                    "rounds",
                    JSONArray().put(
                        JSONObject().apply {
                            put("round_number", 1)
                            put("player1_score", 1)
                            put("player2_score", 0)
                            put("winner", 1)
                        },
                    ),
                )
            },
        )
    }.toString()

    private fun participantResponse(status: Int = 1): String = JSONObject().apply {
        put("success", true)
        put(
            "match",
            JSONObject().apply {
                put("id", 101L)
                put("game_type", 3)
                put("status", status)
                put("viewer_role", "player1")
                put("is_player1", true)
                put("player1_id", 1L)
                put("player2_id", 2L)
                put("opponent_id", 2L)
                put("my_name", "阿豪")
                put("opponent_name", "阿杰")
                put("my_score", 5)
                put("opponent_score", 3)
                put("current_round", 9)
                put("total_rounds", 8)
                put("match_mode", "ranked")
            },
        )
    }.toString()

    @Test
    fun spectateEntryReadsPublicDetailAndConnectsWithAnonymousTicket() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/public/match/detail", StubHttpServer.json(publicResponse(status = 1)))
            val channel = FakeLiveChannel()
            val model = MatchDetailModel(
                session = session,
                matchId = 88L,
                mode = "spectate",
                channel = channel,
            )

            model.start()

            assertEquals(1, server.requestCount("/api/public/match/detail"))
            assertEquals(0, server.requestCount("/api/match/detail"))
            assertEquals(listOf(88L), channel.openCalls.map { it.matchId })
            assertEquals(listOf(true), channel.openCalls.map { it.allowAnonymous })
            val loaded = model.currentPhase as? MatchDetailModel.Phase.Loaded
            assertNotNull(loaded)
            assertEquals(1, loaded!!.data.matchData.status)
            model.stop()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun participantEntryReadsPrivateDetailAndClosesOnLeave() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/match/detail", StubHttpServer.json(participantResponse(status = 1)))
            val channel = FakeLiveChannel()
            val model = MatchDetailModel(session = session, matchId = 101L, channel = channel)

            model.start()

            assertEquals(1, server.requestCount("/api/match/detail"))
            assertEquals(0, server.requestCount("/api/public/match/detail"))
            assertEquals(listOf(false), channel.openCalls.map { it.allowAnonymous })
            assertEquals(1, channel.observerCount)

            model.stop()

            assertEquals(1, channel.closeCount.get())
            assertEquals(0, channel.observerCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun historyEntryAlwaysReadsPublicDetailAndSwapsPerspective() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/public/match/detail", StubHttpServer.json(publicResponse(status = 2)))
            val channel = FakeLiveChannel()
            val model = MatchDetailModel(
                session = session,
                matchId = 88L,
                source = "history",
                perspectiveUserId = 12L,
                channel = channel,
            )

            model.start()

            assertEquals(1, server.requestCount("/api/public/match/detail"))
            assertEquals(0, server.requestCount("/api/match/detail"))
            // 已结束的对局不连实时通道。
            assertTrue(channel.openCalls.isEmpty())
            val loaded = model.currentPhase as MatchDetailModel.Phase.Loaded
            assertEquals(12L, loaded.data.player1UserId)
            assertEquals("选手乙", loaded.data.player1Info.name)
            assertEquals(1, loaded.data.matchData.player1Score)
            assertEquals(3, loaded.data.matchData.player2Score)
            model.stop()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun scoreUpdateAppliesWithoutReloadingFinishedRounds() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/public/match/detail",
                StubHttpServer.json(publicResponse(status = 1, gameType = 3)),
            )
            val channel = FakeLiveChannel()
            val model = MatchDetailModel(
                session = session,
                matchId = 88L,
                mode = "spectate",
                channel = channel,
            )
            model.start()

            channel.send(
                WSMessageType.scoreUpdate,
                JSONObject().apply {
                    put("player1_score", 5)
                    put("player2_score", 2)
                    put("current_round", 5)
                    put(
                        "rounds",
                        JSONArray().put(JSONObject().apply { put("round_number", 9); put("winner", 1) }),
                    )
                },
            )

            val loaded = model.currentPhase as MatchDetailModel.Phase.Loaded
            assertEquals(5, loaded.data.matchData.player1Score)
            assertEquals(2, loaded.data.matchData.player2Score)
            assertEquals(5, loaded.data.matchData.currentRound)
            assertEquals(1, loaded.data.roundRecords.size)
            assertEquals(1, loaded.data.roundRecords.first().roundNumber)
            assertEquals(0, channel.syncRequests.get())
            model.stop()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun roundEndRequestsSyncForTheMissingRoundRecord() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/public/match/detail", StubHttpServer.json(publicResponse(status = 1)))
            val channel = FakeLiveChannel()
            val model = MatchDetailModel(
                session = session,
                matchId = 88L,
                mode = "spectate",
                channel = channel,
            )
            model.start()

            channel.send(
                WSMessageType.roundEnd,
                JSONObject().apply {
                    put("player1_score", 4)
                    put("player2_score", 1)
                    put("current_round", 2)
                    put("round_number", 1)
                },
            )
            waitUntil { channel.syncRequests.get() == 1 }

            val loaded = model.currentPhase as MatchDetailModel.Phase.Loaded
            assertEquals(4, loaded.data.matchData.player1Score)
            model.stop()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun syncAppliesRoundsAndRefereeFromTheSnapshot() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/public/match/detail", StubHttpServer.json(publicResponse(status = 1)))
            val channel = FakeLiveChannel()
            val model = MatchDetailModel(
                session = session,
                matchId = 88L,
                mode = "spectate",
                channel = channel,
            )
            model.start()

            channel.send(
                WSMessageType.sync,
                JSONObject().apply {
                    put("player1_score", 4)
                    put("player2_score", 2)
                    put("total_rounds", 9)
                    put("referee_bound", true)
                    put("referee_name", "裁判小李")
                    put(
                        "rounds",
                        JSONArray().apply {
                            put(JSONObject().apply { put("round_number", 1); put("winner", 1) })
                            put(JSONObject().apply { put("round_number", 2); put("winner", 2) })
                        },
                    )
                },
            )

            val loaded = model.currentPhase as MatchDetailModel.Phase.Loaded
            assertEquals(9, loaded.data.matchData.totalRounds)
            assertTrue(loaded.data.matchData.refereeBound)
            assertEquals("裁判小李", loaded.data.matchData.refereeName)
            assertEquals(listOf(1, 2), loaded.data.roundRecords.map { it.roundNumber })
            model.stop()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun matchEndReloadsTheDetailInsteadOfTrustingThePush() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/public/match/detail",
                StubHttpServer.json(publicResponse(status = 1, player1Score = 3, player2Score = 1)),
            )
            val channel = FakeLiveChannel()
            val model = MatchDetailModel(
                session = session,
                matchId = 88L,
                mode = "spectate",
                channel = channel,
            )
            model.start()

            server.stub(
                "GET",
                "/api/public/match/detail",
                StubHttpServer.json(publicResponse(status = 2, player1Score = 9, player2Score = 4)),
            )
            channel.send(
                WSMessageType.matchEnd,
                JSONObject().apply {
                    put("status", 2)
                    put("player1_score", 9)
                    put("player2_score", 4)
                },
            )

            waitUntil { server.requestCount("/api/public/match/detail") == 2 }
            waitUntil { model.viewData?.matchData?.status == 2 }
            val loaded = model.currentPhase as MatchDetailModel.Phase.Loaded
            assertEquals(9, loaded.data.matchData.player1Score)
            assertEquals(4, loaded.data.matchData.player2Score)
            model.stop()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun nineBallPushRefreshesAfterARandomDelay() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/public/match/detail",
                StubHttpServer.json(publicResponse(status = 1, gameType = 2)),
            )
            val channel = FakeLiveChannel()
            val recordedDelays = Collections.synchronizedList(mutableListOf<Long>())
            val model = MatchDetailModel(
                session = session,
                matchId = 88L,
                mode = "spectate",
                channel = channel,
                sleep = { ms -> recordedDelays.add(ms) },
            )
            model.start()

            channel.send(
                WSMessageType.scoreUpdate,
                JSONObject().apply {
                    put("player1_score", 6)
                    put("player2_score", 3)
                },
            )

            waitUntil { server.requestCount("/api/public/match/detail") == 2 }
            val delayMs = recordedDelays.firstOrNull()
            assertNotNull(delayMs)
            assertTrue("延迟应在 400..999ms 之间，实际 $delayMs", delayMs!! in 400L until 1000L)
            model.stop()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun silentRefreshFailureKeepsThePreviousScores() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/public/match/detail",
                StubHttpServer.json(publicResponse(status = 1, gameType = 2)),
            )
            val channel = FakeLiveChannel()
            val model = MatchDetailModel(
                session = session,
                matchId = 88L,
                mode = "spectate",
                channel = channel,
                sleep = { _ -> },
            )
            model.start()

            server.stub(
                "GET",
                "/api/public/match/detail",
                StubHttpServer.json("""{"success":false,"message":"系统繁忙"}"""),
            )
            channel.send(
                WSMessageType.scoreUpdate,
                JSONObject().apply {
                    put("player1_score", 6)
                    put("player2_score", 3)
                },
            )

            waitUntil { server.requestCount("/api/public/match/detail") == 2 }
            waitUntil { model.viewData?.matchData?.player1Score == 6 }
            val loaded = model.currentPhase as MatchDetailModel.Phase.Loaded
            assertEquals(6, loaded.data.matchData.player1Score)
            model.stop()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun businessFailureShowsTheSharedFeedback() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/match/detail",
                StubHttpServer.json("""{"success":false,"message":"无权查看"}"""),
            )
            val model = MatchDetailModel(session = session, matchId = 101L, channel = FakeLiveChannel())

            model.start()

            val failed = model.currentPhase as? MatchDetailModel.Phase.Failed
            assertNotNull("应进入失败态：${model.currentPhase}", failed)
            assertEquals(LoadFailure.Category.BUSINESS, failed!!.failure.category)
            assertEquals("对局加载失败", failed.failure.feedback(resource = "对局").title)
            assertEquals("暂时无法查看这场对局", failed.failure.message)
            model.stop()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun notFoundFailureKeepsTheReturnAction() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/match/detail",
                StubHttpServer.json("""{"success":false}""", status = 404),
            )
            val model = MatchDetailModel(session = session, matchId = 101L, channel = FakeLiveChannel())

            model.start()

            val failed = model.currentPhase as? MatchDetailModel.Phase.Failed
            assertNotNull(failed)
            assertEquals(LoadFailure.Category.NOT_FOUND, failed!!.failure.category)
            assertFalse(failed.failure.feedback(resource = "对局").retryable)
            model.stop()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun lateDetailAfterLogoutIsDiscarded() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            server.stub("GET", "/api/match/detail") {
                started.complete(Unit)
                runBlocking { gate.await() }
                StubHttpServer.json(participantResponse(status = 1))
            }
            val channel = FakeLiveChannel()
            val model = MatchDetailModel(session = session, matchId = 101L, channel = channel)

            val job = async { model.load() }
            started.await()
            session.logout()
            gate.complete(Unit)
            job.await()

            assertEquals(MatchDetailModel.Phase.Loading, model.currentPhase)
            assertTrue(channel.openCalls.isEmpty())
            model.stop()
        } finally {
            server.shutdown()
        }
    }
}
