package cn.dianzaozao.zhuifen.features.pkreport

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.FriendHomepageTarget
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PK 报表读取模型测试：请求参数、状态、部分不可用、刷新保留与登录隔离。
 * 1:1 复刻 iOS `PKReportModelTests.swift`。
 */
class PKReportModelTest {

    private val target = FriendHomepageTarget(
        userId = 18L,
        name = "阿杰",
        avatar = "",
        rankName = "",
        vipLevel = 0,
        rankLevel = 0,
    )

    private suspend fun restoredSession(server: StubHttpServer): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun matchItemJson(
        id: Long,
        result: Int = 1,
        myScore: Int = 7,
        opponentScore: Int = 5,
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("opponent_id", 18L)
        put("game_type", 3)
        put("game_type_name", "中式八球")
        put("opponent_name", "阿杰")
        put("opponent_avatar", "")
        put("my_score", myScore)
        put("opponent_score", opponentScore)
        put("result", result)
        put("match_time", "2026-10-09T20:30:00+08:00")
    }

    private fun overviewJson(
        hidden: Boolean = false,
        items: List<JSONObject> = emptyList(),
        total: Long = 8L,
        availability: Map<String, Boolean>? = null,
    ): String = JSONObject().apply {
        put("success", true)
        put("hidden", hidden)
        if (!hidden) {
            put(
                "opponent",
                JSONObject().apply {
                    put("id", 18L)
                    put("name", "阿杰")
                    put("avatar", "")
                },
            )
            put(
                "stats",
                JSONObject().apply {
                    put("total_matches", 8)
                    put("my_wins", 5)
                    put("opponent_wins", 3)
                    put("win_rate", 62.5)
                    put("avg_score_diff", 1.8)
                    put("max_win_streak", 3)
                },
            )
            put("total", total)
            put("list", JSONArray(items))
            put("has_more", false)
        }
        if (availability != null) {
            put("availability", JSONObject(availability))
        }
    }.toString()

    @Test
    fun overviewLoadsStatsHistoryAndPosterPayload() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/match/h2h/overview",
                StubHttpServer.json(
                    overviewJson(
                        items = listOf(
                            matchItemJson(id = 1L, result = 1, myScore = 7, opponentScore = 5),
                            matchItemJson(id = 2L, result = 2, myScore = 3, opponentScore = 6),
                        ),
                        total = 12L,
                    ),
                ),
            )
            val model = PKReportModel(session = session, target = target)

            model.onAppear()

            assertEquals(PKReportModel.Phase.Ready, model.phase)
            assertEquals(8, model.stats?.totalMatches)
            assertEquals("你对阿杰略占上风", model.hero.title)
            assertEquals("5 : 3", model.hero.scoreText)
            assertEquals(listOf("近 2 场 1 胜 1 负", "当前最长连胜 3 场"), model.evidenceList)
            assertEquals("63%", model.posterPayload.winRateLabel)
            assertEquals("+1.8", model.posterPayload.avgScoreDiffLabel)
            val query = server.requests("/api/match/h2h/overview").first().query
            assertEquals("18", query["opponent_id"])
            assertEquals("5", query["page_size"])
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun hiddenOverviewBecomesEmptyWithoutStats() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub("GET", "/api/match/h2h/overview", StubHttpServer.json(overviewJson(hidden = true)))
            val model = PKReportModel(session = session, target = target)

            model.onAppear()

            assertEquals(PKReportModel.Phase.Empty, model.phase)
            assertNull(model.stats)
            assertTrue(model.history.isEmpty())
            assertNull(model.refreshError)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun partialAvailabilityFailsWithBusinessMessage() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/match/h2h/overview",
                StubHttpServer.json(
                    overviewJson(
                        availability = mapOf("opponent" to true, "stats" to false, "history" to true),
                    ),
                ),
            )
            val model = PKReportModel(session = session, target = target)

            model.onAppear()

            assertEquals(
                PKReportModel.Phase.Failed(
                    LoadFailure(
                        category = LoadFailure.Category.BUSINESS,
                        message = PKReportRules.PARTIAL_FAILURE_MESSAGE,
                    ),
                ),
                model.phase,
            )
            assertEquals("PK 报表加载失败", model.failureFeedback?.title)
            assertEquals(PKReportRules.PARTIAL_FAILURE_MESSAGE, model.failureFeedback?.description)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun refreshFailureKeepsLoadedData() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/match/h2h/overview",
                StubHttpServer.json(
                    overviewJson(items = listOf(matchItemJson(id = 1L)), total = 8L),
                ),
            )
            val model = PKReportModel(session = session, target = target)
            model.onAppear()
            assertEquals(PKReportModel.Phase.Ready, model.phase)

            server.stub("GET", "/api/match/h2h/overview", StubHttpServer.raw("down", status = 503))
            model.retry()

            assertEquals(PKReportModel.Phase.Ready, model.phase)
            assertEquals(listOf(1L), model.history.map { it.id })
            assertNotNull(model.refreshError)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun guestSeesSessionFailureWithoutNetworkRequest() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = server.makeSession(InMemoryCredentialStore(null))
            val model = PKReportModel(session = session, target = target)

            model.onAppear()

            assertEquals(
                PKReportModel.Phase.Failed(
                    LoadFailure(category = LoadFailure.Category.SESSION, message = "登录后查看 PK 报表"),
                ),
                model.phase,
            )
            assertEquals(0, server.requestCount("/api/match/h2h/overview"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun identityChangeClearsData() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "GET",
                "/api/match/h2h/overview",
                StubHttpServer.json(overviewJson(items = listOf(matchItemJson(id = 1L)), total = 8L)),
            )
            val model = PKReportModel(session = session, target = target)
            model.onAppear()
            assertEquals(PKReportModel.Phase.Ready, model.phase)

            session.logout()
            model.onAppear()

            assertEquals(
                PKReportModel.Phase.Failed(
                    LoadFailure(category = LoadFailure.Category.SESSION, message = "登录后查看 PK 报表"),
                ),
                model.phase,
            )
            assertNull(model.stats)
            assertTrue(model.history.isEmpty())
        } finally {
            server.shutdown()
        }
    }
}
