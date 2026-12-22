package cn.dianzaozao.zhuifen.features.challenge

import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.network.ApiError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 约球接口门面单测，1:1 对齐 iOS `ChallengeAPITests.swift`。 */
class ChallengeApiTest {
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun readsUseExpectedPathsAndQueries() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson()))
        server.stub("GET", "/api/challenge/pending", StubHttpServer.json(ChallengeFixtures.pendingListJson(emptyList())))
        server.stub("GET", "/api/challenge/detail", StubHttpServer.json(ChallengeFixtures.detailJson(null)))
        server.stub("GET", "/api/challenge/history", StubHttpServer.json(ChallengeFixtures.historyListJson(emptyList())))
        val api = ChallengeApi(ChallengeFixtures.makeRestoredSession(server))

        api.summary()
        api.pending()
        api.detail(id = 9L)
        api.history()

        assertEquals("9", server.requests("/api/challenge/detail").first().query["id"])
        assertEquals("20", server.requests("/api/challenge/history").first().query["page_size"])
        assertNull(server.requests("/api/challenge/history").first().query["before_id"])
    }

    @Test
    fun historyPassesBeforeIdCursor() = runBlocking(Dispatchers.Default) {
        server.stub(
            "GET",
            "/api/challenge/history",
            StubHttpServer.json(ChallengeFixtures.historyListJson(emptyList(), nextBeforeId = 12L)),
        )
        val api = ChallengeApi(ChallengeFixtures.makeRestoredSession(server))

        val response = api.history(beforeId = 30L)

        assertEquals("30", server.requests("/api/challenge/history").first().query["before_id"])
        assertEquals(12L, response.nextBeforeId)
    }

    @Test
    fun sendEncodesSnakeCaseBody() = runBlocking(Dispatchers.Default) {
        server.stub(
            "POST",
            "/api/challenge/send",
            StubHttpServer.json(ChallengeFixtures.sendResponseJson(challengeId = 77L)),
        )
        val api = ChallengeApi(ChallengeFixtures.makeRestoredSession(server))

        val response = api.send(
            SendChallengeBody(
                toUserId = 29L,
                gameType = 2,
                matchMode = "practice",
                message = "今晚来一局",
                scheduledStartAt = "2026-10-12T20:00:00+08:00",
                scheduledEndAt = "2026-10-12T22:00:00+08:00",
            ),
        )

        val body = server.requests("/api/challenge/send").first().bodyJson
        assertEquals(29L, body.getLong("to_user_id"))
        assertEquals(2, body.getInt("game_type"))
        assertEquals("practice", body.getString("match_mode"))
        assertEquals("今晚来一局", body.getString("message"))
        assertEquals("2026-10-12T20:00:00+08:00", body.getString("scheduled_start_at"))
        assertEquals("2026-10-12T22:00:00+08:00", body.getString("scheduled_end_at"))
        assertEquals(77L, response.challengeId)
    }

    @Test
    fun acceptAndEnterOnlySendConfirmationWhenRequested() = runBlocking(Dispatchers.Default) {
        server.stub(
            "POST",
            "/api/challenge/accept",
            StubHttpServer.json(ChallengeFixtures.acceptResponseJson(challengeId = 7L, matchId = 88L)),
        )
        server.stub(
            "POST",
            "/api/challenge/enter",
            StubHttpServer.json(ChallengeFixtures.enterResponseJson(action = "waiting")),
        )
        val api = ChallengeApi(ChallengeFixtures.makeRestoredSession(server))

        api.accept(challengeId = 7L)
        api.accept(challengeId = 7L, confirmCloseOwnPending = true)
        api.enter(challengeId = 7L)
        api.enter(challengeId = 7L, confirmEarly = true)

        val accepts = server.requests("/api/challenge/accept")
        assertEquals(2, accepts.size)
        assertFalse(accepts[0].bodyJson.has("confirm_close_own_pending"))
        assertTrue(accepts[1].bodyJson.getBoolean("confirm_close_own_pending"))

        val enters = server.requests("/api/challenge/enter")
        assertEquals(2, enters.size)
        assertFalse(enters[0].bodyJson.has("confirm_early"))
        assertTrue(enters[1].bodyJson.getBoolean("confirm_early"))
    }

    @Test
    fun rejectCancelAbandonLeavePostChallengeId() = runBlocking(Dispatchers.Default) {
        val actions = listOf("reject", "cancel", "abandon", "leave")
        for (action in actions) {
            server.stub("POST", "/api/challenge/$action", StubHttpServer.json(ChallengeFixtures.actionResponseJson()))
        }
        val api = ChallengeApi(ChallengeFixtures.makeRestoredSession(server))

        api.reject(challengeId = 11L)
        api.cancel(challengeId = 11L)
        api.abandon(challengeId = 11L)
        api.leave(challengeId = 11L)

        for (action in actions) {
            assertEquals(11L, server.requests("/api/challenge/$action").first().bodyJson.getLong("challenge_id"))
        }
    }

    @Test
    fun businessFailureSurfacesMessageAndStructuredFields() = runBlocking(Dispatchers.Default) {
        server.stub(
            "POST",
            "/api/challenge/accept",
            StubHttpServer.json(
                ChallengeFixtures.businessFailureJson(
                    message = "你们发起的约球类型不同，不能直接匹配",
                    typeConflict = true,
                ),
            ),
        )
        val api = ChallengeApi(ChallengeFixtures.makeRestoredSession(server))

        try {
            api.accept(challengeId = 7L)
            fail("业务失败应当抛错")
        } catch (error: ApiError) {
            assertEquals("你们发起的约球类型不同，不能直接匹配", error.message)
            assertEquals(true, error.decodeBody<ChallengeFailureDetails>()?.typeConflict)
        }
    }

    @Test
    fun businessFailureBodyCarriesPendingChallengeId() = runBlocking(Dispatchers.Default) {
        server.stub(
            "POST",
            "/api/challenge/send",
            StubHttpServer.json(
                ChallengeFixtures.businessFailureJson(
                    message = "你发出的约球还在等待回应，请先处理",
                    pendingChallengeId = 55L,
                ),
            ),
        )
        val api = ChallengeApi(ChallengeFixtures.makeRestoredSession(server))

        try {
            api.send(
                SendChallengeBody(
                    toUserId = 29L,
                    gameType = 3,
                    matchMode = "ranked",
                    message = "",
                    scheduledStartAt = "2026-10-12T20:00:00+08:00",
                    scheduledEndAt = "2026-10-12T22:00:00+08:00",
                ),
            )
            fail("业务失败应当抛错")
        } catch (error: ApiError) {
            val details = error.decodeBody<ChallengeFailureDetails>()
            assertEquals(55L, details?.pendingChallengeId)
        }
    }

    @Test
    fun opponentCandidatesReadsList() = runBlocking(Dispatchers.Default) {
        server.stub(
            "GET",
            "/api/opponent/candidates",
            StubHttpServer.json(
                """{"success":true,"list":[{"user_id":29,"name":"球友A","avatar":"","source":"friend"}]}""",
            ),
        )
        val api = ChallengeApi(ChallengeFixtures.makeRestoredSession(server))

        val candidates = api.opponentCandidates()

        assertEquals(1, candidates.size)
        assertEquals(29L, candidates.first().userId)
        assertEquals("好友", candidates.first().sourceText)
        assertEquals("30", server.requests("/api/opponent/candidates").first().query["limit"])
    }
}
