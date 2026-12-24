package cn.dianzaozao.zhuifen.features.linkentry

import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.EntryLink
import cn.dianzaozao.zhuifen.features.match.rules.EntryLinkResult
import cn.dianzaozao.zhuifen.features.match.rules.MatchInvitePreviewInfo
import cn.dianzaozao.zhuifen.features.match.rules.MatchInviteResolveResponse
import cn.dianzaozao.zhuifen.features.match.rules.MatchScanOpponent
import cn.dianzaozao.zhuifen.features.match.start.QuickScanFlow
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 邀请链接承接流程、路由分流、有效期计算与 API 契约测试，
 * 1:1 复刻小程序 `link-entry-flow.test.mjs` 与 iOS `LinkEntryFlowTests.swift`。
 */
class LinkEntryFlowTest {
    private val code = "Ab3dEf6hIj9k"

    @Test
    fun guestSeesInviterFirstAndExchangesOnlyAfterLoggingIn() = runBlocking {
        val session = LinkSession(loggedIn = false)
        val (flow, calls) = makeFlow(session = session)

        val first = flow.begin(code)
        assertTrue("访客应先看到邀请人，实际 $first", first is LinkEntryAction.AwaitLogin)
        val awaitLogin = first as LinkEntryAction.AwaitLogin
        assertEquals(LinkEntryInviter(name = "邀请人", avatar = "a.png"), awaitLogin.inviter)
        assertEquals("2030-01-01T00:00:00Z", awaitLogin.expiresAt)
        assertEquals(0, calls.exchange)
        assertEquals(1, calls.preview)

        // 放弃登录直接返回：仍然留在预览态，不兑换。
        val ignoredWhileGuest = flow.resume()
        assertEquals(LinkEntryAction.Ignore, ignoredWhileGuest)
        assertEquals(0, calls.exchange)

        session.loggedIn = true
        val afterLogin = flow.resume()
        assertEquals(LinkEntryAction.Confirm, afterLogin)
        assertEquals(1, calls.exchange)
        assertEquals("signed.token", calls.handoffs.first().token)
        assertEquals(
            MatchScanOpponent(id = 9L, nickname = "邀请人", avatar = "a.png"),
            calls.handoffs.first().opponent,
        )
    }

    @Test
    fun alreadyLoggedInVisitorExchangesImmediatelyWithoutPreviewing() = runBlocking {
        val (flow, calls) = makeFlow(session = LinkSession(loggedIn = true))

        val action = flow.begin(code)
        assertEquals(LinkEntryAction.Confirm, action)
        assertEquals(0, calls.preview)
        assertEquals(1, calls.exchange)
    }

    @Test
    fun codeExpiresWhileGuestIsLoggingIn() = runBlocking {
        val session = LinkSession(loggedIn = false)
        val (flow, calls) = makeFlow(
            session = session,
            exchange = {
                MatchInviteResolveResponse(
                    success = false,
                    message = "匹配二维码已失效，请让对方刷新二维码",
                    inviteToken = null,
                    preview = null,
                )
            },
        )

        flow.begin(code)
        session.loggedIn = true
        val action = flow.resume()

        assertEquals(
            LinkEntryAction.Expired(message = "匹配二维码已失效，请让对方刷新二维码"),
            action,
        )
        assertTrue(calls.handoffs.isEmpty())
    }

    @Test
    fun repeatedResumeCallsDoNotExchangeTwice() = runBlocking {
        val (flow, calls) = makeFlow(session = LinkSession(loggedIn = true))

        flow.begin(code)
        val repeated = flow.resume()
        assertEquals(LinkEntryAction.Ignore, repeated)
        assertEquals(1, calls.exchange)
        assertEquals(1, calls.handoffs.size)
    }

    @Test
    fun lateExchangeResponseIsDroppedAfterAccountChanged() = runBlocking(Dispatchers.Default) {
        val session = LinkSession(loggedIn = true)
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val (flow, calls) = makeFlow(
            session = session,
            exchange = {
                started.complete(Unit)
                gate.await()
                MatchInviteResolveResponse(
                    success = true,
                    message = null,
                    inviteToken = "signed.token",
                    preview = MatchInvitePreviewInfo(
                        opponentId = 9L,
                        opponentName = "邀请人",
                        opponentAvatar = "a.png",
                    ),
                )
            },
        )

        val running = async { flow.begin(code) }
        started.await()
        session.userId = 8L
        gate.complete(Unit)

        val result = running.await()
        assertEquals(LinkEntryAction.Ignore, result)
        assertTrue(calls.handoffs.isEmpty())
    }

    @Test
    fun failedPreviewReportsExpiredInvitation() = runBlocking {
        val (flow, calls) = makeFlow(
            session = LinkSession(loggedIn = false),
            preview = {
                LinkEntryPreviewResponse(
                    success = false,
                    message = "匹配二维码已失效，请让对方刷新二维码",
                    preview = null,
                )
            },
        )

        val expired = flow.begin(code)
        assertEquals(
            LinkEntryAction.Expired(message = "匹配二维码已失效，请让对方刷新二维码"),
            expired,
        )
        assertEquals(0, calls.exchange)
    }

    @Test
    fun busyInviteCanBeRetriedInsteadOfExpiring() = runBlocking {
        val message = "对方正在与其他球友确认对局，请稍后再试"
        val (flow, calls) = makeFlow(
            session = LinkSession(loggedIn = true),
            exchange = { calls ->
                if (calls.exchange == 1) {
                    MatchInviteResolveResponse(success = false, message = message, blockReason = "invite_busy")
                } else {
                    MatchInviteResolveResponse(
                        success = true,
                        inviteToken = "signed.token",
                        preview = MatchInvitePreviewInfo(opponentId = 9L, opponentName = "邀请人"),
                    )
                }
            },
        )

        assertEquals(LinkEntryAction.Error(message = message), flow.begin(code))
        assertEquals(LinkEntryAction.Confirm, flow.retry())
    }

    @Test
    fun businessApiErrorReportsExpiredAndCannotRetry() = runBlocking {
        val (flow, calls) = makeFlow(
            session = LinkSession(loggedIn = false),
            preview = {
                throw ApiError(
                    message = "邀请码已过期",
                    statusCode = 200,
                    kind = ApiError.Kind.BUSINESS,
                )
            },
        )

        assertEquals(LinkEntryAction.Expired(message = "邀请码已过期"), flow.begin(code))
        assertEquals(LinkEntryAction.Ignore, flow.retry())
        assertEquals(1, calls.preview)
    }

    @Test
    fun networkFailureNeverHandsOverCredential() = runBlocking {
        val (flow, calls) = makeFlow(
            session = LinkSession(loggedIn = true),
            exchange = { throw IOException("offline") },
        )

        val failed = flow.begin(code)
        assertEquals(LinkEntryAction.Error(message = LinkEntryFlow.UNAVAILABLE_MESSAGE), failed)
        assertTrue(calls.handoffs.isEmpty())
    }

    @Test
    fun networkFailureCanBeRetriedAndThenHandsOverOnce() = runBlocking {
        var failing = true
        val (flow, calls) = makeFlow(
            session = LinkSession(loggedIn = true),
            exchange = {
                if (failing) throw IOException("offline")
                MatchInviteResolveResponse(
                    success = true,
                    message = null,
                    inviteToken = "signed.token",
                    preview = MatchInvitePreviewInfo(
                        opponentId = 9L,
                        opponentName = "邀请人",
                        opponentAvatar = "a.png",
                    ),
                )
            },
        )

        val firstAttempt = flow.begin(code)
        assertEquals(LinkEntryAction.Error(message = LinkEntryFlow.UNAVAILABLE_MESSAGE), firstAttempt)
        failing = false
        val retried = flow.retry()
        assertEquals(LinkEntryAction.Confirm, retried)
        assertEquals(1, calls.handoffs.size)
        val repeatedRetry = flow.retry()
        assertEquals(LinkEntryAction.Ignore, repeatedRetry)
    }

    @Test
    fun guestPreviewNetworkFailureIsErrorNotExpiredCode() = runBlocking {
        var failing = true
        val (flow, _) = makeFlow(
            session = LinkSession(loggedIn = false),
            preview = {
                if (failing) throw IOException("offline")
                LinkEntryPreviewResponse(
                    success = true,
                    message = null,
                    preview = LinkEntryPreviewInfo(
                        inviterName = "邀请人",
                        inviterAvatar = "a.png",
                        expiresAt = "2030-01-01T00:00:00Z",
                    ),
                )
            },
        )

        val guestFailure = flow.begin(code)
        assertEquals(LinkEntryAction.Error(message = LinkEntryFlow.UNAVAILABLE_MESSAGE), guestFailure)
        failing = false
        val retried = flow.retry()
        assertTrue("重试成功后应回到预览态，实际 $retried", retried is LinkEntryAction.AwaitLogin)
    }

    @Test
    fun expiredCodeCannotBeRetried() = runBlocking {
        val (flow, calls) = makeFlow(
            session = LinkSession(loggedIn = false),
            preview = {
                LinkEntryPreviewResponse(
                    success = false,
                    message = "匹配二维码已失效，请让对方刷新二维码",
                    preview = null,
                )
            },
        )

        val expiredAgain = flow.begin(code)
        assertEquals(
            LinkEntryAction.Expired(message = "匹配二维码已失效，请让对方刷新二维码"),
            expiredAgain,
        )
        val retried = flow.retry()
        assertEquals(LinkEntryAction.Ignore, retried)
        assertEquals(1, calls.preview)
    }

    @Test
    fun resolvedInviteIsHandedToQuickScanForTheCurrentAccount() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = restoredSession(server)
            server.stub(
                "POST",
                "/api/match/invite/resolve",
                StubHttpServer.json(
                    JSONObject().apply {
                        put("success", true)
                        put("invite_token", "signed.token")
                        put(
                            "preview",
                            JSONObject().apply {
                                put("opponent_id", 9L)
                                put("opponent_name", "邀请人")
                                put("opponent_avatar", "a.png")
                                put("vitality_gate_enabled", true)
                            },
                        )
                    }.toString(),
                ),
            )
            val quickScan = QuickScanFlow(session = session)
            val flow = LinkEntryFlow(session = session, quickScan = quickScan)

            val confirmed = flow.begin(code)
            assertEquals(LinkEntryAction.Confirm, confirmed)

            val handoff = quickScan.takeHandoff(identity = session.currentIdentity)
            assertNotNull(handoff)
            assertEquals("signed.token", handoff?.inviteToken)
            assertEquals(MatchScanOpponent(id = 9L, nickname = "邀请人", avatar = "a.png"), handoff?.opponent)
            assertEquals(true, handoff?.vitalityGateEnabled)
            assertFalse("凭据不能进打印", handoff.toString().contains("signed.token"))
            assertNull("交接只能取一次", quickScan.takeHandoff(identity = session.currentIdentity))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun handoffRejectedForAnotherAccountIsIgnored() = runBlocking {
        val session = LinkSession(loggedIn = true)
        val (flow, calls) = makeFlow(session = session, handed = false)

        val rejected = flow.begin(code)
        assertEquals(LinkEntryAction.Ignore, rejected)
        assertTrue(calls.handoffs.isEmpty())
    }

    @Test
    fun routingOnlyAcceptsEntryLinks() {
        val invite = "https://www.zhuifen.cn/go/?j=Ab3dEf6hIj9k"
        val match = "https://www.zhuifen.cn/go/?m=42"

        assertEquals(AppRoute.LinkEntry(url = invite), LinkEntryRouting.route(invite))
        assertEquals(AppRoute.LinkEntry(url = match), LinkEntryRouting.route(match))
        assertEquals(AppRoute.LinkEntry(url = EntryLink.BASE), LinkEntryRouting.route(EntryLink.BASE))
        assertNull(LinkEntryRouting.route("https://example.com/go/?j=Ab3dEf6hIj9k"))
        assertNull(LinkEntryRouting.route("not a link"))
    }

    @Test
    fun matchLinkOpensSpectateDetailWhileInviteStillExchanges() {
        assertEquals(
            LinkEntryLanding.PublicMatch(matchId = 42L),
            LinkEntryRouting.landing(EntryLink.parse("https://www.zhuifen.cn/go/?m=42")),
        )
        assertEquals(
            LinkEntryLanding.Invite(code = "Ab3dEf6hIj9k"),
            LinkEntryRouting.landing(EntryLink.parse("https://www.zhuifen.cn/go/?j=Ab3dEf6hIj9k")),
        )
        assertEquals(
            LinkEntryLanding.Home,
            LinkEntryRouting.landing(EntryLink.parse(EntryLink.BASE)),
        )
        assertEquals(
            LinkEntryLanding.Home,
            LinkEntryRouting.landing(EntryLinkResult.Other),
        )
    }

    @Test
    fun remainingTextRoundsUpAndHidesExpiredOrInvalidValues() {
        val now = Instant.ofEpochSecond(1_893_455_730L) // 2029-12-31T23:55:30Z

        assertEquals(
            "5 分钟内有效",
            LinkEntryRules.remainingText(expiresAt = "2030-01-01T00:00:00Z", now = now),
        )
        assertEquals(
            "",
            LinkEntryRules.remainingText(expiresAt = "2020-01-01T00:00:00Z", now = now),
        )
        assertEquals("", LinkEntryRules.remainingText(expiresAt = "", now = now))
        assertEquals("", LinkEntryRules.remainingText(expiresAt = "not-a-date", now = now))
    }

    @Test
    fun linkEntryModelTransitionsPreviewRetryConfirmAndClear() = runBlocking {
        var failing = true
        val session = LinkSession(loggedIn = false)
        val (flow, _) = makeFlow(
            session = session,
            preview = {
                if (failing) throw IOException("offline")
                LinkEntryPreviewResponse(
                    success = true,
                    preview = LinkEntryPreviewInfo(
                        inviterName = "阿豪",
                        inviterAvatar = "https://img.example/a.png",
                        expiresAt = "2030-01-01T00:00:00Z",
                    ),
                )
            },
        )
        val model = LinkEntryModel(flow = flow)

        model.begin(code)
        assertEquals(LinkEntryModel.Stage.ERROR, model.stage)
        assertEquals(LinkEntryFlow.UNAVAILABLE_MESSAGE, model.errorMessage)

        failing = false
        model.retry()
        assertEquals(LinkEntryModel.Stage.PREVIEW, model.stage)
        assertEquals("阿豪", model.inviter.name)

        session.loggedIn = true
        model.resume()
        assertTrue(model.didConfirm)
        model.clearConfirmation()
        assertFalse(model.didConfirm)
    }

    @Test
    fun linkEntryApiPostsTrimmedCodeWithoutAuthForGuestAndRedactsToString() = runBlocking {
        val server = StubHttpServer()
        try {
            val session = server.makeSession(InMemoryCredentialStore(null))
            server.stub(
                "POST",
                "/api/public/match-invite/preview",
                StubHttpServer.json(
                    JSONObject().apply {
                        put("success", true)
                        put(
                            "preview",
                            JSONObject().apply {
                                put("inviter_name", "阿豪")
                                put("inviter_avatar", "https://img.example/a.png")
                                put("expires_at", "2030-01-01T00:00:00Z")
                            },
                        )
                    }.toString(),
                ),
            )
            val api = LinkEntryApi(session = session)
            val response = api.preview("  $code  ")

            assertTrue(response.success)
            assertEquals("阿豪", response.preview?.inviterName)
            val captured = server.requests("/api/public/match-invite/preview").single()
            assertNull(captured.bearerToken)
            assertEquals(code, captured.bodyJson.getString("invite_code"))
            assertFalse(LinkEntryPreviewRequest(inviteCode = code).toString().contains(code))
        } finally {
            server.shutdown()
        }
    }

    private suspend fun restoredSession(server: StubHttpServer): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    private fun makeFlow(
        session: LinkSession,
        preview: suspend (LinkCalls) -> LinkEntryPreviewResponse = {
            LinkEntryPreviewResponse(
                success = true,
                message = null,
                preview = LinkEntryPreviewInfo(
                    inviterName = "邀请人",
                    inviterAvatar = "a.png",
                    expiresAt = "2030-01-01T00:00:00Z",
                ),
            )
        },
        exchange: suspend (LinkCalls) -> MatchInviteResolveResponse = {
            MatchInviteResolveResponse(
                success = true,
                message = null,
                inviteToken = "signed.token",
                preview = MatchInvitePreviewInfo(
                    opponentId = 9L,
                    opponentName = "邀请人",
                    opponentAvatar = "a.png",
                ),
            )
        },
        handed: Boolean = true,
    ): Pair<LinkEntryFlow, LinkCalls> {
        val calls = LinkCalls()
        val flow = LinkEntryFlow(
            currentIdentity = { session.identity },
            previewInvite = {
                calls.preview += 1
                preview(calls)
            },
            resolveInvite = {
                calls.exchange += 1
                exchange(calls)
            },
            handoffResolved = { _, token, opponent, _ ->
                if (handed) {
                    calls.handoffs.add(HandoffRecord(token = token, opponent = opponent))
                }
                handed
            },
        )
        return flow to calls
    }

    private class LinkSession(
        @Volatile var loggedIn: Boolean,
        @Volatile var userId: Long = 7L,
        @Volatile var generation: Int = 1,
    ) {
        val identity: SessionIdentity?
            get() = if (loggedIn) SessionIdentity(userId = userId, generation = generation) else null
    }

    private data class HandoffRecord(
        val token: String,
        val opponent: MatchScanOpponent,
    )

    private class LinkCalls {
        var preview: Int = 0
        var exchange: Int = 0
        val handoffs = mutableListOf<HandoffRecord>()
    }
}
