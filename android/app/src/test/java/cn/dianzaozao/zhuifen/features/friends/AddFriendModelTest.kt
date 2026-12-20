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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 添加好友模型单测，1:1 对齐 iOS `AddFriendModelTests.swift`。 */
class AddFriendModelTest {
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun makeModel(): Pair<AddFriendModel, SessionStore> {
        val session = FriendFixtures.makeSignedInSession(server)
        return AddFriendModel(session = session) to session
    }

    @Test
    fun emptyKeywordShowsNoticeWithoutRequest() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()

        model.keyword = "   "
        model.search()

        assertEquals("请输入搜索内容", model.notice)
        assertFalse(model.hasSearched)
        assertEquals(0, server.requestCount("/api/friend/search"))
    }

    @Test
    fun searchMapsStatusesAndSendsOnlyKeyword() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/search",
            StubHttpServer.json(
                FriendFixtures.searchListJson(
                    listOf(
                        FriendFixtures.searchItemObj(userId = 1L, nickname = "球友 A", isFriend = true),
                        FriendFixtures.searchItemObj(userId = 2L, nickname = "球友 B", hasPendingRequest = true),
                        FriendFixtures.searchItemObj(userId = 3L, nickname = "球友 C"),
                    ),
                ),
            ),
        )

        model.keyword = "  阿杰  "
        model.search()

        assertEquals(AddFriendModel.Phase.Loaded, model.phase)
        assertEquals(listOf(1L, 2L, 3L), model.results.map { it.userId })
        assertEquals(FriendSearchStatus.FRIEND, model.statusOf(model.results[0]))
        assertEquals(FriendSearchStatus.PENDING, model.statusOf(model.results[1]))
        assertEquals(FriendSearchStatus.ADDABLE, model.statusOf(model.results[2]))
        assertEquals(mapOf("keyword" to "阿杰"), server.requests("/api/friend/search").first().query)
    }

    @Test
    fun emptySearchResultShowsEmpty() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        server.stub("GET", "/api/friend/search", StubHttpServer.json(FriendFixtures.searchListJson(emptyList())))

        model.keyword = "不存在"
        model.search()

        assertEquals(AddFriendModel.Phase.Empty, model.phase)
        assertTrue(model.hasSearched)
    }

    @Test
    fun searchFailureCanBeRetried() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        val attempts = AtomicInteger(0)
        server.stub("GET", "/api/friend/search") {
            if (attempts.incrementAndGet() == 1) {
                StubHttpServer.raw("down", status = 503)
            } else {
                StubHttpServer.json(FriendFixtures.searchListJson(listOf(FriendFixtures.searchItemObj(userId = 3L))))
            }
        }
        model.keyword = "阿杰"

        model.search()
        if (model.phase !is AddFriendModel.Phase.Failed) {
            return@runBlocking fail("首次应失败：${model.phase}")
        }
        assertNotNull(model.failure)

        model.retry()

        assertEquals(AddFriendModel.Phase.Loaded, model.phase)
        assertEquals(listOf(3L), model.results.map { it.userId })
    }

    @Test
    fun sendRequestMarksItemPending() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/search",
            StubHttpServer.json(FriendFixtures.searchListJson(listOf(FriendFixtures.searchItemObj(userId = 3L)))),
        )
        server.stub("POST", "/api/friend/request", StubHttpServer.json(JSONObject().put("success", true).toString()))
        model.keyword = "阿杰"
        model.search()

        val outcome = model.sendRequest(model.results[0])

        assertEquals(FriendActionOutcome.Success, outcome)
        assertEquals(FriendSearchStatus.PENDING, model.statusOf(model.results[0]))
        assertEquals(3L, server.requests("/api/friend/request").first().bodyJson.optLong("to_user_id"))
        assertFalse(model.isBusy(model.results[0]))
    }

    @Test
    fun sendRequestFailureSurfacesServerMessage() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/search",
            StubHttpServer.json(FriendFixtures.searchListJson(listOf(FriendFixtures.searchItemObj(userId = 3L)))),
        )
        server.stub(
            "POST",
            "/api/friend/request",
            StubHttpServer.json(JSONObject().put("success", false).put("message", "对方已是你的好友").toString()),
        )
        model.keyword = "阿杰"
        model.search()

        val outcome = model.sendRequest(model.results[0])

        assertEquals(FriendActionOutcome.Failure("对方已是你的好友"), outcome)
        assertEquals(FriendSearchStatus.ADDABLE, model.statusOf(model.results[0]))
    }

    @Test
    fun clearInvalidatesLateSearchResponse() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/friend/search") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(FriendFixtures.searchListJson(listOf(FriendFixtures.searchItemObj(userId = 3L))))
        }
        model.keyword = "阿杰"

        val searchJob = async { model.search() }
        waitUntil { server.requestCount("/api/friend/search") == 1 }
        model.clear()
        gate.countDown()
        searchJob.await()

        assertTrue("清空后迟到的搜索结果不得写回", model.results.isEmpty())
        assertEquals(AddFriendModel.Phase.Idle, model.phase)
    }

    @Test
    fun guestSearchFailsWithoutRequest() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeGuestSession(server)
        val model = AddFriendModel(session = session)
        model.keyword = "阿杰"

        model.search()

        if (model.phase !is AddFriendModel.Phase.Failed) {
            return@runBlocking fail("未登录不应发起搜索：${model.phase}")
        }
        assertEquals(0, server.requestCount("/api/friend/search"))
    }

    @Test
    fun clearResetsSearchState() = runBlocking(Dispatchers.Default) {
        val (model, _) = makeModel()
        server.stub(
            "GET",
            "/api/friend/search",
            StubHttpServer.json(FriendFixtures.searchListJson(listOf(FriendFixtures.searchItemObj(userId = 3L)))),
        )
        model.keyword = "阿杰"
        model.search()

        model.clear()

        assertEquals("", model.keyword)
        assertFalse(model.hasSearched)
        assertTrue(model.results.isEmpty())
        assertEquals(AddFriendModel.Phase.Idle, model.phase)
    }

    @Test
    fun preloadedModelExposesResultsImmediately() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        val model = AddFriendModel.preloaded(
            session = session,
            keyword = "球友",
            results = listOf(SearchUserItem(userId = 3L, nickname = "球友 C")),
        )

        assertEquals(AddFriendModel.Phase.Loaded, model.phase)
        assertEquals(1, model.results.size)
        assertEquals(0, server.requestCount("/api/friend/search"))
    }
}
