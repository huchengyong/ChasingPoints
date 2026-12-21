package cn.dianzaozao.zhuifen.core.state

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

data class PageResult<out Item>(
    val items: List<Item>,
    val total: Int,
)

/**
 * 单个分栏的分页读取状态。
 *
 * - 首次显示加载第一页；已采纳结果后，切换或返回不重复请求。
 * - 只采纳最新一次请求的结果；身份变化后，在途结果一律丢弃。
 * - 页码只在成功后推进，加载更多失败不会跳过页。
 */
class PagedHistoryList<Item>(
    private val session: SessionStore,
    private val loadPage: suspend (Int) -> PageResult<Item>,
) {
    sealed interface Phase {
        data object Idle : Phase
        data object Loading : Phase
        data object Loaded : Phase
        data object Empty : Phase
        data class Failed(val message: String) : Phase
    }

    data class State<out Item>(
        val items: List<Item> = emptyList(),
        val phase: Phase = Phase.Idle,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        /** 下拉刷新失败但已有数据时的提示；列表内容保持不变。 */
        val refreshError: String? = null,
        val loadMoreError: String? = null,
        val total: Int = 0,
        /** 最近一次成功采纳的页码；0 表示还没有成功结果。 */
        val loadedPage: Int = 0,
    ) {
        val hasMore: Boolean
            get() = loadedPage > 0 && items.size < total
    }

    private enum class Kind {
        FIRST,
        REFRESH,
        MORE,
    }

    private val stateLock = Any()

    private val _state = MutableStateFlow<State<Item>>(State())
    val state: StateFlow<State<Item>> = _state.asStateFlow()

    val hasMore: Boolean
        get() = _state.value.hasMore

    private var owner: SessionIdentity? = null
    private var requestToken: Int = 0

    /** 身份变化时清空全部状态；在途请求因令牌失效而被丢弃。 */
    fun syncIdentity() {
        synchronized(stateLock) {
            syncIdentityLocked()
        }
    }

    suspend fun loadIfNeeded() {
        val shouldLoad = synchronized(stateLock) {
            syncIdentityLocked()
            val current = _state.value
            owner != null && current.loadedPage == 0 && current.phase !is Phase.Loading
        }
        if (!shouldLoad) return
        fetch(Kind.FIRST)
    }

    suspend fun retry() {
        val loadedPage = synchronized(stateLock) {
            syncIdentityLocked()
            if (owner == null) return
            _state.value.loadedPage
        }
        if (loadedPage == 0) {
            fetch(Kind.FIRST)
        } else {
            refresh()
        }
    }

    suspend fun refresh() {
        val shouldLoad = synchronized(stateLock) {
            syncIdentityLocked()
            owner != null && !_state.value.isRefreshing
        }
        if (!shouldLoad) return
        fetch(Kind.REFRESH)
    }

    suspend fun loadMore() {
        val shouldLoad = synchronized(stateLock) {
            syncIdentityLocked()
            val current = _state.value
            owner != null && current.hasMore && !current.isLoadingMore && !current.isRefreshing
        }
        if (!shouldLoad) return
        fetch(Kind.MORE)
    }

    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        _state.value = State()
    }

    private suspend fun fetch(kind: Kind) {
        val (page, token, requestOwner) = synchronized(stateLock) {
            val current = _state.value
            val targetPage = if (kind == Kind.MORE) current.loadedPage + 1 else 1
            requestToken += 1
            val nextToken = requestToken
            val currentOwner = owner
            _state.value = when (kind) {
                Kind.FIRST -> current.copy(phase = Phase.Loading)
                Kind.REFRESH -> current.copy(isRefreshing = true, loadMoreError = null)
                Kind.MORE -> current.copy(isLoadingMore = true, loadMoreError = null)
            }
            Triple(targetPage, nextToken, currentOwner)
        }

        try {
            val result = loadPage(page)
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != requestOwner) return
                val current = _state.value
                val nextItems = when (kind) {
                    Kind.FIRST, Kind.REFRESH -> result.items
                    Kind.MORE -> current.items + result.items
                }
                val nextLoadedPage = when (kind) {
                    Kind.FIRST, Kind.REFRESH -> 1
                    Kind.MORE -> page
                }
                _state.value = current.copy(
                    items = nextItems,
                    loadedPage = nextLoadedPage,
                    total = result.total,
                    refreshError = null,
                    isRefreshing = false,
                    isLoadingMore = false,
                    phase = if (nextItems.isEmpty()) Phase.Empty else Phase.Loaded,
                )
            }
        } catch (error: Throwable) {
            val isCanceled = (error is ApiError && error.kind == ApiError.Kind.CANCELED) ||
                error is CancellationException
            synchronized(stateLock) {
                if (token == requestToken && session.currentIdentity == requestOwner) {
                    val current = _state.value
                    if (isCanceled) {
                        _state.value = current.copy(
                            phase = if (kind == Kind.FIRST) Phase.Idle else current.phase,
                            isRefreshing = false,
                            isLoadingMore = false,
                        )
                    } else {
                        val message = error.message.orEmpty()
                        _state.value = when (kind) {
                            Kind.FIRST -> current.copy(
                                phase = Phase.Failed(message),
                                isRefreshing = false,
                                isLoadingMore = false,
                            )
                            Kind.REFRESH -> if (current.items.isEmpty()) {
                                current.copy(
                                    phase = Phase.Failed(message),
                                    isRefreshing = false,
                                    isLoadingMore = false,
                                )
                            } else {
                                current.copy(
                                    refreshError = message,
                                    isRefreshing = false,
                                    isLoadingMore = false,
                                )
                            }
                            Kind.MORE -> current.copy(
                                loadMoreError = message,
                                isRefreshing = false,
                                isLoadingMore = false,
                            )
                        }
                    }
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }
}
