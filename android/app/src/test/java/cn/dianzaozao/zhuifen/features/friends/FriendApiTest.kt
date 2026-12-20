package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.core.StubHttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 好友接口门面单测，1:1 对齐 iOS `FriendAPITests.swift`。 */
class FriendApiTest {
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun listUsesPagedQuery() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/friend/list",
            StubHttpServer.json(
                FriendFixtures.friendListJson(
                    listOf(FriendFixtures.friendObj(id = 1L, userId = 18L, nickname = "球友 A")),
                    total = 1,
                ),
            ),
        )
        val api = FriendApi(session)

        val response = api.list(page = 2)

        assertEquals(listOf(18L), response.list?.map { it.friendUserId })
        assertEquals(
            mapOf("page" to "2", "page_size" to "20"),
            server.requests("/api/friend/list").first().query,
        )
    }

    @Test
    fun requestsAndBlacklistUseDedicatedPaths() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/friend/requests",
            StubHttpServer.json(
                FriendFixtures.requestListJson(listOf(FriendFixtures.requestObj(id = 9L, fromUserId = 52L))),
            ),
        )
        server.stub(
            "GET",
            "/api/friend/blacklist/list",
            StubHttpServer.json(
                FriendFixtures.blacklistListJson(listOf(FriendFixtures.blacklistObj(userId = 66L))),
            ),
        )
        val api = FriendApi(session)

        val requests = api.requests(page = 1)
        val blacklist = api.blacklist(page = 1)

        assertEquals(52L, requests.list?.firstOrNull()?.applicantUserId)
        assertEquals(66L, blacklist.list?.firstOrNull()?.friendUserId)
        assertEquals("20", server.requests("/api/friend/requests").first().query["page_size"])
        assertEquals("1", server.requests("/api/friend/blacklist/list").first().query["page"])
    }

    @Test
    fun searchOnlySendsKeyword() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/friend/search",
            StubHttpServer.json(
                FriendFixtures.searchListJson(
                    listOf(FriendFixtures.searchItemObj(userId = 5L, hasPendingRequest = true)),
                ),
            ),
        )
        val api = FriendApi(session)

        val response = api.search(keyword = "阿杰")

        assertEquals(true, response.list?.firstOrNull()?.hasPendingRequest)
        assertEquals(mapOf("keyword" to "阿杰"), server.requests("/api/friend/search").first().query)
    }

    @Test
    fun writeRequestsSendContractBodies() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        val paths = listOf(
            "/api/friend/request",
            "/api/friend/accept",
            "/api/friend/reject",
            "/api/friend/delete",
            "/api/friend/blacklist",
            "/api/friend/unblacklist",
        )
        for (path in paths) {
            server.stub(
                "POST",
                path,
                StubHttpServer.json(JSONObject().put("success", true).put("message", "ok").toString()),
            )
        }
        val api = FriendApi(session)

        api.sendRequest(toUserId = 8L)
        api.accept(requestId = 3L)
        api.reject(requestId = 4L)
        api.delete(friendUserId = 5L)
        api.addToBlacklist(friendUserId = 6L)
        api.removeFromBlacklist(friendUserId = 7L)

        assertEquals(8L, server.requests("/api/friend/request").first().bodyJson.optLong("to_user_id"))
        assertEquals("", server.requests("/api/friend/request").first().bodyJson.optString("message"))
        assertEquals(3L, server.requests("/api/friend/accept").first().bodyJson.optLong("request_id"))
        assertEquals(4L, server.requests("/api/friend/reject").first().bodyJson.optLong("request_id"))
        assertEquals(5L, server.requests("/api/friend/delete").first().bodyJson.optLong("friend_user_id"))
        assertEquals(6L, server.requests("/api/friend/blacklist").first().bodyJson.optLong("friend_user_id"))
        assertEquals(7L, server.requests("/api/friend/unblacklist").first().bodyJson.optLong("friend_user_id"))
    }

    @Test
    fun businessFailureSurfacesServerMessage() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        server.stub(
            "POST",
            "/api/friend/request",
            StubHttpServer.json(JSONObject().put("success", false).put("message", "对方已是你的好友").toString()),
        )
        val api = FriendApi(session)

        try {
            api.sendRequest(toUserId = 8L)
            fail("业务失败应抛错")
        } catch (error: Throwable) {
            assertEquals("对方已是你的好友", error.message)
        }
    }

    @Test
    fun homepageReusesTargetModeOpponentList() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/opponent/list",
            StubHttpServer.json(
                FriendFixtures.opponentListJson(
                    items = listOf(
                        FriendFixtures.opponentObj(id = 18L, totalMatches = 5, lastMatchAt = "2026-10-08 18:30:00"),
                        FriendFixtures.opponentObj(id = 19L, totalMatches = 4),
                    ),
                    totalOpponents = 2,
                    totalMatches = 0,
                    totalWins = 9,
                    total = 2L,
                ),
            ),
        )
        val api = FriendApi(session)

        val data = api.homepage(userId = 52L)

        assertEquals(9, data.totalMatches)
        assertEquals(9, data.totalWins)
        assertEquals("2026-10-08 18:30:00", data.lastMatchAt)
        assertFalse(data.hidden)
        assertEquals(listOf(18L, 19L), data.opponents.map { it.id })
        assertEquals(
            mapOf("page" to "1", "page_size" to "100", "keyword" to "", "target_user_id" to "52"),
            server.requests("/api/opponent/list").first().query,
        )
    }

    @Test
    fun homepageMapsHiddenResponseToEmptyList() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        server.stub(
            "GET",
            "/api/opponent/list",
            StubHttpServer.json(
                FriendFixtures.opponentListJson(
                    items = listOf(FriendFixtures.opponentObj(id = 18L)),
                    total = 1L,
                    hidden = true,
                    message = "对方已隐藏战绩",
                ),
            ),
        )
        val api = FriendApi(session)

        val data = api.homepage(userId = 52L)

        assertTrue(data.hidden)
        assertTrue("隐藏战绩不展示列表", data.opponents.isEmpty())
    }

    @Test
    fun homepageRejectsMissingUserIdWithoutRequest() = runBlocking(Dispatchers.Default) {
        val session = FriendFixtures.makeSignedInSession(server)
        val api = FriendApi(session)

        try {
            api.homepage(userId = 0L)
            fail("缺少目标用户应抛错")
        } catch (error: Throwable) {
            assertEquals("好友信息异常，请返回好友列表后重试。", error.message)
        }
        assertEquals(0, server.requestCount("/api/opponent/list"))
    }
}
