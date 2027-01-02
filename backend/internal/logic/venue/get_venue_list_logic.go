package venue

import (
	"context"
	"encoding/json"
	"math"
	"strings"

	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
)

type cachedVenueList struct {
	Total  int64             `json:"total"`
	Venues []types.VenueInfo `json:"venues"`
}

type GetVenueListLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取球馆列表
func NewGetVenueListLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetVenueListLogic {
	return &GetVenueListLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetVenueListLogic) GetVenueList(req *types.GetVenueListReq) (resp *types.GetVenueListResp, err error) {
	if req == nil {
		req = &types.GetVenueListReq{}
	}
	page, pageSize := model.NormalizeVenuePage(req.Page, req.PageSize)
	city := strings.TrimSpace(req.City)

	// 列表缓存不带用户坐标，同城同页共享；距离和签到数在缓存外组装。
	params := struct {
		Page, PageSize int
		City           string
	}{page, pageSize, city}
	cached, err := loadVenueCache(l.ctx, l.svcCtx, "list", params, venueListCacheTTL, func() (cachedVenueList, error) {
		list, total, loadErr := l.svcCtx.VenueModel.FindList(page, pageSize, city)
		if loadErr != nil {
			return cachedVenueList{}, loadErr
		}
		items := make([]types.VenueInfo, 0, len(list))
		for _, venue := range list {
			items = append(items, buildVenueInfo(venue, 0, 0))
		}
		return cachedVenueList{Total: total, Venues: items}, nil
	})
	if err != nil {
		l.Logger.Errorf("获取球馆列表失败: err=%v", err)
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
			l.Logger.Errorf("获取球馆签到数失败: err=%v", countErr)
			return &types.GetVenueListResp{Success: false}, nil
		}
		hasCoord := (req.Latitude != 0 || req.Longitude != 0) && model.IsValidVenueCoordinate(req.Latitude, req.Longitude)
		for i := range items {
			items[i].CheckinCount = int(counts[items[i].Id])
			if hasCoord && (items[i].Latitude != 0 || items[i].Longitude != 0) {
				items[i].Distance = haversineDistanceMeters(req.Latitude, req.Longitude, items[i].Latitude, items[i].Longitude)
			} else {
				items[i].Distance = 0
			}
		}
	}

	return &types.GetVenueListResp{Success: true, Total: cached.Total, List: items}, nil
}

func parseVenueImages(imagesJSON string) []string {
	if imagesJSON == "" {
		return []string{}
	}

	var images []string
	if err := json.Unmarshal([]byte(imagesJSON), &images); err != nil {
		return []string{}
	}
	return images
}

func buildVenueInfo(venue model.Venue, checkinCount int, distance float64) types.VenueInfo {
	return types.VenueInfo{
		Id:            venue.Id,
		Name:          venue.Name,
		Address:       venue.Address,
		City:          venue.City,
		District:      venue.District,
		Latitude:      venue.Latitude,
		Longitude:     venue.Longitude,
		Phone:         venue.Phone,
		Images:        parseVenueImages(venue.Images),
		BusinessHours: venue.BusinessHours,
		TableCount:    venue.TableCount,
		PriceRange:    venue.PriceRange,
		Description:   venue.Description,
		Distance:      distance,
		CheckinCount:  checkinCount,
		Status:        venue.Status,
	}
}

func haversineDistanceMeters(lat1, lon1, lat2, lon2 float64) float64 {
	const earthRadius = 6371000.0

	lat1Rad := lat1 * math.Pi / 180
	lon1Rad := lon1 * math.Pi / 180
	lat2Rad := lat2 * math.Pi / 180
	lon2Rad := lon2 * math.Pi / 180

	dLat := lat2Rad - lat1Rad
	dLon := lon2Rad - lon1Rad

	a := math.Sin(dLat/2)*math.Sin(dLat/2) +
		math.Cos(lat1Rad)*math.Cos(lat2Rad)*math.Sin(dLon/2)*math.Sin(dLon/2)
	c := 2 * math.Atan2(math.Sqrt(a), math.Sqrt(1-a))

	return earthRadius * c
}
