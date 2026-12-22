package cn.dianzaozao.zhuifen.features.auth

import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.entry.EntryFunnelAgreementStore
import cn.dianzaozao.zhuifen.features.entry.EntryFunnelPage
import cn.dianzaozao.zhuifen.features.entry.EntryFunnelRules
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

data class LoginUiState(
    val phone: String = "",
    val code: String = "",
    val isSending: Boolean = false,
    val countdownSeconds: Int = 0,
    val isAuthenticating: Boolean = false,
    val isSlow: Boolean = false,
    val hasAgreed: Boolean = false,
    val isAgreementSheetPresented: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
) {
    val isBusy: Boolean
        get() = isSending || isAuthenticating

    val phoneError: String
        get() = EntryFunnelRules.phoneError(phone)

    val codeError: String
        get() = EntryFunnelRules.codeError(code)

    val canRequestSms: Boolean
        get() = EntryFunnelRules.canRequestSms(
            phone = phone,
            countdown = countdownSeconds,
            isSending = isBusy,
        )

    val canSubmit: Boolean
        get() = EntryFunnelRules.canAttemptLogin(
            phone = phone,
            code = code,
            isLogging = isAuthenticating,
        )

    val buttonText: String
        get() = EntryFunnelRules.loginButtonText(
            isLogging = isAuthenticating,
            isSlow = isSlow,
        )

    val authFeedback: EntryFunnelRules.AuthenticationFeedback
        get() = EntryFunnelRules.authenticationFeedback(
            isAuthenticating = isAuthenticating,
            isSlow = isSlow,
        )

    val sendCodeText: String
        get() = when {
            countdownSeconds > 0 -> "${countdownSeconds}s 后重试"
            isSending -> "发送中..."
            else -> "获取验证码"
        }
}

/** 手机号短信登录表单与状态机，与 iOS `LoginView.swift` 规则 1:1 对齐。 */
class LoginModel(
    private val session: SessionStore,
    private val agreementStore: EntryFunnelAgreementStore,
    private val nowMs: () -> Long = System::currentTimeMillis,
    initialError: String? = null,
) {
    private val _state = MutableStateFlow(
        LoginUiState(
            hasAgreed = agreementStore.activateSession(),
            message = initialError,
            isError = initialError != null,
        ),
    )
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    private var resendAfterMs: Long? = null
    private var authStartedAtMs: Long? = null

    fun updatePhone(raw: String) {
        val sanitized = raw.filter { it in '0'..'9' }.take(11)
        _state.value = _state.value.copy(phone = sanitized, message = null)
    }

    fun updateCode(raw: String) {
        val sanitized = raw.filter { it in '0'..'9' }.take(6)
        _state.value = _state.value.copy(code = sanitized, message = null)
    }

    fun toggleAgreement() {
        if (_state.value.isAuthenticating) return
        val next = !_state.value.hasAgreed
        _state.value = _state.value.copy(hasAgreed = next)
        agreementStore.setAgreementConsented(next)
    }

    fun dismissAgreementSheet() {
        _state.value = _state.value.copy(isAgreementSheetPresented = false)
    }

    fun tickCountdown() {
        val target = resendAfterMs ?: return
        val remainingMs = target - nowMs()
        val remainingSeconds = if (remainingMs <= 0L) {
            resendAfterMs = null
            0
        } else {
            ((remainingMs + 999L) / 1000L).toInt()
        }
        if (remainingSeconds != _state.value.countdownSeconds) {
            _state.value = _state.value.copy(countdownSeconds = remainingSeconds)
        }
    }

    fun tickAuthFeedback() {
        val started = authStartedAtMs ?: return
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

    suspend fun sendCode(): Boolean {
        tickCountdown()
        val current = _state.value
        if (!EntryFunnelRules.canRequestSms(
                phone = current.phone,
                countdown = current.countdownSeconds,
                isSending = current.isBusy,
            )
        ) {
            return false
        }

        val requestedPhone = current.phone
        _state.value = current.copy(isSending = true, message = null)
        return try {
            session.sendSms(phone = requestedPhone)
            resendAfterMs = nowMs() + SMS_COOLDOWN_MS
            _state.value = _state.value.copy(
                isSending = false,
                countdownSeconds = SMS_COOLDOWN_SECONDS,
                message = EntryFunnelRules.smsFeedback(requestedPhone),
                isError = false,
            )
            true
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                _state.value = _state.value.copy(isSending = false)
                throw error
            }
            _state.value = _state.value.copy(
                isSending = false,
                message = EntryFunnelRules.authErrorMessage(error, fallback = "发送失败，请重试"),
                isError = true,
            )
            false
        }
    }

    /** 提交登录；若未同意协议则先弹出协议确认层并返回 `false`。 */
    suspend fun submitLogin(): Boolean {
        val current = _state.value
        return when (
            EntryFunnelRules.loginSubmitGate(
                phone = current.phone,
                code = current.code,
                isAgreed = current.hasAgreed,
                isLogging = current.isAuthenticating,
            )
        ) {
            EntryFunnelRules.LoginSubmitGate.BLOCKED -> false
            EntryFunnelRules.LoginSubmitGate.SHOW_AGREEMENT_SHEET -> {
                _state.value = current.copy(isAgreementSheetPresented = true)
                false
            }
            EntryFunnelRules.LoginSubmitGate.SUBMIT -> performLogin()
        }
    }

    suspend fun acceptAgreementAndLogin(): Boolean {
        agreementStore.markAgreementConsented()
        _state.value = _state.value.copy(
            hasAgreed = true,
            isAgreementSheetPresented = false,
        )
        return performLogin()
    }

    fun onDispose() {
        agreementStore.deactivateSession(current = EntryFunnelPage.LOGIN, remaining = emptyList())
    }

    private suspend fun performLogin(): Boolean {
        val current = _state.value
        if (!EntryFunnelRules.canAttemptLogin(
                phone = current.phone,
                code = current.code,
                isLogging = current.isAuthenticating,
            )
        ) {
            return false
        }
        if (!current.hasAgreed) {
            _state.value = current.copy(isAgreementSheetPresented = true)
            return false
        }

        val phone = current.phone
        val code = current.code
        authStartedAtMs = nowMs()
        _state.value = current.copy(
            isAuthenticating = true,
            isSlow = false,
            message = null,
            isError = false,
        )

        return try {
            session.login(phone = phone, code = code)
            agreementStore.markWelcomeViewed()
            authStartedAtMs = null
            _state.value = _state.value.copy(
                isAuthenticating = false,
                isSlow = false,
            )
            true
        } catch (error: Throwable) {
            authStartedAtMs = null
            if (error is CancellationException && !coroutineContext.isActive) {
                _state.value = _state.value.copy(isAuthenticating = false, isSlow = false)
                throw error
            }
            _state.value = _state.value.copy(
                isAuthenticating = false,
                isSlow = false,
                message = EntryFunnelRules.authErrorMessage(error, fallback = "登录失败，请重试"),
                isError = true,
            )
            false
        }
    }

    companion object {
        const val SMS_COOLDOWN_SECONDS: Int = 60
        const val SMS_COOLDOWN_MS: Long = SMS_COOLDOWN_SECONDS * 1000L
    }
}
