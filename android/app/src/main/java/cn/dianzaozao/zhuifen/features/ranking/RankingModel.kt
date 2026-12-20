package cn.dianzaozao.zhuifen.features.ranking

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 排行榜读取与展示状态，1:1 复刻 iOS `RankingModel`。
 *
 * - 只采纳最新一次请求；切换球种、退出或切号后，在途结果一律丢弃。
 * - 前三名与「我的排名」只在第一页或刷新时更新，加载更多只追加列表。
 * - 刷新失败保留已有数据并在顶部提示；加载更多失败不推进页码。
 */
class RankingModel(
    private val session: SessionStore,
    gameType: Int = 3,
    private val api: RankingApi = RankingApi(session),
) {
    sealed interface Phase {
        data object Idle : Phase
        data object Loading : Phase
        data object Loaded : Phase
        data object Empty : Phase
        data class Failed(val failure: LoadFailure) : Phase
    }

    private enum class FetchKind {
        FIRST,
        REFRESH,
        MORE,
    }

    data class UiState(
        val phase: Phase = Phase.Idle,
        val topThree: List<LeaderboardItem> = emptyList(),
        val list: List<LeaderboardItem> = emptyList(),
        val myRanking: LeaderboardItem? = null,
        val total: Int = 0,
        val currentGameType: Int = 3,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        /** 已有数据时刷新 / 加载更多失败的提示；列表内容保持不变。 */
        val refreshFailure: LoadFailure? = null,
        /** 最近一次成功采纳的页码；0 表示还没有成功结果。 */
        val page: Int = 0,
    ) {
        val hasMore: Boolean
            get() = topThree.size + list.size < total
    }

    private val stateLock = Any()

    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0
    private var skipAutoLoad: Boolean = false

    private val _state = MutableStateFlow(UiState(currentGameType = gameType))
    val state: StateFlow<UiState> = _state.asStateFlow()

    val phase: Phase get() = _state.value.phase
    val topThree: List<LeaderboardItem> get() = _state.value.topThree
    val list: List<LeaderboardItem> get() = _state.value.list
    val myRanking: LeaderboardItem? get() = _state.value.myRanking
    val total: Int get() = _state.value.total
    val currentGameType: Int get() = _state.value.currentGameType
    val isRefreshing: Boolean get() = _state.value.isRefreshing
    val isLoadingMore: Boolean get() = _state.value.isLoadingMore
    val refreshFailure: LoadFailure? get() = _state.value.refreshFailure
    val page: Int get() = _state.value.page
    val hasMore: Boolean get() = _state.value.hasMore

    /** 身份变化时清空并回到可重新读取的状态；在途请求因令牌失效而被丢弃。 */
    fun syncIdentity() {
        synchronized(stateLock) {
            syncIdentityLocked()
        }
    }

    suspend fun loadIfNeeded() {
        val shouldFetch = synchronized(stateLock) {
            if (skipAutoLoad && session.currentIdentity == owner) return
            syncIdentityLocked()
            _state.value.phase == Phase.Idle
        }
        if (!shouldFetch) return
        fetch(FetchKind.FIRST)
    }

    suspend fun retry() {
        val shouldFetch = synchronized(stateLock) {
            skipAutoLoad = false
            syncIdentityLocked()
            !isBusyLocked()
        }
        if (!shouldFetch) return
        fetch(FetchKind.REFRESH)
    }

    suspend fun refresh() {
        val shouldFetch = synchronized(stateLock) {
            skipAutoLoad = false
            syncIdentityLocked()
            !isBusyLocked()
        }
        if (!shouldFetch) return
        fetch(FetchKind.REFRESH)
    }

    suspend fun loadMore() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            _state.value.phase == Phase.Loaded && _state.value.hasMore && !isBusyLocked()
        }
        if (!shouldFetch) return
        fetch(FetchKind.MORE)
    }

    /** 切球种回到第一页；旧球种的在途结果由请求令牌丢弃。 */
    suspend fun selectGameType(gameType: Int) {
        val shouldSwitch = synchronized(stateLock) {
            if (gameType == _state.value.currentGameType) {
                false
            } else {
                skipAutoLoad = false
                _state.value = _state.value.copy(currentGameType = gameType)
                true
            }
        }
        if (!shouldSwitch) return
        fetch(FetchKind.REFRESH)
    }

    private fun isBusyLocked(): Boolean {
        val current = _state.value
        return current.phase == Phase.Loading || current.isRefreshing || current.isLoadingMore
    }

    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        skipAutoLoad = false
        _state.value = UiState(currentGameType = _state.value.currentGameType)
    }

    private data class RequestContext(
        val token: Int,
        val requestOwner: SessionIdentity?,
        val requestedGameType: Int,
        val requestedPage: Int,
    )

    private suspend fun fetch(kind: FetchKind) {
        val ctx = synchronized(stateLock) {
            requestToken += 1
            val current = _state.value
            val requestedPage = if (kind == FetchKind.MORE) current.page + 1 else 1
            val nextState = when (kind) {
                FetchKind.FIRST -> current.copy(
                    phase = Phase.Loading,
                    isRefreshing = false,
                    isLoadingMore = false,
                    refreshFailure = null,
                )

                FetchKind.REFRESH -> if (current.phase == Phase.Loaded) {
                    current.copy(
                        isRefreshing = true,
                        isLoadingMore = false,
                        refreshFailure = null,
                    )
                } else {
                    current.copy(
                        phase = Phase.Loading,
                        isRefreshing = false,
                        isLoadingMore = false,
                        refreshFailure = null,
                    )
                }

                FetchKind.MORE -> current.copy(
                    isLoadingMore = true,
                    refreshFailure = null,
                )
            }
            _state.value = nextState
            RequestContext(
                token = requestToken,
                requestOwner = session.currentIdentity,
                requestedGameType = current.currentGameType,
                requestedPage = requestedPage,
            )
        }

        try {
            val result = api.leaderboard(
                gameType = ctx.requestedGameType,
                page = ctx.requestedPage,
            )
            synchronized(stateLock) {
                if (ctx.token != requestToken || session.currentIdentity != ctx.requestOwner) return
                val current = _state.value
                val nextTopThree = if (ctx.requestedPage == 1) result.topThree else current.topThree
                val nextMyRanking = if (ctx.requestedPage == 1) result.myRanking else current.myRanking
                val nextList = if (ctx.requestedPage == 1) result.list else current.list + result.list
                _state.value = current.copy(
                    topThree = nextTopThree,
                    myRanking = nextMyRanking,
                    list = nextList,
                    total = max(result.total, 0),
                    page = ctx.requestedPage,
                    isRefreshing = false,
                    isLoadingMore = false,
                    refreshFailure = null,
                    phase = if (nextTopThree.isEmpty() && nextList.isEmpty()) Phase.Empty else Phase.Loaded,
                )
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (ctx.token == requestToken && session.currentIdentity == ctx.requestOwner) {
                    val current = _state.value
                    if (isCancellation(error)) {
                        val nextPhase = if (ctx.requestedPage == 1 && current.phase != Phase.Loaded) {
                            Phase.Idle
                        } else {
                            current.phase
                        }
                        _state.value = current.copy(
                            phase = nextPhase,
                            isRefreshing = false,
                            isLoadingMore = false,
                        )
                    } else {
                        val failure = LoadFailure(error)
                        if (current.topThree.isEmpty() && current.list.isEmpty()) {
                            _state.value = current.copy(
                                phase = Phase.Failed(failure),
                                isRefreshing = false,
                                isLoadingMore = false,
                            )
                        } else {
                            _state.value = current.copy(
                                phase = Phase.Loaded,
                                isRefreshing = false,
                                isLoadingMore = false,
                                refreshFailure = failure,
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

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }

    companion object {
        /** 供快照测试与预览同步注入稳定状态，跳过自动网络加载。 */
        fun preloaded(
            session: SessionStore,
            gameType: Int = 3,
            topThree: List<LeaderboardItem> = emptyList(),
            list: List<LeaderboardItem> = emptyList(),
            myRanking: LeaderboardItem? = null,
            total: Int = topThree.size + list.size,
            page: Int = if (topThree.isEmpty() && list.isEmpty()) 0 else 1,
            phase: Phase = if (topThree.isEmpty() && list.isEmpty()) Phase.Empty else Phase.Loaded,
            refreshFailure: LoadFailure? = null,
        ): RankingModel = RankingModel(session = session, gameType = gameType).apply {
            owner = session.currentIdentity
            skipAutoLoad = true
            _state.value = UiState(
                phase = phase,
                topThree = topThree,
                list = list,
                myRanking = myRanking,
                total = max(total, 0),
                currentGameType = gameType,
                refreshFailure = refreshFailure,
                page = max(page, 0),
            )
        }
    }
}
