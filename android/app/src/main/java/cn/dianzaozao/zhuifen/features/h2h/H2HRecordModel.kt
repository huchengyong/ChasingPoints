package cn.dianzaozao.zhuifen.features.h2h

import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.app.ChallengeTab
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.features.match.history.MatchListItem
import java.time.ZoneId
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

data class H2HRecordState(
    val opponent: H2HOpponent? = null,
    val stats: H2HStats? = null,
    val history: List<MatchListItem> = emptyList(),
    val total: Int = 0,
    val hasMore: Boolean = false,
    val isHidden: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    /** 部分分区失败或加载更多失败的提示；页面用横幅展示已获取内容。 */
    val partialMessage: String? = null,
    /** 首屏失败；保留分类供错误态选择「重新加载」还是「返回」。 */
    val failure: LoadFailure? = null,
    val statsLoaded: Boolean = false,
    val historyLoaded: Boolean = false,
    val selectedMonthKey: String = H2HRules.currentMonthKey(),
    val historyViewMode: H2HHistoryViewMode = H2HHistoryViewMode.CALENDAR,
    /** 好友关系失效时的提示；页面负责提示并返回上一页。 */
    val loadFailureAction: H2HLoadFailureAction? = null,
)

/**
 * 交锋记录页状态模型：概览（统计 + 当页历史）与同月后续分页共用一套请求令牌，只采纳最新一次结果。
 * 1:1 复刻 iOS `H2HRecordModel.swift`。
 */
class H2HRecordModel(
    private val session: SessionStore,
    val targetUserId: Long = 0L,
    val targetName: String = "",
    val targetAvatar: String = "",
    val opponentId: Long = 0L,
    val opponentName: String = "",
    monthKey: String? = null,
    private val zoneId: ZoneId = AppFormat.currentZoneId,
) {
    private val api = H2HApi(session = session, zoneId = zoneId)
    private val stateLock = Any()

    private val _state = MutableStateFlow(
        H2HRecordState(
            selectedMonthKey = monthKey ?: H2HRules.currentMonthKey(zoneId = zoneId),
        ),
    )
    val state: StateFlow<H2HRecordState> = _state.asStateFlow()

    private var owner: SessionIdentity? = null
    private var requestToken: Int = 0
    private var loadedPage: Int = 0
    private var isFetching: Boolean = false

    // MARK: - 便捷展示属性

    val opponent: H2HOpponent? get() = _state.value.opponent
    val stats: H2HStats? get() = _state.value.stats
    val history: List<MatchListItem> get() = _state.value.history
    val total: Int get() = _state.value.total
    val hasMore: Boolean get() = _state.value.hasMore
    val isHidden: Boolean get() = _state.value.isHidden
    val isLoadingMore: Boolean get() = _state.value.isLoadingMore
    val partialMessage: String? get() = _state.value.partialMessage
    val failure: LoadFailure? get() = _state.value.failure
    val statsLoaded: Boolean get() = _state.value.statsLoaded
    val historyLoaded: Boolean get() = _state.value.historyLoaded
    val selectedMonthKey: String get() = _state.value.selectedMonthKey
    val historyViewMode: H2HHistoryViewMode get() = _state.value.historyViewMode
    val loadFailureAction: H2HLoadFailureAction? get() = _state.value.loadFailureAction

    private val resolvedOpponentName: String
        get() = _state.value.opponent?.name?.takeIf { it.isNotEmpty() } ?: opponentName

    /** 概览可能不返回 opponent（旧版服务端），用路由带入的名字补齐英雄区。 */
    private val displayedOpponent: H2HOpponent?
        get() {
            val current = _state.value.opponent
            if (current != null && current.name.isNotEmpty()) return current
            val fallbackName = resolvedOpponentName
            return if (fallbackName.isEmpty()) {
                null
            } else {
                H2HOpponent(id = opponentId, name = fallbackName, avatar = "")
            }
        }

    val viewModel: H2HViewModel
        get() = H2HRules.viewModel(
            targetUserId = targetUserId,
            targetName = targetName,
            opponentId = resolvedOpponentId,
            currentUserId = session.user.value?.id ?: 0L,
            opponentName = resolvedOpponentName,
        )

    val subjectAvatar: String
        get() = if (targetUserId > 0L) targetAvatar else session.user.value?.avatar.orEmpty()

    val subjectUserId: Long
        get() = if (targetUserId > 0L) targetUserId else (session.user.value?.id ?: 0L)

    /** 路由带进来的对手 ID 优先，概览返回的对手用于补齐。 */
    val resolvedOpponentId: Long
        get() = if (opponentId > 0L) opponentId else (_state.value.opponent?.id ?: 0L)

    val hero: H2HHero
        get() = H2HRules.hero(
            stats = _state.value.stats,
            opponent = displayedOpponent,
            history = _state.value.history,
            subjectName = viewModel.subjectName,
            subjectAvatar = subjectAvatar,
        )

    val pageStatus: H2HPageStatus
        get() {
            val current = _state.value
            return H2HRules.pageStatus(
                statsLoaded = current.statsLoaded,
                historyLoaded = current.historyLoaded,
                totalMatches = current.stats?.totalMatches ?: 0,
                historyLength = current.history.size,
                hasError = current.failure != null || current.partialMessage != null,
            )
        }

    val showSummaryCard: Boolean
        get() = H2HRules.shouldShowSummaryCard(pageStatus = pageStatus, statsLoaded = _state.value.statsLoaded)

    val failureFeedback: LoadFailure.Feedback?
        get() = _state.value.failure?.feedback(resource = "交锋数据")

    val calendar: H2HCalendar
        get() = H2HRules.calendar(
            history = _state.value.history,
            monthKey = _state.value.selectedMonthKey,
            zoneId = zoneId,
        )

    val matchCards: List<H2HMatchCard>
        get() = H2HRules.matchCards(_state.value.history)

    val primaryActionRoute: AppRoute
        get() = AppRoute.Challenges(tab = ChallengeTab.RECEIVED)

    fun setHistoryViewMode(mode: H2HHistoryViewMode) {
        synchronized(stateLock) {
            _state.value = _state.value.copy(historyViewMode = mode)
        }
    }

    // MARK: - 读取

    suspend fun onAppear() {
        val shouldLoad = synchronized(stateLock) {
            syncIdentityLocked()
            val current = _state.value
            session.currentIdentity != null &&
                !current.statsLoaded &&
                !current.historyLoaded &&
                !current.isHidden &&
                current.failure == null &&
                !isFetching
        }
        if (!shouldLoad) return
        load(isRefresh = false)
    }

    suspend fun reload(isRefresh: Boolean = false) {
        val signedIn = synchronized(stateLock) {
            syncIdentityLocked()
            session.currentIdentity != null
        }
        if (!signedIn) return
        load(isRefresh = isRefresh)
    }

    suspend fun retry() {
        reload(isRefresh = false)
    }

    suspend fun onIdentityChanged() {
        synchronized(stateLock) {
            syncIdentityLocked()
        }
        onAppear()
    }

    suspend fun shiftMonth(offset: Int) {
        synchronized(stateLock) {
            val nextMonth = H2HRules.shiftMonthKey(_state.value.selectedMonthKey, offset = offset, zoneId = zoneId)
            _state.value = _state.value.copy(selectedMonthKey = nextMonth)
        }
        reload(isRefresh = false)
    }

    suspend fun loadMore() {
        val request = synchronized(stateLock) {
            syncIdentityLocked()
            val current = _state.value
            val requestOwner = session.currentIdentity
            if (requestOwner == null ||
                current.isHidden ||
                !current.historyLoaded ||
                !current.hasMore ||
                current.isLoadingMore
            ) {
                return
            }
            val nextPage = loadedPage + 1
            requestToken += 1
            val token = requestToken
            _state.value = current.copy(isLoadingMore = true)
            LoadMoreRequest(
                page = nextPage,
                token = token,
                owner = requestOwner,
                opponentId = resolvedOpponentId,
                opponentName = resolvedOpponentName,
                monthKey = current.selectedMonthKey,
            )
        }

        try {
            val response = api.history(
                page = request.page,
                targetUserId = targetUserId,
                opponentId = request.opponentId,
                opponentName = request.opponentName,
                monthKey = request.monthKey,
            )
            synchronized(stateLock) {
                if (request.token != requestToken || session.currentIdentity != request.owner) return
                val current = _state.value
                if (response.hidden) {
                    _state.value = current.copy(
                        isLoadingMore = false,
                        isHidden = true,
                        history = emptyList(),
                        total = 0,
                        hasMore = false,
                        partialMessage = null,
                    )
                    return
                }
                val appended = current.history + (response.list ?: emptyList())
                loadedPage = request.page
                val nextTotal = if (response.total > 0L) response.total.toInt() else current.total
                _state.value = current.copy(
                    isLoadingMore = false,
                    history = appended,
                    total = nextTotal,
                    hasMore = appended.size < nextTotal,
                    historyLoaded = true,
                    partialMessage = null,
                )
            }
        } catch (error: Throwable) {
            val canceled = isCancellation(error)
            synchronized(stateLock) {
                if (request.token == requestToken && session.currentIdentity == request.owner) {
                    _state.value = if (canceled) {
                        _state.value.copy(isLoadingMore = false)
                    } else {
                        _state.value.copy(
                            isLoadingMore = false,
                            partialMessage = error.message.orEmpty(),
                        )
                    }
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    private suspend fun load(isRefresh: Boolean) {
        val request = synchronized(stateLock) {
            requestToken += 1
            val token = requestToken
            val requestOwner = session.currentIdentity
            val current = _state.value
            val queryOpponentName = resolvedOpponentName
            isFetching = true
            loadedPage = 0
            // 与小程序一致：切月/重载先回到加载态，不让上个月的统计和列表继续展示。
            _state.value = current.copy(
                statsLoaded = false,
                historyLoaded = false,
                isHidden = false,
                isRefreshing = isRefresh,
                isLoadingMore = false,
                stats = null,
                history = emptyList(),
                total = 0,
                hasMore = false,
                failure = null,
                partialMessage = null,
                loadFailureAction = null,
            )
            OverviewRequest(
                token = token,
                owner = requestOwner,
                opponentName = queryOpponentName,
                monthKey = current.selectedMonthKey,
            )
        }

        try {
            val response = api.overview(
                targetUserId = targetUserId,
                opponentId = opponentId,
                opponentName = request.opponentName,
                monthKey = request.monthKey,
            )
            synchronized(stateLock) {
                if (request.token != requestToken || session.currentIdentity != request.owner) return
                isFetching = false
                applyLocked(response)
            }
        } catch (error: Throwable) {
            val canceled = isCancellation(error)
            synchronized(stateLock) {
                if (request.token == requestToken && session.currentIdentity == request.owner) {
                    isFetching = false
                    if (canceled) {
                        _state.value = _state.value.copy(isRefreshing = false)
                    } else {
                        val message = error.message.orEmpty()
                        _state.value = _state.value.copy(
                            isRefreshing = false,
                            failure = LoadFailure(error),
                            loadFailureAction = H2HRules.loadFailureAction(
                                targetUserId = targetUserId,
                                message = message,
                            ),
                        )
                    }
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    private fun applyLocked(response: H2HOverviewResponse) {
        val current = _state.value
        // 对方隐藏战绩是正常业务结果，不展示统计与列表，也不当作加载失败。
        if (response.hidden) {
            _state.value = current.copy(
                isRefreshing = false,
                isHidden = true,
                opponent = null,
                stats = null,
                history = emptyList(),
                total = 0,
                hasMore = false,
                statsLoaded = false,
                historyLoaded = false,
                partialMessage = null,
                failure = null,
            )
            return
        }

        val nextStatsLoaded = response.availability?.get("stats") != false
        val nextHistoryLoaded = response.availability?.get("history") != false
        val nextHistory = if (nextHistoryLoaded) response.list ?: emptyList() else emptyList()
        val nextTotal = if (nextHistoryLoaded) response.total.toInt() else 0
        val nextHasMore = if (nextHistoryLoaded) response.hasMore || nextHistory.size < nextTotal else false
        if (nextHistoryLoaded) {
            loadedPage = 1
        }
        val nextPartial = if (!nextStatsLoaded || !nextHistoryLoaded) {
            "部分交锋数据加载失败"
        } else {
            null
        }

        _state.value = current.copy(
            isRefreshing = false,
            opponent = response.opponent,
            stats = if (nextStatsLoaded) response.stats else null,
            statsLoaded = nextStatsLoaded,
            history = nextHistory,
            total = nextTotal,
            hasMore = nextHasMore,
            historyLoaded = nextHistoryLoaded,
            partialMessage = nextPartial,
        )
    }

    /** 身份变化时作废在途请求并清空数据；相同身份不做任何事。 */
    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        isFetching = false
        loadedPage = 0
        _state.value = H2HRecordState(
            selectedMonthKey = _state.value.selectedMonthKey,
            historyViewMode = _state.value.historyViewMode,
        )
    }

    private fun isCancellation(error: Throwable): Boolean =
        (error is ApiError && error.kind == ApiError.Kind.CANCELED) || error is CancellationException

    private data class OverviewRequest(
        val token: Int,
        val owner: SessionIdentity?,
        val opponentName: String,
        val monthKey: String,
    )

    private data class LoadMoreRequest(
        val page: Int,
        val token: Int,
        val owner: SessionIdentity?,
        val opponentId: Long,
        val opponentName: String,
        val monthKey: String,
    )

    companion object {
        const val PAGE_SIZE = H2HApi.PAGE_SIZE

        /** 供单元测试与亮/暗快照预填状态；构造后不会发起真实网络请求。 */
        fun prefilled(
            session: SessionStore,
            targetUserId: Long = 0L,
            targetName: String = "",
            targetAvatar: String = "",
            opponentId: Long = 0L,
            opponentName: String = "",
            monthKey: String,
            opponent: H2HOpponent? = null,
            stats: H2HStats? = null,
            history: List<MatchListItem> = emptyList(),
            total: Int = history.size,
            hasMore: Boolean = false,
            isHidden: Boolean = false,
            statsLoaded: Boolean = !isHidden && stats != null,
            historyLoaded: Boolean = !isHidden,
            historyViewMode: H2HHistoryViewMode = H2HHistoryViewMode.CALENDAR,
            partialMessage: String? = null,
            failure: LoadFailure? = null,
            zoneId: ZoneId = AppFormat.currentZoneId,
        ): H2HRecordModel {
            val model = H2HRecordModel(
                session = session,
                targetUserId = targetUserId,
                targetName = targetName,
                targetAvatar = targetAvatar,
                opponentId = opponentId,
                opponentName = opponentName,
                monthKey = monthKey,
                zoneId = zoneId,
            )
            synchronized(model.stateLock) {
                model.owner = session.currentIdentity
                model.loadedPage = if (historyLoaded) 1 else 0
                model._state.value = H2HRecordState(
                    opponent = opponent,
                    stats = stats,
                    history = history,
                    total = total,
                    hasMore = hasMore,
                    isHidden = isHidden,
                    partialMessage = partialMessage,
                    failure = failure,
                    statsLoaded = statsLoaded,
                    historyLoaded = historyLoaded,
                    selectedMonthKey = monthKey,
                    historyViewMode = historyViewMode,
                )
            }
            return model
        }
    }
}
