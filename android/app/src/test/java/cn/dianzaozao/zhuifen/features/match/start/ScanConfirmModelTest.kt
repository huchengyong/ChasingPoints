package cn.dianzaozao.zhuifen.features.match.start

import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.InMemoryGameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.domain.ScanRematch
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import cn.dianzaozao.zhuifen.features.match.rules.MatchScanOpponent
import cn.dianzaozao.zhuifen.features.match.rules.StartMatch
import cn.dianzaozao.zhuifen.features.vitalitychase.VitalityGatePrompt
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 逐条对应小程序 `uniapp/tests/scan-confirm-page.test.mjs` 与 `iOS/iOSAuthTests/ScanConfirmModelTests.swift`。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ScanConfirmModelTest {
    private lateinit var preferences: InMemoryGameTypePreferenceStore

    @Before
    fun setUp() {
        preferences = InMemoryGameTypePreferenceStore()
    }

    private fun makeModel(
        session: SessionStore,
        handoff: ScanHandoff?,
        api: MatchStartApi = MatchStartApi(session),
    ): ScanConfirmModel = ScanConfirmModel(
        session = session,
        handoff = handoff,
        api = api,
        preferences = preferences,
    )

    private fun stubStartJson(
        server: StubHttpServer,
        success: Boolean = true,
        action: String? = "created",
        blockReason: String? = null,
        message: String? = null,
        matchId: Long = 55L,
        ongoingMatch: JSONObject? = null,
        hasReviveCard: Boolean? = null,
        availableReviveCards: Int? = null,
        isMember: Boolean? = null,
    ) {
        val body = JSONObject().apply {
            put("success", success)
            if (action != null) put("action", action) else put("action", JSONObject.NULL)
            if (blockReason != null) put("block_reason", blockReason) else put("block_reason", JSONObject.NULL)
            if (message != null) put("message", message) else put("message", JSONObject.NULL)
            put("match_id", matchId)
            put("match", JSONObject.NULL)
            put("ongoing_match", ongoingMatch ?: JSONObject.NULL)
            if (hasReviveCard != null) put("has_revive_card", hasReviveCard)
            if (availableReviveCards != null) put("available_revive_cards", availableReviveCards)
            if (isMember != null) put("is_member", isMember)
        }.toString()
        server.stub("POST", "/api/match/start", StubHttpServer.json(body))
    }

    @Test
    fun pickingGameTypeAndStartingCreatesMatchAndNavigates() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val handoff = MatchStartFixtures.startHandoff(identity = session.currentIdentity!!)
            stubStartJson(server, matchId = 55L)
            val model = makeModel(session, handoff)

            assertEquals(ScanConfirmModel.Stage.READY, model.stage)
            assertEquals("确认对局", model.navigationTitle)
            assertEquals("无默认球种时不能直接开始", 0, model.gameType)
            model.start()
            assertEquals("球种未选不应发请求", 0, server.requestCount("/api/match/start"))

            model.selectGameType(3)
            model.start()

            val body = server.requests("/api/match/start").first().bodyJson
            assertEquals(3, body.getInt("game_type"))
            assertEquals("practice", body.getString("match_mode"))
            assertEquals("private", body.getString("visibility"))
            assertEquals(MatchStartFixtures.INVITE_TOKEN, body.getString("invite_token"))
            assertEquals("free", body.getString("match_format"))
            assertEquals(0, body.getInt("target_wins"))
            assertEquals(55L, model.liveMatchId)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun savedDefaultGameTypeIsPreselectedAndMarked() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            preferences.save(userId = session.currentIdentity!!.userId, gameType = 2)
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))

            assertEquals(2, model.gameType)
            assertEquals(2, model.defaultGameType)
            assertFalse("默认球种本身不需要「设为默认」入口", model.canSetDefault)
            assertEquals(ScanConfirmModel.Stage.READY, model.stage)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun differentChoiceCanBeSavedAsNewDefault() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val userId = session.currentIdentity!!.userId
            preferences.save(userId = userId, gameType = 2)
            stubStartJson(server)
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))

            model.selectGameType(1)
            assertTrue(model.canSetDefault)
            model.toggleSetAsDefault()
            model.start()

            assertEquals(1, preferences.read(userId))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun withoutCheckboxDefaultStaysUntouched() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val userId = session.currentIdentity!!.userId
            preferences.save(userId = userId, gameType = 2)
            stubStartJson(server)
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))

            model.selectGameType(1)
            model.start()

            assertEquals(2, preferences.read(userId))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun matchTypeChoiceMapsToModeAndVisibilityPairs() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            preferences.save(userId = session.currentIdentity!!.userId, gameType = 3)
            stubStartJson(server)
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))

            assertEquals(3, StartMatch.modeOptions.size)
            assertEquals("练习赛 + 私密是默认", 0, model.modeIndex)

            model.selectMode(2)
            model.start()

            val body = server.requests("/api/match/start").first().bodyJson
            assertEquals("ranked", body.getString("match_mode"))
            assertEquals("public", body.getString("visibility"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rematchPresetPreselectsGameTypeModeAndVisibility() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            stubStartJson(server)
            val rematch = ScanRematch(opponentId = 9L, gameType = 1, matchMode = "practice", visibility = "public")
            val handoff = MatchStartFixtures.startHandoff(
                identity = session.currentIdentity!!,
                preset = ScanRematchPreset(gameType = 1, matchMode = "practice", visibility = "public"),
                rematch = rematch,
            )
            val model = makeModel(session, handoff)

            assertEquals(1, model.gameType)
            assertEquals(1, model.modeIndex)

            model.start()

            val body = server.requests("/api/match/start").first().bodyJson
            assertEquals(1, body.getInt("game_type"))
            assertEquals("practice", body.getString("match_mode"))
            assertEquals("public", body.getString("visibility"))
            assertEquals(rematch, model.rematch)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rejectedInviteShowsReasonCreatesNothingAndKeepsRematchRequest() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val rematch = ScanRematch(opponentId = 9L, gameType = 3, matchMode = "practice", visibility = null)
            stubStartJson(
                server,
                success = false,
                action = null,
                message = "匹配二维码已失效，请让对方刷新二维码",
            )
            val model = makeModel(
                session,
                MatchStartFixtures.startHandoff(
                    identity = session.currentIdentity!!,
                    preset = ScanRematchPreset(gameType = 3, matchMode = "practice", visibility = "private"),
                    rematch = rematch,
                ),
            )

            model.start()

            assertEquals("匹配二维码已失效，请让对方刷新二维码", model.errorMessage)
            assertEquals(ScanConfirmModel.Stage.READY, model.stage)
            assertNull(model.liveMatchId)
            assertEquals("重新扫码需要保留原始请求", rematch, model.rematch)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun networkFailureWhileStartingIsReportedInlineAndRecoversButton() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            preferences.save(userId = session.currentIdentity!!.userId, gameType = 3)
            server.stub("POST", "/api/match/start", MatchStartFixtures.networkDisconnect())
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))

            model.start()

            assertEquals("匹配失败，请重试", model.errorMessage)
            assertFalse("网络失败后按钮应恢复", model.submitting)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun whileStartRequestIsInFlightOnlyOneRequestIsSent() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            preferences.save(userId = session.currentIdentity!!.userId, gameType = 3)
            val gate = CountDownLatch(1)
            server.stub("POST", "/api/match/start") {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json("""{"success":true,"action":"created","match_id":55}""")
            }
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))

            val job = launch(Dispatchers.Default) { model.start() }
            waitUntil { server.requestCount("/api/match/start") == 1 }
            assertTrue(model.submitting)
            assertEquals("确认对局", model.navigationTitle)

            model.start()
            assertEquals("提交中应互斥", 1, server.requestCount("/api/match/start"))

            gate.countDown()
            job.join()
            assertEquals(55L, model.liveMatchId)
            assertFalse(model.submitting)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun existingUnfinishedMatchPromptsAndEntersThatMatchOnConfirmation() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            preferences.save(userId = session.currentIdentity!!.userId, gameType = 3)
            stubStartJson(
                server,
                success = true,
                action = "blocked",
                blockReason = "self_ongoing",
                message = "你还有未结束的对局，请先处理",
                ongoingMatch = JSONObject().apply {
                    put("id", 31L)
                    put("game_type", 3)
                    put("opponent_name", "老对手")
                    put("opponent_avatar", "")
                },
            )
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))

            model.start()

            val prompt = model.selfOngoingPrompt
            assertNotNull(prompt)
            assertEquals("你还有未结束的对局，请先处理", prompt!!.message)
            assertEquals(31L, prompt.match.matchId)
            assertNull(model.liveMatchId)

            model.confirmSelfOngoing()
            assertEquals(31L, model.liveMatchId)
            assertNull(model.selfOngoingPrompt)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun busyOpponentIsAToastAndPageStays() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            preferences.save(userId = session.currentIdentity!!.userId, gameType = 3)
            stubStartJson(
                server,
                success = true,
                action = "blocked",
                blockReason = "opponent_ongoing",
                message = "对手还有未结束的对局，暂时无法开始新的 PK",
            )
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))

            model.start()

            assertEquals("对手还有未结束的对局，暂时无法开始新的 PK", model.toastMessage)
            assertNull(model.liveMatchId)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun selfVitalityEmptyBlockedPromptsAndCanSwitchToPracticeMode() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            preferences.save(userId = session.currentIdentity!!.userId, gameType = 3)
            stubStartJson(
                server,
                success = false,
                action = "blocked",
                blockReason = "self_vitality_empty",
                message = "今日活力值已耗尽",
                hasReviveCard = true,
                availableReviveCards = 1,
                isMember = true,
            )
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))
            model.selectMode(2)

            model.start()

            val gate = model.selfVitalityPrompt
            assertNotNull(gate)
            assertEquals(VitalityGatePrompt.Kind.SELF_EMPTY, gate!!.kind)
            assertEquals("去用复活卡", gate.confirmText)
            assertEquals("", model.errorMessage)

            model.switchToPracticeMode()
            assertNull(model.selfVitalityPrompt)
            assertEquals("practice", StartMatch.modeOptions[model.modeIndex].matchMode)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun opponentVitalityEmptyBlockedShowsToast() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            preferences.save(userId = session.currentIdentity!!.userId, gameType = 3)
            stubStartJson(
                server,
                success = false,
                action = "blocked",
                blockReason = "opponent_vitality_empty",
                message = "对方今日活力值已耗尽",
            )
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))
            model.selectMode(2)

            model.start()

            assertEquals("对方今日活力值已耗尽", model.toastMessage)
            assertNull(model.selfVitalityPrompt)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun startResultArrivingAfterAccountChangedNeitherNavigatesNorPrompts() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            preferences.save(userId = session.currentIdentity!!.userId, gameType = 3)
            val gate = CountDownLatch(1)
            server.stub("POST", "/api/match/start") {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json(
                    """{"success":true,"action":"blocked","block_reason":"self_ongoing","message":"你还有未结束的对局，请先处理","ongoing_match":{"id":31,"game_type":3}}""",
                )
            }
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))

            val job = launch(Dispatchers.Default) { model.start() }
            waitUntil { server.requestCount("/api/match/start") == 1 }
            session.logout()
            gate.countDown()
            job.join()

            assertNull(model.liveMatchId)
            assertNull(model.selfOngoingPrompt)
            assertTrue(model.errorMessage.isEmpty())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun comingBackAfterAccountChangedDiscardsScan() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))

            session.logout()
            model.handleIdentityChange()

            assertEquals(ScanConfirmModel.Stage.EXPIRED, model.stage)
            assertEquals("登录状态已变更，请重新扫码", model.errorMessage)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun startingWithoutCurrentIdentityExpiresScan() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))
            model.selectGameType(3)

            session.logout()
            model.start()

            assertEquals(ScanConfirmModel.Stage.EXPIRED, model.stage)
            assertEquals("登录状态已变更，请重新扫码", model.errorMessage)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun withoutHandoffDataPageAsksToScanAgain() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val model = makeModel(session, null)

            assertEquals(ScanConfirmModel.Stage.EXPIRED, model.stage)
            assertEquals("扫码信息已失效，请重新扫码", model.errorMessage)
            assertNull(model.rematch)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun takingInitialHandoffTwiceKeepsFormAndConsumesFlowOnlyOnce() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val identity = session.currentIdentity!!
            val flow = QuickScanFlow(session = session)
            val opponent = MatchScanOpponent(id = 9L, nickname = "对手乙", avatar = "")
            assertTrue(
                flow.handoffResolved(
                    identity = identity,
                    inviteToken = MatchStartFixtures.INVITE_TOKEN,
                    opponent = opponent,
                ),
            )
            val model = makeModel(session, null)

            val first = model.takeInitialHandoff(from = flow, identity = identity)
            assertEquals("对手乙", first?.opponent?.nickname)
            model.apply(first)
            assertEquals(ScanConfirmModel.Stage.READY, model.stage)
            assertEquals("对手乙", model.opponent.nickname)

            assertNull("交接只能取一次", model.takeInitialHandoff(from = flow, identity = identity))
            assertEquals(ScanConfirmModel.Stage.READY, model.stage)
            assertEquals("对手乙", model.opponent.nickname)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rescanHandoffReplacesOpponent() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val identity = session.currentIdentity!!
            val flow = QuickScanFlow(session = session)
            val model = makeModel(session, null)

            flow.handoffResolved(
                identity = identity,
                inviteToken = MatchStartFixtures.INVITE_TOKEN,
                opponent = MatchScanOpponent(id = 9L, nickname = "对手乙", avatar = ""),
            )
            model.apply(model.takeInitialHandoff(from = flow, identity = identity))

            flow.handoffResolved(
                identity = identity,
                inviteToken = MatchStartFixtures.INVITE_TOKEN,
                opponent = MatchScanOpponent(id = 10L, nickname = "对手丙", avatar = ""),
            )
            model.apply(flow.takeHandoff(identity))

            assertEquals(ScanConfirmModel.Stage.READY, model.stage)
            assertEquals("对手丙", model.opponent.nickname)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun refereeModePreviewsFirstAndJoinsOnlyAfterConfirmation() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "POST",
                "/api/match/referee/preview",
                StubHttpServer.json(
                    JSONObject().apply {
                        put("success", true)
                        put("preview", MatchStartFixtures.refereePreviewJson())
                    }.toString(),
                ),
            )
            server.stub(
                "POST",
                "/api/match/referee/join",
                StubHttpServer.json(
                    """{"success":true,"match_id":77,"match":{"game_type":3,"opponent_name":"乙","opponent_avatar":""}}""",
                ),
            )
            val model = makeModel(session, MatchStartFixtures.refereeHandoff(identity = session.currentIdentity!!))

            model.loadIfNeeded()

            assertEquals(ScanConfirmModel.Stage.READY, model.stage)
            assertEquals("确认执裁", model.navigationTitle)
            assertEquals(MatchStartFixtures.refereePreview, model.refereePreview)
            assertEquals("排位赛", model.refereeModeText)
            assertEquals("预览阶段不能加入裁判", 0, server.requestCount("/api/match/referee/join"))

            model.join()

            assertEquals(77L, model.liveMatchId)
            val joinReq = server.requests("/api/match/referee/join").first()
            assertEquals(77L, joinReq.bodyJson.getLong("match_id"))
            assertEquals(MatchStartFixtures.REFEREE_JOIN_TOKEN, joinReq.bodyJson.getString("join_token"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun expiredRefereeCodeIsExplainedAndPreviewNetworkFailureUsesDefaultCopy() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "POST",
                "/api/match/referee/preview",
                StubHttpServer.json("""{"success":false,"message":"裁判码已失效，请重新扫码"}"""),
            )
            val model = makeModel(session, MatchStartFixtures.refereeHandoff(identity = session.currentIdentity!!))

            model.loadIfNeeded()

            assertEquals(ScanConfirmModel.Stage.ERROR, model.stage)
            assertEquals("裁判码已失效，请重新扫码", model.errorMessage)
            assertNull(model.refereePreview)

            server.stub("POST", "/api/match/referee/preview", MatchStartFixtures.networkDisconnect())
            val networkModel = makeModel(session, MatchStartFixtures.refereeHandoff(identity = session.currentIdentity!!))
            networkModel.loadIfNeeded()
            assertEquals(ScanConfirmModel.Stage.ERROR, networkModel.stage)
            assertEquals("裁判码已失效，请重新扫码", networkModel.errorMessage)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun refereeJoinFailureAndNetworkFailureSwitchToErrorState() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "POST",
                "/api/match/referee/preview",
                StubHttpServer.json(
                    JSONObject().apply {
                        put("success", true)
                        put("preview", MatchStartFixtures.refereePreviewJson())
                    }.toString(),
                ),
            )
            server.stub(
                "POST",
                "/api/match/referee/join",
                StubHttpServer.json("""{"success":false,"message":"该对局已有裁判"}"""),
            )
            val model = makeModel(session, MatchStartFixtures.refereeHandoff(identity = session.currentIdentity!!))
            model.loadIfNeeded()

            model.join()

            assertEquals(ScanConfirmModel.Stage.ERROR, model.stage)
            assertEquals("该对局已有裁判", model.errorMessage)
            assertNull(model.liveMatchId)

            server.stub("POST", "/api/match/referee/join", MatchStartFixtures.networkDisconnect())
            val networkModel = makeModel(session, MatchStartFixtures.refereeHandoff(identity = session.currentIdentity!!))
            networkModel.loadIfNeeded()
            networkModel.join()
            assertEquals(ScanConfirmModel.Stage.ERROR, networkModel.stage)
            assertEquals("加入裁判失败，请重新扫码", networkModel.errorMessage)
            assertNull(networkModel.liveMatchId)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rankedVitalityHintShowsOnlyForRankedWhenGateEnabled() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val handoff = MatchStartFixtures.startHandoff(
                identity = session.currentIdentity!!,
                vitalityGateEnabled = true,
            )
            val model = makeModel(session, handoff)

            assertEquals("", model.rankedVitalityHint)
            model.selectMode(2)
            assertEquals("排位负场扣 1 点活力（定级赛前 10 场不扣），练习赛不限", model.rankedVitalityHint)
            model.selectMode(0)
            assertEquals("", model.rankedVitalityHint)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun preloadedFactoriesSkipHandoffAndNetworkRequests() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = QuickScanFlow(session = session)
            flow.handoffResolved(
                identity = session.currentIdentity,
                inviteToken = MatchStartFixtures.INVITE_TOKEN,
                opponent = MatchScanOpponent(id = 9L, nickname = "对手乙", avatar = ""),
            )

            val startModel = ScanConfirmModel.preloadedStart(
                session = session,
                opponent = MatchScanOpponent(id = 10L, nickname = "预填对手", avatar = ""),
                gameType = 3,
                defaultGameType = 3,
            )
            assertNull(startModel.takeInitialHandoff(flow, session.currentIdentity))
            assertNotNull("preloaded 不应消费 QuickScanFlow 的交接", flow.currentHandoff)
            assertEquals(ScanConfirmModel.Stage.READY, startModel.stage)

            val refereeModel = ScanConfirmModel.preloadedReferee(
                session = session,
                preview = MatchStartFixtures.refereePreview,
            )
            refereeModel.loadIfNeeded()
            assertEquals(ScanConfirmModel.Stage.READY, refereeModel.stage)
            assertEquals(0, server.requestCount("/api/match/referee/preview"))

            val expiredModel = ScanConfirmModel.preloadedExpired(session = session, message = "自定义失效")
            assertEquals(ScanConfirmModel.Stage.EXPIRED, expiredModel.stage)
            assertEquals("自定义失效", expiredModel.errorMessage)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun inviteHoldRenewsWhileVisibleAndSurvivesOutages() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val path = "/api/match/invite/preview"
            server.stub("POST", path, StubHttpServer.raw("service down", 503))
            val released = mutableListOf<String>()
            val model = ScanConfirmModel(
                session = session,
                handoff = MatchStartFixtures.startHandoff(identity = session.currentIdentity!!),
                api = MatchStartApi(session),
                preferences = preferences,
                nowMs = { currentTime },
            )
            model.onReleaseInvite = { released += it }
            val hold = launch { model.keepInviteHold() }

            advanceTimeBy(19_000)
            assertEquals("间隔内不续期", 0, server.requestCount(path))
            advanceTimeBy(2_000)
            waitUntil { server.requestCount(path) == 1 }
            assertEquals("服务异常不代表失去占用", ScanConfirmModel.Stage.READY, model.stage)

            // 切到后台后停止；回来时已超过间隔，立刻续期。
            hold.cancelAndJoin()
            advanceTimeBy(60_000)
            server.stub(
                "POST",
                path,
                StubHttpServer.json(
                    """{"success":false,"message":"对方正在与其他球友确认对局，请稍后再试","block_reason":"invite_busy"}""",
                ),
            )
            val resumed = launch { model.keepInviteHold() }
            model.state.first { it.stage == ScanConfirmModel.Stage.EXPIRED }
            assertEquals("对方正在与其他球友确认对局，请稍后再试", model.errorMessage)
            assertEquals(listOf(MatchStartFixtures.INVITE_TOKEN), released)

            advanceTimeBy(60_000)
            assertEquals("失效后不再续期", 2, server.requestCount(path))
            resumed.cancelAndJoin()
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun leavingReleasesTheInviteOnce() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val model = makeModel(session, MatchStartFixtures.startHandoff(identity = session.currentIdentity!!))
            val released = mutableListOf<String>()
            model.onReleaseInvite = { released += it }

            model.leaveInvite()
            model.leaveInvite()

            assertEquals(listOf(MatchStartFixtures.INVITE_TOKEN), released)
        } finally {
            server.shutdown()
        }
    }
}
