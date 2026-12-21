package cn.dianzaozao.zhuifen.features.member

import cn.dianzaozao.zhuifen.core.config.AppFlags
import cn.dianzaozao.zhuifen.core.domain.GameTypePreferenceStore
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.ResourceLoader
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueReward
import cn.dianzaozao.zhuifen.features.profile.MemberGrowthCard
import cn.dianzaozao.zhuifen.features.profile.MemberStatus
import cn.dianzaozao.zhuifen.features.profile.ProfileApi
import cn.dianzaozao.zhuifen.features.profile.RankInfoMap
import cn.dianzaozao.zhuifen.features.profile.UserOverview
import java.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking

/**
 * VIP 中心页面状态：概览提供会员身份与常玩球馆奖励，段位只用于挑选头像框。
 * 1:1 复刻 iOS `MemberCenterModel.swift`。
 */
class MemberCenterModel(
    private val session: SessionStore,
    private val gameTypePreference: GameTypePreferenceStore,
    private val nowMs: () -> Long = System::currentTimeMillis,
    loadOverview: (suspend () -> UserOverview)? = null,
    loadRanks: (suspend () -> RankInfoMap)? = null,
) {
    private val api = ProfileApi(session)

    val overview: ResourceLoader<UserOverview> = ResourceLoader(
        session = session,
        nowMs = nowMs,
        load = { loadOverview?.invoke() ?: api.overview() },
    )

    val ranks: ResourceLoader<RankInfoMap> = ResourceLoader(
        session = session,
        nowMs = nowMs,
        load = { loadRanks?.invoke() ?: api.rankInfos() },
    )

    private val _preferredGameType = MutableStateFlow(
        gameTypePreference.read(session.currentIdentity?.userId ?: 0L),
    )
    val preferredGameType: StateFlow<Int> = _preferredGameType.asStateFlow()

    /** 头像框跟随默认球种的当前段位；没有偏好时按中式八球（3）。 */
    val currentGameType: Int
        get() {
            val preferred = _preferredGameType.value
            return if (preferred > 0) preferred else DEFAULT_GAME_TYPE
        }

    val memberStatus: MemberStatus?
        get() = overview.value?.availableMemberStatus

    val rankLevel: Int
        get() = ranks.value?.get(currentGameType)?.level ?: 0

    val summary: MemberCenterSummary
        get() = MemberCenterRules.resolveSummary(
            memberStatus = memberStatus,
            now = Instant.ofEpochMilli(nowMs()),
            complianceMode = AppFlags.complianceMode,
        )

    val entryCard: MemberEntryCard
        get() = MemberCenterRules.resolveEntryCard(
            memberStatus = memberStatus,
            now = Instant.ofEpochMilli(nowMs()),
            complianceMode = AppFlags.complianceMode,
        )

    val growthCard: MemberGrowthCard
        get() = MemberGrowthCard.resolve(
            status = memberStatus,
            now = Instant.ofEpochMilli(nowMs()),
        )

    val identityPreview: MemberIdentityPreview
        get() = MemberCenterRules.resolveIdentityPreview(
            memberStatus = memberStatus,
            now = Instant.ofEpochMilli(nowMs()),
            rankLevel = rankLevel,
            complianceMode = AppFlags.complianceMode,
        )

    val venueRewardClaimable: Boolean
        get() = FavoriteVenueReward.isClaimable(overview.value?.availableFavoriteVenueReward)

    val venueRewardText: String
        get() = FavoriteVenueReward.formatDuration(
            rewardDays = FavoriteVenueReward.rewardDays(overview.value?.availableFavoriteVenueReward),
        )

    suspend fun onAppear() {
        syncRankGamePreference()
        if (session.currentIdentity == null) {
            overview.syncIdentity()
            ranks.syncIdentity()
            return
        }
        coroutineScope {
            val overviewLoad = async { overview.loadIfNeeded(maxAgeMs = FRESHNESS_MS) }
            val ranksLoad = async { ranks.loadIfNeeded(maxAgeMs = FRESHNESS_MS) }
            overviewLoad.await()
            ranksLoad.await()
        }
    }

    suspend fun refresh() {
        if (session.currentIdentity == null) return
        coroutineScope {
            val overviewRefresh = async { overview.refresh() }
            val ranksRefresh = async { ranks.refresh() }
            overviewRefresh.await()
            ranksRefresh.await()
        }
    }

    suspend fun onIdentityChanged() {
        overview.syncIdentity()
        ranks.syncIdentity()
        syncRankGamePreference()
        if (session.currentIdentity == null) return
        onAppear()
    }

    /** 设置页改了常用球种或换了账号时，头像框回到新的常用球种。 */
    private fun syncRankGamePreference() {
        _preferredGameType.value = gameTypePreference.read(session.currentIdentity?.userId ?: 0L)
    }

    companion object {
        const val FRESHNESS_MS: Long = 60_000L
        private const val DEFAULT_GAME_TYPE = 3

        /** 供快照与预览直接注入已加载好的概览与段位数据，不触发真实网络请求。 */
        fun preloaded(
            session: SessionStore,
            gameTypePreference: GameTypePreferenceStore,
            overview: UserOverview,
            ranks: RankInfoMap,
            nowMs: () -> Long = System::currentTimeMillis,
        ): MemberCenterModel {
            val model = MemberCenterModel(
                session = session,
                gameTypePreference = gameTypePreference,
                nowMs = nowMs,
                loadOverview = { overview },
                loadRanks = { ranks },
            )
            runBlocking { model.onAppear() }
            return model
        }
    }
}
