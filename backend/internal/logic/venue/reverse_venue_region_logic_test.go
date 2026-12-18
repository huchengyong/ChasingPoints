package venue

import (
	"context"
	"errors"
	"math"
	"testing"

	miniredis "github.com/alicebob/miniredis/v2"
	"github.com/redis/go-redis/v9"

	"chasing_points/internal/pkg/geocode"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
)

type fakeReverseGeocoder struct {
	calls  int
	region *geocode.Region
	err    error
}

func (f *fakeReverseGeocoder) ReverseGeocode(_ context.Context, _, _ float64) (*geocode.Region, error) {
	f.calls++
	if f.err != nil {
		return nil, f.err
	}
	return f.region, nil
}

func contextWithUserID(userID int64) context.Context {
	return context.WithValue(context.Background(), "user_id", userID)
}

func TestReverseVenueRegionRejectsInvalidCoordinatesWithoutCallingGeocoder(t *testing.T) {
	mr := miniredis.RunT(t)
	geocoder := &fakeReverseGeocoder{
		region: &geocode.Region{Province: "广东省", City: "深圳市", District: "南山区"},
	}
	svcCtx := &svc.ServiceContext{
		Redis:           redis.NewClient(&redis.Options{Addr: mr.Addr()}),
		ReverseGeocoder: geocoder,
	}

	cases := []struct {
		name string
		req  *types.ReverseVenueRegionReq
	}{
		{name: "nil req", req: nil},
		{name: "zero coords", req: &types.ReverseVenueRegionReq{Latitude: 0, Longitude: 0}},
		{name: "lat out of range", req: &types.ReverseVenueRegionReq{Latitude: 91, Longitude: 120}},
		{name: "lng out of range", req: &types.ReverseVenueRegionReq{Latitude: 30, Longitude: -181}},
		{name: "nan lat", req: &types.ReverseVenueRegionReq{Latitude: math.NaN(), Longitude: 120}},
		{name: "inf lng", req: &types.ReverseVenueRegionReq{Latitude: 30, Longitude: math.Inf(1)}},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			l := NewReverseVenueRegionLogic(contextWithUserID(1001), svcCtx)
			resp, err := l.ReverseVenueRegion(tc.req)
			if err != nil {
				t.Fatalf("expected nil err, got %v", err)
			}
			if resp.Success {
				t.Fatalf("expected failure for %s", tc.name)
			}
			if resp.Message != "位置参数无效" {
				t.Fatalf("expected 位置参数无效, got %q", resp.Message)
			}
		})
	}

	if geocoder.calls != 0 {
		t.Fatalf("expected geocoder not called, got %d", geocoder.calls)
	}
}

func TestReverseVenueRegionWithoutGeocoder(t *testing.T) {
	mr := miniredis.RunT(t)
	svcCtx := &svc.ServiceContext{
		Redis: redis.NewClient(&redis.Options{Addr: mr.Addr()}),
	}

	l := NewReverseVenueRegionLogic(contextWithUserID(1001), svcCtx)
	resp, err := l.ReverseVenueRegion(&types.ReverseVenueRegionReq{Latitude: 31.234583, Longitude: 121.507572})
	if err != nil {
		t.Fatalf("expected nil err, got %v", err)
	}
	if resp.Success {
		t.Fatal("expected failure when reverse geocoder is nil")
	}
	if resp.Message != "暂不支持按位置识别地区" {
		t.Fatalf("unexpected message %q", resp.Message)
	}
}

func TestReverseVenueRegionSuccess(t *testing.T) {
	mr := miniredis.RunT(t)
	geocoder := &fakeReverseGeocoder{
		region: &geocode.Region{
			Province: "广东省",
			City:     "深圳市",
			District: "南山区",
		},
	}
	svcCtx := &svc.ServiceContext{
		Redis:           redis.NewClient(&redis.Options{Addr: mr.Addr()}),
		ReverseGeocoder: geocoder,
	}

	l := NewReverseVenueRegionLogic(contextWithUserID(1001), svcCtx)
	resp, err := l.ReverseVenueRegion(&types.ReverseVenueRegionReq{Latitude: 22.53332, Longitude: 113.93041})
	if err != nil {
		t.Fatalf("expected nil err, got %v", err)
	}
	if !resp.Success {
		t.Fatalf("expected success, got message %q", resp.Message)
	}
	if resp.Province != "广东省" || resp.City != "深圳市" || resp.District != "南山区" {
		t.Fatalf("unexpected resp %#v", resp)
	}
	if geocoder.calls != 1 {
		t.Fatalf("expected 1 geocoder call, got %d", geocoder.calls)
	}
}

func TestReverseVenueRegionGeocoderError(t *testing.T) {
	mr := miniredis.RunT(t)
	geocoder := &fakeReverseGeocoder{
		err: errors.New("amap error"),
	}
	svcCtx := &svc.ServiceContext{
		Redis:           redis.NewClient(&redis.Options{Addr: mr.Addr()}),
		ReverseGeocoder: geocoder,
	}

	l := NewReverseVenueRegionLogic(contextWithUserID(1001), svcCtx)
	resp, err := l.ReverseVenueRegion(&types.ReverseVenueRegionReq{Latitude: 31.234583, Longitude: 121.507572})
	if err != nil {
		t.Fatalf("expected nil err, got %v", err)
	}
	if resp.Success {
		t.Fatal("expected failure when geocoder returns error")
	}
	if resp.Message != "暂时无法识别地区" {
		t.Fatalf("unexpected message %q", resp.Message)
	}
}

func TestReverseVenueRegionRateLimit(t *testing.T) {
	mr := miniredis.RunT(t)
	geocoder := &fakeReverseGeocoder{
		region: &geocode.Region{Province: "北京", City: "", District: "东城区"},
	}
	svcCtx := &svc.ServiceContext{
		Redis:           redis.NewClient(&redis.Options{Addr: mr.Addr()}),
		ReverseGeocoder: geocoder,
	}

	for i := 0; i < reverseRegionRateLimitPerMinute; i++ {
		l := NewReverseVenueRegionLogic(contextWithUserID(1001), svcCtx)
		resp, err := l.ReverseVenueRegion(&types.ReverseVenueRegionReq{Latitude: 39.928353, Longitude: 116.416357})
		if err != nil || !resp.Success {
			t.Fatalf("request %d must succeed, got resp=%#v err=%v", i+1, resp, err)
		}
	}

	l := NewReverseVenueRegionLogic(contextWithUserID(1001), svcCtx)
	resp, err := l.ReverseVenueRegion(&types.ReverseVenueRegionReq{Latitude: 39.928353, Longitude: 116.416357})
	if err != nil {
		t.Fatalf("expected nil err, got %v", err)
	}
	if resp.Success {
		t.Fatal("11th request must be rate limited")
	}
	if resp.Message != "操作太频繁，请稍后再试" {
		t.Fatalf("unexpected rate limit message %q", resp.Message)
	}
	if geocoder.calls != reverseRegionRateLimitPerMinute {
		t.Fatalf("expected %d geocoder calls, got %d", reverseRegionRateLimitPerMinute, geocoder.calls)
	}
}
