package venue

import (
	"context"
	"fmt"
	"math"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

// maxCheckinDistanceMeters 是到店签到允许的最大距离，为室内定位漂移和球馆坐标误差留出余量。
const maxCheckinDistanceMeters = 300

type CheckinVenueLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 打卡球馆
func NewCheckinVenueLogic(ctx context.Context, svcCtx *svc.ServiceContext) *CheckinVenueLogic {
	return &CheckinVenueLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *CheckinVenueLogic) CheckinVenue(req *types.CheckinVenueReq) (resp *types.CommonResp, err error) {
	userIdInt, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		l.Logger.Errorf("获取用户ID失败: %v", err)
		return &types.CommonResp{Success: false}, nil
	}

	venue, err := l.svcCtx.VenueModel.FindById(req.VenueId)
	if err != nil {
		l.Logger.Errorf("查询球馆失败: venueId=%d err=%v", req.VenueId, err)
		return &types.CommonResp{Success: false, Message: "签到失败"}, nil
	}
	if venue == nil || venue.Status != model.VenueStatusPublished || venue.DuplicateOfVenueId != nil {
		return &types.CommonResp{Success: false, Message: "球馆不存在或暂未开放"}, nil
	}

	loc := logicx.BizLocation(l.svcCtx)
	now := time.Now().In(loc)
	dayStart := time.Date(now.Year(), now.Month(), now.Day(), 0, 0, 0, 0, loc)
	hasCheckedIn, err := l.svcCtx.VenueCheckinModel.HasCheckedInBetween(req.VenueId, userIdInt, dayStart, dayStart.Add(24*time.Hour))
	if err != nil {
		l.Logger.Errorf("检查签到状态失败: venueId=%d userId=%d err=%v", req.VenueId, userIdInt, err)
		return &types.CommonResp{Success: false, Message: "签到失败"}, nil
	}
	if hasCheckedIn {
		return &types.CommonResp{Success: false, Message: "今日已签到"}, nil
	}

	// 未上报位置的客户端（iOS、Android 与旧版小程序）和未录入坐标的球馆无法核对，签到照旧但不标记到店。
	onSite := false
	hasReqCoord := req.Latitude != 0 || req.Longitude != 0
	if hasReqCoord && !isValidCheckinCoordinate(req.Latitude, req.Longitude) {
		return &types.CommonResp{Success: false, Message: "当前位置无效，请重新定位"}, nil
	}
	if hasReqCoord && (venue.Latitude != 0 || venue.Longitude != 0) {
		distance := haversineDistanceMeters(req.Latitude, req.Longitude, venue.Latitude, venue.Longitude)
		if math.IsNaN(distance) || math.IsInf(distance, 0) {
			return &types.CommonResp{Success: false, Message: "当前位置无效，请重新定位"}, nil
		}
		if onSite = distance <= maxCheckinDistanceMeters; !onSite {
			return &types.CommonResp{Success: false, Message: tooFarToCheckinMessage(distance)}, nil
		}
	}

	checkin := &model.VenueCheckin{VenueId: req.VenueId, UserId: userIdInt, OnSite: onSite}
	if err = l.svcCtx.VenueCheckinModel.Create(checkin); err != nil {
		l.Logger.Errorf("创建签到记录失败: venueId=%d userId=%d err=%v", req.VenueId, userIdInt, err)
		return &types.CommonResp{Success: false, Message: "签到失败"}, nil
	}
	if cacheErr := InvalidateVenueCheckinCache(l.ctx, l.svcCtx, req.VenueId); cacheErr != nil {
		l.Logger.Errorf("失效球馆签到缓存失败: venueId=%d err=%v", req.VenueId, cacheErr)
	}

	return &types.CommonResp{Success: true, Message: "签到成功"}, nil
}

func isValidCheckinCoordinate(latitude, longitude float64) bool {
	if math.IsNaN(latitude) || math.IsNaN(longitude) || math.IsInf(latitude, 0) || math.IsInf(longitude, 0) {
		return false
	}
	return latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180
}

func tooFarToCheckinMessage(distance float64) string {
	if distance < 1000 {
		return fmt.Sprintf("离球馆约 %.0f 米，到店后再签到", distance)
	}
	return fmt.Sprintf("离球馆约 %.1f 公里，到店后再签到", distance/1000)
}
