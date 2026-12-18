package admin

import (
	"context"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
)

type AdminGetDashboardStatsLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取首页统计数据
func NewAdminGetDashboardStatsLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminGetDashboardStatsLogic {
	return &AdminGetDashboardStatsLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminGetDashboardStatsLogic) AdminGetDashboardStats() (resp *types.AdminDashboardStatsResp, err error) {
	// 获取总用户数
	totalUsers, err := l.svcCtx.UserModel.CountTotal()
	if err != nil {
		l.Logger.Errorf("获取总用户数失败: %v", err)
		totalUsers = 0
	}

	// 获取今日新增用户数（按业务时区自然日半开区间统计）
	loc := logicx.BizLocation(l.svcCtx)
	now := time.Now().In(loc)
	dayStart := time.Date(now.Year(), now.Month(), now.Day(), 0, 0, 0, 0, loc)
	todayNewUsers, err := l.svcCtx.UserModel.CountCreatedBetween(dayStart, dayStart.AddDate(0, 0, 1))
	if err != nil {
		l.Logger.Errorf("获取今日新增用户数失败: %v", err)
		todayNewUsers = 0
	}

	// 获取总对局数
	totalMatches, err := l.svcCtx.MatchModel.CountTotal()
	if err != nil {
		l.Logger.Errorf("获取总对局数失败: %v", err)
		totalMatches = 0
	}

	// 获取进行中对局数
	ongoingMatches, err := l.svcCtx.MatchModel.CountOngoing()
	if err != nil {
		l.Logger.Errorf("获取进行中对局数失败: %v", err)
		ongoingMatches = 0
	}

	return &types.AdminDashboardStatsResp{
		Code:           0,
		Success:        true,
		Message:        "success",
		TotalUsers:     totalUsers,
		TodayNewUsers:  todayNewUsers,
		TotalMatches:   totalMatches,
		OngoingMatches: ongoingMatches,
	}, nil
}
