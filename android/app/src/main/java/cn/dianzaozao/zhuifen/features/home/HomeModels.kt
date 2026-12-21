package cn.dianzaozao.zhuifen.features.home

import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.features.ranking.LeaderboardItem
import kotlinx.serialization.Serializable

/** `GET /api/public/rank/leaderboard-summary` 的窄解码结果，条目复用排行榜模型。 */
@Serializable
data class LeaderboardSummary(
    val topThree: List<LeaderboardItem> = emptyList(),
    val myRanking: LeaderboardItem? = null,
)

/** 首页每个区块独立的读取状态；一个区块失败只影响自己。 */
sealed interface HomeSectionPhase {
    data object Idle : HomeSectionPhase
    data object Loading : HomeSectionPhase
    data object Loaded : HomeSectionPhase
    data class Failed(val failure: LoadFailure) : HomeSectionPhase

    val isInitialLoading: Boolean
        get() = this == Idle || this == Loading

    val isFailed: Boolean
        get() = this is Failed
}

/** 「我的对局」卡，对应小程序 `buildOngoingMatchCard` 与 iOS `HomeMatchCard`。 */
data class HomeMatchCard(
    val id: Long,
    val isReferee: Boolean,
    val isPending: Boolean,
    val statusText: String,
    val metaText: String,
    val durationText: String,
    val players: List<HomeMatchPlayer>,
    val actionLabel: String,
)

data class HomeMatchPlayer(
    val id: Long,
    val name: String,
    val avatar: String,
    val score: Int,
    val isMe: Boolean,
)

/** 约球待办卡，对应小程序 `resolveChallengeQuickCard` 与 iOS `HomeChallengeCard`。 */
data class HomeChallengeCard(
    val challengeId: Long,
    val matchId: Long,
    val title: String,
    val needsAction: Boolean,
    val subText: String,
    val actionLabel: String,
)

/** 附近球房空态的操作文案，对应小程序 `resolveHomeVenueEmptyAction`。 */
data class HomeVenueEmptyAction(
    val text: String,
    val desc: String,
)

/** 首页附近球房的查询参数；小程序固定 5km、取 3 条。 */
data class HomeNearbyVenueParams(
    val latitude: Double,
    val longitude: Double,
    val radius: Int,
    val limit: Int,
)

/** 首页附近球房因定位失败展示的提示。 */
enum class HomeLocationIssue {
    DENIED,
    UNAVAILABLE,
}
