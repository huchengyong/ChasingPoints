package admin

import (
	"context"
	"errors"
	"strings"
	"testing"

	venuelogic "chasing_points/internal/logic/venue"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/testsupport"
	"chasing_points/internal/types"

	"gorm.io/gorm"
)

func newAdminBatchCreateVenueTestSvc(t *testing.T) *svc.ServiceContext {
	t.Helper()
	svcCtx := newAdminUpdateVenueTestSvc(t)
	if err := testsupport.PrepareAreaSchema(svcCtx.DB); err != nil {
		t.Fatalf("prepare area schema: %v", err)
	}
	for _, row := range []map[string]any{
		{"area_id": 19, "parent_id": 0, "name": "广东省"},
		{"area_id": 33, "parent_id": 0, "name": "香港特别行政区"},
		{"area_id": 321, "parent_id": 19, "name": "深圳市"},
		{"area_id": 396, "parent_id": 33, "name": "香港岛"},
		{"area_id": 2723, "parent_id": 321, "name": "南山区"},
	} {
		if err := svcCtx.DB.Table("dou_area").Create(row).Error; err != nil {
			t.Fatalf("seed dou_area: %v", err)
		}
	}
	svcCtx.AreaModel = model.NewAreaModel(svcCtx.DB)
	return svcCtx
}

func batchCreateVenues(t *testing.T, svcCtx *svc.ServiceContext, req *types.AdminVenueBatchCreateReq) *types.AdminVenueBatchCreateResp {
	t.Helper()
	resp, err := NewAdminBatchCreateVenueLogic(context.Background(), svcCtx).AdminBatchCreateVenue(req)
	if err != nil {
		t.Fatalf("batch create venues: %v", err)
	}
	return resp
}

func TestAdminBatchCreateVenuePublishesWithoutReviewAndInvalidatesCache(t *testing.T) {
	svcCtx := newAdminBatchCreateVenueTestSvc(t)
	listReq := &types.GetVenueListReq{Page: 1, PageSize: 20}
	before, err := venuelogic.NewGetVenueListLogic(context.Background(), svcCtx).GetVenueList(listReq)
	if err != nil || before.Total != 0 {
		t.Fatalf("warm public list: err=%v resp=%+v", err, before)
	}

	resp := batchCreateVenues(t, svcCtx, &types.AdminVenueBatchCreateReq{
		Status: model.VenueStatusPublished,
		Venues: []types.AdminVenueBatchCreateItem{
			{
				Name: " 星轨台球 ", City: "深圳", District: "南山区", Address: "科苑路 8 号",
				Latitude: 22.5408, Longitude: 113.9172, Phone: "0755-12345678",
				Images: []string{"https://cdn.example.com/1.jpg"}, BusinessHours: "10:00-02:00",
				TableCount: 18, PriceRange: "38-68 元/小时", Description: "中式八球",
			},
			{Name: "无坐标球馆", City: "香港岛", Address: "德辅道中 1 号"},
		},
	})
	if !resp.Success || resp.CreatedCount != 2 || len(resp.Failures) != 0 {
		t.Fatalf("expected both venues created, got %+v", resp)
	}

	var venues []model.Venue
	if err := svcCtx.DB.Order("id ASC").Find(&venues).Error; err != nil || len(venues) != 2 {
		t.Fatalf("load venues: err=%v count=%d", err, len(venues))
	}
	located := venues[0]
	if located.Name != "星轨台球" || located.City != "深圳市" || located.FullAddress != "深圳市南山区科苑路 8 号" ||
		located.Status != model.VenueStatusPublished || located.GeoStatus != model.VenueGeoStatusSuccess ||
		located.GeoSource != "admin_manual" || located.GeoUpdatedAt == nil || located.OwnerUserId != 0 ||
		located.Latitude != 22.5408 || located.Longitude != 113.9172 || located.TableCount != 18 ||
		located.Images != `["https://cdn.example.com/1.jpg"]` {
		t.Fatalf("unexpected located venue: %+v", located)
	}
	unlocated := venues[1]
	if unlocated.City != "香港岛" || unlocated.GeoStatus != model.VenueGeoStatusPending || unlocated.Images != "[]" {
		t.Fatalf("unexpected venue without coordinate: %+v", unlocated)
	}

	// 用户端立即能看到有坐标的球馆，没有坐标的不展示
	after, err := venuelogic.NewGetVenueListLogic(context.Background(), svcCtx).GetVenueList(listReq)
	if err != nil || after.Total != 1 || after.List[0].Name != "星轨台球" {
		t.Fatalf("expected only the located venue in public list, err=%v resp=%+v", err, after)
	}
}

func TestAdminBatchCreateVenueSkipsInvalidAndDuplicateRows(t *testing.T) {
	svcCtx := newAdminBatchCreateVenueTestSvc(t)
	for _, venue := range []model.Venue{
		{Name: "用户提交", City: "深圳市", District: "南山区", Address: "科技路 A 座", FullAddress: "深圳市南山区科技路 A 座", Status: model.VenueStatusPending},
		{Name: "已拒绝", City: "深圳市", Address: "拒绝路 1 号", FullAddress: "深圳市拒绝路 1 号", Status: model.VenueStatusRejected},
	} {
		if err := svcCtx.VenueModel.Create(&venue); err != nil {
			t.Fatalf("seed venue: %v", err)
		}
	}

	req := &types.AdminVenueBatchCreateReq{
		Status: model.VenueStatusHidden,
		Venues: []types.AdminVenueBatchCreateItem{
			{Name: "和用户提交重复", City: "深圳", District: "南山区", Address: "科技路 A 座"},
			{Name: "可录入", City: "深圳市", District: "南山区", Address: "新路 1 号"},
			{Name: "", City: "深圳市", Address: "缺名称路 1 号"},
			{Name: "表内重复", City: "深圳", District: "南山区", Address: "新路 1 号"},
			{Name: "坐标不全", City: "深圳市", Address: "坐标路 1 号", Latitude: 22.5},
			{Name: "已拒绝的地址可复用", City: "深圳市", Address: "拒绝路 1 号"},
		},
	}
	resp := batchCreateVenues(t, svcCtx, req)
	if !resp.Success || resp.CreatedCount != 2 {
		t.Fatalf("expected 2 venues created, got %+v", resp)
	}
	got := map[int]string{}
	for _, failure := range resp.Failures {
		got[failure.Index] = failure.Message
	}
	want := map[int]string{0: "该地址已存在", 2: "球馆名称", 3: "该地址已存在", 4: "经纬度"}
	if len(got) != len(want) {
		t.Fatalf("unexpected failures: %+v", resp.Failures)
	}
	for index, message := range want {
		if !strings.Contains(got[index], message) {
			t.Fatalf("row %d: want message containing %q, got %q", index, message, got[index])
		}
	}

	// 同一批重试不会重复录入
	retry := batchCreateVenues(t, svcCtx, req)
	if !retry.Success || retry.CreatedCount != 0 || len(retry.Failures) != len(req.Venues) {
		t.Fatalf("expected retry to skip every row, got %+v", retry)
	}
}

func TestAdminBatchCreateVenueRejectsInvalidRequest(t *testing.T) {
	svcCtx := newAdminBatchCreateVenueTestSvc(t)
	one := []types.AdminVenueBatchCreateItem{{Name: "球馆", City: "深圳市", Address: "地址"}}
	for name, req := range map[string]*types.AdminVenueBatchCreateReq{
		"empty":           {Status: model.VenueStatusPublished},
		"over limit":      {Status: model.VenueStatusPublished, Venues: make([]types.AdminVenueBatchCreateItem, adminVenueBatchCreateLimit+1)},
		"pending status":  {Status: model.VenueStatusPending, Venues: one},
		"rejected status": {Status: model.VenueStatusRejected, Venues: one},
	} {
		t.Run(name, func(t *testing.T) {
			if resp := batchCreateVenues(t, svcCtx, req); resp.Success || resp.Code != 400 {
				t.Fatalf("expected 400, got %+v", resp)
			}
		})
	}
}

func TestAdminBatchCreateVenueRollsBackWholeBatchOnDatabaseError(t *testing.T) {
	svcCtx := newAdminBatchCreateVenueTestSvc(t)
	if err := svcCtx.DB.Callback().Create().Before("gorm:create").Register("fail_second_venue", func(tx *gorm.DB) {
		if venue, ok := tx.Statement.Dest.(*model.Venue); ok && venue.Name == "第二家" {
			_ = tx.AddError(errors.New("connection lost"))
		}
	}); err != nil {
		t.Fatalf("register callback: %v", err)
	}

	resp := batchCreateVenues(t, svcCtx, &types.AdminVenueBatchCreateReq{
		Status: model.VenueStatusPublished,
		Venues: []types.AdminVenueBatchCreateItem{
			{Name: "第一家", City: "深圳市", Address: "地址 1"},
			{Name: "第二家", City: "深圳市", Address: "地址 2"},
		},
	})
	if resp.Success || resp.Code != 500 || resp.CreatedCount != 0 {
		t.Fatalf("expected 500, got %+v", resp)
	}
	var count int64
	if err := svcCtx.DB.Model(&model.Venue{}).Count(&count).Error; err != nil || count != 0 {
		t.Fatalf("expected full rollback, err=%v count=%d", err, count)
	}
}
