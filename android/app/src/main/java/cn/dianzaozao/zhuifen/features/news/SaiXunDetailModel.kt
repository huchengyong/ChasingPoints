package cn.dianzaozao.zhuifen.features.news

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/** 赛事详情的展示数据：赛事头部、赛程分栏与冠军，逐条对应 `subPages/tournament/detail.vue` 的 `normalizeEventView`。 */
data class SaiXunDetail(
    val card: SaiXunCard,
    val dateText: String,
    val timeText: String,
    val showTime: Boolean,
    val regionText: String,
    val rounds: List<SaiXunRound>,
    val visibleMatchCount: Int,
    val scheduleTabs: List<SaiXunScheduleTab>,
    val champion: SaiXunChampion?,
)

object SaiXunDetailRules {
    /** 赛讯缺字段时沿用赛事实体：名称、封面、地点与日期都以赛事数据补齐。 */
    fun build(
        view: EventNewsView,
        now: Instant,
        zoneId: ZoneId = SaiXunCalendar.localZoneId,
    ): SaiXunDetail? {
        val event = view.eventNews ?: return null
        val tournament = view.tournament

        val merged = EventNewsItem(
            id = event.id,
            title = event.title,
            sourceType = event.sourceType,
            sourceName = event.sourceName,
            sourceUrl = event.sourceUrl,
            coverImage = nonEmpty(event.coverImage) ?: nonEmpty(tournament?.coverImage) ?: "",
            summary = event.summary,
            content = event.content,
            description = event.description,
            tournamentId = event.tournamentId,
            tournamentName = nonEmpty(event.tournamentName)
                ?: nonEmpty(tournament?.name)
                ?: nonEmpty(event.title)
                ?: "",
            gameType = event.gameType,
            country = SaiXunRules.localizeCountryName(
                nonEmpty(event.country) ?: nonEmpty(tournament?.country) ?: "",
            ),
            city = nonEmpty(event.city) ?: nonEmpty(tournament?.city) ?: "",
            venue = nonEmpty(event.venue) ?: nonEmpty(tournament?.venueName) ?: "",
            startDate = nonEmpty(event.startDate) ?: nonEmpty(tournament?.startDate) ?: "",
            endDate = nonEmpty(event.endDate) ?: nonEmpty(tournament?.endDate) ?: "",
            startTime = nonEmpty(event.startTime) ?: nonEmpty(tournament?.startTime),
            endTime = nonEmpty(event.endTime) ?: nonEmpty(tournament?.endTime),
            status = event.status,
            currentRoundText = event.currentRoundText,
            latestResultText = event.latestResultText,
            matchCount = view.matches.size,
            sortTime = event.sortTime,
            published = event.published,
            publishedAt = event.publishedAt,
            createdAt = event.createdAt,
            updatedAt = event.updatedAt,
        )

        val card = SaiXunRules.normalizeSaiXunCard(merged, now = now, zoneId = zoneId)
        val rounds = SaiXunRules.buildSaiXunDetailRounds(view.matches, now = now, zoneId = zoneId)
        val visibleMatchCount = rounds.sumOf { it.matches.size }
        return SaiXunDetail(
            card = card,
            dateText = SaiXunRules.formatEventDateRange(merged.startDate, merged.endDate, zoneId = zoneId),
            timeText = SaiXunRules.formatEventTimeRange(
                merged.startTime,
                merged.endTime,
                now = now,
                zoneId = zoneId,
            ),
            showTime = SaiXunText.trimmed(merged.startTime).isNotEmpty() ||
                SaiXunText.trimmed(merged.endTime).isNotEmpty(),
            regionText = SaiXunRules.buildEventRegionText(merged),
            rounds = rounds,
            visibleMatchCount = visibleMatchCount,
            scheduleTabs = SaiXunRules.buildSaiXunScheduleTabs(rounds),
            champion = SaiXunRules.resolveSaiXunChampion(rounds),
        )
    }

    private fun nonEmpty(value: String?): String? {
        val text = SaiXunText.trimmed(value)
        return text.ifEmpty { null }
    }
}

/** 赛事详情页面快照状态。 */
data class SaiXunDetailUiState(
    val phase: SaiXunDetailModel.Phase = SaiXunDetailModel.Phase.Idle,
    val detail: SaiXunDetail? = null,
    val isRefreshing: Boolean = false,
    /** 已有数据时刷新失败的提示；内容保持不变。 */
    val refreshError: String? = null,
    val selectedScheduleTabKey: String = "",
    val scheduleRenderLimit: Int = SaiXunRules.SCHEDULE_PAGE_SIZE,
) {
    val isLive: Boolean
        get() = detail?.card?.statusTone == SaiXunStatusTone.LIVE

    val showScheduleTabs: Boolean
        get() = SaiXunRules.shouldShowScheduleTabs(detail?.scheduleTabs.orEmpty())

    /** 定时重渲染后保留用户手动选择的栏目；单栏赛事隐藏切换条并直接展示非空栏。 */
    val activeScheduleTab: SaiXunScheduleTab
        get() = SaiXunRules.resolveEffectiveScheduleTab(
            tabs = detail?.scheduleTabs.orEmpty(),
            selectedKey = selectedScheduleTabKey,
        )

    val visibleDays: List<SaiXunScheduleDay>
        get() = SaiXunRules.buildSaiXunScheduleDays(
            matches = activeScheduleTab.matches,
            limit = scheduleRenderLimit,
        )

    val hasMoreScheduleMatches: Boolean
        get() = activeScheduleTab.matches.size > scheduleRenderLimit
}

/**
 * 赛事详情状态管理。
 *
 * - 访客可读；只采纳最新一次请求，退出或切号后的迟到结果不得改动状态。
 * - 定时刷新只重算展示（开赛时间、进行中状态），不重新请求；进行中的赛事才需要。
 */
class SaiXunDetailModel(
    private val session: SessionStore,
    private val eventId: Long,
    private val now: () -> Instant = Instant::now,
    private val zoneId: () -> ZoneId = { SaiXunCalendar.localZoneId },
    private val intervalMs: Long = AUTO_REFRESH_INTERVAL_MS,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    internal val skipAutoRefresh: Boolean = false,
    private val skipPreloadedAutoLoad: Boolean = false,
) {
    sealed interface Phase {
        data object Idle : Phase
        data object Loading : Phase
        data object Loaded : Phase
        data class Failed(val failure: LoadFailure) : Phase
    }

    private val api = EventNewsApi(session)
    private var payload: EventNewsView? = null
    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0

    /** 最近一次重算展示的时刻，供测试观察定时刷新。 */
    var lastRenderedAt: Instant? = null
        private set

    private val _state = MutableStateFlow(SaiXunDetailUiState())
    val state: StateFlow<SaiXunDetailUiState> = _state.asStateFlow()

    val phase: Phase get() = _state.value.phase
    val detail: SaiXunDetail? get() = _state.value.detail
    val isRefreshing: Boolean get() = _state.value.isRefreshing
    val refreshError: String? get() = _state.value.refreshError
    val selectedScheduleTabKey: String get() = _state.value.selectedScheduleTabKey
    val scheduleRenderLimit: Int get() = _state.value.scheduleRenderLimit

    val isLive: Boolean get() = _state.value.isLive
    val showScheduleTabs: Boolean get() = _state.value.showScheduleTabs
    val activeScheduleTab: SaiXunScheduleTab get() = _state.value.activeScheduleTab
    val visibleDays: List<SaiXunScheduleDay> get() = _state.value.visibleDays
    val hasMoreScheduleMatches: Boolean get() = _state.value.hasMoreScheduleMatches

    /** 身份变化时清空内容；在途请求因令牌失效而被丢弃。 */
    fun syncIdentity() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        payload = null
        lastRenderedAt = null
        _state.value = SaiXunDetailUiState()
    }

    suspend fun loadIfNeeded() {
        syncIdentity()
        if (skipPreloadedAutoLoad && _state.value.phase != Phase.Idle) return
        if (_state.value.phase != Phase.Idle) return
        fetch()
    }

    suspend fun refresh() {
        syncIdentity()
        if (_state.value.isRefreshing) return
        fetch()
    }

    suspend fun retry() {
        syncIdentity()
        fetch()
    }

    suspend fun reloadForIdentityChange() {
        syncIdentity()
        fetch()
    }

    fun selectScheduleTab(key: String) {
        if (key == activeScheduleTab.key) return
        _state.value = _state.value.copy(
            selectedScheduleTabKey = key,
            scheduleRenderLimit = SaiXunRules.SCHEDULE_PAGE_SIZE,
        )
    }

    fun showMoreScheduleMatches() {
        val current = _state.value
        if (!current.hasMoreScheduleMatches) return
        _state.value = current.copy(
            scheduleRenderLimit = current.scheduleRenderLimit + SaiXunRules.SCHEDULE_PAGE_SIZE,
        )
    }

    /** 页面重新出现时按当前时间重算展示，对应小程序 `onShow` 里的 `renderEventView(Date.now())`。 */
    fun refreshDisplay() {
        render(at = now())
    }

    /** 进行中的赛事每 30 秒按当前时间重算一次展示；页面离开（任务取消）或不再进行中即停止。 */
    suspend fun runAutoRefresh() {
        if (skipAutoRefresh) return
        while (coroutineContext.isActive) {
            if (!isLive) return
            try {
                sleep(intervalMs)
            } catch (_: CancellationException) {
                return
            } catch (_: Throwable) {
                return
            }
            if (!coroutineContext.isActive || !isLive) return
            render(at = now())
        }
    }

    private suspend fun fetch() {
        if (eventId <= 0L) {
            _state.value = _state.value.copy(
                phase = Phase.Failed(
                    LoadFailure(
                        category = LoadFailure.Category.NOT_FOUND,
                        message = "未找到该赛讯，请返回赛事列表后重试。",
                    ),
                ),
            )
            return
        }

        requestToken += 1
        val token = requestToken
        val requestOwner = session.currentIdentity
        val current = _state.value
        _state.value = if (current.detail == null) {
            current.copy(phase = Phase.Loading, refreshError = null)
        } else {
            current.copy(isRefreshing = true, refreshError = null)
        }

        try {
            val view = api.view(eventId = eventId)
            if (token != requestToken || session.currentIdentity != requestOwner) return
            val picked = view.pickedPayload
            val renderedAt = now()
            val built = picked?.let { SaiXunDetailRules.build(it, now = renderedAt, zoneId = zoneId()) }
            if (picked == null || built == null) {
                applyFailure(
                    LoadFailure(
                        category = LoadFailure.Category.NOT_FOUND,
                        message = "赛事数据不存在或已下线",
                    ),
                )
                return
            }
            payload = picked
            lastRenderedAt = renderedAt
            _state.value = _state.value.copy(
                detail = built,
                phase = Phase.Loaded,
                isRefreshing = false,
            )
        } catch (error: CancellationException) {
            if (token == requestToken && session.currentIdentity == requestOwner) {
                val latest = _state.value
                _state.value = latest.copy(
                    isRefreshing = false,
                    phase = if (latest.detail == null) Phase.Idle else latest.phase,
                )
            }
            throw error
        } catch (error: Throwable) {
            if (token != requestToken || session.currentIdentity != requestOwner) return
            val latest = _state.value
            if (error is ApiError && error.kind == ApiError.Kind.CANCELED) {
                _state.value = latest.copy(
                    isRefreshing = false,
                    phase = if (latest.detail == null) Phase.Idle else latest.phase,
                )
                return
            }
            applyFailure(LoadFailure(error))
        }
    }

    private fun render(at: Instant) {
        val currentPayload = payload ?: return
        val rebuilt = SaiXunDetailRules.build(currentPayload, now = at, zoneId = zoneId()) ?: return
        lastRenderedAt = at
        _state.value = _state.value.copy(detail = rebuilt)
    }

    private fun applyFailure(failure: LoadFailure) {
        val latest = _state.value
        _state.value = if (latest.detail == null) {
            latest.copy(
                phase = Phase.Failed(failure),
                isRefreshing = false,
            )
        } else {
            latest.copy(
                refreshError = failure.message,
                isRefreshing = false,
            )
        }
    }

    companion object {
        /** 小程序 `setInterval(..., 30 * 1000)`。 */
        const val AUTO_REFRESH_INTERVAL_MS: Long = 30_000L

        /** 供快照测试与预览直接注入赛事详情，自动跳过网络拉取与定时循环。 */
        fun preloaded(
            session: SessionStore,
            eventId: Long,
            view: EventNewsView? = null,
            failure: LoadFailure? = null,
            selectedScheduleTabKey: String = "",
            refreshError: String? = null,
            now: Instant = Instant.now(),
            zoneId: ZoneId = SaiXunCalendar.localZoneId,
        ): SaiXunDetailModel {
            val model = SaiXunDetailModel(
                session = session,
                eventId = eventId,
                now = { now },
                zoneId = { zoneId },
                skipAutoRefresh = true,
                skipPreloadedAutoLoad = true,
            )
            val built = view?.pickedPayload?.let { SaiXunDetailRules.build(it, now = now, zoneId = zoneId) }
            val resolvedPhase = when {
                built != null -> Phase.Loaded
                failure != null -> Phase.Failed(failure)
                else -> Phase.Idle
            }
            model.payload = view?.pickedPayload
            model.lastRenderedAt = if (built != null) now else null
            model._state.value = SaiXunDetailUiState(
                phase = resolvedPhase,
                detail = built,
                refreshError = refreshError,
                selectedScheduleTabKey = selectedScheduleTabKey,
            )
            return model
        }
    }
}
