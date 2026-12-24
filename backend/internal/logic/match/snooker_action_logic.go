package match

import (
	"context"
	"errors"
	"fmt"
	"time"

	"chasing_points/internal/model"
	"chasing_points/internal/pkg/matchtext"
	"chasing_points/internal/pkg/ws"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"gorm.io/gorm"
)

var errSnookerScoreTarget = errors.New("只能记录对手的进球、未进球或自己的犯规")

type snookerActionWriteInput struct {
	MatchID        int64
	ClientActionID string
	BaseRevision   int64
	Event          model.SnookerEvent
	ActionType     string
	// StartNextFrame 表示本局结束后比赛还要继续时，在同一事务内开始下一局。
	StartNextFrame bool
}

func isSnookerV2Match(match *model.Match) bool {
	return match != nil && match.GameType == 1 && match.SnookerRulesVersion == model.SnookerRulesVersionWPBSA
}

type snookerActionWriteResult struct {
	Match                *model.Match
	State                model.SnookerRoundState
	RoundEnded           bool
	FinishedNow          bool
	FinishRequested      bool
	Replayed             bool
	FinishReq            *types.FinishMatchReq
	Result               int
	CompetitiveRevisions map[int64]int64
	SeasonID             int64
}

func executeSnookerAction(ctx context.Context, svcCtx *svc.ServiceContext, userID int64, input snookerActionWriteInput) (*types.SnookerActionResp, error) {
	if svcCtx == nil || svcCtx.DB == nil || svcCtx.MatchModel == nil || input.MatchID <= 0 {
		return &types.SnookerActionResp{Success: false, Message: "记录失败"}, nil
	}
	if input.ClientActionID == "" {
		return &types.SnookerActionResp{Success: false, Accepted: false, Message: errMissingClientActionID.Error()}, nil
	}

	match, err := svcCtx.MatchModel.FindById(input.MatchID)
	if err != nil || match == nil {
		return &types.SnookerActionResp{Success: false, Message: "对局不存在"}, nil
	}
	if _, authorityErr := validateMatchWriteAuthority(match, userID); authorityErr != nil {
		if authorityErr == errMatchViewerNotParticipant {
			return &types.SnookerActionResp{Success: false, Message: "无权操作本场对局"}, nil
		}
		return buildSnookerActionResponse(svcCtx, userID, match, input.ClientActionID, false, false, authorityErr.Error()), nil
	}
	if existing, findErr := svcCtx.MatchModel.FindActionByClientActionID(match.Id, input.ClientActionID); findErr != nil {
		return &types.SnookerActionResp{Success: false, Message: "查询操作状态失败"}, nil
	} else if existing != nil {
		same, compareErr := sameSnookerActionRequest(existing, input)
		if compareErr != nil {
			return buildSnookerActionResponse(svcCtx, userID, match, input.ClientActionID, false, false, "操作日志无法校验"), nil
		}
		if !same {
			return buildSnookerActionResponse(svcCtx, userID, match, input.ClientActionID, false, false, "操作编号已被其他动作使用"), nil
		}
		reconcileCompletedSnookerAction(ctx, svcCtx, userID, match, input)
		return buildSnookerActionResponse(svcCtx, userID, match, input.ClientActionID, true, true, ""), nil
	}
	if match.Status != 1 {
		return buildSnookerActionResponse(svcCtx, userID, match, input.ClientActionID, false, false, "对局已结束"), nil
	}
	if match.GameType != 1 || match.SnookerRulesVersion != model.SnookerRulesVersionWPBSA {
		return buildSnookerActionResponse(svcCtx, userID, match, input.ClientActionID, false, false, "当前对局不支持版本2斯诺克动作"), nil
	}
	if err := validateMatchActionMeta(matchActionMeta{ClientActionID: input.ClientActionID, BaseRevision: input.BaseRevision}, match.SyncRevision); err != nil {
		return buildSnookerActionResponse(svcCtx, userID, match, input.ClientActionID, false, false, err.Error()), nil
	}

	result := snookerActionWriteResult{}
	writeErr := svcCtx.DB.Transaction(func(tx *gorm.DB) error {
		locked, err := svcCtx.MatchModel.FindByIdForUpdateWithTx(tx, input.MatchID)
		if err != nil {
			return err
		}
		if locked == nil {
			return gorm.ErrRecordNotFound
		}
		if existing, err := svcCtx.MatchModel.FindActionByClientActionIDWithTx(tx, locked.Id, input.ClientActionID); err != nil {
			return err
		} else if existing != nil {
			same, compareErr := sameSnookerActionRequest(existing, input)
			if compareErr != nil {
				return compareErr
			}
			if !same {
				return errors.New("操作编号已被其他动作使用")
			}
			result.Match = locked
			result.Replayed = true
			return nil
		}
		capabilities, authorityErr := validateMatchWriteAuthority(locked, userID)
		if authorityErr != nil {
			return authorityErr
		}
		if locked.Status != 1 {
			return errors.New("对局已结束")
		}
		if locked.GameType != 1 || locked.SnookerRulesVersion != model.SnookerRulesVersionWPBSA {
			return errors.New("当前对局不支持版本2斯诺克动作")
		}
		if !locked.CurrentFrameStarted {
			return errors.New("请先开始下一局")
		}
		if err := validateMatchActionMeta(matchActionMeta{ClientActionID: input.ClientActionID, BaseRevision: input.BaseRevision}, locked.SyncRevision); err != nil {
			return err
		}
		if input.Event.Kind == model.SnookerEventKindFrameAction && input.Event.FrameAction == model.SnookerFrameActionAwardFrame && capabilities.ViewerRole != matchViewerRoleReferee {
			return errors.New("只有裁判可以判给本局")
		}
		if input.Event.Kind == model.SnookerEventKindFrameAction &&
			(input.Event.FrameAction == model.SnookerFrameActionOfferConcession || input.Event.FrameAction == model.SnookerFrameActionAcceptConcession || input.Event.FrameAction == model.SnookerFrameActionRejectConcession || input.Event.FrameAction == model.SnookerFrameActionConcedeFrame) &&
			capabilities.ViewerRole != matchViewerRoleReferee && input.Event.Actor != resolveFinishActionActor(locked, userID) {
			return errors.New("只能提交本人认输决定")
		}

		roundCount, err := svcCtx.MatchModel.GetRoundCountWithTx(tx, locked.Id)
		if err != nil {
			return err
		}
		roundNo := int(roundCount) + 1
		actions, err := svcCtx.MatchModel.ListActiveActionsWithTx(tx, locked.Id)
		if err != nil {
			return err
		}
		starter := model.SnookerStartingActor(locked.StartingActor, roundNo)
		state, err := model.ReplaySnookerRoundV2(actions, roundNo, starter)
		if err != nil {
			return err
		}

		event := input.Event
		if event.Kind == model.SnookerEventKindStroke {
			// 裁判按当前击球方和目标球逐杆记录；选手只记对手，漏记的部分由下一杆自动推断。
			if capabilities.ViewerRole == matchViewerRoleReferee && !model.SnookerStrokeFollowsState(state, event) {
				if event.Actor != state.Striker {
					return model.ErrSnookerNotStriker
				}
				return errors.New("与当前目标球不一致")
			}
			if model.SnookerColorNeedsRed(state, event) {
				return model.ErrSnookerRedRequired
			}
			event.VisitNo = model.SnookerStrokeVisitNo(state, event)
		}
		if event.Kind == model.SnookerEventKindFrameAction &&
			(event.FrameAction == model.SnookerFrameActionAcceptConcession || event.FrameAction == model.SnookerFrameActionRejectConcession) {
			event.Scope = state.PendingConcessionScope
		}
		transition, err := model.ApplySnookerEvent(state, event)
		if err != nil {
			return err
		}
		if event.Kind == model.SnookerEventKindStroke {
			// 进球与罚分按实际得分方校验，未进球由对手记录。
			target := transition.ScoreActor
			if event.Outcome == model.SnookerOutcomeNoScore {
				target = event.Actor
			}
			if !viewerMayTargetActor(capabilities.ViewerRole, target) {
				return errSnookerScoreTarget
			}
		}
		if transition.State.FrameEnded && transition.State.FrameEndReason != "" {
			event.FrameEndReason = transition.State.FrameEndReason
		}
		extraData, err := model.EncodeSnookerEvent(event)
		if err != nil {
			return err
		}

		locked.CurrentFrameMyScore = transition.State.Player1Score
		locked.CurrentFrameOpponentScore = transition.State.Player2Score
		format, targetWins, _ := model.NormalizeSnookerFormat(locked.SnookerFormat, locked.SnookerTargetWins, locked.BestOfFrames)
		matchConceded := false
		if transition.State.FrameEnded {
			winner := transition.State.FrameWinner
			round := &model.MatchRound{
				MatchId:       locked.Id,
				RoundNo:       roundNo,
				MyScore:       transition.State.Player1Score,
				OpponentScore: transition.State.Player2Score,
				Winner:        &winner,
				WinType:       transition.State.FrameEndReason,
			}
			if err := svcCtx.MatchModel.CreateRoundWithTx(tx, round); err != nil {
				return err
			}
			if winner == 1 {
				locked.MyScore++
			} else {
				locked.OpponentScore++
			}
			locked.CurrentFrameStarted = false
			locked.CurrentFrameMyScore = 0
			locked.CurrentFrameOpponentScore = 0
			result.RoundEnded = true
			matchConceded = transition.State.FrameEndReason == model.SnookerFrameEndMatchConcession ||
				(event.FrameAction == model.SnookerFrameActionAwardFrame && event.Scope == model.SnookerConcessionScopeMatch)
			if matchConceded && targetWins > 0 {
				if transition.State.FrameWinner == 1 {
					locked.MyScore = targetWins
				} else {
					locked.OpponentScore = targetWins
				}
			}
		}

		revision, err := svcCtx.MatchModel.BumpMatchRevisionWithTx(tx, locked)
		if err != nil {
			return err
		}
		action := &model.MatchAction{
			MatchId:        locked.Id,
			RoundNo:        roundNo,
			ActionType:     input.ActionType,
			Actor:          event.Actor,
			ScoreChange:    transition.ScoreChange,
			ClientActionId: stringPointer(input.ClientActionID),
			BaseRevision:   input.BaseRevision,
			ExtraData:      &extraData,
		}
		if err := svcCtx.MatchModel.CreateActionWithRevisionWithTx(tx, action, revision); err != nil {
			return err
		}

		if transition.State.FrameEnded {
			normalEndReached := matchConceded ||
				format == model.SnookerFormatRaceTo && targetWins > 0 && (locked.MyScore >= targetWins || locked.OpponentScore >= targetWins) ||
				format == model.SnookerFormatFree && locked.MyScore+locked.OpponentScore >= model.SnookerMaxCompletedFrames
			if normalEndReached && !matchConceded && locked.FinishConfirmationRequired && model.NormalizeMatchMode(locked.MatchMode) == model.MatchModeRanked && locked.RefereeUserId == nil {
				requestRevision := locked.SyncRevision
				locked.FinishState = model.FinishStatePendingConfirmation
				locked.FinishRequestedBy = &userID
				now := time.Now()
				locked.FinishRequestedAt = &now
				locked.FinishRequestRevision = requestRevision + 1
				revision, err := svcCtx.MatchModel.BumpMatchRevisionWithTx(tx, locked)
				if err != nil {
					return err
				}
				if err := svcCtx.MatchModel.CreateActionWithRevisionWithTx(tx, &model.MatchAction{
					MatchId:        locked.Id,
					RoundNo:        0,
					ActionType:     "finish_request",
					Actor:          resolveFinishActionActor(locked, userID),
					ClientActionId: stringPointer(autoSnookerFinishRequestActionID(input.ClientActionID)),
					BaseRevision:   requestRevision,
				}, revision); err != nil {
					return err
				}
				result.FinishRequested = true
			} else if normalEndReached {
				finishReq := &types.FinishMatchReq{
					MatchId:        locked.Id,
					ClientActionId: autoSnookerFinishActionID(input.ClientActionID),
					BaseRevision:   locked.SyncRevision,
				}
				finishLogic := NewFinishMatchLogic(ctx, svcCtx)
				var settlement finishMatchSettlement
				if matchConceded {
					// 自由局数认输不补局分，胜负只能由认输事件决定。
					settlement, err = finishLogic.settleMatchWithWinnerTx(tx, locked, userID, finishReq, transition.State.FrameWinner)
				} else {
					settlement, err = finishLogic.settleMatchWithTx(tx, locked, userID, finishReq)
				}
				if err != nil {
					return err
				}
				result.FinishedNow = true
				result.FinishReq = finishReq
				result.Result = settlement.Result
				result.CompetitiveRevisions = settlement.CompetitiveRevisions
				result.SeasonID = settlement.SeasonID
			} else if input.StartNextFrame {
				locked.CurrentFrameStarted = true
				baseRevision := locked.SyncRevision
				revision, err := svcCtx.MatchModel.BumpMatchRevisionWithTx(tx, locked)
				if err != nil {
					return err
				}
				if err := svcCtx.MatchModel.CreateActionWithRevisionWithTx(tx, &model.MatchAction{
					MatchId:        locked.Id,
					RoundNo:        roundNo + 1,
					ActionType:     "round_start",
					ClientActionId: stringPointer(model.SnookerAutoFrameActionID(input.ClientActionID)),
					BaseRevision:   baseRevision,
				}, revision); err != nil {
					return err
				}
			}
		}
		result.Match = locked
		result.State = transition.State
		return nil
	})
	if writeErr != nil {
		fresh, _ := svcCtx.MatchModel.FindById(input.MatchID)
		message := writeErr.Error()
		if !errors.Is(writeErr, errRevisionConflict) && !errors.Is(writeErr, errMatchWriteForbiddenByReferee) && !errors.Is(writeErr, errMatchFinishPending) {
			if errors.Is(writeErr, gorm.ErrRecordNotFound) {
				message = "对局不存在"
			}
		}
		return buildSnookerActionResponse(svcCtx, userID, fresh, input.ClientActionID, false, false, message), nil
	}

	fresh, freshErr := svcCtx.MatchModel.FindById(input.MatchID)
	if freshErr != nil || fresh == nil {
		// 重读失败不代表事务失败：终态后处理仍用已提交的事务内结果完成，
		// 让重读失败只影响响应，不阻断终态通知（与灵活赛制自动结束一致）。
		if result.FinishedNow && result.FinishReq != nil && result.Match != nil {
			finishLogic := NewFinishMatchLogic(ctx, svcCtx)
			if _, postErr := finishLogic.finishMatchPostCommit(result.FinishReq, userID, result.Match, result.Result, result.CompetitiveRevisions, result.SeasonID); postErr != nil {
				finishLogic.Logger.Errorf("斯诺克自动结束后处理失败: matchId=%d err=%v", input.MatchID, postErr)
			}
		}
		if result.Replayed && result.Match != nil && result.Match.Status == 2 && result.Match.Result != nil {
			reconcileCompletedSnookerAction(ctx, svcCtx, userID, result.Match, input)
		}
		return &types.SnookerActionResp{Success: false, Message: "加载对局状态失败"}, nil
	}
	// 终态后处理先于响应快照读取：失效通知紧跟已提交的事务，快照失败不能漏发。
	if result.Replayed {
		reconcileCompletedSnookerAction(ctx, svcCtx, userID, fresh, input)
	}
	if result.FinishedNow && result.FinishReq != nil {
		finishLogic := NewFinishMatchLogic(ctx, svcCtx)
		if _, err := finishLogic.finishMatchPostCommit(result.FinishReq, userID, fresh, result.Result, result.CompetitiveRevisions, result.SeasonID); err != nil {
			finishLogic.Logger.Errorf("斯诺克自动结束后处理失败: matchId=%d err=%v", fresh.Id, err)
		}
	}
	view, viewErr := loadMatchWriteState(svcCtx, userID, fresh)
	if viewErr != nil {
		return &types.SnookerActionResp{Success: false, Message: "加载对局快照失败"}, nil
	}
	if !result.Replayed {
		var endedFrame *model.SnookerRoundState
		if result.RoundEnded {
			endedFrame = &result.State
		}
		broadcastSnookerAction(svcCtx, fresh, view.SnookerState, input.ActionType, endedFrame)
	}
	if result.FinishRequested {
		broadcastFinishActionState(svcCtx, fresh, "match_finish_request")
	}
	return &types.SnookerActionResp{
		Accepted:       true,
		Success:        true,
		ClientActionId: input.ClientActionID,
		ServerRevision: view.Snapshot.ServerRevision,
		Snapshot:       view.Snapshot,
	}, nil
}

func sameSnookerActionRequest(existing *model.MatchAction, input snookerActionWriteInput) (bool, error) {
	if existing == nil || existing.ActionType != input.ActionType || existing.BaseRevision != input.BaseRevision {
		return false, nil
	}
	stored, err := model.DecodeSnookerEvent(existing.ExtraData)
	if err != nil {
		return false, err
	}
	expected := input.Event
	if expected.Kind == model.SnookerEventKindStroke {
		expected.VisitNo = stored.VisitNo
		expected.FrameEndReason = stored.FrameEndReason
	}
	if expected.Kind == model.SnookerEventKindFrameAction &&
		(expected.FrameAction == model.SnookerFrameActionAcceptConcession || expected.FrameAction == model.SnookerFrameActionRejectConcession) {
		if expected.Scope != "" && expected.Scope != stored.Scope {
			return false, nil
		}
		expected.Scope = stored.Scope
		expected.FrameEndReason = stored.FrameEndReason
	}
	if expected.Kind == model.SnookerEventKindFrameAction &&
		(expected.FrameAction == model.SnookerFrameActionAwardFrame || expected.FrameAction == model.SnookerFrameActionConcedeFrame) {
		expected.FrameEndReason = stored.FrameEndReason
	}
	raw, err := model.EncodeSnookerEvent(expected)
	if err != nil {
		return false, nil
	}
	return existing.ExtraData != nil && raw == *existing.ExtraData, nil
}

func reconcileCompletedSnookerAction(ctx context.Context, svcCtx *svc.ServiceContext, userID int64, match *model.Match, input snookerActionWriteInput) {
	if match == nil || match.Status != 2 || match.Result == nil {
		return
	}
	finishLogic := NewFinishMatchLogic(ctx, svcCtx)
	if _, err := finishLogic.finishMatchPostCommit(&types.FinishMatchReq{
		MatchId:        match.Id,
		ClientActionId: input.ClientActionID,
		BaseRevision:   input.BaseRevision,
	}, userID, match, *match.Result, nil, 0); err != nil {
		finishLogic.Logger.Errorf("斯诺克幂等重放补偿失败: matchId=%d err=%v", match.Id, err)
	}
}

func buildSnookerActionResponse(svcCtx *svc.ServiceContext, userID int64, match *model.Match, clientActionID string, accepted, success bool, message string) *types.SnookerActionResp {
	resp := &types.SnookerActionResp{
		Accepted:       accepted,
		Success:        success,
		ClientActionId: clientActionID,
		Message:        message,
	}
	if match == nil {
		return resp
	}
	if view, err := loadMatchWriteState(svcCtx, userID, match); err == nil {
		resp.ServerRevision = view.Snapshot.ServerRevision
		resp.Snapshot = view.Snapshot
	}
	return resp
}

func autoSnookerFinishActionID(clientActionID string) string {
	const suffix = ":end"
	maxPrefix := 64 - len(suffix)
	if len(clientActionID) > maxPrefix {
		clientActionID = clientActionID[:maxPrefix]
	}
	return clientActionID + suffix
}

func autoSnookerFinishRequestActionID(clientActionID string) string {
	const suffix = ":request"
	maxPrefix := 64 - len(suffix)
	if len(clientActionID) > maxPrefix {
		clientActionID = clientActionID[:maxPrefix]
	}
	return clientActionID + suffix
}

// broadcastSnookerAction 广播当前局状态；endedFrame 非空表示本次动作结束了一局，局号、局分和胜方取自这一局。
func broadcastSnookerAction(svcCtx *svc.ServiceContext, match *model.Match, state model.SnookerRoundState, actionType string, endedFrame *model.SnookerRoundState) {
	if ws.GlobalHub == nil || match == nil {
		return
	}
	messageType := "score_update"
	actor := state.Striker
	currentRound := state.RoundNo
	round := state
	if endedFrame != nil {
		messageType = "round_end"
		round = *endedFrame
		actor = round.FrameWinner
		if match.Status == 1 {
			currentRound = round.RoundNo + 1
		}
	}
	broadcastMatchScoreUpdate(svcCtx, match, messageType, ws.ScoreUpdateData{
		MatchId:                       match.Id,
		ServerRevision:                match.SyncRevision,
		MyScore:                       match.MyScore,
		OpponentScore:                 match.OpponentScore,
		Player1Score:                  match.MyScore,
		Player2Score:                  match.OpponentScore,
		CurrentFramePlayer1Score:      match.CurrentFrameMyScore,
		CurrentFramePlayer2Score:      match.CurrentFrameOpponentScore,
		CurrentFrameStarted:           match.CurrentFrameStarted,
		CurrentRound:                  currentRound,
		TotalRounds:                   match.MyScore + match.OpponentScore,
		RoundNumber:                   round.RoundNo,
		RoundPlayer1Score:             round.Player1Score,
		RoundPlayer2Score:             round.Player2Score,
		Winner:                        round.FrameWinner,
		ActionType:                    actionType,
		Actor:                         fmt.Sprintf("player%d", actor),
		RedBallCount:                  state.RedBallCount,
		SnookerClearanceStarted:       state.ClearanceStarted,
		SnookerClearedColors:          state.ClearedColors,
		SnookerExpectedClearanceScore: state.ExpectedClearanceScore,
		SnookerClearanceCompleted:     state.ClearanceCompleted,
		SnookerRulesVersion:           match.SnookerRulesVersion,
		BestOfFrames:                  match.BestOfFrames,
		SnookerFormat:                 match.SnookerFormat,
		SnookerTargetWins:             match.SnookerTargetWins,
		StartingActor:                 match.StartingActor,
		SnookerPhase:                  state.Phase,
		SnookerBallOn:                 state.BallOn,
		SnookerStriker:                state.Striker,
		SnookerVisitNo:                state.VisitNo,
		SnookerCurrentBreak:           state.CurrentBreak,
		SnookerBreakBalls:             matchtext.SnookerBreakBalls(state),
		SnookerRedsRemaining:          state.RedsRemaining,
		SnookerFreeBallAvailable:      state.FreeBallAvailable,
		SnookerCueBallInHand:          state.CueBallInHand,
		SnookerMissWarningActive:      state.MissWarningActive,
		SnookerRespottedBlackPending:  state.Phase == model.SnookerPhaseRespottedBlackPending,
		SnookerPendingConcessionActor: state.PendingConcessionActor,
		SnookerPendingConcessionScope: state.PendingConcessionScope,
		SnookerFrameEndReason:         state.FrameEndReason,
		Status:                        match.Status,
	})
}
