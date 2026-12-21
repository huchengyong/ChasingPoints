package cn.dianzaozao.zhuifen.features.stats

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 竞技分析页的读取状态，1:1 复刻 iOS `StatsDetailModel.swift`。
 *
 * - 只采纳最新一次请求；切换球种、退出或切号后，在途结果一律丢弃。
 * - 本页按球种保留已读结果：切回已读球种直接复用，不再请求。
 * - 切到未读球种时保留上一球种的内容挂载，Tab 显示刷新中，新数据到了再替换。
 */
class StatsDetailModel(
    private val session: SessionStore,
    gameType: Int,
    private val now: () -> Instant = Instant::now,
    private val zoneId: ZoneId = AppFormat.currentZoneId,
    initialOverview: StatsOverviewResponse? = null,
    initialMonthKey: String? = null,
) {
    data class UiState(
        val currentGameType: Int,
        val selectedMonthKey: String,
        val overview: StatsOverviewResponse? = null,
        val isFetching: Boolean = false,
        val hasLoadedOnce: Boolean = false,
        val failure: LoadFailure? = null,
        /** 已有内容时刷新失败的轻提示。 */
        val refreshFailure: LoadFailure? = null,
    ) {
        val loadingMode: StatsLoadingMode
            get() = StatsDetailRules.loadingMode(hasLoadedOnce = hasLoadedOnce, isFetching = isFetching)

        val isInitialLoading: Boolean
            get() = loadingMode == StatsLoadingMode.INITIAL

        val isRefreshing: Boolean
            get() = loadingMode == StatsLoadingMode.REFRESHING

        val isInitialError: Boolean
            get() = !hasLoadedOnce && failure != null && !isFetching

        val failureFeedback: LoadFailure.Feedback?
            get() = failure?.feedback(resource = "统计数据")

        val refreshMessage: String?
            get() = refreshFailure?.feedback(resource = "统计数据")?.description

        val currentStats: StatsGameTypeStats?
            get() = StatsDetailRules.normalizeGameTypeStats(overview?.byGameType)[currentGameType]

        val duration: StatsDurationValues
            get() = StatsDetailRules.normalizeDurationStats(overview?.duration)

        val opponentRows: List<StatsOpponentStrengthRow>
            get() = StatsDetailRules.normalizeOpponentStrengthStats(overview?.opponentStrength)

        val rankTrend: StatsRankTrend
            get() = StatsDetailRules.rankTrend(points = overview?.rankScoreTrend.orEmpty())
    }

    private val api = StatsApi(session)
    private val stateLock = Any()
    private val initialGameType = if (GameTypeCatalog.isSupported(gameType)) gameType else 3

    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0
    private val responses = linkedMapOf<Int, StatsOverviewResponse>()

    private val _state: MutableStateFlow<UiState>

    init {
        val resolvedMonth = initialMonthKey ?: AppFormat.monthKey(now(), zoneId = zoneId)
        if (initialOverview != null) {
            responses[initialGameType] = initialOverview
        }
        _state = MutableStateFlow(
            UiState(
                currentGameType = initialGameType,
                selectedMonthKey = resolvedMonth,
                overview = initialOverview,
                isFetching = false,
                hasLoadedOnce = initialOverview != null,
            ),
        )
    }

    val state: StateFlow<UiState> = _state.asStateFlow()

    val currentGameType: Int
        get() = _state.value.currentGameType

    val selectedMonthKey: String
        get() = _state.value.selectedMonthKey

    val overview: StatsOverviewResponse?
        get() = _state.value.overview

    val isFetching: Boolean
        get() = _state.value.isFetching

    val hasLoadedOnce: Boolean
        get() = _state.value.hasLoadedOnce

    val failure: LoadFailure?
        get() = _state.value.failure

    val refreshFailure: LoadFailure?
        get() = _state.value.refreshFailure

    val loadingMode: StatsLoadingMode
        get() = _state.value.loadingMode

    val isInitialLoading: Boolean
        get() = _state.value.isInitialLoading

    val isRefreshing: Boolean
        get() = _state.value.isRefreshing

    val isInitialError: Boolean
        get() = _state.value.isInitialError

    val failureFeedback: LoadFailure.Feedback?
        get() = _state.value.failureFeedback

    val refreshMessage: String?
        get() = _state.value.refreshMessage

    val currentStats: StatsGameTypeStats?
        get() = _state.value.currentStats

    val duration: StatsDurationValues
        get() = _state.value.duration

    val opponentRows: List<StatsOpponentStrengthRow>
        get() = _state.value.opponentRows

    val highScore: StatsHighScoreSummary
        get() = computeHighScore(_state.value)

    val trendCalendar: StatsTrendCalendar
        get() = computeTrendCalendar(_state.value)

    val rankDeltaChart: StatsRankDeltaChart
        get() = computeRankDeltaChart(_state.value)

    val rankTrend: StatsRankTrend
        get() = _state.value.rankTrend

    internal fun computeHighScore(uiState: UiState): StatsHighScoreSummary =
        StatsDetailRules.normalizeHighScoreStats(
            list = uiState.overview?.singleHighScores,
            now = now(),
            zoneId = zoneId,
        )

    internal fun computeTrendCalendar(uiState: UiState): StatsTrendCalendar =
        StatsDetailRules.trendCalendar(
            matches = uiState.overview?.recentTrend.orEmpty(),
            monthKey = uiState.selectedMonthKey,
            now = now(),
            zoneId = zoneId,
        )

    internal fun computeRankDeltaChart(uiState: UiState): StatsRankDeltaChart =
        StatsDetailRules.rankDeltaChart(
            points = uiState.overview?.rankScoreTrend.orEmpty(),
            monthKey = uiState.selectedMonthKey,
            now = now(),
            zoneId = zoneId,
        )

    // 读取

    suspend fun loadIfNeeded() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            if (session.currentIdentity == null) return
            val cached = responses[_state.value.currentGameType]
            if (cached != null) {
                _state.value = _state.value.copy(overview = cached, hasLoadedOnce = true)
                return
            }
            !_state.value.isFetching
        }
        if (shouldFetch) {
            fetch()
        }
    }

    suspend fun retry() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            session.currentIdentity != null && !_state.value.isFetching
        }
        if (shouldFetch) {
            fetch()
        }
    }

    suspend fun reloadForIdentityChange() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            session.currentIdentity != null
        }
        if (shouldFetch) {
            fetch()
        }
    }

    /** 切换球种：已读球种直接复用本页缓存，未读球种保留旧内容并进入刷新态。 */
    suspend fun selectGameType(gameType: Int) {
        val shouldFetch = synchronized(stateLock) {
            if (gameType == _state.value.currentGameType) return
            val cached = responses[gameType]
            if (cached != null) {
                // 作废上一球种的在途请求，避免它晚到后覆盖缓存结果。
                requestToken += 1
                _state.value = _state.value.copy(
                    currentGameType = gameType,
                    overview = cached,
                    isFetching = false,
                    failure = null,
                    refreshFailure = null,
                )
                return
            }
            _state.value = _state.value.copy(
                currentGameType = gameType,
                failure = null,
                refreshFailure = null,
            )
            session.currentIdentity != null
        }
        if (shouldFetch) {
            fetch()
        }
    }

    fun shiftMonth(offset: Int) {
        synchronized(stateLock) {
            val nextMonth = StatsDetailRules.shiftMonthKey(
                monthKey = _state.value.selectedMonthKey,
                offset = offset,
                now = now(),
                zoneId = zoneId,
            )
            _state.value = _state.value.copy(selectedMonthKey = nextMonth)
        }
    }

    // 私有

    private suspend fun fetch() {
        val (requestOwner, token, requestedGameType) = synchronized(stateLock) {
            val currentOwner = session.currentIdentity ?: return
            requestToken += 1
            val currentGame = _state.value.currentGameType
            _state.value = _state.value.copy(
                isFetching = true,
                failure = null,
                refreshFailure = null,
            )
            Triple(currentOwner, requestToken, currentGame)
        }

        try {
            val response = api.overview(gameType = requestedGameType)
            synchronized(stateLock) {
                if (token != requestToken ||
                    session.currentIdentity != requestOwner ||
                    _state.value.currentGameType != requestedGameType
                ) {
                    return
                }
                val merged = response.merged(previous = responses[requestedGameType])
                responses[requestedGameType] = merged
                _state.value = _state.value.copy(
                    overview = merged,
                    hasLoadedOnce = true,
                    isFetching = false,
                )
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (token == requestToken &&
                    session.currentIdentity == requestOwner &&
                    _state.value.currentGameType == requestedGameType
                ) {
                    if (isCancellation(error)) {
                        _state.value = _state.value.copy(isFetching = false)
                    } else if (_state.value.overview == null) {
                        _state.value = _state.value.copy(
                            isFetching = false,
                            failure = LoadFailure(error),
                        )
                    } else {
                        _state.value = _state.value.copy(
                            isFetching = false,
                            refreshFailure = LoadFailure(error),
                        )
                    }
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    /** 身份变化时作废在途请求并清空本页缓存；相同身份不做任何事。 */
    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        responses.clear()
        _state.value = _state.value.copy(
            overview = null,
            isFetching = false,
            hasLoadedOnce = false,
            failure = null,
            refreshFailure = null,
        )
    }

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }
}
