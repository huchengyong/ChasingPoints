package cn.dianzaozao.zhuifen.features.messages

import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.app.NotificationInfo
import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.realtime.awaitCondition
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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

/** 消息中心的纯规则、通知跳转与列表模型测试，1:1 对齐 iOS `MessageCenterTests.swift`。 */
class MessageCenterTest {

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
        received: Int = 0,
    ): String = """
        {
          "success": true,
          "current_match": null,
          "current_challenge": null,
          "received_pending_challenge_count": $received,
          "server_time": "2026-01-01 12:00:00",
          "unread_count": $unread,
          "pending_friend_request_count": $pendingFriend,
          "latest_season_rollover": null,
          "availability": $allAvailableJson
        }
    """.trimIndent()

    private fun noteJson(
        id: Long,
        type: String = "system",
        title: String = "通知",
        data: String = "",
        isRead: Boolean = false,
    ): String = JSONObject().apply {
        put("id", id)
        put("type", type)
        put("title", title)
        put("content", "内容$id")
        put("data", data)
        put("is_read", isRead)
        put("created_at", "2026-01-01 12:00:00")
    }.toString()

    private fun listJson(
        notes: List<String>,
        total: Int = notes.size,
        unread: Int? = null,
    ): String {
        val computedUnread = unread ?: notes.count { !JSONObject(it).optBoolean("is_read", false) }
        return """{"success":true,"total":$total,"unread_count":$computedUnread,"list":[${notes.joinToString(",")}]}"""
    }

    private suspend fun makeModel(
        server: StubHttpServer,
        userJson: String = AuthFixtures.userInfoJson(),
    ): Triple<MessageCenterModel, ActivityStore, SessionStore> {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson(userJson)))
        val session = server.makeSession(InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        val activity = ActivityStore(session = session)
        return Triple(MessageCenterModel(session = session, activity = activity), activity, session)
    }

    // 何时回源

    @Test
    fun unchangedIdentityAndScopeReusesLoadedList() {
        assertEquals(
            NotificationReloadDecision.REUSE,
            MessageCenterRules.resolveNotificationReload(
                identityKey = "7:1",
                loadedIdentityKey = "7:1",
                requestedIdentityKey = "7:1",
                loadedScopeVersion = 3,
                scopeVersion = 3,
            ),
        )
    }

    @Test
    fun bumpedScopeReloadsFirstPage() {
        assertEquals(
            NotificationReloadDecision.LOAD,
            MessageCenterRules.resolveNotificationReload(
                identityKey = "7:1",
                loadedIdentityKey = "7:1",
                requestedIdentityKey = "7:1",
                loadedScopeVersion = 3,
                scopeVersion = 4,
            ),
        )
    }

    @Test
    fun firstVisitLoadsAndInFlightRequestIsAwaited() {
        assertEquals(
            NotificationReloadDecision.LOAD,
            MessageCenterRules.resolveNotificationReload(
                identityKey = "7:1",
                loadedIdentityKey = "",
                requestedIdentityKey = "",
                loadedScopeVersion = 3,
                scopeVersion = 3,
            ),
        )
        assertEquals(
            NotificationReloadDecision.WAIT,
            MessageCenterRules.resolveNotificationReload(
                identityKey = "7:1",
                loadedIdentityKey = "",
                requestedIdentityKey = "7:1",
                loadedScopeVersion = 3,
                scopeVersion = 3,
            ),
        )
    }

    @Test
    fun differentAccountOrGenerationAlwaysLoads() {
        assertEquals(
            NotificationReloadDecision.LOAD,
            MessageCenterRules.resolveNotificationReload(
                identityKey = "8:1",
                loadedIdentityKey = "7:1",
                requestedIdentityKey = "7:1",
                loadedScopeVersion = 3,
                scopeVersion = 3,
            ),
        )
        assertEquals(
            NotificationReloadDecision.LOAD,
            MessageCenterRules.resolveNotificationReload(
                identityKey = "7:2",
                loadedIdentityKey = "7:1",
                requestedIdentityKey = "7:1",
                loadedScopeVersion = 3,
                scopeVersion = 3,
            ),
        )
        assertEquals(
            "新身份的在途读取应等待",
            NotificationReloadDecision.WAIT,
            MessageCenterRules.resolveNotificationReload(
                identityKey = "8:1",
                loadedIdentityKey = "7:1",
                requestedIdentityKey = "8:1",
                loadedScopeVersion = 3,
                scopeVersion = 3,
            ),
        )
    }

    @Test
    fun entryCountCapsAt99Plus() {
        assertEquals("", MessageCenterRules.formatEntryCount(0))
        assertEquals("5", MessageCenterRules.formatEntryCount(5))
        assertEquals("99", MessageCenterRules.formatEntryCount(99))
        assertEquals("99+", MessageCenterRules.formatEntryCount(100))
        assertEquals("", MessageCenterRules.formatEntryCount(-3))
    }

    @Test
    fun notificationTimeFormattingCoversSameDayYesterdayYearAndFallback() {
        val zone = ZoneId.of("Asia/Shanghai")
        val now = AppFormat.parseDateTime("2026-12-09 15:30:00", zoneId = zone)!!
        assertEquals("10:49", MessageCenterRules.formatNotificationTime("2026-12-09 10:49:48", now = now, zoneId = zone))
        assertEquals("昨天 09:25", MessageCenterRules.formatNotificationTime("2026-12-08 09:25:10", now = now, zoneId = zone))
        assertEquals("12-07", MessageCenterRules.formatNotificationTime("2026-12-07 21:04:00", now = now, zoneId = zone))
        assertEquals("2025-12-31", MessageCenterRules.formatNotificationTime("2025-12-31 23:59:59", now = now, zoneId = zone))
        assertEquals("", MessageCenterRules.formatNotificationTime("", now = now, zoneId = zone))
        assertEquals("not-a-date", MessageCenterRules.formatNotificationTime("not-a-date", now = now, zoneId = zone))
    }

    @Test
    fun entriesVoicePendingCountsOnlyToScreenReadersAndRoute() {
        val entries = MessageCenterRules.buildMessageEntries(friendRequestCount = 2, challengeCount = 0)

        assertEquals(listOf("friend-requests", "challenge-invites"), entries.map { it.id })
        assertEquals(
            listOf(AppRoute.FriendRequests, AppRoute.Challenges(tab = ChallengeTab.RECEIVED)),
            entries.map { it.route },
        )
        assertEquals(listOf("2", ""), entries.map { it.countText })
        assertEquals("好友申请，2 条待处理", entries[0].accessibilityLabel)
        assertEquals("约球邀请", entries[1].accessibilityLabel)
        assertEquals(
            "约球邀请，99+ 条待回应",
            MessageCenterRules.buildMessageEntries(challengeCount = 120)[1].accessibilityLabel,
        )
    }

    @Test
    fun entriesTolerateMissingCounts() {
        val entries = MessageCenterRules.buildMessageEntries()

        assertEquals(listOf("", ""), entries.map { it.countText })
        assertEquals("好友申请", entries[0].accessibilityLabel)
    }

    // 通知跳转

    @Test
    fun notificationTargetsMapToNativeRoutes() {
        fun route(target: String, extra: Map<String, Any> = emptyMap()): AppRoute? {
            val obj = JSONObject()
            for ((k, v) in extra) obj.put(k, v)
            obj.put("target", target)
            return MessageCenterRules.notificationRoute(type = "system", data = obj.toString())
        }

        assertEquals(AppRoute.MatchReport(matchId = 66L), route("/subPages/match/matchResult", mapOf("match_id" to 66)))
        assertNull("缺少 match_id 时不跳转", route("/subPages/match/matchResult"))
        assertEquals(AppRoute.LiveMatch(matchId = 7L), route("/subPages/match/playing", mapOf("match_id" to 7)))
        assertEquals(AppRoute.FriendRequests, route("/subPages/social/friendRequests"))
        assertEquals(AppRoute.FriendList, route("/subPages/social/friendList"))
        assertEquals(AppRoute.Challenges(tab = ChallengeTab.RECEIVED), route("/subPages/social/challenges"))
        assertEquals(AppRoute.AchievementWall(gameType = 5), route("/subPages/achievement/index?game_type=5"))
        assertEquals("缺少赛季 ID 时退回赛季页", AppRoute.SeasonIndex, route("/subPages/season/report?game_type=5"))
        assertEquals(
            AppRoute.SeasonReport(seasonId = 12L, gameType = 5),
            route("/subPages/season/report?id=12&game_type=5"),
        )
        assertEquals(
            AppRoute.SeasonReport(seasonId = 12L, gameType = 0),
            route("/subPages/season/report?id=12"),
        )
        assertEquals(
            AppRoute.MatchReport(matchId = 9L),
            route("/subPages/match/matchResult?from=push", mapOf("match_id" to 9)),
        )
    }

    @Test
    fun notificationUrlIsAcceptedAsTarget() {
        val raw = """{"url":"/subPages/social/friendList"}"""
        assertEquals(AppRoute.FriendList, MessageCenterRules.notificationRoute(type = "system", data = raw))
    }

    @Test
    fun challengeAndFriendRequestFallBackWhenNoTarget() {
        assertEquals(
            AppRoute.ChallengeWaiting(challengeId = 12L),
            MessageCenterRules.notificationRoute(type = "challenge", data = """{"challenge_id":12}"""),
        )
        assertNull("没有 challenge_id 不跳转", MessageCenterRules.notificationRoute(type = "challenge", data = ""))
        assertEquals(AppRoute.FriendRequests, MessageCenterRules.notificationRoute(type = "friend_request", data = ""))
        assertNull(MessageCenterRules.notificationRoute(type = "system", data = ""))
    }

    @Test
    fun unknownTargetAndMalformedDataDoNotNavigate() {
        assertNull(MessageCenterRules.notificationRoute(type = "system", data = """{"target":"/subPages/unknown"}"""))
        assertNull(MessageCenterRules.notificationRoute(type = "friend_request", data = "{not json"))
        assertNull(MessageCenterRules.notificationRoute(type = "system", data = "   "))
    }

    // 列表模型

    @Test
    fun firstShowLoadsOnceAndUsesSharedEntryCounts() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson(unread = 1, pendingFriend = 2, received = 1)))
            server.stub(
                "GET",
                "/api/notification/list",
                StubHttpServer.json(listJson(listOf(noteJson(1L), noteJson(2L, isRead = true)), unread = 1)),
            )
            val (model, activity, _) = makeModel(server)

            model.onAppear()

            assertEquals(1, server.requestCount("/api/notification/list"))
            val request = server.requests("/api/notification/list").first()
            assertEquals("1", request.query["page"])
            assertEquals("20", request.query["page_size"])
            assertEquals(2, model.items.size)
            assertEquals(1, activity.state.value.unreadCount)
            assertEquals("好友申请，2 条待处理", model.entries[0].accessibilityLabel)
            assertEquals("约球邀请，1 条待回应", model.entries[1].accessibilityLabel)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun showingAgainWithoutChangeDoesNotReload() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub("GET", "/api/notification/list", StubHttpServer.json(listJson(listOf(noteJson(1L)))))
            val (model, _, _) = makeModel(server)

            model.onAppear()
            model.onAppear()
            model.onAppear()

            assertEquals(1, server.requestCount("/api/notification/list"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun dirtyActivityReloadsFirstPageOnNextShow() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub("GET", "/api/notification/list", StubHttpServer.json(listJson(listOf(noteJson(1L)))))
            val (model, activity, _) = makeModel(server)

            model.onAppear()
            assertEquals(1, server.requestCount("/api/notification/list"))

            activity.markDirty()
            model.onAppear()

            assertEquals(2, server.requestCount("/api/notification/list"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun markReadUpdatesItemAndDecrementsUnread() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub(
                "GET",
                "/api/notification/list",
                StubHttpServer.json(listJson(listOf(noteJson(1L), noteJson(2L, isRead = true)), unread = 1)),
            )
            server.stub("POST", "/api/notification/read", StubHttpServer.json("""{"success":true}"""))
            val (model, activity, _) = makeModel(server)
            model.onAppear()

            model.markRead(model.items[0])

            assertTrue(model.isRead(model.items[0]))
            assertEquals(0, activity.state.value.unreadCount)
            assertEquals(1, server.requests("/api/notification/read").first().bodyJson.getInt("notification_id"))

            model.markRead(model.items[0])
            assertEquals("已读条目不再发写请求", 1, server.requestCount("/api/notification/read"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun failedMarkReadKeepsItemUnread() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub("GET", "/api/notification/list", StubHttpServer.json(listJson(listOf(noteJson(1L)), unread = 1)))
            server.stub(
                "POST",
                "/api/notification/read",
                StubHttpServer.json("""{"success":false,"message":"操作失败"}""", status = 500),
            )
            val (model, activity, _) = makeModel(server)
            model.onAppear()

            model.markRead(model.items[0])

            assertFalse(model.isRead(model.items[0]))
            assertEquals(1, activity.state.value.unreadCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun markAllReadClearsUnreadAndReturnsTrue() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub(
                "GET",
                "/api/notification/list",
                StubHttpServer.json(listJson(listOf(noteJson(1L), noteJson(2L)), unread = 2)),
            )
            server.stub("POST", "/api/notification/read-all", StubHttpServer.json("""{"success":true}"""))
            val (model, activity, _) = makeModel(server)
            model.onAppear()

            val success = model.markAllRead()

            assertTrue(success)
            assertEquals(0, activity.state.value.unreadCount)
            assertTrue(model.items.all { model.isRead(it) })
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun deleteUnreadItemHidesItAndDecrementsUnread() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub(
                "GET",
                "/api/notification/list",
                StubHttpServer.json(listJson(listOf(noteJson(1L), noteJson(2L, isRead = true)), unread = 1)),
            )
            server.stub("POST", "/api/notification/delete", StubHttpServer.json("""{"success":true}"""))
            val (model, activity, _) = makeModel(server)
            model.onAppear()

            val deletedUnread = model.delete(model.items[0])
            assertTrue(deletedUnread)
            assertEquals(listOf(2L), model.items.map { it.id })
            assertEquals(0, activity.state.value.unreadCount)

            val deletedRead = model.delete(model.items[0])
            assertTrue(deletedRead)
            assertEquals("已读条目删除不再减少未读数", 0, activity.state.value.unreadCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun failedDeleteKeepsItem() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub("GET", "/api/notification/list", StubHttpServer.json(listJson(listOf(noteJson(1L)))))
            server.stub(
                "POST",
                "/api/notification/delete",
                StubHttpServer.json("""{"success":false,"message":"操作失败"}""", status = 500),
            )
            val (model, _, _) = makeModel(server)
            model.onAppear()

            val deleted = model.delete(model.items[0])
            assertFalse(deleted)
            assertEquals(1, model.items.size)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun failedFirstLoadIsRetryableAndRecoversOnNextShow() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub(
                "GET",
                "/api/notification/list",
                StubHttpServer.json("""{"success":false,"message":"服务不可用"}""", status = 500),
            )
            val (model, _, _) = makeModel(server)

            model.onAppear()
            assertTrue("首次加载失败应显示失败状态", model.phase is MessageCenterModel.Phase.Failed)

            server.stub("GET", "/api/notification/list", StubHttpServer.json(listJson(listOf(noteJson(1L)))))
            model.onAppear()

            assertEquals("失败后再次显示应重新回源", 2, server.requestCount("/api/notification/list"))
            assertEquals(1, model.items.size)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun guestModelNeverRequests() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = server.makeSession(InMemoryCredentialStore(null))
            val activity = ActivityStore(session = session)
            val model = MessageCenterModel(session = session, activity = activity)

            model.onAppear()

            assertEquals(MessageCenterModel.Phase.Idle, model.phase)
            assertTrue(model.items.isEmpty())
            assertEquals(0, server.requestCount("/api/notification/list"))
            assertEquals(0, server.requestCount("/api/user/bootstrap"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun pullDownRefreshReloadsListAndForcesActivity() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub("GET", "/api/notification/list", StubHttpServer.json(listJson(listOf(noteJson(1L)))))
            val (model, _, _) = makeModel(server)
            model.onAppear()
            assertEquals(1, server.requestCount("/api/user/bootstrap"))

            model.refresh()

            assertEquals(2, server.requestCount("/api/notification/list"))
            assertEquals("下拉刷新强制重读共享活动快照", 2, server.requestCount("/api/user/bootstrap"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun refreshFailureKeepsListWithBanner() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub("GET", "/api/notification/list", StubHttpServer.json(listJson(listOf(noteJson(1L)))))
            val (model, _, _) = makeModel(server)
            model.onAppear()

            server.stub(
                "GET",
                "/api/notification/list",
                StubHttpServer.json("""{"success":false,"message":"网络不可用"}""", status = 500),
            )
            model.refresh()

            assertEquals("刷新失败保留已加载列表", 1, model.items.size)
            assertNotNull(model.refreshError)
            assertEquals(MessageCenterModel.Phase.Loaded, model.phase)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun emptyListShowsEmptyPhase() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub("GET", "/api/notification/list", StubHttpServer.json(listJson(emptyList())))
            val (model, _, _) = makeModel(server)

            model.onAppear()

            assertEquals(MessageCenterModel.Phase.Empty, model.phase)
            assertFalse(model.hasMore)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun loadMoreAppendsSecondPage() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub("GET", "/api/notification/list") { request ->
                val page = request.query["page"]?.toIntOrNull() ?: 1
                val notes = (0 until 20).map { noteJson((page * 100 + it).toLong()) }
                StubHttpServer.json(listJson(notes, total = 40))
            }
            val (model, _, _) = makeModel(server)
            model.onAppear()

            assertTrue(model.hasMore)
            model.loadMore()

            assertEquals(40, model.items.size)
            assertFalse(model.hasMore)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun switchingAccountClearsListAndDropsLateResponse() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            val gate = CountDownLatch(1)
            val firstResponse = listJson(listOf(noteJson(1L, title = "旧账号的通知")), unread = 5)
            server.stub("GET", "/api/notification/list") {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json(firstResponse)
            }
            val (model, activity, session) = makeModel(server)

            val firstShow = async { model.onAppear() }
            awaitCondition { server.requestCount("/api/notification/list") == 1 }

            session.logout()
            server.stub(
                "POST",
                "/api/auth/login",
                StubHttpServer.json(AuthFixtures.loginResponseJson(userJson = AuthFixtures.userInfoJson(id = 8L))),
            )
            session.login(phone = AuthFixtures.PHONE, code = "123456")
            server.stub(
                "GET",
                "/api/notification/list",
                StubHttpServer.json(listJson(listOf(noteJson(9L, title = "新账号的通知")), unread = 1)),
            )

            model.identityChanged()
            gate.countDown()
            firstShow.await()

            assertEquals(listOf("新账号的通知"), model.items.map { it.title })
            assertEquals("旧账号的未读计数不得写入新会话", 1, activity.state.value.unreadCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun logoutClearsLoadedList() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson()))
            server.stub("GET", "/api/notification/list", StubHttpServer.json(listJson(listOf(noteJson(1L)))))
            val (model, _, session) = makeModel(server)
            model.onAppear()
            assertEquals(1, model.items.size)

            session.logout()
            model.identityChanged()

            assertTrue(model.items.isEmpty())
            assertEquals(MessageCenterModel.Phase.Idle, model.phase)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun preloadedFactorySkipsNetworkAndExposesStaticSnapshot() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = server.makeSession(InMemoryCredentialStore(null))
            val activity = ActivityStore(session = session)
            val fixedNow = Instant.parse("2026-12-09T07:30:00Z")
            val sample = NotificationInfo(
                id = 101L,
                type = "friend_request",
                title = "收到好友申请",
                content = "林峰请求添加你为好友",
                data = "",
                isRead = false,
                createdAt = "2026-12-09 10:49:48",
            )
            val model = MessageCenterModel.preloaded(
                session = session,
                activity = activity,
                items = listOf(sample),
                unreadCount = 3,
                pendingFriendRequestCount = 2,
                receivedChallengeCount = 1,
                now = fixedNow,
            )

            model.onAppear()
            model.refresh()
            model.retry()
            model.loadMore()

            assertEquals(0, server.requestCount("/api/notification/list"))
            assertEquals(0, server.requestCount("/api/user/bootstrap"))
            assertEquals(MessageCenterModel.Phase.Loaded, model.phase)
            assertEquals(listOf(101L), model.items.map { it.id })
            assertEquals("好友申请，2 条待处理", model.entries[0].accessibilityLabel)
            assertEquals("约球邀请，1 条待回应", model.entries[1].accessibilityLabel)
            assertEquals(3, model.snapshot().unreadCount)
        } finally {
            server.shutdown()
        }
    }
}
