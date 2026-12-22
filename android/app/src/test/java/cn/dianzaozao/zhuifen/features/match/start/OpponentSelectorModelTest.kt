package cn.dianzaozao.zhuifen.features.match.start

import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 选择球友状态模型单测，对齐 `iOS/iOSAuthTests/OpponentSelectorModelTests.swift`。
 */
class OpponentSelectorModelTest {
    @Test
    fun loadsServerDeduplicatedCandidatesWithLimit30() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "GET",
                "/api/opponent/candidates",
                StubHttpServer.json(MatchStartFixtures.opponentCandidatesJson()),
            )
            val model = OpponentSelectorModel(session = session, api = MatchStartApi(session))

            model.loadIfNeeded()

            assertEquals(OpponentSelectorModel.Phase.Loaded, model.phase)
            assertEquals(listOf(20L, 30L, 40L), model.opponents.map { it.userId })
            assertEquals(listOf("好友", "最近对手", "最近对手"), model.opponents.map { it.sourceText })
            assertEquals(mapOf("limit" to "30"), server.requests("/api/opponent/candidates").first().query)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun emptyListShowsEmptyState() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "GET",
                "/api/opponent/candidates",
                StubHttpServer.json("""{"success":true,"list":[]}"""),
            )
            val model = OpponentSelectorModel(session = session, api = MatchStartApi(session))

            model.loadIfNeeded()

            assertEquals(OpponentSelectorModel.Phase.Empty, model.phase)
            assertTrue(model.opponents.isEmpty())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun retryLoadsAgainAfterFailure() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val attempts = AtomicInteger(0)
            server.stub("GET", "/api/opponent/candidates") {
                if (attempts.incrementAndGet() == 1) {
                    MatchStartFixtures.networkDisconnect()
                } else {
                    StubHttpServer.json(MatchStartFixtures.opponentCandidatesJson())
                }
            }
            val model = OpponentSelectorModel(session = session, api = MatchStartApi(session))

            model.loadIfNeeded()
            assertTrue("首次应失败：${model.phase}", model.phase is OpponentSelectorModel.Phase.Failed)

            model.retry()
            assertEquals(OpponentSelectorModel.Phase.Loaded, model.phase)
            assertEquals(3, model.opponents.size)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun resultArrivingAfterAccountChangeIsDropped() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val gate = CountDownLatch(1)
            server.stub("GET", "/api/opponent/candidates") {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json(MatchStartFixtures.opponentCandidatesJson())
            }
            val model = OpponentSelectorModel(session = session, api = MatchStartApi(session))

            val job = launch(Dispatchers.Default) { model.loadIfNeeded() }
            waitUntil { server.requestCount("/api/opponent/candidates") == 1 }
            session.logout()
            gate.countDown()
            job.join()

            assertTrue("退出后的迟到响应不能写入列表", model.opponents.isEmpty())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun preloadedModelSkipsAutoNetworkRequest() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val preset = listOf(
                OpponentCandidate(userId = 20L, name = "好友甲", source = "friend"),
            )
            val model = OpponentSelectorModel.preloaded(session = session, opponents = preset)

            model.loadIfNeeded()

            assertEquals(OpponentSelectorModel.Phase.Loaded, model.phase)
            assertEquals(preset, model.opponents)
            assertEquals(0, server.requestCount("/api/opponent/candidates"))
        } finally {
            server.shutdown()
        }
    }
}
