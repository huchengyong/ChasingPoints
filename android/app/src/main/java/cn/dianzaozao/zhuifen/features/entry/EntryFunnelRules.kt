package cn.dianzaozao.zhuifen.features.entry

import android.content.Context
import cn.dianzaozao.zhuifen.core.network.ApiError

/** 入口漏斗内的页面，对应小程序中 `ENTRY_FUNNEL_ROUTES` 的两条路由。 */
enum class EntryFunnelPage {
    WELCOME,
    LOGIN,
}

/** 欢迎页与登录页的规则，逐条对应 `uniapp/utils/entry-funnel.js` 与 iOS `EntryFunnelRules.swift`。 */
object EntryFunnelRules {
    /** 对应 `AUTH_SLOW_FEEDBACK_DELAY`。 */
    const val AUTH_SLOW_FEEDBACK_DELAY_MS: Int = 3000

    /** 对应 `AUTH_NETWORK_ERROR_MESSAGE`。 */
    const val AUTH_NETWORK_ERROR_MESSAGE: String = "网络不太稳定，登录超时，请检查网络后重试"

    private val PHONE_REGEX = Regex("^1[3-9][0-9]{9}$")

    enum class AuthenticationPhase {
        IDLE,
        PENDING,
        SLOW,
    }

    data class AuthenticationGate(
        val isAuthenticating: Boolean,
        val canStart: Boolean,
        val canLeave: Boolean,
        val shouldHandleResult: Boolean,
    )

    data class AuthenticationFeedback(
        val visible: Boolean,
        val phase: AuthenticationPhase,
        val message: String,
    )

    data class WelcomeActions(
        val primaryText: String,
        val tertiaryText: String,
    )

    enum class WelcomePrimaryOutcome {
        SHOW_AGREEMENT_SHEET,
        OPEN_LOGIN,
    }

    enum class WelcomeBrowseOutcome {
        SHOW_AGREEMENT_SHEET,
        BROWSE,
    }

    enum class LoginSubmitGate {
        /** 表单未就绪，按钮不可提交。 */
        BLOCKED,

        /** 表单就绪但未同意协议，先弹协议确认。 */
        SHOW_AGREEMENT_SHEET,
        SUBMIT,
    }

    /** 原生端固定手机号登录，取非微信/华为端文案。 */
    val welcomeActions = WelcomeActions(
        primaryText = "手机号登录 / 注册",
        tertiaryText = "先逛逛",
    )

    fun shouldShowWelcome(hasViewed: Boolean, isSignedIn: Boolean): Boolean =
        !hasViewed && !isSignedIn

    fun canMountMainApp(isSessionRestored: Boolean, isWelcomePresented: Boolean): Boolean =
        isSessionRestored && !isWelcomePresented

    fun welcomePrimaryOutcome(isAgreed: Boolean): WelcomePrimaryOutcome =
        if (isAgreed) WelcomePrimaryOutcome.OPEN_LOGIN else WelcomePrimaryOutcome.SHOW_AGREEMENT_SHEET

    fun welcomeBrowseOutcome(isAgreed: Boolean): WelcomeBrowseOutcome =
        if (isAgreed) WelcomeBrowseOutcome.BROWSE else WelcomeBrowseOutcome.SHOW_AGREEMENT_SHEET

    fun loginSubmitGate(
        phone: String,
        code: String,
        isAgreed: Boolean,
        isLogging: Boolean,
    ): LoginSubmitGate {
        if (!canAttemptLogin(phone = phone, code = code, isLogging = isLogging)) {
            return LoginSubmitGate.BLOCKED
        }
        return if (isAgreed) LoginSubmitGate.SUBMIT else LoginSubmitGate.SHOW_AGREEMENT_SHEET
    }

    fun loginButtonText(isLogging: Boolean, isSlow: Boolean): String {
        if (!isLogging) return "登录 / 注册"
        return if (isSlow) "网络稍慢，正在继续…" else "正在安全登录…"
    }

    fun authenticationGate(
        isLoggingIn: Boolean,
        isPageActive: Boolean = true,
    ): AuthenticationGate {
        val isAuthenticating = isLoggingIn
        val canInteract = isPageActive && !isAuthenticating
        return AuthenticationGate(
            isAuthenticating = isAuthenticating,
            canStart = canInteract,
            canLeave = canInteract,
            shouldHandleResult = isPageActive,
        )
    }

    fun authenticationPhase(isAuthenticating: Boolean, elapsedMs: Int): AuthenticationPhase {
        if (!isAuthenticating) return AuthenticationPhase.IDLE
        return if (elapsedMs >= AUTH_SLOW_FEEDBACK_DELAY_MS) {
            AuthenticationPhase.SLOW
        } else {
            AuthenticationPhase.PENDING
        }
    }

    fun authenticationFeedback(isAuthenticating: Boolean, isSlow: Boolean): AuthenticationFeedback {
        if (!isAuthenticating) {
            return AuthenticationFeedback(
                visible = false,
                phase = AuthenticationPhase.IDLE,
                message = "",
            )
        }
        return if (isSlow) {
            AuthenticationFeedback(
                visible = true,
                phase = AuthenticationPhase.SLOW,
                message = "网络有些慢，追分竭尽全力为您继续尝试中",
            )
        } else {
            AuthenticationFeedback(
                visible = true,
                phase = AuthenticationPhase.PENDING,
                message = "追分正在为您完成登录",
            )
        }
    }

    fun authErrorMessage(error: Throwable, fallback: String): String {
        if (error is ApiError && error.kind == ApiError.Kind.NETWORK) {
            return AUTH_NETWORK_ERROR_MESSAGE
        }
        val message = (error as? ApiError)?.message ?: error.message.orEmpty()
        return message.ifEmpty { fallback }
    }

    fun isPhoneValid(phone: String): Boolean = PHONE_REGEX.matches(phone.trim())

    fun isCodeValid(code: String): Boolean {
        val value = code.trim()
        return value.length == 6 && value.all { it in '0'..'9' }
    }

    fun canRequestSms(phone: String, countdown: Int, isSending: Boolean): Boolean =
        isPhoneValid(phone) && countdown <= 0 && !isSending

    fun canAttemptLogin(phone: String, code: String, isLogging: Boolean): Boolean =
        isPhoneValid(phone) && isCodeValid(code) && !isLogging

    fun canSubmitLogin(phone: String, code: String, isAgreed: Boolean, isLogging: Boolean): Boolean =
        canAttemptLogin(phone = phone, code = code, isLogging = isLogging) && isAgreed

    fun phoneError(phone: String): String {
        val value = phone.trim()
        if (value.isEmpty()) return ""
        return if (isPhoneValid(value)) "" else "请输入正确的手机号"
    }

    fun codeError(code: String): String {
        val value = code.trim()
        if (value.isEmpty()) return ""
        return if (isCodeValid(value)) "" else "请输入6位验证码"
    }

    fun maskPhone(phone: String): String {
        val value = phone.trim()
        if (!isPhoneValid(value)) return ""
        return "${value.take(3)}****${value.takeLast(4)}"
    }

    fun smsFeedback(phone: String): String {
        val masked = maskPhone(phone)
        return if (masked.isEmpty()) "验证码已发送，请注意查收" else "验证码已发送至 $masked"
    }

    fun resolveEntryFunnelAgreementState(
        storedAgreement: Boolean,
        sessionActive: Boolean,
    ): Boolean = if (sessionActive) storedAgreement else false

    fun shouldClearEntryFunnelAgreementSession(
        current: EntryFunnelPage,
        visibleRoutes: List<EntryFunnelPage>,
    ): Boolean = visibleRoutes.none { it != current }
}

/** 欢迎页与登录页共用的协议勾选与欢迎页浏览持久化接口。 */
interface EntryFunnelAgreementStore {
    fun hasViewedWelcome(): Boolean
    fun markWelcomeViewed()
    fun hasConsentedAgreement(): Boolean
    fun markAgreementConsented()

    /** 进入入口漏斗页：恢复本会话内的勾选；新会话丢弃上次遗留的勾选。 */
    fun activateSession(): Boolean = hasConsentedAgreement()

    fun setAgreementConsented(agreed: Boolean) {
        if (agreed) markAgreementConsented()
    }

    /** 离开入口漏斗页：漏斗内已无其他页面时清掉协议状态。 */
    fun deactivateSession(current: EntryFunnelPage, remaining: List<EntryFunnelPage>) = Unit
}

/** 纯内存实现，供 JVM 单元测试与预览复用。 */
class InMemoryEntryFunnelAgreementStore(
    initialWelcomeViewed: Boolean = false,
    initialAgreed: Boolean = false,
    initialSessionActive: Boolean = initialAgreed,
) : EntryFunnelAgreementStore {
    private val lock = Any()
    private var welcomeViewed: Boolean = initialWelcomeViewed
    private var agreed: Boolean = initialAgreed
    private var sessionActive: Boolean = initialSessionActive

    val isSessionActive: Boolean
        get() = synchronized(lock) { sessionActive }

    override fun hasViewedWelcome(): Boolean = synchronized(lock) { welcomeViewed }

    override fun markWelcomeViewed() {
        synchronized(lock) {
            welcomeViewed = true
        }
    }

    override fun hasConsentedAgreement(): Boolean = synchronized(lock) { agreed }

    override fun markAgreementConsented() {
        synchronized(lock) {
            agreed = true
            sessionActive = true
        }
    }

    override fun setAgreementConsented(agreed: Boolean) {
        synchronized(lock) {
            this.agreed = agreed
        }
    }

    override fun activateSession(): Boolean = synchronized(lock) {
        val resolved = EntryFunnelRules.resolveEntryFunnelAgreementState(
            storedAgreement = agreed,
            sessionActive = sessionActive,
        )
        val wasActive = sessionActive
        sessionActive = true
        if (!wasActive) {
            agreed = false
        }
        resolved
    }

    override fun deactivateSession(current: EntryFunnelPage, remaining: List<EntryFunnelPage>) {
        if (!EntryFunnelRules.shouldClearEntryFunnelAgreementSession(current, remaining)) return
        synchronized(lock) {
            agreed = false
            sessionActive = false
        }
    }
}

/** SharedPreferences 同步持久化实现，避免启动首帧判断欢迎页时发生异步阻塞。 */
class SharedPreferencesEntryFunnelAgreementStore(
    context: Context,
) : EntryFunnelAgreementStore {
    private val prefs = (context.applicationContext ?: context)
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun hasViewedWelcome(): Boolean =
        prefs.getBoolean(WELCOME_VIEWED_KEY, false)

    override fun markWelcomeViewed() {
        prefs.edit().putBoolean(WELCOME_VIEWED_KEY, true).apply()
    }

    override fun hasConsentedAgreement(): Boolean =
        prefs.getBoolean(AGREEMENT_KEY, false)

    override fun markAgreementConsented() {
        prefs.edit()
            .putBoolean(AGREEMENT_KEY, true)
            .putBoolean(SESSION_KEY, true)
            .apply()
    }

    override fun setAgreementConsented(agreed: Boolean) {
        prefs.edit().putBoolean(AGREEMENT_KEY, agreed).apply()
    }

    override fun activateSession(): Boolean {
        val sessionActive = prefs.getBoolean(SESSION_KEY, false)
        val agreed = EntryFunnelRules.resolveEntryFunnelAgreementState(
            storedAgreement = prefs.getBoolean(AGREEMENT_KEY, false),
            sessionActive = sessionActive,
        )
        prefs.edit().apply {
            putBoolean(SESSION_KEY, true)
            if (!sessionActive) {
                remove(AGREEMENT_KEY)
            }
        }.apply()
        return agreed
    }

    override fun deactivateSession(current: EntryFunnelPage, remaining: List<EntryFunnelPage>) {
        if (!EntryFunnelRules.shouldClearEntryFunnelAgreementSession(current, remaining)) return
        prefs.edit()
            .remove(AGREEMENT_KEY)
            .remove(SESSION_KEY)
            .apply()
    }

    companion object {
        const val PREFS_NAME = "entry_funnel_agreement"
        const val AGREEMENT_KEY = "entry_funnel_agreement_accepted"
        const val SESSION_KEY = "entry_funnel_session_active"
        const val WELCOME_VIEWED_KEY = "welcome_page_viewed"
    }
}
