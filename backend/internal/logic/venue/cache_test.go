package venue

import (
	"context"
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

func TestVenueNearbyCacheUsesLocationBucketsRadiusLimitAndVersion(t *testing.T) {
	miniRedis := miniredis.RunT(t)
	client := redis.NewClient(&redis.Options{Addr: miniRedis.Addr()})
	t.Cleanup(func() { _ = client.Close() })
	svcCtx := &svc.ServiceContext{Redis: client}
	ResetVenueCacheForTest()
	loads := 0
	load := func() (types.GetVenueListResp, error) {
		loads++
		return types.GetVenueListResp{Success: true, Total: int64(loads)}, nil
	}
	params := func(latitude, longitude float64, radius, limit int) interface{} {
		return struct {
			Latitude, Longitude float64
			Radius, Limit       int
		}{venueLocationBucket(latitude), venueLocationBucket(longitude), radius, limit}
	}
	first, err := loadVenueCache(context.Background(), svcCtx, "nearby", params(22.54311, 114.05781, 5000, 3), venueNearbyCacheTTL, load)
	second, secondErr := loadVenueCache(context.Background(), svcCtx, "nearby", params(22.54314, 114.05784, 5000, 3), venueNearbyCacheTTL, load)
	third, thirdErr := loadVenueCache(context.Background(), svcCtx, "nearby", params(22.54314, 114.05784, 3000, 3), venueNearbyCacheTTL, load)
	if err != nil || secondErr != nil || thirdErr != nil || first.Total != 1 || second.Total != 1 || third.Total != 2 || loads != 2 {
		t.Fatalf("unexpected venue bucket cache: first=%+v second=%+v third=%+v loads=%d errors=%v/%v/%v", first, second, third, loads, err, secondErr, thirdErr)
	}
	if err := BumpVenueCacheVersion(context.Background(), svcCtx); err != nil {
		t.Fatalf("bump venue version: %v", err)
	}
	fourth, err := loadVenueCache(context.Background(), svcCtx, "nearby", params(22.54311, 114.05781, 5000, 3), venueNearbyCacheTTL, load)
	if err != nil || fourth.Total != 3 || loads != 3 {
		t.Fatalf("venue version must invalidate cached candidates: value=%+v loads=%d err=%v", fourth, loads, err)
	}
}

func TestVenueCheckinInvalidationPreservesListAndNearbyCaches(t *testing.T) {
	miniRedis := miniredis.RunT(t)
	client := redis.NewClient(&redis.Options{Addr: miniRedis.Addr()})
	t.Cleanup(func() { _ = client.Close() })
	svcCtx := &svc.ServiceContext{Redis: client}
	ResetVenueCacheForTest()

	listLoads, detailLoads := 0, 0
	_, err := loadVenueCache(context.Background(), svcCtx, "list", struct{ Page int }{1}, venueListCacheTTL, func() (int, error) {
		listLoads++
		return listLoads, nil
	})
	if err != nil {
		t.Fatalf("warm list cache: %v", err)
	}
	_, err = loadVenueCache(context.Background(), svcCtx, "detail", int64(10), venueDetailCacheTTL, func() (int, error) {
		detailLoads++
		return detailLoads, nil
	})
	if err != nil {
		t.Fatalf("warm detail cache: %v", err)
	}
	if err := client.Set(context.Background(), venueCheckinCountCacheKey(10), "5", venueCheckinCountTTL).Err(); err != nil {
		t.Fatalf("seed checkin count cache: %v", err)
	}

	if err := InvalidateVenueCheckinCache(context.Background(), svcCtx, 10); err != nil {
		t.Fatalf("invalidate venue checkin cache: %v", err)
	}

	// 列表缓存仍命中，不触发回源。
	gotList, err := loadVenueCache(context.Background(), svcCtx, "list", struct{ Page int }{1}, venueListCacheTTL, func() (int, error) {
		listLoads++
		return listLoads, nil
	})
	if err != nil || gotList != 1 || listLoads != 1 {
		t.Fatalf("list cache must survive checkin invalidation: got=%d loads=%d err=%v", gotList, listLoads, err)
	}

	// 对应球馆详情缓存与签到计数缓存已失效。
	gotDetail, err := loadVenueCache(context.Background(), svcCtx, "detail", int64(10), venueDetailCacheTTL, func() (int, error) {
		detailLoads++
		return detailLoads, nil
	})
	if err != nil || gotDetail != 2 || detailLoads != 2 {
		t.Fatalf("detail cache must be invalidated by checkin: got=%d loads=%d err=%v", gotDetail, detailLoads, err)
	}
	if _, getErr := client.Get(context.Background(), venueCheckinCountCacheKey(10)).Result(); getErr != redis.Nil {
		t.Fatalf("checkin count cache must be deleted, got err=%v", getErr)
	}
}

func TestGetNearbyVenuesNormalizesCacheKeysAndRejectsInvalidCoordinates(t *testing.T) {
	miniRedis := miniredis.RunT(t)
	client := redis.NewClient(&redis.Options{Addr: miniRedis.Addr()})
	t.Cleanup(func() { _ = client.Close() })
	ResetVenueCacheForTest()

	svcCtx := &svc.ServiceContext{Redis: client}
	invalidResp, err := NewGetNearbyVenuesLogic(context.Background(), svcCtx).GetNearbyVenues(&types.GetNearbyVenuesReq{
		Latitude: 999, Longitude: 121.4, Radius: 5000, Limit: 20,
	})
	if err != nil || !invalidResp.Success || len(invalidResp.List) != 0 {
		t.Fatalf("invalid coordinate must return empty success without touching DB: resp=%+v err=%v", invalidResp, err)
	}
}

func TestVenueCheckinCountsFallbackToDatabaseWhenRedisUnavailable(t *testing.T) {
	miniRedis := miniredis.RunT(t)
	addr := miniRedis.Addr()
	miniRedis.Close() // 模拟 Redis 宕机
	client := redis.NewClient(&redis.Options{
		Addr:        addr,
		MaxRetries:  0,
		DialTimeout: 50 * time.Millisecond,
	})
	t.Cleanup(func() { _ = client.Close() })
	ResetVenueCacheForTest()

	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+"?mode=memory&cache=shared"), &gorm.Config{})
	if err != nil {
		t.Fatalf("open sqlite: %v", err)
	}
	if err := db.AutoMigrate(&model.Venue{}, &model.VenueCheckin{}); err != nil {
		t.Fatalf("prepare schema: %v", err)
	}
	if err := db.Create(&model.Venue{Id: 10, Name: "球馆", City: "上海市", FullAddress: "上海市10号", Status: model.VenueStatusPublished, GeoStatus: model.VenueGeoStatusSuccess}).Error; err != nil {
		t.Fatalf("seed venue: %v", err)
	}
	if err := db.Create(&[]model.VenueCheckin{{VenueId: 10, UserId: 1}, {VenueId: 10, UserId: 2}}).Error; err != nil {
		t.Fatalf("seed checkins: %v", err)
	}

	svcCtx := &svc.ServiceContext{
		Redis:      client,
		VenueModel: model.NewVenueModel(db),
	}
	resp, err := NewGetVenueListLogic(context.Background(), svcCtx).GetVenueList(&types.GetVenueListReq{Page: 1, PageSize: 10, City: "上海市"})
	if err != nil || !resp.Success || len(resp.List) != 1 || resp.List[0].CheckinCount != 2 {
		t.Fatalf("must fall back to DB cleanly when Redis is unavailable: resp=%+v err=%v", resp, err)
	}
}
