package cn.dianzaozao.zhuifen.core.realtime

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 对齐 iOS `MatchUserRealtimeTests.swift`。 */
class MatchUserRealtimeTest {

    private fun parseUrl(wsUrl: String): HttpUrl =
        wsUrl.replaceFirst("wss://", "https://").replaceFirst("ws://", "http://").toHttpUrl()

    private fun makeMatch(
        session: SessionStore,
        transport: FakeRealtimeTransport,
        clock: TestRealtimeClock,
        ticketIssuer: RealtimeTicketIssuer? = null,
    ): MatchRealtime = MatchRealtime(
        session = session,
        transport = transport,
        wsBaseUrl = "wss://ws.example.test",
        random = { 0.5 },
        sleep = { clock.sleep(it) },
        ticketIssuer = ticketIssuer,
    )

    private fun makeUser(
        session: SessionStore,
        transport: FakeRealtimeTransport,
        clock: TestRealtimeClock,
    ): UserRealtime = UserRealtime(
        session = session,
        transport = transport,
        wsBaseUrl = "wss://ws.example.test",
        random = { 0.5 },
        sleep = { clock.sleep(it) },
    )

    // 对局通道

    @Test
    fun matchChannelConnectsWithTicketAndRequestsSyncOnConnectAndReuse() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val session = server.makeSession(InMemoryCredentialStore())
        val match = makeMatch(session, transport, clock)
        try {
            match.connect(matchId = 42L, ticketIssuer = { "match-ticket-42" })

            val url = parseUrl(transport.urls.first())
            assertEquals("/api/match/ws", url.encodedPath)
            assertEquals("42", url.queryParameter("match_id"))
            assertEquals("match-ticket-42", url.queryParameter("ticket"))
            assertNull("不得把长期 token 放进查询串", url.queryParameter("token"))
            assertEquals(42L, match.matchId)

            val socket = transport.sockets.first()
            awaitCondition { socket.sentTexts.any { it.contains("\"type\":\"sync\"") } }

            match.connect(matchId = 42L, ticketIssuer = { "match-ticket-42" })
            assertEquals("同目标必须复用连接", 1, transport.sockets.size)
            awaitCondition { socket.sentTexts.count { it.contains("\"sync\"") } == 2 }
        } finally {
            match.disconnect()
            server.shutdown()
        }
    }

    @Test
    fun matchChannelGuestSpectateConnectsWithoutTicket() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val session = server.makeSession(InMemoryCredentialStore())
        val match = makeMatch(session, transport, clock)
        try {
            match.connect(matchId = 7L, allowAnonymous = true)

            val url = parseUrl(transport.urls.first())
            assertEquals("7", url.queryParameter("match_id"))
            assertNull("访客观赛不应伪造票据", url.queryParameter("ticket"))
            assertTrue(match.allowAnonymous)
        } finally {
            match.disconnect()
            server.shutdown()
        }
    }

    @Test
    fun matchChannelIssuesTicketThroughSession() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        server.stub("POST", "/api/match/ws-ticket", StubHttpServer.json("""{"success":true,"ticket":"server-ticket"}"""))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        val match = makeMatch(session, transport, clock)
        try {
            match.connect(matchId = 42L)

            val request = server.requests("/api/match/ws-ticket").first()
            assertEquals(42, request.bodyJson.getInt("match_id"))
            assertEquals(AuthFixtures.OLD_ACCESS, request.bearerToken)
            assertEquals("server-ticket", parseUrl(transport.urls.first()).queryParameter("ticket"))
        } finally {
            match.disconnect()
            server.shutdown()
        }
    }

    // 用户通道

    @Test
    fun userChannelIssuesTicketThroughSession() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        server.stub("POST", "/api/user/ws-ticket", StubHttpServer.json("""{"success":true,"ticket":"user-ticket"}"""))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        val user = makeUser(session, transport, clock)
        try {
            user.connect(authGeneration = 1)

            val url = parseUrl(transport.urls.first())
            assertEquals("/api/user/ws", url.encodedPath)
            assertEquals("user-ticket", url.queryParameter("ticket"))
            assertEquals(AuthFixtures.OLD_ACCESS, server.requests("/api/user/ws-ticket").first().bearerToken)
            assertTrue(user.isConnected)
        } finally {
            user.disconnect()
            server.shutdown()
        }
    }

    @Test
    fun userChannelRotatesConnectionWhenAuthGenerationChanges() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        server.stub("POST", "/api/user/ws-ticket", StubHttpServer.json("""{"success":true,"ticket":"user-ticket"}"""))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        val user = makeUser(session, transport, clock)
        try {
            user.connect(authGeneration = 1)
            val firstSocket = transport.sockets.first()

            user.connect(authGeneration = 2)

            assertEquals("切号必须断开旧连接", 1, firstSocket.closeCount)
            assertEquals(2, transport.sockets.size)
            assertEquals(2, user.authGeneration)
        } finally {
            user.disconnect()
            server.shutdown()
        }
    }

    @Test
    fun userChannelRequestsFreshTicketOnReconnect() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val ticketCounter = AtomicInteger(0)
        server.stub("POST", "/api/user/ws-ticket") {
            StubHttpServer.json("""{"success":true,"ticket":"ticket-${ticketCounter.incrementAndGet()}"}""")
        }
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        val user = makeUser(session, transport, clock)
        try {
            user.connect(authGeneration = 1)
            assertEquals("ticket-1", parseUrl(transport.urls.first()).queryParameter("ticket"))

            val firstSocket = transport.sockets.first()
            firstSocket.emitClose()
            awaitCondition { user.reconnectAttempts == 1 && clock.pendingCount == 1 }
            clock.releaseAll()
            awaitCondition { transport.sockets.size == 2 }

            assertEquals("重连必须换新票据", "ticket-2", parseUrl(transport.urls[1]).queryParameter("ticket"))
            assertEquals(2, server.requestCount("/api/user/ws-ticket"))
        } finally {
            user.disconnect()
            server.shutdown()
        }
    }
}
