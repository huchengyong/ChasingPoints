package cn.dianzaozao.zhuifen.core.session

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.waitUntil
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class SessionStoreTest {
    private lateinit var server: StubHttpServer

    @Serializable
    private data class UserInfoPayload(
        val userInfo: UserInfo? = null,
    )

    @Serializable
    private data class SimpleResult(
        val ok: Boolean = false,
        val success: Boolean = false,
    )

    @Serializable
    private data class MatchActionBody(
        val matchId: Long,
        val scoreDelta: Int,
    )

    @Before
    fun setUp() {
        server = StubHttpServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private suspend fun makeRestoredSession(
        credentialStore: InMemoryCredentialStore = InMemoryCredentialStore(AuthFixtures.credentials()),
    ): SessionStore {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        val session = server.makeSession(credentialStore = credentialStore)
        session.restore()
        return session
    }

    // ==================== Login & SendSMS ====================

    @Test
    fun successfulLoginPersistsAndPublishesUserAndIdentity() = runBlocking(Dispatchers.Default) {
        server.stub("POST", "/api/auth/login", StubHttpServer.json(AuthFixtures.loginResponseJson()))
        val store = InMemoryCredentialStore()
        val session = server.makeSession(credentialStore = store)

        session.login(phone = AuthFixtures.PHONE, code = "123456")

        assertEquals(1L, session.user.value?.id)
        assertEquals(AuthFixtures.MASKED_PHONE, session.user.value?.phone)
        assertEquals(1L, session.currentIdentity?.userId)
        assertEquals(session.currentIdentity, session.identity.value)
        assertNull(session.sessionExpiredNotice.value)
        assertEquals(Credentials("login-access-token", "login-refresh-token"), store.credentials)
        assertEquals(1, store.saveCount)

        val request = server.requests.first()
        assertEquals("POST", request.method)
        assertEquals("/api/auth/login", request.path)
        assertEquals(AuthFixtures.PHONE, request.bodyJson.getString("phone"))
        assertEquals("123456", request.bodyJson.getString("sms_code"))
    }

    @Test
    fun sendSmsDefaultsToLoginSceneAndSupportsDeleteAccountScene() = runBlocking(Dispatchers.Default) {
        server.stub("POST", "/api/auth/send-sms", StubHttpServer.json(AuthFixtures.sendSmsResponseJson()))
        val session = server.makeSession()

        session.sendSms(phone = AuthFixtures.PHONE)
        session.sendSms(phone = AuthFixtures.PHONE, scene = "delete_account")

        val requests = server.requests("/api/auth/send-sms")
        assertEquals(2, requests.size)
        assertEquals("login", requests[0].bodyJson.getString("scene"))
        assertEquals("delete_account", requests[1].bodyJson.getString("scene"))
        assertEquals(AuthFixtures.PHONE, requests[0].bodyJson.getString("phone"))
    }

    @Test
    fun loginFailureAndIncompleteOrDisabledResponsesDoNotPublishSession() = runBlocking(Dispatchers.Default) {
        server.stub("POST", "/api/auth/login", StubHttpServer.raw("验证码错误\n", status = 400))
        val store = InMemoryCredentialStore()
        val session = server.makeSession(credentialStore = store)
        try {
            session.login(AuthFixtures.PHONE, "111111")
            fail("应当失败")
        } catch (error: ApiError) {
            assertEquals(ApiError.Kind.BUSINESS, error.kind)
            assertEquals("验证码错误", error.message)
        }
        assertNull(session.user.value)
        assertEquals(0, store.saveCount)

        val previous = AuthFixtures.credentials(access = "prev-a", refresh = "prev-r")
        val existingStore = InMemoryCredentialStore(previous)
        val existingSession = server.makeSession(credentialStore = existingStore)

        val invalidBodies = listOf(
            """{"success":true,"access_token":"a","refresh_token":"","expires_in":1,"user_info":${AuthFixtures.userInfoJson()}}""",
            """{"success":true,"access_token":"a","refresh_token":"r","expires_in":1,"user_info":null}""",
            AuthFixtures.loginResponseJson(userJson = AuthFixtures.userInfoJson(status = 0)),
        )
        for (body in invalidBodies) {
            server.stub("POST", "/api/auth/login", StubHttpServer.json(body))
            try {
                existingSession.login(AuthFixtures.PHONE, "123456")
                fail("不完整或禁用账号响应应被拒绝")
            } catch (error: SessionError.InvalidResponse) {
                assertEquals("服务器返回的登录信息不完整", error.message)
            }
        }
        assertNull(existingSession.user.value)
        assertEquals(previous, existingStore.credentials)
        assertEquals(0, existingStore.saveCount)
    }

    @Test
    fun credentialSaveFailureDoesNotPublishHalfSession() = runBlocking(Dispatchers.Default) {
        server.stub("POST", "/api/auth/login", StubHttpServer.json(AuthFixtures.loginResponseJson()))
        val store = InMemoryCredentialStore().apply {
            saveError = ApiError(message = "无法安全保存登录状态", kind = ApiError.Kind.INVALID_RESPONSE)
        }
        val session = server.makeSession(credentialStore = store)

        try {
            session.login(AuthFixtures.PHONE, "123456")
            fail("持久化失败时不应发布会话")
        } catch (error: ApiError) {
            assertEquals("无法安全保存登录状态", error.message)
        }

        assertNull(session.user.value)
        assertNull(session.currentIdentity)
        assertNull(store.credentials)
        assertEquals(1, store.saveCount)
    }

    // ==================== Restore ====================

    @Test
    fun restoreWithoutCredentialsStaysGuestWithoutRequests() = runBlocking(Dispatchers.Default) {
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(null))

        session.restore()

        assertNull(session.user.value)
        assertNull(session.restoreError.value)
        assertFalse(session.isRestoring.value)
        assertEquals(0, server.requests.size)
    }

    @Test
    fun identityIsNilUntilRestoreVerifiesProfileAndConcurrentRestoreVerifiesOnce() = runBlocking(Dispatchers.Default) {
        val gate = CountDownLatch(1)
        server.stub("GET", "/api/user/info") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(AuthFixtures.userInfoResponseJson())
        }
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = server.makeSession(credentialStore = store)

        assertNull("仅有本地凭据尚未验证资料时不得暴露身份", session.currentIdentity)

        val first = async { session.restore() }
        val second = async { session.restore() }
        waitUntil { server.requestCount("/api/user/info") == 1 }
        gate.countDown()
        awaitAll(first, second)

        assertEquals(1, server.requestCount("/api/user/info"))
        assertEquals(1L, session.user.value?.id)
        assertEquals(1L, session.currentIdentity?.userId)
        assertNull(session.restoreError.value)
    }

    @Test
    fun restoreTemporaryFailureAndOfflineKeepCredentialsAndRetrySucceeds() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/user/info", StubHttpServer.raw("内部服务错误", status = 503))
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = server.makeSession(credentialStore = store)

        session.restore()

        assertNull(session.user.value)
        assertEquals("服务暂时不可用，请稍后重试", session.restoreError.value)
        assertEquals(AuthFixtures.credentials(), store.credentials)
        assertEquals(0, store.deleteCount)
        assertEquals(0, session.sessionInvalidationCount)
        assertNull(session.sessionExpiredNotice.value)

        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.userInfoResponseJson()))
        session.retryRestore()

        assertEquals(1L, session.user.value?.id)
        assertNull(session.restoreError.value)

        val offlineHttp = OkHttpClient.Builder()
            .addInterceptor { throw IOException("offline") }
            .build()
        val offlineStore = InMemoryCredentialStore(AuthFixtures.credentials())
        val offlineSession = server.makeSession(credentialStore = offlineStore, okHttpClient = offlineHttp)

        offlineSession.restore()

        assertNull(offlineSession.user.value)
        assertEquals("网络连接失败，请检查网络后重试", offlineSession.restoreError.value)
        assertEquals(AuthFixtures.credentials(), offlineStore.credentials)
        assertEquals(0, offlineStore.deleteCount)
        assertNull(offlineSession.sessionExpiredNotice.value)
    }

    @Test
    fun restoreSessionInvalidClearsOnceAndPromptsWithoutRefresh() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.sessionInvalidJson(), status = 401))
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = server.makeSession(credentialStore = store)

        session.restore()

        assertNull(session.user.value)
        assertNull(session.restoreError.value)
        assertNull(store.credentials)
        assertEquals(1, store.deleteCount)
        assertEquals(1, session.sessionInvalidationCount)
        assertEquals("登录状态已失效，请重新登录", session.sessionExpiredNotice.value)
        assertEquals(0, server.requestCount("/api/auth/refresh-token"))

        session.acknowledgeSessionExpired()
        assertNull(session.sessionExpiredNotice.value)
    }

    // ==================== 401 Single-Flight Refresh & Replay ====================

    @Test
    fun expiredAccessTokenRefreshesAndReplaysOnce() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/user/info") { req ->
            if (req.bearerToken == AuthFixtures.OLD_ACCESS) {
                StubHttpServer.expiredAccessToken()
            } else {
                StubHttpServer.json(AuthFixtures.userInfoResponseJson())
            }
        }
        server.stub("POST", "/api/auth/refresh-token", StubHttpServer.json(AuthFixtures.refreshResponseJson()))
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = server.makeSession(credentialStore = store)

        val response: UserInfoPayload = session.authorizedRequest("/api/user/info")

        assertEquals(1L, response.userInfo?.id)
        assertEquals(1, server.requestCount("/api/auth/refresh-token"))
        assertEquals(2, server.requestCount("/api/user/info"))
        assertEquals(AuthFixtures.NEW_ACCESS, server.requests("/api/user/info").last().bearerToken)
        assertEquals(Credentials(AuthFixtures.NEW_ACCESS, AuthFixtures.NEW_REFRESH), store.credentials)
        assertEquals(0, session.sessionInvalidationCount)
        assertNull(session.sessionExpiredNotice.value)
        assertEquals(
            AuthFixtures.OLD_REFRESH,
            server.requests("/api/auth/refresh-token").first().bodyJson.getString("refresh_token"),
        )
    }

    @Test
    fun lateOldUnauthorizedReusesRefreshedCredentialsWithoutSecondRefresh() = runBlocking(Dispatchers.Default) {
        val lateGate = CountDownLatch(1)
        server.stub("GET", "/api/user/info") { req ->
            if (req.bearerToken == AuthFixtures.OLD_ACCESS) {
                StubHttpServer.expiredAccessToken()
            } else {
                StubHttpServer.json(AuthFixtures.userInfoResponseJson())
            }
        }
        server.stub("GET", "/api/match/ongoing") { req ->
            if (req.bearerToken == AuthFixtures.OLD_ACCESS) {
                lateGate.await(5, TimeUnit.SECONDS)
                StubHttpServer.expiredAccessToken()
            } else {
                StubHttpServer.json("""{"success":true,"ok":true}""")
            }
        }
        server.stub("POST", "/api/auth/refresh-token", StubHttpServer.json(AuthFixtures.refreshResponseJson()))
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))

        val late = async { session.authorizedRequest<SimpleResult>("/api/match/ongoing") }
        waitUntil { server.requestCount("/api/match/ongoing") == 1 }

        val first: UserInfoPayload = session.authorizedRequest("/api/user/info")
        assertEquals(1L, first.userInfo?.id)
        assertEquals(1, server.requestCount("/api/auth/refresh-token"))

        lateGate.countDown()
        val lateResponse = late.await()

        assertTrue(lateResponse.success)
        assertEquals(1, server.requestCount("/api/auth/refresh-token"))
        assertEquals(2, server.requestCount("/api/user/info"))
        assertEquals(2, server.requestCount("/api/match/ongoing"))
        assertEquals(AuthFixtures.NEW_ACCESS, server.requests("/api/match/ongoing").last().bearerToken)
    }

    @Test
    fun concurrentUnauthorizedShareSingleRefreshAndReplayOnceEach() = runBlocking(Dispatchers.Default) {
        val refreshGate = CountDownLatch(1)
        server.stub("GET", "/api/user/info") { req ->
            if (req.bearerToken == AuthFixtures.OLD_ACCESS) {
                StubHttpServer.expiredAccessToken()
            } else {
                StubHttpServer.json(AuthFixtures.userInfoResponseJson())
            }
        }
        server.stub("GET", "/api/match/ongoing") { req ->
            if (req.bearerToken == AuthFixtures.OLD_ACCESS) {
                StubHttpServer.expiredAccessToken()
            } else {
                StubHttpServer.json("""{"success":true,"ok":true}""")
            }
        }
        server.stub("POST", "/api/auth/refresh-token") {
            refreshGate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(AuthFixtures.refreshResponseJson())
        }
        val session = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))

        val first = async { session.authorizedRequest<UserInfoPayload>("/api/user/info") }
        val second = async { session.authorizedRequest<SimpleResult>("/api/match/ongoing") }
        waitUntil {
            server.requestCount("/api/user/info") == 1 &&
                server.requestCount("/api/match/ongoing") == 1 &&
                server.requestCount("/api/auth/refresh-token") == 1
        }
        refreshGate.countDown()

        val firstRes = first.await()
        val secondRes = second.await()

        assertEquals(1L, firstRes.userInfo?.id)
        assertTrue(secondRes.success)
        assertEquals(1, server.requestCount("/api/auth/refresh-token"))
        assertEquals(2, server.requestCount("/api/user/info"))
        assertEquals(2, server.requestCount("/api/match/ongoing"))
    }

    @Test
    fun sharedRefreshTemporaryFailureKeepsCredentialsAndRecoversLater() = runBlocking(Dispatchers.Default) {
        val pairGate = CountDownLatch(1)
        val refreshGate = CountDownLatch(1)
        val refreshAttempts = AtomicInteger(0)
        val infoAttempts = AtomicInteger(0)

        server.stub("GET", "/api/user/info") { req ->
            if (req.bearerToken != AuthFixtures.OLD_ACCESS) {
                return@stub StubHttpServer.json(AuthFixtures.userInfoResponseJson())
            }
            if (infoAttempts.incrementAndGet() == 1) {
                pairGate.await(5, TimeUnit.SECONDS)
            }
            StubHttpServer.expiredAccessToken()
        }
        server.stub("GET", "/api/match/ongoing") { req ->
            if (req.bearerToken != AuthFixtures.OLD_ACCESS) {
                return@stub StubHttpServer.json("""{"success":true,"ok":true}""")
            }
            pairGate.countDown()
            StubHttpServer.expiredAccessToken()
        }
        server.stub("POST", "/api/auth/refresh-token") {
            if (refreshAttempts.incrementAndGet() == 1) {
                refreshGate.await(5, TimeUnit.SECONDS)
                StubHttpServer.raw("service unavailable", status = 503)
            } else {
                StubHttpServer.json(AuthFixtures.refreshResponseJson())
            }
        }

        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = server.makeSession(credentialStore = store)

        val first = async { runCatching { session.authorizedRequest<UserInfoPayload>("/api/user/info") } }
        val second = async { runCatching { session.authorizedRequest<SimpleResult>("/api/match/ongoing") } }
        waitUntil { server.requestCount("/api/auth/refresh-token") == 1 }
        refreshGate.countDown()

        val r1 = first.await()
        val r2 = second.await()
        assertEquals(ApiError.Kind.SERVER, (r1.exceptionOrNull() as? ApiError)?.kind)
        assertEquals(ApiError.Kind.SERVER, (r2.exceptionOrNull() as? ApiError)?.kind)

        assertEquals(1, server.requestCount("/api/auth/refresh-token"))
        assertEquals(AuthFixtures.credentials(), store.credentials)
        assertEquals(0, store.deleteCount)
        assertEquals(0, session.sessionInvalidationCount)
        assertNull(session.sessionExpiredNotice.value)

        val recovered: UserInfoPayload = session.authorizedRequest("/api/user/info")
        assertEquals(1L, recovered.userInfo?.id)
        assertEquals(2, server.requestCount("/api/auth/refresh-token"))
        assertEquals(Credentials(AuthFixtures.NEW_ACCESS, AuthFixtures.NEW_REFRESH), store.credentials)
    }

    @Test
    fun sharedRefreshDefinitiveFailureAndReplay401ClearOnce() = runBlocking(Dispatchers.Default) {
        val refreshGate = CountDownLatch(1)
        server.stub("GET", "/api/user/info", StubHttpServer.expiredAccessToken())
        server.stub("GET", "/api/match/ongoing", StubHttpServer.expiredAccessToken())
        server.stub("POST", "/api/auth/refresh-token") {
            refreshGate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(AuthFixtures.sessionInvalidJson())
        }
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = server.makeSession(credentialStore = store)

        val first = async { runCatching { session.authorizedRequest<UserInfoPayload>("/api/user/info") } }
        val second = async { runCatching { session.authorizedRequest<SimpleResult>("/api/match/ongoing") } }
        waitUntil {
            server.requestCount("/api/user/info") == 1 &&
                server.requestCount("/api/match/ongoing") == 1 &&
                server.requestCount("/api/auth/refresh-token") == 1
        }
        refreshGate.countDown()
        first.await()
        second.await()

        assertEquals(1, server.requestCount("/api/auth/refresh-token"))
        assertEquals(1, session.sessionInvalidationCount)
        assertEquals("登录状态已失效，请重新登录", session.sessionExpiredNotice.value)
        assertNull(store.credentials)
        assertEquals(1, store.deleteCount)

        // 重放后依然 401：不再二次刷新，直接清理。
        val server2 = StubHttpServer()
        try {
            server2.stub("GET", "/api/user/info", StubHttpServer.expiredAccessToken())
            server2.stub("POST", "/api/auth/refresh-token", StubHttpServer.json(AuthFixtures.refreshResponseJson()))
            val store2 = InMemoryCredentialStore(AuthFixtures.credentials())
            val session2 = server2.makeSession(credentialStore = store2)

            try {
                session2.authorizedRequest<UserInfoPayload>("/api/user/info")
                fail("重放仍 401 不应成功")
            } catch (error: ApiError) {
                assertEquals(ApiError.Kind.UNAUTHORIZED, error.kind)
            }
            assertEquals(1, server2.requestCount("/api/auth/refresh-token"))
            assertEquals(2, server2.requestCount("/api/user/info"))
            assertEquals(1, session2.sessionInvalidationCount)
            assertNull(store2.credentials)
        } finally {
            server2.shutdown()
        }
    }

    @Test
    fun concurrentSessionInvalidSkipsRefreshAndClearsOnce() = runBlocking(Dispatchers.Default) {
        server.stub("GET", "/api/user/info", StubHttpServer.json(AuthFixtures.sessionInvalidJson(), status = 401))
        server.stub("GET", "/api/match/ongoing", StubHttpServer.json(AuthFixtures.sessionInvalidJson(), status = 401))
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = server.makeSession(credentialStore = store)

        val first = async { runCatching { session.authorizedRequest<UserInfoPayload>("/api/user/info") } }
        val second = async { runCatching { session.authorizedRequest<SimpleResult>("/api/match/ongoing") } }
        first.await()
        second.await()

        assertEquals(0, server.requestCount("/api/auth/refresh-token"))
        assertEquals(1, session.sessionInvalidationCount)
        assertEquals("登录状态已失效，请重新登录", session.sessionExpiredNotice.value)
        assertNull(store.credentials)
        assertEquals(1, store.deleteCount)
    }

    // ==================== Generation Isolation ====================

    @Test
    fun logoutDuringRefreshDiscardsLateSuccess() = runBlocking(Dispatchers.Default) {
        val refreshGate = CountDownLatch(1)
        server.stub("GET", "/api/user/info") { req ->
            if (req.bearerToken == AuthFixtures.OLD_ACCESS) {
                StubHttpServer.expiredAccessToken()
            } else {
                StubHttpServer.json(AuthFixtures.userInfoResponseJson())
            }
        }
        server.stub("POST", "/api/auth/refresh-token") {
            refreshGate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(AuthFixtures.refreshResponseJson())
        }
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = server.makeSession(credentialStore = store)

        val request = async { runCatching { session.authorizedRequest<UserInfoPayload>("/api/user/info") } }
        waitUntil { server.requestCount("/api/auth/refresh-token") == 1 }

        session.logout()
        assertNull(store.credentials)
        refreshGate.countDown()

        val result = request.await()
        assertTrue(result.exceptionOrNull() is SessionError.Changed)
        assertEquals("登录状态已变更", result.exceptionOrNull()?.message)
        assertNull(session.user.value)
        assertNull(session.sessionExpiredNotice.value)
        assertEquals(0, session.sessionInvalidationCount)
        assertNull(store.credentials)
        assertEquals(0, store.saveCount)
    }

    @Test
    fun oldSessionInvalidAfterNewLoginKeepsNewSession() = runBlocking(Dispatchers.Default) {
        val infoGate = CountDownLatch(1)
        server.stub("GET", "/api/user/info") {
            infoGate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(AuthFixtures.sessionInvalidJson(), status = 401)
        }
        server.stub(
            "POST",
            "/api/auth/login",
            StubHttpServer.json(
                AuthFixtures.loginResponseJson(
                    access = "b-access",
                    refresh = "b-refresh",
                    userJson = AuthFixtures.userInfoJson(id = 2, nickname = "用户B"),
                ),
            ),
        )
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = server.makeSession(credentialStore = store)

        val oldRequest = async { runCatching { session.authorizedRequest<UserInfoPayload>("/api/user/info") } }
        waitUntil { server.requestCount("/api/user/info") == 1 }

        session.logout()
        session.login(AuthFixtures.PHONE, "123456")
        assertEquals(2L, session.user.value?.id)

        infoGate.countDown()
        val oldResult = oldRequest.await()
        assertTrue(oldResult.exceptionOrNull() is SessionError.Changed)

        assertEquals(2L, session.user.value?.id)
        assertEquals(Credentials("b-access", "b-refresh"), store.credentials)
        assertNull(session.sessionExpiredNotice.value)
        assertEquals(0, session.sessionInvalidationCount)
    }

    @Test
    fun logoutDuringLoginDiscardsLateSuccessAndReloginChangesGeneration() = runBlocking(Dispatchers.Default) {
        val loginGate = CountDownLatch(1)
        server.stub("POST", "/api/auth/login") {
            loginGate.await(5, TimeUnit.SECONDS)
            StubHttpServer.json(AuthFixtures.loginResponseJson())
        }
        val store = InMemoryCredentialStore()
        val session = server.makeSession(credentialStore = store)

        val loginTask = async { runCatching { session.login(AuthFixtures.PHONE, "123456") } }
        waitUntil { server.requestCount("/api/auth/login") == 1 }

        session.logout()
        loginGate.countDown()

        assertTrue(loginTask.await().exceptionOrNull() is SessionError.Changed)
        assertNull(session.user.value)
        assertEquals(0, store.saveCount)

        // 同一用户重新登录必须生成新代次。
        server.stub("POST", "/api/auth/login", StubHttpServer.json(AuthFixtures.loginResponseJson()))
        session.login(AuthFixtures.PHONE, "123456")
        val firstIdentity = session.currentIdentity
        assertNotNull(firstIdentity)

        session.logout()
        assertNull(session.currentIdentity)
        assertEquals(0, session.sessionInvalidationCount)
        assertNull(session.sessionExpiredNotice.value)

        session.login(AuthFixtures.PHONE, "123456")
        assertEquals(firstIdentity?.userId, session.currentIdentity?.userId)
        assertNotEquals(firstIdentity, session.currentIdentity)
    }

    // ==================== Nickname, Avatar, Account & Optional Auth ====================

    @Test
    fun nicknameValidationUsesUnicodeCodePoints() {
        assertEquals("小明", SessionStore.normalizedNickname("  小明  "))
        assertNull(SessionStore.nicknameValidationMessage("阿福"))
        assertNull(SessionStore.nicknameValidationMessage("十二个字符长度刚刚好合适"))
        assertNull(SessionStore.nicknameValidationMessage("👍👍"))
        assertNull(SessionStore.nicknameValidationMessage("👨‍👩‍👧"))
        assertNull(SessionStore.nicknameValidationMessage("e\u0301"))

        assertEquals("请输入昵称", SessionStore.nicknameValidationMessage(""))
        assertEquals("请输入昵称", SessionStore.nicknameValidationMessage("   "))
        assertEquals("昵称长度需要在2-12个字符之间", SessionStore.nicknameValidationMessage("甲"))
        assertEquals("昵称长度需要在2-12个字符之间", SessionStore.nicknameValidationMessage("十二个字符长度刚刚好合适啊"))
    }

    @Test
    fun updateNicknameSendsOnlyNicknamePreservesIdentityAndReplaysOn401() = runBlocking(Dispatchers.Default) {
        val session = makeRestoredSession()
        val identityBefore = session.currentIdentity

        server.stub("POST", "/api/user/profile") { req ->
            if (req.bearerToken == AuthFixtures.OLD_ACCESS) {
                StubHttpServer.expiredAccessToken()
            } else {
                StubHttpServer.json(AuthFixtures.updateProfileResponseJson(nickname = "新昵称"))
            }
        }
        server.stub("POST", "/api/auth/refresh-token", StubHttpServer.json(AuthFixtures.refreshResponseJson()))

        session.updateNickname("  新昵称  ")

        assertEquals("新昵称", session.user.value?.nickname)
        assertEquals(identityBefore, session.currentIdentity)
        val profileReqs = server.requests("/api/user/profile")
        assertEquals(2, profileReqs.size)
        assertEquals(AuthFixtures.NEW_ACCESS, profileReqs.last().bearerToken)
        assertEquals(listOf("nickname"), profileReqs.last().bodyJson.keys().asSequence().toList().sorted())
        assertEquals("新昵称", profileReqs.last().bodyJson.getString("nickname"))

        // 非法昵称不发请求。
        try {
            session.updateNickname("甲")
            fail("非法昵称应拒绝")
        } catch (error: SessionError.InvalidNickname) {
            assertEquals("昵称长度需要在2-12个字符之间", error.message)
        }
        assertEquals(2, server.requestCount("/api/user/profile"))
    }

    @Test
    fun updateAvatarAndDeleteAccountRespectIdentityAndServerContract() = runBlocking(Dispatchers.Default) {
        val store = InMemoryCredentialStore(AuthFixtures.credentials())
        val session = makeRestoredSession(store)
        val avatar = "https://cdn.example.com/avatars/1/a.jpg"
        server.stub(
            "POST",
            "/api/user/profile",
            StubHttpServer.json(AuthFixtures.updateProfileResponseJson(nickname = "测试用户", avatar = avatar)),
        )

        session.updateAvatar(avatar)
        assertEquals(avatar, session.user.value?.avatar)
        val avatarReq = server.requests("/api/user/profile").first()
        assertEquals(listOf("avatar", "nickname"), avatarReq.bodyJson.keys().asSequence().toList().sorted())

        // 身份不匹配的响应被拒绝。
        server.stub(
            "POST",
            "/api/user/profile",
            StubHttpServer.json(AuthFixtures.updateProfileResponseJson(id = 2, avatar = "https://bad.test/a.jpg")),
        )
        try {
            session.updateAvatar("https://bad.test/a.jpg")
            fail("不匹配用户 ID 应拒绝")
        } catch (_: SessionError.InvalidResponse) {
        }
        assertEquals(avatar, session.user.value?.avatar)

        // 注销账号：失败保留会话，成功静默退出。
        server.stub("POST", "/api/user/account/delete", StubHttpServer.json("""{"success":false,"message":"注销验证失败"}"""))
        try {
            session.deleteAccount("000000")
            fail("失败不应退出")
        } catch (error: ApiError) {
            assertEquals("注销验证失败", error.message)
        }
        assertNotNull(session.currentIdentity)

        server.stub("POST", "/api/user/account/delete", StubHttpServer.json("""{"success":true,"message":"账号已注销"}"""))
        session.deleteAccount("123456")

        val deleteReq = server.requests("/api/user/account/delete").last()
        assertEquals("注销账号", deleteReq.bodyJson.getString("confirm_text"))
        assertEquals("sms", deleteReq.bodyJson.getString("verify_type"))
        assertEquals("123456", deleteReq.bodyJson.getString("sms_code"))
        assertNull(session.user.value)
        assertNull(store.credentials)
        assertNull(session.sessionExpiredNotice.value)
        assertEquals(0, session.sessionInvalidationCount)
    }

    @Test
    fun authorizedPostAndOptionalAuthRequestBehaveAsSpecified() = runBlocking(Dispatchers.Default) {
        server.stub("POST", "/api/match/action", StubHttpServer.json("""{"success":true,"ok":true}"""))
        val signedSession = server.makeSession(credentialStore = InMemoryCredentialStore(AuthFixtures.credentials()))

        val postResult: SimpleResult = signedSession.authorizedPost(
            "/api/match/action",
            body = MatchActionBody(matchId = 42, scoreDelta = 3),
        )
        assertTrue(postResult.ok)
        val postReq = server.requests("/api/match/action").first()
        assertEquals(42, postReq.bodyJson.getInt("match_id"))
        assertEquals(3, postReq.bodyJson.getInt("score_delta"))
        assertFalse(postReq.bodyJson.has("matchId"))

        // 访客调用 optionalAuthRequest 不带 Authorization；中途完成登录时丢弃访客结果。
        val gate = CountDownLatch(1)
        val calls = AtomicInteger(0)
        server.stub("GET", "/api/public") {
            if (calls.incrementAndGet() == 2) {
                gate.await(5, TimeUnit.SECONDS)
            }
            StubHttpServer.json("""{"success":true,"ok":true}""")
        }
        server.stub("POST", "/api/auth/login", StubHttpServer.json(AuthFixtures.loginResponseJson()))

        val guestSession = server.makeSession(credentialStore = InMemoryCredentialStore(null))
        val guestResult: SimpleResult = guestSession.optionalAuthRequest("/api/public")
        assertTrue(guestResult.ok)
        assertNull(server.requests("/api/public").first().bearerToken)

        val inFlightGuest = async { runCatching { guestSession.optionalAuthRequest<SimpleResult>("/api/public") } }
        waitUntil { server.requestCount("/api/public") == 2 }
        guestSession.login(AuthFixtures.PHONE, "123456")
        gate.countDown()

        assertTrue(inFlightGuest.await().exceptionOrNull() is SessionError.Changed)
    }

    @Test
    fun aesGcmEnvelopeEncryptsDecryptsAndDetectsTampering() {
        val keyGen = KeyGenerator.getInstance("AES").apply { init(256) }
        val key = keyGen.generateKey()
        val plaintext = """{"access_token":"a","refresh_token":"r"}""".encodeToByteArray()

        val cipher1 = AesGcmEnvelope.encrypt(plaintext, key)
        val cipher2 = AesGcmEnvelope.encrypt(plaintext, key)
        assertNotEquals("每次加密必须使用随机 IV", cipher1, cipher2)

        val decrypted = AesGcmEnvelope.decrypt(cipher1, key)
        assertNotNull(decrypted)
        assertEquals(plaintext.decodeToString(), decrypted!!.decodeToString())

        val tampered = cipher1.dropLast(2) + "AA"
        assertNull(AesGcmEnvelope.decrypt(tampered, key))
        assertNull(AesGcmEnvelope.decrypt("not-valid-envelope", key))
    }
}
