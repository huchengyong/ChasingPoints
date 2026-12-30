import Combine
import Foundation
import UIKit

struct LiveMatchWinGroup: Identifiable, Equatable {
    let actor: Int
    let label: String
    let foulScoringLabel: String
    let options: [ScoringActionOption]

    var id: Int { actor }
}

struct LiveMatchMenuOption: Identifiable, Equatable {
    enum Kind: Equatable {
        case concedeMatch
        case concedeMatchPlayer1
        case concedeMatchPlayer2
        case finishMatch
        case inviteReferee
        case snookerFormat
        case awardFramePlayer1
        case awardFramePlayer2
        case recordConcession
    }

    let kind: Kind
    let title: String

    /// 认输、判局等会改变比赛走向的菜单项用危险色提示。
    var isDestructive: Bool {
        switch kind {
        case .inviteReferee, .snookerFormat: false
        default: true
        }
    }

    var id: Kind { kind }
}

/// 实时计分页的核心状态：三种入口读取、修订号收敛、角色能力、统一写锁、结束流程与赛场消息。
@MainActor
final class LiveMatchModel: ObservableObject {
    enum Phase: Equatable {
        case loading
        case ready
        case failed(String)
    }

    private enum FinishSubmission {
        case request
        case confirm
        case dispute
        case withdraw
    }

    // MARK: - 依赖

    private let session: SessionStore
    private let api: LiveMatchAPI
    private let channel: LiveMatchChannel
    private let now: () -> Date
    private let sleep: (TimeInterval) async throws -> Void
    private var onMatchSettled: () -> Void
    private var onRankInvalidated: () -> Void
    let entry: LiveMatchEntry
    let matchId: Int64

    // MARK: - 生命周期内部状态

    private var pageIdentity: SessionIdentity?
    private var didStart = false
    private var loadToken = 0
    private var messageToken: UUID?
    private var settleTask: Task<Void, Never>?
    private var didScheduleSettle = false
    private var qrToken = 0
    private var isLeaving = false
    private var isVisible = true
    private var writeInFlight = false
    private var finishActionBusy = false
    private var pendingFinishAction: SnookerFrameAction?
    private var hasNavigatedToResult = false
    private var choiceHandler: ((Int) -> Void)?
    private var pendingAwardWinner: Int?

    // MARK: - 页面状态

    @Published private(set) var phase: Phase = .loading
    @Published private(set) var gameType = 3
    @Published private(set) var gameTypeName = "中式八球"
    @Published private(set) var matchMode = "ranked"
    @Published private(set) var status: Int?
    @Published private(set) var myScore = 0
    @Published private(set) var opponentScore = 0
    @Published private(set) var currentFrameMyScore = 0
    @Published private(set) var currentFrameOpponentScore = 0
    @Published private(set) var currentFrameStarted = true
    @Published private(set) var currentRound = 1
    @Published private(set) var totalRounds = 0
    @Published private(set) var serverRevision: Int64 = 0
    @Published private(set) var durationSeconds: Int64 = 0
    @Published private(set) var myInfo = LiveMatchPlayerInfo()
    @Published private(set) var opponentInfo = LiveMatchPlayerInfo()
    @Published private(set) var isPlayer1 = true
    @Published private(set) var viewerRole = "player1"
    @Published private(set) var refereeBound = false
    @Published private(set) var refereeUserId: Int64 = 0
    @Published private(set) var refereeName = ""
    @Published private(set) var refereeAvatar = ""
    @Published private(set) var canScore = false
    @Published private(set) var canUndo = false
    @Published private(set) var canFinish = false
    @Published private(set) var canRequestFinish = false
    @Published private(set) var canConfirmFinish = false
    @Published private(set) var canDisputeFinish = false
    @Published private(set) var canWithdrawFinish = false
    @Published private(set) var finishState = "none"
    @Published private(set) var finishRequestedBy: Int64 = 0
    @Published private(set) var challengeId: Int64 = 0
    @Published private(set) var lastAction: MatchLastAction?
    @Published private(set) var isSyncing = false
    @Published private(set) var isConnected = false

    // 赛制（中八、美九与斯诺克共用同一套编辑交互）
    @Published private(set) var matchFormat = ""
    @Published private(set) var targetWins = 0
    @Published private(set) var canChangeMatchFormat = false
    @Published private(set) var isFormatEditorShown = false
    @Published private(set) var draftMatchFormat = PoolMatchFormat.free
    @Published private(set) var draftTargetWins = 10
    @Published private(set) var isFormatSaving = false
    @Published private(set) var formatError = ""

    /// 记下就会立即结算整场的一局先不提交，等滑动确认；局面一有新变化就作废。
    struct LastFrameWin: Equatable {
        let option: ScoringActionOption
        let actor: Int
        let revision: Int64
    }

    @Published private var pendingLastFrame: LastFrameWin?
    @Published private(set) var snookerRulesVersion = 0
    @Published private(set) var snookerFormat = SnookerMatchFormat.free
    @Published private(set) var snookerTargetWins = 0
    @Published private(set) var canChangeSnookerFormat = false
    @Published private(set) var isSnookerFormatEditorShown = false
    @Published private(set) var draftSnookerFormat = SnookerMatchFormat.free
    @Published private(set) var draftSnookerTargetWins = 3
    @Published private(set) var isSnookerFormatSaving = false
    @Published private(set) var snookerFormatError = ""

    // 斯诺克 V1：红球与清彩进度由服务端下发。
    @Published private(set) var snookerRedBallCount = 0
    @Published private(set) var snookerClearanceStarted = false
    @Published private(set) var snookerClearedColors: [Int] = []
    @Published private(set) var snookerExpectedClearanceScore = 0
    @Published private(set) var snookerClearanceCompleted = false
    @Published private(set) var snookerScoringActor = 1
    @Published private(set) var snookerFoulingActor = 1

    // 斯诺克 V2：服务端权威局面与犯规编辑器草稿。
    @Published private(set) var snookerV2State = SnookerV2State()
    @Published private(set) var isSnookerDialColorsOpen = false
    @Published private(set) var snookerDialActiveBall = 0
    @Published private(set) var isSnookerFoulFanOpen = false
    @Published private(set) var snookerFoulFanPenalty = 0
    @Published private(set) var isSnookerFoulEditorShown = false
    @Published private(set) var snookerFoulPenalty = 4
    @Published private(set) var snookerFoulBallOnValue = 2
    @Published private(set) var snookerFoulRedsRemoved = 0
    @Published private(set) var snookerFoulResolution = "incoming_plays"
    @Published private(set) var snookerFoulAndMiss = false
    @Published private(set) var snookerMissSequenceEligible = false
    @Published private(set) var snookerFreeBallAwarded = false
    @Published private(set) var snookerFoulCueBallInHand = false
    @Published private(set) var choice: LiveMatchChoice?

    /// 认输后直接进入下一局，只在这段时间内可以撤销；局面一有新变化就不再提供。
    struct ConcedeUndo: Equatable {
        let revision: Int64
        let startedAt: Date
        var isPending = false
    }

    static let concedeUndoSeconds: TimeInterval = 5
    @Published private(set) var concedeUndo: ConcedeUndo?
    private var concedeUndoTask: Task<Void, Never>?

    // 结束确认
    @Published private(set) var nowValue: Date
    private var finishCountdownAnchor: FinishCountdownAnchor?
    @Published private(set) var confirm: LiveMatchConfirm?
    @Published private(set) var toastMessage: String?
    @Published private(set) var destination: LiveMatchDestination?
    @Published private(set) var shouldDismiss = false

    // 裁判二维码
    @Published private(set) var isRefereeQRCodePresented = false
    @Published private(set) var isRefereeQRCodeLoading = false
    @Published private(set) var refereeQRCodeContent = ""
    @Published private(set) var refereeQRCodeImage: UIImage?
    @Published private(set) var refereeQRCodeError = ""

    init(
        session: SessionStore,
        matchId: Int64,
        entry: LiveMatchEntry = .automatic,
        api: LiveMatchAPI? = nil,
        channel: LiveMatchChannel? = nil,
        now: @escaping () -> Date = Date.init,
        sleep: @escaping (TimeInterval) async throws -> Void = { try await Task.sleep(for: .seconds($0)) },
        onMatchSettled: @escaping () -> Void = {},
        onRankInvalidated: @escaping () -> Void = {}
    ) {
        self.session = session
        self.matchId = matchId
        self.entry = entry
        self.api = api ?? LiveMatchAPI(session: session)
        self.channel = channel ?? MatchRealtime(session: session)
        self.now = now
        self.sleep = sleep
        self.onMatchSettled = onMatchSettled
        self.onRankInvalidated = onRankInvalidated
        self.pageIdentity = session.identity
        self.nowValue = now()
    }

    /// 结算回调依赖环境里的 `ActivityStore`，只能在视图拿到环境后补上。
    func setSettlementHandlers(
        onMatchSettled: @escaping () -> Void,
        onRankInvalidated: @escaping () -> Void
    ) {
        self.onMatchSettled = onMatchSettled
        self.onRankInvalidated = onRankInvalidated
    }

    // MARK: - 展示派生

    var isReferee: Bool { viewerRole == "referee" }
    var isSpectator: Bool { viewerRole == "spectator" }
    var isSnookerV2: Bool { gameType == 1 && snookerRulesVersion == 2 }
    /// 中式八球与美式九球：比分是赢下的局数，每局记一胜。
    var isPoolLayout: Bool { PoolMatchFormat.isPoolMatchFormatGameType(gameType) }
    var isPoolFormatVisible: Bool {
        isPoolLayout
            && !matchFormat.isEmpty
            && matchFormat != PoolMatchFormat.legacy
    }

    var viewerUi: PlayingViewerUi {
        MatchRoleView.resolvePlayingViewerUi(PlayingViewerUiInput(
            viewerRole: viewerRole,
            canScore: isSpectator ? false : canScore,
            canUndo: isSpectator ? false : canUndo,
            canFinish: isSpectator ? false : canFinish,
            refereeName: refereeName,
            canRequestFinish: isSpectator ? false : canRequestFinish,
            canConfirmFinish: isSpectator ? false : canConfirmFinish,
            canDisputeFinish: isSpectator ? false : canDisputeFinish,
            canWithdrawFinish: isSpectator ? false : canWithdrawFinish,
            finishState: finishState,
            lastAction: lastAction
        ))
    }

    var showCancelUnscoredButton: Bool {
        MatchRoleView.canCancelUnscoredMatch(
            viewerRole: viewerRole,
            refereeBound: refereeBound,
            finishState: finishState,
            matchStatus: status,
            gameType: gameType,
            myScore: myScore,
            opponentScore: opponentScore,
            canFinish: canFinish,
            canRequestFinish: canRequestFinish
        )
    }

    var showUnscoredNineBallWaitHint: Bool {
        !isSpectator
            && !refereeBound
            && viewerRole == "player2"
            && finishState != "pending_confirmation"
            && status != 2
            && status != 3
            && gameType == 2
            && myScore == 0
            && opponentScore == 0
            && !canFinish
            && !canRequestFinish
    }

    var gameSubtitle: String {
        isSpectator ? "上方为整场 frame，下方同步当前局得分" : "上方为整场 frame，下方记录当前局得分"
    }

    var scoreboardSubtitle: String { "\(gameSubtitle) · \(viewerUi.subtitleSuffix)" }

    var matchModeText: String { matchMode == "ranked" ? "排位赛" : "练习赛" }

    var durationText: String { LiveMatchText.duration(durationSeconds) }

    var currentRoundText: String {
        LiveMatchText.roundText(gameType: gameType, currentFrameStarted: currentFrameStarted, currentRound: currentRound)
    }

    var syncStatusText: String { isSyncing ? "比分同步中" : "实时同步中" }

    var actionPanelDescription: String {
        LiveMatchText.actionPanelDescription(
            canScore: canScore,
            readonlyHint: viewerUi.readonlyHint,
            gameType: gameType,
            isSnookerV2: isSnookerV2,
            isReferee: isReferee,
            isSpectator: isSpectator
        )
    }

    var readonlyTitle: String { isSpectator ? "当前为只读观赛" : "当前为只读" }
    var readonlyDescription: String {
        if !viewerUi.readonlyHint.isEmpty { return viewerUi.readonlyHint }
        return isSpectator ? "比分将随现场实时同步" : "请等待裁判完成记分操作"
    }

    var matchFormatLabel: String { PoolMatchFormat.label(matchFormat, targetWins: targetWins) }
    var draftMatchFormatHint: String { PoolMatchFormat.hint(draftMatchFormat, targetWins: draftTargetWins) }

    private var isFreeNormalFinish: Bool {
        (isSnookerV2 && snookerFormat == SnookerMatchFormat.free)
            || (isPoolFormatVisible && matchFormat == PoolMatchFormat.free)
    }

    var finishButtonLabel: String { LiveMatchText.finishButtonLabel(isFreeNormalFinish: isFreeNormalFinish) }
    var finishRequestButtonLabel: String { LiveMatchText.finishRequestButtonLabel(isFreeNormalFinish: isFreeNormalFinish) }

    var showInviteRefereeAction: Bool {
        !isReferee && !isSpectator && !refereeBound
    }

    private func winOptions(viewerRole: String, uiActor: Int) -> [ScoringActionOption] {
        isPoolLayout
            ? MatchScoringTarget.buildPoolWinOptions(gameType: gameType, viewerRole: viewerRole, uiActor: uiActor)
            : MatchScoringTarget.buildJiuqiuWinOptions(viewerRole: viewerRole, uiActor: uiActor)
    }

    var winDialOptions: [ScoringActionOption] { winOptions(viewerRole: viewerRole, uiActor: 2) }

    var refereeWinGroups: [LiveMatchWinGroup] {
        [1, 2].map { actor in
            LiveMatchWinGroup(
                actor: actor,
                label: MatchScoringTarget.resolveScoringParticipantLabel(viewerRole: "referee", uiActor: actor),
                foulScoringLabel: MatchScoringTarget.resolveScoringParticipantLabel(
                    viewerRole: "referee",
                    uiActor: actor == 1 ? 2 : 1
                ),
                options: winOptions(viewerRole: "referee", uiActor: actor)
            )
        }
    }

    /// 首局前修改赛制时占用拨盘的位置。
    var isPoolFormatEditorVisible: Bool { isPoolFormatVisible && canChangeMatchFormat && isFormatEditorShown }

    var isWinDialVisible: Bool { (gameType == 2 || isPoolLayout) && viewerUi.showActionPanel }

    /// 每次记分都会加分，0:0 时没有可撤销的操作。
    var hasRecordedWin: Bool { myScore + opponentScore > 0 }

    var boardLastScore: BoardLastScore? {
        if isPoolLayout {
            return MatchScoringTarget.resolvePoolLastWin(gameType: gameType, lastAction: lastAction, isPlayer1: isPlayer1)
        }
        return MatchScoringTarget.resolveJiuqiuLastScore(
            lastAction: lastAction,
            isPlayer1: isPlayer1,
            labels: [viewerUi.leftIdentity, viewerUi.rightIdentity]
        )
    }

    /// 等待滑动确认的最后一局。
    var lastFrameWin: LastFrameWin? {
        guard isWinDialVisible, let pending = pendingLastFrame, pending.revision == serverRevision else { return nil }
        return pending
    }

    /// 记下最后一局之后的整场比分。
    var lastFrameScoreText: String {
        let actor = lastFrameWin?.actor
        return "\(String(myScore + (actor == 1 ? 1 : 0))) : \(String(opponentScore + (actor == 2 ? 1 : 0)))"
    }

    /// 抢 N 局才有明确的终点，对方直接补到目标局数；自由局数随时可以正常结束。
    private var canConcedePoolMatch: Bool {
        isPoolLayout && matchFormat == PoolMatchFormat.raceTo && viewerUi.showActionPanel
    }

    // MARK: - 斯诺克派生

    var viewerFixedActor: Int { isReferee ? 0 : (isPlayer1 ? 1 : 2) }

    var snookerFormatLabel: String {
        SnookerMatchFormat.label(snookerFormat, targetWins: snookerTargetWins)
    }

    var snookerFormatHint: String {
        SnookerMatchFormat.hint(snookerFormat, targetWins: snookerTargetWins)
    }

    var draftSnookerFormatHint: String {
        SnookerMatchFormat.hint(draftSnookerFormat, targetWins: draftSnookerTargetWins)
    }

    var canStartNextSnookerFrameValue: Bool {
        SnookerMatchFormat.canStartNextSnookerFrame(
            format: snookerFormat,
            targetWins: snookerTargetWins,
            myScore: myScore,
            opponentScore: opponentScore
        )
    }

    var snookerRedBallText: String {
        "红球 \(String(snookerRedBallCount))/15"
    }

    var snookerRedBallRemaining: Int { max(15 - snookerRedBallCount, 0) }

    var isSnookerRedDisabled: Bool {
        gameType == 1 && (snookerRedBallCount >= 15 || !currentFrameStarted)
    }

    private var snookerClearedColorNames: [String] {
        snookerClearedColors.compactMap(Self.snookerColorName)
    }

    var snookerNextClearanceColorName: String {
        Self.snookerColorName(snookerExpectedClearanceScore)
    }

    var snookerRedHintText: String {
        if !currentFrameStarted {
            return "当前局已结束，可开始下一局，或直接结束整场比赛"
        }
        if snookerClearanceCompleted {
            return "清彩阶段已完成，请确认本局胜方"
        }
        if snookerClearanceStarted {
            let clearedText = snookerClearedColorNames.isEmpty ? "" : "，已完成：\(snookerClearedColorNames.joined(separator: "、"))"
            let nextText = snookerNextClearanceColorName.isEmpty ? "" : "，下一颗：\(snookerNextClearanceColorName)"
            return "已进入清彩阶段，彩球需按顺序计分\(clearedText)\(nextText)"
        }
        if isSnookerRedDisabled { return "本局红球已打完，请先记录最后一颗红球后的彩球" }
        if snookerRedBallRemaining <= 2 { return "本局红球还剩 \(String(snookerRedBallRemaining)) 颗" }
        return "斯诺克最多打完15套红球"
    }

    func isSnookerScoreDisabled(_ score: Int) -> Bool {
        guard gameType == 1 else { return false }
        if !currentFrameStarted { return true }
        if score == 1 { return isSnookerRedDisabled }
        if !snookerClearanceStarted { return false }
        if snookerExpectedClearanceScore > 0 {
            return score != snookerExpectedClearanceScore
        }
        return false
    }

    var snookerScoreTitle: String {
        isReferee
            ? "给\(MatchScoringTarget.resolveScoringParticipantLabel(viewerRole: "referee", uiActor: snookerScoringActor))计分"
            : "进球"
    }

    var snookerFoulTitle: String {
        if isReferee {
            let foulingLabel = MatchScoringTarget.resolveScoringParticipantLabel(
                viewerRole: "referee",
                uiActor: snookerFoulingActor
            )
            let scoringLabel = MatchScoringTarget.resolveScoringParticipantLabel(
                viewerRole: "referee",
                uiActor: snookerFoulingActor == 1 ? 2 : 1
            )
            return "\(foulingLabel)犯规，给\(scoringLabel)加分"
        }
        return "犯规"
    }

    var snookerV2PhaseLabel: String { SnookerV2.phaseLabel(snookerV2State) }
    var snookerV2BallOnLabel: String { SnookerV2.ballOnLabel(snookerV2State) }
    var snookerV2PotOptions: [SnookerBall] { SnookerV2.potOptions(snookerV2State) }
    var snookerColorOptions: [SnookerBall] { Array(SnookerV2.balls.dropFirst()) }
    // 选手单向记分：进球只记对手，犯规只记自己，换手由下一杆推断；裁判按当前击球方逐杆记录。
    var snookerShotState: SnookerV2State {
        isReferee ? snookerV2State : SnookerV2.settleTurn(snookerV2State, actor: viewerFixedActor == 1 ? 2 : 1)
    }
    var snookerFoulState: SnookerV2State {
        isReferee ? snookerV2State : SnookerV2.settleTurn(snookerV2State, actor: viewerFixedActor)
    }
    var snookerFoulActorLabel: String { snookerActorLabel(snookerFoulState.striker) }
    var snookerFoulScorerLabel: String {
        let actor = snookerFoulState.striker
        return actor == 1 || actor == 2 ? snookerActorLabel(actor == 1 ? 2 : 1) : "待确定"
    }
    var snookerDialView: SnookerDial.ViewState {
        let state = snookerShotState
        return SnookerDial.view(
            state: state,
            strikerLabel: snookerActorLabel(state.striker),
            oneWay: !isReferee,
            waiting: SnookerV2.isLastColorPending(snookerV2State, actor: viewerFixedActor),
            colorsOpen: isSnookerDialColorsOpen,
            activeBall: snookerDialActiveBall
        )
    }
    var snookerFoulResolutions: [(value: String, label: String)] {
        let offender = snookerFoulActorLabel
        let incoming = snookerFoulScorerLabel
        return [
            ("incoming_plays", "\(incoming)从现状击球"),
            ("offender_plays_from_left", "由\(offender)从现状继续"),
            ("offender_replays_original", "复原球位，由\(offender)重打"),
        ]
    }
    var snookerFoulMinimumPenalty: Int {
        SnookerV2.minimumPenalty(snookerFoulState, ballOnValue: snookerFoulBallOnValue)
    }

    /// 选手滑选犯规时的最低罚分；其余犯规细节只有裁判记录。
    var snookerPlayerFoulMinimum: Int { SnookerV2.minimumPenalty(snookerFoulState, ballOnValue: 2) }

    var snookerDialTip: String {
        guard canRecordSnookerStroke else { return snookerV2BallOnLabel }
        guard isSnookerFoulFanOpen else { return snookerDialView.tip }
        return snookerFoulFanPenalty > 0 ? "犯规 \(String(snookerFoulFanPenalty)) 分" : "滑到罚分上松手记录"
    }

    var snookerRemainingPoints: Int { SnookerV2.remainingPoints(snookerV2State) }
    var isOverScoredByOpponent: Bool {
        SnookerV2.isOverScored(snookerV2State, score: currentFrameMyScore, opponentScore: currentFrameOpponentScore)
    }
    var isSnookerOverScored: Bool {
        isOverScoredByOpponent
            || SnookerV2.isOverScored(snookerV2State, score: currentFrameOpponentScore, opponentScore: currentFrameMyScore)
    }
    var canConcedeSnookerFrame: Bool { !isReferee && canRecordSnookerStroke && isOverScoredByOpponent }
    /// 认输这一局后对方即达到赛制终点，整场比赛随之结束。
    var isConcedingMatchPoint: Bool {
        !SnookerMatchFormat.canStartNextSnookerFrame(
            format: snookerFormat,
            targetWins: snookerTargetWins,
            myScore: myScore,
            opponentScore: opponentScore + 1
        )
    }
    var concedeSliderLabel: String { isConcedingMatchPoint ? "右滑认输，结束比赛" : "右滑认输本局" }
    var showConcedeUndo: Bool { concedeUndo?.revision == serverRevision }

    var canRespondToSnookerConcession: Bool {
        let pendingActor = snookerV2State.pendingConcessionActor
        return pendingActor > 0 && (isReferee || viewerFixedActor == (pendingActor == 1 ? 2 : 1))
    }

    func canStartRespottedBlack(_ actor: Int) -> Bool {
        canScore && snookerV2State.respottedBlackPending && snookerV2State.pendingConcessionActor == 0
            && (actor == 1 || actor == 2)
    }

    var isSnookerV2ScorePanelVisible: Bool {
        currentFrameStarted && snookerV2State.pendingConcessionActor == 0
    }

    var isChallengeMatchFinishSlider: Bool {
        challengeId > 0
            && finishState != "pending_confirmation"
            && (viewerUi.showFinishButton || (viewerUi.showFinishRequestButton ?? false))
    }

    var finishSlideNote: String {
        FinishCountdown.buildSlideNote(
            ranked: canRequestFinish,
            opponentName: opponentInfo.nickname,
            myScore: myScore,
            opponentScore: opponentScore
        )
    }

    var finishSecondsLeft: Int {
        FinishCountdown.secondsLeft(finishCountdownAnchor, now: nowValue)
    }

    var finishConfirmView: FinishConfirmView {
        FinishCountdown.resolveConfirmView(FinishConfirmInput(
            finishState: finishState,
            secondsLeft: finishSecondsLeft,
            isRequester: finishRequestedBy > 0 && finishRequestedBy == (pageIdentity?.userId ?? 0),
            opponentName: opponentInfo.nickname,
            myScore: myScore,
            opponentScore: opponentScore,
            canWithdrawFinish: canWithdrawFinish,
            canConfirmFinish: canConfirmFinish,
            canDisputeFinish: canDisputeFinish,
            viewerRole: viewerRole
        ))
    }

    var showFinishConfirmDialog: Bool {
        let view = finishConfirmView
        return view.visible && view.role == "responder" && !view.finishing
    }

    var showFinishConfirmPanel: Bool {
        finishConfirmView.visible && !showFinishConfirmDialog
    }

    /// 斯诺克 V2 使用选手视角布局：大比分记分牌 + 彩球拨盘，次要操作收进右上角菜单。
    var isSnookerV2Layout: Bool { gameType == 1 && isSnookerV2 }

    /// 九球追分、中式八球与美式九球沿用同一套记分牌：比分就是整场总分或局数，不标击球方。
    var isBoardLayout: Bool { isSnookerV2Layout || gameType == 2 || isPoolLayout }

    /// 当前击球方在记分牌上的位置：0 左、1 右、-1 未确定。
    var snookerV2StrikerSide: Int {
        let striker = snookerV2State.striker
        guard striker == 1 || striker == 2 else { return -1 }
        return striker == (isPlayer1 ? 1 : 2) ? 0 : 1
    }

    var isSnookerDialVisible: Bool {
        isSnookerV2Layout
            && viewerUi.showActionPanel
            && isSnookerV2ScorePanelVisible
            && !snookerV2State.respottedBlackPending
    }

    var canRecordSnookerStroke: Bool {
        isSnookerDialVisible && (1...2).contains(snookerV2State.striker)
    }

    /// 未进球只能记当前击球方；选手只能记对手，轮到自己时不可用。
    var canRecordSnookerMiss: Bool {
        canRecordSnookerStroke && (isReferee || snookerV2State.striker != viewerFixedActor)
    }

    private var canDecideSnookerFrame: Bool {
        currentFrameStarted
            && !snookerV2State.respottedBlackPending
            && snookerV2State.pendingConcessionActor == 0
    }

    private var snookerV2MenuOptions: [LiveMatchMenuOption] {
        var options: [LiveMatchMenuOption] = []
        if showInviteRefereeAction {
            options.append(LiveMatchMenuOption(kind: .inviteReferee, title: "邀请裁判"))
        }
        if canChangeSnookerFormat {
            options.append(LiveMatchMenuOption(kind: .snookerFormat, title: "对局赛制"))
        }
        if isReferee {
            if canDecideSnookerFrame && viewerUi.showActionPanel {
                options.append(LiveMatchMenuOption(kind: .awardFramePlayer1, title: "本局判给选手1"))
                options.append(LiveMatchMenuOption(kind: .awardFramePlayer2, title: "本局判给选手2"))
                options.append(LiveMatchMenuOption(kind: .recordConcession, title: "记录双方已接受的认输"))
            }
        } else if !isSpectator {
            options.append(LiveMatchMenuOption(kind: .concedeMatch, title: "认输整场比赛"))
        }
        return options
    }

    var menuOptions: [LiveMatchMenuOption] {
        // 对局还没读到时，角色和球种都是默认值，不能给出操作。
        guard phase == .ready else { return [] }
        // 斯诺克 V2 的邀请裁判、赛制与认输都只在菜单里，约球结束滑块下也要保留。
        if isSnookerV2Layout { return snookerV2MenuOptions }
        // 其余球种的结束入口在底部栏，中八与美九的赛制在记分牌上改，菜单里只有邀请裁判和整场认输。
        if isBoardLayout {
            var options = showInviteRefereeAction ? [LiveMatchMenuOption(kind: .inviteReferee, title: "邀请裁判")] : []
            guard canConcedePoolMatch else { return options }
            if isReferee {
                options.append(LiveMatchMenuOption(kind: .concedeMatchPlayer1, title: "选手1认输整场比赛"))
                options.append(LiveMatchMenuOption(kind: .concedeMatchPlayer2, title: "选手2认输整场比赛"))
            } else {
                options.append(LiveMatchMenuOption(kind: .concedeMatch, title: "认输整场比赛"))
            }
            return options
        }
        return isChallengeMatchFinishSlider ? [] : [LiveMatchMenuOption(kind: .finishMatch, title: "结束对局")]
    }

    // MARK: - 入口

    /// 快照测试会先手动调用；页面 `.task` 重复触发时直接返回，避免二次加载。
    func start() async {
        guard !didStart else { return }
        didStart = true
        messageToken = channel.observeLive { [weak self] message in
            self?.handle(message)
        }
        await load(showLoading: true)
    }

    func retry() async {
        await load(showLoading: true)
    }

    private func load(showLoading: Bool) async {
        loadToken += 1
        let token = loadToken
        let identity = session.identity
        pageIdentity = identity
        if showLoading {
            phase = .loading
        }

        do {
            let (detail, isPublic) = try await fetchDetail()
            guard token == loadToken, session.identity == identity else { return }
            guard let match = detail.match else {
                throw APIError(message: "对局不存在或无权查看", kind: .business)
            }
            applyDetail(match, isPublic: isPublic)

            if isSpectator {
                if match.status == 2 {
                    navigateToResultOnce()
                    return
                }
                if match.status == 3 {
                    toast("该对局已取消")
                    leaveForHistory()
                    return
                }
            } else if shouldCheckCurrentMatch {
                let current = try? await api.current()
                guard token == loadToken, session.identity == identity else { return }
                let currentMatchId: Int64? = current?.success == true
                    ? (current?.match?.id ?? 0)
                    : nil
                if MatchNavigation.shouldLeavePlayingPage(
                    pageMatchId: matchId,
                    detailStatus: match.status,
                    currentMatchId: currentMatchId
                ) {
                    leaveForHistory()
                    return
                }
                if let currentMatch = current?.match, currentMatch.id == matchId {
                    applyCurrentMatch(currentMatch)
                }
            }

            phase = .ready
            await connectChannel()
        } catch {
            guard token == loadToken, session.identity == identity else { return }
            guard showLoading else { return }
            let message = (error as? APIError)?.message ?? "加载对局失败，请重试"
            phase = .failed(message)
        }
    }

    private var shouldCheckCurrentMatch: Bool {
        switch entry {
        case .spectator: false
        case .participant, .automatic: !isSpectator && session.identity != nil
        }
    }

    /// 本人 / 裁判先读详情，无权限时回退公开详情；访客直接读公开详情。
    /// 公开详情不带身份字段，返回 `true` 让调用方按观赛视角处理。
    private func fetchDetail() async throws -> (response: LiveMatchDetailResponse, isPublic: Bool) {
        switch entry {
        case .spectator:
            return (try await api.publicDetail(matchId: matchId), true)
        case .participant:
            return (try await api.detail(matchId: matchId), false)
        case .automatic:
            guard session.identity != nil else {
                return (try await api.publicDetail(matchId: matchId), true)
            }
            do {
                let detail = try await api.detail(matchId: matchId)
                if detail.success, detail.match != nil { return (detail, false) }
            } catch let error as APIError where error.kind == .business || error.kind == .unauthorized {
                // 登录用户看别人的公开对局：详情接口无权限时按观赛读取。
            }
            return (try await api.publicDetail(matchId: matchId), true)
        }
    }

    private func connectChannel() async {
        guard !isLeaving, phase == .ready else { return }
        do {
            try await channel.openLive(matchId: matchId, allowAnonymous: isSpectator)
            isConnected = channel.isConnected
        } catch {
            isConnected = false
        }
    }

    // MARK: - 快照应用

    private func applyDetail(_ snapshot: LiveMatchSnapshot, isPublic: Bool = false) {
        if let role = snapshot.viewerRole, !role.isEmpty {
            viewerRole = role
        } else if isPublic {
            viewerRole = "spectator"
        }
        isPlayer1 = viewerRole == "spectator"
            ? true
            : (snapshot.isPlayer1 ?? (viewerRole == "player2" ? false : true))
        if let value = snapshot.gameType, value > 0 {
            gameType = value
        }
        gameTypeName = snapshot.gameTypeName?.isEmpty == false
            ? (snapshot.gameTypeName ?? LiveMatchText.gameTitle(gameType))
            : LiveMatchText.gameTitle(gameType)
        if let mode = snapshot.matchMode, !mode.isEmpty {
            matchMode = mode
        }
        if let value = snapshot.challengeId {
            challengeId = value
        }
        if let value = snapshot.status {
            status = value
        }
        updateRevision(snapshot.serverRevision)
        // 完整详情以服务端最新状态为准，避免重新加载后残留已被撤销的最近操作。
        lastAction = snapshot.lastAction
        applyViewerCapabilities(snapshot)
        applyScores(snapshot)
        applyFrameScores(snapshot)
        if let value = snapshot.currentRound {
            currentRound = value
        }
        if let value = snapshot.totalRounds {
            totalRounds = value
        }
        if let value = snapshot.durationSeconds {
            durationSeconds = value
        }
        applyPlayerInfos(snapshot)
        applySnookerRoundState(snapshot)
        applyPoolMatchFormatState(snapshot)
    }

    /// 推送 / 写响应快照：修订号不前进的一律丢弃，避免旧响应覆盖新状态。
    private func applySnapshot(_ snapshot: LiveMatchSnapshot) {
        guard snapshot.isUsable(for: matchId) else { return }
        guard shouldApplyIncomingRevision(snapshot.serverRevision) else { return }
        updateRevision(snapshot.serverRevision)
        if let value = snapshot.challengeId {
            challengeId = value
        }
        applyViewerCapabilities(snapshot)
        if let mode = snapshot.matchMode, !mode.isEmpty {
            matchMode = mode
        }
        if let value = snapshot.status {
            status = value
        }
        applyScores(snapshot)
        applyFrameScores(snapshot)
        if let value = snapshot.currentRound, value > 0 {
            currentRound = value
        }
        if let value = snapshot.totalRounds {
            totalRounds = value
        }
        applySnookerRoundState(snapshot)
        applyPoolMatchFormatState(snapshot)
    }

    private func applyViewerCapabilities(_ snapshot: LiveMatchSnapshot) {
        if let role = snapshot.viewerRole, !role.isEmpty {
            viewerRole = role
        }
        if let value = snapshot.refereeBound {
            refereeBound = value
            if value { closeRefereeQRCode() }
        }
        if let value = snapshot.refereeUserId { refereeUserId = value }
        if let value = snapshot.refereeName { refereeName = value }
        if let value = snapshot.refereeAvatar { refereeAvatar = value }
        if let value = snapshot.canScore { canScore = value }
        if let value = snapshot.canUndo { canUndo = value }
        if let value = snapshot.canFinish { canFinish = value }
        if let value = snapshot.canRequestFinish { canRequestFinish = value }
        if let value = snapshot.canConfirmFinish { canConfirmFinish = value }
        if let value = snapshot.canDisputeFinish { canDisputeFinish = value }
        if let value = snapshot.canWithdrawFinish { canWithdrawFinish = value }
        if let value = snapshot.finishState {
            finishState = value.isEmpty ? "none" : value
            if finishState != "pending_confirmation" {
                didScheduleSettle = false
                settleTask?.cancel()
                settleTask = nil
            }
        }
        if let value = snapshot.finishRequestedBy {
            finishRequestedBy = value
        }
        if let value = snapshot.finishRequestRemainingSeconds {
            finishCountdownAnchor = FinishCountdown.makeAnchor(
                remainingSeconds: value,
                receivedAt: now()
            )
            nowValue = now()
            didScheduleSettle = false
            settleTask?.cancel()
            settleTask = nil
        }
        if snapshot.$lastAction.isPresent {
            lastAction = snapshot.lastAction
        }
        if let value = snapshot.canChangeMatchFormat {
            canChangeMatchFormat = value
            if !value { isFormatEditorShown = false }
        }
        if let value = snapshot.canChangeSnookerFormat {
            canChangeSnookerFormat = value
            if !value { isSnookerFormatEditorShown = false }
        }
    }

    private func applyScores(_ snapshot: LiveMatchSnapshot) {
        if let my = snapshot.myScore, let opponent = snapshot.opponentScore {
            myScore = my
            opponentScore = opponent
            return
        }
        if snapshot.player1Score != nil || snapshot.player2Score != nil {
            applyServerScores(snapshot.player1Score ?? 0, snapshot.player2Score ?? 0)
        }
    }

    private func applyFrameScores(_ snapshot: LiveMatchSnapshot) {
        if let my = snapshot.currentFrameMyScore {
            currentFrameMyScore = my
        } else if snapshot.currentFramePlayer1Score != nil || snapshot.currentFramePlayer2Score != nil {
            applyServerCurrentFrameScores(
                snapshot.currentFramePlayer1Score ?? 0,
                snapshot.currentFramePlayer2Score ?? 0
            )
        }
        if let opponent = snapshot.currentFrameOpponentScore {
            currentFrameOpponentScore = opponent
        }
        if let started = snapshot.currentFrameStarted {
            currentFrameStarted = started
        }
    }

    private func applyPlayerInfos(_ snapshot: LiveMatchSnapshot) {
        if viewerRole == "spectator" {
            myInfo = LiveMatchPlayerInfo(
                userId: snapshot.player1Id ?? 0,
                nickname: Self.firstNonEmpty(snapshot.player1Name, "选手1"),
                avatar: snapshot.player1Avatar ?? ""
            )
            opponentInfo = LiveMatchPlayerInfo(
                userId: snapshot.player2Id ?? 0,
                nickname: Self.firstNonEmpty(snapshot.player2Name, "选手2"),
                avatar: snapshot.player2Avatar ?? ""
            )
            return
        }

        if snapshot.isPlayer1 == true {
            myInfo.userId = snapshot.player1Id ?? myInfo.userId
        } else if snapshot.isPlayer1 == false {
            myInfo.userId = snapshot.player2Id ?? myInfo.userId
        }
        myInfo.nickname = Self.firstNonEmpty(snapshot.myName, Self.firstNonEmpty(myInfo.nickname, "我"))
        myInfo.avatar = snapshot.myAvatar ?? myInfo.avatar
        myInfo.vipLevel = snapshot.myVipLevel ?? myInfo.vipLevel
        myInfo.rankLevel = snapshot.myRankLevel ?? myInfo.rankLevel
        myInfo.winRate = Int((snapshot.myWinRate ?? Double(myInfo.winRate)).rounded())
        myInfo.maxScore = snapshot.myMaxScore ?? myInfo.maxScore

        opponentInfo.userId = snapshot.opponentId ?? opponentInfo.userId
        opponentInfo.nickname = Self.firstNonEmpty(snapshot.opponentName, Self.firstNonEmpty(opponentInfo.nickname, "对手"))
        opponentInfo.avatar = snapshot.opponentAvatar ?? opponentInfo.avatar
        opponentInfo.vipLevel = snapshot.opponentVipLevel ?? opponentInfo.vipLevel
        opponentInfo.rankLevel = snapshot.opponentRankLevel ?? opponentInfo.rankLevel
        opponentInfo.winRate = Int((snapshot.opponentWinRate ?? Double(opponentInfo.winRate)).rounded())
        opponentInfo.maxScore = snapshot.opponentMaxScore ?? opponentInfo.maxScore
    }

    private func applySnookerRoundState(_ snapshot: LiveMatchSnapshot) {
        // V1 的红球/清彩字段每次快照都要覆盖；它们与规则版本无关。
        snookerRedBallCount = snapshot.redBallCount ?? 0
        snookerClearanceStarted = snapshot.snookerClearanceStarted == true
        snookerClearedColors = snapshot.snookerClearedColors ?? []
        snookerExpectedClearanceScore = snapshot.snookerExpectedClearanceScore ?? 0
        snookerClearanceCompleted = snapshot.snookerClearanceCompleted == true

        guard let version = snapshot.snookerRulesVersion else { return }
        snookerRulesVersion = version
        let legacy = snapshot.bestOfFrames ?? 0
        let state = SnookerMatchFormat.normalize(SnookerMatchFormatInput(
            snookerFormat: snapshot.snookerFormat ?? (legacy > 0 ? SnookerMatchFormat.raceTo : SnookerMatchFormat.free),
            snookerTargetWins: snapshot.snookerTargetWins ?? (legacy > 0 ? legacy / 2 + 1 : 0)
        ))
        snookerFormat = state.format
        snookerTargetWins = state.targetWins
        if let value = snapshot.canChangeSnookerFormat {
            canChangeSnookerFormat = value
            if !value { isSnookerFormatEditorShown = false }
        }

        let previousV2 = snookerV2State
        snookerV2State = SnookerV2.normalizeState(SnookerV2SnapshotInput(
            snookerRulesVersion: snapshot.snookerRulesVersion,
            bestOfFrames: snapshot.bestOfFrames,
            startingActor: snapshot.startingActor,
            snookerPhase: snapshot.snookerPhase,
            snookerBallOn: snapshot.snookerBallOn,
            snookerStriker: snapshot.snookerStriker,
            snookerVisitNo: snapshot.snookerVisitNo,
            snookerCurrentBreak: snapshot.snookerCurrentBreak,
            snookerBreakBalls: snapshot.snookerBreakBalls,
            snookerRedsRemaining: snapshot.snookerRedsRemaining,
            snookerFreeBallAvailable: snapshot.snookerFreeBallAvailable,
            snookerCueBallInHand: snapshot.snookerCueBallInHand,
            snookerMissWarningActive: snapshot.snookerMissWarningActive,
            snookerRespottedBlackPending: snapshot.snookerRespottedBlackPending,
            snookerPendingConcessionActor: snapshot.snookerPendingConcessionActor,
            snookerPendingConcessionScope: snapshot.snookerPendingConcessionScope,
            snookerFrameEndReason: snapshot.snookerFrameEndReason,
            currentFrameStarted: snapshot.currentFrameStarted,
            status: snapshot.status
        ))
        if snookerRulesVersion == 2 {
            // 局面推进后，旧局面上展开的彩球和选手的犯规草稿不再适用。
            let advanced = previousV2.striker != snookerV2State.striker
                || previousV2.ballOn != snookerV2State.ballOn
                || previousV2.redsRemaining != snookerV2State.redsRemaining
            if advanced {
                closeSnookerDialColors()
                closeSnookerFoulFan()
            }
            let hideEditor = !canRecordSnookerStroke || !snookerV2State.currentFrameStarted
                || ["ended", "respotted_black_pending"].contains(snookerV2State.phase)
            if hideEditor || (advanced && !isReferee) {
                isSnookerFoulEditorShown = false
            }
            if !hideEditor && !isSnookerFoulEditorShown {
                // 裁判正在编辑时保留草稿，避免推送把刚选的罚分冲回默认值。
                let state = snookerFoulState
                let target = SnookerV2.ballOnValue(state)
                snookerFoulBallOnValue = target >= 2 ? target : 2
                snookerFoulPenalty = SnookerV2.minimumPenalty(state, ballOnValue: snookerFoulBallOnValue)
                snookerFoulRedsRemoved = 0
            }
        }
    }

    private func applyPoolMatchFormatState(_ snapshot: LiveMatchSnapshot) {
        guard PoolMatchFormat.isPoolMatchFormatGameType(snapshot.gameType ?? gameType) else {
            matchFormat = ""
            targetWins = 0
            canChangeMatchFormat = false
            isFormatEditorShown = false
            return
        }
        if snapshot.matchFormat != nil || snapshot.targetWins != nil {
            let state = PoolMatchFormat.normalize(PoolMatchFormatInput(
                matchFormat: snapshot.matchFormat,
                targetWins: snapshot.targetWins
            ))
            matchFormat = state.format
            targetWins = state.targetWins
        }
        if let value = snapshot.canChangeMatchFormat {
            canChangeMatchFormat = value
            if !value { isFormatEditorShown = false }
        }
    }

    private func applyCurrentMatch(_ match: CurrentMatchInfo) {
        updateRevision(match.serverRevision)
        currentRound = match.currentRound
        if PoolMatchFormat.isPoolMatchFormatGameType(match.gameType) {
            if let format = match.matchFormat, let target = match.targetWins {
                let state = PoolMatchFormat.normalize(PoolMatchFormatInput(
                    matchFormat: format,
                    targetWins: target
                ))
                matchFormat = state.format
                targetWins = state.targetWins
            }
            if let value = match.canChangeMatchFormat {
                canChangeMatchFormat = value
            }
        }
    }

    // MARK: - 修订号

    private func updateRevision(_ value: Int64?) {
        guard let value, value >= 0 else { return }
        serverRevision = max(serverRevision, value)
    }

    /// 与小程序一致：缺失 / 非正数放行，只有低于本地修订的快照才丢弃。
    private func shouldApplyIncomingRevision(_ value: Int64?) -> Bool {
        guard let value else { return true }
        if value <= 0 { return true }
        return value >= serverRevision
    }

    private func applyServerScores(_ player1Score: Int, _ player2Score: Int) {
        if isPlayer1 {
            myScore = player1Score
            opponentScore = player2Score
        } else {
            myScore = player2Score
            opponentScore = player1Score
        }
    }

    private func applyServerCurrentFrameScores(_ player1Score: Int, _ player2Score: Int) {
        if isPlayer1 {
            currentFrameMyScore = player1Score
            currentFrameOpponentScore = player2Score
        } else {
            currentFrameMyScore = player2Score
            currentFrameOpponentScore = player1Score
        }
    }

    // MARK: - 实时消息

    private func handle(_ message: RealtimeMessage) {
        switch message.type {
        case WSMessageType.sync:
            guard let snapshot = decodeSnapshot(message.payload) else { return }
            handleSync(snapshot)
        case WSMessageType.scoreUpdate:
            guard let snapshot = decodeSnapshot(message.payload) else { return }
            handleScoreUpdate(snapshot)
        case WSMessageType.roundEnd:
            guard let snapshot = decodeSnapshot(message.payload) else { return }
            handleRoundEnd(snapshot)
        case WSMessageType.roundStart:
            guard let snapshot = decodeSnapshot(message.payload) else { return }
            handleRoundStart(snapshot)
        case WSMessageType.matchEnd:
            guard let snapshot = decodeSnapshot(message.payload) else { return }
            handleMatchEnd(snapshot)
        case WSMessageType.matchRoleChanged:
            Task { await handleRoleChanged() }
        case WSMessageType.matchFinishRequest,
            WSMessageType.matchFinishConfirm,
            WSMessageType.matchFinishDispute,
            WSMessageType.matchFinishWithdraw,
            WSMessageType.matchFinishExpired,
            WSMessageType.matchFinishTimeout:
            guard let snapshot = decodeFinishSnapshot(message.payload) else { return }
            handleFinishStateUpdate(snapshot)
        default:
            break
        }
    }

    private func decodeSnapshot(_ payload: Data?) -> LiveMatchSnapshot? {
        guard let payload else { return nil }
        return try? Self.snapshotDecoder.decode(LiveMatchSnapshot.self, from: payload)
    }

    /// 结束状态消息把完整快照放在 `snapshot` 里，顶层只有修订号与结束状态；
    /// 只读顶层会丢掉确认/异议能力与倒计时。
    private func decodeFinishSnapshot(_ payload: Data?) -> LiveMatchSnapshot? {
        guard let payload else { return nil }
        struct Envelope: Decodable {
            let snapshot: LiveMatchSnapshot?
        }
        if let envelope = try? Self.snapshotDecoder.decode(Envelope.self, from: payload),
           let snapshot = envelope.snapshot {
            return snapshot
        }
        return try? Self.snapshotDecoder.decode(LiveMatchSnapshot.self, from: payload)
    }

    private static let snapshotDecoder: JSONDecoder = {
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        return decoder
    }()

    private func handleScoreUpdate(_ snapshot: LiveMatchSnapshot) {
        guard shouldApplyIncomingRevision(snapshot.serverRevision) else { return }
        applySnapshot(snapshot)
        if !snapshot.$lastAction.isPresent {
            lastAction = nil
        }
        // 推送顶层的 my_score / opponent_score 恒为选手1视角，按 player1/player2 还原当前视角。
        applyServerScores(
            snapshot.player1Score ?? snapshot.myScore ?? 0,
            snapshot.player2Score ?? snapshot.opponentScore ?? 0
        )
    }

    private func handleRoundEnd(_ snapshot: LiveMatchSnapshot) {
        guard shouldApplyIncomingRevision(snapshot.serverRevision) else { return }
        applySnapshot(snapshot)
        if !snapshot.$lastAction.isPresent {
            lastAction = nil
        }
        applyServerScores(
            snapshot.player1Score ?? snapshot.myScore ?? 0,
            snapshot.player2Score ?? snapshot.opponentScore ?? 0
        )

        if isSnookerV2 {
            guard currentFrameStarted else {
                toast("本局已判给\(snookerActorLabel(snapshot.winner ?? 0))")
                return
            }
            // 一局结束时新局已经开始，只会是认输；认输方自己有撤销倒计时，不再提示。
            let loser = snapshot.winner == 1 ? 2 : 1
            if loser != viewerFixedActor {
                toast("\(snookerActorLabel(loser))认输，第\(currentRound)局开始")
            }
            return
        }
        // 其余球种一局就是一次加分，记分牌的变化已是反馈。
        guard gameType == 1 else { return }
        let isMyWin = isPlayer1 ? snapshot.actor == "me" : snapshot.actor == "opponent"
        if isReferee {
            toast("本局已判给\(snapshot.winner == 1 ? "选手1" : "选手2")")
        } else {
            toast(isMyWin ? "你赢得本局" : "对手赢得本局")
        }
    }

    private func handleRoundStart(_ snapshot: LiveMatchSnapshot) {
        guard shouldApplyIncomingRevision(snapshot.serverRevision) else { return }
        updateRevision(snapshot.serverRevision)
        applyServerCurrentFrameScores(
            snapshot.currentFramePlayer1Score ?? 0,
            snapshot.currentFramePlayer2Score ?? 0
        )
        currentFrameStarted = snapshot.currentFrameStarted != false
        currentRound = snapshot.currentRound ?? currentRound
        applySnapshot(snapshot)
        toast("第\(currentRound)局开始")
    }

    private func handleSync(_ snapshot: LiveMatchSnapshot) {
        guard shouldApplyIncomingRevision(snapshot.serverRevision) else {
            isSyncing = false
            return
        }
        applySnapshot(snapshot)
        if snapshot.player1Score != nil || snapshot.player2Score != nil {
            applyServerScores(snapshot.player1Score ?? 0, snapshot.player2Score ?? 0)
        }
        applyServerCurrentFrameScores(
            snapshot.currentFramePlayer1Score ?? 0,
            snapshot.currentFramePlayer2Score ?? 0
        )
        currentFrameStarted = snapshot.currentFrameStarted != false
        if let round = snapshot.currentRound { currentRound = round }
        isSyncing = false
        if snapshot.status == 2 {
            invalidateRankAfterSettlement(snapshot)
            onMatchSettled()
            navigateToResultOnce()
        } else if snapshot.status == 3 {
            onMatchSettled()
            toast("该对局已取消")
            leaveForHistory()
        }
    }

    private func handleFinishStateUpdate(_ snapshot: LiveMatchSnapshot) {
        guard shouldApplyIncomingRevision(snapshot.serverRevision) else { return }
        applySnapshot(snapshot)
        invalidateRankAfterSettlement(snapshot)
        if snapshot.status == 2 {
            onMatchSettled()
            navigateToResultOnce()
            return
        }
        toast(finishState == "pending_confirmation" ? "对局等待结束确认" : "对局结束状态已更新")
    }

    private func handleMatchEnd(_ snapshot: LiveMatchSnapshot) {
        guard shouldApplyIncomingRevision(snapshot.serverRevision) else { return }
        if let mode = snapshot.matchMode, !mode.isEmpty {
            matchMode = mode
        }
        if let player1 = snapshot.player1Score, let player2 = snapshot.player2Score {
            applyServerScores(player1, player2)
        }
        invalidateRankAfterSettlement(snapshot)
        onMatchSettled()
        updateRevision(snapshot.serverRevision)
        navigateToResultOnce()
    }

    private func handleRoleChanged() async {
        let token = loadToken
        let identity = session.identity
        do {
            let detail = isSpectator
                ? try await api.publicDetail(matchId: matchId)
                : try await api.detail(matchId: matchId)
            guard token == loadToken, session.identity == identity, let match = detail.match else { return }
            applyDetail(match, isPublic: isSpectator)
            if isSpectator {
                if match.status == 2 {
                    navigateToResultOnce()
                    return
                }
                if match.status == 3 {
                    toast("该对局已取消")
                    leaveForHistory()
                    return
                }
            } else if MatchNavigation.shouldLeavePlayingPage(
                pageMatchId: matchId,
                detailStatus: match.status,
                currentMatchId: nil
            ) {
                leaveForHistory()
                return
            }
            if channel.isConnected {
                await channel.requestLiveSync()
            }
            if !isSpectator {
                toast(canScore ? "你已接管本场记分" : (viewerUi.readonlyHint.isEmpty ? "本场已切换裁判记分" : viewerUi.readonlyHint))
            } else if refereeBound {
                toast(viewerUi.readonlyHint.isEmpty ? "本场已切换裁判记分" : viewerUi.readonlyHint)
            }
        } catch {
            // 角色变化的刷新失败保留当前视图，等待下一次同步修正。
        }
    }

    func snookerActorLabel(_ actor: Int) -> String {
        guard actor == 1 || actor == 2 else { return "待确定" }
        if isReferee { return actor == 1 ? "选手1" : "选手2" }
        let myActor = isPlayer1 ? 1 : 2
        return actor == myActor ? "我方" : "对手"
    }

    // MARK: - 写操作

    private func actionPayload(_ fields: [String: MatchActionValue] = [:]) -> [String: MatchActionValue] {
        var payload = fields
        payload["match_id"] = .int(Int(matchId))
        return MatchAction.buildPayload(payload, baseRevision: Int(serverRevision))
    }

    /// 所有普通写操作共用一把锁：进行中重复点击直接忽略，避免同一动作发两次。
    @discardableResult
    private func send(
        _ path: String,
        payload: [String: MatchActionValue],
        successMessage: String?,
        failureMessage: String,
        businessFailureMessage: String? = nil,
        success: ((LiveMatchWriteResponse) -> Void)? = nil
    ) async -> LiveMatchWriteResponse? {
        guard !writeInFlight else { return nil }
        writeInFlight = true
        isSyncing = true
        let identity = session.identity
        defer {
            writeInFlight = false
            isSyncing = false
        }

        do {
            let response = try await api.perform(path, payload: payload)
            guard session.identity == identity else { return nil }
            if response.success == true {
                applyWriteResponse(response)
                invalidateRankAfterSettlement(response)
                if let successMessage {
                    toast(successMessage.isEmpty ? (response.message ?? "操作成功") : successMessage)
                }
                success?(response)
            } else {
                applyWriteResponse(response)
                toast(response.message ?? businessFailureMessage ?? failureMessage)
            }
            return response
        } catch {
            guard session.identity == identity else { return nil }
            // 后端在 revision 冲突等业务拒绝响应里附带最新 snapshot，APIClient 对 success=false 会抛 APIError，需解码回写避免死锁。
            if let apiError = error as? APIError,
               let failureResponse = apiError.decodeBody(LiveMatchWriteResponse.self) {
                applyWriteResponse(failureResponse)
                invalidateRankAfterSettlement(failureResponse)
                if failureResponse.snapshot?.status == 2 {
                    onMatchSettled()
                    navigateToResultOnce()
                }
            }
            toast(Self.writeFailureMessage(error, businessFallback: businessFailureMessage, networkFallback: failureMessage))
            return nil
        }
    }

    private func applyWriteResponse(_ response: LiveMatchWriteResponse) {
        if let snapshot = response.snapshot, snapshot.isUsable(for: matchId) {
            applySnapshot(snapshot)
            return
        }
        // 无有效权威快照的业务拒绝响应不得用缺省/零值字段覆盖本地权限与比分。
        if response.success == false && response.accepted != true {
            return
        }
        guard shouldApplyIncomingRevision(response.serverRevision) else { return }
        updateRevision(response.serverRevision)
        if let value = response.myScore { myScore = value }
        if let value = response.opponentScore { opponentScore = value }
        if let value = response.currentFrameStarted { currentFrameStarted = value }
        if let value = response.currentFrameMyScore { currentFrameMyScore = value }
        if let value = response.currentFrameOpponentScore { currentFrameOpponentScore = value }
        if let value = response.finishState {
            finishState = value.isEmpty ? "none" : value
        }
        if let value = response.finishRequestedBy { finishRequestedBy = value }
    }

    func addRoundWin(winType: String, score: Int = 1, winnerActor: Int = 2) async {
        guard ensure(canScore, "当前只有裁判可以记分") else { return }
        let winner = MatchScoringTarget.resolveMatchApiActor(
            viewerRole: viewerRole,
            isPlayer1: isPlayer1,
            uiActor: winnerActor
        )
        await send(
            "/api/match/round/end",
            payload: actionPayload([
                "winner": .int(winner),
                "win_type": .string(winType),
                "score": .int(score),
            ]),
            successMessage: nil,
            failureMessage: "操作失败"
        ) { [weak self] response in
            self?.leaveIfSettled(response)
        }
    }

    /// 点一下记一局；记下就会立即结算整场时先等滑动确认，再点同一局或别的胜法只换选择。
    func tapWin(_ option: ScoringActionOption, actor: Int) async {
        if isPoolLayout, PoolMatchFormat.willPoolWinSettleMatch(
            format: matchFormat,
            targetWins: targetWins,
            myScore: myScore,
            opponentScore: opponentScore,
            uiActor: actor,
            matchMode: matchMode,
            viewerRole: viewerRole
        ) {
            pendingLastFrame = LastFrameWin(option: option, actor: actor, revision: serverRevision)
            return
        }
        cancelLastFrame()
        await addRoundWin(winType: option.type, score: option.score, winnerActor: actor)
    }

    func cancelLastFrame() {
        pendingLastFrame = nil
    }

    func commitLastFrame() async {
        guard let win = lastFrameWin else { return }
        await addRoundWin(winType: win.option.type, score: win.option.score, winnerActor: win.actor)
    }

    /// 正在打的一局判给对方，对方直接获胜；弹窗里写明的比分变了就不再提交。
    private func offerPoolMatchConcession(actor: Int) {
        guard canConcedePoolMatch else { return }
        let score = PoolMatchFormat.concededScore(
            targetWins: targetWins,
            myScore: myScore,
            opponentScore: opponentScore,
            uiActor: actor
        )
        let loser = isReferee ? "选手\(actor)" : ""
        confirm = LiveMatchConfirm(
            kind: .concedePoolMatch(actor: actor, revision: serverRevision),
            title: "\(loser)认输整场比赛",
            message: "最终比分记为 \(score.left) : \(score.right)，本场比赛将立即结束，\(loser)按负场结算，不可撤销。",
            confirmTitle: "确认认输",
            cancelTitle: "取消"
        )
    }

    private func concedePoolMatch(actor: Int, revision: Int64) async {
        guard canConcedePoolMatch else { return }
        guard revision == serverRevision else {
            toast("比分已更新，请重试")
            return
        }
        await send(
            "/api/match/concede",
            payload: actionPayload(["actor": .int(MatchScoringTarget.resolveMatchApiActor(
                viewerRole: viewerRole,
                isPlayer1: isPlayer1,
                uiActor: actor
            ))]),
            successMessage: nil,
            failureMessage: "认输失败，请重试"
        ) { [weak self] response in
            self?.leaveIfSettled(response)
        }
    }

    private func leaveIfSettled(_ response: LiveMatchWriteResponse) {
        guard response.snapshot?.status == 2 else { return }
        onMatchSettled()
        navigateToResultOnce()
    }

    func foul(actor: Int) async {
        guard ensure(canScore, "当前只有裁判可以记分") else { return }
        let apiActor = MatchScoringTarget.resolveMatchApiActor(
            viewerRole: viewerRole,
            isPlayer1: isPlayer1,
            uiActor: actor
        )
        await send(
            "/api/match/foul",
            payload: actionPayload(["actor": .int(apiActor)]),
            successMessage: nil,
            failureMessage: "操作失败",
            businessFailureMessage: "比分已更新，请重试"
        )
    }

    // MARK: - 斯诺克 V1

    func selectSnookerScoringActor(_ actor: Int) {
        snookerScoringActor = actor == 1 ? 1 : 2
    }

    func selectSnookerFoulingActor(_ actor: Int) {
        snookerFoulingActor = actor == 1 ? 1 : 2
    }

    func addSnookerScore(_ score: Int) async {
        guard ensure(canScore, "当前只有裁判可以记分") else { return }
        guard currentFrameStarted else {
            toast("请先开始下一局")
            return
        }
        if score == 1 && isSnookerRedDisabled {
            toast("本局红球已打完，请改为彩球计分")
            return
        }
        if score > 1 && isSnookerScoreDisabled(score) {
            toast(snookerNextClearanceColorName.isEmpty
                ? "\(Self.snookerColorName(score))当前不可计分"
                : "请先记 \(snookerNextClearanceColorName)")
            return
        }
        let uiActor = isReferee ? snookerScoringActor : 2
        await send(
            "/api/match/score",
            payload: actionPayload([
                "actor": .int(MatchScoringTarget.resolveMatchApiActor(
                    viewerRole: viewerRole,
                    isPlayer1: isPlayer1,
                    uiActor: uiActor
                )),
                "score": .int(score),
            ]),
            successMessage: nil,
            failureMessage: "操作失败",
            businessFailureMessage: "比分已更新，请重试"
        )
    }

    func foulByScore(_ score: Int) async {
        guard ensure(canScore, "当前只有裁判可以记分") else { return }
        let uiActor = isReferee ? snookerFoulingActor : 1
        await send(
            "/api/match/foul",
            payload: actionPayload([
                "actor": .int(MatchScoringTarget.resolveMatchApiActor(
                    viewerRole: viewerRole,
                    isPlayer1: isPlayer1,
                    uiActor: uiActor
                )),
                "score": .int(score),
            ]),
            successMessage: nil,
            failureMessage: "操作失败",
            businessFailureMessage: "比分已更新，请重试"
        )
    }

    // MARK: - 斯诺克 V2

    /// 得分和犯规由记分牌上的数字反馈，只有不改变分数的操作才传 successMessage。
    @discardableResult
    private func submitSnookerV2Stroke(_ fields: [String: MatchActionValue], successMessage: String? = nil) async -> Bool {
        guard ensure(canScore, "当前只有裁判可以记分") else { return false }
        let actor = (fields["outcome"] == .string("foul") ? snookerFoulState : snookerShotState).striker
        guard canRecordSnookerStroke, fields["actor"] == .int(actor) else { return false }
        let response = await send(
            "/api/match/snooker/stroke",
            payload: actionPayload(fields),
            successMessage: successMessage,
            failureMessage: "操作失败",
            businessFailureMessage: "局面已更新，请重试"
        ) { [weak self] response in
            if response.snapshot?.status == 2 { self?.navigateToResultOnce() }
        }
        return response?.success == true
    }

    @discardableResult
    private func submitSnookerV2FrameAction(_ fields: [String: MatchActionValue], successMessage: String?) async -> Bool {
        guard ensure(canScore, "当前只有裁判可以处理局动作") else { return false }
        guard isSnookerV2 else { return false }
        let response = await send(
            "/api/match/snooker/frame-action",
            payload: actionPayload(fields),
            successMessage: successMessage,
            failureMessage: "操作失败",
            businessFailureMessage: "局面已更新，请重试"
        ) { [weak self] response in
            if response.snapshot?.status == 2 { self?.navigateToResultOnce() }
        }
        return response?.success == true
    }

    private func potFields(_ payload: SnookerV2PotPayload) -> [String: MatchActionValue] {
        [
            "actor": .int(payload.actor),
            "outcome": .string(payload.outcome),
            "ball_on_value": .int(payload.ballOnValue),
            "potted_reds": .int(payload.pottedReds),
            "ball_on_potted": .bool(payload.ballOnPotted),
            "free_ball_value": .int(payload.freeBallValue),
            "free_ball_potted": .bool(payload.freeBallPotted),
        ]
    }

    private func noScoreFields(_ payload: SnookerV2NoScorePayload) -> [String: MatchActionValue] {
        var fields: [String: MatchActionValue] = [
            "actor": .int(payload.actor),
            "outcome": .string(payload.outcome),
            "ball_on_value": .int(payload.ballOnValue),
        ]
        if let freeBallValue = payload.freeBallValue {
            fields["free_ball_value"] = .int(freeBallValue)
        }
        return fields
    }

    private func foulFields(_ payload: SnookerV2FoulPayload) -> [String: MatchActionValue] {
        [
            "actor": .int(payload.actor),
            "outcome": .string(payload.outcome),
            "ball_on_value": .int(payload.ballOnValue),
            "penalty": .int(payload.penalty),
            "reds_removed": .int(payload.redsRemoved),
            "foul_resolution": .string(payload.foulResolution),
            "free_ball_awarded": .bool(payload.freeBallAwarded),
            "foul_and_miss": .bool(payload.foulAndMiss),
            "miss_sequence_eligible": .bool(payload.missSequenceEligible),
            "cue_ball_in_hand": .bool(payload.cueBallInHand),
        ]
    }

    func potSnookerV2Ball(_ ball: SnookerBall) async {
        var state = snookerShotState
        let actor = state.striker
        guard actor != 0 else { return }
        // 目标球是红球时，要先记红球才能记彩球。
        guard ball.value == 1 || state.ballOn != "red" else { return }
        if ball.value == 1 {
            // 红球后又进红球：上一颗彩球没进，目标球已回到红球。
            state.ballOn = "red"
            await submitSnookerV2Stroke(
                potFields(SnookerV2.potPayload(state: state, actor: actor, pottedReds: 1))
            )
            return
        }
        await submitSnookerV2Stroke(
            potFields(SnookerV2.potPayload(
                state: state,
                actor: actor,
                ballOnValue: ball.value,
                ballOnPotted: true
            ))
        )
    }

    /// 拨盘中心按钮轻点：记目标球；彩边展开时收起彩边，或记彩球没进。
    func tapSnookerDialHub() async {
        let hub = snookerDialView.hub
        switch hub.action {
        case .pot:
            guard let ball = SnookerV2.balls.first(where: { $0.value == hub.value }) else { return }
            await potSnookerV2Ball(ball)
        case .close:
            closeSnookerDialColors()
        case .miss:
            await snookerV2NoScore()
        case .none:
            break
        }
    }

    /// 长按但不能展开彩边：还没记红球时只提示，不记分；其余情况等同轻点。
    func holdSnookerDialHub() async {
        if snookerDialView.needsRed {
            toast("先记一颗红球，再选彩球")
        } else {
            await tapSnookerDialHub()
        }
    }

    /// 选手记过红球后按住展开彩边；当前不能展开时返回 false。
    @discardableResult
    func openSnookerDialColors() -> Bool {
        guard snookerDialView.canOpenColors else { return false }
        isSnookerDialColorsOpen = true
        return true
    }

    /// 按住滑动：坐标为拨盘舞台坐标。
    func slideSnookerDial(x: Double, y: Double) {
        guard isSnookerDialColorsOpen else { return }
        let value = SnookerDial.pickBall(x: x, y: y)
        if value != snookerDialActiveBall { snookerDialActiveBall = value }
    }

    /// 松手：返回手指所在的彩球分值，0 表示取消。按住期间局面被推进时彩边已收起，不会误记。
    func releaseSnookerDial() -> Int {
        let value = isSnookerDialColorsOpen ? snookerDialActiveBall : 0
        closeSnookerDialColors()
        return value
    }

    func closeSnookerDialColors() {
        if isSnookerDialColorsOpen { isSnookerDialColorsOpen = false }
        if snookerDialActiveBall != 0 { snookerDialActiveBall = 0 }
    }

    /// 外圈彩边只在展开后可点。
    func tapSnookerDialBall(_ value: Int) async {
        guard snookerDialView.balls.contains(where: { $0.value == value && !$0.disabled }),
              let ball = SnookerV2.balls.first(where: { $0.value == value }) else { return }
        closeSnookerDialColors()
        await potSnookerV2Ball(ball)
    }

    func startSnookerV2FreeBall() {
        let state = snookerShotState
        guard canRecordSnookerStroke, state.freeBallAvailable else { return }
        if state.ballOn == "color_choice" {
            presentChoice(options: snookerColorOptions.map { "本杆以\($0.label)为目标球" }) { [weak self] index in
                guard let self, self.snookerColorOptions.indices.contains(index) else { return }
                self.continueFreeBall(ballOnValue: self.snookerColorOptions[index].value)
            }
            return
        }
        continueFreeBall(ballOnValue: SnookerV2.ballOnValue(state))
    }

    private func continueFreeBall(ballOnValue: Int) {
        let state = snookerShotState
        let freeOptions = SnookerV2.freeBallOptions(state, ballOnValue: ballOnValue)
        guard !freeOptions.isEmpty else { return }
        presentChoice(options: freeOptions.map { "指定\($0.label)为自由球" }) { [weak self] index in
            guard let self, freeOptions.indices.contains(index) else { return }
            let freeBallValue = freeOptions[index].value
            self.presentFreeBallResult(ballOnValue: ballOnValue, freeBallValue: freeBallValue)
        }
    }

    private func presentFreeBallResult(ballOnValue: Int, freeBallValue: Int) {
        presentChoice(options: [
            "仅自由球入袋",
            "仅真实目标球入袋",
            "自由球与真实目标球同时入袋",
            "均未入袋",
        ], recordsScore: true) { [weak self] index in
            guard let self else { return }
            if index == 3 {
                Task {
                    await self.submitSnookerV2Stroke(
                        self.noScoreFields(SnookerV2.noScorePayload(
                            state: self.snookerShotState,
                            actor: self.snookerShotState.striker,
                            ballOnValue: ballOnValue,
                            freeBallValue: freeBallValue
                        )),
                        successMessage: "自由球击球未进，上手已结束"
                    )
                }
                return
            }
            Task {
                // 目标球是红球时用红球数上报，其余目标球用 ballOnPotted。
                let redOn = self.snookerShotState.ballOn == "red"
                await self.submitSnookerV2Stroke(
                    self.potFields(SnookerV2.potPayload(
                        state: self.snookerShotState,
                        actor: self.snookerShotState.striker,
                        ballOnValue: ballOnValue,
                        pottedReds: redOn && index != 0 ? 1 : 0,
                        freeBallValue: freeBallValue,
                        freeBallPotted: index != 1,
                        ballOnPotted: !redOn && index != 0
                    ))
                )
            }
        }
    }

    /// 结束当前击球方的上手；彩球没进时不需要补报打的是哪颗。
    func snookerV2NoScore() async {
        guard canRecordSnookerMiss else { return }
        await submitSnookerV2Stroke(
            noScoreFields(SnookerV2.noScorePayload(state: snookerV2State, actor: snookerV2State.striker)),
            successMessage: isReferee ? "上手已结束" : "已记录没进"
        )
    }

    /// 按住犯规按钮展开罚分扇面。
    @discardableResult
    func openSnookerFoulFan() -> Bool {
        guard canRecordSnookerStroke, !isReferee, !isSyncing else { return false }
        isSnookerFoulFanOpen = true
        return true
    }

    /// 按住滑动：坐标以犯规按钮圆心为原点。
    func slideSnookerFoul(dx: Double, dy: Double) {
        guard isSnookerFoulFanOpen else { return }
        let value = SnookerDial.pickFoulPenalty(dx: dx, dy: dy, minimum: snookerPlayerFoulMinimum)
        if value != snookerFoulFanPenalty { snookerFoulFanPenalty = value }
    }

    /// 松手：返回选中的罚分，0 表示取消。按住期间局面被推进时扇面已收起，不会误记。
    func releaseSnookerFoul() -> Int {
        let value = isSnookerFoulFanOpen ? snookerFoulFanPenalty : 0
        closeSnookerFoulFan()
        return value
    }

    func closeSnookerFoulFan() {
        if isSnookerFoulFanOpen { isSnookerFoulFanOpen = false }
        if snookerFoulFanPenalty != 0 { snookerFoulFanPenalty = 0 }
    }

    func hintSnookerFoul() {
        toast("按住犯规，滑选罚分")
    }

    /// 选手记录自己的犯规，罚分加给对方。
    func recordSnookerFoul(penalty: Int) async {
        guard !isReferee, SnookerDial.foulPenalties.contains(penalty), penalty >= snookerPlayerFoulMinimum else { return }
        await submitSnookerV2Stroke(
            foulFields(SnookerV2.foulPayload(
                state: snookerFoulState,
                actor: snookerFoulState.striker,
                penalty: penalty,
                ballOnValue: 2
            ))
        )
    }

    func toggleSnookerFoulEditor() {
        guard canRecordSnookerStroke else { return }
        isSnookerFoulEditorShown.toggle()
    }

    func closeSnookerFoulEditor() {
        isSnookerFoulEditorShown = false
    }

    func setSnookerFoulPenalty(_ value: Int) {
        snookerFoulPenalty = value
    }

    func selectSnookerFoulBallOnValue(_ value: Int) {
        snookerFoulBallOnValue = value
        snookerFoulPenalty = max(snookerFoulPenalty, snookerFoulMinimumPenalty)
    }

    func adjustSnookerFoulReds(_ change: Int) {
        snookerFoulRedsRemoved = min(
            max(0, snookerV2State.redsRemaining),
            max(0, snookerFoulRedsRemoved + change)
        )
    }

    func selectSnookerFoulResolution(_ value: String) {
        snookerFoulResolution = value
    }

    func toggleSnookerFoulAndMiss() { snookerFoulAndMiss.toggle() }
    func toggleSnookerMissSequenceEligible() { snookerMissSequenceEligible.toggle() }
    func toggleSnookerFreeBallAwarded() { snookerFreeBallAwarded.toggle() }
    func toggleSnookerFoulCueBallInHand() { snookerFoulCueBallInHand.toggle() }

    func submitSnookerV2Foul() async {
        let minimum = snookerFoulMinimumPenalty
        guard snookerFoulPenalty >= minimum else {
            toast("当前目标球至少罚\(String(minimum))分")
            return
        }
        let submitted = await submitSnookerV2Stroke(
            foulFields(SnookerV2.foulPayload(
                state: snookerFoulState,
                actor: snookerFoulState.striker,
                penalty: snookerFoulPenalty,
                ballOnValue: snookerFoulBallOnValue,
                redsRemoved: snookerFoulRedsRemoved,
                resolution: snookerFoulResolution,
                freeBallAwarded: snookerFreeBallAwarded,
                foulAndMiss: snookerFoulAndMiss,
                missSequenceEligible: snookerMissSequenceEligible,
                cueBallInHand: snookerFoulCueBallInHand
            ))
        )
        guard submitted else { return }
        isSnookerFoulEditorShown = false
        snookerFoulAndMiss = false
        snookerMissSequenceEligible = false
        snookerFreeBallAwarded = false
        snookerFoulCueBallInHand = false
    }

    func startRespottedBlack(_ actor: Int) async {
        guard canStartRespottedBlack(actor) else { return }
        await submitSnookerV2FrameAction(
            ["actor": .int(actor), "action": .string("start_respotted_black")],
            successMessage: "\(snookerActorLabel(actor))先打重置黑球"
        )
    }

    func offerSnookerMatchConcession() {
        guard viewerFixedActor != 0 else { return }
        confirm = LiveMatchConfirm(
            kind: .offerSnookerConcession,
            title: "认输整场比赛",
            message: "对方接受后，本场比赛将立即结束，按负场结算，不可撤销。",
            confirmTitle: "确认提出",
            cancelTitle: "取消"
        )
    }

    /// 对方超分后直接认输本局，不需要对方同意；没分出整场胜负时紧接着开始下一局。
    func concedeSnookerFrame() async {
        guard canConcedeSnookerFrame else { return }
        let conceded = await submitSnookerV2FrameAction(
            [
                "actor": .int(viewerFixedActor),
                "action": .string("concede_frame"),
                "start_next_frame": .bool(true),
            ],
            successMessage: nil
        )
        if conceded && currentFrameStarted { startConcedeUndo() }
    }

    func undoConcession() async {
        guard showConcedeUndo, concedeUndo?.isPending == false else { return }
        concedeUndoTask?.cancel()
        concedeUndo?.isPending = true
        await submitUndo()
        // 仍停在原版本说明没有撤销成功，重新给出完整的撤销时间。
        if showConcedeUndo { startConcedeUndo() } else { clearConcedeUndo() }
    }

    private func startConcedeUndo() {
        clearConcedeUndo()
        concedeUndo = ConcedeUndo(revision: serverRevision, startedAt: now())
        concedeUndoTask = Task { [weak self, sleep] in
            try? await sleep(Self.concedeUndoSeconds)
            guard !Task.isCancelled else { return }
            self?.clearConcedeUndo()
        }
    }

    private func clearConcedeUndo() {
        concedeUndoTask?.cancel()
        concedeUndoTask = nil
        concedeUndo = nil
    }

    func respondToSnookerConcession(accept: Bool) async {
        let pendingActor = snookerV2State.pendingConcessionActor
        guard pendingActor == 1 || pendingActor == 2 else { return }
        let actor = pendingActor == 1 ? 2 : 1
        await submitSnookerV2FrameAction(
            [
                "actor": .int(actor),
                "action": .string(accept ? "accept_concession" : "reject_concession"),
            ],
            successMessage: accept ? "已接受认输" : "已拒绝认输"
        )
    }

    func awardSnookerFrame(winner: Int) {
        guard isReferee, winner == 1 || winner == 2 else { return }
        pendingAwardWinner = winner
        confirm = LiveMatchConfirm(
            kind: .awardSnookerFrame,
            title: "判给\(snookerActorLabel(winner))本局",
            message: "仅用于裁判依规则作出的判局决定，确认后会立即结束当前局。",
            confirmTitle: "确认判局",
            cancelTitle: "取消"
        )
    }

    func recordRefereeAcceptedConcession() {
        guard isReferee else { return }
        presentChoice(options: ["选手1认输", "选手2认输"]) { [weak self] actorIndex in
            guard let self, actorIndex == 0 || actorIndex == 1 else { return }
            self.presentChoice(options: ["认输本局", "认输整场比赛"]) { [weak self] scopeIndex in
                guard let self, scopeIndex == 0 || scopeIndex == 1 else { return }
                let concedingActor = actorIndex == 0 ? 1 : 2
                let scope = scopeIndex == 0 ? "frame" : "match"
                Task {
                    let offered = await self.submitSnookerV2FrameAction(
                        [
                            "actor": .int(concedingActor),
                            "action": .string("offer_concession"),
                            "scope": .string(scope),
                        ],
                        successMessage: "已记录认输提议"
                    )
                    guard offered else { return }
                    await self.submitSnookerV2FrameAction(
                        [
                            "actor": .int(concedingActor == 1 ? 2 : 1),
                            "action": .string("accept_concession"),
                        ],
                        successMessage: "已记录双方接受认输"
                    )
                }
            }
        }
    }

    // MARK: - 弹层选择

    private func presentChoice(
        title: String = "",
        options: [String],
        recordsScore: Bool = false,
        handler: @escaping (Int) -> Void
    ) {
        choiceHandler = handler
        choice = LiveMatchChoice(
            title: title,
            options: options.map { LiveMatchChoice.Option(title: $0) },
            recordsScore: recordsScore
        )
    }

    func selectChoice(_ index: Int) {
        let handler = choiceHandler
        choice = nil
        choiceHandler = nil
        guard index >= 0 else { return }
        handler?(index)
    }

    func cancelChoice() {
        choice = nil
        choiceHandler = nil
    }

    func undo() async {
        guard ensure(canUndo, "当前只有裁判可以撤销操作") else { return }
        cancelLastFrame()
        await submitUndo()
    }

    private func submitUndo() async {
        await send(
            "/api/match/undo",
            payload: actionPayload(),
            successMessage: nil,
            failureMessage: "撤销失败"
        ) { [weak self] response in
            guard let self else { return }
            Task { await self.channel.requestLiveSync() }
            self.toast(response.message?.isEmpty == false ? response.message! : "已撤销")
        }
    }

    func requestNextRound() {
        guard ensure(canScore, "当前只有裁判可以开始下一局") else { return }
        if isSnookerV2 {
            guard !currentFrameStarted else {
                toast("当前局尚未按规则结束")
                return
            }
            showNextRoundConfirm("确定开始新的一局吗？")
            return
        }

        let action = SnookerFrame.nextFrameAction(SnookerFrameSettleInput(
            currentFrameStarted: currentFrameStarted,
            myFrameScore: currentFrameMyScore,
            opponentFrameScore: currentFrameOpponentScore
        ))
        if action.action == "blocked" {
            toast(action.message ?? "无法开始下一局")
            return
        }
        if action.action == "settle_and_start_next_round" {
            let label = MatchScoringTarget.resolveScoringParticipantLabel(
                viewerRole: viewerRole,
                uiActor: action.winner ?? 2
            )
            showNextRoundConfirm("将按当前局比分 \(currentFrameMyScore) : \(currentFrameOpponentScore) 自动判定\(label)赢下本局，并开始下一局。")
            return
        }
        showNextRoundConfirm("确定开始新的一局吗？")
    }

    private func showNextRoundConfirm(_ message: String) {
        confirm = LiveMatchConfirm(
            kind: .nextRound,
            title: "开始下一局",
            message: message,
            confirmTitle: "确定",
            cancelTitle: "取消"
        )
    }

    private func executeNextRound() async {
        guard !writeInFlight else { return }
        if isSnookerV2 {
            await startNextRoundRequest()
            return
        }
        let action = SnookerFrame.nextFrameAction(SnookerFrameSettleInput(
            currentFrameStarted: currentFrameStarted,
            myFrameScore: currentFrameMyScore,
            opponentFrameScore: currentFrameOpponentScore
        ))
        if action.action == "blocked" {
            toast(action.message ?? "无法开始下一局")
            return
        }
        if action.action == "settle_and_start_next_round" {
            guard let winner = action.winner else { return }
            writeInFlight = true
            isSyncing = true
            defer {
                writeInFlight = false
                isSyncing = false
            }
            let identity = session.identity
            do {
                let response = try await api.endRound(actionPayload([
                    "winner": .int(MatchScoringTarget.resolveMatchApiActor(
                        viewerRole: viewerRole,
                        isPlayer1: isPlayer1,
                        uiActor: winner
                    )),
                    "win_type": .string("normal"),
                    "score": .int(1),
                ]))
                guard session.identity == identity else { return }
                applyWriteResponse(response)
                guard response.success == true else {
                    toast(response.message ?? "本局结算失败")
                    return
                }
            } catch {
                guard session.identity == identity else { return }
                toast(Self.failureMessage(error, fallback: "操作失败"))
                return
            }
        }
        await startNextRoundRequest()
    }

    private func startNextRoundRequest() async {
        await send(
            "/api/match/round/start",
            payload: actionPayload(),
            successMessage: nil,
            failureMessage: "操作失败"
        ) { [weak self] response in
            guard let self else { return }
            if let round = response.roundNo {
                self.toast("第\(round)局开始")
            }
        }
    }

    // MARK: - 赛制

    func toggleFormatEditor() {
        guard canChangeMatchFormat, !isFormatSaving else { return }
        cancelLastFrame()
        isFormatEditorShown.toggle()
        guard isFormatEditorShown else { return }
        draftMatchFormat = matchFormat == PoolMatchFormat.raceTo ? PoolMatchFormat.raceTo : PoolMatchFormat.free
        draftTargetWins = targetWins > 0 ? targetWins : 10
        formatError = ""
    }

    func selectFormatMode(_ format: String) {
        draftMatchFormat = format == PoolMatchFormat.raceTo ? PoolMatchFormat.raceTo : PoolMatchFormat.free
        formatError = ""
    }

    func setDraftTargetWins(_ value: Int) {
        draftTargetWins = min(max(value, 1), PoolMatchFormat.maxTargetWins)
    }

    func saveMatchFormat() async {
        guard canChangeMatchFormat, !isFormatSaving else { return }
        isFormatSaving = true
        formatError = ""
        let identity = session.identity
        let target = draftMatchFormat == PoolMatchFormat.raceTo ? draftTargetWins : 0
        defer { isFormatSaving = false }

        do {
            let response = try await api.updateMatchFormat(
                matchId: matchId,
                format: draftMatchFormat,
                targetWins: target,
                baseRevision: serverRevision
            )
            guard session.identity == identity else { return }
            if let snapshot = response.snapshot {
                applySnapshot(snapshot)
            } else if response.success != true {
                await load(showLoading: false)
            }
            guard response.success == true else {
                formatError = response.message ?? "赛制保存失败，请重试"
                return
            }
            isFormatEditorShown = false
        } catch {
            guard session.identity == identity else { return }
            formatError = Self.failureMessage(error, fallback: "赛制保存失败，请重试")
        }
    }

    // MARK: - 斯诺克赛制

    func toggleSnookerFormatEditor() {
        guard canChangeSnookerFormat, !isSnookerFormatSaving else { return }
        isSnookerFormatEditorShown.toggle()
        guard isSnookerFormatEditorShown else { return }
        draftSnookerFormat = snookerFormat == SnookerMatchFormat.raceTo
            ? SnookerMatchFormat.raceTo
            : SnookerMatchFormat.free
        draftSnookerTargetWins = snookerTargetWins > 0 ? snookerTargetWins : 3
        snookerFormatError = ""
    }

    func selectSnookerFormatMode(_ format: String) {
        draftSnookerFormat = format == SnookerMatchFormat.raceTo
            ? SnookerMatchFormat.raceTo
            : SnookerMatchFormat.free
        snookerFormatError = ""
    }

    func setDraftSnookerTargetWins(_ value: Int) {
        draftSnookerTargetWins = min(max(value, 1), SnookerMatchFormat.maxTargetWins)
    }

    func saveSnookerFormat() async {
        guard canChangeSnookerFormat, !isSnookerFormatSaving else { return }
        isSnookerFormatSaving = true
        snookerFormatError = ""
        let identity = session.identity
        let target = draftSnookerFormat == SnookerMatchFormat.raceTo ? draftSnookerTargetWins : 0
        defer { isSnookerFormatSaving = false }

        do {
            let response = try await api.updateSnookerFormat(
                matchId: matchId,
                format: draftSnookerFormat,
                targetWins: target,
                baseRevision: serverRevision
            )
            guard session.identity == identity else { return }
            if let snapshot = response.snapshot {
                applySnapshot(snapshot)
            } else if response.success != true {
                await load(showLoading: false)
            }
            guard response.success == true else {
                snookerFormatError = response.message ?? "赛制保存失败，请重试"
                return
            }
            isSnookerFormatEditorShown = false
            toast("赛制已更新")
        } catch {
            guard session.identity == identity else { return }
            snookerFormatError = Self.failureMessage(error, fallback: "赛制保存失败，请重试")
        }
    }

    // MARK: - 结束流程

    func requestFinish() {
        guard !writeInFlight, !finishActionBusy else { return }
        if isPoolFormatVisible, matchFormat == PoolMatchFormat.free,
           !PoolMatchFormat.canFinishFreePoolMatch(format: matchFormat, myScore: myScore, opponentScore: opponentScore) {
            return
        }
        guard ensure(canRequestFinish, "当前无法发起结束确认") else { return }
        confirm = LiveMatchConfirm(
            kind: .requestFinish,
            title: "发起结束确认",
            message: "比分将冻结，对手需在30秒内确认；期间你可撤销，无人处理则按当前比分自动结束，之后不能再提出异议。",
            confirmTitle: "发起结束",
            cancelTitle: "取消"
        )
    }

    func confirmFinish() async {
        guard ensure(canConfirmFinish, "当前没有可确认的结束请求") else { return }
        await submitFinish(.confirm)
    }

    func disputeFinish() async {
        guard ensure(canDisputeFinish, "当前没有可异议的结束请求") else { return }
        await submitFinish(.dispute)
    }

    func withdrawFinish() async {
        guard ensure(canWithdrawFinish, "当前没有可撤销的结束请求") else { return }
        await submitFinish(.withdraw)
    }

    private func submitFinish(_ submission: FinishSubmission) async {
        guard !finishActionBusy, !writeInFlight else { return }
        finishActionBusy = true
        isSyncing = true
        let identity = session.identity
        defer {
            finishActionBusy = false
            isSyncing = false
        }

        let request: (path: String, success: String, failure: String) = switch submission {
        case .request: ("/api/match/finish/request", "已发起结束，等待对方确认", "发起结束失败")
        case .confirm: ("/api/match/finish/confirm", "已确认结束并完成结算", "确认结束失败")
        case .dispute: ("/api/match/finish/dispute", "已提出异议，对局继续", "提出异议失败")
        case .withdraw: ("/api/match/finish/withdraw", "已撤销结束，对局继续", "撤销失败")
        }

        do {
            let response = try await api.perform(request.path, payload: actionPayload())
            guard session.identity == identity else { return }
            applyFinishActionResponse(response, successMessage: request.success)
        } catch {
            guard session.identity == identity else { return }
            if let apiError = error as? APIError,
               let failureResponse = apiError.decodeBody(LiveMatchWriteResponse.self) {
                applyFinishActionResponse(failureResponse, successMessage: request.success)
                return
            }
            toast(Self.failureMessage(error, fallback: request.failure))
        }
    }

    private func applyFinishActionResponse(_ response: LiveMatchWriteResponse, successMessage: String) {
        if response.success == true {
            applyWriteResponse(response)
            invalidateRankAfterSettlement(response)
            toast(successMessage)
            if response.snapshot?.status == 2 {
                navigateToResultOnce()
            }
            return
        }
        applyWriteResponse(response)
        toast(response.message ?? "操作失败")
        // 确认期已满被拒时，服务端已按冻结比分结束本场，直接进入赛果。
        if response.snapshot?.status == 2 {
            navigateToResultOnce()
        }
    }

    func finishMatch() {
        guard !writeInFlight, !finishActionBusy else { return }
        if isSnookerV2, snookerFormat == SnookerMatchFormat.free,
           !SnookerMatchFormat.canFinishFreeSnookerMatch(
               format: snookerFormat,
               myScore: myScore,
               opponentScore: opponentScore
           ) {
            return
        }
        if isPoolFormatVisible, matchFormat == PoolMatchFormat.free,
           !PoolMatchFormat.canFinishFreePoolMatch(format: matchFormat, myScore: myScore, opponentScore: opponentScore) {
            return
        }
        guard ensure(canFinish, "当前只有裁判可以结束对局") else { return }

        let action: SnookerFrameAction
        if gameType == 1 {
            action = SnookerFrame.finishMatchAction(SnookerFrameSettleInput(
                currentFrameStarted: currentFrameStarted,
                myFrameScore: currentFrameMyScore,
                opponentFrameScore: currentFrameOpponentScore
            ))
        } else {
            action = SnookerFrameAction(action: "finish_match", winner: nil, message: nil)
        }
        if action.action == "blocked" {
            toast(action.message ?? "无法结束对局")
            return
        }
        pendingFinishAction = action

        if isReferee {
            confirm = LiveMatchConfirm(
                kind: .finishMatch,
                title: "确认最终比分并完成结算",
                message: "双方最终比分：\(myScore) : \(opponentScore)\n\n完成后立即结算且无需选手确认",
                confirmTitle: "确认完成",
                cancelTitle: "继续记分"
            )
            return
        }

        let message = action.action == "settle_and_finish_match"
            ? "当前比分：\(myScore) : \(opponentScore)\n\n确认后将按当前局比分自动判定并立即结算，操作不可撤销。"
            : "当前比分：\(myScore) : \(opponentScore)\n\n确认后将立即结算并结束本场对局，操作不可撤销。"
        confirm = LiveMatchConfirm(
            kind: .finishMatch,
            title: "确认结束",
            message: message,
            confirmTitle: "确认结束",
            cancelTitle: "继续比赛"
        )
    }

    private func executeFinishMatch(_ action: SnookerFrameAction) async {
        guard !writeInFlight else { return }
        writeInFlight = true
        isSyncing = true
        let identity = session.identity
        defer {
            writeInFlight = false
            isSyncing = false
            pendingFinishAction = nil
        }

        if action.action == "settle_and_finish_match", let winner = action.winner {
            do {
                let response = try await api.endRound(actionPayload([
                    "winner": .int(MatchScoringTarget.resolveMatchApiActor(
                        viewerRole: viewerRole,
                        isPlayer1: isPlayer1,
                        uiActor: winner
                    )),
                    "win_type": .string("normal"),
                    "score": .int(1),
                ]))
                guard session.identity == identity else { return }
                applyWriteResponse(response)
                guard response.success == true else {
                    toast(response.message ?? "本局结算失败")
                    return
                }
            } catch {
                guard session.identity == identity else { return }
                toast(Self.failureMessage(error, fallback: "操作失败"))
                return
            }
        }

        do {
            let response = try await api.perform("/api/match/finish", payload: actionPayload())
            guard session.identity == identity else { return }
            if response.success != true {
                applyWriteResponse(response)
                if let message = response.message, message.contains("revision") {
                    toast("比分已变化，请重新核对后完成")
                } else {
                    toast(response.message ?? "操作失败")
                }
                return
            }
            applyWriteResponse(response)
            invalidateRankAfterSettlement(response)
            onMatchSettled()
            navigateToResultOnce()
        } catch {
            guard session.identity == identity else { return }
            toast(Self.failureMessage(error, fallback: "操作失败"))
        }
    }

    /// 约球底部滑块：确认弹层里的滑块只确认结束，底部滑块按排位/练习分流。
    func commitSlide() async {
        if showFinishConfirmDialog, finishConfirmView.showConfirm {
            await confirmFinish()
            return
        }
        if canRequestFinish {
            guard !writeInFlight, !finishActionBusy else { return }
            if isPoolFormatVisible, matchFormat == PoolMatchFormat.free,
               !PoolMatchFormat.canFinishFreePoolMatch(format: matchFormat, myScore: myScore, opponentScore: opponentScore) {
                return
            }
            guard ensure(canRequestFinish, "当前无法发起结束确认") else { return }
            await submitFinish(.request)
            return
        }

        if gameType == 1 {
            let action = SnookerFrame.finishMatchAction(SnookerFrameSettleInput(
                currentFrameStarted: currentFrameStarted,
                myFrameScore: currentFrameMyScore,
                opponentFrameScore: currentFrameOpponentScore
            ))
            if action.action == "blocked" {
                toast(action.message ?? "无法结束对局")
                return
            }
            await executeFinishMatch(action)
            return
        }
        await executeFinishMatch(SnookerFrameAction(action: "finish_match", winner: nil, message: nil))
    }

    // MARK: - 倒计时

    /// 视图每秒调用；归零后等待服务端结束消息，宽限期满仍无消息就回源读取。
    func tick() {
        nowValue = now()
        if isConnected != channel.isConnected { isConnected = channel.isConnected }
        guard finishState == "pending_confirmation" else {
            didScheduleSettle = false
            settleTask?.cancel()
            settleTask = nil
            return
        }
        guard finishSecondsLeft <= 0, !didScheduleSettle, !isLeaving else { return }
        didScheduleSettle = true
        let delay = Double(FinishCountdown.settleGraceMs) / 1000
        settleTask = Task { [weak self] in
            guard let self else { return }
            try? await self.sleep(delay)
            guard !Task.isCancelled else { return }
            self.settleTask = nil
            guard self.finishState == "pending_confirmation", !self.isLeaving else { return }
            await self.load(showLoading: false)
        }
    }

    // MARK: - 裁判二维码

    func openRefereeQRCode() async {
        guard showInviteRefereeAction else { return }
        isRefereeQRCodePresented = true
        await loadRefereeQRCode()
    }

    func refreshRefereeQRCode() async {
        guard isRefereeQRCodePresented else { return }
        await loadRefereeQRCode()
    }

    private func loadRefereeQRCode() async {
        qrToken += 1
        let token = qrToken
        isRefereeQRCodeLoading = true
        refereeQRCodeContent = ""
        refereeQRCodeImage = nil
        refereeQRCodeError = ""

        do {
            let response = try await api.refereeQRCode(matchId: matchId)
            guard token == qrToken else { return }
            if response.success, let content = response.qrcodeData, !content.isEmpty {
                refereeQRCodeContent = content
                refereeQRCodeImage = QRCodeImage.make(content: content, size: 240)
                isRefereeQRCodeLoading = false
                return
            }
            refereeQRCodeError = response.message?.isEmpty == false ? response.message! : "生成裁判码失败"
            toast(refereeQRCodeError)
        } catch {
            guard token == qrToken else { return }
            refereeQRCodeError = "生成裁判码失败，请点击刷新"
            toast("生成裁判码失败")
        }
        isRefereeQRCodeLoading = false
    }

    func closeRefereeQRCode() {
        qrToken += 1
        isRefereeQRCodePresented = false
        isRefereeQRCodeLoading = false
        refereeQRCodeContent = ""
        refereeQRCodeImage = nil
        refereeQRCodeError = ""
    }

    // MARK: - 返回 / 菜单

    func requestBack() {
        confirm = LiveMatchConfirm(
            kind: .back,
            title: "暂时离开对局",
            message: "离开页面不会结束对局或判负，可随时返回继续。",
            confirmTitle: "离开",
            cancelTitle: "继续对局"
        )
    }

    func cancelUnscoredMatch() {
        guard showCancelUnscoredButton else { return }
        confirm = LiveMatchConfirm(
            kind: .cancelUnscoredMatch,
            title: "确认取消对局",
            message: "当前尚未记分，取消后不会计入战绩或排位分。",
            confirmTitle: "确认取消",
            cancelTitle: "继续对局"
        )
    }

    private func executeCancelUnscoredMatch() async {
        guard showCancelUnscoredButton, !writeInFlight else { return }
        writeInFlight = true
        defer { writeInFlight = false }
        let identity = session.identity
        do {
            let response = try await api.cancelMatch(matchId: matchId)
            guard session.identity == identity else { return }
            guard response.success else {
                toast(response.message?.isEmpty == false ? response.message! : "取消对局失败")
                return
            }
            status = 3
            onMatchSettled()
            toast("对局已取消")
            leaveForHistory()
        } catch {
            guard session.identity == identity else { return }
            toast((error as? APIError)?.message ?? "取消对局失败")
        }
    }

    func selectMenu(_ option: LiveMatchMenuOption) {
        switch option.kind {
        case .finishMatch:
            finishMatch()
        case .concedeMatch:
            if isPoolLayout {
                offerPoolMatchConcession(actor: 1)
            } else {
                offerSnookerMatchConcession()
            }
        case .concedeMatchPlayer1:
            offerPoolMatchConcession(actor: 1)
        case .concedeMatchPlayer2:
            offerPoolMatchConcession(actor: 2)
        case .snookerFormat:
            toggleSnookerFormatEditor()
        case .awardFramePlayer1:
            awardSnookerFrame(winner: 1)
        case .awardFramePlayer2:
            awardSnookerFrame(winner: 2)
        case .recordConcession:
            recordRefereeAcceptedConcession()
        case .inviteReferee:
            Task { await openRefereeQRCode() }
        }
    }

    func acceptConfirm() {
        guard let confirm else { return }
        self.confirm = nil
        switch confirm.kind {
        case .finishMatch:
            guard let action = pendingFinishAction else { return }
            Task { await executeFinishMatch(action) }
        case .requestFinish:
            Task { await submitFinish(.request) }
        case .cancelUnscoredMatch:
            Task { await executeCancelUnscoredMatch() }
        case .nextRound:
            Task { await executeNextRound() }
        case let .concedePoolMatch(actor, revision):
            Task { await concedePoolMatch(actor: actor, revision: revision) }
        case .offerSnookerConcession:
            let actor = viewerFixedActor
            guard actor != 0 else { return }
            Task {
                await submitSnookerV2FrameAction(
                    [
                        "actor": .int(actor),
                        "action": .string("offer_concession"),
                        "scope": .string("match"),
                    ],
                    successMessage: "认输提议已发送"
                )
            }
        case .awardSnookerFrame:
            guard let winner = pendingAwardWinner else { return }
            pendingAwardWinner = nil
            Task {
                await submitSnookerV2FrameAction(
                    [
                        "actor": .int(winner),
                        "action": .string("award_frame"),
                        "winner": .int(winner),
                        "reason": .string("裁判判局"),
                    ],
                    successMessage: "已判给\(snookerActorLabel(winner))"
                )
            }
        case .back:
            shouldDismiss = true
        }
    }

    func cancelConfirm() {
        confirm = nil
        pendingFinishAction = nil
        pendingAwardWinner = nil
    }

    // MARK: - 页面可见性 / 身份

    func setVisible(_ visible: Bool) {
        guard isVisible != visible else { return }
        isVisible = visible
        channel.setLiveActive(visible)
        guard visible, !isLeaving, phase == .ready else { return }
        Task { await resume() }
    }

    private func resume() async {
        await load(showLoading: false)
        guard isVisible, !isLeaving, phase == .ready else { return }
        if channel.isConnected {
            await channel.requestLiveSync()
        } else {
            await connectChannel()
        }
    }

    /// 页面被关闭：停止通道与倒计时，迟到响应由身份 / 令牌校验丢弃。
    func stop() {
        isLeaving = true
        clearConcedeUndo()
        settleTask?.cancel()
        settleTask = nil
        channel.setLiveActive(false)
        channel.closeLive()
        if let messageToken {
            channel.stopObservingLive(messageToken)
            self.messageToken = nil
        }
    }

    func handleIdentityChange() {
        guard session.identity != pageIdentity else { return }
        loadToken += 1
        settleTask?.cancel()
        settleTask = nil
        channel.closeLive()
        if let messageToken {
            channel.stopObservingLive(messageToken)
            self.messageToken = nil
        }
        isLeaving = false
        pageIdentity = session.identity

        guard session.identity != nil else {
            phase = .failed("登录状态已变更，请返回重试")
            return
        }
        resetForReload()
        messageToken = channel.observeLive { [weak self] message in
            self?.handle(message)
        }
        Task { await load(showLoading: true) }
    }

    private func resetForReload() {
        clearConcedeUndo()
        phase = .loading
        myScore = 0
        opponentScore = 0
        currentFrameMyScore = 0
        currentFrameOpponentScore = 0
        currentFrameStarted = true
        currentRound = 1
        serverRevision = 0
        viewerRole = "player1"
        canScore = false
        canUndo = false
        canFinish = false
        canRequestFinish = false
        canConfirmFinish = false
        canDisputeFinish = false
        canWithdrawFinish = false
        finishState = "none"
        finishRequestedBy = 0
        finishCountdownAnchor = nil
        confirm = nil
        pendingFinishAction = nil
        destination = nil
        challengeId = 0
        lastAction = nil
        matchFormat = ""
        targetWins = 0
        canChangeMatchFormat = false
        isFormatEditorShown = false
        formatError = ""
        cancelLastFrame()
        snookerRulesVersion = 0
        snookerFormat = SnookerMatchFormat.free
        snookerTargetWins = 0
        canChangeSnookerFormat = false
        isSnookerFormatEditorShown = false
        draftSnookerFormat = SnookerMatchFormat.free
        draftSnookerTargetWins = 3
        snookerFormatError = ""
        snookerRedBallCount = 0
        snookerClearanceStarted = false
        snookerClearedColors = []
        snookerExpectedClearanceScore = 0
        snookerClearanceCompleted = false
        snookerScoringActor = 1
        snookerFoulingActor = 1
        snookerV2State = SnookerV2State()
        closeSnookerDialColors()
        closeSnookerFoulFan()
        isSnookerFoulEditorShown = false
        snookerFoulPenalty = 4
        snookerFoulBallOnValue = 2
        snookerFoulRedsRemoved = 0
        snookerFoulResolution = "incoming_plays"
        snookerFoulAndMiss = false
        snookerMissSequenceEligible = false
        snookerFreeBallAwarded = false
        snookerFoulCueBallInHand = false
        choice = nil
        choiceHandler = nil
        pendingAwardWinner = nil
        closeRefereeQRCode()
    }

    // MARK: - 结算 / 跳转

    private func invalidateRankAfterSettlement(_ snapshot: LiveMatchSnapshot) {
        if let mode = snapshot.matchMode, !mode.isEmpty {
            matchMode = mode
        }
        if LiveMatchSettlement.shouldInvalidateRank(
            isParticipant: viewerRole == "player1" || viewerRole == "player2",
            matchMode: matchMode,
            status: snapshot.status ?? status,
            result: snapshot.result,
            player1Score: snapshot.player1Score,
            player2Score: snapshot.player2Score,
            myScore: snapshot.myScore ?? myScore,
            opponentScore: snapshot.opponentScore ?? opponentScore
        ) {
            onRankInvalidated()
        }
    }

    private func invalidateRankAfterSettlement(_ response: LiveMatchWriteResponse) {
        if let snapshot = response.snapshot {
            invalidateRankAfterSettlement(snapshot)
            return
        }
        if LiveMatchSettlement.shouldInvalidateRank(
            isParticipant: viewerRole == "player1" || viewerRole == "player2",
            matchMode: matchMode,
            status: status,
            result: response.result,
            player1Score: response.player1Score,
            player2Score: response.player2Score,
            myScore: response.myScore ?? myScore,
            opponentScore: response.opponentScore ?? opponentScore
        ) {
            onRankInvalidated()
        }
    }

    private func navigateToResultOnce() {
        guard !isLeaving else { return }
        guard MatchNavigation.consumeResultNavigationGuard(&hasNavigatedToResult) else { return }
        destination = isSpectator ? .publicDetail(matchId) : .result(matchId)
    }

    private func leaveForHistory() {
        guard !isLeaving else { return }
        isLeaving = true
        channel.closeLive()
        if isSpectator {
            shouldDismiss = true
        } else {
            destination = .matchHistory
        }
    }

    func consumeDestination() {
        destination = nil
    }

    func consumeToast() {
        toastMessage = nil
    }

    func consumeDismiss() {
        shouldDismiss = false
    }

    // MARK: - 工具

    private func ensure(_ allowed: Bool, _ message: String) -> Bool {
        guard allowed else {
            toast(message.isEmpty ? (viewerUi.readonlyHint.isEmpty ? "当前由裁判负责记分" : viewerUi.readonlyHint) : message)
            return false
        }
        return true
    }

    private func toast(_ message: String) {
        toastMessage = message
    }

    private static func firstNonEmpty(_ value: String?, _ fallback: String) -> String {
        guard let value, !value.isEmpty else { return fallback }
        return value
    }

    static func snookerColorName(_ score: Int) -> String {
        switch score {
        case 2: "黄球"
        case 3: "绿球"
        case 4: "咖啡球"
        case 5: "蓝球"
        case 6: "粉球"
        case 7: "黑球"
        default: ""
        }
    }

    /// 业务失败（HTTP 200 + success:false）沿用服务端文案；网络/服务异常用页面兜底。
    private static func failureMessage(_ error: Error, fallback: String) -> String {
        guard let apiError = error as? APIError, apiError.kind == .business, !apiError.message.isEmpty else {
            return fallback
        }
        return apiError.message
    }

    /// 请求层把 `success:false` 转成 APIError 时，服务端没给文案会填通用兜底；
    /// 这种情况下页面用自己的业务提示，避免把冲突误报成网络错误。
    private static func writeFailureMessage(
        _ error: Error,
        businessFallback: String?,
        networkFallback: String
    ) -> String {
        guard let apiError = error as? APIError, apiError.kind == .business else {
            return failureMessage(error, fallback: networkFallback)
        }
        if apiError.message == APIClient.genericBusinessMessage, let businessFallback {
            return businessFallback
        }
        return failureMessage(error, fallback: networkFallback)
    }
}
