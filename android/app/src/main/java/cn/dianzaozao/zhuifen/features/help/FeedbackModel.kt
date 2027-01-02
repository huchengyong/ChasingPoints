package cn.dianzaozao.zhuifen.features.help

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

data class FeedbackUiState(
    val category: FeedbackCategory = FeedbackCategory.FEEDBACK,
    val content: String = "",
    val contact: String = "",
    val target: FeedbackTarget? = null,
    val isSubmitting: Boolean = false,
    val validationMessage: String? = null,
) {
    val canSubmit: Boolean
        get() = !isSubmitting
}

/** 帮助、投诉与举报表单，对应小程序 `subPages/help/feedback.vue` 与 iOS `FeedbackModel.swift`。 */
class FeedbackModel(
    private val session: SessionStore,
    private val api: FeedbackApi = FeedbackApi(session),
    initialCategory: FeedbackCategory = FeedbackCategory.FEEDBACK,
    initialContent: String? = null,
    target: FeedbackTarget? = null,
) {
    sealed interface Outcome {
        data object Success : Outcome
        data class Validation(val message: String) : Outcome
        data class Failure(val message: String) : Outcome

        /** 身份或页面已变化，迟到的结果不提示。 */
        data object Discarded : Outcome
    }

    private val _state = MutableStateFlow(
        FeedbackUiState(
            category = initialCategory,
            content = initialContent
                ?.takeIf { it.isNotEmpty() }
                ?.take(FeedbackRules.MAX_CONTENT_LENGTH)
                .orEmpty(),
            target = target?.takeIf { it.id > 0L },
        ),
    )
    val state: StateFlow<FeedbackUiState> = _state.asStateFlow()

    val canSubmit: Boolean
        get() = _state.value.canSubmit

    fun selectCategory(category: FeedbackCategory) {
        _state.value = _state.value.copy(category = category)
    }

    fun updateContent(value: String) {
        val clamped = if (value.length > FeedbackRules.MAX_CONTENT_LENGTH) {
            value.take(FeedbackRules.MAX_CONTENT_LENGTH)
        } else {
            value
        }
        _state.value = _state.value.copy(
            content = clamped,
            validationMessage = null,
        )
    }

    fun updateContact(value: String) {
        _state.value = _state.value.copy(contact = value)
    }

    suspend fun submit(): Outcome {
        val current = _state.value
        if (current.isSubmitting) return Outcome.Discarded
        val payload = FeedbackRules.payload(
            category = current.category,
            content = current.content,
            contact = current.contact,
            target = current.target,
        )
        if (payload.content.isEmpty()) {
            _state.value = current.copy(validationMessage = EMPTY_CONTENT_MESSAGE)
            return Outcome.Validation(EMPTY_CONTENT_MESSAGE)
        }

        val owner = session.currentIdentity
        _state.value = current.copy(isSubmitting = true, validationMessage = null)

        return try {
            val response = api.create(payload)
            if (session.currentIdentity != owner) {
                _state.value = _state.value.copy(isSubmitting = false)
                return Outcome.Discarded
            }
            if (!response.success) {
                _state.value = _state.value.copy(isSubmitting = false)
                val message = response.message.orEmpty()
                return Outcome.Failure(message.ifEmpty { DEFAULT_FAILURE_MESSAGE })
            }
            reset()
            Outcome.Success
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                _state.value = _state.value.copy(isSubmitting = false)
                throw error
            }
            if (session.currentIdentity != owner) {
                _state.value = _state.value.copy(isSubmitting = false)
                return Outcome.Discarded
            }
            _state.value = _state.value.copy(isSubmitting = false)
            val message = (error as? ApiError)?.message.orEmpty()
            Outcome.Failure(message.ifEmpty { DEFAULT_FAILURE_MESSAGE })
        }
    }

    private fun reset() {
        _state.value = FeedbackUiState()
    }

    companion object {
        private const val EMPTY_CONTENT_MESSAGE = "请输入投诉举报或反馈内容"
        private const val DEFAULT_FAILURE_MESSAGE = "提交失败，请稍后重试"
    }
}
