package cn.dianzaozao.zhuifen.features.vitalitychase

import kotlinx.serialization.Serializable

// MARK: - 活力值与复活卡

@Serializable
data class ReviveCardItem(
    val id: Long = 0L,
    val cardType: String = "",
    val sourceKey: String = "",
    val status: String = "",
    val expiresAt: String = "",
    val usedAt: String? = null,
)

@Serializable
data class VitalityStatusResponse(
    val success: Boolean = false,
    val gateEnabled: Boolean = false,
    val currentVitality: Int = 0,
    val maxVitality: Int = 0,
    val nextRefillAt: String = "",
    val isMember: Boolean = false,
    val memberDailyCardEnabled: Boolean = false,
    val memberDailyCardClaimed: Boolean = false,
    val hasAvailableReviveCard: Boolean = false,
    val availableReviveCards: Int = 0,
    val cards: List<ReviveCardItem> = emptyList(),
    val checkinTodayDone: Boolean = false,
    val checkinStreakDays: Int = 0,
    val checkinTargetDays: Int = 0,
    val checkinCardValidDays: Int = 0,
)

@Serializable
data class UseReviveCardRequest(
    val cardId: Long? = null,
)

@Serializable
data class UseReviveCardResponse(
    val success: Boolean = false,
    val message: String = "",
    val currentVitality: Int = 0,
    val maxVitality: Int = 0,
    val usedCardId: Long? = null,
    val usedCardType: String? = null,
)

@Serializable
data class ClaimMemberReviveCardResponse(
    val success: Boolean = false,
    val message: String = "",
    val alreadyClaimed: Boolean = false,
    val card: ReviveCardItem? = null,
)

@Serializable
data class DailyCheckinResponse(
    val success: Boolean = false,
    val message: String = "",
    val alreadyCheckedIn: Boolean = false,
    val streakDays: Int = 0,
    val targetDays: Int = 0,
    val rewardGranted: Boolean = false,
    val card: ReviveCardItem? = null,
)

@Serializable
data class VitalityLogItem(
    val id: Long = 0L,
    val bizType: String = "",
    val changeAmount: Int = 0,
    val balanceAfter: Int = 0,
    val matchId: Long? = null,
    val remark: String = "",
    val bizDate: String = "",
    val createdAt: String = "",
)

@Serializable
data class VitalityLogsResponse(
    val success: Boolean = false,
    val total: Long = 0L,
    val page: Int = 1,
    val pageSize: Int = 20,
    val list: List<VitalityLogItem> = emptyList(),
)

// MARK: - 追分值、凭证与兑换

@Serializable
data class ChasePointWatermarkItem(
    val gameType: Int = 0,
    val gameTypeName: String = "",
    val baselineScore: Int = 0,
    val watermarkScore: Int = 0,
    val currentScore: Int = 0,
    val gap: Int = 0,
)

@Serializable
data class ChasePointsAccountResponse(
    val success: Boolean = false,
    val enabled: Boolean = false,
    val availablePoints: Int = 0,
    val pendingPoints: Int = 0,
    val frozen: Boolean = false,
    val frozenReason: String? = null,
    val currentSeasonId: Long? = null,
    val currentSeasonName: String? = null,
    val watermarks: List<ChasePointWatermarkItem> = emptyList(),
)

@Serializable
data class ChasePointLogItem(
    val id: Long = 0L,
    val bizType: String = "",
    val availableChange: Int = 0,
    val pendingChange: Int = 0,
    val availableAfter: Int = 0,
    val pendingAfter: Int = 0,
    val matchId: Long? = null,
    val seasonId: Long? = null,
    val remark: String = "",
    val bizDate: String = "",
    val createdAt: String = "",
)

@Serializable
data class ChasePointsLogsResponse(
    val success: Boolean = false,
    val total: Long = 0L,
    val page: Int = 1,
    val pageSize: Int = 20,
    val list: List<ChasePointLogItem> = emptyList(),
)

@Serializable
data class ReusableVoucherItem(
    val id: Long = 0L,
    val bizDate: String? = null,
    val venueId: Long? = null,
    val venueName: String = "",
    val orderNo: String = "",
    val imageUrls: List<String> = emptyList(),
    val status: String = "",
    val createdAt: String = "",
)

@Serializable
data class ReusableVouchersResponse(
    val success: Boolean = false,
    val list: List<ReusableVoucherItem> = emptyList(),
)

@Serializable
data class SubmitChaseVoucherRequest(
    val matchId: Long,
    val reuseVoucherId: Long? = null,
    val venueId: Long? = null,
    val venueName: String? = null,
    val orderNo: String? = null,
    val orderStartAt: String? = null,
    val orderEndAt: String? = null,
    val imageUrls: List<String>? = null,
)

@Serializable
data class SubmitChaseVoucherResponse(
    val success: Boolean = false,
    val message: String = "",
    val voucherId: Long? = null,
    val status: String? = null,
    val suspicious: Boolean? = null,
)

@Serializable
data class ChaseRedeemTierItem(
    val code: String = "",
    val name: String = "",
    val pointsCost: Int = 0,
    val memberDays: Int = 0,
    val enabled: Boolean = false,
)

@Serializable
data class ChaseRedeemTiersResponse(
    val success: Boolean = false,
    val availablePoints: Int = 0,
    val frozen: Boolean = false,
    val tiers: List<ChaseRedeemTierItem> = emptyList(),
)

@Serializable
data class RedeemChasePointsRequest(
    val tierCode: String,
    val requestNo: String,
)

@Serializable
data class RedeemChasePointsResponse(
    val success: Boolean = false,
    val message: String = "",
    val redemptionId: Long? = null,
    val pointsCost: Int? = null,
    val memberDays: Int? = null,
    val availableAfter: Int = 0,
    val memberExpiresAfter: String? = null,
)

@Serializable
data class ChaseRedemptionItem(
    val id: Long = 0L,
    val requestNo: String = "",
    val tierCode: String = "",
    val tierName: String = "",
    val pointsCost: Int = 0,
    val memberDays: Int = 0,
    val memberExpiresBefore: String? = null,
    val memberExpiresAfter: String = "",
    val createdAt: String = "",
)

@Serializable
data class ChaseRedemptionsResponse(
    val success: Boolean = false,
    val total: Long = 0L,
    val page: Int = 1,
    val pageSize: Int = 20,
    val list: List<ChaseRedemptionItem> = emptyList(),
)

@Serializable
data class VoucherUploadTokenResponse(
    val success: Boolean? = null,
    val message: String? = null,
    val uploadToken: String? = null,
    val key: String? = null,
    val uploadUrl: String? = null,
    val domain: String? = null,
)

// MARK: - 战报内嵌追分值详情

@Serializable
data class MatchChasePointsInfo(
    val points: Int = 0,
    val status: String = "",
    val reasonCode: String? = null,
    val chaseLineBefore: Int? = null,
    val chaseLineAfter: Int? = null,
    val uploadDeadlineAt: String? = null,
    val voucherId: Long? = null,
    val venueName: String? = null,
    val orderNo: String? = null,
    val imageUrls: List<String>? = null,
    val rejectReason: String? = null,
    val reviewedAt: String? = null,
)
