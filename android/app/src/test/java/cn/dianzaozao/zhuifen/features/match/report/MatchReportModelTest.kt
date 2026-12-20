package cn.dianzaozao.zhuifen.features.match.report

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import cn.dianzaozao.zhuifen.features.match.history.MatchTimeFormatting
import cn.dianzaozao.zhuifen.features.match.rules.MatchRankSettlement
import cn.dianzaozao.zhuifen.features.match.rules.MatchReport
import cn.dianzaozao.zhuifen.features.match.rules.MatchResultPage
import cn.dianzaozao.zhuifen.features.match.rules.MatchRewardState
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 赛果页状态模型单测，1:1 对齐 `iOS/iOSAuthTests/MatchReportModelTests.swift`。
 */
class MatchReportModelTest {
    private suspend fun makeRestoredSession(server: StubHttpServer): SessionStore {
        server.stub(
            "GET",
            "/api/user/info",
            StubHttpServer.json(AuthFixtures.userInfoResponseJson()),
        )
        val session = server.makeSession(
            credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()),
        )
        session.restore()
        return session
    }

    private fun playerDetailJson(
        id: Long = 101L,
        status: Int = 2,
        myScore: Int = 5,
        opponentScore: Int = 2,
        rankSettlementStatus: String? = null,
        rankSettlementDueAt: String? = null,
    ): String = JSONObject().apply {
        put("success", true)
        put(
            "match",
            JSONObject().apply {
                put("id", id)
                put("game_type", 3)
                put("status", status)
                put("viewer_role", "player1")
                put("match_mode", "ranked")
                put("visibility", "public")
                put("my_name", "我")
                put("my_avatar", "")
                put("my_score", myScore)
                put("my_win_rate", 62.5)
                put("my_rank_change", 18)
                put("opponent_name", "对手甲")
                put("opponent_avatar", "")
                put("opponent_score", opponentScore)
                put("opponent_win_rate", 48.0)
                put("opponent_rank_change", -15)
                put("result", 1)
                put("created_at", "2026-08-25T15:30:00+08:00")
                put("duration_seconds", 1800L)
                put("is_player1", true)
                put("player1_id", 1L)
                put("player2_id", 2L)
                put("opponent_id", 2L)
                if (rankSettlementStatus != null) put("rank_settlement_status", rankSettlementStatus)
                if (rankSettlementDueAt != null) put("rank_settlement_due_at", rankSettlementDueAt)
            },
        )
    }.toString()

    private fun refereeDetailJson(id: Long = 201L): String = JSONObject().apply {
        put("success", true)
        put(
            "match",
            JSONObject().apply {
                put("id", id)
                put("game_type", 3)
                put("status", 2)
                put("viewer_role", "referee")
                put("match_mode", "ranked")
                put("visibility", "public")
                put("my_name", "选手甲")
                put("my_avatar", "")
                put("my_score", 4)
                put("opponent_name", "选手乙")
                put("opponent_avatar", "")
                put("opponent_score", 2)
                put("referee_bound", true)
                put("referee_user_id", 3L)
                put("referee_name", "裁判丙")
                put("referee_avatar", "")
                put("referee_duration_seconds", 1500L)
                put("completion_source", "referee")
                put("created_at", "2026-08-25T15:30:00+08:00")
                put("duration_seconds", 1500L)
                put("player1_id", 10L)
                put("player2_id", 20L)
            },
        )
    }.toString()

    private fun rewardSummaryJson(
        status: String = "ready",
        list: JSONArray? = JSONArray(),
        message: String? = null,
    ): String = JSONObject().apply {
        put("success", true)
        put("status", status)
        put("list", list ?: JSONObject.NULL)
        if (message != null) put("message", message)
    }.toString()

    private fun rewardItemJson(): JSONObject = JSONObject().apply {
        put("achievement_id", 11L)
        put("achievement_name", "夜猫子")
        put("description", "深夜完成对局")
        put("icon", "")
        put("reward_title_name", "夜战之星")
    }

    @Test
    fun playerReportLoadsDetailAndRewardOnce() = runTest {
        val server = StubHttpServer()
        try {
            val session = makeRestoredSession(server)
            server.stub("GET", "/api/match/detail", StubHttpServer.json(playerDetailJson()))
            server.stub(
                "GET",
                "/api/match/reward-summary",
                StubHttpServer.json(rewardSummaryJson(list = JSONArray().apply { put(rewardItemJson()) })),
            )
            val model = MatchReportModel(session = session, matchId = 101L)

            model.load()

            val loaded = model.phase as? MatchReportModel.Phase.Loaded
            assertNotNull("战报应加载成功：${model.phase}", loaded)
            assertEquals(101L, loaded!!.report.id)
            assertEquals("101", server.requests("/api/match/detail").first().query["match_id"])
            val ready = model.reward as? MatchRewardState.Ready
            assertNotNull("应展示本场奖励：${model.reward}", ready)
            assertEquals(listOf("夜猫子"), ready!!.items.map { it.achievementName })
            assertEquals(1, server.requestCount("/api/match/reward-summary"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun pendingRankSettlementReachesLoadedReport() = runTest {
        val server = StubHttpServer()
        try {
            val session = makeRestoredSession(server)
            val dueAt = "2026-08-25T16:10:00+08:00"
            server.stub(
                "GET",
                "/api/match/detail",
                StubHttpServer.json(
                    playerDetailJson(
                        rankSettlementStatus = "pending",
                        rankSettlementDueAt = dueAt,
                    ),
                ),
            )
            server.stub("GET", "/api/match/reward-summary", StubHttpServer.json(rewardSummaryJson()))
            val model = MatchReportModel(session = session, matchId = 101L)

            model.load()

            val expectedClock = MatchTimeFormatting.clock(dueAt)
            assertNotNull(expectedClock)
            val loaded = model.phase as MatchReportModel.Phase.Loaded
            assertEquals(MatchRankSettlement.Pending(effectiveClock = expectedClock), loaded.report.rankSettlement)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun refereeReportDoesNotRequestReward() = runTest {
        val server = StubHttpServer()
        try {
            val session = makeRestoredSession(server)
            server.stub("GET", "/api/match/detail", StubHttpServer.json(refereeDetailJson()))
            val model = MatchReportModel(session = session, matchId = 201L)

            model.load()

            val loaded = model.phase as? MatchReportModel.Phase.Loaded
            assertNotNull("执裁战报应加载成功", loaded)
            assertTrue(loaded!!.report.isRefereeView)
            assertEquals(MatchRewardState.Hidden, model.reward)
            assertEquals(0, server.requestCount("/api/match/reward-summary"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun unfinishedMatchDoesNotRequestReward() = runTest {
        val server = StubHttpServer()
        try {
            val session = makeRestoredSession(server)
            server.stub("GET", "/api/match/detail", StubHttpServer.json(playerDetailJson(status = 1)))
            val model = MatchReportModel(session = session, matchId = 101L)

            model.load()

            assertEquals(MatchRewardState.Hidden, model.reward)
            assertEquals(0, server.requestCount("/api/match/reward-summary"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun detailFailureShowsErrorInsteadOfDefaultScore() = runTest {
        val server = StubHttpServer()
        try {
            val session = makeRestoredSession(server)
            server.stub(
                "GET",
                "/api/match/detail",
                StubHttpServer.json("""{"success":false,"message":"对局不存在"}"""),
            )
            val model = MatchReportModel(session = session, matchId = 101L)

            model.load()

            assertTrue("详情失败不得显示为已加载的默认战报：${model.phase}", model.phase is MatchReportModel.Phase.Failed)
            assertEquals(0, server.requestCount("/api/match/reward-summary"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rewardFailureAndNullListHideOnlyRewardSection() = runTest {
        val server = StubHttpServer()
        try {
            val session = makeRestoredSession(server)
            server.stub("GET", "/api/match/detail", StubHttpServer.json(playerDetailJson()))
            server.stub(
                "GET",
                "/api/match/reward-summary",
                StubHttpServer.json("""{"success":false,"message":"奖励查询失败"}"""),
            )
            val model = MatchReportModel(session = session, matchId = 101L)

            model.load()

            assertTrue("奖励失败不应影响战报主体", model.phase is MatchReportModel.Phase.Loaded)
            assertEquals(MatchRewardState.Hidden, model.reward)

            // 兼容后端把空 slice 序列化为 list: null
            server.stub(
                "GET",
                "/api/match/reward-summary",
                StubHttpServer.json(rewardSummaryJson(status = "ready", list = null)),
            )
            model.reload()
            assertTrue(model.phase is MatchReportModel.Phase.Loaded)
            assertEquals(MatchRewardState.Hidden, model.reward)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun pendingRewardRetriesThreeTimesThenStops() = runTest {
        val server = StubHttpServer()
        try {
            val session = makeRestoredSession(server)
            server.stub("GET", "/api/match/detail", StubHttpServer.json(playerDetailJson()))
            server.stub(
                "GET",
                "/api/match/reward-summary",
                StubHttpServer.json(rewardSummaryJson(status = "pending")),
            )
            val model = MatchReportModel(session = session, matchId = 101L, retryDelay = {})

            model.load()

            assertEquals(MatchRewardState.Pending, model.reward)
            assertEquals(MatchResultPage.REWARD_MESSAGE_FALLBACK, model.rewardMessage)
            assertEquals("pending 最多读取三次，不无限轮询", 3, server.requestCount("/api/match/reward-summary"))
            assertFalse(model.rewardShouldRetry)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun lateDetailAfterLogoutIsDiscarded() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = makeRestoredSession(server)
            val gate = CountDownLatch(1)
            server.stub("GET", "/api/match/detail") {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json(playerDetailJson())
            }
            val model = MatchReportModel(session = session, matchId = 101L)

            val job = launch(Dispatchers.Default) { model.load() }
            waitUntil { server.requestCount("/api/match/detail") == 1 }
            session.logout()
            gate.countDown()
            job.join()

            assertEquals("退出后旧账号的战报不得写入", MatchReportModel.Phase.Loading, model.phase)
            assertEquals(0, server.requestCount("/api/match/reward-summary"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun loadWithoutSessionDoesNotRequest() = runTest {
        val server = StubHttpServer()
        try {
            val session = server.makeSession(credentialStore = InMemoryCredentialStore())
            val model = MatchReportModel(session = session, matchId = 101L)

            model.load()

            assertEquals(0, server.requestCount("/api/match/detail"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun preloadedModelSkipsAutoNetworkRequest() = runTest {
        val server = StubHttpServer()
        try {
            val session = makeRestoredSession(server)
            val report = MatchReport(id = 101L, gameType = 3, status = 2, myScore = 5, opponentScore = 3)
            val model = MatchReportModel.preloaded(
                session = session,
                matchId = 101L,
                report = report,
            )

            model.load()

            assertEquals(MatchReportModel.Phase.Loaded(report), model.phase)
            assertEquals(0, server.requestCount("/api/match/detail"))
            assertEquals(0, server.requestCount("/api/match/reward-summary"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun summaryStatsRfc3339EndTimeFormatsInLocalTimeZone() = runTest {
        val server = StubHttpServer()
        try {
            val session = makeRestoredSession(server)
            val detail = JSONObject(playerDetailJson()).apply {
                getJSONObject("match").put(
                    "summary_stats",
                    JSONArray().apply {
                        put(
                            JSONObject().apply {
                                put("label", "结束时间")
                                put("value", "2026-08-25T08:30:00Z")
                            },
                        )
                        put(
                            JSONObject().apply {
                                put("label", "总局数")
                                put("value", "7局")
                            },
                        )
                    },
                )
            }.toString()
            server.stub("GET", "/api/match/detail", StubHttpServer.json(detail))
            server.stub("GET", "/api/match/reward-summary", StubHttpServer.json(rewardSummaryJson()))
            val model = MatchReportModel(session = session, matchId = 101L)

            model.load()

            val loaded = model.phase as MatchReportModel.Phase.Loaded
            val stats = loaded.report.summaryStats.orEmpty()
            assertEquals(2, stats.size)
            assertEquals(
                "2026年08月25日 16:30",
                MatchResultPage.formatSummaryStatValue(stats[0].value, zoneId = ZoneId.of("Asia/Shanghai")),
            )
            assertEquals(
                "2026年08月25日 01:30",
                MatchResultPage.formatSummaryStatValue(stats[0].value, zoneId = ZoneId.of("America/Los_Angeles")),
            )
            assertEquals(
                "7局",
                MatchResultPage.formatSummaryStatValue(stats[1].value, zoneId = ZoneId.of("Asia/Shanghai")),
            )
        } finally {
            server.shutdown()
        }
    }
}
