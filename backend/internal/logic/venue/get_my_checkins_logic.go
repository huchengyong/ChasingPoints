package venue

import (
	"context"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetMyCheckinsLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取我的打卡记录
func NewGetMyCheckinsLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetMyCheckinsLogic {
	return &GetMyCheckinsLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetMyCheckinsLogic) GetMyCheckins(req *types.GetMyCheckinsReq) (resp *types.GetMyCheckinsResp, err error) {
	userIdInt, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		l.Logger.Errorf("获取用户ID失败: %v", err)
		return &types.GetMyCheckinsResp{Success: false}, nil
	}

	list, total, err := l.svcCtx.VenueCheckinModel.FindByUser(userIdInt, req.Page, req.PageSize)
	if err != nil {
		l.Logger.Errorf("获取我的签到记录失败: userId=%d err=%v", userIdInt, err)
		return &types.GetMyCheckinsResp{Success: false}, nil
	}

	venueIDs := make([]int64, 0, len(list))
	for _, checkin := range list {
		if checkin.VenueId > 0 {
			venueIDs = append(venueIDs, checkin.VenueId)
		}
	}
	venuesByID := make(map[int64]model.Venue)
	if len(venueIDs) > 0 && l.svcCtx.VenueModel != nil {
		loaded, venueErr := l.svcCtx.VenueModel.FindByIds(venueIDs)
		if venueErr != nil {
			l.Logger.Errorf("批量查询签到球馆失败: count=%d err=%v", len(venueIDs), venueErr)
		} else {
			venuesByID = loaded
		}
	}

	items := make([]types.VenueCheckinInfo, 0, len(list))
	for _, checkin := range list {
		venueName := ""
		if venue, ok := venuesByID[checkin.VenueId]; ok {
			venueName = venue.Name
		}

		items = append(items, types.VenueCheckinInfo{
			Id:        checkin.Id,
			VenueId:   checkin.VenueId,
			VenueName: venueName,
			CreatedAt: logicx.FormatInstant(checkin.CreatedAt),
		})
	}

	return &types.GetMyCheckinsResp{Success: true, Total: total, List: items}, nil
}
