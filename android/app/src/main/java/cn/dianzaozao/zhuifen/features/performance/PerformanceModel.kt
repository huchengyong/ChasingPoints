package cn.dianzaozao.zhuifen.features.performance

import cn.dianzaozao.zhuifen.core.config.AppFlags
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
 * 表现分析页的读取状态，1:1 复刻 iOS `PerformanceModel.swift`。
 *
 * - 不做跨页面缓存；本页按球种保留已读结果，切回已读球种不再请求。
 * - 切到未读球种时丢弃页面上的旧结果并显示加载态（避免把旧球种内容挂在新球种下）。
 * - 只采纳最新一次请求；退出或切号后，在途结果一律丢弃。
 */
class PerformanceModel(
    private val session: SessionStore,
    gameType: Int,
    initialData: PerformanceResponse? = null,
) {
    data class UiState(
        val currentGameType: Int,
        val data: PerformanceResponse? = null,
        val isFetching: Boolean = false,
        val failure: LoadFailure? = null,
        /** 已有内容时刷新失败的轻提示。 */
        val refreshFailure: LoadFailure? = null,
    ) {
        val isInitialLoading: Boolean
            get() = isFetching && data == null

        val isInitialError: Boolean
            get() = data == null && failure != null && !isFetching

        val isLocked: Boolean
            get() = data?.locked == true

        val failureFeedback: LoadFailure.Feedback?
            get() = failure?.feedback(resource = "表现分析")

        val refreshMessage: String?
            get() = refreshFailure?.feedback(resource = "表现分析")?.description

        /** 开通入口只由合规开关决定。 */
        val lockedView: PerformanceLockedView?
            get() = data?.takeIf { it.locked }?.let {
                PerformanceRules.resolveLockedView(
                    response = it,
                    canShowPurchase = AppFlags.canShowPaidMembershipEntry,
                )
            }

        val summaryView: PerformanceSummaryView
            get() = PerformanceRules.resolveSummaryView(
                summary = data?.summary,
                sampleCount = data?.sampleCount ?: 0,
            )

        val notableViews: List<PerformanceNotableMatchView>
            get() = listOfNotNull(
                PerformanceRules.resolveNotableMatchView(data?.bestWin, PerformanceNotableKind.BEST_WIN),
                PerformanceRules.resolveNotableMatchView(data?.worstLoss, PerformanceNotableKind.WORST_LOSS),
            )

        val chart: PerformanceMonthChart
            get() = PerformanceRules.buildMonthChart(data?.months)
    }

    private val api = PerformanceApi(session)
    private val stateLock = Any()
    private val initialGameType = if (GameTypeCatalog.isSupported(gameType)) gameType else 3

    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0
    private val responses = linkedMapOf<Int, PerformanceResponse>()

    private val _state: MutableStateFlow<UiState>

    init {
        if (initialData != null) {
            responses[initialGameType] = initialData
        }
        _state = MutableStateFlow(
            UiState(
                currentGameType = initialGameType,
                data = initialData,
                isFetching = false,
            ),
        )
    }

    val state: StateFlow<UiState> = _state.asStateFlow()

    val currentGameType: Int
        get() = _state.value.currentGameType

    val data: PerformanceResponse?
        get() = _state.value.data

    val isFetching: Boolean
        get() = _state.value.isFetching

    val failure: LoadFailure?
        get() = _state.value.failure

    val refreshFailure: LoadFailure?
        get() = _state.value.refreshFailure

    val isInitialLoading: Boolean
        get() = _state.value.isInitialLoading

    val isInitialError: Boolean
        get() = _state.value.isInitialError

    val isLocked: Boolean
        get() = _state.value.isLocked

    val failureFeedback: LoadFailure.Feedback?
        get() = _state.value.failureFeedback

    val refreshMessage: String?
        get() = _state.value.refreshMessage

    val lockedView: PerformanceLockedView?
        get() = _state.value.lockedView

    val summaryView: PerformanceSummaryView
        get() = _state.value.summaryView

    val notableViews: List<PerformanceNotableMatchView>
        get() = _state.value.notableViews

    val chart: PerformanceMonthChart
        get() = _state.value.chart

    // 读取

    suspend fun loadIfNeeded() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            if (session.currentIdentity == null) return
            val cached = responses[_state.value.currentGameType]
            if (cached != null) {
                _state.value = _state.value.copy(data = cached)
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

    suspend fun selectGameType(gameType: Int) {
        val shouldFetch = synchronized(stateLock) {
            if (gameType == _state.value.currentGameType) return
            val cached = responses[gameType]
            if (cached != null) {
                requestToken += 1
                _state.value = _state.value.copy(
                    currentGameType = gameType,
                    data = cached,
                    isFetching = false,
                    failure = null,
                    refreshFailure = null,
                )
                return
            }
            // 旧球种的内容不能挂在新球种下面。
            _state.value = _state.value.copy(
                currentGameType = gameType,
                data = null,
                failure = null,
                refreshFailure = null,
            )
            session.currentIdentity != null
        }
        if (shouldFetch) {
            fetch()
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
            val response = api.performance(gameType = requestedGameType)
            synchronized(stateLock) {
                if (token != requestToken ||
                    session.currentIdentity != requestOwner ||
                    _state.value.currentGameType != requestedGameType
                ) {
                    return
                }
                responses[requestedGameType] = response
                _state.value = _state.value.copy(
                    data = response,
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
                    } else if (_state.value.data == null) {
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
            data = null,
            isFetching = false,
            failure = null,
            refreshFailure = null,
        )
    }

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }
}
