package cn.dianzaozao.zhuifen.features.match.live

import android.graphics.Bitmap
import cn.dianzaozao.zhuifen.app.CurrentMatchInfo
import cn.dianzaozao.zhuifen.core.domain.MatchLastAction
import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.platform.QrCodeGenerator
import cn.dianzaozao.zhuifen.core.realtime.RealtimeMessage
import cn.dianzaozao.zhuifen.core.realtime.WSMessageType
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.BoardLastScore
import cn.dianzaozao.zhuifen.features.match.rules.FinishConfirmInput
import cn.dianzaozao.zhuifen.features.match.rules.FinishConfirmView
import cn.dianzaozao.zhuifen.features.match.rules.FinishCountdown
import cn.dianzaozao.zhuifen.features.match.rules.FinishCountdownAnchor
import cn.dianzaozao.zhuifen.features.match.rules.LiveMatchSnapshot
import cn.dianzaozao.zhuifen.features.match.rules.MatchAction
import cn.dianzaozao.zhuifen.features.match.rules.MatchActionValue
import cn.dianzaozao.zhuifen.features.match.rules.MatchNavigation
import cn.dianzaozao.zhuifen.features.match.rules.MatchRoleView
import cn.dianzaozao.zhuifen.features.match.rules.MatchScoringTarget
import cn.dianzaozao.zhuifen.features.match.rules.PlayingViewerUi
import cn.dianzaozao.zhuifen.features.match.rules.PlayingViewerUiInput
import cn.dianzaozao.zhuifen.features.match.rules.PoolMatchFormat
import cn.dianzaozao.zhuifen.features.match.rules.PoolMatchFormatInput
import cn.dianzaozao.zhuifen.features.match.rules.ResultNavigationGuard
import cn.dianzaozao.zhuifen.features.match.rules.ScoringActionOption
import cn.dianzaozao.zhuifen.features.match.rules.SnookerBall
import cn.dianzaozao.zhuifen.features.match.rules.SnookerDial
import cn.dianzaozao.zhuifen.features.match.rules.SnookerFrame
import cn.dianzaozao.zhuifen.features.match.rules.SnookerFrameAction
import cn.dianzaozao.zhuifen.features.match.rules.SnookerFrameSettleInput
import cn.dianzaozao.zhuifen.features.match.rules.SnookerMatchFormat
import cn.dianzaozao.zhuifen.features.match.rules.SnookerMatchFormatInput
import cn.dianzaozao.zhuifen.features.match.rules.SnookerV2
import cn.dianzaozao.zhuifen.features.match.rules.SnookerV2FoulPayload
import cn.dianzaozao.zhuifen.features.match.rules.SnookerV2NoScorePayload
import cn.dianzaozao.zhuifen.features.match.rules.SnookerV2PotPayload
import cn.dianzaozao.zhuifen.features.match.rules.SnookerV2SnapshotInput
import cn.dianzaozao.zhuifen.features.match.rules.SnookerV2State
import java.time.Instant
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** 斯诺克 V2 犯规处理方式选项。 */
data class SnookerFoulResolutionOption(
    val value: String,
    val label: String,
)

/** 二维码点阵包装：具备结构相等性，支持纯 JVM 渲染与 Compose 稳定重组。 */
class LiveMatchQrMatrix(
    val modules: Array<BooleanArray>,
) {
    val width: Int get() = modules.firstOrNull()?.size ?: 0
    val height: Int get() = modules.size

    override fun equals(other: Any?): Boolean =
        this === other || (other is LiveMatchQrMatrix && modules.contentDeepEquals(other.modules))

    override fun hashCode(): Int = modules.contentDeepHashCode()
}

/** 实时计分页不可变 UI 状态快照，由 `LiveMatchModel.state` 驱动 Compose 渲染。 */
data class LiveMatchUiState(
    val phase: LiveMatchModel.Phase = LiveMatchModel.Phase.Loading,
    val gameType: Int = 3,
    val gameTypeName: String = "中式八球",
    val matchMode: String = "ranked",
    val status: Int? = null,
    val myScore: Int = 0,
    val opponentScore: Int = 0,
    val currentFrameMyScore: Int = 0,
    val currentFrameOpponentScore: Int = 0,
    val currentFrameStarted: Boolean = true,
    val currentRound: Int = 1,
    val totalRounds: Int = 0,
    val serverRevision: Long = 0L,
    val durationSeconds: Long = 0L,
    val myInfo: LiveMatchPlayerInfo = LiveMatchPlayerInfo(),
    val opponentInfo: LiveMatchPlayerInfo = LiveMatchPlayerInfo(),
    val isPlayer1: Boolean = true,
    val viewerRole: String = "player1",
    val refereeBound: Boolean = false,
    val refereeUserId: Long = 0L,
    val refereeName: String = "",
    val refereeAvatar: String = "",
    val canScore: Boolean = false,
    val canUndo: Boolean = false,
    val canFinish: Boolean = false,
    val canRequestFinish: Boolean = false,
    val canConfirmFinish: Boolean = false,
    val canDisputeFinish: Boolean = false,
    val canWithdrawFinish: Boolean = false,
    val finishState: String = "none",
    val finishRequestedBy: Long = 0L,
    val pageUserId: Long = 0L,
    val finishCountdownAnchor: FinishCountdownAnchor? = null,
    val nowValue: Instant = Instant.EPOCH,
    val challengeId: Long = 0L,
    val lastAction: MatchLastAction? = null,
    val isSyncing: Boolean = false,
    val isConnected: Boolean = false,
    // 赛制（中八、美九与斯诺克共用同一套编辑交互）
    val matchFormat: String = "",
    val targetWins: Int = 0,
    val canChangeMatchFormat: Boolean = false,
    val isFormatEditorShown: Boolean = false,
    val draftMatchFormat: String = PoolMatchFormat.FREE,
    val draftTargetWins: Int = 10,
    val isFormatSaving: Boolean = false,
    val formatError: String = "",
    val pendingLastFrame: LastFrameWin? = null,
    val snookerRulesVersion: Int = 0,
    val snookerFormat: String = SnookerMatchFormat.FREE,
    val snookerTargetWins: Int = 0,
    val canChangeSnookerFormat: Boolean = false,
    val isSnookerFormatEditorShown: Boolean = false,
    val draftSnookerFormat: String = SnookerMatchFormat.FREE,
    val draftSnookerTargetWins: Int = 3,
    val isSnookerFormatSaving: Boolean = false,
    val snookerFormatError: String = "",
    // 斯诺克 V1：红球与清彩进度由服务端下发
    val snookerRedBallCount: Int = 0,
    val snookerClearanceStarted: Boolean = false,
    val snookerClearedColors: List<Int> = emptyList(),
    val snookerExpectedClearanceScore: Int = 0,
    val snookerClearanceCompleted: Boolean = false,
    val snookerScoringActor: Int = 1,
    val snookerFoulingActor: Int = 1,
    // 斯诺克 V2：服务端权威局面与犯规编辑器草稿
    val snookerV2State: SnookerV2State = SnookerV2State(),
    val isSnookerDialColorsOpen: Boolean = false,
    val snookerDialActiveBall: Int = 0,
    val isSnookerFoulFanOpen: Boolean = false,
    val snookerFoulFanPenalty: Int = 0,
    val isSnookerFoulEditorShown: Boolean = false,
    val snookerFoulPenalty: Int = 4,
    val snookerFoulBallOnValue: Int = 2,
    val snookerFoulRedsRemoved: Int = 0,
    val snookerFoulResolution: String = "incoming_plays",
    val snookerFoulAndMiss: Boolean = false,
    val snookerMissSequenceEligible: Boolean = false,
    val snookerFreeBallAwarded: Boolean = false,
    val snookerFoulCueBallInHand: Boolean = false,
    val choice: LiveMatchChoice? = null,
    val concedeUndo: ConcedeUndo? = null,
    // 弹层、提示与导航信号
    val confirm: LiveMatchConfirm? = null,
    val toastMessage: String? = null,
    val destination: LiveMatchDestination? = null,
    val shouldDismiss: Boolean = false,
    // 裁判二维码
    val isRefereeQRCodePresented: Boolean = false,
    val isRefereeQRCodeLoading: Boolean = false,
    val refereeQRCodeContent: String = "",
    val refereeQRCodeMatrix: LiveMatchQrMatrix? = null,
    val refereeQRCodeBitmap: Bitmap? = null,
    val refereeQRCodeError: String = "",
) {
    // 展示派生

    val isReferee: Boolean get() = viewerRole == "referee"
    val isSpectator: Boolean get() = viewerRole == "spectator"
    val isSnookerV2: Boolean get() = gameType == 1 && snookerRulesVersion == 2

    /** 中式八球与美式九球：比分是赢下的局数，每局记一胜。 */
    val isPoolLayout: Boolean get() = PoolMatchFormat.isPoolMatchFormatGameType(gameType)
    val isPoolFormatVisible: Boolean
        get() = isPoolLayout &&
            matchFormat.isNotEmpty() &&
            matchFormat != PoolMatchFormat.LEGACY

    val viewerUi: PlayingViewerUi
        get() = MatchRoleView.resolvePlayingViewerUi(
            PlayingViewerUiInput(
                viewerRole = viewerRole,
                canScore = if (isSpectator) false else canScore,
                canUndo = if (isSpectator) false else canUndo,
                canFinish = if (isSpectator) false else canFinish,
                refereeName = refereeName,
                canRequestFinish = if (isSpectator) false else canRequestFinish,
                canConfirmFinish = if (isSpectator) false else canConfirmFinish,
                canDisputeFinish = if (isSpectator) false else canDisputeFinish,
                canWithdrawFinish = if (isSpectator) false else canWithdrawFinish,
                finishState = finishState,
                lastAction = lastAction,
            ),
        )

    val showCancelUnscoredButton: Boolean
        get() = MatchRoleView.canCancelUnscoredMatch(
            viewerRole = viewerRole,
            refereeBound = refereeBound,
            finishState = finishState,
            matchStatus = status,
            gameType = gameType,
            myScore = myScore,
            opponentScore = opponentScore,
            canFinish = canFinish,
            canRequestFinish = canRequestFinish,
        )

    val showUnscoredNineBallWaitHint: Boolean
        get() = !isSpectator &&
            !refereeBound &&
            viewerRole == "player2" &&
            finishState != "pending_confirmation" &&
            status != 2 &&
            status != 3 &&
            gameType == 2 &&
            myScore == 0 &&
            opponentScore == 0 &&
            !canFinish &&
            !canRequestFinish

    val gameSubtitle: String
        get() = if (isSpectator) "上方为整场 frame，下方同步当前局得分" else "上方为整场 frame，下方记录当前局得分"

    val scoreboardSubtitle: String
        get() = "$gameSubtitle · ${viewerUi.subtitleSuffix}"

    val matchModeText: String
        get() = if (matchMode == "ranked") "排位赛" else "练习赛"

    val durationText: String
        get() = LiveMatchText.duration(durationSeconds)

    val currentRoundText: String
        get() = LiveMatchText.roundText(
            gameType = gameType,
            currentFrameStarted = currentFrameStarted,
            currentRound = currentRound,
        )

    val syncStatusText: String
        get() = if (isSyncing) "比分同步中" else "实时同步中"

    val actionPanelDescription: String
        get() = LiveMatchText.actionPanelDescription(
            canScore = canScore,
            readonlyHint = viewerUi.readonlyHint,
            gameType = gameType,
            isSnookerV2 = isSnookerV2,
            isReferee = isReferee,
            isSpectator = isSpectator,
        )

    val readonlyTitle: String
        get() = if (isSpectator) "当前为只读观赛" else "当前为只读"

    val readonlyDescription: String
        get() {
            if (viewerUi.readonlyHint.isNotEmpty()) return viewerUi.readonlyHint
            return if (isSpectator) "比分将随现场实时同步" else "请等待裁判完成记分操作"
        }

    val matchFormatLabel: String
        get() = PoolMatchFormat.label(matchFormat, targetWins = targetWins)

    val draftMatchFormatHint: String
        get() = PoolMatchFormat.hint(draftMatchFormat, targetWins = draftTargetWins)

    private val isFreeNormalFinish: Boolean
        get() = (isSnookerV2 && snookerFormat == SnookerMatchFormat.FREE) ||
            (isPoolFormatVisible && matchFormat == PoolMatchFormat.FREE)

    val finishButtonLabel: String
        get() = LiveMatchText.finishButtonLabel(isFreeNormalFinish = isFreeNormalFinish)

    val finishRequestButtonLabel: String
        get() = LiveMatchText.finishRequestButtonLabel(isFreeNormalFinish = isFreeNormalFinish)

    val showInviteRefereeAction: Boolean
        get() = !isReferee && !isSpectator && !refereeBound

    private fun winOptions(viewerRole: String, uiActor: Int): List<ScoringActionOption> = if (isPoolLayout) {
        MatchScoringTarget.buildPoolWinOptions(gameType = gameType, viewerRole = viewerRole, uiActor = uiActor)
    } else {
        MatchScoringTarget.buildJiuqiuWinOptions(viewerRole = viewerRole, uiActor = uiActor)
    }

    val winDialOptions: List<ScoringActionOption>
        get() = winOptions(viewerRole = viewerRole, uiActor = 2)

    val refereeWinGroups: List<LiveMatchWinGroup>
        get() = listOf(1, 2).map { actor ->
            LiveMatchWinGroup(
                actor = actor,
                label = MatchScoringTarget.resolveScoringParticipantLabel(
                    viewerRole = "referee",
                    uiActor = actor,
                ),
                foulScoringLabel = MatchScoringTarget.resolveScoringParticipantLabel(
                    viewerRole = "referee",
                    uiActor = if (actor == 1) 2 else 1,
                ),
                options = winOptions(viewerRole = "referee", uiActor = actor),
            )
        }

    /** 首局前修改赛制时占用拨盘的位置。 */
    val isPoolFormatEditorVisible: Boolean
        get() = isPoolFormatVisible && canChangeMatchFormat && isFormatEditorShown

    val isWinDialVisible: Boolean
        get() = (gameType == 2 || isPoolLayout) && viewerUi.showActionPanel

    /** 每次记分都会加分，0:0 时没有可撤销的操作。 */
    val hasRecordedWin: Boolean
        get() = myScore + opponentScore > 0

    val boardLastScore: BoardLastScore?
        get() = if (isPoolLayout) {
            MatchScoringTarget.resolvePoolLastWin(gameType = gameType, lastAction = lastAction, isPlayer1 = isPlayer1)
        } else {
            MatchScoringTarget.resolveJiuqiuLastScore(
                lastAction = lastAction,
                isPlayer1 = isPlayer1,
                labels = listOf(viewerUi.leftIdentity, viewerUi.rightIdentity),
            )
        }

    /** 等待滑动确认的最后一局。 */
    val lastFrameWin: LastFrameWin?
        get() = pendingLastFrame?.takeIf { isWinDialVisible && it.revision == serverRevision }

    /** 记下最后一局之后的整场比分。 */
    val lastFrameScoreText: String
        get() {
            val actor = lastFrameWin?.actor
            return "${myScore + if (actor == 1) 1 else 0} : ${opponentScore + if (actor == 2) 1 else 0}"
        }

    /** 抢 N 局才有明确的终点，对方直接补到目标局数；自由局数随时可以正常结束。 */
    val canConcedePoolMatch: Boolean
        get() = isPoolLayout && matchFormat == PoolMatchFormat.RACE_TO && viewerUi.showActionPanel

    // 斯诺克派生

    val viewerFixedActor: Int
        get() = if (isReferee) 0 else if (isPlayer1) 1 else 2

    val snookerFormatLabel: String
        get() = SnookerMatchFormat.label(snookerFormat, targetWins = snookerTargetWins)

    val snookerFormatHint: String
        get() = SnookerMatchFormat.hint(snookerFormat, targetWins = snookerTargetWins)

    val draftSnookerFormatHint: String
        get() = SnookerMatchFormat.hint(draftSnookerFormat, targetWins = draftSnookerTargetWins)

    val canStartNextSnookerFrameValue: Boolean
        get() = SnookerMatchFormat.canStartNextSnookerFrame(
            format = snookerFormat,
            targetWins = snookerTargetWins,
            myScore = myScore,
            opponentScore = opponentScore,
        )

    val snookerRedBallText: String
        get() = "红球 ${snookerRedBallCount.toString()}/15"

    val snookerRedBallRemaining: Int
        get() = max(15 - snookerRedBallCount, 0)

    val isSnookerRedDisabled: Boolean
        get() = gameType == 1 && (snookerRedBallCount >= 15 || !currentFrameStarted)

    private val snookerClearedColorNames: List<String>
        get() = snookerClearedColors.mapNotNull { score ->
            LiveMatchModel.snookerColorName(score).takeIf { it.isNotEmpty() }
        }

    val snookerNextClearanceColorName: String
        get() = LiveMatchModel.snookerColorName(snookerExpectedClearanceScore)

    val snookerRedHintText: String
        get() {
            if (!currentFrameStarted) {
                return "当前局已结束，可开始下一局，或直接结束整场比赛"
            }
            if (snookerClearanceCompleted) {
                return "清彩阶段已完成，请确认本局胜方"
            }
            if (snookerClearanceStarted) {
                val clearedText = if (snookerClearedColorNames.isEmpty()) {
                    ""
                } else {
                    "，已完成：${snookerClearedColorNames.joinToString("、")}"
                }
                val nextText = if (snookerNextClearanceColorName.isEmpty()) {
                    ""
                } else {
                    "，下一颗：$snookerNextClearanceColorName"
                }
                return "已进入清彩阶段，彩球需按顺序计分$clearedText$nextText"
            }
            if (isSnookerRedDisabled) return "本局红球已打完，请先记录最后一颗红球后的彩球"
            if (snookerRedBallRemaining <= 2) return "本局红球还剩 ${snookerRedBallRemaining.toString()} 颗"
            return "斯诺克最多打完15套红球"
        }

    fun isSnookerScoreDisabled(score: Int): Boolean {
        if (gameType != 1) return false
        if (!currentFrameStarted) return true
        if (score == 1) return isSnookerRedDisabled
        if (!snookerClearanceStarted) return false
        if (snookerExpectedClearanceScore > 0) {
            return score != snookerExpectedClearanceScore
        }
        return false
    }

    val snookerScoreTitle: String
        get() = if (isReferee) {
            "给${MatchScoringTarget.resolveScoringParticipantLabel(viewerRole = "referee", uiActor = snookerScoringActor)}计分"
        } else {
            "进球"
        }

    val snookerFoulTitle: String
        get() {
            if (isReferee) {
                val foulingLabel = MatchScoringTarget.resolveScoringParticipantLabel(
                    viewerRole = "referee",
                    uiActor = snookerFoulingActor,
                )
                val scoringLabel = MatchScoringTarget.resolveScoringParticipantLabel(
                    viewerRole = "referee",
                    uiActor = if (snookerFoulingActor == 1) 2 else 1,
                )
                return "${foulingLabel}犯规，给${scoringLabel}加分"
            }
            return "犯规"
        }

    val snookerV2PhaseLabel: String get() = SnookerV2.phaseLabel(snookerV2State)
    val snookerV2BallOnLabel: String get() = SnookerV2.ballOnLabel(snookerV2State)
    val snookerV2PotOptions: List<SnookerBall> get() = SnookerV2.potOptions(snookerV2State)
    val snookerColorOptions: List<SnookerBall> get() = SnookerV2.balls.drop(1)

    // 选手单向记分：进球只记对手，犯规只记自己，换手由下一杆推断；裁判按当前击球方逐杆记录。
    val snookerShotState: SnookerV2State
        get() = if (isReferee) {
            snookerV2State
        } else {
            SnookerV2.settleTurn(snookerV2State, actor = if (viewerFixedActor == 1) 2 else 1)
        }
    val snookerFoulState: SnookerV2State
        get() = if (isReferee) snookerV2State else SnookerV2.settleTurn(snookerV2State, actor = viewerFixedActor)
    val snookerFoulActorLabel: String get() = snookerActorLabel(snookerFoulState.striker)
    val snookerFoulScorerLabel: String
        get() {
            val actor = snookerFoulState.striker
            return if (actor == 1 || actor == 2) snookerActorLabel(if (actor == 1) 2 else 1) else "待确定"
        }
    val snookerDialView: SnookerDial.ViewState
        get() {
            val state = snookerShotState
            return SnookerDial.view(
                state = state,
                strikerLabel = snookerActorLabel(state.striker),
                oneWay = !isReferee,
                waiting = SnookerV2.isLastColorPending(snookerV2State, actor = viewerFixedActor),
                colorsOpen = isSnookerDialColorsOpen,
                activeBall = snookerDialActiveBall,
            )
        }
    val snookerFoulResolutions: List<SnookerFoulResolutionOption>
        get() {
            val offender = snookerFoulActorLabel
            val incoming = snookerFoulScorerLabel
            return listOf(
                SnookerFoulResolutionOption(value = "incoming_plays", label = "${incoming}从现状击球"),
                SnookerFoulResolutionOption(value = "offender_plays_from_left", label = "由${offender}从现状继续"),
                SnookerFoulResolutionOption(value = "offender_replays_original", label = "复原球位，由${offender}重打"),
            )
        }
    val snookerFoulMinimumPenalty: Int
        get() = SnookerV2.minimumPenalty(snookerFoulState, ballOnValue = snookerFoulBallOnValue)

    /** 选手滑选犯规时的最低罚分；其余犯规细节只有裁判记录。 */
    val snookerPlayerFoulMinimum: Int
        get() = SnookerV2.minimumPenalty(snookerFoulState, ballOnValue = 2)

    val snookerDialTip: String
        get() = when {
            !canRecordSnookerStroke -> snookerV2BallOnLabel
            !isSnookerFoulFanOpen -> snookerDialView.tip
            snookerFoulFanPenalty > 0 -> "犯规 ${snookerFoulFanPenalty.toString()} 分"
            else -> "滑到罚分上松手记录"
        }

    val snookerRemainingPoints: Int get() = SnookerV2.remainingPoints(snookerV2State)
    val isOverScoredByOpponent: Boolean
        get() = SnookerV2.isOverScored(snookerV2State, score = currentFrameMyScore, opponentScore = currentFrameOpponentScore)
    val isSnookerOverScored: Boolean
        get() = isOverScoredByOpponent ||
            SnookerV2.isOverScored(snookerV2State, score = currentFrameOpponentScore, opponentScore = currentFrameMyScore)
    val canConcedeSnookerFrame: Boolean
        get() = !isReferee && canRecordSnookerStroke && isOverScoredByOpponent

    /** 认输这一局后对方即达到赛制终点，整场比赛随之结束。 */
    private val isConcedingMatchPoint: Boolean
        get() = !SnookerMatchFormat.canStartNextSnookerFrame(
            format = snookerFormat,
            targetWins = snookerTargetWins,
            myScore = myScore,
            opponentScore = opponentScore + 1,
        )
    val concedeSliderLabel: String
        get() = if (isConcedingMatchPoint) "右滑认输，结束比赛" else "右滑认输本局"
    val showConcedeUndo: Boolean
        get() = concedeUndo?.revision == serverRevision

    val canRespondToSnookerConcession: Boolean
        get() {
            val pendingActor = snookerV2State.pendingConcessionActor
            return pendingActor > 0 && (isReferee || viewerFixedActor == (if (pendingActor == 1) 2 else 1))
        }

    fun canStartRespottedBlack(actor: Int): Boolean =
        canScore &&
            snookerV2State.respottedBlackPending &&
            snookerV2State.pendingConcessionActor == 0 &&
            (actor == 1 || actor == 2)

    val isSnookerV2ScorePanelVisible: Boolean
        get() = currentFrameStarted && snookerV2State.pendingConcessionActor == 0

    val isChallengeMatchFinishSlider: Boolean
        get() = challengeId > 0L &&
            finishState != "pending_confirmation" &&
            (viewerUi.showFinishButton || (viewerUi.showFinishRequestButton == true))

    val finishSlideNote: String
        get() = FinishCountdown.buildSlideNote(
            ranked = canRequestFinish,
            opponentName = opponentInfo.nickname,
            myScore = myScore,
            opponentScore = opponentScore,
        )

    val finishSecondsLeft: Int
        get() = FinishCountdown.secondsLeft(finishCountdownAnchor, now = nowValue)

    val finishConfirmView: FinishConfirmView
        get() = FinishCountdown.resolveConfirmView(
            FinishConfirmInput(
                finishState = finishState,
                secondsLeft = finishSecondsLeft,
                isRequester = finishRequestedBy > 0L && finishRequestedBy == pageUserId,
                opponentName = opponentInfo.nickname,
                myScore = myScore,
                opponentScore = opponentScore,
                canWithdrawFinish = canWithdrawFinish,
                canConfirmFinish = canConfirmFinish,
                canDisputeFinish = canDisputeFinish,
                viewerRole = viewerRole,
            ),
        )

    val showFinishConfirmDialog: Boolean
        get() {
            val view = finishConfirmView
            return view.visible && view.role == "responder" && !view.finishing
        }

    val showFinishConfirmPanel: Boolean
        get() = finishConfirmView.visible && !showFinishConfirmDialog

    /** 斯诺克 V2 使用选手视角布局：大比分记分牌 + 彩球拨盘，次要操作收进右上角菜单。 */
    val isSnookerV2Layout: Boolean get() = gameType == 1 && isSnookerV2

    /** 九球追分、中式八球与美式九球沿用同一套记分牌：比分就是整场总分或局数，不标击球方。 */
    val isBoardLayout: Boolean get() = isSnookerV2Layout || gameType == 2 || isPoolLayout

    /** 当前击球方在记分牌上的位置：0 左、1 右、-1 未确定。左侧固定是选手1视角下的己方。 */
    val snookerV2StrikerSide: Int
        get() {
            val striker = snookerV2State.striker
            if (striker != 1 && striker != 2) return -1
            val leftActor = if (isPlayer1) 1 else 2
            return if (striker == leftActor) 0 else 1
        }

    val isSnookerDialVisible: Boolean
        get() = isSnookerV2Layout &&
            viewerUi.showActionPanel &&
            isSnookerV2ScorePanelVisible &&
            !snookerV2State.respottedBlackPending

    val canRecordSnookerStroke: Boolean
        get() = isSnookerDialVisible && snookerV2State.striker in 1..2

    /** 未进球只能记当前击球方；选手只能记对手，轮到自己时不可用。 */
    val canRecordSnookerMiss: Boolean
        get() = canRecordSnookerStroke && (isReferee || snookerV2State.striker != viewerFixedActor)

    private val canDecideSnookerFrame: Boolean
        get() = currentFrameStarted &&
            !snookerV2State.respottedBlackPending &&
            snookerV2State.pendingConcessionActor == 0

    private val snookerV2MenuOptions: List<LiveMatchMenuOption>
        get() = buildList {
            if (showInviteRefereeAction) {
                add(LiveMatchMenuOption(kind = LiveMatchMenuOption.Kind.INVITE_REFEREE, title = "邀请裁判"))
            }
            if (canChangeSnookerFormat) {
                add(LiveMatchMenuOption(kind = LiveMatchMenuOption.Kind.SNOOKER_FORMAT, title = "对局赛制"))
            }
            if (isReferee) {
                if (canDecideSnookerFrame && viewerUi.showActionPanel) {
                    add(LiveMatchMenuOption(kind = LiveMatchMenuOption.Kind.AWARD_FRAME_PLAYER1, title = "本局判给选手1"))
                    add(LiveMatchMenuOption(kind = LiveMatchMenuOption.Kind.AWARD_FRAME_PLAYER2, title = "本局判给选手2"))
                    add(LiveMatchMenuOption(kind = LiveMatchMenuOption.Kind.RECORD_CONCESSION, title = "记录双方已接受的认输"))
                }
            } else if (!isSpectator) {
                add(LiveMatchMenuOption(kind = LiveMatchMenuOption.Kind.CONCEDE_MATCH, title = "认输整场比赛"))
            }
        }

    val menuOptions: List<LiveMatchMenuOption>
        get() {
            // 对局还没读到时，角色和球种都是默认值，不能给出操作。
            if (phase != LiveMatchModel.Phase.Ready) return emptyList()
            // 斯诺克 V2 的邀请裁判、赛制与认输都只在菜单里，约球结束滑块下也要保留。
            if (isSnookerV2Layout) return snookerV2MenuOptions
            // 其余球种的结束入口在底部栏，中八与美九的赛制在记分牌上改，菜单里只有邀请裁判和整场认输。
            if (isBoardLayout) {
                return buildList {
                    if (showInviteRefereeAction) {
                        add(LiveMatchMenuOption(kind = LiveMatchMenuOption.Kind.INVITE_REFEREE, title = "邀请裁判"))
                    }
                    if (canConcedePoolMatch && isReferee) {
                        add(LiveMatchMenuOption(kind = LiveMatchMenuOption.Kind.CONCEDE_MATCH_PLAYER1, title = "选手1认输整场比赛"))
                        add(LiveMatchMenuOption(kind = LiveMatchMenuOption.Kind.CONCEDE_MATCH_PLAYER2, title = "选手2认输整场比赛"))
                    } else if (canConcedePoolMatch) {
                        add(LiveMatchMenuOption(kind = LiveMatchMenuOption.Kind.CONCEDE_MATCH, title = "认输整场比赛"))
                    }
                }
            }
            if (isChallengeMatchFinishSlider) return emptyList()
            return listOf(LiveMatchMenuOption(kind = LiveMatchMenuOption.Kind.FINISH_MATCH, title = "结束对局"))
        }

    fun snookerActorLabel(actor: Int): String {
        if (actor != 1 && actor != 2) return "待确定"
        if (isReferee) return if (actor == 1) "选手1" else "选手2"
        val myActor = if (isPlayer1) 1 else 2
        return if (actor == myActor) "我方" else "对手"
    }
}

/** 实时计分页的核心状态：三种入口读取、修订号收敛、角色能力、统一写锁、结束流程与赛场消息。 */
class LiveMatchModel(
    private val session: SessionStore,
    val matchId: Long,
    val entry: LiveMatchEntry = LiveMatchEntry.AUTOMATIC,
    private val api: LiveMatchApi = LiveMatchApi(session = session),
    private val channel: LiveMatchChannel = MatchRealtimeLiveChannel(session = session),
    private val now: () -> Instant = Instant::now,
    private val sleepMs: suspend (Long) -> Unit = { durationMs -> delay(durationMs) },
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val qrMatrixEncoder: (String) -> Array<BooleanArray>? = { content ->
        QrCodeGenerator.encodeMatrix(content = content, sizePx = 240)
    },
    private val qrBitmapGenerator: (String) -> Bitmap? = { content ->
        runCatching { QrCodeGenerator.generateBitmap(content = content, sizePx = 240) }.getOrNull()
    },
    onMatchSettled: () -> Unit = {},
    onRankInvalidated: () -> Unit = {},
) {
    sealed interface Phase {
        data object Loading : Phase
        data object Ready : Phase
        data class Failed(val message: String) : Phase
    }

    private enum class FinishSubmission {
        REQUEST,
        CONFIRM,
        DISPUTE,
        WITHDRAW,
    }

    private data class DecodedSnapshot(
        val snapshot: LiveMatchSnapshot,
        val hasLastActionKey: Boolean,
    )

    private val stateLock = Any()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var onMatchSettledHandler: () -> Unit = onMatchSettled
    private var onRankInvalidatedHandler: () -> Unit = onRankInvalidated

    // 生命周期内部状态（均受 stateLock 保护）
    private var isPreloaded = false
    private var pageIdentity: SessionIdentity? = session.currentIdentity
    private var didStart = false
    private var loadToken = 0
    private var messageToken: UUID? = null
    private var settleJob: Job? = null
    private var concedeUndoJob: Job? = null
    private var didScheduleSettle = false
    private var qrToken = 0
    private var isLeaving = false
    private var isVisible = true
    private var writeInFlight = false
    private var finishActionBusy = false
    private var pendingFinishAction: SnookerFrameAction? = null
    private val resultNavigationGuard = ResultNavigationGuard()
    private var choiceHandler: ((Int) -> Unit)? = null
    private var pendingAwardWinner: Int? = null

    /** 弹窗里写明的认输方与当时的修订号；比分变了就不再提交。 */
    private var pendingConcession: Pair<Int, Long>? = null

    private val _state = MutableStateFlow(
        LiveMatchUiState(
            pageUserId = session.currentIdentity?.userId ?: 0L,
            nowValue = now(),
        ),
    )
    val state: StateFlow<LiveMatchUiState> = _state.asStateFlow()

    // 便捷读取属性（转发自 state.value，便于单测与视图直接访问）
    val phase: Phase get() = _state.value.phase
    val gameType: Int get() = _state.value.gameType
    val gameTypeName: String get() = _state.value.gameTypeName
    val matchMode: String get() = _state.value.matchMode
    val status: Int? get() = _state.value.status
    val myScore: Int get() = _state.value.myScore
    val opponentScore: Int get() = _state.value.opponentScore
    val currentFrameMyScore: Int get() = _state.value.currentFrameMyScore
    val currentFrameOpponentScore: Int get() = _state.value.currentFrameOpponentScore
    val currentFrameStarted: Boolean get() = _state.value.currentFrameStarted
    val currentRound: Int get() = _state.value.currentRound
    val totalRounds: Int get() = _state.value.totalRounds
    val serverRevision: Long get() = _state.value.serverRevision
    val durationSeconds: Long get() = _state.value.durationSeconds
    val myInfo: LiveMatchPlayerInfo get() = _state.value.myInfo
    val opponentInfo: LiveMatchPlayerInfo get() = _state.value.opponentInfo
    val isPlayer1: Boolean get() = _state.value.isPlayer1
    val viewerRole: String get() = _state.value.viewerRole
    val refereeBound: Boolean get() = _state.value.refereeBound
    val refereeUserId: Long get() = _state.value.refereeUserId
    val refereeName: String get() = _state.value.refereeName
    val refereeAvatar: String get() = _state.value.refereeAvatar
    val canScore: Boolean get() = _state.value.canScore
    val canUndo: Boolean get() = _state.value.canUndo
    val canFinish: Boolean get() = _state.value.canFinish
    val canRequestFinish: Boolean get() = _state.value.canRequestFinish
    val canConfirmFinish: Boolean get() = _state.value.canConfirmFinish
    val canDisputeFinish: Boolean get() = _state.value.canDisputeFinish
    val canWithdrawFinish: Boolean get() = _state.value.canWithdrawFinish
    val finishState: String get() = _state.value.finishState
    val finishRequestedBy: Long get() = _state.value.finishRequestedBy
    val challengeId: Long get() = _state.value.challengeId
    val lastAction: MatchLastAction? get() = _state.value.lastAction
    val isSyncing: Boolean get() = _state.value.isSyncing
    val isConnected: Boolean get() = _state.value.isConnected
    val matchFormat: String get() = _state.value.matchFormat
    val targetWins: Int get() = _state.value.targetWins
    val canChangeMatchFormat: Boolean get() = _state.value.canChangeMatchFormat
    val isFormatEditorShown: Boolean get() = _state.value.isFormatEditorShown
    val draftMatchFormat: String get() = _state.value.draftMatchFormat
    val draftTargetWins: Int get() = _state.value.draftTargetWins
    val isFormatSaving: Boolean get() = _state.value.isFormatSaving
    val formatError: String get() = _state.value.formatError
    val snookerRulesVersion: Int get() = _state.value.snookerRulesVersion
    val snookerFormat: String get() = _state.value.snookerFormat
    val snookerTargetWins: Int get() = _state.value.snookerTargetWins
    val canChangeSnookerFormat: Boolean get() = _state.value.canChangeSnookerFormat
    val isSnookerFormatEditorShown: Boolean get() = _state.value.isSnookerFormatEditorShown
    val draftSnookerFormat: String get() = _state.value.draftSnookerFormat
    val draftSnookerTargetWins: Int get() = _state.value.draftSnookerTargetWins
    val isSnookerFormatSaving: Boolean get() = _state.value.isSnookerFormatSaving
    val snookerFormatError: String get() = _state.value.snookerFormatError
    val snookerRedBallCount: Int get() = _state.value.snookerRedBallCount
    val snookerClearanceStarted: Boolean get() = _state.value.snookerClearanceStarted
    val snookerClearedColors: List<Int> get() = _state.value.snookerClearedColors
    val snookerExpectedClearanceScore: Int get() = _state.value.snookerExpectedClearanceScore
    val snookerClearanceCompleted: Boolean get() = _state.value.snookerClearanceCompleted
    val snookerScoringActor: Int get() = _state.value.snookerScoringActor
    val snookerFoulingActor: Int get() = _state.value.snookerFoulingActor
    val snookerV2State: SnookerV2State get() = _state.value.snookerV2State
    val isSnookerDialColorsOpen: Boolean get() = _state.value.isSnookerDialColorsOpen
    val isSnookerFoulEditorShown: Boolean get() = _state.value.isSnookerFoulEditorShown
    val snookerFoulPenalty: Int get() = _state.value.snookerFoulPenalty
    val snookerFoulBallOnValue: Int get() = _state.value.snookerFoulBallOnValue
    val snookerFoulRedsRemoved: Int get() = _state.value.snookerFoulRedsRemoved
    val snookerFoulResolution: String get() = _state.value.snookerFoulResolution
    val snookerFoulAndMiss: Boolean get() = _state.value.snookerFoulAndMiss
    val snookerMissSequenceEligible: Boolean get() = _state.value.snookerMissSequenceEligible
    val snookerFreeBallAwarded: Boolean get() = _state.value.snookerFreeBallAwarded
    val snookerFoulCueBallInHand: Boolean get() = _state.value.snookerFoulCueBallInHand
    val choice: LiveMatchChoice? get() = _state.value.choice
    val confirm: LiveMatchConfirm? get() = _state.value.confirm
    val toastMessage: String? get() = _state.value.toastMessage
    val destination: LiveMatchDestination? get() = _state.value.destination
    val shouldDismiss: Boolean get() = _state.value.shouldDismiss
    val isRefereeQRCodePresented: Boolean get() = _state.value.isRefereeQRCodePresented
    val isRefereeQRCodeLoading: Boolean get() = _state.value.isRefereeQRCodeLoading
    val refereeQRCodeContent: String get() = _state.value.refereeQRCodeContent
    val refereeQRCodeMatrix: LiveMatchQrMatrix? get() = _state.value.refereeQRCodeMatrix
    val refereeQRCodeBitmap: Bitmap? get() = _state.value.refereeQRCodeBitmap
    val refereeQRCodeError: String get() = _state.value.refereeQRCodeError

    val isReferee: Boolean get() = _state.value.isReferee
    val isSpectator: Boolean get() = _state.value.isSpectator
    val isSnookerV2: Boolean get() = _state.value.isSnookerV2
    val isPoolLayout: Boolean get() = _state.value.isPoolLayout
    val isPoolFormatVisible: Boolean get() = _state.value.isPoolFormatVisible
    val viewerUi: PlayingViewerUi get() = _state.value.viewerUi
    val showCancelUnscoredButton: Boolean get() = _state.value.showCancelUnscoredButton
    val showUnscoredNineBallWaitHint: Boolean get() = _state.value.showUnscoredNineBallWaitHint
    val gameSubtitle: String get() = _state.value.gameSubtitle
    val scoreboardSubtitle: String get() = _state.value.scoreboardSubtitle
    val matchModeText: String get() = _state.value.matchModeText
    val durationText: String get() = _state.value.durationText
    val currentRoundText: String get() = _state.value.currentRoundText
    val syncStatusText: String get() = _state.value.syncStatusText
    val actionPanelDescription: String get() = _state.value.actionPanelDescription
    val readonlyTitle: String get() = _state.value.readonlyTitle
    val readonlyDescription: String get() = _state.value.readonlyDescription
    val matchFormatLabel: String get() = _state.value.matchFormatLabel
    val draftMatchFormatHint: String get() = _state.value.draftMatchFormatHint
    val finishButtonLabel: String get() = _state.value.finishButtonLabel
    val finishRequestButtonLabel: String get() = _state.value.finishRequestButtonLabel
    val showInviteRefereeAction: Boolean get() = _state.value.showInviteRefereeAction
    val winDialOptions: List<ScoringActionOption> get() = _state.value.winDialOptions
    val refereeWinGroups: List<LiveMatchWinGroup> get() = _state.value.refereeWinGroups
    val isPoolFormatEditorVisible: Boolean get() = _state.value.isPoolFormatEditorVisible
    val isWinDialVisible: Boolean get() = _state.value.isWinDialVisible
    val hasRecordedWin: Boolean get() = _state.value.hasRecordedWin
    val boardLastScore: BoardLastScore? get() = _state.value.boardLastScore
    val lastFrameWin: LastFrameWin? get() = _state.value.lastFrameWin
    val lastFrameScoreText: String get() = _state.value.lastFrameScoreText
    val viewerFixedActor: Int get() = _state.value.viewerFixedActor
    val snookerFormatLabel: String get() = _state.value.snookerFormatLabel
    val snookerFormatHint: String get() = _state.value.snookerFormatHint
    val draftSnookerFormatHint: String get() = _state.value.draftSnookerFormatHint
    val canStartNextSnookerFrameValue: Boolean get() = _state.value.canStartNextSnookerFrameValue
    val snookerRedBallText: String get() = _state.value.snookerRedBallText
    val snookerRedBallRemaining: Int get() = _state.value.snookerRedBallRemaining
    val isSnookerRedDisabled: Boolean get() = _state.value.isSnookerRedDisabled
    val snookerNextClearanceColorName: String get() = _state.value.snookerNextClearanceColorName
    val snookerRedHintText: String get() = _state.value.snookerRedHintText
    fun isSnookerScoreDisabled(score: Int): Boolean = _state.value.isSnookerScoreDisabled(score)
    val snookerScoreTitle: String get() = _state.value.snookerScoreTitle
    val snookerFoulTitle: String get() = _state.value.snookerFoulTitle
    val snookerV2PhaseLabel: String get() = _state.value.snookerV2PhaseLabel
    val snookerV2BallOnLabel: String get() = _state.value.snookerV2BallOnLabel
    val snookerFoulState: SnookerV2State get() = _state.value.snookerFoulState
    val isSnookerFoulFanOpen: Boolean get() = _state.value.isSnookerFoulFanOpen
    val snookerDialTip: String get() = _state.value.snookerDialTip
    val snookerPlayerFoulMinimum: Int get() = _state.value.snookerPlayerFoulMinimum
    val snookerRemainingPoints: Int get() = _state.value.snookerRemainingPoints
    val isSnookerOverScored: Boolean get() = _state.value.isSnookerOverScored
    val canConcedeSnookerFrame: Boolean get() = _state.value.canConcedeSnookerFrame
    val concedeSliderLabel: String get() = _state.value.concedeSliderLabel
    val showConcedeUndo: Boolean get() = _state.value.showConcedeUndo
    val snookerFoulActorLabel: String get() = _state.value.snookerFoulActorLabel
    val snookerV2PotOptions: List<SnookerBall> get() = _state.value.snookerV2PotOptions
    val snookerColorOptions: List<SnookerBall> get() = _state.value.snookerColorOptions
    val snookerFoulResolutions: List<SnookerFoulResolutionOption> get() = _state.value.snookerFoulResolutions
    val snookerFoulScorerLabel: String get() = _state.value.snookerFoulScorerLabel
    val snookerDialView: SnookerDial.ViewState get() = _state.value.snookerDialView
    val snookerFoulMinimumPenalty: Int get() = _state.value.snookerFoulMinimumPenalty
    val canRespondToSnookerConcession: Boolean get() = _state.value.canRespondToSnookerConcession
    fun canStartRespottedBlack(actor: Int): Boolean = _state.value.canStartRespottedBlack(actor)
    val isSnookerV2ScorePanelVisible: Boolean get() = _state.value.isSnookerV2ScorePanelVisible
    val isSnookerV2Layout: Boolean get() = _state.value.isSnookerV2Layout
    val isBoardLayout: Boolean get() = _state.value.isBoardLayout
    val snookerV2StrikerSide: Int get() = _state.value.snookerV2StrikerSide
    val isSnookerDialVisible: Boolean get() = _state.value.isSnookerDialVisible
    val isChallengeMatchFinishSlider: Boolean get() = _state.value.isChallengeMatchFinishSlider
    val finishSlideNote: String get() = _state.value.finishSlideNote
    val finishSecondsLeft: Int get() = _state.value.finishSecondsLeft
    val finishConfirmView: FinishConfirmView get() = _state.value.finishConfirmView
    val showFinishConfirmDialog: Boolean get() = _state.value.showFinishConfirmDialog
    val showFinishConfirmPanel: Boolean get() = _state.value.showFinishConfirmPanel
    val menuOptions: List<LiveMatchMenuOption> get() = _state.value.menuOptions
    fun snookerActorLabel(actor: Int): String = _state.value.snookerActorLabel(actor)

    /** 结算回调依赖环境里的 `ActivityStore`，允许视图在拿到依赖后注入。 */
    fun setSettlementHandlers(
        onMatchSettled: () -> Unit,
        onRankInvalidated: () -> Unit,
    ) {
        synchronized(stateLock) {
            this.onMatchSettledHandler = onMatchSettled
            this.onRankInvalidatedHandler = onRankInvalidated
        }
    }

    private fun emitMatchSettled() {
        val handler = synchronized(stateLock) { onMatchSettledHandler }
        handler()
    }

    private fun emitRankInvalidated() {
        val handler = synchronized(stateLock) { onRankInvalidatedHandler }
        handler()
    }

    private inline fun mutateStateLocked(transform: (LiveMatchUiState) -> LiveMatchUiState): LiveMatchUiState {
        val next = transform(_state.value)
        _state.value = next
        return next
    }

    private inline fun mutateState(transform: (LiveMatchUiState) -> LiveMatchUiState): LiveMatchUiState =
        synchronized(stateLock) { mutateStateLocked(transform) }

    // 入口

    /** 快照测试或外部调用可能先初始化；页面 `LaunchedEffect` 重复触发时直接返回，避免二次加载。 */
    suspend fun start() {
        val shouldStart = synchronized(stateLock) {
            if (didStart) {
                false
            } else {
                didStart = true
                true
            }
        }
        if (!shouldStart) return
        val token = channel.observeLive { message -> handle(message) }
        synchronized(stateLock) {
            if (isLeaving) {
                // 若在注册观察前已 stop，则立即退订避免泄漏。
                messageToken = null
            } else {
                messageToken = token
            }
        }
        if (synchronized(stateLock) { isLeaving }) {
            channel.stopObservingLive(token)
            return
        }
        load(showLoading = true)
    }

    suspend fun retry() {
        if (synchronized(stateLock) { isPreloaded }) return
        load(showLoading = true)
    }

    private suspend fun load(showLoading: Boolean) {
        val identity = session.currentIdentity
        val token = synchronized(stateLock) {
            loadToken += 1
            pageIdentity = identity
            mutateStateLocked { current ->
                current.copy(
                    pageUserId = identity?.userId ?: 0L,
                    phase = if (showLoading) Phase.Loading else current.phase,
                )
            }
            loadToken
        }

        try {
            val (detail, isPublic) = fetchDetail()
            if (!isCurrentLoad(token, identity)) return
            val match = detail.match
                ?: throw ApiError(message = "对局不存在或无权查看", kind = ApiError.Kind.BUSINESS)

            val applied = applyDetail(match, isPublic = isPublic)

            if (applied.isSpectator) {
                if (match.status == 2) {
                    navigateToResultOnce()
                    return
                }
                if (match.status == 3) {
                    toast("该对局已取消")
                    leaveForHistory()
                    return
                }
            } else if (shouldCheckCurrentMatch(applied)) {
                val current = try {
                    api.current()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
                if (!isCurrentLoad(token, identity)) return
                val currentMatchId: Long? = if (current?.success == true) {
                    current.match?.id ?: 0L
                } else {
                    null
                }
                if (MatchNavigation.shouldLeavePlayingPage(
                        pageMatchId = matchId,
                        detailStatus = match.status,
                        currentMatchId = currentMatchId,
                    )
                ) {
                    leaveForHistory()
                    return
                }
                val currentMatch = current?.match
                if (currentMatch != null && currentMatch.id == matchId) {
                    applyCurrentMatch(currentMatch)
                }
            }

            mutateState { it.copy(phase = Phase.Ready) }
            connectChannel()
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            if (!isCurrentLoad(token, identity)) return
            if (!showLoading) return
            val message = (error as? ApiError)?.message ?: "加载对局失败，请重试"
            mutateState { it.copy(phase = Phase.Failed(message)) }
        }
    }

    private fun isCurrentLoad(token: Int, identity: SessionIdentity?): Boolean =
        synchronized(stateLock) { token == loadToken } && session.currentIdentity == identity

    private fun shouldCheckCurrentMatch(stateSnapshot: LiveMatchUiState): Boolean = when (entry) {
        LiveMatchEntry.SPECTATOR -> false
        LiveMatchEntry.PARTICIPANT, LiveMatchEntry.AUTOMATIC ->
            !stateSnapshot.isSpectator && session.currentIdentity != null
    }

    /**
     * 本人 / 裁判先读详情，无权限时回退公开详情；访客直接读公开详情。
     * 公开详情不带身份字段，返回 `true` 让调用方按观赛视角处理。
     */
    private suspend fun fetchDetail(): Pair<LiveMatchDetailResponse, Boolean> = when (entry) {
        LiveMatchEntry.SPECTATOR -> api.publicDetail(matchId) to true
        LiveMatchEntry.PARTICIPANT -> api.detail(matchId) to false
        LiveMatchEntry.AUTOMATIC -> {
            if (session.currentIdentity == null) {
                api.publicDetail(matchId) to true
            } else {
                var participantDetail: LiveMatchDetailResponse? = null
                try {
                    val detail = api.detail(matchId)
                    if (detail.success && detail.match != null) {
                        participantDetail = detail
                    }
                } catch (error: ApiError) {
                    if (error.kind != ApiError.Kind.BUSINESS && error.kind != ApiError.Kind.UNAUTHORIZED) {
                        throw error
                    }
                    // 登录用户看别人的公开对局：详情接口无权限时按观赛读取。
                }
                if (participantDetail != null) {
                    participantDetail to false
                } else {
                    api.publicDetail(matchId) to true
                }
            }
        }
    }

    private suspend fun connectChannel() {
        val (leaving, ready, spectator) = synchronized(stateLock) {
            val s = _state.value
            Triple(isLeaving, s.phase == Phase.Ready, s.isSpectator)
        }
        if (leaving || !ready) return
        try {
            channel.openLive(matchId = matchId, allowAnonymous = spectator)
            mutateState { it.copy(isConnected = channel.isConnected) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            mutateState { it.copy(isConnected = false) }
        }
    }

    // 快照应用

    private fun applyDetail(
        snapshot: LiveMatchSnapshot,
        isPublic: Boolean = false,
    ): LiveMatchUiState {
        var jobToCancel: Job? = null
        val updated = synchronized(stateLock) {
            val (next, cancelJob) = reduceDetailLocked(_state.value, snapshot, isPublic)
            jobToCancel = cancelJob
            _state.value = next
            next
        }
        jobToCancel?.cancel()
        return updated
    }

    private fun reduceDetailLocked(
        current: LiveMatchUiState,
        snapshot: LiveMatchSnapshot,
        isPublic: Boolean,
    ): Pair<LiveMatchUiState, Job?> {
        val nextViewerRole = when {
            !snapshot.viewerRole.isNullOrEmpty() -> snapshot.viewerRole
            isPublic -> "spectator"
            else -> current.viewerRole
        }
        val nextIsPlayer1 = if (nextViewerRole == "spectator") {
            true
        } else {
            snapshot.isPlayer1 ?: (nextViewerRole != "player2")
        }
        val nextGameType = if (snapshot.gameType != null && snapshot.gameType > 0) {
            snapshot.gameType
        } else {
            current.gameType
        }
        val nextGameTypeName = if (!snapshot.gameTypeName.isNullOrEmpty()) {
            snapshot.gameTypeName
        } else {
            LiveMatchText.gameTitle(nextGameType)
        }
        val nextMatchMode = if (!snapshot.matchMode.isNullOrEmpty()) {
            snapshot.matchMode
        } else {
            current.matchMode
        }
        val nextRevision = updatedRevision(current.serverRevision, snapshot.serverRevision)

        // 完整详情以服务端最新状态为准，避免重新加载后残留已被撤销的最近操作。
        var s = current.copy(
            viewerRole = nextViewerRole,
            isPlayer1 = nextIsPlayer1,
            gameType = nextGameType,
            gameTypeName = nextGameTypeName,
            matchMode = nextMatchMode,
            challengeId = snapshot.challengeId ?: current.challengeId,
            status = snapshot.status ?: current.status,
            serverRevision = nextRevision,
            lastAction = snapshot.lastAction,
        )
        val (afterCap, cancelJob) = reduceViewerCapabilitiesLocked(
            current = s,
            snapshot = snapshot,
            hasLastActionKey = false,
        )
        s = afterCap
        s = reduceScores(s, snapshot)
        s = reduceFrameScores(s, snapshot)
        s = s.copy(
            currentRound = snapshot.currentRound ?: s.currentRound,
            totalRounds = snapshot.totalRounds ?: s.totalRounds,
            durationSeconds = snapshot.durationSeconds ?: s.durationSeconds,
        )
        s = reducePlayerInfos(s, snapshot)
        s = reduceSnookerRoundState(s, snapshot)
        s = reducePoolMatchFormatState(s, snapshot)
        return s to cancelJob
    }

    /** 推送 / 写响应快照：零值或错场快照、修订号不前进的一律丢弃，避免旧响应或空快照覆盖新状态。 */
    private fun applySnapshot(
        snapshot: LiveMatchSnapshot,
        hasLastActionKey: Boolean,
    ): Boolean {
        if (!snapshot.isUsable(matchId)) return false
        var jobToCancel: Job? = null
        val applied = synchronized(stateLock) {
            val current = _state.value
            if (!shouldApplyIncomingRevision(current.serverRevision, snapshot.serverRevision)) {
                false
            } else {
                val (next, cancelJob) = reduceSnapshotLocked(current, snapshot, hasLastActionKey)
                jobToCancel = cancelJob
                _state.value = next
                true
            }
        }
        jobToCancel?.cancel()
        return applied
    }

    private fun reduceSnapshotLocked(
        current: LiveMatchUiState,
        snapshot: LiveMatchSnapshot,
        hasLastActionKey: Boolean,
    ): Pair<LiveMatchUiState, Job?> {
        var s = current.copy(
            serverRevision = updatedRevision(current.serverRevision, snapshot.serverRevision),
            challengeId = snapshot.challengeId ?: current.challengeId,
        )
        val (afterCap, cancelJob) = reduceViewerCapabilitiesLocked(
            current = s,
            snapshot = snapshot,
            hasLastActionKey = hasLastActionKey,
        )
        s = afterCap
        if (!snapshot.matchMode.isNullOrEmpty()) {
            s = s.copy(matchMode = snapshot.matchMode)
        }
        if (snapshot.status != null) {
            s = s.copy(status = snapshot.status)
        }
        s = reduceScores(s, snapshot)
        s = reduceFrameScores(s, snapshot)
        if (snapshot.currentRound != null && snapshot.currentRound > 0) {
            s = s.copy(currentRound = snapshot.currentRound)
        }
        if (snapshot.totalRounds != null) {
            s = s.copy(totalRounds = snapshot.totalRounds)
        }
        s = reduceSnookerRoundState(s, snapshot)
        s = reducePoolMatchFormatState(s, snapshot)
        return s to cancelJob
    }

    private fun reduceViewerCapabilitiesLocked(
        current: LiveMatchUiState,
        snapshot: LiveMatchSnapshot,
        hasLastActionKey: Boolean,
    ): Pair<LiveMatchUiState, Job?> {
        var s = current
        var cancelJob: Job? = null
        if (!snapshot.viewerRole.isNullOrEmpty()) {
            s = s.copy(viewerRole = snapshot.viewerRole)
        }
        if (snapshot.refereeBound != null) {
            s = s.copy(refereeBound = snapshot.refereeBound)
            if (snapshot.refereeBound) {
                qrToken += 1
                s = clearRefereeQRCodeFields(s)
            }
        }
        if (snapshot.refereeUserId != null) s = s.copy(refereeUserId = snapshot.refereeUserId)
        if (snapshot.refereeName != null) s = s.copy(refereeName = snapshot.refereeName)
        if (snapshot.refereeAvatar != null) s = s.copy(refereeAvatar = snapshot.refereeAvatar)
        if (snapshot.canScore != null) s = s.copy(canScore = snapshot.canScore)
        if (snapshot.canUndo != null) s = s.copy(canUndo = snapshot.canUndo)
        if (snapshot.canFinish != null) s = s.copy(canFinish = snapshot.canFinish)
        if (snapshot.canRequestFinish != null) s = s.copy(canRequestFinish = snapshot.canRequestFinish)
        if (snapshot.canConfirmFinish != null) s = s.copy(canConfirmFinish = snapshot.canConfirmFinish)
        if (snapshot.canDisputeFinish != null) s = s.copy(canDisputeFinish = snapshot.canDisputeFinish)
        if (snapshot.canWithdrawFinish != null) s = s.copy(canWithdrawFinish = snapshot.canWithdrawFinish)
        if (snapshot.finishState != null) {
            val normalizedFinish = snapshot.finishState.ifEmpty { "none" }
            s = s.copy(finishState = normalizedFinish)
            if (normalizedFinish != "pending_confirmation") {
                didScheduleSettle = false
                cancelJob = settleJob
                settleJob = null
            }
        }
        if (snapshot.finishRequestedBy != null) {
            s = s.copy(finishRequestedBy = snapshot.finishRequestedBy)
        }
        if (snapshot.finishRequestRemainingSeconds != null) {
            val timestamp = now()
            s = s.copy(
                finishCountdownAnchor = FinishCountdown.makeAnchor(
                    remainingSeconds = snapshot.finishRequestRemainingSeconds,
                    receivedAt = timestamp,
                ),
                nowValue = timestamp,
            )
            didScheduleSettle = false
            if (cancelJob == null) {
                cancelJob = settleJob
            }
            settleJob = null
        }
        if (hasLastActionKey) {
            s = s.copy(lastAction = snapshot.lastAction)
        }
        if (snapshot.canChangeMatchFormat != null) {
            s = s.copy(
                canChangeMatchFormat = snapshot.canChangeMatchFormat,
                isFormatEditorShown = if (!snapshot.canChangeMatchFormat) false else s.isFormatEditorShown,
            )
        }
        if (snapshot.canChangeSnookerFormat != null) {
            s = s.copy(
                canChangeSnookerFormat = snapshot.canChangeSnookerFormat,
                isSnookerFormatEditorShown = if (!snapshot.canChangeSnookerFormat) false else s.isSnookerFormatEditorShown,
            )
        }
        return s to cancelJob
    }

    private fun reduceScores(current: LiveMatchUiState, snapshot: LiveMatchSnapshot): LiveMatchUiState {
        if (snapshot.myScore != null && snapshot.opponentScore != null) {
            return current.copy(
                myScore = snapshot.myScore,
                opponentScore = snapshot.opponentScore,
            )
        }
        if (snapshot.player1Score != null || snapshot.player2Score != null) {
            return withServerScores(
                current = current,
                player1Score = snapshot.player1Score ?: 0,
                player2Score = snapshot.player2Score ?: 0,
            )
        }
        return current
    }

    private fun reduceFrameScores(current: LiveMatchUiState, snapshot: LiveMatchSnapshot): LiveMatchUiState {
        var s = current
        if (snapshot.currentFrameMyScore != null) {
            s = s.copy(currentFrameMyScore = snapshot.currentFrameMyScore)
        } else if (snapshot.currentFramePlayer1Score != null || snapshot.currentFramePlayer2Score != null) {
            s = withServerCurrentFrameScores(
                current = s,
                player1Score = snapshot.currentFramePlayer1Score ?: 0,
                player2Score = snapshot.currentFramePlayer2Score ?: 0,
            )
        }
        if (snapshot.currentFrameOpponentScore != null) {
            s = s.copy(currentFrameOpponentScore = snapshot.currentFrameOpponentScore)
        }
        if (snapshot.currentFrameStarted != null) {
            s = s.copy(currentFrameStarted = snapshot.currentFrameStarted)
        }
        return s
    }

    private fun reducePlayerInfos(current: LiveMatchUiState, snapshot: LiveMatchSnapshot): LiveMatchUiState {
        if (current.viewerRole == "spectator") {
            return current.copy(
                myInfo = LiveMatchPlayerInfo(
                    userId = snapshot.player1Id ?: 0L,
                    nickname = firstNonEmpty(snapshot.player1Name, "选手1"),
                    avatar = snapshot.player1Avatar.orEmpty(),
                ),
                opponentInfo = LiveMatchPlayerInfo(
                    userId = snapshot.player2Id ?: 0L,
                    nickname = firstNonEmpty(snapshot.player2Name, "选手2"),
                    avatar = snapshot.player2Avatar.orEmpty(),
                ),
            )
        }

        val myUserId = when (snapshot.isPlayer1) {
            true -> snapshot.player1Id ?: current.myInfo.userId
            false -> snapshot.player2Id ?: current.myInfo.userId
            null -> current.myInfo.userId
        }
        val myWinRateRaw = snapshot.myWinRate ?: current.myInfo.winRate.toDouble()
        val opponentWinRateRaw = snapshot.opponentWinRate ?: current.opponentInfo.winRate.toDouble()
        val nextMy = LiveMatchPlayerInfo(
            userId = myUserId,
            nickname = firstNonEmpty(snapshot.myName, firstNonEmpty(current.myInfo.nickname, "我")),
            avatar = snapshot.myAvatar ?: current.myInfo.avatar,
            vipLevel = snapshot.myVipLevel ?: current.myInfo.vipLevel,
            rankLevel = snapshot.myRankLevel ?: current.myInfo.rankLevel,
            winRate = if (myWinRateRaw.isFinite()) myWinRateRaw.roundToInt() else 0,
            maxScore = snapshot.myMaxScore ?: current.myInfo.maxScore,
        )
        val nextOpponent = LiveMatchPlayerInfo(
            userId = snapshot.opponentId ?: current.opponentInfo.userId,
            nickname = firstNonEmpty(snapshot.opponentName, firstNonEmpty(current.opponentInfo.nickname, "对手")),
            avatar = snapshot.opponentAvatar ?: current.opponentInfo.avatar,
            vipLevel = snapshot.opponentVipLevel ?: current.opponentInfo.vipLevel,
            rankLevel = snapshot.opponentRankLevel ?: current.opponentInfo.rankLevel,
            winRate = if (opponentWinRateRaw.isFinite()) opponentWinRateRaw.roundToInt() else 0,
            maxScore = snapshot.opponentMaxScore ?: current.opponentInfo.maxScore,
        )
        return current.copy(myInfo = nextMy, opponentInfo = nextOpponent)
    }

    private fun reduceSnookerRoundState(current: LiveMatchUiState, snapshot: LiveMatchSnapshot): LiveMatchUiState {
        // V1 的红球/清彩字段每次快照都要覆盖；它们与规则版本无关。
        var s = current.copy(
            snookerRedBallCount = snapshot.redBallCount ?: 0,
            snookerClearanceStarted = snapshot.snookerClearanceStarted == true,
            snookerClearedColors = snapshot.snookerClearedColors ?: emptyList(),
            snookerExpectedClearanceScore = snapshot.snookerExpectedClearanceScore ?: 0,
            snookerClearanceCompleted = snapshot.snookerClearanceCompleted == true,
        )
        val version = snapshot.snookerRulesVersion ?: return s
        val legacy = snapshot.bestOfFrames ?: 0
        val formatState = SnookerMatchFormat.normalize(
            SnookerMatchFormatInput(
                snookerFormat = snapshot.snookerFormat
                    ?: if (legacy > 0) SnookerMatchFormat.RACE_TO else SnookerMatchFormat.FREE,
                snookerTargetWins = snapshot.snookerTargetWins
                    ?: if (legacy > 0) legacy / 2 + 1 else 0,
            ),
        )
        val nextCanChangeSnookerFormat = snapshot.canChangeSnookerFormat ?: s.canChangeSnookerFormat
        val nextSnookerFormatEditorShown = if (snapshot.canChangeSnookerFormat == false) {
            false
        } else {
            s.isSnookerFormatEditorShown
        }
        val nextV2 = SnookerV2.normalizeState(
            SnookerV2SnapshotInput(
                snookerRulesVersion = snapshot.snookerRulesVersion,
                bestOfFrames = snapshot.bestOfFrames,
                startingActor = snapshot.startingActor,
                snookerPhase = snapshot.snookerPhase,
                snookerBallOn = snapshot.snookerBallOn,
                snookerStriker = snapshot.snookerStriker,
                snookerVisitNo = snapshot.snookerVisitNo,
                snookerCurrentBreak = snapshot.snookerCurrentBreak,
                snookerBreakBalls = snapshot.snookerBreakBalls,
                snookerRedsRemaining = snapshot.snookerRedsRemaining,
                snookerFreeBallAvailable = snapshot.snookerFreeBallAvailable,
                snookerCueBallInHand = snapshot.snookerCueBallInHand,
                snookerMissWarningActive = snapshot.snookerMissWarningActive,
                snookerRespottedBlackPending = snapshot.snookerRespottedBlackPending,
                snookerPendingConcessionActor = snapshot.snookerPendingConcessionActor,
                snookerPendingConcessionScope = snapshot.snookerPendingConcessionScope,
                snookerFrameEndReason = snapshot.snookerFrameEndReason,
                currentFrameStarted = snapshot.currentFrameStarted,
                status = snapshot.status,
            ),
        )
        val previousV2 = s.snookerV2State
        s = s.copy(
            snookerRulesVersion = version,
            snookerFormat = formatState.format,
            snookerTargetWins = formatState.targetWins,
            canChangeSnookerFormat = nextCanChangeSnookerFormat,
            isSnookerFormatEditorShown = nextSnookerFormatEditorShown,
            snookerV2State = nextV2,
        )
        if (version == 2) {
            // 局面推进后，旧局面上展开的彩球和选手的犯规草稿不再适用。
            val advanced = previousV2.striker != nextV2.striker ||
                previousV2.ballOn != nextV2.ballOn ||
                previousV2.redsRemaining != nextV2.redsRemaining
            if (advanced) {
                s = s.copy(
                    isSnookerDialColorsOpen = false,
                    snookerDialActiveBall = 0,
                    isSnookerFoulFanOpen = false,
                    snookerFoulFanPenalty = 0,
                )
            }
            val hideEditor = !s.canRecordSnookerStroke || !nextV2.currentFrameStarted ||
                nextV2.phase == "ended" ||
                nextV2.phase == "respotted_black_pending"
            if (hideEditor || (advanced && !s.isReferee)) {
                s = s.copy(isSnookerFoulEditorShown = false)
            }
            if (!hideEditor && !s.isSnookerFoulEditorShown) {
                // 裁判正在编辑时保留草稿，避免推送把刚选的罚分冲回默认值。
                val foulState = s.snookerFoulState
                val target = SnookerV2.ballOnValue(foulState)
                val foulBallOn = if (target >= 2) target else 2
                s = s.copy(
                    snookerFoulBallOnValue = foulBallOn,
                    snookerFoulPenalty = SnookerV2.minimumPenalty(foulState, ballOnValue = foulBallOn),
                    snookerFoulRedsRemoved = 0,
                )
            }
        }
        return s
    }

    private fun reducePoolMatchFormatState(current: LiveMatchUiState, snapshot: LiveMatchSnapshot): LiveMatchUiState {
        if (!PoolMatchFormat.isPoolMatchFormatGameType(snapshot.gameType ?: current.gameType)) {
            return current.copy(
                matchFormat = "",
                targetWins = 0,
                canChangeMatchFormat = false,
                isFormatEditorShown = false,
            )
        }
        var s = current
        if (snapshot.matchFormat != null || snapshot.targetWins != null) {
            val state = PoolMatchFormat.normalize(
                PoolMatchFormatInput(
                    matchFormat = snapshot.matchFormat,
                    targetWins = snapshot.targetWins,
                ),
            )
            s = s.copy(matchFormat = state.format, targetWins = state.targetWins)
        }
        if (snapshot.canChangeMatchFormat != null) {
            s = s.copy(
                canChangeMatchFormat = snapshot.canChangeMatchFormat,
                isFormatEditorShown = if (!snapshot.canChangeMatchFormat) false else s.isFormatEditorShown,
            )
        }
        return s
    }

    private fun applyCurrentMatch(match: CurrentMatchInfo) {
        mutateState { current ->
            var s = current.copy(
                serverRevision = updatedRevision(current.serverRevision, match.serverRevision),
                currentRound = match.currentRound,
            )
            if (PoolMatchFormat.isPoolMatchFormatGameType(match.gameType)) {
                val format = match.matchFormat
                val target = match.targetWins
                if (format != null && target != null) {
                    val formatState = PoolMatchFormat.normalize(
                        PoolMatchFormatInput(matchFormat = format, targetWins = target),
                    )
                    s = s.copy(matchFormat = formatState.format, targetWins = formatState.targetWins)
                }
                if (match.canChangeMatchFormat != null) {
                    s = s.copy(canChangeMatchFormat = match.canChangeMatchFormat)
                }
            }
            s
        }
    }

    // 修订号与比分视角换算

    private fun updatedRevision(current: Long, incoming: Long?): Long {
        if (incoming == null || incoming < 0L) return current
        return max(current, incoming)
    }

    /** 与小程序一致：缺失 / 非正数放行，只有低于本地修订的快照才丢弃。 */
    private fun shouldApplyIncomingRevision(current: Long, incoming: Long?): Boolean {
        if (incoming == null || incoming <= 0L) return true
        return incoming >= current
    }

    private fun withServerScores(
        current: LiveMatchUiState,
        player1Score: Int,
        player2Score: Int,
    ): LiveMatchUiState = if (current.isPlayer1) {
        current.copy(myScore = player1Score, opponentScore = player2Score)
    } else {
        current.copy(myScore = player2Score, opponentScore = player1Score)
    }

    private fun withServerCurrentFrameScores(
        current: LiveMatchUiState,
        player1Score: Int,
        player2Score: Int,
    ): LiveMatchUiState = if (current.isPlayer1) {
        current.copy(currentFrameMyScore = player1Score, currentFrameOpponentScore = player2Score)
    } else {
        current.copy(currentFrameMyScore = player2Score, currentFrameOpponentScore = player1Score)
    }

    // 实时消息

    private fun handle(message: RealtimeMessage) {
        when (message.type) {
            WSMessageType.sync -> {
                val decoded = decodeSnapshot(message.payload) ?: return
                handleSync(decoded)
            }
            WSMessageType.scoreUpdate -> {
                val decoded = decodeSnapshot(message.payload) ?: return
                handleScoreUpdate(decoded)
            }
            WSMessageType.roundEnd -> {
                val decoded = decodeSnapshot(message.payload) ?: return
                handleRoundEnd(decoded)
            }
            WSMessageType.roundStart -> {
                val decoded = decodeSnapshot(message.payload) ?: return
                handleRoundStart(decoded)
            }
            WSMessageType.matchEnd -> {
                val decoded = decodeSnapshot(message.payload) ?: return
                handleMatchEnd(decoded)
            }
            WSMessageType.matchRoleChanged -> {
                scope.launch { handleRoleChanged() }
            }
            WSMessageType.matchFinishRequest,
            WSMessageType.matchFinishConfirm,
            WSMessageType.matchFinishDispute,
            WSMessageType.matchFinishWithdraw,
            WSMessageType.matchFinishExpired,
            WSMessageType.matchFinishTimeout -> {
                val decoded = decodeFinishSnapshot(message.payload) ?: return
                handleFinishStateUpdate(decoded)
            }
            else -> Unit
        }
    }

    private fun decodeSnapshot(payload: ByteArray?): DecodedSnapshot? {
        if (payload == null) return null
        val obj = runCatching {
            snapshotJson.parseToJsonElement(payload.decodeToString())
        }.getOrNull() as? JsonObject ?: return null
        val snapshot = runCatching {
            snapshotJson.decodeFromJsonElement(LiveMatchSnapshot.serializer(), obj)
        }.getOrNull() ?: return null
        return DecodedSnapshot(
            snapshot = snapshot,
            hasLastActionKey = obj.containsKey("last_action"),
        )
    }

    /**
     * 结束状态消息把完整快照放在 `snapshot` 里，顶层只有修订号与结束状态；
     * 只读顶层会丢掉确认/异议能力与倒计时。
     */
    private fun decodeFinishSnapshot(payload: ByteArray?): DecodedSnapshot? {
        if (payload == null) return null
        val root = runCatching {
            snapshotJson.parseToJsonElement(payload.decodeToString())
        }.getOrNull() as? JsonObject ?: return null
        val target = (root["snapshot"] as? JsonObject) ?: root
        val snapshot = runCatching {
            snapshotJson.decodeFromJsonElement(LiveMatchSnapshot.serializer(), target)
        }.getOrNull() ?: return null
        return DecodedSnapshot(
            snapshot = snapshot,
            hasLastActionKey = target.containsKey("last_action"),
        )
    }

    private fun handleScoreUpdate(decoded: DecodedSnapshot) {
        val snapshot = decoded.snapshot
        if (!snapshot.isUsable(matchId)) return
        var jobToCancel: Job? = null
        synchronized(stateLock) {
            val current = _state.value
            if (!shouldApplyIncomingRevision(current.serverRevision, snapshot.serverRevision)) return
            val (afterSnap, cancelJob) = reduceSnapshotLocked(current, snapshot, decoded.hasLastActionKey)
            jobToCancel = cancelJob
            var s = afterSnap
            if (!decoded.hasLastActionKey) {
                s = s.copy(lastAction = null)
            }
            // 推送顶层的 my_score / opponent_score 恒为选手1视角，按 player1/player2 还原当前视角。
            s = withServerScores(
                current = s,
                player1Score = snapshot.player1Score ?: snapshot.myScore ?: 0,
                player2Score = snapshot.player2Score ?: snapshot.opponentScore ?: 0,
            )
            _state.value = s
        }
        jobToCancel?.cancel()
    }

    private fun handleRoundEnd(decoded: DecodedSnapshot) {
        val snapshot = decoded.snapshot
        if (!snapshot.isUsable(matchId)) return
        var jobToCancel: Job? = null
        synchronized(stateLock) {
            val current = _state.value
            if (!shouldApplyIncomingRevision(current.serverRevision, snapshot.serverRevision)) return
            val (afterSnap, cancelJob) = reduceSnapshotLocked(current, snapshot, decoded.hasLastActionKey)
            jobToCancel = cancelJob
            var s = afterSnap
            if (!decoded.hasLastActionKey) {
                s = s.copy(lastAction = null)
            }
            s = withServerScores(
                current = s,
                player1Score = snapshot.player1Score ?: snapshot.myScore ?: 0,
                player2Score = snapshot.player2Score ?: snapshot.opponentScore ?: 0,
            )
            // 一局结束时新局已经开始，只会是认输；认输方自己有撤销倒计时，不再提示。
            val conceder = if (snapshot.winner == 1) 2 else 1
            val message = when {
                // 其余球种一局就是一次加分，记分牌的变化已是反馈。
                s.gameType != 1 -> s.toastMessage
                s.isSnookerV2 && s.currentFrameStarted && conceder == s.viewerFixedActor -> s.toastMessage
                s.isSnookerV2 && s.currentFrameStarted ->
                    "${s.snookerActorLabel(conceder)}认输，第${s.currentRound.toString()}局开始"
                s.isSnookerV2 -> "本局已判给${s.snookerActorLabel(snapshot.winner ?: 0)}"
                s.isReferee -> "本局已判给${if (snapshot.winner == 1) "选手1" else "选手2"}"
                else -> {
                    val isMyWin = if (s.isPlayer1) snapshot.actor == "me" else snapshot.actor == "opponent"
                    if (isMyWin) "你赢得本局" else "对手赢得本局"
                }
            }
            _state.value = s.copy(toastMessage = message)
        }
        jobToCancel?.cancel()
    }

    private fun handleRoundStart(decoded: DecodedSnapshot) {
        val snapshot = decoded.snapshot
        if (!snapshot.isUsable(matchId)) return
        var jobToCancel: Job? = null
        synchronized(stateLock) {
            val current = _state.value
            if (!shouldApplyIncomingRevision(current.serverRevision, snapshot.serverRevision)) return
            var s = current.copy(
                serverRevision = updatedRevision(current.serverRevision, snapshot.serverRevision),
                currentFrameStarted = snapshot.currentFrameStarted != false,
                currentRound = snapshot.currentRound ?: current.currentRound,
            )
            s = withServerCurrentFrameScores(
                current = s,
                player1Score = snapshot.currentFramePlayer1Score ?: 0,
                player2Score = snapshot.currentFramePlayer2Score ?: 0,
            )
            val (afterSnap, cancelJob) = reduceSnapshotLocked(s, snapshot, decoded.hasLastActionKey)
            jobToCancel = cancelJob
            _state.value = afterSnap.copy(toastMessage = "第${afterSnap.currentRound.toString()}局开始")
        }
        jobToCancel?.cancel()
    }

    private fun handleSync(decoded: DecodedSnapshot) {
        val snapshot = decoded.snapshot
        if (!snapshot.isUsable(matchId)) {
            mutateState { it.copy(isSyncing = false) }
            return
        }
        var jobToCancel: Job? = null
        var applied = false
        synchronized(stateLock) {
            val current = _state.value
            if (!shouldApplyIncomingRevision(current.serverRevision, snapshot.serverRevision)) {
                _state.value = current.copy(isSyncing = false)
                return
            }
            val (afterSnap, cancelJob) = reduceSnapshotLocked(current, snapshot, decoded.hasLastActionKey)
            jobToCancel = cancelJob
            var s = afterSnap
            if (snapshot.player1Score != null || snapshot.player2Score != null) {
                s = withServerScores(
                    current = s,
                    player1Score = snapshot.player1Score ?: 0,
                    player2Score = snapshot.player2Score ?: 0,
                )
            }
            s = withServerCurrentFrameScores(
                current = s,
                player1Score = snapshot.currentFramePlayer1Score ?: 0,
                player2Score = snapshot.currentFramePlayer2Score ?: 0,
            )
            s = s.copy(
                currentFrameStarted = snapshot.currentFrameStarted != false,
                currentRound = snapshot.currentRound ?: s.currentRound,
                isSyncing = false,
            )
            _state.value = s
            applied = true
        }
        jobToCancel?.cancel()
        if (!applied) return

        if (snapshot.status == 2) {
            invalidateRankAfterSettlement(snapshot)
            emitMatchSettled()
            navigateToResultOnce()
        } else if (snapshot.status == 3) {
            emitMatchSettled()
            toast("该对局已取消")
            leaveForHistory()
        }
    }

    private fun handleFinishStateUpdate(decoded: DecodedSnapshot) {
        val snapshot = decoded.snapshot
        if (!applySnapshot(snapshot, hasLastActionKey = decoded.hasLastActionKey)) return
        invalidateRankAfterSettlement(snapshot)
        if (snapshot.status == 2) {
            emitMatchSettled()
            navigateToResultOnce()
            return
        }
        val currentFinishState = _state.value.finishState
        toast(if (currentFinishState == "pending_confirmation") "对局等待结束确认" else "对局结束状态已更新")
    }

    private fun handleMatchEnd(decoded: DecodedSnapshot) {
        val snapshot = decoded.snapshot
        val accepted = synchronized(stateLock) {
            val current = _state.value
            if (!shouldApplyIncomingRevision(current.serverRevision, snapshot.serverRevision)) {
                false
            } else {
                var s = current
                if (!snapshot.matchMode.isNullOrEmpty()) {
                    s = s.copy(matchMode = snapshot.matchMode)
                }
                if (snapshot.player1Score != null && snapshot.player2Score != null) {
                    s = withServerScores(s, snapshot.player1Score, snapshot.player2Score)
                }
                s = s.copy(serverRevision = updatedRevision(s.serverRevision, snapshot.serverRevision))
                _state.value = s
                true
            }
        }
        if (!accepted) return
        invalidateRankAfterSettlement(snapshot)
        emitMatchSettled()
        navigateToResultOnce()
    }

    private suspend fun handleRoleChanged() {
        val (token, spectator) = synchronized(stateLock) {
            loadToken to _state.value.isSpectator
        }
        val identity = session.currentIdentity
        try {
            val detail = if (spectator) {
                api.publicDetail(matchId)
            } else {
                api.detail(matchId)
            }
            if (!isCurrentLoad(token, identity)) return
            val match = detail.match ?: return
            val applied = applyDetail(match, isPublic = spectator)
            if (applied.isSpectator) {
                if (match.status == 2) {
                    navigateToResultOnce()
                    return
                }
                if (match.status == 3) {
                    toast("该对局已取消")
                    leaveForHistory()
                    return
                }
            } else if (MatchNavigation.shouldLeavePlayingPage(
                    pageMatchId = matchId,
                    detailStatus = match.status,
                    currentMatchId = null,
                )
            ) {
                leaveForHistory()
                return
            }
            if (channel.isConnected) {
                channel.requestLiveSync()
            }
            if (!applied.isSpectator) {
                val message = if (applied.canScore) {
                    "你已接管本场记分"
                } else {
                    applied.viewerUi.readonlyHint.ifEmpty { "本场已切换裁判记分" }
                }
                toast(message)
            } else if (applied.refereeBound) {
                toast(applied.viewerUi.readonlyHint.ifEmpty { "本场已切换裁判记分" })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // 角色变化的刷新失败保留当前视图，等待下一次同步修正。
        }
    }

    // 写操作

    private fun actionPayload(fields: Map<String, MatchActionValue> = emptyMap()): Map<String, MatchActionValue> {
        val baseRev = _state.value.serverRevision.toInt()
        val payload = LinkedHashMap<String, MatchActionValue>(fields.size + 1)
        payload.putAll(fields)
        payload["match_id"] = MatchActionValue.IntValue(matchId.toInt())
        return MatchAction.buildPayload(payload = payload, baseRevision = baseRev)
    }

    /** 所有普通写操作共用一把锁：进行中重复点击直接忽略，避免同一动作发两次。 */
    private suspend fun send(
        path: String,
        payload: Map<String, MatchActionValue>,
        successMessage: String?,
        failureMessage: String,
        businessFailureMessage: String? = null,
        onSuccess: ((LiveMatchWriteResponse) -> Unit)? = null,
    ): LiveMatchWriteResponse? {
        val acquired = synchronized(stateLock) {
            if (writeInFlight) {
                false
            } else {
                writeInFlight = true
                mutateStateLocked { it.copy(isSyncing = true) }
                true
            }
        }
        if (!acquired) return null
        val identity = session.currentIdentity
        return try {
            val response = api.perform(path = path, payload = payload)
            if (session.currentIdentity != identity) return null
            if (response.success == true) {
                applyWriteResponse(response)
                invalidateRankAfterSettlement(response)
                if (successMessage != null) {
                    toast(if (successMessage.isEmpty()) (response.message ?: "操作成功") else successMessage)
                }
                onSuccess?.invoke(response)
            } else {
                applyWriteResponse(response)
                toast(response.message ?: businessFailureMessage ?: failureMessage)
            }
            response
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            if (session.currentIdentity != identity) return null
            // 后端在 revision 冲突等业务拒绝响应里附带最新 snapshot，ApiClient 对 success=false 会抛 ApiError，需解码回写避免死锁。
            if (error is ApiError) {
                LiveMatchWriteResponse.decodeFromBytes(error.responseBody)?.let { failureResponse ->
                    applyWriteResponse(failureResponse)
                    invalidateRankAfterSettlement(failureResponse)
                    if (failureResponse.snapshot?.isUsable(matchId) == true && failureResponse.snapshot.status == 2) {
                        emitMatchSettled()
                        navigateToResultOnce()
                    }
                }
            }
            toast(
                writeFailureMessage(
                    error = error,
                    businessFallback = businessFailureMessage,
                    networkFallback = failureMessage,
                ),
            )
            null
        } finally {
            synchronized(stateLock) {
                writeInFlight = false
                mutateStateLocked { it.copy(isSyncing = false) }
            }
        }
    }

    private fun applyWriteResponse(response: LiveMatchWriteResponse) {
        val snapshot = response.snapshot
        if (snapshot != null && snapshot.isUsable(matchId)) {
            applySnapshot(snapshot, hasLastActionKey = response.snapshotHasLastActionKey)
            return
        }
        // 无有效权威快照的业务拒绝响应不得用缺省/零值字段覆盖本地权限与比分。
        if (response.success == false && response.accepted != true) {
            return
        }
        mutateState { current ->
            if (!shouldApplyIncomingRevision(current.serverRevision, response.serverRevision)) {
                current
            } else {
                var s = current.copy(
                    serverRevision = updatedRevision(current.serverRevision, response.serverRevision),
                )
                if (response.myScore != null) s = s.copy(myScore = response.myScore)
                if (response.opponentScore != null) s = s.copy(opponentScore = response.opponentScore)
                if (response.currentFrameStarted != null) {
                    s = s.copy(currentFrameStarted = response.currentFrameStarted)
                }
                if (response.currentFrameMyScore != null) {
                    s = s.copy(currentFrameMyScore = response.currentFrameMyScore)
                }
                if (response.currentFrameOpponentScore != null) {
                    s = s.copy(currentFrameOpponentScore = response.currentFrameOpponentScore)
                }
                if (response.finishState != null) {
                    s = s.copy(finishState = response.finishState.ifEmpty { "none" })
                }
                if (response.finishRequestedBy != null) {
                    s = s.copy(finishRequestedBy = response.finishRequestedBy)
                }
                s
            }
        }
    }

    suspend fun addRoundWin(winType: String, score: Int = 1, winnerActor: Int = 2) {
        val current = _state.value
        if (!ensure(current.canScore, "当前只有裁判可以记分")) return
        val winner = MatchScoringTarget.resolveMatchApiActor(
            viewerRole = current.viewerRole,
            isPlayer1 = current.isPlayer1,
            uiActor = winnerActor,
        )
        send(
            path = "/api/match/round/end",
            payload = actionPayload(
                mapOf(
                    "winner" to MatchActionValue.IntValue(winner),
                    "win_type" to MatchActionValue.StringValue(winType),
                    "score" to MatchActionValue.IntValue(score),
                ),
            ),
            successMessage = null,
            failureMessage = "操作失败",
            onSuccess = ::leaveIfSettled,
        )
    }

    /** 点一下记一局；记下就会立即结算整场时先等滑动确认，再点同一局或别的胜法只换选择。 */
    suspend fun tapWin(option: ScoringActionOption, actor: Int) {
        val current = _state.value
        if (current.isPoolLayout && PoolMatchFormat.willPoolWinSettleMatch(
                format = current.matchFormat,
                targetWins = current.targetWins,
                myScore = current.myScore,
                opponentScore = current.opponentScore,
                uiActor = actor,
                matchMode = current.matchMode,
                viewerRole = current.viewerRole,
            )
        ) {
            mutateState { it.copy(pendingLastFrame = LastFrameWin(option, actor, revision = current.serverRevision)) }
            return
        }
        cancelLastFrame()
        addRoundWin(winType = option.type, score = option.score, winnerActor = actor)
    }

    fun cancelLastFrame() {
        mutateState { it.copy(pendingLastFrame = null) }
    }

    suspend fun commitLastFrame() {
        val win = _state.value.lastFrameWin ?: return
        addRoundWin(winType = win.option.type, score = win.option.score, winnerActor = win.actor)
    }

    /** 正在打的一局判给对方，对方直接获胜。 */
    private fun offerPoolMatchConcession(actor: Int) {
        synchronized(stateLock) {
            val current = _state.value
            if (!current.canConcedePoolMatch) return
            val (left, right) = PoolMatchFormat.concededScore(
                targetWins = current.targetWins,
                myScore = current.myScore,
                opponentScore = current.opponentScore,
                uiActor = actor,
            )
            val loser = if (current.isReferee) "选手$actor" else ""
            pendingConcession = actor to current.serverRevision
            mutateStateLocked {
                it.copy(
                    confirm = LiveMatchConfirm(
                        kind = LiveMatchConfirmKind.CONCEDE_POOL_MATCH,
                        title = "${loser}认输整场比赛",
                        message = "最终比分记为 $left : $right，本场比赛将立即结束，${loser}按负场结算，不可撤销。",
                        confirmTitle = "确认认输",
                        cancelTitle = "取消",
                    ),
                )
            }
        }
    }

    private suspend fun concedePoolMatch(actor: Int, revision: Long) {
        val current = _state.value
        if (!current.canConcedePoolMatch) return
        if (revision != current.serverRevision) {
            toast("比分已更新，请重试")
            return
        }
        val apiActor = MatchScoringTarget.resolveMatchApiActor(
            viewerRole = current.viewerRole,
            isPlayer1 = current.isPlayer1,
            uiActor = actor,
        )
        send(
            path = "/api/match/concede",
            payload = actionPayload(mapOf("actor" to MatchActionValue.IntValue(apiActor))),
            successMessage = null,
            failureMessage = "认输失败，请重试",
            onSuccess = ::leaveIfSettled,
        )
    }

    private fun leaveIfSettled(response: LiveMatchWriteResponse) {
        if (response.snapshot?.status != 2) return
        emitMatchSettled()
        navigateToResultOnce()
    }

    suspend fun foul(actor: Int) {
        val current = _state.value
        if (!ensure(current.canScore, "当前只有裁判可以记分")) return
        val apiActor = MatchScoringTarget.resolveMatchApiActor(
            viewerRole = current.viewerRole,
            isPlayer1 = current.isPlayer1,
            uiActor = actor,
        )
        send(
            path = "/api/match/foul",
            payload = actionPayload(mapOf("actor" to MatchActionValue.IntValue(apiActor))),
            successMessage = null,
            failureMessage = "操作失败",
            businessFailureMessage = "比分已更新，请重试",
        )
    }

    // 斯诺克 V1

    fun selectSnookerScoringActor(actor: Int) {
        mutateState { it.copy(snookerScoringActor = if (actor == 1) 1 else 2) }
    }

    fun selectSnookerFoulingActor(actor: Int) {
        mutateState { it.copy(snookerFoulingActor = if (actor == 1) 1 else 2) }
    }

    suspend fun addSnookerScore(score: Int) {
        val current = _state.value
        if (!ensure(current.canScore, "当前只有裁判可以记分")) return
        if (!current.currentFrameStarted) {
            toast("请先开始下一局")
            return
        }
        if (score == 1 && current.isSnookerRedDisabled) {
            toast("本局红球已打完，请改为彩球计分")
            return
        }
        if (score > 1 && current.isSnookerScoreDisabled(score)) {
            toast(
                if (current.snookerNextClearanceColorName.isEmpty()) {
                    "${snookerColorName(score)}当前不可计分"
                } else {
                    "请先记 ${current.snookerNextClearanceColorName}"
                },
            )
            return
        }
        val uiActor = if (current.isReferee) current.snookerScoringActor else 2
        send(
            path = "/api/match/score",
            payload = actionPayload(
                mapOf(
                    "actor" to MatchActionValue.IntValue(
                        MatchScoringTarget.resolveMatchApiActor(
                            viewerRole = current.viewerRole,
                            isPlayer1 = current.isPlayer1,
                            uiActor = uiActor,
                        ),
                    ),
                    "score" to MatchActionValue.IntValue(score),
                ),
            ),
            successMessage = null,
            failureMessage = "操作失败",
            businessFailureMessage = "比分已更新，请重试",
        )
    }

    suspend fun foulByScore(score: Int) {
        val current = _state.value
        if (!ensure(current.canScore, "当前只有裁判可以记分")) return
        val uiActor = if (current.isReferee) current.snookerFoulingActor else 1
        send(
            path = "/api/match/foul",
            payload = actionPayload(
                mapOf(
                    "actor" to MatchActionValue.IntValue(
                        MatchScoringTarget.resolveMatchApiActor(
                            viewerRole = current.viewerRole,
                            isPlayer1 = current.isPlayer1,
                            uiActor = uiActor,
                        ),
                    ),
                    "score" to MatchActionValue.IntValue(score),
                ),
            ),
            successMessage = null,
            failureMessage = "操作失败",
            businessFailureMessage = "比分已更新，请重试",
        )
    }

    // 斯诺克 V2

    /** 得分和犯规由记分牌上的数字反馈，只有不改变分数的操作才传 [successMessage]。 */
    private suspend fun submitSnookerV2Stroke(
        fields: Map<String, MatchActionValue>,
        successMessage: String? = null,
    ): Boolean {
        val current = _state.value
        if (!ensure(current.canScore, "当前只有裁判可以记分")) return false
        if (!current.canRecordSnookerStroke) return false
        val isFoul = fields["outcome"] == MatchActionValue.StringValue("foul")
        val actor = (if (isFoul) current.snookerFoulState else current.snookerShotState).striker
        if (fields["actor"] != MatchActionValue.IntValue(actor)) return false
        val response = send(
            path = "/api/match/snooker/stroke",
            payload = actionPayload(fields),
            successMessage = successMessage,
            failureMessage = "操作失败",
            businessFailureMessage = "局面已更新，请重试",
            onSuccess = { res ->
                if (res.snapshot?.status == 2) navigateToResultOnce()
            },
        )
        return response?.success == true
    }

    private suspend fun submitSnookerV2FrameAction(
        fields: Map<String, MatchActionValue>,
        successMessage: String?,
    ): Boolean {
        val current = _state.value
        if (!ensure(current.canScore, "当前只有裁判可以处理局动作")) return false
        if (!current.isSnookerV2) return false
        val response = send(
            path = "/api/match/snooker/frame-action",
            payload = actionPayload(fields),
            successMessage = successMessage,
            failureMessage = "操作失败",
            businessFailureMessage = "局面已更新，请重试",
            onSuccess = { res ->
                if (res.snapshot?.status == 2) navigateToResultOnce()
            },
        )
        return response?.success == true
    }

    private fun potFields(payload: SnookerV2PotPayload): Map<String, MatchActionValue> = mapOf(
        "actor" to MatchActionValue.IntValue(payload.actor),
        "outcome" to MatchActionValue.StringValue(payload.outcome),
        "ball_on_value" to MatchActionValue.IntValue(payload.ballOnValue),
        "potted_reds" to MatchActionValue.IntValue(payload.pottedReds),
        "ball_on_potted" to MatchActionValue.BoolValue(payload.ballOnPotted),
        "free_ball_value" to MatchActionValue.IntValue(payload.freeBallValue),
        "free_ball_potted" to MatchActionValue.BoolValue(payload.freeBallPotted),
    )

    private fun noScoreFields(payload: SnookerV2NoScorePayload): Map<String, MatchActionValue> {
        val fields = LinkedHashMap<String, MatchActionValue>(4)
        fields["actor"] = MatchActionValue.IntValue(payload.actor)
        fields["outcome"] = MatchActionValue.StringValue(payload.outcome)
        fields["ball_on_value"] = MatchActionValue.IntValue(payload.ballOnValue)
        if (payload.freeBallValue != null) {
            fields["free_ball_value"] = MatchActionValue.IntValue(payload.freeBallValue)
        }
        return fields
    }

    private fun foulFields(payload: SnookerV2FoulPayload): Map<String, MatchActionValue> = mapOf(
        "actor" to MatchActionValue.IntValue(payload.actor),
        "outcome" to MatchActionValue.StringValue(payload.outcome),
        "ball_on_value" to MatchActionValue.IntValue(payload.ballOnValue),
        "penalty" to MatchActionValue.IntValue(payload.penalty),
        "reds_removed" to MatchActionValue.IntValue(payload.redsRemoved),
        "foul_resolution" to MatchActionValue.StringValue(payload.foulResolution),
        "free_ball_awarded" to MatchActionValue.BoolValue(payload.freeBallAwarded),
        "foul_and_miss" to MatchActionValue.BoolValue(payload.foulAndMiss),
        "miss_sequence_eligible" to MatchActionValue.BoolValue(payload.missSequenceEligible),
        "cue_ball_in_hand" to MatchActionValue.BoolValue(payload.cueBallInHand),
    )

    suspend fun potSnookerV2Ball(ball: SnookerBall) {
        val shot = _state.value.snookerShotState
        val actor = shot.striker
        if (actor == 0) return
        // 目标球是红球时，要先记红球才能记彩球。
        if (ball.value != 1 && shot.ballOn == "red") return
        if (ball.value == 1) {
            submitSnookerV2Stroke(
                // 红球后又进红球：上一颗彩球没进，目标球已回到红球。
                fields = potFields(SnookerV2.potPayload(state = shot.copy(ballOn = "red"), actor = actor, pottedReds = 1)),
            )
            return
        }
        submitSnookerV2Stroke(
            fields = potFields(
                SnookerV2.potPayload(
                    state = shot,
                    actor = actor,
                    ballOnValue = ball.value,
                    ballOnPotted = true,
                ),
            ),
        )
    }

    /** 拨盘中心按钮轻点：记目标球；彩边展开时收起彩边，或记彩球没进。 */
    suspend fun tapSnookerDialHub() {
        val hub = _state.value.snookerDialView.hub
        when (hub.action) {
            SnookerDial.HubAction.POT -> {
                val ball = SnookerV2.balls.firstOrNull { it.value == hub.value } ?: return
                potSnookerV2Ball(ball)
            }
            SnookerDial.HubAction.CLOSE -> closeSnookerDialColors()
            SnookerDial.HubAction.MISS -> snookerV2NoScore()
            SnookerDial.HubAction.NONE -> Unit
        }
    }

    /** 长按但不能展开彩边：还没记红球时只提示，不记分；其余情况等同轻点。 */
    suspend fun holdSnookerDialHub() {
        if (_state.value.snookerDialView.needsRed) {
            toast("先记一颗红球，再选彩球")
        } else {
            tapSnookerDialHub()
        }
    }

    /** 选手记过红球后按住展开彩边；当前不能展开时返回 false。 */
    fun openSnookerDialColors(): Boolean {
        if (!_state.value.snookerDialView.canOpenColors) return false
        mutateState { it.copy(isSnookerDialColorsOpen = true) }
        return true
    }

    /** 按住滑动：坐标为拨盘舞台坐标。 */
    fun slideSnookerDial(x: Double, y: Double) {
        val current = _state.value
        if (!current.isSnookerDialColorsOpen) return
        val value = SnookerDial.pickBall(x, y)
        if (value != current.snookerDialActiveBall) mutateState { it.copy(snookerDialActiveBall = value) }
    }

    /** 松手：返回手指所在的彩球分值，0 表示取消。按住期间局面被推进时彩边已收起，不会误记。 */
    fun releaseSnookerDial(): Int {
        val current = _state.value
        closeSnookerDialColors()
        return if (current.isSnookerDialColorsOpen) current.snookerDialActiveBall else 0
    }

    fun closeSnookerDialColors() {
        if (!_state.value.isSnookerDialColorsOpen) return
        mutateState { it.copy(isSnookerDialColorsOpen = false, snookerDialActiveBall = 0) }
    }

    /** 外圈彩边只在展开后可点。 */
    suspend fun tapSnookerDialBall(value: Int) {
        if (_state.value.snookerDialView.balls.none { it.value == value && !it.disabled }) return
        val ball = SnookerV2.balls.firstOrNull { it.value == value } ?: return
        closeSnookerDialColors()
        potSnookerV2Ball(ball)
    }

    fun startSnookerV2FreeBall() {
        val current = _state.value
        val v2 = current.snookerShotState
        if (!current.canRecordSnookerStroke || !v2.freeBallAvailable) return
        if (v2.ballOn == "color_choice") {
            val colors = current.snookerColorOptions
            presentChoice(options = colors.map { "本杆以${it.label}为目标球" }) { index ->
                val chosen = colors.getOrNull(index) ?: return@presentChoice
                continueFreeBall(ballOnValue = chosen.value)
            }
            return
        }
        continueFreeBall(ballOnValue = SnookerV2.ballOnValue(v2))
    }

    private fun continueFreeBall(ballOnValue: Int) {
        val v2 = _state.value.snookerShotState
        val freeOptions = SnookerV2.freeBallOptions(v2, ballOnValue = ballOnValue)
        if (freeOptions.isEmpty()) return
        presentChoice(options = freeOptions.map { "指定${it.label}为自由球" }) { index ->
            val chosen = freeOptions.getOrNull(index) ?: return@presentChoice
            val freeBallValue = chosen.value
            presentFreeBallResult(ballOnValue = ballOnValue, freeBallValue = freeBallValue)
        }
    }

    private fun presentFreeBallResult(ballOnValue: Int, freeBallValue: Int) {
        presentChoice(
            options = listOf(
                "仅自由球入袋",
                "仅真实目标球入袋",
                "自由球与真实目标球同时入袋",
                "均未入袋",
            ),
            recordsScore = true,
        ) { index ->
            if (index == 3) {
                scope.launch {
                    val latestV2 = _state.value.snookerShotState
                    submitSnookerV2Stroke(
                        fields = noScoreFields(
                            SnookerV2.noScorePayload(
                                state = latestV2,
                                actor = latestV2.striker,
                                ballOnValue = ballOnValue,
                                freeBallValue = freeBallValue,
                            ),
                        ),
                        successMessage = "自由球击球未进，上手已结束",
                    )
                }
                return@presentChoice
            }
            scope.launch {
                val latestV2 = _state.value.snookerShotState
                submitSnookerV2Stroke(
                    fields = potFields(
                        SnookerV2.potPayload(
                            state = latestV2,
                            actor = latestV2.striker,
                            ballOnValue = ballOnValue,
                            // 目标球是红球时用红球数上报，其余目标球用 ballOnPotted。
                            pottedReds = if (latestV2.ballOn == "red" && index != 0) 1 else 0,
                            freeBallValue = freeBallValue,
                            freeBallPotted = index != 1,
                            ballOnPotted = latestV2.ballOn != "red" && index != 0,
                        ),
                    ),
                )
            }
        }
    }

    /** 结束当前击球方的上手；彩球没进时不需要补报打的是哪颗。 */
    suspend fun snookerV2NoScore() {
        val current = _state.value
        val v2 = current.snookerV2State
        if (!current.canRecordSnookerMiss) return
        submitSnookerV2Stroke(
            fields = noScoreFields(SnookerV2.noScorePayload(state = v2, actor = v2.striker)),
            successMessage = if (current.isReferee) "上手已结束" else "已记录没进",
        )
    }

    /** 按住犯规按钮展开罚分扇面。 */
    fun openSnookerFoulFan(): Boolean {
        val current = _state.value
        if (!current.canRecordSnookerStroke || current.isReferee || current.isSyncing) return false
        mutateState { it.copy(isSnookerFoulFanOpen = true) }
        return true
    }

    /** 按住滑动：坐标以犯规按钮圆心为原点。 */
    fun slideSnookerFoul(dx: Double, dy: Double) {
        val current = _state.value
        if (!current.isSnookerFoulFanOpen) return
        val value = SnookerDial.pickFoulPenalty(dx, dy, minimum = current.snookerPlayerFoulMinimum)
        if (value != current.snookerFoulFanPenalty) mutateState { it.copy(snookerFoulFanPenalty = value) }
    }

    /** 松手：返回选中的罚分，0 表示取消。按住期间局面被推进时扇面已收起，不会误记。 */
    fun releaseSnookerFoul(): Int {
        val current = _state.value
        closeSnookerFoulFan()
        return if (current.isSnookerFoulFanOpen) current.snookerFoulFanPenalty else 0
    }

    fun closeSnookerFoulFan() {
        if (!_state.value.isSnookerFoulFanOpen) return
        mutateState { it.copy(isSnookerFoulFanOpen = false, snookerFoulFanPenalty = 0) }
    }

    fun hintSnookerFoul() {
        toast("按住犯规，滑选罚分")
    }

    /** 选手记录自己的犯规，罚分加给对方。 */
    suspend fun recordSnookerFoul(penalty: Int) {
        val current = _state.value
        if (current.isReferee || penalty !in SnookerDial.FOUL_PENALTIES || penalty < current.snookerPlayerFoulMinimum) return
        submitSnookerV2Stroke(
            fields = foulFields(
                SnookerV2.foulPayload(
                    state = current.snookerFoulState,
                    actor = current.snookerFoulState.striker,
                    penalty = penalty,
                    ballOnValue = 2,
                ),
            ),
        )
    }

    fun toggleSnookerFoulEditor() {
        mutateState { current ->
            if (!current.canRecordSnookerStroke) {
                current
            } else {
                current.copy(isSnookerFoulEditorShown = !current.isSnookerFoulEditorShown)
            }
        }
    }

    fun closeSnookerFoulEditor() {
        mutateState { it.copy(isSnookerFoulEditorShown = false) }
    }

    fun setSnookerFoulPenalty(value: Int) {
        mutateState { it.copy(snookerFoulPenalty = value) }
    }

    fun selectSnookerFoulBallOnValue(value: Int) {
        mutateState { current ->
            val next = current.copy(snookerFoulBallOnValue = value)
            next.copy(snookerFoulPenalty = max(next.snookerFoulPenalty, next.snookerFoulMinimumPenalty))
        }
    }

    fun adjustSnookerFoulReds(change: Int) {
        mutateState { current ->
            val clamped = min(
                max(0, current.snookerV2State.redsRemaining),
                max(0, current.snookerFoulRedsRemoved + change),
            )
            current.copy(snookerFoulRedsRemoved = clamped)
        }
    }

    fun selectSnookerFoulResolution(value: String) {
        mutateState { it.copy(snookerFoulResolution = value) }
    }

    fun toggleSnookerFoulAndMiss() {
        mutateState { it.copy(snookerFoulAndMiss = !it.snookerFoulAndMiss) }
    }

    fun toggleSnookerMissSequenceEligible() {
        mutateState { it.copy(snookerMissSequenceEligible = !it.snookerMissSequenceEligible) }
    }

    fun toggleSnookerFreeBallAwarded() {
        mutateState { it.copy(snookerFreeBallAwarded = !it.snookerFreeBallAwarded) }
    }

    fun toggleSnookerFoulCueBallInHand() {
        mutateState { it.copy(snookerFoulCueBallInHand = !it.snookerFoulCueBallInHand) }
    }

    suspend fun submitSnookerV2Foul() {
        val current = _state.value
        val minimum = current.snookerFoulMinimumPenalty
        if (current.snookerFoulPenalty < minimum) {
            toast("当前目标球至少罚${minimum.toString()}分")
            return
        }
        val submitted = submitSnookerV2Stroke(
            fields = foulFields(
                SnookerV2.foulPayload(
                    state = current.snookerFoulState,
                    actor = current.snookerFoulState.striker,
                    penalty = current.snookerFoulPenalty,
                    ballOnValue = current.snookerFoulBallOnValue,
                    redsRemoved = current.snookerFoulRedsRemoved,
                    resolution = current.snookerFoulResolution,
                    freeBallAwarded = current.snookerFreeBallAwarded,
                    foulAndMiss = current.snookerFoulAndMiss,
                    missSequenceEligible = current.snookerMissSequenceEligible,
                    cueBallInHand = current.snookerFoulCueBallInHand,
                ),
            ),
        )
        if (!submitted) return
        mutateState {
            it.copy(
                isSnookerFoulEditorShown = false,
                snookerFoulAndMiss = false,
                snookerMissSequenceEligible = false,
                snookerFreeBallAwarded = false,
                snookerFoulCueBallInHand = false,
            )
        }
    }

    suspend fun startRespottedBlack(actor: Int) {
        val current = _state.value
        if (!current.canStartRespottedBlack(actor)) return
        submitSnookerV2FrameAction(
            fields = mapOf(
                "actor" to MatchActionValue.IntValue(actor),
                "action" to MatchActionValue.StringValue("start_respotted_black"),
            ),
            successMessage = "${current.snookerActorLabel(actor)}先打重置黑球",
        )
    }

    fun offerSnookerMatchConcession() {
        if (_state.value.viewerFixedActor == 0) return
        mutateState {
            it.copy(
                confirm = LiveMatchConfirm(
                    kind = LiveMatchConfirmKind.OFFER_SNOOKER_CONCESSION,
                    title = "认输整场比赛",
                    message = "对方接受后，本场比赛将立即结束，按负场结算，不可撤销。",
                    confirmTitle = "确认提出",
                    cancelTitle = "取消",
                ),
            )
        }
    }

    /** 对方超分后直接认输本局，不需要对方同意；没分出整场胜负时紧接着开始下一局。 */
    suspend fun concedeSnookerFrame() {
        val current = _state.value
        if (!current.canConcedeSnookerFrame) return
        val conceded = submitSnookerV2FrameAction(
            fields = mapOf(
                "actor" to MatchActionValue.IntValue(current.viewerFixedActor),
                "action" to MatchActionValue.StringValue("concede_frame"),
                "start_next_frame" to MatchActionValue.BoolValue(true),
            ),
            successMessage = null,
        )
        if (conceded && _state.value.currentFrameStarted) startConcedeUndo()
    }

    suspend fun undoConcession() {
        val undo = _state.value.takeIf { it.showConcedeUndo }?.concedeUndo ?: return
        if (undo.isPending) return
        cancelConcedeUndoJob()
        mutateState { it.copy(concedeUndo = undo.copy(isPending = true)) }
        submitUndo()
        // 仍停在原版本说明没有撤销成功，重新给出完整的撤销时间。
        if (_state.value.showConcedeUndo) startConcedeUndo() else clearConcedeUndo()
    }

    private fun startConcedeUndo() {
        cancelConcedeUndoJob()
        val undo = ConcedeUndo(revision = _state.value.serverRevision)
        mutateState { it.copy(concedeUndo = undo) }
        val job = scope.launch {
            sleepMs(ConcedeUndo.DURATION_MS)
            mutateState { if (it.concedeUndo == undo) it.copy(concedeUndo = null) else it }
        }
        synchronized(stateLock) { concedeUndoJob = job }
    }

    private fun clearConcedeUndo() {
        cancelConcedeUndoJob()
        mutateState { it.copy(concedeUndo = null) }
    }

    private fun cancelConcedeUndoJob() {
        synchronized(stateLock) { concedeUndoJob.also { concedeUndoJob = null } }?.cancel()
    }

    suspend fun respondToSnookerConcession(accept: Boolean) {
        val pendingActor = _state.value.snookerV2State.pendingConcessionActor
        if (pendingActor != 1 && pendingActor != 2) return
        val actor = if (pendingActor == 1) 2 else 1
        submitSnookerV2FrameAction(
            fields = mapOf(
                "actor" to MatchActionValue.IntValue(actor),
                "action" to MatchActionValue.StringValue(if (accept) "accept_concession" else "reject_concession"),
            ),
            successMessage = if (accept) "已接受认输" else "已拒绝认输",
        )
    }

    fun awardSnookerFrame(winner: Int) {
        synchronized(stateLock) {
            val current = _state.value
            if (!current.isReferee || (winner != 1 && winner != 2)) return
            pendingAwardWinner = winner
            mutateStateLocked {
                it.copy(
                    confirm = LiveMatchConfirm(
                        kind = LiveMatchConfirmKind.AWARD_SNOOKER_FRAME,
                        title = "判给${current.snookerActorLabel(winner)}本局",
                        message = "仅用于裁判依规则作出的判局决定，确认后会立即结束当前局。",
                        confirmTitle = "确认判局",
                        cancelTitle = "取消",
                    ),
                )
            }
        }
    }

    fun recordRefereeAcceptedConcession() {
        if (!_state.value.isReferee) return
        presentChoice(options = listOf("选手1认输", "选手2认输")) { actorIndex ->
            if (actorIndex != 0 && actorIndex != 1) return@presentChoice
            presentChoice(options = listOf("认输本局", "认输整场比赛")) { scopeIndex ->
                if (scopeIndex != 0 && scopeIndex != 1) return@presentChoice
                val concedingActor = if (actorIndex == 0) 1 else 2
                val scopeValue = if (scopeIndex == 0) "frame" else "match"
                scope.launch {
                    val offered = submitSnookerV2FrameAction(
                        fields = mapOf(
                            "actor" to MatchActionValue.IntValue(concedingActor),
                            "action" to MatchActionValue.StringValue("offer_concession"),
                            "scope" to MatchActionValue.StringValue(scopeValue),
                        ),
                        successMessage = "已记录认输提议",
                    )
                    if (!offered) return@launch
                    submitSnookerV2FrameAction(
                        fields = mapOf(
                            "actor" to MatchActionValue.IntValue(if (concedingActor == 1) 2 else 1),
                            "action" to MatchActionValue.StringValue("accept_concession"),
                        ),
                        successMessage = "已记录双方接受认输",
                    )
                }
            }
        }
    }

    // 弹层选择

    private fun presentChoice(
        title: String = "",
        options: List<String>,
        recordsScore: Boolean = false,
        handler: (Int) -> Unit,
    ) {
        synchronized(stateLock) {
            choiceHandler = handler
            mutateStateLocked {
                it.copy(
                    choice = LiveMatchChoice(
                        title = title,
                        options = options.map { label -> LiveMatchChoice.Option(title = label) },
                        recordsScore = recordsScore,
                    ),
                )
            }
        }
    }

    fun selectChoice(index: Int) {
        val handler = synchronized(stateLock) {
            val h = choiceHandler
            choiceHandler = null
            mutateStateLocked { it.copy(choice = null) }
            h
        }
        if (index < 0) return
        handler?.invoke(index)
    }

    fun cancelChoice() {
        synchronized(stateLock) {
            choiceHandler = null
            mutateStateLocked { it.copy(choice = null) }
        }
    }

    suspend fun undo() {
        if (!ensure(_state.value.canUndo, "当前只有裁判可以撤销操作")) return
        cancelLastFrame()
        submitUndo()
    }

    private suspend fun submitUndo() {
        send(
            path = "/api/match/undo",
            payload = actionPayload(),
            successMessage = null,
            failureMessage = "撤销失败",
            onSuccess = { response ->
                scope.launch { channel.requestLiveSync() }
                val message = response.message?.takeIf { it.isNotEmpty() } ?: "已撤销"
                toast(message)
            },
        )
    }

    fun requestNextRound() {
        val current = _state.value
        if (!ensure(current.canScore, "当前只有裁判可以开始下一局")) return
        if (current.isSnookerV2) {
            if (current.currentFrameStarted) {
                toast("当前局尚未按规则结束")
                return
            }
            showNextRoundConfirm("确定开始新的一局吗？")
            return
        }

        val action = SnookerFrame.nextFrameAction(
            SnookerFrameSettleInput(
                currentFrameStarted = current.currentFrameStarted,
                myFrameScore = current.currentFrameMyScore,
                opponentFrameScore = current.currentFrameOpponentScore,
            ),
        )
        if (action.action == "blocked") {
            toast(action.message ?: "无法开始下一局")
            return
        }
        if (action.action == "settle_and_start_next_round") {
            val label = MatchScoringTarget.resolveScoringParticipantLabel(
                viewerRole = current.viewerRole,
                uiActor = action.winner ?: 2,
            )
            showNextRoundConfirm(
                "将按当前局比分 ${current.currentFrameMyScore.toString()} : ${current.currentFrameOpponentScore.toString()} 自动判定${label}赢下本局，并开始下一局。",
            )
            return
        }
        showNextRoundConfirm("确定开始新的一局吗？")
    }

    private fun showNextRoundConfirm(message: String) {
        mutateState {
            it.copy(
                confirm = LiveMatchConfirm(
                    kind = LiveMatchConfirmKind.NEXT_ROUND,
                    title = "开始下一局",
                    message = message,
                    confirmTitle = "确定",
                    cancelTitle = "取消",
                ),
            )
        }
    }

    private suspend fun executeNextRound() {
        val current = synchronized(stateLock) {
            if (writeInFlight) return
            _state.value
        }
        if (current.isSnookerV2) {
            startNextRoundRequest()
            return
        }
        val action = SnookerFrame.nextFrameAction(
            SnookerFrameSettleInput(
                currentFrameStarted = current.currentFrameStarted,
                myFrameScore = current.currentFrameMyScore,
                opponentFrameScore = current.currentFrameOpponentScore,
            ),
        )
        if (action.action == "blocked") {
            toast(action.message ?: "无法开始下一局")
            return
        }
        if (action.action == "settle_and_start_next_round") {
            val winner = action.winner ?: return
            val acquired = synchronized(stateLock) {
                if (writeInFlight) {
                    false
                } else {
                    writeInFlight = true
                    mutateStateLocked { it.copy(isSyncing = true) }
                    true
                }
            }
            if (!acquired) return
            val identity = session.currentIdentity
            val settled = try {
                val response = api.endRound(
                    actionPayload(
                        mapOf(
                            "winner" to MatchActionValue.IntValue(
                                MatchScoringTarget.resolveMatchApiActor(
                                    viewerRole = current.viewerRole,
                                    isPlayer1 = current.isPlayer1,
                                    uiActor = winner,
                                ),
                            ),
                            "win_type" to MatchActionValue.StringValue("normal"),
                            "score" to MatchActionValue.IntValue(1),
                        ),
                    ),
                )
                if (session.currentIdentity != identity) {
                    false
                } else {
                    applyWriteResponse(response)
                    if (response.success != true) {
                        toast(response.message ?: "本局结算失败")
                        false
                    } else {
                        true
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (error: Throwable) {
                if (session.currentIdentity == identity) {
                    toast(failureMessage(error, fallback = "操作失败"))
                }
                false
            } finally {
                synchronized(stateLock) {
                    writeInFlight = false
                    mutateStateLocked { it.copy(isSyncing = false) }
                }
            }
            if (!settled) return
        }
        startNextRoundRequest()
    }

    private suspend fun startNextRoundRequest() {
        send(
            path = "/api/match/round/start",
            payload = actionPayload(),
            successMessage = null,
            failureMessage = "操作失败",
            onSuccess = { response ->
                response.roundNo?.let { round ->
                    toast("第${round.toString()}局开始")
                }
            },
        )
    }

    // 赛制

    fun toggleFormatEditor() {
        mutateState { current ->
            if (!current.canChangeMatchFormat || current.isFormatSaving) {
                current
            } else {
                val nextShown = !current.isFormatEditorShown
                if (!nextShown) {
                    current.copy(isFormatEditorShown = false)
                } else {
                    current.copy(
                        isFormatEditorShown = true,
                        pendingLastFrame = null,
                        draftMatchFormat = if (current.matchFormat == PoolMatchFormat.RACE_TO) {
                            PoolMatchFormat.RACE_TO
                        } else {
                            PoolMatchFormat.FREE
                        },
                        draftTargetWins = if (current.targetWins > 0) current.targetWins else 10,
                        formatError = "",
                    )
                }
            }
        }
    }

    fun selectFormatMode(format: String) {
        mutateState {
            it.copy(
                draftMatchFormat = if (format == PoolMatchFormat.RACE_TO) {
                    PoolMatchFormat.RACE_TO
                } else {
                    PoolMatchFormat.FREE
                },
                formatError = "",
            )
        }
    }

    fun setDraftTargetWins(value: Int) {
        mutateState {
            it.copy(draftTargetWins = min(max(value, 1), PoolMatchFormat.MAX_TARGET_WINS))
        }
    }

    suspend fun saveMatchFormat() {
        val snapshot = synchronized(stateLock) {
            val current = _state.value
            if (!current.canChangeMatchFormat || current.isFormatSaving) {
                null
            } else {
                mutateStateLocked { it.copy(isFormatSaving = true, formatError = "") }
                current
            }
        } ?: return
        val identity = session.currentIdentity
        val target = if (snapshot.draftMatchFormat == PoolMatchFormat.RACE_TO) snapshot.draftTargetWins else 0

        try {
            val response = api.updateMatchFormat(
                matchId = matchId,
                format = snapshot.draftMatchFormat,
                targetWins = target,
                baseRevision = snapshot.serverRevision,
            )
            if (session.currentIdentity != identity) return
            if (response.snapshot != null) {
                applySnapshot(response.snapshot, hasLastActionKey = response.snapshotHasLastActionKey)
            } else if (response.success != true) {
                load(showLoading = false)
            }
            if (response.success != true) {
                mutateState { it.copy(formatError = response.message ?: "赛制保存失败，请重试") }
                return
            }
            mutateState { it.copy(isFormatEditorShown = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            if (session.currentIdentity != identity) return
            if (error is ApiError) {
                val decoded = LiveMatchWriteResponse.decodeFromBytes(error.responseBody)
                if (decoded?.snapshot != null) {
                    applySnapshot(decoded.snapshot, hasLastActionKey = decoded.snapshotHasLastActionKey)
                }
            }
            mutateState { it.copy(formatError = failureMessage(error, fallback = "赛制保存失败，请重试")) }
        } finally {
            mutateState { it.copy(isFormatSaving = false) }
        }
    }

    // 斯诺克赛制

    fun toggleSnookerFormatEditor() {
        mutateState { current ->
            if (!current.canChangeSnookerFormat || current.isSnookerFormatSaving) {
                current
            } else {
                val nextShown = !current.isSnookerFormatEditorShown
                if (!nextShown) {
                    current.copy(isSnookerFormatEditorShown = false)
                } else {
                    current.copy(
                        isSnookerFormatEditorShown = true,
                        draftSnookerFormat = if (current.snookerFormat == SnookerMatchFormat.RACE_TO) {
                            SnookerMatchFormat.RACE_TO
                        } else {
                            SnookerMatchFormat.FREE
                        },
                        draftSnookerTargetWins = if (current.snookerTargetWins > 0) {
                            current.snookerTargetWins
                        } else {
                            3
                        },
                        snookerFormatError = "",
                    )
                }
            }
        }
    }

    fun selectSnookerFormatMode(format: String) {
        mutateState {
            it.copy(
                draftSnookerFormat = if (format == SnookerMatchFormat.RACE_TO) {
                    SnookerMatchFormat.RACE_TO
                } else {
                    SnookerMatchFormat.FREE
                },
                snookerFormatError = "",
            )
        }
    }

    fun setDraftSnookerTargetWins(value: Int) {
        mutateState {
            it.copy(draftSnookerTargetWins = min(max(value, 1), SnookerMatchFormat.MAX_TARGET_WINS))
        }
    }

    suspend fun saveSnookerFormat() {
        val snapshot = synchronized(stateLock) {
            val current = _state.value
            if (!current.canChangeSnookerFormat || current.isSnookerFormatSaving) {
                null
            } else {
                mutateStateLocked { it.copy(isSnookerFormatSaving = true, snookerFormatError = "") }
                current
            }
        } ?: return
        val identity = session.currentIdentity
        val target = if (snapshot.draftSnookerFormat == SnookerMatchFormat.RACE_TO) {
            snapshot.draftSnookerTargetWins
        } else {
            0
        }

        try {
            val response = api.updateSnookerFormat(
                matchId = matchId,
                format = snapshot.draftSnookerFormat,
                targetWins = target,
                baseRevision = snapshot.serverRevision,
            )
            if (session.currentIdentity != identity) return
            if (response.snapshot != null) {
                applySnapshot(response.snapshot, hasLastActionKey = response.snapshotHasLastActionKey)
            } else if (response.success != true) {
                load(showLoading = false)
            }
            if (response.success != true) {
                mutateState { it.copy(snookerFormatError = response.message ?: "赛制保存失败，请重试") }
                return
            }
            mutateState { it.copy(isSnookerFormatEditorShown = false, toastMessage = "赛制已更新") }
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            if (session.currentIdentity != identity) return
            if (error is ApiError) {
                val decoded = LiveMatchWriteResponse.decodeFromBytes(error.responseBody)
                if (decoded?.snapshot != null) {
                    applySnapshot(decoded.snapshot, hasLastActionKey = decoded.snapshotHasLastActionKey)
                }
            }
            mutateState { it.copy(snookerFormatError = failureMessage(error, fallback = "赛制保存失败，请重试")) }
        } finally {
            mutateState { it.copy(isSnookerFormatSaving = false) }
        }
    }

    // 结束流程

    fun requestFinish() {
        val current = synchronized(stateLock) {
            if (writeInFlight || finishActionBusy) return
            _state.value
        }
        if (current.isPoolFormatVisible && current.matchFormat == PoolMatchFormat.FREE &&
            !PoolMatchFormat.canFinishFreePoolMatch(
                format = current.matchFormat,
                myScore = current.myScore,
                opponentScore = current.opponentScore,
            )
        ) {
            return
        }
        if (!ensure(current.canRequestFinish, "当前无法发起结束确认")) return
        mutateState {
            it.copy(
                confirm = LiveMatchConfirm(
                    kind = LiveMatchConfirmKind.REQUEST_FINISH,
                    title = "发起结束确认",
                    message = "比分将冻结，对手需在30秒内确认；期间你可撤销，无人处理则按当前比分自动结束，之后不能再提出异议。",
                    confirmTitle = "发起结束",
                    cancelTitle = "取消",
                ),
            )
        }
    }

    suspend fun confirmFinish() {
        if (!ensure(_state.value.canConfirmFinish, "当前没有可确认的结束请求")) return
        submitFinish(FinishSubmission.CONFIRM)
    }

    suspend fun disputeFinish() {
        if (!ensure(_state.value.canDisputeFinish, "当前没有可异议的结束请求")) return
        submitFinish(FinishSubmission.DISPUTE)
    }

    suspend fun withdrawFinish() {
        if (!ensure(_state.value.canWithdrawFinish, "当前没有可撤销的结束请求")) return
        submitFinish(FinishSubmission.WITHDRAW)
    }

    private suspend fun submitFinish(submission: FinishSubmission) {
        val acquired = synchronized(stateLock) {
            if (finishActionBusy || writeInFlight) {
                false
            } else {
                finishActionBusy = true
                mutateStateLocked { it.copy(isSyncing = true) }
                true
            }
        }
        if (!acquired) return
        val identity = session.currentIdentity

        val (path, successMsg, failureMsg) = when (submission) {
            FinishSubmission.REQUEST -> Triple("/api/match/finish/request", "已发起结束，等待对方确认", "发起结束失败")
            FinishSubmission.CONFIRM -> Triple("/api/match/finish/confirm", "已确认结束并完成结算", "确认结束失败")
            FinishSubmission.DISPUTE -> Triple("/api/match/finish/dispute", "已提出异议，对局继续", "提出异议失败")
            FinishSubmission.WITHDRAW -> Triple("/api/match/finish/withdraw", "已撤销结束，对局继续", "撤销失败")
        }

        try {
            val response = api.perform(path = path, payload = actionPayload())
            if (session.currentIdentity != identity) return
            applyFinishActionResponse(response, successMessage = successMsg)
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            if (session.currentIdentity != identity) return
            if (error is ApiError) {
                LiveMatchWriteResponse.decodeFromBytes(error.responseBody)?.let { failureResponse ->
                    applyFinishActionResponse(failureResponse, successMessage = successMsg)
                    return
                }
            }
            toast(failureMessage(error, fallback = failureMsg))
        } finally {
            synchronized(stateLock) {
                finishActionBusy = false
                mutateStateLocked { it.copy(isSyncing = false) }
            }
        }
    }

    private fun applyFinishActionResponse(
        response: LiveMatchWriteResponse,
        successMessage: String,
    ) {
        if (response.success == true) {
            applyWriteResponse(response)
            invalidateRankAfterSettlement(response)
            toast(successMessage)
            if (response.snapshot?.status == 2) {
                navigateToResultOnce()
            }
            return
        }
        applyWriteResponse(response)
        toast(response.message ?: "操作失败")
        // 确认期已满被拒时，服务端已按冻结比分结束本场，直接进入赛果。
        if (response.snapshot?.status == 2) {
            navigateToResultOnce()
        }
    }

    fun finishMatch() {
        val current = synchronized(stateLock) {
            if (writeInFlight || finishActionBusy) return
            _state.value
        }
        if (current.isSnookerV2 && current.snookerFormat == SnookerMatchFormat.FREE &&
            !SnookerMatchFormat.canFinishFreeSnookerMatch(
                format = current.snookerFormat,
                myScore = current.myScore,
                opponentScore = current.opponentScore,
            )
        ) {
            return
        }
        if (current.isPoolFormatVisible && current.matchFormat == PoolMatchFormat.FREE &&
            !PoolMatchFormat.canFinishFreePoolMatch(
                format = current.matchFormat,
                myScore = current.myScore,
                opponentScore = current.opponentScore,
            )
        ) {
            return
        }
        if (!ensure(current.canFinish, "当前只有裁判可以结束对局")) return

        val action = if (current.gameType == 1) {
            SnookerFrame.finishMatchAction(
                SnookerFrameSettleInput(
                    currentFrameStarted = current.currentFrameStarted,
                    myFrameScore = current.currentFrameMyScore,
                    opponentFrameScore = current.currentFrameOpponentScore,
                ),
            )
        } else {
            SnookerFrameAction(action = "finish_match", winner = null, message = null)
        }
        if (action.action == "blocked") {
            toast(action.message ?: "无法结束对局")
            return
        }

        val confirmModal = if (current.isReferee) {
            LiveMatchConfirm(
                kind = LiveMatchConfirmKind.FINISH_MATCH,
                title = "确认最终比分并完成结算",
                message = "双方最终比分：${current.myScore.toString()} : ${current.opponentScore.toString()}\n\n完成后立即结算且无需选手确认",
                confirmTitle = "确认完成",
                cancelTitle = "继续记分",
            )
        } else {
            val message = if (action.action == "settle_and_finish_match") {
                "当前比分：${current.myScore.toString()} : ${current.opponentScore.toString()}\n\n确认后将按当前局比分自动判定并立即结算，操作不可撤销。"
            } else {
                "当前比分：${current.myScore.toString()} : ${current.opponentScore.toString()}\n\n确认后将立即结算并结束本场对局，操作不可撤销。"
            }
            LiveMatchConfirm(
                kind = LiveMatchConfirmKind.FINISH_MATCH,
                title = "确认结束",
                message = message,
                confirmTitle = "确认结束",
                cancelTitle = "继续比赛",
            )
        }

        synchronized(stateLock) {
            pendingFinishAction = action
            mutateStateLocked { it.copy(confirm = confirmModal) }
        }
    }

    private suspend fun executeFinishMatch(action: SnookerFrameAction) {
        val current = synchronized(stateLock) {
            if (writeInFlight) return
            writeInFlight = true
            mutateStateLocked { it.copy(isSyncing = true) }
            _state.value
        }
        val identity = session.currentIdentity
        try {
            if (action.action == "settle_and_finish_match" && action.winner != null) {
                try {
                    val response = api.endRound(
                        actionPayload(
                            mapOf(
                                "winner" to MatchActionValue.IntValue(
                                    MatchScoringTarget.resolveMatchApiActor(
                                        viewerRole = current.viewerRole,
                                        isPlayer1 = current.isPlayer1,
                                        uiActor = action.winner,
                                    ),
                                ),
                                "win_type" to MatchActionValue.StringValue("normal"),
                                "score" to MatchActionValue.IntValue(1),
                            ),
                        ),
                    )
                    if (session.currentIdentity != identity) return
                    applyWriteResponse(response)
                    if (response.success != true) {
                        toast(response.message ?: "本局结算失败")
                        return
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (error: Throwable) {
                    if (session.currentIdentity == identity) {
                        toast(failureMessage(error, fallback = "操作失败"))
                    }
                    return
                }
            }

            try {
                val response = api.perform(path = "/api/match/finish", payload = actionPayload())
                if (session.currentIdentity != identity) return
                if (response.success != true) {
                    applyWriteResponse(response)
                    val msg = response.message
                    if (msg != null && msg.contains("revision")) {
                        toast("比分已变化，请重新核对后完成")
                    } else {
                        toast(msg ?: "操作失败")
                    }
                    return
                }
                applyWriteResponse(response)
                invalidateRankAfterSettlement(response)
                emitMatchSettled()
                navigateToResultOnce()
            } catch (e: CancellationException) {
                throw e
            } catch (error: Throwable) {
                if (session.currentIdentity != identity) return
                if (error is ApiError) {
                    LiveMatchWriteResponse.decodeFromBytes(error.responseBody)?.let { failureResponse ->
                        applyWriteResponse(failureResponse)
                        val msg = failureResponse.message
                        if (msg != null && msg.contains("revision")) {
                            toast("比分已变化，请重新核对后完成")
                        } else {
                            toast(msg ?: "操作失败")
                        }
                        return
                    }
                }
                val fallback = failureMessage(error, fallback = "操作失败")
                toast(if (fallback.contains("revision")) "比分已变化，请重新核对后完成" else fallback)
            }
        } finally {
            synchronized(stateLock) {
                writeInFlight = false
                pendingFinishAction = null
                mutateStateLocked { it.copy(isSyncing = false) }
            }
        }
    }

    /** 约球底部滑块：确认弹层里的滑块只确认结束，底部滑块按排位/练习分流。 */
    suspend fun commitSlide() {
        val current = _state.value
        if (current.showFinishConfirmDialog && current.finishConfirmView.showConfirm) {
            confirmFinish()
            return
        }
        if (current.canRequestFinish) {
            if (synchronized(stateLock) { writeInFlight || finishActionBusy }) return
            if (current.isPoolFormatVisible && current.matchFormat == PoolMatchFormat.FREE &&
                !PoolMatchFormat.canFinishFreePoolMatch(
                    format = current.matchFormat,
                    myScore = current.myScore,
                    opponentScore = current.opponentScore,
                )
            ) {
                return
            }
            if (!ensure(current.canRequestFinish, "当前无法发起结束确认")) return
            submitFinish(FinishSubmission.REQUEST)
            return
        }

        if (current.gameType == 1) {
            val action = SnookerFrame.finishMatchAction(
                SnookerFrameSettleInput(
                    currentFrameStarted = current.currentFrameStarted,
                    myFrameScore = current.currentFrameMyScore,
                    opponentFrameScore = current.currentFrameOpponentScore,
                ),
            )
            if (action.action == "blocked") {
                toast(action.message ?: "无法结束对局")
                return
            }
            executeFinishMatch(action)
            return
        }
        executeFinishMatch(SnookerFrameAction(action = "finish_match", winner = null, message = null))
    }

    // 倒计时

    /** 视图每秒调用；归零后等待服务端结束消息，宽限期满仍无消息就回源读取。 */
    fun tick() {
        var jobToCancel: Job? = null
        var shouldSchedule = false
        synchronized(stateLock) {
            if (isPreloaded) return
            val updated = mutateStateLocked { it.copy(nowValue = now(), isConnected = channel.isConnected) }
            if (updated.finishState != "pending_confirmation") {
                didScheduleSettle = false
                jobToCancel = settleJob
                settleJob = null
            } else if (updated.finishSecondsLeft <= 0 && !didScheduleSettle && !isLeaving) {
                didScheduleSettle = true
                shouldSchedule = true
            }
        }
        jobToCancel?.cancel()
        if (!shouldSchedule) return

        val delayDurationMs = FinishCountdown.SETTLE_GRACE_MS.toLong()
        val launched = scope.launch {
            try {
                sleepMs(delayDurationMs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                return@launch
            }
            val shouldReload = synchronized(stateLock) {
                settleJob = null
                _state.value.finishState == "pending_confirmation" && !isLeaving
            }
            if (shouldReload) {
                load(showLoading = false)
            }
        }
        synchronized(stateLock) {
            if (isLeaving || !didScheduleSettle) {
                launched.cancel()
            } else {
                settleJob = launched
            }
        }
    }

    // 裁判二维码

    suspend fun openRefereeQRCode() {
        if (!_state.value.showInviteRefereeAction) return
        mutateState { it.copy(isRefereeQRCodePresented = true) }
        loadRefereeQRCode()
    }

    suspend fun refreshRefereeQRCode() {
        if (!_state.value.isRefereeQRCodePresented) return
        loadRefereeQRCode()
    }

    private suspend fun loadRefereeQRCode() {
        val token = synchronized(stateLock) {
            qrToken += 1
            mutateStateLocked {
                it.copy(
                    isRefereeQRCodeLoading = true,
                    refereeQRCodeContent = "",
                    refereeQRCodeMatrix = null,
                    refereeQRCodeBitmap = null,
                    refereeQRCodeError = "",
                )
            }
            qrToken
        }

        try {
            val response = api.refereeQRCode(matchId)
            if (synchronized(stateLock) { token != qrToken }) return
            val content = response.qrcodeData
            if (response.success && !content.isNullOrEmpty()) {
                val matrix = qrMatrixEncoder(content)?.let(::LiveMatchQrMatrix)
                val bitmap = qrBitmapGenerator(content)
                synchronized(stateLock) {
                    if (token != qrToken) return
                    mutateStateLocked {
                        it.copy(
                            refereeQRCodeContent = content,
                            refereeQRCodeMatrix = matrix,
                            refereeQRCodeBitmap = bitmap,
                            isRefereeQRCodeLoading = false,
                        )
                    }
                }
                return
            }
            val errMsg = response.message?.takeIf { it.isNotEmpty() } ?: "生成裁判码失败"
            synchronized(stateLock) {
                if (token != qrToken) return
                mutateStateLocked {
                    it.copy(
                        refereeQRCodeError = errMsg,
                        toastMessage = errMsg,
                        isRefereeQRCodeLoading = false,
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            synchronized(stateLock) {
                if (token != qrToken) return
                mutateStateLocked {
                    it.copy(
                        refereeQRCodeError = "生成裁判码失败，请点击刷新",
                        toastMessage = "生成裁判码失败",
                        isRefereeQRCodeLoading = false,
                    )
                }
            }
        }
    }

    fun closeRefereeQRCode() {
        synchronized(stateLock) {
            qrToken += 1
            mutateStateLocked { clearRefereeQRCodeFields(it) }
        }
    }

    private fun clearRefereeQRCodeFields(state: LiveMatchUiState): LiveMatchUiState = state.copy(
        isRefereeQRCodePresented = false,
        isRefereeQRCodeLoading = false,
        refereeQRCodeContent = "",
        refereeQRCodeMatrix = null,
        refereeQRCodeBitmap = null,
        refereeQRCodeError = "",
    )

    // 返回 / 菜单

    fun requestBack() {
        mutateState {
            it.copy(
                confirm = LiveMatchConfirm(
                    kind = LiveMatchConfirmKind.BACK,
                    title = "暂时离开对局",
                    message = "离开页面不会结束对局或判负，可随时返回继续。",
                    confirmTitle = "离开",
                    cancelTitle = "继续对局",
                ),
            )
        }
    }

    fun cancelUnscoredMatch() {
        if (!_state.value.showCancelUnscoredButton) return
        mutateState {
            it.copy(
                confirm = LiveMatchConfirm(
                    kind = LiveMatchConfirmKind.CANCEL_UNSCORED_MATCH,
                    title = "确认取消对局",
                    message = "当前尚未记分，取消后不会计入战绩或排位分。",
                    confirmTitle = "确认取消",
                    cancelTitle = "继续对局",
                ),
            )
        }
    }

    private suspend fun executeCancelUnscoredMatch() {
        val acquired = synchronized(stateLock) {
            if (!_state.value.showCancelUnscoredButton || writeInFlight) {
                false
            } else {
                writeInFlight = true
                true
            }
        }
        if (!acquired) return
        val identity = session.currentIdentity
        try {
            val response = api.cancelMatch(matchId)
            if (session.currentIdentity != identity) return
            if (!response.success) {
                toast(response.message?.takeIf { it.isNotEmpty() } ?: "取消对局失败")
                return
            }
            mutateState { it.copy(status = 3) }
            emitMatchSettled()
            toast("对局已取消")
            leaveForHistory()
        } catch (e: CancellationException) {
            throw e
        } catch (error: Throwable) {
            if (session.currentIdentity != identity) return
            toast((error as? ApiError)?.message ?: "取消对局失败")
        } finally {
            synchronized(stateLock) {
                writeInFlight = false
            }
        }
    }

    fun selectMenu(option: LiveMatchMenuOption) {
        when (option.kind) {
            LiveMatchMenuOption.Kind.FINISH_MATCH -> finishMatch()
            LiveMatchMenuOption.Kind.CONCEDE_MATCH ->
                if (_state.value.isPoolLayout) offerPoolMatchConcession(actor = 1) else offerSnookerMatchConcession()
            LiveMatchMenuOption.Kind.CONCEDE_MATCH_PLAYER1 -> offerPoolMatchConcession(actor = 1)
            LiveMatchMenuOption.Kind.CONCEDE_MATCH_PLAYER2 -> offerPoolMatchConcession(actor = 2)
            LiveMatchMenuOption.Kind.SNOOKER_FORMAT -> toggleSnookerFormatEditor()
            LiveMatchMenuOption.Kind.AWARD_FRAME_PLAYER1 -> awardSnookerFrame(winner = 1)
            LiveMatchMenuOption.Kind.AWARD_FRAME_PLAYER2 -> awardSnookerFrame(winner = 2)
            LiveMatchMenuOption.Kind.RECORD_CONCESSION -> recordRefereeAcceptedConcession()
            // 生成二维码要发请求，由页面在协程里调用 openRefereeQRCode()。
            LiveMatchMenuOption.Kind.INVITE_REFEREE -> Unit
        }
    }

    fun acceptConfirm() {
        var finishAction: SnookerFrameAction? = null
        var awardWinner: Int? = null
        var concession: Pair<Int, Long>? = null
        val kind = synchronized(stateLock) {
            val currentConfirm = _state.value.confirm ?: return
            mutateStateLocked { it.copy(confirm = null) }
            when (currentConfirm.kind) {
                LiveMatchConfirmKind.FINISH_MATCH -> {
                    finishAction = pendingFinishAction
                }
                LiveMatchConfirmKind.AWARD_SNOOKER_FRAME -> {
                    awardWinner = pendingAwardWinner
                    pendingAwardWinner = null
                }
                LiveMatchConfirmKind.CONCEDE_POOL_MATCH -> {
                    concession = pendingConcession
                    pendingConcession = null
                }
                LiveMatchConfirmKind.BACK -> {
                    mutateStateLocked { it.copy(shouldDismiss = true) }
                }
                else -> Unit
            }
            currentConfirm.kind
        }

        when (kind) {
            LiveMatchConfirmKind.FINISH_MATCH -> {
                val action = finishAction ?: return
                scope.launch { executeFinishMatch(action) }
            }
            LiveMatchConfirmKind.REQUEST_FINISH -> {
                scope.launch { submitFinish(FinishSubmission.REQUEST) }
            }
            LiveMatchConfirmKind.CANCEL_UNSCORED_MATCH -> {
                scope.launch { executeCancelUnscoredMatch() }
            }
            LiveMatchConfirmKind.NEXT_ROUND -> {
                scope.launch { executeNextRound() }
            }
            LiveMatchConfirmKind.OFFER_SNOOKER_CONCESSION -> {
                val actor = _state.value.viewerFixedActor
                if (actor == 0) return
                scope.launch {
                    submitSnookerV2FrameAction(
                        fields = mapOf(
                            "actor" to MatchActionValue.IntValue(actor),
                            "action" to MatchActionValue.StringValue("offer_concession"),
                            "scope" to MatchActionValue.StringValue("match"),
                        ),
                        successMessage = "认输提议已发送",
                    )
                }
            }
            LiveMatchConfirmKind.CONCEDE_POOL_MATCH -> {
                val (actor, revision) = concession ?: return
                scope.launch { concedePoolMatch(actor = actor, revision = revision) }
            }
            LiveMatchConfirmKind.AWARD_SNOOKER_FRAME -> {
                val winner = awardWinner ?: return
                val label = _state.value.snookerActorLabel(winner)
                scope.launch {
                    submitSnookerV2FrameAction(
                        fields = mapOf(
                            "actor" to MatchActionValue.IntValue(winner),
                            "action" to MatchActionValue.StringValue("award_frame"),
                            "winner" to MatchActionValue.IntValue(winner),
                            "reason" to MatchActionValue.StringValue("裁判判局"),
                        ),
                        successMessage = "已判给$label",
                    )
                }
            }
            LiveMatchConfirmKind.BACK -> Unit
        }
    }

    fun cancelConfirm() {
        synchronized(stateLock) {
            pendingFinishAction = null
            pendingAwardWinner = null
            pendingConcession = null
            mutateStateLocked { it.copy(confirm = null) }
        }
    }

    // 页面可见性 / 身份

    fun setVisible(visible: Boolean) {
        val shouldResume = synchronized(stateLock) {
            if (isPreloaded || isVisible == visible) return
            isVisible = visible
            visible && !isLeaving && _state.value.phase == Phase.Ready
        }
        channel.setLiveActive(visible)
        if (shouldResume) {
            scope.launch { resume() }
        }
    }

    private suspend fun resume() {
        load(showLoading = false)
        val shouldSync = synchronized(stateLock) {
            isVisible && !isLeaving && _state.value.phase == Phase.Ready
        }
        if (!shouldSync) return
        if (channel.isConnected) {
            channel.requestLiveSync()
        } else {
            connectChannel()
        }
    }

    /** 页面被关闭：停止通道与倒计时，迟到响应由身份 / 令牌校验丢弃。 */
    fun stop() {
        clearConcedeUndo()
        val (jobToCancel, tokenToRemove) = synchronized(stateLock) {
            isLeaving = true
            val job = settleJob
            settleJob = null
            val token = messageToken
            messageToken = null
            job to token
        }
        jobToCancel?.cancel()
        scope.coroutineContext.cancelChildren()
        channel.setLiveActive(false)
        channel.closeLive()
        if (tokenToRemove != null) {
            channel.stopObservingLive(tokenToRemove)
        }
    }

    fun handleIdentityChange() {
        val currentIdentity = session.currentIdentity
        val (jobToCancel, tokenToRemove, shouldReload) = synchronized(stateLock) {
            if (isPreloaded || currentIdentity == pageIdentity) return
            loadToken += 1
            val job = settleJob
            settleJob = null
            didScheduleSettle = false
            val token = messageToken
            messageToken = null
            isLeaving = false
            pageIdentity = currentIdentity

            if (currentIdentity == null) {
                mutateStateLocked {
                    it.copy(
                        pageUserId = 0L,
                        phase = Phase.Failed("登录状态已变更，请返回重试"),
                    )
                }
                Triple(job, token, false)
            } else {
                resetForReloadLocked(currentIdentity.userId)
                Triple(job, token, true)
            }
        }

        jobToCancel?.cancel()
        channel.closeLive()
        if (tokenToRemove != null) {
            channel.stopObservingLive(tokenToRemove)
        }
        if (!shouldReload) return

        val nextToken = channel.observeLive { message -> handle(message) }
        synchronized(stateLock) {
            messageToken = nextToken
        }
        scope.launch { load(showLoading = true) }
    }

    private fun resetForReloadLocked(userId: Long) {
        qrToken += 1
        pendingFinishAction = null
        choiceHandler = null
        pendingAwardWinner = null
        pendingConcession = null
        resultNavigationGuard.hasNavigatedToResult = false
        val preserved = _state.value
        _state.value = LiveMatchUiState(
            phase = Phase.Loading,
            gameType = preserved.gameType,
            gameTypeName = preserved.gameTypeName,
            matchMode = preserved.matchMode,
            myInfo = preserved.myInfo,
            opponentInfo = preserved.opponentInfo,
            isPlayer1 = preserved.isPlayer1,
            pageUserId = userId,
            nowValue = now(),
        )
    }

    // 结算 / 跳转

    private fun invalidateRankAfterSettlement(snapshot: LiveMatchSnapshot) {
        val shouldInvalidate = synchronized(stateLock) {
            var s = _state.value
            if (!snapshot.matchMode.isNullOrEmpty()) {
                s = s.copy(matchMode = snapshot.matchMode)
                _state.value = s
            }
            LiveMatchSettlement.shouldInvalidateRank(
                isParticipant = s.viewerRole == "player1" || s.viewerRole == "player2",
                matchMode = s.matchMode,
                status = snapshot.status ?: s.status,
                result = snapshot.result,
                player1Score = snapshot.player1Score,
                player2Score = snapshot.player2Score,
                myScore = snapshot.myScore ?: s.myScore,
                opponentScore = snapshot.opponentScore ?: s.opponentScore,
            )
        }
        if (shouldInvalidate) {
            emitRankInvalidated()
        }
    }

    private fun invalidateRankAfterSettlement(response: LiveMatchWriteResponse) {
        if (response.snapshot != null) {
            invalidateRankAfterSettlement(response.snapshot)
            return
        }
        val shouldInvalidate = synchronized(stateLock) {
            val s = _state.value
            LiveMatchSettlement.shouldInvalidateRank(
                isParticipant = s.viewerRole == "player1" || s.viewerRole == "player2",
                matchMode = s.matchMode,
                status = s.status,
                result = response.result,
                player1Score = response.player1Score,
                player2Score = response.player2Score,
                myScore = response.myScore ?: s.myScore,
                opponentScore = response.opponentScore ?: s.opponentScore,
            )
        }
        if (shouldInvalidate) {
            emitRankInvalidated()
        }
    }

    private fun navigateToResultOnce() {
        synchronized(stateLock) {
            if (isLeaving) return
            if (!MatchNavigation.consumeResultNavigationGuard(resultNavigationGuard)) return
            mutateStateLocked { current ->
                current.copy(
                    destination = if (current.isSpectator) {
                        LiveMatchDestination.PublicDetail(matchId)
                    } else {
                        LiveMatchDestination.Result(matchId)
                    },
                )
            }
        }
    }

    private fun leaveForHistory() {
        val shouldClose = synchronized(stateLock) {
            if (isLeaving) {
                false
            } else {
                isLeaving = true
                mutateStateLocked { current ->
                    if (current.isSpectator) {
                        current.copy(shouldDismiss = true)
                    } else {
                        current.copy(destination = LiveMatchDestination.MatchHistory)
                    }
                }
                true
            }
        }
        if (shouldClose) {
            channel.closeLive()
        }
    }

    fun consumeDestination() {
        mutateState { it.copy(destination = null) }
    }

    fun consumeToast() {
        mutateState { it.copy(toastMessage = null) }
    }

    fun consumeDismiss() {
        mutateState { it.copy(shouldDismiss = false) }
    }

    // 工具

    private fun ensure(allowed: Boolean, message: String): Boolean {
        if (allowed) return true
        val fallback = _state.value.viewerUi.readonlyHint.ifEmpty { "当前由裁判负责记分" }
        toast(message.ifEmpty { fallback })
        return false
    }

    private fun toast(message: String) {
        mutateState { it.copy(toastMessage = message) }
    }

    companion object {
        private val snapshotJson: Json = ApiClient.defaultJson()

        /**
         * 同步构造预置快照模型，供 Compose 预览与亮/暗快照测试使用；
         * 不会发起网络请求、不会打开 WebSocket 通道，也不会调度定时任务。
         */
        fun preloaded(
            session: SessionStore,
            matchId: Long,
            snapshot: LiveMatchSnapshot? = null,
            entry: LiveMatchEntry = LiveMatchEntry.AUTOMATIC,
            phase: Phase = Phase.Ready,
            isConnected: Boolean = true,
            now: () -> Instant = Instant::now,
            pageUserId: Long? = null,
            isSnookerFoulEditorShown: Boolean = false,
            isFormatEditorShown: Boolean = false,
            isSnookerFormatEditorShown: Boolean = false,
            concedeUndo: ConcedeUndo? = null,
            isRefereeQRCodePresented: Boolean = false,
            refereeQRCodeContent: String = "",
            refereeQRCodeMatrix: LiveMatchQrMatrix? = null,
            refereeQRCodeBitmap: Bitmap? = null,
            refereeQRCodeError: String = "",
            channel: LiveMatchChannel = PreloadedLiveMatchChannel(initialConnected = isConnected),
        ): LiveMatchModel {
            val model = LiveMatchModel(
                session = session,
                matchId = matchId,
                entry = entry,
                channel = channel,
                now = now,
                sleepMs = { _ -> },
            )
            val resolvedUserId = pageUserId ?: session.currentIdentity?.userId ?: 0L
            synchronized(model.stateLock) {
                model.didStart = true
                model.isPreloaded = true
                if (pageUserId != null) {
                    model.pageIdentity = SessionIdentity(
                        userId = pageUserId,
                        generation = session.currentIdentity?.generation ?: 0,
                    )
                }
                model.mutateStateLocked { it.copy(pageUserId = resolvedUserId) }
            }
            if (snapshot != null) {
                model.applyDetail(snapshot, isPublic = entry == LiveMatchEntry.SPECTATOR)
            }
            model.mutateState { current ->
                val resolvedMatrix = refereeQRCodeMatrix ?: if (
                    isRefereeQRCodePresented && refereeQRCodeContent.isNotEmpty()
                ) {
                    model.qrMatrixEncoder(refereeQRCodeContent)?.let(::LiveMatchQrMatrix)
                } else {
                    null
                }
                val resolvedBitmap = refereeQRCodeBitmap ?: if (
                    isRefereeQRCodePresented && refereeQRCodeContent.isNotEmpty()
                ) {
                    model.qrBitmapGenerator(refereeQRCodeContent)
                } else {
                    null
                }
                current.copy(
                    phase = phase,
                    isConnected = isConnected,
                    pageUserId = resolvedUserId,
                    concedeUndo = concedeUndo,
                    isRefereeQRCodePresented = isRefereeQRCodePresented,
                    refereeQRCodeContent = if (isRefereeQRCodePresented) refereeQRCodeContent else "",
                    refereeQRCodeMatrix = resolvedMatrix,
                    refereeQRCodeBitmap = resolvedBitmap,
                    refereeQRCodeError = if (isRefereeQRCodePresented) refereeQRCodeError else "",
                )
            }
            if (isSnookerFoulEditorShown) {
                model.toggleSnookerFoulEditor()
            }
            if (isFormatEditorShown) {
                model.toggleFormatEditor()
            }
            if (isSnookerFormatEditorShown) {
                model.toggleSnookerFormatEditor()
            }
            return model
        }

        private fun firstNonEmpty(value: String?, fallback: String): String =
            if (!value.isNullOrEmpty()) value else fallback

        fun snookerColorName(score: Int): String = when (score) {
            2 -> "黄球"
            3 -> "绿球"
            4 -> "咖啡球"
            5 -> "蓝球"
            6 -> "粉球"
            7 -> "黑球"
            else -> ""
        }

        /** 业务失败（HTTP 200 + success:false）沿用服务端文案；网络/服务异常用页面兜底。 */
        private fun failureMessage(error: Throwable, fallback: String): String {
            val apiError = error as? ApiError ?: return fallback
            if (apiError.kind != ApiError.Kind.BUSINESS || apiError.message.isEmpty()) {
                return fallback
            }
            return apiError.message
        }

        /**
         * 请求层把 `success:false` 转成 ApiError 时，服务端没给文案会填通用兜底；
         * 这种情况下页面用自己的业务提示，避免把冲突误报成网络错误。
         */
        private fun writeFailureMessage(
            error: Throwable,
            businessFallback: String?,
            networkFallback: String,
        ): String {
            val apiError = error as? ApiError
                ?: return failureMessage(error, fallback = networkFallback)
            if (apiError.kind != ApiError.Kind.BUSINESS) {
                return failureMessage(error, fallback = networkFallback)
            }
            if (apiError.message == ApiClient.GENERIC_BUSINESS_MESSAGE && businessFallback != null) {
                return businessFallback
            }
            return failureMessage(error, fallback = networkFallback)
        }
    }
}

/** 供 `LiveMatchModel.preloaded` 使用的无副作用通道，保证预览与快照测试不建立真实连接。 */
private class PreloadedLiveMatchChannel(
    initialConnected: Boolean,
) : LiveMatchChannel {
    override var isConnected: Boolean = initialConnected
        private set

    override suspend fun openLive(matchId: Long, allowAnonymous: Boolean) = Unit
    override suspend fun requestLiveSync() = Unit
    override fun setLiveActive(active: Boolean) = Unit
    override fun closeLive() {
        isConnected = false
    }

    override fun observeLive(handler: (RealtimeMessage) -> Unit): UUID = UUID.randomUUID()
    override fun stopObservingLive(token: UUID) = Unit
}
