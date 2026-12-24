package match

import (
	"fmt"
	"testing"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/ranking"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
)

func concedeMatch(t *testing.T, svcCtx *svc.ServiceContext, userID, matchID int64, actor int, clientActionID string, baseRevision int64) *types.FinishMatchResp {
	t.Helper()
	resp, err := NewConcedeMatchLogic(matchLogicCtx(userID), svcCtx).ConcedeMatch(&types.ConcedeMatchReq{
		MatchId: matchID, Actor: actor, ClientActionId: clientActionID, BaseRevision: baseRevision,
	})
	if err != nil || resp == nil {
		t.Fatalf("concede match %d: resp=%+v err=%v", matchID, resp, err)
	}
	return resp
}

// seedRaceMatch 准备一场抢 7，并按胜方顺序逐局记录。
func seedRaceMatch(t *testing.T, svcCtx *svc.ServiceContext, id int64, winners []int, mutate func(*model.Match)) *model.Match {
	t.Helper()
	match := seedPoolFormatMatch(t, svcCtx, id, func(match *model.Match) {
		match.MatchFormat = model.MatchFormatRaceTo
		match.TargetWins = 7
		if mutate != nil {
			mutate(match)
		}
	})
	for index, winner := range winners {
		recorder := poolRoundRecorder(winner)
		if match.RefereeUserId != nil {
			recorder = *match.RefereeUserId
		}
		if resp := endPoolRound(t, svcCtx, match.Id, recorder, winner, "normal", 1, fmt.Sprintf("seed-round-%d-%d", id, index)); !resp.Success {
			t.Fatalf("seed round %d: %+v", index+1, resp)
		}
	}
	stored, err := svcCtx.MatchModel.FindById(match.Id)
	if err != nil || stored == nil {
		t.Fatalf("reload seeded match: %v", err)
	}
	return stored
}

func TestConcedeMatchSettlesFullRaceForOpponent(t *testing.T) {
	cases := []struct {
		name          string
		gameType      int
		winners       []int
		userID        int64
		actor         int
		myScore       int // 提交者视角
		opponentScore int
		player1Score  int
		player2Score  int
		result        int
	}{
		{name: "trailing creator", gameType: 3, winners: []int{1, 2, 2, 1, 2, 1, 2}, userID: 101, actor: 1, myScore: 3, opponentScore: 7, player1Score: 3, player2Score: 7, result: 2},
		{name: "leading creator still loses", gameType: 4, winners: []int{1, 1, 1, 1, 1, 1, 2, 2}, userID: 101, actor: 1, myScore: 6, opponentScore: 7, player1Score: 6, player2Score: 7, result: 2},
		{name: "opponent before the first frame", gameType: 3, userID: 202, actor: 2, myScore: 0, opponentScore: 7, player1Score: 7, player2Score: 0, result: 1},
	}
	for index, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			svcCtx := newPoolMatchFormatTestSvc(t)
			match := seedRaceMatch(t, svcCtx, int64(860+index), tc.winners, func(match *model.Match) { match.GameType = tc.gameType })

			resp := concedeMatch(t, svcCtx, tc.userID, match.Id, tc.actor, "give-up", match.SyncRevision)
			if !resp.Success || !resp.Accepted || resp.Snapshot.Status != 2 || resp.ClientActionId != "give-up" ||
				resp.MyScore != tc.myScore || resp.OpponentScore != tc.opponentScore || resp.Result != tc.result {
				t.Fatalf("concession should settle at once: %+v", resp)
			}
			stored, err := svcCtx.MatchModel.FindById(match.Id)
			if err != nil || stored == nil || stored.Status != 2 || stored.Result == nil || *stored.Result != tc.result ||
				stored.MyScore != tc.player1Score || stored.OpponentScore != tc.player2Score ||
				stored.CompletedByUserId == nil || *stored.CompletedByUserId != tc.userID || stored.CompletionSource != model.CompletionSourcePlayerDirect {
				t.Fatalf("stored match: %+v err=%v", stored, err)
			}

			rounds, err := svcCtx.MatchModel.ListCompletedRounds(match.Id)
			if err != nil || len(rounds) != len(tc.winners)+1 {
				t.Fatalf("the frame being played must be recorded as conceded: %+v err=%v", rounds, err)
			}
			last := rounds[len(rounds)-1]
			if last.RoundNo != len(tc.winners)+1 || last.WinType != "match_concession" || last.Winner == nil || *last.Winner != 3-tc.actor ||
				last.MyScore != tc.player1Score || last.OpponentScore != tc.player2Score {
				t.Fatalf("conceded frame: %+v", last)
			}

			for _, viewer := range []int64{101, 202} {
				detail, err := NewGetMatchDetailLogic(matchLogicCtx(viewer), svcCtx).GetMatchDetail(&types.GetMatchDetailReq{MatchId: match.Id})
				if err != nil || !detail.Success || detail.Match.SnookerFrameEndReason != "match_concession" {
					t.Fatalf("viewer %d must see why the match ended: %+v err=%v", viewer, detail.Match.SnookerFrameEndReason, err)
				}
			}
			replay := logicx.BuildMatchReplay(logicx.MatchReplayInput{Match: stored, Rounds: rounds, ViewerActor: 1})
			stats := replay.Summary.WinTypeStats
			if len(stats) == 0 || stats[len(stats)-1].Label != "整场认输" {
				t.Fatalf("replay must name the conceded frame: %+v", stats)
			}
		})
	}
}

func TestConcedeMatchReplayIsIdempotent(t *testing.T) {
	svcCtx := newPoolMatchFormatTestSvc(t)
	match := seedRaceMatch(t, svcCtx, 870, []int{1, 2}, nil)

	first := concedeMatch(t, svcCtx, 101, match.Id, 1, "give-up", match.SyncRevision)
	settled := loadPoolRoundMatchState(t, svcCtx, match.Id)
	replay := concedeMatch(t, svcCtx, 101, match.Id, 1, "give-up", match.SyncRevision)
	if !first.Success || !replay.Success || !replay.Accepted || replay.Result != first.Result || replay.ServerRevision != first.ServerRevision ||
		replay.MyScore != 1 || replay.OpponentScore != 7 {
		t.Fatalf("replay must return the committed result: first=%+v replay=%+v", first, replay)
	}
	if after := loadPoolRoundMatchState(t, svcCtx, match.Id); after != settled {
		t.Fatalf("replay must not write again: before=%+v after=%+v", settled, after)
	}
	// 同一操作编号换成另一方认输，或结束后再次认输，都不能改动结果。
	for name, resp := range map[string]*types.FinishMatchResp{
		"reused id":     concedeMatch(t, svcCtx, 202, match.Id, 2, "give-up", match.SyncRevision),
		"already ended": concedeMatch(t, svcCtx, 202, match.Id, 2, "give-up-late", settled.Revision),
	} {
		if resp.Success || resp.Accepted || resp.Message == "" {
			t.Fatalf("%s must be rejected: %+v", name, resp)
		}
	}
	if after := loadPoolRoundMatchState(t, svcCtx, match.Id); after != settled {
		t.Fatalf("rejected requests must not write: before=%+v after=%+v", settled, after)
	}
}

func TestConcedeMatchRejectsInvalidRequests(t *testing.T) {
	cases := []struct {
		name     string
		userID   int64
		actor    int
		revision int64 // 相对当前版本的偏移
		message  string
		mutate   func(*model.Match)
	}{
		{name: "for the opponent", userID: 101, actor: 2},
		{name: "unknown side", userID: 101, actor: 0, message: "认输方只能是选手1或选手2"},
		{name: "outsider", userID: 909, actor: 1},
		{name: "stale revision", userID: 101, actor: 1, revision: -1},
		{name: "free format", userID: 101, actor: 1, mutate: func(match *model.Match) { match.MatchFormat, match.TargetWins = model.MatchFormatFree, 0 }},
		{name: "legacy format", userID: 101, actor: 1, mutate: func(match *model.Match) { match.MatchFormat, match.TargetWins = model.MatchFormatLegacy, 0 }},
		{name: "nine-ball chasing", userID: 101, actor: 1, mutate: func(match *model.Match) {
			match.GameType, match.MatchFormat, match.TargetWins = 2, "", 0
		}},
		{name: "cancelled", userID: 101, actor: 1, mutate: func(match *model.Match) { match.Status = 3 }},
		{name: "waiting for finish confirmation", userID: 202, actor: 2, message: errMatchFinishPending.Error(), mutate: func(match *model.Match) {
			match.MyScore, match.FinishState, match.FinishRequestedBy = 7, model.FinishStatePendingConfirmation, int64Ref(101)
		}},
		{name: "disputed after reaching the target", userID: 101, actor: 1, mutate: func(match *model.Match) { match.MyScore = 7 }},
		{name: "player while a referee records", userID: 101, actor: 1, mutate: func(match *model.Match) { match.RefereeUserId = int64Ref(303) }},
	}
	for index, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			svcCtx := newPoolMatchFormatTestSvc(t)
			match := seedPoolFormatMatch(t, svcCtx, int64(880+index), func(match *model.Match) {
				match.MatchFormat, match.TargetWins, match.SyncRevision = model.MatchFormatRaceTo, 7, 5
				if tc.mutate != nil {
					tc.mutate(match)
				}
			})
			before := loadPoolRoundMatchState(t, svcCtx, match.Id)
			resp := concedeMatch(t, svcCtx, tc.userID, match.Id, tc.actor, "rejected", before.Revision+tc.revision)
			if resp.Success || resp.Accepted || resp.Message == "" || (tc.message != "" && resp.Message != tc.message) {
				t.Fatalf("must be rejected with a reason: %+v", resp)
			}
			if after := loadPoolRoundMatchState(t, svcCtx, match.Id); after != before {
				t.Fatalf("rejected concession must not write: before=%+v after=%+v", before, after)
			}
			if tc.userID == 909 && resp.Snapshot.MatchId != 0 {
				t.Fatalf("outsiders must not receive the match snapshot: %+v", resp.Snapshot)
			}
		})
	}
}

func TestConcedeMatchRefereeRecordsEitherPlayer(t *testing.T) {
	for actor := 1; actor <= 2; actor++ {
		t.Run(fmt.Sprintf("player%d", actor), func(t *testing.T) {
			svcCtx := newPoolMatchFormatTestSvc(t)
			match := seedRaceMatch(t, svcCtx, 900, []int{1, 2, 1}, func(match *model.Match) {
				match.MatchMode = model.MatchModeRanked
				match.RefereeUserId = int64Ref(303)
			})
			resp := concedeMatch(t, svcCtx, 303, match.Id, actor, "referee-give-up", match.SyncRevision)
			if !resp.Success || resp.Result != 3-actor {
				t.Fatalf("referee should record the give-up: %+v", resp)
			}
			stored, err := svcCtx.MatchModel.FindById(match.Id)
			if err != nil || stored.CompletionSource != model.CompletionSourceReferee || stored.CompletedByUserId == nil || *stored.CompletedByUserId != 303 {
				t.Fatalf("completion must be credited to the referee: %+v err=%v", stored, err)
			}
		})
	}
}

// 排位认输不走 30 秒确认，并按完整的抢 N 计分，不因提前结束少扣分。
func TestConcedeRankedMatchCountsFullRace(t *testing.T) {
	svcCtx, matchID := newRatingV2FinishFixture(t, 0)
	if err := svcCtx.DB.Model(&model.Match{}).Where("id = ?", matchID).Updates(map[string]any{
		"my_score": 1, "opponent_score": 2, "finish_confirmation_required": true,
	}).Error; err != nil {
		t.Fatalf("set the score to 1:2: %v", err)
	}
	if err := svcCtx.DB.Where("match_id = ? AND round_no > 3", matchID).Delete(&model.MatchRound{}).Error; err != nil {
		t.Fatalf("keep three frames: %v", err)
	}

	resp, err := NewConcedeMatchLogic(finishReputationCtx(1001), svcCtx).ConcedeMatch(&types.ConcedeMatchReq{
		MatchId: matchID, Actor: 1, ClientActionId: "ranked-give-up",
	})
	if err != nil || !resp.Success || resp.Snapshot.Status != 2 || resp.MyScore != 1 || resp.OpponentScore != 5 {
		t.Fatalf("ranked concession should settle at once: resp=%+v err=%v", resp, err)
	}
	want1, want2 := ranking.Settle(ranking.Input{
		Player1:          ranking.PlayerState{Rating: 1400, RatedMatches: 12},
		Player2:          ranking.PlayerState{Rating: ranking.InitialRating, RatedMatches: 0},
		Player1Won:       false,
		RaceLength:       5,
		DailyPositiveCap: ranking.DefaultDailyPositiveCap,
	})
	if player1, player2 := findRanking(t, svcCtx, 1001), findRanking(t, svcCtx, 2002); player1.RankScore != want1.After || player2.RankScore != want2.After {
		t.Fatalf("points must follow the full race: %d/%d want %d/%d", player1.RankScore, player2.RankScore, want1.After, want2.After)
	}
}

// 认输的那一局不能凑够「5 局且用时过短」，否则提前离场会误扣双方信誉分；0:0 就认输仍计入同对手高频对局。
func TestConcedeMatchReputationPenalty(t *testing.T) {
	for _, tc := range []struct {
		name     string
		winners  []int
		previous int // 半小时内与同一对手已完成的场数
		logs     int64
	}{
		{name: "four played frames", winners: []int{1, 2, 1, 2}, logs: 0},
		{name: "five played frames", winners: []int{1, 2, 1, 2, 1}, logs: 1},
		{name: "fourth match, no frame played", previous: 3, logs: 0},
		{name: "fifth match, no frame played", previous: 4, logs: 1},
	} {
		t.Run(tc.name, func(t *testing.T) {
			svcCtx := newPoolMatchFormatTestSvc(t)
			for index := 0; index < tc.previous; index++ {
				endTime := time.Now().Add(-time.Duration(5*(index+1)) * time.Minute)
				seedPoolFormatMatch(t, svcCtx, int64(920+index), func(match *model.Match) {
					match.MatchMode, match.Status, match.Result, match.EndTime = model.MatchModeRanked, 2, intPtr(2), &endTime
				})
			}
			match := seedRaceMatch(t, svcCtx, 910, tc.winners, func(match *model.Match) {
				match.MatchMode = model.MatchModeRanked
				match.MatchTime = time.Now().Add(-10 * time.Minute)
			})
			if resp := concedeMatch(t, svcCtx, 101, match.Id, 1, "leave-early", match.SyncRevision); !resp.Success {
				t.Fatalf("concede: %+v", resp)
			}
			for _, userID := range []int64{101, 202} {
				if got := countUserReputationLogs(t, svcCtx, userID, match.Id); got != tc.logs {
					t.Fatalf("user %d reputation logs = %d, want %d", userID, got, tc.logs)
				}
			}
		})
	}
}

// 斯诺克的整场认输也写同一个取值，不能按中八/美九处理。
func TestPoolMatchConcededOnlyCoversPoolGames(t *testing.T) {
	conceded := []model.MatchRound{{WinType: "normal"}, {WinType: model.SnookerFrameEndMatchConcession}}
	for gameType, want := range map[int]bool{1: false, 2: false, 3: true, 4: true} {
		if got := poolMatchConceded(&model.Match{GameType: gameType}, conceded); got != want {
			t.Fatalf("game type %d: conceded = %v, want %v", gameType, got, want)
		}
	}
	if poolMatchConceded(&model.Match{GameType: 3}, conceded[:1]) || poolMatchConceded(&model.Match{GameType: 3}, nil) {
		t.Fatal("a match that was played out is not conceded")
	}
}
