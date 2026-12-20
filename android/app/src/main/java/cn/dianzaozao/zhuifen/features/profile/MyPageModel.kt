package cn.dianzaozao.zhuifen.features.profile

import android.content.Context
import android.content.SharedPreferences
import cn.dianzaozao.zhuifen.core.domain.GameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.domain.MemberIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.ResourceLoader
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 悬浮常玩球馆奖励的「稍后提醒」截止时间存储，按账号和状态隔离。 */
interface FloatRewardSnoozeStore {
    fun readUntilEpochMs(key: String): Long?
    fun writeUntilEpochMs(key: String, epochMs: Long)
    fun remove(key: String)
}

class InMemoryFloatRewardSnoozeStore : FloatRewardSnoozeStore {
    private val store = ConcurrentHashMap<String, Long>()

    override fun readUntilEpochMs(key: String): Long? = store[key]

    override fun writeUntilEpochMs(key: String, epochMs: Long) {
        store[key] = epochMs
    }

    override fun remove(key: String) {
        store.remove(key)
    }

    fun containsKey(key: String): Boolean = store.containsKey(key)
}

class SharedPreferencesFloatRewardSnoozeStore(
    private val preferences: SharedPreferences,
) : FloatRewardSnoozeStore {

    constructor(
        context: Context,
        prefsName: String = PREFS_NAME,
    ) : this(
        (context.applicationContext ?: context).getSharedPreferences(prefsName, Context.MODE_PRIVATE),
    )

    override fun readUntilEpochMs(key: String): Long? =
        if (preferences.contains(key)) preferences.getLong(key, 0L) else null

    override fun writeUntilEpochMs(key: String, epochMs: Long) {
        preferences.edit().putLong(key, epochMs).apply()
    }

    override fun remove(key: String) {
        preferences.edit().remove(key).apply()
    }

    companion object {
        const val PREFS_NAME = "chasing_points_float_reward_snooze"
    }
}

/**
 * 「我的」页的读取与展示状态，1:1 复刻 iOS `MyPageModel.swift`。
 * 概览与段位各自独立读取，互不阻塞。
 */
class MyPageModel(
    private val session: SessionStore,
    private val preference: GameTypePreferenceStore,
    private val snoozeStore: FloatRewardSnoozeStore = InMemoryFloatRewardSnoozeStore(),
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    enum class CareerState {
        LOADING,
        READY,
        EMPTY,
        ERROR,
    }

    private val api = ProfileApi(session)

    val overview: ResourceLoader<UserOverview> = ResourceLoader(
        session = session,
        nowMs = nowMs,
        load = { api.overview() },
    )

    val ranks: ResourceLoader<RankInfoMap> = ResourceLoader(
        session = session,
        nowMs = nowMs,
        load = { api.rankInfos() },
    )

    /** 页内临时切换的球种；0 表示跟随默认。 */
    private val _selectedRankGameType = MutableStateFlow(0)
    val selectedRankGameTypeFlow: StateFlow<Int> = _selectedRankGameType.asStateFlow()
    var selectedRankGameType: Int
        get() = _selectedRankGameType.value
        set(value) {
            _selectedRankGameType.value = value
        }

    private val _preferredGameType = MutableStateFlow(0)
    val preferredGameTypeFlow: StateFlow<Int> = _preferredGameType.asStateFlow()
    val preferredGameType: Int
        get() = _preferredGameType.value

    private val _floatRewardVisible = MutableStateFlow(false)
    val floatRewardVisibleFlow: StateFlow<Boolean> = _floatRewardVisible.asStateFlow()
    val floatRewardVisible: Boolean
        get() = _floatRewardVisible.value

    private var rankPreferenceOwnerId: Long = 0L
    private var observedUserDataRevision: Int? = null

    init {
        val ownerId = session.currentIdentity?.userId ?: 0L
        rankPreferenceOwnerId = ownerId
        _preferredGameType.value = preference.read(userId = ownerId)
    }

    /**
     * 页面出现：同步常用球种偏好；已登录时按新鲜度读取概览与段位。
     * 若用户数据版本前进（如刚结束对局或收到实时更新），作废 60 秒缓存立即重读。
     */
    suspend fun onAppear(userDataRevision: Int? = null) {
        syncRankGamePreference()
        applyUserDataRevisionIfNeeded(userDataRevision)
        if (session.currentIdentity == null) {
            resetForGuest()
            return
        }
        loadHomepage()
    }

    /** 实时推送或对局结算推进用户数据版本：先作废缓存，页面可见时立即重读。 */
    suspend fun handleUserDataRevisionChanged(revision: Int, isVisible: Boolean) {
        if (!applyUserDataRevisionIfNeeded(revision) || !isVisible) return
        if (session.currentIdentity == null) return
        loadHomepage()
    }

    /** 下拉刷新：两个资源都强制刷新。 */
    suspend fun refresh() {
        if (session.currentIdentity == null) {
            resetForGuest()
            return
        }
        coroutineScope {
            val overviewRefresh = async {
                overview.refresh()
                syncFloatRewardVisibility()
            }
            val rankRefresh = async {
                ranks.refresh()
            }
            overviewRefresh.await()
            rankRefresh.await()
        }
        syncFloatRewardVisibility()
    }

    /** 身份变化：清空页内状态并重新同步偏好。 */
    suspend fun onIdentityChanged() {
        overview.syncIdentity()
        ranks.syncIdentity()
        _selectedRankGameType.value = 0
        _floatRewardVisible.value = false
        observedUserDataRevision = null
        syncRankGamePreference()
        if (session.currentIdentity == null) return
        loadHomepage()
    }

    /** 在段位卡里选定常用球种（与设置页共用同一偏好）。 */
    fun pickPreferredGameType(gameType: Int) {
        _preferredGameType.value = preference.save(
            userId = session.currentIdentity?.userId ?: 0L,
            gameType = gameType,
        )
        _selectedRankGameType.value = 0
    }

    /** 关闭悬浮奖励入口：按当前状态记 3 天稍后提醒。 */
    fun snoozeFloatReward() {
        val status = overview.value?.availableFavoriteVenueReward ?: return
        val userId = session.currentIdentity?.userId ?: return
        if (userId <= 0L) return
        val deadline = FavoriteVenueReward.snoozeUntil(from = currentInstant())
        snoozeStore.writeUntilEpochMs(
            key = FavoriteVenueReward.floatSnoozeKey(userId = userId, status = status.status),
            epochMs = deadline.toEpochMilli(),
        )
        _floatRewardVisible.value = false
    }

    // 推导出的展示值（供单测直接读取，也供 Compose 基于订阅快照调用同类计算）

    val rankGameView: RankGameTypeView
        get() = computeRankGameView(
            preferredGameType = _preferredGameType.value,
            ranksMap = ranks.value.orEmpty(),
        )

    val currentRankGameType: Int
        get() = computeCurrentRankGameType(
            rankGameView = rankGameView,
            selectedRankGameType = _selectedRankGameType.value,
        )

    val showRankGamePicker: Boolean
        get() = ranks.value != null && rankGameView.needsPick

    val rankCard: RankCardView
        get() = UserHomepageRules.rankCard(ranks.value?.get(currentRankGameType))

    val isRankSkeleton: Boolean
        get() = ranks.value == null && ranks.isLoading

    val memberIdentity: MemberIdentity
        get() = computeMemberIdentity(
            isLoggedIn = session.currentIdentity != null,
            overviewState = overview.state.value,
            ranksState = ranks.state.value,
            currentRankGameType = currentRankGameType,
        )

    val profileLevelText: String
        get() = computeProfileLevelText(
            overviewState = overview.state.value,
            identity = memberIdentity,
        )

    val reputationChip: ReputationChip
        get() = computeReputationChip(overview.state.value)

    val careerState: CareerState
        get() = computeCareerState(overview.state.value)

    val coreMetrics: List<CoreMetric>
        get() = computeCoreMetrics(overview.state.value)

    val memberEntry: MemberEntry
        get() = computeMemberEntry(overview.state.value)

    val compactRewardEntry: CompactRewardEntry
        get() = UserHomepageRules.compactRewardEntry(overview.value?.availableFavoriteVenueReward)

    val vitalitySummaryText: String
        get() = computeVitalitySummaryText(overview.state.value)

    val vitalitySummarySub: String
        get() = computeVitalitySummarySub(overview.state.value)

    val chaseSummaryText: String
        get() = computeChaseSummaryText(overview.state.value)

    val chaseSummarySub: String
        get() = computeChaseSummarySub(overview.state.value)

    internal fun computeRankGameView(
        preferredGameType: Int,
        ranksMap: RankInfoMap,
    ): RankGameTypeView = UserHomepageRules.rankGameTypeView(
        preferredGameType = preferredGameType,
        rankInfoMap = ranksMap,
    )

    internal fun computeCurrentRankGameType(
        rankGameView: RankGameTypeView,
        selectedRankGameType: Int,
    ): Int = if (rankGameView.tabs.any { it.value == selectedRankGameType }) {
        selectedRankGameType
    } else {
        rankGameView.primaryGameType
    }

    internal fun computeMemberIdentity(
        isLoggedIn: Boolean,
        overviewState: ResourceLoader.State<UserOverview>,
        ranksState: ResourceLoader.State<RankInfoMap>,
        currentRankGameType: Int,
    ): MemberIdentity = UserHomepageRules.selfMemberIdentity(
        isLoggedIn = isLoggedIn,
        memberStatus = overviewState.value?.availableMemberStatus,
        rankInfo = ranksState.value?.get(currentRankGameType),
        rankLoading = ranksState.isLoading && ranksState.value == null,
        now = currentInstant(),
    )

    internal fun computeProfileLevelText(
        overviewState: ResourceLoader.State<UserOverview>,
        identity: MemberIdentity,
    ): String = UserHomepageRules.profileLevelText(
        memberStatus = overviewState.value?.availableMemberStatus,
        identity = identity,
        isLoading = isOverviewLoading(overviewState),
        now = currentInstant(),
    )

    internal fun computeReputationChip(
        overviewState: ResourceLoader.State<UserOverview>,
    ): ReputationChip = UserHomepageRules.reputationChip(
        reputation = overviewState.value?.availableReputation,
        isLoading = isOverviewLoading(overviewState),
    )

    internal fun computeCareerState(
        overviewState: ResourceLoader.State<UserOverview>,
    ): CareerState {
        val stats = overviewState.value?.availableStats
        if (stats != null) {
            return if (stats.totalMatches > 0) CareerState.READY else CareerState.EMPTY
        }
        return when (overviewState.phase) {
            is ResourceLoader.Phase.Failed,
            is ResourceLoader.Phase.Loaded,
            -> CareerState.ERROR
            is ResourceLoader.Phase.Idle,
            is ResourceLoader.Phase.Loading,
            -> CareerState.LOADING
        }
    }

    internal fun computeCoreMetrics(
        overviewState: ResourceLoader.State<UserOverview>,
    ): List<CoreMetric> {
        val stats = overviewState.value?.availableStats
        return UserHomepageRules.coreMetrics(stats = stats, isLoading = stats == null)
    }

    internal fun computeMemberEntry(
        overviewState: ResourceLoader.State<UserOverview>,
    ): MemberEntry = UserHomepageRules.memberEntry(
        memberStatus = overviewState.value?.availableMemberStatus,
        now = currentInstant(),
    )

    internal fun computeVitalitySummaryText(
        overviewState: ResourceLoader.State<UserOverview>,
    ): String {
        val vitality = overviewState.value?.vitality
            ?: return if (isOverviewLoading(overviewState)) "同步中" else "--"
        return "${vitality.currentVitality} / ${vitality.maxVitality}"
    }

    internal fun computeVitalitySummarySub(
        overviewState: ResourceLoader.State<UserOverview>,
    ): String {
        val vitality = overviewState.value?.vitality ?: return ""
        if (vitality.availableReviveCards > 0) {
            return "可用复活卡 ${vitality.availableReviveCards} 张"
        }
        return if (vitality.checkinTodayDone) {
            "已连续签到 ${vitality.checkinStreakDays} 天"
        } else {
            "去签到/领复活卡"
        }
    }

    internal fun computeChaseSummaryText(
        overviewState: ResourceLoader.State<UserOverview>,
    ): String {
        val chase = overviewState.value?.chasePoints
            ?: return if (isOverviewLoading(overviewState)) "同步中" else "--"
        return chase.availablePoints.toString()
    }

    internal fun computeChaseSummarySub(
        overviewState: ResourceLoader.State<UserOverview>,
    ): String {
        val chase = overviewState.value?.chasePoints ?: return ""
        if (chase.frozen) return "账户已冻结"
        if (chase.pendingPoints > 0) return "待核验 +${chase.pendingPoints}"
        return ""
    }

    private fun isOverviewLoading(state: ResourceLoader.State<UserOverview>): Boolean =
        state.isLoading || state.isRefreshing

    private fun currentInstant(): Instant = Instant.ofEpochMilli(nowMs())

    private suspend fun loadHomepage() {
        coroutineScope {
            val overviewLoad = async {
                overview.loadIfNeeded(maxAgeMs = FRESHNESS_MS)
                syncFloatRewardVisibility()
            }
            val rankLoad = async {
                ranks.loadIfNeeded(maxAgeMs = FRESHNESS_MS)
            }
            overviewLoad.await()
            rankLoad.await()
        }
        syncFloatRewardVisibility()
    }

    private fun resetForGuest() {
        overview.syncIdentity()
        ranks.syncIdentity()
        _selectedRankGameType.value = 0
        _floatRewardVisible.value = false
        observedUserDataRevision = null
    }

    private fun applyUserDataRevisionIfNeeded(revision: Int?): Boolean {
        if (revision == null) return false
        val previous = observedUserDataRevision
        if (previous == null) {
            observedUserDataRevision = revision
            return false
        }
        if (revision == previous) return false
        observedUserDataRevision = revision
        overview.invalidate()
        ranks.invalidate()
        return true
    }

    /** 设置页或开局弹窗改了常用球种、或换了账号时，段位卡回到新的常用球种。 */
    private fun syncRankGamePreference() {
        val ownerId = session.currentIdentity?.userId ?: 0L
        val preferred = preference.read(userId = ownerId)
        if (ownerId == rankPreferenceOwnerId && preferred == _preferredGameType.value) return
        rankPreferenceOwnerId = ownerId
        _preferredGameType.value = preferred
        _selectedRankGameType.value = 0
    }

    private fun syncFloatRewardVisibility() {
        val status = overview.value?.availableFavoriteVenueReward
        val userId = session.currentIdentity?.userId ?: 0L
        if (status == null || !status.enabled || userId <= 0L) {
            _floatRewardVisible.value = false
            return
        }
        val state = status.status.trim()
        if (state != "not_started" && state != "rejected") {
            _floatRewardVisible.value = false
            return
        }
        val key = FavoriteVenueReward.floatSnoozeKey(userId = userId, status = state)
        val snoozedUntilMs = snoozeStore.readUntilEpochMs(key)
        val snoozedUntil = snoozedUntilMs?.let { Instant.ofEpochMilli(it) }
        if (FavoriteVenueReward.isSnoozed(until = snoozedUntil, now = currentInstant())) {
            _floatRewardVisible.value = false
            return
        }
        // 过期的稍后提醒记录不再保留。
        if (snoozedUntilMs != null) {
            snoozeStore.remove(key)
        }
        _floatRewardVisible.value = true
    }

    companion object {
        /** 对应小程序 USER_OVERVIEW_CACHE_TTL 与 iOS `MyPageModel.freshness`。 */
        const val FRESHNESS_MS: Long = 60_000L
    }
}
