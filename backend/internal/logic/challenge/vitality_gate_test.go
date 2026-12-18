package challenge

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

func TestChallengeVitalityGate(t *testing.T) {
	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite db: %v", err)
	}
	if err := db.AutoMigrate(
		&model.User{}, &model.Match{}, &model.Opponent{}, &model.Challenge{},
		&model.MatchRound{}, &model.MatchAction{}, &model.Friend{}, &model.FriendBlacklist{}, &model.FriendRequest{},
		&model.ReputationConfig{}, &model.UserReputationProfile{}, &model.UserReputationLog{},
	); err != nil {
		t.Fatalf("auto migrate challenge gate: %v", err)
	}
	testsupport.EnsureVitalityChaseSchema(t, db)
	sqlDB, err := db.DB()
	if err != nil {
		t.Fatalf("get sql db: %v", err)
	}
	sqlDB.SetMaxOpenConns(1)
	t.Cleanup(func() { _ = sqlDB.Close() })

	svcCtx := &svc.ServiceContext{
		DB:                         db,
		UserModel:                  model.NewUserModel(db),
		MatchModel:                 model.NewMatchModel(db),
		FriendModel:                model.NewFriendModel(db),
		ChallengeModel:             model.NewChallengeModel(db),
		ReputationConfigModel:      model.NewReputationConfigModel(db),
		UserReputationProfileModel: model.NewUserReputationProfileModel(db),
		UserReputationLogModel:     model.NewUserReputationLogModel(db),
		VitalityChaseConfigModel:   model.NewVitalityChaseConfigModel(db),
		VitalityModel:              model.NewVitalityModel(db),
		ChasePointModel:            model.NewChasePointModel(db),
	}
	cfg := model.DefaultVitalityChaseConfigData()
	cfg.VitalityGateEnabled = true
	_, _ = logicx.NewVitalityChaseConfigService(svcCtx).UpdateConfig(context.Background(), 1, cfg)

	now := time.Now()
	today := logicx.BizDateAt(svcCtx, now)
	_ = svcCtx.UserModel.Create(&model.User{Id: 301, Nickname: "邀约人", Status: 1})
	_ = svcCtx.UserModel.Create(&model.User{Id: 302, Nickname: "应约人", Status: 1})
	_ = svcCtx.DB.Create(&model.Friend{UserId: 301, FriendId: 302, Status: 1}).Error
	_ = svcCtx.DB.Create(&model.UserVitalityProfile{UserId: 301, CurrentVitality: 0, LastRefillDate: today}).Error
	_ = svcCtx.DB.Create(&model.UserVitalityProfile{UserId: 302, CurrentVitality: 3, LastRefillDate: today}).Error

	ctx301 := context.WithValue(context.Background(), "user_id", int64(301))
	ctx302 := context.WithValue(context.Background(), "user_id", int64(302))
	slot1Start := now.Truncate(time.Hour).Add(24 * time.Hour)
	slot1End := slot1Start.Add(2 * time.Hour)

	// 1. 活力为 0 发送排位约球被拦
	sendBlocked, err := NewSendChallengeLogic(ctx301, svcCtx).SendChallenge(&types.SendChallengeReq{
		ToUserId: 302, GameType: 3, MatchMode: model.MatchModeRanked,
		ScheduledStartAt: logicx.FormatInstant(slot1Start), ScheduledEndAt: logicx.FormatInstant(slot1End),
	})
	if err != nil || sendBlocked.Success || sendBlocked.BlockReason != "self_vitality_empty" {
		t.Fatalf("expected send ranked blocked by self vitality, got %+v err=%v", sendBlocked, err)
	}

	// 2. 练习约球放行
	sendPractice, err := NewSendChallengeLogic(ctx301, svcCtx).SendChallenge(&types.SendChallengeReq{
		ToUserId: 302, GameType: 3, MatchMode: model.MatchModePractice,
		ScheduledStartAt: logicx.FormatInstant(slot1Start), ScheduledEndAt: logicx.FormatInstant(slot1End),
	})
	if err != nil || !sendPractice.Success {
		t.Fatalf("expected practice challenge sent, got %+v err=%v", sendPractice, err)
	}
	if _, cancelErr := NewCancelChallengeLogic(ctx301, svcCtx).CancelChallenge(&types.HandleChallengeReq{ChallengeId: sendPractice.ChallengeId}); cancelErr != nil {
		t.Fatalf("cancel practice challenge failed: %v", cancelErr)
	}
	summaryResp, err := NewGetChallengeSummaryLogic(ctx301, svcCtx).GetChallengeSummary()
	if err != nil || !summaryResp.Success || !summaryResp.VitalityGateEnabled {
		t.Fatalf("expected challenge summary vitality_gate_enabled=true, got %+v err=%v", summaryResp, err)
	}

	// 3. 301 恢复后发排位约球，然后 302 耗尽活力再尝试 Accept/Enter 被拦
	_ = svcCtx.DB.Model(&model.UserVitalityProfile{}).Where("user_id = 301").Update("current_vitality", 3).Error
	slot2Start := slot1Start.Add(4 * time.Hour)
	slot2End := slot2Start.Add(2 * time.Hour)
	sendRanked, err := NewSendChallengeLogic(ctx301, svcCtx).SendChallenge(&types.SendChallengeReq{
		ToUserId: 302, GameType: 3, MatchMode: model.MatchModeRanked,
		ScheduledStartAt: logicx.FormatInstant(slot2Start), ScheduledEndAt: logicx.FormatInstant(slot2End),
	})
	if err != nil || !sendRanked.Success {
		t.Fatalf("expected ranked challenge sent when both have vitality, got %+v err=%v", sendRanked, err)
	}
	_ = svcCtx.DB.Model(&model.UserVitalityProfile{}).Where("user_id = 302").Update("current_vitality", 0).Error
	acceptBlocked, err := NewAcceptChallengeLogic(ctx302, svcCtx).AcceptChallenge(&types.AcceptChallengeReq{
		ChallengeId: sendRanked.ChallengeId,
	})
	if err != nil || acceptBlocked.Success || acceptBlocked.BlockReason != "self_vitality_empty" {
		t.Fatalf("expected accept blocked when acceptor vitality empty, got %+v err=%v", acceptBlocked, err)
	}

	// 302 恢复并接受，随后 301 耗尽活力在 EnterChallenge 时被拦
	_ = svcCtx.DB.Model(&model.UserVitalityProfile{}).Where("user_id = 302").Update("current_vitality", 3).Error
	acceptOK, err := NewAcceptChallengeLogic(ctx302, svcCtx).AcceptChallenge(&types.AcceptChallengeReq{
		ChallengeId: sendRanked.ChallengeId,
	})
	if err != nil || !acceptOK.Success {
		t.Fatalf("expected accept ok, got %+v err=%v", acceptOK, err)
	}
	_ = svcCtx.DB.Model(&model.UserVitalityProfile{}).Where("user_id = 301").Update("current_vitality", 0).Error
	enterBlocked, err := NewEnterChallengeLogic(ctx301, svcCtx).EnterChallenge(&types.EnterChallengeReq{
		ChallengeId: sendRanked.ChallengeId, ConfirmEarly: true,
	})
	if err != nil || enterBlocked.Success || enterBlocked.BlockReason != "self_vitality_empty" {
		t.Fatalf("expected enter blocked when vitality empty, got %+v err=%v", enterBlocked, err)
	}
}
