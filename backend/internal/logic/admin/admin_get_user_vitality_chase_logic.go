package admin

import (
	"context"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
)

type AdminGetUserVitalityChaseLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 查询用户活力值与追分值详情（管理员）
func NewAdminGetUserVitalityChaseLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminGetUserVitalityChaseLogic {
	return &AdminGetUserVitalityChaseLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminGetUserVitalityChaseLogic) AdminGetUserVitalityChase(req *types.AdminGetUserVitalityChaseReq) (resp *types.AdminGetUserVitalityChaseResp, err error) {
	if req == nil || req.UserId <= 0 {
		return &types.AdminGetUserVitalityChaseResp{
			Code: 400, Success: false, Message: "请传入有效 user_id",
			Cards: []types.ReviveCardItem{}, Logs: []types.ChasePointLogItem{}, Redemptions: []types.ChaseRedemptionItem{},
		}, nil
	}
	user, err := l.svcCtx.UserModel.FindById(req.UserId)
	if err != nil || user == nil {
		return &types.AdminGetUserVitalityChaseResp{
			Code: 404, Success: false, Message: "用户不存在",
			Cards: []types.ReviveCardItem{}, Logs: []types.ChasePointLogItem{}, Redemptions: []types.ChaseRedemptionItem{},
		}, nil
	}
	now := time.Now()
	snap, err := logicx.ComputeVitalitySnapshot(l.svcCtx, req.UserId, now)
	if err != nil {
		return &types.AdminGetUserVitalityChaseResp{
			Code: 500, Success: false, Message: "读取活力值失败",
			Cards: []types.ReviveCardItem{}, Logs: []types.ChasePointLogItem{}, Redemptions: []types.ChaseRedemptionItem{},
		}, nil
	}
	cards := []types.ReviveCardItem{}
	if l.svcCtx.VitalityModel != nil {
		if rawCards, cErr := l.svcCtx.VitalityModel.ListAllCardsByUser(req.UserId, 50); cErr == nil {
			for _, c := range rawCards {
				cards = append(cards, types.ReviveCardItem{
					Id:        c.Id,
					CardType:  c.CardType,
					SourceKey: c.SourceKey,
					Status:    c.Status,
					ExpiresAt: logicx.FormatUTC8RFC3339(c.ExpiresAt),
					UsedAt:    logicx.FormatUTC8RFC3339Ptr(c.UsedAt),
				})
			}
		}
	}

	avail, pending, frozen, frozenReason := 0, 0, false, ""
	var logTotal int64
	logs := []types.ChasePointLogItem{}
	redemptions := []types.ChaseRedemptionItem{}
	page, pageSize := max(req.Page, 1), min(max(req.PageSize, 1), 100)
	if req.PageSize <= 0 {
		pageSize = 20
	}

	if l.svcCtx.ChasePointModel != nil {
		if acc, aErr := l.svcCtx.ChasePointModel.FindAccountByUserID(req.UserId); aErr == nil && acc != nil {
			avail = acc.AvailablePoints
			pending = acc.PendingPoints
			frozen = acc.Frozen
			frozenReason = acc.FrozenReason
		}
		if rawLogs, t, lErr := l.svcCtx.ChasePointModel.ListLogs(req.UserId, page, pageSize); lErr == nil {
			logTotal = t
			for _, r := range rawLogs {
				logs = append(logs, types.ChasePointLogItem{
					Id:              r.Id,
					BizType:         r.BizType,
					AvailableChange: r.AvailableChange,
					PendingChange:   r.PendingChange,
					AvailableAfter:  r.AvailableAfter,
					PendingAfter:    r.PendingAfter,
					MatchId:         r.MatchId,
					SeasonId:        r.SeasonId,
					Remark:          r.Remark,
					BizDate:         r.BizDate,
					CreatedAt:       logicx.FormatUTC8RFC3339(r.CreatedAt),
				})
			}
		}
		if rawRedemptions, _, rErr := l.svcCtx.ChasePointModel.ListRedemptions(req.UserId, 1, 20); rErr == nil {
			for _, r := range rawRedemptions {
				redemptions = append(redemptions, types.ChaseRedemptionItem{
					Id:                  r.Id,
					RequestNo:           r.RequestNo,
					TierCode:            r.TierCode,
					TierName:            r.TierName,
					PointsCost:          r.PointsCost,
					MemberDays:          r.MemberDays,
					MemberExpiresBefore: logicx.FormatUTC8RFC3339Ptr(r.MemberExpiresBefore),
					MemberExpiresAfter:  logicx.FormatUTC8RFC3339(r.MemberExpiresAfter),
					CreatedAt:           logicx.FormatUTC8RFC3339(r.CreatedAt),
				})
			}
		}
	}

	return &types.AdminGetUserVitalityChaseResp{
		Code:            0,
		Success:         true,
		Message:         "ok",
		UserId:          user.Id,
		Nickname:        user.Nickname,
		IsMember:        snap.IsMember,
		MemberExpiresAt: logicx.FormatUTC8RFC3339Ptr(user.MemberExpiresAt),
		CurrentVitality: snap.CurrentVitality,
		MaxVitality:     snap.MaxVitality,
		AvailablePoints: avail,
		PendingPoints:   pending,
		Frozen:          frozen,
		FrozenReason:    frozenReason,
		Cards:           cards,
		LogTotal:        logTotal,
		Logs:            logs,
		Redemptions:     redemptions,
	}, nil
}
