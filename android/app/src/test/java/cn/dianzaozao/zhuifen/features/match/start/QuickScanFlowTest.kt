package cn.dianzaozao.zhuifen.features.match.start

import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.ScanRematch
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import cn.dianzaozao.zhuifen.features.match.rules.MatchScanOpponent
import cn.dianzaozao.zhuifen.features.match.rules.RefereeJoin
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 逐条对应小程序 `uniapp/tests/quick-scan.test.mjs` 与 `iOS/iOSAuthTests/QuickScanFlowTests.swift`。
 */
class QuickScanFlowTest {
    private fun makeFlow(
        session: SessionStore,
        identityRef: AtomicReference<SessionIdentity?>? = null,
    ): QuickScanFlow {
        val ref = identityRef ?: AtomicReference(session.currentIdentity)
        return QuickScanFlow(
            currentIdentity = { ref.get() },
            api = MatchStartApi(session),
        )
    }

    @Test
    fun guestIsSentToLoginAndCameraIsNeverOpened() = runTest {
        val server = StubHttpServer()
        try {
            val session = server.makeSession(credentialStore = InMemoryCredentialStore())
            val flow = QuickScanFlow()
            val counter = AtomicInteger(0)

            val result = flow.start {
                counter.incrementAndGet()
                ScanOutcome.Scanned(MatchStartFixtures.INVITE_TOKEN)
            }

            assertEquals(QuickScanResult.Login, result)
            assertEquals("访客不应打开相机", 0, counter.get())
            assertNull(flow.takeHandoff(session.currentIdentity))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun opponentCodeOpensConfirmWithoutCredentialLeakInToString() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "POST",
                "/api/match/invite/preview",
                StubHttpServer.json(
                    """{"success":true,"preview":{"opponent_id":9,"opponent_name":"对手乙","opponent_avatar":"a.png"}}""",
                ),
            )
            val flow = makeFlow(session)

            val result = flow.start { ScanOutcome.Scanned(MatchStartFixtures.INVITE_TOKEN) }

            assertEquals(QuickScanResult.Confirm(ScanConfirmMode.START), result)
            val handoff = flow.takeHandoff(session.currentIdentity)
            assertNotNull(handoff)
            assertEquals(ScanConfirmMode.START, handoff!!.mode)
            assertEquals(MatchStartFixtures.INVITE_TOKEN, handoff.inviteToken)
            assertEquals(MatchScanOpponent(id = 9L, nickname = "对手乙", avatar = "a.png"), handoff.opponent)
            assertNull(handoff.preset)
            assertNull(handoff.rematch)
            assertFalse("凭据不能进打印", handoff.toString().contains(MatchStartFixtures.INVITE_TOKEN))
            assertNull("交接只能取一次", flow.takeHandoff(session.currentIdentity))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun refereeCodeOpensConfirmInRefereeMode() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = makeFlow(session)
            val raw = """{"type":"match_referee","match_id":77,"join_token":"referee-secret"}"""

            val result = flow.start { ScanOutcome.Scanned(raw) }
            assertEquals(QuickScanResult.Confirm(ScanConfirmMode.REFEREE), result)
            val handoff = flow.takeHandoff(session.currentIdentity)
            assertNotNull(handoff)
            assertEquals(ScanConfirmMode.REFEREE, handoff!!.mode)
            assertEquals(RefereeJoin(matchId = 77L, joinToken = "referee-secret"), handoff.refereeJoin)
            assertFalse(handoff.toString().contains("referee-secret"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun cancellingStaysSilentAndInvalidCodeExplainsWhy() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = makeFlow(session)

            val cancelled = flow.start { ScanOutcome.Cancelled }
            assertEquals(QuickScanResult.Cancelled, cancelled)
            assertNull(flow.takeHandoff(session.currentIdentity))

            val invalid = flow.start { ScanOutcome.Scanned("not a code") }
            assertEquals(QuickScanResult.Error("无效的二维码"), invalid)
            assertNull(flow.takeHandoff(session.currentIdentity))

            val noMessage = flow.start { ScanOutcome.Failure(ScanFailure.Failed(null)) }
            assertEquals(QuickScanResult.Error(null), noMessage)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun cameraFailureAndUnsupportedCopyMatchesMiniProgram() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = makeFlow(session)

            assertEquals("需要相机权限才能扫码", ScanFailure.PermissionDenied.message)
            assertEquals("当前端暂不支持扫码", ScanFailure.Unsupported.message)
            assertEquals(
                QuickScanResult.Error("需要相机权限才能扫码"),
                flow.start { ScanOutcome.Failure(ScanFailure.PermissionDenied) },
            )
            assertEquals(
                QuickScanResult.Error("当前端暂不支持扫码"),
                flow.start { ScanOutcome.Unsupported },
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun onlyOneScanRunsAtATimeAndFlagIsReleasedAfterwards() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = makeFlow(session)
            val gate = CompletableDeferred<Unit>()
            val counter = AtomicInteger(0)

            val first = async(Dispatchers.Default) {
                flow.start {
                    counter.incrementAndGet()
                    gate.await()
                    ScanOutcome.Cancelled
                }
            }
            waitUntil { counter.get() == 1 }

            val second = flow.start {
                counter.incrementAndGet()
                ScanOutcome.Cancelled
            }
            assertEquals(QuickScanResult.Busy, second)
            assertEquals(1, counter.get())

            gate.complete(Unit)
            assertEquals(QuickScanResult.Cancelled, first.await())

            val third = flow.start {
                counter.incrementAndGet()
                ScanOutcome.Cancelled
            }
            assertEquals(QuickScanResult.Cancelled, third)
            assertEquals(2, counter.get())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun busyFlagIsReleasedWhenScanThrows() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = makeFlow(session)
            val counter = AtomicInteger(0)

            try {
                flow.start {
                    counter.incrementAndGet()
                    throw IOException("camera failed")
                }
                fail("扫码抛出的错误应向上传递")
            } catch (_: IOException) {
                // expected
            }

            val recovered = flow.start {
                counter.incrementAndGet()
                ScanOutcome.Cancelled
            }
            assertEquals(QuickScanResult.Cancelled, recovered)
            assertEquals(2, counter.get())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun resultArrivingAfterAccountChangeIsDropped() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val identityRef = AtomicReference(session.currentIdentity)
            val flow = makeFlow(session, identityRef)
            val gate = CompletableDeferred<Unit>()
            val counter = AtomicInteger(0)

            val run = async(Dispatchers.Default) {
                flow.start {
                    counter.incrementAndGet()
                    gate.await()
                    ScanOutcome.Scanned(MatchStartFixtures.INVITE_TOKEN)
                }
            }
            waitUntil { counter.get() == 1 }

            identityRef.set(SessionIdentity(userId = 1L, generation = 2))
            gate.complete(Unit)

            assertEquals(QuickScanResult.Stale, run.await())
            assertNull(flow.takeHandoff(identityRef.get()))
            assertNull(flow.takeHandoff(session.currentIdentity))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun loggingOutDuringScanAlsoDropsResult() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = QuickScanFlow(session = session)
            val gate = CompletableDeferred<Unit>()
            val counter = AtomicInteger(0)

            val run = async(Dispatchers.Default) {
                flow.start {
                    counter.incrementAndGet()
                    gate.await()
                    ScanOutcome.Scanned("""{"type":"match_referee","match_id":77,"join_token":"referee-secret"}""")
                }
            }
            waitUntil { counter.get() == 1 }

            session.logout()
            gate.complete(Unit)

            assertEquals(QuickScanResult.Stale, run.await())
            assertNull(flow.takeHandoff(session.currentIdentity))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun handoffIsOnlyReleasedToScanningIdentity() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            server.stub(
                "POST",
                "/api/match/invite/preview",
                StubHttpServer.json(
                    """{"success":true,"preview":{"opponent_id":9,"opponent_name":"对手乙","opponent_avatar":""}}""",
                ),
            )
            val flow = makeFlow(session)
            flow.start { ScanOutcome.Scanned(MatchStartFixtures.INVITE_TOKEN) }

            assertNull(flow.takeHandoff(SessionIdentity(userId = 8L, generation = 1)))
            assertNull(flow.takeHandoff(null))
            assertNull("身份不符的取用必须清掉凭据", flow.takeHandoff(session.currentIdentity))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun flowsBoundToDifferentSessionsDoNotShareHandoffs() = runTest {
        val serverA = StubHttpServer()
        val serverB = StubHttpServer()
        try {
            val sessionA = MatchStartFixtures.makeRestoredSession(serverA, userId = 1L)
            val sessionB = MatchStartFixtures.makeRestoredSession(serverB, userId = 2L)
            val flowA = QuickScanFlow(session = sessionA)
            val flowB = QuickScanFlow(session = sessionB)
            val opponent = MatchScanOpponent(id = 9L, nickname = "对手乙", avatar = "")

            assertTrue(
                flowA.handoffResolved(
                    identity = sessionA.currentIdentity,
                    inviteToken = "token.a",
                    opponent = opponent,
                    vitalityGateEnabled = true,
                ),
            )
            assertNull("A 的交接不能从绑定 B 的实例取到", flowB.takeHandoff(sessionB.currentIdentity))
            assertNull(flowB.takeHandoff(sessionA.currentIdentity))
            val takenA = flowA.takeHandoff(sessionA.currentIdentity)
            assertEquals("token.a", takenA?.inviteToken)
            assertEquals(true, takenA?.vitalityGateEnabled)
        } finally {
            serverA.shutdown()
            serverB.shutdown()
        }
    }

    @Test
    fun newScanReplacesUntakenHandoff() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val round = AtomicInteger(0)
            server.stub("POST", "/api/match/invite/preview") {
                val n = round.incrementAndGet()
                StubHttpServer.json(
                    """{"success":true,"preview":{"opponent_id":$n,"opponent_name":"对手$n","opponent_avatar":""}}""",
                )
            }
            val flow = makeFlow(session)

            flow.start { ScanOutcome.Scanned("token.1") }
            flow.start { ScanOutcome.Scanned("token.2") }

            assertEquals("token.2", flow.takeHandoff(session.currentIdentity)?.inviteToken)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rematchOnlyAcceptsOriginalOpponentAndCarriesPreset() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = makeFlow(session)
            val rematch = ScanRematch(opponentId = 9L, gameType = 1, matchMode = "ranked", visibility = "private")
            server.stub(
                "POST",
                "/api/match/invite/preview",
                StubHttpServer.json(
                    """{"success":true,"preview":{"opponent_id":9,"opponent_name":"对手乙","opponent_avatar":""}}""",
                ),
            )

            val confirmed = flow.start(rematch = rematch) { ScanOutcome.Scanned("signed.token") }
            assertEquals(QuickScanResult.Confirm(ScanConfirmMode.START), confirmed)
            val handoff = flow.takeHandoff(session.currentIdentity)
            assertEquals(
                ScanRematchPreset(gameType = 1, matchMode = "ranked", visibility = "public"),
                handoff?.preset,
            )
            assertEquals("确认页重新扫码需要原始请求", rematch, handoff?.rematch)

            server.stub(
                "POST",
                "/api/match/invite/preview",
                StubHttpServer.json(
                    """{"success":true,"preview":{"opponent_id":3,"opponent_name":"路人","opponent_avatar":""}}""",
                ),
            )
            val mismatch = flow.start(rematch = rematch) { ScanOutcome.Scanned("signed.token") }
            assertEquals(QuickScanResult.Mismatch, mismatch)
            assertNull(flow.takeHandoff(session.currentIdentity))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun rematchPresetsDefaultVisibilityFromMatchMode() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = makeFlow(session)
            server.stub(
                "POST",
                "/api/match/invite/preview",
                StubHttpServer.json(
                    """{"success":true,"preview":{"opponent_id":9,"opponent_name":"对手乙","opponent_avatar":""}}""",
                ),
            )

            val practice = ScanRematch(opponentId = 9L, gameType = 3, matchMode = "practice", visibility = null)
            flow.start(rematch = practice) { ScanOutcome.Scanned("signed.token") }
            assertEquals(
                ScanRematchPreset(gameType = 3, matchMode = "practice", visibility = "private"),
                flow.takeHandoff(session.currentIdentity)?.preset,
            )

            val publicPractice = ScanRematch(opponentId = 9L, gameType = 4, matchMode = "practice", visibility = "public")
            flow.start(rematch = publicPractice) { ScanOutcome.Scanned("signed.token") }
            assertEquals(
                ScanRematchPreset(gameType = 4, matchMode = "practice", visibility = "public"),
                flow.takeHandoff(session.currentIdentity)?.preset,
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun refereeCodeDuringRematchIsStillRefereeCode() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = makeFlow(session)
            val rematch = ScanRematch(opponentId = 9L, gameType = 3, matchMode = "practice", visibility = null)
            val raw = """{"type":"match_referee","match_id":77,"join_token":"referee-secret"}"""

            val result = flow.start(rematch = rematch) { ScanOutcome.Scanned(raw) }
            assertEquals(QuickScanResult.Confirm(ScanConfirmMode.REFEREE), result)
            assertNull(flow.takeHandoff(session.currentIdentity)?.preset)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun matchLinkOpensSpectateDetailInsteadOfConfirm() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = makeFlow(session)

            val result = flow.start { ScanOutcome.Scanned("https://www.zhuifen.cn/go/?m=123") }
            assertEquals(QuickScanResult.Spectate(123L), result)
            assertNull(flow.takeHandoff(session.currentIdentity))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun resolvedInviteLinkHandsCredentialOverOnceAndRejectsInvalidInput() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = makeFlow(session)
            val opponent = MatchScanOpponent(id = 9L, nickname = "对手乙", avatar = "a.png")

            assertTrue(
                flow.handoffResolved(
                    identity = session.currentIdentity,
                    inviteToken = "link.token",
                    opponent = opponent,
                ),
            )
            val handoff = flow.consumeHandoff(session.currentIdentity)
            assertEquals(ScanConfirmMode.START, handoff?.mode)
            assertEquals("link.token", handoff?.inviteToken)
            assertEquals(opponent, handoff?.opponent)
            assertNull(flow.consumeHandoff(session.currentIdentity))

            assertFalse(
                flow.handoffResolved(
                    identity = SessionIdentity(userId = 8L, generation = 1),
                    inviteToken = "link.token",
                    opponent = opponent,
                ),
            )
            assertFalse(
                flow.handoffResolved(
                    identity = session.currentIdentity,
                    inviteToken = "",
                    opponent = opponent,
                ),
            )
            assertNull(flow.takeHandoff(session.currentIdentity))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun syncIdentityAndClearDropStaleHandoff() = runTest {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            val flow = QuickScanFlow(session = session)
            val identity = session.currentIdentity!!
            val handoff = MatchStartFixtures.startHandoff(identity = identity)

            assertTrue(flow.stageHandoff(handoff))
            assertNotNull(flow.currentHandoff)

            session.logout()
            flow.syncIdentity()
            assertNull(flow.currentHandoff)

            assertFalse(flow.stageHandoff(handoff))
            flow.clear()
            assertNull(flow.currentHandoff)
        } finally {
            server.shutdown()
        }
    }

    private fun stubInvite(server: StubHttpServer) {
        server.stub(
            "POST",
            "/api/match/invite/preview",
            StubHttpServer.json(
                """{"success":true,"preview":{"opponent_id":9,"opponent_name":"对手乙","opponent_avatar":""}}""",
            ),
        )
        server.stub("POST", "/api/match/invite/release", StubHttpServer.json("""{"success":true,"message":""}"""))
    }

    @Test
    fun rescanningTheSameCodeKeepsTheHoldUntilTheLastOwnerLeaves() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            stubInvite(server)
            val flow = makeFlow(session)
            repeat(2) {
                flow.start { ScanOutcome.Scanned("signed.token") }
                assertNotNull(flow.takeHandoff(session.currentIdentity))
            }

            flow.releaseInvite("signed.token")
            delay(100)
            assertEquals("新页面还占用着", 0, server.requestCount("/api/match/invite/release"))

            flow.releaseInvite("signed.token")
            waitUntil { server.requestCount("/api/match/invite/release") == 1 }
            assertEquals(
                "signed.token",
                server.requests("/api/match/invite/release").first().bodyJson.getString("invite_token"),
            )

            flow.releaseInvite("signed.token")
            delay(100)
            assertEquals("没有占用时不重复释放", 1, server.requestCount("/api/match/invite/release"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun mismatchedRematchAndDroppedHandoffReleaseTheHold() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            stubInvite(server)
            val flow = makeFlow(session)

            val rematch = ScanRematch(opponentId = 3L, gameType = 3, matchMode = "practice", visibility = null)
            assertEquals(QuickScanResult.Mismatch, flow.start(rematch = rematch) { ScanOutcome.Scanned("signed.token") })
            waitUntil { server.requestCount("/api/match/invite/release") == 1 }

            flow.start { ScanOutcome.Scanned("signed.token") }
            flow.clear()
            waitUntil { server.requestCount("/api/match/invite/release") == 2 }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun switchedAccountNeverReleasesThePreviousAccountsHold() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = MatchStartFixtures.makeRestoredSession(server)
            stubInvite(server)
            val identity = AtomicReference(session.currentIdentity)
            val flow = makeFlow(session, identity)
            flow.start { ScanOutcome.Scanned("signed.token") }
            assertNotNull(flow.takeHandoff(session.currentIdentity))

            identity.set(SessionIdentity(userId = 999L, generation = 9))
            flow.releaseInvite("signed.token")
            delay(100)
            assertEquals(0, server.requestCount("/api/match/invite/release"))
        } finally {
            server.shutdown()
        }
    }
}
