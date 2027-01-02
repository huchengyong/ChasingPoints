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

	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func TestGetMyCheckinsUsesBatchVenueLookupWithoutNPlusOne(t *testing.T) {
	oneQueries := myCheckinsQueryCount(t, 1)
	twentyQueries := myCheckinsQueryCount(t, 20)
	if oneQueries != 3 || twentyQueries != 3 {
		t.Fatalf("my checkins must use fixed COUNT + page + batch FindByIds (3 SQL): one=%d twenty=%d", oneQueries, twentyQueries)
	}
}

func myCheckinsQueryCount(t *testing.T, count int) int {
	t.Helper()
	db, err := gorm.Open(sqlite.Open("file:"+t.Name()+fmt.Sprintf("-%d?mode=memory&cache=shared", count)), &gorm.Config{Logger: observability.NewGormLogger(time.Hour)})
	if err != nil {
		t.Fatalf("open sqlite: %v", err)
	}
	if err := db.AutoMigrate(&model.Venue{}, &model.VenueCheckin{}); err != nil {
		t.Fatalf("prepare schema: %v", err)
	}
	venues := make([]model.Venue, 0, count)
	checkins := make([]model.VenueCheckin, 0, count)
	now := time.Now()
	for i := 1; i <= count; i++ {
		venues = append(venues, model.Venue{
			Id: int64(i), Name: fmt.Sprintf("球馆-%d", i), City: "上海市",
			FullAddress: fmt.Sprintf("上海市地址-%d", i), Status: model.VenueStatusPublished,
		})
		checkins = append(checkins, model.VenueCheckin{
			Id: int64(i), VenueId: int64(i), UserId: 101, CreatedAt: now.Add(time.Duration(i) * time.Minute),
		})
	}
	if err := db.Create(&venues).Error; err != nil {
		t.Fatalf("seed venues: %v", err)
	}
	if err := db.Create(&checkins).Error; err != nil {
		t.Fatalf("seed checkins: %v", err)
	}

	metrics := observability.NewRequestMetrics(time.Now())
	ctx := observability.WithRequestMetrics(context.WithValue(context.Background(), "user_id", int64(101)), metrics)
	svcCtx := &svc.ServiceContext{
		VenueModel:        model.NewVenueModel(db.WithContext(ctx)),
		VenueCheckinModel: model.NewVenueCheckinModel(db.WithContext(ctx)),
	}
	resp, err := NewGetMyCheckinsLogic(ctx, svcCtx).GetMyCheckins(&types.GetMyCheckinsReq{Page: 1, PageSize: 20})
	if err != nil || !resp.Success || resp.Total != int64(count) || len(resp.List) != count {
		t.Fatalf("get my checkins unexpected: resp=%+v err=%v", resp, err)
	}
	if resp.List[0].VenueName != fmt.Sprintf("球馆-%d", count) {
		t.Fatalf("expected latest checkin venue name 球馆-%d, got %+v", count, resp.List[0])
	}
	return int(metrics.Snapshot().SQLCount)
}
