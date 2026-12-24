package cn.dianzaozao.zhuifen.features.profile

import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import kotlinx.serialization.Serializable

// 「我的」页与资料编辑的窄解码模型：字段与 backend/chasing_points.api 及 iOS ProfileModels.swift 1:1 对齐。

@Serializable
data class UserStats(
    val success: Boolean = false,
    val totalMatches: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    /** 百分比数值，例如 59.3。 */
    val winRate: Double = 0.0,
    val maxWinStreak: Int = 0,
)

@Serializable
data class ReputationStatus(
    val success: Boolean = false,
    val score: Int = 0,
    val status: String = "",
    val statusText: String = "",
    val banUntil: String? = null,
)

@Serializable
data class MemberStatus(
    val success: Boolean = false,
    val isActive: Boolean = false,
    val currentTime: String = "",
    val planCode: String? = null,
    val planName: String? = null,
    val memberExpiresAt: String? = null,
    val growthLevel: Int? = null,
    val growthPoints: Int? = null,
    val todayGrowthCount: Int? = null,
    val growthDailyCap: Int? = null,
    val growthFrozen: Boolean? = null,
    val nextGrowthLevel: Int? = null,
    val nextGrowthLevelPoints: Int? = null,
    val remainingGrowthPoints: Int? = null,
)

@Serializable
data class FavoriteVenueRewardStatus(
    val success: Boolean = false,
    val enabled: Boolean = false,
    val popupEnabled: Boolean = false,
    val rewardDays: Int = 0,
    val newUserWindowDays: Int = 0,
    val status: String = "",
    val memberExpiresAt: String? = null,
    val submittedVenueId: Long? = null,
    val submittedVenueName: String? = null,
    val rejectReason: String? = null,
)

/** `GET /api/user/overview` 中的活力摘要。 */
@Serializable
data class VitalityOverviewSummary(
    val gateEnabled: Boolean = false,
    val currentVitality: Int = 0,
    val maxVitality: Int = 0,
    val hasAvailableReviveCard: Boolean = false,
    val availableReviveCards: Int = 0,
    val checkinTodayDone: Boolean = false,
    val checkinStreakDays: Int = 0,
    val checkinTargetDays: Int = 0,
    val nextRefillAt: String? = null,
)

/** `GET /api/user/overview` 中的追分值摘要。 */
@Serializable
data class ChasePointsOverviewSummary(
    val enabled: Boolean = false,
    val availablePoints: Int = 0,
    val pendingPoints: Int = 0,
    val frozen: Boolean = false,
    val frozenReason: String? = null,
)

/** `GET /api/user/overview`：聚合接口，各分区自己的 `success` 由业务判断。 */
@Serializable
data class UserOverview(
    val stats: UserStats? = null,
    val reputation: ReputationStatus? = null,
    val memberStatus: MemberStatus? = null,
    val favoriteVenueReward: FavoriteVenueRewardStatus? = null,
    val vitality: VitalityOverviewSummary? = null,
    val chasePoints: ChasePointsOverviewSummary? = null,
) {
    val availableStats: UserStats?
        get() = stats?.takeIf { it.success }

    val availableReputation: ReputationStatus?
        get() = reputation?.takeIf { it.success }

    val availableMemberStatus: MemberStatus?
        get() = memberStatus?.takeIf { it.success }

    val availableFavoriteVenueReward: FavoriteVenueRewardStatus?
        get() = favoriteVenueReward?.takeIf { it.success }
}

@Serializable
data class RankInfo(
    val level: Int = 0,
    val name: String = "",
    val icon: String = "",
    val rankScore: Int = 0,
    val totalWins: Int = 0,
    val totalLosses: Int = 0,
    val maxStreak: Int = 0,
    val nextLevel: Int = 0,
    val nextName: String = "",
    val nextScore: Int = 0,
    val progress: Int = 0,
    /** 排位规则 V2 下的剩余定级赛场次；旧服务端不返回。 */
    val placementRemaining: Int? = null,
    val chaseLine: Int? = null,
    val chaseGap: Int? = null,
    val chasePointsEnabled: Boolean? = null,
)

/** `GET /api/rank/infos` 归一化后的球种 → 段位映射，只保留支持的球种。 */
typealias RankInfoMap = Map<Int, RankInfo>

@Serializable
data class UserRankInfoItem(
    val gameType: Int,
    val rankInfo: RankInfo? = null,
)

@Serializable
data class RankInfosResponse(
    val rankInfos: List<UserRankInfoItem>? = null,
) {
    /** 照搬 `normalizeUserRankInfos`：只保留球种 1–4 且 `rank_info` 非空的项。 */
    val map: RankInfoMap
        get() {
            val result = linkedMapOf<Int, RankInfo>()
            for (item in rankInfos.orEmpty()) {
                val info = item.rankInfo
                if (GameTypeCatalog.isSupported(item.gameType) && info != null) {
                    result[item.gameType] = info
                }
            }
            return result
        }
}

/** `GET /api/match/qrcode`。`invite_token` 是凭证，不进模型。 */
@Serializable
data class MatchQRCode(
    val qrcodeData: String = "",
    val expiresInSeconds: Long? = null,
    /** 本张码的标识，用来认领 `match_invite_state` 推送；不是凭证。 */
    val inviteId: String? = null,
)

/** `match_invite_state` 推送：对手扫码后 `locked`，离开后 `released`。 */
@Serializable
data class MatchInviteState(
    val inviteId: String = "",
    val state: String = "",
    val expiresInSeconds: Long = 0L,
)

/** `GET /api/user/upload-token` 七牛上传凭证响应。 */
@Serializable
data class QiniuUploadTokenResponse(
    val success: Boolean? = null,
    val message: String? = null,
    val uploadToken: String? = null,
    val key: String? = null,
    val uploadUrl: String? = null,
    val domain: String? = null,
)
