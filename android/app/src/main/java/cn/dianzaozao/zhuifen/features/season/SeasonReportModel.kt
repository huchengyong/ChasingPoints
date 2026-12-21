package cn.dianzaozao.zhuifen.features.season

import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/** 报告里的球种胜场行，按球种值升序展示。 */
data class SeasonTypeWinRow(
    val type: Int,
    val label: String,
    val wins: Int,
) {
    val id: Int
        get() = type
}

/**
 * 赛季报告：一次直读，切换球种重读；结果绑定发起时的身份。
 *
 * 1:1 复刻 iOS `SeasonReportModel.swift`。
 */
class SeasonReportModel(
    private val session: SessionStore,
    val seasonId: Long,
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
        val report: SeasonReportData? = null,
        val currentGameType: Int = 3,
    ) {
        val isLoading: Boolean
            get() = phase == Phase.Loading

        val currentGameTypeLabel: String
            get() = GameTypeCatalog.label(currentGameType)

        val winRate: Int
            get() {
                val record = report?.record ?: return 0
                if (record.matchesPlayed <= 0) return 0
                return ((record.wins.toDouble() / record.matchesPlayed.toDouble()) * 100.0).roundToInt()
            }

        val typeWinRows: List<SeasonTypeWinRow>
            get() = report?.winRateByType.orEmpty()
                .mapNotNull { (key, wins) ->
                    val type = key.toIntOrNull() ?: return@mapNotNull null
                    SeasonTypeWinRow(
                        type = type,
                        label = GameTypeCatalog.label(type, fallback = "球种$type"),
                        wins = max(0, wins),
                    )
                }
                .sortedBy { it.type }

        val maxTypeWins: Int
            get() = typeWinRows.maxOfOrNull { it.wins } ?: 0

        fun typeWinBarRatio(wins: Int): Double {
            val maxWins = maxTypeWins
            if (maxWins <= 0) return 0.0
            return min(1.0, max(0.0, wins.toDouble() / maxWins.toDouble()))
        }

        val trendText: String?
            get() {
                val trend = report?.rankTrend.orEmpty()
                if (trend.isEmpty()) return null
                return "段位趋势 ${trend.joinToString(" → ") { it.toString() }}"
            }
    }

    private val api = SeasonApi(session)
    private val stateLock = Any()

    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0

    private val _state = MutableStateFlow(
        UiState(
            currentGameType = if (GameTypeCatalog.isSupported(gameType)) gameType else 3,
        ),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    val phase: Phase get() = _state.value.phase
    val report: SeasonReportData? get() = _state.value.report
    val currentGameType: Int get() = _state.value.currentGameType
    val isLoading: Boolean get() = _state.value.isLoading
    val currentGameTypeLabel: String get() = _state.value.currentGameTypeLabel
    val winRate: Int get() = _state.value.winRate
    val typeWinRows: List<SeasonTypeWinRow> get() = _state.value.typeWinRows
    val maxTypeWins: Int get() = _state.value.maxTypeWins
    val trendText: String? get() = _state.value.trendText

    fun typeWinBarRatio(wins: Int): Double = _state.value.typeWinBarRatio(wins)

    // MARK: - 读取

    suspend fun loadIfNeeded() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            session.currentIdentity != null && _state.value.phase == Phase.Idle
        }
        if (!shouldFetch) return
        fetch()
    }

    suspend fun retry() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            session.currentIdentity != null && !_state.value.isLoading
        }
        if (!shouldFetch) return
        fetch()
    }

    /** 切球种回到加载态并重读；旧球种的在途结果按令牌丢弃。 */
    suspend fun selectGameType(gameType: Int) {
        val canSwitch = synchronized(stateLock) {
            if (gameType == _state.value.currentGameType || !GameTypeCatalog.isSupported(gameType)) {
                false
            } else {
                _state.value = _state.value.copy(
                    currentGameType = gameType,
                    report = null,
                )
                true
            }
        }
        if (!canSwitch) return
        fetch()
    }

    /** 身份变化时清空并回到可重新读取的状态。 */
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

    private suspend fun fetch() {
        val ctx = synchronized(stateLock) {
            val requestOwner = session.currentIdentity ?: return
            if (seasonId <= 0L) {
                _state.value = _state.value.copy(
                    phase = Phase.Failed(
                        LoadFailure(
                            category = LoadFailure.Category.NOT_FOUND,
                            message = "未找到赛季信息，请返回赛季页后重试。",
                        ),
                    ),
                )
                return
            }
            requestToken += 1
            val token = requestToken
            val requestedGameType = _state.value.currentGameType
            _state.value = _state.value.copy(phase = Phase.Loading)
            FetchContext(requestOwner, token, requestedGameType)
        }

        try {
            val response = api.report(seasonId = seasonId, gameType = ctx.requestedGameType)
            synchronized(stateLock) {
                if (ctx.token != requestToken ||
                    session.currentIdentity != ctx.requestOwner ||
                    _state.value.currentGameType != ctx.requestedGameType
                ) {
                    return
                }
                _state.value = _state.value.copy(
                    report = response.report,
                    phase = if (response.report == null) Phase.Empty else Phase.Ready,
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
                if (isCancellation(error)) {
                    if (_state.value.phase == Phase.Loading) {
                        _state.value = _state.value.copy(phase = Phase.Idle)
                    }
                } else {
                    val failure = LoadFailure(error)
                    // 全局会话失效流程已接管重新登录，页面不重复展示失败态。
                    if (failure.category != LoadFailure.Category.SESSION) {
                        _state.value = _state.value.copy(phase = Phase.Failed(failure))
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
        _state.value = _state.value.copy(
            report = null,
            phase = Phase.Idle,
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
            seasonId: Long,
            gameType: Int = 3,
            report: SeasonReportData? = null,
            phase: Phase = if (report == null) Phase.Empty else Phase.Ready,
        ): SeasonReportModel = SeasonReportModel(
            session = session,
            seasonId = seasonId,
            gameType = gameType,
        ).apply {
            val normalizedGameType = if (GameTypeCatalog.isSupported(gameType)) gameType else 3
            _state.value = UiState(
                phase = phase,
                report = report,
                currentGameType = normalizedGameType,
            )
        }
    }
}
