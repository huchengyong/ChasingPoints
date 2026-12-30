package venue

import (
	"context"
	"math"
	"testing"

	"chasing_points/internal/model"
	"chasing_points/internal/types"
)

func TestCheckinVenueChecksDistanceOnlyWhenItCan(t *testing.T) {
	const venueLat, venueLng = 22.540796, 113.917176
	// 纬度 0.001 度约 111 米。
	cases := []struct {
		name               string
		venueLat, venueLng float64
		lat, lng           float64
		wantSuccess        bool
		wantOnSite         bool
		wantMessage        string
	}{
		{"店内", venueLat, venueLng, venueLat + 0.001, venueLng, true, true, "签到成功"},
		{"略超范围", venueLat, venueLng, venueLat + 0.004, venueLng, false, false, "离球馆约 445 米，到店后再签到"},
		{"很远", venueLat, venueLng, venueLat + 0.1, venueLng, false, false, "离球馆约 11.1 公里，到店后再签到"},
		{"客户端未上报位置", venueLat, venueLng, 0, 0, true, false, "签到成功"},
		{"球馆未录入坐标", 0, 0, venueLat, venueLng, true, false, "签到成功"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			svcCtx, db := setupVenueDetailTestEnv(t)
			if err := db.Create(&model.Venue{
				Id: 10, Name: "星轨台球", Address: "科苑路 8 号", City: "深圳市",
				Latitude: tc.venueLat, Longitude: tc.venueLng, Status: model.VenueStatusPublished,
			}).Error; err != nil {
				t.Fatalf("seed venue: %v", err)
			}

			ctx := context.WithValue(context.Background(), "user_id", int64(101))
			req := &types.CheckinVenueReq{VenueId: 10, Latitude: tc.lat, Longitude: tc.lng}
			resp, err := NewCheckinVenueLogic(ctx, svcCtx).CheckinVenue(req)
			if err != nil {
				t.Fatalf("checkin: %v", err)
			}
			if resp.Success != tc.wantSuccess || resp.Message != tc.wantMessage {
				t.Fatalf("resp = %+v, want success=%v message=%q", resp, tc.wantSuccess, tc.wantMessage)
			}

			var rows []model.VenueCheckin
			if err := db.Find(&rows).Error; err != nil {
				t.Fatalf("load checkins: %v", err)
			}
			if !tc.wantSuccess {
				if len(rows) != 0 {
					t.Fatalf("rejected checkin must not be stored, got %+v", rows)
				}
				return
			}
			if len(rows) != 1 || rows[0].OnSite != tc.wantOnSite {
				t.Fatalf("rows = %+v, want one row with on_site=%v", rows, tc.wantOnSite)
			}

			again, err := NewCheckinVenueLogic(ctx, svcCtx).CheckinVenue(req)
			if err != nil || again.Success || again.Message != "今日已签到" {
				t.Fatalf("second checkin = %+v, err=%v", again, err)
			}
		})
	}
}

func TestCheckinVenueRejectsImpossibleCoordinates(t *testing.T) {
	const venueLat, venueLng = 22.540796, 113.917176
	svcCtx, db := setupVenueDetailTestEnv(t)
	if err := db.Create(&model.Venue{
		Id: 10, Name: "星轨台球", Address: "科苑路 8 号", City: "深圳市",
		Latitude: venueLat, Longitude: venueLng, Status: model.VenueStatusPublished,
	}).Error; err != nil {
		t.Fatalf("seed venue: %v", err)
	}
	ctx := context.WithValue(context.Background(), "user_id", int64(101))
	cases := []struct {
		name     string
		lat, lng float64
	}{
		{"纬度超界", 140, -66},
		{"纬度极大", 500, -66},
		{"纬度极小", -200, -66},
		{"同相位绕过纬度", venueLat + 360, venueLng},
		{"经度超界", venueLat, 181},
		{"经度负超界", venueLat, -181},
		{"NaN坐标", math.NaN(), venueLng},
		{"无穷大坐标", math.Inf(1), venueLng},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			resp, err := NewCheckinVenueLogic(ctx, svcCtx).CheckinVenue(&types.CheckinVenueReq{VenueId: 10, Latitude: tc.lat, Longitude: tc.lng})
			if err != nil || resp.Success || resp.Message != "当前位置无效，请重新定位" {
				t.Fatalf("lat=%v lng=%v got resp=%+v err=%v, want rejected invalid location message", tc.lat, tc.lng, resp, err)
			}
		})
	}
	var rows []model.VenueCheckin
	if err := db.Find(&rows).Error; err != nil {
		t.Fatalf("load checkins: %v", err)
	}
	if len(rows) != 0 {
		t.Fatalf("invalid coordinates must not store checkins, got %+v", rows)
	}
}
