package cn.dianzaozao.zhuifen.features.home

import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.platform.LocationError
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.features.news.EventNewsItem
import cn.dianzaozao.zhuifen.features.news.SaiXunCard
import cn.dianzaozao.zhuifen.features.news.SaiXunRules
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueRewardStatus
import cn.dianzaozao.zhuifen.features.profile.ProfileApi
import cn.dianzaozao.zhuifen.features.ranking.LeaderboardItem
import cn.dianzaozao.zhuifen.features.spectate.SpectatorMatch
import cn.dianzaozao.zhuifen.features.venue.VenueInfo
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 首页读取与展示状态：各区块独立读取，单个失败只影响自己。
 *
 * 1:1 复刻 iOS `HomeModel.swift`：
 * - 公开数据按 60 秒新鲜度重读；附近球房另有 3 分钟定位节流。
 * - 所有结果绑定发起时的身份，只采纳最新一次请求。
 */
class HomeModel(
    private val session: SessionStore,
    private val location: LocationProviding,
    private val now: () -> Instant = Instant::now,
    private val skipAutoLoad: Boolean = false,
) {
    data class UiState(
        val leaderboardPhase: HomeSectionPhase = HomeSectionPhase.Idle,
        val leaderboardTopThree: List<LeaderboardItem> = emptyList(),
        val myRanking: LeaderboardItem? = null,
        val eventPhase: HomeSectionPhase = HomeSectionPhase.Idle,
        val topEventNewsInfo: EventNewsItem? = null,
        val livePhase: HomeSectionPhase = HomeSectionPhase.Idle,
        val liveMatches: List<SpectatorMatch> = emptyList(),
        val nearbyPhase: HomeSectionPhase = HomeSectionPhase.Idle,
        val nearbyVenues: List<VenueInfo> = emptyList(),
        val nearbyLocationIssue: HomeLocationIssue? = null,
        val nearbyCoordinate: Coordinate? = null,
        val isNearbyActivated: Boolean = false,
        val isRefreshing: Boolean = false,
        /** 已登录时的常玩球馆奖励状态；读取失败或未登录保持 null（按不可领取处理）。 */
        val favoriteVenueReward: FavoriteVenueRewardStatus? = null,
    ) {
        val isPageLoading: Boolean
            get() = leaderboardPhase.isInitialLoading ||
                eventPhase.isInitialLoading ||
                livePhase.isInitialLoading

        /** 整页错误只由排行榜与赛事共同决定，与小程序的全页状态一致。 */
        val pageFailure: LoadFailure.Feedback?
            get() {
                val lbFailure = (leaderboardPhase as? HomeSectionPhase.Failed)?.failure ?: return null
                if (!eventPhase.isFailed) return null
                return lbFailure.feedback(resource = "首页内容")
            }

        val hasPublicContent: Boolean
            get() = leaderboardTopThree.isNotEmpty() ||
                topEventNewsInfo != null ||
                liveMatches.isNotEmpty() ||
                nearbyVenues.isNotEmpty()

        /** 附近球馆的失败提示，对应模板 `nearbyVenueFeedback`。 */
        val nearbyFeedback: LoadFailure.Feedback?
            get() = when (nearbyLocationIssue) {
                HomeLocationIssue.DENIED -> LoadFailure.Feedback(
                    title = "未开启定位权限",
                    description = "",
                    actionText = "去开启",
                    retryable = true,
                )
                HomeLocationIssue.UNAVAILABLE -> LoadFailure.Feedback(
                    title = "暂时无法获取位置",
                    description = "请检查定位服务后重试",
                    actionText = "重试",
                    retryable = true,
                )
                null -> (nearbyPhase as? HomeSectionPhase.Failed)?.failure?.feedback(resource = "附近球馆")
            }

        val venueEmptyAction: HomeVenueEmptyAction
            get() = HomeRules.venueEmptyAction(favoriteVenueReward)
    }

    private data class IdentityReloadPlan(
        val event: Boolean,
        val live: Boolean,
        val nearby: Boolean,
    )

    private val api = HomeApi(session)
    private val profileApi = ProfileApi(session)
    private val stateLock = Any()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var owner: SessionIdentity? = session.currentIdentity
    private var leaderboardToken: Int = 0
    private var eventToken: Int = 0
    private var liveToken: Int = 0
    private var nearbyToken: Int = 0
    private var rewardToken: Int = 0

    private var leaderboardCancelFlag: AtomicBoolean? = null
    private var eventCancelFlag: AtomicBoolean? = null
    private var liveCancelFlag: AtomicBoolean? = null
    private var nearbyCancelFlag: AtomicBoolean? = null

    private var leaderboardLoadedAt: Instant? = null
    private var eventLoadedAt: Instant? = null
    private var liveLoadedAt: Instant? = null
    private var nearbyAttemptAt: Instant? = null
    private var observedUserDataRevision: Int? = null

    val leaderboardPhase: HomeSectionPhase get() = _state.value.leaderboardPhase
    val leaderboardTopThree: List<LeaderboardItem> get() = _state.value.leaderboardTopThree
    val myRanking: LeaderboardItem? get() = _state.value.myRanking
    val eventPhase: HomeSectionPhase get() = _state.value.eventPhase
    val topEventNewsInfo: EventNewsItem? get() = _state.value.topEventNewsInfo
    val topEventNews: SaiXunCard?
        get() = _state.value.topEventNewsInfo?.let { SaiXunRules.normalizeSaiXunCard(it, now = now()) }
    val livePhase: HomeSectionPhase get() = _state.value.livePhase
    val liveMatches: List<SpectatorMatch> get() = _state.value.liveMatches
    val nearbyPhase: HomeSectionPhase get() = _state.value.nearbyPhase
    val nearbyVenues: List<VenueInfo> get() = _state.value.nearbyVenues
    val nearbyLocationIssue: HomeLocationIssue? get() = _state.value.nearbyLocationIssue
    val nearbyCoordinate: Coordinate? get() = _state.value.nearbyCoordinate
    val isNearbyActivated: Boolean get() = _state.value.isNearbyActivated
    val isRefreshing: Boolean get() = _state.value.isRefreshing
    val favoriteVenueReward: FavoriteVenueRewardStatus? get() = _state.value.favoriteVenueReward

    val isPageLoading: Boolean get() = _state.value.isPageLoading
    val pageFailure: LoadFailure.Feedback? get() = _state.value.pageFailure
    val hasPublicContent: Boolean get() = _state.value.hasPublicContent
    val nearbyFeedback: LoadFailure.Feedback? get() = _state.value.nearbyFeedback
    val venueEmptyAction: HomeVenueEmptyAction get() = _state.value.venueEmptyAction

    fun currentTime(): Instant = now()

    // MARK: - 生命周期

    /**
     * 页面出现：按新鲜度重读公开数据；失败过的区块也在这里重试。
     * 若用户数据版本前进（对局结算或实时更新），作废 60 秒榜单与进行中列表缓存并立即重读。
     */
    suspend fun onAppear(userDataRevision: Int? = null) {
        if (skipAutoLoad) return
        val shouldLoadNearby = synchronized(stateLock) {
            resetForIdentityChangeLocked()
            applyUserDataRevisionLocked(userDataRevision)
            _state.value.isNearbyActivated
        }
        coroutineScope {
            launch { loadLeaderboard(force = false) }
            launch { loadEventNews(force = false) }
            launch { loadLiveMatches(force = false) }
            if (shouldLoadNearby) {
                launch { loadNearby(force = false) }
            }
            launch { loadFavoriteVenueReward() }
        }
    }

    /** 实时推送或对局结算推进用户数据版本：先作废榜单与进行中列表缓存，页面可见时立即重读。 */
    suspend fun handleUserDataRevisionChanged(revision: Int, isVisible: Boolean) {
        if (skipAutoLoad) return
        val plan = synchronized(stateLock) {
            if (!applyUserDataRevisionLocked(revision) || !isVisible) return
            resetForIdentityChangeLocked()
        }
        coroutineScope {
            launch { loadLeaderboard(force = true) }
            launch { loadLiveMatches(force = true) }
            launch { loadFavoriteVenueReward() }
            if (plan?.event == true) {
                launch { loadEventNews(force = true) }
            }
            if (plan?.nearby == true) {
                launch { loadNearby(force = true) }
            }
        }
    }

    /** 下拉刷新：全部强制重读。 */
    suspend fun refresh() {
        val shouldLoadNearby = synchronized(stateLock) {
            resetForIdentityChangeLocked()
            if (_state.value.isRefreshing) return
            _state.value = _state.value.copy(isRefreshing = true)
            _state.value.isNearbyActivated
        }
        try {
            coroutineScope {
                launch { loadLeaderboard(force = true) }
                launch { loadEventNews(force = true) }
                launch { loadLiveMatches(force = true) }
                if (shouldLoadNearby) {
                    launch { loadNearby(force = true) }
                }
                launch { loadFavoriteVenueReward() }
            }
        } finally {
            synchronized(stateLock) {
                _state.value = _state.value.copy(isRefreshing = false)
            }
        }
    }

    /** 登录 / 退出 / 切号后重读与身份相关的区块，并重启仍在初始加载中的公开区块请求。 */
    suspend fun onIdentityChanged() {
        if (skipAutoLoad) return
        val pending = synchronized(stateLock) {
            resetForIdentityChangeLocked()
        } ?: return
        coroutineScope {
            launch { loadLeaderboard(force = true) }
            launch { loadFavoriteVenueReward() }
            if (pending.event) {
                launch { loadEventNews(force = true) }
            }
            if (pending.live) {
                launch { loadLiveMatches(force = true) }
            }
            if (pending.nearby) {
                launch { loadNearby(force = true) }
            }
        }
    }

    suspend fun retryLeaderboard() {
        loadLeaderboard(force = true)
    }

    suspend fun retryEventNews() {
        loadEventNews(force = true)
    }

    suspend fun retryLiveMatches() {
        loadLiveMatches(force = true)
    }

    suspend fun retryNearby() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(isNearbyActivated = true)
        }
        loadNearby(force = true)
    }

    /** 附近球房区块进入可视区域后才开始定位与读取，避免刚打开首页就触发系统定位提示。 */
    suspend fun activateNearby() {
        if (skipAutoLoad) return
        val activatedNow = synchronized(stateLock) {
            if (_state.value.isNearbyActivated) {
                false
            } else {
                _state.value = _state.value.copy(isNearbyActivated = true)
                true
            }
        }
        if (!activatedNow) return
        loadNearby(force = false)
    }

    // MARK: - 读取

    private fun resetForIdentityChangeLocked(): IdentityReloadPlan? {
        val currentIdentity = session.currentIdentity
        if (currentIdentity == owner) return null
        owner = currentIdentity
        observedUserDataRevision = null

        val current = _state.value
        leaderboardToken += 1
        leaderboardLoadedAt = null
        leaderboardCancelFlag = null

        rewardToken += 1

        val shouldReloadEvent = eventToken > 0 && current.eventPhase.isInitialLoading
        if (shouldReloadEvent) {
            eventToken += 1
            eventCancelFlag = null
        }

        val shouldReloadLive = liveToken > 0 && current.livePhase.isInitialLoading
        if (shouldReloadLive) {
            liveToken += 1
            liveCancelFlag = null
        }

        val shouldReloadNearby = nearbyToken > 0 && current.nearbyPhase.isInitialLoading
        if (shouldReloadNearby) {
            nearbyToken += 1
            nearbyCancelFlag = null
            nearbyAttemptAt = null
        }

        _state.value = current.copy(
            leaderboardPhase = HomeSectionPhase.Idle,
            leaderboardTopThree = emptyList(),
            myRanking = null,
            favoriteVenueReward = null,
            eventPhase = if (shouldReloadEvent) HomeSectionPhase.Idle else current.eventPhase,
            livePhase = if (shouldReloadLive) HomeSectionPhase.Idle else current.livePhase,
            nearbyPhase = if (shouldReloadNearby) HomeSectionPhase.Idle else current.nearbyPhase,
        )

        return IdentityReloadPlan(
            event = shouldReloadEvent,
            live = shouldReloadLive,
            nearby = shouldReloadNearby,
        )
    }

    private fun applyUserDataRevisionLocked(revision: Int?): Boolean {
        if (revision == null) return false
        val previous = observedUserDataRevision
        if (previous == null) {
            observedUserDataRevision = revision
            return false
        }
        if (revision == previous) return false
        observedUserDataRevision = revision
        leaderboardLoadedAt = null
        liveLoadedAt = null
        return true
    }

    private suspend fun loadLeaderboard(force: Boolean) {
        val token: Int
        val requestOwner: SessionIdentity?
        val cancelFlag = AtomicBoolean(false)
        synchronized(stateLock) {
            val current = _state.value
            if (!force) {
                if (current.leaderboardPhase == HomeSectionPhase.Loading &&
                    leaderboardCancelFlag?.get() != true
                ) {
                    return
                }
                if (current.leaderboardPhase == HomeSectionPhase.Loaded &&
                    !isExpired(leaderboardLoadedAt, FRESHNESS_MS)
                ) {
                    return
                }
            }
            leaderboardToken += 1
            token = leaderboardToken
            requestOwner = session.currentIdentity
            leaderboardCancelFlag = cancelFlag
            if (current.leaderboardPhase != HomeSectionPhase.Loaded) {
                _state.value = current.copy(leaderboardPhase = HomeSectionPhase.Loading)
            }
        }

        try {
            val summary = api.leaderboardSummary()
            synchronized(stateLock) {
                if (token != leaderboardToken) return
                leaderboardCancelFlag = null
                val current = _state.value
                if (session.currentIdentity != requestOwner) {
                    if (current.leaderboardPhase == HomeSectionPhase.Loading) {
                        _state.value = current.copy(leaderboardPhase = HomeSectionPhase.Idle)
                    }
                    return
                }
                leaderboardLoadedAt = now()
                _state.value = current.copy(
                    leaderboardTopThree = summary.topThree.take(3),
                    myRanking = summary.myRanking,
                    leaderboardPhase = HomeSectionPhase.Loaded,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException) {
                cancelFlag.set(true)
            }
            synchronized(stateLock) {
                if (token != leaderboardToken) {
                    if (error is CancellationException && !coroutineContext.isActive) throw error
                    return
                }
                leaderboardCancelFlag = null
                val current = _state.value
                if (session.currentIdentity != requestOwner) {
                    if (current.leaderboardPhase == HomeSectionPhase.Loading) {
                        _state.value = current.copy(leaderboardPhase = HomeSectionPhase.Idle)
                    }
                    if (error is CancellationException && !coroutineContext.isActive) throw error
                    return
                }
                if (isCancellation(error)) {
                    if (current.leaderboardPhase == HomeSectionPhase.Loading) {
                        _state.value = current.copy(leaderboardPhase = HomeSectionPhase.Idle)
                    }
                    if (error is CancellationException && !coroutineContext.isActive) throw error
                    return
                }
                _state.value = current.copy(leaderboardPhase = HomeSectionPhase.Failed(LoadFailure(error)))
            }
        }
    }

    private suspend fun loadEventNews(force: Boolean) {
        val token: Int
        val requestOwner: SessionIdentity?
        val cancelFlag = AtomicBoolean(false)
        synchronized(stateLock) {
            val current = _state.value
            if (!force) {
                if (current.eventPhase == HomeSectionPhase.Loading &&
                    eventCancelFlag?.get() != true
                ) {
                    return
                }
                if (current.eventPhase == HomeSectionPhase.Loaded &&
                    !isExpired(eventLoadedAt, FRESHNESS_MS)
                ) {
                    return
                }
            }
            eventToken += 1
            token = eventToken
            requestOwner = session.currentIdentity
            eventCancelFlag = cancelFlag
            if (current.eventPhase != HomeSectionPhase.Loaded) {
                _state.value = current.copy(eventPhase = HomeSectionPhase.Loading)
            }
        }

        try {
            val item = api.topEventNews()
            synchronized(stateLock) {
                if (token != eventToken) return
                eventCancelFlag = null
                val current = _state.value
                if (session.currentIdentity != requestOwner) {
                    if (current.eventPhase == HomeSectionPhase.Loading) {
                        _state.value = current.copy(eventPhase = HomeSectionPhase.Idle)
                    }
                    return
                }
                eventLoadedAt = now()
                _state.value = current.copy(
                    topEventNewsInfo = item,
                    eventPhase = HomeSectionPhase.Loaded,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException) {
                cancelFlag.set(true)
            }
            synchronized(stateLock) {
                if (token != eventToken) {
                    if (error is CancellationException && !coroutineContext.isActive) throw error
                    return
                }
                eventCancelFlag = null
                val current = _state.value
                if (session.currentIdentity != requestOwner) {
                    if (current.eventPhase == HomeSectionPhase.Loading) {
                        _state.value = current.copy(eventPhase = HomeSectionPhase.Idle)
                    }
                    if (error is CancellationException && !coroutineContext.isActive) throw error
                    return
                }
                if (isCancellation(error)) {
                    if (current.eventPhase == HomeSectionPhase.Loading) {
                        _state.value = current.copy(eventPhase = HomeSectionPhase.Idle)
                    }
                    if (error is CancellationException && !coroutineContext.isActive) throw error
                    return
                }
                _state.value = current.copy(eventPhase = HomeSectionPhase.Failed(LoadFailure(error)))
            }
        }
    }

    private suspend fun loadLiveMatches(force: Boolean) {
        val token: Int
        val requestOwner: SessionIdentity?
        val cancelFlag = AtomicBoolean(false)
        synchronized(stateLock) {
            val current = _state.value
            if (!force) {
                if (current.livePhase == HomeSectionPhase.Loading &&
                    liveCancelFlag?.get() != true
                ) {
                    return
                }
                if (current.livePhase == HomeSectionPhase.Loaded &&
                    !isExpired(liveLoadedAt, FRESHNESS_MS)
                ) {
                    return
                }
            }
            liveToken += 1
            token = liveToken
            requestOwner = session.currentIdentity
            liveCancelFlag = cancelFlag
            if (current.livePhase != HomeSectionPhase.Loaded) {
                _state.value = current.copy(livePhase = HomeSectionPhase.Loading)
            }
        }

        try {
            val items = api.livePreview()
            synchronized(stateLock) {
                if (token != liveToken) return
                liveCancelFlag = null
                val current = _state.value
                if (session.currentIdentity != requestOwner) {
                    if (current.livePhase == HomeSectionPhase.Loading) {
                        _state.value = current.copy(livePhase = HomeSectionPhase.Idle)
                    }
                    return
                }
                liveLoadedAt = now()
                _state.value = current.copy(
                    liveMatches = items,
                    livePhase = HomeSectionPhase.Loaded,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException) {
                cancelFlag.set(true)
            }
            synchronized(stateLock) {
                if (token != liveToken) {
                    if (error is CancellationException && !coroutineContext.isActive) throw error
                    return
                }
                liveCancelFlag = null
                val current = _state.value
                if (session.currentIdentity != requestOwner) {
                    if (current.livePhase == HomeSectionPhase.Loading) {
                        _state.value = current.copy(livePhase = HomeSectionPhase.Idle)
                    }
                    if (error is CancellationException && !coroutineContext.isActive) throw error
                    return
                }
                if (isCancellation(error)) {
                    if (current.livePhase == HomeSectionPhase.Loading) {
                        _state.value = current.copy(livePhase = HomeSectionPhase.Idle)
                    }
                    if (error is CancellationException && !coroutineContext.isActive) throw error
                    return
                }
                // 失败时保留上一次的列表，只在区块内提示。
                _state.value = current.copy(livePhase = HomeSectionPhase.Failed(LoadFailure(error)))
            }
        }
    }

    /** 常玩球馆奖励独立读取：只影响空态文案，失败不改变其它区块。 */
    private suspend fun loadFavoriteVenueReward() {
        val token: Int
        val requestOwner: SessionIdentity?
        synchronized(stateLock) {
            val identity = session.currentIdentity
            if (identity == null) {
                rewardToken += 1
                _state.value = _state.value.copy(favoriteVenueReward = null)
                return
            }
            rewardToken += 1
            token = rewardToken
            requestOwner = identity
        }

        try {
            val overview = profileApi.overview()
            synchronized(stateLock) {
                if (token != rewardToken || session.currentIdentity != requestOwner) return
                _state.value = _state.value.copy(favoriteVenueReward = overview.availableFavoriteVenueReward)
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) throw error
            synchronized(stateLock) {
                if (token != rewardToken || session.currentIdentity != requestOwner) return
                _state.value = _state.value.copy(favoriteVenueReward = null)
            }
        }
    }

    private suspend fun loadNearby(force: Boolean) {
        val token: Int
        val requestOwner: SessionIdentity?
        val cancelFlag = AtomicBoolean(false)
        synchronized(stateLock) {
            val current = _state.value
            if (!force) {
                val isCancelledInFlight = current.nearbyPhase == HomeSectionPhase.Loading &&
                    nearbyCancelFlag?.get() == true
                if (current.nearbyPhase == HomeSectionPhase.Loading && !isCancelledInFlight) {
                    return
                }
                if (!isCancelledInFlight &&
                    !HomeRules.shouldReloadNearby(force = false, lastAttemptAt = nearbyAttemptAt, now = now())
                ) {
                    return
                }
            }
            nearbyAttemptAt = now()
            nearbyToken += 1
            token = nearbyToken
            requestOwner = session.currentIdentity
            nearbyCancelFlag = cancelFlag
            _state.value = current.copy(
                nearbyPhase = HomeSectionPhase.Loading,
                nearbyLocationIssue = null,
            )
        }

        try {
            val coordinate = location.currentLocation()
            val params = synchronized(stateLock) {
                if (token != nearbyToken) return
                val current = _state.value
                if (session.currentIdentity != requestOwner) {
                    nearbyCancelFlag = null
                    if (current.nearbyPhase == HomeSectionPhase.Loading) {
                        _state.value = current.copy(nearbyPhase = HomeSectionPhase.Idle)
                    }
                    if (current.nearbyVenues.isEmpty()) nearbyAttemptAt = null
                    return
                }
                val resolvedParams = HomeRules.nearbyVenueParams(coordinate)
                if (resolvedParams == null) {
                    nearbyCancelFlag = null
                    _state.value = current.copy(
                        nearbyCoordinate = null,
                        nearbyLocationIssue = HomeLocationIssue.UNAVAILABLE,
                        nearbyPhase = HomeSectionPhase.Loaded,
                    )
                    return
                }
                _state.value = current.copy(nearbyCoordinate = coordinate)
                resolvedParams
            }

            val venues = api.nearbyVenues(params)
            synchronized(stateLock) {
                if (token != nearbyToken) return
                nearbyCancelFlag = null
                val current = _state.value
                if (session.currentIdentity != requestOwner) {
                    if (current.nearbyPhase == HomeSectionPhase.Loading) {
                        _state.value = current.copy(nearbyPhase = HomeSectionPhase.Idle)
                    }
                    if (current.nearbyVenues.isEmpty()) nearbyAttemptAt = null
                    return
                }
                _state.value = current.copy(
                    nearbyVenues = venues,
                    nearbyPhase = HomeSectionPhase.Loaded,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException) {
                cancelFlag.set(true)
            }
            synchronized(stateLock) {
                if (token != nearbyToken) {
                    if (error is CancellationException && !coroutineContext.isActive) throw error
                    return
                }
                nearbyCancelFlag = null
                val current = _state.value
                if (session.currentIdentity != requestOwner) {
                    if (current.nearbyPhase == HomeSectionPhase.Loading) {
                        _state.value = current.copy(nearbyPhase = HomeSectionPhase.Idle)
                    }
                    if (current.nearbyVenues.isEmpty()) nearbyAttemptAt = null
                    if (error is CancellationException && !coroutineContext.isActive) throw error
                    return
                }
                if (error is LocationError) {
                    val issue = if (error == LocationError.Denied) {
                        HomeLocationIssue.DENIED
                    } else {
                        HomeLocationIssue.UNAVAILABLE
                    }
                    _state.value = current.copy(
                        nearbyLocationIssue = issue,
                        nearbyPhase = HomeSectionPhase.Loaded,
                    )
                    return
                }
                if (isCancellation(error)) {
                    _state.value = current.copy(
                        nearbyPhase = if (current.nearbyVenues.isEmpty()) HomeSectionPhase.Idle else HomeSectionPhase.Loaded,
                    )
                    if (current.nearbyVenues.isEmpty()) nearbyAttemptAt = null
                    if (error is CancellationException && !coroutineContext.isActive) throw error
                    return
                }
                _state.value = current.copy(nearbyPhase = HomeSectionPhase.Failed(LoadFailure(error)))
            }
        }
    }

    private fun isExpired(loadedAt: Instant?, maxAgeMs: Long): Boolean {
        if (loadedAt == null) return true
        return Duration.between(loadedAt, now()).toMillis() >= maxAgeMs
    }

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }

    companion object {
        /** 与小程序公共读取 TTL 一致（60 秒）。 */
        const val FRESHNESS_MS: Long = 60_000L

        /** 供单元测试与亮/暗快照直接注入稳定状态，不会发起网络或定位请求。 */
        fun preloaded(
            session: SessionStore,
            location: LocationProviding,
            leaderboardPhase: HomeSectionPhase = HomeSectionPhase.Loaded,
            leaderboardTopThree: List<LeaderboardItem> = emptyList(),
            myRanking: LeaderboardItem? = null,
            eventPhase: HomeSectionPhase = HomeSectionPhase.Loaded,
            topEventNewsInfo: EventNewsItem? = null,
            livePhase: HomeSectionPhase = HomeSectionPhase.Loaded,
            liveMatches: List<SpectatorMatch> = emptyList(),
            nearbyPhase: HomeSectionPhase = HomeSectionPhase.Loaded,
            nearbyVenues: List<VenueInfo> = emptyList(),
            nearbyLocationIssue: HomeLocationIssue? = null,
            nearbyCoordinate: Coordinate? = null,
            isNearbyActivated: Boolean = true,
            favoriteVenueReward: FavoriteVenueRewardStatus? = null,
            now: () -> Instant = Instant::now,
        ): HomeModel = HomeModel(
            session = session,
            location = location,
            now = now,
            skipAutoLoad = true,
        ).apply {
            _state.value = UiState(
                leaderboardPhase = leaderboardPhase,
                leaderboardTopThree = leaderboardTopThree.take(3),
                myRanking = myRanking,
                eventPhase = eventPhase,
                topEventNewsInfo = topEventNewsInfo,
                livePhase = livePhase,
                liveMatches = liveMatches,
                nearbyPhase = nearbyPhase,
                nearbyVenues = nearbyVenues,
                nearbyLocationIssue = nearbyLocationIssue,
                nearbyCoordinate = nearbyCoordinate,
                isNearbyActivated = isNearbyActivated,
                favoriteVenueReward = favoriteVenueReward,
            )
        }
    }
}
