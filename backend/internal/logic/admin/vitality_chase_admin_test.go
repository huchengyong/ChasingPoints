package admin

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

func newVitalityChaseAdminTestSvc(t *testing.T) *svc.ServiceContext {
	t.Helper()
	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite db: %v", err)
	}
	if err := db.AutoMigrate(&model.User{}, &model.RankChangeLog{}); err != nil {
		t.Fatalf("auto migrate base: %v", err)
	}
	testsupport.EnsureVitalityChaseSchema(t, db)
	sqlDB, err := db.DB()
	if err != nil {
		t.Fatalf("get sql db: %v", err)
	}
	sqlDB.SetMaxOpenConns(1)
	t.Cleanup(func() { _ = sqlDB.Close() })

	return &svc.ServiceContext{
		DB:                       db,
		UserModel:                model.NewUserModel(db),
		VitalityChaseConfigModel: model.NewVitalityChaseConfigModel(db),
		VitalityModel:            model.NewVitalityModel(db),
		ChasePointModel:          model.NewChasePointModel(db),
	}
}

func TestAdminVitalityChaseWorkflows(t *testing.T) {
	svcCtx := newVitalityChaseAdminTestSvc(t)
	ctx := adminTestCtx(88)
	_ = svcCtx.UserModel.Create(&model.User{Id: 501, Nickname: "球友501", Status: 1})
	_ = svcCtx.UserModel.Create(&model.User{Id: 502, Nickname: "球友502", Status: 1})

	// 1. 配置读取与更新
	getCfgResp, err := NewAdminGetVitalityChaseConfigLogic(ctx, svcCtx).AdminGetVitalityChaseConfig()
	if err != nil || !getCfgResp.Success || getCfgResp.Config.MaxVitality != 3 {
		t.Fatalf("get default config failed: %+v err=%v", getCfgResp, err)
	}
	updatedCfg := getCfgResp.Config
	updatedCfg.VitalityGateEnabled = true
	updatedCfg.ChasePointsEnabled = true
	updatedCfg.MaxVitality = 4
	updResp, err := NewAdminUpdateVitalityChaseConfigLogic(ctx, svcCtx).AdminUpdateVitalityChaseConfig(&types.AdminUpdateVitalityChaseConfigReq{
		Config: updatedCfg,
	})
	if err != nil || !updResp.Success {
		t.Fatalf("update config failed: %+v err=%v", updResp, err)
	}
	getCfgResp2, _ := NewAdminGetVitalityChaseConfigLogic(ctx, svcCtx).AdminGetVitalityChaseConfig()
	if !getCfgResp2.Config.VitalityGateEnabled || getCfgResp2.Config.MaxVitality != 4 {
		t.Fatalf("expected updated config, got %+v", getCfgResp2.Config)
	}

	// 2. 凭证队列筛选与驳回/通过
	now := time.Now()
	_ = svcCtx.DB.Transaction(func(tx *gorm.DB) error {
		acc, _ := svcCtx.ChasePointModel.EnsureAccountForUpdateWithTx(tx, 501)
		acc.PendingPoints = 45
		_ = svcCtx.ChasePointModel.SaveAccountWithTx(tx, acc)
		_, _ = svcCtx.ChasePointModel.CreateMatchGrantIfAbsentWithTx(tx, &model.ChasePointMatchGrant{
			UserId: 501, MatchId: 9001, OpponentUserId: 502, GameType: 3, Points: 45,
			Status: model.GrantStatusPendingVoucher, MatchCompletedAt: now, BizDate: logicx.BizDateAt(svcCtx, now),
		})
		return nil
	})
	sub, _ := logicx.SubmitChaseVoucher(context.Background(), svcCtx, 501, logicx.SubmitChaseVoucherInput{
		MatchId:   9001,
		VenueName: "台球俱乐部",
		OrderNo:   "ADM-001",
		ImageURLs: []string{"https://cdn.zhuifen.cn/v1.jpg"},
	}, now)
	if !sub.Success {
		t.Fatalf("submit voucher failed: %+v", sub)
	}
	listResp, err := NewAdminListChaseVouchersLogic(ctx, svcCtx).AdminListChaseVouchers(&types.AdminListChaseVouchersReq{
		Status: "pending", Suspicious: -1, Page: 1, PageSize: 20,
	})
	if err != nil || !listResp.Success || listResp.Total != 1 || listResp.List[0].TotalPoints != 45 {
		t.Fatalf("list vouchers mismatch: %+v err=%v", listResp, err)
	}
	revResp, err := NewAdminReviewChaseVoucherLogic(ctx, svcCtx).AdminReviewChaseVoucher(&types.AdminReviewChaseVoucherReq{
		VoucherId: sub.VoucherId, Action: "approve",
	})
	if err != nil || !revResp.Success {
		t.Fatalf("approve voucher failed: %+v err=%v", revResp, err)
	}

	// 3. 调整、冻结与用户详情查询
	adjResp, _ := NewAdminAdjustChasePointsLogic(ctx, svcCtx).AdminAdjustChasePoints(&types.AdminAdjustChasePointsReq{
		UserId: 501, Delta: 100, Reason: "活动补偿",
	})
	frzResp, _ := NewAdminFreezeChasePointsLogic(ctx, svcCtx).AdminFreezeChasePoints(&types.AdminFreezeChasePointsReq{
		UserId: 501, Frozen: true, Reason: "风控核查",
	})
	if !adjResp.Success || !frzResp.Success {
		t.Fatalf("adjust/freeze failed: adj=%+v frz=%+v", adjResp, frzResp)
	}
	userResp, err := NewAdminGetUserVitalityChaseLogic(ctx, svcCtx).AdminGetUserVitalityChase(&types.AdminGetUserVitalityChaseReq{
		UserId: 501, Page: 1, PageSize: 20,
	})
	if err != nil || !userResp.Success || userResp.AvailablePoints != 145 || !userResp.Frozen || userResp.MaxVitality != 4 {
		t.Fatalf("get user detail mismatch: %+v err=%v", userResp, err)
	}

	// 4. 对局作废与日报统计
	voidResp, _ := NewAdminVoidMatchChasePointsLogic(ctx, svcCtx).AdminVoidMatchChasePoints(&types.AdminVoidMatchChasePointsReq{
		MatchId: 9001, Reason: "无效局冲正",
	})
	if !voidResp.Success {
		t.Fatalf("void match failed: %+v", voidResp)
	}
	today := logicx.BizDateAt(svcCtx, now)
	reportResp, err := NewAdminVitalityChaseDailyReportLogic(ctx, svcCtx).AdminVitalityChaseDailyReport(&types.AdminVitalityChaseDailyReportReq{
		StartDate: today, EndDate: today,
	})
	if err != nil || !reportResp.Success || len(reportResp.Rows) != 1 || reportResp.CirculatingAvailableTotal != 100 {
		t.Fatalf("daily report mismatch: %+v err=%v", reportResp, err)
	}
}

func TestAdminVoidMatchClosesOrphanPendingVoucher(t *testing.T) {
	svcCtx := newVitalityChaseAdminTestSvc(t)
	ctx := adminTestCtx(88)
	_ = svcCtx.UserModel.Create(&model.User{Id: 601, Nickname: "球友601", Status: 1})
	_ = svcCtx.UserModel.Create(&model.User{Id: 602, Nickname: "球友602", Status: 1})
	getCfgResp, err := NewAdminGetVitalityChaseConfigLogic(ctx, svcCtx).AdminGetVitalityChaseConfig()
	if err != nil || !getCfgResp.Success {
		t.Fatalf("get default config failed: %+v err=%v", getCfgResp, err)
	}
	cfg := getCfgResp.Config
	cfg.VitalityGateEnabled = true
	cfg.ChasePointsEnabled = true
	cfg.MaxVitality = 4
	_, _ = NewAdminUpdateVitalityChaseConfigLogic(ctx, svcCtx).AdminUpdateVitalityChaseConfig(&types.AdminUpdateVitalityChaseConfigReq{
		Config: cfg,
	})

	now := time.Now()
	_ = svcCtx.DB.Transaction(func(tx *gorm.DB) error {
		acc, _ := svcCtx.ChasePointModel.EnsureAccountForUpdateWithTx(tx, 601)
		acc.PendingPoints = 90
		_ = svcCtx.ChasePointModel.SaveAccountWithTx(tx, acc)
		_, _ = svcCtx.ChasePointModel.CreateMatchGrantIfAbsentWithTx(tx, &model.ChasePointMatchGrant{
			UserId: 601, MatchId: 9101, OpponentUserId: 602, GameType: 3, Points: 40,
			Status: model.GrantStatusPendingVoucher, MatchCompletedAt: now, BizDate: logicx.BizDateAt(svcCtx, now),
		})
		_, _ = svcCtx.ChasePointModel.CreateMatchGrantIfAbsentWithTx(tx, &model.ChasePointMatchGrant{
			UserId: 601, MatchId: 9102, OpponentUserId: 602, GameType: 3, Points: 50,
			Status: model.GrantStatusPendingVoucher, MatchCompletedAt: now, BizDate: logicx.BizDateAt(svcCtx, now),
		})
		return nil
	})

	// 场景 A：单独绑定 pending 凭证的对局 9101 被作废，凭证自动关闭为 rejected 并退出待审核队列
	subSingle, err := logicx.SubmitChaseVoucher(context.Background(), svcCtx, 601, logicx.SubmitChaseVoucherInput{
		MatchId: 9101, VenueId: 11, VenueName: "测试球馆", ImageURLs: []string{"https://cdn.zhuifen.cn/va.jpg"},
	}, now)
	if err != nil || !subSingle.Success {
		t.Fatalf("submit single voucher failed: %+v err=%v", subSingle, err)
	}
	voidSingle, err := NewAdminVoidMatchChasePointsLogic(ctx, svcCtx).AdminVoidMatchChasePoints(&types.AdminVoidMatchChasePointsReq{
		MatchId: 9101, Reason: "对局作废闭环",
	})
	if err != nil || !voidSingle.Success {
		t.Fatalf("void 9101 failed: %+v err=%v", voidSingle, err)
	}
	vSingle, _ := svcCtx.ChasePointModel.FindVoucherByID(subSingle.VoucherId)
	if vSingle == nil || vSingle.Status != model.VoucherStatusRejected || vSingle.RejectReason != "关联对局已判无效：对局作废闭环" {
		t.Fatalf("expected single pending voucher auto-rejected, got %+v", vSingle)
	}
	pendingList, _ := NewAdminListChaseVouchersLogic(ctx, svcCtx).AdminListChaseVouchers(&types.AdminListChaseVouchersReq{
		Status: "pending", Suspicious: -1, Page: 1, PageSize: 20,
	})
	if pendingList.Total != 0 {
		t.Fatalf("expected 0 pending vouchers after solo void, got %d", pendingList.Total)
	}

	// 场景 B：复用同一 pending 凭证的对局 9102 + 9103，作废 9102 时凭证保持 pending，再作废 9103 时才自动关闭
	_ = svcCtx.DB.Transaction(func(tx *gorm.DB) error {
		acc, _ := svcCtx.ChasePointModel.EnsureAccountForUpdateWithTx(tx, 601)
		acc.PendingPoints += 30
		_ = svcCtx.ChasePointModel.SaveAccountWithTx(tx, acc)
		_, _ = svcCtx.ChasePointModel.CreateMatchGrantIfAbsentWithTx(tx, &model.ChasePointMatchGrant{
			UserId: 601, MatchId: 9103, OpponentUserId: 602, GameType: 3, Points: 30,
			Status: model.GrantStatusPendingVoucher, MatchCompletedAt: now, BizDate: logicx.BizDateAt(svcCtx, now),
		})
		return nil
	})
	subShared1, _ := logicx.SubmitChaseVoucher(context.Background(), svcCtx, 601, logicx.SubmitChaseVoucherInput{
		MatchId: 9102, VenueId: 11, VenueName: "测试球馆", ImageURLs: []string{"https://cdn.zhuifen.cn/vb.jpg"},
	}, now)
	subShared2, _ := logicx.SubmitChaseVoucher(context.Background(), svcCtx, 601, logicx.SubmitChaseVoucherInput{
		MatchId: 9103, ReuseVoucherId: subShared1.VoucherId, VenueId: 11, VenueName: "测试球馆",
	}, now)
	if !subShared1.Success || !subShared2.Success || subShared2.VoucherId != subShared1.VoucherId {
		t.Fatalf("submit shared voucher failed: s1=%+v s2=%+v", subShared1, subShared2)
	}
	_, _ = NewAdminVoidMatchChasePointsLogic(ctx, svcCtx).AdminVoidMatchChasePoints(&types.AdminVoidMatchChasePointsReq{
		MatchId: 9102, Reason: "仅作废首局",
	})
	vMid, _ := svcCtx.ChasePointModel.FindVoucherByID(subShared1.VoucherId)
	if vMid == nil || vMid.Status != model.VoucherStatusPending {
		t.Fatalf("expected shared voucher to stay pending while 9103 pending_review, got %+v", vMid)
	}
	_, _ = NewAdminVoidMatchChasePointsLogic(ctx, svcCtx).AdminVoidMatchChasePoints(&types.AdminVoidMatchChasePointsReq{
		MatchId: 9103, Reason: "末局也作废",
	})
	vEnd, _ := svcCtx.ChasePointModel.FindVoucherByID(subShared1.VoucherId)
	if vEnd == nil || vEnd.Status != model.VoucherStatusRejected || vEnd.RejectReason != "关联对局已判无效：末局也作废" {
		t.Fatalf("expected shared voucher rejected once all grants voided, got %+v", vEnd)
	}
}
