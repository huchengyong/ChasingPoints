package cn.dianzaozao.zhuifen.features.challenge

import cn.dianzaozao.zhuifen.app.ChallengeInfo
import kotlinx.serialization.Serializable

/**
 * 约球模块请求与响应 DTO，字段与 `backend/chasing_points.api` 约球段对齐；
 * `ChallengeInfo` 复用 `app/ActivityModels.kt`，`ChallengeComposeTarget` 复用 `core/domain/SharedModels.kt`。
 */
@Serializable
data class SendChallengeBody(
    val toUserId: Long,
    val gameType: Int,
    val matchMode: String,
    val message: String,
    val scheduledStartAt: String,
    val scheduledEndAt: String,
)

@Serializable
data class AcceptChallengeBody(
    val challengeId: Long,
    val confirmCloseOwnPending: Boolean? = null,
)

@Serializable
data class ChallengeIdBody(
    val challengeId: Long,
)

@Serializable
data class EnterChallengeBody(
    val challengeId: Long,
    val confirmEarly: Boolean? = null,
)

/** `SendChallengeResp`；业务失败由请求层抛出，页面读取成功结果或解包 `ChallengeFailureDetails`。 */
@Serializable
data class SendChallengeResponse(
    val success: Boolean = true,
    val challengeId: Long = 0L,
    val message: String? = null,
    val pendingChallengeId: Long? = null,
    val blockReason: String? = null,
    val hasReviveCard: Boolean? = null,
    val availableReviveCards: Int? = null,
    val isMember: Boolean? = null,
    val banUntil: String? = null,
)

/** `AcceptChallengeResp`。 */
@Serializable
data class AcceptChallengeResponse(
    val success: Boolean = true,
    val challengeId: Long = 0L,
    val matchId: Long? = null,
    val message: String? = null,
    val typeConflict: Boolean? = null,
    val needConfirmCloseOwn: Boolean? = null,
    val pendingChallengeId: Long? = null,
    val blockReason: String? = null,
    val hasReviveCard: Boolean? = null,
    val availableReviveCards: Int? = null,
    val isMember: Boolean? = null,
    val banUntil: String? = null,
)

/** `ChallengeActionResp`：拒绝 / 取消 / 放弃 / 退出等待共用。 */
@Serializable
data class ChallengeActionResponse(
    val success: Boolean = true,
    val message: String? = null,
    val challengeId: Long? = null,
    val matchId: Long? = null,
)

/** `EnterChallengeResp`。 */
@Serializable
data class EnterChallengeResponse(
    val success: Boolean = true,
    val action: String? = null,
    val challengeId: Long? = null,
    val matchId: Long? = null,
    val message: String? = null,
    val blockReason: String? = null,
    val hasReviveCard: Boolean? = null,
    val availableReviveCards: Int? = null,
    val isMember: Boolean? = null,
    val banUntil: String? = null,
)

/** `GetChallengeSummaryResp`。 */
@Serializable
data class ChallengeSummaryResponse(
    val success: Boolean = true,
    val currentChallenge: ChallengeInfo? = null,
    val receivedPendingCount: Int = 0,
    val serverTime: String = "",
    val vitalityGateEnabled: Boolean? = null,
)

/** `GetPendingChallengesResp`。 */
@Serializable
data class ChallengePendingResponse(
    val success: Boolean = true,
    val list: List<ChallengeInfo> = emptyList(),
)

/** `GetChallengeDetailResp`。 */
@Serializable
data class ChallengeDetailResponse(
    val success: Boolean = true,
    val challenge: ChallengeInfo? = null,
)

/** `GetChallengeHistoryResp`。 */
@Serializable
data class ChallengeHistoryResponse(
    val success: Boolean = true,
    val list: List<ChallengeInfo> = emptyList(),
    val nextBeforeId: Long? = null,
)

/** 约球业务失败响应体里的结构化字段；请求层抛出 `ApiError` 后经 `decodeBody` 取值。 */
@Serializable
data class ChallengeFailureDetails(
    val pendingChallengeId: Long? = null,
    val needConfirmCloseOwn: Boolean? = null,
    val typeConflict: Boolean? = null,
    val action: String? = null,
    val blockReason: String? = null,
    val hasReviveCard: Boolean? = null,
    val availableReviveCards: Int? = null,
    val isMember: Boolean? = null,
    val banUntil: String? = null,
)

/** 发起页球友候选，对应 `GET /api/opponent/candidates` 的 `OpponentCandidate`。 */
@Serializable
data class ChallengeOpponentCandidate(
    val userId: Long = 0L,
    val name: String = "",
    val avatar: String = "",
    val rankName: String? = null,
    val source: String = "",
    val lastMatchAt: String? = null,
) {
    val sourceText: String
        get() = when (source) {
            "friend" -> "好友"
            "recent" -> "最近对手"
            else -> rankName?.takeIf { it.isNotBlank() } ?: "球友"
        }
}

// region 规则返回值

/** `challenge-entry.js` 的 `buildChallengePayload` 结果。 */
data class ChallengeEntryPayload(
    val toUserId: Long,
    val gameType: Int,
    val message: String,
)

/** `normalizeChallengeListItem` 的方向与对手字段。 */
data class ChallengeListItemView(
    val direction: Direction,
    val opponentId: Long,
    val nickname: String,
    val avatar: String,
) {
    enum class Direction {
        SENT,
        RECEIVED,
    }
}

/** `resolveChallengeAction` 的结果。 */
data class ChallengeEntryAction(
    val kind: Kind,
    val label: String,
    val matchId: Long,
) {
    enum class Kind {
        VIEW_MATCH,
        OFFLINE_START,
        REPORT,
    }
}

/** `buildChallengeStartContext` 的结果。 */
data class ChallengeStartContext(
    val challengeId: Long,
    val opponentId: Long,
    val opponentName: String,
    val opponentAvatar: String,
    val gameType: Int,
)

/** 首页约球待办卡，对应 `resolveChallengeQuickCard`。 */
data class ChallengeQuickCard(
    val challengeId: Long,
    val matchId: Long,
    val title: String,
    val needsAction: Boolean,
    val subText: String,
    val actionLabel: String,
)

/** 约球对局中一方的展示信息。 */
data class ChallengePlayer(
    val userId: Long,
    val nickname: String,
    val avatar: String,
    val vipLevel: Int,
    val isWaiting: Boolean,
)

// endregion
