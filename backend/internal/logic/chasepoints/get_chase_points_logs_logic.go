package chasepoints

import (
	"context"

	logicx "chasing_points/internal/logic"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"
	"chasing_points/internal/utils"

	"github.com/zeromicro/go-zero/core/logx"
)

type GetChasePointsLogsLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 获取追分值流水
func NewGetChasePointsLogsLogic(ctx context.Context, svcCtx *svc.ServiceContext) *GetChasePointsLogsLogic {
	return &GetChasePointsLogsLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *GetChasePointsLogsLogic) GetChasePointsLogs(req *types.GetChasePointsLogsReq) (resp *types.GetChasePointsLogsResp, err error) {
	userID, err := utils.GetUserIDFromCtx(l.ctx)
	if err != nil {
		return &types.GetChasePointsLogsResp{Success: false, List: []types.ChasePointLogItem{}}, nil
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
		return &types.GetChasePointsLogsResp{Success: true, Page: page, PageSize: pageSize, List: []types.ChasePointLogItem{}}, nil
	}
	rows, total, err := l.svcCtx.ChasePointModel.ListLogs(userID, page, pageSize)
	if err != nil {
		l.Logger.Errorf("查询追分值流水失败: userId=%d err=%v", userID, err)
		return &types.GetChasePointsLogsResp{Success: false, List: []types.ChasePointLogItem{}}, nil
	}
	items := make([]types.ChasePointLogItem, 0, len(rows))
	for _, r := range rows {
		items = append(items, types.ChasePointLogItem{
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
	return &types.GetChasePointsLogsResp{
		Success:  true,
		Total:    total,
		Page:     page,
		PageSize: pageSize,
		List:     items,
	}, nil
}
