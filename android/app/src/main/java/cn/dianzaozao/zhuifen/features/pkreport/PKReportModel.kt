package cn.dianzaozao.zhuifen.features.pkreport

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.FriendHomepageTarget
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.features.h2h.H2HOpponent
import cn.dianzaozao.zhuifen.features.h2h.H2HStats
import cn.dianzaozao.zhuifen.features.match.history.MatchListItem
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * PK 报表页状态机，1:1 复刻小程序 `subPages/social/pkReport.vue` 与 iOS `PKReportModel.swift`。
 */
class PKReportModel(
    private val session: SessionStore,
    val target: FriendHomepageTarget,
    private val api: PKReportApi = PKReportApi(session),
    private val now: () -> Instant = Instant::now,
    private val zoneId: () -> ZoneId = { AppFormat.currentZoneId },
    private val skipAutoLoad: Boolean = false,
) {
    sealed interface Phase {
        data object Loading : Phase
        data object Ready : Phase
        data object Empty : Phase
        data class Failed(val failure: LoadFailure) : Phase
    }

    data class UiState(
        val phase: Phase = Phase.Loading,
        val stats: H2HStats? = null,
        val history: List<MatchListItem> = emptyList(),
        val opponent: H2HOpponent? = null,
        /** 已有数据时的刷新失败横幅；接口不可用时保留已有数据。 */
        val refreshError: LoadFailure? = null,
    )

    private val stateLock = Any()
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var owner: SessionIdentity? = null
    private var requestToken: Int = 0
    private var hasLoaded: Boolean = false

    val phase: Phase get() = _state.value.phase
    val stats: H2HStats? get() = _state.value.stats
    val history: List<MatchListItem> get() = _state.value.history
    val opponent: H2HOpponent? get() = _state.value.opponent
    val refreshError: LoadFailure? get() = _state.value.refreshError

    val myName: String
        get() = session.user.value?.nickname.orEmpty().trim().ifEmpty { "我" }

    val myAvatar: String
        get() = session.user.value?.avatar.orEmpty()

    val opponentName: String
        get() = (_state.value.opponent?.name ?: target.name).trim().ifEmpty { "对手" }

    val opponentAvatar: String
        get() {
            val avatar = _state.value.opponent?.avatar ?: target.avatar
            return avatar.ifEmpty { target.avatar }
        }

    val hero: PKReportHero
        get() = PKReportRules.hero(
            stats = _state.value.stats,
            opponentName = opponentName,
            history = _state.value.history,
        )

    val evidenceList: List<String>
        get() = PKReportRules.evidence(
            stats = _state.value.stats,
            history = _state.value.history,
        )

    val latestMatchSummary: String?
        get() = PKReportRules.latestMatchSummary(
            item = _state.value.history.firstOrNull(),
            now = now(),
            zoneId = zoneId(),
        )

    val totalMatches: Int
        get() = _state.value.stats?.totalMatches ?: 0

    val gameTypeLabel: String
        get() = _state.value.history.firstOrNull()?.gameTypeName.orEmpty()
            .ifEmpty { PKReportRules.DEFAULT_GAME_TYPE_LABEL }

    val posterPayload: PKPosterPayload
        get() = PKReportRules.posterPayload(
            hero = hero,
            evidence = evidenceList,
            stats = _state.value.stats,
            userName = myName,
            opponentName = opponentName,
            gameTypeLabel = gameTypeLabel,
        )

    val shareSummary: String
        get() = PKReportRules.shareSummary(
            hero = hero,
            evidence = evidenceList,
            totalMatches = totalMatches,
        )

    val posterEmptyText: String
        get() = PKReportRules.posterEmptyText(totalMatches = totalMatches)

    val failureFeedback: LoadFailure.Feedback?
        get() = (_state.value.phase as? Phase.Failed)?.failure?.feedback(resource = "PK 报表")

    suspend fun onAppear() {
        if (skipAutoLoad) return
        val shouldLoad = synchronized(stateLock) {
            syncIdentityLocked()
            if (session.currentIdentity == null) {
                _state.value = _state.value.copy(
                    phase = Phase.Failed(
                        LoadFailure(
                            category = LoadFailure.Category.SESSION,
                            message = "登录后查看 PK 报表",
                        ),
                    ),
                )
                false
            } else {
                !hasLoaded
            }
        }
        if (!shouldLoad) return
        load()
    }

    suspend fun retry() {
        val shouldLoad = synchronized(stateLock) {
            syncIdentityLocked()
            if (session.currentIdentity == null) {
                _state.value = _state.value.copy(
                    phase = Phase.Failed(
                        LoadFailure(
                            category = LoadFailure.Category.SESSION,
                            message = "登录后查看 PK 报表",
                        ),
                    ),
                )
                false
            } else {
                true
            }
        }
        if (!shouldLoad) return
        load()
    }

    private suspend fun load() {
        val (token, requestOwner) = synchronized(stateLock) {
            val currentIdentity = session.currentIdentity ?: return
            requestToken += 1
            if (!hasLoaded) {
                _state.value = _state.value.copy(phase = Phase.Loading)
            }
            requestToken to currentIdentity
        }

        try {
            val response = api.overview(opponentId = target.userId, opponentName = target.name)
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != requestOwner) return

                if (response.hidden) {
                    hasLoaded = true
                    _state.value = UiState(
                        phase = Phase.Empty,
                        stats = null,
                        history = emptyList(),
                        opponent = null,
                        refreshError = null,
                    )
                    return
                }
                val availability = response.availability
                if (availability?.get("stats") == false || availability?.get("history") == false) {
                    val failure = LoadFailure(
                        category = LoadFailure.Category.BUSINESS,
                        message = PKReportRules.PARTIAL_FAILURE_MESSAGE,
                    )
                    _state.value = if (hasLoaded) {
                        _state.value.copy(refreshError = failure)
                    } else {
                        _state.value.copy(phase = Phase.Failed(failure))
                    }
                    return
                }

                hasLoaded = true
                val nextStats = response.stats
                val nextHistory = response.list.orEmpty()
                _state.value = UiState(
                    phase = if ((nextStats?.totalMatches ?: 0) > 0) Phase.Ready else Phase.Empty,
                    stats = nextStats,
                    history = nextHistory,
                    opponent = response.opponent,
                    refreshError = null,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != requestOwner) return
                val failure = LoadFailure(error)
                _state.value = if (hasLoaded) {
                    _state.value.copy(refreshError = failure)
                } else {
                    _state.value.copy(phase = Phase.Failed(failure))
                }
            }
        }
    }

    /** 身份变化时作废在途请求并清空数据。 */
    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        hasLoaded = false
        _state.value = UiState(phase = Phase.Loading)
    }

    companion object {
        /** 供单元测试与亮/暗快照直接注入稳定状态，不会发起网络请求。 */
        fun preloaded(
            session: SessionStore,
            target: FriendHomepageTarget,
            stats: H2HStats? = null,
            history: List<MatchListItem> = emptyList(),
            opponent: H2HOpponent? = null,
            phase: Phase = if ((stats?.totalMatches ?: 0) > 0) Phase.Ready else Phase.Empty,
            refreshError: LoadFailure? = null,
            now: () -> Instant = Instant::now,
            zoneId: () -> ZoneId = { AppFormat.currentZoneId },
        ): PKReportModel = PKReportModel(
            session = session,
            target = target,
            now = now,
            zoneId = zoneId,
            skipAutoLoad = true,
        ).apply {
            owner = session.currentIdentity
            hasLoaded = phase == Phase.Ready || phase == Phase.Empty
            _state.value = UiState(
                phase = phase,
                stats = stats,
                history = history,
                opponent = opponent,
                refreshError = refreshError,
            )
        }
    }
}
