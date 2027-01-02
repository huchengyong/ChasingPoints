package venue

import (
	"context"
	"fmt"
	"testing"
	"time"

	"chasing_points/internal/model"
	"chasing_points/internal/observability"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	miniredis "github.com/alicebob/miniredis/v2"
	"github.com/redis/go-redis/v9"
	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func setupVenueDetailTestEnv(t *testing.T) (*svc.ServiceContext, *gorm.DB) {
	t.Helper()
	miniRedis := miniredis.RunT(t)
	client := redis.NewClient(&redis.Options{Addr: miniRedis.Addr()})
	t.Cleanup(func() { _ = client.Close() })
	ResetVenueCacheForTest()

	shanghai := time.FixedZone("Asia/Shanghai", 8*3600)
	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{
		Logger:  observability.NewGormLogger(time.Hour),
		NowFunc: func() time.Time { return time.Now().In(shanghai) },
	})
	if err != nil {
		t.Fatalf("open sqlite: %v", err)
	}
	if err := db.AutoMigrate(&model.Venue{}, &model.VenueCheckin{}, &model.User{}); err != nil {
		t.Fatalf("migrate test schema: %v", err)
	}

	svcCtx := &svc.ServiceContext{
		DB:                db,
		Redis:             client,
		VenueModel:        model.NewVenueModel(db),
		VenueCheckinModel: model.NewVenueCheckinModel(db),
		UserModel:         model.NewUserModel(db),
	}
	return svcCtx, db
}

func TestGetVenueDetailComputesDistanceDedupsRecentCheckinsAndIsolatesViewerCache(t *testing.T) {
	svcCtx, db := setupVenueDetailTestEnv(t)

	if err := svcCtx.VenueModel.Create(&model.Venue{
		Id:            10,
		Name:          "星轨台球",
		Address:       "科苑路 8 号",
		City:          "深圳市",
		District:      "南山区",
		FullAddress:   "深圳市南山区科苑路 8 号",
		Latitude:      22.540796,
		Longitude:     113.917176,
		Phone:         "0755-12345678",
		Images:        `["https://cdn.example.com/v1.jpg"]`,
		BusinessHours: "10:00-24:00",
		TableCount:    18,
		PriceRange:    "38-68 元/小时",
		Description:   "专业中式八球俱乐部",
		Status:        model.VenueStatusPublished,
		GeoStatus:     model.VenueGeoStatusSuccess,
	}); err != nil {
		t.Fatalf("seed venue: %v", err)
	}

	deletedAt := gorm.DeletedAt{Time: time.Now().Add(-time.Hour), Valid: true}
	for _, user := range []model.User{
		{Id: 101, Nickname: "阿伟", Avatar: "https://cdn.example.com/u101.png", Status: 1},
		{Id: 102, Nickname: "小林", Avatar: "https://cdn.example.com/u102.png", Status: 1},
		{Id: 103, Nickname: "已注销", Avatar: "https://cdn.example.com/u103.png", Status: 1, DeletedAt: deletedAt},
	} {
		u := user
		if err := db.Create(&u).Error; err != nil {
			t.Fatalf("seed user %d: %v", u.Id, err)
		}
	}

	now := time.Now().In(time.FixedZone("Asia/Shanghai", 8*3600))
	todayStart := time.Date(now.Year(), now.Month(), now.Day(), 0, 0, 0, 0, now.Location())
	// 用户 101 两天各有一次打卡，应只保留最新一条；用户 103 已软删除，应降级展示。
	// 使用当天零点作为基准，避免北京时间 00:00-01:00 之间跑单测时跨天。
	checkins := []model.VenueCheckin{
		{Id: 1, VenueId: 10, UserId: 101, CreatedAt: todayStart.Add(-48 * time.Hour)},
		{Id: 2, VenueId: 10, UserId: 103, CreatedAt: todayStart.Add(-2 * time.Hour)},
		{Id: 3, VenueId: 10, UserId: 102, CreatedAt: todayStart.Add(-1 * time.Hour)},
		{Id: 4, VenueId: 10, UserId: 101, CreatedAt: todayStart.Add(time.Second)},
	}
	if err := db.Create(&checkins).Error; err != nil {
		t.Fatalf("seed checkins: %v", err)
	}

	// 1) 匿名访问：验证动态距离、去重与倒序、已注销降级、固定 SQL 次数
	anonMetrics := observability.NewRequestMetrics(time.Now())
	anonCtx := observability.WithRequestMetrics(context.Background(), anonMetrics)
	anonResp, err := NewGetVenueDetailLogic(anonCtx, svcCtx).GetVenueDetail(&types.GetVenueDetailReq{
		VenueId:   10,
		Latitude:  22.550796,
		Longitude: 113.917176,
	})
	if err != nil {
		t.Fatalf("anonymous detail err: %v", err)
	}
	if !anonResp.Success || anonResp.Venue == nil {
		t.Fatalf("expected published venue detail, got %+v", anonResp)
	}
	if anonResp.HasCheckedIn {
		t.Fatalf("anonymous viewer must have has_checked_in=false")
	}
	if anonResp.Venue.CheckinCount != 4 {
		t.Fatalf("expected checkin_count=4, got %d", anonResp.Venue.CheckinCount)
	}
	if anonResp.Venue.Distance < 1000 || anonResp.Venue.Distance > 1200 {
		t.Fatalf("expected distance around ~1111m, got %v", anonResp.Venue.Distance)
	}
	if len(anonResp.RecentCheckins) != 3 {
		t.Fatalf("expected 3 deduplicated recent checkins, got %+v", anonResp.RecentCheckins)
	}
	if anonResp.RecentCheckins[0].UserId != 101 || anonResp.RecentCheckins[1].UserId != 102 || anonResp.RecentCheckins[2].UserId != 103 {
		t.Fatalf("unexpected recent checkin order: %+v", anonResp.RecentCheckins)
	}
	if anonResp.RecentCheckins[2].Nickname != model.DeletedUserDisplayName || anonResp.RecentCheckins[2].Avatar != "" {
		t.Fatalf("deleted user should fall back safely: %+v", anonResp.RecentCheckins[2])
	}
	if anonMetrics.Snapshot().SQLCount > 5 {
		t.Fatalf("expected bounded SQL queries for cold venue detail, got %d", anonMetrics.Snapshot().SQLCount)
	}

	// 2) 用户 101 命中共享缓存：应返回 has_checked_in=true 且不串用上次距离
	ctx101 := context.WithValue(context.Background(), "user_id", int64(101))
	resp101, err := NewGetVenueDetailLogic(ctx101, svcCtx).GetVenueDetail(&types.GetVenueDetailReq{VenueId: 10})
	if err != nil || !resp101.Success || resp101.Venue == nil {
		t.Fatalf("user 101 detail err=%v resp=%+v", err, resp101)
	}
	if !resp101.HasCheckedIn {
		t.Fatalf("expected user 101 has_checked_in=true")
	}
	if resp101.Venue.Distance != 0 {
		t.Fatalf("expected distance=0 when request omits coordinate, got %v", resp101.Venue.Distance)
	}

	// 3) 用户 102 同一日内未打卡（上一次为 1 小时前但在同一天？改成确保用户 104 未打卡）
	ctx104 := context.WithValue(context.Background(), "user_id", int64(104))
	resp104, err := NewGetVenueDetailLogic(ctx104, svcCtx).GetVenueDetail(&types.GetVenueDetailReq{
		VenueId:   10,
		Latitude:  22.540796,
		Longitude: 113.927176,
	})
	if err != nil || !resp104.Success || resp104.Venue == nil {
		t.Fatalf("user 104 detail err=%v resp=%+v", err, resp104)
	}
	if resp104.HasCheckedIn {
		t.Fatalf("user 104 has_checked_in must remain false even after user 101 hit cache")
	}
	if resp104.Venue.Distance <= 0 {
		t.Fatalf("expected user 104 distance > 0, got %v", resp104.Venue.Distance)
	}
}

func TestVenueDetailAndCheckinRejectUnpublishedOrDuplicateVenuesAndInvalidateCache(t *testing.T) {
	svcCtx, _ := setupVenueDetailTestEnv(t)

	for i, tc := range []struct {
		id    int64
		st    int
		dupOf *int64
	}{
		{id: 21, st: model.VenueStatusHidden},
		{id: 22, st: model.VenueStatusPending},
		{id: 23, st: model.VenueStatusRejected},
		{id: 24, st: model.VenueStatusPublished, dupOf: func() *int64 { v := int64(10); return &v }()},
	} {
		if err := svcCtx.VenueModel.Create(&model.Venue{
			Id:                 tc.id,
			Name:               fmt.Sprintf("不可见球馆-%d", i),
			Address:            fmt.Sprintf("地址-%d", i),
			City:               "深圳",
			FullAddress:        fmt.Sprintf("深圳地址-%d", i),
			Status:             tc.st,
			DuplicateOfVenueId: tc.dupOf,
		}); err != nil {
			t.Fatalf("seed unpublished venue %d: %v", tc.id, err)
		}

		detailResp, err := NewGetVenueDetailLogic(context.Background(), svcCtx).GetVenueDetail(&types.GetVenueDetailReq{VenueId: tc.id})
		if err != nil || !detailResp.Success || detailResp.Venue != nil {
			t.Fatalf("unpublished/duplicate venue %d must return Success=true Venue=nil, got err=%v resp=%+v", tc.id, err, detailResp)
		}

		checkinCtx := context.WithValue(context.Background(), "user_id", int64(501))
		checkinResp, err := NewCheckinVenueLogic(checkinCtx, svcCtx).CheckinVenue(&types.CheckinVenueReq{VenueId: tc.id})
		if err != nil || checkinResp.Success {
			t.Fatalf("unpublished/duplicate venue %d must reject checkin, got err=%v resp=%+v", tc.id, err, checkinResp)
		}
	}

	// 已发布球馆：先预热缓存，再打卡，详情必须立即刷新数量与到访记录
	if err := svcCtx.VenueModel.Create(&model.Venue{
		Id:          30,
		Name:        "可打卡球馆",
		Address:     "海德三道 10 号",
		City:        "深圳市",
		FullAddress: "深圳市海德三道 10 号",
		Status:      model.VenueStatusPublished,
		GeoStatus:   model.VenueGeoStatusSuccess,
	}); err != nil {
		t.Fatalf("seed published venue: %v", err)
	}
	if err := svcCtx.UserModel.Create(&model.User{Id: 601, Nickname: "打卡王", Status: 1}); err != nil {
		t.Fatalf("seed user 601: %v", err)
	}

	before, err := NewGetVenueDetailLogic(context.Background(), svcCtx).GetVenueDetail(&types.GetVenueDetailReq{VenueId: 30})
	if err != nil || before.Venue == nil || before.Venue.CheckinCount != 0 {
		t.Fatalf("before checkin unexpected: err=%v resp=%+v", err, before)
	}

	ctx601 := context.WithValue(context.Background(), "user_id", int64(601))
	checkinResp, err := NewCheckinVenueLogic(ctx601, svcCtx).CheckinVenue(&types.CheckinVenueReq{VenueId: 30})
	if err != nil || !checkinResp.Success {
		t.Fatalf("checkin failed: err=%v resp=%+v", err, checkinResp)
	}

	after, err := NewGetVenueDetailLogic(ctx601, svcCtx).GetVenueDetail(&types.GetVenueDetailReq{VenueId: 30})
	if err != nil || after.Venue == nil {
		t.Fatalf("after checkin detail failed: err=%v resp=%+v", err, after)
	}
	if after.Venue.CheckinCount != 1 || !after.HasCheckedIn || len(after.RecentCheckins) != 1 || after.RecentCheckins[0].UserId != 601 {
		t.Fatalf("expected immediate cache invalidation after checkin, got %+v", after)
	}
}
