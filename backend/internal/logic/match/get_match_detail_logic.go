package match

import (
	"context"
	"encoding/json"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/pkg/matchtext"
	"chasing_points/internal/ranking"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetMatchDetailLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取对局详情
func NewGetMatchDetailLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetMatchDetailLogic {
	return &GetMatchDetailLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetMatchDetailLogic) GetMatchDetail(req *types.GetMatchDetailReq) (resp *types.GetMatchDetailResp, err error) {
	// 获取用户ID
	userId, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		l.Logger.Errorf("获取用户ID失败: %v", err)
		return &types.GetMatchDetailResp{Success: false}, nil
	}

	// 查询对局
	match, err := l.svcCtx.MatchModel.FindById(req.MatchId)
	if err != nil || match == nil {
		l.Logger.Errorf("对局不存在: %v", err)
		return &types.GetMatchDetailResp{Success: false}, nil
	}

	// 验证用户权限（对局双方和裁判都可以查看）
	capabilities, err := resolveLiveMatchViewerCapabilities(l.svcCtx, nil, match, userId)
	if err != nil {
		l.Logger.Errorf("加载对局权限失败: matchId=%d, userId=%d, err=%v", match.Id, userId, err)
		return &types.GetMatchDetailResp{Success: false}, nil
	}
	if capabilities.ViewerRole == matchViewerRoleUnknown {
		l.Logger.Errorf("用户不是对局参与者: matchUserId=%d, matchOpponentId=%v, refereeUserId=%v, currentUserId=%d",
			match.UserId, match.OpponentId, match.RefereeUserId, userId)
		return &types.GetMatchDetailResp{Success: false}, nil
	}
	isPlayer1 := capabilities.ViewerRole != matchViewerRolePlayer2
	var completedCore *logicx.CompletedMatchCoreSummary
	if match.Status == 2 {
		completedCore, _ = logicx.BuildCompletedMatchCoreSummary(l.ctx, l.svcCtx, match)
	}

	// 根据视角获取分数和玩家信息
	var myScore, opponentScore int
	var currentFrameMyScore, currentFrameOpponentScore int
	var myName, opponentName, myAvatar, opponentAvatar string

	player1Name := "玩家1"
	player1Avatar := ""
	if completedCore != nil && completedCore.Player1 != nil {
		player1Name = completedCore.Player1.Nickname
		player1Avatar = completedCore.Player1.Avatar
	} else if player1, _ := l.svcCtx.UserModel.FindById(match.UserId); player1 != nil {
		player1Name = player1.Nickname
		player1Avatar = player1.Avatar
	}

	player2Name := match.OpponentName
	player2Avatar := ""
	if completedCore != nil && completedCore.Player2 != nil {
		player2Name = completedCore.Player2.Nickname
		player2Avatar = completedCore.Player2.Avatar
	} else if match.OpponentId != nil {
		if player2, _ := l.svcCtx.UserModel.FindById(*match.OpponentId); player2 != nil {
			player2Name = player2.Nickname
			player2Avatar = player2.Avatar
		}
	}
	refereeName := ""
	refereeAvatar := ""
	refereeJoinedAt := ""
	if completedCore != nil && completedCore.Referee != nil {
		refereeName = completedCore.Referee.Nickname
		refereeAvatar = completedCore.Referee.Avatar
	} else if capabilities.RefereeBound && capabilities.RefereeUserId > 0 {
		if referee, err := l.svcCtx.UserModel.FindById(capabilities.RefereeUserId); err == nil && referee != nil {
			refereeName = referee.Nickname
			refereeAvatar = referee.Avatar
		}
	}

	if match.RefereeJoinedAt != nil {
		refereeJoinedAt = logicx.FormatInstantPtr(match.RefereeJoinedAt)
	}

	refereeDurationSeconds := int64(0)
	if match.RefereeJoinedAt != nil {
		if match.EndTime != nil {
			refereeDurationSeconds = int64(match.EndTime.Sub(*match.RefereeJoinedAt).Seconds())
		} else {
			refereeDurationSeconds = int64(time.Since(*match.RefereeJoinedAt).Seconds())
		}
		if refereeDurationSeconds < 0 {
			refereeDurationSeconds = 0
		}
	}

	completedByUserId := resolveCompletedByUserId(match)

	if capabilities.ViewerRole == matchViewerRoleReferee || isPlayer1 {
		// 当前用户是创建者，使用原始视角
		myScore = match.MyScore
		opponentScore = match.OpponentScore
		currentFrameMyScore = match.CurrentFrameMyScore
		currentFrameOpponentScore = match.CurrentFrameOpponentScore
		myName = player1Name
		myAvatar = player1Avatar
		opponentName = player2Name
		opponentAvatar = player2Avatar
	} else {
		// 当前用户是对手，交换视角
		myScore = match.OpponentScore
		opponentScore = match.MyScore
		currentFrameMyScore = match.CurrentFrameOpponentScore
		currentFrameOpponentScore = match.CurrentFrameMyScore
		myName = player2Name
		myAvatar = player2Avatar
		opponentName = player1Name
		opponentAvatar = player1Avatar
	}
	resultFromPlayer1View := isPlayer1
	if completedCore != nil {
		viewer := completedCore.ViewerPerspective(userId)
		myScore, opponentScore = viewer.MyScore, viewer.OpponentScore
		myName, myAvatar = viewer.MyName, viewer.MyAvatar
		opponentName, opponentAvatar = viewer.OpponentName, viewer.OpponentAvatar
		resultFromPlayer1View = viewer.IsPlayer1
	}
	viewerResult := logicx.ViewerMatchResult(match, resultFromPlayer1View)
	player2Id := int64(0)
	if match.OpponentId != nil {
		player2Id = *match.OpponentId
	}
	opponentId := int64(0)
	if capabilities.ViewerRole == matchViewerRolePlayer1 {
		opponentId = player2Id
	} else if capabilities.ViewerRole == matchViewerRolePlayer2 {
		opponentId = match.UserId
	}

	player1Achievements := types.MatchAchievement{}
	player2Achievements := types.MatchAchievement{}
	if completedCore != nil {
		player1Achievements, player2Achievements = completedCore.Player1Achievements, completedCore.Player2Achievements
	} else if achList, err := l.svcCtx.MatchModel.GetAchievements(match.Id); err == nil {
		player1Achievements, player2Achievements = logicx.BuildMatchAchievementsByActor(achList)
	}
	achievements, opponentAchievements := player1Achievements, player2Achievements
	if !isPlayer1 {
		achievements, opponentAchievements = player2Achievements, player1Achievements
	}

	player1Profile, _ := logicx.LoadCurrentCompetitiveProfile(l.svcCtx, match.UserId, match.GameType)
	player2Profile := logicx.CurrentCompetitiveProfile{}
	if match.OpponentId != nil {
		player2Profile, _ = logicx.LoadCurrentCompetitiveProfile(l.svcCtx, *match.OpponentId, match.GameType)
	}
	player1WinRate, player1MaxScore := player1Profile.WinRate, player1Profile.MaxScore
	player2WinRate, player2MaxScore := player2Profile.WinRate, player2Profile.MaxScore

	// 会员档位与段位和胜率一样属于当前最新指标，按请求实时读取，不进入已完成对局的长期核心缓存。
	// 会员标识只是装饰信息：读取失败时按非会员展示，不影响对局详情。
	identities, identityErr := logicx.LoadMemberIdentities(l.svcCtx, []int64{match.UserId, player2Id}, match.GameType, time.Now())
	if identityErr != nil {
		l.Logger.Errorf("读取对局双方会员身份失败，按非会员展示: matchId=%d err=%v", match.Id, identityErr)
	}

	// 根据视角设置我方和对手的统计数据
	var myWinRate, opponentWinRate float64
	var myMaxScore, opponentMaxScore int
	var myIdentity, opponentIdentity logicx.MemberIdentity
	if isPlayer1 {
		myWinRate = player1WinRate
		myMaxScore = player1MaxScore
		opponentWinRate = player2WinRate
		opponentMaxScore = player2MaxScore
		myIdentity, opponentIdentity = identities[match.UserId], identities[player2Id]
	} else {
		myWinRate = player2WinRate
		myMaxScore = player2MaxScore
		opponentWinRate = player1WinRate
		opponentMaxScore = player1MaxScore
		myIdentity, opponentIdentity = identities[player2Id], identities[match.UserId]
	}

	myRankChange := 0
	opponentRankChange := 0
	myRankDetails := []types.RankDetail{}
	rankRulesVersion := 0

	primaryRankUserId := match.UserId
	secondaryRankUserId := player2Id
	if !resultFromPlayer1View {
		primaryRankUserId = player2Id
		secondaryRankUserId = match.UserId
	}

	if match.Status == 2 {
		if completedCore != nil {
			rankRulesVersion = logicx.RankRulesVersionOfLogs(completedCore.RankChanges)
			for index := range completedCore.RankChanges {
				rankLog := &completedCore.RankChanges[index]
				if primaryRankUserId > 0 && rankLog.UserId == primaryRankUserId {
					myRankChange = rankLog.FinalChange
					myRankDetails = rankLogToDetails(rankLog)
				} else if secondaryRankUserId > 0 && rankLog.UserId == secondaryRankUserId {
					opponentRankChange = rankLog.FinalChange
				}
			}
		} else {
			if primaryRankUserId > 0 {
				myRankLog, logErr := l.svcCtx.RankingModel.FindMatchRankChangeByUserAndGameType(match.Id, primaryRankUserId, match.GameType)
				if logErr != nil {
					l.Logger.Errorf("获取我的段位明细失败: matchId=%d userId=%d err=%v", match.Id, primaryRankUserId, logErr)
				} else if myRankLog != nil {
					myRankChange = myRankLog.FinalChange
					myRankDetails = rankLogToDetails(myRankLog)
				}
			}

			allLogs, logsErr := l.svcCtx.RankingModel.ListRankChangesByMatchAndGameType(match.Id, match.GameType)
			if logsErr != nil {
				l.Logger.Errorf("获取对局段位明细失败: matchId=%d err=%v", match.Id, logsErr)
			} else {
				rankRulesVersion = logicx.RankRulesVersionOfLogs(allLogs)
				if secondaryRankUserId > 0 {
					for index := range allLogs {
						if allLogs[index].UserId == secondaryRankUserId {
							opponentRankChange = allLogs[index].FinalChange
							break
						}
					}
				}
			}
		}
		// 排位平局等未写入 rank_change_log 的已完成排位赛，仍按完成时间推导生效规则版本，避免客户端回退旧版 V1 文案。
		if rankRulesVersion == 0 && model.NormalizeMatchMode(match.MatchMode) == model.MatchModeRanked &&
			ranking.RulesFor(l.svcCtx.Config).V2ActiveAt(resolveRankChangeEffectiveAt(match)) {
			rankRulesVersion = ranking.RulesVersionV2
		}
	}

	var roundCount int64
	if completedCore != nil {
		roundCount = int64(len(completedCore.Rounds))
	} else {
		roundCount, _ = l.svcCtx.MatchModel.GetRoundCount(match.Id)
	}
	currentRound := int(roundCount) + 1
	redBallCount := 0
	snookerClearanceStarted := false
	snookerClearedColors := make([]int, 0, 6)
	snookerExpectedClearanceScore := 0
	snookerClearanceCompleted := false
	var completedRounds []model.MatchRound
	var actions []model.MatchAction
	if completedCore != nil {
		completedRounds = completedCore.Rounds
		actions = completedCore.Actions
	} else {
		completedRounds, _ = l.svcCtx.MatchModel.ListCompletedRounds(match.Id)
		actions, _ = l.svcCtx.MatchModel.ListActiveActions(match.Id)
	}
	actionsForSummary := actions
	// 局记录与公开详情保持同样的固定选手1/选手2视角；九球追分没有局，仍用得分构成。
	totalRounds := int(roundCount)
	detailCurrentRound := totalRounds + 1
	if match.Status != 1 {
		// 已结束的对局没有进行中的局。
		detailCurrentRound = totalRounds
	}
	var rounds []types.RoundRecord
	if match.GameType != 2 {
		rounds = logicx.BuildRoundRecords(completedRounds)
	} else {
		totalRounds, detailCurrentRound = 0, 0
	}
	var lastAction *types.MatchLastAction
	if completedCore != nil && len(actions) > 0 {
		lastAction = buildMatchLastActionFromAction(userId, match, &actions[len(actions)-1])
	} else {
		lastAction = buildMatchLastAction(l.svcCtx, userId, match)
	}
	// 九球追分的得分构成复用已加载的局记录与动作，不新增查询；动作超长时降级为只给总分。
	var scoreBreakdown *types.ChasingScoreBreakdown
	if match.GameType == 2 {
		var breakdown *logicx.ChasingScoreBreakdown
		if len(actions) > logicx.MaxReplayActions {
			breakdown = logicx.UnavailableChasingScoreBreakdown(match)
		} else {
			breakdown = logicx.BuildChasingScoreBreakdown(match, completedRounds, actions)
		}
		scoreBreakdown = logicx.ChasingScoreBreakdownPayload(breakdown, true)
	}
	snookerState := model.SnookerRoundState{ClearedColors: make([]int, 0, 6)}
	if match.GameType == 1 {
		stateRound := currentRound
		if !match.CurrentFrameStarted && roundCount > 0 {
			stateRound = int(roundCount)
		}
		var state model.SnookerRoundState
		var stateErr error
		if completedCore != nil {
			state, stateErr = buildSnookerStateForMatchFromActions(match, actions, stateRound)
		} else {
			state, stateErr = loadSnookerStateForMatch(l.svcCtx, match, stateRound)
		}
		if stateErr == nil {
			snookerState = state
		}
		redBallCount = snookerState.RedBallCount
		snookerClearanceStarted = snookerState.ClearanceStarted
		snookerClearedColors = snookerState.ClearedColors
		snookerExpectedClearanceScore = snookerState.ExpectedClearanceScore
		snookerClearanceCompleted = snookerState.ClearanceCompleted
		if !match.CurrentFrameStarted {
			actionsForSummary = filterSnookerActionsToCompletedRounds(actions, completedRounds)
			if match.SnookerRulesVersion != model.SnookerRulesVersionWPBSA {
				redBallCount = 0
				snookerClearanceStarted = false
				snookerClearedColors = make([]int, 0, 6)
				snookerExpectedClearanceScore = 0
				snookerClearanceCompleted = false
			}
		}
	}

	myActor := 1
	if !isPlayer1 {
		myActor = 2
	}
	endedAt := ""
	if match.Status == 2 && match.EndTime != nil {
		endedAt = logicx.FormatInstantPtr(match.EndTime)
	}
	summaryHighlights, summaryStats := buildMatchSummary(
		match.GameType,
		myActor,
		myScore,
		opponentScore,
		myWinRate,
		opponentWinRate,
		myMaxScore,
		opponentMaxScore,
		redBallCount,
		logicx.FormatInstant(match.CreatedAt),
		endedAt,
		completedRounds,
		actionsForSummary,
		achievements,
	)

	// 中八/美九的整场认输沿用斯诺克的结束原因字段，各端结算页按同一取值说明胜负。
	frameEndReason := snookerState.FrameEndReason
	if poolMatchConceded(match, completedRounds) {
		frameEndReason = model.SnookerFrameEndMatchConcession
	}

	l.Logger.Infof("用户 %d 获取对局 %d 详情, isPlayer1=%v", userId, match.Id, isPlayer1)
	snookerFormat, snookerTargetWins := normalizedSnookerFormat(match)
	matchFormat, targetWins := normalizedPoolMatchFormat(match)
	finishRequestExpiresAt, finishRequestRemainingSeconds := match.FinishRequestCountdown(time.Now())

	vitalityChange, vitalityReason, chaseInfo := loadViewerMatchVitalityAndChase(l.svcCtx, match, userId, capabilities.ViewerRole, rankRulesVersion, time.Now())

	return &types.GetMatchDetailResp{
		Success: true,
		Match: types.MatchDetailData{
			Id:                            match.Id,
			ChallengeId:                   challengeIdOf(match),
			Player1Id:                     match.UserId,
			Player2Id:                     player2Id,
			OpponentId:                    opponentId,
			GameType:                      match.GameType,
			MatchMode:                     model.NormalizeMatchMode(match.MatchMode),
			Visibility:                    model.NormalizeMatchVisibility(match.Visibility, match.MatchMode),
			FinishState:                   model.NormalizeFinishState(match.FinishState),
			FinishRequestedBy:             resolveFinishRequestedBy(match),
			FinishRequestExpiresAt:        finishRequestExpiresAt,
			FinishRequestRemainingSeconds: finishRequestRemainingSeconds,
			Status:                        match.Status,
			ServerRevision:                match.SyncRevision,
			IsPlayer1:                     isPlayer1,
			ViewerRole:                    capabilities.ViewerRole,
			RefereeBound:                  capabilities.RefereeBound,
			RefereeUserId:                 capabilities.RefereeUserId,
			RefereeName:                   refereeName,
			RefereeAvatar:                 refereeAvatar,
			RefereeJoinedAt:               refereeJoinedAt,
			RefereeDurationSeconds:        refereeDurationSeconds,
			DurationSeconds:               logicx.MatchDurationSeconds(match, time.Now()),
			CompletedByUserId:             completedByUserId,
			CompletionSource:              resolveCompletionSource(match),
			CanScore:                      capabilities.CanScore,
			CanUndo:                       capabilities.CanUndo,
			CanFinish:                     capabilities.CanFinish,
			CanRequestFinish:              capabilities.CanRequestFinish,
			CanConfirmFinish:              capabilities.CanConfirmFinish,
			CanDisputeFinish:              capabilities.CanDisputeFinish,
			CanWithdrawFinish:             capabilities.CanWithdrawFinish,
			LastAction:                    lastAction,
			MyScore:                       myScore,
			OpponentScore:                 opponentScore,
			Result:                        viewerResult,
			MyName:                        myName,
			OpponentName:                  opponentName,
			MyAvatar:                      myAvatar,
			OpponentAvatar:                opponentAvatar,
			MyVipLevel:                    myIdentity.VipLevel,
			OpponentVipLevel:              opponentIdentity.VipLevel,
			MyRankLevel:                   myIdentity.RankLevel,
			OpponentRankLevel:             opponentIdentity.RankLevel,
			MyWinRate:                     myWinRate,
			OpponentWinRate:               opponentWinRate,
			MyMaxScore:                    myMaxScore,
			OpponentMaxScore:              opponentMaxScore,
			MyRankChange:                  myRankChange,
			OpponentRankChange:            opponentRankChange,
			MyRankDetails:                 myRankDetails,
			RankRulesVersion:              rankRulesVersion,
			CurrentFrameStarted:           match.CurrentFrameStarted,
			CurrentFrameMyScore:           currentFrameMyScore,
			CurrentFrameOpponentScore:     currentFrameOpponentScore,
			RedBallCount:                  redBallCount,
			SnookerClearanceStarted:       snookerClearanceStarted,
			SnookerClearedColors:          snookerClearedColors,
			SnookerExpectedClearanceScore: snookerExpectedClearanceScore,
			SnookerClearanceCompleted:     snookerClearanceCompleted,
			SnookerRulesVersion:           match.SnookerRulesVersion,
			BestOfFrames:                  match.BestOfFrames,
			SnookerFormat:                 snookerFormat,
			SnookerTargetWins:             snookerTargetWins,
			CanChangeSnookerFormat:        canChangeSnookerFormat(l.svcCtx, userId, match),
			MatchFormat:                   matchFormat,
			TargetWins:                    targetWins,
			CanChangeMatchFormat:          canChangeMatchFormat(l.svcCtx, userId, match),
			StartingActor:                 match.StartingActor,
			SnookerPhase:                  snookerState.Phase,
			SnookerBallOn:                 snookerState.BallOn,
			SnookerStriker:                snookerState.Striker,
			SnookerVisitNo:                snookerState.VisitNo,
			SnookerCurrentBreak:           snookerState.CurrentBreak,
			SnookerBreakBalls:             matchtext.SnookerBreakBalls(snookerState),
			SnookerRedsRemaining:          snookerState.RedsRemaining,
			SnookerFreeBallAvailable:      snookerState.FreeBallAvailable,
			SnookerCueBallInHand:          snookerState.CueBallInHand,
			SnookerMissWarningActive:      snookerState.MissWarningActive,
			SnookerRespottedBlackPending:  snookerState.Phase == model.SnookerPhaseRespottedBlackPending,
			SnookerPendingConcessionActor: snookerState.PendingConcessionActor,
			SnookerPendingConcessionScope: snookerState.PendingConcessionScope,
			SnookerFrameEndReason:         frameEndReason,
			SummaryHighlights:             summaryHighlights,
			SummaryStats:                  summaryStats,
			ScoreBreakdown:                scoreBreakdown,
			TotalRounds:                   totalRounds,
			CurrentRound:                  detailCurrentRound,
			Rounds:                        rounds,
			Achievements:                  achievements,
			OpponentAchievements:          opponentAchievements,
			VitalityChange:                vitalityChange,
			VitalityReason:                vitalityReason,
			ChasePoints:                   chaseInfo,
			CreatedAt:                     logicx.FormatInstant(match.CreatedAt),
		},
	}, nil
}

func loadViewerMatchVitalityAndChase(
	svcCtx *svc.ServiceContext,
	match *model.Match,
	viewerID int64,
	viewerRole string,
	rankRulesVersion int,
	now time.Time,
) (int, string, *types.MatchChasePointsInfo) {
	if svcCtx == nil || match == nil || match.Status != 2 || svcCtx.ChasePointModel == nil {
		return 0, "", nil
	}
	if viewerRole != matchViewerRolePlayer1 && viewerRole != matchViewerRolePlayer2 {
		return 0, "", nil
	}
	if model.NormalizeMatchMode(match.MatchMode) != model.MatchModeRanked {
		return 0, "", nil
	}
	grant, err := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(viewerID, match.Id)
	if err != nil {
		return 0, "", nil
	}
	if grant == nil {
		if rankRulesVersion == ranking.RulesVersionLegacy && (match.Result == nil || *match.Result != 3) {
			return 0, "", &types.MatchChasePointsInfo{
				Status:     model.GrantStatusNone,
				ReasonCode: model.GrantReasonLegacyRules,
			}
		}
		return 0, "", nil
	}
	info := &types.MatchChasePointsInfo{
		Points:           grant.Points,
		Status:           logicx.ComputeLiveGrantStatus(grant, now),
		ReasonCode:       grant.ReasonCode,
		ChaseLineBefore:  grant.ChaseLineBefore,
		ChaseLineAfter:   grant.ChaseLineAfter,
		UploadDeadlineAt: logicx.FormatInstantPtr(grant.UploadDeadlineAt),
		VoucherId:        grant.VoucherId,
		RejectReason:     grant.RejectReason,
		ReviewedAt:       logicx.FormatInstantPtr(grant.ReviewedAt),
	}
	if grant.VoucherId > 0 {
		if voucher, vErr := svcCtx.ChasePointModel.FindVoucherByID(grant.VoucherId); vErr == nil && voucher != nil {
			info.VenueName = voucher.VenueName
			info.OrderNo = voucher.OrderNo
			var imgs []string
			_ = json.Unmarshal([]byte(voucher.ImageURLsJSON), &imgs)
			info.ImageUrls = imgs
			if info.RejectReason == "" {
				info.RejectReason = voucher.RejectReason
			}
		}
	}
	return grant.VitalityChange, grant.VitalityReason, info
}
