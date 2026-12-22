package cn.dianzaozao.zhuifen.app

import cn.dianzaozao.zhuifen.core.domain.MatchLastAction
import kotlinx.serialization.Serializable

/** 消息 Tab 角标：无、红点、数字文本。 */
sealed interface MessageBadge {
    data object None : MessageBadge
    data object Dot : MessageBadge
    data class Text(val value: String) : MessageBadge
}

/** 聚合接口 `GET /api/user/bootstrap` 的响应，字段与 `GetUserBootstrapResp` 对齐。 */
@Serializable
data class ActivityBootstrapResponse(
    val success: Boolean = true,
    val currentMatch: CurrentMatchInfo? = null,
    val currentChallenge: ChallengeInfo? = null,
    val receivedPendingChallengeCount: Int = 0,
    val serverTime: String = "",
    val unreadCount: Int = 0,
    val pendingFriendRequestCount: Int = 0,
    val latestSeasonRollover: NotificationInfo? = null,
    val availability: Map<String, Boolean>? = null,
)

/** `CurrentMatchInfo`：进行中的对局，`optional` 字段使用可空类型并默认 `null`。 */
@Serializable
data class CurrentMatchInfo(
    val id: Long,
    val challengeId: Long? = null,
    val gameType: Int,
    val gameTypeName: String,
    val gameMode: String,
    val matchMode: String? = null,
    val visibility: String? = null,
    val finishState: String? = null,
    val finishRequestedBy: Long? = null,
    val finishRequestExpiresAt: String? = null,
    val finishRequestRemainingSeconds: Int? = null,
    val viewerRole: String? = null,
    val refereeBound: Boolean? = null,
    val refereeUserId: Long? = null,
    val refereeName: String? = null,
    val refereeAvatar: String? = null,
    val refereeJoinedAt: String? = null,
    val completedByUserId: Long? = null,
    val completionSource: String? = null,
    val canScore: Boolean? = null,
    val canUndo: Boolean? = null,
    val canFinish: Boolean? = null,
    val canRequestFinish: Boolean? = null,
    val canConfirmFinish: Boolean? = null,
    val canDisputeFinish: Boolean? = null,
    val canWithdrawFinish: Boolean? = null,
    val lastAction: MatchLastAction? = null,
    val player1Id: Long,
    val player1Name: String,
    val player1Avatar: String,
    val player2Id: Long,
    val player2Name: String,
    val player2Avatar: String,
    val opponentId: Long? = null,
    val opponentName: String,
    val opponentAvatar: String? = null,
    val myScore: Int,
    val opponentScore: Int,
    val currentFrameStarted: Boolean? = null,
    val currentFrameMyScore: Int? = null,
    val currentFrameOpponentScore: Int? = null,
    val currentRound: Int,
    val snookerRulesVersion: Int? = null,
    val bestOfFrames: Int? = null,
    val snookerFormat: String? = null,
    val snookerTargetWins: Int? = null,
    val canChangeSnookerFormat: Boolean? = null,
    val matchFormat: String? = null,
    val targetWins: Int? = null,
    val canChangeMatchFormat: Boolean? = null,
    val startingActor: Int? = null,
    val snookerPhase: String? = null,
    val snookerBallOn: String? = null,
    val snookerStriker: Int? = null,
    val snookerVisitNo: Int? = null,
    val snookerCurrentBreak: Int? = null,
    val snookerRedsRemaining: Int? = null,
    val snookerFreeBallAvailable: Boolean? = null,
    val snookerCueBallInHand: Boolean? = null,
    val snookerMissWarningActive: Boolean? = null,
    val snookerRespottedBlackPending: Boolean? = null,
    val snookerPendingConcessionActor: Int? = null,
    val snookerPendingConcessionScope: String? = null,
    val snookerFrameEndReason: String? = null,
    val serverRevision: Long,
    val matchTime: String,
    val durationSeconds: Long,
    val refereeDurationSeconds: Long? = null,
)

/** `ChallengeInfo`：当前约球与收到的邀请。 */
@Serializable
data class ChallengeInfo(
    val id: Long,
    val matchId: Long? = null,
    val fromUserId: Long,
    val fromNickname: String,
    val fromAvatar: String,
    val fromVipLevel: Int? = null,
    val toUserId: Long,
    val toNickname: String,
    val toAvatar: String,
    val toVipLevel: Int? = null,
    val gameType: Int,
    val matchMode: String? = null,
    val message: String,
    val status: Int,
    val closeReason: String? = null,
    val waitingUserId: Long? = null,
    val scheduledStartAt: String? = null,
    val scheduledEndAt: String? = null,
    val expiresAt: String? = null,
    val createdAt: String,
)

/** `NotificationInfo`：消息中心与换季提醒共用的通知条目。 */
@Serializable
data class NotificationInfo(
    val id: Long,
    val type: String,
    val title: String,
    val content: String,
    val data: String,
    val isRead: Boolean,
    val createdAt: String,
)
