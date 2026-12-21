package cn.dianzaozao.zhuifen.features.rules

import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** 规则百科接口单测，1:1 对齐 iOS `RulesAPITests.swift`。 */
class RulesApiTest {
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
    fun contentSendsCategoryAndContentTypeAsGuest() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub(
            "GET",
            "/api/rules/content",
            StubHttpServer.json("""{"success":true,"list":[{"id":1,"title":"开球","content":"正文","sort_order":1}]}"""),
        )

        val items = RulesApi(session).content(category = "nine_ball", type = RuleContentType.FOUL)

        assertEquals(
            listOf(RuleContentItem(id = 1L, title = "开球", content = "正文", sortOrder = 1)),
            items,
        )
        val request = server.requests("/api/rules/content").first()
        assertEquals("nine_ball", request.query["category"])
        assertEquals("foul", request.query["content_type"])
        assertNull("访客请求不带 Authorization", request.bearerToken)
    }

    @Test
    fun contentSkipsRequestWhenCategoryIsBlank() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()

        val items = RulesApi(session).content(category = "   ", type = RuleContentType.RULE)

        assertTrue(items.isEmpty())
        assertEquals(0, server.requestCount("/api/rules/content"))
    }

    @Test
    fun glossaryReadsListAsGuestAndToleratesNullCategory() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub(
            "GET",
            "/api/rules/glossary",
            StubHttpServer.json(
                """{"success":true,"list":[{"id":2,"title":"定杆","content":"Stun","category":"snooker"},{"id":3,"title":"自由球","content":"Free Ball","category":null}]}""",
            ),
        )

        val items = RulesApi(session).glossary()

        assertEquals(
            listOf(
                GlossaryItem(id = 2L, title = "定杆", content = "Stun", category = "snooker"),
                GlossaryItem(id = 3L, title = "自由球", content = "Free Ball", category = ""),
            ),
            items,
        )
        val request = server.requests("/api/rules/glossary").first()
        assertEquals("/api/rules/glossary", request.path)
        assertNull("访客请求不带 Authorization", request.bearerToken)
    }

    @Test
    fun searchEncodesChineseKeywordAsGuest() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub(
            "GET",
            "/api/rules/search",
            StubHttpServer.json("""{"success":true,"list":[{"id":3,"title":"九球 规则","content":"正文","sort_order":1}]}"""),
        )

        val items = RulesApi(session).search(keyword = "九球 规则")

        assertEquals(listOf(3L), items.map { it.id })
        val request = server.requests("/api/rules/search").first()
        assertEquals("九球 规则", request.query["keyword"])
        assertNull("访客请求不带 Authorization", request.bearerToken)
    }

    @Test
    fun businessFailureThrows() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()
        server.stub(
            "GET",
            "/api/rules/search",
            StubHttpServer.json("""{"success":false,"message":"搜索规则失败"}"""),
        )

        try {
            RulesApi(session).search(keyword = "开球")
            fail("success=false 应当抛错")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, error.kind)
            assertEquals("搜索规则失败", error.message)
        }
    }

    @Test
    fun blankKeywordSkipsRequest() = runBlocking(Dispatchers.Default) {
        val session = makeGuestSession()

        val items = RulesApi(session).search(keyword = "   ")

        assertTrue(items.isEmpty())
        assertEquals(0, server.requestCount("/api/rules/search"))
    }

    private fun makeGuestSession(): SessionStore =
        server.makeSession(credentialStore = InMemoryCredentialStore())
}
