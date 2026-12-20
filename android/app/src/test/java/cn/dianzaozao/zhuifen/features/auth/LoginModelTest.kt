package cn.dianzaozao.zhuifen.features.auth

import cn.dianzaozao.zhuifen.core.AuthFixtures
import cn.dianzaozao.zhuifen.core.StubHttpServer
import cn.dianzaozao.zhuifen.core.session.InMemoryCredentialStore
import cn.dianzaozao.zhuifen.core.waitUntil
import cn.dianzaozao.zhuifen.features.entry.EntryFunnelRules
import cn.dianzaozao.zhuifen.features.entry.InMemoryEntryFunnelAgreementStore
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LoginModelTest {
    private lateinit var server: StubHttpServer
    private lateinit var nowMs: AtomicLong

    @Before
    fun setUp() {
        server = StubHttpServer()
        nowMs = AtomicLong(1_700_000_000_000L)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun inputSanitizationAndValidationStateStayAligned() {
        val session = server.makeSession()
        val model = LoginModel(
            session = session,
            agreementStore = InMemoryEntryFunnelAgreementStore(),
            nowMs = nowMs::get,
            initialError = "初始错误",
        )
        assertEquals("初始错误", model.state.value.message)
        assertTrue(model.state.value.isError)

        model.updatePhone("138-0013-8000999")
        assertEquals("13800138000", model.state.value.phone)
        assertEquals("", model.state.value.phoneError)
        assertNull("编辑后应清除旧提示", model.state.value.message)
        assertTrue(model.state.value.canRequestSms)

        model.updateCode("12ab345678")
        assertEquals("123456", model.state.value.code)
        assertEquals("", model.state.value.codeError)
        assertTrue(model.state.value.canSubmit)
    }

    @Test
    fun sendCodeStartsSixtySecondCountdownAndBlocksRepeatUntilExpired() = runBlocking(Dispatchers.Default) {
        server.stub("POST", "/api/auth/send-sms", StubHttpServer.json(AuthFixtures.sendSmsResponseJson()))
        val session = server.makeSession()
        val model = LoginModel(
            session = session,
            agreementStore = InMemoryEntryFunnelAgreementStore(),
            nowMs = nowMs::get,
        )

        model.updatePhone("138")
        assertFalse(model.sendCode())
        assertEquals(0, server.requestCount("/api/auth/send-sms"))

        model.updatePhone(AuthFixtures.PHONE)
        assertTrue(model.sendCode())
        assertEquals(1, server.requestCount("/api/auth/send-sms"))
        assertEquals(60, model.state.value.countdownSeconds)
        assertEquals("60s 后重试", model.state.value.sendCodeText)
        assertEquals("验证码已发送至 138****8000", model.state.value.message)
        assertFalse(model.state.value.isError)
        assertFalse(model.state.value.canRequestSms)

        // 倒计时内再次发送被拦截。
        assertFalse(model.sendCode())
        assertEquals(1, server.requestCount("/api/auth/send-sms"))

        nowMs.addAndGet(59_100L)
        model.tickCountdown()
        assertEquals(1, model.state.value.countdownSeconds)
        assertEquals("1s 后重试", model.state.value.sendCodeText)

        nowMs.addAndGet(1_000L)
        model.tickCountdown()
        assertEquals(0, model.state.value.countdownSeconds)
        assertEquals("获取验证码", model.state.value.sendCodeText)
        assertTrue(model.state.value.canRequestSms)
    }

    @Test
    fun submitShowsAgreementSheetFirstThenLogsInAndMarksWelcomeViewed() = runBlocking(Dispatchers.Default) {
        server.stub("POST", "/api/auth/login", StubHttpServer.json(AuthFixtures.loginResponseJson()))
        val credentialStore = InMemoryCredentialStore()
        val session = server.makeSession(credentialStore = credentialStore)
        val agreementStore = InMemoryEntryFunnelAgreementStore()
        val model = LoginModel(
            session = session,
            agreementStore = agreementStore,
            nowMs = nowMs::get,
        )

        model.updatePhone(AuthFixtures.PHONE)
        model.updateCode("123456")

        assertFalse(model.submitLogin())
        assertTrue(model.state.value.isAgreementSheetPresented)
        assertEquals(0, server.requestCount("/api/auth/login"))

        model.dismissAgreementSheet()
        assertFalse(model.state.value.isAgreementSheetPresented)

        assertFalse(model.submitLogin())
        assertTrue(model.state.value.isAgreementSheetPresented)

        assertTrue(model.acceptAgreementAndLogin())
        assertTrue(model.state.value.hasAgreed)
        assertFalse(model.state.value.isAgreementSheetPresented)
        assertTrue(agreementStore.hasViewedWelcome())
        assertEquals(1L, session.user.value?.id)
        assertEquals(1, server.requestCount("/api/auth/login"))

        model.onDispose()
        assertFalse(agreementStore.hasConsentedAgreement())
    }

    @Test
    fun slowLoginFeedbackAndNetworkOrBusinessErrorsMatchContract() = runBlocking(Dispatchers.Default) {
        val gate = CountDownLatch(1)
        server.stub("POST", "/api/auth/login") {
            gate.await(5, TimeUnit.SECONDS)
            StubHttpServer.raw("验证码错误\n", status = 400)
        }
        val agreementStore = InMemoryEntryFunnelAgreementStore(initialAgreed = true, initialSessionActive = true)
        val session = server.makeSession()
        val model = LoginModel(
            session = session,
            agreementStore = agreementStore,
            nowMs = nowMs::get,
        )
        model.updatePhone(AuthFixtures.PHONE)
        model.updateCode("123456")

        val loginJob = async { model.submitLogin() }
        waitUntil { server.requestCount("/api/auth/login") == 1 && model.state.value.isAuthenticating }
        assertEquals("正在安全登录…", model.state.value.buttonText)
        assertEquals("追分正在为您完成登录", model.state.value.authFeedback.message)

        nowMs.addAndGet(3000L)
        model.tickAuthFeedback()
        assertTrue(model.state.value.isSlow)
        assertEquals("网络稍慢，正在继续…", model.state.value.buttonText)
        assertEquals("网络有些慢，追分竭尽全力为您继续尝试中", model.state.value.authFeedback.message)

        gate.countDown()
        assertFalse(loginJob.await())
        assertFalse(model.state.value.isAuthenticating)
        assertEquals("验证码错误", model.state.value.message)
        assertTrue(model.state.value.isError)

        // 网络超时错误转换为可读提示。
        val offlineHttp = OkHttpClient.Builder()
            .addInterceptor { throw IOException("timeout") }
            .build()
        val offlineModel = LoginModel(
            session = server.makeSession(okHttpClient = offlineHttp),
            agreementStore = InMemoryEntryFunnelAgreementStore(initialAgreed = true, initialSessionActive = true),
            nowMs = nowMs::get,
        )
        offlineModel.updatePhone(AuthFixtures.PHONE)
        offlineModel.updateCode("123456")
        assertFalse(offlineModel.submitLogin())
        assertEquals(EntryFunnelRules.AUTH_NETWORK_ERROR_MESSAGE, offlineModel.state.value.message)
        assertTrue(offlineModel.state.value.isError)
    }
}
