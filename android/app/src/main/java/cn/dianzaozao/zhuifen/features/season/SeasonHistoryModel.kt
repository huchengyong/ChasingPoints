package cn.dianzaozao.zhuifen.features.season

import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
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
 * 历届赛季：登录后按球种分页读取，切换球种与身份变化丢弃在途结果。
 *
 * 1:1 复刻 iOS `SeasonHistoryModel.swift`：
 * - 只有成功才推进分页游标；加载更多失败保留已读条目，重试继续同一页。
 * - 空页立即停止分页，避免数据收缩时无限加载。
 */
class SeasonHistoryModel(
    private val session: SessionStore,
    gameType: Int,
) {
    sealed interface Phase {
        data object Idle : Phase
        data object Loading : Phase
        data object Ready : Phase
        data object Empty : Phase
        data class Failed(val failure: LoadFailure) : Phase
    }

    data class UiState(
        val phase: Phase = Phase.Idle,
        val items: List<SeasonHistoryRow> = emptyList(),
        val currentGameType: Int = 3,
        val isLoadingMore: Boolean = false,
        val isSwitchingGameType: Boolean = false,
        val refreshFailure: LoadFailure? = null,
        val hasMore: Boolean = false,
    ) {
        val currentGameTypeLabel: String
            get() = GameTypeCatalog.label(currentGameType)
    }

    private val api = SeasonApi(session)
    private val stateLock = Any()

    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0
    private var page: Int = 1
    private var total: Long = 0L
    private var lastPageCount: Int = 0
    private var lastFailedAppend: Boolean = false

    private val _state = MutableStateFlow(
        UiState(
            currentGameType = if (GameTypeCatalog.isSupported(gameType)) gameType else 3,
        ),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    val phase: Phase get() = _state.value.phase
    val items: List<SeasonHistoryRow> get() = _state.value.items
    val currentGameType: Int get() = _state.value.currentGameType
    val isLoadingMore: Boolean get() = _state.value.isLoadingMore
    val isSwitchingGameType: Boolean get() = _state.value.isSwitchingGameType
    val refreshFailure: LoadFailure? get() = _state.value.refreshFailure
    val hasMore: Boolean get() = _state.value.hasMore
    val currentGameTypeLabel: String get() = _state.value.currentGameTypeLabel

    // MARK: - 读取

    suspend fun loadIfNeeded() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            session.currentIdentity != null && _state.value.phase == Phase.Idle
        }
        if (!shouldFetch) return
        fetch(requestedPage = 1, append = false, switching = false)
    }

    suspend fun retry() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            session.currentIdentity != null && !isBusyLocked()
        }
        if (!shouldFetch) return
        fetch(requestedPage = 1, append = false, switching = false)
    }

    suspend fun refresh() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            session.currentIdentity != null && !isBusyLocked()
        }
        if (!shouldFetch) return
        fetch(requestedPage = 1, append = false, switching = false)
    }

    /** 切球种只替换列表区域，赛季页保持一致的分页起点。 */
    suspend fun selectGameType(gameType: Int) {
        val canSwitch = synchronized(stateLock) {
            if (gameType == _state.value.currentGameType || !GameTypeCatalog.isSupported(gameType)) {
                false
            } else {
                resetPaginationLocked(gameType = gameType, switching = true)
                true
            }
        }
        if (!canSwitch) return
        fetch(requestedPage = 1, append = false, switching = true)
    }

    suspend fun loadMore() {
        val nextPage = synchronized(stateLock) {
            val current = _state.value
            val canLoad = (lastFailedAppend && current.refreshFailure != null) || current.hasMore
            if (!canLoad || isBusyLocked()) return
            page + 1
        }
        fetch(requestedPage = nextPage, append = true, switching = false)
    }

    suspend fun retryFailedRefresh() {
        val retryAppend = synchronized(stateLock) { lastFailedAppend }
        if (retryAppend) {
            loadMore()
        } else {
            refresh()
        }
    }

    /** 身份变化时作废在途请求并清空本页状态；相同身份不做任何事。 */
    fun syncIdentity() {
        synchronized(stateLock) {
            syncIdentityLocked()
        }
    }

    // MARK: - 私有

    private data class FetchContext(
        val requestOwner: SessionIdentity,
        val token: Int,
        val requestedGameType: Int,
    )

    private fun isBusyLocked(): Boolean {
        val current = _state.value
        return current.phase == Phase.Loading ||
            current.isLoadingMore ||
            current.isSwitchingGameType
    }

    private suspend fun fetch(requestedPage: Int, append: Boolean, switching: Boolean) {
        val ctx = synchronized(stateLock) {
            val requestOwner = session.currentIdentity ?: return
            requestToken += 1
            val token = requestToken
            val current = _state.value
            val requestedGameType = current.currentGameType
            _state.value = when {
                append -> current.copy(isLoadingMore = true, refreshFailure = null)
                !switching && current.items.isEmpty() -> current.copy(
                    phase = Phase.Loading,
                    refreshFailure = null,
                )
                else -> current.copy(refreshFailure = null)
            }
            FetchContext(requestOwner, token, requestedGameType)
        }

        try {
            val response = api.history(gameType = ctx.requestedGameType, page = requestedPage)
            synchronized(stateLock) {
                if (ctx.token != requestToken ||
                    session.currentIdentity != ctx.requestOwner ||
                    _state.value.currentGameType != ctx.requestedGameType
                ) {
                    return
                }
                val rows = response.list.mapNotNull {
                    SeasonHistoryRules.row(it, gameType = ctx.requestedGameType)
                }
                val mergedItems = if (append) _state.value.items + rows else rows
                total = response.total
                page = requestedPage
                lastPageCount = rows.size
                val more = SeasonHistoryRules.hasMore(
                    loaded = mergedItems.size,
                    total = total,
                    lastPageCount = lastPageCount,
                )
                lastFailedAppend = false
                _state.value = _state.value.copy(
                    items = mergedItems,
                    hasMore = more,
                    isLoadingMore = false,
                    isSwitchingGameType = false,
                    phase = if (mergedItems.isEmpty()) Phase.Empty else Phase.Ready,
                )
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (ctx.token != requestToken ||
                    session.currentIdentity != ctx.requestOwner ||
                    _state.value.currentGameType != ctx.requestedGameType
                ) {
                    return
                }
                val current = _state.value
                if (isCancellation(error)) {
                    _state.value = current.copy(
                        isLoadingMore = false,
                        isSwitchingGameType = false,
                        phase = if (current.phase == Phase.Loading) Phase.Idle else current.phase,
                    )
                } else {
                    val failure = LoadFailure(error)
                    // 全局会话失效流程已接管重新登录，页面不重复展示失败态。
                    if (failure.category == LoadFailure.Category.SESSION) {
                        _state.value = current.copy(
                            isLoadingMore = false,
                            isSwitchingGameType = false,
                        )
                    } else if (append || (!switching && current.items.isNotEmpty())) {
                        // 已读条目保留，按失败来源决定重试加载更多还是重试刷新。
                        lastFailedAppend = append
                        _state.value = current.copy(
                            isLoadingMore = false,
                            isSwitchingGameType = false,
                            refreshFailure = failure,
                        )
                    } else {
                        lastFailedAppend = false
                        _state.value = current.copy(
                            items = emptyList(),
                            hasMore = false,
                            isLoadingMore = false,
                            isSwitchingGameType = false,
                            phase = Phase.Failed(failure),
                        )
                    }
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        resetPaginationLocked(gameType = _state.value.currentGameType, switching = false)
    }

    private fun resetPaginationLocked(gameType: Int, switching: Boolean) {
        total = 0L
        page = 1
        lastPageCount = 0
        lastFailedAppend = false
        _state.value = UiState(
            phase = Phase.Idle,
            items = emptyList(),
            currentGameType = gameType,
            isLoadingMore = false,
            isSwitchingGameType = switching,
            refreshFailure = null,
            hasMore = false,
        )
    }

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }

    companion object {
        /** 供快照测试与预览直接注入稳定状态，无需发起网络请求。 */
        fun preloaded(
            session: SessionStore,
            gameType: Int = 3,
            items: List<SeasonHistoryRow> = emptyList(),
            hasMore: Boolean = false,
            phase: Phase = if (items.isEmpty()) Phase.Empty else Phase.Ready,
        ): SeasonHistoryModel = SeasonHistoryModel(session = session, gameType = gameType).apply {
            val normalizedGameType = if (GameTypeCatalog.isSupported(gameType)) gameType else 3
            _state.value = UiState(
                phase = phase,
                items = items,
                currentGameType = normalizedGameType,
                hasMore = hasMore,
            )
        }
    }
}
