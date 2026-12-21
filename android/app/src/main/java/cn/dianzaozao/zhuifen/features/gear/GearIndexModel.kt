package cn.dianzaozao.zhuifen.features.gear

import cn.dianzaozao.zhuifen.core.domain.GearDefaultInfo
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearMineResponse
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GearIndexState(
    val data: GearMineResponse? = null,
    val isInitialLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val failure: LoadFailure.Feedback? = null,
    val refreshFailure: LoadFailure.Feedback? = null,
    val isSaving: Boolean = false,
) {
    val items: List<GearItemInfo> get() = data?.items ?: emptyList()
    val defaults: List<GearDefaultInfo> get() = data?.defaults ?: emptyList()
    val groups: GearGroups get() = GearDisplayRules.groups(items)
    val defaultsView: List<GearMainRow> get() = GearDisplayRules.defaultsView(defaults, items)
    val maxItems: Int get() = data?.maxItems ?: GearDisplayRules.MAX_ITEMS
    val countText: String get() = "${items.size}/$maxItems"
    val atLimit: Boolean get() = items.size >= maxItems
    val isEmpty: Boolean get() = items.isEmpty()

    fun mainLabels(item: GearItemInfo): List<String> =
        GearDisplayRules.mainGameLabels(defaults, itemId = item.id)
}

/** 我的装备页的读取与主力设置，1:1 复刻 iOS `GearIndexModel.swift`。 */
class GearIndexModel(
    private val session: SessionStore,
    private val store: GearStore,
    private val api: GearApi = GearApi(session),
    initialState: GearIndexState = GearIndexState(),
    private val skipAutoLoad: Boolean = false,
) {
    private val lock = Any()
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<GearIndexState> = _state.asStateFlow()

    private var owner: SessionIdentity? = if (initialState.data != null) session.currentIdentity else null

    val data: GearMineResponse? get() = _state.value.data
    val isInitialLoading: Boolean get() = _state.value.isInitialLoading
    val failure: LoadFailure.Feedback? get() = _state.value.failure
    val refreshFailure: LoadFailure.Feedback? get() = _state.value.refreshFailure
    val isSaving: Boolean get() = _state.value.isSaving
    val items: List<GearItemInfo> get() = _state.value.items
    val defaults: List<GearDefaultInfo> get() = _state.value.defaults
    val groups: GearGroups get() = _state.value.groups
    val defaultsView: List<GearMainRow> get() = _state.value.defaultsView
    val maxItems: Int get() = _state.value.maxItems
    val countText: String get() = _state.value.countText
    val atLimit: Boolean get() = _state.value.atLimit
    val isEmpty: Boolean get() = _state.value.isEmpty

    fun mainLabels(item: GearItemInfo): List<String> = _state.value.mainLabels(item)

    suspend fun onAppear() {
        if (skipAutoLoad) return
        load(force = false)
    }

    suspend fun retry() {
        load(force = true)
    }

    /** 同身份的缓存先撑住页面，没有缓存才显示加载态。 */
    suspend fun load(force: Boolean = false, isRefresh: Boolean = false) {
        val identity = session.currentIdentity
        val cachedBefore = synchronized(lock) {
            if (identity != owner) {
                owner = identity
                _state.value = GearIndexState(isInitialLoading = identity != null)
            }
            if (identity == null) return
            val cached = store.peek()
            val nextData = cached ?: _state.value.data
            _state.value = _state.value.copy(
                data = nextData,
                isInitialLoading = nextData == null,
                isRefreshing = isRefresh && nextData != null,
            )
            nextData
        }

        try {
            val response = store.load(force = force) ?: run {
                synchronized(lock) {
                    _state.value = _state.value.copy(isInitialLoading = false, isRefreshing = false)
                }
                return
            }
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                _state.value = _state.value.copy(
                    data = response,
                    failure = null,
                    refreshFailure = null,
                    isInitialLoading = false,
                    isRefreshing = false,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException) {
                synchronized(lock) {
                    _state.value = _state.value.copy(isInitialLoading = false, isRefreshing = false)
                }
                throw error
            }
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                val feedback = LoadFailure(error).feedback(resource = "装备")
                val hasData = _state.value.data != null || cachedBefore != null
                _state.value = if (!hasData) {
                    _state.value.copy(
                        failure = feedback,
                        isInitialLoading = false,
                        isRefreshing = false,
                    )
                } else {
                    _state.value.copy(
                        refreshFailure = feedback,
                        isInitialLoading = false,
                        isRefreshing = false,
                    )
                }
            }
        }
    }

    /** 成功返回 null；失败返回给 toast 的文案；身份变化时静默丢弃。 */
    suspend fun setDefault(row: GearMainRow, slot: GearSlot, itemId: Long): String? {
        val identity = session.currentIdentity ?: return null
        val acquired = synchronized(lock) {
            if (_state.value.isSaving) false else {
                _state.value = _state.value.copy(isSaving = true)
                true
            }
        }
        if (!acquired) return null

        return try {
            api.setDefault(gameType = row.gameType, slot = slot, itemId = itemId)
            if (!store.isCurrent(identity)) return null
            store.applyDefault(gameType = row.gameType, slot = slot, itemId = itemId)
            synchronized(lock) {
                _state.value = _state.value.copy(data = store.peek())
            }
            null
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (!store.isCurrent(identity)) return null
            error.message.orEmpty().ifEmpty { "设置主力失败" }
        } finally {
            synchronized(lock) {
                _state.value = _state.value.copy(isSaving = false)
            }
        }
    }

    companion object {
        /** 供单元测试与亮/暗快照预填状态；不会触发真实网络请求。 */
        fun prefilled(
            session: SessionStore,
            store: GearStore,
            data: GearMineResponse,
            refreshFailure: LoadFailure.Feedback? = null,
        ): GearIndexModel {
            store.seedForPreview(data)
            return GearIndexModel(
                session = session,
                store = store,
                initialState = GearIndexState(
                    data = data,
                    isInitialLoading = false,
                    refreshFailure = refreshFailure,
                ),
                skipAutoLoad = true,
            )
        }
    }
}
