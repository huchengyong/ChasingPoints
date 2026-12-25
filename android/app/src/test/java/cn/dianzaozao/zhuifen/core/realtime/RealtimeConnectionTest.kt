package cn.dianzaozao.zhuifen.core.realtime

import cn.dianzaozao.zhuifen.core.network.ApiError
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 对齐 iOS `RealtimeConnectionTests.swift` 与 `RealtimeMessageTests`。 */
class RealtimeConnectionTest {
    private val target = RealtimeTarget(key = "match:1:false", matchId = 1L)

    private fun makeConnection(
        transport: FakeRealtimeTransport,
        clock: TestRealtimeClock,
    ): TestRealtimeConnection {
        val connection = TestRealtimeConnection(
            transport = transport,
            wsBaseUrl = "wss://ws.example.test",
            random = { 0.5 },
            sleep = { clock.sleep(it) },
        )
        // 自动重连与恢复连接不经过 connect 的显式注入，依赖通道上的默认签发方。
        connection.ticketIssuer = { "ticket" }
        return connection
    }

    private suspend fun connect(
        connection: TestRealtimeConnection,
        ticket: String? = "ticket",
        target: RealtimeTarget = this.target,
    ) {
        connection.connectTarget(
            target = target,
            options = RealtimeConnectOptions(ticketIssuer = { ticket }),
        )
    }

    // 复用与代次

    @Test
    fun sameTargetReusesOpenConnectionWithoutConnectingAgain() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        try {
            connect(connection)
            connect(connection)

            assertEquals(1, transport.urls.size)
            assertEquals(1, transport.sockets.size)
            assertEquals(1, connection.reuseCount)
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun inFlightConnectIsSharedBySameTarget() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val gate = FakeConnectGate()
        transport.gate = { gate.wait() }
        val connection = makeConnection(transport, clock)
        try {
            val issuer: RealtimeTicketIssuer = { "ticket" }
            val first = async {
                connection.connectTarget(target, RealtimeConnectOptions(ticketIssuer = issuer))
            }
            awaitCondition { transport.urls.size == 1 }

            val second = async {
                connection.connectTarget(target, RealtimeConnectOptions(ticketIssuer = issuer))
            }
            repeat(5) { yield() }
            assertEquals("同目标在途连接必须共享", 1, transport.urls.size)

            gate.release()
            first.await()
            second.await()
            assertEquals(1, transport.urls.size)
            assertEquals(1, transport.sockets.size)
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun switchingTargetIgnoresLateMessagesAndCloseFromOldSocket() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        try {
            connect(connection)
            val oldSocket = transport.sockets.first()
            val dispatched = AtomicInteger(0)
            connection.on(WSMessageType.any) { dispatched.incrementAndGet() }

            connect(
                connection,
                target = RealtimeTarget(key = "match:2:false", matchId = 2L),
            )
            assertEquals(1, oldSocket.closeCount)

            oldSocket.emit("""{"type":"score_update"}""")
            oldSocket.emitClose()
            repeat(5) { yield() }

            assertEquals("旧连接的迟到消息必须被忽略", 0, dispatched.get())
            assertEquals(RealtimeConnection.State.OPEN, connection.state)
            assertEquals(0, connection.reconnectAttempts)
            assertEquals(2, transport.sockets.size)
        } finally {
            connection.disconnect()
        }
    }

    // 票据失败

    @Test
    fun ticketSessionInvalidStopsReconnectAndNotifiesOnce() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        val notifications = AtomicInteger(0)
        connection.sessionInvalidHandler = { notifications.incrementAndGet() }
        try {
            try {
                connection.connectTarget(
                    target = target,
                    options = RealtimeConnectOptions(
                        ticketIssuer = {
                            throw ApiError(
                                message = "session invalid",
                                statusCode = 401,
                                kind = ApiError.Kind.UNAUTHORIZED,
                            )
                        },
                    ),
                )
                fail("会话失效必须抛出")
            } catch (_: Throwable) {
                // 预期抛出
            }

            assertTrue(connection.sessionInvalid)
            assertEquals(RealtimeConnection.State.ERROR, connection.state)
            repeat(5) { yield() }
            assertEquals("会话失效后不得安排重连", 0, clock.pendingCount)
            assertEquals(1, notifications.get())
            assertTrue(transport.urls.isEmpty())
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun ticketPermissionDeniedStopsReconnect() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        try {
            try {
                connection.connectTarget(
                    target = target,
                    options = RealtimeConnectOptions(
                        ticketIssuer = {
                            throw ApiError(
                                message = "permission denied",
                                statusCode = 403,
                                kind = ApiError.Kind.SERVER,
                            )
                        },
                    ),
                )
                fail("403 必须抛出")
            } catch (_: Throwable) {
                // 预期抛出
            }

            assertTrue(connection.permissionDenied)
            assertFalse(connection.sessionInvalid)
            assertEquals(RealtimeConnection.State.ERROR, connection.state)
            repeat(5) { yield() }
            assertEquals("权限拒绝后不得安排重连", 0, clock.pendingCount)
            assertTrue(transport.urls.isEmpty())
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun recoverableTicketFailureSchedulesBackoffReconnect() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        val attempts = AtomicInteger(0)
        connection.ticketIssuer = {
            if (attempts.incrementAndGet() == 1) {
                throw IOException("network connection lost")
            }
            "ticket-2"
        }
        try {
            try {
                connection.connectTarget(target)
                fail("首次票据失败必须抛出")
            } catch (_: Throwable) {
                // 预期抛出
            }

            assertFalse(connection.sessionInvalid)
            assertFalse(connection.permissionDenied)
            assertEquals(1, connection.reconnectAttempts)
            awaitCondition { clock.pendingCount == 1 }
            assertEquals(listOf(3_000L), clock.requestedDelays)

            clock.releaseAll()
            awaitCondition { connection.isConnected }
            assertEquals(2, attempts.get())
            assertEquals("连接成功后必须重置退避", 0, connection.reconnectAttempts)
            assertEquals(1, transport.urls.size)
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun reconnectBackoffGrowsAndKeepsRetryingBeyondFiveFailures() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        transport.connectError = IOException("network connection lost")
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        try {
            try {
                connect(connection)
                fail("首次连接必须失败")
            } catch (_: Throwable) {
                // 预期抛出
            }
            awaitCondition { clock.pendingCount == 1 }
            assertEquals(listOf(3_000L), clock.requestedDelays)

            // 连续 5 次重连失败后仍继续重试，不设次数上限。
            for (expectedAttempt in 2..6) {
                clock.releaseAll()
                awaitCondition {
                    connection.reconnectAttempts == expectedAttempt && clock.pendingCount == 1
                }
            }
            assertEquals(
                listOf(3_000L, 6_000L, 12_000L, 24_000L, 48_000L, 60_000L),
                clock.requestedDelays,
            )

            transport.connectError = null
            clock.releaseAll()
            awaitCondition { connection.isConnected }
            assertEquals(0, connection.reconnectAttempts)
        } finally {
            connection.disconnect()
        }
    }

    // 心跳

    @Test
    fun heartbeatSendsPingAtEachInterval() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        try {
            connect(connection)
            awaitCondition { clock.pendingCount == 1 }
            assertEquals(listOf(30_000L), clock.requestedDelays)
            val socket = transport.sockets.first()
            assertTrue(socket.sentTexts.isEmpty())

            clock.releaseAll()
            awaitCondition { socket.sentTexts.any { it.contains("\"type\":\"ping\"") } }

            awaitCondition { clock.pendingCount == 1 }
            clock.releaseAll()
            awaitCondition { socket.sentTexts.count { it.contains("\"ping\"") } == 2 }
        } finally {
            connection.disconnect()
        }
    }

    // 生命周期

    @Test
    fun backgroundOfflineAndInactiveTargetPauseThenResume() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        try {
            connect(connection)

            connection.setForeground(false)
            assertEquals(RealtimeConnection.State.CLOSED, connection.state)
            assertEquals(1, transport.sockets[0].closeCount)
            assertEquals("后台不得重连", 0, connection.reconnectAttempts)

            connection.setForeground(true)
            awaitCondition { transport.sockets.size == 2 }

            connection.setNetworkOnline(false)
            assertEquals(1, transport.sockets[1].closeCount)
            assertEquals("离线不得重连", 0, connection.reconnectAttempts)

            connection.setNetworkOnline(true)
            awaitCondition { transport.sockets.size == 3 }

            connection.setTargetActive(false)
            assertEquals(1, transport.sockets[2].closeCount)
            assertEquals("目标不活跃不得重连", 0, connection.reconnectAttempts)

            connection.setTargetActive(true)
            awaitCondition { transport.sockets.size == 4 }
            assertTrue(connection.isConnected)
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun reconnectedHandlerFiresOnlyWhenTheSameTargetReopens() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        val reconnected = AtomicInteger(0)
        val firedWhileClosed = AtomicInteger(0)
        connection.reconnectedHandler = {
            if (!connection.isConnected) firedWhileClosed.incrementAndGet()
            reconnected.incrementAndGet()
        }
        try {
            connect(connection)
            assertEquals("首次连接不算重连", 0, reconnected.get())

            transport.sockets[0].emitClose()
            awaitCondition { connection.state == RealtimeConnection.State.RECONNECTING && clock.pendingCount > 0 }
            clock.releaseAll()
            awaitCondition { reconnected.get() == 1 }
            assertEquals(2, transport.sockets.size)

            connection.setNetworkOnline(false)
            connection.setNetworkOnline(true)
            awaitCondition { reconnected.get() == 2 }

            connection.disconnect()
            connect(connection)
            assertEquals(4, transport.sockets.size)
            assertEquals("主动断开后重新连接按首次连接处理", 2, reconnected.get())
            assertEquals("必须先连上再补读，否则两者之间的推送仍会漏掉", 0, firedWhileClosed.get())
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun disconnectStopsReconnectAndDispatch() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        try {
            connect(connection)

            val socket = transport.sockets.first()
            val dispatched = AtomicInteger(0)
            connection.on(WSMessageType.any) { dispatched.incrementAndGet() }

            connection.disconnect()
            assertEquals(1, socket.closeCount)
            assertEquals(RealtimeConnection.State.IDLE, connection.state)
            assertNull(connection.target)
            assertTrue(connection.manualDisconnect)

            socket.emit("""{"type":"score_update"}""")
            socket.emitClose()
            repeat(5) { yield() }

            assertEquals(0, dispatched.get())
            assertEquals(1, transport.sockets.size)
            assertEquals(0, connection.reconnectAttempts)
            assertEquals(0, clock.pendingCount)
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun serverSessionInvalidMessageNotifiesOnceAndStopsReconnect() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        val notifications = AtomicInteger(0)
        connection.sessionInvalidHandler = { notifications.incrementAndGet() }
        try {
            connect(connection)
            val socket = transport.sockets.first()
            val text = """{"type":"session_invalid","data":{"reason":"SESSION_INVALID"}}"""
            socket.emit(text)
            socket.emit(text)
            awaitCondition { notifications.get() == 1 }
            repeat(5) { yield() }

            assertEquals("会话失效回调只触发一次", 1, notifications.get())
            assertTrue(connection.sessionInvalid)
            assertEquals(RealtimeConnection.State.CLOSED, connection.state)

            socket.emitClose()
            repeat(5) { yield() }
            assertEquals("会话失效后不得重连", 0, connection.reconnectAttempts)
            assertEquals(1, transport.sockets.size)
        } finally {
            connection.disconnect()
        }
    }

    // 地址与分发

    @Test
    fun ticketIsPercentEncodedInSocketUrl() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        val ticket = "tk+1/2&x=y 中"
        try {
            connect(connection, ticket = ticket)

            val rawUrl = transport.urls.first()
            assertTrue(rawUrl.startsWith("wss://ws.example.test/api/test/ws?"))
            assertFalse("ticket 中的 + 必须百分号编码", rawUrl.contains("tk+1"))
            val parsed = rawUrl.replaceFirst("wss://", "https://").toHttpUrl()
            assertEquals("ws.example.test", parsed.host)
            assertEquals("/api/test/ws", parsed.encodedPath)
            assertEquals(ticket, parsed.queryParameter("ticket"))
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun handlersReceiveEnvelopeAndIgnoreUnparseableMessages() = runBlocking(Dispatchers.Default) {
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val connection = makeConnection(transport, clock)
        try {
            connect(connection)

            val scores = mutableListOf<RealtimeMessage>()
            val all = mutableListOf<RealtimeMessage>()
            val token = connection.on(WSMessageType.scoreUpdate) { synchronized(scores) { scores.add(it) } }
            connection.on(WSMessageType.any) { synchronized(all) { all.add(it) } }

            val socket = transport.sockets.first()
            socket.emit("not-json")
            socket.emit("""{"type":"score_update","data":{"my_score":3}}""")
            awaitCondition { synchronized(scores) { scores.size == 1 } }

            assertEquals(1, synchronized(all) { all.size })
            val firstScore = synchronized(scores) { scores[0] }
            assertEquals(WSMessageType.scoreUpdate, firstScore.type)
            assertEquals(mapOf("my_score" to 3), firstScore.decodePayload<Map<String, Int>>())

            connection.off(token)
            socket.emit("""{"type":"score_update","data":{"my_score":4}}""")
            awaitCondition { synchronized(all) { all.size == 2 } }
            assertEquals(1, synchronized(scores) { scores.size })
        } finally {
            connection.disconnect()
        }
    }

    // RealtimeMessage 测试

    @Test
    fun envelopeKeepsPayloadAsRawData() {
        val message = RealtimeMessage.parse("""{"type":"sync","data":{"match_id":9}}""")
        assertNotNull(message)
        assertEquals("sync", message!!.type)
        assertNotNull(message.payload)
        assertEquals(mapOf("match_id" to 9), message.decodePayload<Map<String, Int>>())
    }

    @Test
    fun nullPayloadAndInvalidJson() {
        val pong = RealtimeMessage.parse("""{"type":"pong","data":null}""")
        assertNotNull(pong)
        assertNull(pong!!.payload)
        assertNull(RealtimeMessage.parse("not-json"))
        assertNull("缺少 type 的消息无法分发", RealtimeMessage.parse("""{"data":{}}"""))
    }

    @Test
    fun messageTypeConstantsMatchServerContract() {
        assertEquals("score_update", WSMessageType.scoreUpdate)
        assertEquals("round_end", WSMessageType.roundEnd)
        assertEquals("match_finish_timeout", WSMessageType.matchFinishTimeout)
        assertEquals("session_invalid", WSMessageType.sessionInvalid)
        assertEquals("ping", WSMessageType.ping)
        assertEquals("pong", WSMessageType.pong)
        assertEquals("*", WSMessageType.any)
    }
}
