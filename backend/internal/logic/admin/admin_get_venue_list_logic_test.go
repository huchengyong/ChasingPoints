package admin

import (
	"context"
	"strings"
	"testing"

	"chasing_points/internal/model"
	"chasing_points/internal/types"
)

func adminVenueIDs(resp *types.AdminVenueListResp) []int64 {
	ids := make([]int64, 0, len(resp.List))
	for _, item := range resp.List {
		ids = append(ids, item.Id)
	}
	return ids
}

func equalInt64Slice(got, want []int64) bool {
	if len(got) != len(want) {
		return false
	}
	for i := range got {
		if got[i] != want[i] {
			return false
		}
	}
	return true
}

func TestAdminGetVenueListFiltersByScopeStatusCityGeoAndKeyword(t *testing.T) {
	svcCtx := newAdminBatchCreateVenueTestSvc(t)
	dupTarget := int64(101)
	fixtures := []model.Venue{
		{Id: 101, Name: "星轨台球", City: "深圳市", District: "南山区", Address: "科苑路 8 号", FullAddress: "sz-101", Status: model.VenueStatusPublished, GeoStatus: model.VenueGeoStatusSuccess},
		{Id: 102, Name: "101 号台球馆", City: "上海市", District: "静安区", Address: "南京西路 100 号", FullAddress: "sh-102", Status: model.VenueStatusPublished, GeoStatus: model.VenueGeoStatusPending},
		{Id: 103, Name: "隐藏俱乐部", City: "深圳市", District: "福田区", Address: "深南大道 100%_! 号", FullAddress: "sz-103", Status: model.VenueStatusHidden, GeoStatus: model.VenueGeoStatusFailed},
		{Id: 104, Name: "待审球馆", City: "深圳市", District: "宝安区", Address: "新安路 1 号", FullAddress: "sz-104", Status: model.VenueStatusPending, GeoStatus: model.VenueGeoStatusRetrying},
		{Id: 105, Name: "已拒球馆", City: "上海市", District: "浦东新区", Address: "张杨路 2 号", FullAddress: "sh-105", Status: model.VenueStatusRejected, GeoStatus: model.VenueGeoStatusSuccess},
		{Id: 106, Name: "重复球馆", City: "深圳市", District: "南山区", Address: "重复路 3 号", FullAddress: "sz-106", Status: model.VenueStatusPublished, GeoStatus: model.VenueGeoStatusSuccess, DuplicateOfVenueId: &dupTarget},
	}
	for i := range fixtures {
		if err := svcCtx.VenueModel.Create(&fixtures[i]); err != nil {
			t.Fatalf("seed venue %d: %v", fixtures[i].Id, err)
		}
	}

	logic := NewAdminGetVenueListLogic(context.Background(), svcCtx)

	t.Run("scope review", func(t *testing.T) {
		all, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: -1, Scope: "review"})
		if err != nil || !all.Success || all.Total != 2 || !equalInt64Slice(adminVenueIDs(all), []int64{105, 104}) {
			t.Fatalf("unexpected review all: err=%v resp=%+v", err, all)
		}
		pending, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: model.VenueStatusPending, Scope: "review"})
		if err != nil || !pending.Success || !equalInt64Slice(adminVenueIDs(pending), []int64{104}) {
			t.Fatalf("unexpected review pending: err=%v resp=%+v", err, pending)
		}
		rejected, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: model.VenueStatusRejected, Scope: "review"})
		if err != nil || !rejected.Success || !equalInt64Slice(adminVenueIDs(rejected), []int64{105}) {
			t.Fatalf("unexpected review rejected: err=%v resp=%+v", err, rejected)
		}
		cross, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: model.VenueStatusPublished, Scope: "review"})
		if err != nil || !cross.Success || cross.Total != 0 || len(cross.List) != 0 {
			t.Fatalf("expected empty for status outside review scope: err=%v resp=%+v", err, cross)
		}
	})

	t.Run("scope catalog", func(t *testing.T) {
		all, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: -1, Scope: "catalog"})
		if err != nil || !all.Success || all.Total != 3 || !equalInt64Slice(adminVenueIDs(all), []int64{103, 102, 101}) {
			t.Fatalf("unexpected catalog all: err=%v resp=%+v", err, all)
		}
		published, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: model.VenueStatusPublished, Scope: "catalog"})
		if err != nil || !published.Success || !equalInt64Slice(adminVenueIDs(published), []int64{102, 101}) {
			t.Fatalf("unexpected catalog published: err=%v resp=%+v", err, published)
		}
		hidden, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: model.VenueStatusHidden, Scope: "catalog"})
		if err != nil || !hidden.Success || !equalInt64Slice(adminVenueIDs(hidden), []int64{103}) {
			t.Fatalf("unexpected catalog hidden: err=%v resp=%+v", err, hidden)
		}
		cross, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: model.VenueStatusPending, Scope: "catalog"})
		if err != nil || !cross.Success || cross.Total != 0 || len(cross.List) != 0 {
			t.Fatalf("expected empty for status outside catalog scope: err=%v resp=%+v", err, cross)
		}
	})

	t.Run("city and geo filter", func(t *testing.T) {
		located, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: -1, Scope: "catalog", City: " 深圳市 ", GeoFilter: "located"})
		if err != nil || !located.Success || !equalInt64Slice(adminVenueIDs(located), []int64{101}) {
			t.Fatalf("unexpected located result: err=%v resp=%+v", err, located)
		}
		unlocated, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: -1, Scope: "catalog", GeoFilter: "unlocated"})
		if err != nil || !unlocated.Success || !equalInt64Slice(adminVenueIDs(unlocated), []int64{103, 102}) {
			t.Fatalf("unexpected unlocated result: err=%v resp=%+v", err, unlocated)
		}
		reviewUnlocated, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: -1, Scope: "review", GeoFilter: "unlocated"})
		if err != nil || !reviewUnlocated.Success || !equalInt64Slice(adminVenueIDs(reviewUnlocated), []int64{104}) {
			t.Fatalf("unexpected review unlocated result: err=%v resp=%+v", err, reviewUnlocated)
		}
	})

	t.Run("keyword search and escaping", func(t *testing.T) {
		byName, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: -1, Keyword: "星轨"})
		if err != nil || !byName.Success || !equalInt64Slice(adminVenueIDs(byName), []int64{101}) {
			t.Fatalf("unexpected name search: err=%v resp=%+v", err, byName)
		}
		byAddress, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: -1, Keyword: "南京西路"})
		if err != nil || !byAddress.Success || !equalInt64Slice(adminVenueIDs(byAddress), []int64{102}) {
			t.Fatalf("unexpected address search: err=%v resp=%+v", err, byAddress)
		}
		byDistrict, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: -1, Keyword: "宝安区"})
		if err != nil || !byDistrict.Success || !equalInt64Slice(adminVenueIDs(byDistrict), []int64{104}) {
			t.Fatalf("unexpected district search: err=%v resp=%+v", err, byDistrict)
		}
		byNumeric, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: -1, Keyword: "101"})
		if err != nil || !byNumeric.Success || !equalInt64Slice(adminVenueIDs(byNumeric), []int64{102, 101}) {
			t.Fatalf("unexpected numeric search: err=%v resp=%+v", err, byNumeric)
		}
		byExactID, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: -1, Keyword: "#101"})
		if err != nil || !byExactID.Success || !equalInt64Slice(adminVenueIDs(byExactID), []int64{101}) {
			t.Fatalf("unexpected exact #id search: err=%v resp=%+v", err, byExactID)
		}
		byWildcard, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: -1, Keyword: "100%_!"})
		if err != nil || !byWildcard.Success || !equalInt64Slice(adminVenueIDs(byWildcard), []int64{103}) {
			t.Fatalf("unexpected wildcard search: err=%v resp=%+v", err, byWildcard)
		}
		byPercentOnly, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Page: 1, PageSize: 20, Status: -1, Keyword: "%"})
		if err != nil || !byPercentOnly.Success || !equalInt64Slice(adminVenueIDs(byPercentOnly), []int64{103}) {
			t.Fatalf("percent should match literally only: err=%v resp=%+v", err, byPercentOnly)
		}
	})

	t.Run("validation errors", func(t *testing.T) {
		badScope, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Scope: "other"})
		if err != nil || badScope.Success || badScope.Code != 400 {
			t.Fatalf("expected 400 for invalid scope: err=%v resp=%+v", err, badScope)
		}
		badGeo, err := logic.AdminGetVenueList(&types.AdminVenueListReq{GeoFilter: "bad"})
		if err != nil || badGeo.Success || badGeo.Code != 400 {
			t.Fatalf("expected 400 for invalid geo filter: err=%v resp=%+v", err, badGeo)
		}
		tooLong, err := logic.AdminGetVenueList(&types.AdminVenueListReq{Keyword: strings.Repeat("a", 129)})
		if err != nil || tooLong.Success || tooLong.Code != 400 {
			t.Fatalf("expected 400 for overlong keyword: err=%v resp=%+v", err, tooLong)
		}
	})
}

func TestAdminGetVenueCitiesReturnsAreaCities(t *testing.T) {
	svcCtx := newAdminBatchCreateVenueTestSvc(t)

	logic := NewAdminGetVenueCitiesLogic(context.Background(), svcCtx)
	resp, err := logic.AdminGetVenueCities()
	if err != nil || !resp.Success || resp.Code != 0 {
		t.Fatalf("get venue cities failed: err=%v resp=%+v", err, resp)
	}
	if len(resp.List) != 2 || resp.List[0] != "深圳市" || resp.List[1] != "香港岛" {
		t.Fatalf("unexpected cities: %+v", resp.List)
	}

	if err := svcCtx.DB.Exec("DELETE FROM dou_area").Error; err != nil {
		t.Fatalf("clear dou_area: %v", err)
	}
	empty, err := logic.AdminGetVenueCities()
	if err != nil || !empty.Success || empty.Code != 0 || empty.List == nil || len(empty.List) != 0 {
		t.Fatalf("expected non-nil empty cities list, got err=%v resp=%+v", err, empty)
	}
}
