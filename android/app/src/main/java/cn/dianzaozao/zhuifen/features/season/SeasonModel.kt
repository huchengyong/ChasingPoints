package cn.dianzaozao.zhuifen.features.season

import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.features.achievement.HonorWallRules
import cn.dianzaozao.zhuifen.features.achievement.HonorWallSeasonInfo
import cn.dianzaozao.zhuifen.features.achievement.HonorWallSeasonState
import java.time.Instant
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 赛季页状态：登录用户读概览，访客只读公开的当前赛季与排行榜。
 *
 * 1:1 复刻 iOS `SeasonModel.swift`：
 * - 只采纳最新一次请求；切换球种、退出或切号后，在途结果一律丢弃。
 * - 赛季信息与球种无关，切换球种时保留卡片，只替换下方记录与榜单。
 */
class SeasonModel(
    private val session: SessionStore,
    gameType: Int = 3,
    private val now: () -> Instant = Instant::now,
) {
    sealed interface Phase {
        data object Idle : Phase
        data object Loading : Phase
        data object Ready : Phase
        data class Failed(val failure: LoadFailure) : Phase
    }

    data class UiState(
        val phase: Phase = Phase.Idle,
        val season: SeasonInfo? = null,
        val seasonState: String = "not_started",
        val myRecord: SeasonRecordInfo? = null,
        val leaderboard: List<SeasonLeaderboardItem> = emptyList(),
        val recordUnavailable: Boolean = false,
        val leaderboardUnavailable: Boolean = false,
        val myRank: Int = 0,
        val myRankAvailable: Boolean = false,
        val currentGameType: Int = 3,
        val isRefreshing: Boolean = false,
        val isSwitchingGameType: Boolean = false,
        val isLoadingMore: Boolean = false,
        /** 已有内容时刷新 / 切换球种失败的提示；赛季卡片保持不变。 */
        val refreshFailure: LoadFailure? = null,
        val page: Int = 1,
        val hasMoreLeaderboard: Boolean = false,
    ) {
        val isActiveSeason: Boolean
            get() = seasonState == "active" && season != null

        val currentGameTypeLabel: String
            get() = GameTypeCatalog.label(currentGameType)

        val seasonStateView: HonorWallSeasonState
            get() {
                val current = season?.let {
                    HonorWallSeasonInfo(
                        seasonId = it.id,
                        seasonName = it.name,
                        startDate = it.startDate,
                        endDate = it.endDate,
                        status = it.status,
                        gameType = currentGameType,
                        challenges = emptyList(),
                    )
                }
                return HonorWallRules.currentSeasonState(current, seasonState = seasonState)
            }

        val statusText: String
            get() = when (season?.status) {
                0 -> "未开始"
                1 -> "进行中"
                2 -> "已结束"
                else -> "未知"
            }

        val qualification: SeasonQualification
            get() = SeasonQualificationRules.qualification(season = season, record = myRecord)

        val netChangeText: String
            get() = SeasonQualificationRules.netChange(myRecord)

        val winRate: Int
            get() {
                val record = myRecord ?: return 0
                if (record.matchesPlayed <= 0) return 0
                return ((record.wins.toDouble() / record.matchesPlayed.toDouble()) * 100.0).roundToInt()
            }

        val leaderboardRows: List<SeasonLeaderboardRow>
            get() = leaderboard.map {
                SeasonLeaderboardRow(
                    item = it,
                    rank = SeasonQualificationRules.leaderboardRank(it),
                )
            }

        val seasonDataUnavailable: Boolean
            get() = recordUnavailable && leaderboardUnavailable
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

    // MARK: - 便捷只读属性

    val phase: Phase get() = _state.value.phase
    val season: SeasonInfo? get() = _state.value.season
    val seasonState: String get() = _state.value.seasonState
    val myRecord: SeasonRecordInfo? get() = _state.value.myRecord
    val leaderboard: List<SeasonLeaderboardItem> get() = _state.value.leaderboard
    val recordUnavailable: Boolean get() = _state.value.recordUnavailable
    val leaderboardUnavailable: Boolean get() = _state.value.leaderboardUnavailable
    val myRank: Int get() = _state.value.myRank
    val myRankAvailable: Boolean get() = _state.value.myRankAvailable
    val currentGameType: Int get() = _state.value.currentGameType
    val isRefreshing: Boolean get() = _state.value.isRefreshing
    val isSwitchingGameType: Boolean get() = _state.value.isSwitchingGameType
    val isLoadingMore: Boolean get() = _state.value.isLoadingMore
    val refreshFailure: LoadFailure? get() = _state.value.refreshFailure
    val page: Int get() = _state.value.page
    val hasMoreLeaderboard: Boolean get() = _state.value.hasMoreLeaderboard

    val isGuest: Boolean get() = session.currentIdentity == null
    val isActiveSeason: Boolean get() = _state.value.isActiveSeason
    val currentGameTypeLabel: String get() = _state.value.currentGameTypeLabel
    val seasonStateView: HonorWallSeasonState get() = _state.value.seasonStateView
    val seasonTimeline: SeasonLifecycleRules.Timeline
        get() = SeasonLifecycleRules.resolveTimeline(_state.value.season, now = now())
    val statusText: String get() = _state.value.statusText
    val qualification: SeasonQualification get() = _state.value.qualification
    val netChangeText: String get() = _state.value.netChangeText
    val winRate: Int get() = _state.value.winRate
    val leaderboardRows: List<SeasonLeaderboardRow> get() = _state.value.leaderboardRows
    val seasonDataUnavailable: Boolean get() = _state.value.seasonDataUnavailable

    // MARK: - 读取

    /** 身份变化时清空并回到可重新读取的状态；在途请求因令牌失效而被丢弃。 */
    fun syncIdentity() {
        synchronized(stateLock) {
            syncIdentityLocked()
        }
    }

    suspend fun loadIfNeeded() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            _state.value.phase == Phase.Idle
        }
        if (!shouldFetch) return
        fetch(isSwitching = false)
    }

    suspend fun retry() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            !isBusyLocked()
        }
        if (!shouldFetch) return
        fetch(isSwitching = false)
    }

    /** 切球种回到第一页；赛季信息与球种标签保持不动。 */
    suspend fun selectGameType(gameType: Int) {
        val canSwitch = synchronized(stateLock) {
            if (gameType == _state.value.currentGameType || !GameTypeCatalog.isSupported(gameType)) {
                false
            } else {
                _state.value = clearGameTypeData(_state.value).copy(
                    currentGameType = gameType,
                    page = 1,
                    hasMoreLeaderboard = true,
                    isSwitchingGameType = true,
                )
                true
            }
        }
        if (!canSwitch) return
        fetch(isSwitching = true)
    }

    suspend fun loadMoreLeaderboard() {
        val context = synchronized(stateLock) {
            val current = _state.value
            val seasonId = current.season?.id ?: 0L
            if (seasonId <= 0L || !current.isActiveSeason || !current.hasMoreLeaderboard || isBusyLocked()) {
                return
            }
            val requestOwner = session.currentIdentity
            requestToken += 1
            val token = requestToken
            val requestedGameType = current.currentGameType
            val requestedPage = current.page + 1
            _state.value = current.copy(isLoadingMore = true)
            LoadMoreContext(requestOwner, token, seasonId, requestedGameType, requestedPage)
        }

        try {
            val response = api.leaderboard(
                seasonId = context.seasonId,
                gameType = context.requestedGameType,
                page = context.requestedPage,
            )
            synchronized(stateLock) {
                if (context.token != requestToken ||
                    session.currentIdentity != context.requestOwner ||
                    _state.value.currentGameType != context.requestedGameType
                ) {
                    return
                }
                val merged = SeasonQualificationRules.mergeLeaderboard(
                    _state.value.leaderboard,
                    response.list,
                )
                _state.value = _state.value.copy(
                    leaderboard = merged,
                    page = context.requestedPage,
                    hasMoreLeaderboard = (context.requestedPage.toLong() * SeasonApi.LEADERBOARD_PAGE_SIZE) < response.total,
                    leaderboardUnavailable = false,
                    isLoadingMore = false,
                )
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (context.token != requestToken ||
                    session.currentIdentity != context.requestOwner ||
                    _state.value.currentGameType != context.requestedGameType
                ) {
                    return
                }
                if (isCancellation(error)) {
                    _state.value = _state.value.copy(isLoadingMore = false)
                } else {
                    _state.value = _state.value.copy(
                        isLoadingMore = false,
                        refreshFailure = LoadFailure(error),
                    )
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    // MARK: - 私有

    private data class FetchContext(
        val requestOwner: SessionIdentity?,
        val token: Int,
        val requestedGameType: Int,
    )

    private data class LoadMoreContext(
        val requestOwner: SessionIdentity?,
        val token: Int,
        val seasonId: Long,
        val requestedGameType: Int,
        val requestedPage: Int,
    )

    private fun isBusyLocked(): Boolean {
        val current = _state.value
        return current.phase == Phase.Loading ||
            current.isRefreshing ||
            current.isSwitchingGameType ||
            current.isLoadingMore
    }

    private suspend fun fetch(isSwitching: Boolean) {
        val requestOwner = session.currentIdentity
        if (requestOwner == null) {
            fetchPublic(isSwitching = isSwitching)
            return
        }

        val ctx = synchronized(stateLock) {
            requestToken += 1
            val token = requestToken
            val current = _state.value
            val requestedGameType = current.currentGameType
            _state.value = when {
                isSwitching -> current.copy(refreshFailure = null)
                current.season == null -> current.copy(
                    phase = Phase.Loading,
                    refreshFailure = null,
                )
                else -> current.copy(
                    isRefreshing = true,
                    refreshFailure = null,
                )
            }
            FetchContext(requestOwner, token, requestedGameType)
        }

        try {
            val response = api.overview(gameType = ctx.requestedGameType)
            synchronized(stateLock) {
                if (ctx.token != requestToken ||
                    session.currentIdentity != ctx.requestOwner ||
                    _state.value.currentGameType != ctx.requestedGameType
                ) {
                    return
                }
                val resolvedState = response.seasonState.ifEmpty {
                    if (response.season == null) "not_started" else "active"
                }
                val active = resolvedState == "active" && response.season != null
                if (!active) {
                    _state.value = clearGameTypeData(_state.value).copy(
                        season = response.season,
                        seasonState = resolvedState,
                        isRefreshing = false,
                        isSwitchingGameType = false,
                        hasMoreLeaderboard = false,
                        phase = Phase.Ready,
                    )
                    return
                }

                val availability = response.availability.orEmpty()
                val recUnavailable = availability["record"] == false
                val lbUnavailable = availability["leaderboard"] == false
                val myRankAvail = !recUnavailable && availability["my_rank"] != false
                val resolvedLeaderboard = if (lbUnavailable) emptyList() else response.leaderboard

                _state.value = _state.value.copy(
                    season = response.season,
                    seasonState = resolvedState,
                    recordUnavailable = recUnavailable,
                    leaderboardUnavailable = lbUnavailable,
                    myRecord = if (recUnavailable) null else response.record,
                    myRankAvailable = myRankAvail,
                    myRank = if (myRankAvail) max(0, response.myRank) else 0,
                    leaderboard = resolvedLeaderboard,
                    page = 1,
                    hasMoreLeaderboard = !lbUnavailable &&
                        resolvedLeaderboard.size >= SeasonApi.LEADERBOARD_PAGE_SIZE,
                    isRefreshing = false,
                    isSwitchingGameType = false,
                    phase = Phase.Ready,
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
                val current = _state.value
                if (isCancellation(error)) {
                    _state.value = current.copy(
                        isRefreshing = false,
                        isSwitchingGameType = false,
                        phase = if (current.phase == Phase.Loading) Phase.Idle else current.phase,
                    )
                } else {
                    val failure = LoadFailure(error)
                    if (isSwitching || current.season != null) {
                        // 切换球种时数据区已清空，失败必须明确标出，不能被当作「未参加排位」。
                        _state.value = current.copy(
                            isRefreshing = false,
                            isSwitchingGameType = false,
                            recordUnavailable = if (isSwitching) true else current.recordUnavailable,
                            leaderboardUnavailable = if (isSwitching) true else current.leaderboardUnavailable,
                            phase = if (current.phase == Phase.Loading) Phase.Ready else current.phase,
                            refreshFailure = failure,
                        )
                    } else {
                        _state.value = current.copy(
                            isRefreshing = false,
                            isSwitchingGameType = false,
                            phase = Phase.Failed(failure),
                        )
                    }
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    /** 访客：当前赛季与排行榜公开可读，不读取任何个人数据。 */
    private suspend fun fetchPublic(isSwitching: Boolean) {
        val ctx = synchronized(stateLock) {
            val requestOwner = session.currentIdentity
            requestToken += 1
            val token = requestToken
            val current = _state.value
            val requestedGameType = current.currentGameType
            _state.value = when {
                isSwitching -> current.copy(refreshFailure = null)
                current.season == null -> current.copy(
                    phase = Phase.Loading,
                    refreshFailure = null,
                )
                else -> current.copy(
                    isRefreshing = true,
                    refreshFailure = null,
                )
            }
            FetchContext(requestOwner, token, requestedGameType)
        }

        try {
            val currentResp = api.current()
            val seasonIdToLoad = synchronized(stateLock) {
                if (ctx.token != requestToken ||
                    session.currentIdentity != ctx.requestOwner ||
                    _state.value.currentGameType != ctx.requestedGameType
                ) {
                    return
                }
                val resolvedState = currentResp.seasonState.ifEmpty {
                    if (currentResp.season == null) "not_started" else "active"
                }
                _state.value = clearGameTypeData(_state.value).copy(
                    season = currentResp.season,
                    seasonState = resolvedState,
                    isRefreshing = false,
                    isSwitchingGameType = false,
                    page = 1,
                    hasMoreLeaderboard = false,
                )
                val active = resolvedState == "active" && currentResp.season != null
                if (active) currentResp.season?.id?.takeIf { it > 0L } else null
            }

            if (seasonIdToLoad != null) {
                val lbResp = api.leaderboard(
                    seasonId = seasonIdToLoad,
                    gameType = ctx.requestedGameType,
                    page = 1,
                )
                synchronized(stateLock) {
                    if (ctx.token != requestToken ||
                        session.currentIdentity != ctx.requestOwner ||
                        _state.value.currentGameType != ctx.requestedGameType
                    ) {
                        return
                    }
                    _state.value = _state.value.copy(
                        leaderboard = lbResp.list,
                        hasMoreLeaderboard = lbResp.list.size >= SeasonApi.LEADERBOARD_PAGE_SIZE,
                        phase = Phase.Ready,
                    )
                }
            } else {
                synchronized(stateLock) {
                    if (ctx.token != requestToken ||
                        session.currentIdentity != ctx.requestOwner ||
                        _state.value.currentGameType != ctx.requestedGameType
                    ) {
                        return
                    }
                    _state.value = _state.value.copy(phase = Phase.Ready)
                }
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (ctx.token != requestToken ||
                    session.currentIdentity != ctx.requestOwner ||
                    _state.value.currentGameType != ctx.requestedGameType
                ) {
                    return
                }
                val current = _state.value
                if (isCancellation(error)) {
                    _state.value = current.copy(
                        isRefreshing = false,
                        isSwitchingGameType = false,
                        phase = if (current.phase == Phase.Loading) Phase.Idle else current.phase,
                    )
                } else {
                    val failure = LoadFailure(error)
                    if (current.phase == Phase.Loading) {
                        _state.value = current.copy(
                            isRefreshing = false,
                            isSwitchingGameType = false,
                            phase = Phase.Failed(failure),
                        )
                    } else {
                        _state.value = current.copy(
                            isRefreshing = false,
                            isSwitchingGameType = false,
                            phase = Phase.Ready,
                            refreshFailure = failure,
                        )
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
        _state.value = UiState(
            currentGameType = _state.value.currentGameType,
        )
    }

    private fun clearGameTypeData(state: UiState): UiState = state.copy(
        myRecord = null,
        leaderboard = emptyList(),
        recordUnavailable = false,
        leaderboardUnavailable = false,
        myRank = 0,
        myRankAvailable = false,
    )

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }

    companion object {
        /** 供快照测试与预览直接注入稳定状态，无需发起网络请求。 */
        fun preloaded(
            session: SessionStore,
            gameType: Int = 3,
            season: SeasonInfo? = null,
            seasonState: String = if (season != null) "active" else "not_started",
            myRecord: SeasonRecordInfo? = null,
            leaderboard: List<SeasonLeaderboardItem> = emptyList(),
            myRank: Int = 0,
            myRankAvailable: Boolean = myRecord != null,
            recordUnavailable: Boolean = false,
            leaderboardUnavailable: Boolean = false,
            hasMoreLeaderboard: Boolean = false,
            phase: Phase = Phase.Ready,
            now: () -> Instant = Instant::now,
        ): SeasonModel = SeasonModel(session = session, gameType = gameType, now = now).apply {
            val normalizedGameType = if (GameTypeCatalog.isSupported(gameType)) gameType else 3
            _state.value = UiState(
                phase = phase,
                season = season,
                seasonState = seasonState,
                myRecord = myRecord,
                leaderboard = leaderboard,
                recordUnavailable = recordUnavailable,
                leaderboardUnavailable = leaderboardUnavailable,
                myRank = max(0, myRank),
                myRankAvailable = myRankAvailable,
                currentGameType = normalizedGameType,
                hasMoreLeaderboard = hasMoreLeaderboard,
            )
        }
    }
}
