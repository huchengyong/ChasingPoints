package cn.dianzaozao.zhuifen.features.challenge

import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.ChallengeComposeTarget
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityGatePrompt
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 发起约球模型单测，1:1 对齐 iOS `ChallengeComposeModelTests.swift`。 */
class ChallengeComposeModelTest {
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
        target: ChallengeComposeTarget? = ChallengeComposeTarget(userId = 29L, nickname = "球友A", avatar = ""),
        now: Instant? = null,
    ): Triple<ChallengeComposeModel, ActivityStore, SessionStore> {
        val (session, activity) = ChallengeFixtures.makeRestoredSessionAndActivity(
            server = server,
            bootstrapJson = ChallengeFixtures.bootstrapJson(serverTime = "2026-08-25 15:20:00"),
        )
        val model = ChallengeComposeModel(
            session = session,
            activity = activity,
            target = target,
            now = { now ?: Instant.now() },
        )
        return Triple(model, activity, session)
    }

    private fun localInstant(year: Int, month: Int, day: Int, hour: Int, minute: Int): Instant =
        LocalDateTime.of(year, month, day, hour, minute, 0).atZone(AppFormat.currentZoneId).toInstant()

    @Test
    fun targetPrefillsGameTypeAndMatchMode() = runBlocking(Dispatchers.Default) {
        val target = ChallengeComposeTarget(
            userId = 29L,
            nickname = "球友A",
            avatar = "",
            gameType = 2,
            matchMode = "practice",
        )
        val (model, _, _) = makeModel(target = target)

        assertEquals(2, model.gameType)
        assertEquals("practice", model.matchMode)
        assertEquals("球友A", model.opponentName)
        assertTrue(model.canSubmit)
    }

    @Test
    fun appearLoadsServerTimeAndDefaultSlot() = runBlocking(Dispatchers.Default) {
        val localNow = localInstant(2026, 8, 25, 15, 20)
        val localServerStr = AppFormat.formatIso8601(localNow)
        server.stub("GET", "/api/challenge/summary", StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = localServerStr)))
        val (model, _, _) = makeModel()

        model.onAppear()

        assertEquals(localServerStr, model.serverTime)
        assertEquals("2026-08-25", model.scheduledDate)
        assertEquals(16, model.startHour)
        val start = AppFormat.parseDateTime(model.scheduledStartAt)!!
        val end = AppFormat.parseDateTime(model.scheduledEndAt)!!
        assertEquals(3600L, Duration.between(start, end).seconds)
        assertTrue(model.dayOptions.any { it.value == 0 && it.label == "今天" })
    }

    @Test
    fun appearFallsBackToLocalTimeWhenSummaryFails() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/challenge/summary", StubHttpServer.raw("down", status = 503))
        val now = localInstant(2026, 8, 25, 15, 20)
        val (model, _, _) = makeModel(now = now)

        model.onAppear()

        assertEquals(AppFormat.formatIso8601(now), model.serverTime)
        assertEquals("2026-08-25", model.scheduledDate)
        assertEquals(16, model.startHour)
    }

    @Test
    fun chooseDayKeepsDateAndHoursConsistent() = runBlocking(Dispatchers.Default) {
        val localNow = localInstant(2026, 8, 25, 15, 20)
        server.stub(
            "GET",
            "/api/challenge/summary",
            StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = AppFormat.formatIso8601(localNow))),
        )
        val (model, _, _) = makeModel()
        model.onAppear()

        model.chooseDay(1)

        assertEquals("2026-08-26", model.scheduledDate)
        assertEquals(1, model.activeDayOffset)
        assertEquals(0, model.startHour)
        assertEquals("01:00", model.endDisplayLabel)
    }

    @Test
    fun messageTruncatesAtTwoHundredCharacters() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()

        model.updateMessage("球".repeat(205))

        assertEquals(ChallengeComposeModel.MAX_MESSAGE_LENGTH, model.message.length)
    }

    @Test
    fun replaceOpponentKeepsFormFields() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel(target = null)
        model.selectGameType(2)
        model.selectMatchMode("practice")
        model.updateMessage("保留附言")

        model.replaceOpponent(ChallengeComposeTarget(userId = 31L, nickname = "球友B", avatar = ""))

        assertEquals("球友B", model.opponentName)
        assertEquals(2, model.gameType)
        assertEquals("practice", model.matchMode)
        assertEquals("保留附言", model.message)
    }

    @Test
    fun submitWithoutOpponentFailsValidation() = runBlocking(Dispatchers.Default) {
        server.stub(
            "GET",
            "/api/challenge/summary",
            StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = "2026-08-25 15:20:00")),
        )
        val (model, _, _) = makeModel(target = null)
        model.onAppear()

        val outcome = model.submit()

        assertEquals(ChallengeComposeModel.SubmitOutcome.Failure("请先选择球友"), outcome)
        assertEquals("请先选择球友", model.validationMessage)
        assertTrue(server.requests("/api/challenge/send").isEmpty())
    }

    @Test
    fun submitSuccessSendsSelectionAndMarksActivityDirty() = runBlocking(Dispatchers.Default) {
        val localNow = localInstant(2026, 8, 25, 15, 20)
        server.stub(
            "GET",
            "/api/challenge/summary",
            StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = AppFormat.formatIso8601(localNow))),
        )
        server.stub("POST", "/api/challenge/send", StubHttpServer.json(ChallengeFixtures.sendResponseJson(challengeId = 77L)))
        val (model, activity, _) = makeModel()
        model.onAppear()
        val dirtyBefore = activity.state.value.dirtySeq
        model.updateMessage("今晚来一局")

        val outcome = model.submit()

        assertEquals(ChallengeComposeModel.SubmitOutcome.Success(challengeId = 77L), outcome)
        val body = server.requests("/api/challenge/send").first().bodyJson
        assertEquals(29L, body.getLong("to_user_id"))
        assertEquals(3, body.getInt("game_type"))
        assertEquals("ranked", body.getString("match_mode"))
        assertEquals("今晚来一局", body.getString("message"))
        assertEquals(model.scheduledStartAt, body.getString("scheduled_start_at"))
        assertEquals(model.scheduledEndAt, body.getString("scheduled_end_at"))
        assertFalse(body.has("scheduled_date"))
        assertFalse(body.has("start_hour"))
        assertFalse(body.has("end_hour"))
        assertTrue(activity.state.value.dirtySeq > dirtyBefore)
    }

    @Test
    fun submitPendingConflictReturnsOwnPendingChallengeId() = runBlocking(Dispatchers.Default) {
        server.stub(
            "GET",
            "/api/challenge/summary",
            StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = "2026-08-25 15:20:00")),
        )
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
        val (model, _, _) = makeModel()
        model.onAppear()

        val outcome = model.submit()

        assertEquals(
            ChallengeComposeModel.SubmitOutcome.PendingConflict(
                message = "你发出的约球还在等待回应，请先处理",
                challengeId = 55L,
            ),
            outcome,
        )
    }

    @Test
    fun submitVitalityBlockedSurfacesGatePrompt() = runBlocking(Dispatchers.Default) {
        server.stub(
            "GET",
            "/api/challenge/summary",
            StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = "2026-08-25 15:20:00")),
        )
        server.stub(
            "POST",
            "/api/challenge/send",
            StubHttpServer.json(
                ChallengeFixtures.businessFailureJson(
                    message = "今日活力值已耗尽",
                    blockReason = "self_vitality_empty",
                    hasReviveCard = true,
                    availableReviveCards = 1,
                ),
            ),
        )
        val (model, _, _) = makeModel()
        model.onAppear()

        val outcome = model.submit() as? ChallengeComposeModel.SubmitOutcome.VitalityBlocked
            ?: throw AssertionError("应返回活力值拦截")

        assertEquals(VitalityGatePrompt.Kind.SELF_EMPTY, outcome.prompt.kind)
        assertEquals("去用复活卡", outcome.prompt.confirmText)
    }

    @Test
    fun submitFailureReturnsServerMessage() = runBlocking(Dispatchers.Default) {
        server.stub(
            "GET",
            "/api/challenge/summary",
            StubHttpServer.json(ChallengeFixtures.summaryJson(serverTime = "2026-08-25 15:20:00")),
        )
        server.stub(
            "POST",
            "/api/challenge/send",
            StubHttpServer.json(ChallengeFixtures.businessFailureJson("对方已有未结束的约球，请稍后再试")),
        )
        val (model, _, _) = makeModel()
        model.onAppear()

        val outcome = model.submit()

        assertEquals(ChallengeComposeModel.SubmitOutcome.Failure("对方已有未结束的约球，请稍后再试"), outcome)
    }

    @Test
    fun summaryVitalityGateControlsRankedModeHint() = runBlocking(Dispatchers.Default) {
        server.stub(
            "GET",
            "/api/challenge/summary",
            StubHttpServer.json(
                ChallengeFixtures.summaryJson(
                    serverTime = "2026-08-25 15:20:00",
                    vitalityGateEnabled = true,
                ),
            ),
        )
        val (model, _, _) = makeModel()

        model.onAppear()

        assertTrue(model.vitalityGateEnabled)
        assertTrue(model.matchModeHint.contains("负场扣 1 点活力（定级赛前 10 场不扣）"))
        model.selectMatchMode("practice")
        assertFalse(model.matchModeHint.contains("负场扣 1 点活力"))
    }

    @Test
    fun preloadedModelSkipsAutoLoadWithoutNetworkRequest() = runBlocking(Dispatchers.Default) {
        val (session, activity) = ChallengeFixtures.makeRestoredSessionAndActivity(server)
        val model = ChallengeComposeModel.preloaded(
            session = session,
            activity = activity,
            target = ChallengeComposeTarget(userId = 29L, nickname = "球友A", avatar = ""),
            serverTime = "2026-08-25T15:20:00+08:00",
        )

        model.onAppear()

        assertEquals(0, server.requestCount("/api/challenge/summary"))
        assertTrue(model.scheduledStartAt.isNotEmpty())
        assertTrue(model.canSubmit)
    }
}
