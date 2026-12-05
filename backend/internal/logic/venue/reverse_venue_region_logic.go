package venue

import (
	"context"
	"errors"
	"fmt"
	"math"
	"time"

	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

const (
	reverseRegionRateLimitPerMinute = 10
	reverseRegionRateLimitKeyPrefix = "rl:venue_reverse_region:"
)

type ReverseVenueRegionLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 按坐标解析省市区
func NewReverseVenueRegionLogic(ctx context.Context, svcCtx *svc.ServiceContext) *ReverseVenueRegionLogic {
	return &ReverseVenueRegionLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *ReverseVenueRegionLogic) ReverseVenueRegion(req *types.ReverseVenueRegionReq) (*types.ReverseVenueRegionResp, error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		l.Logger.Errorf("获取用户ID失败: %v", err)
		return &types.ReverseVenueRegionResp{Success: false, Message: "登录状态已失效"}, nil
	}

	if req == nil || !isValidReverseRegionCoordinate(req.Latitude, req.Longitude) {
		return &types.ReverseVenueRegionResp{Success: false, Message: "位置参数无效"}, nil
	}

	if l.svcCtx == nil || l.svcCtx.ReverseGeocoder == nil {
		return &types.ReverseVenueRegionResp{Success: false, Message: "暂不支持按位置识别地区"}, nil
	}

	allowed, limitErr := l.allowRequest(userID)
	if limitErr != nil {
		l.Logger.Errorf("按坐标解析省市区限流失败: userId=%d err=%v", userID, limitErr)
		return &types.ReverseVenueRegionResp{Success: false, Message: "暂时无法识别地区"}, nil
	}
	if !allowed {
		return &types.ReverseVenueRegionResp{Success: false, Message: "操作太频繁，请稍后再试"}, nil
	}

	region, err := l.svcCtx.ReverseGeocoder.ReverseGeocode(l.ctx, req.Latitude, req.Longitude)
	if err != nil {
		l.Logger.Errorf("按坐标解析省市区失败: userId=%d err=%v", userID, err)
		return &types.ReverseVenueRegionResp{Success: false, Message: "暂时无法识别地区"}, nil
	}

	return &types.ReverseVenueRegionResp{
		Success:  true,
		Province: region.Province,
		City:     region.City,
		District: region.District,
	}, nil
}

func (l *ReverseVenueRegionLogic) allowRequest(userID int64) (bool, error) {
	if l.svcCtx == nil || l.svcCtx.Redis == nil {
		return false, errors.New("redis unavailable")
	}

	key := fmt.Sprintf("%s%d", reverseRegionRateLimitKeyPrefix, userID)
	pipe := l.svcCtx.Redis.TxPipeline()
	incr := pipe.Incr(l.ctx, key)
	ttl := pipe.TTL(l.ctx, key)
	if _, err := pipe.Exec(l.ctx); err != nil {
		return false, err
	}
	if ttl.Val() < 0 {
		if err := l.svcCtx.Redis.Expire(l.ctx, key, time.Minute).Err(); err != nil {
			return false, err
		}
	}
	return incr.Val() <= reverseRegionRateLimitPerMinute, nil
}

func isValidReverseRegionCoordinate(latitude, longitude float64) bool {
	if math.IsNaN(latitude) || math.IsNaN(longitude) || math.IsInf(latitude, 0) || math.IsInf(longitude, 0) {
		return false
	}
	if latitude == 0 && longitude == 0 {
		return false
	}
	return latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180
}
