package cn.dianzaozao.zhuifen.features.match.replay

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 单场复盘状态模型测试：身份、失败分类、刷新保留、锁定态与迟到响应，
 * 1:1 复刻 iOS `MatchReplayModelTests.swift`。
 */
class MatchReplayModelTest {

    private suspend fun restoredSession(server: StubHttpServer): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun replayJson(locked: Boolean = false): String = JSONObject().apply {
        put("success", true)
        put("game_type", 3)
        put("locked", locked)
        put("frame_count", 2)
        if (!locked) {
            put(
                "summary",
                JSONObject().apply {
                    put("my_frame_wins", 1)
                    put("opponent_frame_wins", 1)
                    put("my_max_run", 45)
                    put("opponent_max_run", 30)
                    put(
                        "win_type_stats",
                        JSONArray().put(
                            JSONObject().apply {
                                put("win_type", "normal")
                                put("label", "普胜")
                                put("my_count", 1)
                                put("opponent_count", 1)
                            },
                        ),
                    )
                },
            )
            put(
                "frames",
                JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("frame_no", 1)
                            put("winner", 1)
                            put("my_score", 60)
                            put("opponent_score", 45)
                            put("win_type", "normal")
                            put("duration_seconds", 600)
                            put("max_deficit", 12)
                            put("key_tags", JSONArray(listOf("comeback")))
                            put("my_max_run", 45)
                            put("opponent_max_run", 30)
                            put(
                                "trend",
                                JSONArray().apply {
                                    put(JSONObject().apply { put("step", 1); put("diff", 5) })
                                    put(JSONObject().apply { put("step", 2); put("diff", -3) })
                                    put(JSONObject().apply { put("step", 3); put("diff", 12) })
                                },
                            )
                        },
                    )
                    put(
                        JSONObject().apply {
                            put("frame_no", 2)
                            put("winner", 2)
                            put("my_score", 30)
                            put("opponent_score", 70)
                            put("max_deficit", 0)
                            put("duration_seconds", 540)
                            put("key_tags", JSONArray(listOf("decider")))
                            put(
                                "trend",
                                JSONArray().apply {
                                    put(JSONObject().apply { put("step", 1); put("diff", -4) })
                                    put(JSONObject().apply { put("step", 2); put("diff", -10) })
                                },
                            )
                        },
                    )
                },
            )
        }
    }.toString()

    @Test
    fun replayLoadsWithTheMatchIdAndResolvesTheMemberView() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/member/match-replay", StubHttpServer.json(replayJson()))
            val model = MatchReplayModel(session = session, matchId = 501L)

            model.load()

            val loaded = model.phase as? MatchReplayModel.Phase.Loaded
            assertNotNull("复盘应加载成功：${model.phase}", loaded)
            assertEquals("中式八球复盘", loaded!!.view.title)
            assertEquals("1 : 1", loaded.view.scoreText)
            assertEquals(2, loaded.view.frames?.size)
            assertEquals("501", server.requests("/api/member/match-replay").single().query["match_id"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun lockedReplayRespectsPurchaseFlag() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/member/match-replay", StubHttpServer.json(replayJson(locked = true)))
            val model = MatchReplayModel(
                session = session,
                matchId = 501L,
                canShowPurchase = { false },
            )

            model.load()

            val loaded = model.phase as MatchReplayModel.Phase.Loaded
            assertTrue(loaded.view.locked)
            assertFalse(loaded.view.showPurchase)
            assertEquals(2, loaded.view.frameCount)
            assertFalse(loaded.view.features.orEmpty().isEmpty())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun serverRefusalIsReportedAsNotFound() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/member/match-replay", StubHttpServer.json("""{"success":false}"""))
            val model = MatchReplayModel(session = session, matchId = 501L)

            model.load()

            val failed = model.phase as? MatchReplayModel.Phase.Failed
            assertNotNull("拒绝应进入失败态：${model.phase}", failed)
            assertEquals(LoadFailure.Category.NOT_FOUND, failed!!.failure.category)
            assertEquals("资源不存在或已下线", failed.failure.feedback(resource = "单场复盘").title)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun missingMatchIdFailsWithoutRequesting() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val model = MatchReplayModel(session = session, matchId = 0L)

            model.load()

            val failed = model.phase as? MatchReplayModel.Phase.Failed
            assertNotNull("缺少对局信息应进入失败态", failed)
            assertEquals(LoadFailure.Category.NOT_FOUND, failed!!.failure.category)
            assertEquals(0, server.requestCount("/api/member/match-replay"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun refreshFailureKeepsLoadedReplayAndShowsBanner() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/member/match-replay", StubHttpServer.json(replayJson()))
            val model = MatchReplayModel(session = session, matchId = 501L)
            model.load()
            assertTrue(model.phase is MatchReplayModel.Phase.Loaded)
            assertNull(model.refreshFailure)

            server.stub("GET", "/api/member/match-replay", StubHttpServer.raw("down", status = 503))
            model.retry()

            assertTrue(model.phase is MatchReplayModel.Phase.Loaded)
            assertEquals(2, model.view?.frames?.size)
            assertNotNull(model.refreshFailure)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun replayLoadedAfterLogoutIsDiscarded() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            server.stub("GET", "/api/member/match-replay") {
                started.complete(Unit)
                runBlocking { gate.await() }
                StubHttpServer.json(replayJson())
            }
            val model = MatchReplayModel(session = session, matchId = 501L)

            val job = async { model.load() }
            started.await()
            session.logout()
            gate.complete(Unit)
            job.await()

            assertEquals(MatchReplayModel.Phase.Loading, model.phase)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun loadWithoutSessionDoesNotRequest() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = server.makeSession(InMemoryCredentialStore(null))
            val model = MatchReplayModel(session = session, matchId = 501L)

            model.load()

            assertEquals(0, server.requestCount("/api/member/match-replay"))
        } finally {
            server.shutdown()
        }
    }
}
