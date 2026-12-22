package cn.dianzaozao.zhuifen.features.friends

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

/** 黑名单模型单测，1:1 对齐 iOS `BlacklistModelTests.swift`。 */
class BlacklistModelTest {
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun makeModel(): Pair<BlacklistModel, SessionStore> {
        val session = FriendFixtures.makeSignedInSession(server)
        return BlacklistModel(session = session) to session
    }

    @Test
    fun firstShowLoadsBlacklist() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/blacklist/list",
            StubHttpServer.json(
                FriendFixtures.blacklistListJson(
                    listOf(
                        FriendFixtures.blacklistObj(userId = 66L, nickname = "球友 A"),
                        FriendFixtures.blacklistObj(userId = 67L, nickname = "球友 B"),
                    ),
                ),
            ),
        )

        model.onAppear()

        assertEquals(listOf(66L, 67L), model.items.map { it.friendUserId })
        assertEquals(BlacklistModel.Phase.Loaded, model.phase)
        assertEquals("20", server.requests("/api/friend/blacklist/list").first().query["page_size"])
    }

    @Test
    fun removeSuccessDropsItem() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/blacklist/list",
            StubHttpServer.json(FriendFixtures.blacklistListJson(listOf(FriendFixtures.blacklistObj(userId = 66L)))),
        )
        server.stub("POST", "/api/friend/unblacklist", StubHttpServer.json(JSONObject().put("success", true).toString()))
        model.onAppear()

        val outcome = model.remove(model.items[0])

        assertEquals(FriendActionOutcome.Success, outcome)
        assertTrue(model.items.isEmpty())
        assertEquals(BlacklistModel.Phase.Empty, model.phase)
        assertEquals(66L, server.requests("/api/friend/unblacklist").first().bodyJson.optLong("friend_user_id"))
        assertTrue(model.busyIds.isEmpty())
    }

    @Test
    fun removeFailureKeepsItem() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/blacklist/list",
            StubHttpServer.json(FriendFixtures.blacklistListJson(listOf(FriendFixtures.blacklistObj(userId = 66L)))),
        )
        server.stub(
            "POST",
            "/api/friend/unblacklist",
            StubHttpServer.json(JSONObject().put("success", false).put("message", "操作失败").toString()),
        )
        model.onAppear()

        val outcome = model.remove(model.items[0])

        assertEquals(FriendActionOutcome.Failure("操作失败"), outcome)
        assertEquals(1, model.items.size)
    }

    @Test
    fun emptyListShowsEmptyPhase() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        server.stub("GET", "/api/friend/blacklist/list", StubHttpServer.json(FriendFixtures.blacklistListJson(emptyList())))

        model.onAppear()

        assertEquals(BlacklistModel.Phase.Empty, model.phase)
        assertFalse(model.hasMore)
    }

    @Test
    fun failureCanBeRetried() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/friend/blacklist/list") {
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.raw("down", status = 503)
            } else {
                StubHttpServer.json(FriendFixtures.blacklistListJson(listOf(FriendFixtures.blacklistObj(userId = 66L))))
            }
        }

        model.onAppear()
        if (model.phase !is BlacklistModel.Phase.Failed) {
            return@runBlocking fail("首次应失败：${model.phase}")
        }

        model.retry()

        assertEquals(BlacklistModel.Phase.Loaded, model.phase)
        assertEquals(1, model.items.size)
    }

    @Test
    fun loadMoreAppendsNextPage() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        server.stub("GET", "/api/friend/blacklist/list") { request ->
            val page = request.query["page"]?.toIntOrNull() ?: 1
            val ids = if (page == 1) (1..20) else (21..25)
            val items = ids.map { FriendFixtures.blacklistObj(userId = it.toLong()) }
            StubHttpServer.json(FriendFixtures.blacklistListJson(items, total = 25))
        }
        model.onAppear()
        assertTrue(model.hasMore)

        model.loadMore()

        assertEquals(25, model.items.size)
        assertFalse(model.hasMore)
    }

    @Test
    fun switchingAccountDropsLateResponse() = runBlocking(Dispatchers.Default) {
        val (model, session) = makeModel()
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/friend/blacklist/list") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(FriendFixtures.blacklistListJson(listOf(FriendFixtures.blacklistObj(userId = 66L))))
        }

        val load = async { model.onAppear() }
        waitUntil { server.requestCount("/api/friend/blacklist/list") == 1 }
        session.logout()
        model.identityChanged()
        gate.countDown()
        load.await()

        assertTrue("退出后迟到的黑名单不得写入", model.items.isEmpty())
        assertEquals(BlacklistModel.Phase.Idle, model.phase)
    }

    @Test
    fun guestModelNeverRequests() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeGuestSession(server)
        val model = BlacklistModel(session = session)

        model.onAppear()

        assertEquals(BlacklistModel.Phase.Idle, model.phase)
        assertEquals(0, server.requestCount("/api/friend/blacklist/list"))
    }

    @Test
    fun preloadedModelDoesNotRequestNetwork() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        val model = BlacklistModel.preloaded(
            session = session,
            items = listOf(FriendBlacklistItem(userId = 66L, nickname = "球友 A")),
        )

        model.onAppear()

        assertEquals(0, server.requestCount("/api/friend/blacklist/list"))
        assertEquals(BlacklistModel.Phase.Loaded, model.phase)
    }
}
