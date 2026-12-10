package admin

import (
	"context"
	"encoding/json"
	"strings"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
)

type AdminListChaseVouchersLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取开台核验凭证列表（管理员）
func NewAdminListChaseVouchersLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminListChaseVouchersLogic {
	return &AdminListChaseVouchersLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminListChaseVouchersLogic) AdminListChaseVouchers(req *types.AdminListChaseVouchersReq) (resp *types.AdminListChaseVouchersResp, err error) {
	filter := model.AdminVoucherListFilter{Page: 1, PageSize: 20}
	if req != nil {
		if req.Page > 0 {
			filter.Page = req.Page
		}
		if req.PageSize > 0 {
			filter.PageSize = min(req.PageSize, 100)
		}
		filter.Status = strings.TrimSpace(req.Status)
		if req.Suspicious == 0 {
			v := false
			filter.Suspicious = &v
		} else if req.Suspicious == 1 {
			v := true
			filter.Suspicious = &v
		}
		filter.UserID = req.UserId
		filter.OrderNo = strings.TrimSpace(req.OrderNo)
	}
	if l.svcCtx == nil || l.svcCtx.ChasePointModel == nil {
		return &types.AdminListChaseVouchersResp{Code: 500, Success: false, Message: "服务未就绪", List: []types.AdminChaseVoucherItem{}}, nil
	}
	vouchers, total, err := l.svcCtx.ChasePointModel.ListVouchersForAdmin(filter)
	if err != nil {
		l.Logger.Errorf("查询核验凭证列表失败: %v", err)
		return &types.AdminListChaseVouchersResp{Code: 500, Success: false, Message: "查询失败", List: []types.AdminChaseVoucherItem{}}, nil
	}

	voucherIDs := make([]int64, 0, len(vouchers))
	userIDSet := make(map[int64]bool)
	for _, v := range vouchers {
		voucherIDs = append(voucherIDs, v.Id)
		if v.UserId > 0 {
			userIDSet[v.UserId] = true
		}
	}
	grants, err := l.svcCtx.ChasePointModel.ListMatchGrantsByVoucherIDs(voucherIDs)
	if err != nil {
		l.Logger.Errorf("批量查询凭证关联对局失败: %v", err)
		return &types.AdminListChaseVouchersResp{Code: 500, Success: false, Message: "查询失败", List: []types.AdminChaseVoucherItem{}}, nil
	}
	grantsByVoucher := make(map[int64][]model.ChasePointMatchGrant)
	for _, g := range grants {
		grantsByVoucher[g.VoucherId] = append(grantsByVoucher[g.VoucherId], g)
		if g.OpponentUserId > 0 {
			userIDSet[g.OpponentUserId] = true
		}
	}
	userIDs := make([]int64, 0, len(userIDSet))
	for id := range userIDSet {
		userIDs = append(userIDs, id)
	}
	usersByID := map[int64]model.User{}
	if l.svcCtx.UserModel != nil && len(userIDs) > 0 {
		if m, uErr := l.svcCtx.UserModel.FindByIds(userIDs); uErr == nil && m != nil {
			usersByID = m
		}
	}

	items := make([]types.AdminChaseVoucherItem, 0, len(vouchers))
	for _, v := range vouchers {
		var imgs []string
		_ = json.Unmarshal([]byte(v.ImageURLsJSON), &imgs)
		vGrants := grantsByVoucher[v.Id]
		grantItems := make([]types.AdminChaseVoucherGrantItem, 0, len(vGrants))
		totalPoints := 0
		for _, g := range vGrants {
			totalPoints += g.Points
			oppName := ""
			if opp, ok := usersByID[g.OpponentUserId]; ok {
				oppName = opp.Nickname
			}
			grantItems = append(grantItems, types.AdminChaseVoucherGrantItem{
				GrantId:         g.Id,
				MatchId:         g.MatchId,
				GameType:        g.GameType,
				Points:          g.Points,
				Status:          g.Status,
				ChaseLineBefore: g.ChaseLineBefore,
				ChaseLineAfter:  g.ChaseLineAfter,
				OpponentId:      g.OpponentUserId,
				OpponentName:    oppName,
			})
		}
		nickname := ""
		if u, ok := usersByID[v.UserId]; ok {
			nickname = u.Nickname
		}
		items = append(items, types.AdminChaseVoucherItem{
			Id:                v.Id,
			UserId:            v.UserId,
			Nickname:          nickname,
			MatchId:           v.MatchId,
			BizDate:           v.BizDate,
			VenueId:           v.VenueId,
			VenueName:         v.VenueName,
			OrderNo:           v.OrderNo,
			OrderStartAt:      logicx.FormatUTC8RFC3339Ptr(v.OrderStartAt),
			OrderEndAt:        logicx.FormatUTC8RFC3339Ptr(v.OrderEndAt),
			ImageUrls:         imgs,
			ImagesPurged:      v.ImagesPurgedAt != nil,
			Status:            v.Status,
			Suspicious:        v.Suspicious,
			SuspiciousReasons: v.SuspiciousReasons,
			RejectReason:      v.RejectReason,
			ReviewedBy:        v.ReviewedBy,
			ReviewedAt:        logicx.FormatUTC8RFC3339Ptr(v.ReviewedAt),
			TotalPoints:       totalPoints,
			Grants:            grantItems,
			CreatedAt:         logicx.FormatUTC8RFC3339(v.CreatedAt),
		})
	}

	return &types.AdminListChaseVouchersResp{
		Code:     0,
		Success:  true,
		Message:  "ok",
		Total:    total,
		Page:     filter.Page,
		PageSize: filter.PageSize,
		List:     items,
	}, nil
}
