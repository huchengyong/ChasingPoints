package cn.dianzaozao.zhuifen.core.network

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.config.AppConfiguration
import cn.dianzaozao.zhuifen.core.config.AppFlags
import cn.dianzaozao.zhuifen.core.session.UserInfo
import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ApiClientTest {
    private lateinit var server: StubHttpServer
    private lateinit var client: ApiClient

    @Serializable
    private data class LoginBody(
        val phone: String,
        val smsCode: String,
    )

    @Serializable
    private data class LoginPayload(
        val accessToken: String,
        val refreshToken: String,
        val userInfo: UserInfo? = null,
    )

    @Serializable
    private data class UserInfoPayload(
        val userInfo: UserInfo? = null,
    )

    @Serializable
    private data class MessagePayload(
        val message: String,
    )

    @Serializable
    private data class NestedItem(
        val itemId: Long,
        val displayName: String,
    )

    @Serializable
    private data class AcceptedPayload(
        val code: Int,
        val accepted: Boolean,
    )

    @Serializable
    private data class StructuredFailure(
        val pendingChallengeId: Long? = null,
        val needConfirmCloseOwn: Boolean? = null,
    )

    @Before
    fun setUp() {
        server = StubHttpServer()
        client = server.makeClient()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun loginResponseParsesTopLevelFieldsAndEncodesSnakeCaseBody() = runTest {
        server.stub("POST", "/api/auth/login", StubHttpServer.json(AuthFixtures.loginResponseJson()))

        val payload: LoginPayload = client.post(
            "/api/auth/login",
            body = LoginBody(phone = AuthFixtures.PHONE, smsCode = "123456"),
        )

        assertEquals("login-access-token", payload.accessToken)
        assertEquals("login-refresh-token", payload.refreshToken)
        assertEquals(1L, payload.userInfo?.id)
        assertEquals(AuthFixtures.MASKED_PHONE, payload.userInfo?.phone)
        assertEquals("123456", server.requests.first().bodyJson.getString("sms_code"))
    }

    @Test
    fun userInfoResponseParsesTopLevelFieldsWithBearerToken() = runTest {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))

        val payload: UserInfoPayload = client.get("/api/user/info", bearerToken = AuthFixtures.OLD_ACCESS)

        assertEquals("测试用户", payload.userInfo?.nickname)
        assertEquals(AuthFixtures.OLD_ACCESS, server.requests.first().bearerToken)
    }

    @Test
    fun nestedDataEnvelopeIsUnwrappedAutomatically() = runTest {
        server.stub(
            "GET",
            "/api/nested",
            StubHttpServer.json("""{"code":0,"data":{"item_id":99,"display_name":"球台"}}"""),
        )

        val item: NestedItem = client.get("/api/nested")

        assertEquals(99L, item.itemId)
        assertEquals("球台", item.displayName)
    }

    @Test
    fun http200SuccessFalseThrowsBusinessErrorWithRegexWhitelistedMessage() = runTest {
        server.stub(
            "POST",
            "/api/auth/send-sms",
            StubHttpServer.json(AuthFixtures.sendSmsResponseJson(success = false, message = "请等待42秒后再试")),
        )

        try {
            client.post<Map<String, String>, MessagePayload>("/api/auth/send-sms", body = mapOf("phone" to AuthFixtures.PHONE))
            fail("HTTP 200 + success:false 不应被视为成功")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, error.kind)
            assertEquals("请等待42秒后再试", error.message)
            assertEquals(200, error.statusCode)
        }
    }

    @Test
    fun http200NonZeroCodeFailsOnlyWhenAcceptedIsNull() = runTest {
        server.stub(
            "GET",
            "/api/biz-code",
            StubHttpServer.json("""{"code":1001,"msg":"库存不足"}"""),
        )
        try {
            client.get<MessagePayload>("/api/biz-code")
            fail("code != 0 且 accepted == null 应抛出业务错误")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, error.kind)
            assertEquals("库存不足", error.message)
            assertEquals(200, error.statusCode)
        }

        server.stub(
            "GET",
            "/api/accepted-code",
            StubHttpServer.json("""{"code":202,"accepted":true}"""),
        )
        val accepted: AcceptedPayload = client.get("/api/accepted-code")
        assertEquals(202, accepted.code)
        assertTrue(accepted.accepted)
    }

    @Test
    fun plainText400AuthErrorMessagesArePreservedForWhitelist() = runTest {
        server.stub("POST", "/api/auth/login", StubHttpServer.raw("验证码错误\n", status = 400))
        try {
            client.post<LoginBody, LoginPayload>("/api/auth/login", LoginBody(AuthFixtures.PHONE, "111111"))
            fail("应当抛出业务错误")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, error.kind)
            assertEquals("验证码错误", error.message)
            assertEquals(400, error.statusCode)
        }

        server.stub("POST", "/api/auth/login", StubHttpServer.raw("验证码已过期或不存在\n", status = 400))
        try {
            client.post<LoginBody, LoginPayload>("/api/auth/login", LoginBody(AuthFixtures.PHONE, "111111"))
            fail("应当抛出业务错误")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, error.kind)
            assertEquals("验证码已过期或不存在", error.message)
            assertEquals(400, error.statusCode)
        }
    }

    @Test
    fun internalErrorsAndHtmlOnAuthEndpointsDoNotLeakBody() = runTest {
        server.stub(
            "POST",
            "/api/auth/login",
            StubHttpServer.raw("dial tcp 127.0.0.1:6379: connect: connection refused\n", status = 400),
        )
        try {
            client.post<LoginBody, LoginPayload>("/api/auth/login", LoginBody(AuthFixtures.PHONE, "123456"))
            fail("应当抛出错误")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, error.kind)
            assertEquals("请求失败，请稍后重试", error.message)
            assertEquals(400, error.statusCode)
        }

        server.stub(
            "POST",
            "/api/auth/send-sms",
            StubHttpServer.json(
                AuthFixtures.sendSmsResponseJson(
                    success = false,
                    message = "dial tcp 127.0.0.1:6379: connect: connection refused",
                ),
            ),
        )
        try {
            client.post<Map<String, String>, MessagePayload>("/api/auth/send-sms", mapOf("phone" to AuthFixtures.PHONE))
            fail("应当抛出错误")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, error.kind)
            assertEquals("请求失败，请稍后重试", error.message)
            assertEquals(200, error.statusCode)
        }

        server.stub(
            "POST",
            "/api/auth/login",
            StubHttpServer.raw("<html><body>Bad Gateway</body></html>", status = 400),
        )
        try {
            client.post<LoginBody, LoginPayload>("/api/auth/login", LoginBody(AuthFixtures.PHONE, "123456"))
            fail("应当抛出错误")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, error.kind)
            assertEquals("请求失败，请稍后重试", error.message)
            assertFalse(error.message.contains("<"))
        }
    }

    @Test
    fun serverErrorAndGenericStatusCodesReturnStandardMessages() = runTest {
        server.stub(
            "GET",
            "/api/user/info",
            StubHttpServer.json("""{"message":"panic: runtime error: index out of range"}""", status = 500),
        )
        try {
            client.get<UserInfoPayload>("/api/user/info")
            fail("应当抛出服务错误")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.SERVER, error.kind)
            assertEquals("服务暂时不可用，请稍后重试", error.message)
            assertFalse(error.message.contains("panic"))
        }

        val cases = listOf(
            403 to "没有权限执行此操作",
            404 to "请求的资源不存在",
            429 to "操作过于频繁，请稍后重试",
        )
        for ((code, expected) in cases) {
            server.stub("GET", "/api/status-$code", StubHttpServer.raw("", status = code))
            try {
                client.get<MessagePayload>("/api/status-$code")
                fail("status $code 应抛出异常")
            } catch (error: ApiError) {
                assertEquals(expected, error.message)
                assertEquals(code, error.statusCode)
            }
        }
    }

    @Test
    fun empty401AndSessionInvalidAreDistinguished() = runTest {
        server.stub("GET", "/api/user/info", StubHttpServer.expiredAccessToken())
        try {
            client.get<UserInfoPayload>("/api/user/info")
            fail("应当抛出 401")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.UNAUTHORIZED, error.kind)
            assertTrue(error.isUnauthorized)
            assertFalse(error.isSessionInvalid)
            assertEquals("登录状态已失效，请重新登录", error.message)
            assertNull(error.reason)
        }

        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.sessionInvalidJson(), status = 401))
        try {
            client.get<UserInfoPayload>("/api/user/info")
            fail("应当抛出 SESSION_INVALID")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.SESSION_INVALID, error.kind)
            assertTrue(error.isSessionInvalid)
            assertEquals("SESSION_INVALID", error.reason)
            assertEquals("登录状态已失效，请重新登录", error.message)
        }

        server.stub("POST", "/api/auth/refresh-token", StubHttpServer.json(AuthFixtures.sessionInvalidJson(), status = 200))
        try {
            client.post<Map<String, String>, MessagePayload>("/api/auth/refresh-token", mapOf("refresh_token" to "x"))
            fail("HTTP 200 SESSION_INVALID 应当抛出异常")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.SESSION_INVALID, error.kind)
            assertTrue(error.isSessionInvalid)
            assertEquals(200, error.statusCode)
        }
    }

    @Test
    fun apiErrorDecodeBodyParsesStructuredBusinessFields() = runTest {
        server.stub(
            "POST",
            "/api/challenge/accept",
            StubHttpServer.json(
                """{"success":false,"message":"已有待确认约球","pending_challenge_id":88,"need_confirm_close_own":true}""",
            ),
        )

        try {
            client.post<Map<String, Long>, MessagePayload>("/api/challenge/accept", mapOf("challenge_id" to 1L))
            fail("应当抛出业务错误")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, error.kind)
            assertEquals("已有待确认约球", error.message)
            val details = error.decodeBody<StructuredFailure>()
            assertNotNull(details)
            assertEquals(88L, details?.pendingChallengeId)
            assertEquals(true, details?.needConfirmCloseOwn)
        }
    }

    @Test
    fun unknownOrNonJsonBodyThrowsInvalidResponse() = runTest {
        server.stub("POST", "/api/auth/login", StubHttpServer.json("""{"result":"unexpected"}"""))
        try {
            client.post<LoginBody, LoginPayload>("/api/auth/login", LoginBody(AuthFixtures.PHONE, "123456"))
            fail("应当抛出解析错误")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.INVALID_RESPONSE, error.kind)
            assertEquals("服务器响应格式错误", error.message)
            assertEquals(200, error.statusCode)
        }

        server.stub("GET", "/api/non-json", StubHttpServer.raw("plain text", status = 200))
        try {
            client.get<MessagePayload>("/api/non-json")
            fail("非 JSON 响应应当抛出解析错误")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.INVALID_RESPONSE, error.kind)
            assertEquals("服务器响应格式错误", error.message)
        }
    }

    @Test
    fun networkFailureAndCanceledCallMapToExpectedKinds() = runTest {
        val offlineHttp = OkHttpClient.Builder()
            .addInterceptor { throw IOException("network unreachable") }
            .build()
        val offlineClient = ApiClient(baseUrl = server.baseUrl, okHttpClient = offlineHttp)

        try {
            offlineClient.get<UserInfoPayload>("/api/user/info")
            fail("断网应当抛出网络错误")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.NETWORK, error.kind)
            assertEquals("网络连接失败，请检查网络后重试", error.message)
            assertNull(error.statusCode)
            assertFalse(error.isUnauthorized)
            assertFalse(error.isSessionInvalid)
        }

        val canceledHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                chain.call().cancel()
                throw IOException("Canceled")
            }
            .build()
        val canceledClient = ApiClient(baseUrl = server.baseUrl, okHttpClient = canceledHttp)

        try {
            canceledClient.get<UserInfoPayload>("/api/user/info")
            fail("取消调用应抛出 CANCELED")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.CANCELED, error.kind)
            assertEquals("请求已取消", error.message)
        }
    }

    @Test
    fun debugConfigurationAndComplianceFlagsMatchContract() {
        assertEquals("https://api-zhuifen.kekemate.cn", AppConfiguration.apiBaseUrl)
        assertEquals("wss://api-zhuifen.kekemate.cn", AppConfiguration.wsBaseUrl)
        assertEquals("https://cdn.zhuifen.cn", AppConfiguration.cdnBaseUrl)
        assertEquals("ChasingPoints.Session.development", AppConfiguration.credentialSlot)
        assertEquals("ChasingPoints-Android/1.0.0", AppConfiguration.imageUserAgent)

        assertTrue(AppFlags.complianceMode)
        assertFalse(AppFlags.canShowSocialPublishing)
        assertFalse(AppFlags.canShowPaidMembershipEntry)
        assertFalse(AppFlags.canShowUserTournamentActions)
    }
}
