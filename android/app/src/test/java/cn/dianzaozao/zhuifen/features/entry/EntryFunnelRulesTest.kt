package cn.dianzaozao.zhuifen.features.entry

import cn.dianzaozao.zhuifen.core.network.ApiError
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryFunnelRulesTest {
    @Test
    fun authenticationGateBlocksCompetingAuthActionsAndIgnoresResultsAfterUnload() {
        assertEquals(
            EntryFunnelRules.AuthenticationGate(
                isAuthenticating = false,
                canStart = true,
                canLeave = true,
                shouldHandleResult = true,
            ),
            EntryFunnelRules.authenticationGate(isLoggingIn = false),
        )
        assertEquals(
            EntryFunnelRules.AuthenticationGate(
                isAuthenticating = true,
                canStart = false,
                canLeave = false,
                shouldHandleResult = true,
            ),
            EntryFunnelRules.authenticationGate(isLoggingIn = true),
        )
        assertEquals(
            EntryFunnelRules.AuthenticationGate(
                isAuthenticating = false,
                canStart = false,
                canLeave = false,
                shouldHandleResult = false,
            ),
            EntryFunnelRules.authenticationGate(isLoggingIn = false, isPageActive = false),
        )
    }

    @Test
    fun authenticationPhaseEscalatesOnlyActiveRequestsAfterSlowThreshold() {
        assertEquals(EntryFunnelRules.AuthenticationPhase.IDLE, EntryFunnelRules.authenticationPhase(false, 0))
        assertEquals(EntryFunnelRules.AuthenticationPhase.IDLE, EntryFunnelRules.authenticationPhase(false, 3000))
        assertEquals(EntryFunnelRules.AuthenticationPhase.PENDING, EntryFunnelRules.authenticationPhase(true, 0))
        assertEquals(EntryFunnelRules.AuthenticationPhase.PENDING, EntryFunnelRules.authenticationPhase(true, 2999))
        assertEquals(EntryFunnelRules.AuthenticationPhase.SLOW, EntryFunnelRules.authenticationPhase(true, 3000))
    }

    @Test
    fun authenticationFeedbackUpgradesSlowRequests() {
        assertEquals(
            EntryFunnelRules.AuthenticationFeedback(false, EntryFunnelRules.AuthenticationPhase.IDLE, ""),
            EntryFunnelRules.authenticationFeedback(isAuthenticating = false, isSlow = false),
        )
        assertEquals(
            EntryFunnelRules.AuthenticationFeedback(
                true,
                EntryFunnelRules.AuthenticationPhase.PENDING,
                "追分正在为您完成登录",
            ),
            EntryFunnelRules.authenticationFeedback(isAuthenticating = true, isSlow = false),
        )
        assertEquals(
            EntryFunnelRules.AuthenticationFeedback(
                true,
                EntryFunnelRules.AuthenticationPhase.SLOW,
                "网络有些慢，追分竭尽全力为您继续尝试中",
            ),
            EntryFunnelRules.authenticationFeedback(isAuthenticating = true, isSlow = true),
        )
    }

    @Test
    fun phoneCodeValidationAndMaskingMatchRules() {
        assertEquals("手机号登录 / 注册", EntryFunnelRules.welcomeActions.primaryText)
        assertEquals("先逛逛", EntryFunnelRules.welcomeActions.tertiaryText)

        assertTrue(EntryFunnelRules.isPhoneValid("13800138000"))
        assertFalse(EntryFunnelRules.isPhoneValid("123"))
        assertFalse(EntryFunnelRules.isPhoneValid(""))

        assertTrue(EntryFunnelRules.isCodeValid("123456"))
        assertFalse(EntryFunnelRules.isCodeValid("12345"))
        assertFalse(EntryFunnelRules.isCodeValid("1234567"))
        assertFalse(EntryFunnelRules.isCodeValid("12a456"))

        assertTrue(EntryFunnelRules.canRequestSms("13800138000", countdown = 0, isSending = false))
        assertFalse(EntryFunnelRules.canRequestSms("13800138000", countdown = 10, isSending = false))
        assertFalse(EntryFunnelRules.canRequestSms("13800138000", countdown = 0, isSending = true))

        assertTrue(EntryFunnelRules.canAttemptLogin("13800138000", "123456", isLogging = false))
        assertFalse(EntryFunnelRules.canAttemptLogin("13800138000", "12345", isLogging = false))
        assertTrue(EntryFunnelRules.canSubmitLogin("13800138000", "123456", isAgreed = true, isLogging = false))
        assertFalse(EntryFunnelRules.canSubmitLogin("13800138000", "123456", isAgreed = false, isLogging = false))

        assertEquals("", EntryFunnelRules.phoneError(""))
        assertEquals("", EntryFunnelRules.phoneError("13800138000"))
        assertEquals("请输入正确的手机号", EntryFunnelRules.phoneError("1380013"))

        assertEquals("", EntryFunnelRules.codeError(""))
        assertEquals("", EntryFunnelRules.codeError("123456"))
        assertEquals("请输入6位验证码", EntryFunnelRules.codeError("1234"))

        assertEquals("138****8000", EntryFunnelRules.maskPhone("13800138000"))
        assertEquals("", EntryFunnelRules.maskPhone("123"))
        assertEquals("验证码已发送至 138****8000", EntryFunnelRules.smsFeedback("13800138000"))
        assertEquals("验证码已发送，请注意查收", EntryFunnelRules.smsFeedback("bad"))
    }

    @Test
    fun authErrorMessageAndEntryFunnelGatesMatchRules() {
        val networkErr = ApiError(message = "request:fail timeout", kind = ApiError.Kind.NETWORK)
        assertEquals(
            EntryFunnelRules.AUTH_NETWORK_ERROR_MESSAGE,
            EntryFunnelRules.authErrorMessage(networkErr, fallback = "登录失败"),
        )
        assertFalse(EntryFunnelRules.AUTH_NETWORK_ERROR_MESSAGE.contains("timeout"))

        val businessErr = ApiError(message = "验证码已过期，请重新获取", kind = ApiError.Kind.BUSINESS)
        assertEquals("验证码已过期，请重新获取", EntryFunnelRules.authErrorMessage(businessErr, fallback = "登录失败"))
        assertEquals(
            "登录失败，请重试",
            EntryFunnelRules.authErrorMessage(ApiError(message = "", kind = ApiError.Kind.BUSINESS), fallback = "登录失败，请重试"),
        )

        assertTrue(EntryFunnelRules.shouldShowWelcome(hasViewed = false, isSignedIn = false))
        assertFalse(EntryFunnelRules.shouldShowWelcome(hasViewed = true, isSignedIn = false))
        assertFalse(EntryFunnelRules.shouldShowWelcome(hasViewed = false, isSignedIn = true))

        assertEquals(
            EntryFunnelRules.WelcomePrimaryOutcome.SHOW_AGREEMENT_SHEET,
            EntryFunnelRules.welcomePrimaryOutcome(isAgreed = false),
        )
        assertEquals(
            EntryFunnelRules.WelcomePrimaryOutcome.OPEN_LOGIN,
            EntryFunnelRules.welcomePrimaryOutcome(isAgreed = true),
        )

        assertEquals(
            EntryFunnelRules.LoginSubmitGate.SHOW_AGREEMENT_SHEET,
            EntryFunnelRules.loginSubmitGate("13800138000", "123456", isAgreed = false, isLogging = false),
        )
        assertEquals(
            EntryFunnelRules.LoginSubmitGate.SUBMIT,
            EntryFunnelRules.loginSubmitGate("13800138000", "123456", isAgreed = true, isLogging = false),
        )
        assertEquals(
            EntryFunnelRules.LoginSubmitGate.BLOCKED,
            EntryFunnelRules.loginSubmitGate("1380013", "123456", isAgreed = true, isLogging = false),
        )
        assertEquals(
            EntryFunnelRules.LoginSubmitGate.BLOCKED,
            EntryFunnelRules.loginSubmitGate("13800138000", "123456", isAgreed = true, isLogging = true),
        )

        assertEquals("登录 / 注册", EntryFunnelRules.loginButtonText(isLogging = false, isSlow = false))
        assertEquals("正在安全登录…", EntryFunnelRules.loginButtonText(isLogging = true, isSlow = false))
        assertEquals("网络稍慢，正在继续…", EntryFunnelRules.loginButtonText(isLogging = true, isSlow = true))

        assertFalse(EntryFunnelRules.resolveEntryFunnelAgreementState(storedAgreement = true, sessionActive = false))
        assertTrue(EntryFunnelRules.resolveEntryFunnelAgreementState(storedAgreement = true, sessionActive = true))
        assertFalse(
            EntryFunnelRules.shouldClearEntryFunnelAgreementSession(
                current = EntryFunnelPage.LOGIN,
                visibleRoutes = listOf(EntryFunnelPage.WELCOME),
            ),
        )
        assertTrue(
            EntryFunnelRules.shouldClearEntryFunnelAgreementSession(
                current = EntryFunnelPage.LOGIN,
                visibleRoutes = emptyList(),
            ),
        )
    }

    @Test
    fun inMemoryAgreementStoreAndModelManageSessionLifecycle() {
        val staleStore = InMemoryEntryFunnelAgreementStore(
            initialWelcomeViewed = false,
            initialAgreed = true,
            initialSessionActive = false,
        )
        val freshModel = EntryAgreementModel(staleStore)
        assertFalse("新会话必须丢弃遗留勾选", freshModel.hasAgreed)
        assertFalse(staleStore.hasConsentedAgreement())
        assertTrue(staleStore.isSessionActive)

        val activeStore = InMemoryEntryFunnelAgreementStore(
            initialAgreed = true,
            initialSessionActive = true,
        )
        assertTrue(EntryAgreementModel(activeStore).hasAgreed)

        val store = InMemoryEntryFunnelAgreementStore()
        val model = EntryAgreementModel(store)
        model.toggle()
        assertTrue(model.hasAgreed)
        assertTrue(store.hasConsentedAgreement())

        model.toggle()
        assertFalse(model.hasAgreed)
        assertFalse(store.hasConsentedAgreement())

        model.requestConsent()
        assertTrue(model.isSheetPresented)
        model.accept()
        assertTrue(model.hasAgreed)
        assertFalse(model.isSheetPresented)
        assertTrue(store.hasConsentedAgreement())

        model.deactivate(current = EntryFunnelPage.WELCOME, remaining = listOf(EntryFunnelPage.LOGIN))
        assertTrue(store.hasConsentedAgreement())
        assertTrue(store.isSessionActive)

        model.deactivate(current = EntryFunnelPage.LOGIN, remaining = emptyList())
        assertFalse(store.hasConsentedAgreement())
        assertFalse(store.isSessionActive)

        assertTrue(EntryFunnelRules.shouldShowWelcome(model.hasViewedWelcome, isSignedIn = false))
        model.markWelcomeViewed()
        assertTrue(model.hasViewedWelcome)
        assertFalse(EntryFunnelRules.shouldShowWelcome(model.hasViewedWelcome, isSignedIn = false))
    }

    @Test
    fun authFeedbackModelSwitchesToSlowAfterThreeSeconds() {
        val nowMs = AtomicLong(1_700_000_000_000L)
        val model = AuthFeedbackModel(nowMs = nowMs::get)

        model.begin()
        assertEquals(EntryFunnelRules.AuthenticationPhase.PENDING, model.feedback.phase)
        assertEquals("追分正在为您完成登录", model.feedback.message)
        assertEquals("正在安全登录…", model.buttonText)

        nowMs.addAndGet(2999L)
        model.tick()
        assertEquals(EntryFunnelRules.AuthenticationPhase.PENDING, model.feedback.phase)

        nowMs.addAndGet(1L)
        model.tick()
        assertEquals(EntryFunnelRules.AuthenticationPhase.SLOW, model.feedback.phase)
        assertEquals("网络有些慢，追分竭尽全力为您继续尝试中", model.feedback.message)
        assertEquals("网络稍慢，正在继续…", model.buttonText)

        model.end()
        assertFalse(model.feedback.visible)
        assertEquals("登录 / 注册", model.buttonText)
    }

    @Test
    fun welcomeBrowseAndMainAppMountRespectPrivacyConsent() {
        assertEquals(
            EntryFunnelRules.WelcomeBrowseOutcome.SHOW_AGREEMENT_SHEET,
            EntryFunnelRules.welcomeBrowseOutcome(isAgreed = false),
        )
        assertEquals(
            EntryFunnelRules.WelcomeBrowseOutcome.BROWSE,
            EntryFunnelRules.welcomeBrowseOutcome(isAgreed = true),
        )
        assertFalse(EntryFunnelRules.canMountMainApp(isSessionRestored = false, isWelcomePresented = false))
        assertFalse(EntryFunnelRules.canMountMainApp(isSessionRestored = true, isWelcomePresented = true))
        assertTrue(EntryFunnelRules.canMountMainApp(isSessionRestored = true, isWelcomePresented = false))
    }
}
