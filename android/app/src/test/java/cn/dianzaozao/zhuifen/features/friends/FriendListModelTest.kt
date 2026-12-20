package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.app.ActivityStore
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 好友列表模型单测，1:1 对齐 iOS `FriendListModelTests.swift`。 */
class FriendListModelTest {
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun makeModel(pendingFriend: Int = 0): Triple<FriendListModel, ActivityStore, SessionStore> {
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(FriendFixtures.bootstrapJson(pendingFriend)))
        val session = FriendFixtures.makeSignedInSession(server)
        val activity = ActivityStore(session)
        return Triple(FriendListModel(session = session, activity = activity), activity, session)
    }

    @Test
    fun firstShowLoadsOnceAndReadsPendingBadge() = runBlocking(Dispatchers.Default) {
        val (model, activity, _) = makeModel(pendingFriend = 3)
        server.stub(
            "GET",
            "/api/friend/list",
            StubHttpServer.json(
                FriendFixtures.friendListJson(
                    listOf(
                        FriendFixtures.friendObj(id = 1L, userId = 18L, nickname = "球友 A"),
                        FriendFixtures.friendObj(id = 2L, userId = 19L, nickname = "球友 B"),
                    ),
                ),
            ),
        )

        model.onAppear()
        model.onAppear()

        assertEquals(listOf(18L, 19L), model.items.map { it.friendUserId })
        assertEquals(FriendListModel.Phase.Loaded, model.phase)
        assertEquals(3, model.pendingCount)
        assertEquals(3, activity.state.value.pendingFriendRequestCount)
        assertEquals(1, server.requestCount("/api/friend/list"))
        assertEquals("20", server.requests("/api/friend/list").first().query["page_size"])
    }

    @Test
    fun deleteSuccessRemovesFriendAndMarksDirty() = runBlocking(Dispatchers.Default) {
        val (model, activity, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/list",
            StubHttpServer.json(
                FriendFixtures.friendListJson(
                    listOf(
                        FriendFixtures.friendObj(id = 1L, userId = 18L),
                        FriendFixtures.friendObj(id = 2L, userId = 19L),
                    ),
                ),
            ),
        )
        server.stub("POST", "/api/friend/delete", StubHttpServer.json(JSONObject().put("success", true).toString()))
        model.onAppear()
        val dirtyBefore = activity.state.value.dirtySeq

        val removed = model.delete(model.items[0])

        assertTrue(removed)
        assertEquals(listOf(19L), model.items.map { it.friendUserId })
        assertEquals(18L, server.requests("/api/friend/delete").first().bodyJson.optLong("friend_user_id"))
        assertTrue(activity.state.value.dirtySeq > dirtyBefore)
    }

    @Test
    fun deleteFailureKeepsFriend() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/list",
            StubHttpServer.json(FriendFixtures.friendListJson(listOf(FriendFixtures.friendObj(id = 1L, userId = 18L)))),
        )
        server.stub(
            "POST",
            "/api/friend/delete",
            StubHttpServer.json(JSONObject().put("success", false).put("message", "删除失败").toString()),
        )
        model.onAppear()

        val removed = model.delete(model.items[0])

        assertFalse(removed)
        assertEquals(1, model.items.size)
    }

    @Test
    fun blacklistSuccessRemovesFriend() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/list",
            StubHttpServer.json(FriendFixtures.friendListJson(listOf(FriendFixtures.friendObj(id = 1L, userId = 18L)))),
        )
        server.stub("POST", "/api/friend/blacklist", StubHttpServer.json(JSONObject().put("success", true).toString()))
        model.onAppear()

        val removed = model.addToBlacklist(model.items[0])

        assertTrue(removed)
        assertTrue(model.items.isEmpty())
        assertEquals(FriendListModel.Phase.Empty, model.phase)
    }

    @Test
    fun removedFriendsNoLongerCountTowardsHasMore() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/list",
            StubHttpServer.json(
                FriendFixtures.friendListJson(
                    listOf(
                        FriendFixtures.friendObj(id = 1L, userId = 18L),
                        FriendFixtures.friendObj(id = 2L, userId = 19L),
                        FriendFixtures.friendObj(id = 3L, userId = 20L),
                    ),
                    total = 3,
                ),
            ),
        )
        server.stub("POST", "/api/friend/delete", StubHttpServer.json(JSONObject().put("success", true).toString()))
        model.onAppear()
        assertFalse(model.hasMore)

        model.delete(model.items[0])

        assertEquals(2, model.items.size)
        assertFalse("删除后 total 同步递减，不应残留「加载更多」", model.hasMore)
    }

    @Test
    fun emptyListShowsEmptyPhase() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub("GET", "/api/friend/list", StubHttpServer.json(FriendFixtures.friendListJson(emptyList())))

        model.onAppear()

        assertEquals(FriendListModel.Phase.Empty, model.phase)
        assertNull(model.failure)
    }

    @Test
    fun failureCanBeRetried() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/friend/list") {
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.raw("down", status = 503)
            } else {
                StubHttpServer.json(FriendFixtures.friendListJson(listOf(FriendFixtures.friendObj(id = 1L, userId = 18L))))
            }
        }

        model.onAppear()
        if (model.phase !is FriendListModel.Phase.Failed) {
            return@runBlocking fail("首次应失败：${model.phase}")
        }

        model.retry()

        assertEquals(FriendListModel.Phase.Loaded, model.phase)
        assertEquals(listOf(18L), model.items.map { it.friendUserId })
    }

    @Test
    fun loadMoreAppendsNextPage() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub("GET", "/api/friend/list") { request ->
            val page = request.query["page"]?.toIntOrNull() ?: 1
            val ids = if (page == 1) (1..20) else (21..25)
            val items = ids.map { FriendFixtures.friendObj(id = it.toLong(), userId = (it + 100).toLong()) }
            StubHttpServer.json(FriendFixtures.friendListJson(items, total = 25))
        }
        model.onAppear()
        assertEquals(20, model.items.size)
        assertTrue(model.hasMore)

        model.loadMore()

        assertEquals(25, model.items.size)
        assertFalse(model.hasMore)
        assertEquals(listOf("1", "2"), server.requests("/api/friend/list").map { it.query["page"] })
    }

    @Test
    fun pullDownRefreshReloadsListAndForcesBadge() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/list",
            StubHttpServer.json(FriendFixtures.friendListJson(listOf(FriendFixtures.friendObj(id = 1L, userId = 18L)))),
        )
        model.onAppear()
        assertEquals(1, server.requestCount("/api/user/bootstrap"))

        model.refresh()

        assertEquals(2, server.requestCount("/api/friend/list"))
        assertEquals(2, server.requestCount("/api/user/bootstrap"))
    }

    @Test
    fun guestModelNeverRequests() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeGuestSession(server)
        val activity = ActivityStore(session)
        val model = FriendListModel(session = session, activity = activity)

        model.onAppear()

        assertEquals(FriendListModel.Phase.Idle, model.phase)
        assertTrue(model.items.isEmpty())
        assertEquals(0, server.requestCount("/api/friend/list"))
        assertEquals(0, server.requestCount("/api/user/bootstrap"))
    }

    @Test
    fun switchingAccountDropsLateResponse() = runBlocking(Dispatchers.Default) {
        val (model, _, session) = makeModel()
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/friend/list") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(
                FriendFixtures.friendListJson(listOf(FriendFixtures.friendObj(id = 1L, userId = 18L, nickname = "旧账号好友"))),
            )
        }

        val load = async { model.onAppear() }
        waitUntil { server.requestCount("/api/friend/list") == 1 }
        session.logout()
        model.identityChanged()
        gate.countDown()
        load.await()

        assertTrue("退出后迟到的列表不得写入", model.items.isEmpty())
        assertEquals(FriendListModel.Phase.Idle, model.phase)
    }

    @Test
    fun preloadedModelDoesNotRequestNetwork() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        val activity = ActivityStore(session)
        val model = FriendListModel.preloaded(
            session = session,
            activity = activity,
            items = listOf(FriendInfo(id = 1L, userId = 18L, nickname = "球友 A")),
            pendingCount = 4,
        )

        model.onAppear()

        assertEquals(0, server.requestCount("/api/friend/list"))
        assertEquals(0, server.requestCount("/api/user/bootstrap"))
        assertEquals(4, model.pendingCount)
        assertEquals(FriendListModel.Phase.Loaded, model.phase)
    }
}
