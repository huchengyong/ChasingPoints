package cn.dianzaozao.zhuifen.features.news

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 赛讯列表页面快照状态，1:1 对齐 iOS `SaiXunListModel.swift`。 */
data class SaiXunListUiState(
    val filter: EventNewsFilter,
    val items: List<EventNewsItem> = emptyList(),
    val phase: SaiXunListModel.Phase = SaiXunListModel.Phase.Idle,
    val total: Int = 0,
    val hasMore: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    /** 已有数据时刷新失败的提示；列表内容保持不变。 */
    val refreshError: String? = null,
)

/**
 * 赛讯 Tab 的列表状态，逐条对应 `pages/tournament/index.vue` 与 iOS `SaiXunListModel.swift`。
 *
 * - 访客可读，因此不使用要求登录的 `PagedHistoryList`。
 * - 只采纳最新一次请求：切换筛选、退出或切号后，在途结果一律丢弃。
 * - 筛选变化时页码回到 1 并清空列表；加载更多失败不推进页码。
 */
class SaiXunListModel(
    private val session: SessionStore,
    private val now: () -> Instant = Instant::now,
    private val zoneId: () -> ZoneId = { SaiXunCalendar.localZoneId },
    private val skipPreloadedAutoLoad: Boolean = false,
) {
    sealed interface Phase {
        data object Idle : Phase
        data object Loading : Phase
        data object Loaded : Phase
        data object Empty : Phase
        data class Failed(val failure: LoadFailure) : Phase
    }

    data class StatusTab(
        val label: String,
        val value: Int,
    )

    data class GameTypeOption(
        val label: String,
        val value: Int,
    )

    private enum class FetchKind {
        FIRST,
        REFRESH,
        MORE,
    }

    private val api = EventNewsApi(session)
    private val defaultYear: Int
    private var page: Int = 0
    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0
    private var lastLoadedAt: Instant? = null

    private val _state: MutableStateFlow<SaiXunListUiState>
    val state: StateFlow<SaiXunListUiState>

    init {
        val current = SaiXunFilter.buildCurrentYearFilter(now = now(), zoneId = zoneId())
        defaultYear = current.year
        _state = MutableStateFlow(
            SaiXunListUiState(
                filter = EventNewsFilter(
                    year = current.year,
                    from = current.from,
                    to = current.to,
                    gameType = 0,
                    status = -1,
                ),
            ),
        )
        state = _state.asStateFlow()
    }

    val filter: EventNewsFilter get() = _state.value.filter
    val items: List<EventNewsItem> get() = _state.value.items
    val phase: Phase get() = _state.value.phase
    val total: Int get() = _state.value.total
    val hasMore: Boolean get() = _state.value.hasMore
    val isRefreshing: Boolean get() = _state.value.isRefreshing
    val isLoadingMore: Boolean get() = _state.value.isLoadingMore
    val refreshError: String? get() = _state.value.refreshError

    val sections: List<SaiXunListSection>
        get() = SaiXunRules.buildSaiXunListSections(_state.value.items, zoneId = zoneId())

    val displaySections: List<SaiXunDisplaySection>
        get() = SaiXunRules.resolveDisplaySections(sections, statusFilter = _state.value.filter.status ?: -1)

    fun card(item: EventNewsItem): SaiXunCard =
        SaiXunRules.normalizeSaiXunCard(item, now = now(), zoneId = zoneId())

    val yearOptions: List<Int>
        get() = SaiXunFilter.buildYearOptions(_state.value.filter.year, now = now(), zoneId = zoneId())

    val selectedGameTypeLabel: String
        get() = gameTypeOptions.firstOrNull { it.value == _state.value.filter.gameType }?.label
            ?: gameTypeOptions.first().label

    val isCustomYear: Boolean
        get() = _state.value.filter.year != defaultYear

    val hasNarrowFilter: Boolean
        get() = _state.value.filter.let { (it.status ?: -1) != -1 || it.gameType != 0 || isCustomYear }

    val emptyTitle: String
        get() = when (_state.value.filter.status) {
            1 -> "当前没有进行中的赛事"
            0 -> "暂无即将开始的赛事"
            2 -> "暂无已结束的赛事"
            else -> "这一年还没有赛讯"
        }

    /** 说明只写原因或下一步；没有可说的返回 null，只留标题，下一步交给「查看全部赛事」按钮。 */
    val emptyDescription: String?
        get() = when (_state.value.filter.status) {
            1, 0 -> null
            2 -> "换个年份或球种看看。"
            else -> "换个年份看看，或稍后下拉刷新。"
        }

    /** 身份变化时清空列表；在途请求因令牌失效而被丢弃。 */
    fun syncIdentity() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        resetListLocked()
        _state.value = _state.value.copy(
            items = emptyList(),
            total = 0,
            hasMore = false,
            phase = Phase.Idle,
            isRefreshing = false,
            isLoadingMore = false,
            refreshError = null,
        )
    }

    /** 页面出现时读取第一页：没有数据就加载，超过新鲜度则静默重读。 */
    suspend fun loadIfNeeded(maxAgeSeconds: Long = FRESHNESS_SECONDS) {
        syncIdentity()
        if (skipPreloadedAutoLoad && _state.value.phase != Phase.Idle) return
        when (_state.value.phase) {
            Phase.Idle -> fetch(FetchKind.FIRST)
            Phase.Loaded, Phase.Empty -> {
                if (!isExpired(maxAgeSeconds)) return
                fetch(FetchKind.REFRESH)
            }
            Phase.Loading, is Phase.Failed -> Unit
        }
    }

    suspend fun refresh() {
        syncIdentity()
        if (isBusy) return
        fetch(FetchKind.REFRESH)
    }

    suspend fun retry() {
        syncIdentity()
        if (isBusy) return
        fetch(if (page > 0) FetchKind.REFRESH else FetchKind.FIRST)
    }

    suspend fun loadMore() {
        syncIdentity()
        val current = _state.value
        if (!current.hasMore || isBusy || page <= 0) return
        fetch(FetchKind.MORE)
    }

    suspend fun selectStatus(status: Int) {
        if (status == (_state.value.filter.status ?: -1)) return
        applyFilter { it.copy(status = status) }
    }

    suspend fun selectYear(year: Int) {
        if (year == _state.value.filter.year) return
        val range = SaiXunFilter.buildYearDateRange(year)
        applyFilter { it.copy(year = year, from = range.from, to = range.to) }
    }

    suspend fun selectGameType(value: Int) {
        if (value == _state.value.filter.gameType) return
        applyFilter { it.copy(gameType = value) }
    }

    suspend fun resetNarrowFilter() {
        if (!hasNarrowFilter) return
        val range = SaiXunFilter.buildYearDateRange(defaultYear)
        applyFilter {
            it.copy(
                year = defaultYear,
                from = range.from,
                to = range.to,
                status = -1,
                gameType = 0,
            )
        }
    }

    /** 身份变化后由页面触发：清空并按当前筛选重新读取。 */
    suspend fun reloadForIdentityChange() {
        syncIdentity()
        fetch(FetchKind.FIRST)
    }

    private val isBusy: Boolean
        get() = _state.value.let { it.phase == Phase.Loading || it.isRefreshing || it.isLoadingMore }

    private fun isExpired(maxAgeSeconds: Long): Boolean {
        val loadedAt = lastLoadedAt ?: return false
        return Duration.between(loadedAt, now()).toMillis() > maxAgeSeconds * 1_000L
    }

    private suspend fun applyFilter(update: (EventNewsFilter) -> EventNewsFilter) {
        // 先作废旧请求，避免旧筛选的迟到结果覆盖新列表。
        requestToken += 1
        resetListLocked()
        _state.value = _state.value.copy(
            filter = update(_state.value.filter),
            items = emptyList(),
            total = 0,
            hasMore = false,
            phase = Phase.Idle,
            isRefreshing = false,
            isLoadingMore = false,
            refreshError = null,
        )
        fetch(FetchKind.FIRST)
    }

    private fun resetListLocked() {
        page = 0
        lastLoadedAt = null
    }

    private suspend fun fetch(kind: FetchKind) {
        requestToken += 1
        val token = requestToken
        val requestOwner = session.currentIdentity
        val requestedPage = if (kind == FetchKind.MORE) page + 1 else 1
        val requestedFilter = _state.value.filter

        _state.value = when (kind) {
            FetchKind.FIRST -> _state.value.copy(phase = Phase.Loading, refreshError = null)
            FetchKind.REFRESH -> if (_state.value.items.isEmpty()) {
                _state.value.copy(phase = Phase.Loading, refreshError = null)
            } else {
                _state.value.copy(isRefreshing = true, refreshError = null)
            }
            FetchKind.MORE -> _state.value.copy(isLoadingMore = true, refreshError = null)
        }

        try {
            val result = api.list(filter = requestedFilter, page = requestedPage, pageSize = PAGE_SIZE)
            if (token != requestToken || session.currentIdentity != requestOwner) return

            val current = _state.value
            val nextItems = when (kind) {
                FetchKind.MORE -> current.items + result.items
                FetchKind.FIRST, FetchKind.REFRESH -> result.items
            }
            page = requestedPage
            lastLoadedAt = now()
            _state.value = current.copy(
                items = nextItems,
                total = result.total,
                hasMore = nextItems.size < result.total,
                phase = if (nextItems.isEmpty()) Phase.Empty else Phase.Loaded,
                isRefreshing = false,
                isLoadingMore = false,
            )
        } catch (error: CancellationException) {
            if (token == requestToken && session.currentIdentity == requestOwner) {
                val current = _state.value
                _state.value = current.copy(
                    isRefreshing = false,
                    isLoadingMore = false,
                    phase = if (kind != FetchKind.MORE && current.items.isEmpty()) Phase.Idle else current.phase,
                )
            }
            throw error
        } catch (error: Throwable) {
            if (token != requestToken || session.currentIdentity != requestOwner) return
            val current = _state.value
            if (error is ApiError && error.kind == ApiError.Kind.CANCELED) {
                _state.value = current.copy(
                    isRefreshing = false,
                    isLoadingMore = false,
                    phase = if (kind != FetchKind.MORE && current.items.isEmpty()) Phase.Idle else current.phase,
                )
                return
            }
            val nextState = when (kind) {
                FetchKind.FIRST -> current.copy(
                    isRefreshing = false,
                    isLoadingMore = false,
                    phase = Phase.Failed(LoadFailure(error)),
                )
                FetchKind.REFRESH -> if (current.items.isEmpty()) {
                    current.copy(
                        isRefreshing = false,
                        isLoadingMore = false,
                        phase = Phase.Failed(LoadFailure(error)),
                    )
                } else {
                    current.copy(
                        isRefreshing = false,
                        isLoadingMore = false,
                        refreshError = error.message.orEmpty(),
                    )
                }
                FetchKind.MORE -> current.copy(
                    isRefreshing = false,
                    isLoadingMore = false,
                )
            }
            _state.value = nextState
        }
    }

    companion object {
        const val FRESHNESS_SECONDS: Long = 60L
        const val PAGE_SIZE: Int = 10

        val statusTabs: List<StatusTab> = listOf(
            StatusTab(label = "全部", value = -1),
            StatusTab(label = "进行中", value = 1),
            StatusTab(label = "即将开始", value = 0),
            StatusTab(label = "已结束", value = 2),
        )

        val gameTypeOptions: List<GameTypeOption> = listOf(
            GameTypeOption(label = "全部球种", value = 0),
            GameTypeOption(label = "斯诺克", value = 1),
            GameTypeOption(label = "中式八球", value = 3),
            GameTypeOption(label = "中式九球", value = 2),
        )

        /** 供快照测试与预览直接注入赛讯列表状态，预填状态自动跳过网络拉取。 */
        fun preloaded(
            session: SessionStore,
            items: List<EventNewsItem>,
            total: Int = items.size,
            filter: EventNewsFilter? = null,
            phase: Phase? = null,
            refreshError: String? = null,
            now: Instant = Instant.now(),
            zoneId: ZoneId = SaiXunCalendar.localZoneId,
        ): SaiXunListModel {
            val model = SaiXunListModel(
                session = session,
                now = { now },
                zoneId = { zoneId },
                skipPreloadedAutoLoad = true,
            )
            val resolvedPhase = phase ?: if (items.isEmpty()) Phase.Empty else Phase.Loaded
            model.page = if (items.isEmpty()) 0 else 1
            model.lastLoadedAt = now
            model._state.value = model._state.value.copy(
                filter = filter ?: model._state.value.filter,
                items = items,
                total = total,
                hasMore = items.size < total,
                phase = resolvedPhase,
                refreshError = refreshError,
            )
            return model
        }
    }
}
