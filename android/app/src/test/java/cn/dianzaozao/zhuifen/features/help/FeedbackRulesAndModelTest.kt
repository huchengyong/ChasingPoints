package cn.dianzaozao.zhuifen.features.help

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.waitUntil
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FeedbackRulesAndModelTest {
    private lateinit var server: StubHttpServer

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun makeSignedInSession(): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))
        session.restore()
        return session
    }

    @Test
    fun categoryNormalizationAndPayloadTrimmingMatchRules() {
        assertEquals(FeedbackCategory.COMPLAINT, FeedbackCategory.normalized("complaint"))
        assertEquals(FeedbackCategory.REPORT, FeedbackCategory.normalized("report"))
        assertEquals(FeedbackCategory.FEEDBACK, FeedbackCategory.normalized("unknown"))
        assertEquals(FeedbackCategory.FEEDBACK, FeedbackCategory.normalized(""))

        assertEquals(listOf("feedback", "complaint", "report"), FeedbackCategory.entries.map { it.rawValue })
        assertTrue(FeedbackCategory.entries.any { it.label.contains("投诉") })
        assertTrue(FeedbackCategory.entries.any { it.label.contains("举报") })

        val payload = FeedbackRules.payload(
            category = FeedbackCategory.COMPLAINT,
            content = "  对处理结果有异议  ",
            contact = "  13800000000  ",
        )
        assertEquals(
            FeedbackTicketPayload(
                source = "app",
                category = "complaint",
                content = "对处理结果有异议",
                contact = "13800000000",
            ),
            payload,
        )
    }

    @Test
    fun emptyContentIsRejectedWithoutRequest() = runBlocking(Dispatchers.Default) {
        val session = server.makeSession(credentialStore = InMemoryCredentialStore())
        val model = FeedbackModel(session = session)

        val outcome = model.submit()

        assertEquals(FeedbackModel.Outcome.Validation("请输入投诉举报或反馈内容"), outcome)
        assertEquals("请输入投诉举报或反馈内容", model.state.value.validationMessage)
        assertEquals(0, server.requestCount("/api/feedback/create"))
        assertEquals(0, server.requestCount("/api/user/feedback/create"))
    }

    @Test
    fun signedInSubmissionUsesUserEndpointAndResetsForm() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub("POST", "/api/user/feedback/create", StubHttpServer.json("""{"success":true,"ticket_id":12}"""))
        val model = FeedbackModel(session = session)
        model.selectCategory(FeedbackCategory.COMPLAINT)
        model.updateContent("  对处理结果有异议  ")
        model.updateContact("  13800000000  ")

        val outcome = model.submit()

        assertEquals(FeedbackModel.Outcome.Success, outcome)
        assertEquals("", model.state.value.content)
        assertEquals("", model.state.value.contact)
        assertEquals(FeedbackCategory.FEEDBACK, model.state.value.category)
        assertEquals(1, server.requestCount("/api/user/feedback/create"))

        val request = server.requests("/api/user/feedback/create").first()
        assertEquals("app", request.bodyJson.getString("source"))
        assertEquals("complaint", request.bodyJson.getString("category"))
        assertEquals("对处理结果有异议", request.bodyJson.getString("content"))
        assertEquals("13800000000", request.bodyJson.getString("contact"))
        assertNotNull(request.bearerToken)
    }

    @Test
    fun guestSubmissionUsesPublicEndpointWithoutToken() = runBlocking(Dispatchers.Default) {
        val session = server.makeSession(credentialStore = InMemoryCredentialStore())
        server.stub("POST", "/api/feedback/create", StubHttpServer.json("""{"success":true}"""))
        val model = FeedbackModel(session = session)
        model.updateContent("举报虚假球馆信息")

        val outcome = model.submit()

        assertEquals(FeedbackModel.Outcome.Success, outcome)
        assertEquals(1, server.requestCount("/api/feedback/create"))
        assertNull(server.requests("/api/feedback/create").first().bearerToken)
    }

    @Test
    fun businessFailureAndFallbackMessageMatchContract() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        server.stub(
            "POST",
            "/api/user/feedback/create",
            StubHttpServer.json("""{"success":false,"message":"内容涉及违规"}"""),
        )
        val model = FeedbackModel(session = session)
        model.updateContent("测试内容")

        assertEquals(FeedbackModel.Outcome.Failure("内容涉及违规"), model.submit())
        assertFalse(model.state.value.isSubmitting)

        server.stub("POST", "/api/user/feedback/create", StubHttpServer.json("""{"success":false}"""))
        assertEquals(FeedbackModel.Outcome.Failure("请求失败，请稍后重试"), model.submit())
    }

    @Test
    fun contentTruncationInitialContentAndIdentitySwitchIsolationWork() = runBlocking(Dispatchers.Default) {
        val session = makeSignedInSession()
        val prefilled = FeedbackModel(
            session = session,
            initialContent = "【球馆信息纠错】球馆：星轨台球（ID:7）\n需更正的内容：",
        )
        assertTrue(prefilled.state.value.content.contains("星轨台球（ID:7）"))

        prefilled.updateContent("球".repeat(FeedbackRules.MAX_CONTENT_LENGTH + 20))
        assertEquals(FeedbackRules.MAX_CONTENT_LENGTH, prefilled.state.value.content.length)

        val gate = CountDownLatch(1)
        server.stub("POST", "/api/user/feedback/create") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json("""{"success":true}""")
        }
        val submitJob = async { prefilled.submit() }
        waitUntil { server.requestCount("/api/user/feedback/create") == 1 }
        session.logout()
        gate.countDown()

        assertEquals(FeedbackModel.Outcome.Discarded, submitJob.await())
        assertFalse(prefilled.state.value.isSubmitting)
    }
}
