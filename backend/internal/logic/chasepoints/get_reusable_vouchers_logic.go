package chasepoints

import (
	"context"
	"encoding/json"
	"time"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetReusableVouchersLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取同场馆 6 小时内可复用的开台凭证
func NewGetReusableVouchersLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetReusableVouchersLogic {
	return &GetReusableVouchersLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetReusableVouchersLogic) GetReusableVouchers(req *types.GetReusableVouchersReq) (resp *types.GetReusableVouchersResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		return &types.GetReusableVouchersResp{Success: false, List: []types.ReusableVoucherItem{}}, nil
	}
	if req == nil || req.MatchId <= 0 || l.svcCtx == nil || l.svcCtx.ChasePointModel == nil {
		return &types.GetReusableVouchersResp{Success: true, List: []types.ReusableVoucherItem{}}, nil
	}
	grant, err := l.svcCtx.ChasePointModel.FindMatchGrantByUserAndMatch(userID, req.MatchId)
	if err != nil {
		l.Logger.Errorf("查询对局追分记录失败: userId=%d matchId=%d err=%v", userID, req.MatchId, err)
		return &types.GetReusableVouchersResp{Success: false, List: []types.ReusableVoucherItem{}}, nil
	}
	if grant == nil || grant.BizDate == "" {
		return &types.GetReusableVouchersResp{Success: true, List: []types.ReusableVoucherItem{}}, nil
	}
	now := time.Now()
	cutoff := now.Add(-logicx.VoucherReuseWindow)
	vouchers, err := l.svcCtx.ChasePointModel.ListReusableVouchers(userID, cutoff, req.VenueId, req.VenueName, 20)
	if err != nil {
		l.Logger.Errorf("查询 6 小时内可复用凭证失败: userId=%d matchId=%d err=%v", userID, req.MatchId, err)
		return &types.GetReusableVouchersResp{Success: false, List: []types.ReusableVoucherItem{}}, nil
	}
	matchIDs := make([]int64, 0, len(vouchers))
	for _, v := range vouchers {
		if v.MatchId > 0 && v.MatchId != grant.MatchId {
			matchIDs = append(matchIDs, v.MatchId)
		}
	}
	origGrants, err := l.svcCtx.ChasePointModel.ListMatchGrantsByUserAndMatchIDs(userID, matchIDs)
	if err != nil {
		l.Logger.Errorf("批量查询复用凭证原对局失败: userId=%d err=%v", userID, err)
		return &types.GetReusableVouchersResp{Success: false, List: []types.ReusableVoucherItem{}}, nil
	}
	origGrantMap := make(map[int64]*model.ChasePointMatchGrant, len(origGrants))
	for i := range origGrants {
		g := origGrants[i]
		origGrantMap[g.MatchId] = &g
	}

	items := make([]types.ReusableVoucherItem, 0, len(vouchers))
	for _, v := range vouchers {
		if v.MatchId == grant.MatchId {
			continue
		}
		if !logicx.IsVoucherWithinReuseWindow(grant, &v, origGrantMap[v.MatchId], now) {
			continue
		}
		if !logicx.MatchesVoucherVenue(&v, req.VenueId, req.VenueName) {
			continue
		}
		var imgs []string
		_ = json.Unmarshal([]byte(v.ImageURLsJSON), &imgs)
		items = append(items, types.ReusableVoucherItem{
			Id:        v.Id,
			BizDate:   v.BizDate,
			VenueId:   v.VenueId,
			VenueName: v.VenueName,
			OrderNo:   v.OrderNo,
			ImageUrls: imgs,
			Status:    v.Status,
			CreatedAt: logicx.FormatUTC8RFC3339(v.CreatedAt),
		})
	}
	return &types.GetReusableVouchersResp{Success: true, List: items}, nil
}
