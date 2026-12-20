package cn.dianzaozao.zhuifen.features.linkentry

import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.start.QuickScanFlow
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 承接页状态：LOADING 解析或兑换中；PREVIEW 未登录预览；EXPIRED 短码失效；ERROR 网络或服务异常可重试。
 * 1:1 复刻 iOS `LinkEntryModel.swift`。
 */
class LinkEntryModel(
    private val flow: LinkEntryFlow,
    initialState: LinkEntryState = LinkEntryState(),
    val skipAutoStart: Boolean = false,
    val previewNow: Instant? = null,
) {
    enum class Stage {
        LOADING,
        PREVIEW,
        EXPIRED,
        ERROR,
    }

    data class LinkEntryState(
        val stage: Stage = Stage.LOADING,
        val errorMessage: String = "",
        val inviter: LinkEntryInviter = LinkEntryInviter(name = "", avatar = ""),
        val expiresAt: String = "",
        /** 视图消费后调用 [clearConfirmation]，避免重复压栈。 */
        val didConfirm: Boolean = false,
    )

    constructor(
        session: SessionStore,
        quickScan: QuickScanFlow,
    ) : this(
        flow = LinkEntryFlow(session = session, quickScan = quickScan),
    )

    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<LinkEntryState> = _state.asStateFlow()

    private var started: Boolean = false

    val stage: Stage get() = _state.value.stage
    val errorMessage: String get() = _state.value.errorMessage
    val inviter: LinkEntryInviter get() = _state.value.inviter
    val expiresAt: String get() = _state.value.expiresAt
    val didConfirm: Boolean get() = _state.value.didConfirm

    suspend fun begin(code: String) {
        started = true
        apply(flow.begin(code))
    }

    suspend fun resume() {
        if (!started) return
        apply(flow.resume())
    }

    suspend fun retry() {
        _state.update { it.copy(stage = Stage.LOADING) }
        val action = flow.retry()
        // 被忽略（已有请求在途或登录态刚变化）时退回错误态，不让页面停在加载中。
        if (action is LinkEntryAction.Ignore) {
            _state.update { it.copy(stage = Stage.ERROR) }
            return
        }
        apply(action)
    }

    fun clearConfirmation() {
        _state.update { it.copy(didConfirm = false) }
    }

    private fun apply(action: LinkEntryAction) {
        when (action) {
            is LinkEntryAction.AwaitLogin -> {
                _state.update {
                    it.copy(
                        inviter = action.inviter,
                        expiresAt = action.expiresAt,
                        stage = Stage.PREVIEW,
                    )
                }
            }
            LinkEntryAction.Confirm -> {
                _state.update { it.copy(didConfirm = true) }
            }
            is LinkEntryAction.Expired -> {
                _state.update {
                    it.copy(
                        errorMessage = action.message,
                        stage = Stage.EXPIRED,
                    )
                }
            }
            is LinkEntryAction.Error -> {
                _state.update {
                    it.copy(
                        errorMessage = action.message,
                        stage = Stage.ERROR,
                    )
                }
            }
            LinkEntryAction.Ignore -> Unit
        }
    }

    companion object {
        /** 供单元测试与 Robolectric 快照同步预填，不触发自动跳转或网络请求。 */
        fun preloaded(
            stage: Stage = Stage.PREVIEW,
            inviter: LinkEntryInviter = LinkEntryInviter(name = "阿豪", avatar = ""),
            expiresAt: String = "2030-01-01T00:05:00Z",
            errorMessage: String = "",
            didConfirm: Boolean = false,
            previewNow: Instant? = Instant.parse("2030-01-01T00:00:30Z"),
        ): LinkEntryModel = LinkEntryModel(
            flow = LinkEntryFlow(
                currentIdentity = { null },
                previewInvite = { LinkEntryPreviewResponse(success = false, message = LinkEntryFlow.EXPIRED_MESSAGE) },
                resolveInvite = {
                    cn.dianzaozao.zhuifen.features.match.rules.MatchInviteResolveResponse(
                        success = false,
                        message = LinkEntryFlow.EXPIRED_MESSAGE,
                    )
                },
                handoffResolved = { _, _, _, _ -> false },
            ),
            initialState = LinkEntryState(
                stage = stage,
                errorMessage = errorMessage,
                inviter = inviter,
                expiresAt = expiresAt,
                didConfirm = didConfirm,
            ),
            skipAutoStart = true,
            previewNow = previewNow,
        )
    }
}
