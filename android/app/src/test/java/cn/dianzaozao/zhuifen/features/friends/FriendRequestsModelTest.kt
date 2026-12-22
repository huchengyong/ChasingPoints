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
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 好友申请模型单测，1:1 对齐 iOS `FriendRequestsModelTests.swift`。 */
class FriendRequestsModelTest {
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun makeModel(): Triple<FriendRequestsModel, ActivityStore, SessionStore> {
        server.stub("GET", "/api/user/bootstrap", StubHttpServer.json(FriendFixtures.bootstrapJson(0)))
        val session = FriendFixtures.makeSignedInSession(server)
        val activity = ActivityStore(session)
        return Triple(FriendRequestsModel(session = session, activity = activity), activity, session)
    }

    @Test
    fun firstShowLoadsRequestsAndSyncsPendingCount() = runBlocking(Dispatchers.Default) {
        val (model, activity, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/requests",
            StubHttpServer.json(
                FriendFixtures.requestListJson(
                    listOf(
                        FriendFixtures.requestObj(id = 9L, fromUserId = 52L, nickname = "球友 A"),
                        FriendFixtures.requestObj(id = 10L, fromUserId = 53L, nickname = "球友 B", message = "一起打球"),
                    ),
                ),
            ),
        )

        model.onAppear()

        assertEquals(listOf(9L, 10L), model.items.map { it.id })
        assertEquals(FriendRequestsModel.Phase.Loaded, model.phase)
        assertEquals(2, activity.state.value.pendingFriendRequestCount)
        assertEquals(0, model.statusOf(model.items[0]))
        assertEquals("1", server.requests("/api/friend/requests").first().query["page"])
    }

    @Test
    fun acceptOverridesStatusAndDecrementsPending() = runBlocking(Dispatchers.Default) {
        val (model, activity, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/requests",
            StubHttpServer.json(
                FriendFixtures.requestListJson(
                    listOf(
                        FriendFixtures.requestObj(id = 9L, fromUserId = 52L),
                        FriendFixtures.requestObj(id = 10L, fromUserId = 53L),
                    ),
                ),
            ),
        )
        server.stub("POST", "/api/friend/accept", StubHttpServer.json(JSONObject().put("success", true).toString()))
        model.onAppear()
        val dirtyBefore = activity.state.value.dirtySeq

        val outcome = model.accept(model.items[0])

        assertEquals(FriendActionOutcome.Success, outcome)
        assertEquals(1, model.statusOf(model.items[0]))
        assertEquals(1, activity.state.value.pendingFriendRequestCount)
        assertTrue(activity.state.value.dirtySeq > dirtyBefore)
        assertEquals(9L, server.requests("/api/friend/accept").first().bodyJson.optLong("request_id"))
    }

    @Test
    fun rejectOverridesStatusAndDecrementsPending() = runBlocking(Dispatchers.Default) {
        val (model, activity, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/requests",
            StubHttpServer.json(FriendFixtures.requestListJson(listOf(FriendFixtures.requestObj(id = 9L, fromUserId = 52L)))),
        )
        server.stub("POST", "/api/friend/reject", StubHttpServer.json(JSONObject().put("success", true).toString()))
        model.onAppear()

        val outcome = model.reject(model.items[0])

        assertEquals(FriendActionOutcome.Success, outcome)
        assertEquals(2, model.statusOf(model.items[0]))
        assertEquals(0, activity.state.value.pendingFriendRequestCount)
        assertEquals(9L, server.requests("/api/friend/reject").first().bodyJson.optLong("request_id"))
    }

    @Test
    fun rejectAndBlacklistRemovesRequest() = runBlocking(Dispatchers.Default) {
        val (model, activity, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/requests",
            StubHttpServer.json(
                FriendFixtures.requestListJson(
                    listOf(
                        FriendFixtures.requestObj(id = 9L, fromUserId = 52L),
                        FriendFixtures.requestObj(id = 10L, fromUserId = 53L),
                    ),
                ),
            ),
        )
        server.stub("POST", "/api/friend/blacklist", StubHttpServer.json(JSONObject().put("success", true).toString()))
        model.onAppear()

        val outcome = model.rejectAndBlacklist(model.items[0])

        assertEquals(FriendActionOutcome.Success, outcome)
        assertEquals(listOf(10L), model.items.map { it.id })
        assertEquals(1, activity.state.value.pendingFriendRequestCount)
        assertEquals(52L, server.requests("/api/friend/blacklist").first().bodyJson.optLong("friend_user_id"))
    }

    @Test
    fun failedActionKeepsStatusAndCount() = runBlocking(Dispatchers.Default) {
        val (model, activity, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/requests",
            StubHttpServer.json(FriendFixtures.requestListJson(listOf(FriendFixtures.requestObj(id = 9L, fromUserId = 52L)))),
        )
        server.stub(
            "POST",
            "/api/friend/accept",
            StubHttpServer.json(JSONObject().put("success", false).put("message", "操作失败").toString()),
        )
        model.onAppear()

        val outcome = model.accept(model.items[0])

        assertEquals(FriendActionOutcome.Failure("操作失败"), outcome)
        assertEquals(0, model.statusOf(model.items[0]))
        assertEquals(1, activity.state.value.pendingFriendRequestCount)
    }

    @Test
    fun secondActionWhileFirstIsInFlightIsRejected() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/requests",
            StubHttpServer.json(FriendFixtures.requestListJson(listOf(FriendFixtures.requestObj(id = 9L, fromUserId = 52L)))),
        )
        val gate = CountDownLatch(1)
        server.stub("POST", "/api/friend/accept") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(JSONObject().put("success", true).toString())
        }
        model.onAppear()
        val request = model.items[0]

        val first = async { model.accept(request) }
        waitUntil { model.isBusy(request) }
        val second = model.accept(request)
        gate.countDown()
        val firstOutcome = first.await()

        assertEquals(FriendActionOutcome.Success, firstOutcome)
        assertEquals(FriendActionOutcome.Failure("操作失败"), second)
        assertEquals("同一张卡片同时只允许一个操作", 1, server.requestCount("/api/friend/accept"))
        assertFalse(model.isBusy(request))
    }

    @Test
    fun emptyListShowsEmptyPhase() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub("GET", "/api/friend/requests", StubHttpServer.json(FriendFixtures.requestListJson(emptyList())))

        model.onAppear()

        assertEquals(FriendRequestsModel.Phase.Empty, model.phase)
        assertFalse(model.hasMore)
    }

    @Test
    fun failureCanBeRetried() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/friend/requests") {
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.raw("down", status = 503)
            } else {
                StubHttpServer.json(FriendFixtures.requestListJson(listOf(FriendFixtures.requestObj(id = 9L, fromUserId = 52L))))
            }
        }

        model.onAppear()
        if (model.phase !is FriendRequestsModel.Phase.Failed) {
            return@runBlocking fail("首次应失败：${model.phase}")
        }

        model.retry()

        assertEquals(FriendRequestsModel.Phase.Loaded, model.phase)
        assertEquals(1, model.items.size)
    }

    @Test
    fun loadMoreAppendsNextPage() = runBlocking(Dispatchers.Default) {
        val (model, _, _) = makeModel()
        server.stub("GET", "/api/friend/requests") { request ->
            val page = request.query["page"]?.toIntOrNull() ?: 1
            val ids = if (page == 1) (1..20) else (21..25)
            val items = ids.map { FriendFixtures.requestObj(id = it.toLong(), fromUserId = (it + 100).toLong()) }
            StubHttpServer.json(FriendFixtures.requestListJson(items, total = 25))
        }
        model.onAppear()
        assertTrue(model.hasMore)

        model.loadMore()

        assertEquals(25, model.items.size)
        assertFalse(model.hasMore)
    }

    @Test
    fun switchingAccountClearsOverlayAndDropsLateResponse() = runBlocking(Dispatchers.Default) {
        val (model, _, session) = makeModel()
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/friend/requests") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(FriendFixtures.requestListJson(listOf(FriendFixtures.requestObj(id = 9L, fromUserId = 52L))))
        }

        val load = async { model.onAppear() }
        waitUntil { server.requestCount("/api/friend/requests") == 1 }
        session.logout()
        model.identityChanged()
        gate.countDown()
        load.await()

        assertTrue("退出后迟到的申请不得写入", model.items.isEmpty())
        assertTrue(model.statusOverrides.isEmpty())
        assertTrue(model.removedIds.isEmpty())
    }

    @Test
    fun guestModelNeverRequests() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeGuestSession(server)
        val activity = ActivityStore(session)
        val model = FriendRequestsModel(session = session, activity = activity)

        model.onAppear()

        assertEquals(FriendRequestsModel.Phase.Idle, model.phase)
        assertEquals(0, server.requestCount("/api/friend/requests"))
    }

    @Test
    fun preloadedModelDoesNotRequestNetwork() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        val activity = ActivityStore(session)
        val model = FriendRequestsModel.preloaded(
            session = session,
            activity = activity,
            items = listOf(FriendRequestInfo(id = 9L, fromUserId = 52L, nickname = "球友 A")),
        )

        model.onAppear()

        assertEquals(0, server.requestCount("/api/friend/requests"))
        assertEquals(FriendRequestsModel.Phase.Loaded, model.phase)
    }
}
