package cn.dianzaozao.zhuifen.features.spectate

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import java.time.Instant
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 观赛大厅列表状态：标签 / 球种筛选、分页、下拉刷新与「我」的标记。
 *
 * - 只采纳最新一次请求；切标签、换球种、退出或切号都会作废在途结果。
 * - 刷新失败保留已有列表并在顶部提示；加载更多失败不推进页码并弹出轻提示。
 */
class SpectatorLobbyModel(
    private val session: SessionStore,
    private val api: SpectatorLobbyApi = SpectatorLobbyApi(session),
    private val now: () -> Instant = Instant::now,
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
        val tab: SpectatorLobbyTab,
        val gameType: Int = 0,
        val isLoggedIn: Boolean,
        val viewerId: Long,
        val matches: List<SpectatorMatch> = emptyList(),
        val phase: Phase = Phase.Idle,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        /** 已有数据时刷新失败的分类提示；列表内容保持不变。 */
        val refreshFailure: LoadFailure? = null,
        /** 需要以轻提示告知用户的加载更多失败。 */
        val notice: String? = null,
        val total: Int = 0,
        /** 最近一次成功采纳的页码；0 表示还没有成功结果。 */
        val page: Int = 0,
    ) {
        val tabs: List<SpectatorLobbyTab>
            get() = SpectatorLobbyRules.tabs(isLoggedIn = isLoggedIn)

        val selectedGameTypeLabel: String
            get() = SpectatorLobbyRules.gameTypeOptions.firstOrNull { it.value == gameType }?.label ?: "全部球种"

        val emptyState: SpectatorLobbyEmptyState
            get() = SpectatorLobbyRules.emptyState(
                scope = tab.scope,
                status = tab.status,
                gameType = gameType,
            )

        val hasMore: Boolean
            get() = page > 0 && page * SpectatorLobbyRules.PAGE_SIZE < total

        fun cards(now: Instant = Instant.now()): List<SpectatorMatchCard> =
            matches.map { SpectatorLobbyRules.normalize(it, userId = viewerId, now = now) }

        fun sections(now: Instant = Instant.now()): List<SpectatorLobbySection> =
            SpectatorLobbyRules.sections(cards(now = now), tabValue = tab.rawValue)
    }

    private val stateLock = Any()

    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0
    private var skipAutoLoad: Boolean = false

    private val _state = MutableStateFlow(
        run {
            val identity = session.currentIdentity
            UiState(
                tab = if (identity == null) SpectatorLobbyTab.LIVE else SpectatorLobbyTab.FRIENDS,
                isLoggedIn = identity != null,
                viewerId = identity?.userId ?: 0L,
            )
        },
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    val tab: SpectatorLobbyTab get() = _state.value.tab
    val gameType: Int get() = _state.value.gameType
    val isLoggedIn: Boolean get() = _state.value.isLoggedIn
    val matches: List<SpectatorMatch> get() = _state.value.matches
    val phase: Phase get() = _state.value.phase
    val isRefreshing: Boolean get() = _state.value.isRefreshing
    val isLoadingMore: Boolean get() = _state.value.isLoadingMore
    val refreshFailure: LoadFailure? get() = _state.value.refreshFailure
    val notice: String? get() = _state.value.notice
    val total: Int get() = _state.value.total
    val page: Int get() = _state.value.page
    val tabs: List<SpectatorLobbyTab> get() = _state.value.tabs
    val selectedGameTypeLabel: String get() = _state.value.selectedGameTypeLabel
    val cards: List<SpectatorMatchCard> get() = _state.value.cards(now = now())
    val sections: List<SpectatorLobbySection> get() = _state.value.sections(now = now())
    val emptyState: SpectatorLobbyEmptyState get() = _state.value.emptyState
    val hasMore: Boolean get() = _state.value.hasMore

    internal fun currentInstant(): Instant = now()

    /** 身份变化时清空列表并回到访客可见的标签；在途请求因令牌失效而被丢弃。 */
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
        fetch(FetchKind.FIRST)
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
            _state.value.hasMore && _state.value.phase == Phase.Loaded && !isBusyLocked()
        }
        if (!shouldFetch) return
        fetch(FetchKind.MORE)
    }

    suspend fun selectTab(next: SpectatorLobbyTab) {
        val shouldReload = synchronized(stateLock) {
            if (next == _state.value.tab) {
                false
            } else {
                skipAutoLoad = false
                requestToken += 1
                _state.value = clearedContent(_state.value).copy(tab = next)
                true
            }
        }
        if (!shouldReload) return
        fetch(FetchKind.FIRST)
    }

    suspend fun selectGameType(next: Int) {
        val shouldReload = synchronized(stateLock) {
            if (next == _state.value.gameType) {
                false
            } else {
                skipAutoLoad = false
                requestToken += 1
                _state.value = clearedContent(_state.value).copy(gameType = next)
                true
            }
        }
        if (!shouldReload) return
        fetch(FetchKind.FIRST)
    }

    fun clearNotice() {
        synchronized(stateLock) {
            if (_state.value.notice != null) {
                _state.value = _state.value.copy(notice = null)
            }
        }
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
        val loggedIn = current != null
        val nextTab = if (!loggedIn && _state.value.tab == SpectatorLobbyTab.FRIENDS) {
            SpectatorLobbyTab.LIVE
        } else {
            _state.value.tab
        }
        _state.value = clearedContent(_state.value).copy(
            tab = nextTab,
            isLoggedIn = loggedIn,
            viewerId = current?.userId ?: 0L,
        )
    }

    private fun clearedContent(state: UiState): UiState = state.copy(
        matches = emptyList(),
        total = 0,
        page = 0,
        phase = Phase.Idle,
        isRefreshing = false,
        isLoadingMore = false,
        refreshFailure = null,
    )

    private data class RequestContext(
        val token: Int,
        val requestOwner: SessionIdentity?,
        val scope: String,
        val status: Int,
        val gameType: Int,
        val requestedPage: Int,
    )

    private suspend fun fetch(kind: FetchKind) {
        val ctx = synchronized(stateLock) {
            requestToken += 1
            val current = _state.value
            val requestedPage = if (kind == FetchKind.MORE) current.page + 1 else 1
            _state.value = when (kind) {
                FetchKind.FIRST -> current.copy(
                    phase = Phase.Loading,
                    refreshFailure = null,
                )

                FetchKind.REFRESH -> current.copy(
                    isRefreshing = true,
                    refreshFailure = null,
                )

                FetchKind.MORE -> current.copy(
                    isLoadingMore = true,
                )
            }
            RequestContext(
                token = requestToken,
                requestOwner = session.currentIdentity,
                scope = current.tab.scope,
                status = current.tab.status,
                gameType = current.gameType,
                requestedPage = requestedPage,
            )
        }

        try {
            val result = api.matches(
                scope = ctx.scope,
                status = ctx.status,
                gameType = ctx.gameType,
                page = ctx.requestedPage,
            )
            synchronized(stateLock) {
                if (ctx.token != requestToken || session.currentIdentity != ctx.requestOwner) return
                val current = _state.value
                val nextMatches = when (kind) {
                    FetchKind.FIRST, FetchKind.REFRESH -> result.items
                    FetchKind.MORE -> {
                        // 翻页期间新开局会让后续页出现重复对局，按 id 去重。
                        val knownIds = current.matches.mapTo(HashSet()) { it.id }
                        current.matches + result.items.filter { it.id !in knownIds }
                    }
                }
                _state.value = current.copy(
                    matches = nextMatches,
                    total = max(result.total, 0),
                    page = ctx.requestedPage,
                    isRefreshing = false,
                    isLoadingMore = false,
                    phase = if (nextMatches.isEmpty()) Phase.Empty else Phase.Loaded,
                )
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (ctx.token == requestToken && session.currentIdentity == ctx.requestOwner) {
                    val current = _state.value
                    if (isCancellation(error)) {
                        _state.value = current.copy(
                            phase = if (kind == FetchKind.FIRST) Phase.Idle else current.phase,
                            isRefreshing = false,
                            isLoadingMore = false,
                        )
                    } else {
                        val failure = LoadFailure(error)
                        _state.value = when (kind) {
                            FetchKind.FIRST -> current.copy(
                                phase = Phase.Failed(failure),
                                isRefreshing = false,
                                isLoadingMore = false,
                            )

                            FetchKind.REFRESH -> if (current.matches.isEmpty()) {
                                current.copy(
                                    phase = Phase.Failed(failure),
                                    isRefreshing = false,
                                    isLoadingMore = false,
                                )
                            } else {
                                current.copy(
                                    isRefreshing = false,
                                    isLoadingMore = false,
                                    refreshFailure = failure,
                                )
                            }

                            FetchKind.MORE -> current.copy(
                                isRefreshing = false,
                                isLoadingMore = false,
                                notice = "加载失败，请上拉重试",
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
            tab: SpectatorLobbyTab = if (session.currentIdentity == null) SpectatorLobbyTab.LIVE else SpectatorLobbyTab.FRIENDS,
            gameType: Int = 0,
            matches: List<SpectatorMatch> = emptyList(),
            total: Int = matches.size,
            page: Int = if (matches.isEmpty()) 0 else 1,
            phase: Phase = if (matches.isEmpty()) Phase.Empty else Phase.Loaded,
            isLoggedIn: Boolean = session.currentIdentity != null,
            viewerId: Long = session.currentIdentity?.userId ?: 0L,
            refreshFailure: LoadFailure? = null,
            now: () -> Instant = Instant::now,
        ): SpectatorLobbyModel = SpectatorLobbyModel(session = session, now = now).apply {
            owner = session.currentIdentity
            skipAutoLoad = true
            _state.value = UiState(
                tab = tab,
                gameType = gameType,
                isLoggedIn = isLoggedIn,
                viewerId = viewerId,
                matches = matches,
                phase = phase,
                refreshFailure = refreshFailure,
                total = max(total, 0),
                page = max(page, 0),
            )
        }
    }
}
