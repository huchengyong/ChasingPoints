package admin

import (
	"context"
	"testing"
	"time"

	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/testsupport"
	"chasing_points/internal/types"

	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func newAdminReviewVenueTestSvc(t *testing.T) *svc.ServiceContext {
	t.Helper()

	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite db: %v", err)
	}
	if err := testsupport.PrepareFavoriteVenueRewardSchema(db); err != nil {
		t.Fatalf("prepare favorite venue reward schema: %v", err)
	}

	return &svc.ServiceContext{
		DB:                             db,
		UserModel:                      model.NewUserModel(db),
		VenueModel:                     model.NewVenueModel(db),
		FavoriteVenueRewardConfigModel: model.NewFavoriteVenueRewardConfigModel(db),
		FavoriteVenueRewardRecordModel: model.NewFavoriteVenueRewardRecordModel(db),
	}
}

func seedReviewRewardConfig(t *testing.T, svcCtx *svc.ServiceContext, enabled bool) {
	t.Helper()

	if err := svcCtx.FavoriteVenueRewardConfigModel.Upsert(&model.FavoriteVenueRewardConfig{
		ActivityKey:       model.FavoriteVenueRewardActivityKey,
		Enabled:           enabled,
		PopupEnabled:      enabled,
		RewardDays:        30,
		NewUserWindowDays: 7,
	}); err != nil {
		t.Fatalf("seed reward config: %v", err)
	}
}

func seedReviewUser(t *testing.T, svcCtx *svc.ServiceContext, user *model.User) {
	t.Helper()
	if err := svcCtx.UserModel.Create(user); err != nil {
		t.Fatalf("create user: %v", err)
	}
}

func seedReviewVenue(t *testing.T, svcCtx *svc.ServiceContext, venue *model.Venue) {
	t.Helper()
	if err := svcCtx.VenueModel.Create(venue); err != nil {
		t.Fatalf("create venue: %v", err)
	}
}

func TestAdminReviewVenueApprovesAndGrantsReward(t *testing.T) {
	svcCtx := newAdminReviewVenueTestSvc(t)
	seedReviewRewardConfig(t, svcCtx, true)
	seedReviewUser(t, svcCtx, &model.User{
		Id:        301,
		Nickname:  "奖励用户",
		CreatedAt: time.Now().Add(-2 * 24 * time.Hour),
	})
	seedReviewVenue(t, svcCtx, &model.Venue{
		Id:          401,
		Name:        "南山球馆",
		Address:     "高新南一道",
		City:        "深圳",
		District:    "南山区",
		FullAddress: "深圳南山区高新南一道",
		OwnerUserId: 301,
		Status:      model.VenueStatusPending,
		GeoStatus:   model.VenueGeoStatusSuccess,
		CreatedAt:   time.Now().Add(-12 * time.Hour),
	})

	logic := NewAdminReviewVenueLogic(context.Background(), svcCtx)
	resp, err := logic.AdminReviewVenue(&types.AdminVenueReviewReq{
		VenueId: 401,
		Status:  1,
	})
	if err != nil {
		t.Fatalf("approve venue: %v", err)
	}
	if !resp.Success || resp.Code != 0 {
		t.Fatalf("expected success approve resp, got %#v", resp)
	}

	venue, err := svcCtx.VenueModel.FindById(401)
	if err != nil {
		t.Fatalf("find updated venue: %v", err)
	}
	if venue == nil || venue.Status != model.VenueStatusPublished {
		t.Fatalf("expected published venue, got %#v", venue)
	}

	user, err := svcCtx.UserModel.FindById(301)
	if err != nil {
		t.Fatalf("find rewarded user: %v", err)
	}
	if user == nil || user.MemberExpiresAt == nil {
		t.Fatalf("expected rewarded member expiry, got %#v", user)
	}

	record, err := svcCtx.FavoriteVenueRewardRecordModel.FindByActivityAndUser(model.FavoriteVenueRewardActivityKey, 301)
	if err != nil {
		t.Fatalf("find reward record: %v", err)
	}
	if record == nil || record.VenueId != 401 {
		t.Fatalf("expected reward record for venue 401, got %#v", record)
	}
}

func TestAdminReviewVenueSkipsRewardWhenConfigDisabled(t *testing.T) {
	svcCtx := newAdminReviewVenueTestSvc(t)
	seedReviewRewardConfig(t, svcCtx, false)
	seedReviewUser(t, svcCtx, &model.User{
		Id:        302,
		Nickname:  "无奖励用户",
		CreatedAt: time.Now().Add(-2 * 24 * time.Hour),
	})
	seedReviewVenue(t, svcCtx, &model.Venue{
		Id:          402,
		Name:        "福田球馆",
		Address:     "中心路 8 号",
		City:        "深圳",
		District:    "福田区",
		FullAddress: "深圳福田区中心路8号",
		OwnerUserId: 302,
		Status:      model.VenueStatusPending,
		GeoStatus:   model.VenueGeoStatusSuccess,
		CreatedAt:   time.Now().Add(-12 * time.Hour),
	})

	logic := NewAdminReviewVenueLogic(context.Background(), svcCtx)
	resp, err := logic.AdminReviewVenue(&types.AdminVenueReviewReq{
		VenueId: 402,
		Status:  1,
	})
	if err != nil {
		t.Fatalf("approve venue with disabled reward: %v", err)
	}
	if !resp.Success {
		t.Fatalf("expected approval success, got %#v", resp)
	}

	user, err := svcCtx.UserModel.FindById(302)
	if err != nil {
		t.Fatalf("find user: %v", err)
	}
	if user == nil {
		t.Fatal("expected user, got nil")
	}
	if user.MemberExpiresAt != nil {
		t.Fatalf("expected no member expiry when reward disabled, got %#v", user.MemberExpiresAt)
	}

	record, err := svcCtx.FavoriteVenueRewardRecordModel.FindByActivityAndUser(model.FavoriteVenueRewardActivityKey, 302)
	if err != nil {
		t.Fatalf("find reward record: %v", err)
	}
	if record != nil {
		t.Fatalf("expected no reward record, got %#v", record)
	}
}

func TestAdminReviewVenueRejectStoresReason(t *testing.T) {
	svcCtx := newAdminReviewVenueTestSvc(t)
	seedReviewRewardConfig(t, svcCtx, true)
	seedReviewUser(t, svcCtx, &model.User{
		Id:        303,
		Nickname:  "拒绝用户",
		CreatedAt: time.Now().Add(-2 * 24 * time.Hour),
	})
	seedReviewVenue(t, svcCtx, &model.Venue{
		Id:          403,
		Name:        "老城球馆",
		Address:     "建设路 2 号",
		City:        "广州",
		District:    "越秀区",
		FullAddress: "广州越秀区建设路2号",
		OwnerUserId: 303,
		Status:      model.VenueStatusPending,
		GeoStatus:   model.VenueGeoStatusFailed,
		CreatedAt:   time.Now().Add(-12 * time.Hour),
	})

	logic := NewAdminReviewVenueLogic(context.Background(), svcCtx)
	resp, err := logic.AdminReviewVenue(&types.AdminVenueReviewReq{
		VenueId:      403,
		Status:       3,
		RejectReason: "地址信息不完整",
	})
	if err != nil {
		t.Fatalf("reject venue: %v", err)
	}
	if !resp.Success {
		t.Fatalf("expected reject response success, got %#v", resp)
	}

	venue, err := svcCtx.VenueModel.FindById(403)
	if err != nil {
		t.Fatalf("find rejected venue: %v", err)
	}
	if venue == nil || venue.Status != model.VenueStatusRejected || venue.RejectReason != "地址信息不完整" {
		t.Fatalf("expected rejected venue with reason, got %#v", venue)
	}
}

func TestAdminReviewVenueStillGrantsRewardForOlderUsers(t *testing.T) {
	svcCtx := newAdminReviewVenueTestSvc(t)
	seedReviewRewardConfig(t, svcCtx, true)
	seedReviewUser(t, svcCtx, &model.User{
		Id:        304,
		Nickname:  "老用户奖励",
		CreatedAt: time.Now().Add(-30 * 24 * time.Hour),
	})
	seedReviewVenue(t, svcCtx, &model.Venue{
		Id:          404,
		Name:        "宝安球馆",
		Address:     "大道 6 号",
		City:        "深圳",
		District:    "宝安区",
		FullAddress: "深圳宝安区大道6号",
		OwnerUserId: 304,
		Status:      model.VenueStatusPending,
		GeoStatus:   model.VenueGeoStatusSuccess,
		CreatedAt:   time.Now().Add(-2 * time.Hour),
	})

	logic := NewAdminReviewVenueLogic(context.Background(), svcCtx)
	resp, err := logic.AdminReviewVenue(&types.AdminVenueReviewReq{
		VenueId: 404,
		Status:  1,
	})
	if err != nil {
		t.Fatalf("approve older-user venue: %v", err)
	}
	if !resp.Success || resp.Code != 0 {
		t.Fatalf("expected success approve resp, got %#v", resp)
	}

	user, err := svcCtx.UserModel.FindById(304)
	if err != nil {
		t.Fatalf("find rewarded older user: %v", err)
	}
	if user == nil || user.MemberExpiresAt == nil {
		t.Fatalf("expected older user reward, got %#v", user)
	}

	record, err := svcCtx.FavoriteVenueRewardRecordModel.FindByActivityAndUser(model.FavoriteVenueRewardActivityKey, 304)
	if err != nil {
		t.Fatalf("find older-user reward record: %v", err)
	}
	if record == nil || record.VenueId != 404 {
		t.Fatalf("expected older-user reward record for venue 404, got %#v", record)
	}
}

func TestAdminReviewVenueRejectsNonPendingVenues(t *testing.T) {
	svcCtx := newAdminReviewVenueTestSvc(t)
	for _, v := range []model.Venue{
		{Id: 405, Name: "已发布", City: "上海", Address: "路1号", FullAddress: "上海路1号", Status: model.VenueStatusPublished},
		{Id: 406, Name: "已拒绝", City: "上海", Address: "路2号", FullAddress: "上海路2号", Status: model.VenueStatusRejected},
	} {
		venue := v
		seedReviewVenue(t, svcCtx, &venue)
	}

	logic := NewAdminReviewVenueLogic(context.Background(), svcCtx)
	for _, id := range []int64{405, 406} {
		resp, err := logic.AdminReviewVenue(&types.AdminVenueReviewReq{VenueId: id, Status: model.VenueStatusPublished})
		if err != nil {
			t.Fatalf("review venue %d: %v", id, err)
		}
		if resp.Success || resp.Code != 400 {
			t.Fatalf("expected code 400 failure for non-pending venue %d, got %+v", id, resp)
		}
	}
}
