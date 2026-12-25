package cn.dianzaozao.zhuifen.app

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.platform.NetworkStatusMonitor
import cn.dianzaozao.zhuifen.core.realtime.FakeRealtimeSocket
import cn.dianzaozao.zhuifen.core.realtime.FakeRealtimeTransport
import cn.dianzaozao.zhuifen.core.realtime.RealtimeConnection
import cn.dianzaozao.zhuifen.core.realtime.TestRealtimeClock
import cn.dianzaozao.zhuifen.core.realtime.UserRealtime
import cn.dianzaozao.zhuifen.core.realtime.awaitCondition
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.profile.MatchInviteState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 用户实时通道与应用生命周期、活动状态的接线测试，1:1 对齐 iOS `AppRealtimeTests.swift`。 */
class AppRealtimeTest {

    private val allAvailableJson = """
        {
          "current_match": true,
          "current_challenge": true,
          "challenge_received_count": true,
          "unread_count": true,
          "pending_friend_request_count": true,
          "latest_season_rollover": true
        }
    """.trimIndent()

    private fun bootstrapJson(
        unread: Int = 0,
        pendingFriend: Int = 0,
        currentMatchJson: String = "null",
    ): String = """
        {
          "success": true,
          "current_match": $currentMatchJson,
          "current_challenge": null,
          "received_pending_challenge_count": 0,
          "server_time": "2026-01-01 12:00:00",
          "unread_count": $unread,
          "pending_friend_request_count": $pendingFriend,
          "latest_season_rollover": null,
          "availability": $allAvailableJson
        }
    """.trimIndent()

    private fun currentMatchJson(id: Long): String = """
        {
          "id": $id,
          "game_type": 3,
          "game_type_name": "中式八球",
          "game_mode": "ranked",
          "player1_id": 1,
          "player1_name": "测试用户",
          "player1_avatar": "",
          "player2_id": 2,
          "player2_name": "对手",
          "player2_avatar": "",
          "opponent_id": 2,
          "opponent_name": "对手",
          "my_score": 0,
          "opponent_score": 0,
          "current_round": 1,
          "server_revision": 1,
          "match_time": "2026-01-01 12:00:00",
          "duration_seconds": 0
        }
    """.trimIndent()

    private data class Harness(
        val realtime: AppRealtime,
        val user: UserRealtime,
        val activity: ActivityStore,
        val session: SessionStore,
        val transport: FakeRealtimeTransport,
        val clock: TestRealtimeClock,
    ) {
        val socket: FakeRealtimeSocket?
            get() = transport.sockets.lastOrNull()
    }

    private suspend fun makeHarness(server: StubHttpServer): Harness {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        val activity = ActivityStore(session = session)
        val transport = FakeRealtimeTransport()
        val clock = TestRealtimeClock()
        val user = UserRealtime(
            session = session,
            transport = transport,
            wsBaseUrl = "wss://ws.example.test",
            random = { 0.5 },
            sleep = { clock.sleep(it) },
            ticketIssuer = { "test-ticket" },
        )
        val realtime = AppRealtime(session = session, activity = activity, user = user)
        // 正式启动路径在身份变化时先同步活动状态，测试保持一致，避免首次标脏被身份重置覆盖。
        activity.syncIdentity()
        return Harness(
            realtime = realtime,
            user = user,
            activity = activity,
            session = session,
            transport = transport,
            clock = clock,
        )
    }

    private fun emit(type: String, dataJson: String? = null, socket: FakeRealtimeSocket) {
        val text = if (dataJson == null) {
            """{"type":"$type"}"""
        } else {
            """{"type":"$type","data":$dataJson}"""
        }
        socket.emit(text)
    }

    // 身份与连接

    @Test
    fun identityConnectsOnceAndLogoutDisconnects() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
        val harness = makeHarness(server)
        try {
            harness.realtime.handleIdentityChange()
            assertTrue(harness.user.isConnected)
            assertEquals(1, harness.transport.sockets.size)
            val path = harness.transport.urls.first().replaceFirst("wss://", "https://").toHttpUrl().encodedPath
            assertEquals("/api/user/ws", path)

            harness.realtime.handleIdentityChange()
            assertEquals("同一身份已连接时不得重复建连", 1, harness.transport.sockets.size)

            harness.session.logout()
            harness.realtime.handleIdentityChange()
            assertFalse(harness.user.isConnected)
            assertEquals(1, harness.transport.sockets[0].closeCount)
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    @Test
    fun accountSwitchClosesOldSocketAndReconnects() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
        val harness = makeHarness(server)
        try {
            harness.realtime.handleIdentityChange()
            val oldSocket = harness.transport.sockets.first()

            harness.session.logout()
            server.stub(
                "POST",
                "/api/auth/login",
                StubHttpServer.json(AuthFixtures.loginResponseJson(userJson = AuthFixtures.userInfoJson(id = 8L))),
            )
            harness.session.login(phone = AuthFixtures.PHONE, code = "123456")
            harness.realtime.handleIdentityChange()

            assertEquals(2, harness.transport.sockets.size)
            assertEquals("切号必须断开旧连接", 1, oldSocket.closeCount)
            assertTrue(harness.user.isConnected)
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    @Test
    fun backgroundDisconnectsAndForegroundReconnects() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
        val harness = makeHarness(server)
        try {
            harness.realtime.handleIdentityChange()

            harness.realtime.setForeground(false)
            assertEquals(1, harness.transport.sockets[0].closeCount)
            assertFalse(harness.user.isConnected)

            harness.realtime.setForeground(true)
            awaitCondition { harness.transport.sockets.size == 2 && harness.user.isConnected }
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    @Test
    fun offlineSkipsConnectAndRecoveryConnects() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
        val harness = makeHarness(server)
        try {
            harness.realtime.setNetworkOnline(false)
            harness.realtime.handleIdentityChange()
            assertTrue("离线时不得尝试建连", harness.transport.sockets.isEmpty())

            harness.realtime.setNetworkOnline(true)
            awaitCondition { harness.transport.sockets.size == 1 && harness.user.isConnected }
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    // 实时消息

    @Test
    fun notificationUpdateAppliesUnreadCountAndReloadsActivity() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson(unread = 5)))
        val harness = makeHarness(server)
        try {
            harness.realtime.handleIdentityChange()

            emit("notification_update", """{"unread_count":5,"category":"system"}""", harness.socket!!)

            awaitCondition {
                server.requestCount("/api/user/bootstrap") == 1 && harness.activity.state.value.isLoaded
            }
            assertEquals(5, harness.activity.state.value.unreadCount)
            assertEquals(1, harness.activity.state.value.dirtySeq)
            assertTrue(harness.activity.state.value.isLoaded)
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    @Test
    fun userDataUpdatedAppliesPendingCountAndBumpsRevision() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
        val harness = makeHarness(server)
        try {
            harness.realtime.handleIdentityChange()

            emit(
                "user_data_updated",
                """{"scopes":["friend"],"pending_friend_request_count":3,"competitive_revision":7}""",
                harness.socket!!,
            )

            awaitCondition { harness.activity.state.value.userDataRevision == 1 }
            assertEquals(3, harness.activity.state.value.pendingFriendRequestCount)
            assertEquals(1, harness.activity.state.value.dirtySeq)
            assertEquals("活动数据变更只标脏，不立刻强制回源", 0, server.requestCount("/api/user/bootstrap"))
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    @Test
    fun rankInfoUpdatedAlsoBumpsRevision() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
        val harness = makeHarness(server)
        try {
            harness.realtime.handleIdentityChange()

            emit("rank_info_updated", """{"scopes":["rank"]}""", harness.socket!!)

            awaitCondition { harness.activity.state.value.userDataRevision == 1 }
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    @Test
    fun matchStartMarksDirtyAndRefreshesActivityForPassiveHome() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub(
            "GET",
            "/api/user/bootstrap",
            StubHttpServer.json(bootstrapJson(currentMatchJson = currentMatchJson(id = 99L))),
        )
        val harness = makeHarness(server)
        try {
            harness.realtime.handleIdentityChange()

            emit("match_start", """{"match_id":99,"game_type":3}""", harness.socket!!)

            awaitCondition {
                server.requestCount("/api/user/bootstrap") == 1 &&
                    harness.activity.state.value.currentMatch?.id == 99L
            }
            assertEquals(99L, harness.activity.state.value.currentMatch?.id)
            assertEquals(1, harness.activity.state.value.dirtySeq)
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    @Test
    fun reconnectRereadsActivityToRecoverMissedMatchStart() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub(
            "GET",
            "/api/user/bootstrap",
            StubHttpServer.json(bootstrapJson(currentMatchJson = currentMatchJson(id = 99L))),
        )
        val harness = makeHarness(server)
        try {
            harness.realtime.handleIdentityChange()
            assertEquals("首次连接由启动流程读取，不重复读", 0, server.requestCount("/api/user/bootstrap"))

            // 开局推送正好落在断线期间：没有 match_start，只有重连。
            harness.socket!!.emitClose()
            awaitCondition {
                harness.user.state == RealtimeConnection.State.RECONNECTING && harness.clock.pendingCount > 0
            }
            harness.clock.releaseAll()

            awaitCondition { harness.activity.state.value.currentMatch?.id == 99L }
            assertEquals("一次重连只补读一次", 1, server.requestCount("/api/user/bootstrap"))
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    @Test
    fun returningFromBackgroundRereadsActivityWithinFreshness() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
        val harness = makeHarness(server)
        try {
            harness.realtime.handleIdentityChange()
            harness.activity.refreshIfNeeded()
            harness.activity.refreshIfNeeded()
            assertEquals("30 秒内沿用已读状态", 1, server.requestCount("/api/user/bootstrap"))

            harness.realtime.setForeground(false)
            harness.realtime.setForeground(true)
            awaitCondition { harness.user.isConnected }
            harness.activity.refreshIfNeeded()

            assertEquals("后台期间可能漏掉开局推送，回来要重新读一次", 2, server.requestCount("/api/user/bootstrap"))
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    @Test
    fun sessionInvalidRefreshesActivityOnlyOnce() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson(unread = 2)))
        val harness = makeHarness(server)
        try {
            harness.realtime.handleIdentityChange()
            val socket = harness.socket!!

            emit("session_invalid", """{"reason":"SESSION_INVALID"}""", socket)
            awaitCondition {
                server.requestCount("/api/user/bootstrap") == 1 && harness.activity.state.value.isLoaded
            }
            assertTrue(harness.activity.state.value.isLoaded)
            assertEquals(2, harness.activity.state.value.unreadCount)

            emit("session_invalid", """{"reason":"SESSION_INVALID"}""", socket)
            delay(80L)
            assertEquals("同一段连接只通知一次会话失效", 1, server.requestCount("/api/user/bootstrap"))
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    // 网络监听

    @Test
    fun networkMonitorStartsOnlyOnce() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
        val harness = makeHarness(server)
        val monitor = FakeNetworkMonitor()
        try {
            harness.realtime.startNetworkMonitoring(monitor)
            harness.realtime.startNetworkMonitoring(monitor)

            assertEquals("根视图重建不得重复启动监听", 1, monitor.startCount)
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    @Test
    fun networkStatusChangePausesAndResumesConnection() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
        val harness = makeHarness(server)
        val monitor = FakeNetworkMonitor()
        try {
            harness.realtime.handleIdentityChange()
            harness.realtime.startNetworkMonitoring(monitor)

            monitor.emit(false)
            assertFalse(harness.user.isConnected)
            assertEquals(1, harness.transport.sockets[0].closeCount)

            monitor.emit(true)
            awaitCondition { harness.transport.sockets.size == 2 && harness.user.isConnected }
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    @Test
    fun matchInviteStateReachesTheOpenQrCodeSheet() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
        val harness = makeHarness(server)
        try {
            harness.realtime.handleIdentityChange()
            awaitCondition { harness.socket != null }
            val received = async(start = CoroutineStart.UNDISPATCHED) { harness.activity.matchInviteStates.first() }

            emit(
                type = "match_invite_state",
                dataJson = """{"invite_id":"invite-1","state":"locked","expires_in_seconds":60}""",
                socket = harness.socket!!,
            )

            assertEquals(
                MatchInviteState(inviteId = "invite-1", state = "locked", expiresInSeconds = 60L),
                withTimeout(5_000) { received.await() },
            )
        } finally {
            harness.realtime.stop()
            server.shutdown()
        }
    }

    @Test
    fun stopReleasesNetworkMonitorAndDisconnectsSocket() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
        val harness = makeHarness(server)
        val monitor = FakeNetworkMonitor()
        try {
            harness.realtime.handleIdentityChange()
            harness.realtime.startNetworkMonitoring(monitor)

            harness.realtime.stop()

            assertEquals(1, monitor.stopCount)
            assertFalse(harness.user.isConnected)
            assertEquals(1, harness.transport.sockets[0].closeCount)
        } finally {
            server.shutdown()
        }
    }
}

private class FakeNetworkMonitor : NetworkStatusMonitor {
    override var onStatusChange: ((Boolean) -> Unit)? = null
    var startCount: Int = 0
        private set
    var stopCount: Int = 0
        private set

    override fun start() {
        startCount += 1
    }

    override fun stop() {
        stopCount += 1
    }

    fun emit(online: Boolean) {
        onStatusChange?.invoke(online)
    }
}
