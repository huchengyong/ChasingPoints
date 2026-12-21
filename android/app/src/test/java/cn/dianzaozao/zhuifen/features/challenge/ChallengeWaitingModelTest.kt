package cn.dianzaozao.zhuifen.features.challenge

import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.session.SessionStore
import java.time.Instant
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 等待对手页状态单测，1:1 对齐 iOS `ChallengeWaitingModelTests.swift`。 */
class ChallengeWaitingModelTest {
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun makeModel(
        customServer: StubHttpServer = server,
        challengeId: Long = 7L,
        sleep: suspend (Long) -> Unit = { _ -> delay(3_600_000L) },
    ): Triple<ChallengeWaitingModel, ActivityStore, SessionStore> {
        val (session, activity) = ChallengeFixtures.makeRestoredSessionAndActivity(customServer)
        val model = ChallengeWaitingModel(
            session = session,
            activity = activity,
            challengeId = challengeId,
            sleep = sleep,
        )
        return Triple(model, activity, session)
    }

    private fun localInstant(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Instant =
        LocalDateTime.of(year, month, day, hour, minute, 0).atZone(AppFormat.currentZoneId).toInstant()

    @Test
    fun loadReadsDetailAndServerTime() = runBlocking(Dispatchers.Default) {
        val nowIso = AppFormat.formatIso8601(localInstant(2026, 8, 25, 12))
        val startIso = AppFormat.formatIso8601(localInstant(2026, 8, 25, 16))
        val endIso = AppFormat.formatIso8601(localInstant(2026, 8, 25, 17))
        server.stub(
            "GET",
            "/api/challenge/detail",
            StubHttpServer.json(
                ChallengeFixtures.detailJson(
                    ChallengeFixtures.challengeJson(
                        id = 7L,
                        status = 1,
                        fromUserId = 1L,
                        fromNickname = "测试用户",
                        toUserId = 29L,
                        toNickname = "球友A",
                        scheduledStartAt = startIso,
                        scheduledEndAt = endIso,
                    ),
                ),
            ),
        )
        server.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = nowIso)))
        val (model, _, _) = makeModel()

        model.load()

        assertEquals(ChallengeWaitingModel.Phase.LOADED, model.phase)
        assertEquals(7L, model.challenge?.id)
        assertEquals(nowIso, model.serverTime)
        assertEquals(29L, model.opponentUserId)
        assertEquals("今天 16:00—17:00", model.scheduleLabel)
    }

    @Test
    fun firstLoadFailureShowsFailureInsteadOfEmpty() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/challenge/detail", StubHttpServer.raw("down", status = 503))
        val (model, _, _) = makeModel()

        model.load()

        assertEquals(ChallengeWaitingModel.Phase.FAILED, model.phase)
        assertNull(model.challenge)
    }

    @Test
    fun metaHintFollowsStatusAndExpiry() = runBlocking(Dispatchers.Default) {
        val now1 = AppFormat.formatIso8601(localInstant(2026, 8, 25, 21))
        val expTomorrow = AppFormat.formatIso8601(localInstant(2026, 8, 26, 5))
        val expiredNow = AppFormat.formatIso8601(localInstant(2026, 8, 26, 6))

        server.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = now1)))
        server.stub(
            "GET",
            "/api/challenge/detail",
            StubHttpServer.json(
                ChallengeFixtures.detailJson(
                    ChallengeFixtures.challengeJson(id = 7L, status = 1, waitingUserId = 1L, expiresAt = expTomorrow),
                ),
            ),
        )
        val (waiting, _, _) = makeModel()
        waiting.load()
        assertFalse(waiting.expiredNow)
        assertEquals("返回或锁屏后仍会等待；暂时不打，可以退出等待", waiting.metaHint)

        val notWaitingServer = StubHttpServer()
        try {
            notWaitingServer.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = now1)))
            notWaitingServer.stub(
                "GET",
                "/api/challenge/detail",
                StubHttpServer.json(
                    ChallengeFixtures.detailJson(
                        ChallengeFixtures.challengeJson(id = 10L, status = 1, expiresAt = expTomorrow),
                    ),
                ),
            )
            val (notWaiting, _, _) = makeModel(customServer = notWaitingServer, challengeId = 10L)
            notWaiting.load()
            assertEquals("明天 05:00 失效", notWaiting.metaHint)
        } finally {
            notWaitingServer.shutdown()
        }

        val expiredServer = StubHttpServer()
        try {
            expiredServer.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = expiredNow)))
            expiredServer.stub(
                "GET",
                "/api/challenge/detail",
                StubHttpServer.json(
                    ChallengeFixtures.detailJson(
                        ChallengeFixtures.challengeJson(id = 8L, status = 1, expiresAt = expTomorrow),
                    ),
                ),
            )
            val (expired, _, _) = makeModel(customServer = expiredServer, challengeId = 8L)
            expired.load()
            assertTrue(expired.expiredNow)
            assertEquals("已失效", expired.metaHint)
        } finally {
            expiredServer.shutdown()
        }

        val pendingServer = StubHttpServer()
        try {
            pendingServer.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = now1)))
            pendingServer.stub(
                "GET",
                "/api/challenge/detail",
                StubHttpServer.json(
                    ChallengeFixtures.detailJson(
                        ChallengeFixtures.challengeJson(id = 9L, status = 0, expiresAt = expTomorrow),
                    ),
                ),
            )
            val (pending, _, _) = makeModel(customServer = pendingServer, challengeId = 9L)
            pending.load()
            assertEquals("明天 05:00 失效", pending.metaHint)
        } finally {
            pendingServer.shutdown()
        }
    }

    @Test
    fun terminalStatusCopies() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson()))
        server.stub(
            "GET",
            "/api/challenge/detail",
            StubHttpServer.json(ChallengeFixtures.detailJson(ChallengeFixtures.challengeJson(id = 7L, status = 5))),
        )
        val (model, _, _) = makeModel()
        model.load()

        assertEquals("本次约球已放弃", model.statusLabel)
    }

    @Test
    fun acceptNeedsCloseOwnPrompt() = runBlocking(Dispatchers.Default) {
        server.stub(
            "POST",
            "/api/challenge/accept",
            StubHttpServer.json(
                ChallengeFixtures.businessFailureJson(
                    message = "接受后会自动关闭已发出的邀请",
                    needConfirmCloseOwn = true,
                ),
            ),
        )
        val (model, _, _) = makeModel()

        model.accept()

        assertEquals(ChallengeWaitingModel.Prompt.CloseOwn, model.prompt)
        assertFalse(model.isActing)
        assertNull(model.navigation)
    }

    @Test
    fun acceptTypeConflictPrompt() = runBlocking(Dispatchers.Default) {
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
        val (model, _, _) = makeModel()

        model.accept()

        assertEquals(
            ChallengeWaitingModel.Prompt.TypeConflict("你们发起的约球类型不同，不能直接匹配"),
            model.prompt,
        )
    }

    @Test
    fun acceptSuccessMarksActivityDirtyAndRefreshes() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = "2026-08-25 12:00:00")))
        server.stub(
            "GET",
            "/api/challenge/detail",
            StubHttpServer.json(ChallengeFixtures.detailJson(ChallengeFixtures.challengeJson(id = 7L, status = 1))),
        )
        server.stub("POST", "/api/challenge/accept", StubHttpServer.json(ChallengeFixtures.acceptResponseJson(challengeId = 7L)))
        val (model, activity, _) = makeModel()
        val dirtyBefore = activity.state.value.dirtySeq

        model.accept()

        assertEquals("已接受，双方进入后正式开局", model.feedback)
        assertEquals(1, model.challenge?.status)
        assertEquals(ChallengeWaitingModel.Phase.LOADED, model.phase)
        assertTrue(activity.state.value.dirtySeq > dirtyBefore)
        assertEquals(1, server.requestCount("/api/challenge/accept"))
    }

    @Test
    fun acceptMatchCreatedNavigatesToMatch() = runBlocking(Dispatchers.Default) {
        server.stub(
            "POST",
            "/api/challenge/accept",
            StubHttpServer.json(ChallengeFixtures.acceptResponseJson(challengeId = 7L, matchId = 88L)),
        )
        val (model, _, _) = makeModel()

        model.accept()

        assertEquals(ChallengeWaitingModel.Navigation.Match(88L), model.navigation)
    }

    @Test
    fun enterConfirmEarlyUsesScheduleCopy() = runBlocking(Dispatchers.Default) {
        val nowIso = AppFormat.formatIso8601(localInstant(2026, 8, 25, 12))
        val startIso = AppFormat.formatIso8601(localInstant(2026, 8, 25, 16))
        val endIso = AppFormat.formatIso8601(localInstant(2026, 8, 25, 17))
        server.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = nowIso)))
        server.stub(
            "GET",
            "/api/challenge/detail",
            StubHttpServer.json(
                ChallengeFixtures.detailJson(
                    ChallengeFixtures.challengeJson(
                        id = 7L,
                        status = 1,
                        scheduledStartAt = startIso,
                        scheduledEndAt = endIso,
                    ),
                ),
            ),
        )
        server.stub(
            "POST",
            "/api/challenge/enter",
            StubHttpServer.json(
                ChallengeFixtures.businessFailureJson(
                    message = "尚未到预约开始时间，确认提前进入？",
                    action = "confirm_early",
                ),
            ),
        )
        val (model, _, _) = makeModel()
        model.load()

        model.enter()

        assertEquals(ChallengeWaitingModel.Prompt.ConfirmEarly(schedule = "今天 16:00—17:00"), model.prompt)
        assertNull(model.navigation)
    }

    @Test
    fun enterWaitingFeedsBackAndMarksDirty() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = "2026-08-25 12:00:00")))
        server.stub(
            "GET",
            "/api/challenge/detail",
            StubHttpServer.json(
                ChallengeFixtures.detailJson(ChallengeFixtures.challengeJson(id = 7L, status = 1, waitingUserId = 1L)),
            ),
        )
        server.stub("POST", "/api/challenge/enter", StubHttpServer.json(ChallengeFixtures.enterResponseJson(action = "waiting")))
        val (model, activity, _) = makeModel()
        model.load()
        val dirtyBefore = activity.state.value.dirtySeq

        model.enter()

        assertEquals("已进入等待", model.feedback)
        assertTrue(activity.state.value.dirtySeq > dirtyBefore)
        assertNull(model.navigation)
    }

    @Test
    fun enterAfterOpponentLeftWaitingUsesOpponentLeftCopy() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = "2026-08-25 12:00:00")))
        server.stub(
            "GET",
            "/api/challenge/detail",
            StubHttpServer.json(
                ChallengeFixtures.detailJson(ChallengeFixtures.challengeJson(id = 7L, status = 1, waitingUserId = 18L)),
            ),
        )
        server.stub("POST", "/api/challenge/enter", StubHttpServer.json(ChallengeFixtures.enterResponseJson(action = "waiting")))
        val (model, _, _) = makeModel()
        model.load()

        model.enter(confirmEarly = true)

        assertEquals("对方刚退出等待，你已成为等待方", model.feedback)
    }

    @Test
    fun enterMatchCreatedNavigatesToMatch() = runBlocking(Dispatchers.Default) {
        server.stub(
            "POST",
            "/api/challenge/enter",
            StubHttpServer.json(ChallengeFixtures.enterResponseJson(action = "match_created", matchId = 66L)),
        )
        val (model, _, _) = makeModel()

        model.enter(confirmEarly = true)

        assertEquals(ChallengeWaitingModel.Navigation.Match(66L), model.navigation)
    }

    @Test
    fun enterSelfOngoingOffersCurrentMatch() = runBlocking(Dispatchers.Default) {
        server.stub(
            "POST",
            "/api/challenge/enter",
            StubHttpServer.json(
                ChallengeFixtures.enterResponseJson(
                    action = "self_ongoing",
                    matchId = 55L,
                    message = "你还有未结束的对局",
                ),
            ),
        )
        val (model, _, _) = makeModel()

        model.enter()

        assertEquals(
            ChallengeWaitingModel.Prompt.OngoingMatch(message = "你还有未结束的对局", matchId = 55L),
            model.prompt,
        )
        assertNull(model.navigation)
    }

    @Test
    fun leaveAndCancelFeedBackThenReload() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson()))
        server.stub(
            "GET",
            "/api/challenge/detail",
            StubHttpServer.json(ChallengeFixtures.detailJson(ChallengeFixtures.challengeJson(id = 7L, status = 1))),
        )
        server.stub("POST", "/api/challenge/leave", StubHttpServer.json(ChallengeFixtures.actionResponseJson()))
        server.stub("POST", "/api/challenge/cancel", StubHttpServer.json(ChallengeFixtures.actionResponseJson()))
        val (model, _, _) = makeModel()

        model.leave()
        assertEquals("已退出等待，约球保留", model.feedback)

        model.cancel()
        assertEquals("约球已取消", model.feedback)
    }

    @Test
    fun pollingLoadsOnceThenStopsWhenSleepCancels() = runBlocking(Dispatchers.Default) {
        server.stub(
            "GET",
            "/api/challenge/detail",
            StubHttpServer.json(ChallengeFixtures.detailJson(ChallengeFixtures.challengeJson(id = 7L, status = 1))),
        )
        val (model, _, _) = makeModel(sleep = { _ -> throw CancellationException("stop") })

        model.start()

        assertEquals(ChallengeWaitingModel.Phase.LOADED, model.phase)
        assertEquals(1, server.requestCount("/api/challenge/detail"))
    }

    @Test
    fun stoppedPageDiscardsActionResults() = runBlocking(Dispatchers.Default) {
        server.stub(
            "POST",
            "/api/challenge/accept",
            StubHttpServer.json(ChallengeFixtures.acceptResponseJson(challengeId = 7L, matchId = 88L)),
        )
        val (model, activity, _) = makeModel()
        val dirtyBefore = activity.state.value.dirtySeq
        model.stop()

        model.accept()

        assertNull(model.navigation)
        assertNull(model.feedback)
        assertEquals(dirtyBefore, activity.state.value.dirtySeq)
    }

    @Test
    fun signedOutLoadDoesNotApplyDetail() = runBlocking(Dispatchers.Default) {
        server.stub(
            "GET",
            "/api/challenge/detail",
            StubHttpServer.json(ChallengeFixtures.detailJson(ChallengeFixtures.challengeJson(id = 7L, status = 1))),
        )
        val (model, _, session) = makeModel()
        session.logout()

        model.load()

        assertEquals(ChallengeWaitingModel.Phase.FAILED, model.phase)
        assertNull(model.challenge)
    }

    @Test
    fun preloadedModelSkipsPollingAndNetworkRequests() = runBlocking(Dispatchers.Default) {
        val (session, activity) = ChallengeFixtures.makeRestoredSessionAndActivity(server)
        val challenge = ChallengeFixtures.decodeChallenge(ChallengeFixtures.challengeJson(id = 7L, status = 1, waitingUserId = 1L))
        val model = ChallengeWaitingModel.preloaded(
            session = session,
            activity = activity,
            challengeId = 7L,
            challenge = challenge,
            serverTime = "2026-08-25T12:00:00+08:00",
        )

        model.start()

        assertEquals(0, server.requestCount("/api/challenge/detail"))
        assertEquals(0, server.requestCount("/api/challenge/summary"))
        assertEquals(ChallengeWaitingModel.Phase.LOADED, model.phase)
        assertEquals(7L, model.challenge?.id)
    }
}
