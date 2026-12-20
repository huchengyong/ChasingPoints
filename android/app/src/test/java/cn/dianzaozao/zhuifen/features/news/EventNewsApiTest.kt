package cn.dianzaozao.zhuifen.features.news

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 赛讯接口测试，对齐 iOS `EventNewsAPITests.swift`。 */
class EventNewsApiTest {
    private fun makeSession(server: StubHttpServer, signedIn: Boolean = true): SessionStore {
        val store = if (signedIn) {
            InMemoryCredentialStore(AuthFixtures.credentials())
        } else {
            InMemoryCredentialStore()
        }
        return server.makeSession(credentialStore = store)
    }

    @Test
    fun pickEventNewsViewPayloadOnlyAcceptsCanonicalEventNewsField() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = makeSession(server)
            server.stub(
                "GET",
                "/api/event-news/view",
                StubHttpServer.json(
                    EventNewsTestFixtures.viewResponseJson(
                        eventNews = EventNewsTestFixtures.eventNewsJson(id = 18L, title = "赛事详情"),
                        tournament = EventNewsTestFixtures.tournamentJson(id = 3L, name = "赛事实体"),
                        matches = listOf(EventNewsTestFixtures.matchJson(id = 88L)),
                    ),
                ),
            )

            val view = EventNewsApi(session).view(eventId = 18L)

            assertEquals(18L, view.eventNews?.id)
            assertEquals("赛事详情", view.eventNews?.title)
            assertEquals(3L, view.tournament?.id)
            assertEquals("赛事实体", view.tournament?.name)
            assertEquals(listOf(88L), view.matches.map { it.id })
            assertEquals(view, view.pickedPayload)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun pickEventNewsViewPayloadIgnoresMissingEventNewsPayload() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = makeSession(server)
            server.stub(
                "GET",
                "/api/event-news/view",
                StubHttpServer.json("""{"success":true,"event_news":null,"event":{"id":99,"title":"旧字段"},"matches":[]}"""),
            )

            val view = EventNewsApi(session).view(eventId = 18L)

            assertNull(view.eventNews)
            assertNull(view.pickedPayload)
            assertNull(view.tournament)
            assertTrue(view.matches.isEmpty())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun listSendsOnlyPagingParamsWhenFilterIsEmpty() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = makeSession(server)
            server.stub("GET", "/api/event-news/list", StubHttpServer.json(EventNewsTestFixtures.listResponseJson()))

            EventNewsApi(session).list(filter = EventNewsFilter(), page = 1, pageSize = 10)

            assertEquals(
                mapOf("page" to "1", "page_size" to "10"),
                server.requests("/api/event-news/list").first().query,
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun listSendsDateRangeInsteadOfYearAndOptionalFilters() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = makeSession(server)
            server.stub(
                "GET",
                "/api/event-news/list",
                StubHttpServer.json(EventNewsTestFixtures.listResponseJson(total = 0, list = emptyList())),
            )

            EventNewsApi(session).list(
                filter = EventNewsFilter(
                    year = 2026,
                    from = "2026-01-01",
                    to = "2026-04-30",
                    gameType = 1,
                    status = 2,
                    city = " 深圳 ",
                ),
                page = 2,
                pageSize = 20,
            )

            assertEquals(
                mapOf(
                    "page" to "2",
                    "page_size" to "20",
                    "from" to "2026-01-01",
                    "to" to "2026-04-30",
                    "game_type" to "1",
                    "status" to "2",
                    "city" to "深圳",
                ),
                server.requests("/api/event-news/list").first().query,
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun listOmitsNegativeStatusAndZeroGameType() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = makeSession(server)
            server.stub("GET", "/api/event-news/list", StubHttpServer.json(EventNewsTestFixtures.listResponseJson()))

            EventNewsApi(session).list(
                filter = EventNewsFilter(year = 2025, gameType = 0, status = -1),
                page = 1,
                pageSize = 10,
            )

            assertEquals(
                mapOf("page" to "1", "page_size" to "10", "year" to "2025"),
                server.requests("/api/event-news/list").first().query,
            )
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun listReturnsItemsAndTotal() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = makeSession(server)
            server.stub(
                "GET",
                "/api/event-news/list",
                StubHttpServer.json(
                    EventNewsTestFixtures.listResponseJson(
                        total = 2,
                        list = listOf(
                            EventNewsTestFixtures.eventNewsJson(id = 1L),
                            EventNewsTestFixtures.eventNewsJson(id = 2L),
                        ),
                    ),
                ),
            )

            val page = EventNewsApi(session).list(
                filter = EventNewsFilter(year = 2026),
                page = 1,
                pageSize = 10,
            )

            assertEquals(2, page.total)
            assertEquals(listOf(1L, 2L), page.items.map { it.id })
            assertNull(page.items.first().startTime)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun listByGuestSendsNoAuthorizationHeader() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = makeSession(server, signedIn = false)
            server.stub("GET", "/api/event-news/list", StubHttpServer.json(EventNewsTestFixtures.listResponseJson()))

            EventNewsApi(session).list(filter = EventNewsFilter(), page = 1, pageSize = 10)

            assertNull(server.requests("/api/event-news/list").first().bearerToken)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun listBySignedInUserReusesSessionToken() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = makeSession(server, signedIn = true)
            server.stub("GET", "/api/event-news/list", StubHttpServer.json(EventNewsTestFixtures.listResponseJson()))

            EventNewsApi(session).list(filter = EventNewsFilter(), page = 1, pageSize = 10)

            assertEquals(AuthFixtures.OLD_ACCESS, server.requests("/api/event-news/list").first().bearerToken)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun listThrowsOnBusinessFailure() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = makeSession(server)
            server.stub(
                "GET",
                "/api/event-news/list",
                StubHttpServer.json("""{"success":false,"message":"读取失败"}"""),
            )

            try {
                EventNewsApi(session).list(filter = EventNewsFilter(), page = 1, pageSize = 10)
                fail("success=false 应当抛错")
            } catch (error: ApiError) {
                assertEquals(ApiError.Kind.BUSINESS, error.kind)
                assertEquals("读取失败", error.message)
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun viewSendsEventIdQueryParam() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = makeSession(server)
            server.stub("GET", "/api/event-news/view", StubHttpServer.json(EventNewsTestFixtures.viewResponseJson()))

            EventNewsApi(session).view(eventId = 18L)

            assertEquals(mapOf("event_id" to "18"), server.requests("/api/event-news/view").first().query)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun viewAcceptsEmptyMatchesArray() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = makeSession(server)
            server.stub(
                "GET",
                "/api/event-news/view",
                StubHttpServer.json(EventNewsTestFixtures.viewResponseJson(matches = emptyList())),
            )

            val view = EventNewsApi(session).view(eventId = 18L)

            assertTrue(view.matches.isEmpty())
            assertNotNull(view.eventNews)
            assertNotNull(view.pickedPayload)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun viewUnwrapsNestedDataPayload() = runBlocking(Dispatchers.Default) {
        val server = StubHttpServer()
        try {
            val session = makeSession(server)
            val wrapped = JSONObject().apply {
                put("success", true)
                put("data", JSONObject(EventNewsTestFixtures.viewResponseJson(matches = emptyList())))
            }.toString()
            server.stub("GET", "/api/event-news/view", StubHttpServer.json(wrapped))

            val view = EventNewsApi(session).view(eventId = 18L)

            assertEquals(18L, view.eventNews?.id)
            assertTrue(view.matches.isEmpty())
        } finally {
            server.shutdown()
        }
    }
}
