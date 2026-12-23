package match

import (
	"fmt"
	"testing"
	"time"

	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func newSnookerActionTestSvc(t *testing.T) *svc.ServiceContext {
	t.Helper()
	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite: %v", err)
	}
	if err := db.AutoMigrate(&model.User{}, &model.Match{}, &model.MatchRound{}, &model.MatchAction{}, &model.MatchAchievement{}); err != nil {
		t.Fatalf("prepare schema: %v", err)
	}
	return &svc.ServiceContext{
		DB:         db,
		UserModel:  model.NewUserModel(db),
		MatchModel: model.NewMatchModel(db),
	}
}

func seedSnookerActionMatch(t *testing.T, svcCtx *svc.ServiceContext, id int64, bestOf int, refereeID int64) *model.Match {
	t.Helper()
	for _, user := range []model.User{{Id: 101, Nickname: "选手1", Status: 1}, {Id: 202, Nickname: "选手2", Status: 1}, {Id: 303, Nickname: "裁判", Status: 1}} {
		if err := svcCtx.DB.FirstOrCreate(&user, user.Id).Error; err != nil {
			t.Fatalf("seed user %d: %v", user.Id, err)
		}
	}
	opponentID := int64(202)
	match := &model.Match{
		Id:                  id,
		UserId:              101,
		OpponentId:          &opponentID,
		OpponentName:        "选手2",
		GameType:            1,
		SnookerRulesVersion: model.SnookerRulesVersionWPBSA,
		BestOfFrames:        bestOf,
		StartingActor:       1,
		MatchMode:           model.MatchModePractice,
		Visibility:          model.MatchVisibilityPrivate,
		CurrentFrameStarted: true,
		Status:              1,
		MatchTime:           time.Now(),
	}
	if refereeID > 0 {
		match.RefereeUserId = &refereeID
		now := time.Now()
		match.RefereeJoinedAt = &now
	}
	if err := svcCtx.MatchModel.Create(match); err != nil {
		t.Fatalf("seed match: %v", err)
	}
	return match
}

func TestSnookerStrokeUsesAuthoritativeStateRevisionAndPerspective(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedSnookerActionMatch(t, svcCtx, 1, 3, 0)
	logic := NewSnookerStrokeLogic(matchLogicCtx(202), svcCtx)

	resp, err := logic.SnookerStroke(&types.SnookerStrokeReq{
		MatchId:        1,
		Actor:          1,
		Outcome:        model.SnookerOutcomePot,
		PottedReds:     1,
		ClientActionId: "stroke-red-1",
		BaseRevision:   0,
	})
	if err != nil || resp == nil || !resp.Success || !resp.Accepted {
		t.Fatalf("stroke failed: resp=%+v err=%v", resp, err)
	}
	if resp.ServerRevision != 1 || resp.Snapshot.SnookerBallOn != model.SnookerBallColorChoice ||
		resp.Snapshot.SnookerStriker != 1 || resp.Snapshot.SnookerCurrentBreak != 1 || resp.Snapshot.SnookerRedsRemaining != 14 {
		t.Fatalf("unexpected snapshot: %+v", resp.Snapshot)
	}

	stored, err := svcCtx.MatchModel.FindById(1)
	if err != nil || stored.CurrentFrameMyScore != 1 || stored.CurrentFrameOpponentScore != 0 {
		t.Fatalf("unexpected stored score: match=%+v err=%v", stored, err)
	}
	actions, _ := svcCtx.MatchModel.ListActiveActions(1)
	if len(actions) != 1 {
		t.Fatalf("expected one action, got %d", len(actions))
	}
	event, err := model.DecodeSnookerEvent(actions[0].ExtraData)
	if err != nil || event.VisitNo != 1 || event.PottedReds != 1 {
		t.Fatalf("unexpected stored event: event=%+v err=%v", event, err)
	}

	player2State, err := loadMatchWriteState(svcCtx, 202, stored)
	if err != nil {
		t.Fatalf("load player2 view: %v", err)
	}
	if player2State.Snapshot.CurrentFrameMyScore != 0 || player2State.Snapshot.CurrentFrameOpponentScore != 1 ||
		player2State.Snapshot.SnookerStriker != 1 || player2State.Snapshot.SnookerBallOn != model.SnookerBallColorChoice {
		t.Fatalf("unexpected player2 snapshot: %+v", player2State.Snapshot)
	}

	replay, _ := logic.SnookerStroke(&types.SnookerStrokeReq{
		MatchId:        1,
		Actor:          1,
		Outcome:        model.SnookerOutcomePot,
		PottedReds:     1,
		ClientActionId: "stroke-red-1",
		BaseRevision:   0,
	})
	if !replay.Success || replay.ServerRevision != 1 {
		t.Fatalf("idempotent replay failed: %+v", replay)
	}
	mismatchedReplay, _ := logic.SnookerStroke(&types.SnookerStrokeReq{
		MatchId:        1,
		Actor:          1,
		Outcome:        model.SnookerOutcomeNoScore,
		ClientActionId: "stroke-red-1",
		BaseRevision:   0,
	})
	if mismatchedReplay.Success || mismatchedReplay.Accepted || mismatchedReplay.Message != "操作编号已被其他动作使用" {
		t.Fatalf("mismatched idempotent payload should be rejected: %+v", mismatchedReplay)
	}

	conflict, _ := logic.SnookerStroke(&types.SnookerStrokeReq{
		MatchId:        1,
		Actor:          1,
		Outcome:        model.SnookerOutcomeNoScore,
		ClientActionId: "stroke-conflict",
		BaseRevision:   0,
	})
	if conflict.Success || conflict.Accepted || conflict.ServerRevision != 1 {
		t.Fatalf("expected revision conflict: %+v", conflict)
	}

	wrongActor, _ := logic.SnookerStroke(&types.SnookerStrokeReq{
		MatchId:        1,
		Actor:          2,
		Outcome:        model.SnookerOutcomeNoScore,
		BallOnValue:    7,
		ClientActionId: "stroke-wrong-actor",
		BaseRevision:   1,
	})
	if wrongActor.Success || wrongActor.ServerRevision != 1 {
		t.Fatalf("expected non-striker rejection: %+v", wrongActor)
	}
}

func TestSnookerStrokeNoScoreStartsNewVisit(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedSnookerActionMatch(t, svcCtx, 2, 3, 0)
	logic := NewSnookerStrokeLogic(matchLogicCtx(202), svcCtx)
	resp, _ := logic.SnookerStroke(&types.SnookerStrokeReq{
		MatchId:        2,
		Actor:          1,
		Outcome:        model.SnookerOutcomeNoScore,
		ClientActionId: "stroke-miss",
		BaseRevision:   0,
	})
	if !resp.Success || resp.Snapshot.SnookerStriker != 2 || resp.Snapshot.SnookerVisitNo != 2 || resp.Snapshot.SnookerBallOn != model.SnookerBallRed {
		t.Fatalf("unexpected no-score transition: %+v", resp)
	}

	// 换手后，原记分者不能再给自己加分，另一方可以继续记分。
	red := &types.SnookerStrokeReq{
		MatchId: 2, Actor: 2, Outcome: model.SnookerOutcomePot, PottedReds: 1,
		ClientActionId: "self-red", BaseRevision: resp.ServerRevision,
	}
	if denied, err := logic.SnookerStroke(red); err != nil || denied.Success || denied.ServerRevision != 1 {
		t.Fatalf("self-scoring after a miss: %+v err=%v", denied, err)
	}
	red.ClientActionId = "opponent-red"
	next, err := NewSnookerStrokeLogic(matchLogicCtx(101), svcCtx).SnookerStroke(red)
	if err != nil || !next.Success || next.Snapshot.CurrentFrameOpponentScore != 1 || next.Snapshot.SnookerCurrentBreak != 1 {
		t.Fatalf("opponent scoring after a miss: %+v err=%v", next, err)
	}
}

func TestSnookerPlayersScoreOneWayWithoutRecordingMisses(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedSnookerActionMatch(t, svcCtx, 1, 3, 0)
	red := func(recorder int64, actor int, id string, revision int64) *types.SnookerActionResp {
		t.Helper()
		resp, err := NewSnookerStrokeLogic(matchLogicCtx(recorder), svcCtx).SnookerStroke(&types.SnookerStrokeReq{
			MatchId: 1, Actor: actor, Outcome: model.SnookerOutcomePot, BallOnValue: 1, PottedReds: 1,
			ClientActionId: id, BaseRevision: revision,
		})
		if err != nil {
			t.Fatalf("%s: %v", id, err)
		}
		return resp
	}

	// 首局由选手1开球，选手1仍可直接给选手2记分。
	for i, id := range []string{"red-a", "red-b"} {
		if resp := red(101, 2, id, int64(i)); !resp.Success || resp.Snapshot.SnookerStriker != 2 || resp.Snapshot.CurrentFrameOpponentScore != i+1 {
			t.Fatalf("%s: %+v", id, resp)
		}
	}
	if resp := red(202, 1, "red-c", 2); !resp.Success || resp.Snapshot.SnookerStriker != 1 || resp.Snapshot.CurrentFrameOpponentScore != 1 {
		t.Fatalf("switch back: %+v", resp)
	}
	if resp := red(202, 2, "red-self", 3); resp.Success || resp.Message != errSnookerScoreTarget.Error() {
		t.Fatalf("self scoring must stay forbidden: %+v", resp)
	}

	actions, _ := svcCtx.MatchModel.ListActiveActions(1)
	visits := make([]int, 0, len(actions))
	for _, action := range actions {
		event, err := model.DecodeSnookerEvent(action.ExtraData)
		if err != nil {
			t.Fatalf("decode: %v", err)
		}
		visits = append(visits, event.VisitNo)
	}
	if fmt.Sprint(visits) != "[2 4 5]" {
		t.Fatalf("visits=%v", visits)
	}

	// 重复提交按同一动作处理，撤销一次就回到自动换手之前。
	if resp := red(202, 1, "red-c", 2); !resp.Success || resp.ServerRevision != 3 {
		t.Fatalf("idempotent replay: %+v", resp)
	}
	undo, err := NewMatchUndoLogic(matchLogicCtx(202), svcCtx).MatchUndo(&types.MatchUndoReq{MatchId: 1, ClientActionId: "undo-c", BaseRevision: 3})
	if err != nil || !undo.Success || undo.Snapshot.SnookerStriker != 2 || undo.Snapshot.CurrentFrameOpponentScore != 0 {
		t.Fatalf("undo: %+v err=%v", undo, err)
	}
}

func TestSnookerRefereeStillRecordsCurrentStrikerOnly(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedSnookerActionMatch(t, svcCtx, 1, 3, 303)
	logic := NewSnookerStrokeLogic(matchLogicCtx(303), svcCtx)
	resp, err := logic.SnookerStroke(&types.SnookerStrokeReq{
		MatchId: 1, Actor: 2, Outcome: model.SnookerOutcomePot, PottedReds: 1, ClientActionId: "ref-wrong",
	})
	if err != nil || resp.Success || resp.Message != model.ErrSnookerNotStriker.Error() || resp.ServerRevision != 0 {
		t.Fatalf("referee off-turn pot: %+v err=%v", resp, err)
	}
	black := &types.SnookerStrokeReq{
		MatchId: 1, Actor: 1, Outcome: model.SnookerOutcomePot, BallOnValue: 7, BallOnPotted: true, ClientActionId: "ref-black",
	}
	if resp, err = logic.SnookerStroke(black); err != nil || resp.Success || resp.ServerRevision != 0 {
		t.Fatalf("referee black with red on: %+v err=%v", resp, err)
	}
}

func TestSnookerColorNeedsARecordedRedWhileRedsRemain(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedSnookerActionMatch(t, svcCtx, 1, 3, 0)
	stroke := func(recorder int64, actor, ball int, id string, revision int64) *types.SnookerActionResp {
		t.Helper()
		req := &types.SnookerStrokeReq{
			MatchId: 1, Actor: actor, Outcome: model.SnookerOutcomePot, BallOnValue: ball, ClientActionId: id, BaseRevision: revision,
		}
		if ball == 1 {
			req.PottedReds = 1
		} else {
			req.BallOnPotted = true
		}
		resp, err := NewSnookerStrokeLogic(matchLogicCtx(recorder), svcCtx).SnookerStroke(req)
		if err != nil {
			t.Fatalf("%s: %v", id, err)
		}
		return resp
	}
	rejected := func(resp *types.SnookerActionResp, revision int64) {
		t.Helper()
		if resp.Success || resp.Message != model.ErrSnookerRedRequired.Error() || resp.ServerRevision != revision {
			t.Fatalf("color without a red must be rejected: %+v", resp)
		}
	}

	rejected(stroke(101, 2, 5, "blue-first", 0), 0)
	if resp := stroke(101, 2, 1, "red", 0); !resp.Success {
		t.Fatalf("red: %+v", resp)
	}
	// 红球是选手2的，选手1不能借它直接记彩球。
	rejected(stroke(202, 1, 5, "blue-other", 1), 1)
	if resp := stroke(101, 2, 5, "blue", 1); !resp.Success || resp.Snapshot.CurrentFrameOpponentScore != 6 || resp.Snapshot.SnookerRedsRemaining != 14 {
		t.Fatalf("color after a red: %+v", resp)
	}
	// 一颗红球只换一颗彩球。
	rejected(stroke(101, 2, 7, "black-again", 2), 2)
}

func TestSnookerStrokeOnlyAwardsOpponentPoints(t *testing.T) {
	for _, tc := range []struct {
		name                string
		refereeID, recorder int64
		outcome             string
		allowed             bool
	}{
		{"self pot", 0, 101, model.SnookerOutcomePot, false},
		{"opponent pot", 0, 202, model.SnookerOutcomePot, true},
		{"self miss", 0, 101, model.SnookerOutcomeNoScore, false},
		{"opponent miss", 0, 202, model.SnookerOutcomeNoScore, true},
		{"self foul", 0, 101, model.SnookerOutcomeFoul, true},
		{"opponent foul", 0, 202, model.SnookerOutcomeFoul, false},
		{"player after takeover", 303, 202, model.SnookerOutcomePot, false},
		{"referee pot", 303, 303, model.SnookerOutcomePot, true},
		{"referee foul", 303, 303, model.SnookerOutcomeFoul, true},
		{"referee miss", 303, 303, model.SnookerOutcomeNoScore, true},
	} {
		t.Run(tc.name, func(t *testing.T) {
			svcCtx := newSnookerActionTestSvc(t)
			seedSnookerActionMatch(t, svcCtx, 1, 3, tc.refereeID)
			req := &types.SnookerStrokeReq{MatchId: 1, Actor: 1, Outcome: tc.outcome, ClientActionId: "first"}
			var want1, want2 int
			switch tc.outcome {
			case model.SnookerOutcomePot:
				req.PottedReds = 1
				want1 = 1
			case model.SnookerOutcomeFoul:
				req.Penalty, req.FoulResolution = 4, model.SnookerFoulIncomingPlays
				want2 = 4
			}
			resp, err := NewSnookerStrokeLogic(matchLogicCtx(tc.recorder), svcCtx).SnookerStroke(req)
			if err != nil || resp == nil || resp.Success != tc.allowed || resp.Accepted != tc.allowed {
				t.Fatalf("unexpected response: %+v, err=%v", resp, err)
			}
			wantActions := 1
			if !tc.allowed {
				wantActions, want1, want2 = 0, 0, 0
			}
			actions, err := svcCtx.MatchModel.ListActiveActions(1)
			if err != nil || len(actions) != wantActions || resp.ServerRevision != int64(wantActions) {
				t.Fatalf("actions=%d revision=%d err=%v", len(actions), resp.ServerRevision, err)
			}
			stored, err := svcCtx.MatchModel.FindById(1)
			if err != nil || stored.CurrentFrameMyScore != want1 || stored.CurrentFrameOpponentScore != want2 {
				t.Fatalf("unexpected stored score: %+v err=%v", stored, err)
			}
		})
	}
}

func TestSnookerLegacyScoringOnlyAwardsOpponentPoints(t *testing.T) {
	for _, tc := range []struct {
		name                string
		refereeID, recorder int64
		foul                bool
		actor               int
		allowed             bool
	}{
		{"player1 self pot", 0, 101, false, 1, false},
		{"player1 opponent pot", 0, 101, false, 2, true},
		{"player2 self pot", 0, 202, false, 2, false},
		{"player2 opponent pot", 0, 202, false, 1, true},
		{"player1 own foul", 0, 101, true, 1, true},
		{"player1 opponent foul", 0, 101, true, 2, false},
		{"player2 own foul", 0, 202, true, 2, true},
		{"player2 opponent foul", 0, 202, true, 1, false},
		{"player after takeover", 303, 101, false, 2, false},
		{"referee pot", 303, 303, false, 1, true},
		{"referee foul", 303, 303, true, 2, true},
	} {
		t.Run(tc.name, func(t *testing.T) {
			svcCtx := newSnookerActionTestSvc(t)
			match := seedSnookerActionMatch(t, svcCtx, 1, 0, tc.refereeID)
			if err := svcCtx.DB.Model(match).Update("snooker_rules_version", model.SnookerRulesVersionLegacy).Error; err != nil {
				t.Fatalf("switch to legacy rules: %v", err)
			}

			var resp *types.MatchScoreResp
			var err error
			points, scorer := 1, tc.actor
			if tc.foul {
				points, scorer = 4, 3-tc.actor
				resp, err = NewMatchFoulLogic(matchLogicCtx(tc.recorder), svcCtx).MatchFoul(&types.MatchFoulReq{
					MatchId: 1, Actor: tc.actor, Score: points, ClientActionId: "first",
				})
			} else {
				resp, err = NewMatchScoreLogic(matchLogicCtx(tc.recorder), svcCtx).MatchScore(&types.MatchScoreReq{
					MatchId: 1, Actor: tc.actor, Score: points, ClientActionId: "first",
				})
			}
			if err != nil || resp.Success != tc.allowed {
				t.Fatalf("unexpected response: %+v err=%v", resp, err)
			}

			var want [3]int
			if tc.allowed {
				want[scorer] = points
			}
			stored, err := svcCtx.MatchModel.FindById(1)
			if err != nil || stored.CurrentFrameMyScore != want[1] || stored.CurrentFrameOpponentScore != want[2] {
				t.Fatalf("unexpected stored score: %+v err=%v", stored, err)
			}
		})
	}
}

func TestSnookerLegacyFrameWinnerMustLeadFrame(t *testing.T) {
	for _, tc := range []struct {
		name           string
		score1, score2 int
		winner         int
		allowed        bool
	}{
		{"trailing player cannot claim the frame", 10, 40, 1, false},
		{"tied frame has no winner", 20, 20, 1, false},
		{"leading player wins the frame", 40, 10, 1, true},
		{"trailing player can settle for the leader", 10, 40, 2, true},
	} {
		t.Run(tc.name, func(t *testing.T) {
			svcCtx := newSnookerActionTestSvc(t)
			match := seedSnookerActionMatch(t, svcCtx, 1, 0, 0)
			if err := svcCtx.DB.Model(match).Updates(map[string]any{
				"snooker_rules_version":        model.SnookerRulesVersionLegacy,
				"current_frame_my_score":       tc.score1,
				"current_frame_opponent_score": tc.score2,
			}).Error; err != nil {
				t.Fatalf("prepare legacy frame: %v", err)
			}
			resp, err := NewEndRoundLogic(matchLogicCtx(101), svcCtx).EndRound(&types.EndRoundReq{
				MatchId: 1, Winner: tc.winner, WinType: "normal", Score: 1, ClientActionId: "end",
			})
			if err != nil || resp.Success != tc.allowed {
				t.Fatalf("unexpected response: %+v err=%v", resp, err)
			}
			var want [3]int
			if tc.allowed {
				want[tc.winner] = 1
			}
			stored, err := svcCtx.MatchModel.FindById(1)
			if err != nil || stored.MyScore != want[1] || stored.OpponentScore != want[2] {
				t.Fatalf("unexpected frame score: %+v err=%v", stored, err)
			}
		})
	}
}

func TestSnookerFrameAwardEndsRoundAndAlternatesStarter(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedSnookerActionMatch(t, svcCtx, 3, 3, 303)
	frameLogic := NewSnookerFrameActionLogic(matchLogicCtx(303), svcCtx)
	resp, err := frameLogic.SnookerFrameAction(&types.SnookerFrameActionReq{
		MatchId:        3,
		Actor:          1,
		Action:         model.SnookerFrameActionAwardFrame,
		Winner:         1,
		Reason:         "裁判判局",
		ClientActionId: "award-frame-1",
		BaseRevision:   0,
	})
	if err != nil || !resp.Success || resp.Snapshot.CurrentFrameStarted || resp.Snapshot.MyScore != 1 || resp.Snapshot.Status != 1 {
		t.Fatalf("award frame failed: resp=%+v err=%v", resp, err)
	}
	rounds, _ := svcCtx.MatchModel.ListCompletedRounds(3)
	if len(rounds) != 1 || rounds[0].Winner == nil || *rounds[0].Winner != 1 || rounds[0].WinType != model.SnookerFrameEndRefereeAward {
		t.Fatalf("unexpected rounds: %+v", rounds)
	}

	nextLogic := NewStartNextRoundLogic(matchLogicCtx(303), svcCtx)
	next, err := nextLogic.StartNextRound(&types.StartNextRoundReq{MatchId: 3, ClientActionId: "round-2", BaseRevision: 1})
	if err != nil || !next.Success || !next.Snapshot.CurrentFrameStarted || next.Snapshot.SnookerStriker != 2 || next.Snapshot.StartingActor != 1 {
		t.Fatalf("start round 2 failed: resp=%+v err=%v", next, err)
	}
}

func TestSnookerPlayerConcedesFrameDirectlyOnceOverScored(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedSnookerActionMatch(t, svcCtx, 31, 3, 0)
	revision := int64(0)
	concede := func(userID int64, actor int, id string) *types.SnookerActionResp {
		resp, err := NewSnookerFrameActionLogic(matchLogicCtx(userID), svcCtx).SnookerFrameAction(&types.SnookerFrameActionReq{
			MatchId: 31, Actor: actor, Action: model.SnookerFrameActionConcedeFrame, ClientActionId: id, BaseRevision: revision,
		})
		if err != nil || resp == nil {
			t.Fatalf("%s: resp=%+v err=%v", id, resp, err)
		}
		return resp
	}
	if early := concede(101, 1, "too-early"); early.Success {
		t.Fatal("还没有超分时不能认输本局")
	}
	// 选手1 记录对手打进 15 红 15 黑，共 120 分，台面只剩 27 分。
	for i := 0; i < 30; i++ {
		req := &types.SnookerStrokeReq{MatchId: 31, Actor: 2, Outcome: model.SnookerOutcomePot, BallOnValue: 1, PottedReds: 1}
		if i%2 == 1 {
			req.BallOnValue, req.PottedReds, req.BallOnPotted = 7, 0, true
		}
		req.ClientActionId, req.BaseRevision = fmt.Sprintf("pot-%d", i), revision
		resp, err := NewSnookerStrokeLogic(matchLogicCtx(101), svcCtx).SnookerStroke(req)
		if err != nil || !resp.Success {
			t.Fatalf("pot %d: resp=%+v err=%v", i, resp, err)
		}
		revision = resp.ServerRevision
	}
	if forged := concede(202, 1, "forged"); forged.Success {
		t.Fatal("不能替对方认输")
	}
	if leading := concede(202, 2, "leading"); leading.Success {
		t.Fatal("领先方不能认输本局")
	}
	resp := concede(101, 1, "concede")
	if !resp.Success || resp.Snapshot.CurrentFrameStarted || resp.Snapshot.MyScore != 0 || resp.Snapshot.OpponentScore != 1 || resp.Snapshot.Status != 1 {
		t.Fatalf("concede frame failed: %+v", resp)
	}
	rounds, _ := svcCtx.MatchModel.ListCompletedRounds(31)
	if len(rounds) != 1 || rounds[0].Winner == nil || *rounds[0].Winner != 2 || rounds[0].WinType != model.SnookerFrameEndConcession || rounds[0].OpponentScore != 120 {
		t.Fatalf("unexpected rounds: %+v", rounds)
	}

	undo, err := NewMatchUndoLogic(matchLogicCtx(101), svcCtx).MatchUndo(&types.MatchUndoReq{MatchId: 31, ClientActionId: "undo-concede", BaseRevision: resp.ServerRevision})
	if err != nil || !undo.Success || !undo.CurrentFrameStarted || undo.OpponentScore != 0 || undo.CurrentFrameOpponentScore != 120 {
		t.Fatalf("误点认输后应能撤销: resp=%+v err=%v", undo, err)
	}
}

func TestSnookerBestOfOneAutoCompletesMatch(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedSnookerActionMatch(t, svcCtx, 4, 1, 303)
	logic := NewSnookerFrameActionLogic(matchLogicCtx(303), svcCtx)
	resp, err := logic.SnookerFrameAction(&types.SnookerFrameActionReq{
		MatchId:        4,
		Actor:          1,
		Action:         model.SnookerFrameActionAwardFrame,
		Winner:         1,
		Reason:         "裁判判局",
		ClientActionId: "award-match",
		BaseRevision:   0,
	})
	if err != nil || !resp.Success || resp.Snapshot.Status != 2 || resp.Snapshot.MyScore != 1 || resp.ServerRevision != 2 {
		t.Fatalf("auto finish failed: resp=%+v err=%v", resp, err)
	}
	stored, _ := svcCtx.MatchModel.FindById(4)
	if stored.Status != 2 || stored.Result == nil || *stored.Result != 1 || stored.EndTime == nil {
		t.Fatalf("unexpected completed match: %+v", stored)
	}
	if next, _ := NewStartNextRoundLogic(matchLogicCtx(303), svcCtx).StartNextRound(&types.StartNextRoundReq{MatchId: 4, ClientActionId: "too-late", BaseRevision: 2}); next.Success {
		t.Fatalf("completed match should reject next round: %+v", next)
	}

	if err := svcCtx.DB.Model(&model.Match{}).Where("id = ?", 4).Update("achievement_synced_at", nil).Error; err != nil {
		t.Fatalf("clear achievement sync marker: %v", err)
	}
	replayed, err := logic.SnookerFrameAction(&types.SnookerFrameActionReq{
		MatchId:        4,
		Actor:          1,
		Action:         model.SnookerFrameActionAwardFrame,
		Winner:         1,
		Reason:         "裁判判局",
		ClientActionId: "award-match",
		BaseRevision:   0,
	})
	if err != nil || !replayed.Success || !replayed.Accepted {
		t.Fatalf("completed action replay failed: resp=%+v err=%v", replayed, err)
	}
	stored, _ = svcCtx.MatchModel.FindById(4)
	if stored.AchievementSyncedAt == nil {
		t.Fatal("completed action replay should reconcile post-commit achievement sync")
	}
}

func TestSnookerV2GenericScoreAndFinishAreRejected(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedSnookerActionMatch(t, svcCtx, 5, 3, 0)
	score, _ := NewMatchScoreLogic(matchLogicCtx(101), svcCtx).MatchScore(&types.MatchScoreReq{
		MatchId: 5, Actor: 1, Score: 147, ClientActionId: "legacy-score", BaseRevision: 0,
	})
	if score.Success || score.Snapshot.SnookerRulesVersion != model.SnookerRulesVersionWPBSA {
		t.Fatalf("generic score should be rejected: %+v", score)
	}
	finish, _ := NewFinishMatchLogic(matchLogicCtx(101), svcCtx).FinishMatch(&types.FinishMatchReq{
		MatchId: 5, ClientActionId: "legacy-finish", BaseRevision: 0,
	})
	if finish.Success || finish.ServerRevision != 0 {
		t.Fatalf("generic finish should be rejected: %+v", finish)
	}
}

func TestSnookerV2UndoReplaysStrokeState(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedSnookerActionMatch(t, svcCtx, 6, 3, 0)
	strokeLogic := NewSnookerStrokeLogic(matchLogicCtx(202), svcCtx)
	if resp, _ := strokeLogic.SnookerStroke(&types.SnookerStrokeReq{
		MatchId: 6, Actor: 1, Outcome: model.SnookerOutcomePot, PottedReds: 1, ClientActionId: "undo-red", BaseRevision: 0,
	}); !resp.Success {
		t.Fatalf("seed stroke failed: %+v", resp)
	}
	undo, err := NewMatchUndoLogic(matchLogicCtx(202), svcCtx).MatchUndo(&types.MatchUndoReq{
		MatchId: 6, ClientActionId: "undo-action", BaseRevision: 1,
	})
	if err != nil || !undo.Success || undo.Snapshot.SnookerBallOn != model.SnookerBallRed || undo.Snapshot.SnookerRedsRemaining != 15 ||
		undo.Snapshot.SnookerVisitNo != 1 || undo.Snapshot.CurrentFrameOpponentScore != 0 {
		t.Fatalf("undo failed: resp=%+v err=%v", undo, err)
	}
}

func TestSnookerV2UndoFrameEndingActionDeletesRound(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedSnookerActionMatch(t, svcCtx, 7, 3, 303)
	frameLogic := NewSnookerFrameActionLogic(matchLogicCtx(303), svcCtx)
	if resp, _ := frameLogic.SnookerFrameAction(&types.SnookerFrameActionReq{
		MatchId: 7, Actor: 1, Action: model.SnookerFrameActionAwardFrame, Winner: 1, Reason: "判局", ClientActionId: "end-round", BaseRevision: 0,
	}); !resp.Success {
		t.Fatalf("seed frame end failed: %+v", resp)
	}
	undo, err := NewMatchUndoLogic(matchLogicCtx(303), svcCtx).MatchUndo(&types.MatchUndoReq{
		MatchId: 7, ClientActionId: "undo-round", BaseRevision: 1,
	})
	if err != nil || !undo.Success || !undo.Snapshot.CurrentFrameStarted || undo.Snapshot.MyScore != 0 || undo.Snapshot.SnookerStriker != 1 {
		t.Fatalf("undo round failed: resp=%+v err=%v", undo, err)
	}
	rounds, _ := svcCtx.MatchModel.ListCompletedRounds(7)
	if len(rounds) != 0 {
		t.Fatalf("round should be deleted: %+v", rounds)
	}
}

func seedFreeSnookerMatchWithFrames(t *testing.T, svcCtx *svc.ServiceContext, id int64, refereeID int64, player1Frames, player2Frames int) {
	t.Helper()
	match := seedSnookerActionMatch(t, svcCtx, id, 0, refereeID)
	match.SnookerFormat = model.SnookerFormatFree
	match.MyScore = player1Frames
	match.OpponentScore = player2Frames
	if err := svcCtx.DB.Save(match).Error; err != nil {
		t.Fatalf("seed free format: %v", err)
	}
	for roundNo := 1; roundNo <= player1Frames+player2Frames; roundNo++ {
		winner := 1
		if roundNo > player1Frames {
			winner = 2
		}
		if err := svcCtx.DB.Create(&model.MatchRound{MatchId: id, RoundNo: roundNo, Winner: &winner, WinType: model.SnookerFrameEndClearance}).Error; err != nil {
			t.Fatalf("seed round %d: %v", roundNo, err)
		}
	}
}

func TestSnookerFreeFormatMatchConcessionAwardsAcceptingPlayer(t *testing.T) {
	for _, testCase := range []struct {
		name          string
		player1Frames int
		player2Frames int
	}{
		{name: "领先方认输不得反成胜方", player1Frames: 2, player2Frames: 0},
		{name: "认输后局分持平不得记为平局", player1Frames: 1, player2Frames: 0},
	} {
		t.Run(testCase.name, func(t *testing.T) {
			svcCtx := newSnookerActionTestSvc(t)
			seedFreeSnookerMatchWithFrames(t, svcCtx, 21, 0, testCase.player1Frames, testCase.player2Frames)
			offer, _ := NewSnookerFrameActionLogic(matchLogicCtx(101), svcCtx).SnookerFrameAction(&types.SnookerFrameActionReq{
				MatchId: 21, Actor: 1, Action: model.SnookerFrameActionOfferConcession, Scope: model.SnookerConcessionScopeMatch,
				ClientActionId: "offer-match", BaseRevision: 0,
			})
			if offer == nil || !offer.Success {
				t.Fatalf("offer match concession failed: %+v", offer)
			}
			accept, _ := NewSnookerFrameActionLogic(matchLogicCtx(202), svcCtx).SnookerFrameAction(&types.SnookerFrameActionReq{
				MatchId: 21, Actor: 2, Action: model.SnookerFrameActionAcceptConcession,
				ClientActionId: "accept-match", BaseRevision: offer.ServerRevision,
			})
			if accept == nil || !accept.Success || accept.Snapshot.Status != 2 {
				t.Fatalf("accept match concession failed: %+v", accept)
			}

			stored, _ := svcCtx.MatchModel.FindById(21)
			if stored.Result == nil || *stored.Result != 2 {
				t.Fatalf("conceding player1 must lose: result=%v", stored.Result)
			}
			if stored.MyScore != testCase.player1Frames || stored.OpponentScore != testCase.player2Frames+1 {
				t.Fatalf("free format must keep real frame scores: %d:%d", stored.MyScore, stored.OpponentScore)
			}
		})
	}
}

func TestSnookerFreeFormatRefereeMatchAwardUsesAwardedWinner(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedFreeSnookerMatchWithFrames(t, svcCtx, 22, 303, 2, 0)
	resp, _ := NewSnookerFrameActionLogic(matchLogicCtx(303), svcCtx).SnookerFrameAction(&types.SnookerFrameActionReq{
		MatchId: 22, Actor: 2, Action: model.SnookerFrameActionAwardFrame, Winner: 2, Scope: model.SnookerConcessionScopeMatch,
		Reason: "裁判判整场负", ClientActionId: "award-match", BaseRevision: 0,
	})
	if resp == nil || !resp.Success || resp.Snapshot.Status != 2 {
		t.Fatalf("referee match award failed: %+v", resp)
	}
	stored, _ := svcCtx.MatchModel.FindById(22)
	if stored.Result == nil || *stored.Result != 2 || stored.MyScore != 2 || stored.OpponentScore != 1 {
		t.Fatalf("referee match award must settle for player2 without faking frames: result=%v score=%d:%d", stored.Result, stored.MyScore, stored.OpponentScore)
	}
}

func TestSnookerFinalFrameSnapshotKeepsEndedFrameState(t *testing.T) {
	svcCtx := newSnookerActionTestSvc(t)
	seedFreeSnookerMatchWithFrames(t, svcCtx, 23, 0, 1, 1)
	offer, _ := NewSnookerFrameActionLogic(matchLogicCtx(101), svcCtx).SnookerFrameAction(&types.SnookerFrameActionReq{
		MatchId: 23, Actor: 1, Action: model.SnookerFrameActionOfferConcession, Scope: model.SnookerConcessionScopeMatch,
		ClientActionId: "offer-match", BaseRevision: 0,
	})
	accept, _ := NewSnookerFrameActionLogic(matchLogicCtx(202), svcCtx).SnookerFrameAction(&types.SnookerFrameActionReq{
		MatchId: 23, Actor: 2, Action: model.SnookerFrameActionAcceptConcession,
		ClientActionId: "accept-match", BaseRevision: offer.ServerRevision,
	})
	if accept == nil || !accept.Success || accept.Snapshot.Status != 2 {
		t.Fatalf("finish by concession failed: %+v", accept)
	}
	if accept.Snapshot.SnookerPhase != model.SnookerPhaseEnded || accept.Snapshot.SnookerFrameEndReason != model.SnookerFrameEndMatchConcession {
		t.Fatalf("final snapshot must describe the ended frame: %+v", accept.Snapshot)
	}

	// round_end 广播复用该状态：胜方与局号必须对应刚结束的第3局。
	stored, _ := svcCtx.MatchModel.FindById(23)
	view, err := loadMatchWriteState(svcCtx, 202, stored)
	if err != nil {
		t.Fatalf("load final write state: %v", err)
	}
	if view.SnookerState.RoundNo != 3 || !view.SnookerState.FrameEnded || view.SnookerState.FrameWinner != 2 {
		t.Fatalf("unexpected final frame state: %+v", view.SnookerState)
	}
}
