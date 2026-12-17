package admin

import (
	"context"
	"strings"
	"testing"

	venuelogic "chasing_points/internal/logic/venue"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	miniredis "github.com/alicebob/miniredis/v2"
	"github.com/redis/go-redis/v9"
	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func newAdminUpdateVenueTestSvc(t *testing.T) *svc.ServiceContext {
	t.Helper()
	miniRedis := miniredis.RunT(t)
	client := redis.NewClient(&redis.Options{Addr: miniRedis.Addr()})
	t.Cleanup(func() { _ = client.Close() })
	venuelogic.ResetVenueCacheForTest()

	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite: %v", err)
	}
	if err := db.AutoMigrate(&model.Venue{}, &model.VenueCheckin{}, &model.User{}); err != nil {
		t.Fatalf("migrate test schema: %v", err)
	}
	return &svc.ServiceContext{
		DB:                db,
		Redis:             client,
		VenueModel:        model.NewVenueModel(db),
		VenueCheckinModel: model.NewVenueCheckinModel(db),
		UserModel:         model.NewUserModel(db),
	}
}

func TestAdminUpdateVenueUpdatesFieldsStatusAndInvalidatesCache(t *testing.T) {
	svcCtx := newAdminUpdateVenueTestSvc(t)

	if err := svcCtx.VenueModel.Create(&model.Venue{
		Id:          701,
		Name:        "旧球馆名称",
		Address:     "旧地址 1 号",
		City:        "深圳市",
		District:    "南山区",
		FullAddress: "深圳市南山区旧地址 1 号",
		Status:      model.VenueStatusPublished,
		GeoStatus:   model.VenueGeoStatusPending,
	}); err != nil {
		t.Fatalf("seed venue: %v", err)
	}

	// 预热公开详情缓存
	cachedBefore, err := venuelogic.NewGetVenueDetailLogic(context.Background(), svcCtx).GetVenueDetail(&types.GetVenueDetailReq{VenueId: 701})
	if err != nil || cachedBefore.Venue == nil || cachedBefore.Venue.Name != "旧球馆名称" {
		t.Fatalf("warm cache failed: err=%v resp=%+v", err, cachedBefore)
	}

	resp, err := NewAdminUpdateVenueLogic(context.Background(), svcCtx).AdminUpdateVenue(&types.AdminVenueUpdateReq{
		VenueId:       701,
		Name:          " 星轨台球旗舰店 ",
		City:          "深圳市",
		District:      "南山区",
		Address:       "科苑南路 88 号",
		Latitude:      22.5408,
		Longitude:     113.9172,
		Phone:         " 0755-88886666 ",
		Images:        []string{"https://cdn.example.com/1.jpg", " ", "https://cdn.example.com/1.jpg", "/static/v2.png"},
		BusinessHours: "10:00-02:00",
		TableCount:    24,
		PriceRange:    "48-88 元/小时",
		Description:   "竞赛级中式八球馆",
		Status:        model.VenueStatusPublished,
	})
	if err != nil || !resp.Success {
		t.Fatalf("update venue failed: err=%v resp=%+v", err, resp)
	}

	updated, err := svcCtx.VenueModel.FindById(701)
	if err != nil || updated == nil {
		t.Fatalf("reload updated venue: err=%v", err)
	}
	if updated.Name != "星轨台球旗舰店" || updated.TableCount != 24 || updated.GeoStatus != model.VenueGeoStatusSuccess || updated.GeoSource != "admin_manual" {
		t.Fatalf("unexpected updated fields: %+v", updated)
	}
	if updated.Images != `["https://cdn.example.com/1.jpg","/static/v2.png"]` {
		t.Fatalf("unexpected deduplicated images json: %s", updated.Images)
	}

	cachedAfter, err := venuelogic.NewGetVenueDetailLogic(context.Background(), svcCtx).GetVenueDetail(&types.GetVenueDetailReq{VenueId: 701})
	if err != nil || cachedAfter.Venue == nil || cachedAfter.Venue.Name != "星轨台球旗舰店" || len(cachedAfter.Venue.Images) != 2 {
		t.Fatalf("expected cache invalidation after admin update, got err=%v resp=%+v", err, cachedAfter)
	}

	// 支持在已发布与隐藏之间切换
	hideResp, err := NewAdminUpdateVenueLogic(context.Background(), svcCtx).AdminUpdateVenue(&types.AdminVenueUpdateReq{
		VenueId: 701,
		Name:    "星轨台球旗舰店",
		City:    "深圳市",
		Address: "科苑南路 88 号",
		Status:  model.VenueStatusHidden,
	})
	if err != nil || !hideResp.Success {
		t.Fatalf("hide venue failed: err=%v resp=%+v", err, hideResp)
	}
	hidden, _ := svcCtx.VenueModel.FindById(701)
	if hidden == nil || hidden.Status != model.VenueStatusHidden {
		t.Fatalf("expected hidden status, got %+v", hidden)
	}
}

func TestAdminUpdateVenueValidationAndStatusGuards(t *testing.T) {
	svcCtx := newAdminUpdateVenueTestSvc(t)

	for _, venue := range []model.Venue{
		{Id: 702, Name: "待审球馆", City: "深圳", Address: "地址A", FullAddress: "深圳地址A", Status: model.VenueStatusPending},
		{Id: 703, Name: "已有球馆", City: "深圳", Address: "地址B", FullAddress: "深圳地址B", Status: model.VenueStatusPublished},
	} {
		v := venue
		if err := svcCtx.VenueModel.Create(&v); err != nil {
			t.Fatalf("seed venue %d: %v", v.Id, err)
		}
	}

	cases := []struct {
		name string
		req  *types.AdminVenueUpdateReq
		want string
	}{
		{
			name: "half coordinate rejected",
			req:  &types.AdminVenueUpdateReq{VenueId: 703, Name: "已有球馆", City: "深圳", Address: "地址B", Latitude: 22.5, Status: -1},
			want: "经纬度",
		},
		{
			name: "invalid image url rejected",
			req:  &types.AdminVenueUpdateReq{VenueId: 703, Name: "已有球馆", City: "深圳", Address: "地址B", Images: []string{"ftp://bad.example/a.jpg"}, Status: -1},
			want: "图片地址",
		},
		{
			name: "more than 9 images rejected",
			req: &types.AdminVenueUpdateReq{
				VenueId: 703, Name: "已有球馆", City: "深圳", Address: "地址B", Status: -1,
				Images: []string{"/1.jpg", "/2.jpg", "/3.jpg", "/4.jpg", "/5.jpg", "/6.jpg", "/7.jpg", "/8.jpg", "/9.jpg", "/10.jpg"},
			},
			want: "9 张",
		},
		{
			name: "duplicate full address rejected",
			req:  &types.AdminVenueUpdateReq{VenueId: 703, Name: "已有球馆", City: "深圳", Address: "地址A", Status: -1},
			want: "已存在",
		},
		{
			name: "pending venue cannot publish via update",
			req:  &types.AdminVenueUpdateReq{VenueId: 702, Name: "待审球馆", City: "深圳", Address: "地址A", Status: model.VenueStatusPublished},
			want: "审核",
		},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			resp, err := NewAdminUpdateVenueLogic(context.Background(), svcCtx).AdminUpdateVenue(tc.req)
			if err != nil {
				t.Fatalf("unexpected err: %v", err)
			}
			if resp.Success || !strings.Contains(resp.Message, tc.want) {
				t.Fatalf("expected failure containing %q, got %+v", tc.want, resp)
			}
		})
	}
}

func TestAdminUpdateVenueWithRejectedVenues(t *testing.T) {
	svcCtx := newAdminUpdateVenueTestSvc(t)

	for _, venue := range []model.Venue{
		{Id: 801, Name: "被拒球馆", City: "深圳", Address: "拒绝地址 1 号", FullAddress: "深圳拒绝地址 1 号", Status: model.VenueStatusRejected},
		{Id: 802, Name: "已发布球馆", City: "深圳", Address: "发布地址 2 号", FullAddress: "深圳发布地址 2 号", Status: model.VenueStatusPublished},
	} {
		v := venue
		if err := svcCtx.VenueModel.Create(&v); err != nil {
			t.Fatalf("seed venue %d: %v", v.Id, err)
		}
	}

	// 已发布球馆可以改成与已拒绝球馆相同的地址
	reuseResp, err := NewAdminUpdateVenueLogic(context.Background(), svcCtx).AdminUpdateVenue(&types.AdminVenueUpdateReq{
		VenueId: 802,
		Name:    "已发布球馆",
		City:    "深圳",
		Address: "拒绝地址 1 号",
		Status:  model.VenueStatusPublished,
	})
	if err != nil || !reuseResp.Success {
		t.Fatalf("expected published venue to reuse rejected address, got err=%v resp=%+v", err, reuseResp)
	}

	// 已拒绝球馆不可修改状态
	statusResp, err := NewAdminUpdateVenueLogic(context.Background(), svcCtx).AdminUpdateVenue(&types.AdminVenueUpdateReq{
		VenueId: 801,
		Name:    "被拒球馆",
		City:    "深圳",
		Address: "拒绝地址 1 号",
		Status:  model.VenueStatusPublished,
	})
	if err != nil || statusResp.Success || !strings.Contains(statusResp.Message, "已拒绝的球馆不可修改状态") {
		t.Fatalf("expected rejected status change to fail, got err=%v resp=%+v", err, statusResp)
	}

	// 修改已拒绝球馆资料且状态不变，即使地址与已发布球馆相同也不应阻塞
	editRejectedResp, err := NewAdminUpdateVenueLogic(context.Background(), svcCtx).AdminUpdateVenue(&types.AdminVenueUpdateReq{
		VenueId: 801,
		Name:    "被拒球馆改名",
		City:    "深圳",
		Address: "拒绝地址 1 号",
		Status:  model.VenueStatusRejected,
	})
	if err != nil || !editRejectedResp.Success {
		t.Fatalf("expected editing rejected venue keeping status to succeed, got err=%v resp=%+v", err, editRejectedResp)
	}
}
