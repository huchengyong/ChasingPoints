package match

import (
	"context"
	"testing"
	"time"

	"chasing_points/internal/config"
	"chasing_points/internal/model"
	"chasing_points/internal/pkg/matchinvite"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	miniredis "github.com/alicebob/miniredis/v2"
	"github.com/redis/go-redis/v9"
	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func newMatchLogicTestSvc(t *testing.T) *svc.ServiceContext {
	t.Helper()

	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite db: %v", err)
	}
	if err := db.AutoMigrate(&model.User{}, &model.Match{}, &model.Friend{}, &model.MatchParticipantResult{}, &model.UserOpponentStats{}); err != nil {
		t.Fatalf("prepare match logic schema: %v", err)
	}

	mr := miniredis.RunT(t)

	return &svc.ServiceContext{
		DB:                   db,
		UserModel:            model.NewUserModel(db),
		MatchModel:           model.NewMatchModel(db),
		CompetitiveReadModel: model.NewCompetitiveReadModel(db),
		FriendModel:          model.NewFriendModel(db),
		Config:               config.Config{CompetitiveReadModel: config.CompetitiveReadModelConfig{ReadMode: "enabled"}},
		MatchInviteCodeStore: matchinvite.NewCodeStore(redis.NewClient(&redis.Options{Addr: mr.Addr()})),
	}
}

func matchLogicCtx(userID int64) context.Context {
	return context.WithValue(context.Background(), "user_id", userID)
}

func seedMatchLogicUser(t *testing.T, svcCtx *svc.ServiceContext, id int64, nickname string) {
	t.Helper()

	if err := svcCtx.UserModel.Create(&model.User{
		Id:       id,
		Nickname: nickname,
		Status:   1,
	}); err != nil {
		t.Fatalf("create user %d: %v", id, err)
	}
}

func seedMatchLogicRecord(t *testing.T, svcCtx *svc.ServiceContext, match *model.Match) {
	t.Helper()

	if err := svcCtx.MatchModel.Create(match); err != nil {
		t.Fatalf("create match %d: %v", match.Id, err)
	}
}

func seedTargetH2HFixtures(t *testing.T, svcCtx *svc.ServiceContext) {
	t.Helper()

	seedMatchLogicUser(t, svcCtx, 101, "查看者")
	seedMatchLogicUser(t, svcCtx, 202, "好友")
	seedMatchLogicUser(t, svcCtx, 303, "我的对手")
	seedMatchLogicUser(t, svcCtx, 404, "好友对手")
	seedMatchLogicUser(t, svcCtx, 909, "陌生人")

	if err := svcCtx.FriendModel.AddFriend(101, 202); err != nil {
		t.Fatalf("seed friendship: %v", err)
	}

	win := 1
	viewerOpponentID := int64(303)
	friendID := int64(202)
	friendOpponentID := int64(404)

	seedMatchLogicRecord(t, svcCtx, &model.Match{
		Id:            1,
		UserId:        101,
		OpponentId:    &viewerOpponentID,
		OpponentName:  "我的对手",
		GameType:      3,
		MyScore:       7,
		OpponentScore: 5,
		Status:        2,
		Result:        &win,
		MatchTime:     time.Date(2026, 3, 30, 10, 0, 0, 0, time.UTC).Local(),
	})

	seedMatchLogicRecord(t, svcCtx, &model.Match{
		Id:            11,
		UserId:        202,
		OpponentId:    &friendOpponentID,
		OpponentName:  "好友对手",
		GameType:      3,
		MyScore:       9,
		OpponentScore: 7,
		Status:        2,
		Result:        &win,
		MatchTime:     time.Date(2026, 3, 30, 11, 0, 0, 0, time.UTC).Local(),
	})
	seedMatchLogicRecord(t, svcCtx, &model.Match{
		Id:            12,
		UserId:        404,
		OpponentId:    &friendID,
		OpponentName:  "好友",
		GameType:      3,
		MyScore:       9,
		OpponentScore: 8,
		Status:        2,
		Result:        &win,
		MatchTime:     time.Date(2026, 3, 31, 11, 0, 0, 0, time.UTC).Local(),
	})
	match1At := time.Date(2026, 3, 30, 10, 0, 0, 0, time.UTC).Local()
	match11At := time.Date(2026, 3, 30, 11, 0, 0, 0, time.UTC).Local()
	match12At := time.Date(2026, 3, 31, 11, 0, 0, 0, time.UTC).Local()
	if err := svcCtx.DB.Create(&[]model.MatchParticipantResult{
		{MatchId: 1, UserId: 101, OpponentUserId: 303, OpponentNameKey: "user:303", OpponentName: "我的对手", GameType: 3, MatchMode: model.MatchModeRanked, Result: 1, MyScore: 7, OpponentScore: 5, CompletedAt: match1At},
		{MatchId: 11, UserId: 202, OpponentUserId: 404, OpponentNameKey: "user:404", OpponentName: "好友对手", GameType: 3, MatchMode: model.MatchModeRanked, Result: 1, MyScore: 9, OpponentScore: 7, CompletedAt: match11At},
		{MatchId: 12, UserId: 202, OpponentUserId: 404, OpponentNameKey: "user:404", OpponentName: "好友对手", GameType: 3, MatchMode: model.MatchModeRanked, Result: 2, MyScore: 8, OpponentScore: 9, CompletedAt: match12At},
	}).Error; err != nil {
		t.Fatalf("seed participant projections: %v", err)
	}
	if err := svcCtx.DB.Create(&[]model.UserOpponentStats{
		{UserId: 101, OpponentUserId: 303, OpponentNameKey: "user:303", GameType: 0, TotalMatches: 1, Wins: 1, ScoreDiffSum: 2, CurrentWinStreak: 1, MaxWinStreak: 1},
		{UserId: 202, OpponentUserId: 404, OpponentNameKey: "user:404", GameType: 0, TotalMatches: 2, Wins: 1, Losses: 1, ScoreDiffSum: 1, MaxWinStreak: 1},
	}).Error; err != nil {
		t.Fatalf("seed h2h snapshots: %v", err)
	}
}

func TestGetH2HStatsUsesCurrentUserByDefault(t *testing.T) {
	svcCtx := newMatchLogicTestSvc(t)
	seedTargetH2HFixtures(t, svcCtx)

	logic := NewGetH2HStatsLogic(matchLogicCtx(101), svcCtx)
	resp, err := logic.GetH2HStats(&types.H2HStatsReq{
		OpponentId: 303,
	})
	if err != nil {
		t.Fatalf("get h2h stats: %v", err)
	}
	if !resp.Success || resp.Stats == nil {
		t.Fatalf("expected success response, got %#v", resp)
	}
	if resp.Stats.TotalMatches != 1 || resp.Stats.MyWins != 1 || resp.Stats.OpponentWins != 0 {
		t.Fatalf("unexpected default stats response: %#v", resp)
	}
}

func TestGetH2HStatsAllowsViewingFriendTargetUser(t *testing.T) {
	svcCtx := newMatchLogicTestSvc(t)
	seedTargetH2HFixtures(t, svcCtx)

	logic := NewGetH2HStatsLogic(matchLogicCtx(101), svcCtx)
	resp, err := logic.GetH2HStats(&types.H2HStatsReq{
		TargetUserId: 202,
		OpponentId:   404,
	})
	if err != nil {
		t.Fatalf("get friend target h2h stats: %v", err)
	}
	if !resp.Success || resp.Stats == nil {
		t.Fatalf("expected success response, got %#v", resp)
	}
	if resp.Opponent == nil || resp.Opponent.Id != 404 || resp.Opponent.Name != "好友对手" {
		t.Fatalf("unexpected opponent response: %#v", resp.Opponent)
	}
	if resp.Stats.TotalMatches != 2 || resp.Stats.MyWins != 1 || resp.Stats.OpponentWins != 1 {
		t.Fatalf("unexpected friend target stats response: %#v", resp)
	}
}

func TestGetH2HStatsRejectsNonFriendTargetUser(t *testing.T) {
	svcCtx := newMatchLogicTestSvc(t)
	seedTargetH2HFixtures(t, svcCtx)

	logic := NewGetH2HStatsLogic(matchLogicCtx(101), svcCtx)
	resp, err := logic.GetH2HStats(&types.H2HStatsReq{
		TargetUserId: 909,
		OpponentId:   404,
	})
	if err != nil {
		t.Fatalf("get stranger target h2h stats: %v", err)
	}
	if resp.Success {
		t.Fatalf("expected failure response, got %#v", resp)
	}
	if resp.Message != "仅可查看好友的对方战绩" {
		t.Fatalf("unexpected response message: %#v", resp)
	}
}

func TestGetH2HStatsRejectsMissingTargetUserWithGenericMessage(t *testing.T) {
	svcCtx := newMatchLogicTestSvc(t)
	seedTargetH2HFixtures(t, svcCtx)

	logic := NewGetH2HStatsLogic(matchLogicCtx(101), svcCtx)
	resp, err := logic.GetH2HStats(&types.H2HStatsReq{
		TargetUserId: 9999,
		OpponentId:   404,
	})
	if err != nil {
		t.Fatalf("get missing target h2h stats: %v", err)
	}
	if resp.Success {
		t.Fatalf("expected failure response, got %#v", resp)
	}
	if resp.Message != "仅可查看好友的对方战绩" {
		t.Fatalf("unexpected response message: %#v", resp)
	}
}

func TestGetH2HHistoryAllowsViewingFriendTargetUser(t *testing.T) {
	svcCtx := newMatchLogicTestSvc(t)
	seedTargetH2HFixtures(t, svcCtx)

	logic := NewGetH2HHistoryLogic(matchLogicCtx(101), svcCtx)
	resp, err := logic.GetH2HHistory(&types.H2HHistoryReq{
		TargetUserId: 202,
		OpponentId:   404,
		Page:         1,
		PageSize:     20,
	})
	if err != nil {
		t.Fatalf("get friend target h2h history: %v", err)
	}
	if !resp.Success {
		t.Fatalf("expected success response, got %#v", resp)
	}
	if resp.Total != 2 || len(resp.List) != 2 {
		t.Fatalf("expected 2 history items, got %#v", resp)
	}
	if resp.List[0].Id != 12 || resp.List[1].Id != 11 {
		t.Fatalf("expected newest-first history ids [12 11], got %#v", resp.List)
	}
}

func TestGetH2HHistoryRejectsNonFriendTargetUser(t *testing.T) {
	svcCtx := newMatchLogicTestSvc(t)
	seedTargetH2HFixtures(t, svcCtx)

	logic := NewGetH2HHistoryLogic(matchLogicCtx(101), svcCtx)
	resp, err := logic.GetH2HHistory(&types.H2HHistoryReq{
		TargetUserId: 909,
		OpponentId:   404,
		Page:         1,
		PageSize:     20,
	})
	if err != nil {
		t.Fatalf("get stranger target h2h history: %v", err)
	}
	if resp.Success {
		t.Fatalf("expected failure response, got %#v", resp)
	}
	if resp.Message != "仅可查看好友的对方战绩" {
		t.Fatalf("unexpected response message: %#v", resp)
	}
}

func TestGetH2HHistoryRejectsMissingTargetUserWithGenericMessage(t *testing.T) {
	svcCtx := newMatchLogicTestSvc(t)
	seedTargetH2HFixtures(t, svcCtx)

	logic := NewGetH2HHistoryLogic(matchLogicCtx(101), svcCtx)
	resp, err := logic.GetH2HHistory(&types.H2HHistoryReq{
		TargetUserId: 9999,
		OpponentId:   404,
		Page:         1,
		PageSize:     20,
	})
	if err != nil {
		t.Fatalf("get missing target h2h history: %v", err)
	}
	if resp.Success {
		t.Fatalf("expected failure response, got %#v", resp)
	}
	if resp.Message != "仅可查看好友的对方战绩" {
		t.Fatalf("unexpected response message: %#v", resp)
	}
}

func TestGetH2HHistoryParsesRFC3339OffsetsEquivalently(t *testing.T) {
	svcCtx := newMatchLogicTestSvc(t)
	seedTargetH2HFixtures(t, svcCtx)

	logic := NewGetH2HHistoryLogic(matchLogicCtx(101), svcCtx)

	plus8Resp, err := logic.GetH2HHistory(&types.H2HHistoryReq{
		TargetUserId: 202,
		OpponentId:   404,
		StartAt:      "2026-03-30T19:00:00+08:00",
		EndAt:        "2026-03-31T19:00:00+08:00",
		Page:         1,
		PageSize:     20,
	})
	if err != nil || !plus8Resp.Success {
		t.Fatalf("plus8 query failed: resp=%+v err=%v", plus8Resp, err)
	}

	minus8Resp, err := logic.GetH2HHistory(&types.H2HHistoryReq{
		TargetUserId: 202,
		OpponentId:   404,
		StartAt:      "2026-03-30T03:00:00-08:00",
		EndAt:        "2026-03-31T03:00:00-08:00",
		Page:         1,
		PageSize:     20,
	})
	if err != nil || !minus8Resp.Success {
		t.Fatalf("minus8 query failed: resp=%+v err=%v", minus8Resp, err)
	}

	if plus8Resp.Total != 1 || len(plus8Resp.List) != 1 || plus8Resp.List[0].Id != 11 {
		t.Fatalf("half-open [StartAt, EndAt) must include match 11 and exclude match 12: %+v", plus8Resp)
	}
	if plus8Resp.List[0].MatchTime != "2026-03-30T11:00:00Z" {
		t.Fatalf("MatchTime must serialize as RFC3339 UTC: got %q", plus8Resp.List[0].MatchTime)
	}
	if minus8Resp.Total != plus8Resp.Total || len(minus8Resp.List) != 1 || minus8Resp.List[0].Id != 11 {
		t.Fatalf("-08:00 query must match +08:00 instant window: %+v", minus8Resp)
	}
}
