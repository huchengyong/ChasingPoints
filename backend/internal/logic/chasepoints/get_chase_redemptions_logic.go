package chasepoints

import (
	"context"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetChaseRedemptionsLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取兑换记录
func NewGetChaseRedemptionsLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetChaseRedemptionsLogic {
	return &GetChaseRedemptionsLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetChaseRedemptionsLogic) GetChaseRedemptions(req *types.GetChaseRedemptionsReq) (resp *types.GetChaseRedemptionsResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		return &types.GetChaseRedemptionsResp{Success: false, List: []types.ChaseRedemptionItem{}}, nil
	}
	page, pageSize := 1, 20
	if req != nil {
		if req.Page > 0 {
			page = req.Page
		}
		if req.PageSize > 0 {
			pageSize = min(req.PageSize, 100)
		}
	}
	if l.svcCtx == nil || l.svcCtx.ChasePointModel == nil {
		return &types.GetChaseRedemptionsResp{Success: true, Page: page, PageSize: pageSize, List: []types.ChaseRedemptionItem{}}, nil
	}
	rows, total, err := l.svcCtx.ChasePointModel.ListRedemptions(userID, page, pageSize)
	if err != nil {
		l.Logger.Errorf("查询追分值兑换记录失败: userId=%d err=%v", userID, err)
		return &types.GetChaseRedemptionsResp{Success: false, List: []types.ChaseRedemptionItem{}}, nil
	}
	items := make([]types.ChaseRedemptionItem, 0, len(rows))
	for _, r := range rows {
		items = append(items, types.ChaseRedemptionItem{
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
	return &types.GetChaseRedemptionsResp{
		Success:  true,
		Total:    total,
		Page:     page,
		PageSize: pageSize,
		List:     items,
	}, nil
}
