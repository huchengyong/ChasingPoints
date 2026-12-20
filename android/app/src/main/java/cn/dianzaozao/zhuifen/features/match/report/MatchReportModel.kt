package cn.dianzaozao.zhuifen.features.match.report

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.features.match.gear.MatchGearCardModel
import cn.dianzaozao.zhuifen.features.match.rules.MatchReport
import cn.dianzaozao.zhuifen.features.match.rules.MatchResultPage
import cn.dianzaozao.zhuifen.features.match.rules.MatchRewardState
import cn.dianzaozao.zhuifen.features.match.rules.MatchRewardView
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 单场战报的读取状态，1:1 复刻 `iOS/iOS/MatchReportModel.swift`。
 *
 * - 战报详情失败时显示错误，不使用默认比分。
 * - 奖励摘要只在选手视角的已完成对局读取；`pending` 时最多重试到 `MatchResultPage.REWARD_MAX_ATTEMPTS` 次。
 */
class MatchReportModel(
    private val session: SessionStore,
    val matchId: Long,
    private val api: MatchReportApi = MatchReportApi(session),
    private val retryDelay: suspend () -> Unit = {
        delay(MatchResultPage.REWARD_RETRY_DELAY_MS.toLong())
    },
) {
    sealed interface Phase {
        data object Loading : Phase
        data class Loaded(val report: MatchReport) : Phase
        data class Failed(val failure: LoadFailure) : Phase
    }

    data class UiState(
        val phase: Phase = Phase.Loading,
        val reward: MatchRewardState = MatchRewardState.Hidden,
        val rewardMessage: String = "",
        val rewardShouldRetry: Boolean = false,
    ) {
        val rewardView: MatchRewardView
            get() = MatchRewardView(
                state = reward,
                message = rewardMessage,
                shouldRetry = rewardShouldRetry,
            )
    }

    private val stateLock = Any()
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var requestToken: Int = 0

    @Volatile
    internal var skipAutoLoad: Boolean = false
        private set

    internal var preloadedGearModel: MatchGearCardModel? = null
        private set

    val phase: Phase get() = _state.value.phase
    val reward: MatchRewardState get() = _state.value.reward
    val rewardMessage: String get() = _state.value.rewardMessage
    val rewardShouldRetry: Boolean get() = _state.value.rewardShouldRetry
    val rewardView: MatchRewardView get() = _state.value.rewardView

    suspend fun load() {
        val (token, identity) = synchronized(stateLock) {
            if (skipAutoLoad) return
            val currentIdentity = session.currentIdentity ?: return
            requestToken += 1
            _state.value = UiState(phase = Phase.Loading)
            requestToken to currentIdentity
        }

        val report = try {
            api.report(matchId = matchId)
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != identity) return
                // 页面离开导致的取消保持加载态，页面再次出现时会重新读取。
                if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return
                if (error is CancellationException) return
                _state.value = _state.value.copy(phase = Phase.Failed(LoadFailure(error)))
            }
            return
        }

        val shouldLoadReward = synchronized(stateLock) {
            if (token != requestToken || session.currentIdentity != identity) return
            _state.value = _state.value.copy(phase = Phase.Loaded(report))
            !report.isRefereeView && report.status == 2
        }

        if (shouldLoadReward) {
            loadReward(token = token, identity = identity)
        }
    }

    /** 主动重试或上传凭证后强制刷新。 */
    suspend fun reload() {
        synchronized(stateLock) {
            skipAutoLoad = false
        }
        load()
    }

    /** 奖励只是赛果页的一块内容：失败或取消都不影响战报主体。 */
    private suspend fun loadReward(token: Int, identity: SessionIdentity) {
        for (attempt in 1..MatchResultPage.REWARD_MAX_ATTEMPTS) {
            val summary = try {
                api.rewardSummary(matchId = matchId)
            } catch (error: Throwable) {
                if (error is CancellationException && !coroutineContext.isActive) {
                    throw error
                }
                synchronized(stateLock) {
                    if (token != requestToken || session.currentIdentity != identity) return
                    if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return
                    if (error is CancellationException) return
                    resetRewardLocked()
                }
                return
            }

            val shouldRetry = synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != identity) return
                val view = MatchResultPage.resolveRewardSummary(summary = summary, attempt = attempt)
                _state.value = _state.value.copy(
                    reward = view.state,
                    rewardMessage = view.message,
                    rewardShouldRetry = view.shouldRetry,
                )
                view.shouldRetry
            }
            if (!shouldRetry) return

            try {
                retryDelay()
            } catch (error: Throwable) {
                if (error is CancellationException && !coroutineContext.isActive) {
                    throw error
                }
                return
            }

            val stillValid = synchronized(stateLock) {
                token == requestToken && session.currentIdentity == identity
            }
            if (!stillValid) return
        }
    }

    private fun resetRewardLocked() {
        _state.value = _state.value.copy(
            reward = MatchRewardState.Hidden,
            rewardMessage = "",
            rewardShouldRetry = false,
        )
    }

    companion object {
        /**
         * 同步预填工厂：供快照测试与预览使用，跳过自动网络请求。
         * 默认注入隐藏态 `MatchGearCardModel` 避免子卡片在离线快照里发起请求，也可显式传入已预填的用杆卡片模型。
         */
        fun preloaded(
            session: SessionStore,
            matchId: Long,
            report: MatchReport,
            reward: MatchRewardState = MatchRewardState.Hidden,
            rewardMessage: String = "",
            rewardShouldRetry: Boolean = false,
            gearModel: MatchGearCardModel? = MatchGearCardModel.preloaded(
                session = session,
                matchId = matchId,
                phase = MatchGearCardModel.Phase.Hidden,
                enabled = false,
            ),
        ): MatchReportModel = MatchReportModel(
            session = session,
            matchId = matchId,
            retryDelay = {},
        ).apply {
            skipAutoLoad = true
            preloadedGearModel = gearModel
            _state.value = UiState(
                phase = Phase.Loaded(report),
                reward = reward,
                rewardMessage = rewardMessage,
                rewardShouldRetry = rewardShouldRetry,
            )
        }

        /** 同步预填失败态。 */
        fun preloadedFailed(
            session: SessionStore,
            matchId: Long,
            failure: LoadFailure,
        ): MatchReportModel = MatchReportModel(
            session = session,
            matchId = matchId,
            retryDelay = {},
        ).apply {
            skipAutoLoad = true
            _state.value = UiState(phase = Phase.Failed(failure))
        }

        /** 同步预填加载态。 */
        fun preloadedLoading(
            session: SessionStore,
            matchId: Long,
        ): MatchReportModel = MatchReportModel(
            session = session,
            matchId = matchId,
            retryDelay = {},
        ).apply {
            skipAutoLoad = true
            _state.value = UiState(phase = Phase.Loading)
        }
    }
}
