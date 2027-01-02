package venue

import (
	"context"
	"sort"

	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetNearbyVenuesLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取附近球馆
func NewGetNearbyVenuesLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetNearbyVenuesLogic {
	return &GetNearbyVenuesLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetNearbyVenuesLogic) GetNearbyVenues(req *types.GetNearbyVenuesReq) (resp *types.GetVenueListResp, err error) {
	if req == nil {
		req = &types.GetNearbyVenuesReq{}
	}
	if !model.IsValidVenueCoordinate(req.Latitude, req.Longitude) {
		return &types.GetVenueListResp{Success: true, Total: 0, List: []types.VenueInfo{}}, nil
	}

	radius, limit := model.NormalizeNearbyVenueParams(req.Radius, req.Limit)
	params := struct {
		Latitude, Longitude float64
		Radius, Limit       int
	}{venueLocationBucket(req.Latitude), venueLocationBucket(req.Longitude), radius, limit}
	cached, err := loadVenueCache(l.ctx, l.svcCtx, "nearby", params, venueNearbyCacheTTL, func() (cachedVenueList, error) {
		list, loadErr := l.svcCtx.VenueModel.FindNearby(req.Latitude, req.Longitude, radius, limit)
		if loadErr != nil {
			return cachedVenueList{}, loadErr
		}
		items := make([]types.VenueInfo, 0, len(list))
		for _, venue := range list {
			items = append(items, buildVenueInfo(venue, 0, 0))
		}
		return cachedVenueList{Total: int64(len(items)), Venues: items}, nil
	})
	if err != nil {
		l.Logger.Errorf("获取附近球馆失败: err=%v", err)
		return &types.GetVenueListResp{Success: false}, nil
	}

	items := make([]types.VenueInfo, len(cached.Venues))
	copy(items, cached.Venues)
	if len(items) > 0 {
		venueIDs := make([]int64, len(items))
		for i, item := range items {
			venueIDs[i] = item.Id
		}
		counts, countErr := loadVenueCheckinCounts(l.ctx, l.svcCtx, venueIDs)
		if countErr != nil {
			l.Logger.Errorf("获取附近球馆签到数失败: err=%v", countErr)
			return &types.GetVenueListResp{Success: false}, nil
		}
		for i := range items {
			items[i].CheckinCount = int(counts[items[i].Id])
			items[i].Distance = haversineDistanceMeters(req.Latitude, req.Longitude, items[i].Latitude, items[i].Longitude)
		}
		sort.SliceStable(items, func(i, j int) bool {
			return items[i].Distance < items[j].Distance
		})
	}

	return &types.GetVenueListResp{Success: true, Total: int64(len(items)), List: items}, nil
}
