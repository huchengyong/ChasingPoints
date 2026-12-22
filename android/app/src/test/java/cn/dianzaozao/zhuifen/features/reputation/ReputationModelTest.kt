package cn.dianzaozao.zhuifen.features.reputation

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.PagedHistoryList
import cn.dianzaozao.zhuifen.core.waitUntil
import cn.dianzaozao.zhuifen.features.profile.ReputationStatus
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ReputationModelTest {
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun makeSignedInSession(): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun overviewJson(reputationJson: String = """{"success":true,"score":186,"status":"good","status_text":"良好"}"""): String =
        """{"success":true,"reputation":$reputationJson}"""

    private fun logJson(
        id: Long,
        changeScore: Int = -3,
        matchId: Long? = 101L,
    ): String = """
        {
          "id": $id,
          "match_id": ${matchId ?: "null"},
          "change_type": "deduct",
          "change_type_text": "扣减",
          "reason_code": "dispute",
          "reason_text": "异常对局扣分",
          "change_score": $changeScore,
          "before_score": 189,
          "after_score": 186,
          "created_at": "2026-11-10T20:00:00+08:00"
        }
    """.trimIndent()

    @Test
    fun loadsStatusAndLogsWithPageParamsAndFormatsChangeScore() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", "/api/user/overview", StubHttpServer.json(overviewJson()))
        server.stub(
            "GET",
            "/api/user/reputation/logs",
            StubHttpServer.json("""{"success":true,"total":1,"list":[${logJson(9001, changeScore = -3)}]}"""),
        )
        val model = ReputationModel(session = session)

        model.onAppear()

        assertEquals("186", model.displayScore)
        assertEquals("良好", model.displayStatusText)
        assertFalse(model.isRestricted)
        assertNull(model.banUntilText)
        assertEquals(listOf(9001L), model.logs.state.value.items.map { it.id })
        assertEquals("-3", model.logs.state.value.items.first().changeScoreText)
        assertTrue(model.logs.state.value.items.first().isMatchLog)
        assertEquals(1, model.logs.state.value.total)

        val logReq = server.requests("/api/user/reputation/logs").first()
        assertEquals(mapOf("page" to "1", "page_size" to "20"), logReq.query)

        val positive = ReputationLog(id = 2, changeScore = 5, reasonText = "", changeTypeText = "")
        assertEquals("+5", positive.changeScoreText)
        assertEquals("信誉变更", positive.displayReason)
        assertEquals("记录", positive.displayType)
        assertFalse(positive.isMatchLog)
    }

    @Test
    fun logsPaginateUntilTotalIsReached() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", "/api/user/overview", StubHttpServer.json(overviewJson()))
        server.stub("GET", "/api/user/reputation/logs") { req ->
            val page = req.query["page"]?.toIntOrNull() ?: 1
            val ids = if (page == 1) (1..20).toList() else (21..25).toList()
            val listJson = ids.joinToString(",") { logJson(it.toLong()) }
            StubHttpServer.json("""{"success":true,"total":25,"list":[$listJson]}""")
        }
        val model = ReputationModel(session = session)

        model.onAppear()
        assertEquals(20, model.logs.state.value.items.size)
        assertTrue(model.logs.hasMore)

        model.logs.loadMore()
        assertEquals(25, model.logs.state.value.items.size)
        assertFalse(model.logs.hasMore)
        assertEquals(listOf("1", "2"), server.requests("/api/user/reputation/logs").map { it.query["page"] })
    }

    @Test
    fun missingReputationShowsFailureInsteadOfZeroAndRestrictedExposesBanUntil() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", "/api/user/overview", StubHttpServer.json("""{"success":true,"reputation":{"success":false}}"""))
        server.stub("GET", "/api/user/reputation/logs", StubHttpServer.json("""{"success":true,"total":0,"list":[]}"""))
        val model = ReputationModel(session = session)

        model.onAppear()

        assertNull(model.status.value)
        assertEquals("--", model.displayScore)
        assertEquals("信誉状态加载失败", model.statusFeedback?.title)
        assertEquals("信誉状态暂时不可用", model.statusFeedback?.description)
        assertEquals(true, model.statusFeedback?.retryable)
        assertEquals(PagedHistoryList.Phase.Empty, model.logs.state.value.phase)

        val restrictedModel = ReputationModel.preloaded(
            session = session,
            status = ReputationStatus(
                success = true,
                score = 60,
                status = "restricted",
                statusText = "受限中",
                banUntil = "2026-12-31T20:00:00+08:00",
            ),
            logs = emptyList(),
        )
        assertTrue(restrictedModel.isRestricted)
        assertNotNull(restrictedModel.banUntilText)
        assertEquals("60", restrictedModel.displayScore)
    }

    @Test
    fun logsFailureCanBeRetriedAndIdentityChangeDropsLateLogs() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("GET", "/api/user/overview", StubHttpServer.json(overviewJson()))
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/user/reputation/logs") {
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.raw("down", status = 503)
            } else {
                StubHttpServer.json("""{"success":true,"total":1,"list":[${logJson(42)}]}""")
            }
        }
        val model = ReputationModel(session = session)

        model.onAppear()
        val failedPhase = model.logs.state.value.phase as? PagedHistoryList.Phase.Failed
        assertNotNull(failedPhase)
        assertEquals("信誉记录加载失败", model.logsFeedback(failedPhase!!.message).title)

        model.retryLogs()
        assertEquals(listOf(42L), model.logs.state.value.items.map { it.id })
        assertEquals(PagedHistoryList.Phase.Loaded, model.logs.state.value.phase)

        // 退出后迟到响应不得写入。
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/user/reputation/logs") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json("""{"success":true,"total":1,"list":[${logJson(777)}]}""")
        }
        val isolationModel = ReputationModel(session = session)
        val loadJob = launch { isolationModel.onAppear() }
        waitUntil { server.requestCount("/api/user/reputation/logs") == 3 }
        session.logout()
        isolationModel.onIdentityChanged()
        gate.countDown()
        loadJob.join()

        assertNull(isolationModel.status.value)
        assertTrue(isolationModel.logs.state.value.items.isEmpty())
        assertNotEquals(PagedHistoryList.Phase.Loaded, isolationModel.logs.state.value.phase)
    }
}
