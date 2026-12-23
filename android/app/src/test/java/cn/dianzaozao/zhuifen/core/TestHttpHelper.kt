package cn.dianzaozao.zhuifen.core

import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.session.Credentials
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject

internal data class CapturedRequest(
    val method: String,
    val path: String,
    val fullPath: String,
    val query: Map<String, String>,
    val bearerToken: String?,
    val rawBody: String,
) {
    val bodyJson: JSONObject
        get() = if (rawBody.isBlank()) JSONObject() else JSONObject(rawBody)
}

internal class StubHttpServer {
    val server: MockWebServer = startLoopbackMockWebServer()
    private val stubs = ConcurrentHashMap<String, (CapturedRequest) -> MockResponse>()
    private val recorded = CopyOnWriteArrayList<CapturedRequest>()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val requestUrl = request.requestUrl
                val path = requestUrl?.encodedPath ?: (request.path?.substringBefore('?') ?: "")
                val queryMap = linkedMapOf<String, String>()
                if (requestUrl != null) {
                    for (name in requestUrl.queryParameterNames) {
                        requestUrl.queryParameter(name)?.let { queryMap[name] = it }
                    }
                }
                val auth = request.getHeader("Authorization")
                val bearer = auth?.takeIf { it.startsWith("Bearer ") }?.removePrefix("Bearer ")
                val captured = CapturedRequest(
                    method = request.method ?: "GET",
                    path = path,
                    fullPath = request.path.orEmpty(),
                    query = queryMap,
                    bearerToken = bearer,
                    rawBody = request.body.readUtf8(),
                )
                recorded.add(captured)
                val handler = stubs["${captured.method} $path"]
                    ?: return MockResponse().setResponseCode(404).setBody("""{"message":"stub not found: ${captured.method} $path"}""")
                return handler(captured)
            }
        }
    }

    val baseUrl: String
        get() = server.loopbackUrl("/").toString().removeSuffix("/")

    val requests: List<CapturedRequest>
        get() = recorded.toList()

    fun requests(path: String): List<CapturedRequest> = recorded.filter { it.path == path }

    fun requestCount(path: String): Int = recorded.count { it.path == path }

    fun stub(method: String, path: String, response: MockResponse) {
        stubs["${method.uppercase()} $path"] = { response.clone() }
    }

    fun stub(method: String, path: String, handler: (CapturedRequest) -> MockResponse) {
        stubs["${method.uppercase()} $path"] = handler
    }

    fun makeClient(okHttpClient: OkHttpClient = testOkHttpClient()): ApiClient =
        ApiClient(baseUrl = baseUrl, okHttpClient = okHttpClient)

    fun makeSession(
        credentialStore: InMemoryCredentialStore = InMemoryCredentialStore(),
        okHttpClient: OkHttpClient = testOkHttpClient(),
    ): SessionStore = SessionStore(
        api = makeClient(okHttpClient),
        credentialStore = credentialStore,
    )

    fun shutdown() {
        server.shutdown()
    }

    companion object {
        fun testOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()

        fun json(body: String, status: Int = 200): MockResponse = MockResponse()
            .setResponseCode(status)
            .addHeader("Content-Type", "application/json")
            .setBody(body)

        fun raw(body: String, status: Int): MockResponse = MockResponse()
            .setResponseCode(status)
            .addHeader("Content-Type", "text/plain; charset=utf-8")
            .setBody(body)

        fun expiredAccessToken(): MockResponse = MockResponse()
            .setResponseCode(401)
            .setBody("")
    }
}

internal object AuthFixtures {
    const val PHONE = "13800138000"
    const val MASKED_PHONE = "138****8000"
    const val OLD_ACCESS = "old-access-token"
    const val OLD_REFRESH = "old-refresh-token"
    const val NEW_ACCESS = "new-access-token"
    const val NEW_REFRESH = "new-refresh-token"

    fun credentials(
        access: String = OLD_ACCESS,
        refresh: String = OLD_REFRESH,
    ): Credentials = Credentials(accessToken = access, refreshToken = refresh)

    fun userInfoJson(
        id: Long = 1,
        phone: String = MASKED_PHONE,
        nickname: String = "测试用户",
        avatar: String = "",
        status: Int = 1,
        createdAt: String = "2026-01-01T12:00:00Z",
    ): String = """{"id":$id,"phone":"$phone","nickname":"$nickname","avatar":"$avatar","status":$status,"created_at":"$createdAt"}"""

    fun userInfoResponseJson(userJson: String = userInfoJson()): String =
        """{"success":true,"user_info":$userJson}"""

    fun loginResponseJson(
        access: String = "login-access-token",
        refresh: String = "login-refresh-token",
        userJson: String = userInfoJson(),
    ): String = """{"success":true,"access_token":"$access","refresh_token":"$refresh","expires_in":7200,"user_info":$userJson}"""

    fun refreshResponseJson(
        access: String = NEW_ACCESS,
        refresh: String = NEW_REFRESH,
    ): String = """{"success":true,"access_token":"$access","refresh_token":"$refresh","expires_in":7200}"""

    fun sendSmsResponseJson(
        success: Boolean = true,
        message: String = "验证码已发送",
    ): String = """{"success":$success,"message":"$message"}"""

    fun sessionInvalidJson(): String =
        """{"success":false,"reason":"SESSION_INVALID","message":"登录状态已失效，请重新登录"}"""

    fun updateProfileResponseJson(
        nickname: String = "测试用户",
        avatar: String = "",
        id: Long = 1,
        status: Int = 1,
    ): String = """{"success":true,"message":"更新成功","user_info":${userInfoJson(id = id, nickname = nickname, avatar = avatar, status = status)}}"""

    fun updateProfileFailureJson(): String =
        """{"success":false,"message":"昵称长度需要在2-12个字符之间"}"""
}

internal fun waitUntil(timeoutMs: Long = 3_000L, condition: () -> Boolean) {
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    while (!condition()) {
        if (System.nanoTime() >= deadline) {
            throw AssertionError("Condition was not satisfied within ${timeoutMs}ms")
        }
        Thread.sleep(10)
    }
}
