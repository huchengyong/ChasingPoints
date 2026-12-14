package logic

import (
	"context"
	"errors"
	"fmt"
	"testing"
	"time"

	"chasing_points/internal/config"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/testsupport"

	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func newVitalityChaseAcceptanceSvc(t *testing.T) *svc.ServiceContext {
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
		&model.Season{},
		&model.SeasonRecord{},
		&model.SeasonChallengeSnapshot{},
		&model.SeasonSettlement{},
		&model.Achievement{},
		&model.UserAchievement{},
		&model.UserTitle{},
		&model.AchievementProgressEvent{},
		&model.Notification{},
		&model.RankConfig{},
		&model.UserRanking{},
		&model.RankChangeLog{},
		&model.RankRatingSeed{},
		&model.MemberRightsConfig{},
	); err != nil {
		t.Fatalf("auto migrate base tables: %v", err)
	}
	testsupport.EnsureVitalityChaseSchema(t, db)
	sqlDB, err := db.DB()
	if err != nil {
		t.Fatalf("get sql db: %v", err)
	}
	sqlDB.SetMaxOpenConns(1)
	t.Cleanup(func() { _ = sqlDB.Close() })

	svcCtx := &svc.ServiceContext{
		Config: config.Config{
			Ranking: config.RankingConfig{
				RatingV2StartDate: "2026-01-01",
			},
			SeasonLifecycle: config.SeasonLifecycleConfig{
				Enabled:       true,
				AnchorDate:    "2026-01-01",
				InitialNumber: 1,
				CycleMonths:   1,
				Timezone:      "Asia/Shanghai",
			},
		},
		DB:                           db,
		UserModel:                    model.NewUserModel(db),
		MatchModel:                   model.NewMatchModel(db),
		SeasonModel:                  model.NewSeasonModel(db),
		SeasonRecordModel:            model.NewSeasonRecordModel(db),
		SeasonChallengeSnapshotModel: model.NewSeasonChallengeSnapshotModel(db),
		SeasonSettlementModel:        model.NewSeasonSettlementModel(db),
		AchievementModel:             model.NewAchievementModel(db),
		UserAchievementModel:         model.NewUserAchievementModel(db),
		UserTitleModel:               model.NewUserTitleModel(db),
		AchievementProgressEventModel: model.NewAchievementProgressEventModel(db),
		NotificationModel:            model.NewNotificationModel(db),
		RankingModel:                 model.NewRankingModel(db),
		VitalityChaseConfigModel:     model.NewVitalityChaseConfigModel(db),
		VitalityModel:                model.NewVitalityModel(db),
		ChasePointModel:              model.NewChasePointModel(db),
	}

	cfg := model.DefaultVitalityChaseConfigData()
	cfg.VitalityGateEnabled = true
	cfg.ChasePointsEnabled = true
	if _, err := NewVitalityChaseConfigService(svcCtx).UpdateConfig(context.Background(), 1, cfg); err != nil {
		t.Fatalf("enable vitality chase config: %v", err)
	}
	return svcCtx
}

func seedVitalityChaseSeason(t *testing.T, svcCtx *svc.ServiceContext, start, end time.Time, status int, name string) model.Season {
	t.Helper()
	season := model.Season{
		Name:           name,
		StartDate:      start,
		EndDate:        end,
		Status:         status,
		RankResetRatio: 1,
	}
	if err := svcCtx.DB.Create(&season).Error; err != nil {
		t.Fatalf("create season: %v", err)
	}
	return season
}

func seedAcceptanceUser(t *testing.T, svcCtx *svc.ServiceContext, id int64, nickname string, memberExpires *time.Time) {
	t.Helper()
	if err := svcCtx.UserModel.Create(&model.User{
		Id:              id,
		Nickname:        nickname,
		Status:          1,
		MemberExpiresAt: memberExpires,
	}); err != nil {
		t.Fatalf("seed user %d: %v", id, err)
	}
}

func seedAcceptanceRanking(t *testing.T, svcCtx *svc.ServiceContext, userID int64, gameType, score, ratedMatches int) {
	t.Helper()
	if err := svcCtx.DB.Create(&model.UserRanking{
		UserId:        userID,
		GameType:      gameType,
		RankScore:     score,
		RankLevel:     model.RankLevelForScore(score),
		RatingVersion: model.RatingVersionV2,
		RatedMatches:  ratedMatches,
	}).Error; err != nil {
		t.Fatalf("seed user ranking %d: %v", userID, err)
	}
}

func runTestRankedMatch(t *testing.T, svcCtx *svc.ServiceContext, matchID, p1, p2 int64, p1Won bool, raceLen int, at time.Time) RatingV2Settlement {
	t.Helper()
	opp := p2
	res := 1
	myScore, oppScore := raceLen, 0
	if !p1Won {
		res = 2
		myScore, oppScore = 0, raceLen
	}
	m := &model.Match{
		Id:            matchID,
		UserId:        p1,
		OpponentId:    &opp,
		GameType:      3,
		MatchMode:     model.MatchModeRanked,
		MatchFormat:   model.MatchFormatRaceTo,
		TargetWins:    raceLen,
		MyScore:       myScore,
		OpponentScore: oppScore,
		Status:        2,
		Result:        &res,
		MatchTime:     at.Add(-30 * time.Minute),
		EndTime:       &at,
		CompletedAt:   &at,
	}
	if err := svcCtx.DB.Create(m).Error; err != nil {
		t.Fatalf("create match %d: %v", matchID, err)
	}
	var out RatingV2Settlement
	if err := svcCtx.DB.Transaction(func(tx *gorm.DB) error {
		settlement, err := SettleRatingV2WithTx(tx, svcCtx, RatingV2MatchFacts{
			MatchId:     matchID,
			GameType:    3,
			Player1Id:   p1,
			Player2Id:   p2,
			Player1Won:  p1Won,
			RaceLength:  raceLen,
			CompletedAt: at,
		})
		if err != nil {
			return err
		}
		out = settlement
		return SettleMatchVitalityAndChasePointsWithTx(tx, svcCtx, MatchVitalityAndChaseInput{
			Match:                     m,
			Player1Id:                 p1,
			Player2Id:                 p2,
			Player1Won:                p1Won,
			Rated:                     settlement.Player1Outcome.Rated,
			Player1BeforeScore:        settlement.Player1Before.RankScore,
			Player1AfterScore:         settlement.Player1After.RankScore,
			Player1BeforeRatedMatches: settlement.Player1BeforeRatedMatches,
			Player2BeforeScore:        settlement.Player2Before.RankScore,
			Player2AfterScore:         settlement.Player2After.RankScore,
			Player2BeforeRatedMatches: settlement.Player2BeforeRatedMatches,
			CompletedAt:               at,
		})
	}); err != nil {
		t.Fatalf("settle match %d: %v", matchID, err)
	}
	return out
}

func TestPRDAcceptanceCases1To5VitalityAndReviveCards(t *testing.T) {
	svcCtx := newVitalityChaseAcceptanceSvc(t)
	loc := BizLocation(svcCtx)
	day1 := time.Date(2026, 12, 1, 14, 0, 0, 0, loc)
	seedVitalityChaseSeason(t, svcCtx, time.Date(2026, 12, 1, 0, 0, 0, 0, loc), time.Date(2026, 12, 31, 0, 0, 0, 0, loc), 1, "S12")

	memberExp := day1.AddDate(0, 0, 10)
	seedAcceptanceUser(t, svcCtx, 101, "定级新人", nil)
	seedAcceptanceUser(t, svcCtx, 102, "老玩家A", nil)
	seedAcceptanceUser(t, svcCtx, 103, "会员B", &memberExp)
	seedAcceptanceUser(t, svcCtx, 104, "签到C", nil)
	seedAcceptanceUser(t, svcCtx, 105, "对手D", nil)

	seedAcceptanceRanking(t, svcCtx, 101, 3, 1250, 0)
	seedAcceptanceRanking(t, svcCtx, 102, 3, 1500, 15)
	seedAcceptanceRanking(t, svcCtx, 103, 3, 1500, 15)
	seedAcceptanceRanking(t, svcCtx, 104, 3, 1500, 15)
	seedAcceptanceRanking(t, svcCtx, 105, 3, 1500, 15)

	// 用例 1：定级中的新用户连输 5 场，活力值不减，追分值为 0 (in_placement)
	for i := 1; i <= 5; i++ {
		runTestRankedMatch(t, svcCtx, int64(1000+i), 101, 102, false, 5, day1.Add(time.Duration(i)*time.Minute))
	}
	snap101, _ := ComputeVitalitySnapshot(svcCtx, 101, day1.Add(10*time.Minute))
	if snap101.CurrentVitality != 3 {
		t.Fatalf("case 1: expected placement newcomer vitality=3, got %d", snap101.CurrentVitality)
	}
	g101, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(101, 1001)
	if g101 == nil || g101.Points != 0 || g101.ReasonCode != model.GrantReasonInPlacement {
		t.Fatalf("case 1: expected in_placement grant=0, got %+v", g101)
	}

	// 用例 2：已定级用户 102 当日输 3 场，活力值降为 0，开局门槛拦截
	for i := 1; i <= 3; i++ {
		runTestRankedMatch(t, svcCtx, int64(2000+i), 102, 105, false, 5, day1.Add(time.Duration(20+i)*time.Minute))
	}
	snap102, _ := ComputeVitalitySnapshot(svcCtx, 102, day1.Add(30*time.Minute))
	if snap102.CurrentVitality != 0 {
		t.Fatalf("case 2: expected vitality=0 after 3 losses, got %d", snap102.CurrentVitality)
	}
	_ = svcCtx.DB.Transaction(func(tx *gorm.DB) error {
		gate, err := CheckRankedVitalityGateWithTx(tx, svcCtx, 102, 105, day1.Add(31*time.Minute))
		if err != nil || !gate.Blocked || gate.BlockReason != "self_vitality_empty" {
			t.Fatalf("case 2: expected self_vitality_empty gate block, got %+v err=%v", gate, err)
		}
		return nil
	})

	// 用例 3：会员 103 活力值耗尽后使用当日会员卡回满；次日该卡失效且活力值自动回满
	for i := 1; i <= 3; i++ {
		runTestRankedMatch(t, svcCtx, int64(3000+i), 103, 105, false, 5, day1.Add(time.Duration(40+i)*time.Minute))
	}
	reviveRes, err := UseReviveCard(context.Background(), svcCtx, 103, 0, day1.Add(50*time.Minute))
	if err != nil || !reviveRes.Success || reviveRes.CurrentVitality != 3 || reviveRes.UsedCardType != model.ReviveCardTypeMemberDaily {
		t.Fatalf("case 3: member revive failed: %+v err=%v", reviveRes, err)
	}
	day2 := day1.AddDate(0, 0, 1)
	snap103Day2, _ := ComputeVitalitySnapshot(svcCtx, 103, day2)
	if snap103Day2.CurrentVitality != 3 {
		t.Fatalf("case 3: expected day2 auto refill to 3, got %d", snap103Day2.CurrentVitality)
	}
	usedCard, _ := svcCtx.VitalityModel.FindCardBySourceWithTx(nil, 103, model.ReviveCardTypeMemberDaily, "2026-12-01")
	if usedCard == nil || usedCard.Status != model.ReviveCardStatusUsed {
		t.Fatalf("case 3: expected day1 member card marked used, got %+v", usedCard)
	}

	// 用例 4：非会员连续签到 3 天获得签到卡，过有效期后自动失效
	c1, _ := DailyCheckin(context.Background(), svcCtx, 104, day1)
	c2, _ := DailyCheckin(context.Background(), svcCtx, 104, day1.AddDate(0, 0, 1))
	c3, _ := DailyCheckin(context.Background(), svcCtx, 104, day1.AddDate(0, 0, 2))
	if c1.RewardGranted || c2.RewardGranted || !c3.RewardGranted || c3.Card == nil {
		t.Fatalf("case 4: expected reward on 3rd consecutive checkin: c1=%+v c2=%+v c3=%+v", c1, c2, c3)
	}
	// 第 3 天获卡，validDays=3 -> 第 5 天 23:59:59 过期；第 6 天凌晨不可用
	afterExpiry := day1.AddDate(0, 0, 5).Add(10 * time.Hour)
	cardsAfterExpiry, _ := svcCtx.VitalityModel.ListActiveCardsByUser(104, afterExpiry)
	if len(cardsAfterExpiry) != 0 {
		t.Fatalf("case 4: expected checkin card expired, got %+v", cardsAfterExpiry)
	}

	// 用例 5：活力值已为 0 时另一场进行中对局结算，活力值保持 0 不出现负数
	runTestRankedMatch(t, svcCtx, 2099, 102, 105, false, 5, day1.Add(55*time.Minute))
	snap102After, _ := ComputeVitalitySnapshot(svcCtx, 102, day1.Add(56*time.Minute))
	if snap102After.CurrentVitality != 0 {
		t.Fatalf("case 5: expected vitality to stay 0 without negative, got %d", snap102After.CurrentVitality)
	}
}

func TestPRDAcceptanceCases6To13ChasePointsAndSeasonRewards(t *testing.T) {
	svcCtx := newVitalityChaseAcceptanceSvc(t)
	loc := BizLocation(svcCtx)
	now := time.Date(2026, 12, 5, 15, 0, 0, 0, loc)
	season := seedVitalityChaseSeason(t, svcCtx, time.Date(2026, 12, 1, 0, 0, 0, 0, loc), time.Date(2026, 12, 31, 0, 0, 0, 0, loc), 1, "S12")
	nextSeason := seedVitalityChaseSeason(t, svcCtx, time.Date(2027, 1, 1, 0, 0, 0, 0, loc), time.Date(2027, 1, 31, 0, 0, 0, 0, loc), 0, "S13")

	seedAcceptanceUser(t, svcCtx, 201, "小王", nil)
	seedAcceptanceUser(t, svcCtx, 202, "玩家A", nil)
	seedAcceptanceUser(t, svcCtx, 203, "玩家B", nil)
	seedAcceptanceUser(t, svcCtx, 204, "第三人", nil)
	seedAcceptanceUser(t, svcCtx, 205, "冻结号", nil)
	seedAcceptanceUser(t, svcCtx, 206, "陪练1", nil)
	seedAcceptanceUser(t, svcCtx, 207, "陪练2", nil)
	seedAcceptanceUser(t, svcCtx, 208, "陪练3", nil)
	seedAcceptanceUser(t, svcCtx, 209, "陪练4", nil)

	// 用例 6：小王定级结束于 1340，之后赢到 1385 得 +45 待核验；输回 1340 得 0；再赢回 1385 得 0；赢到 1430 得 +45
	seedAcceptanceRanking(t, svcCtx, 201, 3, 1340, 10)
	seedAcceptanceRanking(t, svcCtx, 206, 3, 1340, 15)
	runTestRankedMatch(t, svcCtx, 5001, 201, 206, true, 5, now) // +45 -> 1385
	g1, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(201, 5001)
	if g1 == nil || g1.Points != 45 || g1.ChaseLineBefore != 1340 || g1.ChaseLineAfter != 1385 || g1.Status != model.GrantStatusPendingVoucher {
		t.Fatalf("case 6 step1 mismatch: %+v", g1)
	}
	seedAcceptanceRanking(t, svcCtx, 208, 3, 1385, 15)
	runTestRankedMatch(t, svcCtx, 5002, 201, 208, false, 5, now.Add(10*time.Minute)) // -45 -> 1340
	g2, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(201, 5002)
	if g2 == nil || g2.Points != 0 || g2.ChaseLineAfter != 1385 {
		t.Fatalf("case 6 step2 mismatch: %+v", g2)
	}
	dayNext := now.AddDate(0, 0, 1)
	seedAcceptanceRanking(t, svcCtx, 207, 3, 1340, 15)
	runTestRankedMatch(t, svcCtx, 5003, 201, 207, true, 5, dayNext) // 1340 -> 1385 (未超 1385)
	g3, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(201, 5003)
	if g3 == nil || g3.Points != 0 || g3.ReasonCode != model.GrantReasonNotNewHigh {
		t.Fatalf("case 6 step3 mismatch: %+v", g3)
	}
	seedAcceptanceRanking(t, svcCtx, 209, 3, 1385, 15)
	runTestRankedMatch(t, svcCtx, 5004, 201, 209, true, 5, dayNext.Add(10*time.Minute)) // 1385 -> 1430 (+45)
	g4, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(201, 5004)
	if g4 == nil || g4.Points != 45 || g4.ChaseLineBefore != 1385 || g4.ChaseLineAfter != 1430 {
		t.Fatalf("case 6 step4 mismatch: %+v", g4)
	}

	// 用例 7：A、B 同为 1500，同日轮流互刷：A 首胜得 +45；B 反胜仅超出历史线 4 分；此后因追分线 + 同对手当日衰减，ga3/gb4 均为 0（防无限互刷）
	seedAcceptanceRanking(t, svcCtx, 202, 3, 1500, 15)
	seedAcceptanceRanking(t, svcCtx, 203, 3, 1500, 15)
	runTestRankedMatch(t, svcCtx, 6001, 202, 203, true, 5, now.Add(time.Hour))
	runTestRankedMatch(t, svcCtx, 6002, 202, 203, false, 5, now.Add(2*time.Hour))
	runTestRankedMatch(t, svcCtx, 6003, 202, 203, true, 5, now.Add(3*time.Hour))
	runTestRankedMatch(t, svcCtx, 6004, 202, 203, false, 5, now.Add(4*time.Hour))
	ga1, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(202, 6001)
	gb2, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(203, 6002)
	ga3, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(202, 6003)
	gb4, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(203, 6004)
	if ga1.Points != 45 || gb2.Points != 4 || ga3.Points != 0 || gb4.Points != 0 {
		t.Fatalf("case 7 mismatch: ga1=%d gb2=%d ga3=%d gb4=%d", ga1.Points, gb2.Points, ga3.Points, gb4.Points)
	}

	// 用例 8：待核验 48 小时未上传自动作废，追分线不回退
	worker := NewChasePointMaintenanceWorker(svcCtx)
	if err := worker.RunOnceAt(context.Background(), now.Add(49*time.Hour)); err != nil {
		t.Fatalf("case 8 worker: %v", err)
	}
	ga1Expired, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(202, 6001)
	if ga1Expired.Status != model.GrantStatusExpired {
		t.Fatalf("case 8: expected 6001 expired, got %+v", ga1Expired)
	}
	wm202, _ := svcCtx.ChasePointModel.FindWatermarkWithTx(nil, 202, 3, season.Id, false)
	if wm202 == nil || wm202.WatermarkScore != 1545 {
		t.Fatalf("case 8: expected watermark to remain 1545, got %+v", wm202)
	}

	// 用例 9：同一订单号被第 3 名不同用户提交标记可疑
	seedAcceptanceRanking(t, svcCtx, 204, 3, 1500, 15)
	runTestRankedMatch(t, svcCtx, 7001, 203, 204, true, 5, now.AddDate(0, 0, 3))
	runTestRankedMatch(t, svcCtx, 7002, 204, 202, true, 5, now.AddDate(0, 0, 3).Add(time.Hour))
	runTestRankedMatch(t, svcCtx, 7003, 201, 204, true, 5, now.AddDate(0, 0, 3).Add(2*time.Hour))
	s1, _ := SubmitChaseVoucher(context.Background(), svcCtx, 203, SubmitChaseVoucherInput{MatchId: 7001, VenueName: "星牌球房", OrderNo: "ORD-SHARED-9", ImageURLs: []string{"https://cdn.zhuifen.cn/a.jpg"}}, now.AddDate(0, 0, 3))
	s2, _ := SubmitChaseVoucher(context.Background(), svcCtx, 204, SubmitChaseVoucherInput{MatchId: 7002, VenueName: "星牌球房", OrderNo: "ORD-SHARED-9", ImageURLs: []string{"https://cdn.zhuifen.cn/b.jpg"}}, now.AddDate(0, 0, 3).Add(time.Hour))
	s3, _ := SubmitChaseVoucher(context.Background(), svcCtx, 201, SubmitChaseVoucherInput{MatchId: 7003, VenueName: "星牌球房", OrderNo: "ORD-SHARED-9", ImageURLs: []string{"https://cdn.zhuifen.cn/c.jpg"}}, now.AddDate(0, 0, 3).Add(2*time.Hour))
	if !s1.Success || s1.Suspicious || !s2.Success || s2.Suspicious || !s3.Success || !s3.Suspicious {
		t.Fatalf("case 9: expected 3rd user submission suspicious: s1=%+v s2=%+v s3=%+v", s1, s2, s3)
	}

	// 审核通过 201 的 7003（并测试 90 天清理）
	reviewAt := now.AddDate(0, 0, 4)
	if _, err := ReviewChaseVoucher(context.Background(), svcCtx, 99, s3.VoucherId, "approve", "", reviewAt); err != nil {
		t.Fatalf("approve s3: %v", err)
	}

	// 用例 11：重复 request_no 兑换幂等
	red1, err := RedeemChasePoints(context.Background(), svcCtx, 201, "vip_7d", "req-same-1", reviewAt)
	if err != nil || !red1.Success {
		// 201 只有 7003 获得的追分（45），不足 300；先通过调整或改用后台审核后，先给 201 凑足 350 验证兑换和用例 12！
		_ = AdminAdjustChasePoints(context.Background(), svcCtx, 99, 201, 300, "测试凑足兑换额度", reviewAt)
		red1, err = RedeemChasePoints(context.Background(), svcCtx, 201, "vip_7d", "req-same-1", reviewAt)
	}
	red2, err2 := RedeemChasePoints(context.Background(), svcCtx, 201, "vip_7d", "req-same-1", reviewAt.Add(time.Minute))
	if err != nil || err2 != nil || !red1.Success || !red2.Success || red1.RedemptionId != red2.RedemptionId {
		t.Fatalf("case 11: expected idempotent redemption: red1=%+v red2=%+v err=%v/%v", red1, red2, err, err2)
	}
	acc201AfterRedeem, _ := svcCtx.ChasePointModel.FindAccountByUserID(201)
	if acc201AfterRedeem.AvailablePoints != red1.AvailableAfter {
		t.Fatalf("case 11: points deducted twice")
	}

	// 用例 12：已入账对局 7003 被判无效，扣回已入账追分（允许余额变负且负数不可兑换），并返还负方活力值
	// 先把 201 可用花光到 0，确保扣回后变负
	if acc201AfterRedeem.AvailablePoints > 0 {
		_ = AdminAdjustChasePoints(context.Background(), svcCtx, 99, 201, -acc201AfterRedeem.AvailablePoints, "清零测负余额", reviewAt)
	}
	if err := AdminVoidMatchChasePoints(context.Background(), svcCtx, 99, 7003, "核实假球作废", reviewAt); err != nil {
		t.Fatalf("case 12 void match: %v", err)
	}
	acc201Voided, _ := svcCtx.ChasePointModel.FindAccountByUserID(201)
	if acc201Voided.AvailablePoints >= 0 {
		t.Fatalf("case 12: expected negative balance after clawback, got %+v", acc201Voided)
	}
	negRedeem, _ := RedeemChasePoints(context.Background(), svcCtx, 201, "vip_7d", "req-neg-blocked", reviewAt)
	if negRedeem.Success {
		t.Fatalf("case 12: expected redemption rejected when balance negative")
	}
	snap204, _ := ComputeVitalitySnapshot(svcCtx, 204, now.AddDate(0, 0, 3))
	if snap204.CurrentVitality != 3 {
		t.Fatalf("case 12: expected loser 204 vitality refunded to 3, got %d", snap204.CurrentVitality)
	}

	// 用例 13：冻结用户刷新最高不发追分值 (frozen)，追分线照常抬升
	_ = AdminSetChasePointsFreeze(context.Background(), svcCtx, 99, 205, true, "异常刷分冻结", now)
	seedAcceptanceRanking(t, svcCtx, 205, 3, 1500, 15)
	runTestRankedMatch(t, svcCtx, 8001, 205, 206, true, 5, reviewAt)
	g205, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(205, 8001)
	if g205 == nil || g205.Points != 0 || g205.ReasonCode != model.GrantReasonFrozen || g205.ChaseLineAfter <= 1500 {
		t.Fatalf("case 13: expected frozen reason and watermark raised, got %+v", g205)
	}

	// 用例 10：赛季达标且第 2 名，换季发放追分值，并在追分阶段失败后重试不重复发放
	if err := svcCtx.DB.Model(&model.SeasonRecord{}).
		Where("season_id = ? AND user_id = ? AND game_type = 3", season.Id, 203).
		Updates(map[string]any{"qualified": 1, "matches_played": 6, "distinct_opponents": 3}).Error; err != nil {
		// 若无 season_record 行则直接补建两条达标记录测试赛季奖励阶段
	}
	// 清空并直接构造清晰的两条 season_records 测试换季第 1、2 名奖励与重试幂等
	_ = svcCtx.DB.Where("season_id = ?", season.Id).Delete(&model.SeasonRecord{}).Error
	_ = svcCtx.DB.Create(&model.SeasonRecord{SeasonId: season.Id, UserId: 202, GameType: 3, StartRankScore: 1500, EndRankScore: 1700, PeakRankScore: 1700, MatchesPlayed: 8, Wins: 6, DistinctOpponents: 4, Qualified: 1}).Error
	_ = svcCtx.DB.Create(&model.SeasonRecord{SeasonId: season.Id, UserId: 203, GameType: 3, StartRankScore: 1500, EndRankScore: 1600, PeakRankScore: 1600, MatchesPlayed: 8, Wins: 5, DistinctOpponents: 4, Qualified: 1}).Error

	acc203Before, _ := svcCtx.ChasePointModel.FindAccountByUserID(203)
	before203 := 0
	if acc203Before != nil {
		before203 = acc203Before.AvailablePoints
	}

	settleSvc := NewSeasonSettlementService(svcCtx)
	settleSvc.sendRealtime = func(seasonRolloverRealtimeNotice) error { return nil }
	interrupted := false
	settleSvc.phaseHook = func(phase string) error {
		if phase == seasonSettlementPhaseChasePoints && !interrupted {
			interrupted = true
			return errors.New("simulated failure after chase_points")
		}
		return nil
	}
	settleAt := time.Date(2027, 1, 1, 0, 5, 0, 0, loc)
	if _, err := settleSvc.SettleSeasonAt(context.Background(), season.Id, settleAt); err == nil {
		t.Fatal("case 10: expected simulated failure")
	}
	retrySvc := NewSeasonSettlementService(svcCtx)
	retrySvc.sendRealtime = func(seasonRolloverRealtimeNotice) error { return nil }
	summary, err := retrySvc.SettleSeasonAt(context.Background(), season.Id, settleAt.Add(time.Minute))
	if err != nil || summary.NextSeasonId == nil || *summary.NextSeasonId != nextSeason.Id {
		t.Fatalf("case 10 retry failed: summary=%+v err=%v", summary, err)
	}
	acc203After, _ := svcCtx.ChasePointModel.FindAccountByUserID(203)
	// 第 2 名：达标 +100 + 亚军 +600 = +700（绝不因重试发 1400）
	if acc203After == nil || acc203After.AvailablePoints-before203 != 700 {
		t.Fatalf("case 10: expected +700 for rank 2 without duplication, before=%d after=%+v", before203, acc203After)
	}

	// 验证 90 天清理凭证原图
	if err := worker.RunOnceAt(context.Background(), reviewAt.AddDate(0, 0, 91)); err != nil {
		t.Fatalf("purge worker: %v", err)
	}
	purgedVoucher, _ := svcCtx.ChasePointModel.FindVoucherByID(s3.VoucherId)
	if purgedVoucher == nil || purgedVoucher.ImagesPurgedAt == nil || purgedVoucher.ImageURLsJSON != "[]" {
		t.Fatalf("expected voucher images purged after 90 days: %+v", purgedVoucher)
	}
	_ = fmt.Sprintf("verified all 13 cases")
}

func TestVitalityChaseVoucherResubmitAndReuseWindow(t *testing.T) {
	svcCtx := newVitalityChaseAcceptanceSvc(t)
	loc := BizLocation(svcCtx)
	now := time.Now().In(loc).Truncate(time.Second)
	seasonStart := time.Date(now.Year(), now.Month(), 1, 0, 0, 0, 0, loc)
	seasonEnd := seasonStart.AddDate(0, 1, 0)
	_ = seedVitalityChaseSeason(t, svcCtx, seasonStart, seasonEnd, 1, "STest")

	seedAcceptanceUser(t, svcCtx, 301, "重提玩家", nil)
	seedAcceptanceUser(t, svcCtx, 302, "对手A", nil)
	seedAcceptanceUser(t, svcCtx, 303, "对手B", nil)
	seedAcceptanceUser(t, svcCtx, 304, "对手C", nil)
	seedAcceptanceRanking(t, svcCtx, 301, 3, 1340, 10)
	seedAcceptanceRanking(t, svcCtx, 302, 3, 1340, 15)
	seedAcceptanceRanking(t, svcCtx, 303, 3, 1385, 15)
	seedAcceptanceRanking(t, svcCtx, 304, 3, 1430, 15)

	// 1. 连打三场突破新高（间隔均 <= 1 小时），分别生成 pending_voucher
	t1 := now.Add(-2 * time.Hour)
	t2 := now.Add(-1 * time.Hour)
	t3 := now.Add(-30 * time.Minute)
	runTestRankedMatch(t, svcCtx, 9001, 301, 302, true, 5, t1) // +45 (1340->1385)
	runTestRankedMatch(t, svcCtx, 9002, 301, 303, true, 5, t2) // +45 (1385->1430)
	runTestRankedMatch(t, svcCtx, 9003, 301, 304, true, 5, t3) // +45 (1430->1475)

	g1, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(301, 9001)
	g2, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(301, 9002)
	g3, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(301, 9003)
	if g1 == nil || g2 == nil || g3 == nil || g1.Points <= 0 || g2.Points <= 0 || g3.Points <= 0 {
		t.Fatalf("expected 3 pending grants, got g1=%+v g2=%+v g3=%+v", g1, g2, g3)
	}
	expectedTotal := g1.Points + g2.Points + g3.Points

	// 2. P1-2: 提交 V1 -> 驳回 V1 -> 48h 内重提 V2 -> 再次驳回 V2（无幂等键冲突）
	s1, err := SubmitChaseVoucher(context.Background(), svcCtx, 301, SubmitChaseVoucherInput{
		MatchId:   9001,
		VenueId:   10,
		VenueName: "星牌A馆",
		OrderNo:   "ORD-A1",
		ImageURLs: []string{"https://cdn.zhuifen.cn/v1.jpg"},
	}, t1.Add(5*time.Minute))
	if err != nil || !s1.Success {
		t.Fatalf("submit V1 failed: %+v err=%v", s1, err)
	}
	if _, err := ReviewChaseVoucher(context.Background(), svcCtx, 99, s1.VoucherId, "reject", "截图模糊", t1.Add(10*time.Minute)); err != nil {
		t.Fatalf("reject V1 failed: %v", err)
	}
	accAfterReject1, _ := svcCtx.ChasePointModel.FindAccountByUserID(301)
	if accAfterReject1.PendingPoints != expectedTotal-g1.Points {
		t.Fatalf("expected pending deducted on reject1, got %d want %d", accAfterReject1.PendingPoints, expectedTotal-g1.Points)
	}

	s2, err := SubmitChaseVoucher(context.Background(), svcCtx, 301, SubmitChaseVoucherInput{
		MatchId:   9001,
		VenueId:   10,
		VenueName: "星牌A馆",
		OrderNo:   "ORD-A2",
		ImageURLs: []string{"https://cdn.zhuifen.cn/v2.jpg"},
	}, t1.Add(20*time.Minute))
	if err != nil || !s2.Success || s2.Status != model.GrantStatusPendingReview {
		t.Fatalf("resubmit V2 failed: %+v err=%v", s2, err)
	}
	accAfterResubmit1, _ := svcCtx.ChasePointModel.FindAccountByUserID(301)
	if accAfterResubmit1.PendingPoints != expectedTotal {
		t.Fatalf("expected pending restored on resubmit V2, got %d want %d", accAfterResubmit1.PendingPoints, expectedTotal)
	}
	g1Resubmitted, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(301, 9001)
	if g1Resubmitted.RejectReason != "" || g1Resubmitted.VoucherId != s2.VoucherId {
		t.Fatalf("expected reject_reason cleared and voucher updated, got %+v", g1Resubmitted)
	}

	if _, err := ReviewChaseVoucher(context.Background(), svcCtx, 99, s2.VoucherId, "reject", "仍缺订单时间", t1.Add(25*time.Minute)); err != nil {
		t.Fatalf("reject V2 failed (should not hit idempotency conflict): %v", err)
	}
	accAfterReject2, _ := svcCtx.ChasePointModel.FindAccountByUserID(301)
	if accAfterReject2.PendingPoints != expectedTotal-g1.Points {
		t.Fatalf("expected pending deducted again on reject2, got %d want %d", accAfterReject2.PendingPoints, expectedTotal-g1.Points)
	}

	// 3. P1-4 + P1-2: 对局 9002 在星牌A馆上传待审凭证 V3，校验仅同场馆 6 小时内可查可复用（跨场馆/超 6 小时均拒绝）
	s3, err := SubmitChaseVoucher(context.Background(), svcCtx, 301, SubmitChaseVoucherInput{
		MatchId:   9002,
		VenueId:   10,
		VenueName: "星牌A馆",
		OrderNo:   "ORD-A3",
		ImageURLs: []string{"https://cdn.zhuifen.cn/v3.jpg"},
	}, t2.Add(5*time.Minute))
	if err != nil || !s3.Success {
		t.Fatalf("submit V3 failed: %+v err=%v", s3, err)
	}
	if err := svcCtx.DB.Model(&model.ChasePointVoucher{}).Where("id = ?", s3.VoucherId).Update("created_at", now.Add(-10*time.Minute)).Error; err != nil {
		t.Fatalf("set V3 created_at: %v", err)
	}

	candsSameVenue, err := svcCtx.ChasePointModel.ListReusableVouchers(301, now.Add(-VoucherReuseWindow), 10, "星牌A馆", 20)
	if err != nil || len(candsSameVenue) != 1 || candsSameVenue[0].Id != s3.VoucherId {
		t.Fatalf("expected V3 reusable for same venue within 6h, got %+v err=%v", candsSameVenue, err)
	}
	candsOtherVenue, err := svcCtx.ChasePointModel.ListReusableVouchers(301, now.Add(-VoucherReuseWindow), 20, "星牌B馆", 20)
	if err != nil || len(candsOtherVenue) != 0 {
		t.Fatalf("expected cross-venue excluded, got %+v err=%v", candsOtherVenue, err)
	}

	// 跨场馆直接传 reuse_voucher_id 提交应被拦截
	crossReuse, err := SubmitChaseVoucher(context.Background(), svcCtx, 301, SubmitChaseVoucherInput{
		MatchId:        9003,
		ReuseVoucherId: s3.VoucherId,
		VenueId:        20,
		VenueName:      "星牌B馆",
	}, now)
	if err != nil || crossReuse.Success {
		t.Fatalf("expected cross-venue reuse blocked, got %+v err=%v", crossReuse, err)
	}

	// 超过 6 小时窗口（对局距今 7h 且凭证创建于 7h 前）应被拦截
	expiredReuseMatchAt := t2.Add(7 * time.Hour)
	_ = svcCtx.DB.Model(&model.Match{}).Where("id = ?", 9003).Update("completed_at", expiredReuseMatchAt).Error
	_ = svcCtx.DB.Model(&model.ChasePointMatchGrant{}).Where("match_id = ? AND user_id = ?", 9003, 301).Update("match_completed_at", expiredReuseMatchAt).Error
	g3Updated, _ := svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(301, 9003)
	v3Loaded, _ := svcCtx.ChasePointModel.FindVoucherByID(s3.VoucherId)
	if IsVoucherWithinReuseWindow(g3Updated, v3Loaded, g2, now) {
		t.Fatalf("expected >6h match gap excluded from reuse window")
	}
	// 还原 9003 完成时间为 t3，测驳回后的 9001 通过复用同馆 6h 待审 V3 重提并审核入账
	_ = svcCtx.DB.Model(&model.Match{}).Where("id = ?", 9003).Update("completed_at", t3).Error
	_ = svcCtx.DB.Model(&model.ChasePointMatchGrant{}).Where("match_id = ? AND user_id = ?", 9003, 301).Update("match_completed_at", t3).Error

	reuseResub, err := SubmitChaseVoucher(context.Background(), svcCtx, 301, SubmitChaseVoucherInput{
		MatchId:        9001,
		ReuseVoucherId: s3.VoucherId,
		VenueId:        10,
		VenueName:      "星牌A馆",
	}, now)
	if err != nil || !reuseResub.Success || reuseResub.VoucherId != s3.VoucherId {
		t.Fatalf("expected rejected 9001 to resubmit by reusing same-venue 6h pending V3, got %+v err=%v", reuseResub, err)
	}
	if _, err := ReviewChaseVoucher(context.Background(), svcCtx, 99, s3.VoucherId, "approve", "", now.Add(time.Minute)); err != nil {
		t.Fatalf("approve V3 (linked to 9001+9002) failed: %v", err)
	}
	accApproved, _ := svcCtx.ChasePointModel.FindAccountByUserID(301)
	if accApproved.AvailablePoints != g1.Points+g2.Points || accApproved.PendingPoints != g3.Points {
		t.Fatalf("expected available=%d pending=%d after approving V3, got %+v", g1.Points+g2.Points, g3.Points, accApproved)
	}

	// 4. 超过 48h 后，已驳回的 9003（先提交再驳回）不可重提，且不误扣 pending_points
	s4, _ := SubmitChaseVoucher(context.Background(), svcCtx, 301, SubmitChaseVoucherInput{
		MatchId:   9003,
		VenueId:   10,
		VenueName: "星牌A馆",
		ImageURLs: []string{"https://cdn.zhuifen.cn/v4.jpg"},
	}, now)
	_, _ = ReviewChaseVoucher(context.Background(), svcCtx, 99, s4.VoucherId, "reject", "超期前驳回", now.Add(2*time.Minute))
	accBeforeLate, _ := svcCtx.ChasePointModel.FindAccountByUserID(301)
	lateResub, err := SubmitChaseVoucher(context.Background(), svcCtx, 301, SubmitChaseVoucherInput{
		MatchId:   9003,
		VenueId:   10,
		VenueName: "星牌A馆",
		ImageURLs: []string{"https://cdn.zhuifen.cn/v5.jpg"},
	}, t3.Add(49*time.Hour))
	if err != nil || lateResub.Success {
		t.Fatalf("expected rejected grant past 48h deadline refused, got %+v err=%v", lateResub, err)
	}
	accAfterLate, _ := svcCtx.ChasePointModel.FindAccountByUserID(301)
	if accAfterLate.PendingPoints != accBeforeLate.PendingPoints {
		t.Fatalf("expected pending unchanged on refused late resubmit: %d vs %d", accBeforeLate.PendingPoints, accAfterLate.PendingPoints)
	}
}

func TestPRDVitalityAvailableCardsCountSeparatesUnclaimedMemberDailyCard(t *testing.T) {
	svcCtx := newVitalityChaseAcceptanceSvc(t)
	loc := BizLocation(svcCtx)
	day1 := time.Date(2026, 12, 6, 12, 0, 0, 0, loc)
	seedVitalityChaseSeason(t, svcCtx, time.Date(2026, 12, 1, 0, 0, 0, 0, loc), time.Date(2026, 12, 31, 0, 0, 0, 0, loc), 1, "S12")
	memberExp := day1.AddDate(0, 1, 0)
	seedAcceptanceUser(t, svcCtx, 401, "未领卡会员", &memberExp)
	seedAcceptanceUser(t, svcCtx, 402, "对手", nil)
	seedAcceptanceRanking(t, svcCtx, 401, 3, 1500, 15)
	seedAcceptanceRanking(t, svcCtx, 402, 3, 1500, 15)

	for i := 1; i <= 3; i++ {
		runTestRankedMatch(t, svcCtx, int64(9400+i), 401, 402, false, 5, day1.Add(time.Duration(i)*time.Minute))
	}

	snap, err := ComputeVitalitySnapshot(svcCtx, 401, day1.Add(10*time.Minute))
	if err != nil {
		t.Fatalf("ComputeVitalitySnapshot failed: %v", err)
	}
	if snap.AvailableReviveCardsCount != len(snap.AvailableCards) || snap.AvailableReviveCardsCount != 0 {
		t.Fatalf("expected bag card count strictly 0 before claiming member daily card, got count=%d len=%d", snap.AvailableReviveCardsCount, len(snap.AvailableCards))
	}
	if snap.MemberDailyCardClaimed || !snap.HasAvailableReviveCard {
		t.Fatalf("expected unclaimed member daily card still flags HasAvailableReviveCard=true, got claimed=%v hasCard=%v", snap.MemberDailyCardClaimed, snap.HasAvailableReviveCard)
	}

	_ = svcCtx.DB.Transaction(func(tx *gorm.DB) error {
		gate, err := CheckRankedVitalityGateWithTx(tx, svcCtx, 401, 402, day1.Add(11*time.Minute))
		if err != nil || !gate.Blocked || !gate.HasReviveCard || gate.AvailableReviveCards != 0 {
			t.Fatalf("expected gate blocked with HasReviveCard=true and AvailableReviveCards=0, got %+v err=%v", gate, err)
		}
		return nil
	})
}
