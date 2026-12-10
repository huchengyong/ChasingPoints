package match

import (
	"context"
	"testing"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/testsupport"
	"chasing_points/internal/types"

	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func newMatchVitalityGateTestSvc(t *testing.T) *svc.ServiceContext {
	t.Helper()
	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite db: %v", err)
	}
	if err := db.AutoMigrate(
		&model.User{},
		&model.Match{},
		&model.MatchRound{},
		&model.MatchAction{},
		&model.MatchAchievement{},
		&model.Opponent{},
		&model.Challenge{},
		&model.UserRanking{},
		&model.RankChangeLog{},
		&model.ReputationConfig{},
		&model.UserReputationProfile{},
		&model.UserReputationLog{},
		&model.UserGearItem{},
		&model.UserGearDefault{},
		&model.MatchGearSnapshot{},
	); err != nil {
		t.Fatalf("auto migrate match gate tables: %v", err)
	}
	testsupport.EnsureVitalityChaseSchema(t, db)
	sqlDB, err := db.DB()
	if err != nil {
		t.Fatalf("get sql db: %v", err)
	}
	sqlDB.SetMaxOpenConns(1)
	t.Cleanup(func() { _ = sqlDB.Close() })

	svcCtx := &svc.ServiceContext{
		DB:                       db,
		UserModel:                model.NewUserModel(db),
		MatchModel:               model.NewMatchModel(db),
		ChallengeModel:           model.NewChallengeModel(db),
		RankingModel:             model.NewRankingModel(db),
		ReputationConfigModel:    model.NewReputationConfigModel(db),
		UserReputationProfileModel: model.NewUserReputationProfileModel(db),
		UserReputationLogModel:   model.NewUserReputationLogModel(db),
		VitalityChaseConfigModel: model.NewVitalityChaseConfigModel(db),
		VitalityModel:            model.NewVitalityModel(db),
		ChasePointModel:          model.NewChasePointModel(db),
	}
	cfg := model.DefaultVitalityChaseConfigData()
	cfg.VitalityGateEnabled = true
	cfg.ChasePointsEnabled = true
	_, _ = logicx.NewVitalityChaseConfigService(svcCtx).UpdateConfig(context.Background(), 1, cfg)
	return svcCtx
}

func TestStartMatchVitalityGateAndMatchDetailPayload(t *testing.T) {
	svcCtx := newMatchVitalityGateTestSvc(t)
	now := time.Now()
	today := logicx.BizDateAt(svcCtx, now)
	memberExp := now.AddDate(0, 0, 5)
	_ = svcCtx.UserModel.Create(&model.User{Id: 11, Nickname: "玩家11", Status: 1, MemberExpiresAt: &memberExp})
	_ = svcCtx.UserModel.Create(&model.User{Id: 12, Nickname: "玩家12", Status: 1})
	_ = svcCtx.DB.Create(&model.UserVitalityProfile{UserId: 11, CurrentVitality: 0, LastRefillDate: today}).Error
	_ = svcCtx.DB.Create(&model.UserVitalityProfile{UserId: 12, CurrentVitality: 3, LastRefillDate: today}).Error

	ctx11 := context.WithValue(context.Background(), "user_id", int64(11))
	ctx12 := context.WithValue(context.Background(), "user_id", int64(12))

	// 1. 己方活力为 0 发起排位被拦截，且会员返回 has_revive_card = true
	blockedSelf, err := NewStartMatchLogic(ctx11, svcCtx).StartMatch(&types.StartMatchReq{
		OpponentId:   12,
		OpponentName: "玩家12",
		GameType:     3,
		MatchMode:    model.MatchModeRanked,
		MatchFormat:  model.MatchFormatRaceTo,
		TargetWins:   5,
	})
	if err != nil || !blockedSelf.Success || blockedSelf.Action != "blocked" || blockedSelf.BlockReason != "self_vitality_empty" || !blockedSelf.HasReviveCard || !blockedSelf.IsMember {
		t.Fatalf("expected self_vitality_empty with member revive card, got %+v err=%v", blockedSelf, err)
	}

	// 2. 对手活力为 0 发起排位被拦截
	blockedOpp, err := NewStartMatchLogic(ctx12, svcCtx).StartMatch(&types.StartMatchReq{
		OpponentId:   11,
		OpponentName: "玩家11",
		GameType:     3,
		MatchMode:    model.MatchModeRanked,
		MatchFormat:  model.MatchFormatRaceTo,
		TargetWins:   5,
	})
	if err != nil || !blockedOpp.Success || blockedOpp.Action != "blocked" || blockedOpp.BlockReason != "opponent_vitality_empty" {
		t.Fatalf("expected opponent_vitality_empty, got %+v err=%v", blockedOpp, err)
	}

	// 3. 练习赛不受活力值门槛限制
	practiceResp, err := NewStartMatchLogic(ctx11, svcCtx).StartMatch(&types.StartMatchReq{
		OpponentId:   12,
		OpponentName: "玩家12",
		GameType:     3,
		MatchMode:    model.MatchModePractice,
		MatchFormat:  model.MatchFormatFree,
	})
	if err != nil || !practiceResp.Success || practiceResp.Action != "created" {
		t.Fatalf("expected practice match created when vitality=0, got %+v err=%v", practiceResp, err)
	}

	// 4. V1 旧规则已完成对局详情返回 legacy_rules
	opp := int64(12)
	res := 1
	endAt := now.Add(-time.Minute)
	v1Match := &model.Match{
		Id: 8801, UserId: 11, OpponentId: &opp, GameType: 3, MatchMode: model.MatchModeRanked,
		Status: 2, Result: &res, MatchTime: now.Add(-10 * time.Minute), EndTime: &endAt, CompletedAt: &endAt,
	}
	_ = svcCtx.DB.Create(v1Match).Error
	if err := svcCtx.DB.Create(&model.RankChangeLog{
		UserId: 11, MatchId: 8801, ChangeType: model.RankChangeTypeMatchResult, GameType: 3,
		Result: "win", FinalChange: 20, BeforeScore: 1000, AfterScore: 1020, BeforeLevel: 1, AfterLevel: 1, Remark: "旧规则", EffectiveAt: endAt,
	}).Error; err != nil {
		t.Fatalf("seed v1 rank change log: %v", err)
	}
	detail, err := NewGetMatchDetailLogic(ctx11, svcCtx).GetMatchDetail(&types.GetMatchDetailReq{MatchId: 8801})
	if err != nil || !detail.Success || detail.Match.ChasePoints == nil || detail.Match.ChasePoints.ReasonCode != model.GrantReasonLegacyRules {
		t.Fatalf("expected legacy_rules reason in V1 match detail, got %+v err=%v", detail, err)
	}
}
