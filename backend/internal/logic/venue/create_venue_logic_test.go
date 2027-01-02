package venue

import (
	"context"
	"math"
	"testing"
	"time"

	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	miniredis "github.com/alicebob/miniredis/v2"
	"github.com/redis/go-redis/v9"
	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func TestValidateCreateVenueReqRejectsMissingBaseFields(t *testing.T) {
	req := &types.CreateVenueReq{
		Name:    " ",
		City:    "上海市",
		Address: "浦东新区东明路",
	}

	if err := validateCreateVenueReq(req); err == nil {
		t.Fatal("expected validation error, got nil")
	}
}

func TestBuildVenueAndTaskFromReqCreatesAsyncGeocodePayload(t *testing.T) {
	req := &types.CreateVenueReq{
		Name:     "UK台球",
		City:     "上海市",
		District: "浦东新区",
		Address:  "东明路街道新达汇",
	}

	venue, task, err := buildVenueAndTaskFromReq(1001, req, 5, true, time.Now())
	if err != nil {
		t.Fatalf("expected nil error, got %v", err)
	}
	if venue.FullAddress != "上海市浦东新区东明路街道新达汇" {
		t.Fatalf("unexpected full address %s", venue.FullAddress)
	}
	if venue.Status != model.VenueStatusPending {
		t.Fatalf("expected pending status, got %d", venue.Status)
	}
	if venue.GeoStatus != model.VenueGeoStatusPending {
		t.Fatalf("expected pending geocode status, got %d", venue.GeoStatus)
	}
	if venue.Latitude != 0 || venue.Longitude != 0 {
		t.Fatalf("expected zero coordinates before geocode, got %v,%v", venue.Latitude, venue.Longitude)
	}
	if venue.Phone != "" {
		t.Fatalf("expected empty phone, got %q", venue.Phone)
	}
	if venue.BusinessHours != "" {
		t.Fatalf("expected empty business hours, got %q", venue.BusinessHours)
	}
	if venue.TableCount != 0 {
		t.Fatalf("expected zero table count, got %d", venue.TableCount)
	}
	if venue.PriceRange != "" {
		t.Fatalf("expected empty price range, got %q", venue.PriceRange)
	}
	if venue.Description != "" {
		t.Fatalf("expected empty description, got %q", venue.Description)
	}
	if venue.Images != "[]" {
		t.Fatalf("expected empty images json, got %s", venue.Images)
	}
	if task.Status != model.VenueGeocodeTaskStatusPending {
		t.Fatalf("expected pending task status, got %d", task.Status)
	}
	if task.MaxAttempts != 5 {
		t.Fatalf("expected max attempts 5, got %d", task.MaxAttempts)
	}
}

func TestBuildVenueAndTaskFromReqUsesPickedLocationAndSkipsGeocodeTask(t *testing.T) {
	req := &types.CreateVenueReq{
		Name:      "UK台球",
		City:      "上海市",
		District:  "浦东新区",
		Address:   "东明路街道新达汇",
		Latitude:  31.234583,
		Longitude: 121.507572,
	}

	now := time.Now()
	venue, task, err := buildVenueAndTaskFromReq(1001, req, 5, true, now)
	if err != nil {
		t.Fatalf("expected nil error, got %v", err)
	}
	if task != nil {
		t.Fatalf("expected no geocode task for picked location, got %#v", task)
	}
	if venue.Latitude != req.Latitude || venue.Longitude != req.Longitude {
		t.Fatalf("unexpected coordinates %v,%v", venue.Latitude, venue.Longitude)
	}
	if venue.Status != model.VenueStatusPublished {
		t.Fatalf("expected published status, got %d", venue.Status)
	}
	if venue.GeoStatus != model.VenueGeoStatusSuccess {
		t.Fatalf("expected success geocode status, got %d", venue.GeoStatus)
	}
	if venue.GeoSource != "user_pick" {
		t.Fatalf("unexpected geo source %q", venue.GeoSource)
	}
	if venue.GeoLevel != "用户选点" {
		t.Fatalf("unexpected geo level %q", venue.GeoLevel)
	}
	if venue.GeoUpdatedAt == nil {
		t.Fatal("expected geo updated at to be set")
	}
}

func TestBuildVenueAndTaskFromReqKeepsPickedLocationPendingWithoutAutoPublish(t *testing.T) {
	req := &types.CreateVenueReq{
		Name:      "UK台球",
		City:      "上海市",
		District:  "浦东新区",
		Address:   "东明路街道新达汇",
		Latitude:  31.234583,
		Longitude: 121.507572,
	}

	venue, task, err := buildVenueAndTaskFromReq(1001, req, 5, false, time.Now())
	if err != nil {
		t.Fatalf("expected nil error, got %v", err)
	}
	if task != nil {
		t.Fatalf("expected no geocode task for picked location, got %#v", task)
	}
	if venue.Status != model.VenueStatusPending {
		t.Fatalf("expected pending status, got %d", venue.Status)
	}
}

func TestBuildVenueAndTaskFromReqKeepsOnSiteVenuePendingEvenWithAutoPublish(t *testing.T) {
	req := &types.CreateVenueReq{
		Name:      "UK台球",
		City:      "上海市",
		District:  "浦东新区",
		Address:   "东明路街道新达汇",
		Latitude:  31.234583,
		Longitude: 121.507572,
		OnSite:    true,
	}

	venue, task, err := buildVenueAndTaskFromReq(1001, req, 5, true, time.Now())
	if err != nil {
		t.Fatalf("expected nil error, got %v", err)
	}
	if task != nil {
		t.Fatalf("expected no geocode task for on-site location, got %#v", task)
	}
	if venue.Status != model.VenueStatusPending {
		t.Fatalf("on-site venue must wait for manual review, got status %d", venue.Status)
	}
	if venue.Latitude != req.Latitude || venue.Longitude != req.Longitude {
		t.Fatalf("unexpected coordinates %v,%v", venue.Latitude, venue.Longitude)
	}
	if venue.GeoStatus != model.VenueGeoStatusSuccess || venue.GeoSource != "on_site" || venue.GeoUpdatedAt == nil {
		t.Fatalf("unexpected geo state status=%d source=%q updatedAt=%v", venue.GeoStatus, venue.GeoSource, venue.GeoUpdatedAt)
	}
}

func TestValidateCreateVenueReqRequiresUsableLocationOnSite(t *testing.T) {
	for _, tc := range []struct {
		name                string
		latitude, longitude float64
	}{
		{name: "没有坐标"},
		{name: "缺少经度", latitude: 31.23},
		{name: "境外坐标", latitude: -33.8, longitude: 151.2},
	} {
		t.Run(tc.name, func(t *testing.T) {
			req := &types.CreateVenueReq{
				Name:      "UK台球",
				City:      "上海市",
				Address:   "东明路街道新达汇",
				Latitude:  tc.latitude,
				Longitude: tc.longitude,
				OnSite:    true,
			}
			if err := validateCreateVenueReq(req); err == nil || err.Error() != "当前位置无效，请重新定位" {
				t.Fatalf("unexpected error %v", err)
			}
		})
	}
}

func TestValidateCreateVenueLocation(t *testing.T) {
	cases := []struct {
		name      string
		latitude  float64
		longitude float64
		wantPick  bool
		wantErr   bool
	}{
		{name: "未选点", latitude: 0, longitude: 0},
		{name: "缺少经度", latitude: 31.23, longitude: 0, wantErr: true},
		{name: "缺少纬度", latitude: 0, longitude: 121.5, wantErr: true},
		{name: "纬度超范围", latitude: 91, longitude: 121.5, wantErr: true},
		{name: "经度超范围", latitude: 31.23, longitude: 200, wantErr: true},
		{name: "境外坐标", latitude: -33.8, longitude: 151.2, wantErr: true},
		{name: "NaN", latitude: math.NaN(), longitude: 121.5, wantErr: true},
		{name: "有效选点", latitude: 31.234583, longitude: 121.507572, wantPick: true},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			picked, err := validateCreateVenueLocation(tc.latitude, tc.longitude)
			if tc.wantErr {
				if err == nil {
					t.Fatal("expected error, got nil")
				}
				return
			}
			if err != nil {
				t.Fatalf("expected nil error, got %v", err)
			}
			if picked != tc.wantPick {
				t.Fatalf("expected picked=%v, got %v", tc.wantPick, picked)
			}
		})
	}
}

func TestValidateCreateVenueReqRejectsIncompleteLocation(t *testing.T) {
	req := &types.CreateVenueReq{
		Name:      "UK台球",
		City:      "上海市",
		Address:   "东明路街道新达汇",
		Latitude:  31.23,
		Longitude: 0,
	}

	if err := validateCreateVenueReq(req); err == nil {
		t.Fatal("expected validation error, got nil")
	}
}

func TestBuildCreateVenueRespUsesAsyncMessage(t *testing.T) {
	resp := buildCreateVenueResp(88)

	if !resp.Success {
		t.Fatal("expected success response")
	}
	if resp.VenueId != 88 {
		t.Fatalf("expected venue id 88, got %d", resp.VenueId)
	}
	if resp.Message == "" {
		t.Fatal("expected async message, got empty string")
	}
	if resp.Message != "已提交，审核通过后会展示给附近球友" {
		t.Fatalf("unexpected success message %q", resp.Message)
	}
}

func newCreateVenueTestSvc(t *testing.T) *svc.ServiceContext {
	t.Helper()
	miniRedis := miniredis.RunT(t)
	client := redis.NewClient(&redis.Options{Addr: miniRedis.Addr()})
	t.Cleanup(func() { _ = client.Close() })
	ResetVenueCacheForTest()

	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite: %v", err)
	}
	if err := db.AutoMigrate(&model.Venue{}, &model.VenueGeocodeTask{}); err != nil {
		t.Fatalf("migrate test schema: %v", err)
	}
	return &svc.ServiceContext{
		DB:                    db,
		Redis:                 client,
		VenueModel:            model.NewVenueModel(db),
		VenueGeocodeTaskModel: model.NewVenueGeocodeTaskModel(db),
	}
}

func TestCreateVenueAllowsResubmittingRejectedFullAddress(t *testing.T) {
	svcCtx := newCreateVenueTestSvc(t)
	rejected := &model.Venue{
		Name:         "星轨台球",
		City:         "上海市",
		District:     "浦东新区",
		Address:      "世纪大道100号",
		FullAddress:  "上海市浦东新区世纪大道100号",
		OwnerUserId:  101,
		Status:       model.VenueStatusRejected,
		RejectReason: "门牌号有误",
	}
	if err := svcCtx.VenueModel.Create(rejected); err != nil {
		t.Fatalf("seed rejected venue: %v", err)
	}

	req := &types.CreateVenueReq{
		Name:     "星轨台球俱乐部",
		City:     "上海市",
		District: "浦东新区",
		Address:  "世纪大道100号",
	}
	for _, userID := range []int64{101, 102} {
		ctx := context.WithValue(context.Background(), "user_id", userID)
		resp, err := NewCreateVenueLogic(ctx, svcCtx).CreateVenue(req)
		if err != nil {
			t.Fatalf("create venue for user %d: %v", userID, err)
		}
		if userID == 101 {
			if !resp.Success || resp.VenueId <= rejected.Id {
				t.Fatalf("expected resubmit to succeed with new id > %d, got %+v", rejected.Id, resp)
			}
			// 第二次不同用户在已有待审核记录后再次提交同地址，应被拦截
			continue
		}
		if resp.Success || resp.Message != "该地址已存在，请勿重复上传" {
			t.Fatalf("expected duplicate active address rejection for user %d, got %+v", userID, resp)
		}
	}

	oldVenue, err := svcCtx.VenueModel.FindById(rejected.Id)
	if err != nil || oldVenue == nil || oldVenue.Status != model.VenueStatusRejected {
		t.Fatalf("expected rejected venue record to remain intact, got err=%v venue=%+v", err, oldVenue)
	}
}

func TestCreateVenueBlocksDuplicateActiveFullAddress(t *testing.T) {
	for _, tc := range []struct {
		name   string
		status int
	}{
		{name: "待审核", status: model.VenueStatusPending},
		{name: "已发布", status: model.VenueStatusPublished},
		{name: "隐藏", status: model.VenueStatusHidden},
	} {
		t.Run(tc.name, func(t *testing.T) {
			svcCtx := newCreateVenueTestSvc(t)
			if err := svcCtx.VenueModel.Create(&model.Venue{
				Name:        "老球馆",
				City:        "深圳市",
				District:    "南山区",
				Address:     "科苑路10号",
				FullAddress: "深圳市南山区科苑路10号",
				OwnerUserId: 201,
				Status:      tc.status,
			}); err != nil {
				t.Fatalf("seed venue: %v", err)
			}

			ctx := context.WithValue(context.Background(), "user_id", int64(202))
			resp, err := NewCreateVenueLogic(ctx, svcCtx).CreateVenue(&types.CreateVenueReq{
				Name:     "新球馆",
				City:     "深圳市",
				District: "南山区",
				Address:  "科苑路10号",
			})
			if err != nil {
				t.Fatalf("create venue: %v", err)
			}
			if resp.Success || resp.Message != "该地址已存在，请勿重复上传" {
				t.Fatalf("expected duplicate block for status %d, got %+v", tc.status, resp)
			}
		})
	}
}

func TestCreateVenueBumpsCacheOnlyWhenPublished(t *testing.T) {
	cases := []struct {
		name        string
		autoPublish bool
		req         types.CreateVenueReq
		wantBump    bool
	}{
		{
			name:        "待审核_无坐标",
			autoPublish: true,
			req:         types.CreateVenueReq{Name: "无坐标馆", City: "上海市", Address: "南京路1号"},
			wantBump:    false,
		},
		{
			name:        "待审核_到店定位",
			autoPublish: true,
			req:         types.CreateVenueReq{Name: "到店馆", City: "上海市", Address: "南京路2号", Latitude: 31.23, Longitude: 121.47, OnSite: true},
			wantBump:    false,
		},
		{
			name:        "待审核_关闭自动发布",
			autoPublish: false,
			req:         types.CreateVenueReq{Name: "选点待审馆", City: "上海市", Address: "南京路3号", Latitude: 31.23, Longitude: 121.47},
			wantBump:    false,
		},
		{
			name:        "直接发布_选点且开启自动发布",
			autoPublish: true,
			req:         types.CreateVenueReq{Name: "选点直发馆", City: "上海市", Address: "南京路4号", Latitude: 31.23, Longitude: 121.47},
			wantBump:    true,
		},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			svcCtx := newCreateVenueTestSvc(t)
			svcCtx.Config.Geocode.AutoPublish = tc.autoPublish
			if err := svcCtx.Redis.Set(context.Background(), "venue:version", "10", 0).Err(); err != nil {
				t.Fatalf("seed venue:version: %v", err)
			}

			ctx := context.WithValue(context.Background(), "user_id", int64(301))
			resp, err := NewCreateVenueLogic(ctx, svcCtx).CreateVenue(&tc.req)
			if err != nil || !resp.Success {
				t.Fatalf("create venue unexpected: resp=%+v err=%v", resp, err)
			}

			gotVersion, err := svcCtx.Redis.Get(context.Background(), "venue:version").Int64()
			if err != nil {
				t.Fatalf("read venue:version: %v", err)
			}
			wantVersion := int64(10)
			if tc.wantBump {
				wantVersion = 11
			}
			if gotVersion != wantVersion {
				t.Fatalf("venue:version = %d, want %d", gotVersion, wantVersion)
			}
		})
	}
}
