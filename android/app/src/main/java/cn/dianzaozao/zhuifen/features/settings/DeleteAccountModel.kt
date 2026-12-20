package cn.dianzaozao.zhuifen.features.settings

import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 注销账号两步弹层状态模型，1:1 复刻 `iOS/iOS/Features/Settings/DeleteAccountModel.swift`。
 *
 * Step 1 展示风险确认，Step 2 通过已绑定手机号 + 短信验证码（scene=`delete_account`）复核，
 * 并调用 `SessionStore.deleteAccount`（请求体包含 `confirm_text = "注销账号"`）。
 */
class DeleteAccountModel(
    private val session: SessionStore,
) {
    enum class Step {
        WARNING,
        VERIFY,
    }

    sealed interface SubmitResult {
        data object Success : SubmitResult
        data class Failure(val message: String) : SubmitResult
        data object Ignored : SubmitResult
    }

    data class State(
        val step: Step = Step.WARNING,
        val phone: String = "",
        val smsCode: String = "",
        val isSendingSms: Boolean = false,
        val isSubmitting: Boolean = false,
    )

    private val lock = Any()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val step: Step
        get() = _state.value.step

    val phone: String
        get() = _state.value.phone

    val smsCode: String
        get() = _state.value.smsCode

    val isSendingSms: Boolean
        get() = _state.value.isSendingSms

    val isSubmitting: Boolean
        get() = _state.value.isSubmitting

    val hasBoundPhone: Boolean
        get() = !session.user.value?.phone.isNullOrEmpty()

    fun open() {
        synchronized(lock) {
            if (_state.value.isSubmitting) return
            _state.value = State(step = Step.WARNING)
        }
    }

    fun continueToVerify() {
        synchronized(lock) {
            if (_state.value.isSubmitting) return
            _state.value = _state.value.copy(step = Step.VERIFY)
        }
    }

    fun close(): Boolean = synchronized(lock) {
        if (_state.value.isSubmitting) return false
        _state.value = _state.value.copy(step = Step.WARNING)
        true
    }

    fun updatePhone(raw: String) {
        val sanitized = raw.filter { it in '0'..'9' }.take(11)
        synchronized(lock) {
            if (_state.value.isSubmitting) return
            _state.value = _state.value.copy(phone = sanitized)
        }
    }

    fun updateSmsCode(raw: String) {
        val sanitized = raw.filter { it in '0'..'9' }.take(6)
        synchronized(lock) {
            if (_state.value.isSubmitting) return
            _state.value = _state.value.copy(smsCode = sanitized)
        }
    }

    suspend fun sendSms(): String? {
        val (identity, phoneValue) = synchronized(lock) {
            val current = _state.value
            if (current.isSendingSms) return null
            val trimmed = current.phone.trim()
            if (!PHONE_REGEX.matches(trimmed)) {
                return "请输入已绑定的完整手机号"
            }
            val id = session.currentIdentity ?: return null
            _state.value = current.copy(isSendingSms = true)
            id to trimmed
        }

        return try {
            session.sendSms(phone = phoneValue, scene = "delete_account")
            synchronized(lock) {
                _state.value = _state.value.copy(isSendingSms = false)
                if (session.currentIdentity != identity) null else "注销验证码已发送"
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(lock) { _state.value = _state.value.copy(isSendingSms = false) }
                throw error
            }
            synchronized(lock) {
                _state.value = _state.value.copy(isSendingSms = false)
                if (session.currentIdentity != identity) {
                    null
                } else {
                    errorMessage(error, fallback = "验证码发送失败")
                }
            }
        }
    }

    suspend fun submit(): SubmitResult {
        val (identity, codeValue) = synchronized(lock) {
            val current = _state.value
            if (current.isSubmitting) return SubmitResult.Ignored
            val phoneValue = current.phone.trim()
            val trimmedCode = current.smsCode.trim()
            if (!PHONE_REGEX.matches(phoneValue) || !SMS_CODE_REGEX.matches(trimmedCode)) {
                return SubmitResult.Failure("请填写完整手机号和注销验证码")
            }
            val id = session.currentIdentity ?: return SubmitResult.Ignored
            _state.value = current.copy(isSubmitting = true)
            id to trimmedCode
        }

        return try {
            session.deleteAccount(smsCode = codeValue)
            synchronized(lock) {
                _state.value = _state.value.copy(isSubmitting = false)
                // 会话已由 deleteAccount 清理；迟到结果不属于当前身份时不再提示。
                if (session.currentIdentity == null) {
                    SubmitResult.Success
                } else {
                    SubmitResult.Ignored
                }
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(lock) { _state.value = _state.value.copy(isSubmitting = false) }
                throw error
            }
            synchronized(lock) {
                _state.value = _state.value.copy(isSubmitting = false)
                if (session.currentIdentity != identity) {
                    SubmitResult.Ignored
                } else {
                    SubmitResult.Failure(errorMessage(error, fallback = "注销失败，请重试"))
                }
            }
        }
    }

    private fun errorMessage(error: Throwable, fallback: String): String {
        val text = error.message?.trim().orEmpty()
        return text.ifEmpty { fallback }
    }

    companion object {
        private val PHONE_REGEX = Regex("^1[3-9]\\d{9}$")
        private val SMS_CODE_REGEX = Regex("^\\d{6}$")
    }
}
