package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.CdnAsset
import cn.dianzaozao.zhuifen.core.domain.MatchLastAction
import cn.dianzaozao.zhuifen.features.match.history.MatchOutcome
import cn.dianzaozao.zhuifen.features.match.history.MatchTimeFormatting
import cn.dianzaozao.zhuifen.features.vitalitychase.MatchChasePointsInfo
import kotlinx.serialization.Serializable

/**
 * 对局规则模块共用的窄输入类型与共享响应模型：只保留规则与对局链路实际读取的字段，
 * 字段名与可选性以 `backend/chasing_points.api` 为准，统一由 `JsonNamingStrategy.SnakeCase` 解码。
 */

// 匹配二维码（MatchScan）

/** `MatchInvitePreviewInfo`：扫码或邀请解析后返回的对手预览。 */
@Serializable
data class MatchInvitePreviewInfo(
    val opponentId: Long = 0L,
    val opponentName: String = "",
    val opponentAvatar: String = "",
    val vitalityGateEnabled: Boolean? = null,
)

/** `MatchInviteResolveResp`：把入口链接短码换成服务端签名的 `invite_token`。 */
@Serializable
data class MatchInviteResolveResponse(
    val success: Boolean = false,
    val message: String? = null,
    /** `invite_busy` 可稍后重试，`invite_expired` 需重新扫码；服务异常时为空。 */
    val blockReason: String? = null,
    val inviteToken: String? = null,
    val preview: MatchInvitePreviewInfo? = null,
)

/** `MatchInvitePreviewResp`：校验签名 `invite_token` 并返回对手预览。 */
@Serializable
data class MatchInvitePreviewResponse(
    val success: Boolean = false,
    val message: String? = null,
    /** 含义同 [MatchInviteResolveResponse.blockReason]。 */
    val blockReason: String? = null,
    val preview: MatchInvitePreviewInfo? = null,
)

// 开局与进行中守卫（OngoingMatchGuard / MatchStartApi）

/** 进行中对局的窄解码（`CurrentMatchInfo` 的子集）：全部可选以兼容缺失值。 */
@Serializable
data class OngoingMatchRef(
    val id: Long? = null,
    val matchId: Long? = null,
    val gameType: Int? = null,
    val opponentId: Long? = null,
    val opponentName: String? = null,
    val opponentAvatar: String? = null,
    val matchMode: String? = null,
    val visibility: String? = null,
    val challengeId: Long? = null,
)

/** `StartMatchResp` 的安全子集：只保留开局结果分流实际读取的字段。 */
@Serializable
data class StartMatchResponse(
    val success: Boolean = false,
    val action: String? = null,
    val blockReason: String? = null,
    val message: String? = null,
    val matchId: Long? = null,
    val match: OngoingMatchRef? = null,
    val ongoingMatch: OngoingMatchRef? = null,
    val hasReviveCard: Boolean? = null,
    val availableReviveCards: Int? = null,
    val isMember: Boolean? = null,
)

// 快照里的赛制（PoolMatchFormat / SnookerMatchFormat）

/** 中式八球、美式九球的快照赛制字段。 */
@Serializable
data class PoolMatchFormatInput(
    val matchFormat: String? = null,
    val targetWins: Int? = null,
)

/** 斯诺克的快照赛制字段。 */
@Serializable
data class SnookerMatchFormatInput(
    val snookerFormat: String? = null,
    val snookerTargetWins: Int? = null,
)

// 斯诺克 V2 局面（SnookerV2）

/** 本杆某种球的入袋数；`value` 为计分值 1～7，清彩阶段单列。 */
@Serializable
data class SnookerBreakBall(
    val value: Int = 0,
    val count: Int = 0,
    val clearance: Boolean = false,
)

/** `MatchSyncSnapshot` 里斯诺克 V2 规则用到的字段。 */
@Serializable
data class SnookerV2SnapshotInput(
    val snookerRulesVersion: Int? = null,
    val bestOfFrames: Int? = null,
    val startingActor: Int? = null,
    val snookerPhase: String? = null,
    val snookerBallOn: String? = null,
    val snookerStriker: Int? = null,
    val snookerVisitNo: Int? = null,
    val snookerCurrentBreak: Int? = null,
    val snookerBreakBalls: List<SnookerBreakBall>? = null,
    val snookerRedsRemaining: Int? = null,
    val snookerFreeBallAvailable: Boolean? = null,
    val snookerCueBallInHand: Boolean? = null,
    val snookerMissWarningActive: Boolean? = null,
    val snookerRespottedBlackPending: Boolean? = null,
    val snookerPendingConcessionActor: Int? = null,
    val snookerPendingConcessionScope: String? = null,
    val snookerFrameEndReason: String? = null,
    val currentFrameStarted: Boolean? = null,
    val status: Int? = null,
)

// 九球追分得分构成（ChasingScore / MemberReplayView）

@Serializable
data class ChasingScoreSide(
    val score: Int = 0,
    val normalWins: Int = 0,
    val smallGolds: Int = 0,
    val bigGolds: Int = 0,
    val foulCount: Int = 0,
    val foulPointsGiven: Int = 0,
    val otherPoints: Int = 0,
)

@Serializable
data class ChasingScoreEvent(
    val seq: Int = 0,
    val kind: String = "",
    val scorer: Int = 0,
    val points: Int = 0,
    val player1Score: Int = 0,
    val player2Score: Int = 0,
    val createdAt: String = "",
)

/** `ChasingScoreBreakdown`，固定按选手1 / 选手2 下发。 */
@Serializable
data class ChasingScoreBreakdown(
    val available: Boolean = false,
    val player1: ChasingScoreSide = ChasingScoreSide(),
    val player2: ChasingScoreSide = ChasingScoreSide(),
    val events: List<ChasingScoreEvent> = emptyList(),
    val eventsTruncated: Boolean? = null,
)

// 单场复盘（MemberReplayView）

@Serializable
data class ReplayTrendPoint(
    val step: Int = 0,
    val diff: Int = 0,
)

@Serializable
data class ReplayFrame(
    val frameNo: Int = 0,
    val winner: Int = 0,
    val myScore: Int = 0,
    val opponentScore: Int = 0,
    val winType: String? = null,
    val durationSeconds: Int? = null,
    val maxDeficit: Int = 0,
    val keyTags: List<String>? = null,
    val myMaxRun: Int? = null,
    val opponentMaxRun: Int? = null,
    val myFoulCount: Int? = null,
    val opponentFoulCount: Int? = null,
    val myFoulPoints: Int? = null,
    val opponentFoulPoints: Int? = null,
    val trend: List<ReplayTrendPoint>? = null,
)

@Serializable
data class ReplayWinTypeStat(
    val winType: String = "",
    val label: String = "",
    val myCount: Int = 0,
    val opponentCount: Int = 0,
)

@Serializable
data class ReplaySummary(
    val myFrameWins: Int = 0,
    val opponentFrameWins: Int = 0,
    val myMaxRun: Int? = null,
    val opponentMaxRun: Int? = null,
    val myLongestStreak: Int? = null,
    val opponentLongestStreak: Int? = null,
    val winTypeStats: List<ReplayWinTypeStat>? = null,
    val scoreBreakdown: ChasingScoreBreakdown? = null,
)

/** `GetMemberMatchReplayResp` 里复盘页实际读取的字段。 */
@Serializable
data class MatchReplayResponse(
    val success: Boolean = true,
    val gameType: Int = 0,
    val locked: Boolean = false,
    val viewerActor: Int? = null,
    val frameCount: Int = 0,
    val frameOnly: Boolean? = null,
    val detailTruncated: Boolean? = null,
    val summary: ReplaySummary? = null,
    val frames: List<ReplayFrame>? = null,
)

// 赛果页结束方式（FinishCountdown）

/** `MatchDetailData` 里判断「结束方式」需要的字段。 */
@Serializable
data class FinishMatchDetailInput(
    val matchMode: String? = null,
    val completionSource: String? = null,
    val player1Id: Long = 0L,
    val player2Id: Long = 0L,
    val completedByUserId: Long? = null,
    val viewerRole: String? = null,
    val isPlayer1: Boolean = false,
    val opponentName: String = "",
)

// 战报与奖励（MatchResultPage / MatchCoreFlow / ShareResult）

@Serializable
data class MatchRankDetail(
    val label: String = "",
    val value: Int = 0,
)

@Serializable
data class MatchSummaryItem(
    val label: String = "",
    val value: String = "",
    val desc: String? = null,
    val tone: String? = null,
)

/** 战报的排位结算展示状态。已生效、无需延后与旧版服务端都按 `Counted` 沿用普通排位展示。 */
sealed interface MatchRankSettlement {
    data object Counted : MatchRankSettlement

    /** 异议期内排位尚未生效；`effectiveClock` 为设备本地时区 `HH:mm`，无法解析时为 null。 */
    data class Pending(val effectiveClock: String?) : MatchRankSettlement

    /** 对方已提出异议，本场不计排位积分。 */
    data object Voided : MatchRankSettlement
}

/** `GET /api/match/detail` 的战报数据，视角由服务端按当前用户决定（`my_*` 为本人）。 */
@Serializable
data class MatchReport(
    val id: Long = 0L,
    val gameType: Int = 0,
    val status: Int = 0,
    val viewerRole: String? = null,
    val matchMode: String? = null,
    val rankRulesVersion: Int? = null,
    val achievements: Map<String, Int>? = null,
    val visibility: String? = null,
    val myName: String = "",
    val myAvatar: String = "",
    val myScore: Int = 0,
    val myWinRate: Double = 0.0,
    val myRankChange: Int = 0,
    val myRankDetails: List<MatchRankDetail>? = null,
    val opponentName: String = "",
    val opponentAvatar: String = "",
    val opponentScore: Int = 0,
    val result: Int? = null,
    val snookerFrameEndReason: String? = null,
    val opponentWinRate: Double = 0.0,
    val opponentRankChange: Int = 0,
    val summaryHighlights: List<MatchSummaryItem>? = null,
    val summaryStats: List<MatchSummaryItem>? = null,
    val refereeBound: Boolean? = null,
    val refereeUserId: Long? = null,
    val refereeName: String? = null,
    val refereeAvatar: String? = null,
    val refereeDurationSeconds: Long? = null,
    val completionSource: String? = null,
    val rankSettlementStatus: String? = null,
    val rankSettlementDueAt: String? = null,
    val createdAt: String = "",
    val durationSeconds: Long? = null,
    val isPlayer1: Boolean? = null,
    val player1Id: Long? = null,
    val player2Id: Long? = null,
    val opponentId: Long? = null,
    val completedByUserId: Long? = null,
    val myVipLevel: Int? = null,
    val opponentVipLevel: Int? = null,
    val myRankLevel: Int? = null,
    val opponentRankLevel: Int? = null,
    val myMaxScore: Int? = null,
    val opponentMaxScore: Int? = null,
    val scoreBreakdown: ChasingScoreBreakdown? = null,
    val vitalityChange: Int? = null,
    val vitalityReason: String? = null,
    val chasePoints: MatchChasePointsInfo? = null,
) {
    val isRefereeView: Boolean
        get() = viewerRole == "referee"

    val rankSettlement: MatchRankSettlement
        get() = when (rankSettlementStatus) {
            "pending" -> MatchRankSettlement.Pending(
                effectiveClock = MatchTimeFormatting.clock(rankSettlementDueAt),
            )
            "voided" -> MatchRankSettlement.Voided
            else -> MatchRankSettlement.Counted
        }

    val outcome: MatchOutcome
        get() = result?.let { MatchOutcome.fromResult(it) }
            ?: MatchOutcome.fromScores(myScore = myScore, opponentScore = opponentScore)

    val isMatchConcession: Boolean
        get() = snookerFrameEndReason == "match_concession"
}

@Serializable
data class MatchRewardItem(
    val achievementId: Long = 0L,
    val achievementName: String = "",
    val description: String = "",
    val icon: String = "",
    val rewardTitleName: String? = null,
) {
    val id: Long get() = achievementId
    val displayName: String get() = achievementName.ifEmpty { "新成就" }
    val displayDescription: String get() = description.ifEmpty { "这项成就已永久记录到荣誉墙" }
    val iconUrl: String? get() = CdnAsset.urlFor(icon)
}

/** `GET /api/match/reward-summary`：`pending` 表示仍在处理，`ready` 且列表为空表示本场无新解锁。 */
@Serializable
data class MatchRewardSummary(
    val status: String = "",
    val list: List<MatchRewardItem> = emptyList(),
    val message: String? = null,
) {
    val state: MatchRewardState
        get() = when {
            status == "pending" -> MatchRewardState.Pending
            status == "ready" && list.isNotEmpty() -> MatchRewardState.Ready(list)
            else -> MatchRewardState.Hidden
        }
}

sealed interface MatchRewardState {
    data object Hidden : MatchRewardState
    data object Pending : MatchRewardState
    data class Ready(val items: List<MatchRewardItem>) : MatchRewardState
}

// 实时对局与详情快照（MatchDetailRules / LiveMatch）

/** `RoundRecord`：局记录固定按选手1 / 选手2 下发，不随查看者交换。 */
@Serializable
data class MatchRoundRecord(
    val roundNumber: Int? = null,
    val player1Score: Int? = null,
    val player2Score: Int? = null,
    val winner: Int? = null,
    val winType: String? = null,
)

/**
 * `GET /api/match/current`、`GET /api/match/detail`、`GET /api/public/match/detail`、
 * `MatchSyncData`、`MatchSyncSnapshot` 与各写接口 `snapshot` 的并集。
 */
@Serializable
data class LiveMatchSnapshot(
    val id: Long? = null,
    val matchId: Long? = null,
    val challengeId: Long? = null,
    val gameType: Int? = null,
    val gameTypeName: String? = null,
    val matchMode: String? = null,
    val visibility: String? = null,
    val status: Int? = null,
    val serverRevision: Long? = null,
    val isPlayer1: Boolean? = null,
    val viewerRole: String? = null,
    val refereeBound: Boolean? = null,
    val refereeUserId: Long? = null,
    val refereeName: String? = null,
    val refereeAvatar: String? = null,
    val refereeJoinedAt: String? = null,
    val refereeDurationSeconds: Long? = null,
    val completedByUserId: Long? = null,
    val completionSource: String? = null,
    val canScore: Boolean? = null,
    val canUndo: Boolean? = null,
    val canFinish: Boolean? = null,
    val canRequestFinish: Boolean? = null,
    val canConfirmFinish: Boolean? = null,
    val canDisputeFinish: Boolean? = null,
    val canWithdrawFinish: Boolean? = null,
    val finishState: String? = null,
    val finishRequestedBy: Long? = null,
    val finishRequestExpiresAt: String? = null,
    val finishRequestRemainingSeconds: Int? = null,
    val lastAction: MatchLastAction? = null,
    val myScore: Int? = null,
    val opponentScore: Int? = null,
    val player1Score: Int? = null,
    val player2Score: Int? = null,
    val player1Id: Long? = null,
    val player2Id: Long? = null,
    val myName: String? = null,
    val opponentName: String? = null,
    val opponentId: Long? = null,
    val myAvatar: String? = null,
    val opponentAvatar: String? = null,
    val player1Name: String? = null,
    val player1Avatar: String? = null,
    val player2Name: String? = null,
    val player2Avatar: String? = null,
    val myVipLevel: Int? = null,
    val opponentVipLevel: Int? = null,
    val myRankLevel: Int? = null,
    val opponentRankLevel: Int? = null,
    val player1VipLevel: Int? = null,
    val player2VipLevel: Int? = null,
    val player1RankLevel: Int? = null,
    val player2RankLevel: Int? = null,
    val myWinRate: Double? = null,
    val opponentWinRate: Double? = null,
    val myMaxScore: Int? = null,
    val opponentMaxScore: Int? = null,
    val currentFrameStarted: Boolean? = null,
    val currentFrameMyScore: Int? = null,
    val currentFrameOpponentScore: Int? = null,
    val currentFramePlayer1Score: Int? = null,
    val currentFramePlayer2Score: Int? = null,
    val currentRound: Int? = null,
    val totalRounds: Int? = null,
    val redBallCount: Int? = null,
    val snookerClearanceStarted: Boolean? = null,
    val snookerClearedColors: List<Int>? = null,
    val snookerExpectedClearanceScore: Int? = null,
    val snookerClearanceCompleted: Boolean? = null,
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
    val snookerBreakBalls: List<SnookerBreakBall>? = null,
    val snookerRedsRemaining: Int? = null,
    val snookerFreeBallAvailable: Boolean? = null,
    val snookerCueBallInHand: Boolean? = null,
    val snookerMissWarningActive: Boolean? = null,
    val snookerRespottedBlackPending: Boolean? = null,
    val snookerPendingConcessionActor: Int? = null,
    val snookerPendingConcessionScope: String? = null,
    val snookerFrameEndReason: String? = null,
    val durationSeconds: Long? = null,
    val matchTime: String? = null,
    val createdAt: String? = null,
    val result: Int? = null,
    val rounds: List<MatchRoundRecord>? = null,
    val scoreBreakdown: ChasingScoreBreakdown? = null,
    val vitalityChange: Int? = null,
    val vitalityReason: String? = null,
    val chasePoints: MatchChasePointsInfo? = null,
    val roundNumber: Int? = null,
    val actionType: String? = null,
    val actor: String? = null,
    val winner: Int? = null,
) {
    val resolvedId: Long
        get() = matchId ?: id ?: 0L

    /**
     * 过滤服务端未填充的值类型零值快照（如 `match_id == 0`、`status == 0`、`can_score == false`）与跨场快照，
     * 防止业务拒绝（例如无可撤销操作）把正在进行的记分页覆盖为只读态。
     */
    fun isUsable(matchId: Long): Boolean {
        val snapMatchId = this.matchId
        if (snapMatchId != null) {
            if (snapMatchId <= 0L) return false
            if (matchId > 0L && snapMatchId != matchId) return false
            return true
        }
        val snapId = this.id
        if (snapId != null) {
            if (snapId <= 0L) return false
            if (matchId > 0L && snapId != matchId) return false
            return true
        }
        val hasStatus = (status ?: 0) > 0
        val hasRole = !viewerRole.isNullOrBlank()
        val hasRevision = (serverRevision ?: 0L) > 0L
        val hasFormat = !matchFormat.isNullOrEmpty() || !snookerFormat.isNullOrEmpty()
        return hasStatus || hasRole || hasRevision || hasFormat
    }
}
