package admin

import (
	"context"
	"strings"
	"unicode/utf8"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
)

type AdminGetVenueListLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取球馆列表（管理员）
func NewAdminGetVenueListLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminGetVenueListLogic {
	return &AdminGetVenueListLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminGetVenueListLogic) AdminGetVenueList(req *types.AdminVenueListReq) (resp *types.AdminVenueListResp, err error) {
	scope := strings.ToLower(strings.TrimSpace(req.Scope))
	if scope != model.AdminVenueScopeAll && scope != model.AdminVenueScopeReview && scope != model.AdminVenueScopeCatalog {
		return &types.AdminVenueListResp{
			Code:    400,
			Success: false,
			Message: "无效的球馆范围",
			List:    []types.AdminVenueInfo{},
		}, nil
	}

	geoFilter := strings.ToLower(strings.TrimSpace(req.GeoFilter))
	if geoFilter != model.AdminVenueGeoFilterAll && geoFilter != model.AdminVenueGeoFilterLocated && geoFilter != model.AdminVenueGeoFilterUnlocated {
		return &types.AdminVenueListResp{
			Code:    400,
			Success: false,
			Message: "无效的坐标筛选条件",
			List:    []types.AdminVenueInfo{},
		}, nil
	}

	keyword := strings.TrimSpace(req.Keyword)
	if utf8.RuneCountInString(keyword) > 128 {
		return &types.AdminVenueListResp{
			Code:    400,
			Success: false,
			Message: "搜索关键词不能超过 128 个字符",
			List:    []types.AdminVenueInfo{},
		}, nil
	}

	list, total, err := l.svcCtx.VenueModel.FindListForAdmin(model.AdminVenueListFilter{
		Page:      req.Page,
		PageSize:  req.PageSize,
		Status:    req.Status,
		Scope:     scope,
		City:      req.City,
		Keyword:   keyword,
		GeoFilter: geoFilter,
	})
	if err != nil {
		l.Logger.Errorf("获取球馆列表失败: err=%v", err)
		return &types.AdminVenueListResp{
			Code:    500,
			Success: false,
			Message: "获取球馆列表失败",
		}, nil
	}

	items := make([]types.AdminVenueInfo, 0, len(list))
	for _, venue := range list {
		items = append(items, types.AdminVenueInfo{
			Id:            venue.Id,
			Name:          venue.Name,
			Address:       venue.Address,
			City:          venue.City,
			District:      venue.District,
			Latitude:      venue.Latitude,
			Longitude:     venue.Longitude,
			Phone:         venue.Phone,
			Images:        venue.Images,
			BusinessHours: venue.BusinessHours,
			TableCount:    venue.TableCount,
			PriceRange:    venue.PriceRange,
			Description:   venue.Description,
			Status:        venue.Status,
			GeoStatus:     venue.GeoStatus,
			GeoSource:     venue.GeoSource,
			OwnerUserId:   venue.OwnerUserId,
			RejectReason:  venue.RejectReason,
			CreatedAt:     logicx.FormatInstant(venue.CreatedAt),
		})
	}

	return &types.AdminVenueListResp{
		Code:    0,
		Success: true,
		Message: "success",
		Total:   total,
		List:    items,
	}, nil
}
