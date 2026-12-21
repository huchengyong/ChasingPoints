package cn.dianzaozao.zhuifen.app

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.domain.ServerClock
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ActivityStoreTest {
    private lateinit var server: StubHttpServer
    private lateinit var nowMs: AtomicLong

    @Before
    fun setUp() {
        server = StubHttpServer()
        nowMs = AtomicLong(1_700_000_000_000L)
        ServerClock.reset()
    }

    @After
    fun tearDown() {
        ServerClock.reset()
        server.shutdown()
    }

    private suspend fun makeActivity(): Pair<ActivityStore, SessionStore> {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return ActivityStore(session = session, nowMs = nowMs::get) to session
    }

    private fun bootstrapJson(
        matchJson: String = "null",
        challengeJson: String = "null",
        received: Int = 0,
        serverTime: String = "2026-01-01 12:00:00",
        unread: Int = 0,
        pendingFriend: Int = 0,
        seasonJson: String = "null",
        availabilityJson: String = ALL_AVAILABLE_JSON,
    ): String = """
        {
          "success": true,
          "current_match": $matchJson,
          "current_challenge": $challengeJson,
          "received_pending_challenge_count": $received,
          "server_time": "$serverTime",
          "unread_count": $unread,
          "pending_friend_request_count": $pendingFriend,
          "latest_season_rollover": $seasonJson,
          "availability": $availabilityJson
        }
    """.trimIndent()

    @Test
    fun bootstrapAppliesEveryAvailableSection() = runBlocking(Dispatchers.Default) {
        server.stub(
            "GET",
            "/api/user/bootstrap",
            StubHttpServer.json(
                bootstrapJson(
                    matchJson = currentMatchJson(id = 1, opponent = "对手甲"),
                    challengeJson = challengeJson(id = 3),
                    received = 2,
                    unread = 4,
                    pendingFriend = 3,
                    seasonJson = notificationJson(id = 9),
                ),
            ),
        )
        val (activity, _) = makeActivity()

        activity.refresh()
        val state = activity.state.value

        assertTrue(state.isLoaded)
        assertEquals(1L, state.currentMatch?.id)
        assertEquals(1L, state.currentMatch?.player1Id)
        assertEquals("对手甲", state.currentMatch?.player2Name)
        assertEquals("score", state.currentMatch?.lastAction?.actionType)
        assertEquals(3L, state.currentChallenge?.id)
        assertEquals(2, state.receivedChallengeCount)
        assertEquals("2026-01-01 12:00:00", state.challengeServerTime)
        assertTrue(state.challengeAvailable)
        assertEquals(4, state.unreadCount)
        assertEquals(3, state.pendingFriendRequestCount)
        assertEquals(9L, state.latestSeasonRollover?.id)
        assertEquals(MessageBadge.Text("4"), state.messageBadge)
    }

    @Test
    fun partialBootstrapKeepsOldValuesAndStaysDirty() = runBlocking(Dispatchers.Default) {
        server.stub(
            "GET",
            "/api/user/bootstrap",
            StubHttpServer.json(
                bootstrapJson(
                    challengeJson = challengeJson(id = 3),
                    received = 5,
                    unread = 7,
                    pendingFriend = 2,
                ),
            ),
        )
        val (activity, _) = makeActivity()
        activity.refresh()

        server.stub(
            "GET",
            "/api/user/bootstrap",
            StubHttpServer.json(
                bootstrapJson(
                    received = 99,
                    unread = 99,
                    pendingFriend = 99,
                    availabilityJson = """
                        {
                          "current_match": true,
                          "current_challenge": false,
                          "challenge_received_count": false,
                          "unread_count": false,
                          "pending_friend_request_count": true,
                          "latest_season_rollover": true
                        }
                    """.trimIndent(),
                ),
            ),
        )
        activity.refresh()

        val state = activity.state.value
        assertEquals("不可用分区必须保留旧值", 3L, state.currentChallenge?.id)
        assertEquals(5, state.receivedChallengeCount)
        assertEquals(7, state.unreadCount)
        assertFalse(state.challengeAvailable)
        assertEquals("可用分区仍应更新", 99, state.pendingFriendRequestCount)

        activity.refreshIfDirty()
        assertEquals("仍有分区不可用时保持脏，补读会再请求", 3, server.requestCount("/api/user/bootstrap"))
    }

    @Test
    fun singleChallengeScopeUnavailableMarksChallengeUnavailable() = runBlocking(Dispatchers.Default) {
        server.stub(
            "GET",
            "/api/user/bootstrap",
            StubHttpServer.json(
                bootstrapJson(
                    challengeJson = challengeJson(id = 3),
                    availabilityJson = """
                        {
                          "current_match": true,
                          "current_challenge": true,
                          "challenge_received_count": false,
                          "unread_count": true,
                          "pending_friend_request_count": true,
                          "latest_season_rollover": true
                        }
                    """.trimIndent(),
                ),
            ),
        )
        val (activity, _) = makeActivity()

        activity.refresh()

        assertFalse(activity.state.value.challengeAvailable)
        assertEquals(3L, activity.state.value.currentChallenge?.id)
    }

    @Test
    fun overallFailureKeepsStateAndStaysDirty() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson(unread = 6, pendingFriend = 1)))
        val (activity, _) = makeActivity()
        activity.refresh()
        assertEquals(6, activity.state.value.unreadCount)

        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json("""{"success":false,"message":"服务不可用"}""", status = 500))
        activity.refresh()

        assertEquals(6, activity.state.value.unreadCount)
        assertEquals(1, activity.state.value.pendingFriendRequestCount)
        assertTrue(activity.state.value.isLoaded)

        activity.refreshIfDirty()
        assertEquals(3, server.requestCount("/api/user/bootstrap"))
    }

    @Test
    fun freshnessUsesThirtySecondTtlAndConcurrentRefreshSharesOneRequest() = runBlocking(Dispatchers.Default) {
        val gate = CountDownLatch(1)
        val calls = AtomicInteger(0)
        server.stub("GET", "/api/user/bootstrap") {
            if (calls.incrementAndGet() == 1) {
                gate.await(5, TimeUnit.SECONDS)
            }
            StubHttpServer.json(bootstrapJson(unread = 1))
        }
        val (activity, _) = makeActivity()

        val first = async { activity.refreshIfNeeded() }
        val second = async { activity.refreshIfNeeded() }
        waitUntil { server.requestCount("/api/user/bootstrap") == 1 }
        gate.countDown()
        awaitAll(first, second)

        assertEquals(1, server.requestCount("/api/user/bootstrap"))
        assertEquals(1, activity.state.value.unreadCount)

        nowMs.addAndGet(29_000L)
        activity.refreshIfNeeded()
        assertEquals("30 秒内沿用缓存", 1, server.requestCount("/api/user/bootstrap"))

        nowMs.addAndGet(2_000L)
        activity.refreshIfNeeded()
        assertEquals(2, server.requestCount("/api/user/bootstrap"))
    }

    @Test
    fun markDirtyDuringReadSurvivesResponseAndRefreshIfDirtyReloads() = runBlocking(Dispatchers.Default) {
        val gate = CountDownLatch(1)
        val calls = AtomicInteger(0)
        server.stub("GET", "/api/user/bootstrap") {
            if (calls.incrementAndGet() == 1) {
                gate.await(5, TimeUnit.SECONDS)
                StubHttpServer.json(bootstrapJson(unread = 2))
            } else {
                StubHttpServer.json(bootstrapJson(unread = 5))
            }
        }
        val (activity, _) = makeActivity()

        val refreshJob = async { activity.refresh() }
        waitUntil { server.requestCount("/api/user/bootstrap") == 1 }
        val dirtyBefore = activity.state.value.dirtySeq
        activity.markDirty()
        gate.countDown()
        refreshJob.await()

        assertEquals(dirtyBefore + 1, activity.state.value.dirtySeq)
        assertEquals(2, activity.state.value.unreadCount)

        activity.refreshIfDirty()
        assertEquals(2, server.requestCount("/api/user/bootstrap"))
        assertEquals(5, activity.state.value.unreadCount)
    }

    @Test
    fun identityChangeClearsStateAndDropsLateResponse() = runBlocking(Dispatchers.Default) {
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/user/bootstrap") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(bootstrapJson(matchJson = currentMatchJson(), unread = 8, pendingFriend = 4))
        }
        val (activity, session) = makeActivity()

        val refreshJob = async { activity.refresh() }
        waitUntil { server.requestCount("/api/user/bootstrap") == 1 }
        session.logout()
        activity.syncIdentity()
        gate.countDown()
        refreshJob.await()

        val state = activity.state.value
        assertFalse(state.isLoaded)
        assertNull(state.currentMatch)
        assertEquals(0, state.unreadCount)
        assertEquals(0, state.pendingFriendRequestCount)
        assertEquals(MessageBadge.None, state.messageBadge)
        assertEquals(MessageBadge.None, activity.messageBadge)
    }

    @Test
    fun countersNeverGoNegativeAndUserDataRevisionAndRolloverClearWork() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson(seasonJson = notificationJson(id = 4))))
        val (activity, _) = makeActivity()

        activity.setUnreadCount(-5)
        assertEquals(0, activity.state.value.unreadCount)
        activity.decrementUnread()
        assertEquals(0, activity.state.value.unreadCount)
        activity.setUnreadCount(2)
        activity.decrementUnread()
        assertEquals(1, activity.state.value.unreadCount)
        activity.setPendingFriendRequestCount(-3)
        assertEquals(0, activity.state.value.pendingFriendRequestCount)

        activity.refresh()
        assertNotNull(activity.state.value.latestSeasonRollover)
        activity.clearLatestSeasonRollover()
        assertNull(activity.state.value.latestSeasonRollover)

        assertEquals(0, activity.state.value.userDataRevision)
        activity.bumpUserDataRevision()
        activity.bumpUserDataRevision()
        assertEquals(2, activity.state.value.userDataRevision)
    }

    @Test
    fun messageBadgeRulesMatchSpecification() = runBlocking(Dispatchers.Default) {
        val guestSession = server.makeSession(credentialStore = InMemoryCredentialStore(null))
        val guestActivity = ActivityStore(session = guestSession)
        assertEquals(MessageBadge.None, guestActivity.state.value.messageBadge)
        assertEquals(MessageBadge.None, guestActivity.messageBadge)

        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson(received = 2, unread = 3, pendingFriend = 1)))
        val (activity, _) = makeActivity()
        activity.refresh()
        assertEquals(MessageBadge.Text("3"), activity.state.value.messageBadge)

        activity.setUnreadCount(120)
        assertEquals(MessageBadge.Text("99+"), activity.state.value.messageBadge)
        activity.setUnreadCount(99)
        assertEquals(MessageBadge.Text("99"), activity.state.value.messageBadge)
        activity.setUnreadCount(7)
        assertEquals(MessageBadge.Text("7"), activity.state.value.messageBadge)

        activity.setUnreadCount(0)
        assertEquals(MessageBadge.Dot, activity.state.value.messageBadge)

        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson(received = 0, unread = 0, pendingFriend = 0)))
        activity.refresh()
        assertEquals(MessageBadge.None, activity.state.value.messageBadge)

        activity.setPendingFriendRequestCount(1)
        assertEquals(MessageBadge.Dot, activity.state.value.messageBadge)
        activity.setPendingFriendRequestCount(0)
        assertEquals(MessageBadge.None, activity.state.value.messageBadge)

        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(bootstrapJson(received = 2)))
        activity.refresh()
        assertEquals(MessageBadge.Dot, activity.state.value.messageBadge)
    }

    companion object {
        private val ALL_AVAILABLE_JSON = """
            {
              "current_match": true,
              "current_challenge": true,
              "challenge_received_count": true,
              "unread_count": true,
              "pending_friend_request_count": true,
              "latest_season_rollover": true
            }
        """.trimIndent()

        private fun currentMatchJson(id: Long = 1, opponent: String = "对手"): String = """
            {
              "id": $id,
              "game_type": 3,
              "game_type_name": "中式八球",
              "game_mode": "pvp",
              "last_action": {"action_type": "score", "actor": 1, "score_change": 1, "server_revision": 2, "description": "加分"},
              "player1_id": 1,
              "player1_name": "我",
              "player1_avatar": "",
              "player2_id": 2,
              "player2_name": "$opponent",
              "player2_avatar": "",
              "opponent_name": "$opponent",
              "my_score": 0,
              "opponent_score": 0,
              "current_round": 1,
              "server_revision": 1,
              "match_time": "2026-01-01 12:00:00",
              "duration_seconds": 0
            }
        """.trimIndent()

        private fun challengeJson(id: Long = 3): String = """
            {
              "id": $id,
              "from_user_id": 2,
              "from_nickname": "甲",
              "from_avatar": "",
              "to_user_id": 1,
              "to_nickname": "我",
              "to_avatar": "",
              "game_type": 3,
              "message": "",
              "status": 0,
              "created_at": "2026-01-01 12:00:00"
            }
        """.trimIndent()

        private fun notificationJson(
            id: Long,
            type: String = "season_rollover",
            title: String = "换季提醒",
            content: String = "新赛季已开始",
        ): String = """
            {
              "id": $id,
              "type": "$type",
              "title": "$title",
              "content": "$content",
              "data": "",
              "is_read": false,
              "created_at": "2026-01-01 12:00:00"
            }
        """.trimIndent()
    }
}
