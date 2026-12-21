package cn.dianzaozao.zhuifen.features.entry

import kotlin.math.max
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EntryAgreementState(
    val hasAgreed: Boolean = false,
    val isSheetPresented: Boolean = false,
)

/** 欢迎页与登录页共用的协议勾选状态；离开漏斗的最后一个页面时清空。 */
class EntryAgreementModel(
    private val store: EntryFunnelAgreementStore,
) {
    private val _state = MutableStateFlow(
        EntryAgreementState(
            hasAgreed = store.activateSession(),
            isSheetPresented = false,
        ),
    )
    val state: StateFlow<EntryAgreementState> = _state.asStateFlow()

    val hasAgreed: Boolean
        get() = _state.value.hasAgreed

    val isSheetPresented: Boolean
        get() = _state.value.isSheetPresented

    val hasViewedWelcome: Boolean
        get() = store.hasViewedWelcome()

    fun toggle() {
        val next = !_state.value.hasAgreed
        _state.value = _state.value.copy(hasAgreed = next)
        store.setAgreementConsented(next)
    }

    fun requestConsent() {
        _state.value = _state.value.copy(isSheetPresented = true)
    }

    fun closeSheet() {
        _state.value = _state.value.copy(isSheetPresented = false)
    }

    fun accept() {
        _state.value = EntryAgreementState(hasAgreed = true, isSheetPresented = false)
        store.markAgreementConsented()
    }

    fun markWelcomeViewed() {
        store.markWelcomeViewed()
    }

    fun deactivate(current: EntryFunnelPage, remaining: List<EntryFunnelPage>) {
        store.deactivateSession(current = current, remaining = remaining)
    }
}

data class AuthFeedbackState(
    val isAuthenticating: Boolean = false,
    val isSlow: Boolean = false,
) {
    val feedback: EntryFunnelRules.AuthenticationFeedback
        get() = EntryFunnelRules.authenticationFeedback(
            isAuthenticating = isAuthenticating,
            isSlow = isSlow,
        )

    val buttonText: String
        get() = EntryFunnelRules.loginButtonText(
            isLogging = isAuthenticating,
            isSlow = isSlow,
        )
}

/** 登录中的反馈文案：三秒后从「完成登录」升级为「网络有些慢」。 */
class AuthFeedbackModel(
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(AuthFeedbackState())
    val state: StateFlow<AuthFeedbackState> = _state.asStateFlow()

    val isAuthenticating: Boolean
        get() = _state.value.isAuthenticating

    val isSlow: Boolean
        get() = _state.value.isSlow

    val feedback: EntryFunnelRules.AuthenticationFeedback
        get() = _state.value.feedback

    val buttonText: String
        get() = _state.value.buttonText

    private var startedAtMs: Long? = null

    fun begin() {
        startedAtMs = nowMs()
        _state.value = AuthFeedbackState(isAuthenticating = true, isSlow = false)
    }

    /** 页面按固定间隔调用；规则只用开始时间与会话状态判断是否进入慢速阶段。 */
    fun tick() {
        val started = startedAtMs ?: return
        if (!_state.value.isAuthenticating) return
        val elapsedMs = max(0L, nowMs() - started).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val slow = EntryFunnelRules.authenticationPhase(
            isAuthenticating = true,
            elapsedMs = elapsedMs,
        ) == EntryFunnelRules.AuthenticationPhase.SLOW
        if (slow != _state.value.isSlow) {
            _state.value = _state.value.copy(isSlow = slow)
        }
    }

    fun end() {
        startedAtMs = null
        _state.value = AuthFeedbackState(isAuthenticating = false, isSlow = false)
    }
}
