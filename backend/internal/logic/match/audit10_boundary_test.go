package match

import (
	"strings"
	"testing"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/types"
)

func TestStartMatchRejectsUnsupportedGameType(t *testing.T) {
	svcCtx := newStartMatchReputationTestSvc(t)
	seedStartReputationUsers(t, svcCtx,
		model.User{Id: 1001, Nickname: "发起人"},
		model.User{Id: 2002, Nickname: "对手"},
	)

	for _, gameType := range []int{-1, 0, 5, 99} {
		resp, err := NewStartMatchLogic(startReputationCtx(1001), svcCtx).StartMatch(&types.StartMatchReq{
			GameType:     gameType,
			OpponentId:   2002,
			OpponentName: "对手",
		})
		if err != nil {
			t.Fatalf("gameType=%d: unexpected err: %v", gameType, err)
		}
		if resp.Success || resp.Message != "请选择有效的球种" {
			t.Fatalf("gameType=%d: expected invalid game type rejection, got %#v", gameType, resp)
		}
	}
}

func TestStartMatchBlocksWhenOpponentIsInReputationBan(t *testing.T) {
	svcCtx := newStartMatchReputationTestSvc(t)
	now := logicx.NowUTC8()
	banUntil := now.Add(2 * time.Hour)
	seedStartReputationUsers(t, svcCtx,
		model.User{Id: 1001, Nickname: "发起人"},
		model.User{Id: 2002, Nickname: "被禁赛对手"},
	)
	if err := svcCtx.UserReputationProfileModel.Save(&model.UserReputationProfile{
		UserID:          2002,
		ReputationScore: 55,
		BanUntil:        &banUntil,
		LastRecoveredAt: &now,
	}); err != nil {
		t.Fatalf("seed opponent reputation profile: %v", err)
	}

	resp, err := NewStartMatchLogic(startReputationCtx(1001), svcCtx).StartMatch(&types.StartMatchReq{
		GameType:     3,
		OpponentId:   2002,
		OpponentName: "被禁赛对手",
	})
	if err != nil {
		t.Fatalf("start match: %v", err)
	}
	if !resp.Success || resp.Action != startMatchActionBlocked || resp.BlockReason != startMatchBlockReasonLowReputationBan {
		t.Fatalf("expected opponent low reputation block, got %#v", resp)
	}
	if !strings.Contains(resp.Message, "对手") || resp.BanUntil != logicx.FormatInstant(banUntil) {
		t.Fatalf("expected opponent ban message with ban_until %q, got ban_until=%q message=%q", logicx.FormatInstant(banUntil), resp.BanUntil, resp.Message)
	}
}

func TestStartNextRoundRejectsNineBallAndMismatchedReplayActionType(t *testing.T) {
	svcCtx := newPoolMatchFormatTestSvc(t)
	opponentID := int64(202)

	// 1. 九球追分（game_type=2）禁止调用 StartNextRound。
	nineBall := &model.Match{
		Id:             901,
		UserId:         101,
		OpponentId:     &opponentID,
		OpponentName:   "对手",
		GameType:       2,
		Status:         1,
		MatchMode:      model.MatchModeRanked,
		Visibility:     model.MatchVisibilityPublic,
		SyncRevision:   1,
		MatchTime:      time.Now(),
	}
	if err := svcCtx.MatchModel.Create(nineBall); err != nil {
		t.Fatalf("create nine ball match: %v", err)
	}
	nextNineBall, err := NewStartNextRoundLogic(matchLogicCtx(101), svcCtx).StartNextRound(&types.StartNextRoundReq{
		MatchId:        nineBall.Id,
		ClientActionId: "nine-ball-next-round",
		BaseRevision:   1,
	})
	if err != nil || nextNineBall.Success || nextNineBall.Accepted {
		t.Fatalf("nine ball StartNextRound must be rejected, got resp=%+v err=%v", nextNineBall, err)
	}

	// 2. 斯诺克复用非 round_start 的 client_action_id 时必须拒绝，不能按 round_start 幂等返回 Accepted=true。
	snooker := &model.Match{
		Id:                  902,
		UserId:              101,
		OpponentId:          &opponentID,
		OpponentName:        "对手",
		GameType:            1,
		Status:              1,
		MatchMode:           model.MatchModePractice,
		Visibility:          model.MatchVisibilityPrivate,
		SyncRevision:        2,
		CurrentFrameStarted: false,
		MatchTime:           time.Now(),
	}
	if err := svcCtx.MatchModel.Create(snooker); err != nil {
		t.Fatalf("create snooker match: %v", err)
	}
	clientActionID := "shared-score-action-id"
	if err := svcCtx.MatchModel.CreateAction(&model.MatchAction{
		MatchId:        snooker.Id,
		RoundNo:        1,
		ActionType:     "score",
		Actor:          1,
		ScoreChange:    1,
		ClientActionId: &clientActionID,
		ServerRevision: 2,
	}); err != nil {
		t.Fatalf("seed score action: %v", err)
	}
	mismatched, err := NewStartNextRoundLogic(matchLogicCtx(101), svcCtx).StartNextRound(&types.StartNextRoundReq{
		MatchId:        snooker.Id,
		ClientActionId: clientActionID,
		BaseRevision:   2,
	})
	if err != nil || mismatched.Success || mismatched.Accepted {
		t.Fatalf("mismatched action type replay must be rejected, got resp=%+v err=%v", mismatched, err)
	}
}

func TestFinishTimeoutActionSkippedByUndoAndActiveActionCount(t *testing.T) {
	svcCtx := newPoolMatchFormatTestSvc(t)
	opponentID := int64(202)
	match := &model.Match{
		Id:           903,
		UserId:       101,
		OpponentId:   &opponentID,
		OpponentName: "对手",
		GameType:     2,
		Status:       1,
		MyScore:      4,
		SyncRevision: 2,
		MatchTime:    time.Now(),
	}
	if err := svcCtx.MatchModel.Create(match); err != nil {
		t.Fatalf("create match: %v", err)
	}
	scoreAction := &model.MatchAction{
		MatchId:        match.Id,
		RoundNo:        1,
		ActionType:     "score",
		Actor:          1,
		ScoreChange:    4,
		ServerRevision: 1,
	}
	timeoutAction := &model.MatchAction{
		MatchId:        match.Id,
		RoundNo:        1,
		ActionType:     finishTimeoutActionType,
		Actor:          1,
		ScoreChange:    0,
		ServerRevision: 2,
	}
	if err := svcCtx.MatchModel.CreateAction(scoreAction); err != nil {
		t.Fatalf("seed score action: %v", err)
	}
	if err := svcCtx.MatchModel.CreateAction(timeoutAction); err != nil {
		t.Fatalf("seed finish_timeout action: %v", err)
	}

	lastUndoable, err := svcCtx.MatchModel.GetLastUndoableActionWithTx(nil, match.Id)
	if err != nil {
		t.Fatalf("GetLastUndoableActionWithTx: %v", err)
	}
	if lastUndoable == nil || lastUndoable.ActionType != "score" {
		t.Fatalf("expected finish_timeout to be skipped for undo, got %+v", lastUndoable)
	}
	activeCount, err := svcCtx.MatchModel.CountActiveActionsWithTx(nil, match.Id)
	if err != nil {
		t.Fatalf("CountActiveActionsWithTx: %v", err)
	}
	if activeCount != 1 {
		t.Fatalf("expected CountActiveActionsWithTx to exclude finish_timeout (want 1), got %d", activeCount)
	}
	lastActionView := buildMatchLastActionFromAction(101, match, timeoutAction)
	if lastActionView == nil || lastActionView.Description != "确认超时，对局自动结束" {
		t.Fatalf("expected readable description for finish_timeout, got %+v", lastActionView)
	}
}
