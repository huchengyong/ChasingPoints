package admin

import (
	"context"

	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
)

type AdminGetVenueCitiesLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取球馆筛选城市列表（管理员）
func NewAdminGetVenueCitiesLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminGetVenueCitiesLogic {
	return &AdminGetVenueCitiesLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminGetVenueCitiesLogic) AdminGetVenueCities() (resp *types.AdminVenueCityListResp, err error) {
	cities, err := l.svcCtx.AreaModel.FindCityNames()
	if err != nil {
		l.Logger.Errorf("获取球馆城市列表失败: err=%v", err)
		return &types.AdminVenueCityListResp{
			Code:    500,
			Success: false,
			Message: "获取城市列表失败",
			List:    []string{},
		}, nil
	}
	if cities == nil {
		cities = []string{}
	}
	return &types.AdminVenueCityListResp{
		Code:    0,
		Success: true,
		Message: "success",
		List:    cities,
	}, nil
}
