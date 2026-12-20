package cn.dianzaozao.zhuifen.features.rules

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 规则详情：规则 / 犯规 / 术语三个 Tab 各自独立加载与缓存，读过的内容在本页内保留。
 */
class RuleDetailModel(
    private val session: SessionStore,
    val category: String,
    private val api: RulesApi = RulesApi(session),
) {
    sealed interface TabPhase {
        data object Idle : TabPhase
        data object Loading : TabPhase
        data class Loaded(val items: List<RuleContentItem>) : TabPhase
        data class Failed(val failure: LoadFailure) : TabPhase
    }

    data class UiState(
        val type: RuleContentType = RuleContentType.RULE,
        val expandedId: Long? = null,
        val tabPhases: Map<RuleContentType, TabPhase> = defaultTabPhases(),
    ) {
        val currentPhase: TabPhase
            get() = tabPhases[type] ?: TabPhase.Idle
    }

    private val stateLock = Any()
    private val contentCategory: String = RuleCategory.contentCategory(category)
    private var owner: SessionIdentity? = session.currentIdentity
    private val requestTokens: MutableMap<RuleContentType, Int> =
        RuleContentType.entries.associateWith { 0 }.toMutableMap()
    private var skipAutoLoad: Boolean = false

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val type: RuleContentType get() = _state.value.type
    val expandedId: Long? get() = _state.value.expandedId
    val categoryNotice: String? get() = RuleCategory.sharedContentNotice(category)

    fun phaseFor(type: RuleContentType): TabPhase =
        _state.value.tabPhases[type] ?: TabPhase.Idle

    fun itemsFor(type: RuleContentType): List<RuleContentItem>? =
        (phaseFor(type) as? TabPhase.Loaded)?.items

    fun failureFor(type: RuleContentType): LoadFailure? =
        (phaseFor(type) as? TabPhase.Failed)?.failure

    /** 身份变化时清空未预填缓存并作废在途请求。 */
    fun syncIdentity() {
        synchronized(stateLock) {
            syncIdentityLocked()
        }
    }

    /** 加载当前选中 Tab（若尚未加载且未预填）。 */
    suspend fun loadIfNeeded() {
        val targetType = synchronized(stateLock) {
            if (skipAutoLoad && session.currentIdentity == owner) return
            syncIdentityLocked()
            val current = _state.value.type
            if ((_state.value.tabPhases[current] ?: TabPhase.Idle) == TabPhase.Idle) {
                current
            } else {
                null
            }
        } ?: return
        fetch(targetType)
    }

    /** 切换 Tab 时收起展开项并读取该类型；已读过的内容不会重复请求。 */
    suspend fun select(type: RuleContentType) {
        val shouldLoad = synchronized(stateLock) {
            syncIdentityLocked()
            val current = _state.value
            val updated = if (type != current.type) {
                current.copy(type = type, expandedId = null)
            } else {
                current
            }
            _state.value = updated
            val phase = updated.tabPhases[type] ?: TabPhase.Idle
            if (skipAutoLoad && phase != TabPhase.Idle) {
                false
            } else {
                phase == TabPhase.Idle
            }
        }
        if (shouldLoad) {
            fetch(type)
        }
    }

    /** 重试当前选中 Tab。 */
    suspend fun retry() {
        val targetType = synchronized(stateLock) {
            skipAutoLoad = false
            syncIdentityLocked()
            val current = _state.value.type
            val phase = _state.value.tabPhases[current] ?: TabPhase.Idle
            if (phase == TabPhase.Loading) null else current
        } ?: return
        fetch(targetType)
    }

    /** 同一时间只展开一条。 */
    fun toggle(id: Long) {
        synchronized(stateLock) {
            val current = _state.value
            _state.value = current.copy(
                expandedId = if (current.expandedId == id) null else id,
            )
        }
    }

    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        skipAutoLoad = false
        for (tab in RuleContentType.entries) {
            requestTokens[tab] = (requestTokens[tab] ?: 0) + 1
        }
        _state.value = _state.value.copy(
            expandedId = null,
            tabPhases = defaultTabPhases(),
        )
    }

    private suspend fun fetch(targetType: RuleContentType) {
        val (token, requestOwner) = synchronized(stateLock) {
            val nextToken = (requestTokens[targetType] ?: 0) + 1
            requestTokens[targetType] = nextToken
            val current = _state.value
            _state.value = current.copy(
                tabPhases = current.tabPhases + (targetType to TabPhase.Loading),
            )
            nextToken to session.currentIdentity
        }

        try {
            val items = api.content(category = contentCategory, type = targetType)
            synchronized(stateLock) {
                if (requestTokens[targetType] != token || session.currentIdentity != requestOwner) return
                val current = _state.value
                _state.value = current.copy(
                    tabPhases = current.tabPhases + (targetType to TabPhase.Loaded(items)),
                )
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (requestTokens[targetType] == token && session.currentIdentity == requestOwner) {
                    val nextPhase = if (isCancellation(error)) {
                        TabPhase.Idle
                    } else {
                        TabPhase.Failed(LoadFailure(error))
                    }
                    val current = _state.value
                    _state.value = current.copy(
                        tabPhases = current.tabPhases + (targetType to nextPhase),
                    )
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }

    companion object {
        private fun defaultTabPhases(): Map<RuleContentType, TabPhase> =
            RuleContentType.entries.associateWith { TabPhase.Idle }

        /** 供快照测试与预览同步注入规则详情状态，跳过自动网络加载。 */
        fun preloaded(
            session: SessionStore,
            category: String,
            type: RuleContentType = RuleContentType.RULE,
            items: List<RuleContentItem> = emptyList(),
            expandedId: Long? = null,
            phase: TabPhase = TabPhase.Loaded(items),
            tabPhases: Map<RuleContentType, TabPhase> = defaultTabPhases() + (type to phase),
        ): RuleDetailModel = RuleDetailModel(session = session, category = category).apply {
            owner = session.currentIdentity
            skipAutoLoad = true
            _state.value = UiState(
                type = type,
                expandedId = expandedId,
                tabPhases = defaultTabPhases() + tabPhases,
            )
        }
    }
}
