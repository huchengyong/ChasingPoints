package admin

import (
	"context"
	"strings"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
)

type AdminVitalityChaseDailyReportLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取活力值与追分值日报及风控统计（管理员）
func NewAdminVitalityChaseDailyReportLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminVitalityChaseDailyReportLogic {
	return &AdminVitalityChaseDailyReportLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminVitalityChaseDailyReportLogic) AdminVitalityChaseDailyReport(req *types.AdminVitalityChaseDailyReportReq) (resp *types.AdminVitalityChaseDailyReportResp, err error) {
	if l.svcCtx == nil || l.svcCtx.VitalityModel == nil || l.svcCtx.ChasePointModel == nil {
		return &types.AdminVitalityChaseDailyReportResp{
			Code: 500, Success: false, Message: "服务未就绪",
			Rows: []types.AdminVitalityChaseDailyRow{}, ReusedOrders: []types.AdminOrderReuseRiskItem{},
		}, nil
	}
	loc := logicx.BizLocation(l.svcCtx)
	now := time.Now().In(loc)
	endDate := time.Date(now.Year(), now.Month(), now.Day(), 0, 0, 0, 0, loc)
	startDate := endDate.AddDate(0, 0, -6)

	if req != nil {
		if strings.TrimSpace(req.EndDate) != "" {
			if parsed, parseErr := time.ParseInLocation(time.DateOnly, strings.TrimSpace(req.EndDate), loc); parseErr == nil {
				endDate = parsed
				startDate = endDate.AddDate(0, 0, -6)
			} else {
				return &types.AdminVitalityChaseDailyReportResp{
					Code: 400, Success: false, Message: "结束日期格式错误，应为 YYYY-MM-DD",
					Rows: []types.AdminVitalityChaseDailyRow{}, ReusedOrders: []types.AdminOrderReuseRiskItem{},
				}, nil
			}
		}
		if strings.TrimSpace(req.StartDate) != "" {
			if parsed, parseErr := time.ParseInLocation(time.DateOnly, strings.TrimSpace(req.StartDate), loc); parseErr == nil {
				startDate = parsed
			} else {
				return &types.AdminVitalityChaseDailyReportResp{
					Code: 400, Success: false, Message: "开始日期格式错误，应为 YYYY-MM-DD",
					Rows: []types.AdminVitalityChaseDailyRow{}, ReusedOrders: []types.AdminOrderReuseRiskItem{},
				}, nil
			}
		}
	}
	if startDate.After(endDate) {
		return &types.AdminVitalityChaseDailyReportResp{
			Code: 400, Success: false, Message: "开始日期不能晚于结束日期",
			Rows: []types.AdminVitalityChaseDailyRow{}, ReusedOrders: []types.AdminOrderReuseRiskItem{},
		}, nil
	}
	if endDate.Sub(startDate) > 30*24*time.Hour {
		startDate = endDate.AddDate(0, 0, -30)
	}

	rows := make([]types.AdminVitalityChaseDailyRow, 0, 31)
	for cur := endDate; !cur.Before(startDate); cur = cur.AddDate(0, 0, -1) {
		bizDate := cur.Format(time.DateOnly)
		dayStart, dayEnd, _ := logicx.BizDayRange(l.svcCtx, bizDate)
		depleted, _ := l.svcCtx.VitalityModel.CountVitalityDepletedUsersByDate(bizDate)
		issued, _ := l.svcCtx.VitalityModel.CountReviveCardsIssuedBetween(dayStart, dayEnd)
		used, _ := l.svcCtx.VitalityModel.CountReviveCardsUsedBetween(dayStart, dayEnd)
		chaseStats, _ := l.svcCtx.ChasePointModel.AggregateDailyStats(bizDate)
		rows = append(rows, types.AdminVitalityChaseDailyRow{
			BizDate:             bizDate,
			DepletedUsers:       depleted,
			CardsIssued:         issued,
			CardsUsed:           used,
			PendingPointsIssued: chaseStats.PendingIssued,
			ApprovedPoints:      chaseStats.ApprovedIssued,
			InvalidatedPoints:   chaseStats.InvalidatedTotal,
			RedeemedPoints:      chaseStats.RedeemedPoints,
		})
	}

	availTotal, pendingTotal, _ := l.svcCtx.ChasePointModel.SumCirculatingBalances()
	reusedRaw, _ := l.svcCtx.ChasePointModel.ListReusedOrders(20)
	reusedItems := make([]types.AdminOrderReuseRiskItem, 0, len(reusedRaw))
	for _, r := range reusedRaw {
		reusedItems = append(reusedItems, types.AdminOrderReuseRiskItem{
			OrderNo:    r.OrderNo,
			VenueName:  r.VenueName,
			ReuseCount: r.ReuseCount,
			UserCount:  r.UserCount,
		})
	}

	dropOver300Users := int64(0)
	if l.svcCtx.DB != nil {
		// 近 14 天净掉分超过 300 的去重用户数（监控“季末故意掉分、下季打回”）。
		cutoff := now.AddDate(0, 0, -14)
		var flaggedUsers []int64
		_ = l.svcCtx.DB.Model(&model.RankChangeLog{}).
			Select("user_id").
			Where("change_type = ? AND effective_at >= ? AND effective_at <= ?", model.RankChangeTypeMatchResult, cutoff, now).
			Group("user_id, game_type").
			Having("SUM(final_change) < ?", -300).
			Pluck("user_id", &flaggedUsers).Error
		uniqueUsers := make(map[int64]bool, len(flaggedUsers))
		for _, uid := range flaggedUsers {
			uniqueUsers[uid] = true
		}
		dropOver300Users = int64(len(uniqueUsers))
	}

	return &types.AdminVitalityChaseDailyReportResp{
		Code:                      0,
		Success:                   true,
		Message:                   "ok",
		CirculatingAvailableTotal: availTotal,
		CirculatingPendingTotal:   pendingTotal,
		SeasonEndDropOver300Users: dropOver300Users,
		Rows:                      rows,
		ReusedOrders:              reusedItems,
	}, nil
}
