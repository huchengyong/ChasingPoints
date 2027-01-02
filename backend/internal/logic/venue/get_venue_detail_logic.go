package venue

import (
	"context"
	"strings"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetVenueDetailLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

type cachedVenueDetail struct {
	Venue          *types.VenueInfo           `json:"venue"`
	RecentCheckins []types.VenueRecentCheckin `json:"recent_checkins"`
}

// 获取球馆详情
func NewGetVenueDetailLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetVenueDetailLogic {
	return &GetVenueDetailLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetVenueDetailLogic) GetVenueDetail(req *types.GetVenueDetailReq) (resp *types.GetVenueDetailResp, err error) {
	venueID := int64(0)
	if req != nil {
		venueID = req.VenueId
	}
	if venueID <= 0 {
		return &types.GetVenueDetailResp{
			Success:        true,
			Venue:          nil,
			HasCheckedIn:   false,
			RecentCheckins: []types.VenueRecentCheckin{},
		}, nil
	}

	result, err := loadVenueCache(l.ctx, l.svcCtx, "detail", venueID, venueDetailCacheTTL, func() (cachedVenueDetail, error) {
		venue, loadErr := l.svcCtx.VenueModel.FindById(venueID)
		if loadErr != nil {
			return cachedVenueDetail{}, loadErr
		}
		if venue == nil || venue.Status != model.VenueStatusPublished || venue.DuplicateOfVenueId != nil {
			return cachedVenueDetail{
				Venue:          nil,
				RecentCheckins: []types.VenueRecentCheckin{},
			}, nil
		}

		counts, loadErr := loadVenueCheckinCounts(l.ctx, l.svcCtx, []int64{venue.Id})
		if loadErr != nil {
			return cachedVenueDetail{}, loadErr
		}
		checkinCount := counts[venue.Id]

		recentCheckins := make([]types.VenueRecentCheckin, 0)
		if l.svcCtx.VenueCheckinModel != nil {
			rows, recentErr := l.svcCtx.VenueCheckinModel.FindRecentByVenue(venue.Id, 10)
			if recentErr != nil {
				return cachedVenueDetail{}, recentErr
			}
			recentCheckins, recentErr = l.buildRecentCheckins(rows)
			if recentErr != nil {
				return cachedVenueDetail{}, recentErr
			}
		}

		item := buildVenueInfo(*venue, int(checkinCount), 0)
		return cachedVenueDetail{
			Venue:          &item,
			RecentCheckins: recentCheckins,
		}, nil
	})
	if err != nil {
		l.Logger.Errorf("获取球馆详情失败: venueId=%d err=%v", venueID, err)
		return &types.GetVenueDetailResp{
			Success:        false,
			RecentCheckins: []types.VenueRecentCheckin{},
		}, nil
	}

	if result.Venue == nil {
		return &types.GetVenueDetailResp{
			Success:        true,
			Venue:          nil,
			HasCheckedIn:   false,
			RecentCheckins: []types.VenueRecentCheckin{},
		}, nil
	}

	venueCopy := *result.Venue
	if req != nil && req.Latitude != 0 && req.Longitude != 0 && venueCopy.Latitude != 0 && venueCopy.Longitude != 0 {
		venueCopy.Distance = haversineDistanceMeters(req.Latitude, req.Longitude, venueCopy.Latitude, venueCopy.Longitude)
	}

	recent := make([]types.VenueRecentCheckin, len(result.RecentCheckins))
	copy(recent, result.RecentCheckins)
	if len(recent) > 0 {
		userIDs := make([]int64, 0, len(recent))
		for _, item := range recent {
			userIDs = append(userIDs, item.UserId)
		}
		if levels, vipErr := logicx.ResolveVipLevels(l.svcCtx, userIDs, time.Now()); vipErr == nil {
			for i := range recent {
				recent[i].VipLevel = levels[recent[i].UserId]
			}
		}
	}

	hasCheckedIn := false
	if viewerID, okErr := utils.GetOptionalUserIDFromCtx(l.ctx); okErr == nil && viewerID > 0 && l.svcCtx.VenueCheckinModel != nil {
		loc := logicx.BizLocation(l.svcCtx)
		now := time.Now().In(loc)
		dayStart := time.Date(now.Year(), now.Month(), now.Day(), 0, 0, 0, 0, loc)
		checked, checkErr := l.svcCtx.VenueCheckinModel.HasCheckedInBetween(venueCopy.Id, viewerID, dayStart, dayStart.Add(24*time.Hour))
		if checkErr != nil {
			l.Logger.Errorf("查询球馆当日签到状态失败: venueId=%d userId=%d err=%v", venueCopy.Id, viewerID, checkErr)
		} else {
			hasCheckedIn = checked
		}
	}

	return &types.GetVenueDetailResp{
		Success:        true,
		Venue:          &venueCopy,
		HasCheckedIn:   hasCheckedIn,
		RecentCheckins: recent,
	}, nil
}

func (l *GetVenueDetailLogic) buildRecentCheckins(rows []model.VenueCheckin) ([]types.VenueRecentCheckin, error) {
	recent := make([]types.VenueRecentCheckin, 0, len(rows))
	if len(rows) == 0 {
		return recent, nil
	}

	userIDs := make([]int64, 0, len(rows))
	for _, row := range rows {
		if row.UserId > 0 {
			userIDs = append(userIDs, row.UserId)
		}
	}

	users := make(map[int64]model.User)
	if len(userIDs) > 0 && l.svcCtx.UserModel != nil {
		loaded, err := l.svcCtx.UserModel.FindByIds(userIDs)
		if err != nil {
			l.Logger.Errorf("批量查询球馆签到用户信息失败: err=%v", err)
			return nil, err
		}
		users = loaded
	}

	for _, row := range rows {
		nickname := model.DeletedUserDisplayName
		avatar := ""
		if user, ok := users[row.UserId]; ok {
			nickname = strings.TrimSpace(user.Nickname)
			if nickname == "" {
				nickname = "球友"
			}
			avatar = user.Avatar
		}
		recent = append(recent, types.VenueRecentCheckin{
			UserId:      row.UserId,
			Nickname:    nickname,
			Avatar:      avatar,
			CheckedInAt: logicx.FormatInstant(row.CreatedAt),
		})
	}
	return recent, nil
}
