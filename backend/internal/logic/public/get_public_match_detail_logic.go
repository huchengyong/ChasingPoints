package public

import (
	"context"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/pkg/matchtext"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetPublicMatchDetailLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取公开对局详情
func NewGetPublicMatchDetailLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetPublicMatchDetailLogic {
	return &GetPublicMatchDetailLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetPublicMatchDetailLogic) GetPublicMatchDetail(req *types.GetPublicMatchDetailReq) (resp *types.GetPublicMatchDetailResp, err error) {
	// 查询对局
	match, err := l.svcCtx.MatchModel.FindById(req.MatchId)
	if err != nil || match == nil {
		l.Logger.Errorf("对局不存在: %v", err)
		return &types.GetPublicMatchDetailResp{Success: false}, nil
	}
	// 交锋记录里的历史详情也走这个接口：私密对局只对本场双方和裁判放行，口径与登录详情一致。
	if model.NormalizeMatchVisibility(match.Visibility, match.MatchMode) != model.MatchVisibilityPublic && !l.viewerIsParticipant(match) {
		return &types.GetPublicMatchDetailResp{Success: false}, nil
	}
	var completedCore *logicx.CompletedMatchCoreSummary
	if match.Status == 2 {
		completedCore, _ = logicx.BuildCompletedMatchCoreSummary(l.ctx, l.svcCtx, match)
	}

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
	var player2Id int64
	if match.OpponentId != nil {
		player2Id = *match.OpponentId
		if completedCore != nil && completedCore.Player2 != nil {
			player2Name = completedCore.Player2.Nickname
			player2Avatar = completedCore.Player2.Avatar
		} else if player2, _ := l.svcCtx.UserModel.FindById(*match.OpponentId); player2 != nil {
			player2Name = player2.Nickname
			player2Avatar = player2.Avatar
		}
	}

	// 裁判信息
	refereeBound := match.RefereeUserId != nil && *match.RefereeUserId > 0
	refereeUserId := int64(0)
	refereeName := ""
	refereeAvatar := ""
	refereeJoinedAt := ""
	if refereeBound {
		refereeUserId = *match.RefereeUserId
		if completedCore != nil && completedCore.Referee != nil {
			refereeName = completedCore.Referee.Nickname
			refereeAvatar = completedCore.Referee.Avatar
		} else if referee, _ := l.svcCtx.UserModel.FindById(*match.RefereeUserId); referee != nil {
			refereeName = referee.Nickname
			refereeAvatar = referee.Avatar
		}
		if match.RefereeJoinedAt != nil {
			refereeJoinedAt = logicx.FormatInstantPtr(match.RefereeJoinedAt)
		}
	}
	completedByUserId, completionSource := resolvePublicCompletionAttribution(match)

	refereeDurationSeconds := int64(0)
	if refereeBound && match.RefereeJoinedAt != nil {
		if match.EndTime != nil {
			refereeDurationSeconds = int64(match.EndTime.Sub(*match.RefereeJoinedAt).Seconds())
		} else {
			refereeDurationSeconds = int64(time.Since(*match.RefereeJoinedAt).Seconds())
		}
		if refereeDurationSeconds < 0 {
			refereeDurationSeconds = 0
		}
	}

	// 计算对局持续时间（秒），口径与参与者详情一致
	durationSeconds := logicx.MatchDurationSeconds(match, time.Now())

	var rounds []types.RoundRecord
	var matchRounds []model.MatchRound
	if completedCore != nil {
		matchRounds = completedCore.Rounds
	} else {
		matchRounds, _ = l.svcCtx.MatchModel.ListCompletedRounds(match.Id)
	}
	rounds = logicx.BuildRoundRecords(matchRounds)

	// 九球追分的得分构成：已完成对局复用核心摘要里的动作；进行中对局先计数再按对局 id 读取有效动作。
	// 读取失败时只降级得分构成，不影响整个详情。
	var scoreBreakdown *types.ChasingScoreBreakdown
	if match.GameType == 2 {
		var breakdown *logicx.ChasingScoreBreakdown
		if completedCore != nil {
			if len(completedCore.Actions) > logicx.MaxReplayActions {
				breakdown = logicx.UnavailableChasingScoreBreakdown(match)
			} else {
				breakdown = logicx.BuildChasingScoreBreakdown(match, matchRounds, completedCore.Actions)
			}
		} else {
			actionCount, countErr := l.svcCtx.MatchModel.CountActionsWithTx(nil, match.Id)
			if countErr != nil {
				l.Logger.Errorf("统计对局动作数失败: matchId=%d err=%v", match.Id, countErr)
				breakdown = logicx.UnavailableChasingScoreBreakdown(match)
			} else if actionCount > logicx.MaxReplayActions {
				breakdown = logicx.UnavailableChasingScoreBreakdown(match)
			} else if actions, listErr := l.svcCtx.MatchModel.ListActiveActions(match.Id); listErr != nil {
				l.Logger.Errorf("读取对局动作失败: matchId=%d err=%v", match.Id, listErr)
				breakdown = logicx.UnavailableChasingScoreBreakdown(match)
			} else {
				breakdown = logicx.BuildChasingScoreBreakdown(match, matchRounds, actions)
			}
		}
		scoreBreakdown = logicx.ChasingScoreBreakdownPayload(breakdown, true)
	}

	// 获取当前局数和总局数
	var roundCount int64
	if completedCore != nil {
		roundCount = int64(len(completedCore.Rounds))
	} else {
		roundCount, _ = l.svcCtx.MatchModel.GetRoundCount(match.Id)
	}
	currentRound := int(roundCount) + 1 // 当前进行的是下一局
	totalRounds := int(roundCount)      // 已完成的局数
	if match.Status != 1 {
		// 已结束的对局没有进行中的局，与参与者详情保持一致。
		currentRound = totalRounds
	}
	snookerState := model.SnookerRoundState{ClearedColors: make([]int, 0, 6)}
	if match.GameType == 1 {
		roundNo := int(roundCount) + 1
		if !match.CurrentFrameStarted && roundCount > 0 {
			roundNo = int(roundCount)
		}
		var actions []model.MatchAction
		if completedCore != nil {
			actions = completedCore.Actions
		} else {
			actions, _ = l.svcCtx.MatchModel.ListActiveActions(match.Id)
		}
		if match.SnookerRulesVersion == model.SnookerRulesVersionWPBSA {
			starter := model.SnookerStartingActor(match.StartingActor, roundNo)
			if state, replayErr := model.ReplaySnookerRoundV2(actions, roundNo, starter); replayErr == nil {
				snookerState = state
			}
		} else {
			snookerState = model.BuildSnookerRoundState(actions, roundNo)
		}
	}

	l.Logger.Infof("公开接口获取对局 %d 详情 (观战模式)", match.Id)
	snookerFormat, snookerTargetWins, _ := model.NormalizeSnookerFormat(match.SnookerFormat, match.SnookerTargetWins, match.BestOfFrames)
	matchFormat, targetWins := "", 0
	if model.IsPoolMatchFormatGameType(match.GameType) {
		matchFormat, targetWins, _ = model.NormalizePoolMatchFormat(match.GameType, match.MatchFormat, match.TargetWins)
	}

	return &types.GetPublicMatchDetailResp{
		Success: true,
		Match: &types.PublicMatchDetailData{
			Id:                            match.Id,
			GameType:                      match.GameType,
			MatchMode:                     model.NormalizeMatchMode(match.MatchMode),
			Visibility:                    model.NormalizeMatchVisibility(match.Visibility, match.MatchMode),
			FinishState:                   model.NormalizeFinishState(match.FinishState),
			Status:                        match.Status,
			ServerRevision:                match.SyncRevision,
			Player1Id:                     match.UserId,
			Player1Name:                   player1Name,
			Player1Avatar:                 player1Avatar,
			Player2Id:                     player2Id,
			Player2Name:                   player2Name,
			Player2Avatar:                 player2Avatar,
			RefereeBound:                  refereeBound,
			RefereeUserId:                 refereeUserId,
			RefereeName:                   refereeName,
			RefereeAvatar:                 refereeAvatar,
			RefereeJoinedAt:               refereeJoinedAt,
			RefereeDurationSeconds:        refereeDurationSeconds,
			CompletedByUserId:             completedByUserId,
			CompletionSource:              completionSource,
			ViewerRole:                    "spectator",
			Player1Score:                  match.MyScore,
			Player2Score:                  match.OpponentScore,
			CurrentFramePlayer1Score:      match.CurrentFrameMyScore,
			CurrentFramePlayer2Score:      match.CurrentFrameOpponentScore,
			CurrentFrameStarted:           match.CurrentFrameStarted,
			SnookerRulesVersion:           match.SnookerRulesVersion,
			BestOfFrames:                  match.BestOfFrames,
			SnookerFormat:                 snookerFormat,
			SnookerTargetWins:             snookerTargetWins,
			CanChangeSnookerFormat:        false,
			MatchFormat:                   matchFormat,
			TargetWins:                    targetWins,
			CanChangeMatchFormat:          false,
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
			SnookerFrameEndReason:         snookerState.FrameEndReason,
			CurrentRound:                  currentRound,
			TotalRounds:                   totalRounds,
			DurationSeconds:               durationSeconds,
			Rounds:                        rounds,
			ScoreBreakdown:                scoreBreakdown,
			CreatedAt:                     logicx.FormatInstant(match.CreatedAt),
		},
	}, nil
}

// viewerIsParticipant 判断当前登录用户是不是本场双方或裁判；游客一律不是。
func (l *GetPublicMatchDetailLogic) viewerIsParticipant(match *model.Match) bool {
	viewerID, _ := utils.GetOptionalUserIDFromCtx(l.ctx)
	if viewerID <= 0 {
		return false
	}
	return match.UserId == viewerID ||
		(match.OpponentId != nil && *match.OpponentId == viewerID) ||
		(match.RefereeUserId != nil && *match.RefereeUserId == viewerID)
}

func resolvePublicCompletionAttribution(match *model.Match) (int64, string) {
	if match == nil || match.Status != 2 {
		return 0, model.CompletionSourceUnknown
	}
	completedByUserId := int64(0)
	if match.CompletedByUserId != nil {
		completedByUserId = *match.CompletedByUserId
	}
	if match.CompletionSource == "" {
		return completedByUserId, model.CompletionSourceUnknown
	}
	return completedByUserId, match.CompletionSource
}
