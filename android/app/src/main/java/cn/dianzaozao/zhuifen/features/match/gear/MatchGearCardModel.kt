package cn.dianzaozao.zhuifen.features.match.gear

import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearMatchResponse
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.gear.GearApi
import cn.dianzaozao.zhuifen.features.match.rules.GearMatchDraft
import cn.dianzaozao.zhuifen.features.match.rules.GearMatchLoader
import cn.dianzaozao.zhuifen.features.match.rules.GearMatchRules
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 「本场用杆」卡片状态模型，1:1 复刻 iOS `MatchGearCardModel.swift`：
 * 读取失败只影响这张卡片，服务端不认本场选手时整卡隐藏。
 */
class MatchGearCardModel(
    private val session: SessionStore,
    val matchId: Long,
    private val enabled: Boolean,
    private val api: GearApi = GearApi(session),
    private val nowProvider: () -> Instant = Instant::now,
    initialState: MatchGearCardState = MatchGearCardState(),
    val skipAutoLoad: Boolean = false,
) {
    sealed interface Phase {
        data object Hidden : Phase
        data object Loading : Phase
        data class Failed(val message: String) : Phase
        data class Ready(val data: GearMatchResponse) : Phase
    }

    /** 修改弹层的草稿与装备列表；草稿只随弹层生命周期存在。 */
    data class EditorState(
        val visible: Boolean = false,
        val saving: Boolean = false,
        val draft: GearMatchDraft = GearMatchDraft(),
        val items: List<GearItemInfo> = emptyList(),
        val itemsLoading: Boolean = false,
        val itemsError: String = "",
    )

    data class MatchGearCardState(
        val phase: Phase = Phase.Hidden,
        val editor: EditorState = EditorState(),
    )

    private val lock = Any()
    private var itemsToken: Int = 0

    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<MatchGearCardState> = _state.asStateFlow()

    private val loader = GearMatchLoader(
        request = { id -> api.match(matchId = id) },
        readIdentity = {
            val identity = session.currentIdentity
            GearMatchLoader.Identity(
                userId = identity?.userId,
                generation = identity?.generation,
            )
        },
    )

    val phase: Phase
        get() = _state.value.phase

    val editor: EditorState
        get() = _state.value.editor

    private val response: GearMatchResponse?
        get() = (_state.value.phase as? Phase.Ready)?.data

    val canEdit: Boolean
        get() = GearMatchRules.canEdit(response, now = nowProvider())

    val deadlineText: String
        get() = GearMatchRules.formatEditDeadline(response?.editDeadline)

    val responseSupportsBreak: Boolean
        get() = response?.supportsBreak == true

    val cueOptions: List<GearItemInfo>
        get() = GearMatchRules.cueOptions(_state.value.editor.items)

    val breakOptions: List<GearItemInfo>
        get() = GearMatchRules.breakOptions(_state.value.editor.items)

    suspend fun load() {
        val currentIdentity = session.currentIdentity
        if (!enabled || matchId <= 0L || (currentIdentity?.userId ?: 0L) <= 0L) {
            loader.cancel()
            _state.update { it.copy(phase = Phase.Hidden) }
            return
        }

        _state.update { it.copy(phase = Phase.Loading) }
        try {
            val result = loader.load(matchId)
            if (result.stale) return
            val data = result.response
            val nextPhase = when {
                data.success -> Phase.Ready(data)
                GearMatchRules.isHiddenResponse(data) -> Phase.Hidden
                else -> Phase.Failed(data.message.ifEmpty { "本场用杆加载失败" })
            }
            _state.update { it.copy(phase = nextPhase) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiError) {
            // 页面离开或切号会取消读取，此时保留原状态。
            if (error.kind == ApiError.Kind.CANCELED) return
            if (session.currentIdentity != currentIdentity) return
            if (isHiddenApiError(error)) {
                _state.update { it.copy(phase = Phase.Hidden) }
                return
            }
            val message = if (error.kind == ApiError.Kind.BUSINESS) {
                error.message.ifEmpty { "本场用杆加载失败" }
            } else {
                "本场用杆加载失败，请检查网络后重试"
            }
            _state.update { it.copy(phase = Phase.Failed(message)) }
        } catch (_: Throwable) {
            if (session.currentIdentity != currentIdentity) return
            _state.update { it.copy(phase = Phase.Failed("本场用杆加载失败，请检查网络后重试")) }
        }
    }

    fun cancel() {
        loader.cancel()
    }

    fun openEditor() {
        val data = response ?: return
        synchronized(lock) {
            itemsToken += 1
        }
        _state.update {
            it.copy(
                editor = EditorState(
                    visible = true,
                    draft = GearMatchRules.draft(from = data.me),
                    itemsLoading = true,
                ),
            )
        }
    }

    fun closeEditor() {
        synchronized(lock) {
            itemsToken += 1
        }
        _state.update {
            it.copy(editor = it.editor.copy(visible = false, saving = false))
        }
    }

    suspend fun loadItems() {
        val identity = session.currentIdentity
        val token = synchronized(lock) {
            itemsToken += 1
            itemsToken
        }
        _state.update {
            it.copy(editor = it.editor.copy(itemsLoading = true, itemsError = ""))
        }
        try {
            val result = api.mine()
            val shouldApply = synchronized(lock) { token == itemsToken }
            if (!shouldApply || !_state.value.editor.visible || session.currentIdentity != identity) return
            _state.update {
                it.copy(
                    editor = it.editor.copy(
                        items = result.items,
                        itemsLoading = false,
                        itemsError = "",
                    ),
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            val shouldApply = synchronized(lock) { token == itemsToken }
            if (!shouldApply) return
            _state.update {
                it.copy(
                    editor = it.editor.copy(
                        itemsLoading = false,
                        itemsError = "装备加载失败",
                    ),
                )
            }
        }
    }

    fun chooseCue(item: GearItemInfo?) {
        _state.update {
            it.copy(
                editor = it.editor.copy(
                    draft = GearMatchRules.applyCue(item = item, to = it.editor.draft),
                ),
            )
        }
    }

    fun chooseBreak(item: GearItemInfo?) {
        _state.update {
            it.copy(
                editor = it.editor.copy(
                    draft = it.editor.draft.copy(breakItemId = item?.id ?: 0L),
                ),
            )
        }
    }

    fun clearPart(tip: Boolean) {
        setPart(product = null, tip = tip)
    }

    fun setPart(product: GearProductInfo?, tip: Boolean) {
        _state.update { current ->
            val nextDraft = if (tip) {
                current.editor.draft.copy(tipProduct = product)
            } else {
                current.editor.draft.copy(chalkProduct = product)
            }
            current.copy(editor = current.editor.copy(draft = nextDraft))
        }
    }

    /** 保存失败返回提示文案；成功或身份变化返回 null，成功时由页面弹出「已保存」。 */
    suspend fun save(): String? {
        val currentEditor = _state.value.editor
        val data = response ?: return null
        if (currentEditor.saving) return null

        _state.update { it.copy(editor = it.editor.copy(saving = true)) }
        val identity = session.currentIdentity
        val payload = GearMatchRules.payload(
            matchId = matchId,
            draft = currentEditor.draft,
            supportsBreak = data.supportsBreak == true,
        )
        return try {
            val result = api.updateMatch(payload)
            if (identity != session.currentIdentity) return null
            if (!result.success) {
                _state.update { it.copy(editor = it.editor.copy(saving = false)) }
                return result.message.ifEmpty { "保存失败" }
            }
            closeEditor()
            if (result.me != null) {
                _state.update { it.copy(phase = Phase.Ready(result)) }
            } else {
                load()
            }
            null
        } catch (error: CancellationException) {
            throw error
        } catch (error: ApiError) {
            if (identity != session.currentIdentity) return null
            _state.update { it.copy(editor = it.editor.copy(saving = false)) }
            if (error.kind == ApiError.Kind.BUSINESS) {
                error.message.ifEmpty { "保存失败" }
            } else {
                "保存失败，请重试"
            }
        } catch (_: Throwable) {
            if (identity != session.currentIdentity) return null
            _state.update { it.copy(editor = it.editor.copy(saving = false)) }
            "保存失败，请重试"
        }
    }

    private fun isHiddenApiError(error: ApiError): Boolean {
        if (error.reason != null && GearMatchRules.hiddenReasons.contains(error.reason)) {
            return true
        }
        val decoded = error.decodeBody<GearMatchResponse>()
        return GearMatchRules.isHiddenResponse(decoded)
    }

    companion object {
        /** 供单元测试与 Robolectric 快照同步预填，不触发网络请求。 */
        fun preloaded(
            session: SessionStore,
            matchId: Long,
            phase: Phase,
            editor: EditorState = EditorState(),
            enabled: Boolean = true,
            nowProvider: () -> Instant = Instant::now,
        ): MatchGearCardModel = MatchGearCardModel(
            session = session,
            matchId = matchId,
            enabled = enabled,
            nowProvider = nowProvider,
            initialState = MatchGearCardState(phase = phase, editor = editor),
            skipAutoLoad = true,
        )
    }
}
