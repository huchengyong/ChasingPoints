package match

import (
	"context"

	"chasing_points/internal/model"
	"chasing_points/internal/pkg/ws"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
	"gorm.io/gorm"
)

type MatchFoulLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 犯规
func NewMatchFoulLogic(ctx context.Context, svcCtx *svc.ServiceContext) *MatchFoulLogic {
	return &MatchFoulLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *MatchFoulLogic) MatchFoul(req *types.MatchFoulReq) (resp *types.MatchScoreResp, err error) {
	// 获取用户ID
	userId, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		l.Logger.Errorf("获取用户ID失败: %v", err)
		return &types.MatchScoreResp{Success: false}, nil
	}

	// 查询对局
	match, err := l.svcCtx.MatchModel.FindById(req.MatchId)
	if err != nil {
		l.Logger.Errorf("查询对局失败: matchId=%d, err=%v", req.MatchId, err)
		return &types.MatchScoreResp{Success: false}, nil
	}
	if match == nil {
		l.Logger.Errorf("对局不存在: matchId=%d", req.MatchId)
		return &types.MatchScoreResp{Success: false}, nil
	}

	// 验证用户权限和状态
	if match.Status != 1 {
		l.Logger.Errorf("对局状态不是进行中: matchId=%d, status=%d", match.Id, match.Status)
		return &types.MatchScoreResp{Success: false}, nil
	}
	capabilities, authorityErr := validateMatchWriteAuthority(match, userId)
	if authorityErr != nil {
		if authorityErr == errMatchViewerNotParticipant {
			l.Logger.Errorf("用户不是对局参与者: matchUserId=%d, matchOpponentId=%v, refereeUserId=%v, currentUserId=%d",
				match.UserId, match.OpponentId, match.RefereeUserId, userId)
			return &types.MatchScoreResp{Success: false}, nil
		}
		view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
		if stateErr != nil {
			l.Logger.Errorf("加载权限拒绝快照失败: matchId=%d, userId=%d, err=%v", match.Id, userId, stateErr)
			return &types.MatchScoreResp{Success: false, Accepted: false, Message: authorityErr.Error()}, nil
		}
		scoreView := buildMatchWriteScoreView(userId, match)
		return &types.MatchScoreResp{
			Success:                       false,
			Accepted:                      false,
			Message:                       authorityErr.Error(),
			ServerRevision:                view.Snapshot.ServerRevision,
			Snapshot:                      view.Snapshot,
			RedBallCount:                  view.SnookerState.RedBallCount,
			SnookerClearanceStarted:       view.SnookerState.ClearanceStarted,
			SnookerClearedColors:          view.SnookerState.ClearedColors,
			SnookerExpectedClearanceScore: view.SnookerState.ExpectedClearanceScore,
			SnookerClearanceCompleted:     view.SnookerState.ClearanceCompleted,
			CurrentFrameStarted:           match.CurrentFrameStarted,
			CurrentFrameMyScore:           scoreView.CurrentFrameMyScore,
			CurrentFrameOpponentScore:     scoreView.CurrentFrameOpponentScore,
			MyScore:                       scoreView.MyScore,
			OpponentScore:                 scoreView.OpponentScore,
		}, nil
	}
	if req.Actor != 1 && req.Actor != 2 {
		return &types.MatchScoreResp{Success: false, Accepted: false, Message: "参与方只能是选手1或选手2"}, nil
	}
	if isSnookerV2Match(match) {
		view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
		if stateErr != nil {
			return &types.MatchScoreResp{Success: false, Accepted: false, Message: "加载对局快照失败"}, nil
		}
		return &types.MatchScoreResp{
			Success:        false,
			Accepted:       false,
			Message:        "版本2斯诺克请使用击球结果接口",
			ServerRevision: view.Snapshot.ServerRevision,
			Snapshot:       view.Snapshot,
		}, nil
	}
	if isPoolRoundMatch(match) {
		view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
		if stateErr != nil {
			return &types.MatchScoreResp{Success: false, Accepted: false, Message: "加载对局快照失败"}, nil
		}
		scoreView := buildMatchWriteScoreView(userId, match)
		return &types.MatchScoreResp{
			Success:                   false,
			Accepted:                  false,
			Message:                   errPoolRoundScoreUnsupported.Error(),
			ServerRevision:            view.Snapshot.ServerRevision,
			Snapshot:                  view.Snapshot,
			CurrentFrameStarted:       match.CurrentFrameStarted,
			CurrentFrameMyScore:       scoreView.CurrentFrameMyScore,
			CurrentFrameOpponentScore: scoreView.CurrentFrameOpponentScore,
			MyScore:                   scoreView.MyScore,
			OpponentScore:             scoreView.OpponentScore,
		}, nil
	}
	if req.ClientActionId == "" {
		return &types.MatchScoreResp{
			Success:  false,
			Accepted: false,
			Message:  errMissingClientActionID.Error(),
		}, nil
	}
	existingAction, err := l.svcCtx.MatchModel.FindActionByClientActionID(match.Id, req.ClientActionId)
	if err != nil {
		l.Logger.Errorf("查询幂等操作失败: matchId=%d, clientActionId=%s, err=%v", match.Id, req.ClientActionId, err)
		return &types.MatchScoreResp{Success: false, Accepted: false}, nil
	}
	if isMatchActionReplay(existingAction, "foul", req.Actor, req.BaseRevision) {
		view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
		if stateErr != nil {
			l.Logger.Errorf("加载重放快照失败: matchId=%d, clientActionId=%s, err=%v", match.Id, req.ClientActionId, stateErr)
			return &types.MatchScoreResp{Success: false, Accepted: false}, nil
		}
		scoreView := buildMatchWriteScoreView(userId, match)
		return &types.MatchScoreResp{
			Accepted:                      true,
			Success:                       true,
			ClientActionId:                req.ClientActionId,
			ServerRevision:                view.Snapshot.ServerRevision,
			Snapshot:                      view.Snapshot,
			RedBallCount:                  view.SnookerState.RedBallCount,
			SnookerClearanceStarted:       view.SnookerState.ClearanceStarted,
			SnookerClearedColors:          view.SnookerState.ClearedColors,
			SnookerExpectedClearanceScore: view.SnookerState.ExpectedClearanceScore,
			SnookerClearanceCompleted:     view.SnookerState.ClearanceCompleted,
			CurrentFrameStarted:           match.CurrentFrameStarted,
			CurrentFrameMyScore:           scoreView.CurrentFrameMyScore,
			CurrentFrameOpponentScore:     scoreView.CurrentFrameOpponentScore,
			MyScore:                       scoreView.MyScore,
			OpponentScore:                 scoreView.OpponentScore,
		}, nil
	}
	if err := validateNewMatchAction(existingAction, matchActionMeta{
		ClientActionID: req.ClientActionId,
		BaseRevision:   req.BaseRevision,
	}, match.SyncRevision); err != nil {
		view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
		if stateErr != nil {
			l.Logger.Errorf("加载冲突快照失败: matchId=%d, clientActionId=%s, err=%v", match.Id, req.ClientActionId, stateErr)
			return &types.MatchScoreResp{Success: false, Accepted: false, Message: err.Error()}, nil
		}
		scoreView := buildMatchWriteScoreView(userId, match)
		return &types.MatchScoreResp{
			Success:                       false,
			Accepted:                      false,
			Message:                       err.Error(),
			ClientActionId:                req.ClientActionId,
			ServerRevision:                view.Snapshot.ServerRevision,
			Snapshot:                      view.Snapshot,
			RedBallCount:                  view.SnookerState.RedBallCount,
			SnookerClearanceStarted:       view.SnookerState.ClearanceStarted,
			SnookerClearedColors:          view.SnookerState.ClearedColors,
			SnookerExpectedClearanceScore: view.SnookerState.ExpectedClearanceScore,
			SnookerClearanceCompleted:     view.SnookerState.ClearanceCompleted,
			CurrentFrameStarted:           match.CurrentFrameStarted,
			CurrentFrameMyScore:           scoreView.CurrentFrameMyScore,
			CurrentFrameOpponentScore:     scoreView.CurrentFrameOpponentScore,
			MyScore:                       scoreView.MyScore,
			OpponentScore:                 scoreView.OpponentScore,
		}, nil
	}

	score := req.Score
	if match.GameType == 1 {
		if score < 4 || score > 7 {
			return l.rejectedFoulResp(userId, match, req.ClientActionId, "斯诺克犯规罚分必须为4至7分"), nil
		}
		// 罚分记给对方，按得分方校验：选手只能记录自己的犯规。
		if !viewerMayTargetActor(capabilities.ViewerRole, 3-req.Actor) {
			return l.rejectedFoulResp(userId, match, req.ClientActionId, errSnookerScoreTarget.Error()), nil
		}
	} else if isNineBallMatch(match) {
		nineBallScore, ruleErr := resolveNineBallFoulScore(capabilities.ViewerRole, req.Actor, score)
		if ruleErr != nil {
			return l.rejectedFoulResp(userId, match, req.ClientActionId, ruleErr.Error()), nil
		}
		score = nineBallScore
	} else if score <= 0 {
		score = 1
	}
	roundCount, err := l.svcCtx.MatchModel.GetRoundCount(match.Id)
	if err != nil {
		l.Logger.Errorf("查询局数失败: matchId=%d, err=%v", match.Id, err)
		return &types.MatchScoreResp{Success: false, Accepted: false}, nil
	}
	currentRound := int(roundCount) + 1

	if match.GameType == 1 && !match.CurrentFrameStarted {
		return l.rejectedFoulResp(userId, match, req.ClientActionId, "请先开始下一局"), nil
	}

	// 犯规时对方加对应分数
	if match.GameType == 1 {
		applySnookerFoul(match, req.Actor, score)
	} else {
		if req.Actor == 1 {
			match.OpponentScore += score
		} else {
			match.MyScore += score
		}
	}
	action := &model.MatchAction{
		MatchId:        match.Id,
		RoundNo:        currentRound,
		ActionType:     "foul",
		Actor:          req.Actor,
		ScoreChange:    score,
		ClientActionId: stringPointer(req.ClientActionId),
		BaseRevision:   req.BaseRevision,
	}
	var serverRevision int64
	if err := l.svcCtx.DB.Transaction(func(tx *gorm.DB) error {
		revision, revisionErr := l.svcCtx.MatchModel.BumpMatchRevisionWithTx(tx, match)
		if revisionErr != nil {
			return revisionErr
		}
		serverRevision = revision
		if err := l.svcCtx.MatchModel.CreateActionWithRevisionWithTx(tx, action, serverRevision); err != nil {
			return err
		}
		return nil
	}); err != nil {
		if isRetryableMatchWriteError(err) {
			replayState, replayErr := reloadMatchWriteReplayState(l.svcCtx, userId, req.MatchId, req.ClientActionId)
			if replayErr != nil {
				l.Logger.Errorf("重载写入快照失败: matchId=%d, clientActionId=%s, err=%v", req.MatchId, req.ClientActionId, replayErr)
				return &types.MatchScoreResp{Success: false, Accepted: false}, nil
			}
			scoreView := buildMatchWriteScoreView(userId, replayState.Match)
			if isMatchActionReplay(replayState.ExistingAction, "foul", req.Actor, req.BaseRevision) {
				return &types.MatchScoreResp{
					Accepted:                      true,
					Success:                       true,
					ClientActionId:                req.ClientActionId,
					ServerRevision:                replayState.View.Snapshot.ServerRevision,
					Snapshot:                      replayState.View.Snapshot,
					RedBallCount:                  replayState.View.SnookerState.RedBallCount,
					SnookerClearanceStarted:       replayState.View.SnookerState.ClearanceStarted,
					SnookerClearedColors:          replayState.View.SnookerState.ClearedColors,
					SnookerExpectedClearanceScore: replayState.View.SnookerState.ExpectedClearanceScore,
					SnookerClearanceCompleted:     replayState.View.SnookerState.ClearanceCompleted,
					CurrentFrameStarted:           replayState.Match.CurrentFrameStarted,
					CurrentFrameMyScore:           scoreView.CurrentFrameMyScore,
					CurrentFrameOpponentScore:     scoreView.CurrentFrameOpponentScore,
					MyScore:                       scoreView.MyScore,
					OpponentScore:                 scoreView.OpponentScore,
				}, nil
			}
			return &types.MatchScoreResp{
				Accepted:                      false,
				Success:                       false,
				Message:                       errRevisionConflict.Error(),
				ClientActionId:                req.ClientActionId,
				ServerRevision:                replayState.View.Snapshot.ServerRevision,
				Snapshot:                      replayState.View.Snapshot,
				RedBallCount:                  replayState.View.SnookerState.RedBallCount,
				SnookerClearanceStarted:       replayState.View.SnookerState.ClearanceStarted,
				SnookerClearedColors:          replayState.View.SnookerState.ClearedColors,
				SnookerExpectedClearanceScore: replayState.View.SnookerState.ExpectedClearanceScore,
				SnookerClearanceCompleted:     replayState.View.SnookerState.ClearanceCompleted,
				CurrentFrameStarted:           replayState.Match.CurrentFrameStarted,
				CurrentFrameMyScore:           scoreView.CurrentFrameMyScore,
				CurrentFrameOpponentScore:     scoreView.CurrentFrameOpponentScore,
				MyScore:                       scoreView.MyScore,
				OpponentScore:                 scoreView.OpponentScore,
			}, nil
		}
		l.Logger.Errorf("更新分数失败: %v", err)
		return &types.MatchScoreResp{Success: false}, nil
	}

	// 先立即推送 WebSocket 消息（优化响应延迟）
	actor := "me"
	if req.Actor == 2 {
		actor = "opponent"
	}

	redBallCount := 0
	snookerState := model.SnookerRoundState{ClearedColors: make([]int, 0, 6)}
	if match.GameType == 1 {
		if state, stateErr := loadSnookerRoundState(l.svcCtx, match.Id, currentRound); stateErr == nil {
			snookerState = state
			redBallCount = state.RedBallCount
		}
	}
	view, stateErr := loadMatchWriteState(l.svcCtx, userId, match)
	if stateErr != nil {
		l.Logger.Errorf("加载写入快照失败: matchId=%d, clientActionId=%s, err=%v", match.Id, req.ClientActionId, stateErr)
		return &types.MatchScoreResp{Success: false, Accepted: false}, nil
	}

	if ws.GlobalHub != nil {
		l.Logger.Infof("广播比分更新: matchId=%d, action=foul, actor=%s, player1=%d, player2=%d, currentRound=%d",
			match.Id, actor, match.MyScore, match.OpponentScore, currentRound)
		broadcastMatchScoreUpdate(l.svcCtx, match, "score_update", ws.ScoreUpdateData{
			MatchId:                       match.Id,
			ServerRevision:                view.Snapshot.ServerRevision,
			MyScore:                       match.MyScore,
			OpponentScore:                 match.OpponentScore,
			Player1Score:                  match.MyScore,
			Player2Score:                  match.OpponentScore,
			CurrentFramePlayer1Score:      match.CurrentFrameMyScore,
			CurrentFramePlayer2Score:      match.CurrentFrameOpponentScore,
			CurrentFrameStarted:           match.CurrentFrameStarted,
			CurrentRound:                  currentRound,
			ActionType:                    "foul",
			Actor:                         actor,
			RedBallCount:                  redBallCount,
			SnookerClearanceStarted:       snookerState.ClearanceStarted,
			SnookerClearedColors:          snookerState.ClearedColors,
			SnookerExpectedClearanceScore: snookerState.ExpectedClearanceScore,
			SnookerClearanceCompleted:     snookerState.ClearanceCompleted,
			MatchFormat:                   view.Snapshot.MatchFormat,
			TargetWins:                    view.Snapshot.TargetWins,
			CanChangeMatchFormat:          view.Snapshot.CanChangeMatchFormat,
			Status:                        match.Status,
		})
	}

	scoreView := buildMatchWriteScoreView(userId, match)
	return &types.MatchScoreResp{
		Accepted:                      true,
		Success:                       true,
		ClientActionId:                req.ClientActionId,
		ServerRevision:                view.Snapshot.ServerRevision,
		Snapshot:                      view.Snapshot,
		RedBallCount:                  view.SnookerState.RedBallCount,
		SnookerClearanceStarted:       view.SnookerState.ClearanceStarted,
		SnookerClearedColors:          view.SnookerState.ClearedColors,
		SnookerExpectedClearanceScore: view.SnookerState.ExpectedClearanceScore,
		SnookerClearanceCompleted:     view.SnookerState.ClearanceCompleted,
		CurrentFrameStarted:           match.CurrentFrameStarted,
		CurrentFrameMyScore:           scoreView.CurrentFrameMyScore,
		CurrentFrameOpponentScore:     scoreView.CurrentFrameOpponentScore,
		MyScore:                       scoreView.MyScore,
		OpponentScore:                 scoreView.OpponentScore,
	}, nil
}

// rejectedFoulResp 在已知对局下组装带权威快照的犯规拒绝响应，避免零值 Snapshot 覆盖客户端状态。
func (l *MatchFoulLogic) rejectedFoulResp(userId int64, match *model.Match, clientActionId, message string) *types.MatchScoreResp {
	resp := &types.MatchScoreResp{
		Success:        false,
		Accepted:       false,
		ClientActionId: clientActionId,
		Message:        message,
	}
	view, err := loadMatchWriteState(l.svcCtx, userId, match)
	if err != nil {
		l.Logger.Errorf("加载犯规拒绝快照失败: matchId=%d, userId=%d, err=%v", match.Id, userId, err)
		return resp
	}
	scoreView := buildMatchWriteScoreView(userId, match)
	resp.ServerRevision = view.Snapshot.ServerRevision
	resp.Snapshot = view.Snapshot
	resp.RedBallCount = view.SnookerState.RedBallCount
	resp.SnookerClearanceStarted = view.SnookerState.ClearanceStarted
	resp.SnookerClearedColors = view.SnookerState.ClearedColors
	resp.SnookerExpectedClearanceScore = view.SnookerState.ExpectedClearanceScore
	resp.SnookerClearanceCompleted = view.SnookerState.ClearanceCompleted
	resp.CurrentFrameStarted = match.CurrentFrameStarted
	resp.CurrentFrameMyScore = scoreView.CurrentFrameMyScore
	resp.CurrentFrameOpponentScore = scoreView.CurrentFrameOpponentScore
	resp.MyScore = scoreView.MyScore
	resp.OpponentScore = scoreView.OpponentScore
	return resp
}
