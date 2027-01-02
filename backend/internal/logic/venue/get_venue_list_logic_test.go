package venue

import (
	"context"
	"fmt"
	"math"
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

func TestGetVenueListUsesBoundedScopedCheckinQueries(t *testing.T) {
	oneQueries := venueListQueryCount(t, 1)
	hundredQueries := venueListQueryCount(t, 100)
	if oneQueries != 3 || hundredQueries != 3 {
		t.Fatalf("venue list must use fixed COUNT + page venues + scoped IN checkin aggregation: one=%d hundred=%d", oneQueries, hundredQueries)
	}
}

func venueListQueryCount(t *testing.T, venueCount int) int {
	t.Helper()
	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+fmt.Sprintf("-%d?mode=memory&cache=shared", venueCount)), &gorm.Config{Logger: observability.NewGormLogger(time.Hour)})
	if err != nil {
		t.Fatalf("open sqlite: %v", err)
	}
	if err := db.AutoMigrate(&model.Venue{}, &model.VenueCheckin{}); err != nil {
		t.Fatalf("prepare venue schema: %v", err)
	}
	venues := make([]model.Venue, 0, venueCount)
	checkins := make([]model.VenueCheckin, 0, venueCount*2)
	for i := 1; i <= venueCount; i++ {
		venueID := int64(i)
		venues = append(venues, model.Venue{Id: venueID, Name: fmt.Sprintf("球馆%d", i), City: "上海", FullAddress: fmt.Sprintf("上海地址%d", i), Status: model.VenueStatusPublished, GeoStatus: model.VenueGeoStatusSuccess, Latitude: 31.2, Longitude: 121.4})
		for checkin := 0; checkin < i%3; checkin++ {
			checkins = append(checkins, model.VenueCheckin{VenueId: venueID, UserId: int64(checkin + 1)})
		}
	}
	if err := db.Create(&venues).Error; err != nil {
		t.Fatalf("seed venues: %v", err)
	}
	if len(checkins) > 0 {
		if err := db.Create(&checkins).Error; err != nil {
			t.Fatalf("seed checkins: %v", err)
		}
	}
	metrics := observability.NewRequestMetrics(time.Now())
	ctx := observability.WithRequestMetrics(context.Background(), metrics)
	svcCtx := &svc.ServiceContext{VenueModel: model.NewVenueModel(db.WithContext(ctx))}
	resp, err := NewGetVenueListLogic(ctx, svcCtx).GetVenueList(&types.GetVenueListReq{Page: 1, PageSize: 100, City: "上海"})
	if err != nil || !resp.Success || resp.Total != int64(venueCount) || len(resp.List) != venueCount {
		t.Fatalf("get venues: resp=%#v err=%v", resp, err)
	}
	if venueCount >= 2 && resp.List[venueCount-2].CheckinCount != 2 {
		t.Fatalf("scoped checkin count missing: %#v", resp.List)
	}
	return int(metrics.Snapshot().SQLCount)
}

func TestVenueListCacheSharesAcrossLocationsAndSurvivesCheckinWithFreshCount(t *testing.T) {
	miniRedis := miniredis.RunT(t)
	client := redis.NewClient(&redis.Options{Addr: miniRedis.Addr()})
	t.Cleanup(func() { _ = client.Close() })
	ResetVenueCacheForTest()

	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{Logger: observability.NewGormLogger(time.Hour)})
	if err != nil {
		t.Fatalf("open sqlite: %v", err)
	}
	if err := db.AutoMigrate(&model.Venue{}, &model.VenueCheckin{}); err != nil {
		t.Fatalf("prepare schema: %v", err)
	}
	if err := db.Create(&[]model.Venue{
		{Id: 1, Name: "外滩球馆", City: "上海市", FullAddress: "上海市黄浦区中山东一路1号", Status: model.VenueStatusPublished, GeoStatus: model.VenueGeoStatusSuccess, Latitude: 31.2400, Longitude: 121.4900},
		{Id: 2, Name: "张江球馆", City: "上海市", FullAddress: "上海市浦东新区祖冲之路2号", Status: model.VenueStatusPublished, GeoStatus: model.VenueGeoStatusSuccess, Latitude: 31.2050, Longitude: 121.5900},
	}).Error; err != nil {
		t.Fatalf("seed venues: %v", err)
	}
	svcCtx := &svc.ServiceContext{
		DB:                db,
		Redis:             client,
		VenueModel:        model.NewVenueModel(db),
		VenueCheckinModel: model.NewVenueCheckinModel(db),
	}

	// 1) 首次请求：回源 DB（COUNT + page + scoped checkins = 3 条 SQL），填充列表缓存与签到计数缓存。
	m1 := observability.NewRequestMetrics(time.Now())
	ctx1 := observability.WithRequestMetrics(context.Background(), m1)
	r1, err := NewGetVenueListLogic(ctx1, svcCtx).GetVenueList(&types.GetVenueListReq{
		Page: 1, PageSize: 10, City: "上海市", Latitude: 31.2400, Longitude: 121.4900,
	})
	if err != nil || !r1.Success || len(r1.List) != 2 || m1.Snapshot().SQLCount != 3 {
		t.Fatalf("cold list unexpected: resp=%+v sql=%d err=%v", r1, m1.Snapshot().SQLCount, err)
	}

	// 2) 不同坐标的同城用户请求同一页：0 条 SQL 命中共享缓存，且各自距离独立计算。
	m2 := observability.NewRequestMetrics(time.Now())
	ctx2 := observability.WithRequestMetrics(context.Background(), m2)
	r2, err := NewGetVenueListLogic(ctx2, svcCtx).GetVenueList(&types.GetVenueListReq{
		Page: 1, PageSize: 10, City: " 上海市 ", Latitude: 31.2050, Longitude: 121.5900,
	})
	if err != nil || !r2.Success || len(r2.List) != 2 || m2.Snapshot().SQLCount != 0 {
		t.Fatalf("warm list from another coordinate must hit cache with 0 SQL: sql=%d err=%v", m2.Snapshot().SQLCount, err)
	}
	if r1.List[0].Distance <= 1000 || r2.List[0].Distance >= 100 {
		t.Fatalf("distances must reflect each viewer's coordinate: r1=%v r2=%v", r1.List[0].Distance, r2.List[0].Distance)
	}

	// 3) 用户在 2 号球馆签到：只失效 2 号球馆的签到计数缓存，列表缓存保持命中，仅回源 1 条单馆 COUNT SQL！
	checkinCtx := context.WithValue(context.Background(), "user_id", int64(801))
	checkinResp, err := NewCheckinVenueLogic(checkinCtx, svcCtx).CheckinVenue(&types.CheckinVenueReq{VenueId: 2})
	if err != nil || !checkinResp.Success {
		t.Fatalf("checkin failed: resp=%+v err=%v", checkinResp, err)
	}

	m3 := observability.NewRequestMetrics(time.Now())
	ctx3 := observability.WithRequestMetrics(context.Background(), m3)
	r3, err := NewGetVenueListLogic(ctx3, svcCtx).GetVenueList(&types.GetVenueListReq{Page: 1, PageSize: 10, City: "上海市"})
	if err != nil || !r3.Success || len(r3.List) != 2 {
		t.Fatalf("list after checkin failed: resp=%+v err=%v", r3, err)
	}
	if m3.Snapshot().SQLCount != 1 {
		t.Fatalf("list page cache must stay warm after checkin and only reload missed checkin count (1 SQL), got %d", m3.Snapshot().SQLCount)
	}
	if r3.List[0].Id != 2 || r3.List[0].CheckinCount != 1 || r3.List[1].CheckinCount != 0 {
		t.Fatalf("checkin count must refresh immediately after checkin: %+v", r3.List)
	}

	// 4) 再次请求全部命中缓存：0 条 SQL。
	m4 := observability.NewRequestMetrics(time.Now())
	ctx4 := observability.WithRequestMetrics(context.Background(), m4)
	r4, err := NewGetVenueListLogic(ctx4, svcCtx).GetVenueList(&types.GetVenueListReq{Page: 1, PageSize: 10, City: "上海市"})
	if err != nil || !r4.Success || m4.Snapshot().SQLCount != 0 || r4.List[0].CheckinCount != 1 {
		t.Fatalf("expected full cache hit with 0 SQL, got sql=%d resp=%+v err=%v", m4.Snapshot().SQLCount, r4, err)
	}

	// 5) 非法坐标不会触发 NaN 距离。
	r5, err := NewGetVenueListLogic(context.Background(), svcCtx).GetVenueList(&types.GetVenueListReq{
		Page: 1, PageSize: 10, City: "上海市", Latitude: math.NaN(), Longitude: 121.5,
	})
	if err != nil || !r5.Success || r5.List[0].Distance != 0 {
		t.Fatalf("invalid coordinate must yield 0 distance: resp=%+v err=%v", r5, err)
	}
}
